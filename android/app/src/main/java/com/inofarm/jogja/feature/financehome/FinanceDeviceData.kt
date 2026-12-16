package com.inofarm.jogja.feature.financehome

import com.inofarm.jogja.core.design.dayMonthLabel
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.sales.SaleStock
import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDate
import com.inofarm.jogja.feature.history.assetPurchase
import java.time.OffsetDateTime

/** The parts of Keuangan that come from records already on the phone. */
internal object FinanceDeviceData {
    private val months = listOf("Januari", "Februari", "Maret", "April", "Mei", "Juni", "Juli", "Agustus", "September", "Oktober", "November", "Desember")
    private fun JSONObject.word(key: String) = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
    private fun JSONObject.money(key: String) = word(key)?.toBigDecimalOrNull() ?: BigDecimal.ZERO
    private fun JSONObject.live() = optString("record_state", "active") == "active"
    private fun moment(value: String?) = value?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }
    private fun day(value: String?): LocalDate? = value?.let { runCatching { OffsetDateTime.parse(it).atZoneSameInstant(ActivityDraft.WIB).toLocalDate() }.getOrElse { _ -> runCatching { LocalDate.parse(value.take(10)) }.getOrNull() } }

    /** Month cash of every greenhouse, from the manager-home body. */
    fun cash(body: JSONObject?): FinanceCash? {
        val from = body?.word("from")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        val until = body.word("until")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        fun amount(key: String) = body.optJSONObject(key)?.word("amount")?.toBigDecimalOrNull()
        return FinanceCash("${months[from.monthValue - 1]} ${from.year}", "${from.dayOfMonth} sampai ${dayMonthLabel(until)}", amount("receipts"), amount("payments"))
    }

    /**
     * Payments of a farm season as one row per greenhouse: variable costs first, then bought assets. An asset payment
     * names no farm season, so like the season report it counts for the season its greenhouse was in on the day it was
     * paid: from the start to [closedAt], or to now while the season runs. One recorded after the closing is left out,
     * since the next season may start that same day.
     */
    fun paid(context: CultivationUiState, farmSeasonId: String, closedAt: String? = null): List<PaidRow> {
        val names = context.greenhouses.associate { it.optString("id") to it.optString("name") }
        fun rows(kind: String, title: String, records: List<JSONObject>, amount: String, date: String, label: (JSONObject) -> String?) =
            records.groupBy { it.optString("greenhouse_id") }.toList().sortedBy { names[it.first] }.map { (house, list) ->
                val last = list.mapNotNull { day(it.word(date)) }.maxOrNull()
                val what = list.mapNotNull(label).distinct()
                PaidRow("$kind-$house", "$title ${names[house].orEmpty()}".trim(), listOfNotNull(last?.let(::dayMonthLabel), (what.take(3).joinToString(", ") + if (what.size > 3) " dan ${what.size - 3} lainnya" else "").ifBlank { null }).joinToString(" · "),
                    list.fold(BigDecimal.ZERO) { sum, row -> sum + row.money(amount) }, kind == "asset")
            }
        val season = context.expenses.filter { it.live() && it.word("farm_season_id") == farmSeasonId }
        val from = context.seasons.filter { it.word("farm_season_id") == farmSeasonId }.associate { it.optString("greenhouse_id") to day(it.word("start_date")) }
        val until = day(closedAt)
        val closing = moment(closedAt)
        val bought = context.expenses.filter { row ->
            val start = from[row.optString("greenhouse_id")]
            val paidOn = day(row.word("paid_at"))
            row.live() && row.assetPurchase() && start != null && paidOn != null && !paidOn.isBefore(start) && (until == null || !paidOn.isAfter(until)) &&
                (closing == null || moment(row.word("created_at"))?.isAfter(closing) != true)
        }.map { it.optString("id") }.toSet()
        return rows("cost", "Belanja bahan", season.filter { it.word("cost_class") == "VC" && !it.assetPurchase() }, "amount", "paid_at") { it.word("cost_line_name")?.substringBefore(" (")?.replaceFirstChar(Char::lowercase) } +
            rows("asset", "Beli aset", context.assets.filter { it.live() && it.word("expense_id") in bought }, "cost", "in_service_date") { it.word("name") }
    }

    /** Assets with a quarter of their yearly depreciation, what closed seasons booked, and what the running ones will book. */
    fun depreciation(context: CultivationUiState, allocations: List<JSONObject>, seasons: List<com.inofarm.jogja.feature.farmseason.FarmSeason>, today: LocalDate): DepreciationView {
        val names = context.greenhouses.associate { it.optString("id") to it.optString("name") }
        fun JSONObject.ends(): LocalDate? = day(word("in_service_date"))?.plusYears(optLong("life_years", 0))
        fun JSONObject.quarter(): BigDecimal? = optInt("life_years", 0).takeIf { it > 0 && ends()?.isAfter(today) == true }
            ?.let { (money("cost") - money("residual")).divide(BigDecimal(it * 4), 2, java.math.RoundingMode.HALF_UP) }
        val owned = context.assets.filter { it.live() }
        // One purchase for several greenhouses is stored as one asset each; it reads as one row.
        val rows = owned.groupBy { listOf(it.word("name"), it.word("in_service_date"), it.optInt("life_years").toString()) }.values.map { same ->
            val one = same.first()
            DepreciationAsset(one.optString("id"), one.word("name") ?: "Aset", listOf(rupiah(same.fold(BigDecimal.ZERO) { a, r -> a + r.money("cost") }), "${one.optInt("life_years")} tahun",
                same.mapNotNull { names[it.optString("greenhouse_id")] }.distinct().sorted().joinToString(", ")).filter { it.isNotBlank() }.joinToString(" · "), same.mapNotNull { it.quarter() }.takeIf { it.isNotEmpty() }?.fold(BigDecimal.ZERO, BigDecimal::add))
        }.sortedBy { it.name }
        val farmOf = context.seasons.associate { it.optString("id") to it.word("farm_season_id") }
        val booked = allocations.filter { it.live() }.groupBy { farmOf[it.optString("season_id")] }
        fun total(id: String) = booked[id].orEmpty().fold(BigDecimal.ZERO) { a, r -> a + r.money("amount") }
        return DepreciationView(rows, seasons.sortedBy { it.startDate }.filter { !it.open && total(it.id).signum() > 0 }.map { "${it.name} · ditutup ${day(it.closedAt)?.let { d -> com.inofarm.jogja.core.design.FarmFormat.date(d.toString()) } ?: ""}".trim() to total(it.id) },
            seasons.sortedBy { it.startDate }.filter { it.open }.mapNotNull { farm ->
                val houses = farm.members.map { it.greenhouseId }.toSet()
                val sum = owned.filter { it.optString("greenhouse_id") in houses }.mapNotNull { it.quarter() }.fold(BigDecimal.ZERO, BigDecimal::add)
                if (sum.signum() > 0) "${farm.name} · dicatat saat ditutup" to sum else null
            })
    }

    /** "Sweet Hami 6,5 kg (layak 4,5 kg, cacat 2 kg)" per variety, or "0 kg". */
    fun stockText(context: CultivationUiState, stock: SaleStock, farmSeasonId: String): String = context.seasons.filter { it.word("farm_season_id") == farmSeasonId }.flatMap { stock.options(it.optString("id")) }
        .groupBy { it.varietyName.ifBlank { "Melon" } }.map { (name, rows) ->
            fun kg(quality: String?) = rows.filter { it.quality == quality }.fold(BigDecimal.ZERO) { sum, o -> sum + o.availableKg }
            val parts = listOf("layak" to kg("saleable"), "cacat" to kg("defective")).filter { it.second.signum() > 0 }
            "$name ${kgLabel(rows.fold(BigDecimal.ZERO) { sum, o -> sum + o.availableKg })}" + if (parts.isEmpty()) "" else parts.joinToString(", ", " (", ")") { "${it.first} ${kgLabel(it.second)}" }
        }.joinToString(", ").ifBlank { "0 kg" }

    /** Kilograms still sellable in the open greenhouses of a farm season. */
    fun stock(context: CultivationUiState, stock: SaleStock, farmSeasonId: String): BigDecimal = context.seasons.filter { it.word("farm_season_id") == farmSeasonId }
        .flatMap { stock.options(it.optString("id")) }.fold(BigDecimal.ZERO) { sum, option -> sum + option.availableKg }
}
