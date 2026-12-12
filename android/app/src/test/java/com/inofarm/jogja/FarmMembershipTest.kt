package com.inofarm.jogja

import com.inofarm.jogja.feature.farmseason.FarmMembership
import com.inofarm.jogja.feature.farmseason.FarmSeason
import com.inofarm.jogja.feature.financehome.salesOfFarmSeason
import com.inofarm.jogja.feature.history.HistorySeason
import com.inofarm.jogja.feature.sales.SaleScope
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** Seasons backfilled by migration 25 reach the phone without farm_season_id (no feed row): membership comes from the farm season list. */
class FarmMembershipTest {
    private val farm = FarmSeason.from(JSONObject().put("id", "f1").put("name", "Musim 1").put("start_date", "2026-09-01").put("notes", JSONObject.NULL)
        .put("status", "open").put("closed_at", JSONObject.NULL).put("closed_by_name", JSONObject.NULL).put("version", 1).put("sales_amount", "0.00")
        .put("members", JSONArray().put(JSONObject().put("season_id", "s1").put("greenhouse_id", "g1").put("greenhouse_name", "GH1")
            .put("greenhouse_active", true).put("status", "open").put("groups", JSONArray()).put("harvested_kg", "0"))))
    // Old feed snapshot: no farm_season_id key at all.
    private val rows = listOf(JSONObject().put("id", "s1").put("greenhouse_id", "g1").put("status", "open"),
        JSONObject().put("id", "s9").put("greenhouse_id", "g2").put("status", "open"))
    private val greenhouses = listOf(JSONObject().put("id", "g1").put("name", "GH1").put("active", true))

    @Test fun backfilledSeasonRowsGetTheirFarmSeason() {
        val enriched = FarmMembership.enrich(rows, listOf(farm))
        assertEquals("f1", enriched[0].getString("farm_season_id")); assertEquals("Musim 1", enriched[0].getString("farm_season_name"))
        assertEquals(false, enriched[1].has("farm_season_id"))
        // The original rows are not changed.
        assertEquals(false, rows[0].has("farm_season_id"))
        assertEquals(mapOf("g1" to "s1"), SaleScope.of("f1", enriched, greenhouses).members)
        assertEquals(setOf("s1") to emptySet<String>(), HistorySeason.members(setOf("f1"), enriched, emptyList()))
        val old = JSONObject().put("id", "sale").put("season_id", "s1")
        assertEquals(listOf("sale"), salesOfFarmSeason(listOf(old), "f1", enriched).map { it.getString("id") })
    }
}
