package com.jotadev.pintdown.feature.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jotadev.pintdown.core.model.ErrorCode
import com.jotadev.pintdown.core.model.Pin
import com.jotadev.pintdown.core.model.PinException
import com.jotadev.pintdown.core.url.PinReference
import com.jotadev.pintdown.core.url.PinUrlParser
import com.jotadev.pintdown.data.download.DownloadScheduler
import com.jotadev.pintdown.data.download.DownloadStatus
import com.jotadev.pintdown.data.download.TrackedDownload
import com.jotadev.pintdown.data.history.HistoryEntry
import com.jotadev.pintdown.data.history.HistoryRepository
import com.jotadev.pintdown.data.network.NetworkMonitor
import com.jotadev.pintdown.data.network.NetworkState
import com.jotadev.pintdown.data.pin.PinRepository
import com.jotadev.pintdown.data.settings.SettingsRepository
import com.jotadev.pintdown.data.share.SharedLinks
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

sealed interface PinPhase {
    data object Idle : PinPhase
    data object Resolving : PinPhase
    /** [shownAt]: when this pin was opened. Downloads finished before it belong to an earlier visit. */
    data class Ready(val pin: Pin, val shownAt: Long = System.currentTimeMillis()) : PinPhase
    /** [pageUrl] lets the user open the page on Pinterest instead (a video with no file yet, a multi-pin share). */
    data class Error(val code: ErrorCode, val pageUrl: String? = null) : PinPhase
}

