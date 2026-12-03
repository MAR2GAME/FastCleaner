package com.fastcleaner.storagemanager.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.adapter.ViewPagerAdapter
import com.fastcleaner.storagemanager.advertise.AdAreaKeys
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator.showInterstitial
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.base.command.REQUEST_CODE_MANAGE_STORAGE
import com.fastcleaner.storagemanager.base.command.REQUEST_CODE_STORAGE_PERMISSION
import com.fastcleaner.storagemanager.base.command.checkAndRequestPermissions
import com.fastcleaner.storagemanager.base.command.checkNotificationPermission
import com.fastcleaner.storagemanager.base.command.getFunctionBundle
import com.fastcleaner.storagemanager.base.command.hasStoragePermission
import com.fastcleaner.storagemanager.base.command.log
import com.fastcleaner.storagemanager.base.command.openAppSettings
import com.fastcleaner.storagemanager.base.command.rateUS
import com.fastcleaner.storagemanager.base.command.readyGo
import com.fastcleaner.storagemanager.base.config.AppConfig
import com.fastcleaner.storagemanager.bean.ToScanEvent
import com.fastcleaner.storagemanager.databinding.ActivityMainBinding
import com.fastcleaner.storagemanager.utils.AppPrefsUtils
import com.fastcleaner.storagemanager.utils.AppUpdateHelper
import com.fastcleaner.storagemanager.view.ExitDialog
import com.fastcleaner.storagemanager.view.NotificationDialog
import com.fastcleaner.storagemanager.view.RateUsDialog
import com.fastcleaner.storagemanager.view.RequestPermissionDialog
import com.google.android.play.core.install.model.AppUpdateType
import com.mar2sdk.core.notify.NotificationUtil
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode
import kotlin.jvm.java

class MainActivity : BaseViewActivity<ActivityMainBinding> (){
    companion object {
        const val TAB_HOME = 0
        const val TAB_TOOL = 1
        const val TAB_SETTING = 2
    }
    private var currentTabPosition = 0
    private lateinit var viewPagerAdapter: ViewPagerAdapter
    private var requestPermissionDialog: RequestPermissionDialog? = null


