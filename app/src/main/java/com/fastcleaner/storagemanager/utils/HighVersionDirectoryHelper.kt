package com.fastcleaner.storagemanager.utils

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.RequiresApi
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.also
import kotlin.collections.any
import kotlin.collections.buildList
import kotlin.collections.distinctBy
import kotlin.collections.filter
import kotlin.collections.forEach
import kotlin.collections.getOrPut
import kotlin.collections.mapNotNull
import kotlin.collections.sortedBy
import kotlin.collections.toList
import kotlin.collections.toSet
import kotlin.io.use
import kotlin.let
import kotlin.takeIf
import kotlin.text.contains
import kotlin.text.isNotBlank
import kotlin.text.lowercase
import kotlin.text.startsWith
import kotlin.text.trimEnd

/**
 * 高版本 Android 目录获取辅助类
 * 核心目标：在分区存储限制下尽可能多地获取可扫描的公共目录，同时保证兼容性和性能。
 */
object HighVersionDirectoryHelper {

    private const val TAG = "DirectoryHelper"

    // 目录优先级枚举，数值越小优先级越高
    private enum class DirectoryPriority(val value: Int) {
        CACHE(1),
        DOWNLOAD(2),
        MEDIA(3),
        OTHER(4)
    }

    // 用于识别缓存目录的关键词
    private val CACHE_PATTERNS = setOf("cache", "temp", "tmp")
    // 用于识别下载/APK 相关目录的关键词
    private val DOWNLOAD_PATTERNS = setOf("download", "apk")
    // 标准媒体目录名称
    private val MEDIA_PATTERNS = setOf(
        Environment.DIRECTORY_DOCUMENTS,
        Environment.DIRECTORY_PICTURES,
        Environment.DIRECTORY_DCIM,
        Environment.DIRECTORY_MOVIES,
        Environment.DIRECTORY_MUSIC
    )

    // 目录缓存：key 为权限状态 + SDK 版本，value 为排序后的目录列表
    private val directoryCache = ConcurrentHashMap<String, List<File>>()

    // 系统目录白名单，用于排除
    private val SYSTEM_DIR_PATTERNS = setOf(
        "/system", "/android", "/lost+found", "/preload", "/vendor", "/mnt",
        "/proc", "/sys", "/acct", "/dev", "/config", "/oem", "/firmware", "/cache"
    )

    // 上次权限状态，用于检测权限变化
    @Volatile
    private var lastAllFilesAccess: Boolean? = null

    /**
     * 获取可扫描目录（按优先级排序），带缓存。
     * 会自动检测权限变化并刷新缓存。
     */
    fun getPrioritizedDirectories(context: Context): List<File> {
        val hasAllFilesAccess = hasAllFilesAccessPermission(context)
        // 如果权限状态发生变化，清空缓存
        if (lastAllFilesAccess != null && lastAllFilesAccess != hasAllFilesAccess) {
            directoryCache.clear()
            Log.d(TAG, "Permission changed, cache cleared")
        }
        lastAllFilesAccess = hasAllFilesAccess

        val cacheKey = "prioritized_${Build.VERSION.SDK_INT}_$hasAllFilesAccess"
        return directoryCache.getOrPut(cacheKey) {
            getScannableDirectories(context)
                .distinctBy { it.absolutePath }
                .sortedBy { getDirectoryScanPriority(it) }
                .also {
                    Log.d(TAG, "Cached ${it.size} prioritized directories")
                }
        }
    }

    /**
     * 获取所有可扫描目录（未排序、未缓存），供内部使用。
     */
    fun getScannableDirectories(context: Context): List<File> {
        val dirs = buildList {
            // 1. 应用私有目录（一般很小，放在最后以提高整体扫描效率）
            addAll(getAppPrivateDirectories(context))

            // 2. MediaStore 可访问的公共目录（Android 10+ 分区存储下的主要来源）
            addAll(getMediaStoreAccessibleDirectories(context))

            // 3. 如果有所有文件访问权限，则添加传统存储根目录及常见子目录
            if (hasAllFilesAccessPermission(context)) {
                addAll(getLegacyStorageDirectories(context))
            }
        }

        // 过滤掉无效目录和系统目录，并去重（路径统一小写、去尾部斜杠）
        return dirs
            .filter {
                it.exists() && it.isDirectory && it.canRead() && !isSystemDirectory(it)
            }
            .distinctBy { it.absolutePath.lowercase().trimEnd('/') }
    }

