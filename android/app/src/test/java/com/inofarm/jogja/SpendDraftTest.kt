package com.inofarm.jogja

import com.inofarm.jogja.feature.expenses.SpendDraft
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class SpendDraftTest {
    private val gh = UUID.randomUUID().toString()
    private val gh2 = UUID.randomUUID().toString()
    private val line = UUID.randomUUID().toString()
    private fun draft() = SpendDraft(greenhouseId = gh, costLineId = line, amount = "100,01", date = "2026-12-01", time = "09:30", notes = "x")

    @Test fun other_defaults_to_variable_and_requires_name() {
        val d = draft().copy(other = true, costLineId = "")
        assertEquals("VC", d.otherClass)
        assertEquals("Isi nama belanja, maksimal 150 karakter.", d.validation()["other_name"])
        assertTrue(d.copy(otherName = "  ").validation().containsKey("other_name"))
        assertTrue(d.copy(otherName = "x".repeat(151)).validation().containsKey("other_name"))
        assertTrue(d.copy(otherName = "biaya PENYUSUTAN").validation().containsKey("other_name"))
        val p = d.copy(otherName = " Ongkos kirim ").payload()
        assertEquals("Ongkos kirim", p.getString("cost_line_name")); assertEquals("VC", p.getString("cost_class")); assertFalse(p.has("cost_line_id"))
    }

    @Test fun payload_for_line_has_no_category() {
        val p = draft().payload()
        assertEquals(line, p.getString("cost_line_id")); assertEquals("100.01", p.getString("amount")); assertEquals("2026-12-01T09:30:00+07:00", p.getString("paid_at"))
        for (key in listOf("category_id", "payment_kind", "split", "entry_batch_id", "cost_line_name", "cost_class")) assertFalse(key, p.has(key))
        assertEquals("", draft().copy(notes = "").payload().getString("notes"))
        assertEquals("Pilih untuk apa belanja ini.", draft().copy(costLineId = "").validation()["line"])
        assertEquals("Pilih greenhouse.", draft().copy(greenhouseId = "").validation()["greenhouse"])
    }

    @Test fun batch_payload_contains_main_entity_in_split() {
        val batch = UUID.randomUUID().toString(); val other = UUID.randomUUID().toString()
        val d = draft().copy(allGreenhouses = true, entryBatchId = batch, splitIds = mapOf(gh to "main-id", gh2 to other), id = "main-id")
        val p = d.payload()
        assertEquals(batch, p.getString("entry_batch_id"))
        val split = p.getJSONArray("split")
        val pairs = (0 until split.length()).associate { split.getJSONObject(it).getString("greenhouse_id") to split.getJSONObject(it).getString("expense_id") }
        assertEquals(mapOf(gh to d.id, gh2 to other), pairs)
        assertEquals("Nominal terlalu kecil untuk dibagi ke semua greenhouse.", d.copy(amount = "0,01").validation()["amount"])
    }

    @Test fun correction_payload_has_no_split_or_batch() {
        val d = draft().copy(allGreenhouses = true, entryBatchId = UUID.randomUUID().toString(), splitIds = mapOf(gh2 to UUID.randomUUID().toString()), baseVersion = 2, reason = "salah ketik")
        val p = d.payload()
        assertFalse(p.has("split")); assertFalse(p.has("entry_batch_id")); assertEquals("salah ketik", p.getString("reason"))
        assertTrue(d.copy(reason = "").validation(reasonRequired = true).containsKey("reason"))
    }

    @Test fun zero_amount_is_rejected() {
        for (bad in listOf("0", "0,00", "", "-1", "1,001")) {
            assertEquals("Isi nominal rupiah lebih dari nol, maksimal 2 angka di belakang koma.", draft().copy(amount = bad).validation()["amount"])
            assertThrows(IllegalArgumentException::class.java) { draft().copy(amount = bad).payload() }
        }
        assertEquals("Tanggal belanja tidak boleh sesudah hari ini.", draft().copy(date = "2999-01-01").validation()["paid_at"])
    }

    @Test fun from_server_row_round_trips() {
        val row = JSONObject().put("cost_line_id", line).put("cost_line_name", "Sewa tanah").put("cost_class", "FC").put("entry_batch_id", JSONObject.NULL)
            .put("paid_at", "2026-12-01T02:30:00Z").put("amount", "100.01").put("notes", "x")
        val d = SpendDraft.from("e1", gh, row, 3)
        assertEquals(draft().copy(id = "e1", baseVersion = 3, otherClass = "FC"), d)
        val other = SpendDraft.from("e2", gh, JSONObject().put("cost_line_id", JSONObject.NULL).put("cost_line_name", "Ongkos").put("cost_class", "VC")
            .put("paid_at", "2026-12-01T02:30:00Z").put("amount", "5.00").put("notes", ""), 1)
        assertTrue(other.other); assertEquals("Ongkos", other.otherName)
        val local = draft().copy(allGreenhouses = true, entryBatchId = "b", splitIds = mapOf(gh2 to "e9"), other = true, otherName = "z", reason = "r")
        val json = local.localJson()
        assertEquals("spend", json.getJSONObject("_local_form").getString("form"))
        assertEquals(local, SpendDraft.from(local.id, gh, json, null))
    }
}
