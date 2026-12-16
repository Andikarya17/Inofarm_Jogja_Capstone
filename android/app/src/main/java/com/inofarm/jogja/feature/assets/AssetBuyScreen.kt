package com.inofarm.jogja.feature.assets

import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.expenses.ALL_HOUSES
import com.inofarm.jogja.feature.expenses.EligibleGh
import com.inofarm.jogja.feature.expenses.HouseChoice
import com.inofarm.jogja.feature.expenses.LocalHouseVariety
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
    // A Semua GH split follows the active greenhouses of the season.
    LaunchedEffect(eligible, correcting, season?.id, draft.id) {
        if (correcting || eligible.isEmpty()) return@LaunchedEffect
        if (season != null && draft.farmSeasonId.isBlank()) vm.settle { it.copy(farmSeasonId = season.id) }
        if (draft.greenhouseId.isBlank() || (!draft.allGreenhouses && eligible.none { it.first == draft.greenhouseId }))
            vm.settle { AssetBuyOptions.pickGreenhouse(it, eligible.singleOrNull()?.first.orEmpty()) }
        else AssetBuyOptions.refreshSplit(draft, eligible)?.let { refreshed -> vm.edit { refreshed.copy(farmSeasonId = it.farmSeasonId) } }
    }
    val variety = LocalHouseVariety.current
    val houses = eligible.map { (id, name) -> HouseChoice(id, name, variety(id)) } +
        (if (AssetBuyOptions.canPickAll(eligible)) listOf(HouseChoice(ALL_HOUSES, "Semua GH", eligible.joinToString(", ") { it.second })) else emptyList())
    BotanicalForm(if (draft.baseVersion == null) "Beli aset" else "Koreksi aset", 1, state.busy, cancel,
        { vm.review(reviewProblems(draft, eligible, correcting)) }, "botanical-asset", errors = state.errors, message = state.message,
        scrollKey = "asset-buy-${draft.id}", closeTag = "asset-buy-close", backTag = "asset-buy-cancel", saveTag = "asset-buy-review") {
        if (draft.baseVersion != null) BotanicalBanner("Mengoreksi ${draft.name.ifBlank { "aset ini" }}. Catatan lama tetap tersimpan sebagai jejak.", BannerTone.Info, icon = BotanicalIcon.Pencil)
        BotanicalScope("Aset kebun", season?.name ?: "Alat atau bangunan yang dipakai beberapa musim", BotanicalIcon.Asset)
        BotanicalAssetCard(draft, "Aset", houses, state.errors.filterKeys { it != "form" }, "asset-buy-", null, { id ->
            if (id == ALL_HOUSES) vm.edit { AssetBuyOptions.pickAll(it, eligible) } else vm.edit { AssetBuyOptions.pickGreenhouse(it, id) }
        }, fixedHouse = if (correcting) greenhouses.firstOrNull { it.optString("id") == draft.greenhouseId }?.optString("name")?.ifBlank { null } ?: "Greenhouse" else null,
            depreciatedIn = state.depreciatedIn) { change -> vm.edit(change) }
        state.errors["form"]?.let { BotanicalBanner(it, BannerTone.Bad) }
    }
}

/** A new purchase of one to five assets (Fase 2, spec "Yang dilihat pengelola"; several at once since 14 Dec 2026). */
@Composable internal fun AssetBatchForm(state: AssetBatchState, vm: AssetBatchViewModel, eligible: List<EligibleGh>) {
    val items = state.items ?: return
    val variety = LocalHouseVariety.current
    val cancel = rememberEntryCancel(state.busy, vm::hasChanges, vm::cancel)
    LaunchedEffect(eligible) { eligible.singleOrNull()?.let(vm::settle) }
    // Semua GH: the greenhouses of one running season, the one the first asset is in when it has two or more.
    val together = remember(eligible, items.first().farmSeasonId) {
        eligible.groupBy { it.farmSeasonId }.let { it[items.first().farmSeasonId]?.takeIf { rows -> rows.size >= 2 } ?: it.values.firstOrNull { rows -> rows.size >= 2 } }.orEmpty()
    }
    val houses = eligible.map { HouseChoice(it.id, it.name, variety(it.id)) } +
        (if (together.isEmpty()) emptyList() else listOf(HouseChoice(ALL_HOUSES, "Semua GH", together.joinToString(", ") { it.name })))
    BotanicalAssetsContent(items, state.errors, state.message, state.busy, houses, eligible.isEmpty(), cancel, vm::review, { draft, house ->
        vm.edit { all -> all.map { row ->
            if (row.id != draft) row
            else if (house == ALL_HOUSES) AssetBuyOptions.pickAll(row, together.map { it.id to it.name }).copy(farmSeasonId = together.first().farmSeasonId)
            else AssetBuyOptions.pickGreenhouse(row, house).copy(farmSeasonId = eligible.first { it.id == house }.farmSeasonId)
        } }
    }, vm::edit)
}

@Composable internal fun AssetBatchReview(state: AssetBatchState, vm: AssetBatchViewModel, eligible: List<EligibleGh>) {
    val items = state.items ?: return
    val names = eligible.associate { it.id to it.name }
    BotanicalAssetsReview(items, { draft -> if (draft.allGreenhouses) draft.splitIds.keys.mapNotNull { names[it] }.sorted().joinToString(" dan ") else names[draft.greenhouseId] ?: "Greenhouse" },
        state.busy, state.message, vm::backToForm, vm::queue)
}

/** Problems only the screen can see: a greenhouse that is no longer active. */
private fun reviewProblems(draft: AssetBuyDraft, eligible: List<Pair<String, String>>, correcting: Boolean): Map<String, String> = buildMap {
    if (!correcting && !draft.allGreenhouses && draft.greenhouseId.isNotBlank() && eligible.none { it.first == draft.greenhouseId })
        put("greenhouse", "Greenhouse ini tidak aktif lagi. Pilih greenhouse lain.")
}

/** Ringkasan, step 2 of 2: the asset, where it goes and, for Semua GH, each greenhouse's part. */
@Composable fun AssetBuyReview(state: AssetBuyState, greenhouses: List<JSONObject>, onBack: () -> Unit, onQueue: () -> Unit) {
    val draft = state.draft ?: return
    val names = greenhouses.associate { it.optString("id") to it.optString("name") }
    BotanicalAssetsReview(listOf(draft), { row -> if (row.allGreenhouses && row.baseVersion == null) row.splitIds.keys.mapNotNull { names[it] }.sorted().joinToString(" dan ")
        else names[row.greenhouseId] ?: "Greenhouse" }, state.busy, state.message ?: if (state.replaceRejected)
            "Perbaikan ini dikirim sebagai catatan baru. Catatan yang ditolak tetap ada di riwayat." else null, onBack, onQueue)
}
