package com.inofarm.jogja

import com.inofarm.jogja.core.design.FarmFormat
import com.inofarm.jogja.feature.investments.FarmFeasibilityView
import com.inofarm.jogja.feature.investments.FeasibilityAsset
import com.inofarm.jogja.feature.investments.feasibilityReason
import org.json.JSONObject
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FarmFeasibilityViewTest {
    private fun metric(value: String?, unit: String, reason: String? = null, status: String? = null) = """{"value":${value?.let { "\"$it\"" } ?: "null"},"unit":"$unit",
        "display_scale":${if (unit == "IDR") 2 else 8},"status":"${status ?: if (value == null) "unavailable" else "available"}","reasons":[${reason?.let { "\"$it\"" } ?: ""}]}"""

    private fun year(number: Int, calendar: Int, kind: String, amount: String?, sales: String, cost: String?, bought: String, season: String?, reason: String? = null) =
        """{"year":$number,"period_start":"$calendar-01-01","period_end":"$calendar-12-31","kind":"$kind","amount":${amount?.let { "\"$it\"" } ?: "null"},
        "sales":"$sales","standard_cost":${cost?.let { "\"$it\"" } ?: "null"},"asset_purchases":"$bought",
        "farm_seasons":[${season?.let { """{"id":"x","name":"$it"}""" } ?: ""}],"reasons":[${reason?.let { "\"$it\"" } ?: ""}]}"""

    /** The spec's example farm. */
    private fun example(
        outlay: String = "10000000.00", npv: String? = "-1245121.81", secondCost: String? = "7000000.00", rate: String = "6",
        npvStatus: String? = null
    ) = JSONObject(
        """{"has_data":true,"base_date":"2025-01-01","rate_percent":"$rate",
        "initial":{"amount":"$outlay","assets":[{"id":"a","name":"Pompa","greenhouse_name":"GH1","in_service_date":"2025-01-10","cost":"10000000.00"}]},
        "years":[${year(1, 2025, "actual", "2000000.00", "9000000.00", "7000000.00", "0.00", "Musim 1")},
          ${year(2, 2026, "actual", secondCost?.let { "3000000.00" }, "12000000.00", secondCost, "2000000.00", "Musim 2", if (secondCost == null) "Lembar biaya Musim 2 belum lengkap." else null)},
          ${year(3, 2027, "projection", "5000000.00", "0.00", "0.00", "0.00", null)}],
        "metrics":{"NPV":${metric(npv, "IDR", if (npv == null) "Diskonto belum dipilih." else null, npvStatus)},"IRR":${metric("0.00000000", "percent", "Catatan perkiraan.")},
          "PP":${metric("3.00000000", "year")},"DPP":${metric(null, "year", "Modal belum kembali dalam jumlah tahun skenario.")}}}"""
    )

    @Test fun showsTheFourIndicatorsWithTheSharedFormat() {
        val view = FarmFeasibilityView.from(example())

        assertTrue(view.hasData)
        assertEquals("2025-01-01", view.baseDate)
        assertEquals(listOf("NPV", "IRR", "Waktu balik modal (PP)", "Waktu balik modal terdiskonto (DPP)"), view.metrics.map { it.label })
        assertEquals(listOf("−Rp1.245.121,81", "0%", "3 tahun", "Belum bisa dihitung"), view.metrics.map { it.value })
        // A reason is only for a number that is missing.
        assertEquals(listOf(null, null, null, "Modal belum kembali dalam tahun yang dihitung."), view.metrics.map { it.reason })
        assertEquals(
            "Dengan bunga 6% per tahun, kas kebun belum menutup modal dan bunganya dalam 3 tahun yang dihitung.",
            view.conclusion
        )
        assertTrue(FarmFeasibilityView.from(example(rate = "6.5")).conclusion!!.startsWith("Dengan bunga 6,5% per tahun,"))
    }

    @Test fun everyServerReasonHasItsSentence() {
        val rate = "Isi bunga per tahun dulu."
        val cash = "Ada tahun yang kasnya belum diketahui. Isi proyeksi atau lengkapi biaya musimnya."
        val outlay = "Belum ada modal awal."
        mapOf(
            "Diskonto belum dipilih." to rate,
            "DPP memerlukan diskonto yang diketahui dan faktor1+r positif." to rate,
            "Ada arus kas tahunan yang belum diketahui." to cash,
            "IRR memerlukan seluruh arus kas tahunan diketahui." to cash,
            "Arus kas sebelum pemulihan belum diketahui; pemulihan pertama belum dapat ditentukan." to cash,
            "Arus kas setelah pemulihan pertama belum seluruhnya diketahui." to cash,
            "Investasi awal belum diketahui." to outlay,
            "IRR memerlukan investasi awal positif yang diketahui." to outlay,
            "Waktu pengembalian memerlukan investasi awal positif yang diketahui." to outlay,
            "Solver awal hanya mendukung CF setelah investasi>=0 dengan setidaknya satu positif; seri ini di luar cakupan." to
                "IRR hanya bisa dihitung bila kas setiap tahun tidak minus dan ada yang plus.",
            "Solver tidak memperoleh akar dalam batas bracket/iterasi; indikator lain tetap independen." to
                "IRR tidak ditemukan untuk arus kas ini. Indikator lain tetap berlaku.",
            "Modal belum kembali dalam jumlah tahun skenario." to "Modal belum kembali dalam tahun yang dihitung.",
        ).forEach { (server, shown) -> assertEquals(server, shown, feasibilityReason(server)) }
        // Review Focus 2: a reason the table does not know never reaches the screen as written.
        assertEquals("Belum bisa dihitung dari data yang ada.", feasibilityReason("Faktor1+r harus positif."))
        assertEquals("Belum bisa dihitung dari data yang ada.", feasibilityReason("Diskonto belum dipilih"))
    }

    @Test fun positiveNpvIsLayak() {
        assertEquals(
            "Dengan bunga 5,5% per tahun, kas kebun menutup modal dan bunganya dalam 3 tahun yang dihitung.",
            FarmFeasibilityView.from(example(npv = "250000.00", rate = "5.5")).conclusion
        )
    }

    @Test fun trailingZerosInRateAreDropped() {
        assertTrue(FarmFeasibilityView.from(example(rate = "6.00")).conclusion!!.startsWith("Dengan bunga 6% per tahun,"))
        assertTrue(FarmFeasibilityView.from(example(rate = "5.50")).conclusion!!.startsWith("Dengan bunga 5,5% per tahun,"))
    }

    @Test fun provisionalNpvSaysSo() {
        assertTrue(FarmFeasibilityView.from(example(npvStatus = "provisional")).conclusion!!
            .endsWith("3 tahun yang dihitung. Hasil sementara karena ada data yang belum lengkap."))
    }

    @Test fun missingNpvHasNoConclusionAndNoAssetsExplainsWhy() {
        val missing = FarmFeasibilityView.from(example(npv = null))
        assertEquals("Belum bisa dihitung", missing.metrics.first().value)
        assertEquals("Isi bunga per tahun dulu.", missing.metrics.first().reason)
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
        assertEquals(listOf("2025 · aktual", "2026 · aktual", "2027 · proyeksi"), view.years.map { it.heading })
        assertEquals("Masuk Rp12.000.000, keluar Rp9.000.000", view.years[1].detail)
        assertEquals(false, view.covers)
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
