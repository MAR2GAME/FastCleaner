package com.fastcleaner.storagemanager.advertise

import com.fastcleaner.storagemanager.R
import com.google.gson.JsonParser
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class FastCleanerNotificationIconsTest {
    private val expectedIcons = mapOf(
        "antiVirus" to R.mipmap.ic_vrius,
        "junkClean" to R.mipmap.ic_clean,
        "networkScan" to R.mipmap.ic_nt_scan,
        "networkSpeed" to R.mipmap.ic_speed,
        "networkUsage" to R.mipmap.ic_nt_usage,
        "appUsage" to R.mipmap.ic_appusage,
        "processManage" to R.mipmap.ic_process_manager,
        "batteryInfo" to R.mipmap.ic_bt,
        "notificationClean" to R.mipmap.ic_bar,
        "speakerCleaner" to R.mipmap.ic_speaker,
        "imageClean" to R.mipmap.ic_image,
        "videoClean" to R.mipmap.ic_video,
        "audioClean" to R.mipmap.ic_audio,
        "screenshotClean" to R.mipmap.ic_shotes,
        "apkClean" to R.mipmap.ic_apk,
        "largeFileClean" to R.mipmap.ic_file,
    )

    @Test
    fun everyBundledAndRemoteNotificationUsesItsOriginalFeatureIcon() {
        val module = listOf(File("."), File("app")).first { it.resolve("src/main/res").isDirectory }
        val bundled = module.resolve("src/main/res/raw/notification_content.json").readText()
        val template = module.canonicalFile.parentFile.resolve("key/remote_config_mar2sdk.json")
        val remote = JsonParser.parseString(template.readText()).asJsonObject
            .getAsJsonObject("parameters").getAsJsonObject("notification_content")
            .getAsJsonObject("defaultValue").get("value").asString

        for (config in listOf(bundled, remote)) {
            val entries = JsonParser.parseString(config).asJsonObject.getAsJsonArray("contents")
            val routes = entries.map { it.asJsonObject.get("Route").asString }
            assertEquals(48, routes.size)
            assertEquals(expectedIcons.keys, routes.map { it.removePrefix("/") }.toSet())
            for (route in routes) {
                val expected = expectedIcons.getValue(route.removePrefix("/"))
                assertEquals(route, expected, FastCleanerNotificationIcons.forRoute(route, -1))
            }
        }
    }

    @Test
    fun acceptsBareRoutesAndPreservesTheSdkFallbackForUnmappedRoutes() {
        for ((route, icon) in expectedIcons) {
            assertEquals(route, icon, FastCleanerNotificationIcons.forRoute(route, -1))
        }
        for (route in listOf(null, "", "/", "/newFeature", "/junkClean/extra")) {
            assertEquals(19, FastCleanerNotificationIcons.forRoute(route, 19))
        }
    }
}
