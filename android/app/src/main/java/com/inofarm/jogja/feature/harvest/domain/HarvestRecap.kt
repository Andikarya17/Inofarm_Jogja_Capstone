package com.inofarm.jogja.feature.harvest.domain

import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class RecapTab { RUNNING, DONE, ALL }

/** One planting group on the Rekap panen list, read from its `harvest-progress` (manager shape). */
data class RecapRow(
    val groupId: String, val greenhouseId: String, val greenhouse: String, val title: String, val group: String,
    val sowingDate: LocalDate?, val saleableKg: BigDecimal, val defectiveKg: BigDecimal, val unknownKg: BigDecimal,
    val records: Int, val completed: Boolean, val completedBy: String?, val completedAt: String?,
    val hasTarget: Boolean, val targetFruit: Long?, val targetKg: BigDecimal?, val saleableFruit: Long?,
    /** Saleable fruit against the target count, whole percent HALF_UP; null when the server cannot compare. */
    val achievementPercent: Int?, val weightAchievementPercent: Int?, val differenceFruit: Long?,
) {
    val totalKg: BigDecimal get() = saleableKg + defectiveKg + unknownKg
    /** HSS as the calendar counts it (the sowing day is day 1); null before sowing. */
    fun hss(today: LocalDate): Long? = sowingDate?.let { ChronoUnit.DAYS.between(it, today) + 1 }?.takeIf { it >= 1 }
}

data class RecapTotals(val saleable: BigDecimal, val defective: BigDecimal, val unknown: BigDecimal) {
    val total: BigDecimal get() = saleable + defective + unknown
}

object HarvestRecap {
    private fun JSONObject.text(key: String): String? = optString(key).takeUnless { isNull(key) || it.isBlank() }
    private fun percent(value: String?) = value?.toBigDecimalOrNull()?.setScale(0, RoundingMode.HALF_UP)?.toInt()

    fun row(progress: JSONObject): RecapRow {
        val totals = progress.optJSONObject("totals")
        fun part(key: String) = totals?.optJSONObject(key)
        fun kg(key: String) = part(key)?.text("weight_kg")?.toBigDecimalOrNull() ?: BigDecimal.ZERO
        val target = progress.optJSONObject("target")
        val completion = progress.optJSONObject("completion")
        return RecapRow(
            groupId = progress.getString("group_id"), greenhouseId = progress.getString("greenhouse_id"),
            greenhouse = progress.optString("greenhouse"),
            title = progress.optJSONObject("variety")?.text("name") ?: progress.optString("group"),
            group = progress.optString("group"),
            sowingDate = progress.text("sowing_date")?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() },
            saleableKg = kg("saleable"), defectiveKg = kg("defective"), unknownKg = kg("unknown"),
            records = progress.optInt("records"), completed = completion != null,
            completedBy = completion?.text("by_name"), completedAt = completion?.text("at"),
            hasTarget = target != null, targetFruit = target?.text("fruit_count")?.toLongOrNull(),
            targetKg = target?.text("weight_kg")?.toBigDecimalOrNull(),
            saleableFruit = part("saleable")?.text("fruit_count")?.toLongOrNull(),
            achievementPercent = percent(progress.text("achievement_percent")),
            weightAchievementPercent = percent(progress.text("weight_achievement_percent")),
            differenceFruit = progress.text("difference_fruit")?.toLongOrNull(),
        )
    }

    fun filter(rows: List<RecapRow>, tab: RecapTab, greenhouse: String?): List<RecapRow> = rows.filter { row ->
        (greenhouse == null || row.greenhouseId == greenhouse) && when (tab) {
            RecapTab.RUNNING -> !row.completed
            RecapTab.DONE -> row.completed
            RecapTab.ALL -> true
        }
    }

    fun totals(rows: List<RecapRow>) = RecapTotals(rows.fold(BigDecimal.ZERO) { a, r -> a + r.saleableKg },
        rows.fold(BigDecimal.ZERO) { a, r -> a + r.defectiveKg }, rows.fold(BigDecimal.ZERO) { a, r -> a + r.unknownKg })

    /** (group, greenhouse) for every active planting group of an open season: the groups the list asks the server about. */
    fun groupsToLoad(groups: List<JSONObject>, seasons: List<JSONObject>): List<Pair<String, String>> {
        val open = seasons.filter { it.optString("status") == "open" }.associateBy { it.optString("id") }
        return groups.filter { it.optBoolean("active", true) }.mapNotNull { g ->
            open[g.optString("season_id")]?.let { g.getString("id") to it.optString("greenhouse_id") }
        }
    }
}
