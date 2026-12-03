package com.fastcleaner.storagemanager.utils

import com.fastcleaner.storagemanager.bean.NetworkSpeedResult
import com.fastcleaner.storagemanager.bean.SpeedTestStage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.let
import kotlin.ranges.coerceAtLeast
import kotlin.ranges.coerceAtMost
import kotlin.ranges.contains
import kotlin.takeIf

private const val NANOS_PER_MILLISECOND = 1_000_000L

internal class NetworkSpeedTester(
    private val transport: NetworkSpeedTransport = OkHttpNetworkSpeedTransport(),
    private val nanoTime: () -> Long = System::nanoTime
) {
    suspend fun runTest(
        totalTimeoutMs: Long = DEFAULT_TOTAL_TIMEOUT_MS,
        onStageChanged: suspend (SpeedTestStage) -> Unit,
        onProgress: suspend (SpeedTestStage, Double) -> Unit,
        onFailure: suspend (SpeedTestStage, Int, NetworkTransferFailure) -> Unit = { _, _, _ -> }
    ): NetworkSpeedResult? = withContext(Dispatchers.IO) {
        require(totalTimeoutMs > 0) { "totalTimeoutMs must be positive" }

        val overallDeadlineNanos = nanoTime() + totalTimeoutMs * NANOS_PER_MILLISECOND

        // 为两个阶段分配合理预算，确保每个阶段至少有最短可测量时间
        val minDirectionBudget = MIN_DIRECTION_BUDGET_MS.coerceAtMost(totalTimeoutMs / 2)
        val downloadBudgetMs = kotlin.comparisons.minOf(
            MAX_DIRECTION_BUDGET_MS,
            (totalTimeoutMs / 2).coerceAtLeast(minDirectionBudget)
        )
        // 确保上传阶段有足够剩余时间，否则调整下载预算
        val adjustedDownloadBudget = if (totalTimeoutMs - downloadBudgetMs < minDirectionBudget) {
            totalTimeoutMs - minDirectionBudget
        } else {
            downloadBudgetMs
        }.coerceAtLeast(1L)

        onStageChanged(SpeedTestStage.DOWNLOADING)
        val downloadMbps = measureDirectionWithinBudget(
            timeoutMs = remainingTimeoutMs(overallDeadlineNanos)
                ?.coerceAtMost(adjustedDownloadBudget),
            measure = {
                measureDirection(
                    stage = SpeedTestStage.DOWNLOADING,
                    warmupBytes = DOWNLOAD_WARMUP_BYTES,
                    minimumBytes = DOWNLOAD_MIN_BYTES,
                    initialMaximumBytes = DOWNLOAD_MAX_BYTES,
                    maximumBytes = DOWNLOAD_MAX_BYTES,
                    directionDeadlineNanos = kotlin.comparisons.minOf(
                        overallDeadlineNanos,
                        nanoTime() + adjustedDownloadBudget * NANOS_PER_MILLISECOND
                    ),
                    transfer = transport::download,
                    onProgress = onProgress,
                    onFailure = onFailure
                )
            }
        )

        onStageChanged(SpeedTestStage.UPLOADING)
        val uploadBudgetMs = remainingTimeoutMs(overallDeadlineNanos)
            ?.coerceAtMost(MAX_DIRECTION_BUDGET_MS)
        val uploadMbps = measureDirectionWithinBudget(
            timeoutMs = uploadBudgetMs,
            measure = {
                measureDirection(
                    stage = SpeedTestStage.UPLOADING,
                    warmupBytes = UPLOAD_WARMUP_BYTES,
                    minimumBytes = UPLOAD_MIN_BYTES,
                    initialMaximumBytes = UPLOAD_INITIAL_MAX_BYTES,
                    maximumBytes = UPLOAD_MAX_BYTES,
                    directionDeadlineNanos = kotlin.comparisons.minOf(
                        overallDeadlineNanos,
                        nanoTime() + (uploadBudgetMs ?: 0L) * NANOS_PER_MILLISECOND
                    ),
                    transfer = transport::upload,
                    onProgress = onProgress,
                    onFailure = onFailure
                )
            }
        )

        NetworkSpeedResult(downloadMbps, uploadMbps)
            .takeIf { it.hasAnyMeasuredSpeed() }
    }

    private suspend fun measureDirectionWithinBudget(
        timeoutMs: Long?,
        measure: suspend () -> Double?
    ): Double? {
        if (timeoutMs == null || timeoutMs <= 0L) return null
        return withTimeoutOrNull(timeoutMs) { measure() }
    }

    private suspend fun measureDirection(
        stage: SpeedTestStage,
        warmupBytes: Long,
        minimumBytes: Long,
        initialMaximumBytes: Long,
        maximumBytes: Long,
        directionDeadlineNanos: Long,
        transfer: suspend (bytes: Long, timeoutMs: Long) -> NetworkTransferResult,
        onProgress: suspend (SpeedTestStage, Double) -> Unit,
        onFailure: suspend (SpeedTestStage, Int, NetworkTransferFailure) -> Unit
    ): Double? {
        // 预热阶段
        val warmupTimeoutMs = remainingTimeoutMs(directionDeadlineNanos)
            ?.coerceAtMost(WARMUP_TIMEOUT_MS)
        val warmupResult = warmupTimeoutMs?.let { transfer(warmupBytes, it) }
        warmupResult?.reportFailure(stage, WARMUP_ATTEMPT, onFailure)
        val warmupSample = warmupResult?.successSampleOrNull()
        val warmupMbps = warmupSample?.toMbps()

        // 根据预热结果动态计算首次负载大小，若预热失败则使用最小值
        var payloadBytes = if (warmupMbps != null) {
            NetworkSpeedMeasurement.payloadBytes(
                estimatedMbps = warmupMbps,
                targetDurationMs = TARGET_SAMPLE_DURATION_MS,
                minimumBytes = minimumBytes,
                maximumBytes = initialMaximumBytes
            )
        } else {
            minimumBytes
        }

        val samples = mutableListOf<Double>()
        var attempt = 0
        while (samples.size < DESIRED_SAMPLES && attempt < MAX_SAMPLE_ATTEMPTS) {
            val timeoutMs = remainingTimeoutMs(directionDeadlineNanos) ?: break
            val result = transfer(payloadBytes, timeoutMs)
            result.reportFailure(stage, attempt + 1, onFailure)
            val speedMbps = result.successSampleOrNull()?.toMbps()
            if (speedMbps != null) {
                samples.add(speedMbps)
                onProgress(stage, speedMbps)
                payloadBytes = NetworkSpeedMeasurement.payloadBytes(
                    estimatedMbps = speedMbps,
                    targetDurationMs = TARGET_SAMPLE_DURATION_MS,
                    minimumBytes = minimumBytes,
                    maximumBytes = maximumBytes
                )
                attempt++
            } else {
                // 传输失败，短暂退避后重试
                attempt++
                if (attempt < MAX_SAMPLE_ATTEMPTS && samples.size < DESIRED_SAMPLES) {
                    delay(RETRY_DELAY_MS)
                }
            }
        }
        return NetworkSpeedMeasurement.median(samples, REQUIRED_SAMPLES)
    }

    private fun NetworkTransferSample.toMbps(): Double? =
        NetworkSpeedMeasurement.toMbps(bytes, elapsedNanos)

    private fun NetworkTransferResult?.successSampleOrNull(): NetworkTransferSample? =
        (this as? NetworkTransferResult.Success)?.sample

    private suspend fun NetworkTransferResult?.reportFailure(
        stage: SpeedTestStage,
        attempt: Int,
        onFailure: suspend (SpeedTestStage, Int, NetworkTransferFailure) -> Unit
    ) {
        if (this is NetworkTransferResult.Failure) {
            onFailure(stage, attempt, reason)
        }
    }

    private fun remainingTimeoutMs(deadlineNanos: Long): Long? {
        val remainingNanos = deadlineNanos - nanoTime()
        if (remainingNanos <= 0L) return null
        return ((remainingNanos + NANOS_PER_MILLISECOND - 1) / NANOS_PER_MILLISECOND)
            .coerceAtLeast(1L)
    }

    companion object {
        const val DEFAULT_TOTAL_TIMEOUT_MS = 15_000L

        suspend fun runTest(
            attemptTimeoutMs: Int,
            phaseTimeoutMs: Int,
            responseTimeoutMs: Int,
            onStageChanged: suspend (SpeedTestStage) -> Unit,
            onProgress: suspend (SpeedTestStage, Double) -> Unit
        ): NetworkSpeedResult {
            require(phaseTimeoutMs > 0) { "phaseTimeoutMs must be positive" }
            require(responseTimeoutMs > 0) { "responseTimeoutMs must be positive" }
            return NetworkSpeedTester().runTest(
                totalTimeoutMs = attemptTimeoutMs.toLong(),
                onStageChanged = onStageChanged,
                onProgress = onProgress
            ) ?: NetworkSpeedResult(null, null)
        }

        private const val TARGET_SAMPLE_DURATION_MS = 1_250L
        private const val WARMUP_TIMEOUT_MS = 2_000L
        private const val MAX_DIRECTION_BUDGET_MS = 7_000L
        private const val MIN_DIRECTION_BUDGET_MS = 1_000L   // 每个方向至少1秒
        private const val DESIRED_SAMPLES = 3
        private const val REQUIRED_SAMPLES = 1
        private const val MAX_SAMPLE_ATTEMPTS = 4
        private const val WARMUP_ATTEMPT = 0
        private const val RETRY_DELAY_MS = 100L

        private const val DOWNLOAD_WARMUP_BYTES = 256L * 1024
        private const val DOWNLOAD_MIN_BYTES = 256L * 1024
        private const val DOWNLOAD_MAX_BYTES = 8L * 1024 * 1024
        private const val UPLOAD_WARMUP_BYTES = 64L * 1024
        private const val UPLOAD_MIN_BYTES = 64L * 1024
        private const val UPLOAD_INITIAL_MAX_BYTES = 64L * 1024
        private const val UPLOAD_MAX_BYTES = 2L * 1024 * 1024
    }
}

