package com.fastcleaner.storagemanager.ui

import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.databinding.DataBindingUtil.setContentView
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.advertise.AdAreaKeys
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator.showInterstitial
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.base.command.getFunctionBundle
import com.fastcleaner.storagemanager.base.command.hasStoragePermission
import com.fastcleaner.storagemanager.base.command.readyGoThenKill
import com.fastcleaner.storagemanager.base.command.safeClick
import com.fastcleaner.storagemanager.databinding.ActivityUninstallHintBinding
import kotlin.jvm.java

class UninstallHintActivity : BaseViewActivity<ActivityUninstallHintBinding>() {




    override fun initializeActivity() {
        super.initializeActivity()
        setupBackPressHandler()
        setupClickListeners()

    }

    private fun setupClickListeners() {
        with(binding) {
            ivBack.setOnClickListener { handleBackAction() }
            rlClean.safeClick { handleCleanClick() }
            rlDiscover.safeClick { handleBackAction() }
            btnCancle.safeClick { handleBackAction() }
            tvUninstall.safeClick { handleUninstallClick() }
        }
    }


    private fun handleUninstallClick() {
        AdvertisePageMediator.showUninstallFirstInterstitial(this) {
            readyGoThenKill(SubmitMessageActivity::class.java)
        }
    }



    private fun handleCleanClick() {
        if (hasStoragePermission()) {
            showInterstitial(
                this,
                AdAreaKeys.Interstitial.ENTER_JUNK_CLEAN

            ) {
                readyGoThenKill(ScanJunkActivity::class.java,getFunctionBundle("junkClean","homepage"))
            }
        } else {
            handleBackAction()
        }
    }




    private fun setupBackPressHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBackAction()
            }
        })
    }

    private fun handleBackAction() {
        readyGoThenKill(MainActivity::class.java)
    }



}