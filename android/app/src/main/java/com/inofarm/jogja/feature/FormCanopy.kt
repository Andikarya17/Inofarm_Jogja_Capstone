package com.inofarm.jogja.feature

import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import kotlinx.coroutines.delay
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*

/** True inside a Canopy form: [FinanceField] then draws its label above and uses the larger field shape. */
internal val LocalCanopyForm = compositionLocalOf { false }

/**
 * Manager form frame: a header, a scrolling body and a bar that stays above the keyboard.
 * The shell already applies the keyboard inset, so the bar rides on top of it.
 */
@Composable
internal fun FarmFormFrame(
    header: @Composable () -> Unit,
    bar: @Composable () -> Unit,
    scroll: androidx.compose.foundation.ScrollState? = null,
    /** The form's current errors. Simpan never stays silent: the first one shows above the bar (QA 28 Nov 2026). */
    errors: Map<String, String> = emptyMap(),
    /** Error keys (or key prefixes) in on-screen order, so the bar names the topmost problem, not the last checked. */
    order: List<String> = emptyList(),
    /**
     * Names one draft (for example "activity-<id>"). Ubah on the summary then returns to where the form was left instead
     * of its top (UI audit 28 Nov 2026, U5). A new draft has a new key and starts at the top.
     */
    scrollKey: String? = null,
    fixedHeader: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val focus = remember { FirstErrorFocus() }
    val remembered = scrollKey?.let { FormScrollMemory.of(it) } ?: 0
    val own = rememberScrollState(remembered)
    if (scrollKey != null && scroll == null) DisposableEffect(scrollKey) { onDispose { FormScrollMemory.keep(scrollKey, own.value) } }
    CompositionLocalProvider(LocalCanopyForm provides true, LocalFirstErrorFocus provides focus) {
        Column(Modifier.fillMaxSize()) {
            fixedHeader?.invoke()
            Column(Modifier.weight(1f).verticalScroll(scroll ?: own).padding(vertical = FarmSpace.Medium),
                verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                header()
                content()
            }
            FarmFormProblems(errors, order)
            bar()
        }
    }
}

/** Where each open draft's form was scrolled to, for the life of the process; a handful of entries at most. */
internal object FormScrollMemory {
    private val positions = java.util.LinkedHashMap<String, Int>()
    @Synchronized fun of(key: String): Int = positions[key] ?: 0
    @Synchronized fun keep(key: String, value: Int) {
        positions.remove(key); positions[key] = value
        while (positions.size > 12) positions.remove(positions.keys.first())
    }
}

/**
 * The first field that shows an error brings itself into view. Fields compose top to bottom, so within one save
 * attempt the first to claim is the topmost; the others skip until the window has passed.
 */
internal class FirstErrorFocus {
    private var claimedAt = 0L
    /** Grows when the "Belum bisa disimpan" bar is tapped; every field with an error tries again and the topmost wins. */
    var requests by androidx.compose.runtime.mutableIntStateOf(0)
        private set
    fun claim(): Boolean {
        val now = System.currentTimeMillis()
        if (now - claimedAt < 600) return false
        claimedAt = now; return true
    }
    fun request() { claimedAt = 0L; requests++ }
}

/**
 * Brings this element into view when it shows the first error of a save attempt, or when the error bar is tapped.
 * Fields, chip groups and card groups use it, so the jump lands on whatever control carries the problem.
 */
@Composable
internal fun Modifier.farmErrorAnchor(error: String?): Modifier {
    val focus = LocalFirstErrorFocus.current ?: return this
    val view = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    LaunchedEffect(error, focus.requests) { if (error != null && focus.claim()) view.bringIntoView() }
    return this.bringIntoViewRequester(view)
}
internal val LocalFirstErrorFocus = compositionLocalOf<FirstErrorFocus?> { null }

/** The errors in on-screen order: keys matching an earlier entry of [order] (exact or as a "prefix.") come first. */
internal fun orderedErrors(errors: Map<String, String>, order: List<String>): List<String> {
    fun rank(key: String) = order.indexOfFirst { key == it || key.startsWith("$it.") }.let { if (it < 0) order.size else it }
    return errors.entries.filter { it.value.isNotBlank() }.sortedBy { rank(it.key) }.map { it.value }.distinct()
}

