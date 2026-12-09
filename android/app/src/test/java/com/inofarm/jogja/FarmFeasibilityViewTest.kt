package com.inofarm.jogja

import com.inofarm.jogja.feature.investments.FarmFeasibilityView
import com.inofarm.jogja.feature.investments.FeasibilityAsset
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FarmFeasibilityViewTest {
    private fun metric(value: String?, unit: String, reason: String? = null) = """{"value":${value?.let { "\"$it\"" } ?: "null"},"unit":"$unit",
        "display_scale":${if (unit == "IDR") 2 else 8},"status":"${if (value == null) "unavailable" else "available"}","reasons":[${reason?.let { "\"$it\"" } ?: ""}]}"""

    private fun year(number: Int, calendar: Int, kind: String, amount: String?, sales: String, cost: String?, bought: String, season: String?, reason: String? = null) =
        """{"year":$number,"period_start":"$calendar-01-01","period_end":"$calendar-12-31","kind":"$kind","amount":${amount?.let { "\"$it\"" } ?: "null"},
        "sales":"$sales","standard_cost":${cost?.let { "\"$it\"" } ?: "null"},"asset_purchases":"$bought",
        "farm_seasons":[${season?.let { """{"id":"x","name":"$it"}""" } ?: ""}],"reasons":[${reason?.let { "\"$it\"" } ?: ""}]}"""

    /** The spec's example farm. */
    private fun example(
        outlay: String = "10000000.00", npv: String? = "-1245121.81", secondCost: String? = "7000000.00", rate: String = "6"
    ) = JSONObject(
        """{"has_data":true,"base_date":"2025-01-01","rate_percent":"$rate",
        "initial":{"amount":"$outlay","assets":[{"id":"a","name":"Pompa","greenhouse_name":"GH1","in_service_date":"2025-01-10","cost":"10000000.00"}]},
        "years":[${year(1, 2025, "actual", "2000000.00", "9000000.00", "7000000.00", "0.00", "Musim 1")},
          ${year(2, 2026, "actual", secondCost?.let { "3000000.00" }, "12000000.00", secondCost, "2000000.00", "Musim 2", if (secondCost == null) "Lembar biaya Musim 2 belum lengkap." else null)},
          ${year(3, 2027, "projection", "5000000.00", "0.00", "0.00", "0.00", null)}],
        "metrics":{"NPV":${metric(npv, "IDR", if (npv == null) "Diskonto belum dipilih." else null)},"IRR":${metric("0.00000000", "percent", "Catatan perkiraan.")},
          "PP":${metric("3.00000000", "year")},"DPP":${metric(null, "year", "Modal belum kembali dalam jumlah tahun skenario.")}}}"""
    )

    @Test fun showsTheFourIndicatorsWithTheSharedFormat() {
        val view = FarmFeasibilityView.from(example())

        assertTrue(view.hasData)
        assertEquals("2025-01-01", view.baseDate)
        assertEquals(listOf("NPV", "IRR", "Waktu balik modal (PP)", "Waktu balik modal terdiskonto (DPP)"), view.metrics.map { it.label })
        assertEquals(listOf("−Rp1.245.121,81", "0%", "3 tahun", "Belum bisa dihitung"), view.metrics.map { it.value })
        // A reason is only for a number that is missing.
        assertEquals(listOf(null, null, null, "Modal belum kembali dalam jumlah tahun skenario."), view.metrics.map { it.reason })
        assertEquals(
            "Pada diskonto 6%, nilai kas masa depan belum menutup investasi awal (NPV −Rp1.245.121,81). Skenario ini belum layak dari sisi NPV.",
            view.conclusion
        )
        assertTrue(FarmFeasibilityView.from(example(rate = "6.5")).conclusion!!.startsWith("Pada diskonto 6,5%,"))
    }

    @Test fun missingNpvHasNoConclusionAndNoAssetsExplainsWhy() {
        val missing = FarmFeasibilityView.from(example(npv = null))
        assertEquals("Belum bisa dihitung", missing.metrics.first().value)
        assertEquals("Diskonto belum dipilih.", missing.metrics.first().reason)
        assertNull(missing.conclusion)

        assertEquals("Kesimpulan muncul setelah ada aset tercatat.", FarmFeasibilityView.from(example(outlay = "0.00")).conclusion)
        assertNull(FarmFeasibilityView.from(example(outlay = "0.00", npv = null)).conclusion)
    }

    @Test fun listsTheInitialOutlayAndEachYear() {
        val view = FarmFeasibilityView.from(example())

        assertEquals("Rp10.000.000", view.initialTotal)
        assertEquals(listOf(FeasibilityAsset("Pompa · GH1", "10 Jan 2025", "Rp10.000.000")), view.assets)
        assertEquals(listOf("Data", "Data", "Perkiraan"), view.years.map { it.label })
        assertEquals("Tahun 1 · 1 Jan 2025 – 31 Des 2025", view.years[0].title)
        assertEquals(listOf("Rp2.000.000", "Rp3.000.000", "Rp5.000.000"), view.years.map { it.amount })
        assertEquals("Penjualan Rp9.000.000 − biaya musim Rp7.000.000 − aset Rp0", view.years[0].breakdown)
        assertEquals("Musim 1", view.years[0].seasons)
        assertNull(view.years[2].breakdown)
        assertNull(view.years[2].seasons)
    }

    @Test fun incompleteCostSheetSaysUnknownNotZero() {
        val two = FarmFeasibilityView.from(example(secondCost = null)).years[1]

        assertEquals("Belum diketahui", two.amount)
        assertEquals("Penjualan Rp12.000.000 − biaya musim belum diketahui − aset Rp2.000.000", two.breakdown)
        assertEquals(listOf("Lembar biaya Musim 2 belum lengkap."), two.reasons)
    }

    @Test fun noFarmSeasonIsEmpty() {
        val view = FarmFeasibilityView.from(
            JSONObject("""{"has_data":false,"base_date":null,"rate_percent":null,"initial":{"amount":"0.00","assets":[]},"years":[],"metrics":null}""")
        )

        assertFalse(view.hasData)
        assertNull(view.baseDate)
        assertEquals(emptyList<Any>(), view.metrics)
        assertNull(view.conclusion)
    }
}
