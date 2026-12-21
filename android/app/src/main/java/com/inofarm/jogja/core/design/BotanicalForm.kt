package com.inofarm.jogja.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.inofarm.jogja.feature.FirstErrorFocus
import com.inofarm.jogja.feature.LocalFirstErrorFocus
import com.inofarm.jogja.feature.farmErrorAnchor
import com.inofarm.jogja.feature.fullBleed
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type

/** Lets shared Farm controls follow the Botanical styling of the screen that contains them. */
internal val LocalBotanicalUi = staticCompositionLocalOf { false }

/** Worker forms use the same kit while keeping their editor controls and wording. */
internal val LocalBotanicalWorker = staticCompositionLocalOf { false }

@Composable
internal fun WorkerBotanicalTheme(enabled: Boolean, content: @Composable () -> Unit) {
    if (enabled) BotanicalTheme {
        CompositionLocalProvider(LocalBotanicalWorker provides true, content = content)
    } else content()
}

/** Horizontal padding the shell already applies, so a full-width Botanical page can cancel it. */
internal val LocalShellInset = compositionLocalOf { 0.dp }

/** Applies the Botanical colours and typography in this scope when [enabled] is true. */
@Composable
internal fun BotanicalTheme(enabled: Boolean = true, content: @Composable () -> Unit) {
    val c = botanical
    val base = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    MaterialTheme(
        colorScheme = if (!enabled) base else base.copy(
            primary = c.primary, onPrimary = c.onPrimary, primaryContainer = c.pill, onPrimaryContainer = c.ink,
            secondary = c.muted, onSecondary = c.surface, secondaryContainer = c.variant, onSecondaryContainer = c.ink,
            tertiary = c.onSky, onTertiary = c.surface, tertiaryContainer = c.sky, onTertiaryContainer = c.onSky,
            background = c.background, onBackground = c.ink, surface = c.surface, onSurface = c.ink,
            surfaceVariant = c.variant, onSurfaceVariant = c.muted, surfaceContainerLowest = c.surface,
            surfaceContainerLow = c.surface, surfaceContainer = c.surface, surfaceContainerHigh = c.surface,
            surfaceContainerHighest = c.variant, outline = c.outline, outlineVariant = c.outline,
            error = c.error, onError = c.surface, errorContainer = c.errorContainer, onErrorContainer = c.error, scrim = c.scrim),
        typography = if (!enabled) type else type.copy(
            headlineLarge = Type.greeting, headlineMedium = Type.sheetTitle, headlineSmall = Type.page,
            titleLarge = Type.heading, titleMedium = Type.cardTitle, titleSmall = Type.action,
            bodyLarge = Type.body, bodyMedium = Type.banner, bodySmall = Type.note,
            labelLarge = Type.chip, labelMedium = Type.step, labelSmall = Type.caption),
        shapes = MaterialTheme.shapes,
    ) {
        CompositionLocalProvider(LocalBotanicalUi provides enabled,
            LocalContentColor provides if (enabled) c.ink else LocalContentColor.current, content = content)
    }
}

/** A text action: underlined, 44 high. */
@Composable
internal fun BotanicalLink(label: String, tag: String, modifier: Modifier = Modifier, color: Color = botanical.ink,
    icon: Glyph? = null, enabled: Boolean = true, click: () -> Unit) {
    Row(modifier.heightIn(min = if (LocalBotanicalWorker.current) FarmSpace.Touch else 44.dp).testTag(tag).then(if (enabled) Modifier else Modifier.graphicsLayer { alpha = .45f })
        .clip(RoundedCornerShape(8.dp)).clickable(enabled = enabled, role = Role.Button, onClick = click).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        icon?.Draw(18, color, line = true)
        Text(label, style = Type.action, color = color, textDecoration = TextDecoration.Underline)
    }
}

