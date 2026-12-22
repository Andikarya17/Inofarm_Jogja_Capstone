package com.inofarm.jogja.feature.activities

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.FarmIcon
import com.inofarm.jogja.core.design.FarmTone
import com.inofarm.jogja.core.design.WorkerFormActions
import com.inofarm.jogja.core.design.measureText
import com.inofarm.jogja.core.design.workerReviewActions
import com.inofarm.jogja.feature.SummaryPart
import com.inofarm.jogja.feature.activities.domain.EntryDraft
import com.inofarm.jogja.feature.activities.domain.MaterialDraft
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.rememberEntryCancel
import com.inofarm.jogja.feature.whenLabel
import org.json.JSONObject
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The bar of the greenhouse-by-greenhouse nutrition check, when the entry form runs inside it. */
internal class EntryRun(val step: Int, val names: List<String>, val mainLabel: String, val onSkip: () -> Unit, val onMain: () -> Unit)

internal val SprayPeriods = linkedMapOf("morning" to "Pagi", "afternoon" to "Sore")
internal val MeasureMoments = linkedMapOf("before_injection" to "Sebelum inject", "after_injection" to "Sesudah inject")


/** Sown plantings of the entry's season, one per variety, named after the variety (K2: groups are not shown). */
internal fun CultivationUiState.entryVarieties(entry: EntryDraft, today: LocalDate = LocalDate.now(com.inofarm.jogja.feature.activities.domain.ActivityDraft.WIB)): List<JSONObject> =
    groups.filter {
        it.optString("season_id") == entry.seasonId && it.optBoolean("active", true) &&
            runCatching { LocalDate.parse(it.getString("sowing_date")) <= today }.getOrDefault(false)
    }.sortedBy { it.optString("sowing_date") + it.optString("name") }.map { group ->
        val name = varieties.firstOrNull { it.optString("id") == group.optString("variety_id") }?.optString("name") ?: group.optString("name")
        JSONObject().put("id", group.getString("id")).put("name", name)
    }

/**
 * "HST 30 · diisi 17 Nov": the plant age as Inofarm last typed it on this device's records (K6), or null. [except] is the
 * entry being filled in: it autosaves, so without it the form would show its own typing as the last recorded age.
 */
internal fun lastTypedAge(records: List<LocalRecord>, greenhouse: String, except: String? = null): String? = records
    .filter { except == null || it.id != except && it.body.optString("entry_batch_id") != except }
    .filter { it.kind == "activity" && it.greenhouseId == greenhouse && it.body.optString("record_state", "active") == "active" }
    .mapNotNull { row ->
        val form = row.body.optJSONObject("_local_form")
        val basis = (form ?: row.body).optString("age_basis").takeIf { it == "hss" || it == "hst" } ?: return@mapNotNull null
        val day = (form ?: row.body).optString("age_day").takeIf { it.isNotBlank() && it != "null" } ?: return@mapNotNull null
        val at = runCatching { OffsetDateTime.parse(row.body.optString("occurred_at")) }.getOrNull() ?: return@mapNotNull null
        Triple(at, basis, day)
    }.maxByOrNull { it.first }?.let { (at, basis, day) ->
        "${basis.uppercase()} $day · diisi ${at.atZoneSameInstant(com.inofarm.jogja.feature.activities.domain.ActivityDraft.WIB)
            .format(DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("id-ID")))}"
    }

/**
 * What the day already holds, one line per time and recorder: "08.10 · Sari: Pengukuran, Nutrisi AB Mix". [own] is the
 * entry being filled in. A section still on its way has no recorder name yet, so it was typed on this phone: "Anda".
 */
internal fun dayEntryLines(records: List<LocalRecord>, own: String): List<String> = records
    .filter { it.body.optString("entry_batch_id") != own }
    .mapNotNull { row -> runCatching { OffsetDateTime.parse(row.body.getString("occurred_at")) }.getOrNull()?.let { it to row } }
    .sortedBy { it.first }
    .groupBy({ (at, row) ->
        at.atZoneSameInstant(com.inofarm.jogja.feature.activities.domain.ActivityDraft.WIB).format(DateTimeFormatter.ofPattern("HH.mm")) to
            (row.body.optString("recorded_by_name").takeUnless { it.isBlank() || it == "null" } ?: "Anda")
    }) { (_, row) -> EntryDraft.scheduleSection(row.body.optString("activity_type")) }
    .map { (head, sections) -> "${head.first} · ${head.second}: ${sections.distinct().joinToString(", ")}" }

