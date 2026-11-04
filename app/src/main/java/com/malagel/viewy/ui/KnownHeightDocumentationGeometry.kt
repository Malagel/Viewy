package com.malagel.viewy.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.malagel.viewy.R
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** One three-case illustration; stack its panels so compact displays retain readable geometry. */
@Composable
internal fun KnownHeightDocumentationGeometry() {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth / LocalDensity.current.fontScale >= 600.dp
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                repeat(3) { case -> GeometryCase(case, Modifier.weight(1f)) }
            }
        } else {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                repeat(3) { case -> GeometryCase(case, Modifier.widthIn(max = 360.dp).fillMaxWidth()) }
            }
        }
    }
}

@Composable
private fun GeometryCase(case: Int, modifier: Modifier) {
    val title = stringResource(when (case) {
        0 -> R.string.documentation_case_between
        1 -> R.string.documentation_case_above
        else -> R.string.documentation_case_below
    })
    val description = stringResource(when (case) {
        0 -> R.string.documentation_geometry_between
        1 -> R.string.documentation_geometry_above
        else -> R.string.documentation_geometry_below
    })
    val foreground = MaterialTheme.colorScheme.onSurface
    val reference = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val measurer = rememberTextMeasurer()
    // Canvas is a scaled geometric scene; captions and its spoken alternative use normal font scaling.
    val labelStyle = MaterialTheme.typography.bodyLarge.copy(color = foreground, fontSize = 20.sp)
    val alpha = measurer.measure(AnnotatedString("α"), labelStyle)
    val beta = measurer.measure(AnnotatedString("β"), labelStyle)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Canvas(Modifier.fillMaxWidth().aspectRatio(300f / 200f)
            .semantics { contentDescription = description }) {
            val unit = size.width / 300f
            scale(unit, unit, pivot = Offset.Zero) {
                val eyeY = when (case) { 0 -> 100f; 1 -> 30f; else -> 155f }
                val top = if (case == 1) 75f else 30f
                val bottom = if (case == 2) 110f else 165f
                val eye = Offset(40f, eyeY)
                val x = 250f
                val dash = PathEffect.dashPathEffect(floatArrayOf(5f, 5f))
                drawLine(reference, eye, Offset(x, eyeY), 1.5f, pathEffect = dash)
                if (case != 0) {
                    drawLine(reference, Offset(x, minOf(eyeY, top)), Offset(x, maxOf(eyeY, bottom)),
                        1.5f, pathEffect = dash)
                }
                // Vertical object, endpoints and the two sight lines.
                drawLine(foreground, Offset(x, top), Offset(x, bottom), 3f, StrokeCap.Round)
                drawLine(accent, eye, Offset(x, top), 1.5f)
                drawLine(secondary, eye, Offset(x, bottom), 1.5f)
                drawCircle(foreground, 3f, Offset(x, top))
                drawCircle(foreground, 3f, Offset(x, bottom))
                // A minimal observer: the sight lines leave the eye, with head and body behind it.
                drawCircle(foreground, 7f, Offset(32f, eyeY), style = Stroke(1.5f))
                drawCircle(foreground, 2f, eye)
                drawLine(foreground, Offset(32f, eyeY + 7f), Offset(32f, eyeY + 24f), 1.5f)
                drawLine(foreground, Offset(32f, eyeY + 24f), Offset(23f, eyeY + 36f), 1.5f)
                drawLine(foreground, Offset(32f, eyeY + 24f), Offset(41f, eyeY + 36f), 1.5f)
                // Right-angle marker at the common horizontal/vertical intersection.
                val verticalSign = if (case == 2) -1f else 1f
                drawLine(reference, Offset(x - 9, eyeY), Offset(x - 9, eyeY + verticalSign * 9), 1.2f)
                drawLine(reference, Offset(x - 9, eyeY + verticalSign * 9), Offset(x, eyeY + verticalSign * 9), 1.2f)
                val angleTop = atan2(top - eyeY, x - eye.x)
                val angleBottom = atan2(bottom - eyeY, x - eye.x)
                for ((angle, radius, color) in listOf(Triple(angleTop, 52f, accent), Triple(angleBottom, 86f, secondary))) {
                    drawArc(color, 0f, Math.toDegrees(angle.toDouble()).toFloat(), false,
                        topLeft = eye - Offset(radius, radius), size = Size(radius * 2, radius * 2), style = Stroke(1.5f))
                }
                // Undo density/font scaling for labels inside this fixed coordinate system.
                // Their whole-panel spoken descriptions remain fully accessible at any text scale.
                val labelScale = 1f / (density * fontScale)
                for ((layout, angle, radius) in listOf(Triple(alpha, angleTop, 65f), Triple(beta, angleBottom, 102f))) {
                    val position = eye + Offset(cos(angle / 2) * radius, sin(angle / 2) * radius) +
                        // Fine vertical placement keeps alpha clear of the sight lines in each case.
                        if (layout == alpha) Offset(0f, when (case) {
                            1 -> -2f
                            2 -> -9f
                            else -> 0f
                        }) else Offset.Zero
                    scale(labelScale, labelScale, pivot = position) {
                        drawText(layout, topLeft = position - Offset(layout.size.width / 2f, layout.size.height / 2f))
                    }
                }
            }
        }
    }
}


