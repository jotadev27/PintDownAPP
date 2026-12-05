package com.jotadev.pintdown.core.net

import com.jotadev.pintdown.core.extract.ImageCandidate
import com.jotadev.pintdown.core.extract.PinExtractor
import com.jotadev.pintdown.core.extract.ShareList
import com.jotadev.pintdown.core.extract.Pinimg
import com.jotadev.pintdown.core.extract.VideoCandidate
import com.jotadev.pintdown.core.model.ErrorCode
import com.jotadev.pintdown.core.model.Pin
import com.jotadev.pintdown.core.model.PinAuthor
import com.jotadev.pintdown.core.model.PinException
import com.jotadev.pintdown.core.model.PinId
import com.jotadev.pintdown.core.model.MediaType
import com.jotadev.pintdown.core.model.PinMedia
import com.jotadev.pintdown.core.model.PinSource
import com.jotadev.pintdown.core.url.Hosts
import com.jotadev.pintdown.core.url.PinReference
import com.jotadev.pintdown.core.url.PinUrlParser
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl

/** Pasted text → pin ID → pin page → extraction → best file URLs (original images, best MP4s). */
class PinterestClient(private val http: SafeHttp) {
    private val shortLinks = ShortLinkResolver(http)

    suspend fun resolve(input: String): Pin = when (val ref = PinUrlParser.parse(input)) {
        is PinReference.Direct -> resolveById(ref.id)
        is PinReference.MultiShare -> resolveShare(ref.id)
        is PinReference.ShortLink -> when (val target = shortLinks.resolve(ref.url)) {
            is PinReference.Direct -> resolveById(target.id)
            is PinReference.MultiShare -> resolveShare(target.id)
            is PinReference.ShortLink -> throw PinException(ErrorCode.SHORT_LINK_FAILED, "short link to a short link")
        }
    }

    /**
     * A multi-pin share: its pin IDs come from the endpoint Pinterest's own share page uses (sent the
     * share's numeric ID only, never the invite code or sender), then each pin is read from its page
     * as usual. All their files make one carousel, each item knowing the pin it comes from. Pins that
     * fail are left out; only a share with nothing usable fails.
     */
    suspend fun resolveShare(id: PinId): Pin {
        val pinIds = fetchShareList(id)
        val gate = Semaphore(Limits.SHARE_PARALLEL_PINS)
        val pins = coroutineScope {
            pinIds.map { pinId ->
                async {
                    gate.withPermit {
                        try {
                            Result.success(resolveById(pinId))
                        } catch (e: PinException) {
                            Result.failure(e)
                        }
                    }
                }
            }.awaitAll()
        }
        val usable = pins.mapNotNull { it.getOrNull() }
        if (usable.isEmpty()) throw pins.firstNotNullOfOrNull { it.exceptionOrNull() } ?: shareError(id, "no pins")
        val media = usable.flatMap { pin -> pin.media.map { it.copy(source = PinSource(pin.id, pin.title, pin.author)) } }
        return Pin(
            id = id,
            title = null,
            author = null,
            media = media.mapIndexed { index, item -> item.copy(index = index) },
            isShare = true,
        )
    }

    private suspend fun fetchShareList(id: PinId): List<PinId> {
        val data = """{"options":{"url":"/v3/multipinshare/${id.value}/","data":{"fields":"multipinshare.pins(),pin.id"}},"context":{}}"""
        val url = HttpUrl.Builder()
            .scheme("https")
            .host(Hosts.PIN_PAGE_HOST)
            .addPathSegments("resource/ApiResource/get/")
            .addQueryParameter("source_url", "/multi-pin-share/${id.value}/")
            .addQueryParameter("data", data)
            .build()
        val response = http.once(url.toString(), SafeHttp.Options(Hosts::isPinterestPage, Limits.PAGE_TIMEOUT_MS, Limits.RESOURCE_HEADERS))
        val body = response.use {
            when (it.code) {
                200 -> Unit
                429 -> throw PinException(ErrorCode.UPSTREAM_RATE_LIMITED, "share list")
                else -> throw shareError(id, "share list HTTP ${it.code}")
            }
            SafeHttp.readCapped(it, Limits.MAX_RESOURCE_BYTES, ErrorCode.UPSTREAM_BLOCKED).toString(Charsets.UTF_8)
        }
        return ShareList.pinIds(body).ifEmpty { throw shareError(id, "share list empty or unreadable") }
    }

    /** The share couldn't be read: explain it and offer its page on Pinterest (built from the ID alone). */
    private fun shareError(id: PinId, detail: String) =
        PinException(ErrorCode.MULTI_PIN_SHARE, detail, pageUrl = "https://www.pinterest.com/multi-pin-share/${id.value}/")

    suspend fun resolveById(id: PinId): Pin {
        val html = fetchPinPage(id)
        val extracted = PinExtractor.extract(html, id)
        val resolved = coroutineScope {
            extracted.images.map { candidate ->
                async {
                    try {
                        Result.success(resolveCandidate(candidate))
                    } catch (e: PinException) {
                        Result.failure(e)
                    }
                }
            }.awaitAll()
        }
        // One unreadable card doesn't sink the others; only a pin with nothing usable fails.
        val media = resolved.mapNotNull { it.getOrNull() }
        if (media.isEmpty()) throw resolved.firstNotNullOf { it.exceptionOrNull() }
        return Pin(
            id = id,
            title = extracted.title,
            author = extracted.author?.let { PinAuthor(it.name, it.username, it.avatarUrl) },
            media = media.mapIndexed { index, item -> item.copy(index = index) },
        )
    }

