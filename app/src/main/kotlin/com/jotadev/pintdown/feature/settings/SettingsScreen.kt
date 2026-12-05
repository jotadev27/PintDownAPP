package com.jotadev.pintdown.feature.settings

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jotadev.pintdown.BuildConfig
import com.jotadev.pintdown.R
import com.jotadev.pintdown.data.history.HistoryRepository
import com.jotadev.pintdown.data.settings.AppLanguage
import com.jotadev.pintdown.data.settings.AppLocale
import com.jotadev.pintdown.data.settings.Settings
import com.jotadev.pintdown.data.settings.SettingsRepository
import com.jotadev.pintdown.data.settings.ThemeMode
import com.jotadev.pintdown.feature.home.openUrl
import com.jotadev.pintdown.ui.components.PtIcon
import com.jotadev.pintdown.ui.components.SectionLabel
import com.jotadev.pintdown.ui.icons.AppIcons
import com.jotadev.pintdown.ui.theme.Pt
import com.jotadev.pintdown.ui.theme.PtShapes
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @param:ApplicationContext private val app: Context,
    private val settings: SettingsRepository,
    private val history: HistoryRepository,
) : ViewModel() {
    val state: StateFlow<Settings> = settings.settings

    // Observable: the screen stays on display while the language changes under it.
    private val _language = MutableStateFlow(AppLocale.current(app))
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    /** The UI switches in place (ProvideAppLanguage): no activity restart, no black frame. */
    fun setLanguage(language: AppLanguage) {
        AppLocale.set(app, language)
        _language.value = AppLocale.current(app)
    }

    fun setTheme(mode: ThemeMode) { viewModelScope.launch { settings.setTheme(mode) } }
    fun setWifiOnly(enabled: Boolean) { viewModelScope.launch { settings.setWifiOnly(enabled) } }
    fun clearHistory() { viewModelScope.launch { history.clear() } }
}

private const val AUTHOR_URL = "https://github.com/jotadev27"

@Composable
fun SettingsScreen(viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.state.collectAsStateWithLifecycle()
    val language by viewModel.language.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmClear by remember { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gutter = if (maxWidth >= 600.dp) 32.dp else 20.dp
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = gutter),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium, color = Pt.colors.ink)
                Spacer(Modifier.height(24.dp))

                SectionLabel(stringResource(R.string.settings_appearance))
                Spacer(Modifier.height(10.dp))
                ThemePicker(settings.theme, viewModel::setTheme)

                Spacer(Modifier.height(20.dp))
                SectionLabel(stringResource(R.string.settings_language))
                Spacer(Modifier.height(10.dp))
                SegmentedPicker(
                    options = listOf(
                        PickerOption(AppLanguage.ENGLISH, stringResource(R.string.language_english)),
                        PickerOption(AppLanguage.SPANISH, stringResource(R.string.language_spanish)),
                    ),
                    current = language,
                    onPick = viewModel::setLanguage,
                )

                Section(stringResource(R.string.settings_downloads))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(PtShapes.control)
                        .toggleable(settings.wifiOnly, role = Role.Switch, onValueChange = viewModel::setWifiOnly)
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RowIcon(AppIcons.Wifi)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_wifi_only), style = MaterialTheme.typography.titleSmall, color = Pt.colors.ink)
                        Text(stringResource(R.string.settings_wifi_only_text), style = MaterialTheme.typography.bodySmall, color = Pt.colors.muted)
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = settings.wifiOnly, onCheckedChange = null,
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = Pt.colors.accent, checkedThumbColor = Pt.colors.onAccent,
                            uncheckedTrackColor = Pt.colors.surface, uncheckedBorderColor = Pt.colors.lineStrong, uncheckedThumbColor = Pt.colors.muted,
                        ),
                    )
                }
                InfoRow(AppIcons.Folder, stringResource(R.string.settings_folder), stringResource(R.string.settings_folder_value))

                Section(stringResource(R.string.settings_history))
                Row(
                    Modifier.fillMaxWidth().clip(PtShapes.control).clickable { confirmClear = true }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RowIcon(AppIcons.Delete, tint = Pt.colors.danger)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(stringResource(R.string.settings_clear_history), style = MaterialTheme.typography.titleSmall, color = Pt.colors.danger)
                        Text(stringResource(R.string.settings_clear_history_text), style = MaterialTheme.typography.bodySmall, color = Pt.colors.muted)
                    }
                }

                Section(stringResource(R.string.settings_about))
                InfoRow(AppIcons.Shield, stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), stringResource(R.string.settings_privacy))
                InfoRow(AppIcons.Info, null, stringResource(R.string.settings_disclaimer))
                Spacer(Modifier.height(20.dp))
                Row(
                    Modifier.fillMaxWidth().clip(PtShapes.control).clickable { openUrl(context, AUTHOR_URL) }.heightIn(min = 48.dp).padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RowIcon(AppIcons.GitHub, tint = Pt.colors.ink)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.made_by) + " ", style = MaterialTheme.typography.bodyMedium, color = Pt.colors.muted)
                    Text("jotadev27", style = MaterialTheme.typography.titleSmall, color = Pt.colors.ink)
                }
                Spacer(Modifier.height(32.dp))
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.settings_clear_confirm_title)) },
            text = { Text(stringResource(R.string.settings_clear_history_text)) },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; viewModel.clearHistory() }) {
                    Text(stringResource(R.string.settings_clear_confirm), color = Pt.colors.danger)
                }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel), color = Pt.colors.ink) } },
            containerColor = Pt.colors.paper,
        )
    }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(24.dp))
    HorizontalDivider(color = Pt.colors.line)
    Spacer(Modifier.height(20.dp))
    SectionLabel(title)
    Spacer(Modifier.height(6.dp))
}

