package com.inofarm.jogja

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.inofarm.jogja.feature.managerhome.*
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

    private fun home(id: String, pending: Int = 0, body: @Composable () -> Unit) {
        var action = ""
        show {
            Column(Modifier.fillMaxSize().background(botanical.background).testTag("home")) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    BotanicalGreeting("Pengelola", java.time.ZonedDateTime.parse("2026-12-13T08:00:00+07:00"), pending, false,
                        { action = "profile" }, { action = "queue" })
                    body()
                }
                ManagerNavigation(0, { action = "tab-$it" }, { action = "record" }, true)
            }
        }
        capture(id, "home")
        rule.onNodeWithTag("theme-toggle").performClick()
        capture("$id-dark", "home")
        rule.onNodeWithTag("finance-account").performClick()
        assertEquals("profile", action)
        rule.onNodeWithTag("finance-tab-2").performClick()
        assertEquals("tab-2", action)
        rule.onNodeWithTag("finance-record-fab").performClick()
        assertEquals("record", action)
        if (pending > 0) {
            rule.onNodeWithTag("finance-unsent").performClick()
            assertEquals("queue", action)
        }
    }

    @Test fun homeLoading() = home("006") { HomeLoading() }

    private fun exampleTasks() = listOf(
        HomeTask("GH1 belum diukur hari ini", "Sweet Hami · Musim 4 · terakhir 11 Des", "Catat pengukuran", BotanicalIcon.Drop) {},
        HomeTask("2 catatan pekerja menunggu", "Kegiatan GH1, dikirim kemarin", "Cek", BotanicalIcon.Cek) {},
        HomeTask("GH2 belum mulai semai", "Masukkan ke musim lalu mulai semai", "Mulai", BotanicalIcon.Gh) {},
    )
    @Test fun homeError() {
        var retried = false
        home("007") {
            HomeFailure("Gagal memuat data terbaru. Yang tampil adalah data tersimpan 12 Des, 23.10.") { retried = true }
            BotanicalShortcuts({}, {}, {}, {})
            HomeTasks(exampleTasks())
        }
        rule.onNodeWithTag("home-retry").performScrollTo().performClick()
        assertEquals(true, retried)
    }

    @Test fun homePending() = home("008", 2) {
        BotanicalShortcuts({}, {}, {}, {})
        HomeTasks(exampleTasks())
    }
}
