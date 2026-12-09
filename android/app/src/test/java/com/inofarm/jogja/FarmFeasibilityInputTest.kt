package com.inofarm.jogja

import com.inofarm.jogja.feature.investments.FeasibilityInput
import org.junit.Assert.assertEquals
import org.junit.Test

class FarmFeasibilityInputTest {
    private fun errors(input: FeasibilityInput) = input.validation()

    @Test fun rejectsYearsOutsideOneToThirty() {
        listOf("0", "31", "", "2,5", "lima").forEach {
            assertEquals(it, mapOf("years" to "Jumlah tahun 1 sampai 30."), errors(FeasibilityInput(years = it)))
        }
        listOf("1", "30").forEach { assertEquals(it, emptyMap<String, String>(), errors(FeasibilityInput(years = it))) }
    }

    @Test fun rejectsRatesOutsideZeroToHundredPercent() {
        listOf("101", "100,5", "abc", "-1", "6,12345").forEach {
            assertEquals(it, mapOf("rate_percent" to "Bunga 0 sampai 100 persen."), errors(FeasibilityInput(ratePercent = it)))
        }
        listOf("0", "100", "6,5", "6.5").forEach { assertEquals(it, emptyMap<String, String>(), errors(FeasibilityInput(ratePercent = it))) }
    }

    @Test fun projectionIsRupiahAndMayBeNegative() {
        listOf("1.2.3x", "1.2.3", "abc", "5,123").forEach {
            assertEquals(it, mapOf("projection" to "Isi angka rupiah."), errors(FeasibilityInput(projection = it)))
        }
        listOf("-1.500.000", "-1500000", "5.000.000", "1500000,50").forEach {
            assertEquals(it, emptyMap<String, String>(), errors(FeasibilityInput(projection = it)))
        }
    }

    @Test fun baseDateComesFromTheCalendar() {
        assertEquals(mapOf("base_date" to "Pilih tanggal mulai dari kalender."), errors(FeasibilityInput(baseDate = "kemarin")))
        assertEquals(emptyMap<String, String>(), errors(FeasibilityInput(baseDate = "2025-01-01")))
    }

    @Test fun queryLeavesBlanksOutAndNormalisesNumbers() {
        assertEquals(mapOf("horizon_years" to "5"), FeasibilityInput().query())
        assertEquals(
            mapOf("base_date" to "2025-01-01", "horizon_years" to "3", "rate_percent" to "6.5", "projection" to "5000000"),
            FeasibilityInput("2025-01-01", "03", " 6,5 ", "5.000.000").query()
        )
        assertEquals("-1500000.50", FeasibilityInput(projection = "-1.500.000,50").query()["projection"])
        // The server refuses leading zeros, so they are dropped here.
        assertEquals("6" to "500", FeasibilityInput(ratePercent = "06", projection = "0500").query().let { it["rate_percent"] to it["projection"] })
    }
}
