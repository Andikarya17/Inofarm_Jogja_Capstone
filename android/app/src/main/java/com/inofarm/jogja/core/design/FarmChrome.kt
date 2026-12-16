package com.inofarm.jogja.core.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.unit.dp

@Composable internal fun FarmGlass(
    modifier: Modifier = Modifier,
    transmitBackdrop: Boolean = false,
    content: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier, shape = FarmShape.Navigation,
        color = colors.surfaceContainer.copy(alpha = if (transmitBackdrop) 0.94f else 1f),
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, Brush.verticalGradient(listOf(colors.surface, colors.outlineVariant))),
        shadowElevation = FarmDepth.Navigation) {
        Box(Modifier.background(Brush.verticalGradient(listOf(colors.surface.copy(alpha = .40f), Color.Transparent)))) {
            content()
        }
    }
}

internal enum class FarmIcon {
    Account, Sync, Eye, EyeOff, Close, ChevronRight, ChevronDown,
    Allocate, Payment, Asset, Depreciation, Report, Investment, Backup, Logout, Greenhouse, Schedule, Add,
    Mail, Lock, AlertTriangle, Droplet, Basket, BarChart, CheckList, GreenhouseAdd, Check, Calendar, Trash, Wallet, TrendUp, Store, Truck, ChevronLeft, Download, Search, Edit, Attach,
    /** Mockup 29 Nov 2026 marks: plant age and stage, nutrition, spraying, waiting to send. */
    Leaf, Flask, Spray, Upload,
    /** Three dots: a row's own small menu. */
    More,
    /** Theme switch next to the account (revisi pengguna 11 Des 2026): sun for light, moon for dark. */
    Sun, Moon,
}

/** The Botanical mark for an older icon, or null when there is none (the old drawing stays). */
internal fun FarmIcon.botanical(): BotanicalIcon? = when (this) {
    FarmIcon.Account -> BotanicalIcon.User; FarmIcon.Eye -> BotanicalIcon.Eye; FarmIcon.EyeOff -> BotanicalIcon.Eyeoff
    FarmIcon.Close -> BotanicalIcon.Close; FarmIcon.ChevronRight -> BotanicalIcon.Next; FarmIcon.ChevronDown -> BotanicalIcon.Cd
    FarmIcon.ChevronLeft -> BotanicalIcon.Back; FarmIcon.Payment -> BotanicalIcon.Expense; FarmIcon.Asset -> BotanicalIcon.Asset
    FarmIcon.Depreciation -> BotanicalIcon.Susut; FarmIcon.Report -> BotanicalIcon.Doc; FarmIcon.Investment -> BotanicalIcon.Calc
    FarmIcon.Backup -> BotanicalIcon.Box; FarmIcon.Logout -> BotanicalIcon.Logout; FarmIcon.Greenhouse, FarmIcon.GreenhouseAdd -> BotanicalIcon.Gh
    FarmIcon.Schedule -> BotanicalIcon.Clock; FarmIcon.Add -> BotanicalIcon.Plus; FarmIcon.Mail -> BotanicalIcon.Mail
    FarmIcon.Lock -> BotanicalIcon.Lock; FarmIcon.AlertTriangle -> BotanicalIcon.Warn; FarmIcon.Droplet, FarmIcon.Spray -> BotanicalIcon.Drop
    FarmIcon.Basket -> BotanicalIcon.Harvest; FarmIcon.BarChart -> BotanicalIcon.Rekap; FarmIcon.CheckList -> BotanicalIcon.Cek
    FarmIcon.Check -> BotanicalIcon.Check; FarmIcon.Calendar -> BotanicalIcon.Cal; FarmIcon.Wallet -> BotanicalIcon.Wallet
    FarmIcon.TrendUp -> BotanicalIcon.Tren; FarmIcon.Store, FarmIcon.Truck -> BotanicalIcon.Receipt; FarmIcon.Download -> BotanicalIcon.Down
    FarmIcon.Edit -> BotanicalIcon.Pencil; FarmIcon.Leaf -> BotanicalIcon.Tunas; FarmIcon.Flask -> BotanicalIcon.Bag
    FarmIcon.Upload -> BotanicalIcon.Send; FarmIcon.Sun -> BotanicalIcon.Sun; FarmIcon.Moon -> BotanicalIcon.Moon
    else -> null
}

