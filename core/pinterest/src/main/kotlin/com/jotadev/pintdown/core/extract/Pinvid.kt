package com.jotadev.pintdown.core.extract

/**
 * Pinterest video URLs on v1.pinimg.com. One video comes in several files:
 *   /videos/mc/720p/<aa>/<bb>/<cc>/<hash>.mp4            idea pins, 720p at the highest bitrate
 *   /videos/mc/expMp4/<aa>/<bb>/<cc>/<hash>_t1…_t4.mp4   idea pins, same size, lower bitrates
 *   /videos/iht/expMp4/<aa>/<bb>/<cc>/<hash>_720w.mp4    regular video pins
 *   /videos/<kind>/hls/<aa>/<bb>/<cc>/<hash>.m3u8         streaming playlist (never 1080p today)
 * The width/height Pinterest reports next to each file is often the upload's, not the file's.
 */
object Pinvid {
    private val MP4 = Regex("^https://v1\\.pinimg\\.com/videos/(?:[A-Za-z0-9_-]+/){1,8}[A-Za-z0-9_-]{8,96}\\.mp4$")
    private val HLS = Regex("^https://v1\\.pinimg\\.com/videos/([A-Za-z0-9]+)/hls/((?:[0-9a-f]{2}/){3})([0-9a-f]{16,64})\\.m3u8$")
    private val POSTER = Regex("^https://i\\.pinimg\\.com/videos/thumbnails/(?:[A-Za-z0-9_-]+/){1,6}[A-Za-z0-9_.-]{8,96}\\.(?:jpe?g|png|webp)$")
    private val HEIGHT_DIR = Regex("/(\\d{3,4})p/")
    private val WIDTH_SUFFIX = Regex("_(\\d{3,4})w\\.mp4$")
    private val TIER_SUFFIX = Regex("_t(\\d)\\.mp4$")

    /** One video file entry as the page lists it. */
    data class Entry(val url: String, val width: Int? = null, val height: Int? = null, val durationMs: Long? = null, val thumbnail: String? = null)

    fun isMp4(url: String): Boolean = MP4.matches(url) && ".." !in url
    fun isPoster(url: String): Boolean = POSTER.matches(url) && ".." !in url

    /**
     * Larger = better. A named resolution (720p, _720w) beats the _tN files, which are the same
     * size at lower bitrates (_t4 the highest of them).
     */
    fun rank(url: String): Int {
        HEIGHT_DIR.find(url)?.let { return it.groupValues[1].toInt() * 10 + 5 }
        WIDTH_SUFFIX.find(url)?.let { return it.groupValues[1].toInt() * 10 + 4 }
        TIER_SUFFIX.find(url)?.let { return 7000 + it.groupValues[1].toInt() }
        return 0
    }

    /** The progressive MP4 that sits next to an HLS playlist, for videos listed only as HLS. */
    fun mp4NextToHls(url: String): String? {
        val m = HLS.find(url) ?: return null
        val (kind, dirs, hash) = m.destructured
        return if (kind == "mc") "https://v1.pinimg.com/videos/mc/720p/$dirs$hash.mp4"
        else "https://v1.pinimg.com/videos/$kind/expMp4/$dirs${hash}_720w.mp4"
    }

    /** Every file entry of one video → a candidate with its MP4s best first, or null without any. */
    fun buildCandidate(entries: List<Entry>): VideoCandidate? {
        val listed = entries.filter { isMp4(it.url) }
        val derived = entries.mapNotNull { mp4NextToHls(it.url) }.filter(::isMp4)
            .map { url -> Entry(url, entries.firstNotNullOfOrNull { it.width }, entries.firstNotNullOfOrNull { it.height }) }
        val files = (listed + derived)
            .distinctBy { it.url }
            .sortedWith(compareByDescending<Entry> { rank(it.url) }.thenByDescending { (it.width ?: 0).toLong() * (it.height ?: 0) })
        if (files.isEmpty()) return null
        val best = files.first()
        val (width, height) = fileSize(best)
        return VideoCandidate(
            mp4Urls = files.map { it.url },
            posterUrl = entries.firstNotNullOfOrNull { e -> e.thumbnail?.takeIf(::isPoster) },
            width = width,
            height = height,
            durationMs = entries.mapNotNull { it.durationMs }.maxOrNull(),
        )
    }

    /** The reported size, scaled down to the resolution the file name states (a 720p file of a 1080p upload). */
    private fun fileSize(entry: Entry): Pair<Int?, Int?> {
        val w = entry.width ?: return null to null
        val h = entry.height ?: return null to null
        val short = minOf(w, h)
        val named = HEIGHT_DIR.find(entry.url)?.groupValues?.get(1)?.toInt()
            ?: WIDTH_SUFFIX.find(entry.url)?.groupValues?.get(1)?.toInt()
            ?: if (TIER_SUFFIX.containsMatchIn(entry.url)) 720 else null
        if (named == null || short <= named) return w to h
        val scale = named.toDouble() / short
        return Math.round(w * scale).toInt() to Math.round(h * scale).toInt()
    }
}
