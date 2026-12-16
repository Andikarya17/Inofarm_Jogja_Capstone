package com.inofarm.jogja

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import com.inofarm.jogja.feature.customers.Customer
import com.inofarm.jogja.feature.sales.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/** Screens 025, 026, 027, 123, 124 and 125: Catat penjualan. */
class BotanicalSaleTest : BotanicalScreens() {
    private val gh = "11111111-1111-4111-8111-111111111111"
    private val season = "22222222-2222-4222-8222-222222222222"
    private val sweet = "33333333-3333-4333-8333-333333333333"
    private val golden = "44444444-4444-4444-8444-444444444444"
    private val good = "55555555-5555-4555-8555-555555555555"
    private val bad = "66666666-6666-4666-8666-666666666666"
    private val shop = "77777777-7777-4777-8777-777777777777"

    private fun stock(a: String, b: String, c: String, d: String) = listOf(
        StockOption(sweet, good, "Sweet Hami", "saleable", BigDecimal(a), "Layak", gh), StockOption(sweet, bad, "Sweet Hami", "defective", BigDecimal(b), "Cacat", gh),
        StockOption(golden, good, "Golden Aroma", "saleable", BigDecimal(c), "Layak", gh), StockOption(golden, bad, "Golden Aroma", "defective", BigDecimal(d), "Cacat", gh))
        .filter { it.availableKg.signum() > 0 }
    private fun past(customer: String, variety: String, price: String, kg: String, at: String) = JSONObject().put("id", "old").put("customer_id", customer).put("paid_at", at)
        .put("lines", JSONArray().put(JSONObject().put("variety_name", variety).put("price_per_kg", price).put("quantity_kg", kg)))
    private var source = SaleSource("Musim 4", stock("21", "3.5", "7", "1.5"), mapOf(gh to "GH1"))
    private var hits: List<Customer>? = listOf(Customer(shop, "retail", "Toko Buah A", "0812-0000-0101", 3, "0", "manual"), Customer("b", "retail", "Kios Buah B", null, 1, "0", "manual"),
        Customer("c", "retail", "Toko Segar D", null, 0, "0", "manual"))

    private fun line(group: String, grade: String, kg: String = "", price: String = "", mark: String = "", id: String = java.util.UUID.randomUUID().toString()) =
        SaleLine(id, group, grade, mark, kg, "", price, gh)
    private fun sale(type: String, vararg lines: SaleLine) = SaleDraft(greenhouseId = gh, farmSeasonId = season, date = "2026-12-13", time = "09:15", paid = true,
        buyerType = type, items = lines.toList())
    private fun SaleDraft.to(name: String, phone: String) = copy(buyerId = shop, buyerExisting = true, customer = name, buyerWhatsapp = phone)

    private var draft by mutableStateOf(sale("retail", line(sweet, good)))
    private var errors by mutableStateOf(emptyMap<String, String>())
    private var action = ""

    @Composable private fun Form() = BotanicalSaleContent(draft, errors, null, false, source, BuyerFinder("", hits, false) {},
        SaleActions({ action = "cancel" }, { errors = draft.validation(false) }, { action = "harvest" }) { type -> draft = draft.copy(buyerType = type) }) { change -> draft = change(draft) }

    @Test fun noStock() {
        source = SaleSource("Musim 4", emptyList(), mapOf(gh to "GH1"))
        screen("025", 852) { Form() }
        rule.onNodeWithTag("sale-empty-harvest").performClick()
        assertEquals("harvest", action)
    }

    @Test fun partner() {
        source = SaleSource("Musim 4", stock("20", "3", "6", "1"), mapOf(gh to "GH1"))
        draft = sale("partner", line(sweet, good, "10", "30000", "A"), line(golden, good, "4", "25000", "B"), line(sweet, bad, "2", "12000"))
            .to("Mitra Melon C", "0813-0000-0202").copy(paymentMethod = "qris", paymentReference = "261213094512")
        screen("026", 2537) { Form() }
        assertTrue(draft.validation(false).toString(), draft.validation(false).isEmpty())
        assertEquals("261213094512", draft.payload().getString("payment_reference"))
        rule.onNodeWithTag("sale-variety-2-$golden").performScrollTo().performClick()
        assertEquals(golden to bad, draft.items[2].let { it.groupId to it.gradeId })
        rule.onNodeWithTag("sale-add-line").performScrollTo().performClick()
        assertEquals(4, draft.items.size)
    }

    @Test fun deposit() {
        source = SaleSource("Musim 4", stock("20", "2", "0", "0") + StockOption(golden, good, "Golden Aroma", "saleable", BigDecimal.ZERO, "Layak", gh), mapOf(gh to "GH1"),
            sales = listOf(past(shop, "Sweet Hami", "23000", "15", "2026-12-05T02:00:00Z")))
        draft = sale("retail", line(sweet, good, "12", "25000")).to("Kios Buah B", "").copy(paid = false, downPayment = "100000", paymentMethod = "qris")
        screen("027", 1877) { Form() }
        rule.onNodeWithText("Rp200.000").assertExists()
        rule.onNodeWithTag("sale-down-payment").performScrollTo().performTextReplacement("300000")
        rule.onNodeWithTag("sale-review").performClick()
        rule.onNodeWithTag("form-problems").assertExists()
    }

    @Test fun findBuyer() {
        screen("123", 1880) { Form() }
        rule.onNodeWithTag("sale-buyer-hit-$shop").performScrollTo().performClick()
        assertEquals("Toko Buah A", draft.customer)
        rule.onNodeWithTag("sale-buyer-change").performScrollTo().performClick()
        rule.onNodeWithTag("sale-buyer-new").performScrollTo().performClick()
        assertTrue(draft.buyerId.isNotBlank() && !draft.buyerExisting)
    }

    @Test fun newBuyer() {
        draft = draft.copy(buyerId = shop, customer = "Toko Segar Sari", buyerWhatsapp = "0812-0000-0101")
        errors = mapOf("buyer_whatsapp" to "Nomor ini sudah dipakai Toko Buah A. Pilih dari daftar.")
        screen("124", 1894) { Form() }
    }

    @Test fun retail() {
        source = SaleSource("Musim 4", source.options, mapOf(gh to "GH1"), sales = listOf(past(shop, "Sweet Hami", "22000", "25", "2026-12-02T02:00:00Z")))
        draft = sale("retail", line(sweet, good, "10", "23000"), line(golden, good, "3")).to("Toko Buah A", "0812-0000-0101")
        screen("125", 1968) { Form() }
    }

    @Test fun review() {
        draft = sale("retail", line(sweet, good, "5", "24000")).to("Toko Buah A", "").copy(paymentMethod = "cash")
        screen("125r", 852) { BotanicalSaleReview(draft, source, false, {}, {}) }
        rule.onNodeWithText("Sweet Hami Layak, 5 kg × Rp24.000").assertExists()
        rule.onNodeWithText("Minggu, 13 Des 2026 · Tunai").assertExists()
    }
}
