package com.fastcleaner.storagemanager.ui.fragment

import android.os.Bundle
import android.util.Log
import android.widget.RelativeLayout
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.chad.library.adapter.base.BaseQuickAdapter
import com.chad.library.adapter.base.viewholder.BaseViewHolder
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.advertise.AdAreaKeys
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator
import com.fastcleaner.storagemanager.advertise.AdvertisePageMediator.showInterstitial
import com.fastcleaner.storagemanager.base.command.getFunctionBundle
import com.fastcleaner.storagemanager.base.command.log
import com.fastcleaner.storagemanager.base.command.readyGo
import com.fastcleaner.storagemanager.base.config.AppConfig
import com.fastcleaner.storagemanager.base.fragment.BaseMvvmFragment
import com.fastcleaner.storagemanager.bean.ToScanEvent
import com.fastcleaner.storagemanager.bean.ToolBeans
import com.fastcleaner.storagemanager.databinding.FragmentToolBinding
import com.fastcleaner.storagemanager.ui.LoadingActivity
import com.fastcleaner.storagemanager.ui.NotificationBarActivity
import com.fastcleaner.storagemanager.ui.NotificationBarConfigActivity
import com.fastcleaner.storagemanager.ui.NotificationBarHintActivity
import com.fastcleaner.storagemanager.ui.SubmitMessageActivity
import com.fastcleaner.storagemanager.ui.UninstallActivity
import com.fastcleaner.storagemanager.ui.UninstallHintActivity
import com.fastcleaner.storagemanager.utils.NotificationBarStore
import com.fastcleaner.storagemanager.viewmodel.ToolFragmentViewModel
import org.greenrobot.eventbus.EventBus

class ToolBoxFragment : BaseMvvmFragment<FragmentToolBinding, ToolFragmentViewModel>(){
    private lateinit  var toolAdapter: BaseQuickAdapter<ToolBeans, BaseViewHolder>
    private var toolBeans=mutableListOf<ToolBeans>()
    private var areaKey=""
    private var logKey=""
    override fun getViewModelClass(): Class<ToolFragmentViewModel> = ToolFragmentViewModel::class.java


    override fun init() {
        initAdapter()
        binding.rlNotification.setOnClickListener {
            log("click_corefeatures_btn",mapOf("details" to "notificationClean","referrer_name" to "homepage"))
            showInterstitial(
                requireActivity(),
                AdAreaKeys.Interstitial.ENTER_NOTIFICATION_CLEAN
            ){
                val dashboardState = NotificationBarStore.loadState(requireActivity())
                if (dashboardState.listenerEnabled) {
                    if(dashboardState.hasConfiguredTargets&&dashboardState.blockingEnabled){
                        requireActivity(). readyGo(NotificationBarActivity::class.java,getFunctionBundle("notificationManager","homepage"))
                    }else{
                        requireActivity().readyGo(NotificationBarConfigActivity::class.java,getFunctionBundle("notificationManager","homepage"))
                    }
                } else {
                    requireActivity(). readyGo(NotificationBarHintActivity::class.java,getFunctionBundle("notificationManager","homepage"))
                }
            }
        }
        binding.rlProcessManager.setOnClickListener {
            log("click_corefeatures_btn",mapOf("details" to "processManager","referrer_name" to "homepage"))
            showInterstitial(
                requireActivity(),
                AdAreaKeys.Interstitial.ENTER_PROCESS_MANAGE
            )
            {
                readyGoLoadingActivity(getString(R.string.process_manager),"processManager")
            }
        }
        binding.rlBt.setOnClickListener {
            log("click_corefeatures_btn",mapOf("details" to "batteryInfo","referrer_name" to "homepage"))
            showInterstitial(
                requireActivity(),
                AdAreaKeys.Interstitial.ENTER_BATTERY_INFO
            )
            {
                readyGoLoadingActivity(getString(R.string.battery_info),"batteryInfo")
            }

        }
        binding.rlSpeaker.setOnClickListener {
            log("click_corefeatures_btn",mapOf("details" to "speakerCleaner","referrer_name" to "homepage"))
            showInterstitial(
                requireActivity(),
                AdAreaKeys.Interstitial.ENTER_SPEAKER_CLEAN
            )
            {
                readyGoLoadingActivity(getString(R.string.speaker_cleaner),"speakerCleaner")
            }
        }


    }
    fun readyGoLoadingActivity(tag:String,details: String){
        val bundle = Bundle().apply {
            putString(AppConfig.NEXT_TAG, tag)
            putString("details", details)
            putString("referrer_name", "homepage")
        }
        requireActivity().readyGo(LoadingActivity::class.java, bundle)
    }

    fun getKey(tag:String){
      when(tag){
            getString(R.string.images)->{
                areaKey=AdAreaKeys.Interstitial.ENTER_IMAGE_CLEAN
                logKey="imageClean"
            }
          getString(R.string.video)->{
              areaKey=AdAreaKeys.Interstitial.ENTER_VIDEO_CLEAN
              logKey="videoClean"
          }
          getString(R.string.audio)->{
              areaKey=AdAreaKeys.Interstitial.ENTER_AUDIO_CLEAN
              logKey="audioClean"
          }
          getString(R.string.apk)->{
              areaKey= AdAreaKeys.Interstitial.ENTER_APK_CLEAN
              logKey="apkClean"
          }
          getString(R.string.large_files)->{
              areaKey= AdAreaKeys.Interstitial.ENTER_LARGE_FILE_CLEAN
              logKey="largeFilesClean"
          }
          else->{
              areaKey=AdAreaKeys.Interstitial.ENTER_SCREEN_SHOT_CLEAN
              logKey="screenshotClean"
          }
        }

    }

    fun  initAdapter(){
        toolAdapter= object : BaseQuickAdapter<ToolBeans, BaseViewHolder>(R.layout.item_tool){
            override fun convert(
                holder: BaseViewHolder,
                item: ToolBeans
            ) {
                holder.setText(R.id.tv_name,  item.title)
                holder.setImageResource(R.id.iv_res,item.res)
                holder.getView<RelativeLayout>(R.id.rl_content).setOnClickListener{
                    var tag=item.title
                    getKey(tag)
                    log("click_corefeatures_btn",mapOf("details" to logKey,"referrer_name" to "homepage"))
                    showInterstitial(
                        requireActivity(),
                        areaKey
                    ){
                        if(tag==getString(R.string.screenshots)){
                            tag=getString(R.string.screenshot_manager)
                        }
                        if(tag==getString(R.string.large_files)){
                            tag=getString(R.string.large_file_cleaner)
                        }
                        EventBus.getDefault().post(ToScanEvent(tag))
                    }
                }
            }
        }
        binding.rcTool.adapter=toolAdapter
        binding.rcTool.layoutManager= LinearLayoutManager(requireActivity())
        toolBeans.add(ToolBeans(R.mipmap.ic_image,getString(R.string.images)))
        toolBeans.add(ToolBeans(R.mipmap.ic_video,getString(R.string.video)))
        toolBeans.add(ToolBeans(R.mipmap.ic_audio,getString(R.string.audio)))
        toolBeans.add(ToolBeans(R.mipmap.ic_shotes,getString(R.string.screenshots)))
        toolBeans.add(ToolBeans(R.mipmap.ic_apk,getString(R.string.apk)))
        toolBeans.add(ToolBeans(R.mipmap.ic_file,getString(R.string.large_files)))
        toolAdapter.setList(toolBeans)
    }


}