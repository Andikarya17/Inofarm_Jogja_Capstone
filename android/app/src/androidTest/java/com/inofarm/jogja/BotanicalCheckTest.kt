package com.inofarm.jogja

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.verification.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Screens 051, 052, 053 and 107: Cek catatan pekerja. */
class BotanicalCheckTest : BotanicalScreens() {
    private var action by mutableStateOf("")
    private val context = CultivationUiState(greenhouses = listOf(JSONObject().put("id", "gh1").put("name", "GH1")), seasons = listOf(JSONObject().put("id", "s1").put("greenhouse_id", "gh1").put("farm_season_name", "Musim 4")),
        groups = listOf(JSONObject().put("id", "g1").put("season_id", "s1").put("variety_id", "v1").put("active", true)), varieties = listOf(JSONObject().put("id", "v1").put("name", "Sweet Hami")),
        materials = listOf(JSONObject().put("id", "m1").put("name", "Abamektin")), units = listOf(JSONObject().put("id", "u1").put("name", "mL/L")))
    private fun entry(id: String, type: String, who: String, at: String, status: String = "pending", version: Int = 1, batch: String = id) = JSONObject().put("status", status).put("current_version", version)
        .put("context", JSONObject().put("greenhouse_id", "gh1").put("greenhouse", "GH1").put("season", "Musim 4").put("group", JSONObject.NULL).put("variety", JSONObject.NULL))
        .put("activity", JSONObject().put("id", id).put("entry_batch_id", batch).put("activity_type", type).put("recorded_by_name", who).put("occurred_at", at).put("record_state", "active").put("version", version).put("work_state", "completed")
            .put("season_id", "s1").put("planting_group_id", if (type == "spray") "g1" else JSONObject.NULL).put("notes", "Bercak kuning di daun bawah")
            .put("materials", JSONArray().put(JSONObject().put("id", "am").put("material_id", "m1").put("material_name", "Abamektin").put("unit_id", "u1").put("unit_name", "mL/L").put("quantity", "1.000000"))))
    private val spray = entry("a1", "spray", "Pekerja A", "2026-12-12T01:10:00Z")
    private val feed = entry("a2", "nutrition", "Pekerja B", "2026-12-12T08:30:00Z")

    @Composable private fun List(pick: CheckPick, rows: List<CheckLine>, pending: Boolean = true) = Column(Modifier.fillMaxSize().background(botanical.background)) {
        BotanicalTop("Cek catatan pekerja", {})
        CheckListPage(ReviewKind.ACTIVITY, pending, " · ${rows.size}", pick, rows, false, null, { action = it.wire }, { action = "pending $it" }, { action = "filter" }, { action = "clear" }, { action = it }, {}) {}
    }

    @Test fun list() {
        val rows = listOf(listOf(spray), listOf(feed)).map { CheckText.line(ReviewKind.ACTIVITY, it) }
        screen("051", 852) { List(CheckPick(), rows) }
        for ((tag, want) in listOf("verification-activity-a1" to "a1", "verification-kind-option-harvest" to "harvest", "verification-status-option-decided" to "pending false", "verification-filter" to "filter")) {
            rule.onNodeWithTag(tag).performClick(); assertEquals(want, action) }
    }

    @Test fun oneLineForAnEntry() {
        assertEquals("Penyemprotan dan Nutrisi · GH1", CheckText.line(ReviewKind.ACTIVITY, listOf(spray, feed)).title)
        assertEquals("Perlu diperbaiki", CheckText.line(ReviewKind.ACTIVITY, listOf(entry("a3", "spray", "Pekerja A", "2026-12-12T01:10:00Z", "invalid"))).status)
    }

