package com.malagel.viewy.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.malagel.viewy.R
import com.malagel.viewy.camera.PreviewZoom
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sign

private const val zoomTickMillis = 50L
private const val neutralZone = 0.08f

/** A small deflection allows fine adjustment; full deflection changes zoom faster at any ratio. */
internal fun zoomRatioAtRate(zoom: PreviewZoom, deflection: Float, seconds: Float): Float {
    val strength = ((abs(deflection).coerceAtMost(1f) - neutralZone) / (1f - neutralZone)).coerceAtLeast(0f)
    if (strength == 0f) return zoom.ratio
    val logRate = deflection.sign * strength * (0.4f + 1.2f * strength)
    return (zoom.ratio * exp(logRate * seconds)).coerceIn(zoom.minimum, zoom.maximum)
}

@Composable
internal fun ViewfinderZoomControl(zoom: PreviewZoom, enabled: Boolean, appearsEnabled: Boolean, onZoom: (Float) -> Unit) {
    var deflection by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val liveZoom by rememberUpdatedState(zoom)
    val requestZoom by rememberUpdatedState(onZoom)
    val travel = 30.dp
    val travelPx = with(LocalDensity.current) { travel.toPx() }
    val drag = rememberDraggableState { delta ->
        deflection = (deflection - delta / travelPx).coerceIn(-1f, 1f)
    }
    LaunchedEffect(enabled, dragging) {
        if (enabled && dragging) {
            // Camera requests stop on release; the visual return never drives zoom.
            while (dragging) {
                val current = liveZoom
                val next = zoomRatioAtRate(current, deflection, zoomTickMillis / 1_000f)
                if (next != current.ratio) requestZoom(next)
                delay(zoomTickMillis)
            }
        } else {
            dragging = false
            if (deflection != 0f) {
                animate(deflection, 0f, animationSpec = tween(180, easing = FastOutSlowInEasing)) { value, _ ->
                    if (!dragging) deflection = value
                }
            }
        }
    }

    val scheme = MaterialTheme.colorScheme
    val background = scheme.surfaceContainerHigh.copy(alpha = 0.95f)
    val thumbColor = if (appearsEnabled) scheme.primary else scheme.onSurface.copy(alpha = 0.38f)
    val trackColor = if (appearsEnabled) scheme.outline else scheme.onSurface.copy(alpha = 0.24f)
    val label = stringResource(R.string.camera_zoom)
    val ratioLabel = String.format(LocalLocale.current.platformLocale, "%.1f×", zoom.ratio)
    val logRange = ln(zoom.minimum)..ln(zoom.maximum)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f, fill = false).size(56.dp, 96.dp)
            .semantics {
                contentDescription = label
                stateDescription = ratioLabel
                progressBarRangeInfo = ProgressBarRangeInfo(ln(zoom.ratio), logRange)
                if (!enabled) disabled() else setProgress { target ->
                    val ratio = when {
                        target <= logRange.start -> zoom.minimum
                        target >= logRange.endInclusive -> zoom.maximum
                        else -> exp(target).coerceIn(zoom.minimum, zoom.maximum)
                    }
                    if (ratio == zoom.ratio) false else { onZoom(ratio); true }
                }
            }
            .onKeyEvent { event ->
                if (!enabled || event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val direction = when (event.key) {
                    Key.DirectionUp -> 1f
                    Key.DirectionDown -> -1f
                    else -> return@onKeyEvent false
                }
                val next = zoomRatioAtRate(zoom, direction, 0.08f)
                if (next != zoom.ratio) onZoom(next)
                true
            }
            .onFocusChanged { focused = it.isFocused }
            .focusable(enabled)
            .draggable(drag, Orientation.Vertical, enabled = enabled,
                onDragStarted = { dragging = true }, onDragStopped = { dragging = false }),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.width(34.dp).fillMaxHeight().background(background, CircleShape)) {
                val reach = travel.toPx().coerceAtMost((center.y - 14.dp.toPx()).coerceAtLeast(0f))
                drawLine(trackColor, center.copy(y = center.y - reach), center.copy(y = center.y + reach),
                    4.dp.toPx(), StrokeCap.Round)
                val knob = Offset(center.x, center.y - deflection * reach)
                drawCircle(thumbColor, radius = 12.dp.toPx(), center = knob)
                if (focused) drawCircle(scheme.onSurface, radius = 13.5.dp.toPx(), center = knob, style = Stroke(1.dp.toPx()))
            }
        }
        Surface(Modifier.padding(top = 4.dp), shape = RoundedCornerShape(12.dp), color = background) {
            Text(ratioLabel, Modifier.padding(horizontal = 6.dp, vertical = 4.dp).clearAndSetSemantics {},
                style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