/** Horizontal and vertical components of the same viewing direction form a right triangle. */
@Composable
internal fun KnownHeightElevationTriangle() {
    val description = stringResource(R.string.documentation_elevation_triangle)
    val foreground = MaterialTheme.colorScheme.onSurface
    val horizontal = MaterialTheme.colorScheme.primary
    val vertical = MaterialTheme.colorScheme.secondary
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodyLarge.copy(color = foreground, fontSize = 20.sp)
    val labels = listOf("r", "z", "v", "θ").map { measurer.measure(AnnotatedString(it), style) }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.widthIn(max = 360.dp).fillMaxWidth().aspectRatio(300f / 210f)
            .semantics { contentDescription = description }) {
            scale(size.width / 300f, size.width / 300f, pivot = Offset.Zero) {
                val origin = Offset(40f, 165f)
                val foot = Offset(245f, 165f)
                val tip = Offset(245f, 40f)
                // Arrowheads keep the components recognizable as direction vectors.
                for ((start, end, color) in listOf(
                    Triple(origin, foot, horizontal), Triple(foot, tip, vertical), Triple(origin, tip, foreground),
                )) {
                    drawLine(color, start, end, 2f, StrokeCap.Round)
                    val direction = (end - start) / (end - start).getDistance()
                    val normal = Offset(-direction.y, direction.x)
                    drawLine(color, end, end - direction * 8f + normal * 4f, 2f, StrokeCap.Round)
                    drawLine(color, end, end - direction * 8f - normal * 4f, 2f, StrokeCap.Round)
                }
                // The right angle and elevation angle share the horizontal base r.
                drawLine(foreground, foot - Offset(12f, 0f), foot - Offset(12f, 12f), 1.5f)
                drawLine(foreground, foot - Offset(12f, 12f), foot - Offset(0f, 12f), 1.5f)
                val angle = atan2(tip.y - origin.y, tip.x - origin.x)
                drawArc(foreground, 0f, Math.toDegrees(angle.toDouble()).toFloat(), false,
                    topLeft = origin - Offset(45f, 45f), size = Size(90f, 90f), style = Stroke(1.5f))
                val positions = listOf(Offset(142f, 186f), Offset(267f, 102f), Offset(134f, 91f), Offset(102f, 146f))
                val labelScale = 1f / (density * fontScale)
                labels.zip(positions).forEach { (layout, position) ->
                    scale(labelScale, labelScale, pivot = position) {
                        drawText(layout, topLeft = position - Offset(layout.size.width / 2f, layout.size.height / 2f))
                    }
                }
            }
        }
    }
}
