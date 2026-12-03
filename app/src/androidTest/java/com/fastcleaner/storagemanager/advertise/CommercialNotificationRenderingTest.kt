package com.fastcleaner.storagemanager.advertise

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fastcleaner.storagemanager.R
import com.mar2sdk.core.R as SdkR
import com.mar2sdk.core.notify.app.AppNotificationUtil
import java.util.concurrent.FutureTask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CommercialNotificationRenderingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun ordinaryNotificationsRenderOriginalIconsAndTextForEveryRoute() {
        val manager = context.getSystemService(NotificationManager::class.java)
        assertTrue("Enable app notifications for the device test", manager.areNotificationsEnabled())
        val channel = NotificationChannel(CHANNEL, "Notification rendering tests", NotificationManager.IMPORTANCE_LOW)
        channel.setSound(null, null)
        channel.enableVibration(false)
        channel.setShowBadge(false)
        manager.createNotificationChannel(channel)
        try {
            for ((route, icon) in routeIcons) {
                val title = "Title $route"
                val message = "Details $route"
                val button = "Open"
                AppNotificationUtil.sendNotification(
                    context, TEST_ID, CHANNEL, CHANNEL, "rendering_test", R.mipmap.ic_logo,
                    title, message, button, route,
                )
                val posted = awaitNotification(manager, title)
                val assertions = FutureTask {
                    val compact = inflate(checkNotNull(posted.contentView) { "$route missing compact RemoteViews" })
                    val expanded = inflate(checkNotNull(posted.bigContentView) { "$route missing expanded RemoteViews" })
                    assertText(compact, SdkR.id.tv_detail, title)
                    assertText(expanded, SdkR.id.tv_title, title)
                    assertText(expanded, SdkR.id.tv_message, message)
                    val expected = checkNotNull(context.getDrawable(icon)).render()
                    for ((variant, view) in listOf("compact" to compact, "expanded" to expanded)) {
                        assertText(view, SdkR.id.button, button)
                        val image = view.findViewById<ImageView>(SdkR.id.iv_push)
                        assertTrue("$route $variant icon", expected.sameAs(checkNotNull(image.drawable).render()))
                    }
                }
                instrumentation.runOnMainSync(assertions)
                assertions.get()
                // Rate-limit updates to the same test notification on vendor SystemUI builds.
                SystemClock.sleep(350)
            }
        } finally {
            manager.cancel(TEST_ID)
            manager.deleteNotificationChannel(CHANNEL)
        }
    }

    private fun awaitNotification(manager: NotificationManager, title: String): Notification {
        val deadline = SystemClock.elapsedRealtime() + 5_000
        do {
            val current = manager.activeNotifications.firstOrNull { it.id == TEST_ID }?.notification
            if (current?.channelId == CHANNEL && current.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() == title) {
                return current
            }
            SystemClock.sleep(50)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError("System did not publish $title on the test channel")
    }

    private fun inflate(remote: RemoteViews): View = remote.apply(context, FrameLayout(context))

    private fun assertText(view: View, id: Int, expected: String) =
        assertEquals(expected, view.findViewById<TextView>(id).text.toString())

    private fun Drawable.render(): Bitmap {
        val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        setBounds(0, 0, bitmap.width, bitmap.height)
        draw(Canvas(bitmap))
        return bitmap
    }

    companion object {
        private const val CHANNEL = "fastcleaner.instrumentation.notification_rendering"
        private const val TEST_ID = 0x46544310
        private val routeIcons = mapOf(
            "/antiVirus" to R.mipmap.ic_vrius,
            "/junkClean" to R.mipmap.ic_clean,
            "/networkScan" to R.mipmap.ic_nt_scan,
            "/networkSpeed" to R.mipmap.ic_speed,
            "/networkUsage" to R.mipmap.ic_nt_usage,
            "/appUsage" to R.mipmap.ic_appusage,
            "/processManage" to R.mipmap.ic_process_manager,
            "/batteryInfo" to R.mipmap.ic_bt,
            "/notificationClean" to R.mipmap.ic_bar,
            "/speakerCleaner" to R.mipmap.ic_speaker,
            "/imageClean" to R.mipmap.ic_image,
            "/videoClean" to R.mipmap.ic_video,
            "/audioClean" to R.mipmap.ic_audio,
            "/screenshotClean" to R.mipmap.ic_shotes,
            "/apkClean" to R.mipmap.ic_apk,
            "/largeFileClean" to R.mipmap.ic_file,
        )
    }
}
