package com.jotadev.pintdown.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.jotadev.pintdown.di.AppScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class HistoryLayout { GRID, LIST }

data class Settings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val historyLayout: HistoryLayout = HistoryLayout.GRID,
    val wifiOnly: Boolean = false,
)

@Singleton
class SettingsRepository @Inject constructor(
    private val store: DataStore<Preferences>,
    @AppScope scope: CoroutineScope,
) {
    private object Keys {
        val THEME = stringPreferencesKey("theme")
        val LAYOUT = stringPreferencesKey("history_layout")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
    }

    val settings: StateFlow<Settings> = store.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { p ->
            Settings(
                theme = p[Keys.THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
                historyLayout = p[Keys.LAYOUT]?.let { runCatching { HistoryLayout.valueOf(it) }.getOrNull() } ?: HistoryLayout.GRID,
                wifiOnly = p[Keys.WIFI_ONLY] ?: false,
            )
        }
        .stateIn(scope, SharingStarted.Eagerly, Settings())

    /** The stored "Wi-Fi only" value, from the first real read on (no default placeholder). */
    val wifiOnlyChanges: Flow<Boolean> = store.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { it[Keys.WIFI_ONLY] ?: false }
        .distinctUntilChanged()

    suspend fun setTheme(mode: ThemeMode) = store.edit { it[Keys.THEME] = mode.name }
    suspend fun setHistoryLayout(layout: HistoryLayout) = store.edit { it[Keys.LAYOUT] = layout.name }
    suspend fun setWifiOnly(enabled: Boolean) = store.edit { it[Keys.WIFI_ONLY] = enabled }
}