internal fun isSuccessfulNetworkSpeedTransfer(
    transferredBytes: Long,
    expectedBytes: Long,
    responseCode: Int?,
    completedBeforeDeadline: Boolean
): Boolean {
    return completedBeforeDeadline &&
            transferredBytes == expectedBytes &&
            responseCode in  200..299
}

internal fun networkSpeedPhaseDeadlineNanos(
    attemptDeadlineNanos: Long,
    phaseTimeoutMs: Int,
    nowNanos: Long = System.nanoTime()
): Long {
    require(phaseTimeoutMs > 0) { "phaseTimeoutMs must be positive" }
    val phaseDeadlineNanos = nowNanos + phaseTimeoutMs * NANOS_PER_MILLISECOND
    return kotlin.comparisons.minOf(attemptDeadlineNanos, phaseDeadlineNanos)
}

internal fun networkSpeedResponseDeadlineNanos(
    attemptDeadlineNanos: Long,
    responseTimeoutMs: Int,
    nowNanos: Long = System.nanoTime()
): Long {
    require(responseTimeoutMs > 0) { "responseTimeoutMs must be positive" }
    val responseDeadlineNanos = nowNanos + responseTimeoutMs * NANOS_PER_MILLISECOND
    return kotlin.comparisons.minOf(attemptDeadlineNanos, responseDeadlineNanos)
}