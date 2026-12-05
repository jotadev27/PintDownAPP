package com.jotadev.pintdown.core.extract

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Reads one Pinterest pin object. Pinterest embeds the same pin as GraphQL relay data (camelCase) and
 * as the REST resource (snake_case); every field is read under both spellings.
 */
internal object PinRecordReader {
    private const val STORY_IMAGE_BLOCK = 2.0
    private const val STORY_VIDEO_BLOCK = 3.0
    private val SIZE_KEY = Regex("^(?:images|imageSpec)_")
    private val VIDEO = Regex("video", RegexOption.IGNORE_CASE)
    private val IMAGE = Regex("image", RegexOption.IGNORE_CASE)
    private val VIDEO_KEYS = listOf("videos", "video", "videoDataV2", "video_data_v2", "videoData", "video_data")
    private val EMPTY = ImageCandidate(originalUrl = null, variantUrls = emptyList(), width = null, height = null)

    fun read(pin: JsonObject): SourceReading {
        val items = itemsOf(pin)
        // A video Pinterest lists without any file (not even a playlist) cannot be saved.
        if (items.isEmpty() && hasVideo(pin)) return SourceReading.Video
        return SourceReading.Found(Extraction(titleOf(pin), authorOf(pin), items))
    }

    // ── Story pages and blocks ────────────────────────────────────────────

    private enum class BlockKind { IMAGE, VIDEO, OTHER }

    private fun blockKind(block: JsonObject): BlockKind {
        val name = "${block["__typename"].text().orEmpty()} ${block["type"].text().orEmpty()}"
        val typeId = block.field("blockType", "block_type").number()
        if (VIDEO.containsMatchIn(name) || typeId == STORY_VIDEO_BLOCK) return BlockKind.VIDEO
        if (IMAGE.containsMatchIn(name) || typeId == STORY_IMAGE_BLOCK) return BlockKind.IMAGE
        return if (block.keys.any { it.startsWith("images_") || it == "image" }) BlockKind.IMAGE else BlockKind.OTHER
    }

    private fun storyPages(pin: JsonObject): List<JsonObject> =
        pin.field("storyPinData", "story_pin_data").obj()?.get("pages").objects()

    private fun pageBlocks(page: JsonObject): List<JsonObject> = page["blocks"].objects()

    private fun hasVideo(pin: JsonObject): Boolean =
        pin.field("isVideo", "is_video").isTrue() || pin["videos"].obj() != null ||
            storyPages(pin).any { page -> pageBlocks(page).any { blockKind(it) == BlockKind.VIDEO } }

    // ── Items ─────────────────────────────────────────────────────────────

    /**
     * Carousel cards, else idea-pin pages (one item each: its image, else its video), else the pin
     * itself (its video when it has one, else its image). What the pin holds decides, not its flags:
     * a multi-photo pin may also carry a video Pinterest made from the photos.
     */
    private fun itemsOf(pin: JsonObject): List<ImageCandidate> {
        val pinLevel = candidateOf(pin)

        val carousel = pin.field("carouselData", "carousel_data").obj()
        val slots = carousel?.field("carouselSlots", "carousel_slots").objects().mapNotNull { slot ->
            videoOf(slot)?.let { video -> coverOf(slot).copy(video = video) } ?: candidateOf(slot)
        }
        if (slots.size > 1) return slots

        val pages = storyPages(pin).mapNotNull { page -> pageItem(page, pinLevel) }
        if (pages.size > 1) return pages

        videoOf(pin)?.let { video -> return listOf((pinLevel ?: pages.singleOrNull() ?: EMPTY).copy(video = video)) }
        pages.singleOrNull()?.takeIf { it.video != null }?.let { return listOf(it) }
        return listOfNotNull(pinLevel ?: pages.singleOrNull() ?: slots.singleOrNull())
    }

