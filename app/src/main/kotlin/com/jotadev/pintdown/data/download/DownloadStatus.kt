package com.jotadev.pintdown.data.download

import android.net.Uri
import com.jotadev.pintdown.core.model.ErrorCode

/** What one item's download is doing, as the UI shows it. */
sealed interface DownloadStatus {
    /** [needsWifi]: this job waits for an unmetered network (queued while "Wi-Fi only" was on). */
    data class Queued(val retrying: Boolean = false, val needsWifi: Boolean = false) : DownloadStatus
    /** [progress] is null until the file size is known. */
    data class Running(val progress: Float?) : DownloadStatus
    data class Saved(val uri: Uri, val displayName: String, val isOriginal: Boolean) : DownloadStatus
    data class Failed(val code: ErrorCode) : DownloadStatus
}

/** An item's latest download and when it was queued, so a screen can tell its own downloads from older ones. */
data class TrackedDownload(val status: DownloadStatus, val enqueuedAt: Long) {
    val active: Boolean get() = status is DownloadStatus.Queued || status is DownloadStatus.Running
}