@Composable internal fun FarmControlIcon(icon: FarmIcon, description: String?) {
    if (LocalBotanicalUi.current) {
        val glyph = icon.botanical()
        if (glyph != null) {
            Box(if (description == null) Modifier else Modifier.semantics { contentDescription = description }, propagateMinConstraints = true) {
                glyph.Draw(24, LocalContentColor.current, line = true)
            }
            return
        }
    }
    val color = LocalContentColor.current
    Canvas(Modifier.size(24.dp).semantics {
        if (description != null) contentDescription = description
    }) {
        val u = size.width / 24f
        val stroke = Stroke(1.8f * u)
        val path = Path()
        when (icon) {
            FarmIcon.Schedule -> {
                drawCircle(color, 8 * u, Offset(12 * u, 12 * u), style = stroke)
                path.moveTo(12 * u, 7 * u)
                path.lineTo(12 * u, 12 * u)
                path.lineTo(16 * u, 14 * u)
            }
            FarmIcon.Greenhouse -> {
                path.moveTo(3 * u, 21 * u)
                path.lineTo(3 * u, 11 * u)
                path.lineTo(12 * u, 3 * u)
                path.lineTo(21 * u, 11 * u)
                path.lineTo(21 * u, 21 * u)
                path.close()
                path.moveTo(9 * u, 21 * u)
                path.lineTo(9 * u, 14 * u)
                path.lineTo(15 * u, 14 * u)
                path.lineTo(15 * u, 21 * u)
            }
            FarmIcon.Account -> {
                drawCircle(color, 3.6f * u, Offset(12 * u, 7 * u), style = stroke)
                path.moveTo(4 * u, 21 * u)
                path.cubicTo(4 * u, 12 * u, 20 * u, 12 * u, 20 * u, 21 * u)
            }
            FarmIcon.Sync -> {
                path.moveTo(5 * u, 10 * u)
                path.cubicTo(7 * u, 3 * u, 16 * u, 2 * u, 20 * u, 8 * u)
                path.moveTo(20 * u, 4 * u); path.lineTo(20 * u, 9 * u); path.lineTo(15 * u, 9 * u)
                path.moveTo(19 * u, 14 * u)
                path.cubicTo(17 * u, 21 * u, 8 * u, 22 * u, 4 * u, 16 * u)
                path.moveTo(4 * u, 20 * u); path.lineTo(4 * u, 15 * u); path.lineTo(9 * u, 15 * u)
            }
            FarmIcon.Eye, FarmIcon.EyeOff -> {
                path.moveTo(2 * u, 12 * u)
                path.quadraticTo(12 * u, -1 * u, 22 * u, 12 * u)
                path.quadraticTo(12 * u, 25 * u, 2 * u, 12 * u)
                drawCircle(color, 2.7f * u, Offset(12 * u, 12 * u), style = stroke)
                if (icon == FarmIcon.EyeOff) {
                    path.moveTo(3 * u, 3 * u); path.lineTo(21 * u, 21 * u)
                }
            }
            FarmIcon.Close -> {
                path.moveTo(6 * u, 6 * u); path.lineTo(18 * u, 18 * u)
                path.moveTo(18 * u, 6 * u); path.lineTo(6 * u, 18 * u)
            }
            FarmIcon.More -> listOf(5f, 12f, 19f).forEach { y -> drawCircle(color, 1.8f * u, Offset(12 * u, y * u)) }
            FarmIcon.Edit -> {
                path.moveTo(4 * u, 20 * u); path.lineTo(4.6f * u, 16 * u); path.lineTo(15 * u, 5.6f * u)
                path.lineTo(18.4f * u, 9 * u); path.lineTo(8 * u, 19.4f * u); path.close()
                path.moveTo(13 * u, 7.6f * u); path.lineTo(16.4f * u, 11 * u)
            }
            FarmIcon.Attach -> {
                path.moveTo(20 * u, 11.5f * u); path.lineTo(12 * u, 19.5f * u)
                path.cubicTo(9.5f * u, 22 * u, 5.5f * u, 22 * u, 3.8f * u, 19.8f * u)
                path.cubicTo(2 * u, 17.5f * u, 2.5f * u, 14.5f * u, 4.5f * u, 12.5f * u)
                path.lineTo(12.5f * u, 4.5f * u)
                path.cubicTo(14 * u, 3 * u, 16.5f * u, 3 * u, 18 * u, 4.5f * u)
                path.cubicTo(19.5f * u, 6 * u, 19.5f * u, 8.5f * u, 18 * u, 10 * u)
                path.lineTo(10 * u, 18 * u)
                path.cubicTo(9.2f * u, 18.8f * u, 7.8f * u, 18.8f * u, 7 * u, 18 * u)
                path.cubicTo(6.2f * u, 17.2f * u, 6.2f * u, 15.8f * u, 7 * u, 15 * u)
                path.lineTo(14.5f * u, 7.5f * u)
            }
            FarmIcon.ChevronRight -> {
                path.moveTo(9 * u, 5 * u); path.lineTo(16 * u, 12 * u); path.lineTo(9 * u, 19 * u)
            }
            FarmIcon.ChevronDown -> {
                path.moveTo(5 * u, 9 * u); path.lineTo(12 * u, 16 * u); path.lineTo(19 * u, 9 * u)
            }
            FarmIcon.Allocate -> {
                path.moveTo(4 * u, 5 * u); path.lineTo(10 * u, 5 * u); path.lineTo(10 * u, 19 * u)
                path.lineTo(20 * u, 19 * u); path.moveTo(10 * u, 12 * u); path.lineTo(20 * u, 12 * u)
                path.moveTo(16 * u, 8 * u); path.lineTo(20 * u, 12 * u); path.lineTo(16 * u, 16 * u)
            }
            FarmIcon.Payment -> {
                path.addRect(androidx.compose.ui.geometry.Rect(3 * u, 5 * u, 21 * u, 19 * u))
                drawCircle(color, 2.7f * u, Offset(12 * u, 12 * u), style = stroke)
            }
            FarmIcon.Asset -> {
                path.moveTo(3 * u, 7 * u); path.lineTo(12 * u, 3 * u); path.lineTo(21 * u, 7 * u)
                path.lineTo(21 * u, 17 * u); path.lineTo(12 * u, 21 * u); path.lineTo(3 * u, 17 * u); path.close()
                path.moveTo(3 * u, 7 * u); path.lineTo(12 * u, 11 * u); path.lineTo(21 * u, 7 * u)
                path.moveTo(12 * u, 11 * u); path.lineTo(12 * u, 21 * u)
            }
            FarmIcon.Depreciation -> {
                drawCircle(color, 8 * u, Offset(12 * u, 12 * u), style = stroke)
                path.moveTo(12 * u, 7 * u); path.lineTo(12 * u, 12 * u); path.lineTo(16 * u, 15 * u)
            }
            FarmIcon.Report -> {
                path.addRect(androidx.compose.ui.geometry.Rect(5 * u, 3 * u, 19 * u, 21 * u))
                for (y in listOf(8, 12, 16)) { path.moveTo(8 * u, y * u); path.lineTo(16 * u, y * u) }
            }
            FarmIcon.Investment -> {
                path.moveTo(4 * u, 4 * u); path.lineTo(4 * u, 20 * u); path.lineTo(21 * u, 20 * u)
                path.moveTo(8 * u, 16 * u); path.lineTo(12 * u, 10 * u); path.lineTo(16 * u, 12 * u); path.lineTo(21 * u, 6 * u)
            }
            FarmIcon.Backup -> {
                path.addRect(androidx.compose.ui.geometry.Rect(4 * u, 5 * u, 20 * u, 19 * u))
                path.moveTo(4 * u, 9 * u); path.lineTo(20 * u, 9 * u)
                path.moveTo(9 * u, 13 * u); path.lineTo(15 * u, 13 * u)
            }
            FarmIcon.Add -> {
                path.moveTo(12 * u, 5 * u); path.lineTo(12 * u, 19 * u)
                path.moveTo(5 * u, 12 * u); path.lineTo(19 * u, 12 * u)
            }
            FarmIcon.Mail -> {
                path.addRoundRect(androidx.compose.ui.geometry.RoundRect(3 * u, 5 * u, 21 * u, 19 * u, 2.5f * u, 2.5f * u))
                path.moveTo(3.5f * u, 7 * u); path.lineTo(12 * u, 13 * u); path.lineTo(20.5f * u, 7 * u)
            }
            FarmIcon.Lock -> {
                path.addRoundRect(androidx.compose.ui.geometry.RoundRect(5 * u, 11 * u, 19 * u, 21 * u, 2.5f * u, 2.5f * u))
                path.moveTo(8 * u, 11 * u); path.lineTo(8 * u, 8 * u)
                path.cubicTo(8 * u, 2 * u, 16 * u, 2 * u, 16 * u, 8 * u); path.lineTo(16 * u, 11 * u)
            }
            FarmIcon.AlertTriangle -> {
                path.moveTo(12 * u, 3.5f * u); path.lineTo(22 * u, 20 * u); path.lineTo(2 * u, 20 * u); path.close()
                path.moveTo(12 * u, 9.5f * u); path.lineTo(12 * u, 14 * u)
                path.moveTo(12 * u, 17 * u); path.lineTo(12 * u, 17.2f * u)
            }
            FarmIcon.Droplet -> {
                path.moveTo(12 * u, 3 * u)
                path.cubicTo(12 * u, 3 * u, 5 * u, 11 * u, 5 * u, 15 * u)
                path.cubicTo(5 * u, 19 * u, 8.2f * u, 21 * u, 12 * u, 21 * u)
                path.cubicTo(15.8f * u, 21 * u, 19 * u, 19 * u, 19 * u, 15 * u)
                path.cubicTo(19 * u, 11 * u, 12 * u, 3 * u, 12 * u, 3 * u)
            }
            FarmIcon.Basket -> {
                path.moveTo(3 * u, 10 * u); path.lineTo(21 * u, 10 * u); path.lineTo(19 * u, 20 * u); path.lineTo(5 * u, 20 * u); path.close()
                path.moveTo(8 * u, 10 * u); path.lineTo(11 * u, 4 * u)
                path.moveTo(16 * u, 10 * u); path.lineTo(13 * u, 4 * u)
                path.moveTo(9 * u, 14 * u); path.lineTo(9.6f * u, 17 * u)
                path.moveTo(15 * u, 14 * u); path.lineTo(14.4f * u, 17 * u)
            }
            FarmIcon.BarChart -> {
                path.moveTo(4 * u, 20 * u); path.lineTo(20 * u, 20 * u)
                path.addRect(androidx.compose.ui.geometry.Rect(6 * u, 12 * u, 9.5f * u, 20 * u))
                path.addRect(androidx.compose.ui.geometry.Rect(10.5f * u, 6 * u, 14 * u, 20 * u))
                path.addRect(androidx.compose.ui.geometry.Rect(15 * u, 9 * u, 18.5f * u, 20 * u))
            }
            FarmIcon.CheckList -> {
                path.addRoundRect(androidx.compose.ui.geometry.RoundRect(4 * u, 3 * u, 20 * u, 21 * u, 2.5f * u, 2.5f * u))
                path.moveTo(8 * u, 9 * u); path.lineTo(9.8f * u, 11 * u); path.lineTo(13 * u, 7.5f * u)
                path.moveTo(8 * u, 16 * u); path.lineTo(16 * u, 16 * u)
            }
            FarmIcon.GreenhouseAdd -> {
                path.moveTo(3 * u, 21 * u); path.lineTo(3 * u, 11 * u); path.lineTo(12 * u, 3 * u); path.lineTo(21 * u, 11 * u); path.lineTo(21 * u, 21 * u); path.close()
                path.moveTo(12 * u, 10 * u); path.lineTo(12 * u, 18 * u)
                path.moveTo(8 * u, 14 * u); path.lineTo(16 * u, 14 * u)
            }
            FarmIcon.Check -> {
                path.moveTo(5 * u, 12.5f * u); path.lineTo(10 * u, 17.5f * u); path.lineTo(19 * u, 7 * u)
            }
            FarmIcon.Calendar -> {
                path.addRoundRect(androidx.compose.ui.geometry.RoundRect(3.5f * u, 5 * u, 20.5f * u, 20.5f * u, 2.5f * u, 2.5f * u))
                path.moveTo(3.5f * u, 10 * u); path.lineTo(20.5f * u, 10 * u)
                path.moveTo(8 * u, 3 * u); path.lineTo(8 * u, 7 * u)
                path.moveTo(16 * u, 3 * u); path.lineTo(16 * u, 7 * u)
            }
            FarmIcon.Trash -> {
                path.moveTo(4 * u, 7 * u); path.lineTo(20 * u, 7 * u)
                path.moveTo(9 * u, 7 * u); path.lineTo(9 * u, 4 * u); path.lineTo(15 * u, 4 * u); path.lineTo(15 * u, 7 * u)
                path.moveTo(6 * u, 7 * u); path.lineTo(7 * u, 20 * u); path.lineTo(17 * u, 20 * u); path.lineTo(18 * u, 7 * u)
                path.moveTo(10 * u, 11 * u); path.lineTo(10 * u, 16 * u)
                path.moveTo(14 * u, 11 * u); path.lineTo(14 * u, 16 * u)
            }
            FarmIcon.Wallet -> {
                path.addRoundRect(androidx.compose.ui.geometry.RoundRect(3 * u, 6 * u, 21 * u, 19 * u, 2.5f * u, 2.5f * u))
                path.moveTo(3 * u, 10 * u); path.lineTo(21 * u, 10 * u)
                path.moveTo(16 * u, 14.5f * u); path.lineTo(18 * u, 14.5f * u)
            }
            FarmIcon.TrendUp -> {
                path.moveTo(3 * u, 17 * u); path.lineTo(9 * u, 11 * u); path.lineTo(13 * u, 15 * u); path.lineTo(21 * u, 6 * u)
                path.moveTo(15 * u, 6 * u); path.lineTo(21 * u, 6 * u); path.lineTo(21 * u, 12 * u)
            }
            FarmIcon.Store -> {
                path.moveTo(4 * u, 9 * u); path.lineTo(5.5f * u, 4 * u); path.lineTo(18.5f * u, 4 * u); path.lineTo(20 * u, 9 * u); path.close()
                path.moveTo(4 * u, 9 * u); path.quadraticTo(4 * u, 13 * u, 6.7f * u, 13 * u); path.quadraticTo(9.3f * u, 13 * u, 9.3f * u, 10.5f * u)
                path.quadraticTo(9.3f * u, 13 * u, 12 * u, 13 * u); path.quadraticTo(14.7f * u, 13 * u, 14.7f * u, 10.5f * u)
                path.quadraticTo(14.7f * u, 13 * u, 17.3f * u, 13 * u); path.quadraticTo(20 * u, 13 * u, 20 * u, 9 * u)
                path.moveTo(5.5f * u, 13 * u); path.lineTo(5.5f * u, 20 * u); path.lineTo(18.5f * u, 20 * u); path.lineTo(18.5f * u, 13 * u)
            }
            FarmIcon.Truck -> {
                path.moveTo(3 * u, 17 * u); path.lineTo(3 * u, 8 * u); path.lineTo(14 * u, 8 * u); path.lineTo(14 * u, 17 * u)
                path.moveTo(14 * u, 11 * u); path.lineTo(18 * u, 11 * u); path.lineTo(21 * u, 14 * u); path.lineTo(21 * u, 17 * u); path.lineTo(14 * u, 17 * u)
                drawCircle(color, 2 * u, Offset(7 * u, 18 * u), style = stroke)
                drawCircle(color, 2 * u, Offset(17 * u, 18 * u), style = stroke)
            }
            FarmIcon.ChevronLeft -> {
                path.moveTo(15 * u, 5 * u); path.lineTo(8 * u, 12 * u); path.lineTo(15 * u, 19 * u)
            }
            FarmIcon.Download -> {
                path.moveTo(12 * u, 4 * u); path.lineTo(12 * u, 15 * u)
                path.moveTo(7 * u, 10 * u); path.lineTo(12 * u, 15 * u); path.lineTo(17 * u, 10 * u)
                path.moveTo(5 * u, 20 * u); path.lineTo(19 * u, 20 * u)
            }
            FarmIcon.Search -> {
                drawCircle(color, 6.5f * u, Offset(11 * u, 11 * u), style = stroke)
                path.moveTo(16 * u, 16 * u); path.lineTo(20 * u, 20 * u)
            }
            FarmIcon.Logout -> {
                path.moveTo(12 * u, 4 * u); path.lineTo(4 * u, 4 * u); path.lineTo(4 * u, 20 * u); path.lineTo(12 * u, 20 * u)
                path.moveTo(9 * u, 12 * u); path.lineTo(21 * u, 12 * u)
                path.moveTo(16 * u, 7 * u); path.lineTo(21 * u, 12 * u); path.lineTo(16 * u, 17 * u)
            }
            // The four marks the mockup draws, taken from its 24 px SVG paths.
            FarmIcon.Leaf -> path.addPath(svgPath("M12 21V11M12 11c0-4 3-6 7-6 0 4-3 6-7 6zM12 13c0-3-2.5-5-6-5 0 3 2.5 5 6 5z", u))
            FarmIcon.Flask -> path.addPath(svgPath("M9 3h6M10 3v6l-5 9a2 2 0 0 0 1.8 3h10.4a2 2 0 0 0 1.8-3l-5-9V3", u))
            FarmIcon.Spray -> path.addPath(svgPath("M4 10h8v10H4zM8 10V6h4M15 6h3M18 4v4", u))
            FarmIcon.Upload -> path.addPath(svgPath("M7 18a4 4 0 0 1-.5-8A6 6 0 0 1 18 9a4.5 4.5 0 0 1-.5 9M12 12v7M9 15l3-3 3 3", u))
            FarmIcon.Sun -> {
                drawCircle(color, 4 * u, Offset(12 * u, 12 * u), style = stroke)
                path.addPath(svgPath("M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4", u))
            }
            FarmIcon.Moon -> path.addPath(svgPath("M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5z", u))
        }
        drawPath(path, color, style = stroke)
    }
}