/**
 * "Belum bisa disimpan" with the topmost reason, always visible above Batal / Simpan. It slides in instead of
 * appearing, carries a warning icon, and a tap scrolls back to the field (UI audit 28 Nov 2026, U2).
 */
@Composable
internal fun FarmFormProblems(errors: Map<String, String>, order: List<String> = emptyList()) {
    val messages = orderedErrors(errors, order)
    // The last text stays while the bar leaves, so it does not empty before it has slid away.
    var shown by remember { mutableStateOf(messages) }
    if (messages.isNotEmpty()) shown = messages
    val focus = LocalFirstErrorFocus.current
    androidx.compose.animation.AnimatedVisibility(messages.isNotEmpty(),
        enter = androidx.compose.animation.expandVertically(tween(FarmMotion.State, easing = FarmMotion.EmphasizedDecelerate)) + fadeIn(tween(FarmMotion.State)),
        exit = androidx.compose.animation.shrinkVertically(tween(FarmMotion.Press)) + fadeOut(tween(FarmMotion.Press))) {
        val first = shown.firstOrNull() ?: return@AnimatedVisibility
        val more = shown.size - 1
        Surface(Modifier.fullBleed(FarmSpace.Page).testTag("form-problems")
            .then(if (focus != null) Modifier.problemTap { focus.request() } else Modifier),
            color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer) {
            Row(Modifier.padding(horizontal = FarmSpace.Page, vertical = FarmSpace.Small).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                FarmControlIcon(FarmIcon.AlertTriangle, null)
                Column(Modifier.weight(1f)) {
                    Text("Belum bisa disimpan: $first", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                        maxLines = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) 3 else Int.MAX_VALUE,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    // At large fonts the bar keeps to the reason alone, so it does not cover the form it points into (U8).
                    if (androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.3f)
                        Text(if (more > 0) "$more isian lain juga perlu diperbaiki · ketuk untuk melihat" else "Ketuk untuk melihat isiannya",
                            style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

private fun Modifier.problemTap(onClick: () -> Unit): Modifier =
    this.clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Lihat isian yang perlu diperbaiki", onClick = onClick)

/**
 * Close, title and draft state. Worker forms close by saving the draft. Manager forms have no draft: they pass
 * [showDraftStatus] false, a [closeLabel] of "Batal", and [step] 1 so the two steps (Isi data, Ringkasan) show.
 */
@Composable
internal fun FarmFormHeader(title: String, saved: Boolean, statusTag: String, closeTag: String, onClose: () -> Unit, enabled: Boolean = true,
                            showDraftStatus: Boolean = true, closeLabel: String = "Simpan draf dan kembali", step: Int? = null) {
    if (LocalBotanicalWorker.current) {
        com.inofarm.jogja.core.design.BotanicalFormTop(title, closeTag, closeLabel, enabled, onClose)
        if (showDraftStatus) FarmDraftStatus(saved, Modifier.padding(start = 56.dp).testTag(statusTag))
        step?.let { FarmEntrySteps(it) }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
            IconButton(onClick = onClose, enabled = enabled, modifier = Modifier.testTag(closeTag)) {
                FarmControlIcon(FarmIcon.Close, closeLabel)
            }
            Column(Modifier.weight(1f)) {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(letterSpacing = (-0.2).sp), fontWeight = FontWeight.Bold)
                if (showDraftStatus) FarmDraftStatus(saved, Modifier.testTag(statusTag))
            }
        }
        step?.let { FarmEntrySteps(it) }
    }
}

/** The two steps of a manager entry: fill in, then the summary that saves. TalkBack reads the step as one sentence. */
@Composable
internal fun FarmEntrySteps(step: Int) {
    if (LocalBotanicalWorker.current) {
        com.inofarm.jogja.core.design.BotanicalSteps(step, Modifier.padding(bottom = FarmSpace.Small))
        return
    }
    val names = listOf("Isi data", "Ringkasan")
    // Mockup `.steps`: 20 px from the screen edge (the page already pads 16) and 38 px from the labels to the next card,
    // 12 of which the form column already adds (user edit on the canvas, 29 Nov 2026).
    Box(Modifier.fillMaxWidth().padding(start = FarmSpace.Tiny, end = FarmSpace.Tiny, top = FarmSpace.Tiny, bottom = 26.dp)
        .semantics { contentDescription = "Langkah $step dari 2, ${names[step - 1].lowercase()}" }) {
        FarmStepIndicator(step, names.mapIndexed { index, name -> "${index + 1} · $name" })
    }
}

/**
 * "Batal" for a manager entry: closes at once when nothing changed, otherwise asks first. Back does the same.
 * Returns the action for the close button and the bar's Batal.
 */
@Composable
internal fun rememberEntryCancel(busy: Boolean, hasChanges: () -> Boolean, onCancel: () -> Unit): () -> Unit {
    var asking by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val request = { if (hasChanges()) asking = true else onCancel() }
    androidx.activity.compose.BackHandler(enabled = !busy) { request() }
    if (asking) FarmDiscardDialog(onDiscard = { asking = false; onCancel() }, onKeep = { asking = false })
    return request
}

internal const val DISCARD_TITLE = "Buang isian ini?"
internal const val DISCARD_TEXT = "Isian yang belum disimpan akan hilang. Catatan yang sudah tersimpan tidak berubah."

/** Asked before a manager entry with changes is thrown away. */
@Composable
internal fun FarmDiscardDialog(onDiscard: () -> Unit, onKeep: () -> Unit) {
    if (com.inofarm.jogja.core.design.LocalBotanicalUi.current) {
        com.inofarm.jogja.core.design.BotanicalDialog(DISCARD_TITLE, DISCARD_TEXT, "Buang", "Lanjut mengisi", onDiscard, onKeep,
            tag = "entry-discard", confirmTag = "entry-discard-confirm", dismissTag = "entry-discard-keep")
        return
    }
    // Mockup Umpan: an amber tile, the question 20/700, the consequence, then "Lanjut mengisi" and a soft red "Buang" side by side.
    // The words stay as decided by the user (29 Nov 2026).
    androidx.compose.ui.window.Dialog(onDismissRequest = onKeep) {
        Surface(Modifier.fillMaxWidth().semantics { paneTitle = "Buang isian ini?" }, shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                FarmIconTile(FarmIcon.AlertTriangle, tone = FarmTone.Amber)
                Text("Buang isian ini?", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp), fontWeight = FontWeight.Bold)
                Text("Isian ini belum disimpan dan akan dibuang. Catatan yang sudah tersimpan tidak berubah.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 21.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onKeep, Modifier.weight(1f).heightIn(min = 48.dp).testTag("entry-discard-keep"), shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline), contentPadding = PaddingValues(horizontal = 10.dp)) {
                        Text("Lanjut mengisi", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                    }
                    Button(onDiscard, Modifier.weight(1f).heightIn(min = 48.dp).testTag("entry-discard-confirm"), shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.error)) {
                        Text("Buang", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** Forest strip with the greenhouse and planting the form is for; [age] sits on the right when known, or an [action] such as "Ganti GH". */
@Composable
internal fun FarmContextStrip(greenhouse: String, planting: String?, age: String?, icon: FarmIcon = FarmIcon.Greenhouse,
                              action: (@Composable () -> Unit)? = null) {
    if (com.inofarm.jogja.core.design.LocalBotanicalUi.current) {
        com.inofarm.jogja.core.design.BotanicalScope(greenhouse, listOfNotNull(planting, age).joinToString(" · ").ifBlank { null },
            icon.botanical() ?: com.inofarm.jogja.core.design.BotanicalIcon.Gh, end = action)
        return
    }
    // In dark mode the page itself is forest, so the strip lifts one step and gains an edge to stay a canopy (U8, P1-9).
    val dark = LocalFarmTheme.current.dark
    MaterialTheme(colorScheme = ForestScheme, typography = MaterialTheme.typography) {
        val shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
        Surface(if (dark) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().background(FarmStripBrush, shape), shape = shape,
            color = if (dark) FarmColors.ForestContainer else androidx.compose.ui.graphics.Color.Transparent, contentColor = ForestScheme.onBackground,
            border = if (dark) BorderStroke(1.dp, ForestScheme.outlineVariant) else null) {
            // At large fonts the action moves under the text, which otherwise shrank to a word per line (U8).
            val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
            Column(Modifier.padding(horizontal = 14.dp, vertical = FarmSpace.Medium), verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium), verticalAlignment = Alignment.CenterVertically) {
                    // Sage at 16% on the gradient, the mockup `.ctx .tile`.
                    Box(Modifier.size(36.dp).background(FarmColors.Sage.copy(alpha = 0.16f), androidx.compose.foundation.shape.RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center) {
                        CompositionLocalProvider(LocalContentColor provides FarmColors.Sage) { Box(Modifier.size(18.dp)) { FarmControlIcon(icon, null) } }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(greenhouse, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, lineHeight = 20.sp), fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        planting?.let { Text(it, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = ForestScheme.onSurfaceVariant,
                            maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
                    }
                    age?.let { Text(it, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold) }
                    if (!large) action?.invoke()
                }
                if (large) action?.invoke()
            }
        }
    }
}

/** The strip's own action, such as "Ganti GH": a quiet sage pill on the gradient (mockup `.ctx a`). */
@Composable
internal fun FarmStripAction(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Surface(onClick, modifier.heightIn(min = 44.dp), enabled = enabled, shape = androidx.compose.foundation.shape.RoundedCornerShape(11.dp),
        color = FarmColors.Sage.copy(alpha = 0.14f), contentColor = FarmColors.Sage) {
        Box(Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp), fontWeight = FontWeight.SemiBold)
        }
    }
}

/**
 * A form group as a card (mockup `.sec`). The edge is the section's [status]: brand when complete, error when something
 * needs fixing, none while untouched; the header says the same in words, after an optional [icon] tile in [tone].
 * [idleLabel] ("Wajib", "Opsional", "Belum diisi") shows while untouched; without it an untouched header shows no word.
 */
@Composable
internal fun FarmFormSection(
    title: String,
    status: FormSectionStatus = FormSectionStatus.Idle,
    icon: FarmIcon? = null,
    tone: FarmTone = FarmTone.Neutral,
    idleLabel: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (com.inofarm.jogja.core.design.LocalBotanicalUi.current) {
        com.inofarm.jogja.core.design.BotanicalFormCard(invalid = status == FormSectionStatus.Problem) {
            if (LocalBotanicalWorker.current) {
                FarmFormSectionHeader(title, status, icon, tone, idleLabel, trailing)
            } else {
            val (bg, ink) = farmToneColors(tone)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    val glyph = icon?.botanical()
                    if (glyph != null) com.inofarm.jogja.core.design.BotanicalCardHead(title, glyph, bg, ink, idleLabel.takeIf { it == "Wajib" })
                    else Text(title, Modifier.semantics { heading() }, style = com.inofarm.jogja.core.design.BotanicalType.cardTitle)
                }
                trailing?.invoke()
            }
            }
            content()
        }
        return
    }
    val colors = MaterialTheme.colorScheme
    val edge = when (status) {
        FormSectionStatus.Complete -> BorderStroke(1.5.dp, colors.primary)
        FormSectionStatus.Problem -> BorderStroke(1.5.dp, colors.error)
        FormSectionStatus.Idle -> farmCardEdge()
    }
    // Opening an optional part (penyemprotan, nutrisi tambahan, a second line) grows the card instead of jumping (U6 M7).
    Surface(Modifier.farmCardShadow().fillMaxWidth().animateContentSize(tween(FarmMotion.State, easing = FarmMotion.EmphasizedDecelerate)), shape = FarmShape.Card, color = colors.surface, border = edge) {
        Column(Modifier.padding(start = FarmSpace.Large, end = FarmSpace.Large, top = 14.dp, bottom = FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            FarmFormSectionHeader(title, status, icon, tone, idleLabel, trailing)
            content()
        }
    }
}

@Composable
private fun FarmFormSectionHeader(title: String, status: FormSectionStatus, icon: FarmIcon?, tone: FarmTone, idleLabel: String?,
                                  trailing: (@Composable () -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val label = if (status == FormSectionStatus.Idle) idleLabel else sectionStatusLabel(status, idleLabel.orEmpty())
    val word: (@Composable () -> Unit)? = label?.let { text -> {
        val color = when (status) {
            FormSectionStatus.Complete -> colors.primary
            FormSectionStatus.Problem -> colors.error
            FormSectionStatus.Idle -> colors.onSurfaceVariant
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (status == FormSectionStatus.Complete) Box(Modifier.size(15.dp)) {
                CompositionLocalProvider(LocalContentColor provides color) { FarmControlIcon(FarmIcon.Check, null) }
            }
            Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = color)
        }
    } }
    // TalkBack reads the title and its state as one heading, for example "Pengukuran, Lengkap".
    val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    Column(Modifier.semantics(mergeDescendants = true) { heading() }, verticalArrangement = Arrangement.spacedBy(FarmSpace.Tiny)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            icon?.let { FarmIconTile(it, tone = tone, size = 36.dp, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)) }
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.5.sp, lineHeight = 21.sp), fontWeight = FontWeight.Bold)
            if (!large) word?.invoke()
            trailing?.invoke()
        }
        if (large) word?.invoke()
    }
}

/**
 * Sticky bar: draft on the left, the main action on the right. Tags follow the form, for example expense-save-draft.
 * While [busy], the form stays on screen and the main button carries the status in place, the way the Masuk button does.
 */
@Composable
internal fun FarmFormBar(
    saveTag: String, onSave: () -> Unit, mainTag: String, mainLabel: String, onMain: () -> Unit,
    enabled: Boolean = true, mainIcon: Boolean = false, saveLabel: String = "Simpan draf",
    mainEnabled: Boolean = enabled, showSave: Boolean = true,
    busy: Boolean = false, busyLabel: String = "Menyimpan…",
    /** A running total shown at the left of the bar, as in the harvest and sale forms (mockup `.bar`). */
    total: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val dark = com.inofarm.jogja.core.design.LocalFarmTheme.current.dark
    val workerBotanical = com.inofarm.jogja.core.design.LocalBotanicalWorker.current
    val buttonShape = androidx.compose.foundation.shape.RoundedCornerShape(if (workerBotanical) 14.dp else 16.dp)
    // A local save usually ends within a frame or two; the status only appears when it does not.
    var showBusy by remember { mutableStateOf(false) }
    // At large font sizes the status word needs the whole button, so the indicator and some padding give way to it.
    val largeFont = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    LaunchedEffect(busy) {
        if (busy) { delay(FarmMotion.BusyReveal); showBusy = true } else showBusy = false
    }
    // Light: a soft upward shadow and no rule (mockup `0 -6px 18px rgba(20,43,35,.08)`); dark keeps the rule, where a shadow does not read.
    val lift = if (dark) Modifier else Modifier.farmShadow(androidx.compose.ui.graphics.RectangleShape,
        listOf(com.inofarm.jogja.core.design.FarmShadowLayer((-6).dp, 18.dp, 0.08f)), colors.surface)
    Surface(Modifier.fullBleed(FarmSpace.Page).then(lift), color = colors.surface) {
        Column {
        if (dark || workerBotanical) HorizontalDivider(color = colors.outlineVariant)
        // Both buttons take the taller one's height, so a label that wraps at large font sizes does not leave them uneven.
        Row(Modifier.padding(start = FarmSpace.Page, end = FarmSpace.Page, top = FarmSpace.Medium, bottom = if (workerBotanical) FarmSpace.Medium else 18.dp).height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            total?.let { Box(Modifier.weight(1f)) { it() } }
            if (showSave) OutlinedButton(onClick = onSave, enabled = enabled && !busy, shape = buttonShape,
                border = BorderStroke(if (workerBotanical) 1.5.dp else 1.dp, if (workerBotanical) colors.onSurface else colors.outline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                // At large font sizes "Simpan sebagai draf" needs three lines and the narrower padding, or a word breaks mid-way.
                contentPadding = if (workerBotanical || largeFont) PaddingValues(horizontal = FarmSpace.Small, vertical = FarmSpace.Small)
                    else ButtonDefaults.ContentPadding,
                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 52.dp).testTag(saveTag)) {
                Text(saveLabel, maxLines = if (workerBotanical) Int.MAX_VALUE else 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp), fontWeight = FontWeight.SemiBold)
            }
            Button(onClick = onMain, enabled = mainEnabled && !busy, shape = buttonShape,
                // The working button keeps its filled colour, so it reads as in progress, not as unavailable.
                colors = if (showBusy) ButtonDefaults.buttonColors(disabledContainerColor = colors.primary, disabledContentColor = colors.onPrimary)
                    else ButtonDefaults.buttonColors(),
                contentPadding = if (largeFont) PaddingValues(horizontal = FarmSpace.Medium, vertical = FarmSpace.Small) else ButtonDefaults.ContentPadding,
                modifier = Modifier.weight(if (showSave && !largeFont) 1.4f else 1f).fillMaxHeight().heightIn(min = 52.dp).testTag(mainTag)) {
                AnimatedContent(showBusy, transitionSpec = { fadeIn(tween(FarmMotion.LoginFeedback)) togetherWith fadeOut(tween(FarmMotion.LoginFeedback)) },
                    label = "Status simpan") { working ->
                    Row(Modifier.semantics { if (working) liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                        if (working && !largeFont) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
                        else if (!working && mainIcon) FarmControlIcon(FarmIcon.Check, null)
                        // A third line at large font sizes keeps "Simpan dan selesai" whole; anything longer ends in "…", never cut off.
                        Text(if (working) busyLabel else mainLabel, maxLines = if (workerBotanical) Int.MAX_VALUE else if (largeFont) 3 else 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        }
    }
}

/** The shell and the wizard pad the page horizontally; the sticky bar cancels that padding so it meets the screen edges. */
internal fun Modifier.fullBleed(inset: androidx.compose.ui.unit.Dp): Modifier = layout { measurable, constraints ->
    val extra = inset.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + extra, maxWidth = constraints.maxWidth + extra))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}

/** [fullBleed] for pages outside this package that take their inset from the shell. */
internal object ShellBleed { fun Modifier.bleed(inset: androidx.compose.ui.unit.Dp): Modifier = fullBleed(inset) }

/** "Kamis, 12 Nov 2026" for a valid ISO date, otherwise the text as it is. */
internal fun dayText(date: String): String =
    runCatching { dateLabel(java.time.LocalDate.parse(date.trim())) }.getOrDefault(date)

/** "Kamis, 12 Nov 2026 · 21:13 WIB" for a valid date, otherwise the typed values as they are. */
internal fun whenLabel(date: String, time: String): String {
    val day = runCatching { java.time.LocalDate.parse(date.trim()) }.getOrNull()
    return if (day != null && time.isNotBlank()) "${dateLabel(day)} · ${time.trim().take(5)} WIB" else "$date $time".trim().ifBlank { "Waktu belum diisi" }
}

/**
 * The step before the final save. Workers see "Periksa" with Ubah isian / Kirim. Managers get [summary]: step 2 of 2,
 * "Ringkasan", and Ubah / Simpan, the second tap of Simpan that the form's own Simpan led to.
 */
@Composable
internal fun FarmReviewFrame(
    title: String, subtitle: String, icon: FarmIcon, busy: Boolean, queueTag: String, backTag: String,
    onBack: () -> Unit, onQueue: () -> Unit, mainLabel: String = "Simpan",
    hint: String = "Pastikan isinya benar. Setelah disimpan, catatan dikirim saat ada koneksi.",
    summary: Boolean = false,
    summaryHint: String = "Periksa sekali lagi, lalu Simpan.",
    /** The context strip's two lines when they differ from title and subtitle (mockup RingkasanForm: "GH1 · date" / "Satu isian, 4 bagian"). */
    strip: Pair<String, String>? = null,
    rawContent: @Composable ColumnScope.() -> Unit,
) {
    // The manager's summary reads like a receipt: label left, value right; the main figure stays large (U5).
    val content: @Composable ColumnScope.() -> Unit = if (!summary) rawContent else ({
        CompositionLocalProvider(com.inofarm.jogja.core.design.LocalFarmFactsInline provides true) { rawContent() }
    })
    val worker = LocalBotanicalWorker.current
    FarmFormFrame(
        fixedHeader = if (worker) ({
            com.inofarm.jogja.core.design.BotanicalFormTop("Periksa $title", "$backTag-close", "Ubah isian", !busy, onBack)
        }) else null,
        header = {
            if (worker) {
                FarmEntrySteps(2)
            } else if (summary) {
                FarmPageTitle("Ringkasan $title", summaryHint.takeIf { strip == null })
                FarmEntrySteps(2)
            } else {
                FarmPageTitle("Periksa $title", hint)
            }
            if (strip != null) FarmContextStrip(strip.first, strip.second, null, icon)
            else FarmContextStrip(title.replaceFirstChar { it.uppercase() }, subtitle, null, icon)
            if (worker) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        bar = { FarmFormBar(backTag, onBack, queueTag, mainLabel, onQueue, enabled = !busy, mainIcon = true, saveLabel = if (summary) "Ubah" else "Ubah isian",
            busy = busy, busyLabel = if (mainLabel.startsWith("Kirim")) "Mengirim…" else "Menyimpan…") },
        content = content
    )
}

/** Event time as one readable line with "Ubah", which opens the date and time fields. Measurement and harvest forms use it. */
@Composable
internal fun FarmWhenCard(date: String, time: String, editTag: String, forceOpen: Boolean, fields: @Composable ColumnScope.() -> Unit) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val shown = open || forceOpen
    val line = whenLabel(date, time)
    Column(Modifier.fillMaxWidth().animateContentSize(androidx.compose.animation.core.tween(190)), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            FarmIconTile(FarmIcon.Schedule, tone = FarmTone.Neutral)
            Column(Modifier.weight(1f)) {
                Text("Waktu kejadian", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(line, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            TextButton(onClick = { open = !open }, modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag(editTag)) {
                Text(if (shown) "Tutup" else "Ubah")
            }
        }
        if (shown) fields()
    }
}

/**
 * Two fields side by side; they stack once the font is large enough that half a row no longer fits a value, or when the
 * row is narrower than [minPairWidth] (a date with a picker icon needs more room than a short number).
 */
@Composable
internal fun FarmFieldPair(first: @Composable () -> Unit, second: @Composable () -> Unit, minPairWidth: androidx.compose.ui.unit.Dp = 0.dp) {
    val largeFont = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (largeFont || maxWidth < minPairWidth) {
            Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) { first(); second() }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                Box(Modifier.weight(1f)) { first() }
                Box(Modifier.weight(1f)) { second() }
            }
        }
    }
}

/** One repeated detail (a material, a grade) as a bordered card with a red delete icon at the right of the first row. */
@Composable
internal fun FarmDetailCard(deleteLabel: String, onDelete: () -> Unit, deleteTag: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = FarmShape.Tile, color = colors.surfaceVariant.copy(alpha = 0.35f), border = BorderStroke(1.dp, colors.outlineVariant)) {
        Box {
            Column(Modifier.padding(FarmSpace.Medium).padding(end = 40.dp), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) { content() }
            IconButton(onClick = onDelete, modifier = Modifier.align(Alignment.TopEnd).then(if (deleteTag != null) Modifier.testTag(deleteTag) else Modifier)) {
                androidx.compose.runtime.CompositionLocalProvider(LocalContentColor provides colors.error) { FarmControlIcon(FarmIcon.Trash, deleteLabel) }
            }
        }
    }
}

/** Reference and age notes at the end of a form: the info tone, no border. */
@Composable
internal fun FarmInfoCard(content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = FarmShape.Tile, color = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer) {
        Column(Modifier.padding(FarmSpace.Medium), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

/**
 * One bar per step with its label centred under it (mockup `.steps`): bars up to [step] fill in brand, the rest stay
 * divider; the current label is bold ink, the others muted.
 */
@Composable
internal fun FarmStepIndicator(step: Int, labels: List<String>) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        labels.forEachIndexed { index, label ->
            val number = index + 1
            // The bar fills from the start when a step is reached and empties toward it on Kembali.
            val fill by androidx.compose.animation.core.animateFloatAsState(if (number <= step) 1f else 0f,
                tween(FarmMotion.Depth, easing = FarmMotion.EmphasizedDecelerate), label = "Batang langkah")
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val bar = androidx.compose.foundation.shape.RoundedCornerShape(3.dp)
                Box(Modifier.fillMaxWidth().height(5.dp).background(colors.outlineVariant, bar)) {
                    Box(Modifier.fillMaxWidth(fill).height(5.dp).background(colors.primary, bar))
                }
                Text(label, style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp),
                    fontWeight = if (number == step) FontWeight.Bold else FontWeight.Medium,
                    color = if (number == step) colors.onSurface else colors.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

/** Account role as two cards. The container is an inert tagged node and each card is "$tag-option-$id", like the chips. */
@Composable
internal fun FarmRoleCards(selected: String, roles: Map<String, String>, tag: String, onSelect: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val about = mapOf(
        "worker" to "Mencatat kegiatan dan panen di semua greenhouse aktif.",
        "manager" to "Mengelola semua greenhouse, akun, dan keuangan.",
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Peran", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Box(Modifier.size(1.dp).testTag(tag))
        val cards: @Composable (Modifier) -> Unit = { modifier ->
            roles.forEach { (id, name) ->
                val on = id == selected
                Surface(modifier.testTag("$tag-option-$id").selectable(on, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = { onSelect(id) }),
                    shape = FarmShape.Tile, color = if (on) colors.primaryContainer else colors.surface,
                    contentColor = if (on) colors.onPrimaryContainer else colors.onSurface,
                    border = BorderStroke(if (on) 2.dp else 1.dp, if (on) colors.primary else colors.outlineVariant)) {
                    Column(Modifier.padding(FarmSpace.Medium), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        about[id]?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
        if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) { cards(Modifier.fillMaxWidth()) }
        else Row(Modifier.selectableGroup().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) { cards(Modifier.weight(1f).fillMaxHeight()) }
    }
}

/**
 * Two (or more) choices as cards side by side (mockup FormBiaya `role=radiogroup`): the chosen one soft with a brand edge,
 * the others on cream; each card has a title and a muted line. Tags follow [com.inofarm.jogja.core.design.FarmChoiceChips]:
 * the group is [tag], each card "$tag-option-$id".
 */
@Composable internal fun FarmRadioCards(label: String, selected: String?, options: List<Triple<String, String, String>>, tag: String,
                                        error: String? = null, onSelect: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = com.inofarm.jogja.core.design.LocalFarmTheme.current.dark
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().farmErrorAnchor(error), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(1.dp).testTag(tag))
        options.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup().semantics { contentDescription = label },
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { (id, title, sub) ->
                    val on = id == selected
                    Column(Modifier.weight(1f).fillMaxHeight().heightIn(min = FarmSpace.Touch).clip(shape)
                        .background(if (on) colors.surfaceVariant else if (dark) colors.background else com.inofarm.jogja.core.design.FarmColors.Background, shape)
                        .then(if (on) Modifier.border(1.5.dp, colors.primary, shape) else if (error != null) Modifier.border(1.dp, colors.error, shape) else Modifier)
                        .selectable(on, role = androidx.compose.ui.semantics.Role.RadioButton) { onSelect(id) }
                        .testTag("$tag-option-$id").padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp), fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold)
                        Text(sub, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), fontWeight = FontWeight.Medium, color = colors.onSurfaceVariant)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        error?.let { Text(it, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.bodySmall, color = colors.error) }
    }
}

/** A soft note with an info mark (mockup `.note.neu`, `.note.teal` with [tone] Info). */
@Composable internal fun FarmInfoNote(text: String, modifier: Modifier = Modifier, tone: FarmTone = FarmTone.Neutral) {
    if (com.inofarm.jogja.core.design.LocalBotanicalUi.current) {
        com.inofarm.jogja.core.design.BotanicalBanner(text, if (tone == FarmTone.Amber) com.inofarm.jogja.core.design.BannerTone.Warn
            else com.inofarm.jogja.core.design.BannerTone.Info, modifier)
        return
    }
    val (surface, ink) = if (tone == FarmTone.Neutral) MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurface else farmToneColors(tone)
    Row(modifier.fillMaxWidth().background(surface, androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
        .padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        androidx.compose.runtime.CompositionLocalProvider(LocalContentColor provides ink) {
            Box(Modifier.size(18.dp)) { com.inofarm.jogja.core.design.FarmControlIcon(com.inofarm.jogja.core.design.FarmIcon.AlertTriangle, null) }
            Text(text, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp), color = ink)
        }
    }
}

/** One part of an entry in the summary card: what it is, what was filled, and "Ubah" back to the form. */
internal data class SummaryPart(val icon: FarmIcon, val tone: FarmTone, val title: String, val lines: List<String>, val tag: String)

/** Mockup RingkasanForm: every part of the entry as one row in a single card, each with its own "Ubah". */
@Composable internal fun FarmSummaryCard(parts: List<SummaryPart>, onEdit: () -> Unit, editable: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().farmCardShadow(), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
        Column {
            parts.forEachIndexed { index, part ->
                if (index > 0) HorizontalDivider(color = colors.surfaceVariant)
                Row(Modifier.fillMaxWidth().testTag(part.tag).padding(start = 16.dp, end = 8.dp, top = 13.dp, bottom = 13.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FarmIconTile(part.icon, tone = part.tone, size = 36.dp, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(part.title, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold)
                        part.lines.filter { it.isNotBlank() }.forEach {
                            Text(it, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
                        }
                    }
                    if (editable) TextButton(onEdit, Modifier.heightIn(min = FarmSpace.Touch).semantics { contentDescription = "Ubah ${part.title}" }) {
                        Text("Ubah", style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp), fontWeight = FontWeight.SemiBold, color = colors.primary)
                    }
                }
            }
        }
    }
}
