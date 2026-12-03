package com.fastcleaner.storagemanager.ui

import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.databinding.DataBindingUtil.setContentView
import androidx.lifecycle.lifecycleScope
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.advertise.AdAreaKeys
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator.showInterstitial
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.base.command.getFunctionBundle
import com.fastcleaner.storagemanager.base.command.hasStoragePermission
import com.fastcleaner.storagemanager.base.command.log
import com.fastcleaner.storagemanager.base.command.readyGo
import com.fastcleaner.storagemanager.base.command.readyGoThenKill
import com.fastcleaner.storagemanager.base.config.AppConfig
import com.fastcleaner.storagemanager.bean.TaskListBean
import com.fastcleaner.storagemanager.bean.ToScanEvent
import com.fastcleaner.storagemanager.databinding.ActivityNetworkSpeedResultBinding
import com.fastcleaner.storagemanager.utils.AppPrefsUtils
import com.fastcleaner.storagemanager.utils.NotificationBarStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.greenrobot.eventbus.EventBus
import kotlin.jvm.java

class NetworkSpeedResultActivity : BaseViewActivity<ActivityNetworkSpeedResultBinding>() {
    var taskListBeans: MutableList<TaskListBean> = mutableListOf()


    override fun initializeActivity() {
        super.initializeActivity()
        binding.tvDownloadValue.text=intent.getStringExtra("downloadMbps")
        binding.tvUploadValue.text=intent.getStringExtra("uploadMbps")
        log("corefeatures_finish",mapOf("details" to "networkSpeed"))
        lifecycleScope.launch {
            delay(500)
            showInterstitial(this@NetworkSpeedResultActivity, AdAreaKeys.Interstitial.NETWORK_SPEED_FINISH){

            }
        }
       initTask()
        val randomSelected = taskListBeans.shuffled().take(2)
        binding.tvTask1.text=randomSelected[0].title
        binding.tvHint1.text=randomSelected[0].hint
        binding.ivTask1.setImageResource(randomSelected[0].res)
        binding.btNext1.text=randomSelected[0].next
        binding.btNext1.setOnClickListener {
            toNext(randomSelected[0].clazz)
        }
        binding.tvTask2.text=randomSelected[1].title
        binding.tvHint2.text=randomSelected[1].hint
        binding.ivTask2.setImageResource(randomSelected[1].res)
        binding.btNext2.text=randomSelected[1].next
        binding.btNext2.setOnClickListener {
            toNext(randomSelected[1].clazz)
        }
        setupBackPressHandler()
        binding.ivBack.setOnClickListener {  onBack() }

    }




