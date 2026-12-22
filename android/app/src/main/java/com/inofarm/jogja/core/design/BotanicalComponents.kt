package com.inofarm.jogja.core.design

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Density
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph

@Composable
internal fun Glyph.Draw(size: Int = 24, color: Color = botanical.ink, line: Boolean = false, width: Float = 1.8f) {
    BotanicalGlyph(this, size, color, if (line) Color.Transparent else if (this == Glyph.Leaf) botanical.leaf else botanical.duo, width)
}

/** Titles and tabs already drawn large follow the system font only up to [max], so whole words still fit beside their neighbours. */
@Composable
internal fun FontCap(max: Float = 1.3f, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, minOf(density.fontScale, max)), content = content)
}

/** One line that gets smaller instead of breaking a word or a rupiah amount in two. */
@Composable
internal fun FitText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    BasicText(text, modifier, style.copy(color = color), maxLines = 1, softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = style.fontSize, stepSize = .5.sp))
}

/** A heading with a side note; at large fonts the note goes under it. */
@Composable
internal fun HeadWithNote(title: String, note: String?, style: TextStyle, noteStyle: TextStyle, ink: Color, noteInk: Color, modifier: Modifier = Modifier,
    /** Centred beside each other as on Beranda, instead of sharing a baseline. */
    center: Boolean = false, noteMax: Dp = Dp.Unspecified) {
    if (LocalDensity.current.fontScale > 1.3f) Column(modifier.fillMaxWidth()) {
        Text(title, Modifier.semantics { heading() }, style = style, color = ink)
        if (note != null) Text(note, style = noteStyle, color = noteInk)
    } else Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (center) 0.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
        val line = if (center) Modifier else Modifier.alignByBaseline()
        Text(title, Modifier.weight(1f).then(line).semantics { heading() }, style = style, color = ink)
        if (note != null) Text(note, line.widthIn(max = noteMax), style = noteStyle, color = noteInk)
    }
}

@Composable
internal fun BotanicalTop(title: String, back: (() -> Unit)? = null, tag: String = "manager-back", modifier: Modifier = Modifier,
    subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (back != null) {
            IconButton(onClick = back, modifier = Modifier.testTag(tag).semantics { contentDescription = "Kembali" }) {
                Glyph.Back.Draw()
            }
            Spacer(Modifier.width(8.dp))
        } else Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            val headingText: @Composable () -> Unit = {
                Text(title, Modifier.semantics { heading() }, style = Type.page, color = botanical.ink)
            }
            if (LocalBotanicalWorker.current) headingText() else FontCap { headingText() }
            if (subtitle != null) Text(subtitle, style = Type.saleDetail, color = botanical.muted)
        }
        actions()
    }
}

/** `--shadow`: a 1 px contact line and a soft drop pulled in by 10. */
@Composable
internal fun Modifier.botanicalShadow(shape: androidx.compose.ui.graphics.Shape): Modifier {
    val dark = LocalFarmTheme.current.dark
    val ink = if (dark) Color.Black else Color(0xFF1E3B2C)
    return dropShadow(shape, Shadow(radius = 22.dp, spread = (-10).dp, color = ink.copy(alpha = if (dark) .6f else .22f), offset = DpOffset(0.dp, 8.dp)))
        .dropShadow(shape, Shadow(radius = 2.dp, color = ink.copy(alpha = if (dark) .3f else .08f), offset = DpOffset(0.dp, 1.dp)))
}

@Composable
internal fun BotanicalPanel(modifier: Modifier = Modifier, color: Color = botanical.surface,
    onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(modifier.fillMaxWidth().botanicalShadow(shape)
        .clip(shape).background(color).then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)),
        content = content)
}

