package com.inofarm.jogja

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import org.junit.Rule
import org.junit.Test

/** Simpan with problems shows the topmost one, also when it was already marked while typing. */
class BotanicalFormErrorTest {
    @get:Rule val rule = createComposeRule()

    @Test fun savingShowsTheTopmostProblemEveryTime() {
        var errors by mutableStateOf(mapOf("top" to "EC di luar kewajaran."))
        rule.setContent { InofarmTheme { BotanicalTheme {
            BotanicalForm("Uji", 1, false, {}, { errors = errors + ("low" to "Isi nama bahan.") }, "uji", errors = errors) {
                BotanicalField("EC", "25", {}, "top", error = errors["top"])
                Spacer(Modifier.height(1600.dp))
                BotanicalField("Bahan", "", {}, "low", error = errors["low"])
            }
        } } }
        repeat(2) {
            rule.mainClock.advanceTimeBy(1_000); Thread.sleep(700)
            rule.onNodeWithTag("low").performScrollTo()
            rule.onNodeWithTag("top").assertIsNotDisplayed()
            rule.onNodeWithTag("finance-review").performClick()
            rule.waitForIdle()
            rule.onNodeWithTag("top").assertIsDisplayed()
        }
    }

    @Test fun serverRefusalIsBroughtIntoView() {
        var message by mutableStateOf<String?>(null)
        rule.setContent { InofarmTheme { BotanicalTheme {
            BotanicalForm("Uji", 1, false, {}, {}, "uji", message = message) {
                Spacer(Modifier.height(1600.dp))
                BotanicalField("Bahan", "Pupuk", {}, "low")
            }
        } } }
        rule.onNodeWithTag("low").performScrollTo()
        rule.runOnIdle { message = "Belum tersimpan: ditolak server." }
        rule.waitForIdle()
        rule.onNodeWithText("Belum tersimpan: ditolak server.").assertIsDisplayed()
    }
}