@Composable internal fun FarmTab(
    index: Int, label: String, selected: Boolean, onClick: () -> Unit,
    modifier: Modifier = Modifier, inline: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val indicator by animateColorAsState(
        if (selected) colors.primaryContainer else colors.primaryContainer.copy(alpha = 0f),
        tween(FarmMotion.State), label = "Indikator navigasi"
    )
    val control = modifier.onFocusChanged { focused = it.isFocused }
        .border(2.dp, if (focused) colors.primary else Color.Transparent, FarmShape.Control)
        .selectable(selected, onClick = onClick, role = Role.Tab)
        .heightIn(min = FarmSpace.Touch)
    if (inline) {
        Row(
            control.background(indicator, FarmShape.Control).padding(horizontal = FarmSpace.Medium),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)
        ) {
            val contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface
            CompositionLocalProvider(LocalContentColor provides contentColor) { FarmNavigationIcon(index) }
            Text(label, Modifier.padding(vertical = FarmSpace.Small), style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, color = contentColor)
        }
        return
    }
    Column(
        control.padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides if (selected) colors.onPrimaryContainer else colors.onSurface) {
            Box(Modifier.background(indicator, FarmShape.Control).padding(horizontal = 8.dp, vertical = 3.dp)) {
                FarmNavigationIcon(index)
            }
        }
        // Four short labels share the bar, so the label stops growing past 1.3x; the full name stays in semantics.
        val density = androidx.compose.ui.platform.LocalDensity.current
        CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
            androidx.compose.ui.unit.Density(density.density, minOf(density.fontScale, 1.3f))) {
            Text(
                label, style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}

@Composable internal fun FarmPanel(
    modifier: Modifier = Modifier,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(modifier.farmCardShadow().fillMaxWidth(), shape = FarmShape.Card, color = MaterialTheme.colorScheme.surface,
        border = farmCardEdge()) {
        Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            title?.let { Text(it, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium) }
            content()
        }
    }
}

