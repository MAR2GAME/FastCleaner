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
import androidx.activity.viewModels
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
import com.fastcleaner.storagemanager.databinding.ActivityQuickScanVirusBinding
import com.fastcleaner.storagemanager.utils.ActivityManagerUtils
import com.fastcleaner.storagemanager.utils.SizeUtil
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
import kotlin.getValue
import kotlin.jvm.java

class QuickScanVirusActivity : BaseMvvmActivity<ActivityQuickScanVirusBinding, QuickScanVirusViewModel>() {

    private lateinit var cloudScanClient: CloudScanClient
    private val scanChannel = Channel<String>(Channel.UNLIMITED)
    private val processedPackages = mutableSetOf<String>()
    private var isAppConsumerStarted = false

    // 使用线程安全集合，防止多线程访问不一致
    private val virusAppInfos = ConcurrentHashMap.newKeySet<AppInfo>()
    private val appNum = AtomicInteger(0)

    private val minUiUpdateIntervalMs = 80L
    private var isAdb = false

    // 扫描是否完成（无论成功或失败）
    @Volatile
    private var isScanFinished = false
    // 进度动画是否已经到达第三个圆（即索引2完全填充）
    @Volatile
    private var isAnimationReachedThirdCircle = false
    // 是否已经执行过跳转，防止重复跳转
    private val hasNavigated = AtomicBoolean(false)
    override fun init() {
        initScanAnimation()

        initViewModel()
        initCloudScanClient()
        binding.ivBack.setOnClickListener { finish() }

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
    private fun initCloudScanClient() {
        cloudScanClient = CloudScanClient.Builder(this)
            .setRegion(Region.INTL)
            .setConnectionTimeout(30000)
            .setSocketTimeout(30000)
            .build()
        startScan()
    }

    private fun startScan() {
        // 重置状态
        virusAppInfos.clear()
        appNum.set(0)
        hasNavigated.set(false)
        isScanFinished = false
        isAnimationReachedThirdCircle = false
        viewModel.checkAdb()
        binding.track.apply {
            setOnCircleStartFillListener(object : ProgressTrackView.OnCircleStartFillListener {
                override fun onCircleStartFill(circleIndex: Int) {
                    when (circleIndex) {
                        1 -> {
                            binding.ivLogo.visibility= View.VISIBLE
                            binding.ivJiahao.visibility= View.GONE
                            startAppConsumer()
                        }
                    }
                }
            })
            setOnCircleFillListener(object : ProgressTrackView.OnCircleFillListener {
                override fun onCircleFilled(circleIndex: Int) {
                    when (circleIndex) {
                        0 -> binding.tvLockSmall.isVisible = isAdb
                        2 -> {
                            // 记录动画已到达第三个圆
                            isAnimationReachedThirdCircle = true
                            // 尝试跳转
                            checkAndNavigate()
                        }
                    }
                }
            })
            startFillAnimation()
        }
        cloudScanClient.startQuickScan(object : CloudScanListener() {
            override fun onScanStarted() {
                Log.e("weiyu", "扫描开始")
            }
            override fun onScanProgress(progress: Int, total: Int, appInfo: AppInfo?) {
                val packageName = appInfo?.packageName
                Log.e("weiyu", "appInfo" + appInfo?.toJSON(this@QuickScanVirusActivity))
                if (!packageName.isNullOrEmpty()) {
                    if (appInfo.score >= 6) {
                        virusAppInfos.add(appInfo)   // 线程安全
                        appNum.incrementAndGet()      // 原子操作
                    }
                    scanChannel.trySend(packageName)
                }
            }
            override fun onScanError(code: Int, message: String?) {

                // 扫描出错，标记为完成并停止动画，避免界面卡住
                handleScanAbnormalEnd()
            }
            override fun onScanCanceled() {
                handleScanAbnormalEnd()
            }

            override fun onScanInterrupt() {
                handleScanAbnormalEnd()
            }
            override fun onScanFinished(appList: List<AppInfo?>?) {
                // 扫描正常完成
                isScanFinished = true
                finishScan()
                // 无论动画是否完成，都尝试跳转
                checkAndNavigate()
            }
        })
    }


    /**
     * 处理扫描异常结束（错误、取消、中断）
     * 设置扫描结束标志，停止进度动画，并结束当前页面
     */
    private fun handleScanAbnormalEnd() {
        isScanFinished = true
        finishScan()
        // 停止动画，避免进度条持续走动
        binding.track.stopAnimation()
        // 直接结束 Activity，避免停留在扫描页
        if (!isFinishing) {
            finish()
        }
    }

    private fun finishScan() {
        scanChannel.close()
    }

    /**
     * 统一跳转检查：只有当扫描完成且动画已到达第三个圆时，才执行跳转。
     * 使用 AtomicBoolean 确保只跳转一次。
     */
    private fun checkAndNavigate() {
        if (hasNavigated.get()) return

        if (isScanFinished && isAnimationReachedThirdCircle) {
            if (hasNavigated.compareAndSet(false, true)) {
                // 跳转到结果页
                lifecycleScope.launch {
                    if (appNum.get() > 0 || isAdb) {
                        if (appNum.get() > 0) {
                            binding.tvMalwareSmall.text = appNum.toString()
                            binding.tvMalwareSmall.visibility = View.VISIBLE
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

    private fun startAppConsumer() {
        if (isAppConsumerStarted) return
        isAppConsumerStarted = true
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
                    binding.tvHint.text = appName
                    icon?.let { binding.ivLogo.setImageDrawable(it) }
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
            stopAnimation() // 确保动画停止
        }
        scanChannel.close()
    }
}