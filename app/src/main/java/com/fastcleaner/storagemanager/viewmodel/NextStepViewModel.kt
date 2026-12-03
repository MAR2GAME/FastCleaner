package com.fastcleaner.storagemanager.viewmodel

import android.app.Application
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.base.viewmodel.BaseViewModel
import com.fastcleaner.storagemanager.bean.NextConfig


import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.let
import kotlin.ranges.downTo
import kotlin.to

class NextStepViewModel(application: Application) : BaseViewModel(application) {

    private val _configuration = MutableLiveData<NextConfig?>()
    val configuration: LiveData<NextConfig?> get() = _configuration

    private val _counterText = MutableLiveData<String>()
    val counterText: LiveData<String> get() = _counterText

    private val _shouldNavigateToFinished = MutableLiveData<Boolean>()
    val shouldNavigateToFinished: LiveData<Boolean> get() = _shouldNavigateToFinished

    var isToFinished = false
    private var counterJob: Job? = null

    private val configMap by lazy {
        mapOf(
            application.getString(R.string.process_manager) to NextConfig(
                animationRes = R.raw.process_scan,
                needCounter = true
            ),
            application.getString(R.string.battery_info) to NextConfig(
                animationRes = R.raw.bte,
                needCounter = false
            ),
//            application.getString(R.string.screenshot_manager) to NextConfig(
//                backgroundColor = R.color.large_scan_bg,
//                animationRes = R.raw.docclean,
//                needCounter = false
//            ),
//            application.getString(R.string.large_file_cleaner) to createLargeFileConfig(),
//            application.getString(R.string.images) to createLargeFileConfig(),
//            application.getString(R.string.video) to createLargeFileConfig(),
//            application.getString(R.string.audio) to createLargeFileConfig(),
//            application.getString(R.string.apk) to createLargeFileConfig()

        )
    }

    fun setupConfiguration(tag: String?) {
        _configuration.value = tag?.let { configMap[it] }
    }

    fun handleAnimationEnd() {
        if (!isToFinished) {
            _shouldNavigateToFinished.value = true
        }
    }
    fun startCounterAnimation() {
        counterJob?.cancel()
        counterJob = viewModelScope.launch {
            for (i in 100 downTo 0) {
                _counterText.value = "$i%"
                delay(COUNTER_ANIMATION_DELAY)
            }
        }
    }
    override fun onCleared() {
        cleanupResources()
        super.onCleared()
    }
    fun cleanupResources() {
        counterJob?.cancel()
        counterJob = null
    }
//
//    private fun createLargeFileConfig() = NextConfig(
//    animationRes = R.raw.docclean,
//    needCounter = false
//)

    companion object {
        private const val COUNTER_ANIMATION_DELAY = 30L
    }
}
