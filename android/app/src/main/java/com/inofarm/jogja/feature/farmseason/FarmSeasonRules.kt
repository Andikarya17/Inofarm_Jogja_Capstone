package com.inofarm.jogja.feature.farmseason

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import org.json.JSONObject

data class GreenhouseChoice(val id: String, val name: String, val enabled: Boolean, val reason: String?)

data class HomeSections(val running: List<FarmSeason>, val outside: List<JSONObject>)

object FarmSeasonRules {
    private val spaces = Regex("\\s+")

    private fun collapse(name: String) = name.trim().replace(spaces, " ")

    fun nameError(name: String, existing: List<FarmSeason>, selfId: String? = null): String? {
        val clean = collapse(name)
        if (clean.isEmpty()) return "Isi nama musim."
        if (clean.length > 150) return "Nama maksimal 150 karakter."
        val key = clean.lowercase(Locale.ROOT)
        val taken = existing.any { it.id != selfId && collapse(it.name).lowercase(Locale.ROOT) == key }
        return if (taken) "Nama ini sudah dipakai musim lain." else null
    }

    fun startError(date: String): String? =
        if (runCatching { LocalDate.parse(date.trim()) }.isSuccess) null else "Pilih tanggal mulai dari kalender."

    fun choices(greenhouses: List<JSONObject>, seasons: List<FarmSeason>, current: FarmSeason? = null): List<GreenhouseChoice> {
        val currentIds = current?.members?.map { it.greenhouseId }?.toSet().orEmpty()
        return greenhouses
            .filter { it.optBoolean("active", true) && it.optString("id") !in currentIds }
            .map { gh ->
                val id = gh.optString("id")
                val other = seasons.firstOrNull { s -> s.open && s.id != current?.id && s.members.any { it.greenhouseId == id } }
                GreenhouseChoice(
                    id,
                    gh.optString("name"),
                    other == null,
                    other?.let { "Masih ikut ${it.name}. Tutup musim itu dulu atau pilih nanti." },
                )
            }
    }

    fun selectionError(selected: Set<String>): String? =
        if (selected.isEmpty()) "Pilih sedikitnya satu greenhouse." else null

    fun homeSections(seasons: List<FarmSeason>, greenhouses: List<JSONObject>): HomeSections {
        val running = seasons.filter { it.open }
        val inRunning = running.flatMap { s -> s.members.map { it.greenhouseId } }.toSet()
        val outside = greenhouses
            .filter { it.optBoolean("active", true) && it.optString("id") !in inRunning }
            .sortedBy { it.optString("name") }
        return HomeSections(running, outside)
    }

    fun hss(sowing: LocalDate?, today: LocalDate): Long? =
        sowing?.let { ChronoUnit.DAYS.between(it, today) + 1 }
}
