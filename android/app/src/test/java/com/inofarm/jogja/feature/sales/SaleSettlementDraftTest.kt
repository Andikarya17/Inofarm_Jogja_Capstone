package com.inofarm.jogja.feature.sales

import com.inofarm.jogja.core.cultivation.ManualTime
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class SaleSettlementDraftTest {
    private val gh = "10000000-0000-4000-8000-000000000001"
    private val original = SaleDraft(greenhouseId = gh, seasonId = "20000000-0000-4000-8000-000000000001",
        date = "2026-10-30", time = "09:00", downPayment = "12000", paymentMethod = "qris", baseVersion = 1,
        items = listOf(SaleLine("30000000-0000-4000-8000-000000000001", "40000000-0000-4000-8000-000000000001",
            "70000000-0000-4000-8000-000000000001", quantity = "3", price = "10000")))

    @Test fun settleKeepsDepositAndTransactionDate() {
        val settled = original.beginSettlement()
        assertTrue(settled.paid)
        assertTrue(settled.settling)
        assertEquals(original.downPayment, settled.downPayment)
        assertEquals(original.date, settled.date)
        assertEquals(original.time, settled.time)
        assertEquals(LocalDate.now(ManualTime.WIB).toString(), settled.settledDate)
        assertEquals("", settled.paymentMethod)
    }

    @Test fun payloadSendsSettledAtOnlyWhenSettling() {
        val settled = original.beginSettlement().copy(settledDate = "2026-11-05", settledTime = "10:00", paymentMethod = "transfer")
        val payload = settled.payload()
        assertEquals("2026-10-30T09:00:00+07:00", payload.getString("paid_at"))
        assertEquals("2026-11-05T10:00:00+07:00", payload.getString("settled_at"))
        assertEquals("12000.00", payload.getString("down_payment"))
        assertFalse(original.copy(paid = true, downPayment = "").payload().has("settled_at"))
        assertEquals(settled, SaleDraft.from(settled.id, gh, settled.localJson(), 1))
    }

    @Test fun settledBeforeTransactionOrAfterTodayIsInvalid() {
        val settled = original.beginSettlement().copy(paymentMethod = "transfer")
        assertEquals("Tanggal pelunasan tidak boleh sebelum tanggal penjualan.",
            settled.copy(settledDate = "2026-10-29").validation(false)["settled_at"])
        assertEquals("Tanggal pelunasan tidak boleh sesudah hari ini.",
            settled.copy(settledDate = LocalDate.now(ManualTime.WIB).plusDays(1).toString()).validation(false)["settled_at"])
    }

    @Test fun parsesSettledAtFromServer() {
        val body = original.payload().put("payment_status", "paid").put("settled_at", "2026-11-05T03:00:00.000000Z")
        val settled = SaleDraft.from(original.id, gh, body, 2)
        assertEquals("2026-11-05", settled.settledDate)
        assertEquals("10:00", settled.settledTime)
        assertEquals("12000", settled.downPayment)
        assertFalse(settled.settling)
        body.remove("settled_at")
        assertEquals("", SaleDraft.from(original.id, gh, body, 2).settledDate)
    }
}
