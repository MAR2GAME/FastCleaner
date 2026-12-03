package com.fastcleaner.storagemanager.ui

import android.annotation.SuppressLint
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.util.Log
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.databinding.DataBindingUtil.setContentView
import androidx.lifecycle.lifecycleScope
import com.fastcleaner.storagemanager.ui.MainActivity
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.adapter.ExpandableListAdapter
import com.fastcleaner.storagemanager.advertise.AdAreaKeys
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator.showInterstitial
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.base.command.log
import com.fastcleaner.storagemanager.base.command.rateUS
import com.fastcleaner.storagemanager.base.command.readyGoThenKill
import com.fastcleaner.storagemanager.base.command.safeClick
import com.fastcleaner.storagemanager.base.config.AppConfig
import com.fastcleaner.storagemanager.bean.CleanFilesBean
import com.fastcleaner.storagemanager.bean.JunkMotherBean
import com.fastcleaner.storagemanager.databinding.ActivityScanJunkBinding
import com.fastcleaner.storagemanager.utils.JunkFileScanner
import com.fastcleaner.storagemanager.utils.SizeUtil
import com.fastcleaner.storagemanager.view.CleanHintDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.greenrobot.eventbus.EventBus
import kotlin.jvm.java

class ScanJunkActivity : BaseViewActivity<ActivityScanJunkBinding>() {
    companion object {
        private const val MIN_SCAN_DISPLAY_TIME = 4000L
        private const val SCAN_UPDATE_INTERVAL = 200L
        private const val JUNK_CATEGORY_COUNT = 4
    }

    // UI State
    private var isScanning: Boolean = false
    private var isScanFinished: Boolean = false
    private var totalJunkSize: Long = 0
    private var scanStartTime: Long = 0

    // Adapter & Data
    private lateinit var expandableListAdapter: ExpandableListAdapter
    private val junkMotherBeans = mutableListOf<JunkMotherBean>()

    // Components
    private var cleanHintDialog: CleanHintDialog? = null
    private lateinit var scanner: JunkFileScanner


    // Coroutines
    private var scanJob: Job? = null
    private var timeJob: Job? = null


    override fun initializeActivity() {
        super.initializeActivity()
        initJunkData()
        initAdapter()
        setupBackPressHandler()
        startScanning()
        initializeViews()
    }

    private fun initializeViews() {
        val details=intent.extras?.getString("details")
        val referrer_name=intent.extras?.getString("referrer_name")
        if(!TextUtils.isEmpty( details)){
            log("enter_corefeatures_page",mapOf("details" to details!! ,"referrer_name" to referrer_name!!))
        }
        binding.ivScan.imageAssetsFolder = "images/"
        binding.ivScanBack.safeClick { onBack() }
        binding.tvRate.setOnClickListener { rateUS() }

    }

    private fun initJunkData() {
        val junkCategories = listOf(
            JunkMotherBean(getString(R.string.obsolete_files), R.mipmap.ic_obsolere,0, mutableListOf()),
            JunkMotherBean(getString(R.string.residuals), R.mipmap.ic_residuals,0, mutableListOf()),
            JunkMotherBean(getString(R.string.ad_junk), R.mipmap.ic_ad,0, mutableListOf()),
            JunkMotherBean(getString(R.string.trash_items), R.mipmap.ic_trash,0, mutableListOf())
        )
        junkMotherBeans.addAll(junkCategories)
        scanner = JunkFileScanner(this, junkMotherBeans)
    }

