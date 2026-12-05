package com.jotadev.pintdown.feature.history

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.jotadev.pintdown.R
import com.jotadev.pintdown.data.history.DeleteResult
import com.jotadev.pintdown.data.history.HistoryEntry
import com.jotadev.pintdown.data.settings.HistoryLayout
import com.jotadev.pintdown.feature.home.openMedia
import com.jotadev.pintdown.ui.components.PtIcon
import com.jotadev.pintdown.ui.components.appLocale
import com.jotadev.pintdown.ui.components.formatBytes
import com.jotadev.pintdown.ui.components.formatDate
import com.jotadev.pintdown.ui.components.formatDimensions
import com.jotadev.pintdown.ui.components.formatDuration
import com.jotadev.pintdown.ui.icons.AppIcons
import com.jotadev.pintdown.ui.theme.Pt
import com.jotadev.pintdown.ui.theme.PtShapes

@Composable
fun HistoryScreen(viewModel: HistoryViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirm by remember { mutableStateOf<HistoryEntry?>(null) }
    var pendingConsent by remember { mutableStateOf<HistoryEntry?>(null) }

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    // System dialog for files the app no longer owns (e.g. after a reinstall).
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val entry = pendingConsent
        pendingConsent = null
        if (entry != null && result.resultCode == Activity.RESULT_OK) viewModel.consentGiven(entry)
    }
    val askSystem: (HistoryEntry, DeleteResult.NeedsConsent) -> Unit = { entry, request ->
        pendingConsent = entry
        consent.launch(IntentSenderRequest.Builder(request.request).build())
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gutter = if (maxWidth >= 600.dp) 32.dp else 16.dp
        val grid = ui.layout == HistoryLayout.GRID
        LazyVerticalGrid(
            columns = if (grid) GridCells.Adaptive(if (maxWidth >= 600.dp) 180.dp else 150.dp) else GridCells.Adaptive(360.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = gutter, end = gutter, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(if (grid) 12.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (grid) 16.dp else 4.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "header", contentType = "header") {
                Header(ui.entries.size, ui.layout, viewModel::setLayout)
            }
            if (ui.loaded && ui.entries.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "empty", contentType = "empty") { EmptyHistory() }
            }
            items(ui.entries, key = { it.id }, contentType = { if (grid) "cell" else "row" }) { entry ->
                val actions = EntryActions(
                    open = { openMedia(context, entry.uri.toUri(), entry.isVideo) },
                    share = { share(context, entry) },
                    openPin = { com.jotadev.pintdown.feature.home.openUrl(context, "https://www.pinterest.com/pin/${entry.pinId}/") },
                    delete = { viewModel.delete(entry, confirm = { confirm = entry }, onConsent = { askSystem(entry, it) }) },
                    remove = { viewModel.forget(entry) },
                )
                if (grid) GridCell(entry, actions) else ListRow(entry, actions)
            }
        }
    }

    // The only confirmation for a file the app owns ("Remove from history" never asks).
    confirm?.let { entry ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.history_delete_title)) },
            text = { Text(stringResource(R.string.history_delete_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    viewModel.deleteFile(entry) { askSystem(entry, it) }
                }) { Text(stringResource(R.string.history_delete_confirm), color = Pt.colors.danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel), color = Pt.colors.ink) }
            },
            containerColor = Pt.colors.paper,
        )
    }
}

private class EntryActions(
    val open: () -> Unit,
    val share: () -> Unit,
    val openPin: () -> Unit,
    val delete: () -> Unit,
    val remove: () -> Unit,
)

@Composable
private fun Header(count: Int, layout: HistoryLayout, onLayout: (HistoryLayout) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.history_title), style = MaterialTheme.typography.headlineMedium, color = Pt.colors.ink)
            if (count > 0) Text(pluralStringResource(R.plurals.history_count, count, count), style = MaterialTheme.typography.bodyMedium, color = Pt.colors.muted)
        }
        LayoutToggle(layout, onLayout)
    }
}

/**
 * Grid / list switch, drawn like the segmented pickers in Settings: the chosen side is a filled
 * tile that fills its whole segment, and a tap ripples inside that tile only (no lingering circle).
 */
@Composable
private fun LayoutToggle(layout: HistoryLayout, onLayout: (HistoryLayout) -> Unit) {
    Row(
        Modifier
            .clip(PtShapes.control)
            .border(1.dp, Pt.colors.line, PtShapes.control)
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(HistoryLayout.GRID to AppIcons.Grid, HistoryLayout.LIST to AppIcons.List).forEach { (mode, icon) ->
            val active = layout == mode
            val fill by animateColorAsState(if (active) Pt.colors.surface else Color.Transparent, tween(180), label = "segment")
            val tint by animateColorAsState(if (active) Pt.colors.ink else Pt.colors.muted, tween(180), label = "segmentIcon")
            Box(
                Modifier
                    .size(width = 44.dp, height = 36.dp)
                    .clip(PtShapes.inner)
                    .background(fill)
                    .selectable(selected = active, role = Role.RadioButton) { onLayout(mode) },
                contentAlignment = Alignment.Center,
            ) {
                PtIcon(
                    icon, size = 22.dp, tint = tint,
                    contentDescription = stringResource(if (mode == HistoryLayout.GRID) R.string.history_grid else R.string.history_list),
                )
            }
        }
    }
}

