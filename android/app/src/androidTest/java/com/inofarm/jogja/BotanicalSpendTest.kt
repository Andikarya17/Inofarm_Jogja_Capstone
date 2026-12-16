package com.inofarm.jogja

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import com.inofarm.jogja.core.design.BotanicalDialogOverlay
import com.inofarm.jogja.feature.DISCARD_TEXT
import com.inofarm.jogja.feature.DISCARD_TITLE
import com.inofarm.jogja.feature.expenses.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Screens 018, 021 and 022: Belanja bahan and the discard question over it. */
class BotanicalSpendTest : BotanicalScreens() {
    private val gh1 = "11111111-1111-4111-8111-111111111111"
    private val gh3 = "33333333-3333-4333-8333-333333333333"
    private val season = "44444444-4444-4444-8444-444444444444"
    private val both = listOf(EligibleGh(gh1, "GH1", season), EligibleGh(gh3, "GH3", season))
    private val houses = listOf(HouseChoice(gh1, "GH1", "Sweet Hami"), HouseChoice(gh3, "GH3", "Yellow Hami"), HouseChoice(ALL_HOUSES, "Semua GH", "dibagi rata"))
    private var batch by mutableStateOf(VcBatch(gh1, season, listOf("Benih", "Cocopeat atau rockwool", "Nutrisi AB Mix", "Nutrisi tambahan dan pestisida")
        .mapIndexed { i, name -> VcRow("r$i", "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa$i", name) }, "2026-12-13", "09:15"))
    private var errors by mutableStateOf(emptyMap<String, String>())

    @Composable private fun Form() = BotanicalSpendContent(batch, errors, null, false, houses, "Musim 4", false, null, false, SpendActions(
        { id -> batch = if (id == ALL_HOUSES) batch.copy(split = both) else batch.copy(split = emptyList(), greenhouseId = id) },
        { batch = batch.copy(rows = it) }, {}, {}, {}, { errors = batch.validation() }))

    @Test fun form() {
        screen("021", 852) { Form() }
        rule.onNodeWithTag("vc-review").performClick()
        rule.onNodeWithText("Isi nominal paling sedikit satu baris.").assertExists()
        rule.onNodeWithTag("vc-amount-0").performScrollTo().performTextInput("150000")
        rule.onNodeWithTag("vc-gh-option-all").performScrollTo().performClick()
        assertEquals("150000", batch.rows.first().amount)
        // One payment split over both greenhouses, sent with its own id for each.
        val draft = batch.drafts().single()
        assertTrue(draft.allGreenhouses)
        assertEquals(setOf(gh1, gh3), draft.splitIds.keys)
        assertTrue(draft.validation().toString(), draft.validation().isEmpty())
    }

    @Test fun review() {
        batch = batch.copy(rows = batch.rows.mapIndexed { i, row -> if (i == 0) row.copy(amount = "150000") else row })
        screen("022", 852) { BotanicalSpendReview(batch, "GH1 · Sweet Hami", false, null, {}, {}) }
    }

    @Test fun discard() {
        batch = batch.copy(rows = batch.rows.mapIndexed { i, row -> if (i == 0) row.copy(amount = "150000") else row })
        var action = ""
        screen("018", 852) { Box { Form(); BotanicalDialogOverlay(DISCARD_TITLE, DISCARD_TEXT, "Buang", "Lanjut mengisi", { action = "drop" }, { action = "keep" }) } }
        rule.onNodeWithTag("dialog-dismiss").performClick()
        assertEquals("keep", action)
    }
}
