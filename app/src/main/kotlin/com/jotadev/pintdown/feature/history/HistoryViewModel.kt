package com.jotadev.pintdown.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jotadev.pintdown.data.history.DeleteResult
import com.jotadev.pintdown.data.history.HistoryEntry
import com.jotadev.pintdown.data.history.HistoryRepository
import com.jotadev.pintdown.data.settings.HistoryLayout
import com.jotadev.pintdown.data.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HistoryUiState(
    val entries: List<HistoryEntry> = emptyList(),
    val layout: HistoryLayout = HistoryLayout.GRID,
    val loaded: Boolean = false,
)

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val history: HistoryRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    val ui: StateFlow<HistoryUiState> = combine(history.entries, settings.settings) { entries, prefs ->
        HistoryUiState(entries, prefs.historyLayout, loaded = true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())

    /** Called when the screen shows: forget files deleted from the gallery meanwhile. */
    fun refresh() {
        viewModelScope.launch { history.pruneMissing() }
    }

    fun setLayout(layout: HistoryLayout) {
        viewModelScope.launch { settings.setHistoryLayout(layout) }
    }

    fun forget(entry: HistoryEntry) {
        viewModelScope.launch { history.forget(listOf(entry.id)) }
    }

    /**
     * Starts deleting [entry] with a single confirmation: [confirm] when the app owns the file (the
     * app asks, then calls [deleteFile]), or straight to the system request when Android asks anyway.
     */
    fun delete(entry: HistoryEntry, confirm: () -> Unit, onConsent: (DeleteResult.NeedsConsent) -> Unit) {
        viewModelScope.launch {
            if (history.owns(entry)) confirm() else deleteNow(entry, onConsent)
        }
    }

    /** Deletes the file; when the system must ask the user first, [onConsent] receives the request. */
    fun deleteFile(entry: HistoryEntry, onConsent: (DeleteResult.NeedsConsent) -> Unit) {
        viewModelScope.launch { deleteNow(entry, onConsent) }
    }

    /** The user allowed the system request. */
    fun consentGiven(entry: HistoryEntry) {
        viewModelScope.launch { history.finishDelete(entry) }
    }

    private suspend fun deleteNow(entry: HistoryEntry, onConsent: (DeleteResult.NeedsConsent) -> Unit) {
        val result = history.deleteFiles(listOf(entry))
        if (result is DeleteResult.NeedsConsent) onConsent(result)
    }
}
