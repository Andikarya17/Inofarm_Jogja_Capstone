package com.inofarm.jogja.feature.expenses

import com.inofarm.jogja.feature.farmseason.FarmSeason
import com.inofarm.jogja.feature.financehome.CostLine
import com.inofarm.jogja.feature.financehome.CostSheet
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID

/** An active greenhouse that is an open member of a running farm season, so a spend can be filed for it. */
data class EligibleGh(val id: String, val name: String, val farmSeasonId: String)

/** The sheet line a saved spend row was filed under, copied on the row; it may have left the sheet since. */
data class KeptLine(val id: String, val name: String, val costClass: String)

/** What the Belanja form offers: greenhouses, seasons and sheet lines, and the Semua GH split. */
object SpendOptions {
    /** First required sheet line; the server refuses it as a spend target. */
    const val DEPRECIATION_LINE = "Biaya penyusutan"

    private val order = compareBy<EligibleGh>({ it.name }, { it.id })

    fun runningSeasons(farmSeasons: List<FarmSeason>): List<FarmSeason> =
        farmSeasons.filter { it.open }.sortedWith(compareByDescending<FarmSeason> { it.startDate }.thenBy { it.name })

    /**
     * Active greenhouses with an open membership in a running season. A cached greenhouse row ([greenhouses]) that says
     * inactive wins over the member copy; a greenhouse missing from it is trusted as the member says.
     */
    fun eligibleGreenhouses(farmSeasons: List<FarmSeason>, greenhouses: List<JSONObject> = emptyList()): List<EligibleGh> {
        val inactive = greenhouses.filter { !it.optBoolean("active", true) }.map { it.optString("id") }.toSet()
        return runningSeasons(farmSeasons).flatMap { season ->
            season.members.filter { it.open && it.greenhouseActive && it.greenhouseId !in inactive }
                .map { EligibleGh(it.greenhouseId, it.greenhouseName, season.id) }
        }.distinctBy { it.id }.sortedWith(order)
    }

    /** Semua GH needs at least two greenhouses in that season. */
    fun canPickAll(eligible: List<EligibleGh>, farmSeasonId: String): Boolean =
        eligible.count { it.farmSeasonId == farmSeasonId } >= 2

    fun lines(sheet: CostSheet): List<CostLine> =
        sheet.lines.filterNot { it.name.trim().equals(DEPRECIATION_LINE, ignoreCase = true) }.sortedBy { it.sortOrder }

    /** Eligible greenhouses of [farmSeasonId], in the Semua GH order (name, then id). */
    fun membersOf(eligible: List<EligibleGh>, farmSeasonId: String): List<EligibleGh> = eligible.filter { it.farmSeasonId == farmSeasonId }

    /**
     * Greenhouse and farm season of a new form: [preferred] when it is eligible; otherwise the newest running season
     * with an eligible greenhouse ([lastSeason] first) and its greenhouse when it has only one, else none (the manager picks).
     */
    fun start(eligible: List<EligibleGh>, running: List<FarmSeason>, preferred: String?, lastSeason: String?): Pair<String, String> {
        eligible.firstOrNull { it.id == preferred }?.let { return it.id to it.farmSeasonId }
        val withMembers = runningSeasons(running).filter { season -> eligible.any { it.farmSeasonId == season.id } }
        val season = withMembers.firstOrNull { it.id == lastSeason } ?: withMembers.firstOrNull() ?: return "" to ""
        return (membersOf(eligible, season.id).singleOrNull()?.id ?: "") to season.id
    }

    /** One greenhouse; the sheet line stays when the farm season does. */
    fun pickGreenhouse(draft: SpendDraft, gh: EligibleGh): SpendDraft = draft.copy(greenhouseId = gh.id, allGreenhouses = false,
        farmSeasonId = gh.farmSeasonId, costLineId = if (gh.farmSeasonId == draft.farmSeasonId) draft.costLineId else "")

    /**
     * Semua GH of the draft's farm season. Ids are made once (the main greenhouse keeps the draft's id) and kept while the
     * set of greenhouses stays the same, so a resend after a refusal sends the same ids.
     */
    fun pickAll(draft: SpendDraft, eligible: List<EligibleGh>): SpendDraft {
        val members = membersOf(eligible, draft.farmSeasonId)
        require(members.size >= 2) { "Semua GH butuh dua greenhouse atau lebih." }
        val main = members.firstOrNull { it.id == draft.greenhouseId } ?: members.first()
        val keep = draft.splitIds.keys == members.map { it.id }.toSet() && draft.splitIds[main.id] == draft.id &&
            runCatching { com.inofarm.jogja.core.contracts.WireContract.uuid(draft.entryBatchId) }.isSuccess
        val ids = if (keep) draft.splitIds else members.associate { it.id to if (it.id == main.id) draft.id else UUID.randomUUID().toString() }
        return draft.copy(greenhouseId = main.id, allGreenhouses = true, splitIds = ids,
            entryBatchId = if (keep) draft.entryBatchId else UUID.randomUUID().toString())
    }

