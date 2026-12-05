package com.jotadev.pintdown.feature.home

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.jotadev.pintdown.R
import com.jotadev.pintdown.core.model.Pin
import com.jotadev.pintdown.core.model.PinMedia
import com.jotadev.pintdown.data.download.DownloadStatus
import com.jotadev.pintdown.ui.components.ButtonSpinner
import com.jotadev.pintdown.ui.components.PrimaryButton
import com.jotadev.pintdown.ui.components.PtIcon
import com.jotadev.pintdown.ui.components.Skeleton
import com.jotadev.pintdown.ui.components.formatDimensions
import com.jotadev.pintdown.ui.components.formatDuration
import com.jotadev.pintdown.ui.components.message
import com.jotadev.pintdown.ui.icons.AppIcons
import com.jotadev.pintdown.ui.theme.Pt
import com.jotadev.pintdown.ui.theme.PtShapes
import kotlinx.coroutines.launch

/** The pin: its media (swipeable when it has several items) and the details with the download action. Two columns when wide. */
@Composable
internal fun PinCard(
    state: HomeUiState,
    pin: Pin,
    wide: Boolean,
    imageMaxHeight: Dp,
    onSelect: (Int) -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
) {
    val selected = state.selected.coerceIn(0, pin.media.lastIndex)
    val item = pin.media[selected]
    // Natural size of each loaded preview, used for the frame's shape until the real size is known.
    val loadedRatio = remember(pin.id) { mutableStateMapOf<Int, Float>() }
    val pager = rememberPagerState(initialPage = selected) { pin.media.size }
    LaunchedEffect(pager, pin.id) {
        snapshotFlow { pager.currentPage }.collect { onSelect(it) }
    }

    var visible by remember(pin.id) { mutableStateOf(false) }
    LaunchedEffect(pin.id) { visible = true }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(420)) + slideInVertically(tween(420)) { it / 40 },
    ) {
        val media = @Composable { mod: Modifier ->
            Column(mod) {
                MediaPager(pin, pager, imageMaxHeight, loadedRatio)
                if (pin.media.size > 1) {
                    Spacer(Modifier.height(14.dp))
                    val scope = rememberCoroutineScope()
                    CarouselStrip(pin.media, selected) { index -> scope.launch { pager.animateScrollToPage(index) } }
                }
            }
        }
        val details = @Composable { mod: Modifier ->
            Details(state, pin, item, mod, onDownload, onCancel)
        }
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(48.dp)) {
                media(Modifier.weight(3f))
                details(Modifier.weight(2f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(28.dp)) {
                media(Modifier.fillMaxWidth())
                details(Modifier.fillMaxWidth())
            }
        }
    }
}

private fun ratioOf(item: PinMedia, loaded: Float?): Float? {
    val w = item.width
    val h = item.height
    return if (w != null && h != null && w > 0 && h > 0) w.toFloat() / h else loaded
}

/**
 * One frame for every item, swiped sideways. The frame takes the shape of the tallest item, so
 * swiping never makes the page jump; wider items sit centred in it. "1/3" marks the position.
 */
@Composable
private fun MediaPager(pin: Pin, pager: PagerState, maxHeight: Dp, loadedRatio: SnapshotStateMap<Int, Float>) {
    val frameRatio = pin.media.mapNotNull { ratioOf(it, loadedRatio[it.index]) }.minOrNull()?.coerceIn(0.3f, 3.5f) ?: 1f
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val height = min(maxWidth / frameRatio, maxHeight)
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .clip(PtShapes.media)
                .border(1.dp, Pt.colors.line, PtShapes.media)
                .background(Pt.colors.surface),
        ) {
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
                userScrollEnabled = pin.media.size > 1,
            ) { page ->
                val item = pin.media[page]
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val ratio = (ratioOf(item, loadedRatio[item.index]) ?: frameRatio).coerceIn(0.3f, 3.5f)
                    Still(pin, item, ratio) { loadedRatio[item.index] = it }
                }
            }
            if (pin.media.size > 1) {
                Text(
                    stringResource(R.string.carousel_counter, pager.currentPage + 1, pin.media.size),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                        .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                )
            }
        }
    }
}

