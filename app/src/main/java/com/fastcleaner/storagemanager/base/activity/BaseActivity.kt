package com.fastcleaner.storagemanager.base.activity


import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator
import com.fastcleaner.storagemanager.advertise.AdvertiseUserAttributes
import com.fastcleaner.storagemanager.base.command.checkNotificationPermission
import com.fastcleaner.storagemanager.base.command.hasStoragePermission
import com.fastcleaner.storagemanager.utils.ActivityManagerUtils
import com.fastcleaner.storagemanager.view.ProgressDialog


open class BaseActivity : AppCompatActivity() {


    var progressDialog: ProgressDialog? = null

    fun handleLoadingState(showLoading: Boolean) {
        if (progressDialog == null) {
            progressDialog = ProgressDialog(this)
        }
        if (showLoading) {
            progressDialog?.showProgress()
        } else {
            progressDialog?.hideProgress()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ActivityManagerUtils.addActivity(this)
    }

    override fun onResume() {
        super.onResume()
        AdvertisePageMediator.updateForegroundHostState(this, isResumed = true)
    }

    override fun onPause() {
        AdvertisePageMediator.updateForegroundHostState(this, isResumed = false)
        super.onPause()
    }

    override fun onDestroy() {
        progressDialog?.hideProgress()
        progressDialog = null
        AdvertiseUserAttributes.setUser(
            mapOf("has_notification_permission" to checkNotificationPermission(this)),
            "user_set",
        )
        AdvertiseUserAttributes.setUser(
            mapOf("has_allfile_permission" to hasStoragePermission()),
            "user_set",
        )
        ActivityManagerUtils.removeActivity(this)
        super.onDestroy()
    }

}
