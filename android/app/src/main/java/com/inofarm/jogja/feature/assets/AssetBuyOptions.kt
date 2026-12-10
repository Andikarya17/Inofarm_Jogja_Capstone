package com.inofarm.jogja.feature.assets

import com.inofarm.jogja.core.contracts.WireContract
import com.inofarm.jogja.feature.expenses.SpendOptions
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID

/** One greenhouse's part of a Semua GH purchase, for Ringkasan. */
data class AssetShare(val name: String, val cost: BigDecimal, val residual: BigDecimal)

/** What the Catat aset form offers: active greenhouses (season or not), Semua GH and the per-season estimate. */
object AssetBuyOptions {
    /** Seasons a year, as in Excel Inofarm; the server's DepreciationPerSeason uses the same. */
    const val SEASONS_PER_YEAR = 4

    /** Active cached greenhouses as id to name, in the order the server splits (name, then id). */
    fun eligible(greenhouses: List<JSONObject>): List<Pair<String, String>> =
        greenhouses.filter { it.optBoolean("active", true) && it.optString("id").isNotBlank() }
            .map { it.optString("id") to it.optString("name") }.distinctBy { it.first }
            .sortedWith(compareBy<Pair<String, String>>({ it.second }, { it.first }))

    fun canPickAll(eligible: List<Pair<String, String>>): Boolean = eligible.size >= 2

    fun pickGreenhouse(draft: AssetBuyDraft, id: String): AssetBuyDraft =
        draft.copy(greenhouseId = id, allGreenhouses = false, splitIds = emptyMap(), entryBatchId = "")

    /**
     * Semua GH: ids are made once (the main greenhouse keeps the draft's id) and kept while the set of greenhouses stays,
     * so a resend after a refusal sends the same ids.
     */
    fun pickAll(draft: AssetBuyDraft, eligible: List<Pair<String, String>>): AssetBuyDraft {
        require(eligible.size >= 2) { "Semua GH butuh dua greenhouse atau lebih." }
        val main = eligible.firstOrNull { it.first == draft.greenhouseId }?.first ?: eligible.first().first
        val keep = draft.splitIds.keys == eligible.map { it.first }.toSet() && draft.splitIds[main] == draft.id &&
            runCatching { WireContract.uuid(draft.entryBatchId) }.isSuccess
        val ids = if (keep) draft.splitIds else eligible.associate { (gh, _) -> gh to if (gh == main) draft.id else UUID.randomUUID().toString() }
        return draft.copy(greenhouseId = main, allGreenhouses = true, splitIds = ids,
            entryBatchId = if (keep) draft.entryBatchId else UUID.randomUUID().toString())
    }

    /** A new Semua GH draft whose active greenhouses changed gets a new split; null when nothing changes. */
    fun refreshSplit(draft: AssetBuyDraft, eligible: List<Pair<String, String>>): AssetBuyDraft? {
        if (!draft.allGreenhouses || draft.baseVersion != null) return null
        if (draft.splitIds.keys == eligible.map { it.first }.toSet()) return null
        return if (eligible.size >= 2) pickAll(draft.copy(splitIds = emptyMap()), eligible)
        else draft.copy(allGreenhouses = false, splitIds = emptyMap(), entryBatchId = "", greenhouseId = eligible.singleOrNull()?.first ?: "")
    }

    /**
     * Names every greenhouse a Semua GH purchase goes to, by name, before Ringkasan: Semua GH is every active greenhouse of
     * the farm, not only the season's (QA 10 Dec 2026).
     */
    fun splitNote(draft: AssetBuyDraft, eligible: List<Pair<String, String>>): String {
        val names = eligible.filter { it.first in draft.splitIds }.map { it.second }
        return "Dibagi rata ke ${names.size} GH aktif: ${names.joinToString(", ")}. Harga dan nilai sisa ikut dibagi."
    }

    fun shares(total: BigDecimal, orderedIds: List<String>): Map<String, BigDecimal> = SpendOptions.shares(total, orderedIds)

    /** Ringkasan of Semua GH: price and residual per greenhouse, in the server's split order. */
    fun splitShares(draft: AssetBuyDraft, eligible: List<Pair<String, String>>): List<AssetShare> {
        val cost = runCatching { AssetBuyDraft.money(draft.cost) }.getOrNull() ?: return emptyList()
        val residual = runCatching { AssetBuyDraft.money(draft.residual) }.getOrNull() ?: return emptyList()
        if (draft.splitIds.isEmpty() || cost.signum() <= 0) return emptyList()
        val names = eligible.toMap()
        val ordered = draft.splitIds.keys.sortedWith(compareBy<String>({ names[it] ?: "" }, { it }))
        val costs = shares(cost, ordered)
        val residuals = shares(residual, ordered)
        return ordered.map { AssetShare(names[it] ?: "Greenhouse", costs.getValue(it), residuals.getValue(it)) }
    }

    /** Rough depreciation a season per greenhouse, shown under the form: (price − residual) ÷ life ÷ 4 ÷ greenhouses, HALF_UP. */
    fun perSeason(cost: String, residual: String, life: String, count: Int): BigDecimal? {
        val price = runCatching { AssetBuyDraft.money(cost) }.getOrNull() ?: return null
        val rest = runCatching { AssetBuyDraft.money(residual) }.getOrNull() ?: return null
        val years = life.trim().toIntOrNull()?.takeIf { it in 1..100 } ?: return null
        if (price.signum() <= 0 || rest > price || count < 1) return null
        return (price - rest).divide(BigDecimal(years.toLong() * SEASONS_PER_YEAR * count), 2, RoundingMode.HALF_UP)
    }
}
