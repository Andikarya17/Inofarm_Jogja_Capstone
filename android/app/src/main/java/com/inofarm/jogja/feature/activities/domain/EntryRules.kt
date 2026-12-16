package com.inofarm.jogja.feature.activities.domain

import java.math.BigDecimal
import java.time.LocalTime

/**
 * Limits of the manager's activity form (docs/design/claude-inofarm/BATAS_ISIAN.md, approved 15 Dec 2026). They only
 * exist in this form: the server and the worker's form accept wider values.
 */
internal object EntryRules {
    private val HasLetter = Regex("\\p{L}")

    private fun number(text: String): BigDecimal? = runCatching { BigDecimal(text.trim().replace(',', '.')) }.getOrNull()
    private fun decimals(value: BigDecimal) = value.stripTrailingZeros().scale().coerceAtLeast(0)

    /** Every problem Simpan reports, under the key of the field that shows it. */
    fun check(entry: EntryDraft): Map<String, String> = buildMap {
        putAll(entry.validation())
        if (entry.ageDay.trim().toIntOrNull()?.let { it in 1..1000 } != true) {
            put("age_day", if (entry.ageDay.isBlank()) "Isi hari keberapa." else "Hari ke berapa diisi angka 1 sampai 1.000.")
            if (entry.ageBasis.isNotBlank()) remove("age")
        }
        if (entry.scheduleId.isBlank() && containsKey("entry")) put("entry", "Buka dan isi minimal satu bagian di bawah.")
        putAll(formats(entry))
        if (entry.sprayOpen) entry.spray.forEachIndexed { index, row ->
            if (row.materialId.isBlank() && row.name.isBlank()) put("spray.$index.name", "Isi nama bahan.")
            // A spray saved before the dose was asked for can still be corrected without one.
            if (row.quantity.isBlank() && !entry.editing) put("spray.$index", "Isi dosis.")
        }
    }

    /** What is wrong with what was typed, shown while typing; empty fields are only reported by Simpan. */
    fun formats(entry: EntryDraft): Map<String, String> = buildMap {
        entry.measurements.forEachIndexed { index, block ->
            fun range(field: String, text: String, min: String, max: String, places: Int, message: String) {
                if (text.isBlank()) return
                val value = number(text)
                if (value == null || value < BigDecimal(min) || value > BigDecimal(max)) put("measurements.$index.$field", message)
                else if (decimals(value) > places) put("measurements.$index.$field",
                    if (places == 0) "Isi bilangan bulat." else "Maksimal $places angka di belakang koma.")
            }
            range("manual_ec", block.ec, "0.01", "10", 2, "EC di luar kewajaran. Isi 0,01 sampai 10 mS/cm.")
            range("manual_ppm", block.ppm, "1", "10000", 0, "PPM harus 1 sampai 10.000.")
            range("manual_ph", block.ph, "0", "14", 2, "pH harus 0 sampai 14.")
            range("observations.water_temperature_c", block.waterTemperature, "0", "60", 1, "Suhu air harus 0 sampai 60 °C.")
        }
        fun dose(key: String, text: String) {
            if (text.isBlank()) return
            val value = number(text)
            if (value == null || value.signum() <= 0) put(key, "Isi angka lebih dari nol.")
            else if (decimals(value) > 2) put(key, "Maksimal 2 angka di belakang koma.")
        }
        dose("nutrition.ab_mix", entry.abMixQuantity)
        entry.spray.forEachIndexed { index, row ->
            dose("spray.$index", row.quantity)
            if (row.name.isNotBlank() && !HasLetter.containsMatchIn(row.name)) put("spray.$index.name", "Nama bahan harus memuat huruf.")
        }
        if (entry.stage.isNotBlank() && !HasLetter.containsMatchIn(entry.stage)) put("actual_stage", "Stadia harus memuat huruf.")
    }

    /** The server still stores morning or afternoon; the form no longer asks, so it follows the activity's time. */
    fun sprayPeriod(time: String): String =
        if ((runCatching { LocalTime.parse(time.trim()) }.getOrNull()?.hour ?: 0) < 12) "morning" else "afternoon"
}

/** An extra nutrient written as one line, "Kalsium 200 gram", kept as name, amount and unit. */
internal object NutrientText {
    private val Line = Regex("^(.*\\S)\\s+(\\d+(?:[.,]\\d+)?)\\s*(liter|l|ml|gram|gr|g)$", RegexOption.IGNORE_CASE)

    fun parse(text: String, previous: MaterialDraft = MaterialDraft(), previousName: String? = null): MaterialDraft {
        val match = Line.matchEntire(text.trim())
        val name = (match?.groupValues?.get(1) ?: text.trim()).take(150)
        val kept = previous.materialId.isNotBlank() && previousName != null && name.equals(previousName, ignoreCase = true)
        val unit = when (match?.groupValues?.get(3)?.lowercase()) {
            "liter", "l" -> "L"
            "ml" -> "mL"
            "gram", "gr", "g" -> "gram"
            else -> ""
        }
        return MaterialDraft(materialId = if (kept) previous.materialId else "", name = if (kept) "" else name,
            quantity = match?.groupValues?.get(2).orEmpty().replace('.', ','), unitName = unit)
    }

    fun write(name: String, quantity: String, unit: String): String =
        listOf(name.trim(), quantity.trim(), unitWord(unit)).filter { it.isNotBlank() }.joinToString(" ")

    fun unitWord(unit: String) = if (unit == "L") "Liter" else unit
}
