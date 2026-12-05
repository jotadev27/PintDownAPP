package com.jotadev.pintdown.core.net

import com.jotadev.pintdown.core.model.ErrorCode
import com.jotadev.pintdown.core.model.PinException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.io.OutputStream
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Limits and headers for talking to Pinterest. Same values as the web app's config.ts. */
object Limits {
    /** Pin pages are ~1.5 MB today. */
    const val MAX_PAGE_BYTES = 5L * 1024 * 1024
    /** Far above any Pinterest original; only a safety stop against runaway downloads. */
    const val MAX_IMAGE_BYTES = 150L * 1024 * 1024
    const val PAGE_TIMEOUT_MS = 15_000L
    const val PROBE_TIMEOUT_MS = 10_000L
    /** Large originals on slow connections need longer than a page. */
    const val IMAGE_TIMEOUT_MS = 90_000L
    /** Pinterest videos are at most a few hundred MB; the cap only stops a runaway download. */
    const val MAX_VIDEO_BYTES = 1024L * 1024 * 1024
    /** A whole video on a slow connection; a stalled one fails sooner on the read timeout. */
    const val VIDEO_TIMEOUT_MS = 30 * 60_000L
    const val PAGE_MAX_REDIRECTS = 3
    const val SHORT_LINK_MAX_HOPS = 4

    const val USER_AGENT =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    val PAGE_HEADERS = mapOf(
        "User-Agent" to USER_AGENT,
        "Accept" to "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8",
        "Accept-Language" to "en-US,en;q=0.9",
    )
    /** For Pinterest's web resource endpoint (the list of a multi-pin share): JSON, as its own page asks. */
    val RESOURCE_HEADERS = mapOf(
        "User-Agent" to USER_AGENT,
        "Accept" to "application/json, text/javascript, */*; q=0.01",
        "Accept-Language" to "en-US,en;q=0.9",
        "X-Requested-With" to "XMLHttpRequest",
        "X-Pinterest-PWS-Handler" to "www/multi-pin-share/[id].js",
    )
    const val MAX_RESOURCE_BYTES = 1L * 1024 * 1024
    /** Pins of a share opened at the same time: quick, without tripping Pinterest's rate limit. */
    const val SHARE_PARALLEL_PINS = 3
    val IMAGE_HEADERS = mapOf(
        "User-Agent" to USER_AGENT,
        // No AVIF: Pinterest would hand back a re-encode instead of the original's own format.
        "Accept" to "image/webp,image/png,image/jpeg,image/*;q=0.8",
    )
    val VIDEO_HEADERS = mapOf(
        "User-Agent" to USER_AGENT,
        "Accept" to "video/mp4,video/*;q=0.8",
    )
}

/**
 * The only way the app reaches the network. HTTPS only; every URL and redirect hop must pass the host
 * allowlist; redirects are followed by hand; bodies are capped while streaming; errors become [ErrorCode]s.
 * No cookies, no cache, no referrer.
 */
class SafeHttp(baseClient: OkHttpClient) {
    /** Redirects off: each hop is checked here before it is followed. */
    val client: OkHttpClient = baseClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(true)
        .cache(null)
        .build()

    class Options(
        val allowHost: (String) -> Boolean,
        val timeoutMs: Long,
        val headers: Map<String, String>,
        val method: String = "GET",
        val maxRedirects: Int = 0,
    )

    /** One request, no redirects followed. The caller must close the response. */
    suspend fun once(url: String, options: Options): Response {
        val parsed = url.toHttpUrlOrNull() ?: throw PinException(ErrorCode.INTERNAL, "malformed URL")
        if (!parsed.isHttps || !options.allowHost(parsed.host)) {
            throw PinException(ErrorCode.UPSTREAM_BLOCKED, "host not allowed: ${parsed.host}")
        }
        val request = Request.Builder().url(parsed).apply {
            options.headers.forEach { (k, v) -> header(k, v) }
            if (options.method == "HEAD") head() else get()
        }.build()
        val call = client.newCall(request)
        call.timeout().timeout(options.timeoutMs, TimeUnit.MILLISECONDS)
        return call.await()
    }

