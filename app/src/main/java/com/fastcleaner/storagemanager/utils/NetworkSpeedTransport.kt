package com.fastcleaner.storagemanager.utils

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.BufferedSink
import java.io.InterruptedIOException
import java.io.IOException
import java.net.ConnectException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.io.use

internal data class NetworkTransferSample(
    val bytes: Long,
    val elapsedNanos: Long
)

internal sealed interface NetworkTransferResult {
    data class Success(val sample: NetworkTransferSample) : NetworkTransferResult
    data class Failure(val reason: NetworkTransferFailure) : NetworkTransferResult
}

internal enum class NetworkTransferFailure {
    DNS,
    CONNECT,
    TLS,
    TIMEOUT,
    HTTP,
    INCOMPLETE,
    IO
}

internal data class NetworkSpeedEndpoints(
    val downloadBaseUrl: HttpUrl,
    val uploadUrl: HttpUrl
)

internal interface NetworkSpeedTransport {
    suspend fun download(bytes: Long, timeoutMs: Long): NetworkTransferResult
    suspend fun upload(bytes: Long, timeoutMs: Long): NetworkTransferResult
}

internal class OkHttpNetworkSpeedTransport(
    private val endpoints: NetworkSpeedEndpoints = DEFAULT_ENDPOINTS,
    private val baseClient: OkHttpClient = DEFAULT_CLIENT,
    private val nanoTime: () -> Long = System::nanoTime
) : NetworkSpeedTransport {

    override suspend fun download(bytes: Long, timeoutMs: Long): NetworkTransferResult {
        if (bytes <= 0 || timeoutMs <= 0) return failure(NetworkTransferFailure.IO)
        val url = endpoints.downloadBaseUrl.newBuilder()
            .setQueryParameter("bytes", bytes.toString())
            .build()
        val request = Request.Builder().url(url).get().build()
        return execute(request, timeoutMs) { response ->
            if (!response.isSuccessful) return@execute failure(NetworkTransferFailure.HTTP)
            val body = response.body ?: return@execute failure(NetworkTransferFailure.INCOMPLETE)
            val input = body.byteStream()
            val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
            var transferredBytes = 0L
            val startNanos = nanoTime()
            try {
                while (transferredBytes < bytes) {
                    val remaining = bytes - transferredBytes
                    val readSize = kotlin.comparisons.minOf(buffer.size.toLong(), remaining).toInt()
                    val readCount = input.read(buffer, 0, readSize)
                    if (readCount < 0) break
                    transferredBytes += readCount
                }
            } finally {
                input.close()
            }
            val elapsedNanos = nanoTime() - startNanos
            if (transferredBytes >= bytes && elapsedNanos > 0) {
                NetworkTransferResult.Success(NetworkTransferSample(transferredBytes, elapsedNanos))
            } else {
                failure(NetworkTransferFailure.INCOMPLETE)
            }
        }
    }

    override suspend fun upload(bytes: Long, timeoutMs: Long): NetworkTransferResult {
        if (bytes <= 0 || bytes > MAX_UPLOAD_BYTES || timeoutMs <= 0) {
            return failure(NetworkTransferFailure.IO)
        }
        val requestBody = TimedRequestBody(bytes.toInt(), nanoTime)
        val request = Request.Builder()
            .url(endpoints.uploadUrl)
            .post(requestBody)
            .build()
        return execute(request, timeoutMs) { response ->
            if (!response.isSuccessful) return@execute failure(NetworkTransferFailure.HTTP)
            val startedAtNanos = requestBody.startedAtNanos
                ?: return@execute failure(NetworkTransferFailure.INCOMPLETE)
            val elapsedNanos = nanoTime() - startedAtNanos
            if (elapsedNanos <= 0L) return@execute failure(NetworkTransferFailure.INCOMPLETE)
            NetworkTransferResult.Success(NetworkTransferSample(bytes, elapsedNanos))
        }
    }

    private suspend fun execute(
        request: Request,
        timeoutMs: Long,
        readResponse: (Response) -> NetworkTransferResult
    ): NetworkTransferResult = suspendCancellableCoroutine { continuation ->
        val call = baseClient.newBuilder()
            .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()
            .newCall(request)

        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, exception: IOException) {
                if (continuation.isActive) {
                    continuation.resume(failure(classifyNetworkTransferFailure(exception)))
                }
            }

            override fun onResponse(call: Call, response: Response) {
                val result = try {
                    response.use(readResponse)
                } catch (exception: Exception) {
                    failure(classifyNetworkTransferFailure(exception))
                }
                if (continuation.isActive) continuation.resume(result)
            }
        })
    }

    private fun failure(reason: NetworkTransferFailure) = NetworkTransferResult.Failure(reason)

    private class TimedRequestBody(
        private val byteCount: Int,
        private val nanoTime: () -> Long
    ) : RequestBody() {
        @Volatile
        var startedAtNanos: Long? = null
            private set

        private val chunk = ByteArray(UPLOAD_CHUNK_SIZE) { 7 }

        override fun contentType() = OCTET_STREAM

        override fun contentLength(): Long = byteCount.toLong()

        override fun writeTo(sink: BufferedSink) {
            startedAtNanos = nanoTime()
            var remaining = byteCount
            while (remaining > 0) {
                val writeSize = kotlin.comparisons.minOf(remaining, chunk.size)
                sink.write(chunk, 0, writeSize)
                remaining -= writeSize
            }
            sink.flush()
        }
    }

    private companion object {
        val OCTET_STREAM = "application/octet-stream".toMediaType()
        val DEFAULT_ENDPOINTS = NetworkSpeedEndpoints(
            downloadBaseUrl = "https://speed.cloudflare.com/__down".toHttpUrl(),
            uploadUrl = "https://speed.cloudflare.com/__up".toHttpUrl()
        )
        val DEFAULT_CLIENT = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .build()

        const val DOWNLOAD_BUFFER_SIZE = 64 * 1024          // 64 KB
        const val UPLOAD_CHUNK_SIZE = 64 * 1024             // 64 KB
        const val MAX_UPLOAD_BYTES = 2L * 1024 * 1024       // 2 MB
    }
}

internal fun classifyNetworkTransferFailure(exception: Throwable): NetworkTransferFailure =
    when (exception) {
        is UnknownHostException -> NetworkTransferFailure.DNS
        is ConnectException -> NetworkTransferFailure.CONNECT
        is SSLException -> NetworkTransferFailure.TLS
        is InterruptedIOException -> NetworkTransferFailure.TIMEOUT
        is IOException -> NetworkTransferFailure.IO
        else -> NetworkTransferFailure.IO
    }