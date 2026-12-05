package com.jotadev.pintdown.data.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.jotadev.pintdown.R
import com.jotadev.pintdown.core.model.ErrorCode
import com.jotadev.pintdown.core.model.PinException
import com.jotadev.pintdown.core.net.MediaDownloader
import com.jotadev.pintdown.data.history.HistoryEntry
import com.jotadev.pintdown.data.history.HistoryRepository
import com.jotadev.pintdown.data.settings.AppLocale
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

/**
 * Downloads one item of a pin and saves it: an image as PNG, a video as the MP4 itself. Runs under
 * WorkManager so it survives leaving the app, waits for a connection (or Wi-Fi when the user asked)
 * and retries transient failures with backoff.
 */
@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val downloader: MediaDownloader,
    private val pngSaver: PngSaver,
    private val mp4Saver: Mp4Saver,
    private val history: HistoryRepository,
    private val limiter: DownloadLimiter,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val request = DownloadRequest.from(inputData) ?: return fail(ErrorCode.INTERNAL)
        val temp = File(applicationContext.cacheDir, "downloads").apply { mkdirs() }.resolve("$id.part")
        return try {
            setProgress(workDataOf(KEY_PROGRESS to -1f))
            var lastReported = -1f
            val onProgress: (Long, Long?) -> Unit = { read, total ->
                val fraction = total?.let { (read.toFloat() / it).coerceIn(0f, 1f) } ?: -1f
                if (fraction < 0f || fraction - lastReported >= 0.02f || fraction == 1f) {
                    lastReported = fraction
                    setProgressAsync(workDataOf(KEY_PROGRESS to fraction))
                }
            }
            val downloaded = limiter.download {
                if (request.isVideo) downloader.downloadVideo(request.urls, temp, onProgress)
                else downloader.downloadImage(request.urls, temp, onProgress)
            }
            val isOriginal = request.isOriginal && !downloaded.usedFallback
            val saved = if (request.isVideo) {
                mp4Saver.save(temp, request.fileName)
            } else {
                val format = downloaded.format ?: throw PinException(ErrorCode.IMAGE_DECODE_FAILED, "no format")
                limiter.encode { pngSaver.save(temp, format, request.fileName) }
            }
            history.add(
                HistoryEntry(
                    // A share's item is filed under its own pin, so History's "Open pin" leads there.
                    pinId = request.sourcePinId ?: request.pinId, imageIndex = request.index, title = request.title, author = request.author,
                    uri = saved.uri.toString(), displayName = saved.displayName, width = saved.width, height = saved.height,
                    sizeBytes = saved.sizeBytes, isOriginal = isOriginal, savedAt = System.currentTimeMillis(),
                    isVideo = request.isVideo, durationMs = saved.durationMs,
                ),
            )
            Result.success(
                workDataOf(KEY_URI to saved.uri.toString(), KEY_NAME to saved.displayName, KEY_ORIGINAL to isOriginal),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: PinException) {
            if (e.code.isTransient && runAttemptCount < MAX_ATTEMPTS) Result.retry() else fail(e.code)
        } catch (e: OutOfMemoryError) {
            fail(ErrorCode.IMAGE_TOO_LARGE)
        } catch (e: Exception) {
            fail(ErrorCode.INTERNAL)
        } finally {
            temp.delete()
        }
    }

    private fun fail(code: ErrorCode) = Result.failure(workDataOf(KEY_ERROR to code.name))

    /** Only used on Android 10–11 for expedited work; newer versions run it as an expedited job. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        // Text in the app language, not the phone's. Re-creating the channel only renames it if the
        // language changed; its importance and the user's settings for it are kept.
        val text = AppLocale.localized(applicationContext)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, text.getString(R.string.notification_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(text.getString(R.string.notification_saving))
            .setOngoing(true)
            .setSilent(true)
            .setProgress(0, 0, true)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        const val KEY_PROGRESS = "progress"
        const val KEY_URI = "uri"
        const val KEY_NAME = "name"
        const val KEY_ORIGINAL = "original"
        const val KEY_ERROR = "error"
        const val MAX_ATTEMPTS = 5
        private const val CHANNEL = "downloads"
        private const val NOTIFICATION_ID = 7410
    }
}

/** Everything a worker needs, passed as WorkManager input data (all of it already validated). */
@Serializable
data class DownloadRequest(
    val pinId: String,
    val index: Int,
    val urls: List<String>,
    val isOriginal: Boolean,
    val fileName: String,
    val title: String?,
    val author: String?,
    val isVideo: Boolean = false,
    /** For an item of a multi-pin share: the pin it comes from ([pinId] is then the share). */
    val sourcePinId: String? = null,
) {
    fun toData(): Data = workDataOf(
        "pinId" to pinId, "index" to index, "urls" to urls.toTypedArray(), "isOriginal" to isOriginal,
        "fileName" to fileName, "title" to title?.take(300), "author" to author?.take(120), "isVideo" to isVideo,
        "sourcePinId" to sourcePinId,
    )

    companion object {
        fun from(data: Data): DownloadRequest? {
            val pinId = data.getString("pinId") ?: return null
            val urls = data.getStringArray("urls")?.toList()?.takeIf { it.isNotEmpty() } ?: return null
            return DownloadRequest(
                pinId, data.getInt("index", 0), urls, data.getBoolean("isOriginal", false),
                data.getString("fileName") ?: return null, data.getString("title"), data.getString("author"),
                data.getBoolean("isVideo", false),
                data.getString("sourcePinId")?.takeIf { s -> s.length in 1..25 && s.all(Char::isDigit) },
            )
        }
    }
}
