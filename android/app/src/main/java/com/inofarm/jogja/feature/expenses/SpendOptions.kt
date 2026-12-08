package com.inofarm.jogja.feature.expenses

import com.inofarm.jogja.feature.farmseason.FarmSeason
import com.inofarm.jogja.feature.financehome.CostLine
import com.inofarm.jogja.feature.financehome.CostSheet
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode

/** An active greenhouse that is an open member of a running farm season, so a spend can be filed for it. */
data class EligibleGh(val id: String, val name: String, val farmSeasonId: String)

/** What the Belanja form offers: greenhouses, seasons and sheet lines, and the Semua GH split. */
object SpendOptions {
    /** First required sheet line; the server refuses it as a spend target. */
    const val DEPRECIATION_LINE = "Biaya penyusutan"

    private val order = compareBy<EligibleGh>({ it.name }, { it.id })

    fun runningSeasons(farmSeasons: List<FarmSeason>): List<FarmSeason> =
        farmSeasons.filter { it.open }.sortedWith(compareByDescending<FarmSeason> { it.startDate }.thenBy { it.name })

    /**
     * Active greenhouses with an open membership in a running season. A cached greenhouse row ([greenhouses]) that says
     * inactive wins over the member copy; a greenhouse missing from it is trusted as the member says.
     */
    fun eligibleGreenhouses(farmSeasons: List<FarmSeason>, greenhouses: List<JSONObject> = emptyList()): List<EligibleGh> {
        val inactive = greenhouses.filter { !it.optBoolean("active", true) }.map { it.optString("id") }.toSet()
        return runningSeasons(farmSeasons).flatMap { season ->
            season.members.filter { it.open && it.greenhouseActive && it.greenhouseId !in inactive }
                .map { EligibleGh(it.greenhouseId, it.greenhouseName, season.id) }
        }.distinctBy { it.id }.sortedWith(order)
    }

    /** Semua GH needs at least two greenhouses in that season. */
    fun canPickAll(eligible: List<EligibleGh>, farmSeasonId: String): Boolean =
        eligible.count { it.farmSeasonId == farmSeasonId } >= 2

    fun lines(sheet: CostSheet): List<CostLine> =
        sheet.lines.filterNot { it.name.trim().equals(DEPRECIATION_LINE, ignoreCase = true) }.sortedBy { it.sortOrder }

    /** Even split in cents; leftover cents go to the last id of [orderedIds] (same rule as the server's SpendSplit). */
    fun shares(total: BigDecimal, orderedIds: List<String>): Map<String, BigDecimal> {
        require(orderedIds.isNotEmpty()) { "Daftar greenhouse kosong." }
        val cents = total.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).toBigIntegerExact()
        val count = orderedIds.size.toBigInteger()
        val base = cents.divide(count)
        val last = cents - base * (count - java.math.BigInteger.ONE)
        return orderedIds.mapIndexed { index, id ->
            id to BigDecimal(if (index == orderedIds.lastIndex) last else base).movePointLeft(2).setScale(2)
        }.toMap(LinkedHashMap())
    }
}
