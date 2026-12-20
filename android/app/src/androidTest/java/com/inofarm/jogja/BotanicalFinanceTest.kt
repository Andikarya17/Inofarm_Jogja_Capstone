package com.inofarm.jogja

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.financehome.*
import com.inofarm.jogja.feature.history.BotanicalThemeButton
import com.inofarm.jogja.feature.managerhome.ManagerNavigation
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** Screens 044, 045, 111 (Keuangan), 061 and 062 (Biaya standar). */
class BotanicalFinanceTest : BotanicalScreens() {
    private var action by mutableStateOf("")
    private val actions = FinanceActions({ action = "spend" }, { action = "sell" }, { action = "season $it" }, { action = "chart $it" }, { action = "standard" }, { action = "sales" }, { action = "buyers" },
        { action = it.id }, { action = "depreciation" }, { action = "reports" }, { action = "compare" }, { action = "feasibility" }, { action = "export" }, {})
    private fun n(v: Int) = BigDecimal(v)
    private fun slot(amount: Int, kg: Int = 0, count: Int = 0) = SalesSlot(n(amount), n(kg), count)
    private val none = SalesByType(slot(0), slot(0), slot(0), slot(0), slot(0))
    private fun cost(fc: Int, vc: Int) = CostTriple(n(fc), n(vc), n(fc + vc))
    private val costs = SeasonCosts("s", 1, emptyList(), cost(3500000, 0), cost(7000000, 3200000), greenhouses = listOf(GreenhouseCost("gh1", "GH1", cost(3500000, 3200000)), GreenhouseCost("gh3", "GH3", cost(3500000, 0))))
    private val musim4 = SeasonDetail("m4", "Musim 4", LocalDate.parse("2026-12-11"), null, true, costs, none, listOf(GreenhouseSales("gh1", "GH1", slot(0)), GreenhouseSales("gh3", "GH3", slot(0))), emptyList())
    private fun week(key: String, label: String, partner: Int, retail: Int, consumer: Int, count: Int) =
        SeasonWeek(key, label, SalesByType(slot(partner + retail + consumer, 0, count), slot(consumer), slot(retail), slot(partner), slot(0)))
    private val musim2 = SeasonDetail("m2", "Musim 2", null, null, false, costs, none, listOf(GreenhouseSales("gh1", "GH1", slot(13800000, 190)), GreenhouseSales("gh3", "GH3", slot(9085000, 127))),
        listOf(week("w1", "1-6 Des", 8385000, 3100000, 900000, 5), week("w2", "7-11 Des", 7200000, 2500000, 800000, 4)))
    private val overview = SeasonOverview(listOf(FarmSeasonTotals("m4", "Musim 4", LocalDate.parse("2026-12-11"), true, 2, n(7000000), n(3200000), n(10200000), n(0), n(0)),
        FarmSeasonTotals("m2", "Musim 2", LocalDate.parse("2026-10-01"), false, 2, n(6000000), n(3000000), n(9000000), n(22885000), n(317))), musim4)
    private fun view(chart: SeasonDetail) = FinanceView(FinanceCash("Desember 2026", "1 sampai 13 Des", n(22885000), n(4050000)), overview, chart, listOf("m4" to "Musim 4", "m2" to "Musim 2"), false, mapOf("gh1" to "Sweet Hami", "gh3" to "Yellow Hami"),
        listOf(PaidRow("cost-gh1", "Belanja bahan GH1", "11 Des · benih, nutrisi, media", n(3200000))), n(0))

    @Composable private fun Page(view: FinanceView) = Column(Modifier.fillMaxSize().background(botanical.background)) {
        BotanicalTop("Keuangan") { BotanicalThemeButton() }
        Box(Modifier.weight(1f)) { FinancePageView(view, actions) }
        ManagerNavigation(2, {}, {}, true)
    }

    @Test fun running() {
        screen("044", 2246) { Page(view(musim4)) }
        for ((tag, want) in listOf("finance-spend" to "spend", "finance-sell" to "sell", "finance-edit-costs" to "standard", "finance-all-sales" to "sales", "finance-buyers" to "buyers", "finance-chart-m2" to "chart m2",
            "finance-paid-cost-gh1" to "cost-gh1", "finance-depreciation" to "depreciation", "finance-season-reports" to "reports", "finance-compare" to "compare", "finance-feasibility" to "feasibility", "finance-excel" to "export")) {
            rule.onNodeWithTag(tag).performScrollTo().performClick(); assertEquals(want, action)
        }
    }

    @Test fun lastSeasonChart() {
        screen("111", 2567) { Page(view(musim2)) }
        rule.onNodeWithText("7-11 Des · Rp10.500.000 · 4 transaksi").assertExists()
        rule.onNodeWithTag("finance-week-w1").performScrollTo().performClick()
        rule.onNodeWithText("1-6 Des · Rp12.385.000 · 5 transaksi").assertExists()
    }

    private val sheet = CostSheet("sheet", null, 1, listOf(CostLine("a", "Sewa tanah", "FC", n(1500000), true, 0), CostLine("b", "Upah tenaga kerja", "FC", n(1500000), true, 1), CostLine("c", "Penyusutan peralatan", "FC", n(500000), true, 2)), 2,
        farmSeasonId = "m4", farmSeasonName = "Musim 4", copiedFromName = "Musim 2")

    @Test fun standardCost() {
        screen("061", 910) { Column(Modifier.fillMaxSize().background(botanical.background)) { BotanicalTop("Biaya Tetap (Fix Cost)", {}); CostPage(sheet, costs, null) { action = "edit" } } }
        rule.onNodeWithTag("cost-edit").performClick(); assertEquals("edit", action)
    }

    @Test fun standardCostForm() {
        var draft by mutableStateOf(CostDraft.of(sheet))
        screen("062", 852) { CostForm("Musim 4", draft, emptyMap(), null, false, {}, { action = "review" }) { draft = it } }
        assertEquals(0, n(3500000).compareTo(draft.total))
        rule.onNodeWithTag("cost-add").performScrollTo().performClick()
        assertEquals(setOf("name.${draft.entries.last().id}"), draft.errors().keys)
        rule.onNodeWithTag("cost-name-${draft.entries.last().id}").performScrollTo().performTextInput("Listrik")
        rule.onNodeWithTag("cost-line-${draft.entries.last().id}").performScrollTo().performTextInput("250000")
        assertEquals(0, n(3750000).compareTo(draft.total))
        assertEquals(listOf("Sewa tanah", "Upah tenaga kerja", "Penyusutan peralatan", "Listrik"), draft.applyTo(sheet).lines.map { it.name })
        rule.onNodeWithTag("cost-review").performClick(); assertEquals("review", action)
    }
}