@Composable internal fun FarmSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        HorizontalDivider()
        FarmSectionHeading(title)
        content()
    }
}

@Composable internal fun FarmSectionHeading(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@Composable internal fun FarmResultRow(title: String, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().animateContentSize(tween(FarmMotion.State)),
        verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        HorizontalDivider()
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

/**
 * Inside a manager record detail, plain facts read as one row each, label left and value right, so a detail scans like
 * a receipt instead of a stack of same-size lines (UI audit 28 Nov 2026). Prominent facts and large fonts stay stacked.
 */
internal val LocalFarmFactsInline = androidx.compose.runtime.compositionLocalOf { false }

@Composable internal fun FarmFact(label: String, value: String, modifier: Modifier = Modifier, prominent: Boolean = false) {
    if (LocalBotanicalUi.current) { BotanicalKv(listOf(KvRow(label, value, strong = prominent)), modifier); return }
    if (LocalFarmFactsInline.current && !prominent && androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.3f) {
        Row(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium),
            verticalAlignment = Alignment.Top) {
            Text(label, Modifier.weight(0.42f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, Modifier.weight(0.58f), style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
        return
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(FarmSpace.Tiny)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val style = if (prominent) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge
        if (value.startsWith("Rp")) FarmAmount(value, style)
        else Text(value, style = if (prominent) style.copy(fontFeatureSettings = "tnum") else style)
    }
}

internal val rupiahGroupSeparator = Regex("(?<=\\d)\\.(?=\\d{3}(?:[.,]|$))")

@Composable internal fun FarmAmount(value: String, style: TextStyle = MaterialTheme.typography.titleLarge) {
    val display = remember(value) { rupiahGroupSeparator.replace(value, ".\u200B") }
    // Keep the original amount available to accessibility services when the visual line wraps.
    Text(display, Modifier.clearAndSetSemantics { text = AnnotatedString(value) },
        style = style.copy(fontFeatureSettings = "tnum"))
}

@Composable internal fun FarmCheckbox(
    label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch)
            .toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked, onCheckedChange = null, modifier = Modifier.size(FarmSpace.Touch))
        Text(label, Modifier.weight(1f).padding(vertical = FarmSpace.Small))
    }
}

@Composable internal fun FarmReviewEntrance(content: @Composable () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(FarmMotion.Navigation)) }
    Box(Modifier.fillMaxSize().graphicsLayer {
        alpha = progress.value
        translationY = 12.dp.toPx() * (1f - progress.value)
    }) { content() }
}

