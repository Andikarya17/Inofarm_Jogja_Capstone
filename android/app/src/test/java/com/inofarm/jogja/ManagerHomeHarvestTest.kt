package com.inofarm.jogja

import com.inofarm.jogja.feature.managerhome.harvestHeadline
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class ManagerHomeHarvestTest {
    @Test fun closedSeasonHarvestIsShownWithItsSeason() {
        // QA 10 Dec 2026 (P2-2): after the close the greenhouse page said "Belum ada panen" for 196 kg.
        val closed = JSONObject().put("records", 3).put("weight_kg", "196.000000").put("fruit_count", JSONObject.NULL)
            .put("season_name", "Musim Uji Alur Des 2026")
        assertEquals("196 kg" to "3 catatan panen · Musim Uji Alur Des 2026", harvestHeadline(closed))
    }

    @Test fun runningPeriodHarvestKeepsItsOldNote() {
        val running = JSONObject().put("records", 1).put("weight_kg", "12.500000").put("fruit_count", JSONObject.NULL)
        assertEquals("12,5 kg" to "1 catatan panen", harvestHeadline(running))
    }

    @Test fun noHarvestStaysBelumAdaPanen() {
        assertEquals("Belum ada panen" to null, harvestHeadline(null))
        assertEquals("Belum ada panen" to null, harvestHeadline(JSONObject().put("records", 0).put("weight_kg", "0").put("fruit_count", 0)))
    }
}
