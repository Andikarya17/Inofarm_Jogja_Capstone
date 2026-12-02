package com.inofarm.jogja.feature.farmseason

import org.json.JSONObject

/** Which farm season and greenhouse the manager's Catat sheet offers (Fase 4: season first, then greenhouse). */
object RecordSeasonPick {
    /** The running season used last in this session, else the running season that started last; closed seasons never. */
    fun default(running: List<FarmSeason>, lastUsed: String?): FarmSeason? {
        val open = running.filter { it.open }
        return open.firstOrNull { it.id == lastUsed }
            ?: open.sortedWith(compareByDescending<FarmSeason> { it.startDate }.thenBy { it.name }).firstOrNull()
    }

    /** Active greenhouses with an open membership in [season], sorted by name. */
    fun greenhouses(season: FarmSeason?, all: List<JSONObject>): List<JSONObject> {
        val members = season?.members.orEmpty().filter { it.open }.map { it.greenhouseId }.toSet()
        return all.filter { it.optBoolean("active", true) && it.optString("id") in members }
            .sortedBy { it.optString("name").lowercase() }
    }

    /** [greenhouseId] when it is an open member of [season]; null otherwise, so a season switch drops it. */
    fun keepGreenhouse(season: FarmSeason?, greenhouseId: String?): String? =
        greenhouseId?.takeIf { id -> season?.members.orEmpty().any { it.open && it.greenhouseId == id } }

    /** The manager form strip title: "<farm season> · <greenhouse>" from the membership row [seasonId], else the greenhouse. */
    fun stripTitle(seasons: List<JSONObject>, seasonId: String?, greenhouse: String): String {
        val row = seasons.firstOrNull { seasonId != null && it.optString("id") == seasonId }
        val name = row?.takeUnless { it.isNull("farm_season_name") }?.optString("farm_season_name")?.takeIf { it.isNotBlank() }
        return if (name == null) greenhouse else "$name · $greenhouse"
    }
}
