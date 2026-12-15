package com.inofarm.jogja.feature.history

import androidx.compose.runtime.saveable.listSaver
import com.inofarm.jogja.core.contracts.OperationalKind
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.database.LocalHistoryFilter
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.BotanicalIcon
import com.inofarm.jogja.core.design.FarmFormat
import com.inofarm.jogja.core.design.dateLabel
import com.inofarm.jogja.core.design.dayMonthLabel
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.activities.domain.ActivityType
import com.inofarm.jogja.feature.activities.domain.EntryDraft
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.farmseason.FarmSeason
import com.inofarm.jogja.feature.harvest.varietyName
import com.inofarm.jogja.feature.sales.SaleDraft
import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetDateTime

/** The five kinds of Riwayat; [id] is also the saved chip and its test tag. */
internal enum class HistoryKind(val id: String, val label: String, val icon: BotanicalIcon, val record: OperationalKind) {
    Activity("activity", "Kegiatan", BotanicalIcon.Activity, OperationalKind.ACTIVITY),
    Measurement("measurement", "Pengukuran", BotanicalIcon.Drop, OperationalKind.ACTIVITY),
    Harvest("harvest", "Panen", BotanicalIcon.Harvest, OperationalKind.HARVEST),
    Cost("vc", "Biaya GH", BotanicalIcon.Expense, OperationalKind.EXPENSE),
    Sale("sale", "Penjualan dan pembayaran", BotanicalIcon.Tren, OperationalKind.SALE);

    companion object { fun of(id: String) = entries.firstOrNull { it.id == id } ?: Activity }
}

/**
 * What the Filter riwayat sheet holds, shared by the five kinds. [season] is a farm season id, [ALL] for every season,
 * or null for the running ones, which is how Riwayat opens.
 */
internal data class HistoryPick(val house: String? = null, val season: String? = null, val variety: String? = null, val status: String? = null,
    val range: String = "", val from: String = "", val until: String = "") {

    /** How many choices differ from the way Riwayat opens. */
    val count: Int get() = listOf(house != null, season != null, variety != null, status != null, range.isNotEmpty()).count { it }
    val dateError: String? get() {
        if (range != CUSTOM) return null
        val start = day(from); val end = day(until)
        return if (start == null && end == null) "Pilih tanggal awal atau tanggal akhir."
        else if (start != null && end != null && end.isBefore(start)) "Tanggal akhir tidak boleh sebelum tanggal awal." else null
    }

    fun span(today: LocalDate): Pair<String?, String?> = when (range) {
        WEEK -> today.minusDays(6).toString() to today.toString()
        CUSTOM -> day(from)?.toString() to day(until)?.toString()
        else -> null to null
    }

    companion object {
        const val ALL = "all"
        const val WEEK = "7"
        const val CUSTOM = "custom"
        val statuses = listOf("Terkirim", "Belum dicek", "Sesuai", "Perlu diperbaiki", "Belum terkirim", "Dibatalkan")
        private fun day(value: String) = runCatching { LocalDate.parse(value) }.getOrNull()
        val Saver = listSaver<HistoryPick, String>(
            save = { listOf(it.house.orEmpty(), it.season.orEmpty(), it.variety.orEmpty(), it.status.orEmpty(), it.range, it.from, it.until) },
            restore = { v -> HistoryPick(v[0].ifEmpty { null }, v[1].ifEmpty { null }, v[2].ifEmpty { null }, v[3].ifEmpty { null }, v[4], v[5], v[6]) })
    }
}

private fun JSONObject.word(key: String) = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

/** Turns a [HistoryPick] into the device query plus what only the record body can answer. */
internal object HistoryQuery {
    /** Farm season ids the pick stands for; null means no limit (the season list has not loaded, or Semua musim). */
    fun seasons(pick: HistoryPick, running: Set<String>?): Set<String>? = when (pick.season) { null -> running; HistoryPick.ALL -> null; else -> setOf(pick.season) }

