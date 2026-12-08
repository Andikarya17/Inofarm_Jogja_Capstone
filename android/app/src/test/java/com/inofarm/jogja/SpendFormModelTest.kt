package com.inofarm.jogja

import com.inofarm.jogja.feature.expenses.EligibleGh
import com.inofarm.jogja.feature.expenses.KeptLine
import com.inofarm.jogja.feature.financehome.CostLine
import com.inofarm.jogja.feature.expenses.SpendDraft
import com.inofarm.jogja.feature.expenses.SpendErrors
import com.inofarm.jogja.feature.expenses.SpendOptions
import com.inofarm.jogja.feature.farmseason.FarmSeason
import com.inofarm.jogja.feature.farmseason.FarmSeasonMember
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

class SpendFormModelTest {
    private val a = UUID.randomUUID().toString()
    private val b = UUID.randomUUID().toString()
    private val c = UUID.randomUUID().toString()
    private val line = UUID.randomUUID().toString()

    private fun member(season: String, gh: String, name: String, active: Boolean = true, open: Boolean = true) =
        FarmSeasonMember("m-$season-$gh", gh, name, active, open, emptyList(), BigDecimal.ZERO)
    private fun season(id: String, start: String, open: Boolean, vararg members: FarmSeasonMember) =
        FarmSeason(id, "Musim $id", LocalDate.parse(start), null, open, null, null, 1, members.toList(), BigDecimal.ZERO)

    @Test fun eligible_excludes_inactive_closed_member_and_closed_season_and_sorts_by_name_then_id() {
        val seasons = listOf(
            season("f1", "2026-11-01", true, member("f1", "z", "GH2"), member("f1", "y", "GH1"), member("f1", "x", "GH1"),
                member("f1", "off", "GH0", active = false), member("f1", "left", "GH9", open = false)),
            season("f2", "2026-12-01", false, member("f2", "closed", "GH3")))
        val eligible = SpendOptions.eligibleGreenhouses(seasons)
        assertEquals(listOf("x", "y", "z"), eligible.map { it.id })
        assertTrue(eligible.all { it.farmSeasonId == "f1" })
        // The cached greenhouse row that says inactive wins over the member copy.
        val vetoed = SpendOptions.eligibleGreenhouses(seasons, listOf(JSONObject().put("id", "y").put("active", false)))
        assertEquals(listOf("x", "z"), vetoed.map { it.id })
    }

    @Test fun running_seasons_newest_first() {
        val seasons = listOf(season("old", "2026-10-01", true), season("closed", "2026-12-05", false), season("new", "2026-11-01", true))
        assertEquals(listOf("new", "old"), SpendOptions.runningSeasons(seasons).map { it.id })
    }

    private val eligible = listOf(EligibleGh(a, "GH1", "f1"), EligibleGh(b, "GH2", "f1"), EligibleGh(c, "GH3", "f2"))
    private fun draft() = SpendDraft(greenhouseId = a, farmSeasonId = "f1", costLineId = line, amount = "100", date = "2026-12-01", time = "09:00")

    @Test fun start_prefers_eligible_greenhouse_else_sole_member_of_default_season() {
        val seasons = listOf(season("f1", "2026-11-01", true), season("f2", "2026-12-01", true), season("f3", "2026-12-07", true))
        assertEquals(b to "f1", SpendOptions.start(eligible, seasons, b, null))
        // f3 is newest but has no eligible greenhouse; f2 is the newest with one, and its only member is picked.
        assertEquals(c to "f2", SpendOptions.start(eligible, seasons, "unknown", null))
        // Two members: the manager chooses.
        assertEquals("" to "f1", SpendOptions.start(eligible, seasons, null, "f1"))
        assertEquals("" to "", SpendOptions.start(emptyList(), seasons, a, null))
    }

    @Test fun pick_all_creates_ids_once_with_main_as_draft_id() {
        val all = SpendOptions.pickAll(draft(), eligible)
        assertTrue(all.allGreenhouses)
        assertEquals(listOf(a, b), all.splitIds.keys.toList())
        assertEquals(all.id, all.splitIds[a])
        assertNotEquals(all.id, all.splitIds[b])
        assertTrue(all.validation().isEmpty())
        // Choosing it again keeps the same ids, so a resend reuses them.
        assertEquals(all, SpendOptions.pickAll(all, eligible))
        val single = SpendOptions.pickGreenhouse(all, eligible[1])
        assertFalse(single.allGreenhouses)
        assertEquals(line, single.costLineId)
        val again = SpendOptions.pickAll(single, eligible)
        assertEquals(b, again.greenhouseId)
        assertEquals(again.id, again.splitIds[b])
        assertTrue(again.validation().isEmpty())
    }

