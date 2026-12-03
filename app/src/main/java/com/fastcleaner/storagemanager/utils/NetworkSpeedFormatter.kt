package com.fastcleaner.storagemanager.utils

import java.util.Locale
import kotlin.text.format

object NetworkSpeedFormatter {
    fun formatSpeedMbps(value: Double?, locale: Locale): String {
        if (value == null || value <= 0.0) return "--"
        return String.format(locale, "%.1f", value)
    }
}
