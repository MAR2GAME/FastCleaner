package com.fastcleaner.storagemanager.viewmodel

import android.app.Application
import android.content.ContentResolver
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.application
import androidx.lifecycle.viewModelScope
import com.fastcleaner.storagemanager.utils.FileScanner
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.base.viewmodel.BaseViewModel
import com.fastcleaner.storagemanager.bean.LargeFile
import com.fastcleaner.storagemanager.bean.RunningAppInfo
import com.fastcleaner.storagemanager.bean.ScreenshotsData
import com.fastcleaner.storagemanager.utils.BackgroundAppsProvider
import com.fastcleaner.storagemanager.utils.FileManagerCategory
import com.fastcleaner.storagemanager.utils.ScreenshotRepository


import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LoadingViewModel(application: Application) : BaseViewModel(application) {

    val runningAppInfo = MutableLiveData<List<RunningAppInfo>>()
    var largeFilesData = MutableLiveData<FileScanner.ScanResult>()
    var screenshotData = MutableLiveData<ScreenshotsData>()


    fun loadRunningApps() {
        viewModelScope.launch {
            try {
                val runningApps = withContext(Dispatchers.IO) {
                    BackgroundAppsProvider(application).getRunningApps()
                }
                runningAppInfo.value = runningApps
            } catch (_: Exception) {
                runningAppInfo.value = mutableListOf()
            }
        }
    }

    fun startScanFiles(contentResolver: ContentResolver, tag: String?) {
        viewModelScope.launch {
            try {
                val category = FileManagerCategory.fromTag(application, tag)
                val scanResult = FileScanner(
                    contentResolver,
                    application.getString(R.string.unknown)
                ).scanFiles(category)
                largeFilesData.value = scanResult
            } catch (_: Exception) {
                largeFilesData.value = FileScanner.ScanResult(emptyList<LargeFile>(),0)
            }
        }
    }

    fun getScreenshotData() {
        viewModelScope.launch {
            try {
                val screenshotRepository = ScreenshotRepository(application)
                val screenshots = screenshotRepository.loadScreenshots()
                val totalSize = screenshotRepository.totalSize
                screenshotData.value = ScreenshotsData(screenshots, totalSize)
            } catch (_: Exception) {
                screenshotData.value = ScreenshotsData(emptyList(), 0)
            }
        }
    }
}
