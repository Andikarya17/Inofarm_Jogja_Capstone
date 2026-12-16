package com.inofarm.jogja.feature.assets

import com.inofarm.jogja.core.contracts.WireContract
import com.inofarm.jogja.core.cultivation.ManualTime
import com.inofarm.jogja.core.design.FarmFormat
import com.inofarm.jogja.feature.expenses.FinancialDraft
import com.inofarm.jogja.feature.expenses.SpendOptions
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Catat aset (Fase 2). Raw text stays local; only [payload] yields a wire operation. [splitIds] maps greenhouse id to its
 * asset id for Semua GH and includes the main one ([greenhouseId] to [id]). [lockedValues] marks a correction whose
 * asset already has depreciation: only name, note and reason may change then.
 */
data class AssetBuyDraft(
    val id: String = UUID.randomUUID().toString(),
    val greenhouseId: String,
    val allGreenhouses: Boolean = false,
    val splitIds: Map<String, String> = emptyMap(),
    val entryBatchId: String = "",
    val name: String = "",
    val cost: String = "",
    val residual: String = "",
    val lifeYears: String = "",
    val notes: String = "",
    val date: String = LocalDate.now(ManualTime.WIB).toString(),
    val time: String = LocalTime.now(ManualTime.WIB).format(DateTimeFormatter.ofPattern("HH:mm")),
    val reason: String = "",
    val baseVersion: Long? = null,
    val lockedValues: Boolean = false,
    val farmSeasonId: String = "",
) {
    private val batch get() = allGreenhouses && baseVersion == null

    fun paidAt() = ManualTime.encode(date, time)

    fun life(): Int? = lifeYears.trim().toIntOrNull()?.takeIf { it in 1..100 }

    fun validation(): Map<String, String> = buildMap {
        if (runCatching { WireContract.uuid(greenhouseId) }.isFailure) put("greenhouse", "Pilih greenhouse.")
        else if (batch && (splitIds.size < 2 || splitIds[greenhouseId] != id || runCatching { WireContract.uuid(entryBatchId) }.isFailure))
            put("greenhouse", "Pilih greenhouse.")
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > 150) put("name", "Isi nama aset, maksimal 150 karakter.")
        val price = runCatching { money(cost) }.getOrNull()?.takeIf { it.signum() > 0 }
        if (price == null) put("cost", "Isi harga lebih dari nol.")
        val rest = runCatching { money(residual) }.getOrNull()
        if (rest == null || (price != null && rest > price)) put("residual", "Isi nilai sisa, boleh 0, tidak lebih dari harga.")
        else if (price != null && batch && splitIds.size >= 2) {
            val ids = splitIds.keys.toList()
            val costs = SpendOptions.shares(price, ids)
            val rests = SpendOptions.shares(rest, ids)
            if (costs.values.any { it.signum() == 0 }) put("cost", "Harga terlalu kecil untuk dibagi ke semua greenhouse.")
            else if (ids.any { rests.getValue(it) > costs.getValue(it) }) put("residual", "Isi nilai sisa, boleh 0, tidak lebih dari harga.")
        }
        if (life() == null) put("life", "Isi usia pakai 1–100 tahun.")
        if (runCatching { paidAt() }.isFailure) put("paid_at", "Pilih tanggal dan jam beli dari kalender dan jam.")
        if (notes.length > 2000) put("notes", "Catatan maksimal 2.000 karakter.")
        if (reason.length > 2000) put("reason", "Alasan maksimal 2.000 karakter.")
    }

    fun payload(): JSONObject {
        require(validation().isEmpty()) { validation().values.joinToString("\n") }
        val result = JSONObject().put("greenhouse_id", greenhouseId).put("name", name.trim()).put("cost", money(cost).toPlainString())
            .put("residual", money(residual).toPlainString()).put("life_years", life()).put("paid_at", paidAt()).put("notes", notes)
        if (baseVersion == null && farmSeasonId.isNotBlank()) result.put("farm_season_id", farmSeasonId)
        if (batch) {
            result.put("entry_batch_id", entryBatchId)
            val split = JSONArray()
            splitIds.forEach { (gh, asset) -> split.put(JSONObject().put("greenhouse_id", gh).put("asset_id", asset)) }
            result.put("split", split)
        }
        if (baseVersion != null && reason.isNotBlank()) result.put("reason", reason)
        return result
    }

    fun localJson(): JSONObject {
        val form = JSONObject().put("form", "asset_buy").put("name", name).put("cost", cost).put("residual", residual).put("life_years", lifeYears)
            .put("notes", notes).put("date", date).put("time", time).put("all_greenhouses", allGreenhouses).put("entry_batch_id", entryBatchId)
            .put("reason", reason).put("locked_values", lockedValues).put("farm_season_id", farmSeasonId)
            .put("split_ids", JSONObject().also { map -> splitIds.forEach { (gh, asset) -> map.put(gh, asset) } })
        return JSONObject().put("greenhouse_id", greenhouseId).put("name", name).put("cost", cost).put("completeness", "draft")
            .put("paid_at", runCatching { paidAt() }.getOrNull() ?: JSONObject.NULL).put("_local_form", form)
    }

    companion object {
        fun money(text: String): BigDecimal = FinancialDraft.money(text)

        /**
         * Reads a local form, or a server asset row with its payment ([payment]: `paid_at`, `notes`). Without the payment
         * the purchase date is the asset's in-service date at 00:00 and the note is empty.
         */
        fun from(id: String, gh: String, body: JSONObject, base: Long?, payment: JSONObject? = null): AssetBuyDraft {
            val local = body.optJSONObject("_local_form")
            if (local != null) {
                val ids = local.optJSONObject("split_ids")
                return AssetBuyDraft(id, gh, local.optBoolean("all_greenhouses"),
                    ids?.keys()?.asSequence()?.associateWith { ids.getString(it) } ?: emptyMap(), local.optString("entry_batch_id"),
                    local.optString("name"), local.optString("cost"), local.optString("residual"), local.optString("life_years"),
                    local.optString("notes"), local.getString("date"), local.getString("time"), local.optString("reason"), base,
                    local.optBoolean("locked_values"), local.optString("farm_season_id"))
            }
            fun text(row: JSONObject?, key: String) = if (row == null || row.isNull(key)) "" else row.optString(key)
            val paidAt = text(payment, "paid_at")
            val (date, time) = if (paidAt.isNotEmpty()) ManualTime.decode(paidAt) else text(body, "in_service_date") to "00:00"
            return AssetBuyDraft(id, gh, false, emptyMap(), text(body, "entry_batch_id"), text(body, "name"), FarmFormat.input(text(body, "cost")),
                FarmFormat.input(text(body, "residual")), text(body, "life_years"), text(payment, "notes"), date, time, "", base)
        }
    }
}
