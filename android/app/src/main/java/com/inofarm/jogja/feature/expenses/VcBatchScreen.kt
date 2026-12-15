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
    val variety = LocalHouseVariety.current
    // Semua GH covers the season the purchase is already in, or the first running season with two greenhouses.
    val together = remember(eligible, batch.farmSeasonId) {
        (listOf(batch.farmSeasonId) + running.map { it.id }).map { SpendOptions.membersOf(eligible, it) }.firstOrNull { it.size >= 2 }.orEmpty()
    }
    LaunchedEffect(together) {
        if (batch.allHouses && together.isNotEmpty() && together.map { it.id } != batch.split.map { it.id }) vm.edit { it.copy(split = together) }
    }
    val houses = eligible.map { HouseChoice(it.id, it.name, variety(it.id)) } +
        (if (together.isEmpty()) emptyList() else listOf(HouseChoice(ALL_HOUSES, "Semua GH", "dibagi rata")))
    BotanicalSpendContent(batch, state.errors, state.message, state.busy, houses, running.firstOrNull { it.id == batch.farmSeasonId }?.name,
        state.sheetLoading, state.sheetError?.takeIf { state.sheetFor == batch.farmSeasonId }, seasons != null && eligible.isEmpty(),
        SpendActions(
            house = { id ->
                if (id == ALL_HOUSES) vm.edit { it.copy(split = together, greenhouseId = together.first().id, farmSeasonId = together.first().farmSeasonId) }
                else eligible.firstOrNull { it.id == id }?.let { gh -> vm.edit { it.copy(split = emptyList(), greenhouseId = gh.id, farmSeasonId = gh.farmSeasonId) } }
            },
            rows = { rows -> vm.edit { it.copy(rows = rows) } },
            date = { value -> vm.edit { it.copy(date = value) } }, time = { value -> vm.edit { it.copy(time = value) } },
            cancel = cancel, review = { vm.review() }, retry = { vm.loadSheet(batch.farmSeasonId, force = true) }))
}

/** Ringkasan, step 2 of 2: each row to be recorded and their total. */
@Composable fun VcBatchReview(state: VcBatchState, vm: VcBatchViewModel, seasons: List<FarmSeason>?, greenhouses: List<JSONObject>) {
    val batch = state.batch ?: return
    val name = greenhouses.firstOrNull { it.optString("id") == batch.greenhouseId }?.optString("name")?.ifBlank { null } ?: "Greenhouse"
    BotanicalSpendReview(batch, if (batch.allHouses) "Semua GH (${batch.split.joinToString(", ") { it.name }}), dibagi rata"
        else listOfNotNull(name, LocalHouseVariety.current(batch.greenhouseId)).joinToString(" · "), state.busy, state.message, vm::backToForm, vm::queue)
}
