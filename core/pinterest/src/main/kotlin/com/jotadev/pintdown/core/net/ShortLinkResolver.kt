package com.jotadev.pintdown.core.net

import com.jotadev.pintdown.core.model.ErrorCode
import com.jotadev.pintdown.core.model.PinException
import com.jotadev.pintdown.core.url.Hosts
import com.jotadev.pintdown.core.url.PinReference
import com.jotadev.pintdown.core.url.PinUrlParser

/**
 * Follows a pin.it link hop by hop until a pin page (or a multi-pin share) URL appears. Only pin.it and
 * api.pinterest.com are fetched; the ID is read from the Location header, the page itself is never
 * requested here. Returns a [PinReference.Direct] or a [PinReference.MultiShare].
 */
class ShortLinkResolver(private val http: SafeHttp) {
    suspend fun resolve(shortUrl: String): PinReference {
        var url = shortUrl
        repeat(Limits.SHORT_LINK_MAX_HOPS) { hop ->
            val response = try {
                http.once(url, SafeHttp.Options(Hosts::isShortLink, Limits.PAGE_TIMEOUT_MS, Limits.PAGE_HEADERS))
            } catch (e: PinException) {
                if (e.code.isTransient) throw e
                throw PinException(ErrorCode.SHORT_LINK_FAILED, "hop $hop refused", e)
            }
            val location = response.use { it.header("Location") }
            if (response.code == 429) throw PinException(ErrorCode.UPSTREAM_RATE_LIMITED, url)
            if (response.code !in SafeHttp.REDIRECT_STATUSES || location == null) {
                throw PinException(ErrorCode.SHORT_LINK_FAILED, "hop $hop: ${response.code}")
            }
            val next = response.request.url.resolve(location)
                ?: throw PinException(ErrorCode.SHORT_LINK_FAILED, "malformed Location")
            if (Hosts.isPinterestPage(next.host)) {
                PinUrlParser.shareIdFromPath(next.encodedPath)?.let { return PinReference.MultiShare(it) }
                // A Pinterest page that isn't a pin (e.g. the homepage) means the code is invalid.
                return PinUrlParser.pinIdFromPath(next.encodedPath)?.let { PinReference.Direct(it) }
                    ?: throw PinException(ErrorCode.SHORT_LINK_FAILED, "redirected to a non-pin page")
            }
            if (!Hosts.isShortLink(next.host)) throw PinException(ErrorCode.SHORT_LINK_FAILED, "left Pinterest")
            url = next.toString()
        }
        throw PinException(ErrorCode.SHORT_LINK_FAILED, "too many hops")
    }
}