/** A settings row's icon: full 24dp, plain (no tile behind it), so it reads next to two lines of text. */
@Composable
private fun RowIcon(@DrawableRes icon: Int, tint: Color = Pt.colors.muted) {
    PtIcon(icon, size = 24.dp, tint = tint)
}

@Composable
private fun InfoRow(icon: Int, title: String?, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RowIcon(icon)
        Spacer(Modifier.width(14.dp))
        Column {
            title?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = Pt.colors.ink) }
            Text(text, style = MaterialTheme.typography.bodySmall, color = Pt.colors.muted)
        }
    }
}

@Composable
private fun ThemePicker(current: ThemeMode, onPick: (ThemeMode) -> Unit) {
    SegmentedPicker(
        options = listOf(
            PickerOption(ThemeMode.SYSTEM, stringResource(R.string.theme_system), AppIcons.SunMoon),
            PickerOption(ThemeMode.LIGHT, stringResource(R.string.theme_light), AppIcons.Sun),
            PickerOption(ThemeMode.DARK, stringResource(R.string.theme_dark), AppIcons.Moon),
        ),
        current = current,
        onPick = onPick,
    )
}

private class PickerOption<T>(val value: T, val label: String, @param:DrawableRes val icon: Int? = null)

/** One-of-N choice drawn like the web's segmented control. */
@Composable
private fun <T> SegmentedPicker(options: List<PickerOption<T>>, current: T, onPick: (T) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(PtShapes.control).border(1.dp, Pt.colors.line, PtShapes.control).padding(4.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { option ->
            val active = option.value == current
            val tint = if (active) Pt.colors.ink else Pt.colors.muted
            Row(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(PtShapes.inner)
                    .background(if (active) Pt.colors.surface else Pt.colors.paper)
                    .selectable(active, role = Role.RadioButton) { onPick(option.value) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                option.icon?.let {
                    PtIcon(it, size = 20.dp, tint = tint)
                    Spacer(Modifier.size(8.dp))
                }
                Text(option.label, style = MaterialTheme.typography.labelMedium, color = tint)
            }
        }
    }
}
