package com.inofarm.jogja

import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.feature.history.VcHistory
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal

class VcHistoryTest {
    private fun pay(id: String, gh: String, season: String?, amount: String, cls: String = "VC", state: String = "active", asset: Boolean = false, at: String = "2026-12-11T10:00:00+07:00") =
        LocalRecord(id, "expense", gh, 1, null, 1, JSONObject().put("amount", amount).put("cost_class", cls).put("record_state", state)
            .put("asset_purchase", asset).put("paid_at", at).put("farm_season_id", season ?: JSONObject.NULL), null, null, SyncState.ACCEPTED, null)

    @Test fun onlyActiveVcPaymentsOfRunningSeasonsCount() {
        val rows = listOf(pay("a", "gh1", "f1", "200000"), pay("b", "gh1", "f1", "350000", at = "2026-12-12T08:00:00+07:00"),
            pay("fc", "gh1", "f1", "9000000", cls = "FC"), pay("cancel", "gh1", "f1", "1", state = "cancelled"),
            pay("asset", "gh1", "f1", "5", asset = true), pay("closed", "gh2", "f0", "70000"), pay("c", "gh2", "f1", "120000"))
        val groups = VcHistory.group(rows, setOf("f1"), mapOf("gh1" to "f1", "gh2" to "f1", "gh3" to "f1"))
        assertEquals(listOf("gh1", "gh2", "gh3"), groups.map { it.greenhouseId })
        // Newest first; FC, cancelled, asset and closed-season payments are left out.
        assertEquals(listOf("b", "a"), groups[0].rows.map { it.id })
        assertEquals(BigDecimal("550000"), groups[0].total)
        assertEquals(listOf("c"), groups[1].rows.map { it.id })
        // A greenhouse in the running season with no payment yet still gets its "Tambah biaya".
        assertEquals(emptyList<String>(), groups[2].rows.map { it.id })
        assertEquals("f1", groups[2].farmSeasonId)
    }

    @Test fun noRunningSeasonShowsNothing() {
        assertEquals(emptyList<String>(), VcHistory.group(listOf(pay("a", "gh1", "f1", "1")), emptySet(), emptyMap()).map { it.greenhouseId })
    }
}
