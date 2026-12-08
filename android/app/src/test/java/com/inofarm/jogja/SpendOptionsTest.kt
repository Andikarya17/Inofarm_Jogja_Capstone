package com.inofarm.jogja

import com.inofarm.jogja.feature.expenses.EligibleGh
import com.inofarm.jogja.feature.expenses.SpendOptions
import com.inofarm.jogja.feature.financehome.CostLine
import com.inofarm.jogja.feature.financehome.CostSheet
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

class SpendOptionsTest {
    private fun sheet() = CostSheet("s", null, 1, listOf(
        CostLine("l3", "Tenaga kerja", "FC", null, true, 3), CostLine("l1", "Biaya penyusutan", "FC", null, true, 1),
        CostLine("l2", "Sewa tanah", "FC", null, true, 2)), 2)

    @Test fun shares_give_leftover_to_last() {
        val shares = SpendOptions.shares(BigDecimal("100000.00"), listOf("a", "b", "c"))
        assertEquals(listOf("33333.33", "33333.33", "33333.34"), shares.values.map { it.toPlainString() })
        assertEquals(BigDecimal("100000.00"), shares.values.reduce(BigDecimal::add))
    }

    @Test fun depreciation_line_is_not_offered() {
        val lines = SpendOptions.lines(sheet())
        assertEquals(listOf("Sewa tanah", "Tenaga kerja"), lines.map { it.name })
    }

    @Test fun can_pick_all_needs_two_in_that_season() {
        val eligible = listOf(EligibleGh("a", "A", "f1"), EligibleGh("b", "B", "f1"), EligibleGh("c", "C", "f2"))
        assertTrue(SpendOptions.canPickAll(eligible, "f1"))
        assertFalse(SpendOptions.canPickAll(eligible, "f2"))
    }
}
