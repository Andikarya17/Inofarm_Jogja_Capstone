package com.inofarm.jogja

import com.inofarm.jogja.feature.assets.AssetBuyDraft
import com.inofarm.jogja.feature.assets.AssetBuyOptions
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import java.util.UUID

class AssetBuyDraftTest {
    @Test fun seasonIsKeptAcrossDraftRestoreAndSentWithPurchase() {
        val id = "10000000-0000-4000-8000-000000000001"
        val source = draft().copy(farmSeasonId = id, date = "2035-12-17")
        val restored = AssetBuyDraft.from(source.id, source.greenhouseId, source.localJson(), null)
        assertEquals(id, restored.payload().getString("farm_season_id"))
        assertTrue(restored.payload().getString("paid_at").startsWith("2035-12-17"))
    }

    private val gh = UUID.randomUUID().toString()
    private val gh2 = UUID.randomUUID().toString()
    private fun draft() = AssetBuyDraft(greenhouseId = gh, name = "Mesin diesel", cost = "1000000", residual = "200000", lifeYears = "2",
        date = "2026-12-01", time = "09:30", notes = "Nota")

    @Test fun each_field_has_its_message() {
        assertTrue(draft().validation().isEmpty())
        assertEquals("Isi nama aset, maksimal 150 karakter.", draft().copy(name = "  ").validation()["name"])
        assertTrue(draft().copy(name = "x".repeat(151)).validation().containsKey("name"))
        for (bad in listOf("", "0", "-5", "1,001")) assertEquals(bad, "Isi harga lebih dari nol.", draft().copy(cost = bad).validation()["cost"])
        for (bad in listOf("", "-1", "1000001")) assertEquals(bad, "Isi nilai sisa, boleh 0, tidak lebih dari harga.", draft().copy(residual = bad).validation()["residual"])
        assertTrue(draft().copy(residual = "0").validation().isEmpty())
        for (bad in listOf("", "0", "101", "2,5")) assertEquals(bad, "Isi usia pakai 1–100 tahun.", draft().copy(lifeYears = bad).validation()["life"])
        assertFalse(draft().copy(date = "2999-01-01").validation().containsKey("paid_at"))
        assertEquals("Pilih greenhouse.", draft().copy(greenhouseId = "").validation()["greenhouse"])
    }

    @Test fun payload_for_one_greenhouse_has_no_split() {
        val p = draft().payload()
        assertEquals(gh, p.getString("greenhouse_id")); assertEquals("Mesin diesel", p.getString("name"))
        assertEquals("1000000.00", p.getString("cost")); assertEquals("200000.00", p.getString("residual")); assertEquals(2, p.getInt("life_years"))
        assertEquals("2026-12-01T09:30:00+07:00", p.getString("paid_at")); assertEquals("Nota", p.getString("notes"))
        for (key in listOf("split", "entry_batch_id", "expense_id", "reason", "in_service_date")) assertFalse(key, p.has(key))
    }

    @Test fun batch_payload_names_every_greenhouse_with_the_draft_id() {
        val batch = UUID.randomUUID().toString(); val other = UUID.randomUUID().toString()
        val d = draft().copy(id = "main-id", allGreenhouses = true, entryBatchId = batch, splitIds = mapOf(gh to "main-id", gh2 to other))
        val p = d.payload()
        assertEquals(batch, p.getString("entry_batch_id"))
        val split = p.getJSONArray("split")
        val pairs = (0 until split.length()).associate { split.getJSONObject(it).getString("greenhouse_id") to split.getJSONObject(it).getString("asset_id") }
        assertEquals(mapOf(gh to "main-id", gh2 to other), pairs)
        // Three cents over three greenhouses: one cent each, while two cents of residual all land on the last one.
        val three = d.copy(splitIds = mapOf(gh to "main-id", gh2 to other, "g3" to "x"))
        assertEquals("Isi nilai sisa, boleh 0, tidak lebih dari harga.", three.copy(cost = "0,03", residual = "0,02").validation()["residual"])
        assertTrue(three.copy(cost = "0,02", residual = "0").validation().containsKey("cost"))
    }

