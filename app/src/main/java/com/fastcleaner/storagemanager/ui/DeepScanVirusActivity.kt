package com.fastcleaner.storagemanager.ui

import android.animation.ObjectAnimator
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.databinding.DataBindingUtil.setContentView
import androidx.lifecycle.lifecycleScope
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.base.activity.BaseMvvmActivity
import com.fastcleaner.storagemanager.base.command.readyGoThenKill
import com.fastcleaner.storagemanager.base.config.AppConfig
import com.fastcleaner.storagemanager.databinding.ActivityDeepScanVirusBinding
import com.fastcleaner.storagemanager.utils.ActivityManagerUtils
import com.fastcleaner.storagemanager.view.ProgressTrackView
import com.fastcleaner.storagemanager.viewmodel.QuickScanVirusViewModel
import com.trustlook.sdk.cloudscan.CloudScanClient
import com.trustlook.sdk.cloudscan.CloudScanListener
import com.trustlook.sdk.data.AppInfo
import com.trustlook.sdk.data.Region
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.jvm.java

class DeepScanVirusActivity : BaseMvvmActivity<ActivityDeepScanVirusBinding,QuickScanVirusViewModel>(){

    private lateinit var cloudScanClient: CloudScanClient
    private val scanChannel = Channel<String>(Channel.UNLIMITED)
    private val processedPackages = mutableSetOf<String>()
    private var isAppConsumerStarted = false

    private val pathChannel = Channel<String>(Channel.UNLIMITED)
    private var isPathConsumerStarted = false

    // 线程安全集合与计数器
    private val virusAppInfos = ConcurrentHashMap.newKeySet<AppInfo>()
    private val appNum = AtomicInteger(0)
    private val fileNum = AtomicInteger(0)

    private val minUiUpdateIntervalMs = 40L
    private var isAdb = false
    private var isPathMode = false

    // 扫描完成标志（无论成功或失败）
    @Volatile
    private var isScanFinished = false
    // 动画是否已经到达第四个圆（索引3完全填充）
    @Volatile
    private var isAnimationReachedFourthCircle = false
    // 是否已经执行过跳转
    private val hasNavigated = AtomicBoolean(false)

    override fun init() {
        initScanAnimation()
        initClickListener()
        initViewModel()
        initCloudScanClient()
    }

    private fun initCloudScanClient() {
        cloudScanClient = CloudScanClient.Builder(this)
            .setRegion(Region.INTL)
            .setConnectionTimeout(30000)
            .setSocketTimeout(30000)
            .build()
        startScan()
    }

    private var scanAnimator: ObjectAnimator? = null

    private fun initScanAnimation() {
        binding.ivBg.post {
            val phoneHeight = binding.ivBg.height
            val scanHeight = binding.ivScan.height
            val distance = (phoneHeight - scanHeight).toFloat()

            // 将 iv_scan 的顶部与 iv_phone 的顶部对齐（动态调整 translationY）
            // 因为 iv_scan 当前位于 iv_phone 下方，需要向上移动到顶部
            val deltaY = binding.ivBg.top - binding.ivScan.top
            binding.ivScan.translationY = deltaY.toFloat()
            scanAnimator = ObjectAnimator.ofFloat(binding.ivScan, "translationY", deltaY.toFloat(), deltaY + distance).apply {
                duration = 1500L
                repeatCount = ObjectAnimator.INFINITE
                repeatMode = ObjectAnimator.RESTART   // 关键：从上到下重复，不反向
                interpolator = LinearInterpolator()
            }
            startScanAnimation()   // 放在 post 内部，确保动画已创建
        }
    }


    fun startScanAnimation() {
        scanAnimator?.start()
    }

    fun cancelScanAnimation() {
        scanAnimator?.cancel()
    }

    private fun initClickListener() {
        binding.ivBack.setOnClickListener { finish() }
    }

    private fun startScan() {
        // 重置状态
        virusAppInfos.clear()
        appNum.set(0)
        fileNum.set(0)
        hasNavigated.set(false)
        isScanFinished = false
        isAnimationReachedFourthCircle = false

        viewModel.checkAdb()
        binding.track.apply {
            setOnCircleStartFillListener(object : ProgressTrackView.OnCircleStartFillListener {
                override fun onCircleStartFill(circleIndex: Int) {
                    when (circleIndex) {
                        1 -> {
                            startAppConsumer()
                        }
                        2 -> { // 第三个圆开始填充（索引2）
                            isPathMode = true
                            binding.ivLogo.visibility= View.GONE
                            binding.ivJiahao.visibility= View.VISIBLE
                            binding.tvHint.text = "" // 清空旧文本
                            startPathConsumer()
                        }
                    }
                }
            })
            setOnCircleFillListener(object : ProgressTrackView.OnCircleFillListener {
                override fun onCircleFilled(circleIndex: Int) {
                    when (circleIndex) {
                        0 -> binding.tvLockSmall.isVisible = isAdb
                        2 -> if (appNum.get() > 0) {
                            binding.tvMalwareSmall.text = appNum.toString()
                            binding.tvMalwareSmall.visibility = View.VISIBLE
                        }

                        3 -> {
                            // 动画到达第四个圆
                            isAnimationReachedFourthCircle = true
                            checkAndNavigate()
                        }
                    }
                }
            })
            startFillAnimation()
        }

        cloudScanClient.startComprehensiveScan(object : CloudScanListener() {
            override fun onScanStarted() {
                Log.e("weiyu", "扫描开始")
            }

            override fun onScanProgress(progress: Int, total: Int, appInfo: AppInfo?) {
                val packageName = appInfo?.packageName
                if (!packageName.isNullOrEmpty()) {
                    if (appInfo.score >= 6) {
                        virusAppInfos.add(appInfo)
                        appNum.incrementAndGet()
                    }
                    scanChannel.trySend(packageName)
                } else {
                    // 处理文件扫描结果
                    appInfo?.score?.let {
                        if (it >= 6) {
                            virusAppInfos.add(appInfo)
                            fileNum.incrementAndGet()
                        }
                    }
                    if (!appInfo?.apkPath.isNullOrEmpty()) {
                        pathChannel.trySend(appInfo.apkPath!!)
                    }
                }
            }

            override fun onScanError(code: Int, message: String?) {
                handleScanAbnormalEnd()
            }

            override fun onScanCanceled() {
                handleScanAbnormalEnd()
            }

            override fun onScanInterrupt() {
                handleScanAbnormalEnd()
            }

            override fun onScanFinished(appList: List<AppInfo?>?) {
                Log.e("weiyu", "扫描结束")
                isScanFinished = true
                finishScan()
                checkAndNavigate()
            }
        })
    }

