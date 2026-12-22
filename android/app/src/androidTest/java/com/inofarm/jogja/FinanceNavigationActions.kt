package com.inofarm.jogja

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule

internal typealias FinanceTestRule = AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>

internal fun FinanceTestRule.configureFinanceEndpoint(endpoint: String) {
    runOnUiThread { ViewModelProvider(activity)[FinanceRuntime::class.java].configuredLoginEndpoint.value = endpoint }
    // A remembered account shows as a card without an email field; every test signs in with its own address.
    waitForIdle()
    if (onAllNodesWithTag("finance-forget-email").fetchSemanticsNodes().isNotEmpty()) onNodeWithTag("finance-forget-email").performScrollTo().performClick()
}

internal fun FinanceTestRule.waitForFinanceMasterPull() {
    val runtime = ViewModelProvider(activity)[FinanceRuntime::class.java]
    waitUntil(15_000) {
        runtime.vault.current?.let { runtime.store.lastSyncedAt(it.scope.key) } != null
    }
}

/** Scrolls to the node when a scrollable parent exists; sticky-bar buttons have none and are always on screen. */
internal fun SemanticsNodeInteraction.scrollIfScrollable(): SemanticsNodeInteraction {
    runCatching { performScrollTo() }
    return this
}

internal fun FinanceTestRule.selectFinanceTab(index: Int) {
    waitUntil(10_000) { onAllNodesWithTag("finance-tab-$index").fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag("finance-tab-$index").performClick()
}

internal fun FinanceTestRule.refreshWorkerData() {
    val list = hasTestTag("finance-home-list") or hasTestTag("finance-history-list")
    waitUntil(10_000) {
        onAllNodes(list).fetchSemanticsNodes().any { node ->
            node.config.getOrNull(SemanticsActions.CustomActions)?.any { it.label == "Perbarui data" } == true
        }
    }
    val action = onNode(list).fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == "Perbarui data" }
    runOnIdle { check(action.action()) }
}

/** Worker Riwayat holds activity, measurement and harvest behind chips; this opens the harvest list. */
internal fun FinanceTestRule.openWorkerHarvestHistory() {
    selectFinanceTab(1)
    onNodeWithTag("history-chip-harvest").performClick()
}

