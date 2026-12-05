package com.jotadev.pintdown.core.model

/** Numeric pin ID, 1–25 digits. Every outbound URL is built from this, never from pasted text. */
@JvmInline
value class PinId private constructor(val value: String) {
    override fun toString(): String = value

    companion object {
        private val DIGITS = Regex("^\\d{1,25}$")

        fun parse(raw: String): PinId? = if (DIGITS.matches(raw)) PinId(raw) else null
    }
}

data class PinAuthor(
    val name: String,
    val username: String?,
    /** i.pinimg.com URL or null. */
    val avatarUrl: String?,
)

enum class MediaType { IMAGE, VIDEO }

/** The pin an item comes from, when a link gathers several pins (a multi-pin share). */
data class PinSource(
    val id: PinId,
    val title: String?,
    val author: PinAuthor?,
) {
    /** Built from the validated numeric ID only. */
    val pageUrl: String get() = "https://www.pinterest.com/pin/${id.value}/"
}

/** One item of a pin: the pin itself, a carousel card or an idea-pin page. */
data class PinMedia(
    val index: Int,
    val type: MediaType,
    /** Best file: the original upload (image) or the best MP4 (video). */
    val url: String,
    /** Tried in order when [url] is gone (403/404/410): the largest resized variants, or the other MP4s. */
    val fallbackUrls: List<String>,
    /** A still (≤ 1200 px wide) for the on-screen preview; the download always uses [url]. */
    val previewUrl: String,
    /** Small still for carousel thumbnails. */
    val thumbUrl: String,
    /** The file's pixel size when Pinterest reports it. */
    val width: Int?,
    val height: Int?,
    /** False only when an image's original is gone and its largest variant is used. */
    val isOriginal: Boolean,
    /** Videos only. */
    val durationMs: Long? = null,
    /** Set for the items of a multi-pin share: the pin each one belongs to (its title, author, page). */
    val source: PinSource? = null,
) {
    val isVideo: Boolean get() = type == MediaType.VIDEO
}

/**
 * What a link leads to: one pin, or (when [isShare]) a multi-pin share, several pins sent at once,
 * whose items are all the shared pins' files in order. A share's [id] is the share's own ID.
 */
data class Pin(
    val id: PinId,
    val title: String?,
    val author: PinAuthor?,
    val media: List<PinMedia>,
    val isShare: Boolean = false,
) {
    /** Built from the validated numeric ID only. Parsing it again leads back to this pin or share. */
    val pageUrl: String get() =
        if (isShare) "https://www.pinterest.com/multi-pin-share/${id.value}/" else "https://www.pinterest.com/pin/${id.value}/"
}