    /** Another running farm season: its own greenhouses and sheet, so greenhouse, Semua GH and the sheet line start over. */
    fun pickSeason(draft: SpendDraft, eligible: List<EligibleGh>, farmSeasonId: String): SpendDraft {
        if (draft.farmSeasonId == farmSeasonId) return draft
        return draft.copy(farmSeasonId = farmSeasonId, greenhouseId = membersOf(eligible, farmSeasonId).singleOrNull()?.id ?: "",
            allGreenhouses = false, splitIds = emptyMap(), entryBatchId = "", costLineId = "")
    }

    /** A new Semua GH draft whose season gained or lost a greenhouse gets a new split; null when nothing changes. */
    fun refreshSplit(draft: SpendDraft, eligible: List<EligibleGh>): SpendDraft? {
        if (!draft.allGreenhouses || draft.baseVersion != null) return null
        val members = membersOf(eligible, draft.farmSeasonId)
        if (draft.splitIds.keys == members.map { it.id }.toSet()) return null
        return if (members.size >= 2) pickAll(draft.copy(splitIds = emptyMap()), eligible)
        else draft.copy(allGreenhouses = false, splitIds = emptyMap(), entryBatchId = "", greenhouseId = members.singleOrNull()?.id ?: "")
    }

    /** Ringkasan of Semua GH: each greenhouse's part of the typed amount, in the order the server splits it. */
    fun splitShares(draft: SpendDraft, eligible: List<EligibleGh>): List<Pair<String, BigDecimal>> {
        val total = runCatching { SpendDraft.money(draft.amount) }.getOrNull() ?: return emptyList()
        if (draft.splitIds.isEmpty() || total.signum() <= 0) return emptyList()
        val names = eligible.associate { it.id to it.name }
        val ordered = draft.splitIds.keys.sortedWith(compareBy<String>({ names[it] ?: "" }, { it }))
        return shares(total, ordered).map { (id, part) -> (names[id] ?: "Greenhouse") to part }
    }

    /** The line of a saved spend row ([row] is the server copy); null for Lainnya or a row without one. */
    fun keptLine(row: JSONObject?): KeptLine? {
        if (row == null || row.isNull("cost_line_id") || row.isNull("cost_line_name")) return null
        val id = row.optString("cost_line_id"); val name = row.optString("cost_line_name")
        return if (id.isBlank() || name.isBlank()) null else KeptLine(id, name, row.optString("cost_class", "VC"))
    }

    /** "Untuk apa" chips: the sheet's lines, plus the corrected row's own line when it has left the sheet (the server keeps it). */
    fun lineChoices(lines: List<CostLine>, kept: KeptLine?): List<Pair<String, String>> =
        lines.map { it.id to it.name } + listOfNotNull(kept?.takeIf { k -> lines.none { it.id == k.id } }?.let { it.id to it.name })

    /** A chosen line that is no longer on the sheet and is not the corrected row's own line. */
    fun lineGone(draft: SpendDraft, lines: List<CostLine>, kept: KeptLine?): Boolean =
        !draft.other && draft.costLineId.isNotBlank() && lines.none { it.id == draft.costLineId } && kept?.id != draft.costLineId

    /** Even split in cents; leftover cents go to the last id of [orderedIds] (same rule as the server's SpendSplit). */
    fun shares(total: BigDecimal, orderedIds: List<String>): Map<String, BigDecimal> {
        require(orderedIds.isNotEmpty()) { "Daftar greenhouse kosong." }
        val cents = total.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).toBigIntegerExact()
        val count = orderedIds.size.toBigInteger()
        val base = cents.divide(count)
        val last = cents - base * (count - java.math.BigInteger.ONE)
        return orderedIds.mapIndexed { index, id ->
            id to BigDecimal(if (index == orderedIds.lastIndex) last else base).movePointLeft(2).setScale(2)
        }.toMap(LinkedHashMap())
    }
}

/** A server refusal as form errors. Keys arrive bare (`amount`) or prefixed (`operation.payload.amount`). */
object SpendErrors {
    private val fields = mapOf("amount" to "amount", "cost_line_id" to "line", "cost_line_name" to "other_name", "cost_class" to "other_class",
        "paid_at" to "paid_at", "notes" to "notes", "reason" to "reason", "greenhouse_id" to "greenhouse", "split" to "greenhouse",
        "entry_batch_id" to "greenhouse")

    fun fromServer(error: JSONObject?): Map<String, String> = buildMap {
        val all = error?.optJSONObject("field_errors") ?: return@buildMap
        all.keys().forEach { key ->
            val message = all.optJSONArray(key)?.optString(0) ?: all.optString(key)
            if (message.isBlank()) return@forEach
            val field = key.split('.').asReversed().firstNotNullOfOrNull { fields[it] } ?: "form"
            putIfAbsent(field, message)
        }
    }
}
