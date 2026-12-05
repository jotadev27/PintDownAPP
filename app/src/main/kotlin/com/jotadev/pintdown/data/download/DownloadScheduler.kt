package com.jotadev.pintdown.data.download

import androidx.core.net.toUri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.jotadev.pintdown.core.model.ErrorCode
import com.jotadev.pintdown.core.model.Pin
import com.jotadev.pintdown.core.model.PinMedia
import com.jotadev.pintdown.data.settings.SettingsRepository
import com.jotadev.pintdown.di.AppScope
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

@Singleton
class DownloadScheduler @Inject constructor(
    private val workManager: WorkManager,
    private val settings: SettingsRepository,
    @AppScope private val scope: CoroutineScope,
) {
    /**
     * Keeps queued downloads in line with the "Wi-Fi only" setting, at app start and on every change:
     * a download queued while it was on would otherwise keep waiting for Wi-Fi after it is turned off.
     */
    fun start() {
        scope.launch { settings.wifiOnlyChanges.collect { wifiOnly -> applyNetworkRule(wifiOnly) } }
    }

    /** One unique job per item: tapping twice never downloads twice; a finished or failed one is replaced. */
    fun enqueue(pin: Pin, items: List<PinMedia>) {
        val wifiOnly = settings.settings.value.wifiOnly
        for (item in items) {
            val request = DownloadRequest(
                pinId = pin.id.value,
                index = item.index,
                urls = listOf(item.url) + item.fallbackUrls,
                isOriginal = item.isOriginal,
                fileName = fileName(pin, item),
                title = item.source?.title ?: pin.title,
                author = (item.source?.author ?: pin.author)?.name,
                sourcePinId = item.source?.id?.value,
                isVideo = item.isVideo,
            )
            workManager.enqueueUniqueWork(uniqueName(pin.id.value, item.index), ExistingWorkPolicy.KEEP, build(request, wifiOnly))
        }
    }

    fun cancel(pinId: String) {
        workManager.cancelAllWorkByTag(pinTag(pinId))
    }

    /**
     * Live status of the latest download per item index for one pin. WorkManager keeps finished jobs
     * for about a day, so this includes downloads made before the pin was opened: callers decide
     * which of those to show.
     */
    fun observe(pinId: String): Flow<Map<Int, TrackedDownload>> =
        workManager.getWorkInfosByTagFlow(pinTag(pinId)).map { infos ->
            infos.groupBy { info -> info.tags.firstNotNullOfOrNull { it.removePrefix(INDEX_TAG).takeIf { t -> t != it }?.toIntOrNull() } }
                .filterKeys { it != null }
                .mapKeys { it.key!! }
                .mapValues { (_, list) -> list.maxBy(::enqueuedAt) }
                .mapNotNull { (index, info) -> toStatus(info)?.let { index to TrackedDownload(it, enqueuedAt(info)) } }
                .toMap()
        }

    private fun build(request: DownloadRequest, wifiOnly: Boolean, id: UUID? = null): OneTimeWorkRequest {
        // No "storage not low" constraint: on a nearly full phone it would keep the job queued with no
        // word why. The savers check the free space and fail with "out of space" instead.
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()
        return OneTimeWorkRequestBuilder<DownloadWorker>()
            .apply { if (id != null) setId(id) }
            .setInputData(request.toData())
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(ALL_TAG)
            .addTag(pinTag(request.pinId))
            .addTag("$INDEX_TAG${request.index}")
            .addTag("$TIME_TAG${System.currentTimeMillis()}")
            // WorkManager doesn't hand input data back, so the request rides along for applyNetworkRule.
            .addTag("$REQUEST_TAG${JSON.encodeToString(DownloadRequest.serializer(), request)}")
            .build()
    }

    /** Re-queues every waiting download whose network rule differs from [wifiOnly]. Running ones finish as they are. */
    private suspend fun applyNetworkRule(wifiOnly: Boolean) {
        val wanted = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val waiting = workManager.getWorkInfosByTagFlow(ALL_TAG).first()
            .filter { it.state == WorkInfo.State.ENQUEUED && it.constraints.requiredNetworkType != wanted }
        for (info in waiting) {
            val request = info.tags.firstNotNullOfOrNull { tag ->
                tag.removePrefix(REQUEST_TAG).takeIf { it != tag }?.let { runCatching { JSON.decodeFromString(DownloadRequest.serializer(), it) }.getOrNull() }
            } ?: continue
            // Same id: the item keeps its place and the UI keeps following it.
            val updated = runCatching { withContext(Dispatchers.IO) { workManager.updateWork(build(request, wifiOnly, info.id)).get() } }
            if (updated.isFailure) {
                workManager.enqueueUniqueWork(uniqueName(request.pinId, request.index), ExistingWorkPolicy.REPLACE, build(request, wifiOnly))
            }
        }
    }

    private fun enqueuedAt(info: WorkInfo): Long =
        info.tags.firstNotNullOfOrNull { it.removePrefix(TIME_TAG).takeIf { t -> t != it }?.toLongOrNull() } ?: 0L

    private fun toStatus(info: WorkInfo): DownloadStatus? = when (info.state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> DownloadStatus.Queued(
            retrying = info.runAttemptCount > 0,
            needsWifi = info.constraints.requiredNetworkType == NetworkType.UNMETERED,
        )
        WorkInfo.State.RUNNING -> DownloadStatus.Running(info.progress.getFloat(DownloadWorker.KEY_PROGRESS, -1f).takeIf { it >= 0f })
        WorkInfo.State.SUCCEEDED -> {
            val uri = info.outputData.getString(DownloadWorker.KEY_URI)
            val name = info.outputData.getString(DownloadWorker.KEY_NAME)
            if (uri != null && name != null) {
                DownloadStatus.Saved(uri.toUri(), name, info.outputData.getBoolean(DownloadWorker.KEY_ORIGINAL, true))
            } else null
        }
        WorkInfo.State.FAILED -> DownloadStatus.Failed(
            info.outputData.getString(DownloadWorker.KEY_ERROR)?.let { runCatching { ErrorCode.valueOf(it) }.getOrNull() } ?: ErrorCode.INTERNAL,
        )
        WorkInfo.State.CANCELLED -> null
    }

    companion object {
        private const val ALL_TAG = "pintdown-download"
        private const val INDEX_TAG = "img:"
        private const val TIME_TAG = "at:"
        private const val REQUEST_TAG = "req:"
        private val JSON = Json { ignoreUnknownKeys = true }

        fun pinTag(pinId: String) = "pin:$pinId"
        private fun uniqueName(pinId: String, index: Int) = "pin-$pinId-$index"

        /** pintdown-<id>.png / .mp4, or pintdown-<id>-<n>.… for pins with several items (n from 1). */
        fun fileName(pin: Pin, item: PinMedia): String {
            val ext = if (item.isVideo) "mp4" else "png"
            return if (pin.media.size > 1) "pintdown-${pin.id.value}-${item.index + 1}.$ext" else "pintdown-${pin.id.value}.$ext"
        }
    }
}
