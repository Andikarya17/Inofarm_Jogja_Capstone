package com.inofarm.jogja.core.design

import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.clickable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONObject
import com.inofarm.jogja.feature.farmErrorAnchor
import kotlin.math.roundToInt

/** Colour roles for tiles and chips. Meaning is always written out; the colour only marks it. */
/** [Muted] is for a state that needs nothing from the reader (sent, cancelled): it recedes so the states that do stand out. */
/**
 * One colour per kind of record (mockup 29 Nov 2026): [Info] activities, measurements and checks; [Good] harvest,
 * greenhouses and cultivation; [Sales] sales, prices and buyers; [Neutral] costs, assets and reports; [Amber] the
 * Cacat condition and warnings; [Error] only errors and Batalkan.
 */
internal enum class FarmTone { Neutral, Good, Info, Amber, Error, Forest, Brand, Muted, Sales }

private val ForestTile = FarmColors.ForestSurface

/** Container to content for [tone]; pure so the mapping is tested without a composition. */
internal fun farmTonePair(tone: FarmTone, dark: Boolean): Pair<Color, Color> = when (tone) {
    FarmTone.Neutral -> if (dark) ForestScheme.secondaryContainer to ForestScheme.primary else FarmColors.Soft to FarmColors.Ink
    // Sage, not Soft: "Sesuai" must read differently from the neutral chips around it (UI audit 28 Nov 2026).
    FarmTone.Good -> if (dark) ForestScheme.primaryContainer to ForestScheme.primary else FarmColors.Sage to FarmColors.Brand
    FarmTone.Info -> if (dark) ForestScheme.tertiaryContainer to ForestScheme.onTertiaryContainer else FarmColors.InfoSurface to FarmColors.Info
    FarmTone.Amber -> if (dark) FarmColors.WarningSurfaceDark to ForestScheme.secondary else FarmColors.WarningSurface to FarmColors.Warning
    // The same pair the Keuangan sales panel already uses in both themes.
    FarmTone.Sales -> if (dark) FarmColors.WarningSurfaceDark to ForestScheme.secondary else FarmColors.SalesSurface to FarmColors.SalesInk
    FarmTone.Error -> if (dark) ForestScheme.errorContainer to ForestScheme.onErrorContainer else FarmColors.ErrorSurface to FarmColors.Error
    FarmTone.Forest -> ForestTile to FarmColors.Sage
    FarmTone.Brand -> if (dark) ForestScheme.primary to ForestScheme.onPrimary else FarmColors.Brand to Color.White
    FarmTone.Muted -> if (dark) ForestScheme.surfaceVariant to ForestScheme.onSurfaceVariant else FarmColors.Soft to FarmColors.Muted
}

@Composable internal fun farmToneColors(tone: FarmTone): Pair<Color, Color> = if (LocalBotanicalUi.current) botanical.run { when (tone) {
    FarmTone.Neutral, FarmTone.Muted -> variant to (if (tone == FarmTone.Muted) muted else ink)
    FarmTone.Good -> sage to ink
    FarmTone.Info -> sky to onSky
    FarmTone.Amber, FarmTone.Sales -> honey to onHoney
    FarmTone.Error -> errorContainer to error
    FarmTone.Forest, FarmTone.Brand -> primary to onPrimary
} } else farmTonePair(tone, LocalFarmTheme.current.dark)

/** Press scales the element with a spring; hover lifts it 2 dp. Both stop on their own when the pointer leaves. */
@Composable internal fun Modifier.farmPressable(
    interaction: MutableInteractionSource,
    scale: Float = FarmMotion.PressScaleCard,
    shape: Shape = FarmShape.Card
): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val factor by animateFloatAsState(if (pressed) scale else 1f, FarmMotion.pressSpring(), label = "Tekan")
    val lift by animateDpAsState(if (hovered) 2.dp else 0.dp, tween(FarmMotion.State), label = "Angkat")
    return this.hoverable(interaction).shadow(lift, shape, clip = false)
        .graphicsLayer { scaleX = factor; scaleY = factor }
}

