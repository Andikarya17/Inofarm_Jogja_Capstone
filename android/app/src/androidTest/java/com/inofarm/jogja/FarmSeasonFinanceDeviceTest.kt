package com.inofarm.jogja

import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Musim kebun Fase 4 (catat penjualan lintas GH, Keuangan, Excel, Ringkasan panen, Riwayat per musim) against the real
 * Laravel API on guarded MySQL inofarm_test. Run only with `-e devicePhase farm-finance -e farmFinanceFixture <base64>` from
 * `scripts/farm-season-finance-device-fixture.php create`; the host then runs `verify` and `cleanup`.
 * Each step is written to files/evidence/farm-finance-proof.json as it passes.
 */
class FarmSeasonFinanceDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val proof = JSONObject()

    @Test fun managerSellsAcrossGreenhousesAndReadsTheSeason() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("devicePhase") == "farm-finance")
        val f = JSONObject(android.util.Base64.decode(requireNotNull(args.getString("farmFinanceFixture")), android.util.Base64.NO_WRAP).toString(Charsets.UTF_8))
        assertEquals("inofarm_test", f.getString("database"))
        val gh = f.getJSONArray("greenhouse_ids").let { ids -> (0 until ids.length()).map { ids.getString(it) } }
        val group = f.getJSONArray("group_ids").let { ids -> (0 until ids.length()).map { ids.getString(it) } }
        val farm = f.getString("farm_season_id")
        try {
            login(f)
            step("1-login") { proof.put("manager", f.getString("manager_email").substringBefore('@')) }

            // Catat → the sheet asks for the season, then the greenhouse; Penjualan opens the farm-season sale form.
            step("2-catat-penjualan-dua-gh") {
                readyNode("finance-record-fab").performClick()
                readyNode("record-season-option-$farm")
                // More than one greenhouse: the picker is a dropdown (revisi pengguna 11 Des 2026).
                if (!exists("record-greenhouse-option-${gh[0]}")) readyNode("record-greenhouse").performScrollTo().performClick()
                readyNode("record-greenhouse-option-${gh[0]}").performClick()
                capture("ff-real-catat-sheet")
                readyNode("record-sale").performScrollTo().performClick()
                rule.waitUntil(30_000) { exists("sale-review") }
                assertEquals(farm, sale().state.value.draft!!.farmSeasonId)
                readyNode("sale-type-consumer").performScrollTo().performClick()
                addLine(group[0], "8", "25000")
                addLine(group[1], "10", "25000")
                rule.onNodeWithTag("sale-total").assertTextEquals("Rp450.000")
                capture("ff-real-sale-form")
                rule.onNodeWithTag("sale-paid").performScrollTo().performClick()
                rule.onNodeWithTag("sale-review").performClick()
                readyNode("sale-summary-per-greenhouse").performScrollTo()
                capture("ff-real-sale-summary")
                readyNode("sale-queue").performClick()
                rule.waitUntil(45_000) { sale().state.value.draft == null }
            }
            val saleId = accepted()
            proof.put("sale_id", saleId)
            val body = saleBody(saleId)
            assertEquals(farm, body.getString("farm_season_id")); assertTrue(body.isNull("greenhouse_id"))
            assertEquals("450000.00", body.getString("total_amount"))

            // The next sale form shows what each greenhouse has left.
            step("3-stok-sesudah-jual") {
                readyNode("finance-record-fab").performClick()
                readyNode("record-sale").performScrollTo().performClick()
                rule.waitUntil(30_000) { exists("sale-review") }
                rule.onNode(tagStarts("sale-add-${group[0]}-") and hasText("Layak", substring = true)).performScrollTo().assertTextContains("sisa 2 kg", substring = true)
                rule.onNode(tagStarts("sale-add-${group[1]}-")).performScrollTo().assertTextContains("sisa 4,2 kg", substring = true)
                capture("ff-real-stok-berikutnya")
                readyNode("sale-cancel").performClick()
                rule.waitUntil(15_000) { sale().state.value.draft == null }
            }

            step("4-keuangan-per-gh") {
                readyNode("finance-tab-2").performClick()
                rule.waitUntil(45_000) { exists("finance-season-$farm") }
                rule.onNodeWithTag("finance-season-$farm").assertIsSelected()
                rule.onNodeWithTag("finance-overview").performScrollToNode(hasTestTag("finance-season-sales"))
                rule.onNodeWithTag("finance-gh-${gh[0]}").assertTextContains("Rp200.000", substring = true)
                rule.onNodeWithTag("finance-gh-${gh[1]}").assertTextContains("Rp250.000", substring = true)
                capture("ff-real-keuangan")
            }

            step("5-unduh-excel") {
                rule.onNodeWithTag("finance-overview").performScrollToNode(hasTestTag("finance-excel"))
                rule.onNodeWithTag("finance-excel").performClick()
                readyNode("season-export-opt-$farm").assertIsSelected()
                capture("ff-real-excel-sheet")
                readyNode("season-export-download").performScrollTo().performClick()
                pressSaveInPicker()
                rule.waitUntil(45_000) { exists("season-export-result") }
                rule.onNodeWithTag("season-export-result").assertTextContains("Excel tersimpan", substring = true)
                proof.put("excel", rule.onNodeWithTag("season-export-result").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString())
                readyNode("season-export-result-close").performClick()
            }

            step("6-ringkasan-panen") {
                // A second tap on Beranda returns it to the list (the tab may still show a greenhouse page).
                readyNode("finance-tab-0").performClick(); rule.waitForIdle()
                if (!exists("manager-add-greenhouse")) readyNode("finance-tab-0").performClick()
                scrollHome("farm-season-card-$farm")
                // The card's top row opens the season; its middle holds the greenhouse rows, which open a greenhouse page.
                rule.onNodeWithTag("farm-season-card-$farm").performTouchInput { click(androidx.compose.ui.geometry.Offset(width / 2f, 48f)) }
                readyNode("farm-season-harvest-summary").performScrollTo().performClick()
                rule.waitUntil(30_000) { rule.onAllNodesWithTag("farm-harvest-total", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
                rule.onNodeWithTag("farm-harvest-total", useUnmergedTree = true).assertTextEquals("25,2 kg")
                capture("ff-real-ringkasan-panen")
                androidx.test.espresso.Espresso.pressBack(); androidx.test.espresso.Espresso.pressBack()
            }

            step("7-riwayat-per-musim") {
                readyNode("finance-tab-1").performClick()
                readyNode("history-season-$farm").performScrollTo().performClick()
                rule.waitUntil(30_000) { harvestHistory().state.value.filter.memberGroups == group.toSet() }
                rule.waitUntil(30_000) { harvestHistory().state.value.records.size == 2 }
                capture("ff-real-riwayat-musim")
                readyNode("history-season-all").performScrollTo().performClick()
            }

            // Correction: the GH B line moves to GH A (same Golden Layak there) with the 2 kg GH A still holds.
            step("8-koreksi-pindah-gh") {
                val record = runtime().store.record(runtime().vault.current!!.scope.key, saleId)!!
                val editor = sale(); val stock = com.inofarm.jogja.feature.sales.saleStock(context())
                rule.runOnIdle { editor.open(record, false, stock) }
                rule.waitUntil(30_000) { exists("sale-review") }
                val moving = sale().state.value.draft!!.items.single { it.greenhouseId == gh[1] }
                rule.onNode(tagStarts("sale-line-gh-${group[1]}-")).performScrollTo().performClick()
                readyNode("sale-line-gh-option-${gh[0]}").performClick()
                rule.waitUntil(15_000) { sale().state.value.draft!!.items.all { it.greenhouseId == gh[0] } }
                rule.onNodeWithTag("sale-kg-${moving.id}").performScrollTo().performTextReplacement("2"); hideKeyboard()
                capture("ff-real-koreksi")
                rule.onNodeWithTag("sale-review").performClick()
                readyNode("sale-queue").performClick()
                rule.waitUntil(45_000) { sale().state.value.draft == null }
                rule.waitUntil(45_000) { saleBody(saleId).getInt("version") == 2 }
                val moved = saleBody(saleId)
                assertEquals(gh[0], moved.getString("greenhouse_id"))
                assertEquals("250000.00", moved.getString("total_amount"))
            }

            step("9-batal-penjualan") {
                val record = runtime().store.record(runtime().vault.current!!.scope.key, saleId)!!
                rule.waitUntil(30_000) { runtime().store.record(runtime().vault.current!!.scope.key, saleId)!!.serverVersion == 2L }
                val history = saleHistory(); val current = runtime().store.record(runtime().vault.current!!.scope.key, saleId)!!
                rule.runOnIdle { history.cancel(current, "Uji pembatalan sintetis") }
                rule.waitUntil(45_000) { saleBody(saleId).getString("record_state") == "cancelled" }
                proof.put("cancelled_from_version", record.serverVersion)
            }
        } finally {
            runCatching { File(evidence(), "farm-finance-proof.json").writeText(proof.toString(2)) }
        }
    }

    private fun addLine(group: String, kg: String, price: String) {
        rule.onNode(tagStarts("sale-add-$group-") and hasText("Layak", substring = true)).performScrollTo().performClick()
        rule.waitUntil(15_000) { sale().state.value.draft!!.items.any { it.groupId == group } }
        val id = sale().state.value.draft!!.items.last { it.groupId == group }.id
        rule.onNodeWithTag("sale-kg-$id").performScrollTo().performTextReplacement(kg)
        rule.onNodeWithTag("sale-price-$id").performScrollTo().performTextReplacement(price)
        hideKeyboard()
    }

    private fun tagStarts(prefix: String) = SemanticsMatcher("tag starts with $prefix") {
        it.config.getOrElseNullable(SemanticsProperties.TestTag) { null }?.startsWith(prefix) == true
    }

    private fun accepted(): String {
        lateinit var id: String
        rule.waitUntil(45_000) {
            val key = runtime().vault.current!!.scope.key
            runtime().store.records(key, kind = "sale").firstOrNull { it.serverVersion != null }?.also { id = it.id } != null
        }
        return id
    }

    private fun step(name: String, block: () -> Unit) {
        val started = System.currentTimeMillis()
        try {
            block()
            proof.put(name, JSONObject().put("result", "lulus").put("ms", System.currentTimeMillis() - started))
        } catch (failure: Throwable) {
            proof.put(name, JSONObject().put("result", "gagal").put("error", failure.toString().take(400)))
            runCatching { capture("ff-real-fail-$name") }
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
                    capture("ff-real-picker")
                    button.performAction(AccessibilityNodeInfo.ACTION_CLICK)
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
    private fun sale(): com.inofarm.jogja.feature.sales.SaleEntryViewModel {
        lateinit var vm: com.inofarm.jogja.feature.sales.SaleEntryViewModel
        rule.runOnIdle { vm = ViewModelProvider(rule.activity)[com.inofarm.jogja.feature.sales.SaleEntryViewModel::class.java] }
        return vm
    }
    private fun saleHistory(): com.inofarm.jogja.feature.history.HistoryViewModel {
        lateinit var vm: com.inofarm.jogja.feature.history.HistoryViewModel
        rule.runOnIdle { vm = ViewModelProvider(rule.activity)["sale-history", com.inofarm.jogja.feature.history.HistoryViewModel::class.java] }
        return vm
    }
    private fun harvestHistory(): com.inofarm.jogja.feature.history.HistoryViewModel {
        lateinit var vm: com.inofarm.jogja.feature.history.HistoryViewModel
        rule.runOnIdle { vm = ViewModelProvider(rule.activity)["harvest-history", com.inofarm.jogja.feature.history.HistoryViewModel::class.java] }
        return vm
    }
    private fun context(): com.inofarm.jogja.feature.context.CultivationUiState {
        lateinit var state: com.inofarm.jogja.feature.context.CultivationUiState
        rule.runOnIdle { state = ViewModelProvider(rule.activity)[com.inofarm.jogja.feature.context.ContextViewModel::class.java].state.value }
        return state
    }
    private fun read(path: String, query: Map<String, String> = emptyMap()): JSONObject {
        val model = runtime(); val session = model.vault.current!!
        return runBlocking { model.api.request(session.scope.server, session.token, path, query = query) }
    }
    /** GET sales/{id} answers with the sale itself (no data wrapper), like other record details. */
    private fun saleBody(id: String): JSONObject = read("sales/$id").let { it.optJSONObject("data") ?: it }
    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun scrollHome(tag: String) {
        rule.waitUntil(30_000) { runCatching { rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag(tag)) }.isSuccess }
    }
    private fun login(f: JSONObject) {
        rule.waitUntil(20_000) { exists("finance-login") || exists("finance-account") || exists("manager-home-relogin") }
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
