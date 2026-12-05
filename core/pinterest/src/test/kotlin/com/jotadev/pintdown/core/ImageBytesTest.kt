package com.jotadev.pintdown.core

import com.jotadev.pintdown.core.image.ImageFormat
import com.jotadev.pintdown.core.image.PngMetadataStripper
import com.jotadev.pintdown.core.model.ErrorCode
import com.jotadev.pintdown.core.model.PinException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import javax.imageio.ImageIO

class ImageBytesTest {
    @Test fun sniffing() {
        assertEquals(ImageFormat.JPEG, ImageFormat.sniff(byteArrayOf(-1, -40, -1, 0)))
        assertEquals(ImageFormat.GIF, ImageFormat.sniff("GIF89a".toByteArray()))
        assertEquals(ImageFormat.WEBP, ImageFormat.sniff("RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray()))
        assertNull(ImageFormat.sniff("<svg xmlns=".toByteArray()))
        assertNull(ImageFormat.sniff(ByteArray(0)))
    }

    private fun chunk(type: String, data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val len = data.size
        out.write(byteArrayOf((len ushr 24).toByte(), (len ushr 16).toByte(), (len ushr 8).toByte(), len.toByte()))
        val typeAndData = type.toByteArray() + data
        out.write(typeAndData)
        val crc = CRC32().apply { update(typeAndData) }.value
        out.write(byteArrayOf((crc ushr 24).toByte(), (crc ushr 16).toByte(), (crc ushr 8).toByte(), crc.toByte()))
        return out.toByteArray()
    }

    @Test fun stripsTextAndExifButKeepsPixels() {
        val image = BufferedImage(3, 2, BufferedImage.TYPE_INT_ARGB).apply { setRGB(1, 1, 0x7f123456) }
        val png = ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
        // Insert a tEXt and eXIf chunk right after IHDR (8 signature + 25 IHDR bytes).
        val tagged = png.copyOfRange(0, 33) + chunk("tEXt", "Author\u0000someone".toByteArray()) +
            chunk("eXIf", ByteArray(10)) + png.copyOfRange(33, png.size)

        val out = ByteArrayOutputStream()
        val info = PngMetadataStripper.strip(ByteArrayInputStream(tagged), out, 1_000_000)
        assertEquals(3, info.width)
        assertArrayEquals(png, out.toByteArray())
        assertFalse(String(out.toByteArray(), Charsets.ISO_8859_1).contains("someone"))
        val decoded = ImageIO.read(ByteArrayInputStream(out.toByteArray()))
        assertEquals(0x7f123456, decoded.getRGB(1, 1))
    }

    @Test fun rejectsTruncatedAndHuge() {
        val png = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(40, 40, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
        try { PngMetadataStripper.strip(ByteArrayInputStream(png.copyOf(png.size - 20)), ByteArrayOutputStream(), 1_000_000); fail() }
        catch (e: PinException) { assertEquals(ErrorCode.IMAGE_DECODE_FAILED, e.code) }
        try { PngMetadataStripper.strip(ByteArrayInputStream(png), ByteArrayOutputStream(), 100); fail() }
        catch (e: PinException) { assertEquals(ErrorCode.IMAGE_TOO_LARGE, e.code) }
    }
}
