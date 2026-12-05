package com.jotadev.pintdown.core

import com.jotadev.pintdown.core.extract.PinExtractor
import com.jotadev.pintdown.core.model.ErrorCode
import com.jotadev.pintdown.core.model.PinException
import com.jotadev.pintdown.core.model.PinId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.URLEncoder

class PinExtractorTest {
    private val id = PinId.parse("123456")!!
    private val hash = "aa/bb/cc/0123456789abcdef0123456789abcdef"

    private fun relay(data: String, vars: String = """{"variables":{"pinId":"123456"}}"""): String {
        val key = URLEncoder.encode(vars, "UTF-8")
        return """<script data-relay-completed-request="true">window.__PWS_RELAY_REGISTER_COMPLETED_REQUEST__("$key", {"data":{"v3GetPinQuery":$data}});</script>"""
    }

    @Test fun relayOriginalWithSize() {
        val html = relay(
            """{"data":{"entityId":"123456","title":"Lake","images_orig":{"url":"https://i.pinimg.com/originals/$hash.png","width":1672,"height":941},
            "images_736x":{"url":"https://i.pinimg.com/736x/$hash.jpg","width":736,"height":414},
            "nativeCreator":{"fullName":"Ana","username":"ana"}}}""",
        )
        val result = PinExtractor.extract(html, id)
        assertEquals("Lake", result.title)
        assertEquals("Ana", result.author?.name)
        val image = result.images.single()
        assertEquals("https://i.pinimg.com/originals/$hash.png", image.originalUrl)
        assertEquals(1672, image.width)
        assertEquals(listOf("https://i.pinimg.com/736x/$hash.jpg"), image.variantUrls)
    }

    @Test fun carouselGivesOneImagePerSlot() {
        val h2 = "dd/ee/ff/0123456789abcdef0123456789abcdee"
        val html = relay(
            """{"data":{"entityId":"123456","carouselData":{"carouselSlots":[
              {"images_orig":{"url":"https://i.pinimg.com/originals/$hash.jpg"}},
              {"images_orig":{"url":"https://i.pinimg.com/originals/$h2.jpg"}}]}}}""",
        )
        assertEquals(2, PinExtractor.extract(html, id).images.size)
    }

    @Test fun videoWithoutFilesIsRejected() {
        val html = relay("""{"data":{"entityId":"123456","isVideo":true}}""")
        try { PinExtractor.extract(html, id); fail() } catch (e: PinException) { assertEquals(ErrorCode.VIDEO_PIN, e.code) }
    }

    private val vh = "da/f8/70/daf870f8b7b1d4cc6871a4a0216a6ec8"
    private val vh2 = "97/04/57/970457fb28c2503f8e7c50e6250b7496"
    private fun mc(h: String, size: String) = when (size) {
        "720p" -> "https://v1.pinimg.com/videos/mc/720p/$h.mp4"
        "hls" -> "https://v1.pinimg.com/videos/mc/hls/$h.m3u8"
        else -> "https://v1.pinimg.com/videos/mc/expMp4/${h}_$size.mp4"
    }

    /** An idea-pin video block as relay JSON lists it (videoDataV2 with one list per file). */
    private fun relayVideoBlock(h: String, with720p: Boolean = true) = """{"__typename":"StoryPinVideoBlock","blockType":3,"videoDataV2":{
        "videoList":{"vHLSV3MOBILE":{"url":"${mc(h, "hls")}","width":1080,"height":1920,"duration":4733,
          "thumbnail":"https://i.pinimg.com/videos/thumbnails/originals/$h.0000000.jpg"}},
        "videoListEXP3":{"vEXP3":{"url":"${mc(h, "t1")}","width":1080,"height":1920,"duration":4733}},
        "videoListEXP6":{"vEXP6":{"url":"${mc(h, "t4")}","width":1080,"height":1920,"duration":4733}}
        ${if (with720p) ""","videoListEXP7":{"vEXP7":{"url":"${mc(h, "720p")}","width":1080,"height":1920,"duration":4733}}""" else ""}}}"""

