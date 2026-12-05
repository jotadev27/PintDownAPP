package com.jotadev.pintdown.core.image

import com.jotadev.pintdown.core.model.ErrorCode
import com.jotadev.pintdown.core.model.PinException
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/**
 * When the original already is a PNG it is saved byte-for-byte (no decode, no re-encode, so pixels,
 * bit depth and colour are exactly the upload's) with only the metadata chunks dropped: text, EXIF and
 * timestamps. Colour chunks (iCCP, sRGB, gAMA, cHRM, cICP) are kept. APNG animation chunks are dropped,
 * leaving the static default image, like the web app keeps the first frame only.
 */
object PngMetadataStripper {
    data class Info(val width: Int, val height: Int)

    private val KEEP = setOf(
        "IHDR", "PLTE", "IDAT", "IEND",
        "tRNS", "cHRM", "gAMA", "iCCP", "sBIT", "sRGB", "cICP", "mDCV", "cLLI", "pHYs", "bKGD",
    )
    private const val MAX_CHUNK = 64 * 1024 * 1024

    fun strip(input: InputStream, output: OutputStream, maxPixels: Long): Info {
        val data = DataInputStream(input.buffered())
        val signature = ByteArray(8)
        try {
            data.readFully(signature)
            if (ImageFormat.sniff(signature) != ImageFormat.PNG) fail("not a PNG")
            output.write(signature)

            var info: Info? = null
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val length = data.readInt()
                if (length < 0 || length > MAX_CHUNK) fail("bad chunk length $length")
                val typeBytes = ByteArray(4).also { data.readFully(it) }
                val type = String(typeBytes, Charsets.US_ASCII)
                if (!type.all { it.isLetter() }) fail("bad chunk type")
                val critical = type[0].isUpperCase()
                if (critical && type !in KEEP) fail("unknown critical chunk $type")

                if (info == null) {
                    if (type != "IHDR" || length != 13) fail("IHDR must come first")
                    val ihdr = ByteArray(13).also { data.readFully(it) }
                    val crc = ByteArray(4).also { data.readFully(it) }
                    val w = readInt(ihdr, 0)
                    val h = readInt(ihdr, 4)
                    if (w <= 0 || h <= 0) fail("bad size")
                    if (w.toLong() * h > maxPixels) throw PinException(ErrorCode.IMAGE_TOO_LARGE, "${w}x$h")
                    info = Info(w, h)
                    writeInt(output, length); output.write(typeBytes); output.write(ihdr); output.write(crc)
                    continue
                }

                val keep = type in KEEP
                if (keep) { writeInt(output, length); output.write(typeBytes) }
                var remaining = length.toLong() + 4 // data + CRC, copied as-is
                while (remaining > 0) {
                    val n = data.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    if (n < 0) throw EOFException()
                    if (keep) output.write(buffer, 0, n)
                    remaining -= n
                }
                if (type == "IEND") return info
            }
        } catch (_: EOFException) {
            fail("truncated")
        }
    }

    private fun fail(detail: String): Nothing = throw PinException(ErrorCode.IMAGE_DECODE_FAILED, detail)

    private fun readInt(b: ByteArray, at: Int): Int =
        (b[at].toInt() and 0xFF shl 24) or (b[at + 1].toInt() and 0xFF shl 16) or
            (b[at + 2].toInt() and 0xFF shl 8) or (b[at + 3].toInt() and 0xFF)

    private fun writeInt(out: OutputStream, v: Int) {
        out.write(v ushr 24 and 0xFF); out.write(v ushr 16 and 0xFF); out.write(v ushr 8 and 0xFF); out.write(v and 0xFF)
    }
}
