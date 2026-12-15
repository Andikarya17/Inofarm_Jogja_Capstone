package com.inofarm.jogja.core.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp

// Paths from claude-inofarm/aset/ikon/duotone, in the original 24-unit viewport.
internal enum class BotanicalIcon(data: String, filled: Boolean = true) {
    Activity("M6 5.5h9q1.5 0 1.5 1.5v12.5q0 1.5-1.5 1.5H6q-1.5 0-1.5-1.5V7q0-1.5 1.5-1.5z|M8 4h5v3H8z|M7.5 11h6M7.5 14.5h3|M13.5 20.5l.6-2.6 5.2-5.2 2 2-5.2 5.2z"),
    Harvest("M8.5 7a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0-7 0z|M3.5 11.5h17l-1.8 7.6a1.5 1.5 0 0 1-1.5 1.2H6.8a1.5 1.5 0 0 1-1.5-1.2z|M9 14.5v3M15 14.5v3"),
    Seed("M7 7h10l1.5 13a1 1 0 0 1-1 1h-11a1 1 0 0 1-1-1z|M8 7l1-3h6l1 3|M12 18v-4m0 0c0-1.8 1.4-2.8 2.8-2.8M12 14.5c0-1.3-1.2-2.2-2.4-2.2"),
    Asset("M14.5 4.5a4 4 0 0 0-5 5L4 15l3 3 5.5-5.5a4 4 0 0 0 5-5l-2.5 2.5-2-.5-.5-2z"),
    Receipt("M6 3h12v18l-2-1.5L14 21l-2-1.5L10 21l-2-1.5L6 21z|M9 8h6M9 11.5h6M9 15h3"),
    Expense("M3.5 8.5h13a2 2 0 0 1 2 2v7.5a2 2 0 0 1-2 2h-11a2 2 0 0 1-2-2z|M14 14.2h.5|M15 3.5h5.5V9M20.5 3.5l-6 6"),
    Next("M9 6l6 6-6 6", false),
    Close("M6 6l12 12M18 6L6 18", false);

    val paths: List<Path> = data.split('|').map { PathParser().parsePathString(it).toPath() }
    val fill = paths.firstOrNull().takeIf { filled }
}

@Composable
internal fun BotanicalGlyph(icon: BotanicalIcon, size: Int, ink: Color, duo: Color, width: Float = 1.8f) {
    Canvas(Modifier.size(size.dp)) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            icon.fill?.let { drawPath(it, duo) }
            val stroke = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
            icon.paths.forEach { drawPath(it, ink, style = stroke) }
        }
    }
}
