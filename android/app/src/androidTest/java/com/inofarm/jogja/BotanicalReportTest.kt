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

/** Screens 046, 047 and 048: Laporan musim. */
class BotanicalReportTest : BotanicalScreens() {
    private var action by mutableStateOf("")
    private val view = ArchiveView("Musim 2", "m2", "11 Des 2026", emptyList(), ArchiveLine("", ""), emptyList(), ArchiveLine("", ""), emptyList(), ArchiveLine("", ""),
        listOf(ArchiveLine("Pengukuran EC/PPM", "24"), ArchiveLine("Nutrisi", "18"), ArchiveLine("Penyemprotan", "9"), ArchiveLine("Stadia atau fase", "6")), listOf("GH3, 44 kg (layak 35 kg, cacat 9 kg) belum terjual"), null, 1,
        ArchiveSpending(emptyList(), ArchiveLine("Total belanja", "Rp2.640.000"), listOf(ArchiveLine("Penyusutan", "Rp55.000"), ArchiveLine("Aset dibeli", "Rp0"))), listOf("GH1", "GH3"), BigDecimal(312), BigDecimal(49), BigDecimal.ZERO,
        listOf(ArchiveLine("Total penjualan lunas", "Rp22.885.000"), ArchiveLine("Buah terjual", "317 kg"), ArchiveLine("Transaksi", "9")), listOf(ArchiveLine("Biaya tetap", "Rp6.000.000"), ArchiveLine("Biaya variabel", "Rp3.000.000"), ArchiveLine("Total biaya musim", "Rp9.000.000")))

    @Test fun list() {
        screen("046", 852) { Column(Modifier.fillMaxSize().background(botanical.background)) { BotanicalTop("Laporan musim", {})
            ReportListPage(listOf(ReportListRow("m2", "Musim 2", "Ditutup 11 Des 2026 · 361 kg · Salinan ke-1"), ReportListRow("m1", "Musim 1", "Ditutup 30 Sep 2026 · 298 kg · Salinan ke-1")), false) { action = it } } }
        rule.onNodeWithTag("season-report-m1").performClick(); assertEquals("m1", action)
    }

    @Composable private fun Report() = Column(Modifier.fillMaxSize().background(botanical.background)) { BotanicalTop("Laporan Musim 2", {}); ReportPage(view, null, null, { action = it }, null) }

    @Test fun report() {
        screen("047", 1347) { Report() }
        rule.onNodeWithTag("farm-season-archive-download-pdf").performClick(); assertEquals("pdf", action)
        rule.onNodeWithTag("farm-season-archive-download-bottom").performScrollTo().performClick(); assertEquals("xlsx", action)
    }

    @Test fun downloaded() {
        screen("048", 852) { Box { Report(); Box(Modifier.matchParentSize().background(botanical.scrim)); Box(Modifier.align(Alignment.BottomCenter)) { DownloadBody("PDF", "Laporan-Musim-2.pdf", "Tersimpan di lokasi yang Anda pilih") { action = "done" } } } }
        rule.onNodeWithTag("farm-season-archive-done").performClick(); assertEquals("done", action)
    }
}
