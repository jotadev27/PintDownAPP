package com.jotadev.pintdown.core.url

import com.jotadev.pintdown.core.model.ErrorCode
import com.jotadev.pintdown.core.model.PinException
import com.jotadev.pintdown.core.model.PinId
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

sealed interface PinReference {
    data class Direct(val id: PinId) : PinReference
    data class ShortLink(val url: String) : PinReference
    /** /multi-pin-share/<id>/: several pins shared at once. Only the numeric ID is kept. */
    data class MultiShare(val id: PinId) : PinReference
}

/**
 * Reduces pasted or shared text to a pin ID (or a pin.it link to resolve). Nothing else from the
 * input is ever used to build a request. Port of the web app's url-parser.ts.
 */
object PinUrlParser {
    const val MAX_INPUT_LENGTH = 2048

    /**
     * First Pinterest-looking link in the text: share messages wrap the link in words. The lookbehind
     * stops a match from starting mid-hostname (evilpinterest.com) or after credentials (user@…).
     */
    private val LINK_IN_TEXT = Regex(
        "(?:https?://)?(?<![a-z0-9.@:-])(?:[a-z0-9-]+\\.)*(?:pinterest\\.[a-z.]{2,6}|pin\\.it)/[^\\s\"'<>]*",
        RegexOption.IGNORE_CASE,
    )
    private val BARE_PIN_ID = Regex("^\\d{6,25}$")
    private val PIN_PATH = Regex("^/pin/(?:[^/]*--)?(\\d{1,25})(?:/|$)")
    private val MULTI_SHARE_PATH = Regex("^/multi-pin-share/(\\d{1,25})(?:/|$)")
    private val SHORT_CODE_PATH = Regex("^/([A-Za-z0-9_-]{1,32})/?$")
    private val SCHEME = Regex("^https?://", RegexOption.IGNORE_CASE)

    private fun invalid(detail: String) = PinException(ErrorCode.INVALID_URL, detail)

    /** /pin/123/ or /pin/some-title--123/ → 123. */
    fun pinIdFromPath(path: String): PinId? = PIN_PATH.find(path)?.groupValues?.get(1)?.let(PinId::parse)

    /**
     * /multi-pin-share/<id>/ (several pins shared at once) → the share's ID. The invite code and the
     * sender in the query are never kept: the share is read with the ID alone.
     */
    fun shareIdFromPath(path: String): PinId? = MULTI_SHARE_PATH.find(path)?.groupValues?.get(1)?.let(PinId::parse)

    /** Cheap check for the UI: does the text contain anything that could be a pin link? */
    fun looksLikePinLink(text: String): Boolean =
        text.length <= MAX_INPUT_LENGTH && (BARE_PIN_ID.matches(text.trim()) || LINK_IN_TEXT.containsMatchIn(text))

    fun parse(input: String): PinReference {
        val text = input.trim()
        if (text.isEmpty() || text.length > MAX_INPUT_LENGTH) throw invalid("empty or too long")

        if (BARE_PIN_ID.matches(text)) PinId.parse(text)?.let { return PinReference.Direct(it) }

        val link = LINK_IN_TEXT.find(text)?.value ?: throw invalid("no Pinterest link found")
        val url = (if (SCHEME.containsMatchIn(link)) link else "https://$link").toHttpUrlOrNull()
            ?: throw invalid("malformed URL")
        if (url.username.isNotEmpty() || url.password.isNotEmpty() || url.port != HttpUrl.defaultPort(url.scheme)) {
            throw invalid("credentials or port in URL")
        }

        val host = url.host.lowercase()
        val path = url.encodedPath
        if (host == "pin.it") {
            val code = SHORT_CODE_PATH.find(path)?.groupValues?.get(1) ?: throw invalid("malformed pin.it link")
            return PinReference.ShortLink("https://pin.it/$code")
        }
        if (Hosts.isPinterestPage(host)) {
            shareIdFromPath(path)?.let { return PinReference.MultiShare(it) }
            val id = pinIdFromPath(path) ?: throw invalid("Pinterest link is not a pin")
            return PinReference.Direct(id)
        }
        throw invalid("not a Pinterest host: $host")
    }
}
