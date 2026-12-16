package com.inofarm.jogja

import androidx.compose.ui.test.*
import com.inofarm.jogja.core.design.WorkerBotanicalTheme
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.context.NutritionRunReview
import com.inofarm.jogja.feature.context.WorkerCorrectionsScreen
import org.junit.Test

class BotanicalWorkerTest : BotanicalScreens() {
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