/** Opens a form through the Catat button; [choice] is activity, measurement or harvest. */
internal fun FinanceTestRule.openRecord(choice: String) {
    waitUntil(10_000) { onAllNodesWithTag("finance-record-fab").fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag("finance-record-fab").performClick()
    onNodeWithTag("record-$choice").performClick()
}

/** Catat → greenhouse chip (when the sheet offers one) → [choice], for money records that only need a greenhouse. */
internal fun FinanceTestRule.openRecordIn(choice: String, greenhouse: String) {
    waitUntil(10_000) { onAllNodesWithTag("finance-record-fab").fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag("finance-record-fab").performClick()
    waitUntil(10_000) { onAllNodesWithTag("record-$choice").fetchSemanticsNodes().isNotEmpty() }
    if (onAllNodesWithTag("record-greenhouse-option-$greenhouse").fetchSemanticsNodes().isNotEmpty())
        onNodeWithTag("record-greenhouse-option-$greenhouse").performScrollTo().performClick()
    onNodeWithTag("record-$choice").performScrollTo().performClick()
    if (onAllNodesWithTag("record-greenhouse-$greenhouse").fetchSemanticsNodes().isNotEmpty()) onNodeWithTag("record-greenhouse-$greenhouse").performClick()
}

/** The "N belum terkirim" status opens the outbox sheet. */
internal fun FinanceTestRule.openFinanceOutbox() {
    waitUntil(10_000) { onAllNodesWithTag("finance-unsent").fetchSemanticsNodes().isNotEmpty() }
    waitForIdle()
    onNodeWithTag("finance-unsent").performClick()
    waitUntil(10_000) { onAllNodesWithTag("finance-queue-list").fetchSemanticsNodes().isNotEmpty() }
}

/** Sends whatever is still queued from the unsent sheet; does nothing when the queue already drained by itself. */
internal fun FinanceTestRule.sendQueuedNow() {
    if (onAllNodesWithTag("finance-unsent").fetchSemanticsNodes().isEmpty()) return
    // The queue can drain on its own between the check above and the tap, which is the outcome this call wants.
    runCatching {
        waitForIdle()
        onNodeWithTag("finance-unsent").performClick()
        waitUntil(5_000) { onAllNodesWithTag("queue-send-now").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("queue-send-now").performClick()
    }
    if (onAllNodesWithTag("finance-queue-list").fetchSemanticsNodes().isNotEmpty()) androidx.test.espresso.Espresso.pressBack()
}

internal fun FinanceTestRule.logoutFromAccount() {
    // The manager's account button sits on Beranda and Kelola only.
    if (onAllNodesWithTag("finance-account").fetchSemanticsNodes().isEmpty() && onAllNodesWithTag("finance-tab-3").fetchSemanticsNodes().isNotEmpty()) selectFinanceTab(3)
    val rejected = onAllNodesWithTag("manager-home-relogin")
    waitUntil(10_000) {
        onAllNodesWithTag("finance-account").fetchSemanticsNodes().size == 1 ||
            rejected.fetchSemanticsNodes().size == 1
    }
    if (rejected.fetchSemanticsNodes().isNotEmpty()) {
        onNodeWithTag("manager-home-relogin").performScrollTo().performClick()
        return
    }
    onNodeWithTag("finance-account").performClick()
    onNodeWithTag("app-version").assertExists()
    // The account menu also lists Tampilan (F0), so Keluar may sit below the fold of the menu.
    onNodeWithTag("finance-logout").performScrollTo().performClick()
}

/** Opens the worker's page for greenhouse [id] from its card; no-op when that page is already open. */
internal fun FinanceTestRule.selectWorkerGreenhouse(id: String) {
    if (onAllNodesWithTag("worker-greenhouse-hero").fetchSemanticsNodes().isNotEmpty()) return
    waitUntil(15_000) { runCatching { onNodeWithTag("finance-home-list").performScrollToNode(hasTestTag("worker-greenhouse-$id")) }.isSuccess }
    onNodeWithTag("worker-greenhouse-$id").performClick()
    waitUntil(10_000) { onAllNodesWithTag("worker-greenhouse-hero").fetchSemanticsNodes().isNotEmpty() }
}

internal fun FinanceTestRule.prepareChoice(tag: String) {
    when (tag) {
        "expense-gh", "expense-history-kind" -> {
            openFinanceLedger()
            onNodeWithTag("finance-history-list").performScrollToNode(hasTestTag(tag))
        }
    }
}

/**
 * Biaya nyata moved inside Keuangan (21 Nov 2026): the tab opens the season overview, and the ledger with its
 * greenhouse chips, kind chips and Alat keuangan sits behind "Buka riwayat biaya nyata". No-op when already open.
 */
internal fun FinanceTestRule.openFinanceLedger() {
    waitUntil(15_000) {
        onAllNodesWithTag("finance-overview").fetchSemanticsNodes().isNotEmpty() ||
            onAllNodesWithTag("finance-history-list").fetchSemanticsNodes().isNotEmpty()
    }
    if (onAllNodesWithTag("finance-overview").fetchSemanticsNodes().isEmpty()) return
    waitUntil(15_000) { runCatching { onNodeWithTag("finance-overview").performScrollToNode(hasTestTag("finance-open-ledger")) }.isSuccess }
    // Fase 5 put two cards above Biaya nyata: scrolled just into view, this button can sit under the manager dock, where a
    // touch lands on the dock instead. The click action reaches the button itself.
    onNodeWithTag("finance-open-ledger").performSemanticsAction(SemanticsActions.OnClick)
    waitUntil(10_000) { onAllNodesWithTag("finance-history-list").fetchSemanticsNodes().isNotEmpty() }
}

/**
 * Fase 5: Laporan musim (`report-open`) and Kelayakan kebun (`investment-open`) sit on the Keuangan page itself.
 * Tapping the tab again also brings the page back from the real-cost ledger.
 */
internal fun FinanceTestRule.openFinanceShortcut(tag: String) {
    selectFinanceTab(2)
    waitUntil(15_000) { onAllNodesWithTag("finance-overview").fetchSemanticsNodes().isNotEmpty() }
    waitUntil(15_000) { runCatching { onNodeWithTag(tag).performScrollTo() }.isSuccess }
    onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
}

/** Fase 5: Cadangan data moved from the Alat keuangan sheet to Kelola → Pemeliharaan. */
internal fun FinanceTestRule.openRecoveryFromKelola() {
    selectFinanceTab(3)
    waitUntil(15_000) { onAllNodesWithTag("manage-list").fetchSemanticsNodes().isNotEmpty() }
    waitUntil(15_000) { runCatching { onNodeWithTag("manage-list").performScrollToNode(hasTestTag("recovery-open")) }.isSuccess }
    onNodeWithTag("recovery-open").performClick()
}

/** Pengelola opens "Cek catatan" from the shortcut on Beranda; the four tabs no longer hold the inbox. */
internal fun FinanceTestRule.openReviewInbox() {
    selectFinanceTab(0)
    waitUntil(20_000) {
        runCatching { onNodeWithTag("finance-home-list").performScrollToNode(hasTestTag("manager-review-inbox")) }.isSuccess
    }
    onNodeWithTag("manager-review-inbox").performClick()
}
