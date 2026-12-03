package com.fastcleaner.storagemanager.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.SpannableString
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.mar2sdk.core.Core
import com.mar2sdk.core.ad.ConsentFlow
import com.mar2sdk.core.common.UserInfo
import com.fastcleaner.storagemanager.advertise.CommercialNotificationRouter
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator
import com.fastcleaner.storagemanager.advertise.AdvertiseUserAttributes
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.base.command.getDetailCurrentTime
import com.fastcleaner.storagemanager.base.command.getFunctionBundle
import com.fastcleaner.storagemanager.base.command.hasStoragePermission
import com.fastcleaner.storagemanager.base.command.isNetworkAvailable
import com.fastcleaner.storagemanager.base.command.log
import com.fastcleaner.storagemanager.base.command.readyGoThenKill
import com.fastcleaner.storagemanager.base.config.AppConfig
import com.fastcleaner.storagemanager.base.config.AppConfig.PARAM_SCENE
import com.fastcleaner.storagemanager.base.config.AppConfig.PRIVACY_URL
import com.fastcleaner.storagemanager.base.config.AppConfig.TERMS_URL
import com.fastcleaner.storagemanager.databinding.ActivitySplashBinding
import com.fastcleaner.storagemanager.utils.AppPrefsUtils
import com.fastcleaner.storagemanager.utils.NotificationBarStore
import com.fastcleaner.storagemanager.utils.SdkInitUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

@SuppressLint("CustomSplashScreen")
class SplashActivity : BaseViewActivity<ActivitySplashBinding>() {
    companion object {
        private const val PROGRESS_UPDATE_INTERVAL = 16L
        private const val PROGRESS_SCALE = 100
        private const val TOTAL_PROGRESS = 100 * PROGRESS_SCALE
        private const val PREPARATION_PROGRESS_MAX = 99 * PROGRESS_SCALE
        private const val VISUAL_PROGRESS_TARGET = 90 * PROGRESS_SCALE
        private const val FINAL_PROGRESS_DURATION_MS = 500L
        private const val PROGRESS_ANIMATION_FRAME_MS = 16L
        private const val CONSENT_PREPARATION_TIMEOUT_MS = 30_000L
        private const val SPLASH_CONSENT_FORM_TIMEOUT_MS = 30_000L
        private const val STARTUP_PROGRESS_DURATION_MS = 4_000L
        private const val WAITING_PROGRESS_DURATION_MS = 8_000L
        private const val OPEN_AD_LOAD_WAIT_TIMEOUT_MS = 10_000L
        private const val OPEN_AD_OFFLINE_LOAD_WAIT_TIMEOUT_MS = 2_500L
        private const val OPEN_AD_FOREGROUND_WAIT_TIMEOUT_MS = 6_000L
        private const val NOTIFICATION_PERMISSION_WAIT_TIMEOUT_MS = 5_000L
        private const val OPEN_AD_SHOW_TIMEOUT_MS = 30_000L
        private const val REQUEST_CODE_POST_NOTIFICATIONS = 1001
        private const val APP_SHORTCUTS_REFERRER = "app_shortcuts"
        private const val OPEN_REFERRER = "open"

        const val APP_OPEN_FROM_SHORTCUT = "shortcut"
    }

    private var progressJob: Job? = null
    private var startupJob: Job? = null
    private var preloadOpenAdJob: Job? = null
    private var currentProgress = 0
    private var progressStartTime = 0L
    private var hasStartedConsentInit = false
    private var hasContinuedToNextStep = false
    private var hasReturnedFromBackgroundDuringSplash = false
    private var foregroundOpenAdDisabledForSplash = false
    private var isShowingLaunchOpenAd = false
    private var isWaitingForNotificationPermission = false
    private var isShowingSplashConsent = false

    private var scene: String = ""
    private var startTime: Long = 0L



    private val notificationPermissionFinished = CompletableDeferred<Unit>()
    private val consentInitFinished = CompletableDeferred<Boolean>()
    private var consentFlow: ConsentFlow? = null
    private var consentFormFinished: CompletableDeferred<Unit>? = null

