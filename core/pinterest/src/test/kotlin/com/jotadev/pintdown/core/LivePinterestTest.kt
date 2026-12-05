package com.jotadev.pintdown.core

import com.jotadev.pintdown.core.net.MediaDownloader
import com.jotadev.pintdown.core.net.PinterestClient
import com.jotadev.pintdown.core.net.SafeHttp
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Talks to the real pinterest.com. Run with: ./gradlew :core:pinterest:test -Plive
 * The multi-pin share test also needs a share link of your own: -PliveShare=https://pin.it/...
 */
class LivePinterestTest {
    private val http = SafeHttp(OkHttpClient())
    private val client = PinterestClient(http)

    private fun check(link: String): Unit = runBlocking {
        assumeTrue(System.getProperty("pintdown.live") == "true")
        val pin = client.resolve(link)
        println("PIN ${pin.id} share=${pin.isShare} title=${pin.title} author=${pin.author?.name} items=${pin.media.size}")
        pin.media.forEach { println("  #${it.index} from=${it.source?.id} ${it.type} ${it.width}x${it.height} original=${it.isOriginal}\n    url=${it.url}\n    preview=${it.previewUrl}\n    thumb=${it.thumbUrl}") }
        val item = pin.media.first()
        assertTrue(item.isOriginal)
        val file = File.createTempFile("pin", ".bin")
        val urls = listOf(item.url) + item.fallbackUrls
        val downloader = MediaDownloader(http)
        val result = if (item.isVideo) downloader.downloadVideo(urls, file) { _, _ -> } else downloader.downloadImage(urls, file) { _, _ -> }
        println("  downloaded ${result.bytes} bytes as ${result.format}, fallback=${result.usedFallback}")
        assertTrue(result.bytes > 10_000)
        file.delete()
    }

    @Test fun portraitPin() { check("https://www.pinterest.com/pin/798403840257153607/") }

    @Test fun landscapePin() { check("https://www.pinterest.com/pin/1090082284842564108/") }

    @Test fun videoPin() { check("https://www.pinterest.com/pin/1064045849470876217/") }

    @Test fun ideaPinWithVideoPages() { check("https://www.pinterest.com/pin/299559812728280266/") }

    /** A multi-pin share, as a link shared from the Pinterest app. Shares are personal, so none is kept here. */
    @Test fun multiPinShare() {
        val link = System.getProperty("pintdown.share").orEmpty()
        assumeTrue(link.isNotEmpty())
        check(link)
    }
}