    fun toNext(clazz: Class<*>) {
        when (clazz) {
            ScanJunkActivity::class.java -> {
                log("click_corefeatures_btn",mapOf("details" to "junkClean","referrer_name" to "taskcompleted"))
                if (!hasStoragePermission()) {
                    EventBus.getDefault().post(ToScanEvent(getString(R.string.remove_junk)))
                    readyGoThenKill(MainActivity::class.java)
                } else {
                    showInterstitial(
                        this,
                        AdAreaKeys.Interstitial.ENTER_JUNK_CLEAN

                    ) {
                        readyGoThenKill(ScanJunkActivity::class.java,getFunctionBundle("junkClean","taskcompleted"))
                    }
                }
            }
            NotificationBarConfigActivity::class.java -> {
                log("click_corefeatures_btn",mapOf("details" to "notificationClean","referrer_name" to "taskcompleted"))
                showInterstitial(
                    this,
                    AdAreaKeys.Interstitial.ENTER_NOTIFICATION_CLEAN
                )  {
                    val dashboardState = NotificationBarStore.loadState(this)
                    if (dashboardState.listenerEnabled) {
                        if(dashboardState.hasConfiguredTargets&&dashboardState.blockingEnabled){
                          readyGoThenKill(NotificationBarActivity::class.java)
                        }else{
                            readyGoThenKill(NotificationBarConfigActivity::class.java)
                        }
                    } else {
                        readyGoThenKill(NotificationBarHintActivity::class.java)
                    }
                }
            }
            AppUsageActivity::class.java -> {
                log("click_corefeatures_btn",mapOf("details" to "appUsage","referrer_name" to "taskcompleted"))
                showInterstitial(
                    this,
                    AdAreaKeys.Interstitial.ENTER_APP_USAGE
                )
                {
                    readyGoThenKill(AppUsageActivity::class.java,getFunctionBundle("appUsage","taskcompleted"))
                }
            }

            NetworkScanActivity::class.java -> {
                log("click_corefeatures_btn",mapOf("details" to "networkScan","referrer_name" to "taskcompleted"))
                showInterstitial(
                    this,
                    AdAreaKeys.Interstitial.ENTER_NETWORK_SCAN
                )
                {
                    readyGoThenKill(NetworkScanActivity::class.java,getFunctionBundle("networkScan","taskcompleted"))
                }

            }

            NetworkSpeedActivity::class.java -> {
                log("click_corefeatures_btn",mapOf("details" to "networkSpeed","referrer_name" to "taskcompleted"))
                showInterstitial(
                    this,
                    AdAreaKeys.Interstitial.ENTER_NETWORK_SPEED
                ){
                    readyGoThenKill(NetworkSpeedActivity::class.java,getFunctionBundle("networkSpeed","taskcompleted"))
                }
            }
            NetworkUsageActivity::class.java -> {
                log("click_corefeatures_btn",mapOf("details" to "networkUsage","referrer_name" to "taskcompleted"))
                showInterstitial(
                    this,
                    AdAreaKeys.Interstitial.ENTER_NETWORK_USAGE
                ){
                    readyGoThenKill(NetworkUsageActivity::class.java,getFunctionBundle("networkUsage","taskcompleted"))
                }
            }
            AntiVirusActivity::class.java -> {
                log("click_corefeatures_btn",mapOf("details" to "antiVirus","referrer_name" to "taskcompleted"))
                showInterstitial(
                    this,
                    AdAreaKeys.Interstitial.ENTER_VIRUS
                ){
                    readyGoThenKill(AntiVirusActivity::class.java,getFunctionBundle("antiVirus","taskcompleted"))
                }
            }

            BatteryInfoActivity::class.java -> {
                log("click_corefeatures_btn",mapOf("details" to "batteryInfo","referrer_name" to "taskcompleted"))
               showInterstitial(this,AdAreaKeys.Interstitial.ENTER_BATTERY_INFO){
                    val bundle = Bundle().apply {
                        putString(AppConfig.NEXT_TAG, getString(R.string.battery_info))
                        putString("details", "batteryInfo")
                        putString("referrer_name", "taskcompleted")
                    }
                    readyGoThenKill(LoadingActivity::class.java, bundle)
                }
            }
        }


    }

    private fun setupBackPressHandler() {
        onBackPressedDispatcher.addCallback(this,object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                onBack()
            }
        })
    }

    fun  onBack(){
        showInterstitial(
            this,
            AdAreaKeys.Interstitial.RETURN_FROM_NETWORK_SPEED_ADV
        ){
            readyGoThenKill(MainActivity::class.java)
        }
    }

    fun  initTask(){
        taskListBeans.add(
            TaskListBean(
                getString(R.string.remove_junk),
                R.mipmap.ic_clean,
                getString(R.string.remove_junk),
                getString(R.string.remove_junk_hint),
                ScanJunkActivity::class.java,
                getString(R.string.scan_now)
            )
        )
        taskListBeans.add(
            TaskListBean(
                getString(R.string.notification_bar),
                R.mipmap.ic_bar,
                getString(R.string.notification_bar),
                getString(R.string.notification_bar_hint),
                NotificationBarConfigActivity::class.java,
                getString(R.string.check_now)
            )
        )
        taskListBeans.add(
            TaskListBean(
                getString(R.string.app_usage),
                R.mipmap.ic_appusage,
                getString(R.string.app_usage),
                getString(R.string.app_usage_hint),
                AppUsageActivity::class.java,
                getString(R.string.view_now)
            )
        )
        taskListBeans.add(
            TaskListBean(
                getString(R.string.network_scan),
                R.mipmap.ic_nt_scan,
                getString(R.string.network_scan),
                getString(R.string.network_scan_hint),
                NetworkScanActivity::class.java,
                getString(R.string.scan_now)
            )
        )
        taskListBeans.add(
            TaskListBean(
                getString(R.string.network_usage), R.mipmap.ic_nt_usage,
                getString(R.string.network_usage), getString(R.string.app_usage_hint),
                NetworkUsageActivity::class.java, getString(R.string.view_now)
            )
        )
        taskListBeans.add(
            TaskListBean(
                getString(R.string.battery_info), R.mipmap.ic_bt,
                getString(R.string.battery_info), getString(R.string.battery_info_hint),
                BatteryInfoActivity::class.java, getString(R.string.view_now)
            )
        )
        taskListBeans.add(
            TaskListBean(
                getString(R.string.anti_virus), R.mipmap.ic_vrius,
                getString(R.string.anti_virus), getString(R.string.deep_scan),
                AntiVirusActivity::class.java, getString(R.string.scan_now)
            )
        )
    }

}