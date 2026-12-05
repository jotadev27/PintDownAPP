package com.jotadev.pintdown.data.download

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import com.jotadev.pintdown.core.image.ImageFormat
import com.jotadev.pintdown.core.image.PngMetadataStripper
import com.jotadev.pintdown.core.model.ErrorCode
import com.jotadev.pintdown.core.model.PinException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** A file written to the gallery. [durationMs] is set for videos. */
data class SavedMedia(val uri: Uri, val displayName: String, val width: Int, val height: Int, val sizeBytes: Long, val durationMs: Long? = null)

/**
 * Turns the downloaded original into a lossless PNG in Pictures/PintDown, at full size, never resized.
 * - PNG originals are copied byte-for-byte minus metadata chunks (pixels, bit depth, colour untouched).
 * - JPEG / WebP / GIF are decoded once (EXIF orientation applied, colour profile kept, first frame of
 *   an animation) and encoded as PNG. PNG is lossless, so this adds no loss on top of the original;
 *   camera and GPS metadata are not carried over.
 * Nothing is left behind on failure: the half-written MediaStore entry is deleted.
 */
@Singleton
class PngSaver @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val limiter: DownloadLimiter,
) {
    suspend fun save(source: File, format: ImageFormat, displayName: String): SavedMedia = withContext(Dispatchers.IO) {
        ensureFreeSpace(source.length() * if (format == ImageFormat.PNG) 1 else 4)
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$FOLDER")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = try {
            resolver.insert(collection, values)
        } catch (e: Exception) {
            throw PinException(ErrorCode.STORAGE_FAILED, "insert", e)
        } ?: throw PinException(ErrorCode.STORAGE_FAILED, "insert returned null")

        try {
            val (width, height, size) = (resolver.openOutputStream(uri, "w")
                ?: throw PinException(ErrorCode.STORAGE_FAILED, "no output stream")).use { raw ->
                val out = CountingStream(raw.buffered(256 * 1024))
                val (w, h) = if (format == ImageFormat.PNG) copyPng(source, out) else encodePng(source, out)
                out.flush()
                Triple(w, h, out.count)
            }
            resolver.update(uri, ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
                put(MediaStore.MediaColumns.WIDTH, width)
                put(MediaStore.MediaColumns.HEIGHT, height)
            }, null, null)
            val name = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: displayName
            SavedMedia(uri, name, width, height, size)
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw when (e) {
                is PinException -> e
                is OutOfMemoryError -> PinException(ErrorCode.IMAGE_TOO_LARGE, "out of memory", e)
                is IOException -> if (isDiskFull(e)) PinException(ErrorCode.STORAGE_FULL, e.message, e)
                else PinException(ErrorCode.STORAGE_FAILED, e.message, e)
                else -> PinException(ErrorCode.INTERNAL, e.message, e)
            }
        }
    }

    private fun copyPng(source: File, out: OutputStream): Pair<Int, Int> {
        val info = source.inputStream().use { PngMetadataStripper.strip(it, out, DownloadLimiter.MAX_PIXELS) }
        return info.width to info.height
    }

    private fun encodePng(source: File, out: OutputStream): Pair<Int, Int> {
        val maxPixels = limiter.maxDecodablePixels()
        val bitmap = try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(source)) { decoder, info, _ ->
                val pixels = info.size.width.toLong() * info.size.height
                if (pixels > maxPixels) throw PinException(ErrorCode.IMAGE_TOO_LARGE, "${info.size}")
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE // PNG encoding needs CPU-readable pixels
                decoder.setOnPartialImageListener { false }         // a truncated file is an error, not a grey half
            }
        } catch (e: PinException) {
            throw e
        } catch (e: IOException) {
            throw PinException(ErrorCode.IMAGE_DECODE_FAILED, e.message, e)
        }
        try {
            ensureFreeSpace(bitmap.byteCount.toLong())
            // PNG ignores the quality value: the output is lossless whatever it is.
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                throw PinException(ErrorCode.STORAGE_FAILED, "PNG encoder failed")
            }
            return bitmap.width to bitmap.height
        } finally {
            bitmap.recycle()
        }
    }

    private fun ensureFreeSpace(needed: Long) {
        val free = runCatching { StatFs(Environment.getExternalStorageDirectory().path).availableBytes }.getOrNull() ?: return
        if (free < needed + RESERVE_BYTES) throw PinException(ErrorCode.STORAGE_FULL, "free $free, need $needed")
    }

    private fun isDiskFull(e: IOException) = e.message?.contains("ENOSPC") == true || e.message?.contains("No space") == true

    private class CountingStream(out: OutputStream) : FilterOutputStream(out) {
        var count = 0L
        override fun write(b: Int) { out.write(b); count++ }
        override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); count += len }
    }

    companion object {
        const val FOLDER = "PintDown"
        private const val RESERVE_BYTES = 32L * 1024 * 1024
    }
}
