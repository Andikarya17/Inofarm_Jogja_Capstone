package com.inofarm.jogja

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.attachments.*
import com.inofarm.jogja.feature.history.*
import org.junit.Assert.assertEquals
import org.junit.Test

/** Screens 039 to 043, 073, 116 to 119: one record as a page. */
class BotanicalRecordTest : BotanicalScreens() {
    private var action by mutableStateOf("")
    private val actions = RecordPageActions({ action = "edit" }, { action = "house" }, { action = "review" }, { action = "settle" }, { action = "cancel" }, { action = "all" }, { action = "compare" }, { action = "discard" }, { action = "resend" })
    private val limits = "JPG, PNG atau PDF, paling besar 5 MB. Hanya bisa dilihat pengelola dan pencatat."
    private val fileActions = FilesActions({ action = "add" }, { action = "open ${it.id}" }, { action = "ask $it" }, { action = "reason $it" }, { action = "keep" }, { action = "cancel file" }, {})
    private val sent = Triple(BannerTone.Ok, BotanicalIcon.Check, "Terkirim ke server dan masuk Musim 4.")

    private fun page(heading: String, icon: BotanicalIcon, name: String, facts: List<Pair<String, String>>, at: String, short: String, banner: Triple<BannerTone, BotanicalIcon, String> = sent, who: String = "Pengelola",
        status: String = "Terkirim", tone: RowTone = RowTone.Plain, edit: String = "Koreksi catatan", due: String? = null, review: Boolean = false, batch: String? = null, cancel: String = "Batalkan catatan", all: String = "Batalkan seluruh isian") =
        RecordPage(heading, icon, name, "GH1 · Sweet Hami · Musim 4", banner, facts.map { KvRow(it.first, it.second) }, who, at, status, tone, "GH1", true, edit, due, review, batch, cancel, all,
            trail = listOf("Dicatat oleh $who" to at, "Diterima server" to short))

    @Composable private fun Screen(page: RecordPage, files: FilesView? = FilesView(emptyList(), true, limits)) = Column(Modifier.fillMaxSize().background(botanical.background)) {
        BotanicalTop(page.heading, {})
        RecordPageView(page, actions, files = files?.let { { FilesCard(it, fileActions) } })
    }

    private val spray = page("Detail kegiatan", BotanicalIcon.Activity, "Penyemprotan", listOf("Umur tanaman" to "HSS 8", "Penyemprotan" to "Abamektin 1 mL/L", "Varietas" to "Sweet Hami", "Catatan" to "Bercak kuning di daun bawah"),
        "Sabtu, 12 Des 2026, 08.10 WIB", "12 Des 08.10", Triple(BannerTone.Info, BotanicalIcon.Cek, "Catatan dari Pekerja A. Belum dicek pengelola."), "Pekerja A", "Belum dicek", RowTone.Info, review = true)
    private val harvest = page("Detail panen", BotanicalIcon.Harvest, "Panen Sweet Hami 14,5 kg", listOf("Tanggal" to "Minggu, 13 Des 2026, 12.00 WIB", "Layak" to "12,5 kg", "Cacat" to "2 kg", "Total" to "14,5 kg", "Jumlah buah" to "10 buah"),
        "Minggu, 13 Des 2026, 12.00 WIB", "13 Des 12.00")
    private val entry = page("Detail kegiatan", BotanicalIcon.Activity, "Kegiatan GH1", listOf("Umur tanaman" to "HSS 7", "EC sebelum inject" to "1,5 mS/cm", "EC sesudah inject" to "1,8 mS/cm", "Nutrisi" to "AB Mix 2 L", "Penyemprotan" to "Abamektin 1 mL/L", "Stadia" to "Vegetatif"),
        "Jumat, 11 Des 2026, 16.45 WIB", "11 Des 16.45", batch = "Disimpan bersama 1 catatan lain dalam satu isian: EC 1,8 mS/cm.", cancel = "Batalkan catatan ini saja")

