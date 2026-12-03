package com.fastcleaner.storagemanager.ui

import android.Manifest
import android.R.attr.visibility
import android.animation.ObjectAnimator
import android.annotation.SuppressLint

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Point
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.text.Spannable
import android.text.SpannableString
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.databinding.DataBindingUtil.setContentView
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.chad.library.adapter.base.BaseQuickAdapter
import com.chad.library.adapter.base.viewholder.BaseViewHolder
import com.fastcleaner.storagemanager.ui.MainActivity
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.advertise.AdAreaKeys
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator.showInterstitial
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.base.command.REQUEST_CODE_MANAGE_STORAGE
import com.fastcleaner.storagemanager.base.command.REQUEST_CODE_STORAGE_PERMISSION
import com.fastcleaner.storagemanager.base.command.checkAndRequestPermissions
import com.fastcleaner.storagemanager.base.command.hasStoragePermission
import com.fastcleaner.storagemanager.base.command.log
import com.fastcleaner.storagemanager.base.command.readyGo
import com.fastcleaner.storagemanager.base.command.readyGoThenKill
import com.fastcleaner.storagemanager.base.command.safeClick
import com.fastcleaner.storagemanager.base.config.AppConfig
import com.fastcleaner.storagemanager.bean.PhoneInfo
import com.fastcleaner.storagemanager.bean.StorageInfo
import com.fastcleaner.storagemanager.databinding.ActivityScanPhoneBinding
import com.fastcleaner.storagemanager.utils.AppPrefsUtils
import com.fastcleaner.storagemanager.utils.SizeUtil
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.compareTo
import kotlin.jvm.java

class ScanPhoneActivity : BaseViewActivity<ActivityScanPhoneBinding>() {

    private lateinit var appAdapter: BaseQuickAdapter<PhoneInfo,BaseViewHolder>
    private var infoList: MutableList<PhoneInfo> = mutableListOf()

