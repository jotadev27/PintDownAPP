package com.jotadev.pintdown.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jotadev.pintdown.ui.icons.AppIcons
import com.jotadev.pintdown.ui.theme.Pt
import com.jotadev.pintdown.ui.theme.PtShapes

/** Lucide glyph, tinted with the current content colour. */
@Composable
fun PtIcon(@DrawableRes icon: Int, modifier: Modifier = Modifier, size: Dp = 24.dp, tint: Color = LocalContentColor.current, contentDescription: String? = null) {
    Icon(painterResource(icon), contentDescription, modifier.size(size), tint = tint)
}

/** Mark + wordmark, same geometry as the web's Logo.tsx. */
@Composable
fun Logo(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PtIcon(AppIcons.Logo, size = 28.dp, tint = Pt.colors.ink)
        Text("PintDown", style = MaterialTheme.typography.titleLarge, color = Pt.colors.ink)
    }
}

/** The web's ".step" micro-interaction: buttons press to 98 %. */
@Composable
private fun pressScale(source: MutableInteractionSource): Float {
    val pressed by source.collectIsPressedAsState()
    return if (pressed) 0.98f else 1f
}

@Composable
fun PrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 52.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = height).scale(pressScale(source)),
        enabled = enabled,
        shape = PtShapes.control,
        interactionSource = source,
        contentPadding = PaddingValues(horizontal = 20.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Pt.colors.accent, contentColor = Pt.colors.onAccent,
            disabledContainerColor = Pt.colors.accent.copy(alpha = 0.6f), disabledContentColor = Pt.colors.onAccent,
        ),
        content = { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = content) },
    )
}

@Composable
fun SecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = height).scale(pressScale(source)),
        enabled = enabled,
        shape = PtShapes.control,
        interactionSource = source,
        border = BorderStroke(1.dp, Pt.colors.lineStrong),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Pt.colors.ink),
        contentPadding = PaddingValues(horizontal = 16.dp),
        content = { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = content) },
    )
}

@Composable
fun ButtonSpinner(color: Color = LocalContentColor.current) {
    CircularProgressIndicator(Modifier.size(18.dp), color = color, strokeWidth = 2.dp)
}

/** Inline error, like the web's role="alert" paragraph, with an optional action. */
@Composable
fun ErrorBanner(
    message: String,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int = AppIcons.Alert,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(PtShapes.control)
            .background(Pt.colors.dangerSurface)
            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp)
            .semantics { liveRegion = LiveRegionMode.Assertive },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PtIcon(icon, size = 22.dp, tint = Pt.colors.danger)
        Spacer(Modifier.width(10.dp))
        Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Pt.colors.danger)
        if (action != null) { Spacer(Modifier.width(4.dp)); action() }
    }
}

/** Neutral info strip (offline, waiting for Wi-Fi). */
@Composable
fun InfoBanner(message: String, @DrawableRes icon: Int, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(PtShapes.control).background(Pt.colors.surface).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PtIcon(icon, size = 22.dp, tint = Pt.colors.muted)
        Spacer(Modifier.width(10.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = Pt.colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Soft pulsing placeholder, the web's ".skeleton". */
@Composable
fun Skeleton(modifier: Modifier, shape: Shape = PtShapes.control) {
    val alpha by rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 1f, targetValue = 0.55f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "alpha",
    )
    Box(modifier.alpha(alpha).clip(shape).background(Pt.colors.surface))
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.labelMedium, color = Pt.colors.muted)
}

