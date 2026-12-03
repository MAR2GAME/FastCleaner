package com.fastcleaner.storagemanager.utils

import android.content.Context
import android.util.Log
import com.fastcleaner.storagemanager.bean.JunkChildBean

import com.fastcleaner.storagemanager.bean.JunkMotherBean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.collections.getOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * 垃圾文件扫描器，采用单次遍历 + 分类器模式，高效且易于测试。
 * 注意：APK 文件不再要求过期时间，只要是用户存储的非系统 APK 即视为垃圾（重复/备份 APK 等仍由其他规则识别）。
 */
class JunkFileScanner(
    private val context: Context,
    private val junkMotherBeans: MutableList<JunkMotherBean>
) {
    private val scanScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val isScanning = AtomicBoolean(false)
    private val scannedFilesCount = AtomicInteger(0)

    companion object {
        private const val TAG = "JunkFileScanner"
        private const val MAX_SCAN_DEPTH = 4
        private const val MAX_FILES_PER_CATEGORY = 500
        private const val MIN_FILE_SIZE = 1024L

        // 临时文件扩展名
        private val TEMP_EXTENSIONS = setOf("tmp", "temp", "log", "cache", "bak", "backup")

        // 残留文件模式
        private val RESIDUAL_PATTERNS = setOf(
            "cache", "temp", "log", "backup", "trash", "trashes",
            ".temp", ".tmp", ".cache", "tmp_", "temp_"
        )

        // 广告识别相关正则
        private val AD_FILE_REGEX_PATTERNS = listOf(
            Regex("^ad[_.-].*", RegexOption.IGNORE_CASE),
            Regex(".*[._-]ad[._-].*", RegexOption.IGNORE_CASE),
            Regex(".*ads?\\d*\\.(cache|data|tmp|log|db)$", RegexOption.IGNORE_CASE),
            Regex("ads?_.*\\.(jpg|png|gif|mp4|webp)$", RegexOption.IGNORE_CASE)
        )
        private val AD_PATH_PATTERN = Regex(
            "(?:^|/)(?:adcache|adcaches|advertising|ads?|ad_data|ads_data|ad_images|ad_videos|ad_logs|ads_cache|advertising_cache|ad_sdk|ads_sdk|ad_resources|ads_resources|ad_assets|ads_assets)(?:/|$)",
            RegexOption.IGNORE_CASE
        )
        private val AD_DIRECTORY_NAME_PATTERN = Regex(
            "(?:^|[._-])(?:adcache|adcaches|advertising|ads?|ad_data|ads_data|ad_images|ad_videos|ad_logs|ads_cache|advertising_cache|ad_sdk|ads_sdk|ad_resources|ads_resources|ad_assets|ads_assets)(?:$|[._-])",
            RegexOption.IGNORE_CASE
        )
        private val AD_SDK_NAME_PATTERN = Regex(
            "(?:^|[._-])(admob|mopub|facebookad|unityad|adsense|gad|iad|adcolony|vungle|chartboost|ironsource|applovin|tapjoy|adwhirl|flurryad|amazonad|heyzap|inmobi|revmob|startapp|leadbolt|millennial|burstly|supersonic|ogury)(?:$|[._-])",
            RegexOption.IGNORE_CASE
        )
        private val AD_DIRECTORY_TOKEN_PATTERN = Regex(
            "(?:^|[._-])ads?(?:$|[._-])",
            RegexOption.IGNORE_CASE
        )

        private val HIDDEN_DIR_PATTERN = Regex("^\\..*")

        private val SYSTEM_DIR_PATTERNS = setOf(
            "/system", "/android", "/lost+found", "/preload", "/vendor", "/mnt",
            "/proc", "/sys", "/acct", "/dev", "/config", "/oem", "/firmware", "/cache"
        )

        private val SYSTEM_APK_PATH_PATTERN = Regex(
            "(?:^|/)(?:system|preload|system_app|priv-app|vendor|product)(?:/|$)",
            RegexOption.IGNORE_CASE
        )
    }

    // 内部枚举，用于分类
    internal enum class JunkFileClassification {
        EXPIRED_APK,
        ADVERTISEMENT,
        RESIDUAL,
        TEMPORARY,
        NONE
    }

    // 内部数据类，用于传递候选信息
    internal data class JunkScanCandidate(
        val name: String,
        val path: String,
        val size: Long,
        val lastModified: Long,
        val isDirectory: Boolean
    )

    // 分类器纯函数，便于单元测试
    internal fun classifyFileForTest(
        name: String,
        path: String,
        size: Long,
        lastModified: Long
    ): JunkFileClassification = classifyFileMetadata(name, path, size, lastModified)

    internal fun classifyCandidatesForTest(
        candidates: List<JunkScanCandidate>,
        deadlineReached: () -> Boolean = { false }
    ): Map<JunkFileClassification, List<JunkScanCandidate>> {
        val accumulator = CandidateAccumulator(MAX_FILES_PER_CATEGORY)
        val selectedDirectories = mutableListOf<String>()
        for (candidate in candidates) {
            if (deadlineReached()) break
            val normalizedPath = normalizePath(candidate.path)
            if (selectedDirectories.any { normalizedPath.startsWith("$it/") }) continue
            val classification = classifyCandidate(candidate)
            if (classification == JunkFileClassification.NONE) continue
            if (accumulator.add(classification, candidate) && candidate.isDirectory) {
                selectedDirectories.add(normalizedPath)
            }
        }
        return accumulator.snapshot()
    }

    // 分类单个候选（文件或目录）
    private fun classifyCandidate(candidate: JunkScanCandidate): JunkFileClassification {
        if (!candidate.isDirectory) {
            return classifyFileMetadata(candidate.name, candidate.path, candidate.size, candidate.lastModified)
        }
        if (candidate.size < MIN_FILE_SIZE) return JunkFileClassification.NONE
        val name = candidate.name.lowercase()
        val path = normalizePath(candidate.path)
        val apkDirectory = name.contains("apk") &&
                (name.contains("cache") || name.contains("temp") || name.contains("download"))
        if (apkDirectory) return JunkFileClassification.EXPIRED_APK
        if (AD_PATH_PATTERN.containsMatchIn(path) ||
            AD_DIRECTORY_NAME_PATTERN.containsMatchIn(name) ||
            AD_DIRECTORY_TOKEN_PATTERN.containsMatchIn(name) ||
            AD_SDK_NAME_PATTERN.containsMatchIn(name)) {
            return JunkFileClassification.ADVERTISEMENT
        }
        if (RESIDUAL_PATTERNS.any(name::contains)) return JunkFileClassification.RESIDUAL
        return JunkFileClassification.NONE
    }

    private fun normalizePath(path: String): String = path.replace('\\', '/').lowercase().trimEnd('/')

    // 文件元数据分类
    private fun classifyFileMetadata(
        name: String,
        path: String,
        size: Long,
        lastModified: Long
    ): JunkFileClassification {
        if (size < MIN_FILE_SIZE) return JunkFileClassification.NONE

        val normalizedPath = path.replace('\\', '/').lowercase()
        val normalizedName = name.lowercase()

        // APK 优先级最高：只要是用户存储的非系统 APK 即视为过期 APK 垃圾
        if (normalizedName.endsWith(".apk")) {
            return if (isSystemApkPath(normalizedPath)) JunkFileClassification.NONE
            else JunkFileClassification.EXPIRED_APK
        }

        // 广告文件
        val isAdPath = AD_PATH_PATTERN.containsMatchIn(normalizedPath)
        val isAdName = AD_FILE_REGEX_PATTERNS.any { it.matches(normalizedName) } ||
                AD_SDK_NAME_PATTERN.containsMatchIn(normalizedName)
        if (isAdPath || isAdName) return JunkFileClassification.ADVERTISEMENT

        // 残留文件（备份/垃圾箱等）
        if (listOf("backup", "trash", "trashes").any(normalizedName::contains)) {
            return JunkFileClassification.RESIDUAL
        }
        // 临时文件
        val extension = normalizedName.substringAfterLast('.', "")
        if (extension in TEMP_EXTENSIONS || normalizedName.startsWith("temp_") ||
            normalizedName.startsWith("tmp_")) {
            return JunkFileClassification.TEMPORARY
        }
        // 其他残留
        if (listOf("cache", "temp", "log", "backup", "trash", "trashes")
                .any(normalizedName::contains)) {
            return JunkFileClassification.RESIDUAL
        }
        return JunkFileClassification.NONE
    }

    private fun isSystemApkPath(path: String): Boolean =
        path.startsWith("/system/") ||
                path.contains("/preload/") ||
                path.contains("/system_app/") ||
                path.contains("/priv-app/") ||
                path.startsWith("/vendor/") ||
                path.startsWith("/product/")

    // 候选累加器，处理去重和数量限制
    private class CandidateAccumulator(private val maxPerCategory: Int) {
        private val selectedPaths = HashSet<String>()
        private val results = JunkFileClassification.values()
            .filter { it != JunkFileClassification.NONE }
            .associateWith { LinkedHashMap<String, JunkScanCandidate>() }

        fun add(classification: JunkFileClassification, candidate: JunkScanCandidate): Boolean {
            val category = results[classification] ?: return false
            val normalizedPath = candidate.path.replace('\\', '/').lowercase().trimEnd('/')
            if (normalizedPath in selectedPaths) return false

            val descendants = if (candidate.isDirectory) {
                val descendantPrefix = "$normalizedPath/"
                selectedPaths.filterTo(HashSet()) { it.startsWith(descendantPrefix) }
            } else {
                emptySet()
            }
            val targetDescendantCount = descendants.count(category::containsKey)
            if (category.size - targetDescendantCount >= maxPerCategory) return false

            if (descendants.isNotEmpty()) {
                results.values.forEach { selected ->
                    descendants.forEach(selected::remove)
                }
                selectedPaths.removeAll(descendants)
            }
            selectedPaths.add(normalizedPath)
            category[normalizedPath] = candidate
            return true
        }

        fun snapshot(): Map<JunkFileClassification, List<JunkScanCandidate>> =
            results.mapValues { (_, candidates) -> candidates.values.toList() }
    }

    /**
     * 执行扫描，返回扫描结果。
     */
    suspend fun scanJunkFiles(): Result<MutableList<JunkMotherBean>> = withContext(Dispatchers.IO) {
        if (!isScanning.compareAndSet(false, true)) {
            return@withContext Result.failure(IllegalStateException("Scan already in progress"))
        }
        try {
            resetScanState()
            Log.d(TAG, "Starting junk file scan with categories: ${junkMotherBeans.size}")

            val accumulator = CandidateAccumulator(MAX_FILES_PER_CATEGORY)
            val deadlineNanos = System.nanoTime() + 20.seconds.inWholeNanoseconds
            val roots = distinctScanRoots(HighVersionDirectoryHelper.getPrioritizedDirectories(context))

            roots.forEach { root ->
                if (!canContinue(deadlineNanos)) return@forEach
                if (root.exists() && root.isDirectory && root.canRead() && !isSystemDirectory(root)) {
                    scanDirectoryOnce(root, 0, deadlineNanos, accumulator)
                }
            }

            writeScanResults(accumulator.snapshot())
            Log.d(TAG, "Scan completed, total files found: ${scannedFilesCount.get()}")
            Result.success(junkMotherBeans)
        } catch (e: Exception) {
            Log.e(TAG, "Scan failed", e)
            Result.failure(e)
        } finally {
            isScanning.set(false)
        }
    }

    private fun scanDirectoryOnce(
        directory: File,
        depth: Int,
        deadlineNanos: Long,
        accumulator: CandidateAccumulator
    ): Long {
        if (depth >= MAX_SCAN_DEPTH || !canContinue(deadlineNanos)) return 0L
        val children = try {
            directory.listFiles()
        } catch (e: SecurityException) {
            Log.w(TAG, "No permission to access directory: ${directory.absolutePath}")
            null
        } ?: return 0L

        var totalSize = 0L
        for (child in children) {
            if (!canContinue(deadlineNanos)) break
            try {
                if (child.isDirectory) {
                    // 修复：精确排除应用私有目录，不再误杀公共 cache/files 目录
                    if (!child.canRead() || isSystemDirectory(child) || isAppDataDirectory(child)) continue
                    val probe = child.toCandidate(MIN_FILE_SIZE)
                    val directoryClassification = classifyCandidate(probe)
                    if (directoryClassification != JunkFileClassification.NONE) {
                        val size = calculateDirectorySizeOnce(child, depth + 1, deadlineNanos)
                        totalSize += size
                        if (size >= MIN_FILE_SIZE && accumulator.add(
                                directoryClassification,
                                child.toCandidate(size)
                            )) {
                            scannedFilesCount.incrementAndGet()
                        }
                    } else {
                        totalSize += scanDirectoryOnce(child, depth + 1, deadlineNanos, accumulator)
                    }
                } else if (child.isFile) {
                    val size = child.length()
                    totalSize += size
                    val candidate = child.toCandidate(size)
                    val classification = classifyCandidate(candidate)
                    if (classification != JunkFileClassification.NONE &&
                        accumulator.add(classification, candidate)) {
                        scannedFilesCount.incrementAndGet()
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error processing file: ${child.absolutePath}", e)
            }
        }
        return totalSize
    }

    private fun calculateDirectorySizeOnce(
        directory: File,
        depth: Int,
        deadlineNanos: Long
    ): Long {
        if (depth >= MAX_SCAN_DEPTH || !canContinue(deadlineNanos)) return 0L
        val children = try {
            directory.listFiles()
        } catch (_: SecurityException) {
            null
        } ?: return 0L
        var total = 0L
        for (child in children) {
            if (!canContinue(deadlineNanos)) break
            total += if (child.isFile) child.length() else {
                calculateDirectorySizeOnce(child, depth + 1, deadlineNanos)
            }
        }
        return total
    }

    private fun File.toCandidate(knownSize: Long) = JunkScanCandidate(
        name = name,
        path = absolutePath,
        size = knownSize,
        lastModified = lastModified(),
        isDirectory = isDirectory
    )

    private fun canContinue(deadlineNanos: Long): Boolean =
        isScanning.get() && System.nanoTime() < deadlineNanos

    /**
     * 去除重复的扫描根目录，避免重复扫描。
     */
    private fun distinctScanRoots(roots: List<File>): List<File> {
        val selected = mutableListOf<File>()
        roots.asSequence()
            .filter { it.exists() && it.isDirectory }
            .distinctBy { it.absolutePath.replace('\\', '/').lowercase().trimEnd('/') }
            .sortedBy { it.absolutePath.length }
            .forEach { candidate ->
                val path = candidate.absolutePath.replace('\\', '/').lowercase().trimEnd('/')
                val nested = selected.any { root ->
                    val rootPath = root.absolutePath.replace('\\', '/').lowercase().trimEnd('/')
                    path.startsWith("$rootPath/")
                }
                if (!nested) selected.add(candidate)
            }
        return selected
    }

    private fun writeScanResults(results: Map<JunkFileClassification, List<JunkScanCandidate>>) {
        val categoryOrder = listOf(
            JunkFileClassification.EXPIRED_APK,
            JunkFileClassification.RESIDUAL,
            JunkFileClassification.ADVERTISEMENT,
            JunkFileClassification.TEMPORARY
        )
        categoryOrder.forEachIndexed { index, classification ->
            junkMotherBeans.getOrNull(index)?.apply {
                junkChildrenItems.clear()
                junkChildrenItems.addAll(results[classification].orEmpty().map { candidate ->
                    JunkChildBean(candidate.name, candidate.path, candidate.size)
                })
                size = junkChildrenItems.sumOf { it.size }
            }
        }
    }

    private fun isSystemDirectory(dir: File): Boolean {
        if (isHiddenDirectory(dir)) return true
        val path = dir.absolutePath
        if (path.length < 3) return false
        val lowerPath = path.lowercase()
        return isSystemPath(lowerPath) || isSpecialAndroidDirectory(lowerPath)
    }

    private fun isHiddenDirectory(dir: File): Boolean =
        HIDDEN_DIR_PATTERN.matches(dir.name) ||
                dir.name.equals("lost+found", ignoreCase = true) ||
                dir.name.startsWith(".")

    private fun isSystemPath(lowerPath: String): Boolean =
        SYSTEM_DIR_PATTERNS.any { systemDir ->
            lowerPath == systemDir ||
                    lowerPath.startsWith("$systemDir/") ||
                    (systemDir == "/android" && lowerPath.contains("/android/"))
        }

    private fun isSpecialAndroidDirectory(lowerPath: String): Boolean {
        val androidIndex = lowerPath.indexOf("/android/")
        if (androidIndex == -1) return false
        val afterAndroid = lowerPath.substring(androidIndex + 9)
        return !afterAndroid.startsWith("data/") && !afterAndroid.startsWith("data")
    }

    /**
     * 精确判断是否为应用私有数据目录，避免误杀公共目录。
     * 只排除明确的 Android 应用私有目录和系统数据目录。
     */
    private fun isAppDataDirectory(dir: File): Boolean {
        val path = dir.absolutePath.lowercase()
        return path.contains("/android/data/") ||
                path.contains("/android/obb/") ||
                path.startsWith("/data/data/") ||
                path.startsWith("/data/user/")
    }

    private fun resetScanState() {
        scannedFilesCount.set(0)
    }

    fun cancelScan() {
        if (isScanning.compareAndSet(true, false)) {
            scanScope.coroutineContext.cancelChildren()
            Log.d(TAG, "Scan cancelled")
        }
    }

    fun isScanning(): Boolean = isScanning.get()

    fun getScannedFilesCount(): Int = scannedFilesCount.get()

    fun destroy() {
        cancelScan()
        scanScope.cancel()
    }
}