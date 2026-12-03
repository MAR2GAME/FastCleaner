package com.fastcleaner.storagemanager.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.databinding.DataBindingUtil.setContentView
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.base.activity.BaseViewActivity
import com.fastcleaner.storagemanager.base.command.rateUS
import com.fastcleaner.storagemanager.base.command.readyGo
import com.fastcleaner.storagemanager.base.command.safeClick
import com.fastcleaner.storagemanager.base.config.AppConfig
import com.fastcleaner.storagemanager.databinding.ActivitySettingBinding

class SettingActivity : BaseViewActivity<ActivitySettingBinding>() {

    override fun initializeActivity() {
        super.initializeActivity()
        binding.tvShare.safeClick {
            shareApp()
        }
        binding.tvRate.safeClick {
           rateUS()
        }

        binding.tvTerms.safeClick {
            toWebView(AppConfig.TERMS_URL)
        }
        binding.tvPrivate.safeClick {
            toWebView(AppConfig.PRIVACY_URL)
        }
        binding.ivBack.safeClick {
            finish()
        }


    }


    fun toWebView(url:String){
        val bundle = Bundle().apply {
            putString(WebViewActivity.EXTRA_URL, url)
        }
        readyGo(WebViewActivity::class.java, bundle)
    }
    fun shareApp() {
        try {
            val shareIntent = Intent(Intent.ACTION_SEND)
            shareIntent.type = "text/plain"

            // 应用名称
            val appName = getString(R.string.app_name)

            // 应用商店链接（替换为你的应用实际链接）
            val appLink = "https://play.google.com/store/apps/details?id=${packageName}"
            // 分享文本
            val shareText = "Check out $appName at: $appLink"
            shareIntent.putExtra(Intent.EXTRA_SUBJECT, appName)
            shareIntent.putExtra(Intent.EXTRA_TEXT, shareText)
            startActivity(Intent.createChooser(shareIntent, "Share $appName"))
        } catch (e: Exception) {
            e.printStackTrace()
            // 处理异常，例如显示错误消息
        }
    }

}