    /** Follows up to [Options.maxRedirects] redirects, re-checking each hop. */
    suspend fun follow(url: String, options: Options): Response {
        var current = url
        repeat(options.maxRedirects + 1) {
            val response = once(current, options)
            if (response.code !in REDIRECT_STATUSES) return response
            val location = response.header("Location")
            response.close()
            val next = location?.let { response.request.url.resolve(it) }
                ?: throw PinException(ErrorCode.UPSTREAM_BLOCKED, "redirect without location")
            current = next.toString()
        }
        throw PinException(ErrorCode.UPSTREAM_BLOCKED, "too many redirects")
    }

    companion object {
        val REDIRECT_STATUSES = setOf(301, 302, 303, 307, 308)

        /** Reads at most [maxBytes] of the body, failing with [tooLarge] beyond that. */
        fun readCapped(response: Response, maxBytes: Long, tooLarge: ErrorCode): ByteArray {
            val body = response.body ?: return ByteArray(0)
            val declared = body.contentLength()
            if (declared > maxBytes) throw PinException(tooLarge, "declared $declared bytes")
            val out = java.io.ByteArrayOutputStream(if (declared in 1..maxBytes) declared.toInt() else 64 * 1024)
            copyCapped(response, out, maxBytes, tooLarge) { _, _ -> }
            return out.toByteArray()
        }

        /** Streams the body into [out], capped, reporting (bytesRead, totalOrNull). */
        fun copyCapped(
            response: Response,
            out: OutputStream,
            maxBytes: Long,
            tooLarge: ErrorCode,
            onProgress: (Long, Long?) -> Unit,
        ): Long {
            val body = response.body ?: return 0
            val total = body.contentLength().takeIf { it > 0 }
            if (total != null && total > maxBytes) throw PinException(tooLarge, "declared $total bytes")
            val buffer = ByteArray(64 * 1024)
            var read = 0L
            var lastReport = 0L
            mapIo {
                body.byteStream().use { input ->
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        read += n
                        if (read > maxBytes) throw PinException(tooLarge, "over $maxBytes bytes")
                        out.write(buffer, 0, n)
                        if (read - lastReport >= 128 * 1024) {
                            lastReport = read
                            onProgress(read, total)
                        }
                    }
                }
            }
            onProgress(read, total)
            return read
        }

        /** Network exceptions → error codes. */
        fun classify(error: Throwable): PinException = when (error) {
            is PinException -> error
            is UnknownHostException, is ConnectException, is NoRouteToHostException ->
                PinException(ErrorCode.NETWORK_OFFLINE, error.javaClass.simpleName, error)
            // A captive portal (hotel / airport Wi-Fi) answers with the wrong certificate.
            is SSLException -> PinException(ErrorCode.NETWORK_OFFLINE, "TLS: ${error.message}", error)
            is InterruptedIOException -> PinException(ErrorCode.UPSTREAM_TIMEOUT, error.message, error)
            is SocketException -> PinException(ErrorCode.NETWORK_OFFLINE, error.message, error)
            is IOException -> PinException(ErrorCode.NETWORK_OFFLINE, error.message, error)
            else -> PinException(ErrorCode.INTERNAL, error.message, error)
        }

        inline fun <T> mapIo(block: () -> T): T =
            try {
                block()
            } catch (e: PinException) {
                throw e
            } catch (e: IOException) {
                throw classify(e)
            }
    }
}

/** Suspends on an OkHttp call; cancelling the coroutine cancels the call. */
internal suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { runCatching { cancel() } }
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            cont.resume(response) { _, _, _ -> response.close() }
        }

        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(SafeHttp.classify(e))
        }
    })
}