    @Test fun regularVideoPinGivesTheBestMp4() {
        val props = """{"initialReduxState":{"resources":{"PinResource":{"[[\"id\",\"123456\"]]":{"data":{"id":"123456","is_video":false,
            "images":{"orig":{"url":"https://i.pinimg.com/originals/$hash.jpg","width":720,"height":1280}},
            "videos":{"video_list":{
              "V_HLSV4":{"url":"https://v1.pinimg.com/videos/iht/hls/82/a8/32/82a832590949029b6f480b47af2dbf1f.m3u8","width":720,"height":1280,"duration":7179},
              "V_720P":{"url":"https://v1.pinimg.com/videos/iht/expMp4/82/a8/32/82a832590949029b6f480b47af2dbf1f_720w.mp4","width":720,"height":1280,"duration":7179}}}}}}}}}"""
        val html = """<script id="__PWS_INITIAL_PROPS__" type="application/json">$props</script>"""
        val item = PinExtractor.extract(html, id).images.single()
        val video = item.video!!
        assertEquals("https://v1.pinimg.com/videos/iht/expMp4/82/a8/32/82a832590949029b6f480b47af2dbf1f_720w.mp4", video.mp4Urls.first())
        assertEquals(7179L, video.durationMs)
        assertEquals(720, video.width)
        // The still for the preview is the pin's own image.
        assertEquals("https://i.pinimg.com/originals/$hash.jpg", item.originalUrl)
    }

    @Test fun ideaPinWithVideoPagesGivesOneVideoPerPage() {
        val html = relay(
            """{"data":{"entityId":"123456","videos":null,"storyPinData":{"pages":[
              {"blocks":[${relayVideoBlock(vh)}]},
              {"blocks":[${relayVideoBlock(vh2)},{"__typename":"StoryPinMusicBlock"}]}]}}}""",
        )
        val items = PinExtractor.extract(html, id).images
        assertEquals(2, items.size)
        // 720p file first (highest bitrate), then the _tN files from best to worst.
        assertEquals(listOf(mc(vh, "720p"), mc(vh, "t4"), mc(vh, "t1")), items[0].video!!.mp4Urls)
        assertEquals(mc(vh2, "720p"), items[1].video!!.mp4Urls.first())
        // The reported 1080×1920 is the upload's; the 720p file is 720×1280.
        assertEquals(720, items[0].video!!.width)
        assertEquals(1280, items[0].video!!.height)
        assertEquals("https://i.pinimg.com/videos/thumbnails/originals/$vh.0000000.jpg", items[0].video!!.posterUrl)
    }

    @Test fun videoListedOnlyAsHlsUsesTheMp4NextToIt() {
        val html = relay(
            """{"data":{"entityId":"123456","storyPinData":{"pages":[{"blocks":[{"__typename":"StoryPinVideoBlock","blockType":3,
              "videoDataV2":{"videoList":{"vHLSV3MOBILE":{"url":"${mc(vh, "hls")}"}}}}]}]}}}""",
        )
        assertEquals(listOf(mc(vh, "720p")), PinExtractor.extract(html, id).images.single().video!!.mp4Urls)
    }

    @Test fun mixedIdeaPinKeepsImagesAndVideosInOrder() {
        val h2 = "dd/ee/ff/0123456789abcdef0123456789abcdee"
        val html = relay(
            """{"data":{"entityId":"123456","storyPinData":{"pages":[
              {"blocks":[{"__typename":"StoryPinImageBlock","blockType":2,"images_orig":{"url":"https://i.pinimg.com/originals/$hash.jpg"}}]},
              {"blocks":[${relayVideoBlock(vh)}]},
              {"blocks":[{"__typename":"StoryPinImageBlock","blockType":2,"images_750x":{"url":"https://i.pinimg.com/736x/$h2.jpg"}}]}]}}}""",
        )
        val items = PinExtractor.extract(html, id).images
        assertEquals(listOf(false, true, false), items.map { it.video != null })
        assertEquals("https://i.pinimg.com/originals/$hash.jpg", items[0].originalUrl)
        assertEquals(listOf("https://i.pinimg.com/736x/$h2.jpg"), items[2].variantUrls)
    }

