package com.fastcleaner.storagemanager.utils

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.core.content.getSystemService
import com.fastcleaner.storagemanager.R
import com.fastcleaner.storagemanager.base.config.AppConfig
import com.fastcleaner.storagemanager.bean.Screenshot
import com.fastcleaner.storagemanager.ui.SplashActivity
import kotlin.apply
import kotlin.collections.map
import kotlin.jvm.java
import kotlin.run

object MyShortcutManager {

    // 使用密封类定义所有可用的快捷方式
    sealed class ShortcutData(
        val id: String,
        @StringRes val labelRes: Int,
        @DrawableRes val iconRes: Int,
        @StringRes val nextTagRes: Int
    ) {
        object Clean : ShortcutData(
            id = "shortcut_clean",
            labelRes = R.string.remove_junk,
            iconRes = R.mipmap.ic_shortcut_clean,
            nextTagRes = R.string.remove_junk
        )
        object Screenshot : ShortcutData(
            id = "shortcut_virus",
            labelRes = R.string.virus_scan,
            iconRes = R.mipmap.ic_shorcut_shadu,
            nextTagRes = R.string.virus_scan
        )

        object Process : ShortcutData(
            id = "shortcut_process",
            labelRes = R.string.process_manager,
            iconRes = R.mipmap.ic_shortcut_process,
            nextTagRes = R.string.process_manager
        )

        object Uninstall : ShortcutData(
            id = "shortcut_uninstall",
            labelRes = R.string.uninstall,
            iconRes = R.mipmap.ic_short_uninstall,
            nextTagRes = R.string.uninstall
        )

        companion object {
            val allShortcuts = listOf(Clean, Process, Screenshot, Uninstall)
        }
    }
    // 初始化动态快捷方式
    @RequiresApi(Build.VERSION_CODES.N_MR1)
    fun initDynamicShortcuts(context: Context) {
        try {
            val shortcutManager = context.getSystemService<ShortcutManager>() ?: run {
                return
            }
            val shortcuts = buildShortcuts(context)
            shortcutManager.dynamicShortcuts = shortcuts
        } catch (e: Exception) {
        }
    }
    // 创建单个快捷方式
    @RequiresApi(Build.VERSION_CODES.N_MR1)
    fun createShortcut(context: Context, shortcutData: ShortcutData): ShortcutInfo {
        return ShortcutInfo.Builder(context, shortcutData.id)
            .setShortLabel(context.getString(shortcutData.labelRes))
            .setLongLabel(context.getString(shortcutData.labelRes))
            .setIcon(Icon.createWithResource(context, shortcutData.iconRes))
            .setIntent(createShortcutIntent(context, shortcutData))
            .build()
    }
    // 批量创建所有快捷方式
    @RequiresApi(Build.VERSION_CODES.N_MR1)
    fun buildShortcuts(context: Context): List<ShortcutInfo> {
        return ShortcutData.allShortcuts.map { createShortcut(context, it) }
    }
    // 私有方法
    private fun createShortcutIntent(
        context: Context,
        shortcutData: ShortcutData
    ): Intent {
        return Intent(context, SplashActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra(AppConfig.NEXT_TAG, context.getString(shortcutData.nextTagRes))
           putExtra("AppOpenFrom", "shortcut")
          putExtra("ShortcutId", shortcutData.id)
        }
    }

}
