package com.inofarm.jogja.feature.farmseason

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.FarmControlIcon
import com.inofarm.jogja.core.design.FarmFormat
import com.inofarm.jogja.core.design.FarmIcon
import com.inofarm.jogja.core.design.FarmShape
import com.inofarm.jogja.core.design.FarmSheetHeading
import com.inofarm.jogja.core.design.FarmSpace
import com.inofarm.jogja.core.design.FarmTone
import com.inofarm.jogja.core.design.farmToneColors
import com.inofarm.jogja.feature.FarmDiscardDialog
import com.inofarm.jogja.feature.FarmInfoNote
import com.inofarm.jogja.feature.FinanceDateField
import com.inofarm.jogja.feature.FinanceField
import com.inofarm.jogja.feature.Notice
import java.time.LocalDate

/**
 * A sheet that cannot be swiped or backed away while [busy], so a running save is never orphaned. A swipe or Back with
 * unsaved changes asks "Buang isian ini?" first when [changed] says so.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LockedSheet(busy: Boolean, changed: () -> Boolean, onDismiss: () -> Unit, tag: String, content: @Composable ColumnScope.(cancel: () -> Unit) -> Unit) {
    val nowBusy by rememberUpdatedState(busy)
    val nowChanged by rememberUpdatedState(changed)
    var asking by remember { mutableStateOf(false) }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { value ->
        when {
            value != SheetValue.Hidden -> true
            nowBusy -> false
            nowChanged() -> { asking = true; false }
            else -> true
        }
    })
    val cancel = { if (!busy) { if (changed()) asking = true else onDismiss() } }
    if (asking) FarmDiscardDialog(onDiscard = { asking = false; onDismiss() }, onKeep = { asking = false })
    // Back is ours, not the sheet's: the sheet's own Back hides it first and only then asks, which would leave a running
    // save on an invisible sheet. Here Back does nothing while busy and asks before throwing changes away.
    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }, sheetState = state, containerColor = MaterialTheme.colorScheme.surface,
        shape = FarmShape.Sheet, contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal) },
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false)) {
        androidx.activity.compose.BackHandler { cancel() }
        Column(Modifier.fillMaxWidth().imePadding().testTag(tag).padding(horizontal = FarmSpace.Page).padding(bottom = FarmSpace.Large)) {
            content(cancel)
        }
    }
}

/** Batal beside the main action, 1 : 1.4 as in every Canopy sheet. */
@Composable
private fun SheetButtons(cancelTag: String, confirmTag: String, confirm: String, busyLabel: String, busy: Boolean, enabled: Boolean = true,
                         onCancel: () -> Unit, onConfirm: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(top = FarmSpace.Medium), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onCancel, Modifier.weight(1f).heightIn(min = 52.dp).testTag(cancelTag), enabled = !busy,
            shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, colors.outline)) {
            // Dimmed while busy, so the locked Batal does not look tappable.
            Text("Batal", fontWeight = FontWeight.SemiBold, color = if (busy) colors.onSurface.copy(alpha = 0.38f) else colors.onSurface)
        }
        Button(onConfirm, Modifier.weight(1.4f).heightIn(min = 52.dp).testTag(confirmTag).semantics { if (busy) contentDescription = busyLabel },
            enabled = !busy && enabled, shape = RoundedCornerShape(16.dp)) {
            Text(if (busy) busyLabel else confirm, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * Ubah musim: name, start date and notes, checked by the same rules as Buat musim. [removable] are the greenhouses that
 * have not started sowing; each can be taken out of the season here ([onRemove] asks first). Simpan waits for the server;
 * the caller closes the sheet on success.
 */
@Composable
internal fun EditFarmSeasonSheet(
    season: FarmSeason,
    seasons: List<FarmSeason>,
    removable: List<FarmSeasonMember>,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (name: String, start: LocalDate, notes: String?) -> Unit,
    onRemove: (FarmSeasonMember) -> Unit,
) {
    var name by rememberSaveable(season.id) { mutableStateOf(season.name) }
    var start by rememberSaveable(season.id) { mutableStateOf(season.startDate.toString()) }
    var notes by rememberSaveable(season.id) { mutableStateOf(season.notes.orEmpty()) }
    var problems by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val changed = { name != season.name || start != season.startDate.toString() || notes.trim() != season.notes.orEmpty().trim() }
    LockedSheet(busy, changed, onDismiss, "farm-season-edit-sheet") { cancel ->
        FarmSheetHeading("Ubah musim", cancel, enabled = !busy, closeTag = "farm-season-edit-close")
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = FarmSpace.Small, bottom = FarmSpace.Small),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            FinanceField("Nama musim", name, { name = it; problems = problems - "name" }, "farm-season-edit-name", problems["name"],
                hint = "Nama tidak boleh sama dengan musim lain.", enabled = !busy)
            FinanceDateField("Tanggal mulai", start, { start = it; problems = problems - "start" }, "farm-season-edit-start", problems["start"],
                hint = "Musim diurutkan menurut tanggal ini di Keuangan, grafik dan Excel.", enabled = !busy)
            FinanceField("Catatan musim (opsional)", notes, { notes = it }, "farm-season-edit-notes", singleLine = false, enabled = !busy)
            if (removable.isNotEmpty()) {
                Text("Greenhouse belum semai", Modifier.padding(top = FarmSpace.Small).semantics { heading() },
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Greenhouse yang belum punya catatan bisa dikeluarkan dari musim ini.", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                removable.forEach { member ->
                    Row(Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch), verticalAlignment = Alignment.CenterVertically) {
                        Text(member.greenhouseName, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold)
                        TextButton({ onRemove(member) }, Modifier.heightIn(min = FarmSpace.Touch).testTag("farm-season-remove-${member.greenhouseId}"), enabled = !busy,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                            Text("Keluarkan", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            error?.let { Notice(it, true) }
        }
        SheetButtons("farm-season-edit-cancel", "farm-season-edit-save", "Simpan", "Menyimpan…", busy, onCancel = cancel) {
            val found = buildMap {
                FarmSeasonRules.nameError(name, seasons, season.id)?.let { put("name", it) }
                FarmSeasonRules.startError(start)?.let { put("start", it) }
            }
            problems = found
            if (found.isEmpty()) {
                if (!changed()) onDismiss() else onSave(name.trim(), LocalDate.parse(start.trim()), notes.trim().ifEmpty { null })
            }
        }
    }
}

/** "Keluarkan GH3 dari Musim Akhir 2026?" The server's refusal (the greenhouse already has records) stays in the dialog. */
@Composable
internal fun RemoveMemberDialog(seasonName: String, greenhouseName: String, busy: Boolean, error: String?, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("farm-season-remove-dialog"),
        title = { Text("Keluarkan $greenhouseName dari $seasonName?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                Text("Greenhouse ini tidak lagi ikut musim dan pekerja tidak bisa mencatat di sana sampai dimasukkan ke musim lagi.")
                error?.let { Notice(it, true) }
            }
        },
        confirmButton = {
            Button(onConfirm, Modifier.heightIn(min = FarmSpace.Touch).testTag("farm-season-remove-confirm"), enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.error)) {
                Text(if (busy) "Mengeluarkan…" else "Keluarkan", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onDismiss, Modifier.heightIn(min = FarmSpace.Touch).testTag("farm-season-remove-cancel"), enabled = !busy) { Text("Batal") } })
}

/** "GH1, GH2 dan GH3". */
internal fun joinNames(names: List<String>): String = when (names.size) {
    0 -> ""
    1 -> names[0]
    else -> names.dropLast(1).joinToString(", ") + " dan " + names.last()
}

/**
 * Tutup musim (mockup TutupMusim): every greenhouse whose harvest is not marked finished, every greenhouse with fruit
 * left unsold and the running periods that end. The warnings never block: the manager may close at any time.
 */
@Composable
internal fun CloseFarmSeasonDialog(
    seasonName: String,
    check: CloseCheck,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onConfirm: (notes: String?) -> Unit,
) {
    var notes by rememberSaveable { mutableStateOf("") }
    LockedSheet(busy, { notes.isNotBlank() }, onDismiss, "farm-season-close-sheet") { cancel ->
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = FarmSpace.Small),
            verticalArrangement = Arrangement.spacedBy(FarmSpace.Large)) {
            Text("Tutup $seasonName?", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp), fontWeight = FontWeight.Bold)
            val clean = check.unfinished.isEmpty() && check.unsold.isEmpty()
            Text(if (clean) "Semua panen sudah ditandai selesai dan tidak ada buah yang tersisa." else "Musim tetap bisa ditutup. Periksa dulu hal di bawah ini.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 21.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (check.unfinished.isNotEmpty()) WarningList("Panen belum ditandai selesai", check.unfinished.map { (gh, groups) -> "$gh · $groups kelompok" },
                Modifier.testTag("farm-season-close-unfinished"))
            if (check.unsold.isNotEmpty()) WarningList("Buah belum terjual", check.unsold.map { (gh, kg) -> "$gh · ${FarmFormat.kg(kg.toPlainString())}" },
                Modifier.testTag("farm-season-close-unsold"))
            if (check.runningPeriods.isNotEmpty()) FarmInfoNote("Periode berjalan ${joinNames(check.runningPeriods)} akan diakhiri. Pekerja tidak bisa mencatat " +
                "di greenhouse itu sampai ada musim baru atau musim ini dibuka kembali.")
            FinanceField("Catatan penutupan (opsional)", notes, { notes = it }, "farm-season-close-notes", singleLine = false, enabled = !busy,
                hint = "Misalnya sisa buah dibagikan ke pekerja.")
            Text("Saat ditutup, server menyimpan salinan ringkasan musim ini. Salinan itu tidak berubah walaupun musim dibuka kembali.",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            error?.let { Notice(it, true) }
        }
        SheetButtons("farm-season-close-cancel", "farm-season-close-confirm", "Tutup musim", "Menutup…", busy, onCancel = cancel) {
            onConfirm(notes.trim().ifEmpty { null })
        }
    }
}

/** Mockup `.note.warn`: a bold title and one line per greenhouse, on the amber surface. */
@Composable
private fun WarningList(title: String, lines: List<String>, modifier: Modifier = Modifier) {
    val (surface, ink) = farmToneColors(FarmTone.Amber)
    Column(modifier.fillMaxWidth().background(surface, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp)
        .semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
            CompositionLocalProvider(LocalContentColor provides ink) { Box(Modifier.size(18.dp)) { FarmControlIcon(FarmIcon.AlertTriangle, null) } }
            Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp), fontWeight = FontWeight.Bold, color = ink)
        }
        lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp), color = ink) }
    }
}

/** Buka kembali: an optional reason, then the season is open for corrections again. Earlier frozen copies stay as they are. */
@Composable
internal fun ReopenFarmSeasonDialog(seasonName: String, busy: Boolean, error: String?, onDismiss: () -> Unit, onConfirm: (reason: String?) -> Unit) {
    var reason by rememberSaveable { mutableStateOf("") }
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("farm-season-reopen-dialog"),
        title = { Text("Buka kembali $seasonName?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                Text("Catatan musim ini bisa dikoreksi lagi. Salinan saat ditutup tidak berubah, dan penutupan berikutnya membuat salinan baru.")
                FinanceField("Alasan dibuka (opsional)", reason, { reason = it }, "farm-season-reopen-reason", singleLine = false, enabled = !busy)
                error?.let { Notice(it, true) }
            }
        },
        confirmButton = {
            Button({ onConfirm(reason.trim().ifEmpty { null }) }, Modifier.heightIn(min = FarmSpace.Touch).testTag("farm-season-reopen-confirm"), enabled = !busy) {
                Text(if (busy) "Membuka…" else "Buka kembali", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onDismiss, Modifier.heightIn(min = FarmSpace.Touch).testTag("farm-season-reopen-cancel"), enabled = !busy) { Text("Batal") } })
}
