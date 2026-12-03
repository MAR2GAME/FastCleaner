package com.fastcleaner.storagemanager.utils

import android.app.Application
import android.util.Log
import com.fastcleaner.storagemanager.BuildConfig
import com.fastcleaner.storagemanager.advertise.CommercialNotificationRouter
import com.google.firebase.messaging.FirebaseMessaging
import com.mar2sdk.core.AppMod
import com.mar2sdk.core.Core

object SdkInitUtils {
    private var initialized = false

    fun initSDK(application: Application) {
        if (initialized) return
        try {
            Core.init(application, if (BuildConfig.DEBUG) AppMod.DEBUG else AppMod.RELEASE)
            CommercialNotificationRouter.install(application)
            initialized = true
            // Existing FastCleaner push campaigns target this topic.
            FirebaseMessaging.getInstance().subscribeToTopic("fastcleaner-debug")
                .addOnFailureListener { Log.w("SdkInit", "FCM topic subscription failed", it) }
        } catch (exception: Exception) {
            Log.e("SdkInit", "Commercial SDK setup failed", exception)
        }
    }

    fun isInitialized(): Boolean = initialized
}
