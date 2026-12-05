package com.jotadev.pintdown.data.pin

import com.jotadev.pintdown.core.model.Pin
import com.jotadev.pintdown.core.net.PinterestClient
import com.jotadev.pintdown.core.url.PinReference
import com.jotadev.pintdown.core.url.PinUrlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Resolves pins, with a small in-memory cache (20 pins, 15 min) like the web server's. */
@Singleton
class PinRepository @Inject constructor(private val client: PinterestClient) {
    private data class Cached(val pin: Pin, val at: Long)

    private val cache = object : LinkedHashMap<String, Cached>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached>?) = size > MAX_ENTRIES
    }

    /** Parsing a 1.5 MB page is CPU work: it runs off the main thread. */
    suspend fun resolve(input: String): Pin = withContext(Dispatchers.Default) {
        val ref = PinUrlParser.parse(input)
        if (ref is PinReference.Direct) cached(ref.id.value)?.let { return@withContext it }
        client.resolve(input).also { pin -> synchronized(cache) { cache[pin.id.value] = Cached(pin, now()) } }
    }

    private fun cached(id: String): Pin? = synchronized(cache) {
        cache[id]?.takeIf { now() - it.at < TTL_MS }?.pin
    }

    private fun now() = System.currentTimeMillis()

    private companion object {
        const val MAX_ENTRIES = 20
        const val TTL_MS = 15 * 60 * 1000L
    }
}
