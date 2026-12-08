package com.inofarm.jogja.feature.expenses

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.*
import com.inofarm.jogja.feature.farmseason.FarmSeason
import org.json.JSONObject

private const val ALL = "all"
private const val OTHER = "other"
private fun option(id: String, name: String) = JSONObject().put("id", id).put("name", name)
private fun classLabel(costClass: String) = if (costClass == "FC") "Biaya tetap" else "Biaya variabel"

/** Error keys in on-screen order, so "Belum bisa disimpan" names the topmost one. */
private val SpendErrorOrder = listOf("greenhouse", "line", "other_name", "other_class", "amount", "paid_at", "notes", "reason", "form")

/** What the form and its Ringkasan read from the farm season list. */
private class SpendScope(seasons: List<FarmSeason>, greenhouses: List<JSONObject>, draft: SpendDraft) {
    val eligible = SpendOptions.eligibleGreenhouses(seasons, greenhouses)
    val running = SpendOptions.runningSeasons(seasons).filter { season -> eligible.any { it.farmSeasonId == season.id } }
    val members = SpendOptions.membersOf(eligible, draft.farmSeasonId)
    val canPickAll = SpendOptions.canPickAll(eligible, draft.farmSeasonId)
    val seasonName = seasons.firstOrNull { it.id == draft.farmSeasonId }?.name
    private val names = greenhouses.associate { it.optString("id") to it.optString("name") } + eligible.associate { it.id to it.name }
    fun greenhouseName(id: String) = names[id]?.ifBlank { null } ?: "Greenhouse"
}

/**
 * Catat belanja (Fase 1, spec "Yang dilihat pengelola"): greenhouse or Semua GH, the season it falls in, a line of the
 * season's cost sheet or Lainnya, the amount and when it was paid. Step 1 of 2; Simpan opens the Ringkasan.
 */