    private fun tap(tag: String, want: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); assertEquals(want, action) }

    @Test fun workerActivity() {
        screen("040", 1401) { Screen(spray) }
        tap("history-review", "review"); tap("finance-edit", "edit"); tap("record-open-house", "house"); tap("history-cancel", "cancel"); tap("attachment-choose", "add")
    }

    @Test fun reading() {
        screen("041", 1469) { Screen(page("Detail pengukuran", BotanicalIcon.Drop, "EC 1,8 mS/cm", listOf("EC sebelum inject" to "1,5 mS/cm", "EC sesudah inject" to "1,8 mS/cm", "PPM" to "Tidak diisi", "Umur tanaman" to "HSS 7"),
            "Jumat, 11 Des 2026, 16.45 WIB", "11 Des 16.45", batch = "Disimpan bersama 1 catatan lain dalam satu isian: Kegiatan GH1.", cancel = "Batalkan catatan ini saja")) }
        tap("history-cancel-all", "all")
    }

    @Test fun harvestRecord() { screen("042", 1363) { Screen(harvest) }; rule.onNodeWithText("14,5 kg").assertExists() }

    @Test fun cancelRecord() {
        screen("043", 852) { Box { Screen(harvest); BotanicalDialogOverlay("Batalkan catatan ini?", "Catatan tidak dihapus. Statusnya menjadi Dibatalkan dan tidak dihitung lagi di stok, biaya atau rekap.", "Batalkan", "Kembali",
            { action = "yes" }, { action = "no" }, bg = botanical.terra, ink = botanical.onTerra) } }
        rule.onNodeWithTag("dialog-confirm").performClick(); assertEquals("yes", action)
    }

    @Test fun unpaidSale() {
        screen("039", 1594) { Screen(page("Detail penjualan", BotanicalIcon.Receipt, "Kios Buah B", listOf("Pembeli" to "Retail · Kios Buah B", "Baris 1" to "Sweet Hami Layak, 12 kg × Rp25.000", "Total" to "Rp300.000", "DP" to "Rp100.000 · QRIS",
            "Sisa pembayaran" to "Rp200.000", "Tanggal jual" to "Minggu, 13 Des 2026", "Status" to "Belum lunas"), "Minggu, 13 Des 2026, 10.20 WIB", "13 Des 10.20", edit = "Ubah penjualan dan pembayaran",
            due = "Belum lunas. Sisa Rp200.000 dari total Rp300.000."), null) }
        tap("sale-settle", "settle")
    }

    @Test fun wholeEntry() { screen("117", 1548) { Screen(entry) }; rule.onNodeWithText("Abamektin 1 mL/L").assertExists() }

    @Test fun cancelEntry() {
        screen("118", 852) { Box { Screen(entry); BotanicalDialogOverlay("Batalkan seluruh isian?", "2 catatan dibatalkan bersama: Kegiatan GH1, EC 1,8 mS/cm. Semuanya tetap tersimpan sebagai jejak.", "Batalkan semua", "Kembali",
            { action = "yes" }, { action = "no" }, bg = botanical.terra, ink = botanical.onTerra) } }
        rule.onNodeWithTag("dialog-dismiss").performClick(); assertEquals("no", action)
    }

    @Test fun sharedCost() {
        screen("119", 1430) { Screen(page("Detail biaya GH", BotanicalIcon.Expense, "Cocopeat atau rockwool", listOf("Untuk" to "Cocopeat atau rockwool", "Nominal" to "Rp200.000", "Greenhouse" to "GH1 (dibagi rata)"),
            "Minggu, 13 Des 2026, 08.00 WIB", "13 Des 08.00", batch = "Belanja ini dibagi ke beberapa GH. Batalkan untuk GH1 saja, atau untuk semua GH.", cancel = "Batalkan GH1 saja", all = "Batalkan semua GH")) }
        rule.onNodeWithText("Batalkan semua GH").assertExists()
    }

    @Test fun files() {
        var view by mutableStateOf(FilesView(listOf(FileRow("f1", "Foto-GH1-11Des-1640.jpg", "1,4 MB · aktif", true, true), FileRow("f2", "Nota-AB-Mix.pdf", "220 KB · dibatalkan: nota salah toko", false, false)), true, limits))
        screen("073", 1644) { Screen(entry, view) }
        tap("attachment-f1", "open f1"); tap("attachment-cancel-f1", "ask f1")
        rule.runOnIdle { view = FilesView(view.rows, true, limits, asking = "f1", reasonError = "Isi alasan pembatalan.") }
        rule.onNodeWithText("Isi alasan pembatalan.").assertExists()
        tap("attachment-confirm-cancel", "cancel file")
    }

    @Test fun conflict() {
        val mine = listOf(KvRow("Umur tanaman", "HSS 8"), KvRow("AB Mix", "3 L"), KvRow("Nutrisi tambahan", "Kalsium 200 gram"))
        val server = listOf(KvRow("Umur tanaman", "HSS 8"), KvRow("AB Mix", "2,5 L"), KvRow("Nutrisi tambahan", "Kalsium 200 gram"))
        screen("116", 852) { Column(Modifier.fillMaxSize().background(botanical.background)) { BotanicalTop("Bandingkan isian", {})
            ConflictPageView(ConflictPage("Nutrisi · GH1 · 12 Des", "Tersimpan di perangkat ini, 15.30 WIB", mine, "Diubah Pekerja B, 12 Des 16.05 WIB", server), "", false, null, { action = it }, { action = "server" }, { action = "mine" }) } }
        rule.onAllNodesWithText("Berbeda", useUnmergedTree = true).assertCountEquals(2)
        rule.onNodeWithTag("conflict-use-server").performClick(); assertEquals("server", action)
    }
}