@Composable
internal fun BotanicalMedal(icon: Glyph, bg: Color = botanical.sage, ink: Color = botanical.ink) {
    Box(Modifier.size(44.dp).background(bg, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
        icon.Draw(color = ink, line = true)
    }
}

@Composable
internal fun BotanicalSegments(labels: List<String>, selected: Int, icons: List<Glyph> = emptyList(), tags: List<String> = emptyList(), enabled: (Int) -> Boolean = { true }, pick: (Int) -> Unit) {
    val c = botanical
    FontCap(1.15f) { Row(Modifier.fillMaxWidth().selectableGroup().background(c.variant, RoundedCornerShape(16.dp)).padding(4.dp)
        .height(IntrinsicSize.Min)) {
        labels.forEachIndexed { index, label ->
            val active = selected == index
            val ink = if (active) c.ink else c.muted.copy(alpha = if (enabled(index)) 1f else .45f)
            val shape = RoundedCornerShape(12.dp)
            Row(Modifier.weight(1f).fillMaxHeight().heightIn(min = 44.dp)
                .then(if (active) Modifier.shadow(2.dp, shape).background(c.surface, shape) else Modifier)
                .clip(shape).then(tags.getOrNull(index)?.let { Modifier.testTag(it) } ?: Modifier).selectable(active, enabled = enabled(index), role = Role.RadioButton) { pick(index) }.padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                icons.getOrNull(index)?.Draw(18, ink)
                Text(label, style = Type.chip, color = ink, textAlign = TextAlign.Center,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold)
            }
        }
    } }
}

@Composable
internal fun BotanicalBottom(equalHeight: Boolean = false, content: @Composable RowScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(botanical.surface).navigationBarsPadding()) {
        HorizontalDivider(color = botanical.outline)
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp)
            .then(if (equalHeight) Modifier.height(IntrinsicSize.Min) else Modifier),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
internal fun BotanicalButton(label: String, tag: String, enabled: Boolean = true, modifier: Modifier = Modifier,
    icon: Glyph? = null, outline: Boolean = false, danger: Boolean = false, compact: Boolean = false,
    horizontalPadding: androidx.compose.ui.unit.Dp = 18.dp, click: () -> Unit) {
    val c = botanical
    val fill = if (danger) c.error else if (outline) c.ink else c.primary
    val color = if (outline) fill else if (danger && !LocalFarmTheme.current.dark) Color.White else c.onPrimary
    val shape = RoundedCornerShape(14.dp)
    Row(modifier.heightIn(min = if (compact) 48.dp else 52.dp).testTag(tag)
        .then(if (enabled) Modifier else Modifier.graphicsLayer { alpha = .45f })
        .clip(shape).then(if (outline) Modifier.border(1.5.dp, fill, shape) else Modifier.background(fill))
        .clickable(enabled = enabled, role = Role.Button, onClick = click).padding(horizontal = horizontalPadding, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        icon?.Draw(20, color)
        Text(label, style = Type.action, color = color, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun BotanicalAvatar(name: String, modifier: Modifier = Modifier, click: () -> Unit) {
    Box(modifier.padding(end = 4.dp).size(44.dp).background(botanical.surface, CircleShape)
        .border(1.5.dp, botanical.ink, CircleShape).clip(CircleShape).testTag("finance-account")
        .clickable(role = Role.Button, onClick = click).semantics { contentDescription = "Menu akun" }, contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), style = Type.action, color = botanical.ink)
    }
}

/** A closed picker in the shape of a field, with a chevron. */
@Composable
internal fun BotanicalSelect(label: String, value: String, tag: String, invalid: Boolean = false, empty: Boolean = false,
    modifier: Modifier = Modifier, spoken: String = label, open: () -> Unit) {
    val c = botanical
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label.isNotEmpty()) BotanicalLabel(label.removeSuffix("(opsional)").trim(), label.endsWith("(opsional)"))
        Row(modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape).background(c.surface).border(1.5.dp, if (invalid) c.error else c.fieldEdge, shape)
            .testTag(tag).clickable(role = Role.DropdownList, onClick = open).semantics { contentDescription = "$spoken: $value" }
            .padding(horizontal = 15.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(value, Modifier.weight(1f), style = Type.field, color = if (empty) c.muted else c.ink)
            Glyph.Cd.Draw(20, c.ink, line = true)
        }
    }
}

@Composable
internal fun BotanicalSnack(message: String, action: String?, act: () -> Unit) {
    val dark = LocalFarmTheme.current.dark
    val bg = if (dark) Color(0xFFE9EFE0) else Color(0xFF1A2A20)
    val ink = if (dark) Color(0xFF12210F) else Color(0xFFF6F1E4)
    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().shadow(8.dp, RoundedCornerShape(16.dp)).background(bg, RoundedCornerShape(16.dp))
        .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(message, Modifier.weight(1f), style = Type.banner, color = ink)
        if (action != null) Box(Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = act).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Text(action, style = Type.chip, fontWeight = FontWeight.Bold, color = ink, textDecoration = TextDecoration.Underline)
        }
    }
}
