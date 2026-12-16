package com.inofarm.jogja

import com.inofarm.jogja.feature.farmseason.FarmSeason
import java.math.BigDecimal
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FarmSeasonModelTest {
    private fun row(id: String, name: String, start: String, status: String = "open"): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("start_date", start).put("notes", JSONObject.NULL)
        .put("status", status).put("closed_at", JSONObject.NULL).put("closed_by_name", JSONObject.NULL)
        .put("version", 3).put("sales_amount", "1500000.00")
        .put(
            "members",
            JSONArray().put(
                JSONObject().put("season_id", "s1").put("greenhouse_id", "g1").put("greenhouse_name", "GH1")
                    .put("greenhouse_active", true).put("status", "open").put("harvested_kg", "12.500000")
                    .put(
                        "groups",
                        JSONArray()
                            .put(JSONObject().put("id", "p1").put("variety_name", "Inthanon").put("sowing_date", "2026-10-20"))
                            .put(JSONObject().put("id", "p2").put("variety_name", "Alisha").put("sowing_date", JSONObject.NULL)),
                    ),
            ),
        )

    @Test fun parsesWireShape() {
        val s = FarmSeason.from(row("a", "Musim Akhir 2026", "2026-10-20"))
        assertTrue(s.open)
        assertEquals(LocalDate.of(2026, 10, 20), s.startDate)
        assertNull(s.notes)
        assertNull(s.closedAt)
        assertNull(s.closedByName)
        assertEquals(3L, s.version)
        assertEquals(BigDecimal("1500000.00"), s.salesAmount)
        val m = s.members.single()
        assertTrue(m.open)
        assertTrue(m.greenhouseActive)
        assertEquals(BigDecimal("12.500000"), m.harvestedKg)
        assertEquals(LocalDate.of(2026, 10, 20), m.groups[0].sowingDate)
        assertNull(m.groups[1].sowingDate)
        assertTrue(!FarmSeason.from(row("b", "X", "2026-01-01", "closed")).open)
    }

    @Test fun listSortsNewestStartFirst() {
        val data = JSONArray().put(row("a", "Lama", "2026-06-01")).put(row("b", "Baru", "2026-10-20"))
        val list = FarmSeason.list(data)
        assertEquals(LocalDate.of(2026, 10, 20), list[0].startDate)
        assertEquals("Lama", list[1].name)
    }

    @Test fun memberNamesEveryVarietySown() {
        fun member(vararg names: String) = com.inofarm.jogja.feature.farmseason.FarmSeasonMember("s", "g", "GH A", true, true,
            names.mapIndexed { i, name -> com.inofarm.jogja.feature.farmseason.MemberGroup("$i", name, null) }, java.math.BigDecimal.ZERO)
        org.junit.Assert.assertEquals("Golden Aroma dan Inthanon", member("Inthanon", "Golden Aroma", "Inthanon").varieties)
        org.junit.Assert.assertNull(member().varieties)
    }
}
