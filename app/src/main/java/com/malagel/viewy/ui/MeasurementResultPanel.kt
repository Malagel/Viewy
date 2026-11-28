package com.malagel.viewy.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Retains outgoing content for the fade without retaining acquisition or active controls. */
@Composable
internal fun MeasurementResultOverlay(
    current: ResultContent?,
    entryMemory: ResultEntryMemory,
    interactive: Boolean,
    settleReveal: Boolean,
    onSurfaceCovered: (ResultIdentity) -> Unit,
) {
    val currentIdentity = current?.identity
    var retained by remember { mutableStateOf(current) }
    SideEffect { if (current != null) retained = current }
    AnimatedVisibility(
        visible = current != null,
        enter = fadeIn(tween(ResultReveal.entranceMillis)),
        exit = fadeOut(tween(225)),
    ) {
        val latestOnSurfaceCovered by rememberUpdatedState(onSurfaceCovered)
        LaunchedEffect(currentIdentity, transition.currentState, transition.targetState, transition.isRunning) {
            if (currentIdentity != null && transition.currentState == EnterExitState.Visible &&
                transition.targetState == EnterExitState.Visible && !transition.isRunning) {
                latestOnSurfaceCovered(currentIdentity)
            }
        }
        (current ?: retained)?.let { content ->
            key(content.identity) {
                MeasurementResultPanel(content, entryMemory, current != null, interactive && current != null, settleReveal)
            }
        }
    }
}

@Composable
private fun MeasurementResultPanel(
    content: ResultContent,
    entryMemory: ResultEntryMemory,
    active: Boolean,
    interactive: Boolean,
    settleReveal: Boolean,
) {
    val supportingCount = content.supportingRows.size + if (content.footer != null) 1 else 0
    val totalMillis = ResultReveal.totalMillis(supportingCount)
    val animateEntry = remember { entryMemory.enter(content.identity.completion) }
    val elapsed = remember { Animatable(if (animateEntry) 0f else totalMillis.toFloat()) }
    // Unit/locale/publication changes never replace this effect. Exit cancels it immediately.
    LaunchedEffect(active, settleReveal) {
        if (settleReveal) elapsed.snapTo(totalMillis.toFloat())
        else if (active && elapsed.value < totalMillis) {
            elapsed.animateTo(totalMillis.toFloat(), tween(totalMillis, easing = LinearEasing))
        }
    }
    val primary = content.primary
    val fraction = LinearOutSlowInEasing.transform(ResultReveal.countFraction(elapsed.value))
    val alphaPrimary = if (ResultReveal.primaryVisible(elapsed.value)) 1f else 0f

    Surface(Modifier.fillMaxSize().focusProperties { canFocus = active }
        .then(if (!active) Modifier.clearAndSetSemantics {}.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        } else Modifier),
        color = MaterialTheme.colorScheme.surfaceContainer) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val minimumHeight = maxHeight
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = minimumHeight)
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Spacer(Modifier.height(0.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(primary.title, Modifier.resultReveal(alphaPrimary), style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    // Only the final value enters semantics; count-up frames never create announcements.
                    Box(Modifier.fillMaxWidth().graphicsLayer { alpha = alphaPrimary }.clearAndSetSemantics {
                        if (alphaPrimary > 0f) {
                            contentDescription = primary.description
                            liveRegion = LiveRegionMode.Polite
                        }
                    }) {
                        ResultValue(primary.frameText(fraction), primary.layoutText, primary.unitLabel)
                    }
                    content.supportingRows.forEachIndexed { index, row ->
                        ResultSupportingItem(row, ResultReveal.supportingAlpha(elapsed.value, index), active, interactive)
                    }
                }
                // Keep the main group centered when the method has no footer.
                val footer = content.footer
                if (footer == null) Spacer(Modifier.height(0.dp))
                else Text(footer, Modifier.padding(top = 20.dp)
                    .resultReveal(ResultReveal.supportingAlpha(elapsed.value, content.supportingRows.size)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun ResultSupportingItem(row: ResultSupportingRow, alpha: Float, active: Boolean, interactive: Boolean) {
    when (row) {
        is ResultSupportingRow.Action -> TextButton(
            onClick = row.onClick,
            enabled = interactive && alpha > 0f,
            colors = ButtonDefaults.textButtonColors(disabledContentColor = MaterialTheme.colorScheme.primary),
            modifier = Modifier.resultReveal(alpha).clearAndSetSemantics {
                if (active && alpha > 0f) {
                    contentDescription = row.text
                    role = Role.Button
                    if (interactive) onClick { row.onClick(); true } else disabled()
                }
            },
        ) { Text(row.text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge) }
        is ResultSupportingRow.Text -> Text(row.text, Modifier.resultReveal(alpha),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center)
    }
}

/** Measure the destination once: fixed number/unit positions and tabular digits throughout counting. */
@Composable
internal fun ResultValue(number: String, layoutNumber: String, unit: String) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val base = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val available = constraints.maxWidth
        val style = remember(base, layoutNumber, unit, available, density) {
            val size = readableTextSize(96, 28, 2) {
                val candidate = base.copy(fontSize = it.sp, lineHeight = (it * 1.15f).sp)
                val approximation = candidate.copy(fontSize = candidate.fontSize * 0.6f, lineHeight = candidate.lineHeight * 0.6f)
                val unitStyle = candidate.copy(fontSize = candidate.fontSize * 0.5f, lineHeight = candidate.lineHeight * 0.5f)
                val width = measurer.measure(layoutNumber, candidate, softWrap = false).size.width +
                    measurer.measure("≈", approximation, softWrap = false).size.width +
                    measurer.measure(unit, unitStyle, softWrap = false).size.width
                // Measure the actual three text styles, their two gaps and a small glyph-edge allowance.
                width + with(density) { 18.dp.roundToPx() } <= available
            }
            base.copy(fontSize = size.sp, lineHeight = (size * 1.15f).sp)
        }
        val numberWidth = remember(layoutNumber, style, density, measurer) {
            with(density) { measurer.measure(layoutNumber, style, softWrap = false).size.width.toDp() }
        }
        // Exceptional magnitudes remain fully readable by scrolling, without shrinking below 28 sp.
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("≈", style = style.copy(fontSize = style.fontSize * 0.6f, lineHeight = style.lineHeight * 0.6f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(number, Modifier.width(numberWidth), style = style, textAlign = TextAlign.End, softWrap = false)
            Text(unit, style = style.copy(fontSize = style.fontSize * 0.5f, lineHeight = style.lineHeight * 0.5f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun Modifier.resultReveal(alpha: Float): Modifier = graphicsLayer { this.alpha = alpha }
    .then(if (alpha <= 0f) Modifier.clearAndSetSemantics {} else Modifier)
