package com.inofarm.jogja.feature.expenses

import com.inofarm.jogja.core.cultivation.ManualTime
import com.inofarm.jogja.feature.financehome.CostSheet
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * One row of Catat biaya variabel: a VC line of the sheet ([lineId]) or a typed one (Lainnya, [lineId] null).
 * A blank amount means the row is skipped, not zero.
 */
data class VcRow(val key: String = UUID.randomUUID().toString(), val lineId: String? = null, val name: String = "", val amount: String = "") {
    val typed get() = lineId == null
    fun filled() = amount.isNotBlank() || (typed && name.isNotBlank())
}

/**
 * Catat biaya variabel (revisi pengguna 11 Des 2026): several VC payments for one greenhouse in one go. Each filled row
 * is sent as its own Belanja on the greenhouse, so VC of that greenhouse is the sum of what was paid.
 */
data class VcBatch(
    val greenhouseId: String = "",
    val farmSeasonId: String = "",
    val rows: List<VcRow> = emptyList(),
    val date: String = LocalDate.now(ManualTime.WIB).toString(),
    val time: String = LocalTime.now(ManualTime.WIB).format(DateTimeFormatter.ofPattern("HH:mm")),
    /** Every greenhouse of the season when the purchase is for all of them: each row is then one split payment. */
    val split: List<EligibleGh> = emptyList(),
    /** Names one open form, so a new one starts at the top. */
    val id: String = UUID.randomUUID().toString(),
) {
    val allHouses get() = split.size >= 2
    fun futureDate() = runCatching { ManualTime.afterToday(ManualTime.encode(date, time)) }.getOrDefault(false)

    fun filledRows() = rows.filter { it.filled() }

    /** Sheet VC lines first, in sheet order, keeping amounts already typed; typed rows stay after them. */
    fun withSheet(sheet: CostSheet): VcBatch {
        val typedAmounts = rows.filter { !it.typed }.associate { it.lineId to it }
        val lines = SpendOptions.lines(sheet).filter { it.costClass == "VC" }
            .map { line -> typedAmounts[line.id]?.copy(name = line.name) ?: VcRow(lineId = line.id, name = line.name) }
        return copy(rows = lines + rows.filter { it.typed })
    }

    fun validation(): Map<String, String> = buildMap {
        if (greenhouseId.isBlank()) put("greenhouse", "Pilih greenhouse.")
        val filled = filledRows()
        if (filled.isEmpty()) put("rows", "Isi nominal paling sedikit satu baris.")
        val names = mutableSetOf<String>()
        rows.forEach { row ->
            if (!row.filled()) return@forEach
            val total = runCatching { SpendDraft.money(row.amount) }.getOrNull()
            if (total == null || total.signum() <= 0) put("amount:${row.key}", "Isi nominal rupiah lebih dari nol.")
            if (row.typed) {
                val name = row.name.trim()
                if (name.isEmpty() || name.length > 150 || name.none(Char::isLetter) || name.equals(SpendOptions.DEPRECIATION_LINE, ignoreCase = true))
                    put("name:${row.key}", "Isi nama belanja yang memuat huruf.")
                else if (!names.add(name.lowercase())) put("name:${row.key}", "Nama ini sudah ada di atas.")
            }
        }
        val at = runCatching { ManualTime.encode(date, time) }.getOrNull()
        if (at == null) put("paid_at", "Pilih tanggal dan jam dari kalender dan jam.")
    }

    fun total(): BigDecimal = filledRows().mapNotNull { runCatching { SpendDraft.money(it.amount) }.getOrNull() }.fold(BigDecimal.ZERO, BigDecimal::add)

    /** One Belanja per filled row, VC, on this greenhouse and season. */
    fun drafts(): List<SpendDraft> = filledRows().map { row ->
        SpendDraft(greenhouseId = greenhouseId, costLineId = row.lineId.orEmpty(), other = row.typed, otherName = row.name.trim(), otherClass = "VC",
            amount = row.amount, date = date, time = time, farmSeasonId = farmSeasonId)
            .let { if (allHouses) SpendOptions.pickAll(it, split) else it }
    }
}
