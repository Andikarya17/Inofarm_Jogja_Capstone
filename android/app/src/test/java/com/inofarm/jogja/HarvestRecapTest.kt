package com.inofarm.jogja

import com.inofarm.jogja.feature.harvest.domain.HarvestRecap
import com.inofarm.jogja.feature.harvest.domain.RecapTab
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** Rekap panen for all planting groups (manager, 29 Nov 2026): one card per group from its harvest-progress. */
class HarvestRecapTest {
    private fun progress(group: String, greenhouse: String, done: Boolean = false, target: JSONObject? = null,
                         saleableKg: String = "0", defectiveKg: String = "0", unknownKg: String = "0", saleableFruit: Int? = 0,
                         records: Int = 0, achievement: String? = null, difference: Long? = null) = JSONObject()
        .put("group_id", group).put("greenhouse_id", greenhouse).put("greenhouse", "GH-$greenhouse").put("group", "K$group")
        .put("season", "Musim 1").put("season_status", "open").put("variety", JSONObject().put("name", "Melon $group"))
        .put("sowing_date", "2026-11-03").put("records", records)
        .put("totals", JSONObject()
            .put("saleable", JSONObject().put("fruit_count", saleableFruit ?: JSONObject.NULL).put("weight_kg", saleableKg))
            .put("defective", JSONObject().put("fruit_count", 0).put("weight_kg", defectiveKg))
            .put("unknown", JSONObject().put("fruit_count", 0).put("weight_kg", unknownKg)))
        .put("target", target ?: JSONObject.NULL)
        .put("completion", if (done) JSONObject().put("by_name", "Pengelola 1").put("at", "2026-11-22T05:00:00Z").put("reason", JSONObject.NULL) else JSONObject.NULL)
        .put("achievement_percent", achievement ?: JSONObject.NULL).put("weight_achievement_percent", JSONObject.NULL)
        .put("difference_fruit", difference ?: JSONObject.NULL)

    @Test fun rowReadsTotalsTargetAndAchievement() {
        val row = HarvestRecap.row(progress("a", "1", target = JSONObject().put("fruit_count", 120).put("weight_kg", JSONObject.NULL).put("version", 1),
            saleableKg = "26.800000", defectiveKg = "2.900000", saleableFruit = 74, records = 3, achievement = "61.666667", difference = 46))
        assertEquals("Melon a", row.title)
        assertEquals(0, row.totalKg.compareTo(BigDecimal("29.7")))
        assertEquals(120L, row.targetFruit)
        assertEquals(62, row.achievementPercent)
        assertEquals(46L, row.differenceFruit)
        assertEquals(74L, row.saleableFruit)
        assertFalse(row.completed)
        assertTrue(row.hasTarget)
    }

    @Test fun rowWithoutTargetOrHarvest() {
        val row = HarvestRecap.row(progress("b", "2"))
        assertFalse(row.hasTarget)
        assertNull(row.achievementPercent)
        assertEquals(0, row.records)
        assertEquals(0, row.totalKg.signum())
    }

    @Test fun completedRowKeepsWhoAndWhen() {
        val row = HarvestRecap.row(progress("c", "1", done = true))
        assertTrue(row.completed)
        assertEquals("Pengelola 1", row.completedBy)
        assertEquals("2026-11-22T05:00:00Z", row.completedAt)
    }

    @Test fun tabsAndGreenhouseFilter() {
        val rows = listOf(progress("a", "1"), progress("b", "2"), progress("c", "1", done = true)).map(HarvestRecap::row)
        assertEquals(listOf("a", "b"), HarvestRecap.filter(rows, RecapTab.RUNNING, null).map { it.groupId })
        assertEquals(listOf("c"), HarvestRecap.filter(rows, RecapTab.DONE, null).map { it.groupId })
        assertEquals(listOf("a", "c"), HarvestRecap.filter(rows, RecapTab.ALL, "1").map { it.groupId })
        assertEquals(0, HarvestRecap.filter(rows, RecapTab.DONE, "2").size)
    }

    @Test fun totalsAddExactly() {
        val rows = listOf(progress("a", "1", saleableKg = "0.100000", defectiveKg = "0.200000"),
            progress("b", "2", saleableKg = "0.200000", unknownKg = "1.000000")).map(HarvestRecap::row)
        val totals = HarvestRecap.totals(rows)
        assertEquals(0, totals.saleable.compareTo(BigDecimal("0.3")))
        assertEquals(0, totals.defective.compareTo(BigDecimal("0.2")))
        assertEquals(0, totals.unknown.compareTo(BigDecimal("1")))
        assertEquals(0, totals.total.compareTo(BigDecimal("1.5")))
    }

    @Test fun onlyGroupsOfOpenSeasonsAreLoaded() {
        val seasons = listOf(JSONObject().put("id", "s1").put("greenhouse_id", "1").put("status", "open"),
            JSONObject().put("id", "s2").put("greenhouse_id", "2").put("status", "closed"))
        val groups = listOf(JSONObject().put("id", "g1").put("season_id", "s1"), JSONObject().put("id", "g2").put("season_id", "s2"),
            JSONObject().put("id", "g3").put("season_id", "s1").put("active", false))
        assertEquals(listOf("g1" to "1"), HarvestRecap.groupsToLoad(groups, seasons))
    }

    @Test fun plantAgeCountsTheSowingDayAsOne() {
        val row = HarvestRecap.row(progress("a", "1"))
        assertEquals(1L, row.hss(LocalDate.parse("2026-11-03")))
        assertEquals(27L, row.hss(LocalDate.parse("2026-11-29")))
        assertNull(row.hss(LocalDate.parse("2026-11-02")))
    }
}