@Composable
internal fun BotanicalChip(label: String, tag: String, selected: Boolean, enabled: Boolean = true, detail: String? = null,
    modifier: Modifier = Modifier, invalid: Boolean = false, pick: () -> Unit) {
    val c = botanical
    val shape = RoundedCornerShape(14.dp)
    Column(modifier.sizeIn(minWidth = if (LocalBotanicalWorker.current) FarmSpace.Touch else 0.dp,
        minHeight = if (LocalBotanicalWorker.current) FarmSpace.Touch else 44.dp).clip(shape)
        .background(if (selected) c.sage else if (enabled) c.surface else Color.Transparent)
        .then(if (enabled || selected) Modifier.border(if (selected) 2.dp else 1.5.dp, if (selected) c.ink else if (invalid) c.error else c.outline, shape)
            else Modifier.dashedEdge(c.outline))
        .testTag(tag).selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = pick)
        .padding(horizontal = if (selected) 16.dp else 15.5.dp, vertical = 8.dp), verticalArrangement = Arrangement.Center) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selected && LocalBotanicalWorker.current) Glyph.Check.Draw(16)
            Text(label, style = Type.chip, fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (enabled) c.ink else c.muted)
        }
        if (detail != null) Text(detail, style = Type.chipDetail, color = c.muted)
    }
}

internal fun Modifier.dashedEdge(color: Color, radius: Dp = 14.dp, width: Dp = 1.5.dp): Modifier = drawBehind {
    val w = width.toPx()
    drawRoundRect(color, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(radius.toPx()),
        Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3 * w, 2 * w))))
}

/** Chips for one choice. Tags are "$tag-option-$id"; [tag] itself stays on an inert node, as in [FarmChoiceChips]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BotanicalChoices(label: String?, selected: String?, options: List<Pair<String, String>>, tag: String,
    optional: Boolean = false, error: String? = null, enabled: (String) -> Boolean = { true }, pick: (String) -> Unit) {
    val c = botanical
    Column(Modifier.fillMaxWidth().farmErrorAnchor(error), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) BotanicalLabel(label, optional)
        FlowRow(Modifier.testTag(tag), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (id, name) ->
                BotanicalChip(name, "$tag-option-$id", id == selected, enabled(id), invalid = error != null) { pick(id) }
            }
        }
        if (error != null) BotanicalError(error)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BotanicalLabel(label: String, optional: Boolean = false) {
    if (LocalBotanicalWorker.current && optional) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, style = Type.fieldLabel, color = botanical.ink)
            Text("opsional", style = Type.optional, color = botanical.muted)
        }
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = Type.fieldLabel, color = botanical.ink)
        if (optional) Text("opsional", style = Type.optional, color = botanical.muted)
    }
}

@Composable
internal fun BotanicalError(message: String) {
    Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Type.error, color = botanical.error)
}

@Composable
internal fun BotanicalHint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = Type.hint, color = botanical.muted)
}

@Composable
internal fun BotanicalTag(text: String, bg: Color = botanical.variant, ink: Color = botanical.muted, modifier: Modifier = Modifier) {
    Text(text, modifier.background(bg, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp), style = Type.tag, color = ink)
}

internal enum class BannerTone { Info, Warn, Bad, Ok }

@Composable
internal fun BotanicalBanner(text: String, tone: BannerTone, modifier: Modifier = Modifier, icon: Glyph? = null, title: String? = null,
    lead: String? = null, strong: String? = null,
    /** [text] continues [lead] without a space, as before a comma. */
    tight: Boolean = false,
    /** Plain words, a bold value and what follows, such as a password to hand over. */
    value: Triple<String, String, String>? = null) {
    val c = botanical
    val (bg, ink) = when (tone) {
        BannerTone.Info -> c.sky to c.onSky
        BannerTone.Warn -> c.honey to c.onHoney
        BannerTone.Bad -> c.errorContainer to c.error
        BannerTone.Ok -> c.successContainer to c.success
    }
    Row(modifier.fillMaxWidth().background(bg, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp)
        .semantics { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        (icon ?: when (tone) { BannerTone.Info -> Glyph.Info; BannerTone.Warn -> Glyph.Warn; BannerTone.Bad -> Glyph.Alert; BannerTone.Ok -> Glyph.Check })
            .Draw(20, ink, line = true)
        Column(Modifier.weight(1f)) {
            if (title != null) Text(title, style = Type.banner, fontWeight = FontWeight.Bold, color = ink)
            Text(buildAnnotatedString {
                value?.let { (before, bold, after) -> append(before); withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(bold) }; append(after) }
                if (lead != null) { withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(lead) }; if (!tight) append(' ') }
                append(text)
                if (strong != null) { append(' '); withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(strong) } }
            }, style = Type.banner, color = ink)
        }
    }
}

