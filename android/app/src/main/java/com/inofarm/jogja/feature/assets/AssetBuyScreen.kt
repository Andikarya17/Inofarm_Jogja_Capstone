package com.inofarm.jogja.feature.assets

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.*
import org.json.JSONObject

private const val ALL = "all"
private fun option(id: String, name: String) = JSONObject().put("id", id).put("name", name)

/**
 * Catat aset (Fase 2, spec "Yang dilihat pengelola"): greenhouse or Semua GH, name, price, life, residual and when it was
 * bought. Step 1 of 2; Simpan opens the Ringkasan. A correction of an asset with depreciation keeps price, residual, life
 * and date as they are.
 */
@Composable fun AssetBuyForm(state: AssetBuyState, vm: AssetBuyViewModel, greenhouses: List<JSONObject>,
                             season: com.inofarm.jogja.feature.farmseason.FarmSeason? = null) {
    val draft = state.draft ?: return
    val cancel = rememberEntryCancel(state.busy, vm::hasChanges, vm::cancel)
    val eligible = remember(greenhouses) { AssetBuyOptions.eligible(greenhouses) }
    val correcting = state.locked
    // A new form with one active greenhouse takes it; a Semua GH split follows the active greenhouses.
    LaunchedEffect(eligible, correcting, season?.id, draft.id) {
        if (correcting || eligible.isEmpty()) return@LaunchedEffect
        if (season != null && draft.farmSeasonId.isBlank()) vm.settle { it.copy(farmSeasonId = season.id) }
        if (draft.greenhouseId.isBlank() || (!draft.allGreenhouses && eligible.none { it.first == draft.greenhouseId }))
            vm.settle { AssetBuyOptions.pickGreenhouse(it, eligible.singleOrNull()?.first.orEmpty()) }
        else AssetBuyOptions.refreshSplit(draft, eligible)?.let { refreshed -> vm.edit { refreshed.copy(farmSeasonId = it.farmSeasonId) } }
    }
    val empty = !correcting && eligible.isEmpty()
    val locked = draft.lockedValues
    val count = if (draft.allGreenhouses && draft.baseVersion == null) draft.splitIds.size.coerceAtLeast(1) else 1

    FarmFormFrame(errors = state.errors, order = AssetBuyErrorOrder, scrollKey = "asset-buy-${draft.id}", header = {
        Column {
            FarmFormHeader(if (draft.baseVersion == null) "Catat aset" else "Koreksi aset", state.saved, "asset-buy-draft-status", "asset-buy-close", cancel,
                !state.busy, showDraftStatus = false, closeLabel = "Batal")
            Text("Alat atau bangunan yang dipakai beberapa musim. Penyusutannya dibagi otomatis saat musim ditutup.",
                Modifier.padding(start = 56.dp, end = FarmSpace.Small).testTag("asset-buy-about"),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!empty) Spacer(Modifier.height(FarmSpace.Medium))
            if (!empty) FarmEntrySteps(1)
        }
    }, bar = {
        if (!empty) FarmFormBar("asset-buy-cancel", cancel, "asset-buy-review", "Simpan", { vm.review(reviewProblems(draft, eligible, correcting)) },
            enabled = !state.busy, busy = state.busy, saveLabel = "Batal")
    }) {
        if (empty) {
            FarmEmptyState(FarmIcon.Greenhouse, "Belum ada greenhouse di musim ini", "Tambahkan greenhouse ke musim berjalan untuk mencatat aset.",
                Modifier.testTag("asset-buy-no-greenhouse"), tone = FarmTone.Amber)
            return@FarmFormFrame
        }

        FarmFormSection("Greenhouse", sectionStatus(listOf("greenhouse"), state.errors, draft.greenhouseId.isNotBlank()), FarmIcon.Greenhouse, FarmTone.Neutral, "Wajib") {
            if (season != null) Text(season.name, style = MaterialTheme.typography.bodyMedium)
            if (correcting) {
                val name = greenhouses.firstOrNull { it.optString("id") == draft.greenhouseId }?.optString("name")?.ifBlank { null } ?: "Greenhouse"
                FarmFact("Greenhouse", name, Modifier.testTag("asset-buy-gh-fixed"))
                Text("Greenhouse tidak bisa diganti. Untuk greenhouse lain, batalkan aset ini lalu catat ulang.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                state.errors["greenhouse"]?.let { FieldError(it) }
            } else GreenhousePicker(if (draft.allGreenhouses) ALL else draft.greenhouseId.ifBlank { null },
                eligible.map { (id, name) -> option(id, name) } + (if (AssetBuyOptions.canPickAll(eligible)) listOf(option(ALL, "Semua GH")) else emptyList()),
                "asset-buy-gh", error = state.errors["greenhouse"], showLabel = false) { id ->
                if (id == ALL) vm.edit { AssetBuyOptions.pickAll(it, eligible) } else vm.edit { AssetBuyOptions.pickGreenhouse(it, id) }
            }
            if (draft.allGreenhouses && !correcting) Text(AssetBuyOptions.splitNote(draft, eligible),
                Modifier.testTag("asset-buy-split-note"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        FarmFormSection("Aset", sectionStatus(listOf("name", "cost", "life", "residual"), state.errors,
            draft.name.isNotBlank() && draft.cost.isNotBlank() && draft.lifeYears.isNotBlank() && draft.residual.isNotBlank()), FarmIcon.Asset, FarmTone.Neutral, "Wajib") {
            FinanceField("Nama aset", draft.name, { value -> vm.edit { it.copy(name = value.take(150)) } }, "asset-buy-name", state.errors["name"],
                hint = "Misalnya mesin diesel, tandon atau sewa bangunan.")
            state.depreciatedIn?.takeIf { locked }?.let {
                Notice("Sudah disusutkan di $it. Untuk mengubah harga, nilai sisa, usia atau tanggal beli, buka kembali musim itu.")
            }
            FinanceField(if (count > 1) "Harga total" else "Harga", draft.cost, { value -> vm.edit { it.copy(cost = value) } }, "asset-buy-cost", state.errors["cost"],
                KeyboardType.Decimal, enabled = !locked, prominent = true, visual = IdrGrouping,
                leadingIcon = { Text("Rp", color = MaterialTheme.colorScheme.onSurfaceVariant) })
            FarmFieldPair({
                FinanceField("Usia pakai", draft.lifeYears, { value -> vm.edit { it.copy(lifeYears = value.filter(Char::isDigit).take(3)) } }, "asset-buy-life",
                    state.errors["life"], KeyboardType.Number, enabled = !locked, suffix = "tahun")
            }, {
                FinanceField(if (count > 1) "Nilai sisa total" else "Nilai sisa", draft.residual, { value -> vm.edit { it.copy(residual = value) } }, "asset-buy-residual",
                    state.errors["residual"], KeyboardType.Decimal, hint = "Nilai jual perkiraan saat usia pakai habis. Boleh 0.", enabled = !locked,
                    visual = IdrGrouping, leadingIcon = { Text("Rp", color = MaterialTheme.colorScheme.onSurfaceVariant) })
            }, minPairWidth = 360.dp)
            AssetBuyOptions.perSeason(draft.cost, draft.residual, draft.lifeYears, count)?.let { estimate ->
                Text("Penyusutan kira-kira ${FarmFormat.money(estimate)} per musim${if (count > 1) " per greenhouse" else ""}.",
                    Modifier.testTag("asset-buy-estimate"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        FarmFormSection("Waktu beli", sectionStatus(listOf("paid_at", "notes", "reason"), state.errors, draft.date.isNotBlank()), FarmIcon.Calendar, FarmTone.Neutral, "Wajib") {
            FarmFieldPair({ FinanceDateField("Tanggal beli", draft.date, { value -> vm.edit { it.copy(date = value) } }, "asset-buy-date", state.errors["paid_at"],
                hint = "Tanggal ini juga menjadi awal pemakaian.", enabled = !locked) },
                { FinanceTimeField("Jam (WIB)", draft.time, { value -> vm.edit { it.copy(time = value) } }, "asset-buy-time", enabled = !locked) }, minPairWidth = 320.dp)
            if (runCatching { com.inofarm.jogja.core.cultivation.ManualTime.afterToday(draft.paidAt()) }.getOrDefault(false))
                FarmInfoNote("Tanggal beli masih akan datang. Saat disimpan, aset dan pembayarannya langsung tercatat.")
            FinanceField("Catatan (opsional)", draft.notes, { value -> vm.edit { it.copy(notes = value) } }, "asset-buy-notes", state.errors["notes"], singleLine = false)
            if (draft.baseVersion != null) FinanceField("Alasan koreksi (opsional)", draft.reason, { value -> vm.edit { it.copy(reason = value) } },
                "asset-buy-reason", state.errors["reason"], singleLine = false)
        }

        state.errors.filterKeys { it !in AssetBuyErrorOrder.dropLast(1) }.values.distinct().forEach { Notice(it, true) }
        state.errors["form"]?.let { Notice(it, true) }
        state.message?.let { Notice(it, true) }
    }
}

/** Problems only the screen can see: a greenhouse that is no longer active. */
private fun reviewProblems(draft: AssetBuyDraft, eligible: List<Pair<String, String>>, correcting: Boolean): Map<String, String> = buildMap {
    if (!correcting && !draft.allGreenhouses && draft.greenhouseId.isNotBlank() && eligible.none { it.first == draft.greenhouseId })
        put("greenhouse", "Greenhouse ini tidak aktif lagi. Pilih greenhouse lain.")
}

/** Ringkasan, step 2 of 2: the asset, where it goes and, for Semua GH, each greenhouse's part. */
@Composable fun AssetBuyReview(state: AssetBuyState, greenhouses: List<JSONObject>, onBack: () -> Unit, onQueue: () -> Unit) {
    val draft = state.draft ?: return
    val eligible = remember(greenhouses) { AssetBuyOptions.eligible(greenhouses) }
    val shares = if (draft.allGreenhouses && draft.baseVersion == null) AssetBuyOptions.splitShares(draft, eligible) else emptyList()
    val name = greenhouses.firstOrNull { it.optString("id") == draft.greenhouseId }?.optString("name")?.ifBlank { null } ?: "Greenhouse"
    val where = if (shares.isNotEmpty()) "Semua GH" else name
    val money = { text: String -> runCatching { FarmFormat.money(AssetBuyDraft.money(text)) }.getOrDefault("Belum lengkap: $text") }
    FarmReviewFrame("aset", where, FarmIcon.Asset, state.busy, "asset-buy-queue", "asset-buy-back", onBack, onQueue, summary = true,
        strip = where to "Penyusutan dibagi saat musim ditutup") {
        FarmFormSection("Rincian") {
            FarmFact("Nama aset", draft.name.trim())
            FarmFact(if (shares.isNotEmpty()) "Harga total" else "Harga", money(draft.cost), Modifier.testTag("asset-buy-cost-fact"), prominent = true)
            FarmFact("Usia pakai", "${draft.lifeYears.trim()} tahun")
            FarmFact(if (shares.isNotEmpty()) "Nilai sisa total" else "Nilai sisa", money(draft.residual))
            FarmFact("Greenhouse", if (shares.isNotEmpty()) "Semua GH (${shares.size} greenhouse)" else where)
            FarmFact("Tanggal beli", whenLabel(draft.date, draft.time))
            AssetBuyOptions.perSeason(draft.cost, draft.residual, draft.lifeYears, shares.size.coerceAtLeast(1))?.let {
                FarmFact(if (shares.isNotEmpty()) "Penyusutan per musim per GH" else "Penyusutan per musim", "kira-kira ${FarmFormat.money(it)}",
                    Modifier.testTag("asset-buy-estimate-fact"))
            }
            if (draft.notes.isNotBlank()) FarmFact("Catatan", draft.notes)
            if (draft.reason.isNotBlank()) FarmFact("Alasan koreksi", draft.reason)
        }
        if (shares.isNotEmpty()) FarmFormSection("Pembagian per greenhouse") {
            shares.forEach { share ->
                FarmFact(share.name, "${FarmFormat.money(share.cost)} · sisa ${FarmFormat.money(share.residual)}", Modifier.testTag("asset-buy-share"))
            }
            Text("Dibagi rata. Sisa sen masuk ke greenhouse terakhir.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (state.replaceRejected) Notice("Perbaikan ini dikirim sebagai catatan baru. Catatan yang ditolak tetap ada di riwayat.")
    }
}
