package com.fastcleaner.storagemanager.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.Log
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.databinding.DataBindingUtil.setContentView
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.chad.library.adapter.base.BaseQuickAdapter
import com.chad.library.adapter.base.viewholder.BaseViewHolder
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.advertise.AdAreaKeys
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator.showInterstitial
import com.fastcleaner.storagemanager.base.activity.BaseMvvmActivity
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.base.command.getAppIcon
import com.fastcleaner.storagemanager.base.command.openAppSettings
import com.fastcleaner.storagemanager.base.command.readyGoThenKill
import com.fastcleaner.storagemanager.base.command.safeDelete
import com.fastcleaner.storagemanager.base.config.AppConfig
import com.fastcleaner.storagemanager.databinding.ActivityScanVirusResultBinding
import com.fastcleaner.storagemanager.receiver.CustomAppUninstallReceiver
import com.fastcleaner.storagemanager.utils.ActivityManagerUtils
import com.fastcleaner.storagemanager.view.CleanHintDialog
import com.fastcleaner.storagemanager.view.DeleteVirusFileDialog
import com.fastcleaner.storagemanager.viewmodel.QuickScanVirusViewModel
import com.trustlook.sdk.data.AppInfo
import java.io.File
import kotlin.jvm.java

class ScanVirusResultActivity : BaseMvvmActivity<ActivityScanVirusResultBinding, QuickScanVirusViewModel>(){

    private lateinit var virusAdapter: VirusAdapter

    private var deleteVirusFileDialog: DeleteVirusFileDialog? = null

    private val uninstallReceiver = CustomAppUninstallReceiver()
    private var isAdb: Boolean = false
    private var isNavigatingToNoVirus = false   // 防止重复跳转

    override fun init() {

        val list = getVirusListSafely()
        if (!list.isNullOrEmpty()) {
            initAdapter(list)
        }else{
            initAdapter(arrayListOf())
        }
        initializeUninstallReceiver()
        initViewModel()
        setupBackPressHandler()
        initClickListener()
    }

    private fun initializeUninstallReceiver() {
        uninstallReceiver.addOnUninstallListener(object :
            CustomAppUninstallReceiver.OnUninstallListener {
            override fun onAppUninstalled(packageName: String) {
                handleAppUninstalled(packageName)
            }
        })
        registerReceiver(
            uninstallReceiver,
            IntentFilter(Intent.ACTION_PACKAGE_REMOVED).apply {
                addDataScheme("package")
            }
        )
    }
    private fun handleAppUninstalled(packageName: String) {
        val cachedAppList = virusAdapter.data.filterNot { it.packageName == packageName }
        virusAdapter.setList(cachedAppList)
        updateHint()
    }

    /**
     * 安全获取 Intent 中的病毒列表，避免类型转换崩溃
     */
    private fun getVirusListSafely(): ArrayList<AppInfo>? {
        val rawList = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.extras?.getSerializable("virus_list", ArrayList::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.extras?.getSerializable("virus_list")
        } as? ArrayList<*>
        // 过滤出 AppInfo 类型，并转为新 ArrayList
        return rawList?.filterIsInstance<AppInfo>()?.toCollection(ArrayList())
    }
    private fun initAdapter(data: ArrayList<AppInfo>) {
        virusAdapter = VirusAdapter()
        binding.rcData.apply {
            adapter = virusAdapter
            layoutManager = LinearLayoutManager(this@ScanVirusResultActivity, RecyclerView.VERTICAL, false)
            addItemDecoration(
                DividerItemDecoration(this@ScanVirusResultActivity, DividerItemDecoration.VERTICAL).apply {
                    setDrawable(ContextCompat.getDrawable(this@ScanVirusResultActivity, R.drawable.transparent_divider)!!)
                }
            )
        }
        virusAdapter.setList(data)
    }