/** A form card (`.fcard`): 16 inside, parts 14 apart, red edge when something in it is wrong. */
@Composable
internal fun BotanicalFormCard(modifier: Modifier = Modifier, invalid: Boolean = false, gap: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(modifier.fillMaxWidth().botanicalShadow(shape).background(botanical.surface, shape)
        .border(1.5.dp, if (invalid) botanical.error else Color.Transparent, shape).padding(17.5.dp),
        verticalArrangement = Arrangement.spacedBy(gap), content = content)
}

/** Medal, title and an optional tag at the top of a form card. */
@Composable
internal fun BotanicalCardHead(title: String, icon: Glyph, bg: Color = botanical.sage, ink: Color = botanical.ink,
    tag: String? = null, detail: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BotanicalMedal(icon, bg, ink)
        Column(Modifier.weight(1f)) {
            Text(title, Modifier.semantics { heading() }, style = Type.cardTitle, color = botanical.ink)
            if (detail != null) Text(detail, style = Type.saleDetail, color = botanical.muted)
        }
        if (tag != null) BotanicalTag(tag)
    }
}

/** The dark strip that names what the form is for (`.ctx`). */
@Composable
internal fun BotanicalScope(title: String, detail: String?, icon: Glyph = Glyph.Gh, modifier: Modifier = Modifier,
    end: (@Composable () -> Unit)? = null) {
    val c = botanical
    Row(modifier.fillMaxWidth().background(c.primary, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        BotanicalMedal(icon, if (LocalFarmTheme.current.dark) Color.Black.copy(alpha = .12f) else Color.White.copy(alpha = .14f), c.onPrimary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Type.action, color = c.onPrimary)
            if (detail != null) Text(detail, style = Type.saleDetail, color = c.onPrimary)
        }
        end?.invoke()
    }
}

internal class KvRow(val label: String, val value: String, val tag: String? = null, val strong: Boolean = false)

/** Label left, value right, a hairline between rows (`.kv`). Stacks at large fonts. */
@Composable
internal fun BotanicalKv(rows: List<KvRow>, modifier: Modifier = Modifier, labelColor: Color = botanical.muted, labelMax: Dp = 170.dp) {
    val c = botanical
    val large = LocalDensity.current.fontScale > 1.4f
    Column(modifier.fillMaxWidth()) {
        rows.forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(color = c.outline)
            val box = Modifier.fillMaxWidth().then(if (row.tag == null) Modifier else Modifier.testTag(row.tag))
                .semantics(mergeDescendants = true) {}.padding(vertical = 9.dp)
            if (large) Column(box) {
                Text(row.label, style = Type.kv, color = labelColor)
                Text(row.value, style = Type.kvValue, color = c.ink)
            } else Row(box, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(row.label, Modifier.widthIn(max = labelMax), style = Type.kv, color = labelColor)
                Text(row.value, Modifier.weight(1f), style = if (row.strong) Type.cardTitle else Type.kvValue, color = c.ink, textAlign = TextAlign.End)
            }
        }
    }
}

