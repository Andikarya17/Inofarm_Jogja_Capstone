package com.inofarm.jogja.feature.financehome

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode

/** One line of the farm-wide standard cost sheet; a null amount means "not filled yet", never zero. */
data class CostLine(val id: String, val name: String, val costClass: String, val amount: BigDecimal?, val required: Boolean, val sortOrder: Int)

/** Standard cost sheet for season number [sequence], the same for every greenhouse (Inofarm, 20-21 Nov 2026). */
/** [locked] while an active greenhouse has closed season [sequence]; [closedGreenhouses] names them so the screen can say so before editing. */
data class CostSheet(val id: String, val sequence: Int?, val version: Int, val lines: List<CostLine>, val greenhouseCount: Int,
    val locked: Boolean = false, val closedGreenhouses: List<String> = emptyList(),
    /** Fase 4: the sheet of a farm season; [sequence] is null for a farm season created after musim kebun. */
    val farmSeasonId: String? = null, val farmSeasonName: String? = null,
    /** Belanja tercatat rata-rata per GH, per id baris; [recordedOther] untuk biaya Lainnya. [recordedKnown] false bila server tidak mengirim `recorded` (respons tulis). */
    val recorded: Map<String, BigDecimal> = emptyMap(), val recordedOther: BigDecimal? = null, val recordedKnown: Boolean = false,
    /** The farm season this sheet was copied from, until the manager saves it (QA 10 Dec 2026, P1-2); null otherwise. */
    val copiedFromName: String? = null) {
    /** "Disalin dari Musim 1. Periksa angkanya sebelum dipakai.", or null when the sheet is the manager's own. */
    fun copiedNote(): String? = copiedFromName?.let { "Disalin dari $it. Periksa angkanya sebelum dipakai." }

    /** True when [amounts] (typed text per line id) or the line list differ from this loaded sheet. */
    fun changedBy(draft: CostSheet, amounts: Map<String, String>): Boolean =
        draft.lines.map { it.id } != lines.map { it.id } || lines.any { (amounts[it.id] ?: "") != typed(it.amount) }

    /** A write response carries no `recorded`; keep what [previous] showed. */
    fun keepRecordedFrom(previous: CostSheet): CostSheet =
        if (recordedKnown) this else copy(recorded = previous.recorded, recordedOther = previous.recordedOther, recordedKnown = previous.recordedKnown)

    /** "Musim Akhir 2026" for a farm season's sheet, "Musim 2" for an older numbered one. */
    fun title(): String = farmSeasonName?.takeIf { it.isNotBlank() } ?: "Musim ${sequence ?: ""}".trim()

    /** Per-greenhouse total of one class, or null while any of its lines is blank. */
    fun total(costClass: String): BigDecimal? {
        val own = lines.filter { it.costClass == costClass }
        if (own.any { it.amount == null }) return null
        return own.fold(BigDecimal.ZERO.setScale(2)) { sum, line -> sum + line.amount!! }.setScale(2, RoundingMode.UNNECESSARY)
    }

    fun tc(): BigDecimal? {
        val fc = total("FC") ?: return null
        val vc = total("VC") ?: return null
        return fc + vc
    }

    /** Cost for the whole farm in this season number: per-greenhouse TC times the greenhouses running it. */
    fun farmTotal(): BigDecimal? = tc()?.multiply(BigDecimal(greenhouseCount))?.setScale(2)

    fun withLine(line: CostLine): CostSheet = copy(lines = lines + line)

    fun withoutLine(id: String): CostSheet {
        val line = lines.single { it.id == id }
        require(!line.required) { "Baris wajib \"${line.name}\" tidak dapat dihapus." }
        return copy(lines = lines - line)
    }

    fun withAmount(id: String, amount: BigDecimal?): CostSheet =
        copy(lines = lines.map { if (it.id == id) it.copy(amount = amount?.setScale(2, RoundingMode.HALF_UP)) else it })

    fun withName(id: String, name: String): CostSheet {
        require(lines.single { it.id == id }.required.not()) { "Nama baris wajib tidak dapat diubah." }
        return copy(lines = lines.map { if (it.id == id) it.copy(name = name) else it })
    }

    /** Full line list for PATCH season-cost-sheets/{id}; amounts as 2-decimal strings or JSON null. */
    fun payloadLines(): JSONArray = JSONArray().also { array ->
        lines.forEach { line ->
            array.put(JSONObject().put("id", line.id).put("name", line.name.trim()).put("cost_class", line.costClass)
                .put("amount", line.amount?.setScale(2, RoundingMode.HALF_UP)?.toPlainString() ?: JSONObject.NULL)
                .put("is_required", line.required))
        }
    }

    companion object {
        fun from(body: JSONObject): CostSheet {
            val array = body.getJSONArray("lines")
            val lines = (0 until array.length()).map { index ->
                val line = array.getJSONObject(index)
                CostLine(line.getString("id"), line.getString("name"), line.getString("cost_class"),
                    if (line.isNull("amount")) null else BigDecimal(line.getString("amount")), line.getBoolean("is_required"), line.optInt("sort_order", index))
            }
            val closed = body.optJSONArray("closed_greenhouse_names")
            fun text(key: String) = body.optString(key).takeUnless { body.isNull(key) || it.isBlank() }
            val recordedBody = body.optJSONObject("recorded")
            val recordedLines = recordedBody?.optJSONObject("lines")
            val recorded = recordedLines?.keys()?.asSequence()?.associateWith { BigDecimal(recordedLines.getString(it)) }.orEmpty()
            val other = recordedBody?.takeUnless { it.isNull("other") }?.optString("other")?.takeIf { it.isNotBlank() }?.let(::BigDecimal)
            return CostSheet(body.getString("id"), if (body.isNull("sequence") || !body.has("sequence")) null else body.getInt("sequence"), body.getInt("version"),
                lines, body.optInt("greenhouse_count", 0), body.optBoolean("locked", false),
                closed?.let { names -> (0 until names.length()).map { names.getString(it) } }.orEmpty(), text("farm_season_id"), text("farm_season_name"),
                recorded, other, recordedBody != null,
                body.optJSONObject("copied_from")?.optString("name")?.takeIf { it.isNotBlank() })
        }

        /** The amount as the form shows it before any typing: no trailing zeros, decimal comma, blank when unfilled. */
        fun typed(amount: BigDecimal?): String = amount?.stripTrailingZeros()?.let { if (it.scale() < 0) it.setScale(0) else it }
            ?.toPlainString()?.replace('.', ',') ?: ""
    }
}
