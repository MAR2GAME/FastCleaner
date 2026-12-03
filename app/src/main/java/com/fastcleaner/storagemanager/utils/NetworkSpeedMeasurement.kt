// NetworkSpeedMeasurement.kt
package com.fastcleaner.storagemanager.utils

import kotlin.also
import kotlin.collections.sorted
import kotlin.math.max
import kotlin.math.min
import kotlin.ranges.coerceIn

internal object NetworkSpeedMeasurement {

    fun toMbps(bytes: Long, elapsedNanos: Long): Double? {
        if (bytes <= 0 || elapsedNanos <= 0) return null
        val bits = bytes * 8.0
        val seconds = elapsedNanos / 1_000_000_000.0
        return bits / seconds / 1_000_000.0
    }

    fun payloadBytes(
        estimatedMbps: Double,
        targetDurationMs: Long,
        minimumBytes: Long,
        maximumBytes: Long
    ): Long {
        // 根据目标时长和估算速度计算需要传输的字节数
        val targetBytes = (estimatedMbps * 1_000_000.0 / 8.0) * (targetDurationMs / 1000.0)
        return targetBytes.toLong()
            .coerceIn(minimumBytes, maximumBytes)
            .also { require(it > 0) }
    }

    fun median(samples: List<Double>, requiredSamples: Int): Double? {
        if (samples.size < requiredSamples) return null
        val sorted = samples.sorted()
        val size = sorted.size
        return if (size % 2 == 0) {
            (sorted[size / 2 - 1] + sorted[size / 2]) / 2.0
        } else {
            sorted[size / 2]
        }
    }
}