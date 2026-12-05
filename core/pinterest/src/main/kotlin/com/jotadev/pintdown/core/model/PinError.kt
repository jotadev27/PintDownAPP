package com.jotadev.pintdown.core.model

/**
 * Every failure the app can show. Same codes as the web app (src/shared/errors.ts), plus the
 * storage cases that only exist on a phone. The UI maps a code to a message; details never reach it.
 */
enum class ErrorCode {
    INVALID_URL,
    SHORT_LINK_FAILED,
    /** A link that shares several pins at once (Pinterest's multi-select share): its list isn't public. */
    MULTI_PIN_SHARE,
    PIN_NOT_FOUND,
    /** A video Pinterest lists without any file to save. */
    VIDEO_PIN,
    NO_IMAGE_FOUND,
    UPSTREAM_RATE_LIMITED,
    UPSTREAM_BLOCKED,
    UPSTREAM_TIMEOUT,
    NETWORK_OFFLINE,
    IMAGE_TOO_LARGE,
    IMAGE_DECODE_FAILED,
    /** A video file that is gone, too large or not an MP4. */
    VIDEO_FAILED,
    STORAGE_FULL,
    STORAGE_FAILED,
    INTERNAL,
    ;

    /** Worth retrying by itself later (connection back, Pinterest less busy). */
    val isTransient: Boolean
        get() = this == UPSTREAM_RATE_LIMITED || this == UPSTREAM_TIMEOUT || this == NETWORK_OFFLINE
}

class PinException(
    val code: ErrorCode,
    detail: String? = null,
    cause: Throwable? = null,
    /** A Pinterest page the user can open instead (built from a validated numeric ID only). */
    val pageUrl: String? = null,
) : Exception(if (detail == null) code.name else "${code.name}: $detail", cause)
