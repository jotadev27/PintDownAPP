package com.jotadev.pintdown.data.download

import android.app.ActivityManager
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Caps how much runs at once when many images are queued (a 50-image carousel, several pins):
 * a few downloads in parallel, and PNG encoding (memory heavy: width × height × 4 bytes) one or two
 * at a time depending on the device's RAM.
 */
@Singleton
class DownloadLimiter @Inject constructor(@ApplicationContext context: Context) {
    private val am = context.getSystemService(ActivityManager::class.java)
    private val lowRam = am.isLowRamDevice || am.memoryClass < 256

    private val network = Semaphore(if (lowRam) 2 else 3)
    private val encode = Semaphore(if (lowRam) 1 else 2)

    suspend fun <T> download(block: suspend () -> T): T = network.withPermit { block() }
    suspend fun <T> encode(block: suspend () -> T): T = encode.withPermit { block() }

    /** Pixels we can decode right now without risking an out-of-memory crash (bitmaps live in native memory). */
    fun maxDecodablePixels(): Long {
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val budget = (info.availMem - info.threshold).coerceAtLeast(64L * 1024 * 1024) / 2
        return minOf(MAX_PIXELS, budget / 4)
    }

    companion object {
        /** Same ceiling as the web app (sharp's default, 16383 × 16383). */
        const val MAX_PIXELS = 268_402_689L
    }
}