/** A calmer spring for sliding pills so the label never turns light before the pill arrives. */
private fun <T> pillSpring() = androidx.compose.animation.core.spring<T>(
    dampingRatio = 0.9f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow)

private val playedEntrances = HashSet<Any>()

/** Fade and rise 12 dp once per process; items past the sixth appear at once. */
@Composable internal fun Modifier.farmStaggerEntrance(index: Int, key: Any = index, step: Int = FarmMotion.Stagger): Modifier {
    val immediate = index > 5 || key in playedEntrances
    val progress = remember { Animatable(if (immediate) 1f else 0f) }
    LaunchedEffect(Unit) {
        playedEntrances.add(key)
        if (progress.value < 1f) {
            // The wait follows the system animation scale, so with animations off every item appears at once.
            val scale = coroutineContext[androidx.compose.ui.MotionDurationScale]?.scaleFactor ?: 1f
            delay((index * step * scale).toLong())
            progress.animateTo(1f, tween(FarmMotion.Entrance))
        }
    }
    return graphicsLayer {
        alpha = progress.value
        translationY = 12.dp.toPx() * (1f - progress.value)
    }
}

/** A list item that fades in when it arrives, slides when its neighbours change and leaves faster than it came. */
internal fun Modifier.farmListItem(scope: androidx.compose.foundation.lazy.LazyItemScope): Modifier = with(scope) {
    this@farmListItem.animateItem(fadeInSpec = tween(FarmMotion.State), fadeOutSpec = tween(FarmMotion.Press))
}

/**
 * True once [busy] has lasted [FarmMotion.BusyReveal], so a quick answer never flashes a loading indicator.
 * Callers fade the indicator in with [FarmMotion.LoginFeedback].
 */
@Composable internal fun rememberBusyReveal(busy: Boolean): Boolean {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(busy) {
        if (busy) { delay(FarmMotion.BusyReveal); shown = true } else shown = false
    }
    return shown && busy
}

/** A loading line that only appears once the work has lasted [FarmMotion.BusyReveal], then fades in. Add it while busy. */
@Composable internal fun FarmBusyReveal(content: @Composable ColumnScope.() -> Unit) {
    val shown = rememberBusyReveal(true)
    androidx.compose.animation.AnimatedVisibility(shown, enter = androidx.compose.animation.fadeIn(tween(FarmMotion.LoginFeedback)),
        exit = androidx.compose.animation.fadeOut(tween(FarmMotion.Press))) {
        Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small), content = content)
    }
}

/** Stem with three leaf pairs in sage; decorative, so it carries no semantics. [shift] is the parallax offset in px. */
@Composable internal fun FarmLeafMotif(modifier: Modifier = Modifier, shift: Float = 0f, alpha: Float = 0.28f) {
    val color = FarmColors.Sage.copy(alpha = alpha)
    Canvas(modifier) {
        val u = size.minDimension / 100f
        val stroke = Stroke(1.8f * u)
        val base = Offset(size.width - 18 * u, size.height + shift)
        val stem = Path().apply {
            moveTo(base.x, base.y)
            cubicTo(base.x - 6 * u, base.y - 40 * u, base.x + 6 * u, base.y - 80 * u, base.x - 2 * u, base.y - 120 * u)
        }
        drawPath(stem, color, style = stroke)
        for ((i, dy) in listOf(30f, 62f, 94f).withIndex()) {
            val side = if (i % 2 == 0) -1f else 1f
            val sx = base.x + side * 1 * u
            val sy = base.y - dy * u
            val leaf = Path().apply {
                moveTo(sx, sy)
                quadraticTo(sx + side * 24 * u, sy - 6 * u, sx + side * 34 * u, sy - 26 * u)
                quadraticTo(sx + side * 8 * u, sy - 24 * u, sx, sy)
            }
            drawPath(leaf, color, style = stroke)
        }
    }
}

