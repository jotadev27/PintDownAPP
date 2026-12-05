package com.jotadev.pintdown.feature.home

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jotadev.pintdown.R
import com.jotadev.pintdown.core.model.ErrorCode
import com.jotadev.pintdown.core.url.PinUrlParser
import com.jotadev.pintdown.ui.components.ButtonSpinner
import com.jotadev.pintdown.ui.components.ErrorBanner
import com.jotadev.pintdown.ui.components.InfoBanner
import com.jotadev.pintdown.ui.components.Logo
import com.jotadev.pintdown.ui.components.PrimaryButton
import com.jotadev.pintdown.ui.components.PtIcon
import com.jotadev.pintdown.ui.components.Skeleton
import com.jotadev.pintdown.ui.components.message
import com.jotadev.pintdown.ui.icons.AppIcons
import com.jotadev.pintdown.ui.theme.Pt
import com.jotadev.pintdown.ui.theme.PtShapes

/** Wide enough for the web's two-column card (tablets, phones in landscape, foldables). */
internal val WIDE = 720.dp

@Composable
fun HomeScreen(onOpenHistory: () -> Unit = {}, viewModel: HomeViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val input by viewModel.input.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Once the whole pin is saved, show it in History (newest first, so it is on top).
    val showHistory by rememberUpdatedState(onOpenHistory)
    LaunchedEffect(viewModel) { viewModel.finished.collect { showHistory() } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= WIDE
        val roomy = maxWidth >= 600.dp
        val shortScreen = maxHeight < 520.dp // phone in landscape
        val gutter = if (maxWidth >= 600.dp) 32.dp else 20.dp
        val imageMaxHeight = (maxHeight * if (wide) 0.78f else 0.62f).coerceAtLeast(240.dp)

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = gutter),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 1120.dp).fillMaxWidth()) {
                Row(Modifier.height(64.dp), verticalAlignment = Alignment.CenterVertically) { Logo() }

                Spacer(Modifier.height(if (shortScreen) 4.dp else 16.dp))
                Text(
                    stringResource(R.string.home_title),
                    Modifier.widthIn(max = 640.dp),
                    style = when {
                        shortScreen -> MaterialTheme.typography.headlineMedium
                        roomy -> MaterialTheme.typography.displayMedium
                        else -> MaterialTheme.typography.displaySmall
                    },
                    color = Pt.colors.ink,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.home_subtitle),
                    Modifier.widthIn(max = 560.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Pt.colors.muted,
                )
                Spacer(Modifier.height(if (shortScreen) 16.dp else 28.dp))

                PasteBar(
                    value = input,
                    busy = ui.phase is PinPhase.Resolving,
                    error = (ui.phase as? PinPhase.Error),
                    inline = roomy,
                    onValueChange = viewModel::onInput,
                    onClear = viewModel::clear,
                    onSubmit = viewModel::submit,
                    onOpenPinterest = { openUrl(context, it) },
                    modifier = Modifier.widthIn(max = 760.dp),
                )
                if (!ui.network.online) {
                    Spacer(Modifier.height(12.dp))
                    InfoBanner(stringResource(R.string.offline_banner), AppIcons.WifiOff, Modifier.widthIn(max = 760.dp))
                }

                Spacer(Modifier.height(if (shortScreen) 24.dp else 40.dp))
                when (val phase = ui.phase) {
                    PinPhase.Resolving -> PinSkeleton(wide)
                    is PinPhase.Ready -> key(phase.pin.id) {
                        PinCard(
                            state = ui,
                            pin = phase.pin,
                            wide = wide,
                            imageMaxHeight = imageMaxHeight,
                            onSelect = viewModel::select,
                            onDownload = viewModel::download,
                            onCancel = viewModel::cancelAll,
                        )
                    }
                    else -> Unit
                }
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}

