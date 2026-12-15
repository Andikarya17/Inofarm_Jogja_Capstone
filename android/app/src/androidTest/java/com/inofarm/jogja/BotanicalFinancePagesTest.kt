package com.inofarm.jogja

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.farmseason.FarmSeason
import com.inofarm.jogja.feature.financehome.*
import com.inofarm.jogja.feature.history.BotanicalThemeButton
import com.inofarm.jogja.feature.investments.*
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** Screens 069 (Kelayakan kebun), 070 (Penyusutan aset), 098 (Unduh Excel) and 099 (Bandingkan musim). */
class BotanicalFinancePagesTest : BotanicalScreens() {
    private var action by mutableStateOf("")
    private fun n(v: Int) = BigDecimal(v)

    private fun year(i: Int, kind: String, amount: Int, sales: Int = 0, cost: Int = 0) = """{"year":$i,"period_start":"${2025 + i}-01-01","period_end":"${2025 + i}-12-31","kind":"$kind","amount":"$amount.00","sales":"$sales.00","standard_cost":"$cost.00","asset_purchases":"0.00","farm_seasons":[],"reasons":[]}"""
    private fun metric(value: String, unit: String) = """{"value":"$value","unit":"$unit","display_scale":2,"status":"final","reasons":[]}"""
    private val feasibility = FarmFeasibilityView.from(JSONObject("""{"has_data":true,"base_date":"2026-01-01","rate_percent":"6","initial":{"amount":"45000000.00","assets":[{"id":"a","name":"Greenhouse","greenhouse_name":"GH1","in_service_date":"2025-12-10","cost":"45000000.00"}]},
        "years":[${year(1, "actual", 14200000, 41200000, 27000000)},${(2..5).joinToString(",") { year(it, "projection", 14000000) }}],
        "metrics":{"NPV":${metric("14161772.00", "IDR")},"IRR":${metric("17.00", "percent")},"PP":${metric("3.20", "year")},"DPP":${metric("3.70", "year")}}}"""))

    @Test fun feasibility() {
        var input by mutableStateOf(FeasibilityInput(ratePercent = "6", projection = "14000000"))
        screen("069", 1185) { Column(Modifier.fillMaxSize().background(botanical.background)) { BotanicalTop("Kelayakan kebun", {}); FeasibilityPage(input, input.validation(), FeasibilityPageView(feasibility, false, null), { input = it }) {} } }
        rule.onNodeWithTag("farm-feasibility-rate").performScrollTo().performTextReplacement("500")
        rule.onNodeWithText("Bunga 0 sampai 100 persen.").assertExists()
    }

    @Test fun depreciation() {
        val context = CultivationUiState(greenhouses = listOf("gh1" to "GH1", "gh3" to "GH3").map { JSONObject().put("id", it.first).put("name", it.second) }, seasons = listOf("s2" to "m2", "s4" to "m4").map { JSONObject().put("id", it.first).put("farm_season_id", it.second) },
            assets = listOf("gh1", "gh3").map { JSONObject().put("id", "a-$it").put("name", "Pompa air lama").put("greenhouse_id", it).put("cost", "1100000.00").put("residual_value", "0.00").put("life_years", 10).put("in_service_date", "2026-06-01") })
        val booked = listOf(JSONObject().put("season_id", "s2").put("amount", "55000.00"))
        val seasons = listOf(FarmSeason("m2", "Musim 2", LocalDate.parse("2026-10-01"), null, false, "2026-12-11T03:00:00Z", null, 2, emptyList(), n(0)), FarmSeason("m4", "Musim 4", LocalDate.parse("2026-12-11"), null, true, null, null, 1,
            listOf("gh1", "gh3").map { com.inofarm.jogja.feature.farmseason.FarmSeasonMember("s4", it, it, true, true, emptyList(), BigDecimal.ZERO) }, n(0)))
        screen("070", 852) { Column(Modifier.fillMaxSize().background(botanical.background)) { BotanicalTop("Penyusutan aset", {}); DepreciationPage(FinanceDeviceData.depreciation(context, booked, seasons, LocalDate.parse("2026-12-13"))) } }
        rule.onNodeWithText("Rp2.200.000 · 10 tahun · GH1, GH3").assertExists()
        rule.onNodeWithText("Musim 2 · ditutup 11 Des 2026").assertExists()
        rule.onAllNodesWithText("Rp55.000").assertCountEquals(3)
        assertEquals(null, FinanceDeviceData.depreciation(context, booked, seasons, LocalDate.parse("2040-01-01")).assets.single().perSeason)
    }

    private val totals = listOf(total("m4", "Musim 4", "2026-12-11", true, 10200000, 0, 0), total("m2", "Musim 2", "2026-10-01", false, 9000000, 22885000, 317), total("m1", "Musim 1", "2026-07-01", false, 8800000, 18400000, 290))
    private fun total(id: String, name: String, start: String, running: Boolean, tc: Int, sales: Int, kg: Int) = FarmSeasonTotals(id, name, LocalDate.parse(start), running, 2, n(tc), n(0), n(tc), n(sales), n(kg))

    @Test fun excel() {
        var picked by mutableStateOf("m4")
        val seasons = exportSeasons(totals, mapOf("m2" to "2026-12-11T03:00:00Z", "m1" to "2026-09-30T03:00:00Z"))
        screen("098", 852) { Box { Column(Modifier.fillMaxSize().background(botanical.background)) { BotanicalTop("Keuangan") { BotanicalThemeButton() } }; Box(Modifier.matchParentSize().background(botanical.scrim)); Box(Modifier.align(Alignment.BottomCenter)) {
            ExportSheetBody(seasons, picked, false, null, {}, { picked = it }) { action = "download $picked" } } } }
        rule.onNodeWithTag("season-export-opt-m2").performClick()
        rule.onNodeWithText("Unduh Excel Musim 2").performClick(); assertEquals("download m2", action)
        rule.onNodeWithText("Ditutup 30 Sep 2026").assertExists()
    }

    @Test fun compare() {
        val a = SeasonSide("Musim 2", n(361), n(312), n(22885000), n(9000000), n(2695000)); val b = SeasonSide("Musim 4", n(0), n(0), n(0), n(10200000), n(4050000))
        screen("099", 1025) { Column(Modifier.fillMaxSize().background(botanical.background)) { BotanicalTop("Bandingkan musim", {}); ComparePage(CompareView(listOf("m1" to "Musim 1", "m2" to "Musim 2", "m4" to "Musim 4"), "m2", "m4", a, b), { action = "a $it" }, { action = "b $it" }) {} } }
        rule.onNodeWithTag("compare-b-m1").performClick(); assertEquals("b m1", action)
    }
}
