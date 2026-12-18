package com.inofarm.jogja.feature.farmseason

import com.inofarm.jogja.core.network.FinanceApiFailure
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

class CloseCheckUnpaidTest {
    @Test fun parsesUnpaidSales() {
        val check = CloseCheck.from(JSONObject("""{"unfinished_greenhouses":[],"unsold":[],"running_periods":[],"unpaid_sales":[{"sale_id":"sale-1","customer_name":"Toko Sari","paid_at":"2026-10-30T02:00:00.000000Z","total_amount":"30000.00","down_payment":"12000.00"}]}"""))
        assertEquals(listOf(UnpaidSale("sale-1", "Toko Sari", "2026-10-30T02:00:00.000000Z", BigDecimal("30000.00"), BigDecimal("12000.00"))), check.unpaidSales)
        assertFalse(check.canClose)
    }

    @Test fun missingFieldMeansNone() {
        val check = CloseCheck.from(JSONObject("""{"unfinished_greenhouses":[],"unsold":[],"running_periods":[]}"""))
        assertTrue(check.unpaidSales.isEmpty())
        assertTrue(check.canClose)
    }

    @Test fun serverRejectionUsesUnpaidCount() {
        val error = FinanceApiFailure(422, JSONObject("""{"code":"unpaid_sales","reasons":[{"kind":"unpaid_sales","count":2}]}"""))
        assertEquals("Masih ada 2 penjualan belum lunas di musim ini. Catat pelunasan, koreksi, atau batalkan dulu.", FarmSeasonErrors.message(error))
    }
}
