package com.inofarm.jogja

import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.farmseason.FarmSeason
import com.inofarm.jogja.feature.financehome.FinanceDeviceData
import com.inofarm.jogja.feature.history.HistoryKind
import com.inofarm.jogja.feature.history.HistoryPick
import com.inofarm.jogja.feature.history.HistoryQuery
import com.inofarm.jogja.feature.history.VcHistory
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** Rows shaped as the server sends them: asset_purchase is 1 or 0, and an asset payment names no farm season. */
class FinanceDeviceDataTest {
    private fun json(text: String) = JSONObject(text)
    private fun payment(id: String, gh: String, amount: String, at: String, asset: Boolean) = json("""{"id":"$id","greenhouse_id":"$gh","amount":"$amount","paid_at":"$at","record_state":"active",
        "asset_purchase":${if (asset) 1 else 0},"cost_class":${if (asset) "null" else "\"VC\""},"cost_line_name":${if (asset) "null" else "\"Nutrisi AB Mix\""},"farm_season_id":${if (asset) "null" else "\"m4\""}}""")
    private fun asset(expense: String, gh: String, cost: String, residual: String, start: String) =
        json("""{"id":"a-$expense","name":"Pompa $expense","expense_id":"$expense","greenhouse_id":"$gh","cost":"$cost","residual":"$residual","life_years":2,"in_service_date":"$start","record_state":"active"}""")
    private fun member(id: String, farm: String, gh: String, start: String) = json("""{"id":"$id","farm_season_id":"$farm","greenhouse_id":"$gh","start_date":"$start"}""")

    private val context = CultivationUiState(
        greenhouses = listOf(json("""{"id":"gh1","name":"GH1"}"""), json("""{"id":"gh9","name":"GH9"}""")),
        seasons = listOf(member("s2", "m2", "gh1", "2026-10-01"), member("s4", "m4", "gh1", "2026-12-11")),
        expenses = listOf(payment("e1", "gh1", "125000.00", "2026-12-12T03:00:00Z", false), payment("now", "gh1", "1200000.00", "2026-12-12T03:00:00Z", true),
            payment("old", "gh1", "1000000.00", "2026-11-01T03:00:00Z", true), payment("other", "gh9", "500000.00", "2026-12-12T03:00:00Z", true)),
        assets = listOf(asset("now", "gh1", "1200000.00", "0.00", "2026-12-12"), asset("old", "gh1", "1000000.00", "200000.00", "2026-11-01"), asset("other", "gh9", "500000.00", "0.00", "2026-12-12")))

    @Test fun assetsPaidDuringTheSeasonByItsGreenhousesAreListed() {
        val running = FinanceDeviceData.paid(context, "m4")
        assertEquals(listOf("Belanja bahan GH1" to BigDecimal("125000.00"), "Beli aset GH1" to BigDecimal("1200000.00")), running.map { it.title to it.amount })
        assertEquals("12 Des · nutrisi AB Mix", running.first().note)
        // A closed season stops at its closing day, as the server's report does.
        assertEquals(listOf(BigDecimal("1000000.00")), FinanceDeviceData.paid(context, "m2", closedAt = "2026-12-11T03:00:00Z").map { it.amount })
    }

    @Test fun assetBoughtAfterTheClosingOnTheSameDayBelongsToTheNextSeason() {
        val late = payment("late", "gh1", "700000.00", "2026-12-11T09:00:00Z", true).put("created_at", "2026-12-11T09:00:00.000000Z")
        val more = context.copy(expenses = context.expenses + late, assets = context.assets + asset("late", "gh1", "700000.00", "0.00", "2026-12-11"))
        assertEquals(listOf(BigDecimal("1000000.00")), FinanceDeviceData.paid(more, "m2", closedAt = "2026-12-11T03:00:00Z").map { it.amount })
        assertEquals(BigDecimal("1900000.00"), FinanceDeviceData.paid(more, "m4").single { it.asset }.amount)
    }

    @Test fun residualValueIsNotDepreciated() {
        val farm = FarmSeason("m2", "Musim 2", LocalDate.parse("2026-10-01"), null, true, null, null, 1, emptyList(), BigDecimal.ZERO)
        val rows = FinanceDeviceData.depreciation(context, emptyList(), listOf(farm), LocalDate.parse("2026-12-16")).assets
        assertEquals(BigDecimal("100000.00"), rows.single { it.name == "Pompa old" }.perSeason)
    }

    @Test fun assetPaymentIsNotSpendingInRiwayat() {
        fun record(body: JSONObject) = LocalRecord(body.getString("id"), "expense", "gh1", 1, 1, 1, body, body, null, SyncState.ACCEPTED, null)
        val asset = record(context.expenses[1].put("cost_class", "VC"))
        assertFalse(VcHistory.counts(asset, null))
        assertFalse(HistoryQuery.keeps(HistoryKind.Cost, HistoryPick(), null, context.seasons, asset, emptyMap()))
    }
}
