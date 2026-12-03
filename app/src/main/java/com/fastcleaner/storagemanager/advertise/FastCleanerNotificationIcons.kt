package com.fastcleaner.storagemanager.advertise

import com.fastcleaner.storagemanager.R

object FastCleanerNotificationIcons {
    @JvmStatic
    fun forRoute(route: String?, fallback: Int): Int = when (route?.trim()?.removePrefix("/")) {
        "antiVirus" -> R.mipmap.ic_vrius
        "junkClean" -> R.mipmap.ic_clean
        "networkScan" -> R.mipmap.ic_nt_scan
        "networkSpeed" -> R.mipmap.ic_speed
        "networkUsage" -> R.mipmap.ic_nt_usage
        "appUsage" -> R.mipmap.ic_appusage
        "processManage" -> R.mipmap.ic_process_manager
        "batteryInfo" -> R.mipmap.ic_bt
        "notificationClean" -> R.mipmap.ic_bar
        "speakerCleaner" -> R.mipmap.ic_speaker
        "imageClean" -> R.mipmap.ic_image
        "videoClean" -> R.mipmap.ic_video
        "audioClean" -> R.mipmap.ic_audio
        "screenshotClean" -> R.mipmap.ic_shotes
        "apkClean" -> R.mipmap.ic_apk
        "largeFileClean" -> R.mipmap.ic_file
        else -> fallback
    }
}
