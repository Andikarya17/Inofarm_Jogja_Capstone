package com.inofarm.jogja

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.inofarm.jogja.core.cultivation.ManualTime
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.sales.SaleEntryViewModel
import com.inofarm.jogja.feature.sales.SaleLine
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.util.UUID

/** Real backend only: use the guarded farm-season-finance-device-fixture.php manifest. */
class SaleCashBackendDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private lateinit var runtime: FinanceRuntime
    private lateinit var session: FinanceSession
    private lateinit var fixture: JSONObject
    private val proof = JSONObject()
    private val today = LocalDate.now(ManualTime.WIB)
    private val previous = today.minusMonths(1).withDayOfMonth(25)
    private val folder get() = File(rule.activity.filesDir, "evidence").apply { mkdirs() }
    private fun has(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() || rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun node(tag: String): SemanticsNodeInteraction { rule.waitUntil(30000) { has(tag) }; return if (rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()) rule.onNodeWithTag(tag) else rule.onNodeWithTag(tag, useUnmergedTree = true) }
    private fun saleVm(): SaleEntryViewModel = ViewModelProvider(rule.activity)[SaleEntryViewModel::class.java]
    private fun api(path: String) = runBlocking { runtime.api.request(session.scope.server, session.token, path) }
    private fun capture(name: String) {
        rule.waitForIdle(); Thread.sleep(450)
        val bitmap = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        File(folder, "cash-$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun home() {
        node("finance-tab-0").performClick(); rule.waitForIdle()
        if (!has("finance-home-list")) node("finance-tab-0").performClick()
    }
    private fun cash(expected: String, tag: String) {
        home(); rule.waitUntil(30000) { runCatching { rule.onNodeWithTag("finance-home-list").performScrollToNode(hasText("Uang masuk")) }.isSuccess }
        rule.waitUntil(30000) { rule.onAllNodesWithText(expected, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }; capture(tag)
    }
    private fun createSale(name: String, date: LocalDate, kg: String, dp: String): String {
        val farm = fixture.getString("farm_season_id")
        val gh = fixture.getJSONArray("greenhouse_ids").getString(0)
        val group = fixture.getJSONArray("group_ids").getString(0)
        val harvest = api("harvests/${fixture.getJSONArray("harvest_ids").getString(0)}")
        val grade = harvest.getJSONArray("items").let { rows -> (0 until rows.length()).map { rows.getJSONObject(it) }.first { it.optString("quality") == "saleable" }.getString("grade_id") }
        home(); node("finance-record-fab").performClick(); node("record-sale")
        if (!has("record-greenhouse-option-$gh")) node("record-greenhouse").scrollIfScrollable().performClick()
        node("record-greenhouse-option-$gh").performClick(); node("record-sale").scrollIfScrollable().performClick()
        node("sale-review")
        rule.runOnIdle { saleVm().edit { it.copy(date = date.toString(), time = if (date == today) "00:00" else "13:00", buyerType = "retail", customer = name,
            buyerId = UUID.randomUUID().toString(), items = listOf(SaleLine(groupId = group, gradeId = grade, quantity = kg, price = "10000", greenhouseId = gh))) } }
        val id = saleVm().state.value.draft!!.id
        node("sale-dp").scrollIfScrollable().performClick(); node("sale-down-payment").scrollIfScrollable().performTextReplacement(dp)
        rule.runOnIdle { (rule.activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(rule.activity.window.decorView.windowToken, 0) }
        node("sale-payment-option-qris").scrollIfScrollable().performClick()
        node("sale-review").performClick(); node("sale-queue").performClick()
        rule.waitUntil(45000) { runtime.store.record(session.scope.key, id)?.serverVersion != null && saleVm().state.value.draft == null }
        assertEquals("unpaid", api("sales/$id").getString("payment_status")); return id
    }
    private fun detail(buyer: String) {
        if (has("record-detail")) androidx.test.espresso.Espresso.pressBack()
        node("finance-tab-1").performClick(); node("history-chip-sale").performClick()
        rule.waitUntil(30000) { runCatching { rule.onNodeWithTag("finance-history-list").performScrollToNode(hasText(buyer)) }.isSuccess }
        rule.onNodeWithText(buyer).performClick(); node("record-detail")
    }
    private fun settle(buyer: String, id: String, screenshot: Boolean, captureDetail: Boolean = screenshot) {
        detail(buyer); if (has("sale-settle")) node("sale-settle").scrollIfScrollable().performClick() else node("finance-edit").scrollIfScrollable().performClick()
        rule.waitUntil(30000) { rule.onAllNodesWithText("Tanggal pelunasan", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("Total", useUnmergedTree = true).onFirst().assertExists()
        rule.runOnIdle { val d = saleVm().state.value.draft!!; if (d.settledDate == d.date && d.settledTime < d.time) saleVm().edit { it.copy(settledTime = d.time) } }
        if (screenshot) { capture("settlement-form"); if (rule.activity.resources.configuration.fontScale >= 2f) { node("sale-payment-option-transfer").scrollIfScrollable(); capture("settlement-form-controls") } }
        node("sale-payment-option-transfer").scrollIfScrollable().performClick(); node("sale-review").performClick()
        node("sale-queue"); if (screenshot) capture("settlement-review")
        node("sale-queue").performClick()
        rule.waitUntil(45000) { runtime.store.record(session.scope.key, id)?.serverVersion == 2L }
        assertEquals("paid", api("sales/$id").getString("payment_status"))
        if (captureDetail) { detail(buyer); rule.onNodeWithText("Pelunasan", useUnmergedTree = true).assertExists(); capture("settlement-detail"); androidx.test.espresso.Espresso.pressBack() }
    }
    private fun closePage() {
        home(); val farm = fixture.getString("farm_season_id")
        rule.waitUntil(30000) { runCatching { rule.onNodeWithTag("finance-home-list").performScrollToNode(hasTestTag("farm-season-$farm")) }.isSuccess }
        node("farm-season-$farm").performClick()
        node("farm-season-close").scrollIfScrollable().performClick(); node("farm-season-close-page")
    }
    @Test fun cashDpSettlementAndClose() {
        val args = InstrumentationRegistry.getArguments()
        val large = args.getString("devicePhase") == "sale-cash-large"
        assumeTrue(large || args.getString("devicePhase") == "sale-cash")
        fixture = JSONObject(android.util.Base64.decode(requireNotNull(args.getString("farmFinanceFixture")), android.util.Base64.NO_WRAP).toString(Charsets.UTF_8))
        assertEquals("inofarm_test", fixture.getString("database")); rule.runOnIdle { runtime = ViewModelProvider(rule.activity)[FinanceRuntime::class.java] }
        val original = runtime.vault.restore()
        try {
            session = runBlocking { runtime.auth.login(fixture.getString("base_url"), fixture.getString("manager_email"), fixture.getString("password")) }
            rule.waitForFinanceMasterPull(); node("finance-record-fab")
            val existing = api("sales?farm_season_id=${fixture.getString("farm_season_id")}").getJSONArray("data")
            fun existingSale(name: String) = (0 until existing.length()).map { existing.getJSONObject(it) }.firstOrNull { it.optString("customer_name") == name }?.getString("id")
            val a = existingSale("DP bulan lalu") ?: createSale("DP bulan lalu", previous, "3", "12000"); proof.put("previous_sale", a)
            val b = existingSale("DP hari ini") ?: createSale("DP hari ini", today, "2", "5000"); proof.put("current_sale", b)
            cash("Rp5.000", "before-settlement")
            val months = "from=${previous.toString().take(7)}&until=${today.toString().take(7)}"
            val before = api("reports/cash-flow?$months").getJSONObject("data").getJSONArray("months")
            assertEquals("12000.00", before.getJSONObject(0).getString("receipts")); assertEquals("5000.00", before.getJSONObject(1).getString("receipts")); proof.put("before", before)
            closePage(); node("farm-season-close-next").assertIsNotEnabled(); node("farm-season-unpaid-reason").assertExists(); capture("blocked-two"); if (rule.activity.resources.configuration.fontScale >= 2f) { rule.onNodeWithText("DP hari ini", useUnmergedTree = true).performScrollTo(); capture("blocked-two-list") }; node("farm-season-close-cancel").performClick(); node("farm-season-page-back").performClick()
            settle("DP bulan lalu", a, true, captureDetail = !large)
            if (large) { proof.put("large_settlement_saved", true); return }
            cash("Rp23.000", "after-first-settlement")
            closePage(); node("farm-season-close-next").assertIsNotEnabled(); node("farm-season-unpaid-reason").assertExists(); capture("blocked-one"); node("farm-season-close-cancel").performClick(); node("farm-season-page-back").performClick()
            settle("DP hari ini", b, false); cash("Rp38.000", "after-both-settlements")
            val after = api("reports/cash-flow?$months").getJSONObject("data").getJSONArray("months")
            assertEquals("12000.00", after.getJSONObject(0).getString("receipts")); assertEquals("38000.00", after.getJSONObject(1).getString("receipts")); proof.put("after", after)
            closePage(); node("farm-season-close-next").assertIsEnabled().performClick(); node("farm-season-close-confirm").performClick()
            rule.waitUntil(45000) { api("farm-seasons/${fixture.getString("farm_season_id")}").getJSONObject("data").getString("status") == "closed" }
            proof.put("closed", true); capture("closed")
        } finally {
            File(folder,"sale-cash-proof.json").writeText(proof.toString(2))
            runCatching { runtime.vault.beginLogin().let { ticket -> if (original != null) runtime.vault.save(ticket, original) } }
        }
    }
}
