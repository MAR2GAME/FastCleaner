package com.fastcleaner.storagemanager.ui

import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.databinding.DataBindingUtil.setContentView
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.base.command.openAppSettings
import com.fastcleaner.storagemanager.base.command.readyGoThenKill
import com.fastcleaner.storagemanager.base.command.safeClick
import com.fastcleaner.storagemanager.databinding.ActivityUninstallBinding

class UninstallActivity : BaseViewActivity<ActivityUninstallBinding>() {

    private lateinit var backPressCallback: OnBackPressedCallback

    override fun onDestroy() {
        super.onDestroy()
        // 可选：移除回调防止内存泄漏
        backPressCallback.remove()
    }

    private fun setupBackPressHandler() {
        backPressCallback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                navigateBack()
            }
        }
        onBackPressedDispatcher.addCallback(this, backPressCallback)
    }

    private fun navigateBack() {
        readyGoThenKill(MainActivity::class.java)
    }


    private fun setupClickListeners() {
        binding.apply {
            // 返回操作（两种方式）
            ivBack.setOnClickListener { navigateBack() }
            btnCancle.setOnClickListener { navigateBack() }
            // 卸载操作
            tvUninstall.safeClick { openAppSettings(this@UninstallActivity, packageName) }
        }
    }




    override fun initializeActivity() {
        super.initializeActivity()
        setupBackPressHandler()
        setupClickListeners()
    }

}