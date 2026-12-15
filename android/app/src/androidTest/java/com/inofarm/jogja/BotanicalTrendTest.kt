package com.inofarm.jogja

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.activities.*
import com.inofarm.jogja.feature.activities.domain.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** Screens 036, 096, 108, 109 and 110: Tren pengukuran. */
class BotanicalTrendTest : BotanicalScreens() {
    private var action by mutableStateOf("")
    private val gh1 = TrendHouse("gh1", "GH1", "Sweet Hami", "Musim 4", true)
    private val houses = listOf(gh1, TrendHouse("gh3", "GH3", "Yellow Hami", "Musim 4", true), TrendHouse("gh2", "GH2", "Kosong", null, false))
    private val first = LocalDate.parse("2026-12-07")
    private fun n(v: String?) = v?.let(::BigDecimal)

    private fun series(metric: TrendMetric, vararg readings: Pair<String, String>?) =
        TrendSeries(List(7) { i -> val r = readings.getOrNull(i - 3); TrendDay(first.plusDays(i.toLong()), n(r?.first), n(r?.second)) }, null, null, 0, metric)

    @Composable private fun Page(view: TrendView) = Column(Modifier.fillMaxSize().background(botanical.background)) {
        BotanicalTop("Tren pengukuran", {})
        TrendPage(view, { action = it }, { action = it.name }, { action = "$it" }, { action = it })
    }

    private val ec = TrendView(houses, gh1, TrendMetric.EC, 7, series(TrendMetric.EC, "1.3" to "1.6", "1.5" to "1.8", "1.6" to "2.0", "1.7" to "2.1"), BigDecimal("1.6") to BigDecimal("2.2"), listOf(
        TrendPair("p4", "13 Des, 08.00", "Pengelola", n("1.7"), n("2.1")), TrendPair("p3", "12 Des, 07.30", "Pekerja A", n("1.6"), n("2.0")),
        TrendPair("p2", "11 Des, 16.45", "Pengelola", n("1.5"), n("1.8")), TrendPair("p1", "10 Des, 07.45", "Pekerja A", n("1.3"), n("1.6"))))

    @Test fun withoutTarget() {
        screen("036", 852) { Page(TrendView(houses, gh1, TrendMetric.EC, 7, series(TrendMetric.EC, "1.3" to "1.6", "1.5" to "1.8"), null, ec.pairs.takeLast(2))) }
        rule.onNodeWithTag("measurement-trend-gh3").performClick(); assertEquals("gh3", action)
        rule.onNodeWithTag("measurement-trend-metric-PPM").performClick(); assertEquals("PPM", action)
        rule.onNodeWithTag("measurement-trend-days-14").performClick(); assertEquals("14", action)
        rule.onNodeWithTag("measurement-pair-p2").performScrollTo().performClick(); assertEquals("p2", action)
    }

    @Test fun withTarget() { screen("096", 852) { Page(ec) }; rule.onNodeWithText("Dalam target").assertExists(); rule.onNodeWithText("+0,4").assertExists() }
    @Test fun fullPage() { screen("108", 1213) { Page(ec) } }

    @Test fun ppm() {
        screen("109", 974) { Page(TrendView(houses, gh1, TrendMetric.PPM, 7, series(TrendMetric.PPM, null, null, "1080" to "1300", "1120" to "1380"), BigDecimal("1000") to BigDecimal("1400"), listOf(
            TrendPair("p4", "13 Des, 08.00", "Pengelola", n("1120"), n("1380")), TrendPair("p3", "12 Des, 07.30", "Pekerja A", n("1080"), n("1300"))))) }
        rule.onNodeWithText("+240").assertExists()
    }

    @Test fun empty() {
        show(852) { Page(TrendView(houses, houses[2], TrendMetric.EC, 7, series(TrendMetric.EC), null, emptyList())) }
        rule.onNodeWithText("GH2 belum ditanami").assertExists()
    }
}
