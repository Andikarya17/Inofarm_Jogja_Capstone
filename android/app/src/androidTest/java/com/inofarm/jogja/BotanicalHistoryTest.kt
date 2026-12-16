package com.inofarm.jogja

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.history.*
import com.inofarm.jogja.feature.managerhome.ManagerNavigation
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZonedDateTime

/** Screens 033, 034, 035, 038, 105 and 106: Riwayat and its filter. */
class BotanicalHistoryTest : BotanicalScreens() {
    private var action by mutableStateOf("")
    private val actions = HistoryActions({ action = it.id }, { action = "filter" }, { action = "clear" }, { action = it.id }, { action = "trend" }, { action = "recap" },
        { action = "payments" }, { action = "assets" }, { action = "more" }, { action = "retry" })

    private fun line(id: String, title: String, detail: String, day: String, time: String, who: String, status: String, tone: RowTone, mark: RowMark, amount: String? = null, house: String = "GH1") =
        RecordLine(id, title, detail, house, who, ZonedDateTime.parse("${day}T$time:00+07:00"), status, tone, mark, amount)

    private val work = listOf(
        "Sabtu, 12 Des 2026" to listOf(
            line("a1", "Nutrisi", "AB Mix 2 L, Kalsium 200 gram", "2026-12-12", "15:30", "Pekerja B", "Belum dicek", RowTone.Info, RowMark.Activity),
            line("a2", "Penyemprotan", "Abamektin 1 mL/L", "2026-12-12", "08:10", "Pekerja A", "Belum dicek", RowTone.Info, RowMark.Activity)),
        "Jumat, 11 Des 2026" to listOf(line("a3", "Kegiatan GH1", "Ukur, nutrisi, semprot, stadia", "2026-12-11", "16:45", "Pengelola", "Terkirim", RowTone.Plain, RowMark.Activity)))

    @Composable private fun Shell(page: HistoryPage) = Column(Modifier.fillMaxSize().background(botanical.background)) {
        BotanicalTop("Riwayat") { BotanicalThemeButton() }
        Box(Modifier.weight(1f)) { HistoryPageView(page, actions) }
        ManagerNavigation(1, {}, {}, true)
    }

    private val options = HistoryOptions(listOf("gh1" to "GH1 · Sweet Hami", "gh3" to "GH3 · Yellow Hami", "gh2" to "GH2"), listOf("m4" to "Musim 4", "m2" to "Musim 2"), setOf("m4"),
        listOf("Sweet Hami", "Yellow Hami", "Golden Aroma (uji)"))

    @Test fun activities() {
        screen("033", 852) { Shell(HistoryPage(HistoryKind.Activity, work, "Semua GH · Musim 4 · diperbarui 09.12", 0)) }
        for ((tag, want) in listOf("history-chip-sale" to "sale", "history-chip-harvest" to "harvest", "finance-history-filters" to "filter", "finance-record-a1" to "a1")) {
            rule.onNodeWithTag(tag).performClick()
            assertEquals(want, action)
        }
        rule.onNodeWithTag("finance-history-list").performScrollToNode(hasTestTag("history-chip-asset"))
        rule.onNodeWithTag("history-chip-asset").performClick()
        assertEquals("assets", action)
    }

    @Test fun measurements() {
        screen("034", 852) { Shell(HistoryPage(HistoryKind.Measurement, listOf(
            "Jumat, 11 Des 2026" to listOf(line("m1", "EC 1,8 mS/cm", "Sebelum 1,5, sesudah inject 1,8 · PPM tidak diisi", "2026-12-11", "16:45", "Pengelola", "Terkirim", RowTone.Plain, RowMark.Measurement)),
            "Kamis, 10 Des 2026" to listOf(line("m2", "EC 1,6 mS/cm", "Sebelum 1,3, sesudah inject 1,6", "2026-12-10", "07:45", "Pekerja A", "Sesuai", RowTone.Good, RowMark.Measurement))),
            "Semua GH · Musim 4 · diperbarui 09.12", 0)) }
        rule.onNodeWithTag("measurement-trend-open").performClick()
        assertEquals("trend", action)
    }

    @Test fun sales() {
        screen("038", 852) { Shell(HistoryPage(HistoryKind.Sale, listOf(
            "Minggu, 13 Des 2026" to listOf(line("s1", "Kios Buah B", "DP Rp100.000 · QRIS · Sisa Rp200.000", "2026-12-13", "10:20", "Pengelola", "Belum lunas", RowTone.Warn, RowMark.Sale, "Rp300.000")),
            "Sabtu, 12 Des 2026" to listOf(line("s2", "Toko Buah A", "Lunas · Tunai · 10 kg", "2026-12-12", "09:15", "Pengelola", "Lunas", RowTone.Good, RowMark.Sale, "Rp250.000"))),
            "Semua GH · Musim 4 · diperbarui 09.12", 0, "2 penjualan · 1 belum lunas, sisa Rp200.000")) }
        rule.onNodeWithTag("finance-record-s1").performClick()
        assertEquals("s1", action)
    }

    @Test fun closedSeason() {
        screen("106", 852) { Shell(HistoryPage(HistoryKind.Activity, listOf(
            "Sabtu, 5 Des 2026" to listOf(line("o1", "Nutrisi", "AB Mix 2 L", "2026-12-05", "07:20", "Pekerja A", "Sesuai", RowTone.Good, RowMark.Activity)),
            "Jumat, 4 Des 2026" to listOf(line("o2", "Penyemprotan", "Abamektin 1 mL/L", "2026-12-04", "08:00", "Pekerja A", "Perlu diperbaiki", RowTone.Bad, RowMark.Activity, house = "GH3"))),
            "Semua GH · Musim 2 · diperbarui 09.12", 1)) }
        rule.onNodeWithText("Filter · 1").assertExists()
    }

    private var applied by mutableStateOf<HistoryPick?>(null)
    private fun filter(id: String) = screen(id, 852) {
        Box { Shell(HistoryPage(HistoryKind.Activity, work, "Semua GH · Musim 4 · diperbarui 09.12", 0)); Box(Modifier.matchParentSize().background(botanical.scrim))
            Box(Modifier.align(Alignment.BottomCenter)) { HistoryFilterBody(HistoryPick(), options, { action = "close" }) { applied = it } } }
    }

    @Test fun filterSheet() {
        filter("035")
        rule.onNodeWithTag("history-gh-option-gh1").performClick()
        rule.onNodeWithTag("history-season-option-m2").performClick()
        rule.onNodeWithTag("history-state-option-Sesuai").performScrollTo().performClick()
        rule.onNodeWithTag("history-apply").performClick()
        assertEquals(HistoryPick(house = "gh1", season = "m2", status = "Sesuai"), applied)
    }

    @Test fun filterDates() {
        filter("105")
        rule.onNodeWithTag("history-range-option-custom").performScrollTo().performClick()
        rule.onNodeWithTag("history-apply").performClick()
        assertEquals("tanpa tanggal tidak diterapkan", null, applied)
        rule.onNodeWithText("Pilih tanggal awal atau tanggal akhir.").assertExists()
        rule.onNodeWithTag("history-filter-clear").performClick()
        assertEquals(HistoryPick(), applied)
    }
}