    private fun initViewModel() {
        viewModel.isAdbCheck.observe(this) { hasAdb ->
            binding.rlAdb.isVisible = hasAdb
            if (isAdb != hasAdb) {
                isAdb = hasAdb
                updateHint()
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
            AdAreaKeys.Interstitial.RETURN_FROM_VIRUS_ADV
        ){
            readyGoThenKill(MainActivity::class.java)
        }
    }



    private fun initClickListener() {
       binding.ivBack.setOnClickListener { onBack() }
        binding.tvSolve.setOnClickListener {
            try {
                Toast.makeText(this, getString(R.string.disable_usb), Toast.LENGTH_LONG).show()
                val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
            } catch (e: ActivityNotFoundException) {
                // 忽略，部分ROM可能没有该页面
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.checkAdb()
    }

    private fun updateHint() {
        // 避免重复跳转
        if (isNavigatingToNoVirus) return
        val currentSize = if (::virusAdapter.isInitialized) virusAdapter.data.size else 0
        val effectiveSize = if (isAdb) currentSize + 1 else currentSize
        if (effectiveSize == 0) {
            isNavigatingToNoVirus = true
            val bundle = Bundle()
            bundle.putString(AppConfig.NEXT_TAG, getString(R.string.anti_virus))
            bundle.putString(AppConfig.TASK_TITLE, getString(R.string.no_threats_found))
            ActivityManagerUtils.finishTopActivity(AntiVirusActivity::class.java)
            readyGoThenKill(TaskListActivity::class.java,bundle)
        } else {
            val sizeStr = effectiveSize.toString()
            val text = "$sizeStr ${getString(R.string.threats_found)}"
            val spannable = SpannableString(text).apply {
                setSpan(
                    ForegroundColorSpan(ContextCompat.getColor(this@ScanVirusResultActivity, R.color.medium_color)),
                    0, sizeStr.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            binding.tvHint.text = spannable
        }
    }

    override fun onDestroy() {
        // 清理 Dialog，避免内存泄漏
        deleteVirusFileDialog?.release()
        deleteVirusFileDialog = null
        unregisterReceiver(uninstallReceiver)
        uninstallReceiver.clearAllListeners()
        super.onDestroy()
    }


    private inner class VirusAdapter :
        BaseQuickAdapter<AppInfo, BaseViewHolder>(R.layout.item_virus) {
        override fun convert(holder: BaseViewHolder, item: AppInfo) {
            // 威胁描述
            if (item.summary.isNullOrEmpty()) {
                holder.setText(R.id.tv_hint, item.virusName)
            } else {
                holder.setText(R.id.tv_hint, item.summary[1])
            }
            if (item.appName.isNullOrEmpty()) {
                bindFileItem(holder, item)
            } else {
                bindAppItem(holder, item)
            }
        }
        private fun bindFileItem(holder: BaseViewHolder, item: AppInfo) {
            holder.setImageResource(R.id.iv_virus, R.mipmap.ic_virus_file)
            val fileName = File(item.apkPath).name
            holder.setText(R.id.tv_name, fileName)
            holder.getView<TextView>(R.id.tv_solve).setOnClickListener {
                // 懒加载对话框
                if (deleteVirusFileDialog == null) {
                    deleteVirusFileDialog = DeleteVirusFileDialog(this@ScanVirusResultActivity).apply {
                        setOnClickListener(object : DeleteVirusFileDialog.OnClickListener {
                            override fun onAllow(path: String) {
                                // Activity 已销毁则不再处理
                                if (isFinishing || isDestroyed) return
                                // 通过文件路径查找当前列表中的位置（避免使用记录的位置索引）
                                val positionToRemove = data.indexOfFirst { it.apkPath == path }
                                if (positionToRemove != -1 && File(path).safeDelete(this@ScanVirusResultActivity)) {
                                    // 从适配器中移除
                                    removeAt(positionToRemove)
                                    // 更新顶部威胁计数
                                    updateHint()
                                } else {
                                    Toast.makeText(this@ScanVirusResultActivity, getString(R.string.deletion_failed), Toast.LENGTH_SHORT).show()
                                }
                            }
                        })
                    }
                }
                deleteVirusFileDialog?.showDialog(item.apkPath)
            }
        }



        private fun bindAppItem(holder: BaseViewHolder, item: AppInfo) {
            holder.setText(R.id.tv_name, item.appName)
            holder.setImageDrawable(
                R.id.iv_virus,
                getAppIcon(item.packageName, getDrawable(R.mipmap.ic_virus_file))
            )
            holder.getView<TextView>(R.id.tv_solve).setOnClickListener {
                openAppSettings(this@ScanVirusResultActivity, item.packageName)
            }
        }
    }


}