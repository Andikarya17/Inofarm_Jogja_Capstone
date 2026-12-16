package com.inofarm.jogja

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.RecordKind
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.botanical
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.expenses.*
import com.inofarm.jogja.feature.history.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BotanicalLedgerTest : BotanicalScreens() {
    private val houses = listOf(JSONObject().put("id", "gh1").put("name", "GH1"))

    @Test fun monthAndHistory() {
        val cash = JSONObject().put("from", "2026-12-01").put("payments",
            JSONObject().put("amount", "1234567890.50").put("records", 3))
        var picked = ""
        var paid = false
        screen("ledger", 852) {
            Column(Modifier.background(botanical.background).verticalScroll(rememberScrollState()).padding(16.dp)) {
                LedgerHeader(cash, true, "gh1", houses, false, true, {}, { paid = true })
                LedgerKinds(RecordKind.EXPENSE.wire) { picked = it }
            }
        }
        rule.onNodeWithTag("expense-month-total").assertTextEquals("Rp1.234.567.890,50")
        rule.onNodeWithText("3 catatan · data tersimpan").assertExists()
        rule.onNodeWithTag("expense-new").performScrollTo().performClick()
        assertTrue(paid)
        rule.onNodeWithTag("expense-history-kind-option-asset").performScrollTo().performClick()
        assertEquals(RecordKind.ASSET.wire, picked)
    }

    @Test fun noSnapshotAndCancelledPayment() {
        val body = JSONObject().put("amount", "1234567890.50").put("record_state", "cancelled").put("notes", "Pupuk")
        val record = LocalRecord("payment", RecordKind.EXPENSE.wire, "gh1", 1, null, 1, body, body, null, SyncState.ACCEPTED, null)
        var opened = false
        screen("ledger-row", 852) {
            Column(Modifier.background(botanical.background).verticalScroll(rememberScrollState()).padding(16.dp)) {
                CanopyRecordRow(record, RecordKind.EXPENSE, CultivationUiState(greenhouses = houses),
                    null, emptyMap(), true, true, ledger = true) { opened = true }
                LedgerHeader(null, false, "", houses, false, false, {}, {})
            }
        }
        rule.onNodeWithTag("expense-month-total").assertDoesNotExist()
        rule.onNodeWithTag("expense-new").assertIsNotEnabled()
        rule.onNodeWithText("Dibatalkan").assertExists()
        rule.onNodeWithText("−Rp1.234.567.890,50").assertExists()
        rule.onNodeWithTag("finance-record-payment").performClick()
        assertTrue(opened)
    }
}