@Composable
private fun PasteBar(
    value: String,
    busy: Boolean,
    error: PinPhase.Error?,
    inline: Boolean,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
    onSubmit: () -> Unit,
    onOpenPinterest: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    var clipboardEmpty by remember { mutableStateOf(false) }
    val label = stringResource(R.string.paste_label)

    val submit: () -> Unit = {
        focus.clearFocus()
        clipboardEmpty = false
        onSubmit()
    }
    val paste: () -> Unit = {
        val text = readClipboard(context)
        if (text.isNullOrBlank()) {
            clipboardEmpty = true
            focusRequester.requestFocus()
        } else {
            clipboardEmpty = false
            onValueChange(text.trim())
        }
    }

    Column(modifier.fillMaxWidth()) {
        val field = @Composable { fieldModifier: Modifier ->
            val borderColor = when {
                error != null -> Pt.colors.danger
                focused -> Pt.colors.accent
                else -> Pt.colors.lineStrong
            }
            Row(
                fieldModifier
                    .height(56.dp)
                    .border(if (focused) 1.5.dp else 1.dp, borderColor, PtShapes.control)
                    .background(Pt.colors.paper, PtShapes.control)
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PtIcon(AppIcons.Link, size = 22.dp, tint = Pt.colors.muted)
                Box(Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(stringResource(R.string.paste_placeholder), style = MaterialTheme.typography.bodyLarge, color = Pt.colors.muted, maxLines = 1)
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = { onValueChange(it.take(PinUrlParser.MAX_INPUT_LENGTH)) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Pt.colors.ink),
                        cursorBrush = SolidColor(Pt.colors.accent),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                        keyboardActions = KeyboardActions(onGo = { submit() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .onFocusChanged { focused = it.isFocused }
                            .semantics { contentDescription = label },
                    )
                }
                if (value.isNotEmpty()) {
                    IconButton(onClick = { clipboardEmpty = false; onClear() }) {
                        PtIcon(AppIcons.Close, size = 22.dp, tint = Pt.colors.muted, contentDescription = stringResource(R.string.paste_clear))
                    }
                }
                TextButton(onClick = paste, shape = PtShapes.inner) {
                    PtIcon(AppIcons.Paste, size = 20.dp, tint = Pt.colors.muted)
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.paste_button), style = MaterialTheme.typography.labelMedium, color = Pt.colors.muted)
                }
            }
        }
        val button = @Composable { buttonModifier: Modifier ->
            PrimaryButton(onClick = submit, enabled = !busy, height = 56.dp, modifier = buttonModifier) {
                if (busy) {
                    ButtonSpinner()
                    Text(stringResource(R.string.getting_image), style = MaterialTheme.typography.labelLarge)
                } else {
                    Text(stringResource(R.string.get_image), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        if (inline) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                field(Modifier.weight(1f))
                button(Modifier)
            }
        } else {
            field(Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            button(Modifier.fillMaxWidth())
        }

        Spacer(Modifier.height(12.dp))
        when {
            error != null -> ErrorBanner(
                stringResource(error.code.message()),
                icon = when (error.code) {
                    ErrorCode.VIDEO_PIN -> AppIcons.Video
                    ErrorCode.MULTI_PIN_SHARE -> AppIcons.Images
                    else -> AppIcons.Alert
                },
                action = error.pageUrl?.let { url ->
                    { TextButton(onClick = { onOpenPinterest(url) }) { Text(stringResource(R.string.open_on_pinterest), color = Pt.colors.danger, style = MaterialTheme.typography.labelMedium) } }
                },
            )
            clipboardEmpty -> Text(stringResource(R.string.paste_empty_clipboard), style = MaterialTheme.typography.bodyMedium, color = Pt.colors.muted)
            else -> Text(stringResource(R.string.paste_hint), style = MaterialTheme.typography.bodyMedium, color = Pt.colors.muted)
        }
    }
}

private fun readClipboard(context: Context): String? = try {
    val cm = context.getSystemService(ClipboardManager::class.java)
    cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
        ?.take(PinUrlParser.MAX_INPUT_LENGTH)
} catch (_: SecurityException) {
    null
}

@Composable
private fun PinSkeleton(wide: Boolean) {
    val details = @Composable { mod: Modifier ->
        Column(mod, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Skeleton(Modifier.size(44.dp), androidx.compose.foundation.shape.CircleShape)
                Spacer(Modifier.size(12.dp))
                Skeleton(Modifier.height(16.dp).fillMaxWidth(0.4f))
            }
            Skeleton(Modifier.height(28.dp).fillMaxWidth(0.8f))
            Skeleton(Modifier.height(96.dp).fillMaxWidth())
            Skeleton(Modifier.height(52.dp).fillMaxWidth())
        }
    }
    if (wide) {
        Row(horizontalArrangement = Arrangement.spacedBy(48.dp)) {
            Skeleton(Modifier.weight(3f).height(420.dp), PtShapes.media)
            details(Modifier.weight(2f))
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(28.dp)) {
            Skeleton(Modifier.fillMaxWidth().height(320.dp), PtShapes.media)
            details(Modifier.fillMaxWidth())
        }
    }
}

internal fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, url.toUri()).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

