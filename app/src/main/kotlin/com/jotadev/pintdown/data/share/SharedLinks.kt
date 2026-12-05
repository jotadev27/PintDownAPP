package com.jotadev.pintdown.data.share

import com.jotadev.pintdown.core.url.PinUrlParser
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Text shared into the app (ACTION_SEND) on its way to the Home screen. */
@Singleton
class SharedLinks @Inject constructor() {
    private val _links = MutableSharedFlow<String>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val links: SharedFlow<String> = _links

    /** Untrusted input from another app: bounded, and only kept when it looks like a pin link. */
    fun offer(text: String?) {
        val value = text?.take(PinUrlParser.MAX_INPUT_LENGTH)?.trim().orEmpty()
        if (value.isNotEmpty()) _links.tryEmit(value)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun consumed() = _links.resetReplayCache()
}