    @Test fun correction_sends_reason_without_split() {
        val d = draft().copy(allGreenhouses = true, entryBatchId = UUID.randomUUID().toString(), splitIds = mapOf(gh2 to "x"), baseVersion = 2, reason = "Salah harga")
        val p = d.payload()
        assertFalse(p.has("split")); assertFalse(p.has("entry_batch_id")); assertEquals("Salah harga", p.getString("reason"))
    }

    @Test fun per_season_estimate() {
        assertEquals(BigDecimal("100000.00"), AssetBuyOptions.perSeason("1000000", "200000", "2", 1))
        assertEquals(BigDecimal("33333.33"), AssetBuyOptions.perSeason("1000000", "200000", "2", 3))
        assertNull(AssetBuyOptions.perSeason("", "0", "2", 1))
        assertNull(AssetBuyOptions.perSeason("100", "200", "2", 1))
        assertNull(AssetBuyOptions.perSeason("100", "0", "0", 1))
    }

    @Test fun eligible_are_active_greenhouses_by_name_then_id() {
        val rows = listOf(JSONObject().put("id", "b").put("name", "B").put("active", true), JSONObject().put("id", "z").put("name", "A").put("active", false),
            JSONObject().put("id", "a2").put("name", "A").put("active", true), JSONObject().put("id", "a1").put("name", "A").put("active", true))
        val eligible = AssetBuyOptions.eligible(rows)
        assertEquals(listOf("a1", "a2", "b"), eligible.map { it.first })
        assertTrue(AssetBuyOptions.canPickAll(eligible)); assertFalse(AssetBuyOptions.canPickAll(eligible.take(1)))
        val all = AssetBuyOptions.pickAll(draft().copy(greenhouseId = "b"), eligible)
        assertEquals(setOf("a1", "a2", "b"), all.splitIds.keys); assertEquals(all.id, all.splitIds["b"]); assertTrue(all.allGreenhouses)
        assertSame(all.splitIds, AssetBuyOptions.pickAll(all, eligible).splitIds)
        val shares = AssetBuyOptions.splitShares(all.copy(cost = "1000000", residual = "100000"), eligible)
        assertEquals(listOf("A", "A", "B"), shares.map { it.name })
        assertEquals(listOf("333333.33", "333333.33", "333333.34"), shares.map { it.cost.toPlainString() })
        assertEquals(listOf("33333.33", "33333.33", "33333.34"), shares.map { it.residual.toPlainString() })
    }

    @Test fun semua_gh_note_names_every_greenhouse_by_name() {
        // QA 10 Dec 2026: Semua GH is every active greenhouse of the farm, so the form names them before Ringkasan.
        val rows = listOf(JSONObject().put("id", "u").put("name", "UJI ALUR A").put("active", true), JSONObject().put("id", "g2").put("name", "GH2").put("active", true),
            JSONObject().put("id", "g1").put("name", "GH1").put("active", true), JSONObject().put("id", "x").put("name", "GH9").put("active", false))
        val eligible = AssetBuyOptions.eligible(rows)
        val all = AssetBuyOptions.pickAll(draft(), eligible)
        assertEquals("Dibagi rata ke 3 GH aktif di musim ini: GH1, GH2, UJI ALUR A. Harga dan nilai sisa ikut dibagi.", AssetBuyOptions.splitNote(all, eligible))
    }

    @Test fun from_reads_local_form_and_server_rows() {
        val local = draft().copy(allGreenhouses = true, entryBatchId = "b", splitIds = mapOf(gh2 to "e9"), reason = "r")
        val json = local.localJson()
        assertEquals("asset_buy", json.getJSONObject("_local_form").getString("form"))
        assertEquals(local, AssetBuyDraft.from(local.id, gh, json, null))

        val asset = JSONObject().put("name", "Mesin diesel").put("cost", "1000000.00").put("residual", "200000.00").put("life_years", 2)
            .put("in_service_date", "2026-12-01").put("entry_batch_id", JSONObject.NULL)
        val payment = JSONObject().put("paid_at", "2026-12-01T02:30:00Z").put("notes", JSONObject.NULL)
        val d = AssetBuyDraft.from("a1", gh, asset, 3, payment)
        assertEquals(draft().copy(id = "a1", baseVersion = 3, cost = "1000000", residual = "200000", notes = ""), d)
        val noPayment = AssetBuyDraft.from("a1", gh, asset, 3)
        assertEquals("2026-12-01", noPayment.date); assertEquals("", noPayment.notes)
    }
}