    @Test fun detail() {
        var asking by mutableStateOf(false); var reason by mutableStateOf(""); var checked by mutableStateOf(false)
        val page = CheckPage.of(ReviewKind.ACTIVITY, spray, emptyList(), emptyList(), context)
        screen("052", 852) { Column(Modifier.fillMaxSize().background(botanical.background)) { BotanicalTop(page.title, {})
            CheckDetailPage(ReviewKind.ACTIVITY, page, asking, reason, checked, false, null, null, { reason = it }, { if (asking) { checked = true; if (reason.isNotBlank()) action = "reject" } else asking = true }, { action = "accept" }) {} } }
        rule.onNodeWithTag("verification-decision-option-invalid").performClick()
        rule.onNodeWithText("Kirim perbaikan").performClick()
        rule.onNodeWithText("Isi alasannya", substring = true).assertExists()
        rule.onNodeWithTag("verification-reason").performTextInput("Dosis terlalu tinggi")
        rule.onNodeWithTag("verification-decision-option-invalid").performClick(); assertEquals("reject", action)
        rule.onNodeWithTag("verification-decision-option-valid").performClick(); assertEquals("accept", action)
    }

    /** 22 Dec 2026: the way on appears only when nothing is left to decide on this page. */
    @Test fun nextOrBackAfterTheDecision() {
        var next by mutableStateOf<(() -> Unit)?>({ action = "next" })
        var page by mutableStateOf(CheckPage.of(ReviewKind.ACTIVITY, spray, emptyList(), emptyList(), context))
        show(852) { CheckDetailPage(ReviewKind.ACTIVITY, page, false, "", false, false, null, null, {}, {}, {}, next, { action = "back" }) {} }
        rule.onNodeWithTag("verification-next").assertDoesNotExist()
        page = CheckPage.of(ReviewKind.ACTIVITY, entry("a1", "spray", "Pekerja A", "2026-12-12T01:10:00Z", "valid"), emptyList(), emptyList(), context)
        rule.onNodeWithText("Catatan berikutnya").performClick(); assertEquals("next", action)
        next = null
        rule.onNodeWithText("Kembali ke daftar").performClick(); assertEquals("back", action)
    }

    @Test fun decidedAndCorrected() {
        val decided = CheckPage.of(ReviewKind.ACTIVITY, entry("a1", "spray", "Pekerja A", "2026-12-12T01:10:00Z", "invalid").put("decision", JSONObject().put("reason", "Dosis terlalu tinggi")), emptyList(), emptyList(), context)
        assertFalse(decided.decidable); assertEquals("Perlu diperbaiki: Dosis terlalu tinggi", decided.decided)
        val corrected = CheckPage.of(ReviewKind.ACTIVITY, entry("a1", "spray", "Pekerja A", "2026-12-12T01:10:00Z", version = 2), emptyList(), listOf(JSONObject().put("activity_version", 1).put("decision", "invalid").put("reason", "Dosis terlalu tinggi")), context)
        assertEquals(listOf("Revisi 2. Sebelumnya perlu diperbaiki: Dosis terlalu tinggi"), corrected.notes)
    }

    @Test fun empty() {
        var pick by mutableStateOf(CheckPick())
        screen("053", 852) { List(pick, emptyList()) }
        pick = CheckPick(house = "gh1")
        rule.onNodeWithText("Tidak ada kegiatan yang cocok").assertExists()
        rule.onNodeWithTag("verification-filter-reset").performClick(); assertEquals("clear", action)
    }

    @Test fun filter() {
        var applied: CheckPick? = null
        val rows = listOf(listOf(spray), listOf(feed)).map { CheckText.line(ReviewKind.ACTIVITY, it) }
        screen("107", 852) { Box { List(CheckPick(), rows); Box(Modifier.matchParentSize().background(botanical.scrim)); Box(Modifier.align(Alignment.BottomCenter)) {
            CheckFilterBody(ReviewKind.ACTIVITY, CheckPick(worker = "w1"), listOf("gh1" to "GH1", "gh3" to "GH3"), listOf("w1" to "Pekerja A", "w2" to "Pekerja B"), {}) { applied = it } } } }
        rule.onNodeWithTag("verification-greenhouse-option-gh3").performClick()
        rule.onNodeWithTag("verification-filter-done").performClick()
        assertEquals(CheckPick("gh3", "w1"), applied)
        rule.onNodeWithTag("verification-filter-clear").performClick(); assertEquals(CheckPick(), applied)
        assertEquals("Tanggal akhir tidak boleh sebelum tanggal awal.", CheckPick(from = "2026-12-10", until = "2026-12-01").dateError)
    }
}
