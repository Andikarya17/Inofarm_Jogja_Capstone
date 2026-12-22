@file:OptIn(ExperimentalMaterial3Api::class)

package com.inofarm.jogja.feature.verification

import androidx.compose.foundation.layout.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.inofarm.jogja.FinanceRuntime
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.network.FinanceApiFailure
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.timeLabel
import com.inofarm.jogja.feature.context.CultivationUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

private fun JSONObject.rows(key: String): List<JSONObject> = optJSONArray(key)?.let { rows ->
    List(rows.length(), rows::getJSONObject)
}.orEmpty()

private fun JSONObject.text(key: String): String? = optString(key).takeUnless { isNull(key) || it.isBlank() }
internal fun verificationLabel(status: String): String = when (status) {
    "pending" -> "Belum dicek"
    "valid" -> "Sesuai"
    "invalid" -> "Perlu diperbaiki"
    "manager" -> "Dicatat pengelola"
    "legacy" -> "Catatan lama"
    else -> "Status belum tersedia"
}

private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Result.failure(error)
}

/** Cek catatan pekerja (051, 052, 053, 107): records of workers waiting for a decision, oldest first. */
@Composable
internal fun ActivityVerificationScreen(session: FinanceSession, ticket: Long, context: CultivationUiState, repository: ActivityVerificationRepository, syncRevision: Long, selected: String?, onSelect: (String?) -> Unit,
    onOutbox: () -> Unit, onSync: () -> Unit, kind: ReviewKind, onKind: (ReviewKind) -> Unit) {
    var pending by rememberSaveable { mutableStateOf(true) }
    var pick by rememberSaveable(stateSaver = CheckPick.Saver) { mutableStateOf(CheckPick()) }
    var filtering by rememberSaveable { mutableStateOf(false) }
    // Every part of the opened entry; one decision covers those still undecided (17 Nov 2026).
    var siblings by remember { mutableStateOf(emptyList<JSONObject>()) }
    // The waiting entries still to open after this one, in list order; the ones above the opened line come last.
    var ahead by remember { mutableStateOf(emptyList<List<JSONObject>>()) }
    if (selected != null) {
        BackHandler { onSelect(null) }
        fun JSONObject.recordId() = getJSONObject(kind.wire).getString("id")
        // "Belum terkirim" and the record page open an entry that was not picked from this list.
        val listed = siblings.any { it.recordId() == selected }
        val next = ahead.firstOrNull()?.takeIf { listed }
        key(selected) {
            VerificationDetail(session, ticket, context, repository, syncRevision, selected, { onSelect(null) }, onOutbox, onSync, kind,
                if (listed) siblings.filter { it.recordId() != selected } else emptyList(),
                next?.let { { siblings = it; ahead = ahead.drop(1); onSelect(it.first().recordId()) } })
        }
        return
    }
    var refresh by remember { mutableIntStateOf(0) }
    var workers by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    if (filtering) {
        LaunchedEffect(kind) {
            if (kind == ReviewKind.ACTIVITY) attempt {
                var cursor: String? = null
                buildList { do { val page = repository.read(session, ticket, "activity-reviews/recorders", cursor?.let { mapOf("cursor" to it) }.orEmpty()); addAll(page.rows("data").map { it.getString("id") to it.optString("name") }); cursor = page.text("next_cursor") } while (cursor != null && size < 200) }
            }.onSuccess { workers = it.distinct() }
        }
        com.inofarm.jogja.core.design.BotanicalSheet(false, { filtering = false }) {
            CheckFilterBody(kind, pick, context.greenhouses.filter { it.optBoolean("active", true) }.map { it.getString("id") to it.optString("name") }, workers, { filtering = false }) { pick = it; filtering = false }
        }
    }
    val query = mapOf("status" to if (pending) "pending" else "decided", "limit" to "50") + pick.query(kind)
    key(query) {
        var entries by remember { mutableStateOf<List<JSONObject>?>(null) }
        var cursor by remember { mutableStateOf<String?>(null) }
        var loadPage by remember { mutableIntStateOf(0) }
        var failure by remember { mutableStateOf<String?>(null) }
        suspend fun page(from: String?) = repository.read(session, ticket, kind.inbox, query + from?.let { mapOf("cursor" to it) }.orEmpty())
        LaunchedEffect(refresh, syncRevision) {
            failure = null
            attempt {
                var next: String? = null
                val read = buildList {
                    // The server sends newest first; the oldest of a waiting list are only known once all of it is read.
                    do { val body = page(next); addAll(body.rows("data")); next = body.text("next_cursor") } while (pending && next != null && size < 500)
                }
                read to next
            }.onSuccess { (read, next) -> entries = read; cursor = next }.onFailure { failure = "Catatan belum bisa dimuat. ${com.inofarm.jogja.feature.auth.userMessage(it)}" }
        }
        LaunchedEffect(loadPage) {
            if (loadPage > 0 && cursor != null) attempt { page(cursor) }.onSuccess { entries = entries.orEmpty() + it.rows("data"); cursor = it.text("next_cursor") }.onFailure { failure = "Catatan berikutnya belum bisa dimuat. ${com.inofarm.jogja.feature.auth.userMessage(it)}" }
        }
        // Records of one greenhouse entry share entry_batch_id and are one line.
        val batches = entries?.distinctBy { it.getJSONObject(kind.wire).getString("id") }?.groupBy { row -> row.getJSONObject(kind.wire).let { it.text("entry_batch_id") ?: it.getString("id") } }?.values?.toList()?.let { if (pending) it.reversed() else it }
        val lines = remember(batches) { batches?.map { CheckText.line(kind, it) } }
        Box(with(com.inofarm.jogja.feature.ShellBleed) { Modifier.bleed(com.inofarm.jogja.core.design.LocalShellInset.current) }.fillMaxSize()) {
            CheckListPage(kind, pending, if (pending && lines != null) " · ${lines.size}${if (cursor != null) "+" else ""}" else "", pick, lines, cursor != null, failure, onKind, { pending = it }, { filtering = true }, { pick = CheckPick() },
                { id ->
                    val all = batches.orEmpty()
                    val at = all.indexOfFirst { it.first().getJSONObject(kind.wire).getString("id") == id }
                    siblings = all[at]
                    ahead = if (pending) all.drop(at + 1) + all.take(at) else emptyList()
                    onSelect(id)
                }, { loadPage++ }) { refresh++ }
        }
    }
}