/** Title row of a full-width manager form: X, title. */
@Composable
internal fun BotanicalFormTop(title: String, closeTag: String, closeLabel: String, enabled: Boolean, close: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val closeSize = if (LocalBotanicalWorker.current) Modifier.size(FarmSpace.Touch) else Modifier
        IconButton(close, closeSize.testTag(closeTag).semantics { contentDescription = closeLabel }, enabled = enabled) { Glyph.Close.Draw() }
        Box(Modifier.weight(1f)) {
            val headingText: @Composable () -> Unit = {
                Text(title, Modifier.semantics { heading() }, style = Type.page, color = botanical.ink)
            }
            if (LocalBotanicalWorker.current) headingText() else FontCap { headingText() }
        }
    }
}

@Composable
internal fun BotanicalSteps(step: Int, modifier: Modifier = Modifier) {
    val c = botanical
    val names = listOf("Isi data", if (LocalBotanicalWorker.current) "Periksa" else "Ringkasan")
    Row(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Langkah $step dari 2, ${names[step - 1].lowercase()}" },
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        names.forEachIndexed { index, label ->
            val on = index + 1 == step
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth().height(4.dp).background(if (on) c.ink else c.outline))
                Text("${index + 1} · $label", style = Type.step, color = if (on) c.ink else c.muted)
            }
        }
    }
}

internal const val FORM_HINT = "Simpan membuka Ringkasan dulu. Data belum tersimpan sebelum Anda menekan Simpan di sana."

internal data class WorkerFormActions(
    val onClose: () -> Unit,
    val backLabel: String,
    val backTag: String,
    val primaryLabel: String,
    val primaryTag: String,
    val draftSaved: Boolean? = null,
    val draftTag: String = "finance-draft-status",
    val closeLabel: String? = null,
)

internal fun workerReviewActions(onBack: () -> Unit, prefix: String = "finance") =
    WorkerFormActions(onBack, "Ubah isian", "$prefix-back", "Kirim", "$prefix-queue")

@Composable
internal fun WorkerCorrectionCard(reason: String, error: String?, tag: String, changed: (String) -> Unit) {
    BotanicalFormCard(invalid = error != null) {
        BotanicalCardHead("Alasan koreksi", Glyph.Pencil, tag = "Wajib")
        BotanicalField("Alasan koreksi", reason, changed, tag, error = error, singleLine = false)
    }
}

/**
 * A manager entry page: X and title, two steps, the scrolling body, a note and Batal/Simpan (step 1) or Ubah/Simpan
 * (step 2). [errors] puts the count on top; each field brings itself into view through [farmErrorAnchor].
 * [scrollKey] remembers where step 1 was left when Ringkasan opens.
 */
