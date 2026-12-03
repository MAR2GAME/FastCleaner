package com.fastcleaner.storagemanager.ui

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.base.command.safeClick
import com.fastcleaner.storagemanager.databinding.ActivityTransparentBinding

class TransparentActivity : BaseViewActivity<ActivityTransparentBinding>() {

    override fun initializeActivity() {
        super.initializeActivity()
        binding.btOk.safeClick {
            finish()
        }

    }


}