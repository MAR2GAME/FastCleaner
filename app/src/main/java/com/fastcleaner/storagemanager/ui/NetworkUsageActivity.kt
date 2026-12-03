package com.fastcleaner.storagemanager.ui

import android.text.TextUtils
import android.view.View
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.chad.library.adapter.base.BaseQuickAdapter
import com.chad.library.adapter.base.viewholder.BaseViewHolder
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.advertise.AdAreaKeys
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator.showInterstitial
import com.fastcleaner.storagemanager.bean.NetworkUsageType
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.base.command.log
import com.fastcleaner.storagemanager.base.command.readyGoThenKill
import com.fastcleaner.storagemanager.base.command.safeClick
import com.fastcleaner.storagemanager.bean.AppUsageMetric
import com.fastcleaner.storagemanager.bean.NetworkUsageEntry
import com.fastcleaner.storagemanager.bean.NetworkUsageSnapshot
import com.fastcleaner.storagemanager.databinding.ActivityNetworkUsageBinding
import com.fastcleaner.storagemanager.utils.NetworkUsageFormatter
import com.fastcleaner.storagemanager.utils.NetworkUsageProvider
import com.fastcleaner.storagemanager.utils.UsageAccessUtils
import com.fastcleaner.storagemanager.utils.UsageStatsHelper
import com.fastcleaner.storagemanager.view.UsageDataPermissionDialog
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.collections.get
import kotlin.collections.maxOfOrNull

import kotlin.text.toDouble

class NetworkUsageActivity : BaseViewActivity<ActivityNetworkUsageBinding>() {

    private lateinit var adapter:BaseQuickAdapter<NetworkUsageEntry, BaseViewHolder>

    private var maxBytes: Long = 0L


    private var currentType = NetworkUsageType.CELLULAR

    private var usageDataPermissionDialog: UsageDataPermissionDialog? = null

    private var loadJob: Job? = null


    override fun initializeActivity() {
        super.initializeActivity()
        val details=intent.extras?.getString("details")
        val referrer_name=intent.extras?.getString("referrer_name")
        if(!TextUtils.isEmpty( details)){
            log("enter_corefeatures_page",mapOf("details" to details!! ,"referrer_name" to referrer_name!!))
        }
        initAdapter()
        setupClickListeners()
        setupBackPressHandler()
    }

    fun initAdapter(){
        adapter=object :BaseQuickAdapter<NetworkUsageEntry, BaseViewHolder>(R.layout.item_network_usage){
            override fun convert(
                holder: BaseViewHolder,
                item: NetworkUsageEntry
            ) {
                holder.setImageDrawable(R.id.iv_app_icon,item.icon)
                holder.setText(R.id.tv_app_name,item.appName)
                holder.setText(R.id.tv_usage_value,NetworkUsageFormatter.formatBytes(
                    item.totalBytes,
                    resources.configuration.locales[0]
                ))
                holder.getView<ProgressBar>(R.id.progress_usage).progress=
                    if (maxBytes <= 0L) 0 else {
                        ((item.totalBytes.toDouble() / maxBytes.toDouble()) * 100).toInt()
                            .coerceAtLeast(2)
                    }
            }

        }

        binding.rvUsage.adapter=adapter
        binding.rvUsage.layoutManager= LinearLayoutManager(this@NetworkUsageActivity)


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
            AdAreaKeys.Interstitial.RETURN_FROM_NETWORK_USAGE_ADV
        ){
            readyGoThenKill(MainActivity::class.java)
        }
    }


    private fun setupClickListeners() {
        binding.ivBack.safeClick { onBack()}
        binding.tvCellularToday.safeClick {
            currentType = NetworkUsageType.CELLULAR
            renderMetricToggle()
            loadUsage()
        }
        binding.tvWifiToday.safeClick {
            currentType = NetworkUsageType.WIFI
            renderMetricToggle()
            loadUsage()
        }
    }

    private fun renderMetricToggle() {
        val selectedColor = ContextCompat.getColor(this, R.color.title_color)
        val unselectedColor = ContextCompat.getColor(this, R.color.hint_color)
        if(currentType == NetworkUsageType.CELLULAR){
            binding.tvCellularToday.setBackgroundResource(R.drawable.dialog_shape)
            binding.tvWifiToday.background=null
        }else{
            binding.tvWifiToday.setBackgroundResource(R.drawable.dialog_shape)
            binding.tvCellularToday.background=null
        }
        binding.tvCellularToday.setTextColor(
            if (currentType == NetworkUsageType.CELLULAR) selectedColor else unselectedColor
        )
        binding.tvWifiToday.setTextColor(
            if (currentType == NetworkUsageType.WIFI) selectedColor else unselectedColor
        )
    }



    override fun onResume() {
        super.onResume()
        updatePermissionState()
    }


    private fun updatePermissionState() {
        val hasAccess = UsageAccessUtils.hasUsageAccess(this)
        if (hasAccess) {
             loadUsage()
        } else {
            if (UsageStatsHelper.hasNavigatedBefore()) {
                finish()
            } else {
                if (usageDataPermissionDialog == null) {
                    usageDataPermissionDialog = UsageDataPermissionDialog(this)
                    usageDataPermissionDialog?.setOnClickListener(object :
                        UsageDataPermissionDialog.OnClickListener {
                        override fun onAllow() {
                            val success =
                                UsageStatsHelper.navigateToUsageAccessSettings(this@NetworkUsageActivity)
                            if (success) {
                                UsageStatsHelper.markNavigated()
                            } else {
                                Toast.makeText(
                                    this@NetworkUsageActivity,
                                    getString(R.string.unable_to_open_permission),
                                    Toast.LENGTH_SHORT
                                ).show()
                                finish()
                            }
                        }
                    })
                }
                usageDataPermissionDialog?.showDialog()
            }

        }
    }

    private fun loadUsage() {
        loadJob?.cancel()
        loadJob = lifecycleScope.launch {
            handleLoadingState(true)
            val snapshot = runCatching {
                NetworkUsageProvider.loadSnapshot(
                    this@NetworkUsageActivity,
                    currentType
                )
            }.getOrElse {
                NetworkUsageSnapshot(
                    usageType = currentType,
                    totalBytes = 0L,
                    rxBytes = 0L,
                    txBytes = 0L,
                    entries = emptyList()
                )
            }
            val locale =resources.configuration.locales[0]
            binding.tvTotalValue.text = NetworkUsageFormatter.formatBytes(snapshot.totalBytes, locale)
            binding.tvDownloadValue.text = NetworkUsageFormatter.formatBytes(snapshot.rxBytes, locale)
            binding.tvUploadValue.text = NetworkUsageFormatter.formatBytes(snapshot.txBytes, locale)
            maxBytes = snapshot.entries.maxOfOrNull { it.totalBytes } ?: 0L
            binding.tvEmpty.isVisible = snapshot.entries.isNullOrEmpty()
            adapter.setList(snapshot.entries)
            handleLoadingState(false)
        }
    }
    override fun onDestroy() {
        UsageStatsHelper.resetNavigatedFlag()
        loadJob?.cancel()
        loadJob = null
        usageDataPermissionDialog?.dismiss()
        usageDataPermissionDialog = null
        super.onDestroy()
    }


}