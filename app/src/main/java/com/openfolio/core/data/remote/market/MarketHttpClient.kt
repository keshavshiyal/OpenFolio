package com.openfolio.core.data.remote.market

import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class MarketHttpResponse(
    val statusCode: Int,
    val body: String,
    val retryAfterSeconds: Long? = null,
)

interface MarketHttpClient {
    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Int = DEFAULT_TIMEOUT_MS,
    ): MarketHttpResponse

    suspend fun streamLines(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Int = STREAM_TIMEOUT_MS,
        onLine: (String) -> Unit,
    ): Int

    companion object {
        const val DEFAULT_TIMEOUT_MS = 15_000
        const val STREAM_TIMEOUT_MS = 30_000
    }
}

/**
 * Zero-dependency HTTPS client over [HttpURLConnection] with gzip decompression,
 * strict HTTPS-only URL enforcement, cooperative coroutine cancellation, and Retry-After extraction.
 */
@Singleton
class UrlConnectionMarketHttpClient @Inject constructor() : MarketHttpClient {

    override suspend fun get(
        url: String,
        headers: Map<String, String>,
        timeoutMs: Int,
    ): MarketHttpResponse = withContext(Dispatchers.IO) {
        val connection = openSecureConnection(url, headers, timeoutMs)
        val job = currentCoroutineContext()[Job]
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                runCatching { connection.disconnect() }
            }
        }
        try {
            currentCoroutineContext().ensureActive()
            val statusCode = connection.responseCode
            val retryAfter = parseRetryAfterSeconds(connection.getHeaderField("Retry-After"))
            val rawStream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val body = rawStream?.let { stream ->
                unwrapGzipIfNeeded(stream, connection.contentEncoding)
                    .bufferedReader(StandardCharsets.UTF_8)
                    .use { it.readText() }
            }.orEmpty()
            currentCoroutineContext().ensureActive()
            MarketHttpResponse(
                statusCode = statusCode,
                body = body,
                retryAfterSeconds = retryAfter,
            )
        } catch (ioe: IOException) {
            currentCoroutineContext().ensureActive()
            throw ioe
        } finally {
            cancelHandle?.dispose()
            runCatching { connection.disconnect() }
        }
    }

    override suspend fun streamLines(
        url: String,
        headers: Map<String, String>,
        timeoutMs: Int,
        onLine: (String) -> Unit,
    ): Int = withContext(Dispatchers.IO) {
        val connection = openSecureConnection(url, headers, timeoutMs)
        val job = currentCoroutineContext()[Job]
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                runCatching { connection.disconnect() }
            }
        }
        try {
            currentCoroutineContext().ensureActive()
            val statusCode = connection.responseCode
            if (statusCode in 200..299) {
                val decodedStream = unwrapGzipIfNeeded(connection.inputStream, connection.contentEncoding)
                BufferedReader(InputStreamReader(decodedStream, StandardCharsets.UTF_8), 16 * 1024).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        currentCoroutineContext().ensureActive()
                        onLine(line)
                        line = reader.readLine()
                    }
                }
            }
            statusCode
        } catch (ioe: IOException) {
            currentCoroutineContext().ensureActive()
            throw ioe
        } finally {
            cancelHandle?.dispose()
            runCatching { connection.disconnect() }
        }
    }

    private fun openSecureConnection(
        url: String,
        headers: Map<String, String>,
        timeoutMs: Int,
    ): HttpURLConnection {
        require(url.startsWith("https://", ignoreCase = true)) {
            "Only HTTPS endpoints are permitted for market data requests."
        }
        return (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = true
            doInput = true
            setRequestProperty("User-Agent", DEFAULT_USER_AGENT)
            setRequestProperty("Accept", "application/json, text/plain, */*")
            setRequestProperty("Accept-Encoding", "gzip")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
    }

    private fun unwrapGzipIfNeeded(stream: InputStream, contentEncoding: String?): InputStream =
        if (contentEncoding?.contains("gzip", ignoreCase = true) == true) {
            GZIPInputStream(stream)
        } else {
            stream
        }

    internal fun parseRetryAfterSeconds(headerValue: String?): Long? =
        headerValue?.trim()?.toLongOrNull()?.takeIf { it > 0L }

    private companion object {
        const val DEFAULT_USER_AGENT = "Mozilla/5.0 (Linux; Android 14) OpenFolio/1.0"
    }
}
