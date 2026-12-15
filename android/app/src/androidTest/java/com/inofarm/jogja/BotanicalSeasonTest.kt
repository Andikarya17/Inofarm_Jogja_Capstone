package com.inofarm.jogja

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.farmseason.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** Screens 054 to 059 (musim), 113 and 114 (GH masuk dan keluar), 121 and 122 (Ringkasan panen). */
class BotanicalSeasonTest : BotanicalScreens() {
    private var action by mutableStateOf("")
    private val today = LocalDate.parse("2026-12-13")
    private fun n(v: String) = BigDecimal(v)
    private fun group(name: String, sowing: String) = MemberGroup(name, name, LocalDate.parse(sowing))
    private fun member(id: String, name: String, vararg groups: MemberGroup) = FarmSeasonMember("s-$id", id, name, true, true, groups.toList(), BigDecimal.ZERO)
    private val gh1 = member("gh1", "GH1", group("Sweet Hami", "2026-12-11"))
    private val gh3 = member("gh3", "GH3", group("Yellow Hami", "2026-12-20"))
    private fun season(id: String, name: String, start: String, open: Boolean, vararg members: FarmSeasonMember) = FarmSeason(id, name, LocalDate.parse(start), null, open, if (open) null else "2026-12-13T02:00:00Z", null, 1, members.toList(), BigDecimal.ZERO)
    private val musim4 = season("m4", "Musim 4", "2026-12-11", true, gh1, gh3)
    private val actions = SeasonPageActions({ action = "house $it" }, { action = "remove ${it.id}" }, { action = "join $it" }, { action = "many" }, { action = "costs" }, { action = "sales" }, { action = "harvest" }, { action = "excel" },
        { action = "edit" }, { action = "delete" }, { action = "close" }, { action = "reopen" }, { action = "copy $it" })

    @Composable private fun Page(season: FarmSeason, others: List<Pair<String, String>> = listOf("gh2" to "GH2"), copied: String? = "Salinan Musim 2, perlu diperiksa") = Column(Modifier.fillMaxSize().background(botanical.background)) {
        BotanicalTop(season.name, {}) { val c = botanical; BotanicalTag(if (season.open) "Berjalan" else "Selesai", if (season.open) c.successContainer else c.variant, if (season.open) c.success else c.muted, Modifier.padding(end = 12.dp2())) }
        SeasonPage(SeasonPageView.of(season, null, others, copied, 0, emptyList(), LocalDate.parse("2026-12-13").takeIf { !season.open }, today), actions, false, null)
    }
    private fun Int.dp2() = androidx.compose.ui.unit.Dp(toFloat())

    @Test fun running() {
        screen("054", 1313) { Page(musim4) }
        for ((tag, want) in listOf("farm-season-page-member-gh1" to "house gh1", "farm-season-remove-gh3" to "remove gh3", "farm-season-join-gh2" to "join gh2", "farm-season-add" to "many", "farm-season-costs" to "costs", "farm-season-sales" to "sales",
            "farm-season-harvest-summary" to "harvest", "farm-season-excel" to "excel", "farm-season-edit-open" to "edit", "farm-season-delete" to "delete", "farm-season-close" to "close")) {
            rule.onNodeWithTag(tag).performScrollTo().performClick(); assertEquals(want, action) }
    }

    @Test fun closed() {
        screen("059", 1113) { Page(season("m4", "Musim 4", "2026-12-11", false, gh1, gh3)) }
        rule.onNodeWithTag("farm-season-close").assertDoesNotExist()
        rule.onNodeWithTag("farm-season-reopen").performScrollTo().performClick(); assertEquals("reopen", action)
    }

    @Test fun create() {
        var draft by mutableStateOf(SeasonDraft("Musim 5", "2026-12-13")); var step by mutableIntStateOf(1); var problems by mutableStateOf(emptyMap<String, String>())
        screen("055", 852) { SeasonForm(null, draft, listOf("gh2" to "GH2"), step, problems, null, false, { step = 1 }, { problems = seasonProblems(draft, listOf(musim4), null); if (problems.isEmpty()) step = 2 }) { draft = it; problems = emptyMap() } }
        rule.onNodeWithTag("farm-season-next").performClick()
        rule.onNodeWithText("Pilih sedikitnya satu greenhouse.").assertExists()
        rule.onNodeWithTag("farm-season-gh-gh2").performScrollTo().performClick()
        rule.onNodeWithTag("farm-season-next").performClick()
        rule.onNodeWithTag("farm-season-save").assertExists(); rule.onNodeWithText("Minggu, 13 Des 2026").assertExists()
        assertEquals("Musim 5", nextSeasonName(listOf(musim4, season("x", "Musim tanam akhir", "2026-01-01", false))))
        assertEquals("Nama ini sudah dipakai musim lain.", seasonProblems(SeasonDraft("musim 4", "2026-12-13", listOf("gh2")), listOf(musim4), null)["name"])
    }

    @Test fun edit() = screen("056", 852) { SeasonForm(musim4, SeasonDraft("Musim 4", "2026-12-11"), null, 1, emptyMap(), null, false, {}, {}) {} }

