package com.fastcleaner.storagemanager.ui

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.base.command.safeClick
import com.fastcleaner.storagemanager.base.config.AppConfig
import com.fastcleaner.storagemanager.databinding.ActivityToSettingHintBinding

class ToSettingHintActivity : BaseViewActivity<ActivityToSettingHintBinding>(){
    override fun initializeActivity() {
        super.initializeActivity()
        val bundle = intent.extras
        val tag = bundle?.getString(AppConfig.NEXT_TAG)
        if (tag == getString(R.string.process_manager)) {
            binding.tvHint.text = getString(R.string.force_stop)
        } else {
            binding.tvHint.text = getString(R.string.uninstall_app)
        }
        binding.btGotIt.safeClick {
            finish()
        }
    }

}