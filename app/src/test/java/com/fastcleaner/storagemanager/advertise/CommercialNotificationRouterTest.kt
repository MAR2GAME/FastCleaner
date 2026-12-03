package com.fastcleaner.storagemanager.advertise

import org.junit.Assert.assertEquals
import org.junit.Test

class CommercialNotificationRouterTest {
    @Test
    fun sdkButtonsOpenTheOriginalFastCleanerTools() {
        val routes = mapOf(
            "persistent" to "home",
            "Action1" to "junkclean",
            "Action2" to "antivirus",
            "Action3" to "appusage",
            "Action4" to "batteryinfo",
        )
        routes.forEach { (route, destination) ->
            assertEquals(destination, CommercialNotificationRouter.normalizeRoute(route))
        }
    }

    @Test
    fun legacyPushRoutesReachTheirFastCleanerDestinations() {
        assertEquals("processmanager", CommercialNotificationRouter.normalizeRoute("/processManage"))
        assertEquals("largefilemanager", CommercialNotificationRouter.normalizeRoute("/largeFileClean"))
        assertEquals("/imageClean", CommercialNotificationRouter.normalizeRoute("/imageClean"))
    }
}