    @Test fun delete() = screen("057", 852) { Box { Page(season("m5", "Musim 5", "2026-12-20", true, member("gh2", "GH2")), emptyList()); BotanicalDialogOverlay("Hapus Musim 5?",
        "Belum ada GH yang semai atau catatan di musim ini. GH anggotanya kembali belum ikut musim. Tindakan ini tidak bisa dibatalkan.", "Hapus musim", "Kembali", {}, {}, bg = botanical.terra, ink = botanical.onTerra) } }

    @Test fun remove() = screen("114", 852) { Box { Page(season("m4", "Musim 4", "2026-12-11", true, gh1, member("gh2", "GH2"), gh3), emptyList()); BotanicalDialogOverlay("Keluarkan GH2 dari Musim 4?",
        "Greenhouse ini tidak lagi ikut musim. Pekerja tidak bisa mencatat di sana sampai dimasukkan ke musim lagi.", "Keluarkan", "Kembali", {}, {}, bg = botanical.terra, ink = botanical.onTerra) } }

    @Test fun close() {
        val wide = musim4.copy(members = listOf(member("gh1", "GH1", group("Sweet Hami", "2026-12-11"), group("Golden Aroma (uji)", "2026-12-11")), gh3))
        val lines = CloseText.lines(wide, CloseCheck(listOf("GH1" to 2, "GH3" to 1), emptyList(), emptyList()), 2, "Musim 2")
        screen("058", 974) { Column(Modifier.fillMaxSize().background(botanical.background)) { BotanicalTop("Tutup Musim 4", {})
            ClosePage(lines, listOf("Panen" to "0 kg", "Penjualan lunas" to "Rp0", "Total biaya musim" to "Rp10.200.000"), true, "", false, null, {}, { action = "recap" }, { action = "cancel" }) { action = "close" } } }
        assertEquals("GH1 Sweet Hami, GH1 Golden Aroma (uji), GH3 Yellow Hami. Boleh dibiarkan bila memang belum habis.", lines.first().detail)
        for ((tag, want) in listOf("farm-season-close-recap" to "recap", "farm-season-close-next" to "close", "farm-season-close-cancel" to "cancel")) { rule.onNodeWithTag(tag).performClick(); assertEquals(want, action) }
        assertEquals("Sisa buah 8 kg belum terjual", CloseText.lines(wide, CloseCheck(emptyList(), listOf(UnsoldStock("GH1", n("5"), n("3"))), emptyList()), 0, null)[1].title)
    }

    @Test fun join() {
        var picked by mutableStateOf(setOf("gh2")); var reviewing by mutableStateOf(false)
        val free = listOf("gh2" to "GH2", "gh4" to "GH4")
        screen("113", 852) { Box { Page(musim4, free); Box(Modifier.matchParentSize().background(botanical.scrim)); Box(Modifier.align(Alignment.BottomCenter)) {
            JoinBody("Musim 4", free, picked, reviewing, false, null, {}, { picked = it }, { reviewing = true }, { reviewing = false }) { action = "save" } } } }
        rule.onNodeWithTag("farm-season-select-all").performClick()
        rule.onNodeWithText("Masukkan 2 GH").performClick()
        rule.onNodeWithText("GH2, GH4").assertExists()
        rule.onNodeWithTag("farm-season-add-save").performClick(); assertEquals("save", action)
    }

    private val seasons = listOf("m4" to "Musim 4", "m2" to "Musim 2 · selesai", "m1" to "Musim 1 · selesai")
    private fun harvest(id: String, name: String, status: String, sowing: String, a: String, b: String, u: String, left: String, leftBad: String, vararg v: VarietyHarvest) =
        GreenhouseHarvest(id, name, status, listOf(LocalDate.parse(sowing)), n(a), n(b), n(left), v.toList(), n(u), n(leftBad))

    @Test fun summary() {
        val data = FarmHarvestSummary(n("28"), n("5"), n("0"), listOf(harvest("gh1", "GH1", "open", "2026-12-11", "28", "5", "0", "28", "5", VarietyHarvest("Sweet Hami", n("21"), n("3.5"), null), VarietyHarvest("Golden Aroma (uji)", n("7"), n("1.5"), null)),
            harvest("gh3", "GH3", "open", "2026-12-20", "0", "0", "0", "0", "0")))
        screen("121", 852) { Column(Modifier.fillMaxSize().background(botanical.background)) { BotanicalTop("Ringkasan panen", {}); HarvestSummaryPage(seasons, "m4", "Musim 4", true, data, null, today, { action = it }) {} } }
        rule.onNodeWithTag("farm-harvest-season-m1").performClick(); assertEquals("m1", action)
    }

    @Test fun summaryOfAnOldSeason() {
        val data = FarmHarvestSummary(n("250"), n("30"), n("18"), listOf(harvest("gh1", "GH1", "closed", "2026-07-20", "130", "16", "10", "0", "0", VarietyHarvest("Sweet Hami", n("130"), n("16"), null, n("10"))),
            harvest("gh3", "GH3", "closed", "2026-07-22", "120", "14", "8", "0", "0", VarietyHarvest("Yellow Hami", n("120"), n("14"), null, n("8")))))
        screen("122", 852) { Column(Modifier.fillMaxSize().background(botanical.background)) { BotanicalTop("Ringkasan panen", {}); HarvestSummaryPage(seasons, "m1", "Musim 1", false, data, null, today, {}) {} } }
    }
}