@Composable
private fun VerificationDetail(session: FinanceSession, ticket: Long, context: CultivationUiState, repository: ActivityVerificationRepository, syncRevision: Long, id: String, onBack: () -> Unit, onOutbox: () -> Unit, onSync: () -> Unit,
    kind: ReviewKind, siblings: List<JSONObject>, onNext: (() -> Unit)?) {
    val undecided = siblings.filter { it.optString("status") == "pending" }
    var entry by remember { mutableStateOf<JSONObject?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var loadFailure by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf<LocalRecord?>(null) }
    var asking by rememberSaveable { mutableStateOf(false) }
    var reason by rememberSaveable { mutableStateOf("") }
    var checked by remember { mutableStateOf(false) }
    var confirming by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(refresh, syncRevision) {
        loadFailure = null
        attempt { repository.read(session, ticket, kind.detail(id)) }
            .onSuccess {
                draft = attempt { repository.draft(session, ticket, kind, id, it.getJSONObject(kind.wire).getLong("version")) }.getOrNull()
                if (entry == null) draft?.takeIf { d -> d.syncState == SyncState.LOCAL }?.body?.text("reason")?.let { old -> reason = old; asking = true }
                entry = it
            }
            .onFailure {
                if (it is FinanceApiFailure && it.status in setOf(401, 403, 404)) { entry = null; draft = null }
                loadFailure = "Catatan belum bisa dimuat. ${com.inofarm.jogja.feature.auth.userMessage(it)}"
            }
    }
    val shown = entry
    val page = remember(shown, context) { shown?.let { CheckPage.of(kind, it, siblings, it.rows("history"), context) } }
    com.inofarm.jogja.feature.rememberShellBar(page?.title ?: if (kind == ReviewKind.HARVEST) "Panen" else "Kegiatan", null, "Kembali ke daftar", onBack = onBack)
    val submitted = draft?.syncState?.takeUnless { it == SyncState.LOCAL }
    // Felt once, when a "Sesuai" decision is accepted by the server in front of the manager, not when an old one is reopened.
    val haptics = com.inofarm.jogja.core.design.rememberFarmHaptics()
    var seenState by remember(draft?.id) { mutableStateOf(submitted) }
    LaunchedEffect(submitted) {
        if (submitted == SyncState.ACCEPTED && seenState != SyncState.ACCEPTED && draft?.body?.text("decision") == "valid") haptics.confirm()
        seenState = submitted
    }
    Box(with(com.inofarm.jogja.feature.ShellBleed) { Modifier.bleed(com.inofarm.jogja.core.design.LocalShellInset.current) }.fillMaxSize()) {
        if (page == null) Column(Modifier.padding(horizontal = 20.dp)) {
            if (loadFailure == null) FarmSkeleton("Memuat catatan…", tag = "verification-detail-loading") { SkeletonBlock(64.dp); SkeletonBlock(140.dp) }
            else { BotanicalBanner(loadFailure.orEmpty(), BannerTone.Bad); BotanicalLink("Coba lagi", "verification-retry") { refresh++ } }
        } else CheckDetailPage(kind, page, asking, reason, checked, busy, message ?: loadFailure, when (submitted) {
            null -> null
            SyncState.ACCEPTED -> "Keputusan terkirim.".takeIf { page.decided == null }
            SyncState.QUEUED -> "Keputusan tersimpan, belum terkirim."
            else -> draft?.error?.text("message") ?: "Keputusan perlu dicek."
        }, { reason = it }, { if (!asking) asking = true else { checked = true; if (reason.isNotBlank()) confirming = "invalid" } }, { confirming = "valid" },
            next = onNext, back = onBack.takeIf { submitted != null }, outbox = onOutbox)
    }
    // Nothing is sent before this summary, as with every manager input.
    if (confirming != null && shown != null && page != null) BotanicalDialog("Ringkasan keputusan", if (undecided.isEmpty()) null else "Berlaku untuk ${undecided.size + 1} bagian dari isian ini.", "Simpan", "Ubah", {
        val choice = confirming ?: return@BotanicalDialog
        busy = true
        scope.launch {
            val why = if (choice == "invalid") reason else ""
            // The same decision goes to every pending record of the entry; the server keeps one review per record.
            attempt { undecided.forEach { repository.save(session, ticket, kind, it, choice, why, true) }; repository.save(session, ticket, kind, shown, choice, why, true) }
                .onSuccess { draft = it; message = null; onSync() }.onFailure { message = it.message ?: "Keputusan belum bisa disimpan." }
            confirming = null; busy = false
        }
    }, { confirming = null }, "verification-summary", "verification-save", "verification-edit", BotanicalIcon.Cek, botanical.sage, botanical.ink, danger = false, busy = busy) {
        BotanicalKv(listOfNotNull(KvRow("Catatan", page.title), KvRow("Pekerja", page.who.substringBefore(" · ")), KvRow("Keputusan", if (confirming == "invalid") "Perlu diperbaiki" else "Sesuai"), if (confirming == "invalid") KvRow("Alasan", reason.trim()) else null))
    }
}

