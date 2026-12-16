package com.inofarm.jogja

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.history.*
import com.inofarm.jogja.feature.managerhome.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.ZonedDateTime

/** Screens 028, 029, 030 and 071: one greenhouse. */
class BotanicalHouseTest : BotanicalScreens() {
    private var action by mutableStateOf("")
    private var tab by mutableStateOf("summary")
    private val actions = HouseActions({ action = "back" }, { action = "period" }, { action = "sow" }, { action = "measure" }, { action = "trend" }, { action = "record" }, { action = it },
        { action = "recap" }, { action = "rename" }, { action = "variety" }, { action = "season" }, { action = "schedule" }, { action = "target" }, { action = "material" },
        { action = "unit" }, { action = "grade" }, { action = "off" }, { action = "on" }, { action = "delete" })
    private val gh1 = HouseView("gh", "GH1", "Sweet Hami", HouseState.Growing, "Musim 4 · semai Jumat, 11 Des 2026", age = "HSS 7", ageNote = "dicatat 11 Des 2026", phase = "Vegetatif",
        ec = "1,8", reading = "Belum ada pengukuran hari ini", lastActivity = "AB Mix 2 L, Kalsium 200 gram · 12 Des 15.30",
        cost = HouseCost("Musim 4", BigDecimal(3500000), BigDecimal(3200000)),
        groups = listOf(HouseGroup("g1", "Sweet Hami", "Musim 4 · semai 11 Des", false, BigDecimal("12"), BigDecimal("2"), BigDecimal.ZERO, "Target 250 kg layak · tercapai 5%")),
        counts = HouseCounts(4, "Musim 4", 0, 0, 4, "mL, L, gram, kg", "Layak, Cacat"))
    private val line = RecordLine("a", "Nutrisi", "AB Mix 2 Liter, Kalsium 200 gram", "GH1", "Pekerja B", ZonedDateTime.parse("2026-12-12T15:30:00+07:00"), "Belum dicek", RowTone.Info, RowMark.Activity)

    @Composable private fun Page(view: HouseView) = Column(Modifier.fillMaxSize().background(botanical.background)) {
        BotanicalTop(HouseHeading.title(view), actions.back) { val (label, tone) = HouseHeading.badge(view); val (bg, ink) = farmToneColors(tone); BotanicalTag(label, if (label == "Aktif") botanical.successContainer else bg, if (label == "Aktif") botanical.success else ink, Modifier.padding(end = androidx.compose.ui.unit.Dp(12f))) }
        HousePage(view, tab, { tab = it }, false, null, actions, listOf(line), { action = it.id }, refresh = {})
    }

    @Test fun summary() {
        screen("028", 958) { Page(gh1) }
        rule.onNodeWithTag("hub-measure").performClick()
        assertEquals("measure", action)
        rule.onNodeWithTag("manager-period-history").performClick()
        assertEquals("period", action)
        rule.onNodeWithTag("hub-section-activity").performClick()
        rule.onNodeWithText("12 Des 15.30 · Pekerja B").assertExists()
        rule.onNodeWithTag("finance-record-a").performClick()
        assertEquals("a", action)
        rule.onNodeWithTag("hub-section-harvest").performClick()
        rule.onNodeWithText("Target 250 kg layak · tercapai 5%").assertExists()
        rule.onNodeWithTag("hub-section-finance").performClick()
        rule.onNodeWithText("Rp6.700.000").assertExists()
    }

    @Test fun settings() {
        tab = "settings"
        screen("029", 1330) { Page(gh1) }
        for ((tag, name) in listOf("gh-rename" to "rename", "gh-varieties" to "variety", "gh-schedules" to "schedule", "gh-targets" to "target", "gh-units" to "unit", "admin-toggle-active" to "off")) {
            rule.onNodeWithTag(tag).performScrollTo().performClick()
            assertEquals(name, action)
        }
    }

    @Test fun empty() {
        screen("030", 852) { Page(HouseView("gh2", "GH2", null, HouseState.Empty, "Belum ikut musim")) }
        rule.onNodeWithTag("hub-start-planting").performClick()
        assertEquals("sow", action)
    }

    @Test fun planting() {
        var picked by mutableStateOf("g2")
        val options = listOf(PeriodOption("g1", "Sweet Hami", "700 tanaman · semai 11 Des · sekarang", true), PeriodOption("g2", "Golden Aroma (uji)", "40 tanaman · semai 11 Des", true))
        screen("071", 852) {
            Box { Page(gh1); Box(Modifier.matchParentSize().background(botanical.scrim)); Box(Modifier.align(Alignment.BottomCenter)) {
                PeriodSheetBody("GH1", options, picked, "", false, null, true, "Simpan tanam saat ini", { picked = it }, {}, { action = "close" }, { action = "save" }) } }
        }
        rule.onNodeWithTag("manager-period-option-g1").performClick()
        assertEquals("g1", picked)
        rule.onNodeWithTag("manager-period-confirm").performClick()
        assertEquals("save", action)
    }
}
