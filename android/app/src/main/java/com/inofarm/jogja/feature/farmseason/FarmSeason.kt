package com.inofarm.jogja.feature.farmseason

import java.math.BigDecimal
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

data class MemberGroup(val id: String, val varietyName: String, val sowingDate: LocalDate?)

data class FarmSeasonMember(
    val seasonId: String,
    val greenhouseId: String,
    val greenhouseName: String,
    val greenhouseActive: Boolean,
    val open: Boolean,
    val groups: List<MemberGroup>,
    val harvestedKg: BigDecimal,
) {
    /** "Golden dan Inthanon": everything sown here, not only the planting set as current. Null before sowing. */
    val varieties: String? get() = groups.map { it.varietyName }.filter { it.isNotBlank() }.distinct().sorted().joinToString(" dan ").ifBlank { null }
}

data class FarmSeason(
    val id: String,
    val name: String,
    val startDate: LocalDate,
    val notes: String?,
    val open: Boolean,
    val closedAt: String?,
    val closedByName: String?,
    val version: Long,
    val members: List<FarmSeasonMember>,
    val salesAmount: BigDecimal,
) {
    companion object {
        fun from(json: JSONObject): FarmSeason = FarmSeason(
            id = json.getString("id"),
            name = json.getString("name"),
            startDate = LocalDate.parse(json.getString("start_date")),
            notes = json.optNullableString("notes"),
            open = json.optString("status") == "open",
            closedAt = json.optNullableString("closed_at"),
            closedByName = json.optNullableString("closed_by_name"),
            version = json.optLong("version", 1L),
            members = json.optJSONArray("members").objects().map(::member),
            salesAmount = json.optDecimal("sales_amount"),
        )

        fun list(data: JSONArray): List<FarmSeason> = data.objects().map(::from)
            .sortedWith(compareByDescending<FarmSeason> { it.startDate }.thenBy { it.name })

        private fun member(json: JSONObject) = FarmSeasonMember(
            seasonId = json.getString("season_id"),
            greenhouseId = json.getString("greenhouse_id"),
            greenhouseName = json.optString("greenhouse_name"),
            greenhouseActive = json.optBoolean("greenhouse_active", true),
            open = json.optString("status") == "open",
            groups = json.optJSONArray("groups").objects().map {
                MemberGroup(
                    it.getString("id"),
                    it.optString("variety_name"),
                    it.optNullableString("sowing_date")?.let(LocalDate::parse),
                )
            },
            harvestedKg = json.optDecimal("harvested_kg"),
        )
    }
}

private fun JSONObject.optNullableString(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

private fun JSONObject.optDecimal(key: String): BigDecimal =
    if (isNull(key)) BigDecimal.ZERO else BigDecimal(getString(key))

private fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else List(length()) { getJSONObject(it) }
