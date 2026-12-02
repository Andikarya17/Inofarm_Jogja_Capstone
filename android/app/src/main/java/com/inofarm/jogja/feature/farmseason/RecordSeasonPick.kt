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

    /**
     * What the Catat sheet offers. Before the season list is read ([seasons] null) everything, as the older sheet did.
     * Field records and sales need an active greenhouse of the chosen season; without one only Biaya stays, which is
     * not filed under a season.
     */
    internal fun choices(all: List<com.inofarm.jogja.feature.RecordChoice>, seasons: List<FarmSeason>?, season: FarmSeason?,
        greenhouses: List<JSONObject>): List<com.inofarm.jogja.feature.RecordChoice> {
        if (seasons == null || greenhouses(season, greenhouses).isNotEmpty()) return all
        return all.filter { it == com.inofarm.jogja.feature.RecordChoice.EXPENSE }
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

/**
 * Seasons that migration 25 put into a farm season got `farm_season_id` by a plain UPDATE, without a new version or feed
 * row, so their cached rows on the phone never carry it. The farm season list (GET farm-seasons, members with season_id)
 * is the source: this fills `farm_season_id` and `farm_season_name` on copies of the cached rows.
 */
object FarmMembership {
    fun enrich(seasons: List<JSONObject>, farms: List<FarmSeason>): List<JSONObject> {
        if (farms.isEmpty()) return seasons
        val owner = farms.flatMap { farm -> farm.members.map { it.seasonId to farm } }.toMap()
        return seasons.map { row ->
            val farm = owner[row.optString("id")] ?: return@map row
            if (row.optString("farm_season_id") == farm.id && row.optString("farm_season_name") == farm.name) row
            else JSONObject(row.toString()).put("farm_season_id", farm.id).put("farm_season_name", farm.name)
        }
    }
}
