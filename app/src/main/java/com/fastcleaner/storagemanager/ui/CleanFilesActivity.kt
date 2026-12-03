package com.fastcleaner.storagemanager.ui

import android.annotation.SuppressLint
import android.content.ContentUris
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.base.command.readyGoThenKill
import com.fastcleaner.storagemanager.base.config.AppConfig
import com.fastcleaner.storagemanager.bean.CleanFilesBean
import com.fastcleaner.storagemanager.bean.CleanLargeFileBean
import com.fastcleaner.storagemanager.bean.JunkMotherBean
import com.fastcleaner.storagemanager.bean.LargeFile
import com.fastcleaner.storagemanager.bean.Screenshot
import com.fastcleaner.storagemanager.bean.ScreenshotEvent
import com.fastcleaner.storagemanager.databinding.ActivityCleanFilesBinding
import com.fastcleaner.storagemanager.utils.JunkFileDeleter
import com.fastcleaner.storagemanager.utils.SizeUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode
import java.io.File

class CleanFilesActivity : BaseViewActivity<ActivityCleanFilesBinding>() {

    var size: Long = 0
    var junkMotherBeans = mutableListOf<JunkMotherBean>()
    var largeFileBeans = mutableListOf<LargeFile>()
    var screenshots = mutableListOf<Screenshot>()
    var tag: String? = null
    var key = ""
    var toFinished: Boolean = false

    override fun initializeActivity() {
        super.initializeActivity()
        EventBus.getDefault().register(this)
        binding.ivClean.setImageAssetsFolder("images/")
               binding.ivClean.setAnimation(R.raw.junk)
        val bundle = intent.extras
        tag = bundle?.getString(AppConfig.NEXT_TAG)
        onBackPressedDispatcher.addCallback(this,object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {

            }
        })
    }





    @Subscribe(sticky = true, threadMode = ThreadMode.MAIN)
    fun onMessageEvent(cleanFilesBean: CleanFilesBean) {
        // 处理事件（在主线程执行）
        size = cleanFilesBean.size
        junkMotherBeans.addAll(cleanFilesBean.groups)
        binding.tvCleanSize.text = "" + SizeUtil.formatSize(size)
        startCleanup()
        EventBus.getDefault().removeStickyEvent(cleanFilesBean)
    }

    @Subscribe(sticky = true, threadMode = ThreadMode.MAIN)
    fun onMessageEvent(cleanLargeFileBean: CleanLargeFileBean) {
        // 处理事件（在主线程执行）
        size = cleanLargeFileBean.size
        largeFileBeans.addAll(cleanLargeFileBean.groups)
        binding.tvCleanSize.text = "" + SizeUtil.formatSize(size)
        startCleanup()
        EventBus.getDefault().removeStickyEvent(cleanLargeFileBean)
    }

    @Subscribe(sticky = true, threadMode = ThreadMode.MAIN)
    fun onMessageEvent(event: ScreenshotEvent) {
        // 处理事件（在主线程执行）
        size = event.totalSize
        screenshots.addAll(event.data)
        binding.tvCleanSize.text = "" + SizeUtil.formatSize(size)
        startCleanup()
        EventBus.getDefault().removeStickyEvent(event)

    }


    // 开始清理
    @SuppressLint("UseCompatLoadingForDrawables")
    private fun startCleanup() {
        lifecycleScope.launch {
            delay(1500)
            try {
                // 执行清理操作
                withContext(Dispatchers.IO) {
                    deleteJunkFiles { remainingSize ->
                        // 在主线程更新UI
                        launch(Dispatchers.Main) {
                            if (remainingSize > 0) {
                                binding.tvCleanSize.text = "" + SizeUtil.formatSize(remainingSize)
                            } else {
                                binding.tvCleanSize.text = "0KB"
                                if (!toFinished) {
                                    toFinished = true
                                    readyGoThenKill(FinishedActivity::class.java, intent.extras)
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {

            }
        }
    }

    // 删除垃圾文件
    private suspend fun deleteJunkFiles(onProgress: (Long) -> Unit) {
        val totalSize = size
        var remainingSize = totalSize
        // 模拟逐步清理过程
        val chunkSize = totalSize / 20 // 分为20个步骤
        repeat(20) {
            // 检查是否取消
            // 模拟删除一部分文件
            remainingSize -= chunkSize
            onProgress(remainingSize.coerceAtLeast(0))
            // 模拟删除操作的延迟
            delay(100)
        }
        // 实际删除文件
        try {
            when (tag) {
                getString(R.string.remove_junk) -> {
                    // 清理缓存
                    for (junkMotherBean in junkMotherBeans) {
                        if (junkMotherBean.isChecked && junkMotherBean.size > 0) {
                            for (junkChildBean in junkMotherBean.junkChildrenItems) {
                                val path = junkChildBean.path ?: continue
                                JunkFileDeleter.delete(File(path))
                            }
                        }
                    }
                }

                getString(R.string.screenshot_manager) -> {
                    screenshots.forEach { file ->
                        try {
                            val fileObj = File(file.path)
                            if (fileObj.exists()) {
                                fileObj.delete()
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                // 使用MediaStore删除
                                val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                                    .buildUpon()
                                    .appendPath(file.id.toString())
                                    .build()
                                contentResolver.delete(uri, null, null)
                            }
                        } catch (e: Exception) {
                        }
                    }
                }

                else->{
                    largeFileBeans.forEach { file ->
                        try {
                            val fileObj = File(file.path)
                            if (fileObj.exists()) {
                                fileObj.delete()
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                // 使用MediaStore删除
                                val uri = ContentUris.withAppendedId(
                                    MediaStore.Files.getContentUri("external"),
                                    file.id
                                )
                                contentResolver.delete(uri, null, null)
                            }
                        } catch (e: Exception) {

                        }
                    }
                }

            }
            // 确保进度显示为100%
            onProgress(0)
        } catch (e: Exception) {
            // throw e
        }
    }


    override fun onDestroy() {
        super.onDestroy()
        binding.ivClean.cancelAnimation()
        binding.ivClean.clearAnimation()
        EventBus.getDefault().unregister(this)

    }






}