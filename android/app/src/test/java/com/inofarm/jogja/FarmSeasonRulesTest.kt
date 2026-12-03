package com.inofarm.jogja

import com.inofarm.jogja.feature.farmseason.FarmSeason
import com.inofarm.jogja.feature.farmseason.FarmSeasonMember
import com.inofarm.jogja.feature.farmseason.FarmSeasonRules
import java.math.BigDecimal
import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FarmSeasonRulesTest {
    private fun gh(id: String, name: String, active: Boolean = true) =
        JSONObject().put("id", id).put("name", name).put("active", active)

    private fun season(id: String, name: String, open: Boolean, vararg ghIds: String) = FarmSeason(
        id, name, LocalDate.of(2026, 10, 20), null, open, null, null, 1L,
        ghIds.map { FarmSeasonMember(id, it, it, true, true, emptyList(), BigDecimal.ZERO) }, BigDecimal.ZERO,
    )

    private val all = listOf(gh("g1", "GH1"), gh("g2", "GH2"), gh("g3", "GH3"), gh("g4", "GH4"), gh("g5", "GH5"), gh("g6", "GH6", false))

    @Test fun nameIgnoresCaseAndSpaces() {
        val existing = listOf(season("a", "Musim Akhir 2026", true))
        assertEquals("Nama ini sudah dipakai musim lain.", FarmSeasonRules.nameError("musim  akhir 2026 ", existing))
        assertEquals("Isi nama musim.", FarmSeasonRules.nameError("   ", existing))
        assertEquals("Nama maksimal 150 karakter.", FarmSeasonRules.nameError("x".repeat(151), existing))
        assertNull(FarmSeasonRules.nameError("Musim Baru", existing))
    }

    @Test fun renameKeepsOwnName() {
        val existing = listOf(season("a", "Musim Akhir 2026", true))
        assertNull(FarmSeasonRules.nameError("Musim Akhir 2026", existing, selfId = "a"))
    }

    @Test fun startErrorRequiresDate() {
        assertEquals("Pilih tanggal mulai dari kalender.", FarmSeasonRules.startError(""))
        assertNull(FarmSeasonRules.startError("2026-10-20"))
    }

    @Test fun greenhouseInAnotherRunningSeasonIsDisabled() {
        val seasons = listOf(season("a", "Uji varietas GH4", true, "g4"))
        val choices = FarmSeasonRules.choices(all, seasons)
        val gh4 = choices.single { it.id == "g4" }
        assertFalse(gh4.enabled)
        assertEquals("Masih ikut Uji varietas GH4. Tutup musim itu dulu atau pilih nanti.", gh4.reason)
        assertTrue(choices.single { it.id == "g1" }.enabled)
        assertTrue(choices.none { it.id == "g6" })
    }

    @Test fun currentMembersAreOmitted() {
        val current = season("c", "Musim C", true, "g1")
        val choices = FarmSeasonRules.choices(all, listOf(current), current)
        assertTrue(choices.none { it.id == "g1" })
        assertTrue(choices.single { it.id == "g2" }.enabled)
    }

    @Test fun closedSeasonDoesNotBlockGreenhouse() {
        val choices = FarmSeasonRules.choices(all, listOf(season("a", "Lama", false, "g4")))
        assertTrue(choices.single { it.id == "g4" }.enabled)
    }

    @Test fun outsideListsGreenhousesWithoutRunningSeason() {
        val seasons = listOf(season("a", "A", true, "g1", "g2"), season("b", "B", true, "g3"), season("c", "C", false, "g5"))
        val sections = FarmSeasonRules.homeSections(seasons, all.take(5).reversed() + all[5])
        assertEquals(2, sections.running.size)
        assertEquals(listOf("GH4", "GH5"), sections.outside.map { it.optString("name") })
    }

    @Test fun hssCountsFromDayOne() {
        assertEquals(77L, FarmSeasonRules.hss(LocalDate.of(2026, 10, 20), LocalDate.of(2027, 1, 4)))
        assertEquals(1L, FarmSeasonRules.hss(LocalDate.of(2026, 10, 20), LocalDate.of(2026, 10, 20)))
        assertNull(FarmSeasonRules.hss(null, LocalDate.of(2027, 1, 4)))
    }

    @Test fun emptySelectionIsRejected() {
        assertEquals("Pilih sedikitnya satu greenhouse.", FarmSeasonRules.selectionError(emptySet()))
        assertNull(FarmSeasonRules.selectionError(setOf("g1")))
    }

    @Test fun greenhouseWithAnActiveGroupInItsOpenSeasonCountsAsSown() {
        val seasons = listOf(JSONObject().put("id", "s1").put("greenhouse_id", "g1").put("status", "open"),
            JSONObject().put("id", "s0").put("greenhouse_id", "g2").put("status", "closed"),
            JSONObject().put("id", "s2").put("greenhouse_id", "g2").put("status", "open"),
            JSONObject().put("id", "s3").put("greenhouse_id", "g3").put("status", "open"))
        val groups = listOf(JSONObject().put("id", "p1").put("season_id", "s1").put("active", true),
            JSONObject().put("id", "p0").put("season_id", "s0").put("active", true),
            JSONObject().put("id", "p3").put("season_id", "s3").put("active", false))
        // Sown regardless of the running period: only the open membership and the active group count.
        assertTrue(FarmSeasonRules.sownInOpenSeason("g1", seasons, groups))
        assertFalse(FarmSeasonRules.sownInOpenSeason("g2", seasons, groups))
        assertFalse(FarmSeasonRules.sownInOpenSeason("g3", seasons, groups))
        assertFalse(FarmSeasonRules.sownInOpenSeason("g9", seasons, groups))
    }

    private fun member(gh: String, active: Boolean, kg: String = "0") = FarmSeasonMember("s-$gh", gh, gh, active, true, emptyList(), BigDecimal(kg))

    @Test fun inactiveGreenhouseHiddenFromHomeCard() {
        val season = season("a", "Musim 1", true).copy(members = listOf(member("g1", true), member("g6", false), member("g2", true)))
        assertEquals(listOf("g1", "g2"), FarmSeasonRules.visibleHomeMembers(season, all).map { it.greenhouseId })
        // A greenhouse turned off since the season was read is hidden too.
        val stale = season.copy(members = listOf(member("g1", true), member("g2", true)))
        assertEquals(listOf("g1"), FarmSeasonRules.visibleHomeMembers(stale, all.map { if (it.optString("id") == "g2") gh("g2", "GH2", false) else it }).map { it.greenhouseId })
    }

    @Test fun deletableOnlyWhenUnused() {
        val empty = season("a", "Musim 1", true, "g1", "g2")
        assertTrue(FarmSeasonRules.canDelete(empty))
        assertFalse(FarmSeasonRules.canDelete(empty.copy(open = false, closedAt = "2026-11-01T00:00:00Z")))
        // Reopened after a close: it has a frozen copy, so it stays.
        assertFalse(FarmSeasonRules.canDelete(empty.copy(closedAt = "2026-11-01T00:00:00Z")))
        assertFalse(FarmSeasonRules.canDelete(empty.copy(members = listOf(member("g1", true, "9.05")))))
        assertFalse(FarmSeasonRules.canDelete(empty.copy(salesAmount = BigDecimal("350000.00"))))
    }

    @Test fun historyGreenhouseChoiceSaysInactive() {
        assertEquals("GH6 (nonaktif)", com.inofarm.jogja.feature.history.greenhouseChoiceName(gh("g6", "GH6", false)))
        assertEquals("GH1", com.inofarm.jogja.feature.history.greenhouseChoiceName(gh("g1", "GH1")))
    }
}
