package com.inofarm.jogja.core.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Still outlines for content whose shape is known before it arrives (DESIGN.md: no shimmer). The outlines fade in only after
 * [FarmMotion.PlaceholderReveal], so a quick cache read never flickers; the node and its [tag] exist from the first frame.
 * [label] names what is loading, shown as a small caption and read once by TalkBack for the whole group.
 */
@Composable
internal fun FarmSkeleton(label: String, modifier: Modifier = Modifier, tag: String? = null, caption: Boolean = true,
                          content: @Composable ColumnScope.() -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(FarmMotion.PlaceholderReveal); shown = true }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(FarmMotion.State), label = "Kerangka memuat")
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = label }
        .then(if (tag != null) Modifier.testTag(tag) else Modifier).graphicsLayer { this.alpha = alpha },
        verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        if (caption) Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

/** surfaceVariant alone nearly vanishes on the cream page, so the outlines use a faint ink tint that also holds in dark mode. */
@Composable
private fun skeletonShade() = if (LocalBotanicalWorker.current) botanical.outline
    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

/** One block of a [FarmSkeleton]. */
@Composable
internal fun SkeletonBlock(height: Dp, modifier: Modifier = Modifier, shape: Shape = FarmShape.Card) {
    Box(modifier.fillMaxWidth().height(height).background(skeletonShade(), shape))
}

/** [count] list rows of the given height: records, buyers, prices, accounts. */
@Composable
internal fun SkeletonRows(count: Int, height: Dp = 72.dp) {
    repeat(count) { SkeletonBlock(height) }
}

/** A row of short pill outlines standing in for chips (seasons, greenhouses). */
@Composable
internal fun SkeletonChips(count: Int = 3) {
    Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        repeat(count) { i ->
            Box(Modifier.width(if (i == 0) 96.dp else 80.dp).height(36.dp)
                .background(skeletonShade(), RoundedCornerShape(18.dp)))
        }
    }
}

/**
 * A save button's label: while [busy], a small spinner beside [busyLabel], the same as the form bar's main button. At large
 * font sizes the spinner is left out so the words fit.
 */
@Composable
internal fun FarmButtonLabel(label: String, busy: Boolean, busyLabel: String = "Menyimpan…",
                             fontWeight: androidx.compose.ui.text.font.FontWeight? = androidx.compose.ui.text.font.FontWeight.Bold) {
    val largeFont = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        if (busy && !largeFont) androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp,
            color = androidx.compose.material3.LocalContentColor.current)
        Text(if (busy) busyLabel else label, fontWeight = fontWeight)
    }
}

/** [count] equal tiles side by side, such as the FC/VC/TC figures. */
@Composable
internal fun SkeletonTiles(count: Int, height: Dp = 88.dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        repeat(count) { SkeletonBlock(height, Modifier.weight(1f)) }
    }
}