    @Test fun multiPhotoPinWithAGeneratedVideoKeepsThePhotos() {
        val h2 = "dd/ee/ff/0123456789abcdef0123456789abcdee"
        val html = relay(
            """{"data":{"entityId":"123456","isVideo":true,
              "videos":{"videoList":{"vHLSV3MOBILE":{"url":"${mc(vh, "hls")}"}}},
              "storyPinData":{"pages":[
              {"blocks":[{"__typename":"StoryPinImageBlock","blockType":2,"images_orig":{"url":"https://i.pinimg.com/originals/$hash.jpg"}}]},
              {"blocks":[{"__typename":"StoryPinImageBlock","blockType":2,"images_orig":{"url":"https://i.pinimg.com/originals/$h2.png"}}]}]}}}""",
        )
        val items = PinExtractor.extract(html, id).images
        assertEquals(2, items.size)
        assertTrue(items.all { it.video == null })
    }

    @Test fun carouselFromResource() {
        val h2 = "dd/ee/ff/0123456789abcdef0123456789abcdee"
        val props = """{"initialReduxState":{"resources":{"PinResource":{"[[\"id\",\"123456\"]]":{"data":{"id":"123456",
            "images":{"orig":{"url":"https://i.pinimg.com/originals/$hash.png"}},
            "carousel_data":{"carousel_slots":[
              {"images":{"orig":{"url":"https://i.pinimg.com/originals/$hash.png"}}},
              {"images":{"736x":{"url":"https://i.pinimg.com/736x/$h2.jpg"}}}]}}}}}}}"""
        val html = """<script id="__PWS_INITIAL_PROPS__" type="application/json">$props</script>"""
        val items = PinExtractor.extract(html, id).images
        assertEquals(2, items.size)
        assertEquals(listOf("https://i.pinimg.com/736x/$h2.jpg"), items[1].variantUrls)
    }

    @Test fun theFullerSourceWins() {
        // The relay variant only has the cover image; the REST resource also has the video.
        val relayPart = relay("""{"data":{"entityId":"123456","images_orig":{"url":"https://i.pinimg.com/originals/$hash.jpg"}}}""")
        val props = """{"initialReduxState":{"resources":{"PinResource":{"[[\"id\",\"123456\"]]":{"data":{"id":"123456",
            "images":{"orig":{"url":"https://i.pinimg.com/originals/$hash.jpg"}},
            "videos":{"video_list":{"V_720P":{"url":"https://v1.pinimg.com/videos/iht/expMp4/82/a8/32/82a832590949029b6f480b47af2dbf1f_720w.mp4"}}}}}}}}}"""
        val html = relayPart + """<script id="__PWS_INITIAL_PROPS__" type="application/json">$props</script>"""
        assertTrue(PinExtractor.extract(html, id).images.single().video != null)
    }

    @Test fun foreignVideoHostsAreIgnored() {
        val html = relay(
            """{"data":{"entityId":"123456","images_orig":{"url":"https://i.pinimg.com/originals/$hash.jpg"},
              "videos":{"videoList":{"v720P":{"url":"https://evil.example/videos/mc/720p/$vh.mp4"}}}}}""",
        )
        assertNull(PinExtractor.extract(html, id).images.single().video)
    }

    @Test fun notFound() {
        val html = relay("""{"data":null,"__typename":"PinNotFound"}""")
        try { PinExtractor.extract(html, id); fail() } catch (e: PinException) { assertEquals(ErrorCode.PIN_NOT_FOUND, e.code) }
    }

    @Test fun resourceExtractor() {
        val props = """{"initialReduxState":{"resources":{"PinResource":{"[[\"id\",\"123456\"]]":{"data":{"id":"123456","grid_title":"Grid",
            "images":{"orig":{"url":"https://i.pinimg.com/originals/$hash.jpg","width":2000,"height":1000}}}}}}}}"""
        val html = """<script id="__PWS_INITIAL_PROPS__" type="application/json">$props</script>"""
        val result = PinExtractor.extract(html, id)
        assertEquals("Grid", result.title)
        assertEquals(2000, result.images.single().width)
    }

    @Test fun metaFallbackFindsOriginalInPage() {
        val html = """<meta property="og:image" content="https://i.pinimg.com/736x/$hash.jpg">
            <script>var x = "https:\/\/i.pinimg.com\/originals\/$hash.webp";</script>"""
        val image = PinExtractor.extract(html, id).images.single()
        assertEquals("https://i.pinimg.com/originals/$hash.webp", image.originalUrl)
        assertNull(image.width)
    }

    @Test fun nothingFound() {
        try { PinExtractor.extract("<html></html>", id); fail() } catch (e: PinException) { assertEquals(ErrorCode.NO_IMAGE_FOUND, e.code) }
    }
}
