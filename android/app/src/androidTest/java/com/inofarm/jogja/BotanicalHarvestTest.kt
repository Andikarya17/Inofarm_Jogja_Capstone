package com.inofarm.jogja

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import com.inofarm.jogja.feature.harvest.*
import com.inofarm.jogja.feature.harvest.domain.*
import org.junit.Assert.assertEquals
import org.junit.Test

/** Screens 020, 074 and 131: Catat panen for the manager. */
class BotanicalHarvestTest : BotanicalScreens() {
    private val a = "11111111-1111-4111-8111-111111111111"
    private val b = "22222222-2222-4222-8222-222222222222"
    private var draft by mutableStateOf(blank())
    private var errors by mutableStateOf(emptyMap<String, String>())

    private fun blank() = HarvestDraft(greenhouseId = a, groupId = a, date = "2026-12-13", time = HarvestDraft.NOON,
        companion = HarvestDraft(greenhouseId = a, groupId = b, time = HarvestDraft.NOON, requireQuality = true)).qualityLines()
    private fun HarvestDraft.fill(good: String, bad: String, count: String = "") = copy(items = items.map {
        if (it.quality == HarvestQuality.SALEABLE) it.copy(weightKg = good, fruitCount = count) else it.copy(weightKg = bad) })

    @Composable private fun Form(house: String, names: Pair<String, String?>, detail: String) = BotanicalHarvestContent(draft, errors, null, false, house,
        detail, names, {}, { errors = draft.validation(false) + harvestLimits(draft) }, { change -> draft = change(draft) })

    @Test fun empty() {
        screen("020", 852) { Form("GH1", "Sweet Hami" to "Golden Aroma (uji)", "Musim 4 · stok saat ini 0 kg") }
        rule.onNodeWithTag("harvest-review").performClick()
        rule.onNodeWithTag("form-problems").assertExists()
        rule.onNodeWithTag("harvest-weight-0").performScrollTo().performTextInput("12.5")
        rule.onNodeWithTag("harvest-second").performScrollTo().performClick()
        rule.onNodeWithTag("harvest-v2-weight-1").performScrollTo().performTextInput("1")
        assertEquals("12,5", draft.items.first().weightKg)
        assertEquals("1", draft.companion!!.items.last().weightKg)
        rule.onNodeWithText("Total panen GH1: 13,5 kg").assertExists()
    }

    @Test fun two() {
        draft = blank().let { it.copy(companion = it.companion!!.fill("5", "1")) }.fill("12", "2", "11")
        screen("074", 1254) { Form("GH1", "Sweet Hami" to "Golden Aroma (uji)", "Musim 4 · stok saat ini 0 kg") }
    }

    @Test fun otherHouse() {
        draft = blank().let { it.copy(companion = it.companion!!.fill("6", "0,5")) }.fill("12", "1,5")
        screen("131", 1235) { Form("GH2", "Sweet Hami" to "Golden Aroma", "Musim 5 · stok saat ini 0 kg") }
    }

    @Test fun review() {
        var action = ""
        draft = blank().fill("12", "1,5")
        screen("020r", 852) { BotanicalHarvestReview(draft, "GH1", "Musim 4 · stok saat ini 0 kg", "Sweet Hami" to "Golden Aroma (uji)", false,
            { action = "edit" }, { action = "save" }) { it.quality!!.label } }
        rule.onNodeWithText("Layak 12 kg · Cacat 1,5 kg").assertExists()
        rule.onNodeWithTag("harvest-queue").performClick()
        assertEquals("save", action)
    }
}
