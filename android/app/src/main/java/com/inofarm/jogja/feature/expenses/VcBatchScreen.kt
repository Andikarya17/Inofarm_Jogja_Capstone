package com.inofarm.jogja.feature.expenses

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.*
import com.inofarm.jogja.feature.farmseason.FarmSeason
import org.json.JSONObject

private val VcErrorOrder = listOf("greenhouse", "rows", "name:", "amount:", "paid_at")

private fun vcOption(id: String, name: String) = JSONObject().put("id", id).put("name", name)

/**
 * Catat biaya variabel (revisi pengguna 11 Des 2026): one greenhouse, every VC line of the season's sheet as a row to
 * fill, extra rows for anything else, one date. Step 1 of 2; Simpan opens the Ringkasan.
 */
@Composable fun VcBatchForm(state: VcBatchState, vm: VcBatchViewModel, seasons: List<FarmSeason>?, greenhouses: List<JSONObject>) {
    val batch = state.batch ?: return
    val cancel = rememberEntryCancel(state.busy, vm::hasChanges, vm::cancel)
    val eligible = remember(seasons, greenhouses) { SpendOptions.eligibleGreenhouses(seasons.orEmpty(), greenhouses) }
    val running = remember(seasons, eligible) { SpendOptions.runningSeasons(seasons.orEmpty()).filter { s -> eligible.any { it.farmSeasonId == s.id } } }
    LaunchedEffect(eligible, running) {
        if (batch.farmSeasonId.isBlank() || running.none { it.id == batch.farmSeasonId }) {
            val (gh, season) = SpendOptions.start(eligible, running, batch.greenhouseId.ifBlank { null }, null)
            if (season.isNotBlank()) vm.edit { it.copy(greenhouseId = gh, farmSeasonId = season) }
        }
    }
    val members = SpendOptions.membersOf(eligible, batch.farmSeasonId)

    FarmFormFrame(errors = state.errors, order = VcErrorOrder, scrollKey = "vc-batch", header = {
        Column {
            FarmFormHeader("Catat biaya variabel", false, "vc-draft-status", "vc-close", cancel, !state.busy, showDraftStatus = false, closeLabel = "Batal")
            Spacer(Modifier.height(FarmSpace.Medium))
            FarmEntrySteps(1)
        }
    }, bar = {
        FarmFormBar("vc-cancel", cancel, "vc-review", "Simpan", { vm.review() }, enabled = !state.busy, busy = state.busy, saveLabel = "Batal")
    }) {
        FarmFormSection("Greenhouse", sectionStatus(listOf("greenhouse"), state.errors, batch.greenhouseId.isNotBlank()), FarmIcon.Greenhouse, FarmTone.Neutral, "Wajib") {
            if (seasons != null && eligible.isEmpty()) {
                Notice("Belum ada greenhouse aktif yang ikut musim berjalan. Buat musim dulu.", true)
            } else {
                if (running.size > 1) FarmChoiceChips("Musim", batch.farmSeasonId.ifBlank { null }, running.map { vcOption(it.id, it.name) }, "vc-season") { id ->
                    vm.edit { it.copy(farmSeasonId = id, greenhouseId = SpendOptions.membersOf(eligible, id).singleOrNull()?.id.orEmpty()) }
                }
                GreenhousePicker(batch.greenhouseId.ifBlank { null }, members.map { vcOption(it.id, it.name) }, "vc-gh",
                    error = state.errors["greenhouse"], showLabel = running.size > 1) { id -> vm.edit { it.copy(greenhouseId = id) } }
            }
        }

        FarmFormSection("Biaya variabel", sectionStatus(listOf("rows", "name:", "amount:"), state.errors, batch.filledRows().isNotEmpty()),
            FarmIcon.Wallet, FarmTone.Neutral, "Isi yang dibeli") {
            if (state.sheetLoading && batch.rows.none { !it.typed }) FarmSkeleton("Memuat lembar biaya…", tag = "vc-sheet-loading") { SkeletonRows(4, 52.dp) }
            state.sheetError?.takeIf { state.sheetFor == batch.farmSeasonId }?.let { error ->
                Notice("Lembar biaya belum bisa dimuat. $error", true)
                OutlinedButton({ vm.loadSheet(batch.farmSeasonId, force = true) }, shape = FarmShape.Control,
                    modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("vc-sheet-retry")) { Text("Coba lagi") }
            }
            batch.rows.forEachIndexed { index, row ->
                if (row.typed) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                            FinanceField("Nama biaya", row.name, { value -> vm.edit { b -> b.copy(rows = b.rows.map { if (it.key == row.key) it.copy(name = value.take(150)) else it }) } },
                                "vc-name-$index", state.errors["name:${row.key}"])
                            VcAmount("Nominal", row, index, state, vm)
                        }
                        TextButton({ vm.edit { b -> b.copy(rows = b.rows.filterNot { it.key == row.key }) } },
                            Modifier.heightIn(min = FarmSpace.Touch).testTag("vc-remove-$index")) { Text("Hapus") }
                    }
                } else VcAmount(row.name, row, index, state, vm)
            }
            TextButton({ vm.edit { it.copy(rows = it.rows + VcRow()) } }, Modifier.heightIn(min = FarmSpace.Touch).testTag("vc-add")) {
                Text("+ Tambah baris lain")
            }
            state.errors["rows"]?.let { FieldError(it) }
        }

        FarmFormSection("Waktu", sectionStatus(listOf("paid_at"), state.errors, batch.date.isNotBlank()), FarmIcon.Calendar, FarmTone.Neutral, "Wajib") {
            FarmFieldPair({ FinanceDateField("Tanggal", batch.date, { value -> vm.edit { it.copy(date = value) } }, "vc-date", state.errors["paid_at"]) },
                { FinanceTimeField("Jam (WIB)", batch.time, { value -> vm.edit { it.copy(time = value) } }, "vc-time") }, minPairWidth = 320.dp)
            if (batch.futureDate())
                FarmInfoNote("Tanggal masih akan datang. Biaya langsung masuk ke total musim saat disimpan.")
        }
        state.message?.let { Notice(it, true) }
    }
}