    /**
     * 获取应用私有目录（内部存储 + 外部存储私有部分）
     * 这些目录通常很小，但对扫描完整性有帮助。
     */
    private fun getAppPrivateDirectories(context: Context): List<File> {
        return buildList {
            try {
                add(context.filesDir)
                add(context.cacheDir)
                context.externalCacheDir?.let { add(it) }
                context.getExternalFilesDir(null)?.let { add(it) }

                val mediaTypes = arrayOf(
                    Environment.DIRECTORY_DOWNLOADS,
                    Environment.DIRECTORY_DOCUMENTS,
                    Environment.DIRECTORY_PICTURES,
                    Environment.DIRECTORY_DCIM,
                    Environment.DIRECTORY_MOVIES,
                    Environment.DIRECTORY_MUSIC
                )
                mediaTypes.forEach { type ->
                    context.getExternalFilesDir(type)?.let { add(it) }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    context.noBackupFilesDir?.let { add(it) }
                    context.codeCacheDir?.let { add(it) }
                    context.externalMediaDirs.forEach { dir ->
                        if (dir.exists()) add(dir)
                    }
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "Cannot access some app private directories", e)
            }
        }
    }

    /**
     * 根据系统版本分发 MediaStore 查询逻辑。
     */
    private fun getMediaStoreAccessibleDirectories(context: Context): List<File> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getMediaStoreDirectoriesAndroid10Plus(context)
        } else {
            getMediaStoreDirectoriesLegacy(context)
        }

    /**
     * Android 10+ 使用 MediaStore.Files 一次性获取所有文件的父目录，并补充标准公共目录。
     * 这样可以覆盖用户文件分散在多个子文件夹的情况。
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun getMediaStoreDirectoriesAndroid10Plus(context: Context): List<File> {
        val dirs = mutableSetOf<File>()

        try {
            // 查询所有外部存储文件（包括下载、图片、视频、音频、文档等），提取父目录
            val collection = MediaStore.Files.getContentUri("external")
            val projection = arrayOf(MediaStore.MediaColumns.RELATIVE_PATH)
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val pathIndex = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                if (pathIndex != -1) {
                    while (cursor.moveToNext()) {
                        cursor.getString(pathIndex)?.let { relPath ->
                            // 忽略空路径（通常是根目录）
                            if (relPath.isNotBlank()) {
                                val fullPath = File(Environment.getExternalStorageDirectory(), relPath)
                                fullPath.parentFile?.let { parent ->
                                    // 只保留外部存储公共区域内的目录（避免应用私有目录等）
                                    if (isUnderExternalStorage(parent)) {
                                        dirs.add(parent)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "MediaStore.Files query failed on Android 10+", e)
        }

        // 始终添加标准公共目录作为兜底，确保常见位置被扫描
        dirs.addAll(getFallbackDirectories())

        return dirs.toList()
    }

    /**
     * Android 9 及以下使用传统 DATA 列查询，同样提取所有父目录。
     */
    private fun getMediaStoreDirectoriesLegacy(context: Context): List<File> {
        val dirs = mutableSetOf<File>()

        try {
            val collection = MediaStore.Files.getContentUri("external")
            val projection = arrayOf(MediaStore.MediaColumns.DATA)
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val dataIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                if (dataIndex != -1) {
                    while (cursor.moveToNext()) {
                        cursor.getString(dataIndex)?.let { filePath ->
                            File(filePath).parentFile?.let { parent ->
                                if (isUnderExternalStorage(parent)) {
                                    dirs.add(parent)
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Legacy MediaStore query failed", e)
        }

        dirs.addAll(getFallbackDirectories())
        return dirs.toList()
    }

    /**
     * 标准公共目录列表，用作兜底。
     */
    private fun getFallbackDirectories(): List<File> {
        return arrayOf(
            Environment.DIRECTORY_DOWNLOADS,
            Environment.DIRECTORY_DOCUMENTS,
            Environment.DIRECTORY_PICTURES,
            Environment.DIRECTORY_DCIM,
            Environment.DIRECTORY_MOVIES,
            Environment.DIRECTORY_MUSIC
        ).mapNotNull { type ->
            Environment.getExternalStoragePublicDirectory(type).takeIf {
                it.exists() && it.isDirectory
            }
        }
    }

    /**
     * 判断目录是否位于外部存储公共区域（即 Environment.getExternalStorageDirectory() 下）。
     * 用于过滤掉应用私有目录（Android/data/、Android/obb/ 等）。
     */
    private fun isUnderExternalStorage(dir: File): Boolean {
        val externalRoot = Environment.getExternalStorageDirectory().absolutePath.lowercase().trimEnd('/')
        val dirPath = dir.absolutePath.lowercase().trimEnd('/')
        return dirPath == externalRoot || dirPath.startsWith("$externalRoot/")
    }

    /**
     * 获取传统存储目录（仅在拥有所有文件访问权限时使用）。
     */
    private fun getLegacyStorageDirectories(context: Context): List<File> {
        return buildList {
            try {
                val externalStorage = Environment.getExternalStorageDirectory()
                if (externalStorage.exists()) {
                    add(externalStorage)

                    // 常见子目录
                    val commonSubDirs = arrayOf(
                        Environment.DIRECTORY_DOWNLOADS,
                        Environment.DIRECTORY_DOCUMENTS,
                        Environment.DIRECTORY_PICTURES,
                        Environment.DIRECTORY_DCIM,
                        Environment.DIRECTORY_MOVIES,
                        Environment.DIRECTORY_MUSIC,
                        "APK", "apk", "Backup", "backup", "Temp", "temp", "Tmp", "tmp"
                    )
                    commonSubDirs.forEach { dirName ->
                        val dir = File(externalStorage, dirName)
                        if (dir.exists() && dir.isDirectory) add(dir)
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    context.externalMediaDirs.forEach { mediaDir ->
                        if (mediaDir.exists()) add(mediaDir)
                    }
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "Cannot access legacy storage directories", e)
            }
        }
    }

    /**
     * 检查是否有所有文件访问权限（Android 11+），旧版本默认视为有权限。
     */
    fun hasAllFilesAccessPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }

    /**
     * 计算目录扫描优先级，用于排序。
     */
    private fun getDirectoryScanPriority(file: File): Int {
        val path = file.absolutePath.lowercase()
        val name = file.name.lowercase()
        return when {
            CACHE_PATTERNS.any { path.contains(it) || name.contains(it) } ->
                DirectoryPriority.CACHE.value
            DOWNLOAD_PATTERNS.any { path.contains(it) || name.contains(it) } ->
                DirectoryPriority.DOWNLOAD.value
            MEDIA_PATTERNS.any { path.contains(it) || name.contains(it) } ->
                DirectoryPriority.MEDIA.value
            else -> DirectoryPriority.OTHER.value
        }
    }

    /**
     * 判断是否为系统目录或隐藏目录。
     */
    private fun isSystemDirectory(dir: File): Boolean {
        if (dir.isHidden) return true
        val path = dir.absolutePath.lowercase()
        return SYSTEM_DIR_PATTERNS.any { systemDir ->
            path == systemDir || path.startsWith("$systemDir/")
        }
    }

    /**
     * 清理缓存（例如在权限变化或应用退出时手动调用）。
     */
    fun clearCache() {
        directoryCache.clear()
        lastAllFilesAccess = null
    }
}