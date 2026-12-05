package com.jotadev.pintdown.core.net

import com.jotadev.pintdown.core.image.ImageFormat
import com.jotadev.pintdown.core.image.Mp4Signature
import com.jotadev.pintdown.core.model.ErrorCode
import com.jotadev.pintdown.core.model.PinException
import com.jotadev.pintdown.core.url.Hosts
import java.io.File

/**
 * Downloads a pin's file into [File]s: images from i.pinimg.com, MP4 videos from v1.pinimg.com.
 * The first URL is the best file; when it is gone (403/404/410) the next ones are tried in order.
 * Pinterest's Content-Type is never trusted: the file signature decides what the bytes are.
 */
class MediaDownloader(private val http: SafeHttp) {
    data class Result(val file: File, val bytes: Long, val format: ImageFormat?, val usedFallback: Boolean)

    suspend fun downloadImage(urls: List<String>, target: File, onProgress: (Long, Long?) -> Unit): Result =
        download(
            urls, target, onProgress,
            SafeHttp.Options(Hosts::isImage, Limits.IMAGE_TIMEOUT_MS, Limits.IMAGE_HEADERS, maxRedirects = 2),
            Limits.MAX_IMAGE_BYTES, ErrorCode.IMAGE_TOO_LARGE,
        ) { file ->
            ImageFormat.sniff(file) ?: throw PinException(ErrorCode.IMAGE_DECODE_FAILED, "not a JPEG, PNG, WebP or GIF file")
        }

    suspend fun downloadVideo(urls: List<String>, target: File, onProgress: (Long, Long?) -> Unit): Result =
        download(
            urls, target, onProgress,
            SafeHttp.Options(Hosts::isVideo, Limits.VIDEO_TIMEOUT_MS, Limits.VIDEO_HEADERS, maxRedirects = 2),
            Limits.MAX_VIDEO_BYTES, ErrorCode.VIDEO_FAILED,
        ) { file ->
            if (!Mp4Signature.matches(file)) throw PinException(ErrorCode.VIDEO_FAILED, "not an MP4 file")
            null
        }

    private suspend fun download(
        urls: List<String>,
        target: File,
        onProgress: (Long, Long?) -> Unit,
        options: SafeHttp.Options,
        maxBytes: Long,
        tooLarge: ErrorCode,
        check: (File) -> ImageFormat?,
    ): Result {
        require(urls.isNotEmpty())
        for ((i, url) in urls.withIndex()) {
            val response = http.follow(url, options)
            response.use {
                when (it.code) {
                    200 -> {
                        val bytes = target.outputStream().buffered().use { out ->
                            SafeHttp.copyCapped(it, out, maxBytes, tooLarge, onProgress)
                        }
                        return Result(target, bytes, check(target), usedFallback = i > 0)
                    }
                    403, 404, 410 -> Unit // gone: try the next file
                    429 -> throw PinException(ErrorCode.UPSTREAM_RATE_LIMITED, "media")
                    else -> throw PinException(ErrorCode.UPSTREAM_BLOCKED, "media HTTP ${it.code}")
                }
            }
        }
        throw PinException(ErrorCode.NO_IMAGE_FOUND, "every URL is gone")
    }
}
