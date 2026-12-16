package com.inofarm.jogja

import com.inofarm.jogja.feature.expenses.VcBatch
import com.inofarm.jogja.feature.expenses.VcRow
import com.inofarm.jogja.feature.financehome.CostLine
import com.inofarm.jogja.feature.financehome.CostSheet
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

class VcBatchTest {
    private val gh = "10000000-0000-4000-8000-000000000001"
    private val farm = "30000000-0000-4000-8000-000000000001"
    private val sheet = CostSheet("s", null, 1, listOf(
        CostLine("20000000-0000-4000-8000-000000000001", "Sewa tanah", "FC", BigDecimal("500000"), true, 1),
        CostLine("20000000-0000-4000-8000-000000000003", "Nutrisi AB Mix", "VC", null, true, 4),
        CostLine("20000000-0000-4000-8000-000000000002", "Cocopeat/rockwool", "VC", null, true, 3),
        CostLine("20000000-0000-4000-8000-000000000004", "Biaya penyusutan", "FC", null, true, 0)), 2, farmSeasonId = farm)

    @Test fun variableCostKeepsPastAndFutureDatesThroughQueuePayload() {
        for (day in listOf("2020-01-01", "2035-12-17")) {
            val batch = VcBatch(gh, farm, listOf(VcRow(name = "Benih", amount = "25000")), day, "09:30")
            assertTrue(batch.validation().isEmpty())
            assertEquals(day + "T09:30:00+07:00", batch.drafts().single().payload().getString("paid_at"))
        }
    }

    @Test fun sheetGivesOneRowPerVcLineInSheetOrder() {
        val batch = VcBatch(gh, farm).withSheet(sheet)
        assertEquals(listOf("Cocopeat/rockwool", "Nutrisi AB Mix"), batch.rows.map { it.name })
    }

    @Test fun reloadingTheSheetKeepsTypedAmountsAndExtraRows() {
        val typed = VcBatch(gh, farm).withSheet(sheet).let { b ->
            b.copy(rows = b.rows.map { if (it.name == "Nutrisi AB Mix") it.copy(amount = "350000") else it } + VcRow(name = "Polybag", amount = "40000"))
        }
        val again = typed.withSheet(sheet)
        assertEquals("350000", again.rows.single { it.name == "Nutrisi AB Mix" }.amount)
        assertEquals("Polybag", again.rows.last().name)
    }

    @Test fun eachFilledRowBecomesOneVcSpendOnTheGreenhouse() {
        val batch = VcBatch(gh, farm, date = "2026-12-10", time = "08:00").withSheet(sheet).let { b ->
            b.copy(rows = b.rows.map { if (it.name == "Nutrisi AB Mix") it.copy(amount = "350000") else it } + VcRow(name = "Polybag", amount = "40000"))
        }
        assertTrue(batch.validation().isEmpty())
        val drafts = batch.drafts()
        assertEquals(2, drafts.size)
        assertEquals(BigDecimal("390000.00"), batch.total())
        val line = drafts[0].payload()
        assertEquals(gh, line.getString("greenhouse_id"))
        assertEquals("20000000-0000-4000-8000-000000000003", line.getString("cost_line_id"))
        assertFalse(line.has("split"))
        val other = drafts[1].payload()
        assertEquals("Polybag", other.getString("cost_line_name"))
        assertEquals("VC", other.getString("cost_class"))
        assertNotEquals(drafts[0].id, drafts[1].id)
    }

    @Test fun anEmptyFormOrABadRowIsRefused() {
        val empty = VcBatch(gh, farm, date = "2026-12-10", time = "08:00").withSheet(sheet)
        assertTrue("rows" in empty.validation())
        val bad = empty.copy(rows = empty.rows + VcRow(key = "x", name = "", amount = "0"))
        assertTrue("amount:x" in bad.validation())
        assertTrue("name:x" in bad.validation())
        assertTrue("greenhouse" in bad.copy(greenhouseId = "").validation())
    }
}