    private suspend fun fetchPinPage(id: PinId, retryOnRateLimit: Boolean = true): String {
        val response = http.follow(
            "${Hosts.PIN_PAGE_ORIGIN}/pin/${id.value}/",
            SafeHttp.Options(Hosts::isPinterestPage, Limits.PAGE_TIMEOUT_MS, Limits.PAGE_HEADERS, maxRedirects = Limits.PAGE_MAX_REDIRECTS),
        )
        response.use {
            when (it.code) {
                200 -> Unit
                404, 410 -> throw PinException(ErrorCode.PIN_NOT_FOUND, "HTTP ${it.code}")
                429 -> {
                    // One retry after Retry-After (≤ 5 s), then give up.
                    if (!retryOnRateLimit) throw PinException(ErrorCode.UPSTREAM_RATE_LIMITED)
                    val wait = it.header("Retry-After")?.toLongOrNull()?.coerceIn(1, 5) ?: 2
                    it.close()
                    delay(wait * 1000)
                    return fetchPinPage(id, retryOnRateLimit = false)
                }
                else -> throw PinException(ErrorCode.UPSTREAM_BLOCKED, "pin page HTTP ${it.code}")
            }
            val type = it.header("Content-Type").orEmpty()
            if ("text/html" !in type) throw PinException(ErrorCode.UPSTREAM_BLOCKED, "pin page type $type")
            return SafeHttp.readCapped(it, Limits.MAX_PAGE_BYTES, ErrorCode.UPSTREAM_BLOCKED).toString(Charsets.UTF_8)
        }
    }

    /**
     * Candidate → final URL: for a video, its best MP4; for an image, the original named by the page,
     * else the original found by probing /originals/<hash>.{jpg,png,webp,gif} (a wrong extension
     * returns 403), else the largest variant. The index is set by the caller.
     */
    private suspend fun resolveCandidate(candidate: ImageCandidate): PinMedia {
        val preview = previewUrl(candidate)
        val thumb = thumbUrl(candidate)
        candidate.video?.let { return videoOf(it, preview, thumb) }
        candidate.originalUrl?.let { original ->
            return PinMedia(0, MediaType.IMAGE, original, candidate.variantUrls, preview ?: original, thumb ?: preview ?: original,
                candidate.width, candidate.height, isOriginal = true)
        }
        val probed = Pinimg.hashPathOf(candidate)?.let { probeOriginal(it) }
        if (probed != null) {
            return PinMedia(0, MediaType.IMAGE, probed, candidate.variantUrls, preview ?: probed, thumb ?: preview ?: probed,
                null, null, isOriginal = true)
        }
        val largest = candidate.variantUrls.firstOrNull()
            ?: throw PinException(ErrorCode.NO_IMAGE_FOUND, "candidate has no usable URL")
        return PinMedia(0, MediaType.IMAGE, largest, candidate.variantUrls.drop(1), preview ?: largest, thumb ?: largest,
            null, null, isOriginal = false)
    }

    /** The still shown for a video: its cover image, else the frame Pinterest extracted (none: no preview). */
    private fun videoOf(video: VideoCandidate, preview: String?, thumb: String?): PinMedia {
        val still = preview ?: video.posterUrl ?: ""
        return PinMedia(
            index = 0, type = MediaType.VIDEO, url = video.mp4Urls.first(), fallbackUrls = video.mp4Urls.drop(1),
            previewUrl = still, thumbUrl = thumb ?: still, width = video.width, height = video.height,
            isOriginal = true, durationMs = video.durationMs,
        )
    }

    private suspend fun probeOriginal(hashPath: String): String? = coroutineScope {
        PROBE_EXTENSIONS.map { ext ->
            async {
                val url = Pinimg.originalUrl(hashPath, ext)
                try {
                    http.once(url, SafeHttp.Options(Hosts::isImage, Limits.PROBE_TIMEOUT_MS, Limits.IMAGE_HEADERS, method = "HEAD")).use {
                        if (it.code == 200 && it.header("Content-Type").orEmpty().startsWith("image/")) url else null
                    }
                } catch (_: PinException) {
                    null // a failed probe only means "not this extension"
                }
            }
        }.awaitAll().firstOrNull { it != null }
    }

    private companion object {
        val PROBE_EXTENSIONS = listOf("jpg", "png", "webp", "gif")
        const val MAX_PREVIEW_WIDTH = 1200
        const val THUMB_WIDTH = 236

        /** Largest variant up to 1200 px: sharp on a tablet, a fraction of the original's bytes. */
        fun previewUrl(c: ImageCandidate): String? =
            c.variantUrls.firstOrNull { rankOf(it) in 1..MAX_PREVIEW_WIDTH } ?: c.variantUrls.firstOrNull()

        fun thumbUrl(c: ImageCandidate): String? =
            c.variantUrls.lastOrNull { rankOf(it) >= THUMB_WIDTH } ?: c.variantUrls.lastOrNull()

        fun rankOf(url: String): Int = Pinimg.parse(url)?.let { Pinimg.sizeRank(it.size) } ?: 0
    }
}
