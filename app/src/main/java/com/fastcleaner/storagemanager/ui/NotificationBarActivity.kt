package com.fastcleaner.storagemanager.ui

import android.os.Bundle
import android.text.TextUtils
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.databinding.DataBindingUtil.setContentView
import androidx.recyclerview.widget.LinearLayoutManager
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.adapter.NotificationRecordAdapter
import com.fastcleaner.storagemanager.advertise.AdAreaKeys
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator.showInterstitial
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.base.command.log
import com.fastcleaner.storagemanager.base.command.readyGo
import com.fastcleaner.storagemanager.base.command.readyGoThenKill
import com.fastcleaner.storagemanager.base.command.safeClick
import com.fastcleaner.storagemanager.base.config.AppConfig
import com.fastcleaner.storagemanager.bean.NotificationBarEvent
import com.fastcleaner.storagemanager.bean.NotificationDashboardState
import com.fastcleaner.storagemanager.databinding.ActivityNotificationBarBinding
import com.fastcleaner.storagemanager.utils.NotificationBarStore
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode

class NotificationBarActivity : BaseViewActivity<ActivityNotificationBarBinding>(){
    private lateinit var notificationRecordAdapter: NotificationRecordAdapter


    override fun initializeActivity() {
        super.initializeActivity()
        val details=intent.extras?.getString("details")
        val referrer_name=intent.extras?.getString("referrer_name")
        if(!TextUtils.isEmpty( details)){
            log("enter_corefeatures_page",mapOf("details" to details!! ,"referrer_name" to referrer_name!!))
        }
        EventBus.getDefault().register(this)
        setupRecyclerView()
        setupBackPressHandler()
        setupClickListeners()
    }
    private fun setupClickListeners() {
        binding.ivScanBack.safeClick { onBack() }
        binding.ivSettings.safeClick { readyGo(NotificationBarConfigActivity::class.java) }
        binding.btnTidyUp.safeClick {
            val clearedCount = NotificationBarStore.clearBlockedNotifications(this)
            val bundle = Bundle()
            bundle.putString(AppConfig.NEXT_TAG, getString(R.string.notification_bar))
            bundle.putString(AppConfig.TASK_TITLE,getString(R.string.notification_cleared_count, clearedCount) )
            bundle.putString(AppConfig.TASK_CONTENT, getString(R.string.have_been_cleared))
            readyGoThenKill(TaskListActivity::class.java, bundle)
        }
    }

    private fun setupBackPressHandler() {
        onBackPressedDispatcher.addCallback(this,object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                onBack()
            }
        })
    }

    fun onBack(){
        showInterstitial(
            this,
            AdAreaKeys.Interstitial.RETURN_FROM_NOTIFICATION_CLEAN_ADV
        ){
            readyGoThenKill(MainActivity::class.java)
        }
    }


    override fun onResume() {
        super.onResume()
        NotificationBarStore.refresh(this)
        NotificationBarStore.observeState().observe(this, ::renderState)
    }


    private fun renderState(state: NotificationDashboardState) {
        binding.tvSummaryCount.text ="${state.totalBlockedCount}"
        binding.tvSummaryHint.text =
            getString(R.string.notification_showing_up_to, NotificationBarStore.MAX_BLOCKED_RECORDS)
        val records = state.blockedRecords.sortedByDescending { it.postedAt }
        notificationRecordAdapter.submitList(records)
        binding.tvEmpty.visibility = if (records.isEmpty()) View.VISIBLE else View.GONE
        binding.btnTidyUp.isEnabled = records.isNotEmpty()
        binding.btnTidyUp.alpha = if (records.isEmpty()) 0.5f else 1f
    }

    private fun setupRecyclerView() {
        notificationRecordAdapter = NotificationRecordAdapter(this)
        binding.rvNotifications.apply {
            adapter = notificationRecordAdapter
            layoutManager = LinearLayoutManager(this@NotificationBarActivity)
            setHasFixedSize(true)
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun onMessageEvent(event: NotificationBarEvent) {
        finish()
    }

    override fun onDestroy() {
        EventBus.getDefault().unregister(this)
        super.onDestroy()
    }

}