    @Test fun batch_without_main_in_split_is_refused() {
        val all = SpendOptions.pickAll(draft(), eligible)
        val broken = all.copy(splitIds = all.splitIds - a + (c to UUID.randomUUID().toString()))
        assertEquals("Pilih greenhouse.", broken.validation()["greenhouse"])
        assertThrows(IllegalArgumentException::class.java) { broken.payload() }
    }

    @Test fun other_class_must_be_fc_or_vc() {
        val other = draft().copy(other = true, costLineId = "", otherName = "Ongkos")
        assertTrue(other.validation().isEmpty())
        assertEquals("FC", other.copy(otherClass = "FC").payload().getString("cost_class"))
        assertEquals("Pilih biaya tetap atau biaya variabel.", other.copy(otherClass = "XX").validation()["other_class"])
    }

    @Test fun switching_season_or_greenhouse_set_regenerates_split() {
        val all = SpendOptions.pickAll(draft(), eligible)
        val moved = SpendOptions.pickSeason(all, eligible, "f2")
        assertEquals(c, moved.greenhouseId); assertFalse(moved.allGreenhouses); assertTrue(moved.splitIds.isEmpty())
        assertEquals("", moved.costLineId)
        assertSame(all, SpendOptions.pickSeason(all, eligible, "f1"))
        val grown = eligible + EligibleGh(UUID.randomUUID().toString(), "GH4", "f1")
        val refreshed = SpendOptions.refreshSplit(all, grown)!!
        assertEquals(3, refreshed.splitIds.size); assertEquals(refreshed.id, refreshed.splitIds[a])
        assertNull(SpendOptions.refreshSplit(all, eligible))
        val shrunk = SpendOptions.refreshSplit(all, eligible.drop(1))!!
        assertFalse(shrunk.allGreenhouses); assertEquals(b, shrunk.greenhouseId)
    }

    @Test fun split_shares_follow_name_order_and_leftover_goes_last() {
        val all = SpendOptions.pickAll(draft().copy(amount = "100000,01"), eligible)
        val shares = SpendOptions.splitShares(all, eligible)
        assertEquals(listOf("GH1" to BigDecimal("50000.00"), "GH2" to BigDecimal("50000.01")), shares)
    }

    @Test fun server_field_errors_map_by_suffix() {
        val error = JSONObject().put("code", "validation_failed").put("field_errors", JSONObject()
            .put("operation.payload.amount", JSONArray().put("Nominal salah."))
            .put("cost_line_id", JSONArray().put("Pilih biaya dari lembar musim ini."))
            .put("operation.payload.cost_line_name", "Ketik nama biaya.")
            .put("operation.payload.split.0.expense_id", JSONArray().put("Daftar greenhouse salah."))
            .put("paid_at", JSONArray().put("Tanggal salah."))
            .put("mystery", JSONArray().put("Lainnya.")))
        val mapped = SpendErrors.fromServer(error)
        assertEquals("Nominal salah.", mapped["amount"])
        assertEquals("Pilih biaya dari lembar musim ini.", mapped["line"])
        assertEquals("Ketik nama biaya.", mapped["other_name"])
        assertEquals("Daftar greenhouse salah.", mapped["greenhouse"])
        assertEquals("Tanggal salah.", mapped["paid_at"])
        assertEquals("Lainnya.", mapped["form"])
        assertTrue(SpendErrors.fromServer(null).isEmpty())
    }

    @Test fun corrected_row_keeps_its_line_after_it_left_the_sheet() {
        val removed = UUID.randomUUID().toString()
        val lines = listOf(CostLine(line, "Sewa tanah", "FC", null, true, 2))
        val row = JSONObject().put("cost_line_id", removed).put("cost_line_name", "Benih lama").put("cost_class", "VC")
        val kept = SpendOptions.keptLine(row)
        assertEquals(KeptLine(removed, "Benih lama", "VC"), kept)
        assertNull(SpendOptions.keptLine(JSONObject().put("cost_line_id", JSONObject.NULL).put("cost_line_name", "Ongkos")))
        assertEquals(listOf(line to "Sewa tanah", removed to "Benih lama"), SpendOptions.lineChoices(lines, kept))
        assertEquals(listOf(line to "Sewa tanah"), SpendOptions.lineChoices(lines, KeptLine(line, "Sewa tanah", "FC")))
        val correction = draft().copy(costLineId = removed, baseVersion = 2)
        assertFalse(SpendOptions.lineGone(correction, lines, kept))
        // Another removed line, or a new form without a kept line, is refused before Simpan.
        assertTrue(SpendOptions.lineGone(correction.copy(costLineId = UUID.randomUUID().toString()), lines, kept))
        assertTrue(SpendOptions.lineGone(correction, lines, null))
        assertFalse(SpendOptions.lineGone(correction.copy(other = true), lines, null))
    }
}
