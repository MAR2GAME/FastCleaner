package com.fastcleaner.storagemanager.ui.fragment

import androidx.lifecycle.lifecycleScope
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.advertise.AdAreaKeys
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator.showInterstitial
import com.fastcleaner.storagemanager.base.command.getFunctionBundle
import com.fastcleaner.storagemanager.base.command.log
import com.fastcleaner.storagemanager.base.command.readyGo
import com.fastcleaner.storagemanager.base.fragment.BaseMvvmFragment
import com.fastcleaner.storagemanager.bean.StorageInfo
import com.fastcleaner.storagemanager.bean.ToScanEvent
import com.fastcleaner.storagemanager.databinding.FragmentHomeBinding
import com.fastcleaner.storagemanager.ui.AntiVirusActivity
import com.fastcleaner.storagemanager.ui.AppUsageActivity
import com.fastcleaner.storagemanager.ui.NetworkScanActivity
import com.fastcleaner.storagemanager.ui.NetworkSpeedActivity
import com.fastcleaner.storagemanager.ui.NetworkUsageActivity
import com.fastcleaner.storagemanager.utils.SizeUtil
import com.fastcleaner.storagemanager.viewmodel.HomeFragmentViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.greenrobot.eventbus.EventBus
import kotlin.jvm.java

class HomeFragment: BaseMvvmFragment<FragmentHomeBinding, HomeFragmentViewModel>() {
    override fun getViewModelClass(): Class<HomeFragmentViewModel> = HomeFragmentViewModel::class.java

    companion object {
        private const val ANIMATION_DURATION = 1300L
        private const val ANIMATION_STEPS = 50
    }


    override fun init() {
        setupObservers()
        setOnclick()

    }

    private fun setOnclick(){
        binding.btClean.setOnClickListener {
            EventBus.getDefault().post(ToScanEvent(getString(R.string.remove_junk)))
        }
        binding.rlVirus.setOnClickListener {
            log("click_corefeatures_btn",mapOf("details" to "antiVirus","referrer_name" to "homepage"))
            showInterstitial(
                requireActivity(),
                AdAreaKeys.Interstitial.ENTER_VIRUS
            ){
                requireActivity().readyGo(AntiVirusActivity::class.java,getFunctionBundle("antiVirus","homepage") )
            }
        }
        binding.rlAppUsage.setOnClickListener {
            log("click_corefeatures_btn",mapOf("details" to "appUsage","referrer_name" to "homepage"))
            showInterstitial(
                requireActivity(),
                AdAreaKeys.Interstitial.ENTER_APP_USAGE
            ){
                requireActivity().readyGo(AppUsageActivity::class.java,getFunctionBundle("appUsage","homepage") )
            }
        }
        binding.rlSpeed.setOnClickListener {
            log("click_corefeatures_btn",mapOf("details" to "networkSpeed","referrer_name" to "homepage"))
            showInterstitial(
                requireActivity(),
                AdAreaKeys.Interstitial.ENTER_NETWORK_SPEED
            ){
                requireActivity().readyGo(NetworkSpeedActivity::class.java,getFunctionBundle("networkSpeed","homepage"))
            }
        }
        binding.rlScan.setOnClickListener {
            log("click_corefeatures_btn",mapOf("details" to "networkScan","referrer_name" to "homepage"))
            showInterstitial(
                requireActivity(),
                AdAreaKeys.Interstitial.ENTER_NETWORK_SCAN
            )
            {
                requireActivity().readyGo(NetworkScanActivity::class.java,getFunctionBundle("networkScan","homepage"))
            }
        }
        binding.rlUsage.setOnClickListener {
            log("click_corefeatures_btn",mapOf("details" to "networkUsage","referrer_name" to "homepage"))
            showInterstitial(
                requireActivity(),
                AdAreaKeys.Interstitial.ENTER_NETWORK_USAGE
            ){
                requireActivity().readyGo(NetworkUsageActivity::class.java,getFunctionBundle("networkUsage","homepage"))
            }
        }

    }

    private fun setupObservers() {
        viewModel.infoData.observe(viewLifecycleOwner) { info ->
            updateStorageInfo(info)
        }
        viewModel.getStorageInfo()
    }

    private fun updateStorageInfo(storageInfo: StorageInfo) {
        if (storageInfo.usagePercentage > 0) {
            binding.tvMemory.text =
                "${SizeUtil.formatSize(storageInfo.usedSpace)}/${SizeUtil.formatSize(storageInfo.totalSpace)}"
            lifecycleScope.launch {
                animateProgressBar(storageInfo.usagePercentage)
            }
        }
    }

    private suspend fun animateProgressBar(targetPercentage: Float) {
        val delayPerStep = ANIMATION_DURATION / ANIMATION_STEPS
        val increment = targetPercentage / Companion.ANIMATION_STEPS
        for (i in 1..ANIMATION_STEPS) {
            val progress = i * increment
            binding.rotatingRingView.setProgress(progress)
            binding.tvUsagePercentage.text = "${progress.toInt()}%"
            delay(delayPerStep)
        }
        binding.rotatingRingView.setProgress(targetPercentage)
        binding.tvUsagePercentage.text = "${targetPercentage.toInt()}%"
    }


}