@Composable fun SpendForm(
    state: SpendEntryState, vm: SpendEntryViewModel, seasons: List<FarmSeason>?, seasonsLoading: Boolean, greenhouses: List<JSONObject>,
    onOpenSeasons: () -> Unit, onRetrySeasons: () -> Unit,
) {
    val draft = state.draft ?: return
    val cancel = rememberEntryCancel(state.busy, vm::hasChanges, vm::cancel)
    val scope = remember(seasons, greenhouses, draft.farmSeasonId) { seasons?.let { SpendScope(it, greenhouses, draft) } }
    val correcting = state.locked
    // A new form settles on a season (and its only greenhouse) once the list is here; a Semua GH split follows its season.
    LaunchedEffect(scope, correcting) {
        if (scope == null || correcting) return@LaunchedEffect
        if (draft.farmSeasonId.isBlank() || scope.running.none { it.id == draft.farmSeasonId }) {
            val (gh, season) = SpendOptions.start(scope.eligible, scope.running, draft.greenhouseId.ifBlank { null }, null)
            vm.settle { it.copy(greenhouseId = gh, farmSeasonId = season, allGreenhouses = false, splitIds = emptyMap(), entryBatchId = "", costLineId = "") }
        } else if (SpendOptions.refreshSplit(draft, scope.eligible) != null) vm.edit { SpendOptions.refreshSplit(it, scope.eligible) ?: it }
    }
    LaunchedEffect(draft.farmSeasonId) { vm.loadSheet(draft.farmSeasonId) }
    val sheet = state.sheet?.takeIf { state.sheetFor == draft.farmSeasonId }
    val lines = sheet?.let(SpendOptions::lines).orEmpty()
    val empty = !correcting && scope != null && scope.eligible.isEmpty()

    FarmFormFrame(errors = state.errors, order = SpendErrorOrder, scrollKey = "spend-${draft.id}", header = {
        Column {
            FarmFormHeader(if (draft.baseVersion == null) "Catat belanja" else "Koreksi belanja", state.saved, "spend-draft-status", "spend-close", cancel,
                !state.busy, showDraftStatus = false, closeLabel = "Batal")
            // One sentence under the title replaces the old "sebagai rujukan" payment kind (spec, Fase 1).
            Text("Tercatat sebagai bukti dan pembanding. Tidak mengubah biaya musim.", Modifier.padding(start = 56.dp, end = FarmSpace.Small).testTag("spend-about"),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!empty) Spacer(Modifier.height(FarmSpace.Medium))
            if (!empty) FarmEntrySteps(1)
        }
    }, bar = {
        if (!empty) FarmFormBar("spend-cancel", cancel, "spend-review", "Simpan", { vm.review(reviewProblems(draft, scope, lines, sheet != null, correcting, state.keptLine)) },
            enabled = !state.busy, busy = state.busy, saveLabel = "Batal")
    }) {
        when {
            empty -> {
                val running = SpendOptions.runningSeasons(seasons.orEmpty()).isNotEmpty()
                FarmEmptyState(FarmIcon.Calendar, "Mulai musim dulu",
                    if (running) "Belanja masuk ke musim berjalan. Belum ada greenhouse aktif yang ikut musim berjalan."
                    else "Belanja masuk ke musim yang sedang berjalan. Belum ada musim yang berjalan.",
                    Modifier.testTag("spend-no-season"), tone = FarmTone.Amber,
                    action = (if (running) "Buka halaman musim" else "Buat musim") to onOpenSeasons, actionTag = "spend-open-seasons")
                return@FarmFormFrame
            }
            !correcting && scope == null && seasonsLoading -> Loading("Memuat musim…", "spend-seasons-loading")
            !correcting && scope == null -> Retry("Daftar musim belum bisa dimuat.", "spend-seasons-retry", onRetrySeasons)
            else -> GreenhouseSection(draft, state, vm, scope, greenhouses, seasons.orEmpty())
        }

        FarmFormSection("Untuk apa", sectionStatus(listOf("line", "other_name", "other_class"), state.errors, draft.other || draft.costLineId.isNotBlank()),
            FarmIcon.Wallet, FarmTone.Neutral, "Wajib") {
            if (state.sheetLoading && sheet == null) Loading("Memuat lembar biaya…", "spend-sheet-loading")
            state.sheetError?.takeIf { state.sheetFor == draft.farmSeasonId }?.let { error ->
                Retry("Lembar biaya belum bisa dimuat. $error", "spend-sheet-retry") { vm.loadSheet(draft.farmSeasonId, force = true) }
            }
            // Lainnya stays available without the sheet: it needs only a name and FC/VC.
            FarmChoiceChips("Untuk apa", if (draft.other) OTHER else draft.costLineId.ifBlank { null },
                SpendOptions.lineChoices(lines, state.keptLine).map { (id, name) -> option(id, name) } + option(OTHER, "Lainnya"), "spend-line", error = state.errors["line"], showLabel = false) { id ->
                vm.edit { if (id == OTHER) it.copy(other = true) else it.copy(other = false, costLineId = id) }
            }
            if (draft.other) {
                FinanceField("Nama", draft.otherName, { value -> vm.edit { it.copy(otherName = value.take(150)) } }, "spend-other-name", state.errors["other_name"])
                FarmChoiceChips("Jenis biaya", draft.otherClass, listOf(option("FC", "Biaya tetap"), option("VC", "Biaya variabel")), "spend-other-class",
                    error = state.errors["other_class"], showLabel = false) { value -> vm.edit { it.copy(otherClass = value) } }
            }
        }

        FarmFormSection("Nominal dan waktu", sectionStatus(listOf("amount", "paid_at", "notes", "reason"), state.errors, draft.amount.isNotBlank() && draft.date.isNotBlank()),
            FarmIcon.Payment, FarmTone.Neutral, "Wajib") {
            FinanceField("Nominal", draft.amount, { value -> vm.edit { it.copy(amount = value) } }, "spend-amount", state.errors["amount"], KeyboardType.Decimal,
                prominent = true, visual = IdrGrouping, leadingIcon = { Text("Rp", color = MaterialTheme.colorScheme.onSurfaceVariant) })
            FarmFieldPair({ FinanceDateField("Tanggal", draft.date, { value -> vm.edit { it.copy(date = value) } }, "spend-date", state.errors["paid_at"]) },
                { FinanceTimeField("Jam (WIB)", draft.time, { value -> vm.edit { it.copy(time = value) } }, "spend-time") }, minPairWidth = 320.dp)
            FinanceField("Catatan (opsional)", draft.notes, { value -> vm.edit { it.copy(notes = value) } }, "spend-notes", state.errors["notes"], singleLine = false)
            if (draft.baseVersion != null) FinanceField(if (vm.reasonLabel.startsWith("Alasan")) vm.reasonLabel else "Alasan koreksi (opsional)", draft.reason,
                { value -> vm.edit { it.copy(reason = value) } }, "spend-reason", state.errors["reason"], singleLine = false)
        }

        state.errors.filterKeys { it !in SpendErrorOrder.dropLast(1) }.values.distinct().forEach { Notice(it, true) }
        state.message?.let { Notice(it, true) }
    }
}

/** Problems only the screen can see: a greenhouse that left its season, a line no longer on the sheet. */
private fun reviewProblems(draft: SpendDraft, scope: SpendScope?, lines: List<com.inofarm.jogja.feature.financehome.CostLine>, sheetRead: Boolean,
                           correcting: Boolean, kept: KeptLine?): Map<String, String> = buildMap {
    if (!correcting && scope != null && draft.greenhouseId.isNotBlank() && scope.eligible.none { it.id == draft.greenhouseId })
        put("greenhouse", "Greenhouse ini tidak lagi ikut musim berjalan. Pilih greenhouse lain.")
    if (sheetRead && SpendOptions.lineGone(draft, lines, kept))
        put("line", "Pilihan ini tidak ada lagi di lembar biaya. Pilih yang lain.")
}

