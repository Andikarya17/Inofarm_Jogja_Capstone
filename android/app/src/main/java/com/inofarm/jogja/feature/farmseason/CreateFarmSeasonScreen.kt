package com.inofarm.jogja.feature.farmseason

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.FarmControlIcon
import com.inofarm.jogja.core.design.FarmIcon
import com.inofarm.jogja.core.design.FarmMotion
import com.inofarm.jogja.core.design.FarmSheetHeading
import com.inofarm.jogja.core.design.FarmSpace
import com.inofarm.jogja.core.design.FarmTone
import com.inofarm.jogja.core.design.dateLabel
import com.inofarm.jogja.core.design.farmToneColors
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.FarmContextStrip
import com.inofarm.jogja.feature.FarmFormBar
import com.inofarm.jogja.feature.FarmFormFrame
import com.inofarm.jogja.feature.FarmFormSection
import com.inofarm.jogja.feature.FarmInfoNote
import com.inofarm.jogja.feature.FarmStepIndicator
import com.inofarm.jogja.feature.FarmStripAction
import com.inofarm.jogja.feature.FinanceDateField
import com.inofarm.jogja.feature.FinanceField
import com.inofarm.jogja.feature.FormSectionStatus
import com.inofarm.jogja.feature.Notice
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.farmErrorAnchor
import com.inofarm.jogja.feature.rememberEntryCancel
import com.inofarm.jogja.feature.sectionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.IOException
import java.time.LocalDate
import java.util.UUID

private const val OFFLINE = "Butuh koneksi internet untuk menyimpan musim."
private val ErrorOrder = listOf("name", "start", "greenhouses", "server")

/**
 * Buat musim in two steps (mockup BuatMusim1 and BuatMusim2): name, start date and notes, then the greenhouses that
 * take part. Lanjut only checks the fields; "Simpan musim" waits for the server. The season id is made once per form,
 * so a retry with the same values sends the same operation (see [FarmSeasonRepository]).
 *
 * Draws edge to edge with its own insets and page padding: host it in a full-screen dialog or a full-screen destination.
 */