@Composable
internal fun BotanicalForm(
    title: String, step: Int, busy: Boolean, back: () -> Unit, save: () -> Unit, tag: String,
    hint: String = if (step == 1) FORM_HINT else "Simpan untuk menyimpan catatan ini. Ubah untuk kembali mengisi.",
    errors: Map<String, String> = emptyMap(), message: String? = null, scrollKey: String? = null,
    closeTag: String = "finance-close", backTag: String = if (step == 2) "finance-back" else "finance-cancel",
    saveTag: String = if (step == 2) "finance-queue" else "finance-review", saveLabel: String = "Simpan",
    backLabel: String = if (step == 2) "Ubah" else "Batal", errorTag: String = "form-problems",
    saveEnabled: Boolean = true, steps: Boolean = true, danger: Boolean = false, scroll: ScrollState? = null,
    /** True when [errors] may also hold format problems found while typing; the banner then waits for Simpan. */
    liveErrors: Boolean = false, top: Dp = 18.5.dp, workerActions: WorkerFormActions? = null,
    body: @Composable ColumnScope.() -> Unit,
) {
    val c = botanical
    val focus = remember { FirstErrorFocus() }
    val memory = com.inofarm.jogja.feature.FormScrollMemory
    val own = scroll ?: rememberScrollState(scrollKey?.let { memory.of(it) } ?: 0)
    if (scrollKey != null) DisposableEffect(scrollKey) { onDispose { memory.keep(scrollKey, own.value) } }
    var attempted by rememberSaveable(scrollKey) { mutableStateOf(false) }
    val problems = errors.values.filter { it.isNotBlank() }
    // At large fonts the note would take the room of two fields, so it scrolls with the form.
    val largeFont = LocalDensity.current.fontScale > 1.4f
    val density = LocalDensity.current
    val windowHeight = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height
    val scrollDraft = density.fontScale > 1.3f || with(density) { windowHeight.toDp() } < 700.dp
    val draftStatus: @Composable () -> Unit = {
        workerActions?.draftSaved?.let { saved ->
            Text(if (saved) "Draf tersimpan di perangkat." else "Perubahan belum selesai disimpan.",
                Modifier.testTag(workerActions.draftTag).semantics { liveRegion = LiveRegionMode.Polite },
                style = Type.hint, color = c.muted)
        }
    }
    // The banner sits above the fields, so a form left scrolled down would hide why the server refused.
    LaunchedEffect(message) { if (message != null && problems.isEmpty()) own.animateScrollTo(0) }
    CompositionLocalProvider(LocalFirstErrorFocus provides focus) {
        Column(Modifier.fullBleed(LocalShellInset.current).fillMaxSize().background(c.background).testTag(tag)) {
            BotanicalFormTop(title, closeTag,
                workerActions?.closeLabel ?: if (workerActions != null && step == 1) "Simpan draf dan kembali" else workerActions?.backLabel ?: backLabel,
                !busy, workerActions?.onClose ?: back)
            if (!scrollDraft && workerActions?.draftSaved != null) Box(Modifier.padding(start = 64.dp, end = 20.dp, bottom = 8.dp)) {
                draftStatus()
            }
            if (steps) BotanicalSteps(step, Modifier.padding(horizontal = 20.dp).padding(bottom = 6.dp))
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(own).padding(horizontal = 20.dp)
                .padding(top = top, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (scrollDraft) draftStatus()
                if (problems.isNotEmpty() && (attempted || !liveErrors)) BotanicalBanner("Periksa ${problems.size} isian yang ditandai merah.",
                    BannerTone.Bad, lead = "Belum bisa disimpan.", modifier = Modifier.hugScope().testTag(errorTag).clickable { focus.request() })
                message?.let { BotanicalBanner(it, BannerTone.Bad) }
                body()
                if (largeFont && hint.isNotBlank()) BotanicalHint(hint)
            }
            if (!largeFont && hint.isNotBlank()) BotanicalHint(hint, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 21.dp))
            BotanicalFormBar(if (busy) if (workerActions != null && step == 2) "Mengirim…" else "Menyimpan…"
                else workerActions?.primaryLabel ?: saveLabel, workerActions?.primaryTag ?: saveTag,
                workerActions?.backLabel ?: backLabel, workerActions?.backTag ?: backTag,
                busy, saveEnabled, step == 2, danger, back, worker = workerActions != null) {
                attempted = true; save()
                // A problem already marked while typing does not change on Simpan, so every field is asked again.
                focus.request()
            }
        }
    }
}

/** The problem banner sits 2.5 higher and 8 (not 12) above the dark strip. */
private fun Modifier.hugScope(): Modifier = layout { item, limits ->
    val placed = item.measure(limits)
    layout(placed.width, placed.height - 6.5.dp.roundToPx()) { placed.place(0, -2.5.dp.roundToPx()) }
}

@Composable
internal fun BotanicalFormBar(saveLabel: String, saveTag: String, backLabel: String, backTag: String, busy: Boolean,
    saveEnabled: Boolean = true, check: Boolean = false, danger: Boolean = false, back: () -> Unit,
    worker: Boolean = false, save: () -> Unit) {
    val expand = if (worker) Modifier.fillMaxHeight() else Modifier
    val fontScale = LocalDensity.current.fontScale
    val horizontal = when {
        worker && fontScale > 1.75f -> 2.dp
        worker && fontScale > 1.3f -> 8.dp
        else -> 18.dp
    }
    BotanicalBottom(equalHeight = worker) {
        BotanicalButton(backLabel, backTag, !busy, Modifier.weight(1f).then(expand), outline = true,
            horizontalPadding = horizontal, click = back)
        BotanicalButton(saveLabel, saveTag, !busy && saveEnabled, Modifier.weight(if (worker) 1.4f else 1.305f).then(expand),
            icon = if (check && !busy) Glyph.Check else null, danger = danger, horizontalPadding = horizontal, click = save)
    }
}

