package com.jotadev.pintdown.data.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import com.jotadev.pintdown.core.model.ErrorCode
import com.jotadev.pintdown.core.model.PinException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Copies a downloaded MP4 byte-for-byte into Movies/PintDown: the file Pinterest serves, untouched.
 * Like [PngSaver], nothing is left behind on failure.
 */
@Singleton
class Mp4Saver @Inject constructor(@param:ApplicationContext private val context: Context) {
    suspend fun save(source: File, displayName: String): SavedMedia = withContext(Dispatchers.IO) {
        val info = readInfo(source)
        val free = runCatching { StatFs(Environment.getExternalStorageDirectory().path).availableBytes }.getOrNull()
        if (free != null && free < source.length() + RESERVE_BYTES) {
            throw PinException(ErrorCode.STORAGE_FULL, "free $free, need ${source.length()}")
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/${PngSaver.FOLDER}")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = try {
            resolver.insert(collection, values)
        } catch (e: Exception) {
            throw PinException(ErrorCode.STORAGE_FAILED, "insert", e)
        } ?: throw PinException(ErrorCode.STORAGE_FAILED, "insert returned null")

        try {
            val size = (resolver.openOutputStream(uri, "w") ?: throw PinException(ErrorCode.STORAGE_FAILED, "no output stream"))
                .use { out -> source.inputStream().use { it.copyTo(out, 256 * 1024) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            val name = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: displayName
            SavedMedia(uri, name, info.width, info.height, size, info.durationMs)
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw when (e) {
                is PinException -> e
                is IOException -> if (e.message?.contains("ENOSPC") == true || e.message?.contains("No space") == true) {
                    PinException(ErrorCode.STORAGE_FULL, e.message, e)
                } else {
                    PinException(ErrorCode.STORAGE_FAILED, e.message, e)
                }
                else -> PinException(ErrorCode.INTERNAL, e.message, e)
            }
        }
    }

    private class Info(val width: Int, val height: Int, val durationMs: Long?)

    /** Size as shown (rotation applied) and length. A file the platform can't read as a video is rejected. */
    private fun readInfo(file: File): Info {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            fun int(key: Int) = retriever.extractMetadata(key)?.toIntOrNull()
            if (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != "yes") {
                throw PinException(ErrorCode.VIDEO_FAILED, "no video track")
            }
            val w = int(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) ?: 0
            val h = int(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT) ?: 0
            val rotated = (int(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) ?: 0) % 180 != 0
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            return if (rotated) Info(h, w, duration) else Info(w, h, duration)
        } catch (e: PinException) {
            throw e
        } catch (e: Exception) {
            throw PinException(ErrorCode.VIDEO_FAILED, "unreadable video: ${e.message}", e)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private companion object {
        const val RESERVE_BYTES = 32L * 1024 * 1024
    }
}
