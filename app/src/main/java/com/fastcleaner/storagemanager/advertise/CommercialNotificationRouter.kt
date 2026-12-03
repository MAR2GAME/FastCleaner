package com.fastcleaner.storagemanager.advertise

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import com.mar2sdk.core.common.AppObs
import com.mar2sdk.core.notify.app.AppNotificationManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Bridges the existing media cleanup notification scenes to Mar2SDK. */
object CommercialNotificationRouter {
    private const val TAG = "CommercialNotification"
    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
    private val counts = mutableMapOf<AppObs.MediaCollection, Int>()
    private val refreshJobs = mutableMapOf<AppObs.MediaCollection, Job>()
    private var installed = false

    private val collections by lazy {
        mapOf(
            AppObs.MediaCollection.IMAGES to MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            AppObs.MediaCollection.VIDEOS to MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            AppObs.MediaCollection.AUDIO to MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            AppObs.MediaCollection.DOWNLOADS to MediaStore.Downloads.EXTERNAL_CONTENT_URI,
        )
    }

    /** Registers the SDK observer once. Call after Core.init. */
    fun install(application: Application) {
        if (installed) return
        installed = true
        AppObs.addListener { event ->
            if (event is AppObs.Event.MediaChanged) {
                refreshCount(application, event.collection, detectDeletion = true)
            }
        }
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) = refreshBaseline(application)
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        refreshBaseline(application)
    }

    private fun refreshBaseline(application: Application) {
        collections.keys.forEach { refreshCount(application, it, detectDeletion = false) }
    }

    private fun refreshCount(
        application: Application,
        collection: AppObs.MediaCollection,
        detectDeletion: Boolean,
    ) {
        if (!detectDeletion && refreshJobs[collection]?.isActive == true) return
        refreshJobs.remove(collection)?.cancel()
        refreshJobs[collection] = scope.launch {
            if (detectDeletion) delay(300)
            val currentCount = withContext(Dispatchers.IO) {
                readCount(application, collections.getValue(collection))
            }
            if (currentCount == null) {
                counts.remove(collection)
                return@launch
            }
            val previousCount = counts.put(collection, currentCount)
            if (!detectDeletion || previousCount == null || currentCount >= previousCount) return@launch

            val scene = when (collection) {
                AppObs.MediaCollection.IMAGES -> "delete_photos"
                AppObs.MediaCollection.VIDEOS -> "delete_videos"
                AppObs.MediaCollection.AUDIO,
                AppObs.MediaCollection.DOWNLOADS -> "delete_files"
            }
            try {
                AppNotificationManager.addBatch(scene)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w(TAG, "Unable to schedule notification scene $scene", exception)
            }
        }
    }

    private fun readCount(application: Application, uri: Uri): Int? = try {
        application.contentResolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns._ID),
            null,
            null,
            null,
        )?.use { cursor -> cursor.count }
    } catch (_: SecurityException) {
        null
    } catch (exception: Exception) {
        Log.w(TAG, "Unable to inspect media collection $uri", exception)
        null
    }

    /** Normalizes notification metadata before the existing route handling reads it. */
    fun normalizeIntent(intent: Intent?) {
        intent ?: return
        intent.getStringExtra("Route")?.let { rawRoute ->
            intent.putExtra("Route", normalizeRoute(rawRoute))
        }
        if (!intent.hasExtra("id")) {
            (intent.getStringExtra("Scene") ?: intent.getStringExtra("scene"))
                ?.let { intent.putExtra("id", it) }
        }
    }

    internal fun normalizeRoute(rawRoute: String): String {
        val route = rawRoute.trim().removePrefix("/").replace('-', '_').lowercase()
        return when (route) {
            "persistent" -> "home"
            "action1" -> "junkclean"
            "action2" -> "antivirus"
            "action3" -> "appusage"
            "action4" -> "batteryinfo"
            "processmanage" -> "processmanager"
            "largefileclean" -> "largefilemanager"
            "network_scan" -> "networkscan"
            "network_speed" -> "networkspeed"
            "network_usage" -> "networkusage"
            "app_usage" -> "appusage"
            else -> rawRoute
        }
    }
}