@Composable
private fun DecisionFacts(decision: JSONObject) {
    Text(listOfNotNull(decision.text("reviewer_name"), decision.text("reviewed_at")?.let(::timeLabel)).joinToString(" · "),
        style = MaterialTheme.typography.bodySmall)
    decision.text("reason")?.let { Text(it) }
}

@Composable
internal fun ActivityVerificationFeedback(session: FinanceSession, record: LocalRecord, kind: ReviewKind = ReviewKind.ACTIVITY) {
    val version = record.serverVersion ?: return
    val body = record.serverBody ?: return
    if (session.role == UserRole.WORKER && body.text("recorded_by") != session.scope.accountId) return
    val runtime: FinanceRuntime = viewModel()
    val repository = remember(runtime) { ActivityVerificationRepository(runtime.api, runtime.store, runtime.vault) }
    val update by runtime.sync.updates.collectAsStateWithLifecycle()
    var reviews by remember(session.scope, record.id, version) { mutableStateOf(emptyList<JSONObject>()) }
    var status by remember(session.scope, record.id, version) { mutableStateOf<String?>(null) }
    var lastKnown by remember(session.scope, record.id, version) { mutableStateOf(false) }
    LaunchedEffect(session, record.id, version, update) {
        val ticket = runtime.vault.generation
        reviews = attempt { repository.cachedFeedback(session, ticket, kind, record) }.getOrDefault(emptyList())
        lastKnown = reviews.isNotEmpty()
        attempt { repository.read(session, ticket, kind.detail(record.id), mapOf(kind.versionKey to version.toString())) }
            .onSuccess { entry ->
                reviews = (entry.rows("history") + listOfNotNull(entry.optJSONObject("decision")) + reviews).distinctBy { it.getString("id") }
                status = entry.getString("status")
                lastKnown = false
            }.onFailure {
                status = when (body.text("recorded_by_role")) {
                    "worker" -> "pending"
                    "manager" -> "manager"
                    else -> "legacy"
                }
                lastKnown = true
                if (it is FinanceApiFailure && it.status in setOf(401, 403, 404)) {
                    reviews = emptyList()
                    lastKnown = false
                    status = null
                }
            }
    }
    val decision = reviews.firstOrNull { it.optLong(kind.versionKey) == version }
    val label = verificationLabel(decision?.optString("decision") ?: status.orEmpty())
    FarmSection(title = "Cek pengelola") {
        Text(label)
        if (lastKnown) Text("Status berdasarkan data tersimpan di perangkat.", style = MaterialTheme.typography.bodySmall)
        decision?.let { DecisionFacts(it) }
        reviews.filter { it.optLong(kind.versionKey) < version }.forEach {
            Text("Revisi ${it.optLong(kind.versionKey)} · ${verificationLabel(it.optString("decision"))}")
            DecisionFacts(it)
        }
    }
}

