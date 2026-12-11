package com.inofarm.jogja

import com.inofarm.jogja.feature.history.HistorySeason
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HistorySeasonTest {
    private val seasons = listOf(JSONObject().put("id", "s1").put("farm_season_id", "f1"), JSONObject().put("id", "s2").put("farm_season_id", "f1"),
        JSONObject().put("id", "s3").put("farm_season_id", "f2"), JSONObject().put("id", "s4").put("farm_season_id", JSONObject.NULL))
    private val groups = listOf(JSONObject().put("id", "g1").put("season_id", "s1"), JSONObject().put("id", "g2").put("season_id", "s3"),
        JSONObject().put("id", "g3").put("season_id", "s2"))

    @Test fun membersOfAFarmSeasonAreItsSeasonsAndTheirGroups() {
        assertEquals(setOf("s1", "s2") to setOf("g1", "g3"), HistorySeason.members(setOf("f1"), seasons, groups))
        assertEquals(emptySet<String>() to emptySet<String>(), HistorySeason.members(setOf("unknown"), seasons, groups))
        assertNull(HistorySeason.members(null, seasons, groups))
    }

    @Test fun pickedSeasonPicksUpGroupsSyncedAfterTheTap() {
        val picked = HistorySeason.members(setOf("f1"), seasons, groups)!!
        // Nothing new: no reload.
        assertNull(HistorySeason.refreshed(setOf("f1"), picked.first, picked.second, seasons, groups))
        // A planting group of s2 arrives later: the chip's filter grows without another tap.
        val more = groups + JSONObject().put("id", "g4").put("season_id", "s2")
        assertEquals(setOf("s1", "s2") to setOf("g1", "g3", "g4"), HistorySeason.refreshed(setOf("f1"), picked.first, picked.second, seasons, more))
        // Semua musim never filters.
        assertNull(HistorySeason.refreshed(null, null, null, seasons, more))
    }

    @Test fun everyRunningSeasonMeansTheirMembersTogether() {
        // Revisi 11 Des 2026: "Semua musim berjalan" is the union of running seasons; none running shows nothing.
        assertEquals(setOf("s1", "s2", "s3") to setOf("g1", "g2", "g3"), HistorySeason.members(setOf("f1", "f2"), seasons, groups))
        assertEquals(emptySet<String>() to emptySet<String>(), HistorySeason.members(emptySet(), seasons, groups))
    }
}