data class HomeUiState(
    val phase: PinPhase = PinPhase.Idle,
    val selected: Int = 0,
    /**
     * Download status per item index, for this visit only: what is queued or running, and what
     * finished since the pin was opened. A file counts as saved only while History still lists it.
     */
    val downloads: Map<Int, DownloadStatus> = emptyMap(),
    /** This pin's files in History, per index: only for details such as a saved video's real size. */
    val saved: Map<Int, HistoryEntry> = emptyMap(),
    val network: NetworkState = NetworkState(online = true, unmetered = true),
    val wifiOnly: Boolean = false,
) {
    val pin: Pin? get() = (phase as? PinPhase.Ready)?.pin
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val pins: PinRepository,
    private val scheduler: DownloadScheduler,
    private val network: NetworkMonitor,
    history: HistoryRepository,
    settings: SettingsRepository,
    sharedLinks: SharedLinks,
    private val handle: SavedStateHandle,
) : ViewModel() {
    val input: StateFlow<String> = handle.getStateFlow(KEY_INPUT, "")

    private val phase = MutableStateFlow<PinPhase>(PinPhase.Idle)
    private val selected = MutableStateFlow(0)
    private var resolveJob: Job? = null

    /** Each opening of a pin is its own visit, even when the same link is pasted again. */
    private val visit = phase.map { it as? PinPhase.Ready }.distinctUntilChanged()

    /** Items whose download was queued or running at some point during the current visit. */
    private val followed = ConcurrentHashMap.newKeySet<Int>()

    private val historyOfPin = visit.flatMapLatest { ready ->
        if (ready == null) flowOf(emptyList()) else history.forPin(ready.pin.id.value)
    }

    // All of History, not just this pin's rows: a multi-pin share files each item under its own pin.
    private val downloads = visit.flatMapLatest { ready ->
        if (ready == null) flowOf(emptyMap())
        else combine(scheduler.observe(ready.pin.id.value), history.entries) { jobs, files -> visible(ready, jobs, files) }
    }
    private val saved = historyOfPin.map { list -> list.groupBy { it.imageIndex }.mapValues { it.value.first() } }

    /**
     * What this visit shows: downloads still on their way, and those that finished during it. A
     * download from an earlier visit is not shown (pasting the link again starts fresh), and a
     * "saved" whose file is no longer in History (deleted, removed) doesn't count.
     */
    private fun visible(ready: PinPhase.Ready, jobs: Map<Int, TrackedDownload>, files: List<HistoryEntry>): Map<Int, DownloadStatus> =
        jobs.mapNotNull { (index, job) ->
            if (job.active) followed += index
            val ours = job.active || job.enqueuedAt >= ready.shownAt || index in followed
            val status = job.status
            when {
                !ours -> null
                status is DownloadStatus.Saved && files.none { it.uri == status.uri.toString() } -> null
                else -> index to status
            }
        }.toMap()

    val ui: StateFlow<HomeUiState> = combine(
        combine(phase, selected, ::Pair),
        downloads,
        saved,
        network.state,
        settings.settings,
    ) { (phase, selected), downloads, saved, net, prefs ->
        HomeUiState(phase, selected, downloads, saved, net, prefs.wifiOnly)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    private val _finished = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * Fires when a download started during this visit has saved every item of the pin, so Home can
     * show History. Not replayed: Home only reacts while it is on screen.
     */
    val finished: SharedFlow<Unit> = _finished.asSharedFlow()

    init {
        viewModelScope.launch {
            var wasBusy = false
            downloads.collect { statuses ->
                val pin = (phase.value as? PinPhase.Ready)?.pin
                val busy = statuses.values.any { it is DownloadStatus.Queued || it is DownloadStatus.Running }
                val allSaved = pin != null && pin.media.all { statuses[it.index] is DownloadStatus.Saved }
                if (wasBusy && !busy && allSaved) _finished.tryEmit(Unit)
                wasBusy = busy && pin != null
            }
        }
        // After the system killed the app, bring the last pin back.
        handle.get<String>(KEY_PIN)?.let { resolve(it) }
        // A link shared from another app fills the field and is fetched right away.
        viewModelScope.launch {
            sharedLinks.links.collect { text ->
                sharedLinks.consumed()
                onInput(text)
                submit()
            }
        }
    }

    fun onInput(text: String) {
        handle[KEY_INPUT] = text.take(PinUrlParser.MAX_INPUT_LENGTH)
        if (phase.value is PinPhase.Error) phase.value = PinPhase.Idle
    }

    fun clear() {
        handle[KEY_INPUT] = ""
        if (phase.value is PinPhase.Error) phase.value = PinPhase.Idle
    }

    fun submit() {
        val text = input.value.trim()
        if (text.isEmpty()) {
            phase.value = PinPhase.Error(ErrorCode.INVALID_URL)
            return
        }
        resolve(text)
    }

    private fun resolve(text: String) {
        resolveJob?.cancel()
        if (!network.state.value.online) {
            phase.value = PinPhase.Error(ErrorCode.NETWORK_OFFLINE)
            return
        }
        phase.value = PinPhase.Resolving
        resolveJob = viewModelScope.launch {
            phase.value = try {
                val pin = pins.resolve(text)
                // The page URL, not the bare ID: parsing it again leads back to a pin or to a share.
                handle[KEY_PIN] = pin.pageUrl
                selected.value = 0
                followed.clear()
                PinPhase.Ready(pin)
            } catch (e: CancellationException) {
                throw e
            } catch (e: PinException) {
                PinPhase.Error(e.code, e.pageUrl ?: pageUrlOf(text).takeIf { e.code == ErrorCode.VIDEO_PIN })
            } catch (e: Exception) {
                PinPhase.Error(ErrorCode.INTERNAL)
            }
        }
    }

    private fun pageUrlOf(text: String): String? =
        (runCatching { PinUrlParser.parse(text) }.getOrNull() as? PinReference.Direct)
            ?.let { "https://www.pinterest.com/pin/${it.id.value}/" }

    fun select(index: Int) {
        val pin = ui.value.pin ?: return
        if (index in pin.media.indices) selected.value = index
    }

    /**
     * Saves the whole pin: every item not saved during this visit and not already on its way. When
     * all of it was saved already, the button still says Download, so it saves another copy.
     */
    fun download() {
        val state = ui.value
        val pin = state.pin ?: return
        val idle = pin.media.filter { state.downloads[it.index].let { s -> s !is DownloadStatus.Running && s !is DownloadStatus.Queued } }
        val missing = idle.filter { state.downloads[it.index] !is DownloadStatus.Saved }
        scheduler.enqueue(pin, missing.ifEmpty { idle })
    }

    fun cancelAll() {
        ui.value.pin?.let { scheduler.cancel(it.id.value) }
    }

    private companion object {
        const val KEY_INPUT = "input"
        const val KEY_PIN = "pin"
    }
}
