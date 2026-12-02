package com.inofarm.jogja

import com.inofarm.jogja.feature.farmseason.FarmSeason
import com.inofarm.jogja.feature.farmseason.FarmSeasonMember
import com.inofarm.jogja.feature.farmseason.RecordSeasonPick
import java.math.BigDecimal
import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecordSeasonPickTest {
    private fun member(gh: String, open: Boolean = true) =
        FarmSeasonMember("s-$gh", gh, gh.uppercase(), true, open, emptyList(), BigDecimal.ZERO)

    private fun season(id: String, start: String, vararg ghs: String, open: Boolean = true) =
        FarmSeason(id, "Musim $id", LocalDate.parse(start), null, open, null, null, 1, ghs.map { member(it) }, BigDecimal.ZERO)

    private val a = season("a", "2026-09-01", "gh3", "gh1", "gh2")
    private val b = season("b", "2026-10-01", "gh4")
    private val closed = season("c", "2026-11-01", "gh5", open = false)
    private fun gh(id: String, active: Boolean = true) = JSONObject().put("id", id).put("name", id.uppercase()).put("active", active)
    private val all = listOf(gh("gh1"), gh("gh2"), gh("gh3"), gh("gh4"), gh("gh5"))

    @Test fun defaultsToLastUsedRunningSeason() {
        assertEquals("a", RecordSeasonPick.default(listOf(a, b, closed), "a")?.id)
    }

    @Test fun defaultsToNewestRunningSeasonWithoutHistory() {
        assertEquals("b", RecordSeasonPick.default(listOf(a, b, closed), null)?.id)
        // A last-used season that is closed now falls back to the newest running one.
        assertEquals("b", RecordSeasonPick.default(listOf(a, b, closed), "c")?.id)
        assertNull(RecordSeasonPick.default(listOf(closed), null))
    }

    @Test fun greenhousesOnlyFromChosenSeason() {
        assertEquals(listOf("gh4"), RecordSeasonPick.greenhouses(b, all).map { it.getString("id") })
        assertEquals(listOf("gh1", "gh2", "gh3"), RecordSeasonPick.greenhouses(a, all).map { it.getString("id") })
        // Inactive greenhouses and closed memberships are left out.
        val withInactive = listOf(gh("gh1", active = false), gh("gh2"), gh("gh3"))
        assertEquals(listOf("gh2", "gh3"), RecordSeasonPick.greenhouses(a, withInactive).map { it.getString("id") })
        val oneClosed = a.copy(members = listOf(member("gh1", open = false), member("gh2")))
        assertEquals(listOf("gh2"), RecordSeasonPick.greenhouses(oneClosed, all).map { it.getString("id") })
        assertEquals(emptyList<String>(), RecordSeasonPick.greenhouses(null, all).map { it.getString("id") })
    }

    @Test fun seasonWithoutActiveGreenhouseOffersOnlyCosts() {
        val all = com.inofarm.jogja.feature.ManagerRecordChoices
        val expense = listOf(com.inofarm.jogja.feature.RecordChoice.EXPENSE)
        // Every member of b is turned off: field records and sales would land on a greenhouse of another season.
        val offOnly = listOf(gh("gh4", active = false))
        assertEquals(expense, RecordSeasonPick.choices(all, listOf(a, b), b, offOnly))
        assertEquals(all, RecordSeasonPick.choices(all, listOf(a, b), b, listOf(gh("gh4"))))
        // No running season at all: costs only, as before.
        assertEquals(expense, RecordSeasonPick.choices(all, emptyList(), null, this.all))
        // Season list not read yet: every choice, the older greenhouse-only sheet.
        assertEquals(all, RecordSeasonPick.choices(all, null, null, this.all))
    }

    @Test fun switchingSeasonDropsForeignGreenhouse() {
        assertNull(RecordSeasonPick.keepGreenhouse(b, "gh1"))
        assertEquals("gh4", RecordSeasonPick.keepGreenhouse(b, "gh4"))
        assertNull(RecordSeasonPick.keepGreenhouse(null, "gh4"))
        assertNull(RecordSeasonPick.keepGreenhouse(b, null))
    }

    @Test fun formStripNamesFarmSeasonThenGreenhouse() {
        val rows = listOf(JSONObject().put("id", "s1").put("farm_season_name", "Musim Akhir 2026"),
            JSONObject().put("id", "s2").put("farm_season_name", JSONObject.NULL))
        assertEquals("Musim Akhir 2026 · GH1", RecordSeasonPick.stripTitle(rows, "s1", "GH1"))
        // A season row without a farm season name (older feed) keeps the greenhouse alone.
        assertEquals("GH1", RecordSeasonPick.stripTitle(rows, "s2", "GH1"))
        assertEquals("GH1", RecordSeasonPick.stripTitle(rows, null, "GH1"))
    }
}