    fun filter(kind: HistoryKind, pick: HistoryPick, running: Set<String>?, seasons: List<JSONObject>, groups: List<JSONObject>, varietyOf: (JSONObject) -> String?,
        today: LocalDate): LocalHistoryFilter {
        val (from, until) = pick.span(today)
        if (kind.record.financial) return LocalHistoryFilter(from = from, until = until)
        val members = HistorySeason.members(seasons(pick, running), seasons, groups)
        val own = pick.variety?.let { name -> groups.filter { varietyOf(it)?.trim().equals(name, ignoreCase = true) } }
        return LocalHistoryFilter(type = ActivityType.MEASUREMENT.wire.takeIf { kind == HistoryKind.Measurement }, from = from, until = until, greenhouseId = pick.house,
            groups = own?.map { it.optString("id") }?.toSet(),
            // Activities are recorded per greenhouse, so the variety's seasons bring in the rows without a planting group.
            groupSeasons = own?.takeIf { kind.record == OperationalKind.ACTIVITY }?.map { it.optString("season_id") }?.toSet(),
            memberSeasons = members?.first, memberGroups = members?.second)
    }

    /** True when the device query alone cannot answer [pick]. */
    fun needsBody(kind: HistoryKind, pick: HistoryPick) = kind.record.financial || pick.status != null

    fun keeps(kind: HistoryKind, pick: HistoryPick, running: Set<String>?, seasons: List<JSONObject>, record: LocalRecord, checks: Map<String, String>): Boolean {
        val body = record.body
        if (kind.record.financial) {
            if (kind == HistoryKind.Cost && (body.optBoolean("asset_purchase", false) || (body.word("cost_class") ?: "VC") != "VC" || body.word("cost_class") == null && body.optJSONObject("_local_form")?.optString("form") != "spend")) return false
            val lines = body.optJSONArray("lines")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
            val season = body.word("farm_season_id") ?: seasons.firstOrNull { it.optString("id") == body.word("season_id") }?.word("farm_season_id")
            val wanted = seasons(pick, running)
            // A record still on the device may not name its season yet; it stays visible.
            if (wanted != null && season != null && season !in wanted) return false
            if (pick.house != null && pick.house != record.greenhouseId && lines.none { it.word("greenhouse_id") == pick.house }) return false
            if (pick.variety != null && (kind == HistoryKind.Cost || lines.none { it.word("variety_name").equals(pick.variety, ignoreCase = true) })) return false
        }
        val status = recordStatus(listOf(record), checks).first
        return pick.status == null || status == pick.status || pick.status == "Belum terkirim" && status in setOf("Draf", "Perlu dicek")
    }
}

private fun recordDay(record: LocalRecord): String = listOf("occurred_at", "paid_at", "created_at").firstNotNullOfOrNull { record.body.word(it) }
    ?.let { runCatching { dateLabel(OffsetDateTime.parse(it).atZoneSameInstant(ActivityDraft.WIB).toLocalDate()) }.getOrNull() }
    ?: if (record.syncState == SyncState.LOCAL || record.syncState == SyncState.QUEUED) "Draf dan belum terkirim" else "Waktu belum tersedia"

/** Day cards of [records] for [kind]; parts of one Catat kegiatan entry are one line. */
internal fun historyDays(kind: HistoryKind, records: List<LocalRecord>, context: CultivationUiState, checks: Map<String, String>): List<Pair<String, List<RecordLine>>> {
    val days = LinkedHashMap<String, MutableList<RecordLine>>()
    records.groupBy(::recordDay).forEach { (day, list) ->
        groupEntries(list, kind.record).forEach { all ->
            // A reopened entry's own draft is not one of its parts.
            val group = all.filterNot { EntryDraft.isEntry(it.body) }.ifEmpty { all }
            // Readings have their own tab; an entry that holds nothing else is not repeated under Kegiatan.
            if (kind == HistoryKind.Activity && group.all { it.body.optString("activity_type") == "measurement" }) return@forEach
            days.getOrPut(day) { mutableListOf() } += when (kind) {
                HistoryKind.Harvest -> harvestLine(group.single(), context, checks)
                HistoryKind.Sale -> saleLine(group.single(), context)
                HistoryKind.Cost -> costLine(group.single(), context)
                else -> activityLine(group, context, checks, kind == HistoryKind.Measurement)
            }
        }
    }
    return days.map { it.key to it.value }
}

