package com.fastcleaner.storagemanager.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.databinding.DataBindingUtil.setContentView
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.base.command.readyGoThenKill
import com.fastcleaner.storagemanager.base.config.AppConfig
import com.fastcleaner.storagemanager.databinding.ActivityFinishedBinding

class FinishedActivity : BaseViewActivity<ActivityFinishedBinding>(){
    override fun initializeActivity() {
        super.initializeActivity()
        val bundle = intent.extras
        binding.ivSuccess.setImageAssetsFolder("images/")
        binding.ivSuccess.setAnimation(R.raw.finish)
        binding.ivSuccess.addAnimatorListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if(!isToTask){
                    isToTask=true
                    readyGoThenKill(TaskListActivity::class.java, bundle)
                }
            }
        })
        onBackPressedDispatcher.addCallback(this,object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {

            }
        })
    }
    var isToTask=false
    override fun onDestroy() {
        super.onDestroy()
        binding.ivSuccess.cancelAnimation()
        binding.ivSuccess.clearAnimation()
    }
}