    private var notificationDialog: NotificationDialog? = null
    private var exitDialog: ExitDialog? = null
    private lateinit var appUpdateHelper: AppUpdateHelper
    private var rateUsDialog: RateUsDialog?=null


    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            log("agree_push_permission")
            ensurePersistentNotificationRunning()
        } else {
            log("disagree_push_permission")
            Toast.makeText(this, getString(R.string.notification_dialog_hint), Toast.LENGTH_SHORT)
                .show()
            val isPermanentlyDenied = !ActivityCompat.shouldShowRequestPermissionRationale(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            )
            if (isPermanentlyDenied) {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                }
                startActivity(intent)
            }
        }
    }

    private fun showNotificationPermissionDialog() {
        if (notificationDialog == null) {
            notificationDialog = NotificationDialog(this)
            notificationDialog!!.setmOnClickListener(object : NotificationDialog.onClickListener {
                override fun onAllow() {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            })
        }
        notificationDialog!!.toShow()
    }

    private data class TabConfig(
        val selectedIcon: Int,
        val selectedColor: Int,
        val normalIcon: Int,
        val normalColor: Int
    )


    override fun initializeActivity() {
        super.initializeActivity()
        EventBus.getDefault().register(this)
        appUpdateHelper = AppUpdateHelper(
            context = this.applicationContext,
            coroutineScope = lifecycleScope,
            updateRequestCode = AppUpdateHelper.UPDATE_REQUEST_CODE
        )
        initViewPager()
        initTabLayout()
        setupBackPressHandler()
        binding.ivSetting.setOnClickListener {
            readyGo(SettingActivity::class.java)
        }
        if (!checkNotificationPermission(this)) {
            showNotificationPermissionDialog()
        }
    }





    fun toScanActivity() {
        if (!hasStoragePermission()) {
            showStoragePermissionDialog(getString(R.string.remove_junk)) {
                AdvertisePageMediator.suppressNextForegroundOpenAd()
                lifecycleScope.launch {
                    delay(200)
                    readyGo(TransparentActivity::class.java)
                }
            }
        } else {
            showInterstitial(
                this,
                AdAreaKeys.Interstitial.ENTER_JUNK_CLEAN

            )  {
                readyGo(ScanJunkActivity::class.java,getFunctionBundle("junkClean","homepage"))
            }

        }
    }


    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQUEST_CODE_MANAGE_STORAGE -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
                    onGetStoragePermission()
                }else{
                    log("disagree_filemanage_permission")
                    val isPermanentlyDenied = !ActivityCompat.shouldShowRequestPermissionRationale(
                        this,
                        Manifest.permission.READ_EXTERNAL_STORAGE
                    )
                    if (isPermanentlyDenied) {
                        openAppSettings(this@MainActivity, packageName)
                    }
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
        }else{
            log("disagree_filemanage_permission")
            val isPermanentlyDenied = !ActivityCompat.shouldShowRequestPermissionRationale(
                this,
                Manifest.permission.READ_EXTERNAL_STORAGE
            )
            if (isPermanentlyDenied) {
                openAppSettings(this@MainActivity, packageName)
            }
        }
    }


    fun onGetStoragePermission() {
        log("agree_filemanage_permission")
        lifecycleScope.launch {
            delay(100)
            when (toTag) {
                getString(R.string.remove_junk) -> {
                    showInterstitial(
                        this@MainActivity,
                        AdAreaKeys.Interstitial.ENTER_JUNK_CLEAN

                    )  {
                        readyGo(ScanJunkActivity::class.java,getFunctionBundle("junkClean","homepage"))
                    }
                }
                else -> {
                    val bundle = Bundle().apply {
                        putString(AppConfig.NEXT_TAG, toTag)
                    }
                    readyGo(LoadingActivity::class.java, bundle)
                }
            }

        }
    }

    private var toTag = ""
    private fun showStoragePermissionDialog(tag: String, onPermissionGranted: () -> Unit) {
        if (requestPermissionDialog == null) {
            requestPermissionDialog = RequestPermissionDialog(this).apply {
                setmOnClickListener(object : RequestPermissionDialog.onClickListener {
                    override fun onAllow() {
                        toTag = tag
                        checkAndRequestPermissions(Manifest.permission.READ_EXTERNAL_STORAGE) {
                            onPermissionGranted()
                        }
                    }
                })
            }
        }
        requestPermissionDialog!!.toShow()
    }

    private fun setupBackPressHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if(AppPrefsUtils.getBoolean("isFirstExit",true)){
                    if(rateUsDialog==null){
                        rateUsDialog= RateUsDialog(this@MainActivity)
                        rateUsDialog!!.setOnRateClickListener(object : RateUsDialog.OnRateClickListener{
                            override fun onRateClicked(rating: Int) {
                                Toast.makeText(this@MainActivity, getString(R.string.feedback), Toast.LENGTH_SHORT)
                                    .show()
                                if(rating==5){
                                    rateUS()
                                }
                                rateUsDialog!!.dismiss()

                            }
                        })
                    }
                    AppPrefsUtils.commitBoolean("isFirstExit",false)
                    rateUsDialog!!.showDialog()
                }else{
                    if (exitDialog == null) {
                        exitDialog = ExitDialog(this@MainActivity)
                        exitDialog!!.setmOnClickListener(object : ExitDialog.onClickListener {
                            override fun onNext() {
                                finish()
                            }
                        })
                    }
                    exitDialog!!.toShow()
                }
            }
        })
    }


    private fun initViewPager() {
        viewPagerAdapter = ViewPagerAdapter(this)
        binding.viewPager.apply {
            adapter = viewPagerAdapter
            isUserInputEnabled = false
        }
    }
    private fun initTabLayout() {
        binding.rlHome.setOnClickListener { selectTab(TAB_HOME) }
        binding.rlBox.setOnClickListener { selectTab(TAB_TOOL) }
        selectTab(TAB_HOME)
    }

    private fun selectTab(position: Int) {
        if (currentTabPosition == position) return
        currentTabPosition = position
        binding.viewPager.setCurrentItem(position, false)
        updateTabUI()
    }

    private fun updateTabUI() {
        val tabList = listOf(
            TabConfig(
                R.mipmap.ic_home_check, R.color.theme_color,
                R.mipmap.ic_home_nor, R.color.hint_color
            ),
            TabConfig(
                R.mipmap.ic_box_check, R.color.theme_color,
                R.mipmap.ic_box_nor, R.color.hint_color
            ),
        )
        setTabState(binding.icHome, binding.tvHome, currentTabPosition == TAB_HOME, tabList[0])
        setTabState(
            binding.icBox,
            binding.tvBox,
            currentTabPosition == TAB_TOOL,
            tabList[1]
        )
    }

    private fun setTabState(
        icon: ImageView,
        text: TextView,
        isSelected: Boolean,
        config: TabConfig
    ) {
        if (isSelected) {
            icon.setImageResource(config.selectedIcon)
            text.setTextColor(getColorCompat(config.selectedColor))
        } else {
            icon.setImageResource(config.normalIcon)
            text.setTextColor(getColorCompat(config.normalColor))
        }
    }

    private fun getColorCompat(colorRes: Int): Int {
        return ContextCompat.getColor(this, colorRes)
    }

    override fun onResume() {
        super.onResume()
        log("enter_homepage")
        ensurePersistentNotificationRunning()
        appUpdateHelper.setCurrentActivity(this)
        // 优先检查即时更新（强制更新）
        appUpdateHelper.onResume(this)
        appUpdateHelper.checkAndStartUpdate(this, AppUpdateType.IMMEDIATE)
    }
    override fun onPause() {
        super.onPause()
        appUpdateHelper.clearCurrentActivity()
    }

    private fun ensurePersistentNotificationRunning() {
        if (checkNotificationPermission(this)){
            NotificationUtil.startFGS()
        }

    }


    @Subscribe(threadMode = ThreadMode.MAIN)
    fun onMessageEvent(event: ToScanEvent) {
        when (event.tag) {
            getString(R.string.remove_junk) -> toScanActivity()
            else->{
                toLoadActivity(event.tag)
            }
        }
    }


    fun toLoadActivity(tag:String){
        if (!hasStoragePermission()) {
            showStoragePermissionDialog(tag) {
                AdvertisePageMediator.suppressNextForegroundOpenAd()
                lifecycleScope.launch {
                    delay(200)
                    readyGo(TransparentActivity::class.java)
                }
            }
        } else {
            val bundle = Bundle().apply {
                putString(AppConfig.NEXT_TAG, tag)
                putString("details", getKey(tag))
                putString("referrer_name", "homepage")
            }
            readyGo(LoadingActivity::class.java, bundle)
        }
    }

    fun getKey(tag:String):String{
        return when(tag){
            getString(R.string.images)->"imageClean"
            getString(R.string.video)->"videoClean"
            getString(R.string.audio)->"audioClean"
            getString(R.string.screenshot_manager)->"screenshotClean"
            getString(R.string.apk)->"apkClean"
           else->"largeFileClean"
        }

    }



    override fun onDestroy() {
        super.onDestroy()
        EventBus.getDefault().unregister(this)
        notificationDialog?.release()
        notificationDialog=null
        appUpdateHelper.cleanup()
        requestPermissionDialog?.release()
        requestPermissionDialog=null
        rateUsDialog?.release()
        rateUsDialog=null
        exitDialog?.release()
        exitDialog=null
    }























}