    private fun pageItem(page: JsonObject, pinLevel: ImageCandidate?): ImageCandidate? {
        val blocks = pageBlocks(page)
        blocks.firstOrNull { blockKind(it) == BlockKind.IMAGE }?.let(::candidateOf)?.let { image ->
            // Pages often lack the original's URL; reuse the pin-level entry for the page it describes.
            val pinHash = pinLevel?.let(Pinimg::hashPathOf)
            return if (pinLevel != null && pinHash != null && Pinimg.hashPathOf(image) == pinHash) pinLevel else image
        }
        val video = blocks.filter { blockKind(it) == BlockKind.VIDEO }.firstNotNullOfOrNull(::videoOf) ?: videoOf(page)
        return video?.let { coverOf(page).copy(video = it) }
    }

    // ── Videos ────────────────────────────────────────────────────────────

    /** The video an object describes (pin `videos`, block `video` / `videoDataV2`, page `video`), if any. */
    private fun videoOf(record: JsonObject): VideoCandidate? {
        val entries = ArrayList<Pinvid.Entry>()
        for (key in VIDEO_KEYS) collectVideoEntries(record[key], entries, depth = 0)
        return Pinvid.buildCandidate(entries)
    }

    /** Every { url, width, height, duration, thumbnail } inside a video object (video_list, videoList, videoListEXP3…). */
    private fun collectVideoEntries(element: JsonElement?, out: MutableList<Pinvid.Entry>, depth: Int) {
        val o = element.obj() ?: return
        if (depth > 4 || out.size > 64) return
        val url = o["url"].text()
        if (url != null) {
            out += Pinvid.Entry(url, o["width"].positiveInt(), o["height"].positiveInt(), o["duration"].positiveInt()?.toLong(), o["thumbnail"].text())
            return
        }
        for (value in o.values) collectVideoEntries(value, out, depth + 1)
    }

    /** The cover image of a video item (page / slot image), or an empty one: the video's own still is used then. */
    private fun coverOf(record: JsonObject): ImageCandidate = candidateOf(record) ?: EMPTY

    // ── Images ────────────────────────────────────────────────────────────

    /** Every size entry on one object: images_<size>, imageSpec_<size>, images{…}, imageLargeUrl, image{…}. */
    private fun imageRefs(record: JsonObject, depth: Int = 0): List<Pinimg.ImageRef> {
        val refs = ArrayList<Pinimg.ImageRef>()
        fun push(value: JsonElement?) {
            val o = value.obj() ?: return
            val url = o["url"].text() ?: return
            refs += Pinimg.ImageRef(url, o["width"].positiveInt(), o["height"].positiveInt())
        }
        for ((key, value) in record) if (SIZE_KEY.containsMatchIn(key)) push(value)
        record["images"].obj()?.values?.forEach { push(it) }
        record.field("imageLargeUrl", "image_large_url").text()?.let { refs += Pinimg.ImageRef(it) }
        if (depth < 3) record["image"].obj()?.let { refs += imageRefs(it, depth + 1) }
        return refs
    }

    private fun candidateOf(record: JsonObject): ImageCandidate? = Pinimg.buildCandidate(imageRefs(record))

    // ── Metadata ──────────────────────────────────────────────────────────

    private fun titleOf(pin: JsonObject): String? =
        pin["title"].text()
            ?: pin.field("gridTitle", "grid_title").text()
            ?: pin.field("closeupUnifiedTitle", "closeup_unified_title").text()

    private fun authorOf(pin: JsonObject): ExtractedAuthor? {
        val people = listOf(
            pin.field("nativeCreator", "native_creator"),
            pin.field("closeupAttribution", "closeup_attribution"),
            pin["pinner"],
        )
        for (person in people) {
            val user = person.obj() ?: continue
            val name = user.field("fullName", "full_name").text() ?: user["username"].text() ?: continue
            val avatar = listOf("imageLargeUrl", "image_large_url", "imageMediumUrl", "image_medium_url")
                .mapNotNull { user[it].text() }
                .firstOrNull { Pinimg.parse(it) != null }
            return ExtractedAuthor(name, user["username"].text(), avatar)
        }
        return null
    }
}
