package com.fastcleaner.storagemanager.advertise

import com.google.gson.JsonParser
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class AdPlacementConfigTest {
    @Test
    fun everyBusinessPlacementHasItsOriginalFormat() {
        val resource = listOf("src/main/res/raw/ad_config.json", "app/src/main/res/raw/ad_config.json")
            .map(::File).first(File::isFile)
        val units = JsonParser.parseString(resource.readText()).asJsonObject.getAsJsonObject("ad_units")

        for ((group, expectedFormat) in listOf(
            AdAreaKeys.Open::class.java to "OPEN",
            AdAreaKeys.Interstitial::class.java to "INTER",
        )) {
            for (field in group.declaredFields.filter { it.type == String::class.java }) {
                val key = field.get(null) as String
                assertEquals(key, expectedFormat, units.getAsJsonObject(key)?.get("format")?.asString)
            }
        }
    }
}
