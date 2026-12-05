package com.jotadev.pintdown.core.extract

/**
 * Pinterest CDN URLs: https://i.pinimg.com/<size>/<aa>/<bb>/<cc>/<hash>.<ext>
 * Every size of one image shares the hash path; "originals" is the untouched upload.
 */
object Pinimg {
    private val URL = Regex(
        "^https://i\\.pinimg\\.com/([A-Za-z0-9_]+)/((?:[0-9a-f]{2}/){3}[0-9a-f]{16,64})\\.(jpe?g|png|gif|webp)$",
        RegexOption.IGNORE_CASE,
    )
    private val HASH_PATH = Regex("^(?:[0-9a-f]{2}/){3}[0-9a-f]{16,64}$", RegexOption.IGNORE_CASE)
    private val LEADING_NUMBER = Regex("^(\\d+)")

    data class Ref(val size: String, val hashPath: String, val ext: String)

    data class ImageRef(val url: String, val width: Int? = null, val height: Int? = null)

    fun parse(url: String): Ref? {
        val m = URL.find(url) ?: return null
        return Ref(m.groupValues[1], m.groupValues[2].lowercase(), m.groupValues[3].lowercase())
    }

    fun originalUrl(hashPath: String, ext: String): String {
        require(HASH_PATH.matches(hashPath)) { "invalid pinimg hash path" }
        return "https://i.pinimg.com/originals/$hashPath.$ext"
    }

    /** Larger number = larger image. "originals" always wins. */
    fun sizeRank(size: String): Int {
        if (size == "originals") return Int.MAX_VALUE
        return LEADING_NUMBER.find(size)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    /** Builds one candidate from refs that all describe the same image. Non-pinimg URLs are dropped. */
    fun buildCandidate(refs: List<ImageRef>): ImageCandidate? {
        val parsed = refs.mapNotNull { ref -> parse(ref.url)?.let { ref to it } }
        if (parsed.isEmpty()) return null

        // Several entries may name the original; prefer one that also reports its size.
        val originals = parsed.filter { it.second.size == "originals" }
        val original = originals.firstOrNull { (it.first.width ?: 0) > 0 && (it.first.height ?: 0) > 0 }
            ?: originals.firstOrNull()
        val variants = parsed
            .filter { it.second.size != "originals" }
            .sortedByDescending { sizeRank(it.second.size) }
            .map { it.first.url }
            .distinct()

        return ImageCandidate(
            originalUrl = original?.first?.url,
            variantUrls = variants,
            width = original?.first?.width?.takeIf { it > 0 },
            height = original?.first?.height?.takeIf { it > 0 },
        )
    }

    /** Groups refs by image (hash path), one candidate per image, in first-seen order. */
    fun candidatesByImage(refs: List<ImageRef>): List<ImageCandidate> {
        val groups = LinkedHashMap<String, MutableList<ImageRef>>()
        for (ref in refs) {
            val hash = parse(ref.url)?.hashPath ?: continue
            groups.getOrPut(hash) { mutableListOf() } += ref
        }
        return groups.values.mapNotNull { buildCandidate(it) }
    }

    fun hashPathOf(candidate: ImageCandidate): String? {
        val url = candidate.originalUrl ?: candidate.variantUrls.firstOrNull() ?: return null
        return parse(url)?.hashPath
    }

    /** pinimg-scan: the original's URL (with its real extension) anywhere in the page. */
    fun findOriginalInHtml(unescapedHtml: String, hashPath: String): String? {
        if (!HASH_PATH.matches(hashPath)) return null
        val pattern = Regex(
            "https://i\\.pinimg\\.com/originals/${Regex.escape(hashPath)}\\.(?:jpe?g|png|gif|webp)",
            RegexOption.IGNORE_CASE,
        )
        return pattern.find(unescapedHtml)?.value
    }
}
