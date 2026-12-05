package com.jotadev.pintdown.core.extract

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Extractor 3 — JSON-LD: Pinterest's SEO snippet names the original image URL directly. */
internal object JsonLdExtractor {
    fun extract(html: String): Extraction? {
        for (tag in HtmlScan.scriptTags(html)) {
            if ("application/ld+json" !in tag.attrs) continue
            val parsed = parseJsonOrNull(tag.body) ?: continue
            val graph = parsed.obj()?.get("@graph").arr()
            val items: List<JsonElement> = when {
                parsed is JsonArray -> parsed
                graph.isNotEmpty() -> graph
                else -> listOf(parsed)
            }
            for (item in items) {
                val posting = item as? JsonObject ?: continue
                val urls = imageUrls(posting["image"])
                if (urls.isEmpty()) continue
                val images = Pinimg.candidatesByImage(urls.map { Pinimg.ImageRef(it) })
                if (images.isEmpty()) continue
                val author = posting["author"].obj()
                val authorName = author?.get("name").text()
                return Extraction(
                    title = posting["headline"].text() ?: posting["name"].text(),
                    author = authorName?.let { ExtractedAuthor(it, author?.get("alternateName").text(), null) },
                    images = images,
                )
            }
        }
        return null
    }

    private fun imageUrls(image: JsonElement?): List<String> {
        val entries = if (image is JsonArray) image else listOfNotNull(image)
        return entries.mapNotNull { it.text() ?: it.obj()?.get("url").text() }
    }
}

/** Extractor 4 — Open Graph / Twitter meta tags. Last resort: names only a resized variant (736x). */
internal object MetaExtractor {
    private val IMAGE_KEYS = setOf("og:image", "og:image:url", "twitter:image", "twitter:image:src")
    private val TITLE_KEYS = setOf("og:title", "twitter:title")

    fun extract(html: String): Extraction? {
        val image = HtmlScan.metaContent(html, IMAGE_KEYS) ?: return null
        val images = Pinimg.candidatesByImage(listOf(Pinimg.ImageRef(image)))
        if (images.isEmpty()) return null
        return Extraction(HtmlScan.metaContent(html, TITLE_KEYS), null, images)
    }
}
