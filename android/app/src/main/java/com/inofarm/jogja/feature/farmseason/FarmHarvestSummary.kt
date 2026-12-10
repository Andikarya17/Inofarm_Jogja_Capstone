package com.inofarm.jogja.feature.farmseason

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/** [unknown] is harvest from before Layak/Cacat was recorded (zero in frozen copies made before 2 Dec 2026). */
data class VarietyHarvest(val name: String, val saleable: BigDecimal, val defective: BigDecimal, val fruitCount: Int?, val unknown: BigDecimal = BigDecimal.ZERO) {
    val total: BigDecimal get() = saleable + defective + unknown
}

/** One member greenhouse in Ringkasan panen: its Layak, Cacat and not-yet-graded kg, the Layak kg not sold yet and each variety. */
data class GreenhouseHarvest(
    val id: String, val name: String, val status: String, val sowingDates: List<LocalDate>,
    val saleable: BigDecimal, val defective: BigDecimal, val unsoldSaleable: BigDecimal, val varieties: List<VarietyHarvest>,
    val unknown: BigDecimal = BigDecimal.ZERO,
    /** Cacat kg not sold yet (QA 10 Dec 2026, P2-3); null from a server that predates it. */
    val unsoldDefective: BigDecimal? = null,
) {
    val total: BigDecimal get() = saleable + defective + unknown
    val harvested: Boolean get() = total.signum() > 0
}

/** GET farm-seasons/{id}/harvest-summary (Fase 4 Ringkasan panen): active harvests of a farm season by quality and greenhouse. */
data class FarmHarvestSummary(val saleable: BigDecimal, val defective: BigDecimal, val unknown: BigDecimal, val greenhouses: List<GreenhouseHarvest>) {
    val total: BigDecimal get() = saleable + defective + unknown
    val unsoldSaleable: BigDecimal get() = greenhouses.fold(BigDecimal.ZERO) { sum, gh -> sum + gh.unsoldSaleable }
    /** Null when the server sent no Cacat figure, so the old wording (Layak only) stays. */
    val unsoldDefective: BigDecimal? get() = greenhouses.mapNotNull { it.unsoldDefective }.takeIf { it.isNotEmpty() }?.fold(BigDecimal.ZERO, BigDecimal::add)
    val harvestedGreenhouses: Int get() = greenhouses.count { it.harvested }

    /** Layak, Cacat and not-yet-graded width of each greenhouse's bar as a share of the greenhouse with the most kg. */
    fun barShares(): List<Triple<Float, Float, Float>> {
        val largest = greenhouses.maxOfOrNull { it.total }?.takeIf { it.signum() > 0 } ?: return greenhouses.map { Triple(0f, 0f, 0f) }
        fun share(value: BigDecimal) = value.divide(largest, 6, RoundingMode.HALF_UP).toFloat()
        return greenhouses.map { Triple(share(it.saleable), share(it.defective), share(it.unknown)) }
    }

    companion object {
        fun from(json: JSONObject): FarmHarvestSummary {
            val totals = json.optJSONObject("totals") ?: JSONObject()
            return FarmHarvestSummary(totals.kg("saleable_kg"), totals.kg("defective_kg"), totals.kg("unknown_kg"),
                json.optJSONArray("greenhouses").objects().map { gh ->
                    GreenhouseHarvest(gh.getString("greenhouse_id"), gh.optString("name"), gh.optString("status"),
                        (gh.optJSONArray("sowing_dates") ?: JSONArray()).let { dates -> (0 until dates.length()).mapNotNull { runCatching { LocalDate.parse(dates.getString(it)) }.getOrNull() } }.sorted(),
                        gh.kg("saleable_kg"), gh.kg("defective_kg"), gh.kg("unsold_saleable_kg"),
                        gh.optJSONArray("varieties").objects().map { VarietyHarvest(it.optString("name"), it.kg("saleable_kg"), it.kg("defective_kg"),
                            if (it.isNull("fruit_count") || !it.has("fruit_count")) null else it.optInt("fruit_count"), it.kg("unknown_kg")) },
                        gh.kg("unknown_kg"), if (gh.has("unsold_defective_kg") && !gh.isNull("unsold_defective_kg")) gh.kg("unsold_defective_kg") else null)
                })
        }

        private fun JSONObject.kg(key: String): BigDecimal = if (!has(key) || isNull(key)) BigDecimal.ZERO else runCatching { BigDecimal(getString(key)) }.getOrDefault(BigDecimal.ZERO)
        private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else List(length()) { getJSONObject(it) }
    }
}
