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
        assertEquals(setOf("s1", "s2") to setOf("g1", "g3"), HistorySeason.members("f1", seasons, groups))
        assertEquals(emptySet<String>() to emptySet<String>(), HistorySeason.members("unknown", seasons, groups))
        assertNull(HistorySeason.members(null, seasons, groups))
    }
}
