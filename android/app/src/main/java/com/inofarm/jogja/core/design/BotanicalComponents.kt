package com.inofarm.jogja.core.design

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
import androidx.compose.ui.draw.shadow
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

@Composable
internal fun BotanicalTop(title: String, back: (() -> Unit)? = null, tag: String = "manager-back",
    actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (back != null) {
            IconButton(onClick = back, modifier = Modifier.testTag(tag).semantics { contentDescription = "Kembali" }) {
                Glyph.Back.Draw()
            }
            Spacer(Modifier.width(8.dp))
        } else Spacer(Modifier.width(12.dp))
        Text(title, Modifier.weight(1f).semantics { heading() }, style = Type.page, color = botanical.ink)
        actions()
    }
}

@Composable
internal fun BotanicalPanel(modifier: Modifier = Modifier, color: Color = botanical.surface,
    onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(modifier.fillMaxWidth().shadow(if (LocalFarmTheme.current.dark) 6.dp else 4.dp, shape)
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
internal fun BotanicalSegments(labels: List<String>, selected: Int, icons: List<Glyph> = emptyList(), tags: List<String> = emptyList(), pick: (Int) -> Unit) {
    val c = botanical
    Row(Modifier.fillMaxWidth().selectableGroup().background(c.variant, RoundedCornerShape(16.dp)).padding(4.dp)
        .height(IntrinsicSize.Min)) {
        labels.forEachIndexed { index, label ->
            val active = selected == index
            val ink = if (active) c.ink else c.muted
            val shape = RoundedCornerShape(12.dp)
            Row(Modifier.weight(1f).fillMaxHeight().heightIn(min = 44.dp)
                .then(if (active) Modifier.shadow(2.dp, shape).background(c.surface, shape) else Modifier)
                .clip(shape).then(tags.getOrNull(index)?.let { Modifier.testTag(it) } ?: Modifier).selectable(active, role = Role.RadioButton) { pick(index) }.padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                icons.getOrNull(index)?.Draw(18, ink)
                Text(label, style = Type.chip, color = ink, textAlign = TextAlign.Center,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold)
            }
        }
    }
}

@Composable
internal fun BotanicalBottom(content: @Composable RowScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(botanical.surface)) {
        HorizontalDivider(color = botanical.outline)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
internal fun BotanicalButton(label: String, tag: String, enabled: Boolean = true, modifier: Modifier = Modifier,
    icon: Glyph? = null, outline: Boolean = false, danger: Boolean = false, compact: Boolean = false, click: () -> Unit) {
    val c = botanical
    val fill = if (danger) c.error else if (outline) c.ink else c.primary
    val color = if (outline) fill else if (danger && !LocalFarmTheme.current.dark) Color.White else c.onPrimary
    val shape = RoundedCornerShape(14.dp)
    Row(modifier.heightIn(min = if (compact) 48.dp else 52.dp).testTag(tag)
        .then(if (enabled) Modifier else Modifier.graphicsLayer { alpha = .45f })
        .clip(shape).then(if (outline) Modifier.border(1.5.dp, fill, shape) else Modifier.background(fill))
        .clickable(enabled = enabled, role = Role.Button, onClick = click).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        icon?.Draw(20, color, line = true)
        Text(label, style = Type.action, color = color, textAlign = TextAlign.Center)
    }
}