@Composable internal fun Modifier.farmFadeEntrance(duration: Int = FarmMotion.Navigation): Modifier {
    var started by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val alpha = remember { Animatable(if (started) 1f else 0f) }
    LaunchedEffect(Unit) {
        started = true
        alpha.animateTo(1f, tween(duration))
    }
    return graphicsLayer { this.alpha = alpha.value }
}

@Composable internal fun FarmDraftStatus(saved: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val color by animateColorAsState(
        if (saved) colors.primary else colors.onSurfaceVariant,
        tween(FarmMotion.State), label = "Status draf"
    )
    Text(
        if (saved) "Draf tersimpan di perangkat." else "Perubahan belum selesai disimpan.",
        modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodySmall,
        color = color
    )
}

@Composable internal fun FarmAttention(message: String) {
    if (LocalBotanicalWorker.current) {
        BotanicalBanner(message, BannerTone.Warn)
        return
    }
    val dark = LocalFarmTheme.current.dark
    Surface(
        Modifier.fillMaxWidth(),
        shape = FarmShape.Control,
        color = if (dark) FarmColors.WarningSurfaceDark else FarmColors.WarningSurface,
        contentColor = if (dark) ForestScheme.secondary else FarmColors.Warning
    ) {
        Text(message, Modifier.padding(FarmSpace.Medium), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable internal fun FarmNavigationIcon(index: Int) {
    val color = LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        val u = size.width / 24f
        val path = Path()
        when(index) {
            0 -> {path.moveTo(3*u,11*u);path.lineTo(12*u,3*u);path.lineTo(21*u,11*u);path.moveTo(5*u,10*u);path.lineTo(5*u,21*u);path.lineTo(10*u,21*u);path.lineTo(10*u,15*u);path.lineTo(14*u,15*u);path.lineTo(14*u,21*u);path.lineTo(19*u,21*u);path.lineTo(19*u,10*u)}
            1 -> {drawCircle(color,8*u,Offset(12*u,12*u),style=Stroke(1.8f*u));path.moveTo(12*u,7*u);path.lineTo(12*u,12*u);path.lineTo(16*u,14*u)}
            2 -> {for(y in listOf(6,12,18)) {path.moveTo(8*u,y*u);path.lineTo(21*u,y*u);drawCircle(color,1.2f*u,Offset(3*u,y*u))}}
            3 -> {path.moveTo(4*u,8*u);path.lineTo(20*u,8*u);path.lineTo(18*u,21*u);path.lineTo(6*u,21*u);path.close();path.moveTo(8*u,8*u);path.quadraticTo(12*u,-1*u,16*u,8*u);path.moveTo(9*u,12*u);path.lineTo(10*u,18*u);path.moveTo(15*u,12*u);path.lineTo(14*u,18*u)}
            5 -> {for((y,x) in listOf(6 to 8,12 to 16,18 to 10)) {path.moveTo(3*u,y*u);path.lineTo(21*u,y*u);drawCircle(color,2.2f*u,Offset(x*u,y*u),style=Stroke(1.8f*u))}}
            else -> {path.moveTo(3*u,5*u);path.lineTo(21*u,5*u);path.lineTo(21*u,21*u);path.lineTo(3*u,21*u);path.close();path.moveTo(3*u,10*u);path.lineTo(21*u,10*u);path.moveTo(15*u,14*u);path.lineTo(21*u,14*u);path.moveTo(15*u,17*u);path.lineTo(21*u,17*u)}
        }
        drawPath(path,color,style=Stroke(1.8f*u))
    }
}

@Composable internal fun FarmPageTitle(title: String, description: String? = null) {
    Column(Modifier.fillMaxWidth().padding(top=8.dp,bottom=8.dp), verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Text(title, Modifier.semantics { heading() }, style=MaterialTheme.typography.headlineSmall, color=MaterialTheme.colorScheme.onSurface)
        description?.let {Text(it,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)}
    }
}

/** An SVG path in the 24-unit icon grid, scaled to the canvas unit [u]. */
private fun svgPath(d: String, u: Float): androidx.compose.ui.graphics.Path =
    androidx.compose.ui.graphics.vector.PathParser().parsePathString(d).toPath().apply {
        transform(androidx.compose.ui.graphics.Matrix().apply { scale(u, u) })
    }
