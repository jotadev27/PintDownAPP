package com.jotadev.pintdown.ui.components

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import com.jotadev.pintdown.R
import com.jotadev.pintdown.core.model.ErrorCode
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** User-facing message per error code (never the technical detail). */
@StringRes
fun ErrorCode.message(): Int = when (this) {
    ErrorCode.INVALID_URL -> R.string.error_invalid_url
    ErrorCode.SHORT_LINK_FAILED -> R.string.error_short_link
    ErrorCode.MULTI_PIN_SHARE -> R.string.error_multi_pin_share
    ErrorCode.PIN_NOT_FOUND -> R.string.error_pin_not_found
    ErrorCode.VIDEO_PIN -> R.string.error_video_pin
    ErrorCode.NO_IMAGE_FOUND -> R.string.error_no_image
    ErrorCode.UPSTREAM_RATE_LIMITED -> R.string.error_rate_limited
    ErrorCode.UPSTREAM_BLOCKED -> R.string.error_blocked
    ErrorCode.UPSTREAM_TIMEOUT -> R.string.error_timeout
    ErrorCode.NETWORK_OFFLINE -> R.string.error_offline
    ErrorCode.IMAGE_TOO_LARGE -> R.string.error_too_large
    ErrorCode.IMAGE_DECODE_FAILED -> R.string.error_decode
    ErrorCode.VIDEO_FAILED -> R.string.error_video_failed
    ErrorCode.STORAGE_FULL -> R.string.error_storage_full
    ErrorCode.STORAGE_FAILED -> R.string.error_storage
    ErrorCode.INTERNAL -> R.string.error_internal
}

/** Locale of the app language (the activity configuration carries it), for dates and numbers. */
@Composable
@ReadOnlyComposable
fun appLocale(): Locale = LocalConfiguration.current.locales[0]

fun formatBytes(bytes: Long, locale: Locale): String = when {
    bytes >= 1024L * 1024 -> String.format(locale, "%.1f MB", bytes / (1024.0 * 1024))
    bytes >= 1024 -> String.format(locale, "%d KB", bytes / 1024)
    else -> "$bytes B"
}

fun formatDimensions(width: Int, height: Int) = "$width × $height"

fun formatDate(millis: Long, locale: Locale): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(millis))

/** 0:07, 4:33, 1:02:09. */
fun formatDuration(millis: Long): String {
    val total = (millis + 500) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(Locale.ROOT, h, m, s) else "%d:%02d".format(Locale.ROOT, m, s)
}