/** Centre dialog (`.dialog`): medal, serif question, text, then two buttons. */
@Composable
internal fun BotanicalDialog(title: String, text: String?, confirm: String, dismissLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit,
    tag: String = "botanical-dialog", confirmTag: String = "dialog-confirm", dismissTag: String = "dialog-dismiss",
    icon: Glyph = Glyph.Warn, bg: Color = botanical.honey, ink: Color = botanical.onHoney, danger: Boolean = true, busy: Boolean = false,
    confirmEnabled: Boolean = true, content: (@Composable ColumnScope.() -> Unit)? = null) {
    Dialog({ if (!busy) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        EdgeToEdgeDialogWindow()
        BotanicalDialogOverlay(title, text, confirm, dismissLabel, onConfirm, onDismiss, tag, confirmTag, dismissTag, icon, bg, ink, danger, busy, confirmEnabled, content)
    }
}

@Composable
internal fun BotanicalDialogOverlay(title: String, text: String?, confirm: String, dismissLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit,
    tag: String = "botanical-dialog", confirmTag: String = "dialog-confirm", dismissTag: String = "dialog-dismiss",
    icon: Glyph = Glyph.Warn, bg: Color = botanical.honey, ink: Color = botanical.onHoney, danger: Boolean = true, busy: Boolean = false,
    confirmEnabled: Boolean = true, content: (@Composable ColumnScope.() -> Unit)? = null) {
    val c = botanical
    Box(Modifier.fillMaxSize().background(c.scrim), contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().clickable(interactionSource = null, indication = null, enabled = !busy, onClick = onDismiss))
        Column(Modifier.safeDrawingPadding().imePadding().padding(24.dp).widthIn(max = 420.dp).fillMaxWidth().testTag(tag).semantics { paneTitle = title }
            .background(c.surface, RoundedCornerShape(28.dp)).verticalScroll(rememberScrollState()).padding(22.dp)) {
            BotanicalMedal(icon, bg, ink)
            Spacer(Modifier.height(12.dp))
            Text(title, Modifier.semantics { heading() }, style = Type.page, color = c.ink)
            if (text != null) { Spacer(Modifier.height(8.dp)); Text(text, style = Type.body, color = c.muted) }
            content?.let { Spacer(Modifier.height(14.dp)); it() }
            Spacer(Modifier.height(18.dp))
            val buttons: @Composable (Modifier) -> Unit = { m ->
                BotanicalButton(dismissLabel, dismissTag, !busy, m, outline = true, compact = true, click = onDismiss)
                BotanicalButton(confirm, confirmTag, !busy && confirmEnabled, m, danger = danger, compact = true, click = onConfirm)
            }
            if (LocalDensity.current.fontScale > 1.4f) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { buttons(Modifier.fillMaxWidth()) }
            else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { buttons(Modifier.weight(1f)) }
        }
    }
}

/** Empty page state (`.empty`). */
@Composable
internal fun BotanicalEmpty(icon: Glyph, title: String, text: String, modifier: Modifier = Modifier, bg: Color = botanical.sage,
    ink: Color = botanical.ink, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).background(bg, RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) { icon.Draw(28, ink, line = true) }
        Spacer(Modifier.height(12.dp))
        Text(title, Modifier.semantics { heading() }, style = Type.cardTitle, color = botanical.ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(text, style = Type.banner, color = botanical.muted, textAlign = TextAlign.Center)
        action?.let { Spacer(Modifier.height(14.dp)); it() }
    }
}