    private var startElapsedRealtime: Long = 0L
    override fun initializeActivity() {
        CommercialNotificationRouter.normalizeIntent(intent)
        super.initializeActivity()
        startElapsedRealtime = SystemClock.elapsedRealtime()
        setupBackPressHandler()
        initFirstLaunchTracking()
        suppressForegroundOpenAdDuringSplash()
        setupClickableText()
        startStartupFlow()
        requestPostNotificationsPermissionIfNeeded()

    }


    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        CommercialNotificationRouter.normalizeIntent(intent)
    }


    private fun startStartupFlow() {
        if (startupJob?.isActive == true) return
        startupJob = lifecycleScope.launch {
            try {
                val permissionResult = withTimeoutOrNull(NOTIFICATION_PERMISSION_WAIT_TIMEOUT_MS) {
                    notificationPermissionFinished.await()
                }
                if (permissionResult == null) {
                    log("notification_permission_wait_timeout")
                }
                lifecycle.withResumed { }
                // The system permission dialog can still own the window after the callback timeout.
                awaitWindowFocus()
                isWaitingForNotificationPermission = false
                beginEarlyConsentInitialization()
                startProgressLoop()
                handleLaunchOpenAdStage()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("splash_sequence_error", mapOf("error" to (e.message ?: "")))
                completeProgressQuickly()
                continueToNextStep()
            }
        }
    }

    private fun continueToNextStep() {
        if (hasContinuedToNextStep || isFinishing || isDestroyed) return
        hasContinuedToNextStep = true
        restoreForegroundOpenAdIfNeeded()
        determineNavigationPath()
    }

    private fun determineNavigationPath() {
        logNotificationAppClick(intent)
        val notificationRoute = intent.getStringExtra("Route").orEmpty()

        if (notificationRoute.isNotBlank() && navigateFromNotificationRoute(notificationRoute)) {
            setTrafficSource("app_push")
            scene = intent.extras?.getString("id").orEmpty()
            log("notification_app_clicked", mapOf("scene" to scene))
            return
        }
        val appOpenFrom = intent.getStringExtra("AppOpenFrom")
        if (appOpenFrom == "shortcut") {
            navigateFromShortcut()
        } else {
            navigateFromNormalLaunch()
        }

    }

    private fun navigateFromShortcut() {
        val nextAction = intent.extras?.getString(AppConfig.NEXT_TAG).orEmpty()
        scene = intent.extras?.getString("id").orEmpty()
        setTrafficSource("app_shortcuts")
        log("notification_app_clicked", mapOf("scene" to scene))
        when (nextAction) {
           getString(R.string.remove_junk)-> navigateToJunkFiles()
            getString(R.string.virus_scan) -> readyGoThenKill(AntiVirusActivity::class.java)
            getString(R.string.process_manager) -> navigateToLoadingActivity(notificationBundle(getString(R.string.process_manager),"processManager"))
            getString(R.string.uninstall) ->   readyGoThenKill(UninstallHintActivity::class.java)
            else -> readyGoThenKill(MainActivity::class.java)
        }
    }

    private fun navigateFromNormalLaunch() {
        setTrafficSource("")
        val destination = if (AppPrefsUtils.getBoolean(AppConfig.IS_SCAN_PHONE)) {
            MainActivity::class.java
        } else {
            ScanPhoneActivity::class.java
        }
        readyGoThenKill(destination)
    }


    private fun navigateFromNotificationRoute(route: String): Boolean {
        when (normalizeRoute(route)) {
            "home", "main", "persistent" -> readyGoThenKill(MainActivity::class.java)
            "junkclean" -> navigateToJunkFiles()
            "antivirus" -> readyGoThenKill(AntiVirusActivity::class.java,getFunctionBundle("antiVirus","notification") )
            "process_manager", "processmanager" -> navigateToLoadingActivity(notificationBundle(getString(R.string.process_manager),"processManager"))
            "battery_info", "batteryinfo" -> navigateToLoadingActivity(notificationBundle(getString(R.string.battery_info),"batteryInfo"))
            "speaker_cleaner", "speakercleaner" -> navigateToLoadingActivity(notificationBundle(getString(R.string.speaker_cleaner),"speakerCleaner"))
            "large_files", "largefilemanager" -> navigateToStorageLoading(notificationBundle(getString(R.string.large_file_cleaner),"largeFileClean"))
             "imageclean" -> navigateToStorageLoading(notificationBundle(getString(R.string.images),"imageClean"))
            "videoclean" -> navigateToStorageLoading(notificationBundle(getString(R.string.video),"videoClean"))
            "audioclean" -> navigateToStorageLoading(notificationBundle(getString(R.string.audio),"audioClean"))
            "apkclean" -> navigateToStorageLoading(notificationBundle(getString(R.string.apk),"apkClean"))
           "screenshotclean" -> navigateToStorageLoading(notificationBundle(getString(R.string.screenshot_manager),"screenshotClean"))
            "notificationclean" -> navigateToNotificationBar()
            "networkscan" -> readyGoThenKill(NetworkScanActivity::class.java,getFunctionBundle("networkScan","notification"))
            "networkspeed" -> readyGoThenKill(NetworkSpeedActivity::class.java,getFunctionBundle("networkSpeed","notification"))
            "networkusage" -> readyGoThenKill(NetworkUsageActivity::class.java,getFunctionBundle("networkUsage","notification"))
            "appusage" -> readyGoThenKill(AppUsageActivity::class.java,getFunctionBundle("appUsage","notification"))
            else -> return false
        }
        return true
    }

    private fun navigateToNotificationBar() {
        val dashboardState = NotificationBarStore.loadState(this)
        if (dashboardState.listenerEnabled) {
            if(dashboardState.hasConfiguredTargets&&dashboardState.blockingEnabled){
                readyGoThenKill(NotificationBarActivity::class.java,getFunctionBundle("notificationManager","notification"))
            }else{
                readyGoThenKill(NotificationBarConfigActivity::class.java,getFunctionBundle("notificationManager","notification"))
            }
        } else {
            readyGoThenKill(NotificationBarHintActivity::class.java,getFunctionBundle("notificationManager","notification"))
        }
    }

    private fun navigateToStorageLoading(bundle: Bundle? = intent.extras) {
        if (hasStoragePermission()) {
            readyGoThenKill(LoadingActivity::class.java, bundle)
        } else {
            readyGoThenKill(MainActivity::class.java, bundle)
        }
    }


    private fun navigateToLoadingActivity(bundle: Bundle? = intent.extras) {
        readyGoThenKill(LoadingActivity::class.java, bundle)
    }

    private fun notificationBundle(nextTag: String? = null,details:String): Bundle{
        var bundle= Bundle()
        bundle.putString(AppConfig.NEXT_TAG,nextTag)
        bundle.putString("details",details)
        bundle.putString("referrer_name","notification")
        return bundle
    }

    private fun navigateToJunkFiles() {
        if (hasStoragePermission()) {
            readyGoThenKill(ScanJunkActivity::class.java,getFunctionBundle("junkClean","notification"))
        } else {
            readyGoThenKill(MainActivity::class.java)
        }
    }

    private fun normalizeRoute(route: String): String {
        return route.trim()
            .removePrefix("/")
            .replace("-", "_")
            .lowercase()
    }
    private fun setTrafficSource(source: String) {
        UserInfo.trafficSource = source
        Core.setEventAttr("traffic_source", source)
    }

    fun logNotificationAppClick(intent: Intent?) {
        if (!isNotificationOpen(intent)) return
        val scene = intent?.getStringExtra("Scene")
            ?: intent?.getStringExtra("scene")
            ?: intent?.getStringExtra("Route")
            ?: intent?.getStringExtra("AppOpenFrom")
        val params = scene
            ?.takeIf { it.isNotBlank() }
            ?.let { mapOf(PARAM_SCENE to it) }
            ?: emptyMap()
        log("notification_app_clicked", params)
    }

    private fun isNotificationOpen(intent: Intent?): Boolean {
        return when (intent?.getStringExtra("AppOpenFrom")) {
            "persistent", "app_push", "Push", "fcm_push", "push" -> true
            else -> false
        }
    }

    private fun restoreForegroundOpenAdIfNeeded() {
        if (!foregroundOpenAdDisabledForSplash) return
        foregroundOpenAdDisabledForSplash = false
        AdvertisePageMediator.setForegroundOpenAdEnabled(true)
    }


    private suspend fun completeProgressQuickly() {
        progressJob?.cancel()
        val startProgress = currentProgress
        if (startProgress >= TOTAL_PROGRESS) return
        val animationStartTime = SystemClock.elapsedRealtime()
        while (true) {
            if (isFinishing || isDestroyed) return
            val elapsed = SystemClock.elapsedRealtime() - animationStartTime
            val fraction = (elapsed.toFloat() / FINAL_PROGRESS_DURATION_MS).coerceIn(0f, 1f)
            val nextProgress = startProgress + ((TOTAL_PROGRESS - startProgress) * fraction).toInt()
            if (nextProgress > currentProgress) updateProgress(nextProgress)
            if (fraction >= 1f) break
            delay(PROGRESS_ANIMATION_FRAME_MS)
        }
        if (!isFinishing && !isDestroyed) updateProgress(TOTAL_PROGRESS)
    }


    private suspend fun finishLaunchOpenAdStage(eligible: Boolean) {
        if (isFinishing || isDestroyed) return
        val remainingVisualTime = STARTUP_PROGRESS_DURATION_MS -
            (SystemClock.elapsedRealtime() - progressStartTime)
        if (remainingVisualTime > 0L) delay(remainingVisualTime)
        completeProgressQuickly()
        if (!eligible || hasReturnedFromBackgroundDuringSplash || !waitUntilForegroundForOpenAd()) {
            lifecycle.withResumed { }
            awaitWindowFocus()
            continueToNextStep()
            return
        }
        if (hasReturnedFromBackgroundDuringSplash) {
            continueToNextStep()
            return
        }
        try {
            val request = AdvertisePageMediator.showLaunchOpenAd(
                this,
                onLaunched = { isShowingLaunchOpenAd = true },
                onContinue = {},
            )
            val closedInTime = withTimeoutOrNull(OPEN_AD_SHOW_TIMEOUT_MS) {
                request.join()
                true
            } == true
            if (!closedInTime) {
                log("splash_open_ad_close_timeout", emptyMap())
                request.join()
            }
        } finally {
            isShowingLaunchOpenAd = false
        }
        continueToNextStep()
    }

    private suspend fun waitUntilForegroundForOpenAd(): Boolean {
        return withTimeoutOrNull(OPEN_AD_FOREGROUND_WAIT_TIMEOUT_MS) {
            lifecycle.withResumed { }
            awaitWindowFocus()
            isForegroundForOpenAd()
        } == true
    }

    private suspend fun awaitWindowFocus() {
        if (hasWindowFocus()) return
        suspendCancellableCoroutine<Unit> { continuation ->
            val observer = binding.root.viewTreeObserver
            val listener = object : ViewTreeObserver.OnWindowFocusChangeListener {
                override fun onWindowFocusChanged(hasFocus: Boolean) {
                    if (!hasFocus || !continuation.isActive) return
                    if (observer.isAlive) observer.removeOnWindowFocusChangeListener(this)
                    continuation.resume(Unit)
                }
            }
            observer.addOnWindowFocusChangeListener(listener)
            continuation.invokeOnCancellation {
                if (observer.isAlive) observer.removeOnWindowFocusChangeListener(listener)
            }
            if (hasWindowFocus() && continuation.isActive) {
                if (observer.isAlive) observer.removeOnWindowFocusChangeListener(listener)
                continuation.resume(Unit)
            }
        }
    }

    private fun isForegroundForOpenAd(): Boolean {
        return lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
                hasWindowFocus()
    }


    private suspend fun handleLaunchOpenAdStage() {
        if (isFinishing || isDestroyed) return
        finishLaunchOpenAdStage(prepareLaunchOpenAd())
    }

    private suspend fun prepareLaunchOpenAd(): Boolean {
        if (!SdkInitUtils.isInitialized()) return false
        val consentPreparationDeadline =
            SystemClock.elapsedRealtime() + CONSENT_PREPARATION_TIMEOUT_MS
        var completedNormally = false
        try {
            if (waitForConsentInitialization(consentPreparationDeadline)) {
                lifecycle.withResumed { }
                showSplashConsentForStartup(consentPreparationDeadline)
            }
            completedNormally = true
        } finally {
            consentFlow?.let { Core.endConsentFlow(it, cancelled = !completedNormally) }
            consentFlow = null
        }
        if (isFinishing || isDestroyed || hasReturnedFromBackgroundDuringSplash) return false
        beginEarlyLaunchOpenAdPreload()
        return AdvertisePageMediator.canRequestAds()
    }
    private suspend fun waitForConsentInitialization(consentPreparationDeadline: Long): Boolean {
        val remaining = remainingConsentPreparationTime(consentPreparationDeadline)
        val completed = if (remaining > 0L) {
            withTimeoutOrNull(remaining) {
                consentInitFinished.await() == true
            } == true
        } else {
            false
        }
        if (!completed) {
            log("splash_consent_preparation_timeout", mapOf("stage" to "consent_init"))
        }
        return completed
    }

    private suspend fun showSplashConsentForStartup(consentPreparationDeadline: Long) {
        if (isFinishing || isDestroyed) return
        val flow = consentFlow ?: return
        val formShown = CompletableDeferred<Unit>()
        val consentCompleted = CompletableDeferred<Unit>()
        consentFormFinished = consentCompleted
        var consentFormDisplayCancelled = false

        AdvertisePageMediator.showSplashConsent(
            this@SplashActivity,
            flow = flow,
            onWillShowForm = {
                if (consentFormDisplayCancelled || isFinishing || isDestroyed) {
                    false
                } else {
                    isShowingSplashConsent = true
                    log("ump_consent_form_will_show", emptyMap())
                    if (!formShown.isCompleted) formShown.complete(Unit)
                    true
                }
            },
            onError = { throwable ->
                log("ump_consent_error", mapOf("error" to (throwable.message ?: "")))
            },
        ) {
            if (!consentCompleted.isCompleted) consentCompleted.complete(Unit)
        }

        try {
            val consentFormDeadline = minOf(
                consentPreparationDeadline,
                SystemClock.elapsedRealtime() + SPLASH_CONSENT_FORM_TIMEOUT_MS,
            )
            when (awaitConsentCallbackBeforeFormIsShown(
                formShown,
                consentCompleted,
                consentFormDeadline,
            )) {
                true -> awaitConsentCompletionAfterFormIsShown(consentCompleted)
                false -> Unit
                null -> log(
                    "splash_consent_preparation_timeout",
                    mapOf("stage" to "consent_form"),
                )
            }
        } finally {
            consentFormDisplayCancelled = true
            consentFormFinished = null
            isShowingSplashConsent = false
        }
    }

    private suspend fun awaitConsentCallbackBeforeFormIsShown(
        formShown: CompletableDeferred<Unit>,
        consentCompleted: CompletableDeferred<Unit>,
        consentPreparationDeadline: Long,
    ): Boolean? {
        val remaining = remainingConsentPreparationTime(consentPreparationDeadline)
        if (remaining <= 0L) return null
        return withTimeoutOrNull(remaining) {
            select<Boolean> {
                formShown.onAwait { true }
                consentCompleted.onAwait { false }
            }
        }
    }

    private suspend fun awaitConsentCompletionAfterFormIsShown(
        consentCompleted: CompletableDeferred<Unit>,
    ) {
        consentCompleted.await()
    }

    private fun remainingConsentPreparationTime(consentPreparationDeadline: Long): Long {
        return (consentPreparationDeadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
    }


    override fun onStop() {
        super.onStop()
        if (isShowingLaunchOpenAd || isWaitingForNotificationPermission || isShowingSplashConsent) {
            return
        }
        if (!hasContinuedToNextStep && !isFinishing && !isDestroyed) {
            consentFlow?.let { Core.endConsentFlow(it, cancelled = true) }
            consentFlow = null
            consentFormFinished?.complete(Unit)
            consentInitFinished.complete(false)
            hasReturnedFromBackgroundDuringSplash = true
            suppressForegroundOpenAdAfterSplashBackground()
        }
    }








    private fun startProgressLoop() {
        if (progressJob?.isActive == true) return
        progressJob = lifecycleScope.launch {
            progressStartTime = SystemClock.elapsedRealtime()
            while (currentProgress < PREPARATION_PROGRESS_MAX && !isFinishing && !isDestroyed) {
                val elapsed = SystemClock.elapsedRealtime() - progressStartTime
                val nextProgress = if (elapsed < STARTUP_PROGRESS_DURATION_MS) {
                    ((elapsed.toFloat() / STARTUP_PROGRESS_DURATION_MS) * VISUAL_PROGRESS_TARGET)
                        .toInt()
                } else {
                    val waitingElapsed = elapsed - STARTUP_PROGRESS_DURATION_MS
                    VISUAL_PROGRESS_TARGET +
                            ((waitingElapsed.toFloat() / WAITING_PROGRESS_DURATION_MS) *
                                    (PREPARATION_PROGRESS_MAX - VISUAL_PROGRESS_TARGET)).toInt()
                }.coerceIn(0, PREPARATION_PROGRESS_MAX)
                if (nextProgress > currentProgress) updateProgress(nextProgress)
                delay(PROGRESS_UPDATE_INTERVAL)
            }
        }
    }

    private fun updateProgress(progress: Int) {
        currentProgress = progress.coerceIn(0, TOTAL_PROGRESS)
        binding.progressBar.progress = currentProgress
    }

    private fun beginEarlyConsentInitialization() {
        if (hasStartedConsentInit) return
        hasStartedConsentInit = true
        if (!SdkInitUtils.isInitialized()) {
            completeConsentInitialization(false)
            return
        }
        if (hasReturnedFromBackgroundDuringSplash) {
            completeConsentInitialization(false)
            return
        }
        val flow = Core.beginConsentFlow(scene = "startup")
        consentFlow = flow
        AdvertisePageMediator.initSplashConsent(this, flow) { success ->
            completeConsentInitialization(success)
        }
    }

    private fun completeConsentInitialization(success: Boolean) {
        if (!consentInitFinished.isCompleted) {
            consentInitFinished.complete(success)
        }
    }

    private fun beginEarlyLaunchOpenAdPreload() {
        if (preloadOpenAdJob?.isActive == true) return
        val preload = lifecycleScope.launch(start = CoroutineStart.UNDISPATCHED) {
            runCatching {
                if (!SdkInitUtils.isInitialized()) {
                    log(
                        "splash_open_ad_preload_attempt",
                        mapOf(
                            "attempt" to 1,
                            "result" to "sdk_unavailable",
                        ),
                    )
                    return@runCatching
                }
                val result = AdvertisePageMediator.preloadLaunchAds()
                log(
                    "splash_open_ad_preload_attempt",
                    mapOf(
                        "attempt" to 1,
                        "result" to result.name.lowercase(),
                    ),
                )
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
                log(
                    "splash_open_ad_preload_error",
                    mapOf("error" to (throwable.message ?: throwable.javaClass.simpleName)),
                )
            }
        }
        preloadOpenAdJob = preload
        lifecycleScope.launch {
            val deadline = if (isNetworkAvailable(this@SplashActivity)) {
                OPEN_AD_LOAD_WAIT_TIMEOUT_MS
            } else {
                OPEN_AD_OFFLINE_LOAD_WAIT_TIMEOUT_MS
            }
            val finishedInTime = withTimeoutOrNull(deadline) {
                preload.join()
                true
            } == true
            if (!finishedInTime) {
                log("splash_open_ad_load_timeout", mapOf(
                    "attempts" to 1,
                    "can_request_ads" to AdvertisePageMediator.canRequestAds(),
                    "is_loading" to preload.isActive,
                ))
            }
        }
    }

    private fun suppressForegroundOpenAdDuringSplash() {
        foregroundOpenAdDisabledForSplash = true
        AdvertisePageMediator.setForegroundOpenAdEnabled(false)
    }

    private fun suppressForegroundOpenAdAfterSplashBackground() {
        foregroundOpenAdDisabledForSplash = true
        AdvertisePageMediator.suppressNextForegroundOpenAd()
        AdvertisePageMediator.setForegroundOpenAdEnabled(false)
    }


    private fun initFirstLaunchTracking() {
        if (!AppPrefsUtils.getBoolean(AppConfig.IS_SP_FIRST_SET)) {
            AppPrefsUtils.commitBoolean(AppConfig.IS_SP_FIRST_SET, true)
            AdvertiseUserAttributes.setUser(
                mapOf("my_first_open_time" to getDetailCurrentTime(System.currentTimeMillis())),
                "user_setOnce",
            )
        }
    }


    private fun setupClickableText() {
        val fullText = getString(R.string.splash_hint)
        val spannableString = SpannableString(fullText)
        // 处理 "Terms of Service"
        applyClickableSpan(
            spannableString,
            fullText,
            getString(R.string.terms_of_service),
            TERMS_URL
        )
        // 处理 "Privacy Policy"
        applyClickableSpan(
            spannableString,
            fullText,
            getString(R.string.privacy_policy),
            PRIVACY_URL
        )
        binding.tvHint.text = spannableString
        binding.tvHint.movementMethod = LinkMovementMethod.getInstance()
        binding.tvHint.highlightColor = Color.TRANSPARENT // 去除点击高亮
    }
    /**
     * 为指定文字设置颜色与点击事件
     * @param spannableString 总文本的 SpannableString
     * @param fullText 总文本字符串
     * @param target 需要设置样式的子串
     * @param url 点击后跳转的 WebView 地址
     */
    private fun applyClickableSpan(
        spannableString: SpannableString,
        fullText: String,
        target: String,
        url: String
    ) {
        val start = fullText.indexOf(target)
        if (start < 0) return
        val end = start + target.length
        val clickableSpan = object : ClickableSpan() {
            override fun onClick(widget: View) {
                val bundle = Bundle().apply {
                    putString(WebViewActivity.EXTRA_URL, url)
                    putString("tag", "splash")
                }

                readyGoThenKill(WebViewActivity::class.java, bundle)
            }

            override fun updateDrawState(ds: TextPaint) {
                // 自定义颜色 #242424，去掉下划线
                ds.color = Color.parseColor("#242424")
                ds.isUnderlineText = false
                ds.isFakeBoldText = true
            }
        }
        spannableString.setSpan(
            clickableSpan,
            start,
            end,
            SpannableString.SPAN_EXCLUSIVE_EXCLUSIVE
        )
    }

    // ========= 权限处理 =========
    private fun requestPostNotificationsPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            completeNotificationPermission()
            return
        }
        isWaitingForNotificationPermission = true
        requestPermissions(
            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
            REQUEST_CODE_POST_NOTIFICATIONS
        )
    }

    private fun completeNotificationPermission() {
        if (!notificationPermissionFinished.isCompleted) {
            notificationPermissionFinished.complete(Unit)
        }
    }




    private fun setupBackPressHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { /* 屏蔽返回键 */ }
        })
    }


    override fun onDestroy() {
        restoreForegroundOpenAdIfNeeded()
        val duration = (SystemClock.elapsedRealtime() - startElapsedRealtime).coerceAtLeast(0L)
        log("splash_display", mapOf("duration_time" to duration))
        progressJob?.cancel()
        startupJob?.cancel()
        preloadOpenAdJob?.cancel()
        consentFlow?.let { Core.endConsentFlow(it, cancelled = true) }
        consentFlow = null
        isShowingLaunchOpenAd = false
        super.onDestroy()
    }



    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CODE_POST_NOTIFICATIONS) {
            isWaitingForNotificationPermission = false
            val isGranted =
                grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            val eventName = if (isGranted) "agree_push_permission" else "disagree_push_permission"
            log(eventName, emptyMap())
            AppPrefsUtils.commitBoolean("has_notification_permission", isGranted)
            completeNotificationPermission()
        }
    }
}