    override fun initializeActivity() {
        super.initializeActivity()
        log("enter_guide_page_scanning")
        initScanAnimation()
        getScreenResolution()
        getStorageInfo()
        getBatteryHealth()
        initAdapter()
        binding.tvSkip.safeClick {
            log("click_skip_guidepage")
            showInterstitial(this, AdAreaKeys.Interstitial.GUIDE_SKIP){
                AppPrefsUtils.commitBoolean(AppConfig.IS_SCAN_PHONE, true)
                readyGoThenKill(MainActivity::class.java)
            }
        }
        onBackPressedDispatcher.addCallback(this,object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {

            }
        })


    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CODE_STORAGE_PERMISSION && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            onGetPermission()
        } else {
            onNotGetPermission()
        }
    }


    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CODE_MANAGE_STORAGE) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
                onGetPermission()
            }else{
                onNotGetPermission()
            }
        }
    }

    fun onNotGetPermission(){
        AdvertisePageMediator.showFileAccessCancelInterstitial(this){
            log("disagree_filemanage_permission")
            AppPrefsUtils.commitBoolean(AppConfig.IS_SCAN_PHONE, true)
            readyGoThenKill(MainActivity::class.java)
        }
    }


    fun onGetPermission() {
        log("agree_filemanage_permission")
        AppPrefsUtils.commitBoolean(AppConfig.IS_SCAN_PHONE, true)
        readyGoThenKill(ScanJunkActivity::class.java)
    }

    fun initAdapter(){
        infoList.add(PhoneInfo(getString(R.string.device_model),"--",false))
        infoList.add(PhoneInfo(getString(R.string.system_version),"--",false))
        infoList.add(PhoneInfo(getString(R.string.screen_resolution),"--",false))
        infoList.add(PhoneInfo(getString(R.string.battery_health_status),"--",false))
        infoList.add(PhoneInfo(getString(R.string.storage_usage),"--",false))
        infoList.add(PhoneInfo(getString(R.string.generating_cleanup_plan),"--",false))
        appAdapter =object : BaseQuickAdapter<PhoneInfo,BaseViewHolder>(R.layout.item_phone_info){
            override fun convert(
                holder: BaseViewHolder,
                item: PhoneInfo
            ) {
                item.let {
                    holder.setText(R.id.tv_tag, it.tagName)
                    holder.setText(R.id.tv_info, it.info)
                    holder.setGone(R.id.iv_check,!it.isCheck)
                    holder.setGone(R.id.rotatingRingView,it.isCheck)
                }
                if(appAdapter.getItemPosition(item)==4&&!TextUtils.isEmpty(item.info)&&item.info!="--"){
                    val spannableString = SpannableString(item.info)
                    spannableString.setSpan(
                        ForegroundColorSpan(Color.parseColor("#FF5352")),
                        0, "${SizeUtil.formatSize(storageInfo!!.usedSpace)}".length,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    holder.setText(R.id.tv_info, spannableString)
                }
            }
        }
        binding.rcInfo.adapter = appAdapter
        binding.rcInfo.layoutManager =
            LinearLayoutManager(this@ScanPhoneActivity, RecyclerView.VERTICAL, false)
        binding.rcInfo.setHasFixedSize(true)

        appAdapter.setList(infoList)
        lifecycleScope.launch {
            for (i in 0 until infoList.size){
                delay( 500L)
                when(i){
                    0->{
                        appAdapter.data[0].info="${Build.MODEL}"
                        appAdapter.data[0].isCheck=true
                    }
                    1->{
                        appAdapter.data[1].info="Android ${Build.VERSION.RELEASE}"
                        appAdapter.data[1].isCheck=true
                    }
                    2->{
                        appAdapter.data[2].info= "${point!!.x}X${point!!.y}"
                        appAdapter.data[2].isCheck=true
                    }
                    3->{
                        appAdapter.data[3].info=batteryHealth
                        appAdapter.data[3].isCheck=true
                    }
                    4->{
                        appAdapter.data[4].info="${SizeUtil.formatSize(storageInfo!!.usedSpace)}/${SizeUtil.formatSize(storageInfo!!.totalSpace)}"
                        appAdapter.data[4].isCheck=true
                    }
                    5->{
                        appAdapter.data[5].info=getString(R.string.to_done)
                        appAdapter.data[5].isCheck=true
                    }
                }
                appAdapter.notifyItemChanged(i)
            }
            log("enter_guide_page_scan_result")
            cancelScanAnimation()
            binding.ivScan.visibility=View.GONE
            binding.ivPhone.visibility=View.GONE
            binding.tvChecking.visibility=View.GONE
            binding.tvScan.visibility= View.GONE
            binding.btClean.visibility= View.VISIBLE
            binding.tvEndBg.visibility= View.VISIBLE
            binding.ivEnd.visibility= View.VISIBLE
            binding.tvProgress.visibility= View.VISIBLE
            binding.tvMemory.visibility= View.VISIBLE
            binding.progressBar.visibility=View.VISIBLE
            binding.tvSkip.visibility= View.VISIBLE
            if (storageInfo!!.usagePercentage > 0) {
                binding.tvProgress.text="${storageInfo!!.usagePercentage.toInt()}%"
                binding.progressBar.setProgress(storageInfo!!.usagePercentage.toInt())
                binding.tvMemory.text =
                    "${SizeUtil.formatSize(storageInfo!!.usedSpace)}/${SizeUtil.formatSize(storageInfo!!.totalSpace)}"
            }
            binding.btClean.setOnClickListener {
                log("click_continue_guidepage")
                if (hasStoragePermission()) {
                    onGetPermission()
                }else{
                    AdvertisePageMediator.suppressNextForegroundOpenAd()
                    checkAndRequestPermissions(Manifest.permission.READ_EXTERNAL_STORAGE, {
                        lifecycleScope.launch {
                            delay(200)
                            readyGo(TransparentActivity::class.java)
                        }
                    })
                }
            }


        }

    }






    var storageInfo: StorageInfo?=null
    @SuppressLint("DefaultLocale", "SetTextI18n")
    fun getStorageInfo() {
        try {
            val app =application
            val externalDir = File(
                app.getExternalFilesDir(null)?.absolutePath?.split("/Android")?.get(0) ?: ""
            )
            if (externalDir.exists()) {
                val statFs = StatFs(externalDir.absolutePath)

                // 获取存储块大小和数量
                val blockSize = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2) {
                    statFs.blockSizeLong
                } else {
                    statFs.blockSize.toLong()
                }

                val totalBlocks = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2) {
                    statFs.blockCountLong
                } else {
                    statFs.blockCount.toLong()
                }

                val availableBlocks = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2) {
                    statFs.availableBlocksLong
                } else {
                    statFs.availableBlocks.toLong()
                }
                // 计算存储空间
                val totalSize = totalBlocks * blockSize
                val availableSize = availableBlocks * blockSize
                val usedSize = totalSize - availableSize
                // 计算使用百分比
                val usedPercentage = if (totalSize > 0) {
                    (usedSize * 100 / totalSize)
                } else {
                    0
                }
                storageInfo = StorageInfo(
                    totalSize,
                    usedSize,
                    usedPercentage.toFloat()
                )
            } else {
                storageInfo = StorageInfo(0, 0, 0f)
            }
        }catch (e: Exception){
            storageInfo = StorageInfo(0, 0, 0f)
        }
    }


    private var scanAnimator: ObjectAnimator? = null

    private fun initScanAnimation() {
        binding.ivPhone.post {
            val phoneHeight = binding.ivPhone.height
            val scanHeight = binding.ivScan.height
            val distance = (phoneHeight - scanHeight).toFloat()
            // 将 iv_scan 的顶部与 iv_phone 的顶部对齐（动态调整 translationY）
            // 因为 iv_scan 当前位于 iv_phone 下方，需要向上移动到顶部
            val deltaY = binding.ivPhone.top - binding.ivScan.top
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

    override fun onDestroy() {
        super.onDestroy()
        cancelScanAnimation()
    }

    var point:Point?=null
    fun getScreenResolution() {
        point = Point()
        val windowManager = getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.currentWindowMetrics
            point!!.x = metrics.bounds.width()
            point!!.y = metrics.bounds.height()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealSize(point)
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getSize(point)
        }
    }
    var batteryHealth: String=""
    fun getBatteryHealth() {
        var batteryStatus= registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: Intent().also {
            }
        batteryHealth=when (batteryStatus.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
            BatteryManager.BATTERY_HEALTH_COLD -> getString(R.string.overcooling)
            BatteryManager.BATTERY_HEALTH_DEAD -> getString(R.string.damage)
            BatteryManager.BATTERY_HEALTH_GOOD -> getString(R.string.good)
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> getString(R.string.overheat)
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> getString(R.string.overvoltage)
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> getString(R.string.fault)
            else ->getString(R.string.unknown)
        }
    }






}