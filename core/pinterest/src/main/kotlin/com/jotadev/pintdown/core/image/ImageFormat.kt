package com.jotadev.pintdown.core.image

import java.io.File

/** The only formats ever decoded. Checked by file signature before any decoder sees a byte. */
enum class ImageFormat {
    JPEG, PNG, GIF, WEBP;

    companion object {
        private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

        fun sniff(head: ByteArray): ImageFormat? {
            fun at(offset: Int, vararg bytes: Int) =
                head.size >= offset + bytes.size && bytes.indices.all { head[offset + it] == bytes[it].toByte() }
            return when {
                at(0, 0xFF, 0xD8, 0xFF) -> JPEG
                head.size >= 8 && PNG_SIGNATURE.indices.all { head[it] == PNG_SIGNATURE[it] } -> PNG
                at(0, 0x47, 0x49, 0x46, 0x38) -> GIF // "GIF8"
                at(0, 0x52, 0x49, 0x46, 0x46) && at(8, 0x57, 0x45, 0x42, 0x50) -> WEBP // "RIFF....WEBP"
                else -> null
            }
        }

        fun sniff(file: File): ImageFormat? {
            val head = ByteArray(16)
            val n = file.inputStream().use { it.read(head) }
            return if (n <= 0) null else sniff(head.copyOf(n))
        }
    }
}

/** ISO base media files (MP4): an "ftyp" box first, its type at bytes 4–7. */
object Mp4Signature {
    fun matches(head: ByteArray): Boolean =
        head.size >= 12 && head[4] == 'f'.code.toByte() && head[5] == 't'.code.toByte() &&
            head[6] == 'y'.code.toByte() && head[7] == 'p'.code.toByte()

    fun matches(file: File): Boolean {
        val head = ByteArray(12)
        val n = file.inputStream().use { it.read(head) }
        return n == head.size && matches(head)
    }
}