@Composable private fun GreenhouseSection(draft: SpendDraft, state: SpendEntryState, vm: SpendEntryViewModel, scope: SpendScope?,
                                          greenhouses: List<JSONObject>, seasons: List<FarmSeason>) {
    val seasonName = scope?.seasonName ?: seasons.firstOrNull { it.id == draft.farmSeasonId }?.name
    FarmFormSection("Greenhouse", sectionStatus(listOf("greenhouse"), state.errors, draft.greenhouseId.isNotBlank()), FarmIcon.Greenhouse, FarmTone.Neutral, "Wajib") {
        if (state.locked || scope == null) {
            val name = greenhouses.firstOrNull { it.optString("id") == draft.greenhouseId }?.optString("name")?.ifBlank { null } ?: "Greenhouse"
            Fact("Greenhouse", name, "spend-gh-fixed")
            Text("Greenhouse tidak bisa diganti. Untuk greenhouse lain, batalkan belanja ini lalu catat ulang.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // No chips here to carry the error, so it is written under the fact.
            state.errors["greenhouse"]?.let { FieldError(it) }
        } else {
            // Two running seasons: the season comes first, then its greenhouses (spec, Semua GH).
            if (scope.running.size > 1) FarmChoiceChips("Musim", draft.farmSeasonId.ifBlank { null }, scope.running.map { option(it.id, it.name) }, "spend-season") { id ->
                vm.edit { SpendOptions.pickSeason(it, scope.eligible, id) }
            }
            FarmChoiceChips("Greenhouse", if (draft.allGreenhouses) ALL else draft.greenhouseId.ifBlank { null },
                scope.members.map { option(it.id, it.name) } + (if (scope.canPickAll) listOf(option(ALL, "Semua GH")) else emptyList()),
                "spend-gh", error = state.errors["greenhouse"], showLabel = scope.running.size > 1) { id ->
                if (id == ALL) vm.edit { SpendOptions.pickAll(it, scope.eligible) }
                else scope.members.firstOrNull { it.id == id }?.let { gh -> vm.edit { SpendOptions.pickGreenhouse(it, gh) } }
            }
        }
        if (seasonName != null && (state.locked || scope == null || scope.running.size <= 1))
            Fact("Musim", seasonName, "spend-season-name", if (state.locked) null else "Otomatis, dari greenhouse")
    }
}

/** A label and its value on one line, with an optional note under the value. */
@Composable private fun Fact(label: String, value: String, tag: String, note: String? = null) {
    Row(Modifier.fillMaxWidth().testTag(tag).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable private fun Loading(text: String, tag: String) {
    Row(Modifier.testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable private fun Retry(text: String, tag: String, onRetry: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        Notice(text, true)
        OutlinedButton(onRetry, shape = FarmShape.Control, modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag(tag)) { Text("Coba lagi") }
    }
}

/** Ringkasan, step 2 of 2: the amount, what it was for, where it goes and, for Semua GH, each greenhouse's part. */
@Composable fun SpendReview(state: SpendEntryState, seasons: List<FarmSeason>?, greenhouses: List<JSONObject>, onBack: () -> Unit, onQueue: () -> Unit) {
    val draft = state.draft ?: return
    val scope = remember(seasons, greenhouses, draft.farmSeasonId) { SpendScope(seasons.orEmpty(), greenhouses, draft) }
    val line = state.sheet?.takeIf { state.sheetFor == draft.farmSeasonId }?.lines?.firstOrNull { it.id == draft.costLineId }
    val shares = if (draft.allGreenhouses && draft.baseVersion == null) SpendOptions.splitShares(draft, scope.eligible) else emptyList()
    val where = if (shares.isNotEmpty()) "Semua GH" else scope.greenhouseName(draft.greenhouseId)
    val season = scope.seasonName ?: "musim berjalan"
    FarmReviewFrame("belanja", where, FarmIcon.Wallet, state.busy, "spend-queue", "spend-back", onBack, onQueue, summary = true,
        strip = where to "Masuk ke $season") {
        FarmFormSection("Rincian") {
            FarmFact("Nominal", runCatching { FarmFormat.money(SpendDraft.money(draft.amount)) }.getOrDefault("Belum lengkap: ${draft.amount}"),
                Modifier.testTag("spend-amount-fact"), prominent = true)
            FarmFact("Untuk apa", if (draft.other) "${draft.otherName.trim()} · ${classLabel(draft.otherClass)}"
                else line?.let { "${it.name} · ${classLabel(it.costClass)}" }
                    ?: state.keptLine?.takeIf { it.id == draft.costLineId }?.let { "${it.name} · ${classLabel(it.costClass)}" } ?: "Baris lembar biaya")
            FarmFact("Greenhouse", if (shares.isNotEmpty()) "Semua GH (${shares.size} greenhouse)" else where)
            FarmFact("Musim", season, Modifier.testTag("spend-season-fact"))
            FarmFact("Dibayar", whenLabel(draft.date, draft.time))
            if (draft.notes.isNotBlank()) FarmFact("Catatan", draft.notes)
            if (draft.reason.isNotBlank()) FarmFact("Alasan koreksi", draft.reason)
        }
        if (shares.isNotEmpty()) FarmFormSection("Pembagian per greenhouse") {
            shares.forEach { (name, part) -> FarmFact(name, FarmFormat.money(part)) }
            Text("Dibagi rata. Sisa sen masuk ke greenhouse terakhir.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (state.replaceRejected) Notice("Perbaikan ini dikirim sebagai catatan baru. Catatan yang ditolak tetap ada di riwayat.")
    }
}
