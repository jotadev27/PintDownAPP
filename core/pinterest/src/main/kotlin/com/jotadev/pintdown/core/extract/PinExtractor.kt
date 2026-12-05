package com.jotadev.pintdown.core.extract

import com.jotadev.pintdown.core.model.ErrorCode
import com.jotadev.pintdown.core.model.PinException
import com.jotadev.pintdown.core.model.PinId

/**
 * Runs the extractors in priority order. Pinterest serves several page variants for the same pin, so
 * no single source is reliable: images come from the first that finds any; title and author from the
 * first that has them. Port of the web app's extract-pin.ts.
 */
object PinExtractor {
    /** Upper bound on items per pin; carousels and idea pins hold at most a few dozen. */
    const val MAX_IMAGES = 50

    fun extract(html: String, pinId: PinId): Extraction {
        val id = pinId.value
        val structured = listOfNotNull(RelayExtractor.extract(html, id), ResourceExtractor.extract(html, id))
        val readings = structured.filterIsInstance<SourceReading.Found>().map { it.extraction }

        // The two structured sources describe the same pin, but either may lack part of it (a page
        // variant without the carousel, or without the video): the fuller one wins.
        val best = readings.filter { it.images.isNotEmpty() }
            .maxWithOrNull(compareBy<Extraction> { it.images.size }.thenBy { r -> r.images.count { it.video != null } })
        if (best == null) {
            if (structured.any { it is SourceReading.Video }) throw PinException(ErrorCode.VIDEO_PIN, "pin $id")
            if (readings.isEmpty() && structured.any { it is SourceReading.NotFound }) {
                throw PinException(ErrorCode.PIN_NOT_FOUND, "pin $id")
            }
        }

        val sources = listOfNotNull(best) + readings + listOfNotNull(JsonLdExtractor.extract(html), MetaExtractor.extract(html))
        val images = sources.firstOrNull { it.images.isNotEmpty() }?.images.orEmpty()
        if (images.isEmpty()) throw PinException(ErrorCode.NO_IMAGE_FOUND, "no extractor found an image for $id")

        return Extraction(
            title = sources.firstNotNullOfOrNull { it.title },
            author = sources.firstNotNullOfOrNull { it.author },
            images = withOriginalsFromPage(withSizesFromSources(images.take(MAX_IMAGES), sources), html),
        )
    }

    /** Borrows the original's width/height from another source that describes the same image. */
    private fun withSizesFromSources(images: List<ImageCandidate>, sources: List<Extraction>): List<ImageCandidate> {
        val sized = sources.flatMap { it.images }.filter { it.width != null && it.height != null }
        return images.map { image ->
            if (image.video != null || (image.width != null && image.height != null)) return@map image
            val hash = Pinimg.hashPathOf(image) ?: return@map image
            val match = sized.firstOrNull { Pinimg.hashPathOf(it) == hash } ?: return@map image
            image.copy(width = match.width, height = match.height)
        }
    }

    /** pinimg-scan: fills in originals the page mentions elsewhere (e.g. JSON with escaped slashes). */
    private fun withOriginalsFromPage(images: List<ImageCandidate>, html: String): List<ImageCandidate> {
        if (images.all { it.originalUrl != null }) return images
        val unescaped = html.replace("\\/", "/")
        return images.map { image ->
            if (image.originalUrl != null) return@map image
            val original = Pinimg.hashPathOf(image)?.let { Pinimg.findOriginalInHtml(unescaped, it) }
            if (original != null) image.copy(originalUrl = original) else image
        }
    }
}
