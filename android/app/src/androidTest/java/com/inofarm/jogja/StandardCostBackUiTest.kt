package com.inofarm.jogja

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.network.FinanceApi
import com.inofarm.jogja.core.session.*
import com.inofarm.jogja.feature.financehome.FinanceHomeRepository
import com.inofarm.jogja.feature.financehome.StandardCostScreen
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.time.Instant
import java.util.UUID

/**
 * QA alur penuh 10 Dec 2026: Biaya standar asks "Buang isian ini?" before Kembali throws typed amounts away (P1-1), and a
 * sheet copied from another farm season says so (P1-2). Fixture server for season-cost-sheets only.
 */
class StandardCostBackUiTest {
    @get:Rule val rule = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "finance-test-standard-cost-${UUID.randomUUID()}"
    private lateinit var vault: FinanceSessionVault
    private lateinit var session: FinanceSession
    private val calls = java.util.Collections.synchronizedList(mutableListOf<String>())
    private val farm = "f0000000-0000-4000-8000-000000000009"
    private val names = listOf("Biaya penyusutan" to "FC", "Sewa tanah" to "FC", "Tenaga kerja" to "FC", "Cocopeat/rockwool" to "VC",
        "Nutrisi AB Mix" to "VC", "Nutrisi tambahan dan pestisida" to "VC", "Benih" to "VC")
    private fun lineId(index: Int) = "c1000000-0000-4000-8000-00000000000$index"

    @Before fun setup() {
        vault = FinanceSessionVault(context, FixtureCipher(), "$name-session")
        session = FinanceSession(AccountScope("http://fixture.invalid/api/v2/", UUID.randomUUID().toString()), "synthetic-token",
            Instant.now().plusSeconds(3600).toString(), "Pengelola", UserRole.MANAGER)
        vault.save(vault.generation, session)
    }
    @After fun cleanup() { context.getSharedPreferences("$name-session", 0).edit().clear().commit() }

    private fun sheet(copied: Boolean) = JSONObject().put("id", "c0000000-0000-4000-8000-000000000009").put("sequence", JSONObject.NULL).put("version", 1)
        .put("farm_season_id", farm).put("farm_season_name", "Musim Uji Alur").put("greenhouse_count", 2).put("locked", false)
        .put("closed_greenhouse_names", JSONArray()).put("open_greenhouse_names", JSONArray(listOf("UJI A", "UJI B")))
        .put("lines", JSONArray(names.mapIndexed { index, (line, costClass) -> JSONObject().put("id", lineId(index)).put("name", line)
            .put("cost_class", costClass).put("amount", "${(index + 1) * 100000}.00").put("is_required", true).put("sort_order", index) }))
        .apply { if (copied) put("copied_from", JSONObject().put("farm_season_id", "f0000000-0000-4000-8000-000000000001").put("name", "Musim 1")) }

    private fun show(copied: Boolean, onBack: () -> Unit) {
        val api = object : FinanceApi {
            override fun validateBase(base: String) = base
            override suspend fun request(base: String, token: String?, path: String, method: String, body: JSONObject?, query: Map<String, String>): JSONObject {
                calls += "$method $path"
                return JSONObject().put("data", JSONArray().put(sheet(copied)))
            }
        }
        rule.setContent { com.inofarm.jogja.core.design.InofarmTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.padding(horizontal = 16.dp)) { StandardCostScreen(session, vault.generation, FinanceHomeRepository(vault, api), farm, onBack) }
        } } }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("cost-edit").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun shot(file: String) {
        rule.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        java.io.File(context.getExternalFilesDir(null), "$file.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun backWithoutChangesLeavesAtOnce() {
        var closed = 0
        show(copied = false) { closed++ }
        rule.onAllNodesWithTag("cost-copied-from").assertCountEquals(0)
        Espresso.pressBack()
        rule.waitForIdle()
        assertEquals(1, closed)
        rule.onAllNodesWithText("Buang isian ini?").assertCountEquals(0)
    }

    @Test fun backAfterTypingAsksFirstAndKeepsTheSheet() {
        var closed = 0
        show(copied = true) { closed++ }
        rule.onNodeWithTag("cost-copied-from").assertExists()
        rule.onNodeWithText("Disalin dari Musim 1. Periksa angkanya sebelum dipakai.").assertIsDisplayed()
        shot("standard-cost-copied")
        rule.onNodeWithTag("cost-edit").performClick()
        rule.onNodeWithTag("cost-line-${lineId(1)}").performTextReplacement("300000")
        Espresso.closeSoftKeyboard()

        // System Back: the dialog, and "Lanjut mengisi" keeps the typed amount.
        Espresso.pressBack()
        rule.onNodeWithText("Buang isian ini?").assertIsDisplayed()
        shot("standard-cost-discard")
        rule.onNodeWithTag("entry-discard-keep").performClick()
        rule.onAllNodesWithText("Buang isian ini?").assertCountEquals(0)
        assertEquals(0, closed)
        rule.onNodeWithTag("cost-line-${lineId(1)}").assertTextContains("300", substring = true)

        // The chevron asks the same; Buang leaves without saving.
        rule.onNodeWithTag("cost-close").performClick()
        rule.onNodeWithTag("entry-discard-confirm").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("cost-page").assertExists()
        assertEquals("Buang kembali ke halaman Biaya standar", 0, closed)
        assertTrue(calls.none { it.startsWith("PATCH") })
    }

    @Test fun batalAfterTypingAsksFirst() {
        var closed = 0
        show(copied = false) { closed++ }
        rule.onNodeWithTag("cost-edit").performClick()
        rule.onNodeWithTag("cost-line-${lineId(2)}").performScrollTo().performTextReplacement("")
        Espresso.closeSoftKeyboard()
        rule.onNodeWithTag("cost-cancel").performClick()
        rule.onNodeWithText("Buang isian ini?").assertIsDisplayed()
        rule.onNodeWithTag("entry-discard-confirm").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("cost-page").assertExists()
        assertEquals(0, closed)
    }
}
