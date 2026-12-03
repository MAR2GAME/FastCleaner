package com.fastcleaner.storagemanager.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.fastcleaner.storagemanager.base.viewmodel.BaseViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class QuickScanVirusViewModel (application: Application) : BaseViewModel(application) {

    var isAdbCheck = MutableLiveData<Boolean>()

    suspend fun privacyJob(): Boolean = withContext(Dispatchers.Default) {
        val context = getApplication<Application>()
        val adbEnabled = readAdbEnabled(context)
        if (!adbEnabled) return@withContext false

        val intent = Intent("android.settings.APPLICATION_DEVELOPMENT_SETTINGS")
        val canResolve = intent.resolveActivityInfo(context.packageManager, 0) != null
        adbEnabled && canResolve
    }

    private fun readAdbEnabled(context: Context): Boolean {
        return try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        } catch (e: Exception) {
            Settings.Secure.getInt(context.contentResolver, Settings.Secure.ADB_ENABLED, 0) == 1
        }
    }


    fun checkAdb() {
        viewModelScope.launch {
            val isAdbRisk = privacyJob()
            // 根据结果更新 UI
            isAdbCheck.value = isAdbRisk
        }
    }
}