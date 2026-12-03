package com.fastcleaner.storagemanager.ui

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.databinding.DataBindingUtil.setContentView
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.databinding.ActivityToNotificationBarSettingBinding

class ToNotificationBarSettingActivity : BaseViewActivity<ActivityToNotificationBarSettingBinding>(){

    override fun initializeActivity() {
        super.initializeActivity()
        binding.btAllow.setOnClickListener {
            finish()
        }
    }

}