/** "2 penjualan · 1 belum lunas, sisa Rp200.000" over the records on screen. */
internal fun saleSummary(records: List<LocalRecord>): String {
    val live = records.filter { it.body.optString("record_state") != "cancelled" }
    if (live.isEmpty()) return "Penjualan, DP dan pelunasan musim ini."
    val due = live.mapNotNull { r ->
        val draft = runCatching { SaleDraft.from(r.id, r.greenhouseId, r.body, r.serverVersion) }.getOrNull()?.takeIf { !it.paid } ?: return@mapNotNull null
        val total = r.body.word("total_amount")?.toBigDecimalOrNull() ?: runCatching { draft.preview().total }.getOrNull() ?: BigDecimal.ZERO
        draft.balance(total) ?: total
    }
    return "${live.size} penjualan · " + if (due.isEmpty()) "semua lunas" else "${due.size} belum lunas, sisa ${FarmFormat.money(due.fold(BigDecimal.ZERO, BigDecimal::add))}"
}

/** Choices of the sheet. [houses] are id to "GH1 · Sweet Hami"; [seasons] are id to name, running ones first. */
internal class HistoryOptions(val houses: List<Pair<String, String>>, val seasons: List<Pair<String, String>>, val running: Set<String>, val varieties: List<String>) {
    /** One running season is shown by its own name; with more, "Musim berjalan" stands for all of them. */
    val shown: List<Pair<String, String>> = buildList {
        add(HistoryPick.ALL to "Semua musim")
        if (running.size != 1) add("" to "Musim berjalan")
        seasons.forEach { (id, name) -> add((if (running.size == 1 && id in running) "" else id) to name) }
    }
    fun seasonLabel(pick: HistoryPick) = shown.firstOrNull { it.first == pick.season.orEmpty() }?.second ?: "Musim berjalan"

    companion object {
        fun of(context: CultivationUiState, seasons: List<FarmSeason>): HistoryOptions = HistoryOptions(
            context.greenhouses.map { it.optString("id") to listOf(greenhouseChoiceName(it), sownNow(context, it.optString("id"))).filter { w -> w.isNotBlank() }.joinToString(" · ") },
            seasons.sortedWith(compareByDescending<FarmSeason> { it.open }.thenByDescending { it.startDate }).map { it.id to it.name }, seasons.filter { it.open }.map { it.id }.toSet(),
            context.varieties.filter { it.optBoolean("active", true) }.map { it.optString("name").trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() })
    }
}

/** Varieties growing in [house] now: "Sweet Hami dan Golden Aroma", or blank. */
internal fun sownNow(context: CultivationUiState, house: String): String {
    val open = context.seasons.filter { it.optString("greenhouse_id") == house && it.optString("status") == "open" }.map { it.optString("id") }
    return context.groups.filter { it.optString("season_id") in open && it.optBoolean("active", true) }.mapNotNull { varietyName(context, it) }.distinct().joinToString(" dan ")
}

/** "Semua GH · Musim 4 · diperbarui 09.12". */
internal fun historyScopeText(pick: HistoryPick, options: HistoryOptions, houseName: (String) -> String?, updated: String?): String = listOfNotNull(
    pick.house?.let { houseName(it) ?: "Greenhouse" } ?: "Semua GH", options.seasonLabel(pick), pick.variety, pick.status,
    when (pick.range) {
        HistoryPick.WEEK -> "7 hari terakhir"
        HistoryPick.CUSTOM -> listOfNotNull(runCatching { "dari " + dayMonthLabel(LocalDate.parse(pick.from)) }.getOrNull(), runCatching { "sampai " + dayMonthLabel(LocalDate.parse(pick.until)) }.getOrNull()).joinToString(" ").ifBlank { null }
        else -> null
    }, updated?.let { "diperbarui $it" }).joinToString(" · ")
