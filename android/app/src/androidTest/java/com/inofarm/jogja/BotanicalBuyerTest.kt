package com.inofarm.jogja

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.customers.*
import com.inofarm.jogja.feature.financehome.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Screens 063 and 112 (Penjualan musim), 064 to 068 (Pembeli). */
class BotanicalBuyerTest : BotanicalScreens() {
    private var action by mutableStateOf("")
    private fun sale(id: String, buyer: String, type: String, at: String, kg: String, total: String, dp: String?, method: String) = JSONObject().put("id", id).put("version", 1).put("record_state", "active").put("farm_season_id", "m4")
        .put("customer_type", type).put("customer_name", buyer).put("paid_at", at).put("payment_status", if (dp == null) "paid" else "unpaid").put("down_payment", dp ?: JSONObject.NULL).put("payment_method", method).put("total_amount", total)
        .put("lines", JSONArray().put(JSONObject().put("id", "l$id").put("greenhouse_id", "gh1").put("greenhouse_name", "GH1").put("variety_id", "v1").put("quality", "saleable").put("quantity_kg", kg).put("price_per_kg", "25000.000000")))
    private val paid = sale("s1", "Toko Buah A", "retail", "2026-12-13T02:15:00Z", "10.000000", "250000.00", null, "cash")
    private val due = sale("s2", "Kios Buah B", "retail", "2026-12-13T03:20:00Z", "12.000000", "300000.00", "100000.00", "qris")

    @Composable private fun Sales(filter: SalesFilter, rows: List<JSONObject>, stock: String, change: (SalesFilter) -> Unit = {}) = Column(Modifier.fillMaxSize().background(botanical.background)) {
        BotanicalTop("Penjualan Musim 4", {})
        SalesPage(SalesPageView("Musim 4", true, SeasonSale.list(rows), listOf("gh1" to "GH1", "gh3" to "GH3"), filter, stock, buyers = 5), change, { action = it }, { action = "buyers" }, { action = "sell" }) {}
    }

    @Test fun sales() {
        screen("063", 852) { Sales(SalesFilter(), listOf(paid), "Sweet Hami 6,5 kg (layak 4,5 kg, cacat 2 kg)") }
        for ((tag, want) in listOf("season-sales-buyers" to "buyers", "season-sales-add" to "sell")) { rule.onNodeWithTag(tag).performClick(); assertEquals(want, action) }
        rule.onNodeWithText("Toko Buah A").performClick(); assertEquals("s1", action)
    }

    @Test fun salesSearch() {
        var filter by mutableStateOf(SalesFilter("kios"))
        screen("112", 852) { Sales(filter, listOf(paid, due), "Sweet Hami 10 kg (layak 8 kg, cacat 2 kg)") { filter = it } }
        rule.onNodeWithText("Toko Buah A").assertDoesNotExist()
        rule.onNodeWithTag("season-sales-search").performTextReplacement("tidak ada")
        rule.onNodeWithTag("season-sales-clear").performScrollTo().performClick()
        rule.onNodeWithText("Toko Buah A").assertExists()
        assertEquals(1, SeasonSale.total(SeasonSale.list(listOf(paid, due))).count)
        assertEquals(emptyList<SeasonSale>(), SeasonSale.filter(SeasonSale.list(listOf(paid, due)), SalesFilter(greenhouse = "gh3")))
    }

    private fun buyer(id: String, type: String, name: String, wa: String?, n: Int) = Customer(id, type, name, wa, n, "0", "sale")
    private val tokoA = buyer("a", "retail", "Toko Buah A", "0812-0000-0101", 3)
    private val buyers = listOf(buyer("u", "consumer", "Pembeli umum", null, 6), tokoA, buyer("b", "retail", "Kios Buah B", null, 1), buyer("d", "retail", "Toko Segar D", null, 0), buyer("c", "partner", "Mitra Melon C", "0813-0000-0202", 5))
    @Composable private fun Buyers() = Column(Modifier.fillMaxSize().background(botanical.background)) {
        BotanicalTop("Pembeli", {})
        BuyerPage(buyers, "", null, {}, { action = "add" }, { action = "import" }, { action = it.id }) {}
    }
    private fun sheet(id: String, body: @Composable () -> Unit) = screen(id, 852) {
        Box { Buyers(); Box(Modifier.matchParentSize().background(botanical.scrim)); Box(Modifier.align(Alignment.BottomCenter)) { body() } }
    }

    @Test fun list() {
        screen("064", 852) { Buyers() }
        for ((tag, want) in listOf("customers-add" to "add", "customers-import" to "import", "customer-row-c" to "c")) { rule.onNodeWithTag(tag).performScrollTo().performClick(); assertEquals(want, action) }
    }

    @Test fun add() {
        var draft by mutableStateOf(BuyerDraft(null, "", "", "retail"))
        var checked by mutableStateOf(false)
        sheet("065") { BuyerSheetBody(draft, null, false, checked, false, null, {}, { draft = it }, { checked = true }, {}, {}) }
        rule.onNodeWithTag("customer-save").performClick()
        rule.onNodeWithText("Isi nama pembeli.").assertExists()
        rule.onNodeWithTag("customer-name").performTextInput("Toko 8")
        rule.onNodeWithText("Nama tidak boleh memakai angka.").assertExists()
        assertNull(BuyerRules.phoneError("0812-3456-7890")); assertNull(BuyerRules.phoneError(""))
        assertEquals("Nomor WhatsApp 10 sampai 14 angka.", BuyerRules.phoneError("0812"))
    }

    @Test fun edit() {
        var reviewing by mutableStateOf(false)
        sheet("066") { BuyerSheetBody(BuyerDraft("a", tokoA.name, "0812-0000-0101", "retail"), tokoA, reviewing, false, false, null, {}, {}, { reviewing = true }, { reviewing = false }, { action = "save" }, { action = "toggle" }) { action = "delete" } }
        for ((tag, want) in listOf("customer-toggle" to "toggle", "customer-delete" to "delete")) { rule.onNodeWithTag(tag).performClick(); assertEquals(want, action) }
        rule.onNodeWithTag("customer-save").performClick()
        rule.onNodeWithText("Ringkasan pembeli").assertExists()
        rule.onNodeWithTag("customer-confirm").performClick(); assertEquals("save", action)
    }

    @Test fun inUse() {
        screen("067", 852) { Box { Buyers(); BotanicalDialogOverlay("Masih dipakai", usedText(tokoA, 3), "Nonaktifkan", "Kembali", { action = "off" }, {}, bg = botanical.terra, ink = botanical.onTerra, danger = false) } }
        rule.onNodeWithTag("dialog-confirm").performClick(); assertEquals("off", action)
    }

    @Test fun import() {
        val lines = listOf(ImportLine("Toko Buah D", "0812-0000-0303", "retail", "baru"), ImportLine("Mitra Melon E", null, "partner", "baru"), ImportLine("Toko Buah A", "0812-0000-0101", "retail", "sudah ada"))
        sheet("068") { ImportSheetBody("pembeli-desember.xlsx", lines, false, "retail", false, null, {}, {}, {}) { action = "run" } }
        rule.onNodeWithTag("import-run").performClick(); assertEquals("run", action)
    }
}
