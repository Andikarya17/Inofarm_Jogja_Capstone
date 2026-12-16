package com.inofarm.jogja

import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.feature.history.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class HistoryPickTest {
    private val today = LocalDate.parse("2026-12-13")
    private val seasons = listOf(JSONObject("""{"id":"s1","greenhouse_id":"gh1","farm_season_id":"m4"}"""), JSONObject("""{"id":"s0","greenhouse_id":"gh1","farm_season_id":"m2"}"""))
    private val groups = listOf(JSONObject("""{"id":"g1","season_id":"s1","name":"Sweet Hami"}"""), JSONObject("""{"id":"g0","season_id":"s0","name":"Sweet Hami"}"""))

    private fun filter(kind: HistoryKind, pick: HistoryPick) = HistoryQuery.filter(kind, pick, setOf("m4"), seasons, groups, { it.optString("name") }, today)
    private fun record(body: String, state: SyncState = SyncState.ACCEPTED) = JSONObject(body).let { LocalRecord("r", "sale", "gh1", 1, 1, 1, it, it, null, state, null) }

    @Test fun opensOnRunningSeasonsOnly() {
        assertEquals(setOf("s1"), filter(HistoryKind.Activity, HistoryPick()).memberSeasons)
        assertEquals(setOf("s0"), filter(HistoryKind.Activity, HistoryPick(season = "m2")).memberSeasons)
        assertNull(filter(HistoryKind.Activity, HistoryPick(season = HistoryPick.ALL)).memberSeasons)
    }

    @Test fun varietyKeepsGreenhouseLevelActivities() {
        val filter = filter(HistoryKind.Activity, HistoryPick(variety = "sweet hami"))
        assertEquals(setOf("g1", "g0"), filter.groups)
        assertEquals(setOf("s1", "s0"), filter.groupSeasons)
        assertNull(filter(HistoryKind.Harvest, HistoryPick(variety = "Sweet Hami")).groupSeasons)
    }

    @Test fun datesAndCount() {
        val week = HistoryPick(range = HistoryPick.WEEK)
        assertEquals("2026-12-07" to "2026-12-13", week.span(today))
        assertNotNull(HistoryPick(range = HistoryPick.CUSTOM).dateError)
        assertNotNull(HistoryPick(range = HistoryPick.CUSTOM, from = "2026-12-12", until = "2026-12-11").dateError)
        assertNull(HistoryPick(range = HistoryPick.CUSTOM, from = "2026-12-12").dateError)
        assertEquals(2, HistoryPick(house = "gh1", status = "Sesuai").count)
    }

    @Test fun salesFollowSeasonHouseAndVariety() {
        val sale = record("""{"farm_season_id":"m4","lines":[{"greenhouse_id":"gh3","variety_name":"Yellow Hami"}]}""")
        fun keeps(pick: HistoryPick) = HistoryQuery.keeps(HistoryKind.Sale, pick, setOf("m4"), seasons, sale, emptyMap())
        assertTrue(keeps(HistoryPick()))
        assertFalse(keeps(HistoryPick(season = "m2")))
        assertTrue(keeps(HistoryPick(house = "gh3")))
        assertFalse(keeps(HistoryPick(house = "gh2")))
        assertFalse(keeps(HistoryPick(variety = "Sweet Hami")))
    }

    @Test fun costsLeaveOutAssetsAndFixedCosts() {
        fun keeps(body: String) = HistoryQuery.keeps(HistoryKind.Cost, HistoryPick(), setOf("m4"), seasons, record(body), emptyMap())
        assertTrue(keeps("""{"cost_class":"VC","farm_season_id":"m4"}"""))
        assertFalse(keeps("""{"cost_class":"FC","farm_season_id":"m4"}"""))
        assertFalse(keeps("""{"cost_class":"VC","asset_purchase":true}"""))
        assertFalse(keeps("""{"category_id":"x"}"""))
    }
}