@Composable internal fun FarmIconTile(
    icon: FarmIcon, modifier: Modifier = Modifier, tone: FarmTone = FarmTone.Neutral,
    size: androidx.compose.ui.unit.Dp = 44.dp, description: String? = null, shape: Shape = FarmShape.Tile
) {
    val (container, content) = farmToneColors(tone)
    Box(modifier.size(size).background(container, shape), contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides content) { FarmControlIcon(icon, description) }
    }
}

@Composable internal fun FarmStatusChip(text: String, modifier: Modifier = Modifier, tone: FarmTone = FarmTone.Neutral) {
    val (container, content) = farmToneColors(tone)
    Text(text, modifier.background(container, FarmShape.Chip).padding(horizontal = 8.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = content)
}

/**
 * Forest surface with the leaf motif in a corner. Content is drawn with the forest colour scheme in both themes.
 * [motif] false for cards that hold a chart or a column of figures: the leaves scale with the card and would run over the data.
 */
@Composable internal fun FarmHeroCard(
    modifier: Modifier = Modifier, motifShift: Float = 0f, motifAlpha: Float = 0.28f, motif: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val dark = LocalFarmTheme.current.dark
    MaterialTheme(colorScheme = ForestScheme, typography = MaterialTheme.typography) {
        // Light: brand into forest at 150° with a soft drop shadow (mockup `.hero`). Dark: the raised forest tile with an edge.
        val surface = if (dark) modifier.fillMaxWidth()
            else modifier.fillMaxWidth().farmShadow(FarmShape.Hero, FarmHeroShadow, ForestScheme.background).background(FarmHeroBrush, FarmShape.Hero)
        Surface(surface, shape = FarmShape.Hero,
            color = if (dark) ForestTile else Color.Transparent, contentColor = ForestScheme.onBackground,
            border = if (dark) BorderStroke(1.dp, ForestScheme.outlineVariant) else null) {
            Box {
                // The leaves keep to the outer corner, so their strokes never run through figures or buttons (UI audit 28 Nov 2026).
                if (motif) Box(Modifier.matchParentSize(), contentAlignment = Alignment.BottomEnd) {
                    FarmLeafMotif(Modifier.fillMaxHeight().fillMaxWidth(0.34f), shift = motifShift, alpha = motifAlpha * 0.8f)
                }
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium), content = content)
            }
        }
    }
}

