package com.inofarm.jogja.feature

import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.design.FarmTone
import org.junit.Assert.assertEquals
import org.junit.Test

/** UI audit 28 Nov 2026 (U2): the "Belum bisa disimpan" bar names the topmost problem on screen, not the last checked. */
class FormProblemsOrderTest {
    @Test fun saleErrorsFollowTheFormNotTheValidationOrder() {
        // SaleDraft.validation puts "paid" before "items" and "buyer_type" last.
        val errors = linkedMapOf(
            "paid" to "Konfirmasikan pembayaran sudah lunas sebelum menyimpan.",
            "items" to "Pilih buah yang dijual.",
            "buyer_type" to "Pilih tipe pembeli.",
        )
        val order = listOf("reason", "season", "buyer_type", "customer", "buyer_whatsapp", "items", "total", "paid_at", "payment_method", "paid", "notes")
        assertEquals(listOf("Pilih tipe pembeli.", "Pilih buah yang dijual.", "Konfirmasikan pembayaran sudah lunas sebelum menyimpan."),
            orderedErrors(errors, order))
    }

    @Test fun lineKeysRankWithTheirPrefixAndUnknownKeysGoLast() {
        val errors = linkedMapOf("zzz" to "Lain.", "items.0.price" to "Isi harga.", "buyer_type" to "Pilih tipe pembeli.")
        assertEquals(listOf("Pilih tipe pembeli.", "Isi harga.", "Lain."), orderedErrors(errors, listOf("buyer_type", "items")))
    }

    @Test fun withoutAnOrderTheValidationOrderStaysAndRepeatsCollapse() {
        val errors = linkedMapOf("a" to "Sama.", "b" to "Sama.", "c" to " ")
        assertEquals(listOf("Sama."), orderedErrors(errors, emptyList()))
    }

    private fun record(state: SyncState, cancelled: Boolean = false) = com.inofarm.jogja.core.database.LocalRecord(
        "50000000-0000-4000-8000-000000000001", "expense", "10000000-0000-4000-8000-000000000001", 1, 1, 1,
        org.json.JSONObject().apply { if (cancelled) put("record_state", "cancelled") }, null, null, state, null)

    /** The detail header once said "Terkirim" above a red "Catatan telah dibatalkan." (UI audit 28 Nov 2026, P1-3). */
    @Test fun cancelledOutranksTheSyncStateInARecordHeader() {
        assertEquals("Dibatalkan" to FarmTone.Muted, recordStatus(record(SyncState.ACCEPTED, cancelled = true)))
        assertEquals("Terkirim" to FarmTone.Good, recordStatus(record(SyncState.ACCEPTED)))
        assertEquals(FarmTone.Error, recordStatus(record(SyncState.REJECTED)).second)
        assertEquals(FarmTone.Amber, recordStatus(record(SyncState.QUEUED)).second)
    }
}