@Composable private fun VcAmount(label: String, row: VcRow, index: Int, state: VcBatchState, vm: VcBatchViewModel) {
    FinanceField(label, row.amount, { value -> vm.edit { b -> b.copy(rows = b.rows.map { if (it.key == row.key) it.copy(amount = value) else it }) } },
        "vc-amount-$index", state.errors["amount:${row.key}"], KeyboardType.Decimal, visual = IdrGrouping,
        leadingIcon = { Text("Rp", color = MaterialTheme.colorScheme.onSurfaceVariant) })
}

/** Ringkasan, step 2 of 2: each row to be recorded and their total. */
@Composable fun VcBatchReview(state: VcBatchState, vm: VcBatchViewModel, seasons: List<FarmSeason>?, greenhouses: List<JSONObject>) {
    val batch = state.batch ?: return
    val gh = greenhouses.firstOrNull { it.optString("id") == batch.greenhouseId }?.optString("name")?.ifBlank { null } ?: "Greenhouse"
    val season = seasons?.firstOrNull { it.id == batch.farmSeasonId }?.name ?: "musim berjalan"
    val rows = batch.filledRows()
    FarmReviewFrame("biaya variabel", gh, FarmIcon.Wallet, state.busy, "vc-queue", "vc-back", vm::backToForm, vm::queue, summary = true,
        strip = gh to "${rows.size} biaya · masuk ke $season") {
        FarmFormSection("Rincian") {
            rows.forEach { row ->
                FarmFact(row.name.trim(), runCatching { FarmFormat.money(SpendDraft.money(row.amount)) }.getOrDefault(row.amount))
            }
            FarmFact("Total", FarmFormat.money(batch.total()), Modifier.testTag("vc-total"), prominent = true)
            FarmFact("Tanggal biaya", whenLabel(batch.date, batch.time))
            if (batch.futureDate())
                FarmInfoNote("Tanggal masih akan datang. Biaya langsung masuk ke total musim saat disimpan.")
        }
        state.message?.let { Notice(it, true) }
    }
}
