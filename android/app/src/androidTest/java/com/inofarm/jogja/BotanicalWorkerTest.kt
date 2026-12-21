package com.inofarm.jogja

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.WorkerBotanicalTheme
import com.inofarm.jogja.core.design.botanical
import com.inofarm.jogja.core.sync.ContextCheck
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.context.NutritionRunReview
import com.inofarm.jogja.feature.context.WorkerCorrectionsScreen
import com.inofarm.jogja.feature.context.WorkerGreenhouseList
import com.inofarm.jogja.feature.context.WorkerHomeGreeting
import com.inofarm.jogja.feature.context.WorkerHomeState
import org.json.JSONObject
import org.junit.Test
import java.time.ZonedDateTime

class BotanicalWorkerTest : BotanicalScreens() {
    @Test fun loadingGreenhousesUseBotanicalPlaceholder() {
        val data = CultivationUiState(check = ContextCheck.CHECKED, greenhouses =
            listOf(JSONObject().put("id", "greenhouse-test").put("name", "Greenhouse sintetis")))
        show(852) {
            WorkerBotanicalTheme(true) {
                Column(Modifier.fillMaxSize().background(botanical.background)) {
                    WorkerHomeGreeting("Pekerja sintetis", ZonedDateTime.parse("2026-12-20T09:00:00+07:00[Asia/Jakarta]"),
                        0, queueReady = false, queueFailed = false, onQueue = {})
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        WorkerGreenhouseList(WorkerHomeState(null, false), data, onSync = {}) {}
                    }
                }
            }
        }
        rule.waitUntil(6_000) { rule.onAllNodesWithText("Memuat data perangkat…").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Memuat data perangkat…").assertIsDisplayed()
        shoot("pekerja-006")
    }

    @Test fun emptyCorrectionsKeepTheirExplanation() {
        show(852) {
            WorkerBotanicalTheme(true) { WorkerCorrectionsScreen(emptyList(), CultivationUiState()) {} }
        }
        rule.onNodeWithTag("worker-corrections-list").assertIsDisplayed()
        rule.onNodeWithText("Tidak ada catatan yang perlu diperbaiki.").assertIsDisplayed()
        shoot("pekerja-koreksi-kosong")
    }

    @Test fun skippedGreenhouseDoesNotEnableSendingAnEmptyRun() {
        show(852) {
            WorkerBotanicalTheme(true) {
                NutritionRunReview(emptyList(), listOf("Greenhouse uji"), emptyList(), false, {}, {})
            }
        }
        rule.onNodeWithText("Greenhouse uji dilewati.").assertIsDisplayed()
        rule.onNodeWithTag("nutrition-run-exit").assertIsEnabled()
        rule.onNodeWithTag("nutrition-run-send").assertIsNotEnabled()
        shoot("pekerja-nutrisi-dilewati")
    }
}
