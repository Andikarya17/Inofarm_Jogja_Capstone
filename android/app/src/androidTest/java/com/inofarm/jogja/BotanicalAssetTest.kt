package com.inofarm.jogja

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import com.inofarm.jogja.feature.assets.*
import com.inofarm.jogja.feature.expenses.ALL_HOUSES
import com.inofarm.jogja.feature.expenses.HouseChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Screens 023 and 024: Beli aset, one or several at once. */
class BotanicalAssetTest : BotanicalScreens() {
    private val gh1 = "11111111-1111-4111-8111-111111111111"
    private val gh3 = "33333333-3333-4333-8333-333333333333"
    private val both = listOf(gh1 to "GH1", gh3 to "GH3")
    private val houses = listOf(HouseChoice(gh1, "GH1", "Sweet Hami"), HouseChoice(gh3, "GH3", "Yellow Hami"), HouseChoice(ALL_HOUSES, "Semua GH", "GH1, GH3"))
    private fun blank() = AssetBuyDraft(greenhouseId = gh1, date = "2026-12-13", time = "09:15", residual = "0")
    private var items by mutableStateOf(listOf(AssetBuyOptions.pickAll(blank(), both)))
    private var errors by mutableStateOf(emptyMap<String, String>())

    @Composable private fun Form() = BotanicalAssetsContent(items, errors, null, false, houses, false, {}, { errors = assetErrors(items) }, { draft, house ->
        items = items.map { if (it.id != draft) it else if (house == ALL_HOUSES) AssetBuyOptions.pickAll(it, both) else AssetBuyOptions.pickGreenhouse(it, house) }
    }) { change -> items = change(items) }

    @Test fun one() {
        screen("023", 852) { Form() }
        rule.onNodeWithTag("asset-buy-review").performClick()
        rule.onNodeWithText("Isi 1 sampai 100 tahun.").assertExists()
        rule.onNodeWithTag("asset-buy-name").performScrollTo().performTextInput("Pompa air 1 HP")
        rule.onNodeWithTag("asset-buy-cost").performScrollTo().performTextInput("1800000")
        rule.onNodeWithTag("asset-buy-life").performScrollTo().performTextInput("5")
        rule.onNodeWithText("Penyusutan Rp90.000 per musim.").assertExists()
        rule.onNodeWithTag("asset-buy-review").performClick()
        assertTrue(errors.toString(), errors.isEmpty())
        rule.onNodeWithTag("asset-buy-add").performScrollTo().performClick()
        assertEquals(2, items.size)
        rule.onNodeWithTag("asset-buy-remove").performScrollTo().performClick()
        assertEquals(1, items.size)
    }

    @Test fun many() {
        items = listOf(blank().copy(name = "Pompa air 1 HP", cost = "1800000", lifeYears = "5", date = "2026-12-12"),
            AssetBuyOptions.pickAll(blank().copy(name = "Selang irigasi 50 m", cost = "650000", lifeYears = "3"), both))
        screen("024", 1579) { Form() }
        rule.onNodeWithText("Penyusutan Rp54.167 per musim.").assertExists()
    }

    @Test fun review() {
        items = listOf(blank().copy(name = "Pompa air 1 HP", cost = "1800000", lifeYears = "5", date = "2026-12-12"))
        screen("024r", 852) { BotanicalAssetsReview(items, { "GH1" }, false, null, {}, {}) }
        rule.onNodeWithText("Pompa air 1 HP · Rp1.800.000 · 5 tahun · GH1 · dibeli 12 Des").assertExists()
    }
}
