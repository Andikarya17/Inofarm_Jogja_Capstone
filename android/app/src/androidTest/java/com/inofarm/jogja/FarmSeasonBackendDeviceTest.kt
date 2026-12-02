package com.inofarm.jogja

import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Musim kebun (Fase 3 Android) against the real Laravel API on guarded MySQL inofarm_test, never a fixture server.
 * Run only with `-e devicePhase farm-season -e farmSeasonFixture <base64 manifest>` from
 * `scripts/farm-season-device-fixture.php create`; the host then runs `verify` and `cleanup` on the database.
 * Each step is written to files/evidence/farm-season-proof.json as it passes, so a failure shows where the flow stopped.
 */
class FarmSeasonBackendDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val proof = JSONObject()

    @Test fun managerRunsAFarmSeasonThroughTheApp() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("devicePhase") == "farm-season")
        val fixture = JSONObject(android.util.Base64.decode(requireNotNull(args.getString("farmSeasonFixture")),
            android.util.Base64.NO_WRAP).toString(Charsets.UTF_8))
        assertEquals("inofarm_test", fixture.getString("database"))
        val gh = fixture.getJSONArray("greenhouse_ids").let { ids -> (0 until ids.length()).map { ids.getString(it) } }
        val name = fixture.getString("season_name")
        try {
            login(fixture)
            step("1-login") { proof.put("manager", fixture.getString("manager_email").substringBefore('@')) }

            // Buat musim with greenhouses A and B.
            step("2-buat-musim") {
                scrollHome("farm-season-create")
                rule.onAllNodesWithTag("farm-season-create").onFirst().performClick()
                type("farm-season-name", name)
                capture("fs-real-create-step1")
                readyNode("farm-season-next").performClick()
                readyNode("farm-season-gh-${gh[0]}").performScrollTo().performClick()
                readyNode("farm-season-gh-${gh[1]}").performScrollTo().performClick()
                capture("fs-real-create-step2")
                readyNode("farm-season-save").performClick()
                rule.waitUntil(30_000) { rule.onAllNodesWithTag("farm-season-page").fetchSemanticsNodes().isNotEmpty() }
                rule.waitUntil(30_000) { rule.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }
                capture("fs-real-page-new")
            }
            val seasonId = season(name).getString("id")
            assertEquals(setOf(gh[0], gh[1]), members(season(name)))
            proof.put("season_id", seasonId)

            // Back returns to the Beranda, where the card shows both greenhouses and C waits outside.
            step("3-beranda-kartu") {
                Espresso.pressBack()
                scrollHome("farm-season-card-$seasonId")
                rule.onNodeWithTag("farm-season-member-${gh[0]}").assertExists()
                rule.onNodeWithTag("farm-season-member-${gh[1]}").assertExists()
                scrollHome("farm-season-outside-${gh[2]}")
                scrollHome("farm-season-card-$seasonId")
                capture("fs-real-beranda-card")
            }

            // Mulai semai GH A from its row: the wizard plants inside the season.
            step("4-mulai-semai-gh-a") {
                scrollHome("farm-season-member-${gh[0]}")
                rule.onNode(hasText("Mulai semai") and hasAnyAncestor(hasTestTag("farm-season-member-${gh[0]}"))).performClick()
                readyNode("wizard-season")
                capture("fs-real-mulai-semai")
                type("wizard-variety-0", "Golden")
                type("wizard-population-0", "250")
                readyNode("wizard-next").performClick()
                rule.waitUntil(30_000) { rule.onAllNodesWithTag("wizard-open").fetchSemanticsNodes().isNotEmpty() }
                rule.onNodeWithTag("wizard-open").performClick()
                // The greenhouse page; tapping Beranda again returns to the list.
                readyNode("finance-tab-0").performClick()
                rule.waitUntil(30_000) { season(name).getJSONArray("members").let { m ->
                    (0 until m.length()).any { m.getJSONObject(it).getString("greenhouse_id") == gh[0] && m.getJSONObject(it).getJSONArray("groups").length() > 0 } } }
                scrollHome("farm-season-member-${gh[0]}")
                rule.waitUntil(30_000) { rule.onAllNodes(hasText("Semai", substring = true) and hasAnyAncestor(hasTestTag("farm-season-member-${gh[0]}")), useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty() }
                capture("fs-real-beranda-after-semai")
            }

            // Masukkan GH C into the season from its Beranda row.
            step("5-tambah-gh-c") {
                scrollHome("farm-season-outside-${gh[2]}")
                rule.onNode(hasText("Masukkan") and hasAnyAncestor(hasTestTag("farm-season-outside-${gh[2]}"))).performClick()
                // Other running seasons in inofarm_test make the app ask which one first.
                rule.waitUntil(15_000) { exists("farm-season-add-sheet") || exists("farm-season-pick-$seasonId") }
                if (!exists("farm-season-add-sheet")) {
                    proof.put("season_picker_shown", true)
                    capture("fs-real-masukkan-pick")
                    rule.onNodeWithTag("farm-season-pick-$seasonId").performScrollTo().performClick()
                }
                readyNode("farm-season-add-sheet")
                capture("fs-real-masukkan-sheet")
                readyNode("farm-season-add-save").performClick()
                rule.waitUntil(30_000) { !exists("farm-season-add-sheet") }
                assertEquals(setOf(gh[0], gh[1], gh[2]), members(season(name)))
                rule.waitUntil(30_000) { exists("farm-season-member-${gh[2]}") || runCatching { scrollHome("farm-season-member-${gh[2]}") }.isSuccess }
            }

            // Tutup musim: the dialog names the unfinished harvest and the running period, and still closes.
            step("6-tutup-dengan-konfirmasi") {
                scrollHome("farm-season-card-$seasonId")
                rule.onNode(hasText(name) and hasAnyAncestor(hasTestTag("farm-season-card-$seasonId"))).performClick()
                readyNode("farm-season-page")
                rule.waitUntil(30_000) { runCatching { rule.onNodeWithTag("farm-season-close").performScrollTo() }.isSuccess }
                rule.onNodeWithTag("farm-season-close").performClick()
                rule.waitUntil(30_000) { exists("farm-season-close-confirm") }
                rule.onNodeWithTag("farm-season-close-unfinished").assertExists()
                rule.onAllNodesWithText("Periode berjalan", substring = true).onFirst().assertExists()
                proof.put("close_warnings", JSONObject().put("unfinished", true).put("running_period", true))
                capture("fs-real-close-dialog")
                runCatching { rule.onNodeWithTag("farm-season-close-confirm").performScrollTo() }
                rule.onNodeWithTag("farm-season-close-confirm").performClick()
                rule.waitUntil(30_000) { runCatching { rule.onNodeWithTag("farm-season-reopen").performScrollTo() }.isSuccess }
                assertEquals("closed", season(name).getString("status"))
                capture("fs-real-page-closed")
            }

            // The frozen copy opens from the closed page and its Excel is saved through Android's picker.
            step("7-salinan-beku-dan-excel") {
                val archives = runBlocking { runtime().let { it.farmSeasons.archives(it.vault.current!!, it.vault.generation, seasonId) } }
                assertEquals(1, archives.size)
                val archive = archives.single().id
                proof.put("archive_id", archive)
                rule.waitUntil(30_000) { runCatching { rule.onNodeWithTag("farm-season-archive-$archive").performScrollTo() }.isSuccess }
                rule.onNodeWithTag("farm-season-archive-$archive").performClick()
                rule.waitUntil(30_000) { runCatching { rule.onNodeWithTag("farm-season-archive-download").performScrollTo() }.isSuccess }
                capture("fs-real-archive")
                val file = runBlocking { runtime().let { it.farmSeasons.exportArchive(it.vault.current!!, it.vault.generation, archive) } }
                assertTrue("xlsx is a zip", file.bytes.size > 100 && file.bytes[0] == 'P'.code.toByte() && file.bytes[1] == 'K'.code.toByte())
                proof.put("archive_xlsx", JSONObject().put("name", file.fileName).put("bytes", file.bytes.size))
                rule.onNodeWithTag("farm-season-archive-download").performClick()
                pressSaveInPicker()
                rule.waitUntil(30_000) { rule.onAllNodesWithText("Excel tersimpan", substring = true).fetchSemanticsNodes().isNotEmpty() }
                capture("fs-real-archive-saved")
                rule.onNodeWithText("Tutup").performClick()
                Espresso.pressBack()
                readyNode("farm-season-page")
            }

            // Buka kembali: the page is an open season again with Tutup musim.
            step("8-buka-kembali") {
                rule.waitUntil(30_000) { runCatching { rule.onNodeWithTag("farm-season-reopen").performScrollTo() }.isSuccess }
                rule.onNodeWithTag("farm-season-reopen").performClick()
                readyNode("farm-season-reopen-confirm").performClick()
                rule.waitUntil(30_000) { runCatching { rule.onNodeWithTag("farm-season-close").performScrollTo() }.isSuccess }
                assertEquals("open", season(name).getString("status"))
                capture("fs-real-page-reopened")
                Espresso.pressBack()
                scrollHome("farm-season-card-$seasonId")
            }

            // Owner decision 2 Dec 2026: reopening restores the running period the close ended, and Kelola shows GH A as sown.
            step("9-periode-pulih-dan-kelola") {
                val period = read("manager-home", mapOf("greenhouse_id" to gh[0])).getJSONArray("greenhouses").getJSONObject(0).getJSONObject("period")
                assertEquals("ready", period.getString("state"))
                proof.put("restored_period", JSONObject().put("state", period.getString("state")).put("variety", period.optString("variety")))
                readyNode("finance-tab-3").performClick()
                rule.waitUntil(30_000) { runCatching { rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag("manage-gh-${gh[0]}")) }.isSuccess }
                rule.waitUntil(30_000) { exists("manage-start-${gh[1]}") }
                assertFalse("GH A is sown, Kelola must not offer Mulai semai", exists("manage-start-${gh[0]}"))
                capture("fs-real-kelola-after-reopen")
                readyNode("finance-tab-0").performClick()
            }
        } finally {
            runCatching { File(evidence(), "farm-season-proof.json").writeText(proof.toString(2)) }
        }
    }

    private fun step(name: String, block: () -> Unit) {
        val started = System.currentTimeMillis()
        try {
            block()
            proof.put(name, JSONObject().put("result", "lulus").put("ms", System.currentTimeMillis() - started))
        } catch (failure: Throwable) {
            proof.put(name, JSONObject().put("result", "gagal").put("error", failure.toString().take(400)))
            runCatching { capture("fs-real-fail-$name") }
            throw failure
        }
    }

    /** DocumentsUI's save button, found through this instrumentation's own accessibility connection. */
    private fun pressSaveInPicker() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val deadline = System.currentTimeMillis() + 30_000
        while (System.currentTimeMillis() < deadline) {
            val root = automation.rootInActiveWindow
            if (root != null && root.packageName?.contains("documentsui") == true) {
                val button = listOf("SAVE", "Save", "Simpan", "SIMPAN").asSequence()
                    .flatMap { root.findAccessibilityNodeInfosByText(it).asSequence() }
                    .firstOrNull { it.isClickable && it.className?.contains("Button") == true }
                if (button != null) {
                    Thread.sleep(800)
                    capture("fs-real-picker")
                    button.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    proof.put("picker", "documentsui")
                    return
                }
            }
            Thread.sleep(500)
        }
        fail("Pemilih lokasi simpan tidak muncul")
    }

    private fun runtime(): FinanceRuntime {
        lateinit var runtime: FinanceRuntime
        rule.runOnIdle { runtime = ViewModelProvider(rule.activity)[FinanceRuntime::class.java] }
        return runtime
    }
    private fun read(path: String, query: Map<String, String> = emptyMap()): JSONObject {
        val model = runtime(); val session = model.vault.current!!
        return runBlocking { model.api.request(session.scope.server, session.token, path, query = query) }
    }
    private fun season(name: String): JSONObject {
        val rows = read("farm-seasons").getJSONArray("data")
        return (0 until rows.length()).map { rows.getJSONObject(it) }.single { it.getString("name") == name }
    }
    private fun members(season: JSONObject): Set<String> =
        season.getJSONArray("members").let { m -> (0 until m.length()).map { m.getJSONObject(it).getString("greenhouse_id") }.toSet() }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    /** Scrolls the Beranda list until [tag] is composed; the season section may sit below many synthetic greenhouses. */
    private fun scrollHome(tag: String) {
        rule.waitUntil(30_000) {
            runCatching { rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag(tag)) }.isSuccess
        }
    }
    private fun login(f: JSONObject) {
        rule.waitUntil(20_000) { exists("finance-login") || exists("finance-account") || exists("manager-home-relogin") }
        // A session left from an earlier, cleaned-up fixture account is refused by the server first.
        if (exists("manager-home-relogin")) rule.onNodeWithTag("manager-home-relogin").performClick()
        else if (exists("finance-account")) rule.logoutFromAccount()
        rule.waitUntil(10_000) { exists("finance-login") }
        rule.configureFinanceEndpoint(f.getString("base_url"))
        rule.onNodeWithTag("finance-email").performScrollTo().performTextReplacement(f.getString("manager_email"))
        rule.onNodeWithTag("finance-password").performScrollTo().performTextReplacement(f.getString("password"))
        hideKeyboard(); rule.onNodeWithTag("finance-login").performScrollTo().performClick()
        rule.waitUntil(30_000) { exists("manager-add-greenhouse") }
        rule.waitForFinanceMasterPull()
    }
    private fun readyNode(tag: String): SemanticsNodeInteraction {
        rule.waitUntil(30_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().size == 1 }
        return rule.onNodeWithTag(tag)
    }
    private fun type(tag: String, value: String) {
        rule.waitUntil(15_000) { runCatching { rule.onNodeWithTag(tag).performScrollTo().performTextReplacement(value) }.isSuccess }
        hideKeyboard()
    }
    private fun hideKeyboard() {
        rule.runOnIdle { (rule.activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
            .hideSoftInputFromWindow(rule.activity.window.decorView.windowToken, 0) }
        rule.waitForIdle()
    }
    /** App-private evidence folder; the host reads it with `adb exec-out run-as <package> cat files/evidence/<name>`. */
    private fun evidence() = File(rule.activity.filesDir, "evidence").apply { mkdirs() }
    private fun capture(name: String) {
        rule.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        Thread.sleep(600)
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(evidence(), "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