@Composable
internal fun CreateFarmSeasonScreen(
    session: FinanceSession,
    ticket: Long,
    repository: FarmSeasonRepository,
    greenhouses: List<JSONObject>,
    seasons: List<FarmSeason>,
    preselected: Set<String>,
    onClose: () -> Unit,
    onSaved: (FarmSeason) -> Unit,
    admin: com.inofarm.jogja.feature.admin.AdminRepository? = null,
    onGreenhousesChanged: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val id = rememberSaveable { UUID.randomUUID().toString() }
    val today = remember { LocalDate.now(ActivityDraft.WIB).toString() }
    // A conflict reloads the list, so the form keeps its own copy of the seasons it checks against.
    var known by remember(seasons) { mutableStateOf(seasons) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var created by rememberSaveable { mutableStateOf(listOf<String>()) }
    // Keep confirmed rows selectable while the context refresh is still in flight.
    val available = remember(greenhouses, created) {
        (greenhouses + created.map { JSONObject(it) }).distinctBy { it.getString("id") }
    }
    val choices = remember(available, known) { FarmSeasonRules.choices(available, known) }
    val initial = remember { preselected.filter { gh -> choices.any { it.id == gh && it.enabled } } }
    var step by rememberSaveable { mutableIntStateOf(1) }
    var name by rememberSaveable { mutableStateOf("") }
    var start by rememberSaveable { mutableStateOf(today) }
    var notes by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(initial) }
    var fieldErrors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var serverError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    // Set when the server already held this season with other values: the manager is told before it opens.
    var kept by remember { mutableStateOf<FarmSeason?>(null) }

    val cancel = rememberEntryCancel(busy, {
        name.isNotBlank() || notes.isNotBlank() || start != today || selected.toSet() != initial.toSet()
    }, onClose)
    // Registered after the cancel handler, so on step 2 Back returns to step 1 first.
    BackHandler(enabled = step == 2 && !busy) { step = 1; serverError = null }

    if (adding && admin != null) {
        com.inofarm.jogja.feature.admin.GreenhouseWizardHost(session, admin, onGreenhousesChanged,
            onOpenGreenhouse = {}, onRecord = {}, onClose = { adding = false },
            houseNames = available.map { it.optString("name") },
            onGreenhouseSaved = { gh, label ->
                created = created + JSONObject().put("id", gh).put("name", label).toString()
                selected = selected + gh
                fieldErrors = fieldErrors - "greenhouses"
                adding = false
            })
    }

    fun next() {
        val problems = buildMap {
            FarmSeasonRules.nameError(name, known)?.let { put("name", it) }
            FarmSeasonRules.startError(start)?.let { put("start", it) }
        }
        fieldErrors = problems
        if (problems.isEmpty()) { serverError = null; step = 2 }
    }

    /** False when the list could not be read; the form then says so instead of changing nothing in silence. */
    suspend fun reload(): Boolean {
        val fresh = runCatching { repository.list(session, ticket) }.getOrNull() ?: return false
        known = fresh.seasons
        val open = FarmSeasonRules.choices(available, fresh.seasons).filter { it.enabled }.map { it.id }.toSet()
        selected = selected.filter { it in open }
        return true
    }

    fun save() {
        if (busy) return
        val problem = FarmSeasonRules.selectionError(selected.toSet())
        fieldErrors = problem?.let { mapOf("greenhouses" to it) } ?: emptyMap()
        if (problem != null) return
        busy = true; serverError = null
        // Screen order, not tap order, so a retry with the same ticks sends the same list.
        val ids = choices.map { it.id }.filter { it in selected }
        val sentNotes = notes.trim().ifEmpty { null }
        scope.launch {
            try {
                val saved = repository.create(session, ticket, id, name, LocalDate.parse(start.trim()), sentNotes, ids)
                val same = collapse(saved.name) == collapse(name) && saved.startDate.toString() == start.trim() &&
                    saved.notes.orEmpty().trim() == sentNotes.orEmpty() && saved.members.map { it.greenhouseId }.toSet() == ids.toSet()
                if (same) onSaved(saved) else kept = saved
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (offline: IOException) {
                serverError = OFFLINE
            } catch (failure: Exception) {
                when {
                    // Under the list's own key, so tapping the error bar scrolls to the greenhouses.
                    FarmSeasonErrors.greenhouseConflict(failure) -> {
                        val read = reload()
                        fieldErrors = mapOf("greenhouses" to FarmSeasonErrors.message(failure))
                        if (!read) serverError = "Daftar musim belum terbaca. Coba lagi."
                    }
                    FarmSeasonErrors.nameTaken(failure) -> { reload(); step = 1; fieldErrors = mapOf("name" to FarmSeasonErrors.message(failure)) }
                    else -> serverError = FarmSeasonErrors.message(failure)
                }
            } finally {
                busy = false
            }
        }
    }

    kept?.let { stored -> KeptSeasonDialog(stored) { kept = null; onSaved(stored) } }

    val errors = fieldErrors + listOfNotNull(serverError).associateBy { "server" }
    // Each step opens at its top; typing in step 1 may have scrolled the shared column.
    val scroll = rememberScrollState()
    LaunchedEffect(step) { scroll.scrollTo(0) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().imePadding()
        .padding(horizontal = FarmSpace.Page)) {
        FarmFormFrame(
            scroll = scroll, errors = errors, order = ErrorOrder,
            header = { CreateHeader(step, busy, cancel) },
            bar = {
                FarmFormBar(if (step == 1) "farm-season-cancel" else "farm-season-back",
                    { if (step == 1) cancel() else { step = 1; serverError = null } },
                    if (step == 1) "farm-season-next" else "farm-season-save", if (step == 1) "Lanjut" else "Simpan musim",
                    { if (step == 1) next() else save() },
                    enabled = !busy, busy = busy, saveLabel = if (step == 1) "Batal" else "Kembali")
            },
        ) {
            // Lanjut slides in from the end and Kembali from the start, the same axis as the greenhouse wizard.
            AnimatedContent(step, label = "Langkah buat musim", transitionSpec = {
                val direction = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(FarmMotion.Depth, easing = FarmMotion.EmphasizedDecelerate)) { (it * 0.08f).toInt() * direction } +
                    fadeIn(tween(FarmMotion.Depth, easing = FarmMotion.EmphasizedDecelerate))) togetherWith
                    (slideOutHorizontally(tween(FarmMotion.Press)) { -(it * 0.08f).toInt() * direction } + fadeOut(tween(FarmMotion.Press)))
            }) { shown ->
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (shown == 1) {
                        FarmFormSection("Nama dan tanggal", sectionStatus(listOf("name", "start"), fieldErrors, false)) {
                            FinanceField("Nama musim", name, { name = it; fieldErrors = fieldErrors - "name" }, "farm-season-name", fieldErrors["name"],
                                placeholder = "Contoh: Musim 1 Desember 2026", enabled = !busy)
                            FinanceDateField("Tanggal mulai", start, { start = it; fieldErrors = fieldErrors - "start" }, "farm-season-start", fieldErrors["start"],
                                enabled = !busy, showDayLabel = false)
                        }
                        FarmFormSection("Catatan", idleLabel = "Opsional") {
                            FinanceField("Catatan musim", notes, { notes = it }, "farm-season-notes", singleLine = false, enabled = !busy,
                                hint = "Misalnya rencana varietas atau target musim ini.")
                        }
                        FarmInfoNote("Tanggal semai tiap greenhouse boleh berbeda. Tanggal itu diisi lewat Mulai semai sesudah musim dibuat, dan HSS/HST dihitung dari situ.")
                    } else {
                        val day = runCatching { LocalDate.parse(start.trim()) }.getOrNull()
                        FarmContextStrip(collapse(name), day?.let { "Mulai ${dateLabel(it)}" }, null, FarmIcon.Calendar,
                            action = { FarmStripAction("Ubah", { step = 1; serverError = null }, Modifier.testTag("farm-season-edit"), enabled = !busy) })
                        val status = if ("greenhouses" in fieldErrors) FormSectionStatus.Problem else FormSectionStatus.Idle
                        FarmFormSection("Greenhouse yang ikut", status, trailing = {
                            if (status == FormSectionStatus.Idle) Text("${selected.size} dipilih", style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold, color = if (selected.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
                        }) {
                            Text("Pilih satu atau semuanya. Satu greenhouse hanya bisa ikut satu musim yang sedang berjalan.",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (admin != null) TextButton({ adding = true }, enabled = !busy,
                                modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("farm-season-create-gh")) {
                                Text("+ Tambah greenhouse")
                            }
                            GreenhouseChecklist(choices, selected.toSet(), !busy, fieldErrors["greenhouses"],
                                onToggle = { gh -> selected = if (gh in selected) selected - gh else selected + gh; fieldErrors = fieldErrors - "greenhouses" },
                                onSelectAll = { selected = choices.filter { it.enabled }.map { it.id }; fieldErrors = fieldErrors - "greenhouses" })
                        }
                        FarmInfoNote("Greenhouse lain bisa ditambahkan ke musim ini nanti, misalnya bila semainya terlambat beberapa hari.")
                    }
                }
            }
        }
    }
}

/** Close, title and step line, then the two step bars (mockup `.top` and `.steps`). */
@Composable
private fun CreateHeader(step: Int, busy: Boolean, onClose: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
            IconButton(onClick = onClose, enabled = !busy, modifier = Modifier.testTag("farm-season-close")) { FarmControlIcon(FarmIcon.Close, "Batal buat musim") }
            Column(Modifier.weight(1f)) {
                Text("Buat musim", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(letterSpacing = (-0.2).sp), fontWeight = FontWeight.Bold)
                Text("Langkah $step dari 2", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = FarmSpace.Tiny).padding(bottom = FarmSpace.Small)) {
            FarmStepIndicator(step, listOf("Musim", "Greenhouse"))
        }
    }
}

