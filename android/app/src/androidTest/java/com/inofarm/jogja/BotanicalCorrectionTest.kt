package com.inofarm.jogja

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import com.inofarm.jogja.core.contracts.RecordKind
import com.inofarm.jogja.feature.assets.*
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.expenses.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class BotanicalCorrectionTest : BotanicalScreens() {
    private val gh = UUID.randomUUID().toString()
    private val source = UUID.randomUUID().toString()
    private val season = UUID.randomUUID().toString()
    private val context = CultivationUiState(
        greenhouses = listOf(JSONObject().put("id", gh).put("name", "GH1")),
        seasons = listOf(JSONObject().put("id", season).put("name", "Musim 2").put("greenhouse_id", gh).put("status", "open")),
        expenseCategories = listOf(JSONObject().put("id", source).put("greenhouse_id", gh).put("name", "Bahan")),
        assets = listOf(JSONObject().put("id", source).put("name", "Pompa").put("greenhouse_id", gh)
            .put("record_state", "active").put("cost", "3600000").put("residual", "0").put("life_years", 3).put("in_service_date", "2026-01-01"))
    )

    @Test fun paymentReviewAndRefusal() {
        var draft by mutableStateOf(FinancialDraft(kind = RecordKind.EXPENSE, greenhouseId = gh, categoryId = source,
            paymentKind = "operating", baseVersion = 1, lockedParents = true))
        var reviewing by mutableStateOf(false)
        var message by mutableStateOf<String?>(null)
        show(852) {
            if (reviewing) FinancialReview(draft, context, false, { reviewing = false }, { message = "Pembayaran ditolak." }, message)
            else FinancialEditor(FinancialEntryState(draft), context, "Catatan (opsional)", { draft = it(draft) }, {}, { reviewing = true })
        }
        shoot("payment-edit")
        rule.onNodeWithTag("expense-amount").performScrollTo().performTextReplacement("1234567890,50")
        rule.onNodeWithTag("expense-queue").assertDoesNotExist()
        rule.onNodeWithTag("expense-review").performClick()
        shoot("payment-summary")
        rule.onNodeWithText("Rp1.234.567.890,50").assertExists()
        rule.onNodeWithTag("expense-back").performClick()
        assertEquals("1234567890,50", draft.amount)
        rule.onNodeWithTag("expense-review").performClick()
        rule.onNodeWithTag("expense-queue").performClick()
        rule.onNodeWithText("Pembayaran ditolak.").assertIsDisplayed()
    }

    @Test fun allocationTopError() {
        val draft = FinancialDraft(kind = RecordKind.COST_ALLOCATION, greenhouseId = gh, expenseId = source,
            seasonId = season, lockedParents = true, baseVersion = 1)
        var state by mutableStateOf(FinancialEntryState(draft))
        show(852) {
            FinancialEditor(state, context, "Catatan (opsional)", {}, {}, { state = state.copy(errors = draft.validation(false)) })
        }
        rule.onNodeWithTag("allocation-source").assertDoesNotExist()
        rule.onNodeWithTag("expense-reason").performScrollTo()
        rule.onNodeWithTag("expense-review").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("expense-amount").assertIsDisplayed()
        shoot("allocation-error")
    }

    @Test fun assetReview() {
        var draft by mutableStateOf(AssetDraft(greenhouseId = gh, kind = AssetKind.ASSET, expenseId = source,
            name = "Pompa", cost = "3600000", residual = "0", lifeYears = "3", inServiceDate = "2026-01-01",
            basis = "Irigasi", baseVersion = 2, lockedParents = true))
        var reviewing by mutableStateOf(false)
        var queued = false
        show(852) {
            if (reviewing) AssetReview(draft, context, false, { reviewing = false }, { queued = true })
            else AssetEditor(AssetEntryState(draft), context, "Catatan (opsional)", { draft = it(draft) }, {}, { reviewing = true })
        }
        rule.onNodeWithTag("asset-expense").assertDoesNotExist()
        rule.onNodeWithTag("asset-name").performTextReplacement("Pompa air")
        shoot("asset-edit")
        rule.onNodeWithTag("asset-review").performClick()
        assertFalse(queued)
        rule.onNodeWithText("Pompa air").assertExists()
        shoot("asset-summary")
        rule.onNodeWithTag("asset-queue").performClick()
        assertTrue(queued)
    }

    @Test fun depreciationBudgetAndPeriod() {
        val draft = AssetDraft(greenhouseId = gh, kind = AssetKind.ALLOCATION, assetId = source, seasonId = season,
            usageYear = "1", periodStart = "2026-01-01", periodEnd = "2026-04-01", usageReference = UUID.randomUUID().toString(),
            amount = "300000", basis = "Irigasi", baseVersion = 1, lockedParents = true)
        show(852) { AssetEditor(AssetEntryState(draft), context, "Catatan (opsional)", {}, {}, {}) }
        rule.onNodeWithTag("asset-period-start").assertDoesNotExist()
        rule.onNodeWithTag("asset-budget").performScrollTo()
        rule.onNodeWithText("Rp1.200.000").assertIsDisplayed()
        shoot("depreciation")
    }
}