/** An item's still: the image itself, or a video's cover with a play mark and its length. */
@Composable
private fun Still(pin: Pin, item: PinMedia, ratio: Float, onRatio: (Float) -> Unit) {
    val context = LocalContext.current
    var failed by remember(item.previewUrl) { mutableStateOf(false) }
    var loading by remember(item.previewUrl) { mutableStateOf(true) }
    val description = (item.source?.title ?: pin.title) ?: stringResource(if (item.isVideo) R.string.pin_video else R.string.pin_image)

    if (failed) {
        Column(
            Modifier.fillMaxWidth().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            PtIcon(if (item.isVideo) AppIcons.Video else AppIcons.ImageOff, size = 24.dp, tint = Pt.colors.muted)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.preview_failed), style = MaterialTheme.typography.bodyMedium, color = Pt.colors.muted)
        }
        return
    }
    Box(Modifier.aspectRatio(ratio)) {
        AsyncImage(
            model = ImageRequest.Builder(context).data(item.previewUrl).crossfade(true).build(),
            contentDescription = description,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
            onState = { s ->
                loading = s is AsyncImagePainter.State.Loading
                if (s is AsyncImagePainter.State.Error) failed = true
                if (s is AsyncImagePainter.State.Success) {
                    val size = s.painter.intrinsicSize
                    if (size.width > 0 && size.height > 0) onRatio(size.width / size.height)
                }
            },
        )
        if (loading) Skeleton(Modifier.fillMaxSize(), PtShapes.media)
        if (item.isVideo) {
            Box(
                Modifier.align(Alignment.Center).size(56.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                PtIcon(AppIcons.Play, size = 24.dp, tint = Color.White, contentDescription = stringResource(R.string.video_badge))
            }
            item.durationMs?.let { ms ->
                Text(
                    formatDuration(ms),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp)
                        .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun CarouselStrip(items: List<PinMedia>, selected: Int, onSelect: (Int) -> Unit) {
    val listState = rememberLazyListState()
    LaunchedEffect(selected) { listState.animateScrollToItem((selected - 1).coerceAtLeast(0)) }
    LazyRow(state = listState, horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 2.dp)) {
        itemsIndexed(items, key = { _, it -> it.index }) { _, item ->
            val active = item.index == selected
            val label = stringResource(if (item.isVideo) R.string.carousel_video else R.string.carousel_item, item.index + 1, items.size)
            Box(
                Modifier
                    .size(64.dp)
                    .clip(PtShapes.control)
                    .border(2.dp, if (active) Pt.colors.accent else Pt.colors.line, PtShapes.control)
                    .background(Pt.colors.surface)
                    .alpha(if (active) 1f else 0.7f)
                    .clickable { onSelect(item.index) }
                    .semantics { contentDescription = label; this.selected = active },
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(model = item.thumbUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                if (item.isVideo) {
                    Box(Modifier.size(24.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape), contentAlignment = Alignment.Center) {
                        PtIcon(AppIcons.Play, size = 12.dp, tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun Details(
    state: HomeUiState,
    pin: Pin,
    item: PinMedia,
    modifier: Modifier,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val savedEntry = state.saved[item.index]
    val title = item.source?.title ?: pin.title
    // A saved video reports the file's real size; Pinterest's figure can be the upload's.
    val width = if (item.isVideo) savedEntry?.width ?: item.width else item.width ?: savedEntry?.width
    val height = if (item.isVideo) savedEntry?.height ?: item.height else item.height ?: savedEntry?.height

    Column(modifier, verticalArrangement = Arrangement.spacedBy(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // In a multi-pin share each item has its own pin: show the one on screen.
            val author = item.source?.author ?: pin.author
            if (author != null) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(author.name, author.avatarUrl)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(author.name, style = MaterialTheme.typography.titleSmall, color = Pt.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        author.username?.let {
                            Text("@$it", style = MaterialTheme.typography.bodySmall, color = Pt.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            // A plain link the user opens: nothing is loaded from Pinterest by this button.
            IconButton(onClick = { openUrl(context, item.source?.pageUrl ?: pin.pageUrl) }) {
                PtIcon(AppIcons.External, tint = Pt.colors.muted, contentDescription = stringResource(R.string.open_on_pinterest))
            }
        }

        Text(
            title ?: stringResource(R.string.untitled_pin),
            style = MaterialTheme.typography.headlineSmall,
            color = if (title != null) Pt.colors.ink else Pt.colors.muted,
        )

        Column {
            HorizontalDivider(color = Pt.colors.line)
            Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DetailRow(
                    stringResource(R.string.detail_size),
                    if (width != null && height != null) stringResource(R.string.size_px, formatDimensions(width, height))
                    else stringResource(R.string.size_unknown),
                )
                if (item.isVideo) {
                    (savedEntry?.durationMs ?: item.durationMs)?.let { DetailRow(stringResource(R.string.detail_length), formatDuration(it)) }
                    DetailRow(stringResource(R.string.detail_source), stringResource(R.string.source_video))
                    DetailRow(stringResource(R.string.detail_saves_as), stringResource(R.string.saves_as_video))
                } else {
                    val original = savedEntry?.isOriginal ?: item.isOriginal
                    DetailRow(stringResource(R.string.detail_source), stringResource(if (original) R.string.source_original else R.string.source_largest))
                    DetailRow(stringResource(R.string.detail_saves_as), stringResource(R.string.saves_as_value))
                }
            }
            HorizontalDivider(color = Pt.colors.line)
        }

        DownloadSection(state, pin, item, onDownload, onCancel)
    }
}

private enum class Waiting { CONNECTION, WIFI }

/**
 * The pin's download as one action. The button always reads Download (Download all (N) for several
 * items) and its label only changes while saving. When everything is saved, Home moves to History
 * on its own (see HomeViewModel.finished), so nothing here talks about the saved files.
 */
@Composable
private fun DownloadSection(
    state: HomeUiState,
    pin: Pin,
    current: PinMedia,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
) {
    val total = pin.media.size
    val statuses = pin.media.map { state.downloads[it.index] }
    val running = statuses.filterIsInstance<DownloadStatus.Running>()
    val queued = statuses.filterIsInstance<DownloadStatus.Queued>()
    val failed = statuses.filterIsInstance<DownloadStatus.Failed>()
    val busy = running.isNotEmpty() || queued.isNotEmpty()
    val savedCount = statuses.count { it is DownloadStatus.Saved }
    val waiting = when {
        !state.network.online -> Waiting.CONNECTION
        queued.any { it.needsWifi } && !state.network.unmetered -> Waiting.WIFI
        else -> null
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PrimaryButton(onClick = onDownload, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            when {
                running.isNotEmpty() -> {
                    ButtonSpinner()
                    val label = when {
                        total > 1 -> stringResource(R.string.download_saving_n, (savedCount + 1).coerceAtMost(total), total)
                        running.first().progress != null -> stringResource(R.string.download_saving, (running.first().progress!! * 100).toInt())
                        current.isVideo -> stringResource(R.string.download_starting)
                        else -> stringResource(R.string.download_preparing)
                    }
                    Text(label, style = MaterialTheme.typography.labelLarge)
                }
                queued.isNotEmpty() -> {
                    ButtonSpinner()
                    Text(
                        stringResource(
                            when {
                                waiting == Waiting.CONNECTION -> R.string.download_waiting_connection
                                waiting == Waiting.WIFI -> R.string.download_waiting_wifi
                                queued.any { it.retrying } -> R.string.download_retrying
                                else -> R.string.download_queued
                            },
                        ),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                failed.isNotEmpty() -> {
                    PtIcon(AppIcons.Retry, size = 22.dp)
                    Text(stringResource(R.string.download_retry), style = MaterialTheme.typography.labelLarge)
                }
                else -> {
                    PtIcon(AppIcons.Download, size = 22.dp)
                    Text(
                        if (total > 1) stringResource(R.string.download_all, total) else stringResource(R.string.download),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        if (running.isNotEmpty()) {
            // Whole-pin progress: saved items count fully, running ones by their share.
            val parts = running.map { it.progress }
            if (parts.any { it != null } || total > 1) {
                val progress = ((savedCount + parts.sumOf { (it ?: 0f).toDouble() }.toFloat()) / total).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { progress }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                    color = Pt.colors.accent, trackColor = Pt.colors.surface, drawStopIndicator = {},
                )
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape), color = Pt.colors.accent, trackColor = Pt.colors.surface)
            }
        }

        if (busy) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (total > 1) stringResource(R.string.download_all_progress, savedCount, total) else "",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = Pt.colors.muted,
                )
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.download_cancel_all), color = Pt.colors.muted, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        when {
            failed.isNotEmpty() && !busy -> Row(verticalAlignment = Alignment.Top) {
                PtIcon(AppIcons.Alert, size = 20.dp, tint = Pt.colors.danger, modifier = Modifier.padding(top = 1.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(failed.first().code.message()), style = MaterialTheme.typography.bodyMedium, color = Pt.colors.danger)
            }
            state.wifiOnly && !state.network.unmetered && !busy ->
                Text(stringResource(R.string.wifi_only_note), style = MaterialTheme.typography.bodyMedium, color = Pt.colors.muted)
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row {
        // Wide enough for the longest label ("Se guarda como") plus a gap before the value.
        Text(label, Modifier.width(136.dp).padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium, color = Pt.colors.muted)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Pt.colors.ink)
    }
}

@Composable
private fun Avatar(name: String, url: String?) {
    var failed by remember(url) { mutableStateOf(false) }
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(Pt.colors.surface).border(1.dp, Pt.colors.line, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null && !failed) {
            AsyncImage(
                model = url, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(), onError = { failed = true },
            )
        } else {
            Text(name.trim().take(1).uppercase().ifEmpty { "?" }, style = MaterialTheme.typography.titleMedium, color = Pt.colors.muted)
        }
    }
}

/** Opens a saved file in the gallery or player the user picks. */
internal fun openMedia(context: Context, uri: Uri, video: Boolean) {
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, if (video) "video/mp4" else "image/png")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.history_cant_open, Toast.LENGTH_SHORT).show()
    }
}