@Composable
private fun EmptyHistory() {
    Column(Modifier.fillMaxWidth().padding(vertical = 72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(PtShapes.media).background(Pt.colors.surface), contentAlignment = Alignment.Center) {
            PtIcon(AppIcons.Images, size = 28.dp, tint = Pt.colors.muted)
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.history_empty_title), style = MaterialTheme.typography.titleMedium, color = Pt.colors.ink)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.history_empty_text), Modifier.widthIn(max = 320.dp), style = MaterialTheme.typography.bodyMedium, color = Pt.colors.muted)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridCell(entry: HistoryEntry, actions: EntryActions) {
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.combinedClickable(onClick = actions.open, onLongClick = { menu = true })) {
        Box {
            Thumbnail(entry, Modifier.fillMaxWidth().aspectRatio(1f))
            // 44dp touch target around a 32dp chip, so the chip sits 8dp inside the rounded corner.
            // (IconButton would force 48dp and paint its background over the corner.)
            Box(Modifier.align(Alignment.TopEnd).padding(2.dp)) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button) { menu = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(32.dp).background(Pt.colors.paper.copy(alpha = 0.88f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { PtIcon(AppIcons.More, size = 20.dp, tint = Pt.colors.ink, contentDescription = stringResource(R.string.history_more)) }
                }
                EntryMenu(menu, { menu = false }, actions)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(entry.displayName, style = MaterialTheme.typography.labelMedium, color = Pt.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            "${formatDimensions(entry.width, entry.height)} · ${formatBytes(entry.sizeBytes, appLocale())}",
            style = MaterialTheme.typography.bodySmall, color = Pt.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(formatDate(entry.savedAt, appLocale()), style = MaterialTheme.typography.bodySmall, color = Pt.colors.muted, maxLines = 1)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ListRow(entry: HistoryEntry, actions: EntryActions) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(PtShapes.control)
            .combinedClickable(onClick = actions.open, onLongClick = { menu = true })
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(entry, Modifier.size(68.dp), compact = true)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.title ?: entry.displayName, style = MaterialTheme.typography.titleSmall, color = Pt.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (entry.title != null) {
                Text(entry.displayName, style = MaterialTheme.typography.bodySmall, color = Pt.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                "${formatDimensions(entry.width, entry.height)} · ${formatBytes(entry.sizeBytes, appLocale())} · ${formatDate(entry.savedAt, appLocale())}",
                style = MaterialTheme.typography.bodySmall, color = Pt.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box {
            IconButton(onClick = { menu = true }) {
                PtIcon(AppIcons.More, tint = Pt.colors.muted, contentDescription = stringResource(R.string.history_more))
            }
            EntryMenu(menu, { menu = false }, actions)
        }
    }
}

/** The saved file itself (a frame of it for a video, marked with a play badge and its length). */
@Composable
private fun Thumbnail(entry: HistoryEntry, modifier: Modifier, compact: Boolean = false) {
    Box(modifier.clip(PtShapes.control).background(Pt.colors.surface).border(1.dp, Pt.colors.line, PtShapes.control)) {
        AsyncImage(
            model = entry.uri.toUri(),
            contentDescription = entry.title ?: entry.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (entry.isVideo) {
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(if (compact) 4.dp else 8.dp)
                    .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(50))
                    .padding(horizontal = if (compact) 5.dp else 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PtIcon(AppIcons.Play, size = 10.dp, tint = Color.White, contentDescription = stringResource(R.string.video_badge))
                if (!compact) {
                    entry.durationMs?.let {
                        Spacer(Modifier.width(4.dp))
                        Text(formatDuration(it), style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryMenu(expanded: Boolean, onDismiss: () -> Unit, actions: EntryActions) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, containerColor = Pt.colors.paper) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.history_share)) },
            leadingIcon = { PtIcon(AppIcons.Share, size = 22.dp) },
            onClick = { onDismiss(); actions.share() },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.history_open_pin)) },
            leadingIcon = { PtIcon(AppIcons.External, size = 22.dp) },
            onClick = { onDismiss(); actions.openPin() },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.history_remove_only)) },
            leadingIcon = { PtIcon(AppIcons.RemoveFromList, size = 22.dp) },
            onClick = { onDismiss(); actions.remove() },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.history_delete), color = Pt.colors.danger) },
            leadingIcon = { PtIcon(AppIcons.Delete, size = 22.dp, tint = Pt.colors.danger) },
            onClick = { onDismiss(); actions.delete() },
        )
    }
}

private fun share(context: Context, entry: HistoryEntry) {
    val send = Intent(Intent.ACTION_SEND).setType(entry.mimeType)
        .putExtra(Intent.EXTRA_STREAM, entry.uri.toUri())
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
    }
}