    /**
     * 处理扫描异常结束（错误、取消、中断）
     */
    private fun handleScanAbnormalEnd() {
        isScanFinished = true
        finishScan()
        binding.track.stopAnimation()
        if (!isFinishing) {
            finish()
        }
    }

    /**
     * 统一跳转检查：扫描完成且动画到达第四个圆时才跳转
     */
    private fun checkAndNavigate() {
        if (hasNavigated.get()) return

        if (isScanFinished && isAnimationReachedFourthCircle) {
            if (hasNavigated.compareAndSet(false, true)) {
                lifecycleScope.launch {
                    if (appNum.get() > 0 || fileNum.get() > 0 || isAdb) {
                        if (fileNum.get() > 0) {
                            binding.tvFileSmall.text = fileNum.toString()
                            binding.tvFileSmall.visibility = View.VISIBLE
                            delay(200)
                        }
                        val bundle = Bundle()
                        val arrayList = ArrayList(virusAppInfos)
                        bundle.putSerializable("virus_list", arrayList)
                        ActivityManagerUtils.finishTopActivity(AntiVirusActivity::class.java)
                        readyGoThenKill(ScanVirusResultActivity::class.java, bundle)
                    } else {
                        val bundle = Bundle()
                        bundle.putString(AppConfig.NEXT_TAG, getString(R.string.anti_virus))
                        bundle.putString(AppConfig.TASK_TITLE, getString(R.string.no_threats_found))
                        ActivityManagerUtils.finishTopActivity(AntiVirusActivity::class.java)
                        readyGoThenKill(TaskListActivity::class.java,bundle)
                    }
                }
            }
        }
    }
    private fun finishScan() {
        scanChannel.close()
        pathChannel.close()
    }

    private fun startAppConsumer() {
        if (isAppConsumerStarted) return
        isAppConsumerStarted = true
        binding.ivJiahao.visibility= View.GONE
        lifecycleScope.launch(Dispatchers.Default) {
            var lastUpdateTime = 0L
            for (packageName in scanChannel) {
                if (processedPackages.contains(packageName)) continue
                processedPackages.add(packageName)
                val (appName, icon) = withContext(Dispatchers.IO) { getAppNameAndIcon(packageName) }
                val now = System.currentTimeMillis()
                val elapsed = now - lastUpdateTime
                if (elapsed < minUiUpdateIntervalMs) delay(minUiUpdateIntervalMs - elapsed)
                withContext(Dispatchers.Main) {
                    if (!isPathMode) {
                        binding.tvHint.text = appName
                        icon?.let { binding.ivLogo.setImageDrawable(it) }
                    }
                }
                lastUpdateTime = System.currentTimeMillis()
            }
        }
    }

    private fun startPathConsumer() {
        if (isPathConsumerStarted) return
        isPathConsumerStarted = true
        lifecycleScope.launch(Dispatchers.Default) {
            var lastUpdateTime = 0L
            for (path in pathChannel) {
                val now = System.currentTimeMillis()
                val elapsed = now - lastUpdateTime
                if (elapsed < minUiUpdateIntervalMs) delay(minUiUpdateIntervalMs - elapsed)
                withContext(Dispatchers.Main) {
                    if (isPathMode) {
                        binding.tvHint.text = path
                    }
                }
                lastUpdateTime = System.currentTimeMillis()
            }
        }
    }

    private fun getAppNameAndIcon(packageName: String): Pair<String, Drawable?> {
        return try {
            val pm = applicationContext.packageManager
            val appInfo = pm.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
            Pair(pm.getApplicationLabel(appInfo).toString(), pm.getApplicationIcon(packageName))
        } catch (e: Exception) {
            Pair(packageName, null)
        }
    }

    private fun initViewModel() {
        viewModel.isAdbCheck.observe(this) { isAdb = it }
    }

    override fun onDestroy() {
        super.onDestroy()
        cancelScanAnimation()
        cloudScanClient.cancelScan()
        binding.track.apply {
            removeOnProgressChangeListener()
            removeOnCircleFillListener()
            removeOnCircleStartFillListener()
            removeOnFillStartListener()
            stopAnimation()
        }
        scanChannel.close()
        pathChannel.close()
    }
}