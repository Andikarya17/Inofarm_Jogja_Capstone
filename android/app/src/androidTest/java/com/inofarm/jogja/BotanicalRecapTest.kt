package com.inofarm.jogja

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.harvest.*
import com.inofarm.jogja.feature.harvest.domain.*
import com.inofarm.jogja.feature.managerhome.HouseGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** Screens 037, 097, 100 (Rekap panen) and 101 to 104 (one planting group). */
class BotanicalRecapTest : BotanicalScreens() {
    private var action by mutableStateOf("")
    private val zero = BigDecimal.ZERO
    private fun n(v: String) = BigDecimal(v)
    private val houses = listOf("gh1" to "GH1", "gh3" to "GH3", "gh2" to "GH2")
    private val days = listOf(HarvestDay(LocalDate.parse("2026-12-12"), n("12"), n("2")), HarvestDay(LocalDate.parse("2026-12-13"), n("16"), n("3")))
    private fun group(id: String, name: String, detail: String, good: String, bad: String, done: Boolean = false, target: String? = null) = HouseGroup(id, name, detail, done, n(good), n(bad), zero, target)

    @Composable private fun Recap(view: RecapView) = Column(Modifier.fillMaxSize().background(botanical.background)) {
        BotanicalTop("Rekap panen", {})
        RecapPage(view, { action = it.name }, { action = "gh $it" }, { action = it }, { action = "retry" })
    }

    @Test fun nothingYet() {
        screen("037", 852) { Recap(RecapView(RecapTab.RUNNING, houses, null, listOf(group("a", "Sweet Hami", "GH1 · Musim 4", "0", "0"), group("b", "Golden Aroma (uji)", "GH1 · Musim 4", "0", "0"), group("c", "Yellow Hami", "GH3 · Musim 4", "0", "0")), "Pola panen Musim 4", emptyList())) }
        rule.onNodeWithTag("harvest-recap-tab-DONE").performClick(); assertEquals("DONE", action)
        rule.onNodeWithTag("harvest-recap-gh-option-gh3").performClick(); assertEquals("gh gh3", action)
        rule.onNodeWithTag("harvest-recap-b").performClick(); assertEquals("b", action)
    }

    @Test fun withHarvest() {
        screen("097", 1305) { Recap(RecapView(RecapTab.RUNNING, houses, null, listOf(group("a", "Sweet Hami", "GH1 · Musim 4", "21", "3.5"), group("b", "Golden Aroma (uji)", "GH1 · Musim 4", "7", "1.5"), group("c", "Yellow Hami", "GH3 · Musim 4", "0", "0")), "Pola panen Musim 4", days)) }
        rule.onNodeWithText("33 kg").assertExists()
    }

    @Test fun finished() {
        screen("100", 1080) { Recap(RecapView(RecapTab.DONE, houses, null, listOf(group("a", "Sweet Hami", "GH1 · Musim 2", "164", "26", true, "Target 170 kg layak · capaian 96%"), group("c", "Yellow Hami", "GH3 · Musim 2", "148", "23", true)), "Pola panen Musim 4", days)) }
        rule.onNodeWithText("361 kg").assertExists()
    }

    private val actions = GroupActions({ action = "target" }, { action = "finish" }, { action = "reopen" }, { action = it }, { action = "queue" })
    private fun view(done: Boolean) = GroupView("Sweet Hami", done, "GH1 · Musim 4", "Populasi 700 tanaman · semai 11 Des", n("21"), n("3.5"), zero, "19 buah",
        listOf(TargetProgress("Berat layak", 35, "21 kg dari target 60 kg, kurang 39 kg"), TargetProgress("Buah layak", 38, "19 buah dari target 50 buah, kurang 31 buah")), "Versi 1 · Pengelola · Hasil Musim 2 di GH1",
        if (done) "Panen ditandai selesai 13 Des 2026 · buah terakhir dipetik." else null, null, !done, !done, done, listOf(Triple("h2", "Panen GH1 19 kg", "13 Des 12.00 · Pengelola"), Triple("h1", "Panen GH1 14 kg", "12 Des 12.00 · Pengelola")))

    @Composable private fun Group(done: Boolean) = Column(Modifier.fillMaxSize().background(botanical.background)) {
        BotanicalTop("Sweet Hami", {}) { if (done) BotanicalTag("Selesai", modifier = Modifier.padding(end = 12.dp)) else BotanicalTag("Berjalan", botanical.successContainer, botanical.success, Modifier.padding(end = 12.dp)) }
        GroupPage(view(done), false, actions)
    }

    @Test fun running() {
        screen("101", 963) { Group(false) }
        for ((tag, want) in listOf("harvest-target-edit" to "target", "harvest-progress-transition" to "finish", "harvest-record-h1" to "h1")) { rule.onNodeWithTag(tag).performScrollTo().performClick(); assertEquals(want, action) }
    }

    @Test fun reopen() { screen("104", 978) { Group(true) }; rule.onNodeWithTag("harvest-progress-transition").performScrollTo().performClick(); assertEquals("reopen", action) }

    @Test fun finishDialog() {
        screen("103", 852) { Box { Group(false); BotanicalDialogOverlay("Tandai panen selesai?", "Catatan panen baru untuk GH1 Sweet Hami ditahan sampai panen dibuka lagi. Musim tetap berjalan.", "Tandai selesai", "Kembali", { action = "yes" }, {}, icon = BotanicalIcon.Harvest, danger = false) {
            BotanicalField("Catatan", "", {}, "note", optional = true) } } }
        rule.onNodeWithTag("dialog-confirm").performClick(); assertEquals("yes", action)
    }

    @Test fun target() {
        var draft by mutableStateOf(HarvestTargetDraft("60", "50", "Hasil Musim 2 di GH1"))
        screen("102", 852) { TargetForm(draft, "GH1 · Sweet Hami" to "Musim 4 · layak saat ini 0 kg", emptyMap(), null, false, {}, { action = "review" }) { draft = it } }
        rule.onNodeWithTag("harvest-target-kg").performTextReplacement("60.5")
        assertEquals(BigDecimal("60.5"), draft.weight)
        rule.onNodeWithTag("finance-review").performClick(); assertEquals("review", action)
        assertTrue(HarvestTargetDraft("60", "", "Hasil musim lalu").errors().isEmpty())
        assertEquals(setOf("target", "basis"), HarvestTargetDraft("", "", "12").errors().keys)
    }
}