internal fun CultivationUiState.materialName(id: String): String? = materials.firstOrNull { it.optString("id") == id }?.optString("name")
internal fun CultivationUiState.unitName(id: String): String? = units.firstOrNull { it.optString("id") == id }?.optString("name")

internal fun entrySeasonDetail(context: CultivationUiState, entry: EntryDraft): String? {
    val season = context.seasons.firstOrNull { it.optString("id") == entry.seasonId }
    val name = season?.optString("farm_season_name")?.takeUnless { it.isBlank() || it == "null" }
        ?: season?.optString("name")?.takeUnless { it.isBlank() || it == "null" }
    val start = context.groups.filter { it.optString("season_id") == entry.seasonId &&
        it.optString("greenhouse_id") == entry.greenhouseId && it.optBoolean("active", true) }
        .map { it.optString("sowing_date") }.distinct().singleOrNull()
        ?.let { value -> runCatching { LocalDate.parse(value) }.getOrNull() }
    val sowing = start?.format(DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("id-ID")))?.let { "semai $it" }
    return listOfNotNull(name, sowing).joinToString(" · ").ifBlank { null }
}

@Composable
internal fun EntryForm(state: ActivityUiState, context: CultivationUiState, vm: ActivityViewModel, worker: Boolean, run: EntryRun? = null) {
    val entry = state.entry ?: return
    val greenhouse = context.greenhouses.find { it.optString("id") == entry.greenhouseId }?.optString("name") ?: "Greenhouse terakhir tersimpan"
    val varieties = context.entryVarieties(entry)
    val cancel = if (worker || run != null) null else rememberEntryCancel(state.busy, vm::entryChanged, vm::cancelEntry)
    val names = varieties.map { it.getString("id") to it.getString("name") }
    val title = listOf(greenhouse, names.joinToString(" dan ") { it.second }).filter(String::isNotBlank).joinToString(" · ")
    val today = LocalDate.now(com.inofarm.jogja.feature.activities.domain.ActivityDraft.WIB).toString()
    val recorded by produceState(emptyList<LocalRecord>(), entry.seasonId, entry.date, state.records) { value = vm.dayRecords(entry.seasonId, entry.date) }
    val dayNotice = dayEntryLines(recorded, entry.id).takeIf { it.isNotEmpty() }?.let { lines ->
        (if (entry.date == today) "Hari ini sudah ada isian" else "Tanggal ini sudah ada isian") to
            lines.joinToString("\n") + "\nCatat yang belum ada saja. Isian Anda digabung ke isian itu."
    }
    val actions = when {
        run != null -> WorkerFormActions(vm::saveEntryAndClose, "Lewati", "nutrition-run-skip",
            run.mainLabel, "nutrition-run-next", state.saved)
        worker -> WorkerFormActions(vm::saveEntryAndClose, "Simpan sebagai draf", "finance-save-draft",
            "Periksa", "finance-review", state.saved)
        else -> null
    }
    BotanicalActivityContent(entry, state.errors, state.message, state.busy, title, entrySeasonDetail(context, entry),
        lastTypedAge(state.records, entry.greenhouseId, entry.id),
        run?.onSkip ?: cancel ?: vm::saveEntryAndClose, run?.onMain ?: vm::reviewEntry, vm::editEntry,
        varieties = names.map { it.first }.toSet(), workerActions = actions, run = run, dayNotice = dayNotice,
        nutrition = { BotanicalNutrition(entry, state.errors, context::materialName, context::unitName, vm::editEntry) },
        spray = { BotanicalSpray(entry, state.errors, context.materials.filter { it.optString("greenhouse_id") == entry.greenhouseId &&
            it.optBoolean("active", true) && it.optString("purpose") == "spray" }.map { it.getString("id") to it.optString("name") },
            names, context::unitName, vm::editEntry) })
}
internal fun entryMaterialText(context: CultivationUiState, row: MaterialDraft): String {
    val name = context.materials.firstOrNull { it.optString("id") == row.materialId }?.optString("name") ?: row.name.trim().ifBlank { "Bahan" }
    val unit = context.units.firstOrNull { it.optString("id") == row.unitId }?.optString("name") ?: row.unitName.ifBlank { null }
    return if (row.quantity.isBlank()) name else "$name ${row.quantity}${unit?.let { " $it" }.orEmpty()}"
}

