package com.malagel.viewy.ui

import android.graphics.Typeface
import android.text.Spanned
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.malagel.viewy.R
import com.malagel.viewy.domain.MeasurementMethod

/** Background fills the window; inset padding protects the fixed header and scrollable body. */
@Composable
internal fun MethodDocumentationScreen(method: MeasurementMethod, onBack: () -> Unit) {
    val content = remember(method) { methodDocumentation(method) } ?: return
    val title = stringResource(R.string.tutorial_how_it_works)
    Surface(Modifier.fillMaxSize().semantics { paneTitle = title }
        .pointerInput(Unit) { detectTapGestures { /* Consume empty surface taps. */ } }) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))) {
            ScreenHeader(onBack = onBack, title = title)
            // The header and Back target stay outside the article's single scroll owner.
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    content.blocks.forEach { block -> DocumentationContentBlock(block) }
                }
            }
        }
    }
}

@Composable
private fun DocumentationContentBlock(block: DocumentationBlock) {
    when (block) {
        is DocumentationBlock.Heading -> Text(stringResource(block.text), Modifier.semantics { heading() },
            fontWeight = FontWeight.Bold,
            style = if (block.subheading) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge)
        is DocumentationBlock.Paragraph -> Text(documentationText(block.text), style = MaterialTheme.typography.bodyLarge)
        is DocumentationBlock.BulletList -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            block.items.forEach { item ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.semantics(mergeDescendants = true) {}) {
                    Text("•", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.bodyLarge)
                    Text(documentationText(item), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        is DocumentationBlock.Equation -> DocumentationEquation(block)
        DocumentationBlock.KnownHeightGeometry -> KnownHeightDocumentationGeometry()
        DocumentationBlock.ElevationTriangle -> KnownHeightElevationTriangle()
        is DocumentationBlock.Image -> {
            val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
            // painterResource remembers decoded PNGs / VectorDrawable painters by resource and theme.
            val painter = painterResource(if (dark) block.darkDrawable else block.drawable)
            val intrinsic = painter.intrinsicSize
            val ratio = intrinsic.width / intrinsic.height
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Image(painter, contentDescription = stringResource(block.description),
                    modifier = Modifier.fillMaxWidth().then(
                        if (ratio.isFinite() && ratio > 0f) Modifier.aspectRatio(ratio) else Modifier),
                    contentScale = ContentScale.Fit,
                    colorFilter = if (block.monochrome) ColorFilter.tint(MaterialTheme.colorScheme.onSurface) else null)
                block.caption?.let { Text(stringResource(it), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

/** Preserve the article's bold terms and inline code from Android's localized styled text. */
@Composable
private fun documentationText(@StringRes resource: Int): AnnotatedString {
    val text = LocalResources.current.getText(resource)
    return remember(text) {
        val result = AnnotatedString.Builder(text.toString())
        if (text is Spanned) {
            text.getSpans(0, text.length, StyleSpan::class.java).forEach { span ->
                if (span.style and Typeface.BOLD != 0) {
                    result.addStyle(SpanStyle(fontWeight = FontWeight.Bold), text.getSpanStart(span), text.getSpanEnd(span))
                }
            }
            text.getSpans(0, text.length, TypefaceSpan::class.java).forEach { span ->
                if (span.family == "monospace") {
                    result.addStyle(SpanStyle(fontFamily = FontFamily.Monospace), text.getSpanStart(span), text.getSpanEnd(span))
                }
            }
        }
        result.toAnnotatedString()
    }
}

/** Static Computer Modern outlines. Grow with text size, fitting uniformly within narrow windows. */
@Composable
private fun DocumentationEquation(block: DocumentationBlock.Equation) {
    val painter = painterResource(block.drawable)
    val density = LocalDensity.current
    val intrinsic = painter.intrinsicSize
    val naturalWidth = with(density) { intrinsic.width.toDp() * (23.sp.toDp() / 20.dp) }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        Image(painter, stringResource(block.description),
            Modifier.width(naturalWidth.coerceAtMost(maxWidth)).aspectRatio(intrinsic.width / intrinsic.height),
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface))
    }
}
