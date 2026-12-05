package com.jotadev.pintdown.core.extract

/**
 * One item of a pin (the pin itself, a carousel card or an idea-pin page) as the page describes it,
 * before any network check. For a video, [video] is set and the image fields describe its cover.
 */
data class ImageCandidate(
    /** i.pinimg.com/originals/… URL when the page names it; null when it must be probed. */
    val originalUrl: String?,
    /** Resized variants on i.pinimg.com, largest first. */
    val variantUrls: List<String>,
    /** The original's size when the page reports it. */
    val width: Int?,
    val height: Int?,
    val video: VideoCandidate? = null,
)

/** A video as the page describes it. */
data class VideoCandidate(
    /** MP4 files on v1.pinimg.com, best first; the others are fallbacks for when one is gone. */
    val mp4Urls: List<String>,
    /** The still Pinterest shows before playback (i.pinimg.com), when the page names one. */
    val posterUrl: String?,
    /** Pixel size of the first file, when known. */
    val width: Int?,
    val height: Int?,
    val durationMs: Long?,
)

data class ExtractedAuthor(val name: String, val username: String?, val avatarUrl: String?)

data class Extraction(
    val title: String?,
    val author: ExtractedAuthor?,
    val images: List<ImageCandidate>,
)

/** What a structured source (relay JSON, REST resource) says about the pin. */
sealed interface SourceReading {
    data object NotFound : SourceReading
    /** A video with no downloadable file at all. */
    data object Video : SourceReading
    data class Found(val extraction: Extraction) : SourceReading
}
