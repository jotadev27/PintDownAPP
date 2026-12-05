package com.jotadev.pintdown.ui.intro

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.jotadev.pintdown.ui.theme.Pt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The opening played when the app starts, before Home: the launcher icon's green tile pops in, the
 * pin draws itself, the download arrow drops into it and the name rises under it. About 1.2 s, then
 * [onFinished]. Home is already composed underneath, so it is ready the moment this fades away.
 */
@Composable
fun LaunchIntro(onFinished: () -> Unit, modifier: Modifier = Modifier) {
    val tileScale = remember { Animatable(0.6f) }
    val tileAlpha = remember { Animatable(0f) }
    val outline = remember { Animatable(0f) }
    val arrow = remember { Animatable(0f) }
    val name = remember { Animatable(0f) }
    val finished by rememberUpdatedState(onFinished)

    LaunchedEffect(Unit) {
        launch { tileAlpha.animateTo(1f, tween(220)) }
        launch { tileScale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 380f)) }
        launch { delay(140); outline.animateTo(1f, tween(560, easing = FastOutSlowInEasing)) }
        launch { delay(560); arrow.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 520f)) }
        launch { delay(420); name.animateTo(1f, tween(420, easing = LinearOutSlowInEasing)) }
        delay(1_200)
        finished()
    }

    val pin = remember { PathParser().parsePathString(PIN).toPath() }
    val pinMeasure = remember(pin) { PathMeasure().apply { setPath(pin, false) } }
    val arrowPath = remember { PathParser().parsePathString(ARROW).toPath() }
    val traced = remember { Path() }
    val stroke = remember { Stroke(width = 2.25f, cap = StrokeCap.Round, join = StrokeJoin.Round) }

    Box(
        modifier
            .fillMaxSize()
            .background(Pt.colors.paper)
            // Nothing underneath reacts to touches while the intro plays.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
            Canvas(
                Modifier
                    .size(TILE)
                    .graphicsLayer {
                        scaleX = tileScale.value
                        scaleY = tileScale.value
                        alpha = tileAlpha.value
                    },
            ) {
                drawRoundRect(TILE_GREEN, cornerRadius = CornerRadius(size.width * 0.28f))
                // Same placement as the launcher icon: the 32-unit mark at 1.75x, 26/25 units in.
                val unit = size.width / 108f
                withTransform({
                    translate(26f * unit, 25f * unit)
                    scale(1.75f * unit, 1.75f * unit, pivot = Offset.Zero)
                }) {
                    traced.reset()
                    pinMeasure.getSegment(0f, pinMeasure.length * outline.value, traced, true)
                    drawPath(traced, MARK, style = stroke)
                    val drop = arrow.value
                    translate(top = -7f * (1f - drop)) {
                        drawPath(arrowPath, MARK, alpha = drop.coerceIn(0f, 1f), style = stroke)
                    }
                }
            }
            Text(
                "PintDown",
                style = MaterialTheme.typography.headlineMedium,
                color = Pt.colors.ink,
                modifier = Modifier.graphicsLayer {
                    alpha = name.value
                    translationY = (1f - name.value) * 12.dp.toPx()
                },
            )
        }
    }
}

private val TILE = 108.dp
/** The launcher icon's colours, in both themes, so the intro continues the icon that was tapped. */
private val TILE_GREEN = Color(0xFF2E6A4F)
private val MARK = Color(0xFFFAFAF7)
/** The PintDown mark (res/drawable/ic_logo.xml): the pin, then the download arrow. */
private const val PIN = "M8.56 18.06A9 9 0 1 1 23.44 18.06L16 29Z"
private const val ARROW = "M16 8.5v8.5M12.5 13.5 16 17l3.5-3.5"