    private fun setupBackPressHandler() {
        onBackPressedDispatcher.addCallback(this,object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                onBack()
            }
        })
    }

    private fun onBack() {
        if (isScanning) {
            showScanningDialog()
        } else {
            handleBackAfterScan()
        }
    }

    private fun handleBackAfterScan() {
        if (totalJunkSize > 0) {
            showCleanHintDialog()
        } else {
            showInterstitial(
                this,
                AdAreaKeys.Interstitial.RETURN_FROM_JUNK_CLEAN_ADV
            ){
                readyGoThenKill(MainActivity::class.java)
            }
        }
    }
    private fun showCleanHintDialog() {
        val hint = createFormattedHintText()
        getOrCreateCleanHintDialog().toShow(hint, true)
    }

    private fun createFormattedHintText(): SpannableString {
        val formattedSize = SizeUtil.formatSize(totalJunkSize)
        val hintText = "$formattedSize ${getString(R.string.cleaning_in_progress)}"
        val hint = SpannableString(hintText)
        hint.setSpan(
            ForegroundColorSpan(getColor(R.color.theme_color)),
            0,
            formattedSize.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return hint
    }

    private fun showScanningDialog() {
        getOrCreateCleanHintDialog().toShow(getString(R.string.scanning_in_progress), false)
    }

    private fun getOrCreateCleanHintDialog(): CleanHintDialog {
        if (cleanHintDialog == null) {
            cleanHintDialog = CleanHintDialog(this).apply {
                setmOnClickListener(object : CleanHintDialog.onClickListener {
                    override fun onNext(isTodelete: Boolean) {
                        if (isTodelete) {
                            navigateToCleanFiles()
                        }
                    }

                    override fun onStop() {
                        readyGoThenKill(MainActivity::class.java)
                    }
                })
            }
        }
        return cleanHintDialog!!
    }

    private fun navigateToCleanFiles() {
        val bundle = Bundle()
        bundle.putString(AppConfig.NEXT_TAG, getString(R.string.remove_junk))
        if(totalJunkSize>0){
            EventBus.getDefault().postSticky(CleanFilesBean(totalJunkSize, junkMotherBeans))
            bundle.putString(AppConfig.TASK_TITLE, "" + SizeUtil.formatSize(totalJunkSize)+getString(R.string.junk_files))
            bundle.putString(AppConfig.TASK_CONTENT, getString(R.string.have_been_cleared))
            readyGoThenKill(CleanFilesActivity::class.java, bundle)
        }else{
            readyGoThenKill(FinishedActivity::class.java, bundle)
        }
    }
    private fun initAdapter() {
        expandableListAdapter = ExpandableListAdapter(this, junkMotherBeans)
        expandableListAdapter.setmonCheckChangeLister(createCheckChangeListener())
        binding.exJunk.setAdapter(expandableListAdapter)
    }

    private fun createCheckChangeListener(): ExpandableListAdapter.OnCheckChangeLister {
        return object : ExpandableListAdapter.OnCheckChangeLister {
            @SuppressLint("UseCompatLoadingForDrawables")
            override fun onCheckChange() {
                totalJunkSize = junkMotherBeans
                    .filter { it.isChecked }
                    .sumOf { it.size }

                updateCleanButtonState()
            }
        }
    }

    @SuppressLint("UseCompatLoadingForDrawables")
    private fun updateCleanButtonState() {
        if (totalJunkSize > 0) {
            binding.tvSize.text = SizeUtil.formatSize(totalJunkSize)
        } else {
            binding.tvSize.text = "0KB"
        }
    }


    private fun startScanning() {
        isScanning = true
        isScanFinished = false
        scanStartTime = System.currentTimeMillis()
        startScanJob()
        startTimeMonitoringJob()
    }

    private fun startTimeMonitoringJob() {
        timeJob = lifecycleScope.launch {
            while (isActive) {
                if (shouldFinishScan()) {
                    onScanFinished()
                    return@launch
                }
                delay(SCAN_UPDATE_INTERVAL)
            }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun onScanFinished() {
        isScanning = false
        updateJunkListVisibility()
        updateUIAfterScan()
    }



    @SuppressLint("UseCompatLoadingForDrawables")
    private fun updateUIAfterScan() {
        binding.ivScan.cancelAnimation()
        binding.ivScan.visibility=View.GONE
        binding.tvSize.visibility=View.VISIBLE
        binding.tvHint.visibility=View.VISIBLE
        binding.llHint.visibility=View.VISIBLE
        binding.btClean.background = getDrawable(R.drawable.btn_selector)
        binding.btClean.isClickable = true
        binding.btClean.isEnabled = true
        totalJunkSize = junkMotherBeans.sumOf { it.size }
        if (totalJunkSize > 0) {
            setupUIForJunkFound()
        } else {
            setupUIForNoJunk()
        }
        Log.e("weiyu","扫描结束")
        binding.btClean.safeClick {
            navigateToCleanFiles()
        }
    }
    @SuppressLint("UseCompatLoadingForDrawables")
    private fun setupUIForJunkFound() {
        binding.tvSize.text = SizeUtil.formatSize(totalJunkSize)
        binding.tvCleanHint.text = getString(R.string.junk_delete_hint)
        binding.ivCleanHint.setImageResource(R.mipmap.ic_clean_hint)
        binding.btClean.text=getString(R.string.clean_now)
        binding.tvRate.visibility = View.GONE
    }


    @SuppressLint("UseCompatLoadingForDrawables")
    private fun setupUIForNoJunk() {
        binding.tvSize.text = "0KB"
        binding.ivCleanHint.setImageResource(R.mipmap.ic_check)
        binding.tvCleanHint.text = getString(R.string.very_clean)
        binding.tvCleanHint.setTextColor(getColor(R.color.theme_color))
        binding.tvRate.visibility = View.VISIBLE
        binding.btClean.text=getString(R.string.ok)
    }

    private fun updateJunkListVisibility() {
        repeat(JUNK_CATEGORY_COUNT) { index ->
            junkMotherBeans[index].isShowCheck = true
        }
        expandableListAdapter.notifyDataSetChanged()
    }

    private fun shouldFinishScan(): Boolean {
        return isScanFinished &&
                (System.currentTimeMillis() - scanStartTime) > MIN_SCAN_DISPLAY_TIME
    }

    private fun startScanJob() {
        scanJob = lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    scanner.scanJunkFiles()
                }
            } catch (e: Exception) {
                // Handle scanning error - could show user feedback
                e.printStackTrace()
            } finally {
                isScanFinished = true
            }
        }
    }




    override fun onDestroy() {
        binding.ivScan.cancelAnimation()
        cleanHintDialog?.release()
        cleanHintDialog=null
        timeJob?.cancel()
        scanJob?.cancel()
        timeJob = null
        scanJob = null
        scanner.destroy()
        super.onDestroy()

    }






}