/**
 * The greenhouses as one bordered list of check rows (mockup BuatMusim2). A greenhouse in another running season stays
 * listed but cannot be ticked, with the reason in its second line. Each row is tagged `farm-season-gh-<id>`.
 */
@Composable
private fun GreenhouseChecklist(choices: List<GreenhouseChoice>, selected: Set<String>, enabled: Boolean, error: String?,
                                onToggle: (String) -> Unit, onSelectAll: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    val chosen = farmToneColors(FarmTone.Good).first
    Column(Modifier.fillMaxWidth().farmErrorAnchor(error), verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        if (choices.isEmpty()) {
            Text("Belum ada greenhouse aktif.", style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        Column(Modifier.fillMaxWidth().clip(shape).border(BorderStroke(1.dp, if (error != null) colors.error else colors.outlineVariant), shape)) {
            choices.forEachIndexed { index, choice ->
                if (index > 0) HorizontalDivider(color = colors.outlineVariant)
                val on = choice.id in selected
                Row(Modifier.fillMaxWidth().background(if (on) chosen else colors.surface)
                    .toggleable(on, enabled = enabled && choice.enabled, role = Role.Checkbox) { onToggle(choice.id) }
                    .testTag("farm-season-gh-${choice.id}")
                    .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = FarmSpace.Medium),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                    Checkbox(checked = on, onCheckedChange = null, enabled = enabled && choice.enabled,
                        colors = CheckboxDefaults.colors(checkedColor = colors.primary))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(choice.name, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold,
                            color = if (choice.enabled) colors.onSurface else colors.onSurfaceVariant)
                        Text(choice.reason ?: "Belum ikut musim", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                            color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        error?.let { Text(it, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.bodySmall, color = colors.error) }
        val free = choices.filter { it.enabled }.map { it.id }
        TextButton(onSelectAll, Modifier.heightIn(min = FarmSpace.Touch).testTag("farm-season-select-all"),
            enabled = enabled && free.isNotEmpty() && !selected.containsAll(free)) {
            Text("Pilih semua yang tersedia", fontWeight = FontWeight.SemiBold)
        }
    }
}

/** The server already held this season (a retry after a lost reply) with other values; the stored one is what opens. */
@Composable
private fun KeptSeasonDialog(stored: FarmSeason, onOpen: () -> Unit) {
    AlertDialog(onDismissRequest = onOpen, containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("farm-season-kept"),
        title = { Text("Musim ini sudah tersimpan") },
        text = {
            Text("Penyimpanan sebelumnya sudah masuk sebagai ${stored.name}, mulai ${dateLabel(stored.startDate)}, " +
                "dengan ${stored.members.size} greenhouse. Isian terakhir tidak disimpan. Ubah musimnya dari halaman musim bila perlu.")
        },
        confirmButton = { Button(onOpen, Modifier.heightIn(min = FarmSpace.Touch).testTag("farm-season-kept-open")) { Text("Lihat musim") } })
}

/**
 * Tambah greenhouse to a running season: the same check list as Buat musim with "Tambahkan". The caller sends the
 * request, passes [busy] while it runs and [error] when it fails, and closes the sheet on success.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddGreenhouseSheet(
    season: FarmSeason,
    choices: List<GreenhouseChoice>,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit,
    /** Greenhouses ticked when the sheet opens, such as the one whose "Masukkan" opened it. */
    initial: Set<String> = emptySet(),
) {
    var selected by rememberSaveable(season.id) { mutableStateOf(choices.filter { it.enabled && it.id in initial }.map { it.id }) }
    var problem by remember { mutableStateOf<String?>(null) }
    val colors = MaterialTheme.colorScheme
    // A swipe cannot close the sheet while the request runs.
    val nowBusy by rememberUpdatedState(busy)
    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { it != SheetValue.Hidden || !nowBusy }),
        containerColor = colors.surface,
        contentWindowInsets = { WindowInsets.safeDrawing }, properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false)) {
        // The sheet's own Back hides it before asking; this one leaves it open while the request runs.
        BackHandler { if (!busy) onDismiss() }
        Column(Modifier.fillMaxWidth().testTag("farm-season-add-sheet").padding(horizontal = FarmSpace.Page).padding(bottom = 18.dp)) {
            FarmSheetHeading("Tambah greenhouse", onDismiss, enabled = !busy, closeTag = "farm-season-add-close")
            Text(season.name, Modifier.padding(bottom = FarmSpace.Small), style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                color = colors.onSurfaceVariant)
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = FarmSpace.Medium),
                verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                if (choices.isEmpty()) Text("Semua greenhouse aktif sudah ikut musim ini.", style = MaterialTheme.typography.bodyMedium)
                else {
                    Text("Satu greenhouse hanya bisa ikut satu musim yang sedang berjalan.",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, lineHeight = 20.sp), color = colors.onSurfaceVariant)
                    GreenhouseChecklist(choices, selected.toSet(), !busy, problem,
                        onToggle = { gh -> selected = if (gh in selected) selected - gh else selected + gh; problem = null },
                        onSelectAll = { selected = choices.filter { it.enabled }.map { it.id }; problem = null })
                }
            }
            // Outside the scroll, right above the buttons, so the reason is seen without scrolling the list.
            error?.let { Box(Modifier.testTag("farm-season-add-error")) { Notice(it, true) } }
            Row(Modifier.fillMaxWidth().padding(top = FarmSpace.Small), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onDismiss, Modifier.weight(1f).heightIn(min = 52.dp).testTag("farm-season-add-cancel"), enabled = !busy,
                    shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, colors.outline)) {
                    Text("Batal", fontWeight = FontWeight.SemiBold, color = if (busy) colors.onSurface.copy(alpha = 0.38f) else colors.onSurface)
                }
                Button({
                    problem = FarmSeasonRules.selectionError(selected.toSet())
                    if (problem == null) onSave(choices.map { it.id }.filter { it in selected }.toSet())
                }, Modifier.weight(1.4f).heightIn(min = 52.dp).testTag("farm-season-add-save")
                    .semantics { if (busy) contentDescription = "Menambahkan greenhouse" },
                    enabled = !busy && choices.any { it.enabled }, shape = RoundedCornerShape(16.dp)) {
                    Text(if (busy) "Menambahkan…" else "Tambahkan", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private val spaces = Regex("\\s+")
private fun collapse(text: String) = text.trim().replace(spaces, " ")