@Composable internal fun FarmQuickAction(
    icon: FarmIcon, label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    badge: Int? = null, badgeNote: String = "", enabled: Boolean = true, tone: FarmTone = FarmTone.Neutral
) {
    val interaction = remember { MutableInteractionSource() }
    val described = if (badge != null && badge > 0) "$label, ${badgeText(badge)} $badgeNote".trim() else label
    Column(
        modifier.farmPressable(interaction, FarmMotion.PressScaleCard, FarmShape.Card)
            .clip(FarmShape.Card).clickable(interaction, androidx.compose.material3.ripple(), enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = described }
            .heightIn(min = FarmSpace.Touch).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box {
            FarmIconTile(icon, tone = tone, size = 56.dp, shape = RoundedCornerShapeLarge)
            if (badge != null && badge > 0) {
                Text(badgeText(badge), Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-4).dp)
                    .background(FarmColors.Warning, FarmShape.Chip).padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp, lineHeight = 16.sp), textAlign = TextAlign.Center, maxLines = 2,
            overflow = TextOverflow.Ellipsis, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Shortcut tiles: 56 px with an 18 px corner (mockup Beranda). */
private val RoundedCornerShapeLarge = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)

/** Scrollable tab row; the selected pill slides between tabs. Tags are "$tagPrefix$id". */
/**
 * Tonal segmented control. By default tabs hug their labels and the row scrolls; with [equalWidth] the tabs split the
 * width into equal columns (for two or three short choices such as a theme or a filter) and labels may wrap.
 */
@Composable internal fun FarmSegmentedTabs(
    tabs: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit,
    modifier: Modifier = Modifier, tagPrefix: String = "hub-section-", equalWidth: Boolean = false,
    /** Separate pills on the page instead of one tonal track: cream when idle, brand when chosen (mockup greenhouse sections). */
    separate: Boolean = false,
    /** One cream track lifted off the page (mockup `.seg`), instead of the tonal track. */
    lifted: Boolean = false,
) {
    if (LocalBotanicalUi.current && tabs.size <= 4) {
        Box(modifier) { BotanicalSegments(tabs.map { it.second }, tabs.indexOfFirst { it.first == selected }, tags = tabs.map { tagPrefix + it.first }) { onSelect(tabs[it].first) } }
        return
    }
    val colors = MaterialTheme.colorScheme
    val positions = remember { mutableStateMapOf<String, Triple<Int, Int, Int>>() }
    val target = positions[selected]
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(target != null) { if (target != null) settled = true }
    val x by animateIntAsState(target?.first ?: 0, if (settled) pillSpring() else snap(), label = "Pill x")
    val w by animateIntAsState(target?.second ?: 0, if (settled) pillSpring() else snap(), label = "Pill lebar")
    val scroll = rememberScrollState()
    val margin = with(LocalDensity.current) { 16.dp.roundToPx() }
    LaunchedEffect(selected, target) { if (!equalWidth && target != null) scroll.animateScrollTo((target.first - margin).coerceAtLeast(0)) }
    val track = if (separate) Color.Transparent else if (lifted) colors.surface else colors.secondaryContainer
    val density = LocalDensity.current
    val pill = androidx.compose.foundation.shape.RoundedCornerShape(if (separate) 13.dp else 14.dp)
    Box(modifier.fillMaxWidth().then(if (lifted) Modifier.farmShadow(androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            listOf(FarmShadowLayer(1.dp, 2.dp, 0.06f)), colors.surface) else Modifier)
        .background(track, androidx.compose.foundation.shape.RoundedCornerShape(if (lifted) 16.dp else 18.dp))
        .drawWithContent {
            drawContent()
            if (!equalWidth && scroll.canScrollForward) {
                val edge = 24.dp.toPx()
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, track), startX = size.width - edge, endX = size.width),
                    topLeft = Offset(size.width - edge, 0f), size = androidx.compose.ui.geometry.Size(edge, size.height))
            }
        }.then(if (equalWidth) Modifier else Modifier.horizontalScroll(scroll)).padding(if (separate) 0.dp else 4.dp)) {
        if (target != null) Box(Modifier.offset { IntOffset(x, 0) }.width(with(density) { w.toDp() })
            .height(if (equalWidth) with(density) { target.third.toDp() } else FarmSpace.Touch)
            .background(colors.primary, pill))
        Row(Modifier.then(if (equalWidth) Modifier.fillMaxWidth().height(IntrinsicSize.Min) else Modifier).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(if (separate) 8.dp else 2.dp)) {
            tabs.forEach { (id, label) ->
                val on = id == selected
                val text by animateColorAsState(if (on) colors.onPrimary else if (separate || lifted) colors.onSurface else colors.onSecondaryContainer, tween(FarmMotion.State), label = "Teks tab")
                Box(Modifier.then(if (equalWidth) Modifier.weight(1f).fillMaxHeight() else Modifier)
                    .then(if (separate && !on) Modifier.background(colors.surface, pill) else Modifier).heightIn(min = FarmSpace.Touch)
                    .onGloballyPositioned {
                        positions[id] = Triple(it.positionInParent().x.roundToInt(), it.size.width, it.size.height)
                    }.selectable(on, onClick = { onSelect(id) }, role = Role.Tab)
                    .padding(horizontal = if (lifted) 4.dp else if (equalWidth) 8.dp else 14.dp, vertical = if (equalWidth) 4.dp else 0.dp)
                    .testTag("$tagPrefix$id"), contentAlignment = Alignment.Center) {
                    Text(label, style = if (separate || lifted) MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp) else MaterialTheme.typography.labelLarge,
                        fontWeight = if (on || separate) FontWeight.SemiBold else FontWeight.Medium,
                        color = text, maxLines = if (equalWidth) 2 else 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}

/**
 * Same signature as the dropdown `Choice`. [tag] marks a 1 dp inert node so tests that tap the container first
 * do nothing; each chip is tagged "$tag-option-$id".
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable internal fun FarmChoiceChips(
    label: String, selected: String?, options: List<JSONObject>, tag: String,
    loading: Boolean = false, scroll: Boolean = false, warningId: String? = null,
    /** Shown under the chips; unselected chips get an error outline so the group itself reads as the problem. */
    error: String? = null,
    /** False when the chips explain themselves (mockup Cek catatan status pills): the label is then read by TalkBack only. */
    showLabel: Boolean = true, onSelect: (String) -> Unit
) {
    if (LocalBotanicalUi.current && !scroll) {
        BotanicalChoices(label.takeIf { showLabel }?.removeSuffix("(opsional)")?.trim(), selected,
            options.map { it.getString("id") to it.optString("choice_label").ifBlank { it.getString("name") } }, tag,
            label.endsWith("(opsional)"), error, { !loading }, onSelect)
        return
    }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().farmErrorAnchor(error), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val canopyForm = com.inofarm.jogja.feature.LocalCanopyForm.current
        if (showLabel) Text(label, style = MaterialTheme.typography.labelLarge, color = if (canopyForm) colors.onSurface else colors.onSurfaceVariant,
            fontWeight = if (canopyForm) FontWeight.SemiBold else null)
        Box(Modifier.size(1.dp).testTag(tag))
        val chips: @Composable () -> Unit = {
            options.forEach { option ->
                val id = option.getString("id")
                val on = id == selected
                val name = option.optString("choice_label").ifBlank { option.getString("name") }
                // Mockup `.pill`: soft fill when idle, brand with a check when chosen; an outline only to mark an error.
                val container by animateColorAsState(if (on) (if (id == warningId) FarmColors.Warning else colors.primary) else colors.surfaceVariant,
                    tween(FarmMotion.State), label = "Chip")
                val content by animateColorAsState(if (on) (if (id == warningId) Color.White else colors.onPrimary) else colors.onSurface,
                    tween(FarmMotion.State), label = "Teks chip")
                // A sideways row brings the chosen chip into view, e.g. when a page opens on a kind past the edge.
                val reveal = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
                if (scroll) LaunchedEffect(on) { if (on) runCatching { reveal.bringIntoView() } }
                Surface(
                    Modifier.bringIntoViewRequester(reveal).heightIn(min = FarmSpace.Touch).testTag("$tag-option-$id")
                        .selectable(on, enabled = !loading, role = Role.RadioButton, onClick = { onSelect(id) }),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(13.dp),
                    color = container,
                    contentColor = content,
                    border = if (error != null && !on) BorderStroke(1.dp, colors.error) else null
                ) {
                    Row(Modifier.padding(horizontal = if (on) 14.dp else 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (on) Box(Modifier.size(16.dp)) { FarmControlIcon(FarmIcon.Check, null) }
                        Text(name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        if (scroll) Row(Modifier.selectableGroup().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
        else FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
        error?.let { Text(it, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.bodySmall, color = colors.error) }
    }
}

/**
 * Manager bar: four tabs around a raised Catat button. Tab tags are finance-tab-0..3 and the button is
 * finance-record-fab; the button sits outside the selectable group.
 */
/** Which item a dock slot holds; null is the gap under the Catat button, always in the middle. */
internal fun dockItemAt(slot: Int, itemCount: Int): Int? = when {
    slot == itemCount / 2 -> null
    slot < itemCount / 2 -> slot
    else -> slot - 1
}

@Composable internal fun FarmDockNavigation(
    selected: Int, items: List<Pair<String, Int>>, onSelect: (Int) -> Unit,
    onRecord: () -> Unit, recordEnabled: Boolean, modifier: Modifier = Modifier
) {
    require(items.size == 2 || items.size == 4)
    val bar = FarmColors.ForestContainer
    val pill = FarmColors.ForestPill
    val positions = remember { mutableStateMapOf<Int, Pair<Int, Int>>() }
    val target = positions[selected]
    var dockSettled by remember { mutableStateOf(false) }
    LaunchedEffect(target != null) { if (target != null) dockSettled = true }
    val x by animateIntAsState(target?.first ?: 0, if (dockSettled) pillSpring() else snap(), label = "Pill dock")
    val density = LocalDensity.current
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
    Box(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(top = 26.dp)) {
        Surface(Modifier.fillMaxWidth(), shape = FarmShape.Dock, color = bar, contentColor = ForestScheme.onSurface, shadowElevation = FarmDepth.Navigation) {
            Box(Modifier.heightIn(min = 72.dp)) {
                if (target != null) Box(Modifier.offset { IntOffset(x, 0) }.width(with(density) { target.second.toDp() })
                    .height(72.dp).padding(vertical = 8.dp, horizontal = 4.dp).background(pill, FarmShape.Control))
                Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    for (slot in 0..items.size) {
                        val index = dockItemAt(slot, items.size)
                        if (index == null) { Spacer(Modifier.weight(1f)); continue }
                        val on = index == selected
                        val color by animateColorAsState(if (on) Color.White else FarmColors.Sage.copy(alpha = 0.78f), tween(FarmMotion.State), label = "Ikon dock")
                        Column(Modifier.weight(1f).heightIn(min = 72.dp).onGloballyPositioned {
                            positions[index] = it.positionInParent().x.roundToInt() to it.size.width
                        }.selectable(on, onClick = { onSelect(index) }, role = Role.Tab).testTag("finance-tab-$index").padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            val scale by animateFloatAsState(if (on) 1.08f else 1f, FarmMotion.pressSpring(), label = "Skala ikon")
                            CompositionLocalProvider(LocalContentColor provides color) {
                                Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale }) { FarmNavigationIcon(items[index].second) }
                            }
                            CompositionLocalProvider(LocalDensity provides Density(density.density, minOf(density.fontScale, 1.3f))) {
                                Text(items[index].first, style = MaterialTheme.typography.labelSmall, color = color,
                                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, textAlign = TextAlign.Center,
                                    maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
        val interaction = remember { MutableInteractionSource() }
        Column(Modifier.align(Alignment.TopCenter).offset(y = (-26).dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(66.dp).background(bar, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                Box(Modifier.size(56.dp).farmPressable(interaction, FarmMotion.PressScaleButton, androidx.compose.foundation.shape.CircleShape)
                    .background(if (recordEnabled) FarmColors.Sage else FarmColors.Sage.copy(alpha = 0.4f), androidx.compose.foundation.shape.CircleShape)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .clickable(interaction, androidx.compose.material3.ripple(color = FarmColors.Ink), enabled = recordEnabled, role = Role.Button, onClick = onRecord)
                    .semantics { contentDescription = "Catat" }.testTag("finance-record-fab"), contentAlignment = Alignment.Center) {
                    CompositionLocalProvider(LocalContentColor provides FarmColors.Ink) { FarmControlIcon(FarmIcon.Add, null) }
                }
            }
            CompositionLocalProvider(LocalDensity provides Density(density.density, minOf(density.fontScale, 1.3f))) {
                Text("Catat", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                    color = FarmColors.Sage.copy(alpha = if (recordEnabled) 1f else 0.5f))
            }
        }
    }
    }
}

/**
 * Full-screen dialog drawn edge to edge like the activity: the window no longer fits the system bars, the bars are
 * transparent and their icons follow the in-app theme. Content must apply its own insets (e.g. `safeDrawingPadding`).
 */
@Composable internal fun FarmFullScreenDialog(onDismissRequest: () -> Unit, content: @Composable () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismissRequest, properties = androidx.compose.ui.window.DialogProperties(
        usePlatformDefaultWidth = false, dismissOnBackPress = false, decorFitsSystemWindows = false)) {
        EdgeToEdgeDialogWindow()
        content()
    }
}

/** Draws the dialog this is called in edge to edge, so its scrim also covers the status and navigation bars. */
@Composable internal fun EdgeToEdgeDialogWindow() {
    val view = androidx.compose.ui.platform.LocalView.current
    val dark = LocalFarmTheme.current.dark
    val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
    if (window != null) SideEffect {
        window.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        @Suppress("DEPRECATION") window.statusBarColor = android.graphics.Color.TRANSPARENT
        @Suppress("DEPRECATION") window.navigationBarColor = android.graphics.Color.TRANSPARENT
        window.isNavigationBarContrastEnforced = false
        window.setDimAmount(0f)
        androidx.core.view.WindowCompat.getInsetsController(window, view).run {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}

/**
 * An empty or blocked state that says why and offers the one action that fills it (UI audit 28 Nov 2026): an icon
 * tile, a title, one sentence and up to two actions. No illustration, no emoji. [tone] Amber marks a state that blocks
 * the task (for example a sale with no harvest to sell); Good marks a finished inbox.
 */
@Composable internal fun FarmEmptyState(
    icon: FarmIcon, title: String, body: String, modifier: Modifier = Modifier, tone: FarmTone = FarmTone.Neutral,
    action: Pair<String, () -> Unit>? = null, secondary: Pair<String, () -> Unit>? = null, actionTag: String? = null
) {
    if (LocalBotanicalUi.current) {
        val (bg, ink) = farmToneColors(if (tone == FarmTone.Neutral) FarmTone.Good else tone)
        BotanicalEmpty(icon.botanical() ?: BotanicalIcon.Info, title, body, modifier, bg, ink, if (action == null && secondary == null) null else ({
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                action?.let { (label, click) -> BotanicalButton(label, actionTag ?: "empty-action", compact = true, click = click) }
                secondary?.let { (label, click) -> BotanicalLink(label, "empty-secondary", click = click) }
            }
        }))
        return
    }
    // Mockup Keadaan: no card, a large tile (88, radius 28) in the kind's tone, title 18/700, the main action as a small
    // button and the secondary one as a link under it.
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = false) {}.padding(horizontal = 16.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // A finished inbox earns one small settle of its tick; other empty states stay still.
        val settle = remember { Animatable(if (tone == FarmTone.Good) 0.8f else 1f) }
        LaunchedEffect(tone) { if (tone == FarmTone.Good) settle.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)) }
        FarmIconTile(icon, Modifier.graphicsLayer { scaleX = settle.value; scaleY = settle.value }, tone = if (tone == FarmTone.Neutral) FarmTone.Good else tone,
            size = 88.dp, shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp))
        Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 21.sp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center)
        action?.let { (label, onClick) ->
            Button(onClick, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp), modifier = Modifier.padding(top = 6.dp).heightIn(min = FarmSpace.Touch)
                .then(if (actionTag != null) Modifier.testTag(actionTag) else Modifier)) { Text(label, fontWeight = FontWeight.Bold) }
        }
        secondary?.let { (label, onClick) ->
            TextButton(onClick, Modifier.heightIn(min = FarmSpace.Touch)) { Text(label, fontWeight = FontWeight.SemiBold) }
        }
    }
}
