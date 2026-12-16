package com.inofarm.jogja.core.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp

// Paths from claude-inofarm/aset/ikon/duotone, in the original 24-unit viewport.
internal enum class BotanicalIcon(data: String, vararg fills: Int) {
    Alert("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0z|M12 7.5v5M12 16.2v.3"),
    Asset("M14.5 4.5a4 4 0 0 0-5 5L4 15l3 3 5.5-5.5a4 4 0 0 0 5-5l-2.5 2.5-2-.5-.5-2z", 0),
    Bag("M5 8h14l-1 12H6z|M9 8V6a3 3 0 0 1 6 0v2", 0),
    Bandingkan("M3 20h18|M5 9h4v11h-4z|M15 5h4v15h-4z", 1),
    Seed("M7 7h10l1.5 13a1 1 0 0 1-1 1h-11a1 1 0 0 1-1-1z|M8 7l1-3h6l1 3|M12 18v-4m0 0c0-1.8 1.4-2.8 2.8-2.8M12 14.5c0-1.3-1.2-2.2-2.4-2.2", 0),
    Box("M4 9h16v10a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1z|M3 5h18v4H3zM10 13h4", 0),
    Cal("M6.5 5.5H17.5a2.5 2.5 0 0 1 2.5 2.5V18a2.5 2.5 0 0 1 -2.5 2.5H6.5a2.5 2.5 0 0 1 -2.5 -2.5V8a2.5 2.5 0 0 1 2.5 -2.5z|M4 10h16M8.5 3v5M15.5 3v5"),
    Calc("M7 3H17a2 2 0 0 1 2 2V19a2 2 0 0 1 -2 2H7a2 2 0 0 1 -2 -2V5a2 2 0 0 1 2 -2z|M8 7h8M8 11h2M12 11h2M8 14.5h2M12 14.5h2M8 18h2M12 18h4", 0),
    Cd("M6 9l6 6 6-6"),
    Cek("M6 6h12a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1z|M9 4.5h6v3H9z|M9 14l2 2 4-4", 0),
    Check("M5 12.5l4.5 4.5L19 7.5"),
    Back("M15 6l-6 6 6 6"),
    Clock("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0z|M12 7.5V12l3 2"),
    Cloudoff("M7 18h10a4 4 0 0 0 .8-7.9A6 6 0 0 0 6.3 9 4.5 4.5 0 0 0 7 18z|M4 4l16 16"),
    Next("M9 6l6 6-6 6"),
    Cu("M6 15l6-6 6 6"),
    Doc("M6 3h8l4 4v14H6z|M14 3v4h4|M9 12h6M9 15.5h6M9 19h3.5", 0),
    Down("M12 4v11M7 10.5l5 5 5-5M5 20h14"),
    Drop("M12 3.5s6 6.2 6 10.5a6 6 0 0 1-12 0c0-4.3 6-10.5 6-10.5z|M9.6 14.6a2.6 2.6 0 0 0 2.4 2.6", 0),
    Eye("M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z|M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z"),
    Eyeoff("M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z|M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z|M4 4l16 16"),
    Filter("M4 5h16l-6 7.5V19l-4 1.5v-8z", 0),
    Gaji("M5.8 8a3.2 3.2 0 1 0 6.4 0a3.2 3.2 0 1 0 -6.4 0z|M3 19.5a6 6 0 0 1 10-4.5|M14 16a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0z|M17.5 14.3v3.4", 2),
    Gh("M3 20v-7.5C3 8 7 4.5 12 4.5S21 8 21 12.5V20z|M3 20h18M9 20v-5h6v5", 0),
    Hist("M4.5 12a7.5 7.5 0 1 0 2.2-5.3|M4.5 4.5v3.7h3.7|M12 8v4.3l2.8 1.8"),
    Home("M4 10.5 12 4l8 6.5V20a1 1 0 0 1-1 1h-4.5v-6h-5v6H5a1 1 0 0 1-1-1z"),
    Info("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0z|M12 11v5.5M12 7.8v.2"),
    Activity("M6 5.5H15a1.5 1.5 0 0 1 1.5 1.5V19.5a1.5 1.5 0 0 1 -1.5 1.5H6a1.5 1.5 0 0 1 -1.5 -1.5V7a1.5 1.5 0 0 1 1.5 -1.5z|M8 4h5v3H8z|M7.5 11h6M7.5 14.5h3|M13.5 20.5l.6-2.6 5.2-5.2 2 2-5.2 5.2z", 0),
    Kelola("M3 20v-7.5C3 8 7 4.5 12 4.5c3 0 5.6 1.3 7.2 3.4|M3 20h9|M15.1 16a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0z|M17.5 11.5v1.6M17.5 18.9v1.6M13 16h1.6M20.4 16H22"),
    Leaf("M5 19C5 10 11 5 20 4c0 9-5 15-14 15z|M5 19l9-9", 0),
    Lock("M7 10.5H17a2 2 0 0 1 2 2V18.5a2 2 0 0 1 -2 2H7a2 2 0 0 1 -2 -2V12.5a2 2 0 0 1 2 -2z|M8 10.5V7.5a4 4 0 0 1 8 0v3"),
    Logout("M14 4h4a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-4|M10 8l-4 4 4 4M6 12h9"),
    Mail("M5.5 5.5H18.5a2 2 0 0 1 2 2V16.5a2 2 0 0 1 -2 2H5.5a2 2 0 0 1 -2 -2V7.5a2 2 0 0 1 2 -2z|M4 7l8 6 8-6"),
    Moon("M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z"),
    Musim("M6.5 5.5H17.5a2.5 2.5 0 0 1 2.5 2.5V18a2.5 2.5 0 0 1 -2.5 2.5H6.5a2.5 2.5 0 0 1 -2.5 -2.5V8a2.5 2.5 0 0 1 2.5 -2.5z|M4 10h16M8.5 3v5M15.5 3v5|M12 18v-3.5m0 0c0-1.5 1.2-2.4 2.4-2.4", 0),
    Orang("M6 8a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z|M3.5 19a5.5 5.5 0 0 1 11 0|M14.6 9a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0z|M15.5 14.2A4.5 4.5 0 0 1 21 18.5"),
    Expense("M3.5 8.5h13a2 2 0 0 1 2 2v7.5a2 2 0 0 1-2 2h-11a2 2 0 0 1-2-2z|M14 14.2h.5|M15 3.5h5.5V9M20.5 3.5l-6 6", 0),
    Harvest("M8.5 7a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0z|M3.5 11.5h17l-1.8 7.6a1.5 1.5 0 0 1-1.5 1.2H6.8a1.5 1.5 0 0 1-1.5-1.2z|M9 14.5v3M15 14.5v3", 0),
    Pencil("M4 20l1-4.5L15.5 5l3.5 3.5L8.5 19z|M13.5 7l3.5 3.5"),
    Plus("M12 5v14M5 12h14"),
    Rekap("M3.5 10h17l-1.8 9a1.5 1.5 0 0 1-1.5 1.2H6.8A1.5 1.5 0 0 1 5.3 19z|M7 10l3-5.5M17 10l-3-5.5|M9 17v-3M12 17v-4.5M15 17v-2", 0),
    Ruler("M3 15.5L15.5 3 21 8.5 8.5 21z|M7.5 11l2 2M10.5 8l1.5 1.5M13.5 5l2 2", 0),
    Send("M4 12l16-8-6 16-2.5-6.5z"),
    Receipt("M6 3h12v18l-2-1.5L14 21l-2-1.5L10 21l-2-1.5L6 21z|M9 8h6M9 11.5h6M9 15h3", 0),
    Sun("M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z|M12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4"),
    Susut("M3 20h18|M4 6l5 5 3-2 7 7|M19 11v5h-5"),
    Tag("M3.5 12.5V4h8.5l8.5 8.5-8 8z|M6.6 8a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z", 0),
    Tren("M3 20h18|M4 16l4.5-5 3.5 3 5-6|M19.5 3s2 2.1 2 3.5a2 2 0 0 1-4 0c0-1.4 2-3.5 2-3.5z", 2),
    Tunas("M12 20v-8|M12 12C12 8 9 6 5 6c0 4 3 6 7 6z|M12 10c0-3 2.5-5 6-5 0 3.5-2.5 5-6 5z", 1, 2),
    User("M8.5 8a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0z|M5 20a7 7 0 0 1 14 0"),
    Wallet("M3.5 8h15a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2z|M5 8l10-3.5L16 8|M16 14h4.5"),
    Warn("M12 4l9 16H3z|M12 10v4M12 17v.2"),
    Close("M6 6l12 12M18 6L6 18");

    val paths by lazy { data.split('|').map { PathParser().parsePathString(it).toPath() } }
    val filledPaths by lazy { fills.map { paths[it] } }
}

@Composable
internal fun BotanicalGlyph(icon: BotanicalIcon, size: Int, ink: Color, duo: Color, width: Float = 1.8f) {
    Canvas(Modifier.size(size.dp)) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            icon.filledPaths.forEach { drawPath(it, duo) }
            val stroke = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
            icon.paths.forEach { drawPath(it, ink, style = stroke) }
        }
    }
}
