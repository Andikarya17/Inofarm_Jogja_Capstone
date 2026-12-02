package com.inofarm.jogja

import com.inofarm.jogja.feature.farmseason.FarmHarvestSummary
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class FarmHarvestSummaryTest {
    private fun variety(name: String, saleable: String, defective: String) = JSONObject().put("name", name).put("saleable_kg", saleable)
        .put("defective_kg", defective).put("fruit_count", JSONObject.NULL)
    private fun gh(id: String, name: String, saleable: String, defective: String, unsold: String, vararg varieties: JSONObject, sowing: List<String> = listOf("2026-10-20")) =
        JSONObject().put("greenhouse_id", id).put("name", name).put("sowing_dates", JSONArray(sowing)).put("status", "open")
            .put("saleable_kg", saleable).put("defective_kg", defective).put("unsold_saleable_kg", unsold).put("varieties", JSONArray(varieties.toList()))
    private val body = JSONObject().put("totals", JSONObject().put("saleable_kg", "43.100000").put("defective_kg", "3.800000").put("unknown_kg", "0.000000")
        .put("fruit_count", JSONObject.NULL)).put("greenhouses", JSONArray(listOf(
        gh("g1", "GH1", "17.000000", "1.400000", "3.000000", variety("Golden", "9.500000", "0.700000"), variety("Inthanon", "7.500000", "0.700000")),
        gh("g2", "GH2", "26.100000", "2.400000", "5.400000", variety("Golden", "14.200000", "1.400000"), variety("Inthanon", "11.900000", "1.000000"),
            sowing = listOf("2026-10-24", "2026-10-22")),
        gh("g3", "GH3", "0.000000", "0.000000", "0.000000", sowing = listOf("2026-10-27")))))

    @Test fun parsesQualityPerGreenhouse() {
        val summary = FarmHarvestSummary.from(body)
        assertEquals(0, BigDecimal("43.1").compareTo(summary.saleable))
        assertEquals(0, BigDecimal("3.8").compareTo(summary.defective))
        assertEquals(0, BigDecimal("46.9").compareTo(summary.total))
        assertEquals(listOf("GH1", "GH2", "GH3"), summary.greenhouses.map { it.name })
        val gh2 = summary.greenhouses[1]
        assertEquals(0, BigDecimal("26.1").compareTo(gh2.saleable)); assertEquals(0, BigDecimal("2.4").compareTo(gh2.defective))
        assertEquals(listOf(LocalDate.parse("2026-10-22"), LocalDate.parse("2026-10-24")), gh2.sowingDates)
        assertEquals(listOf("Golden", "Inthanon"), gh2.varieties.map { it.name })
        assertEquals(0, BigDecimal("8.4").compareTo(summary.unsoldSaleable))
        assertEquals(2, summary.harvestedGreenhouses)
    }

    @Test fun barSharesRelativeToLargest() {
        val shares = FarmHarvestSummary.from(body).barShares()
        assertEquals(1f, shares[1].first + shares[1].second, 0.0001f)
        assertEquals(18.4f / 28.5f, shares[0].first + shares[0].second, 0.001f)
        assertEquals(17f / 28.5f, shares[0].first, 0.001f)
        assertEquals(0f, shares[2].first + shares[2].second, 0f)
        assertTrue(FarmHarvestSummary.from(JSONObject().put("totals", JSONObject()).put("greenhouses", JSONArray())).barShares().isEmpty())
    }
}
