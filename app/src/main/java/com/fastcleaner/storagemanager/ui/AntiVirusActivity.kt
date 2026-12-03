package com.fastcleaner.storagemanager.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.text.TextUtils
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.databinding.DataBindingUtil.setContentView
import androidx.lifecycle.lifecycleScope
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.advertise.AdAreaKeys
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator.showInterstitial
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.base.command.REQUEST_CODE_MANAGE_STORAGE
import com.fastcleaner.storagemanager.base.command.REQUEST_CODE_STORAGE_PERMISSION
import com.fastcleaner.storagemanager.base.command.checkAndRequestPermissions
import com.fastcleaner.storagemanager.base.command.hasStoragePermission
import com.fastcleaner.storagemanager.base.command.log
import com.fastcleaner.storagemanager.base.command.readyGo
import com.fastcleaner.storagemanager.base.command.readyGoThenKill
import com.fastcleaner.storagemanager.base.config.AppConfig
import com.fastcleaner.storagemanager.bean.ToScanEvent
import com.fastcleaner.storagemanager.databinding.ActivityAntiVirusBinding
import com.fastcleaner.storagemanager.view.RequestPermissionDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.greenrobot.eventbus.EventBus

class AntiVirusActivity : BaseViewActivity<ActivityAntiVirusBinding>() {
    private var requestPermissionDialog: RequestPermissionDialog? = null


    override fun initializeActivity() {
        super.initializeActivity()
        setupBackPressHandler()
        val details=intent.extras?.getString("details")
        val referrer_name=intent.extras?.getString("referrer_name")
        if(!TextUtils.isEmpty( details)){
            log("enter_corefeatures_page",mapOf("details" to details!! ,"referrer_name" to referrer_name!!))
        }

        binding.ivBack.setOnClickListener {
            onBack()
        }
        binding.btQuickScan.setOnClickListener {
            readyGo(QuickScanVirusActivity::class.java)
        }

        binding.btDeepScan.setOnClickListener {
            toDeepScanVirusActivity()
        }



    }

    private fun setupBackPressHandler() {
        onBackPressedDispatcher.addCallback(this,object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                onBack()
            }
        })
    }

    fun onBack(){
        showInterstitial(
            this,
            AdAreaKeys.Interstitial.RETURN_FROM_VIRUS_ADV
        ){
            readyGoThenKill(MainActivity::class.java)
        }
    }


    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQUEST_CODE_MANAGE_STORAGE -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
                    onGetStoragePermission()
                }
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            REQUEST_CODE_STORAGE_PERMISSION -> handleStoragePermissionResult(grantResults)
        }
    }

    private fun handleStoragePermissionResult(grantResults: IntArray) {
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            onGetStoragePermission()
        }
    }


    fun onGetStoragePermission() {
        lifecycleScope.launch {
            delay(100)
            readyGo(DeepScanVirusActivity::class.java)
        }
    }


    private fun showStoragePermissionDialog(tag: String, onPermissionGranted: () -> Unit) {
        if (requestPermissionDialog == null) {
            requestPermissionDialog = RequestPermissionDialog(this).apply {
                setmOnClickListener(object : RequestPermissionDialog.onClickListener {
                    override fun onAllow() {
                        checkAndRequestPermissions(Manifest.permission.READ_EXTERNAL_STORAGE) {
                            onPermissionGranted()
                        }
                    }
                })
            }
        }
        requestPermissionDialog!!.toShow()
    }


    fun toDeepScanVirusActivity() {
        if (!hasStoragePermission()) {
            showStoragePermissionDialog(getString(R.string.anti_virus)) {
                lifecycleScope.launch {
                    delay(200)
                    readyGo(TransparentActivity::class.java)
                }
            }
        } else {
            readyGo(DeepScanVirusActivity::class.java)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        requestPermissionDialog?.release()
        requestPermissionDialog=null
    }



}