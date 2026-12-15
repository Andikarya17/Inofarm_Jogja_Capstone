package com.inofarm.jogja

import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File

class ManagerVisualTest {
    @get:Rule val rule = createComposeRule()
    private var theme by mutableStateOf(ThemeMode.LIGHT)

    private fun show(content: @Composable () -> Unit) {
        rule.setContent { InofarmTheme(FarmThemeControl(theme) { theme = it }, content) }
    }

    private fun capture(id: String, tag: String) {
        rule.waitForIdle()
        rule.onNodeWithTag(tag).assertIsDisplayed()
        if (InstrumentationRegistry.getArguments().getString("capture") != "true") return
        val image = rule.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        File(cache, "catat-$id.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun account() {
        var action = ""
        show { AccountContent("Pengelola", "pengelola@kebun-contoh.id", false, { action = "back" }, { action = "logout" }) }
        capture("050", "manager-account")
        rule.onNodeWithText("Gelap").performScrollTo().performClick()
        rule.onNodeWithText("Gelap").assertIsSelected()
        capture("050-dark", "manager-account")
        rule.onNodeWithTag("finance-logout").performScrollTo().performClick()
        assertEquals("logout", action)
        rule.onNodeWithTag("manager-back").performClick()
        assertEquals("back", action)
    }

    @Test fun expense() {
        var action = ""
        show { ExpenseShortcutSheet({ action = "close" }, { action = "supplies" }, { action = "asset" }) }
        capture("012", "expense-shortcut")
        rule.runOnIdle { theme = ThemeMode.DARK }
        capture("012-dark", "expense-shortcut")
        for (key in listOf("supplies", "asset", "close")) {
            rule.onNodeWithTag("expense-$key").performScrollTo().performClick()
            assertEquals(key, action)
        }
    }
}
