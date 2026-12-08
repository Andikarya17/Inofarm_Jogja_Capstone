package com.inofarm.jogja.feature.expenses

import com.inofarm.jogja.core.contracts.WireContract
import com.inofarm.jogja.core.cultivation.ManualTime
import com.inofarm.jogja.core.design.FarmFormat
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Belanja picked from the cost sheet (or a typed Lainnya). Raw text stays local; only [payload] yields a wire operation.
 * [splitIds] maps greenhouse id to its expense id for Semua GH and must include the main one ([greenhouseId] to [id]);
 * the split sent is [splitIds] as is. [farmSeasonId] is the farm season the form reads its sheet from, local only.
 */
data class SpendDraft(
    val id: String = UUID.randomUUID().toString(),
    val greenhouseId: String,
    val allGreenhouses: Boolean = false,
    val splitIds: Map<String, String> = emptyMap(),
    val entryBatchId: String = "",
    val costLineId: String = "",
    val otherName: String = "",
    val otherClass: String = "VC",
    val other: Boolean = false,
    val amount: String = "",
    val notes: String = "",
    val date: String = LocalDate.now(ManualTime.WIB).toString(),
    val time: String = LocalTime.now(ManualTime.WIB).format(DateTimeFormatter.ofPattern("HH:mm")),
    val reason: String = "",
    val baseVersion: Long? = null,
    val farmSeasonId: String = "",
) {
    private val batch get() = allGreenhouses && baseVersion == null

    fun paidAt() = ManualTime.encode(date, time)

    fun validation(reasonRequired: Boolean = false): Map<String, String> = buildMap {
        if (runCatching { WireContract.uuid(greenhouseId) }.isFailure) put("greenhouse", "Pilih greenhouse.")
        else if (batch && (splitIds.size < 2 || splitIds[greenhouseId] != id || runCatching { WireContract.uuid(entryBatchId) }.isFailure))
            put("greenhouse", "Pilih greenhouse.")
        if (other) {
            val name = otherName.trim()
            if (name.isEmpty() || name.length > 150 || name.equals(SpendOptions.DEPRECIATION_LINE, ignoreCase = true))
                put("other_name", "Isi nama belanja, maksimal 150 karakter.")
            if (otherClass !in setOf("FC", "VC")) put("other_class", "Pilih biaya tetap atau biaya variabel.")
        } else if (runCatching { WireContract.uuid(costLineId) }.isFailure) put("line", "Pilih untuk apa belanja ini.")
        val total = runCatching { money(amount) }.getOrNull()
        if (total == null || total.signum() <= 0) put("amount", "Isi nominal rupiah lebih dari nol, maksimal 2 angka di belakang koma.")
        else if (batch && splitIds.size >= 2 && SpendOptions.shares(total, splitIds.keys.toList()).values.any { it.signum() == 0 })
            put("amount", "Nominal terlalu kecil untuk dibagi ke semua greenhouse.")
        if (runCatching { paidAt() }.isFailure) put("paid_at", "Pilih tanggal dan jam belanja dari kalender dan jam.")
        else if (ManualTime.afterToday(paidAt())) put("paid_at", "Tanggal belanja tidak boleh sesudah hari ini.")
        if (notes.length > 2000) put("notes", "Keterangan maksimal 2.000 karakter.")
        if (reasonRequired && baseVersion != null && reason.isBlank()) put("reason", "Isi alasan koreksi.")
        if (reason.length > 1000) put("reason", "Catatan maksimal 1.000 karakter.")
    }

    fun payload(): JSONObject {
        require(validation().isEmpty()) { validation().values.joinToString("\n") }
        val result = JSONObject().put("greenhouse_id", greenhouseId)
        if (other) result.put("cost_line_name", otherName.trim()).put("cost_class", otherClass) else result.put("cost_line_id", costLineId)
        result.put("paid_at", paidAt()).put("amount", money(amount).toPlainString()).put("notes", notes)
        if (batch) {
            result.put("entry_batch_id", entryBatchId)
            val split = JSONArray()
            splitIds.forEach { (gh, expense) ->
                split.put(JSONObject().put("greenhouse_id", gh).put("expense_id", expense))
            }
            result.put("split", split)
        }
        if (baseVersion != null && reason.isNotBlank()) result.put("reason", reason)
        return result
    }

    fun localJson(): JSONObject {
        val form = JSONObject().put("form", "spend").put("amount", amount).put("notes", notes).put("date", date).put("time", time)
            .put("cost_line_id", costLineId).put("other", other).put("cost_line_name", otherName).put("cost_class", otherClass)
            .put("all_greenhouses", allGreenhouses).put("entry_batch_id", entryBatchId).put("reason", reason).put("farm_season_id", farmSeasonId)
            .put("split_ids", JSONObject().also { map -> splitIds.forEach { (gh, expense) -> map.put(gh, expense) } })
        return JSONObject().put("greenhouse_id", greenhouseId).put("amount", amount).put("notes", notes).put("completeness", "draft")
            .put("paid_at", runCatching { paidAt() }.getOrNull() ?: JSONObject.NULL).put("_local_form", form)
    }

    companion object {
        fun money(text: String): BigDecimal = FinancialDraft.money(text)

        /** Reads a local form or a server expense row (`cost_line_id`, `cost_line_name`, `cost_class`, `entry_batch_id`). */
        fun from(id: String, gh: String, body: JSONObject, base: Long?): SpendDraft {
            val local = body.optJSONObject("_local_form")
            if (local != null) {
                val ids = local.optJSONObject("split_ids")
                return SpendDraft(id, gh, local.optBoolean("all_greenhouses"),
                    ids?.keys()?.asSequence()?.associateWith { ids.getString(it) } ?: emptyMap(), local.optString("entry_batch_id"),
                    local.optString("cost_line_id"), local.optString("cost_line_name"), local.optString("cost_class", "VC").ifBlank { "VC" },
                    local.optBoolean("other"), FarmFormat.input(local.optString("amount")), local.optString("notes"),
                    local.getString("date"), local.getString("time"), local.optString("reason"), base, local.optString("farm_season_id"))
            }
            fun text(key: String) = if (body.isNull(key)) "" else body.optString(key)
            val (date, time) = ManualTime.decode(body.getString("paid_at"))
            val lineId = text("cost_line_id")
            return SpendDraft(id, gh, false, emptyMap(), text("entry_batch_id"), lineId, if (lineId.isEmpty()) text("cost_line_name") else "",
                text("cost_class").ifBlank { "VC" }, lineId.isEmpty(), FarmFormat.input(text("amount")), text("notes"), date, time,
                text("reason"), base, text("farm_season_id"))
        }
    }
}
