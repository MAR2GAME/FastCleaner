package com.fastcleaner.storagemanager.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import android.util.Log
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.widget.ViewPager2
import com.bumptech.glide.Glide
import com.chad.library.adapter.base.BaseQuickAdapter
import com.chad.library.adapter.base.viewholder.BaseViewHolder
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.advertise.AdAreaKeys
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator.showInterstitial
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.base.command.log
import com.fastcleaner.storagemanager.base.command.readyGo
import com.fastcleaner.storagemanager.base.command.readyGoThenKill
import com.fastcleaner.storagemanager.base.command.safeClick
import com.fastcleaner.storagemanager.bean.GuideItem
import com.fastcleaner.storagemanager.databinding.ActivityNotificationBarHintBinding
import com.fastcleaner.storagemanager.utils.NotificationAccessUtils
import com.fastcleaner.storagemanager.utils.NotificationBarStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.jvm.java

class NotificationBarHintActivity : BaseViewActivity<ActivityNotificationBarHintBinding>() {
    private lateinit var guideAdapter: BaseQuickAdapter<GuideItem, BaseViewHolder>

    private var autoScrollJob: Job? = null

    private val guideItems by lazy { createGuideItems() }
    var isToTask = false
    override fun initializeActivity() {
        super.initializeActivity()
        val details=intent.extras?.getString("details")
        val referrer_name=intent.extras?.getString("referrer_name")
        if(!TextUtils.isEmpty( details)){
            log("enter_corefeatures_page",mapOf("details" to details!! ,"referrer_name" to referrer_name!!))
        }
        binding.ivScanBack.setOnClickListener {
            onBack()
        }
        binding.btnTidyUp.safeClick {
            isToTask = false
            toSetting()
        }
        setupViewPager()
        setupBackPressHandler()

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

    private fun setupViewPager() {
        guideAdapter = createGuideAdapter()
        with(binding.viewPager) {
            adapter = guideAdapter
            registerOnPageChangeCallback(pageChangeCallback)
        }
        guideAdapter.setList(guideItems)
    }
    private fun stopAutoScroll() {
        autoScrollJob?.cancel()
        autoScrollJob = null
    }

    private fun createGuideItems(): List<GuideItem> {
        return listOf(
            GuideItem(R.mipmap.guide_bg1),
            GuideItem(R.mipmap.guide_bg2),
                    GuideItem(R.mipmap.guide_bg3)
        )
    }

    private val pageChangeCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            updateHintText(position)
        }
    }

    private fun updateHintText(position: Int) {
        with(binding) {
            tvHint.text = when(position){
                0->getString(R.string.notification_bar_hint1)
                1->getString(R.string.notification_bar_hint2)
                else->getString(R.string.notification_bar_hint3)
            }
        }
    }

    private fun createGuideAdapter(): BaseQuickAdapter<GuideItem, BaseViewHolder> {
        return object : BaseQuickAdapter<GuideItem, BaseViewHolder>(R.layout.item_guide) {
            override fun convert(holder: BaseViewHolder, item: GuideItem) {
                Glide.with(holder.itemView.context)
                    .load(item.imageRes)
                    .into(holder.getView(R.id.ivGuide))
            }
        }
    }


    override fun onResume() {
        super.onResume()
        if (isToTask) {
            val dashboardState = NotificationBarStore.loadState(this)
            if (dashboardState.listenerEnabled ){
                if (dashboardState.hasConfiguredTargets&&dashboardState.blockingEnabled) {
                    readyGoThenKill(NotificationBarActivity::class.java)
                } else {
                    readyGoThenKill(NotificationBarConfigActivity::class.java)
                }
            }
        }else{
            startAutoScroll()
        }
    }

    override fun onPause() {
        // 页面不可见时停止轮播，避免内存泄漏与后台误触发
        stopAutoScroll()
        super.onPause()
    }

    /**
     * 每隔 1s 自动切换到下一页；
     * 当到达最后一页后，再等待 1s 执行 toSetting()
     */
    private fun startAutoScroll() {
        if (autoScrollJob?.isActive == true) return
        autoScrollJob = lifecycleScope.launch {
            while (isActive) {
                // 每次切换前等待 1s
                delay(AUTO_SCROLL_INTERVAL)

                val lastIndex = guideAdapter.itemCount - 1
                if (lastIndex < 0) break

                if (binding.viewPager.currentItem >= lastIndex) {
                    // 已经是最后一页，再等 1s 后跳设置页（本次循环的 delay 已满足）
                    toSetting()
                    break
                }
                // 平滑切换到下一页
                binding.viewPager.setCurrentItem(binding.viewPager.currentItem + 1, true)
            }
        }
    }

    fun toSetting() {
        // 防止自动轮播与手动点击重复触发
        if (isToTask) return
        isToTask = true
        stopAutoScroll()
        lifecycleScope.launch {
            NotificationAccessUtils.openNotificationListenerSettings(this@NotificationBarHintActivity)
            delay(200)
            readyGo(ToNotificationBarSettingActivity::class.java)
        }
    }

    override fun onDestroy() {
        stopAutoScroll()
        binding.viewPager.unregisterOnPageChangeCallback(pageChangeCallback)
        super.onDestroy()

    }
    companion object {
        /** 自动轮播间隔 */
        private const val AUTO_SCROLL_INTERVAL = 1000L
    }

}