/**
 * The manager summary rows of an entry (mockup RingkasanForm), shared by Ringkasan before saving and by the entry page
 * in Riwayat. The age row names the greenhouse instead of "seluruh greenhouse" (revisi pengguna 11 Des 2026).
 */
internal fun entrySummaryParts(entry: EntryDraft, context: CultivationUiState, greenhouse: String): List<SummaryPart> {
    val names = context.entryVarieties(entry).associate { it.getString("id") to it.getString("name") }
    fun material(row: MaterialDraft) = entryMaterialText(context, row)
    return buildList {
        add(SummaryPart(FarmIcon.Leaf, FarmTone.Good, "Umur tanaman", listOf("${entry.ageBasis.uppercase()} ${entry.ageDay} · $greenhouse"), "summary-age"))
        if (entry.hasMeasurement) add(SummaryPart(FarmIcon.Droplet, FarmTone.Info, "Pengukuran", entry.measurements.filter { it.filled }.map { block ->
            listOfNotNull(MeasureMoments[block.moment]?.let { "$it:" }, "EC ${measureText(block.ec)}", block.ppm.takeIf { it.isNotBlank() }?.let { "· PPM ${measureText(it)}" },
                block.ph.takeIf { it.isNotBlank() }?.let { "· pH ${measureText(it)}" }, block.waterTemperature.takeIf { it.isNotBlank() }?.let { "· suhu air $it °C" }).joinToString(" ")
        }, "summary-measurement"))
        if (entry.nutritionMaterials.isNotEmpty()) add(SummaryPart(FarmIcon.Flask, FarmTone.Good, "Nutrisi AB Mix", entry.nutritionMaterials.map(::material), "summary-nutrition"))
        if (entry.hasSpray) add(SummaryPart(FarmIcon.Spray, FarmTone.Info, "Penyemprotan",
            listOf("${com.inofarm.jogja.feature.dayText(entry.sprayDate)} · ${SprayPeriods[entry.sprayPeriod].orEmpty()}",
                entry.sprayGroups.sorted().joinToString(", ") { names[it] ?: "Varietas" } + ": " + entry.spray.joinToString(", ", transform = ::material)), "summary-spray"))
        if (entry.stage.isNotBlank()) add(SummaryPart(FarmIcon.Leaf, FarmTone.Good, "Stadia/Fase", listOf(entry.stage), "summary-stage"))
        if (entry.notes.isNotBlank()) add(SummaryPart(FarmIcon.Edit, FarmTone.Neutral, "Catatan", listOf(entry.notes), "summary-notes"))
    }
}

/** Manager Ringkasan and worker Periksa: every section the entry will send, before it is saved. */
@Composable
internal fun EntryReview(state: ActivityUiState, context: CultivationUiState, vm: ActivityViewModel, worker: Boolean) {
    val entry = state.entry ?: return
    val greenhouse = context.greenhouses.find { it.optString("id") == entry.greenhouseId }?.optString("name") ?: "Greenhouse terakhir tersimpan"
    val names = context.entryVarieties(entry).associate { it.getString("id") to it.getString("name") }
    val title = (listOf(greenhouse) + names.values).joinToString(" · ")
    val rows = activityRows(entry, context::materialName, context::unitName, names)
    BotanicalActivityReview(entry, title, entrySeasonDetail(context, entry), state.busy, state.message, rows,
        vm::backToForm, vm::queueEntry, workerActions = if (worker) workerReviewActions(vm::backToForm) else null)
}
