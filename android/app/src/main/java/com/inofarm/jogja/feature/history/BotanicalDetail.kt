package com.inofarm.jogja.feature.history

import com.inofarm.jogja.feature.activities.domain.CorrectionReference
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.OperationalKind
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.ShellBleed
import com.inofarm.jogja.feature.activities.domain.EntryDraft
import com.inofarm.jogja.feature.attachments.RecordFiles
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.rememberShellBar
import com.inofarm.jogja.feature.sales.saleStock

/** What a record page can open outside Riwayat. [house] gets the greenhouse id and the tab that matches the record. */
internal class RecordLinks(val house: (String, String) -> Unit, val review: (LocalRecord) -> Unit, val settle: (LocalRecord) -> Unit)
internal val LocalRecordLinks = staticCompositionLocalOf<RecordLinks?> { null }

internal class RecordPageActions(val edit: () -> Unit, val house: (() -> Unit)?, val review: () -> Unit = {}, val settle: () -> Unit = {}, val cancel: () -> Unit = {}, val cancelAll: () -> Unit = {},
    val compare: () -> Unit = {}, val discard: () -> Unit = {}, val resend: () -> Unit = {})

/** One record as a page: context, status, content, who recorded it, what can be done, files and the change trail. */
@Composable
internal fun RecordPageView(page: RecordPage, actions: RecordPageActions, busy: Boolean = false, message: String? = null, files: (@Composable () -> Unit)? = null, extra: (@Composable () -> Unit)? = null) {
    val c = botanical
    Column(with(ShellBleed) { Modifier.bleed(LocalShellInset.current) }.fillMaxSize().testTag("record-detail").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
        BotanicalScope(page.name, page.scope, page.icon, Modifier.testTag("record-detail-header"))
        Spacer(Modifier.height(12.dp))
        BotanicalBanner(page.banner.third, page.banner.first, icon = page.banner.second)
        message?.let { Spacer(Modifier.height(10.dp)); BotanicalBanner(it, BannerTone.Warn, Modifier.testTag("record-message")) }
        if (page.conflict) { Spacer(Modifier.height(10.dp)); BotanicalButton("Bandingkan dengan data terbaru", "history-compare", !busy, Modifier.fillMaxWidth(), compact = true, click = actions.compare) }
        when (page.rejected) {
            Rejected.Fix -> { Spacer(Modifier.height(10.dp)); BotanicalButton("Perbaiki isian", "history-fix-rejected", !busy, Modifier.fillMaxWidth(), Glyph.Pencil, compact = true, click = actions.edit) }
            Rejected.Resend -> { Spacer(Modifier.height(10.dp)); BotanicalButton("Kirim ulang", "history-retry-closed", !busy, Modifier.fillMaxWidth(), Glyph.Send, compact = true, click = actions.resend) }
            Rejected.Discard -> { Spacer(Modifier.height(10.dp)); BotanicalButton("Buang isian", "history-discard-rejected", !busy, Modifier.fillMaxWidth(), Glyph.Close, outline = true, danger = true, compact = true, click = actions.discard) }
            null -> Unit
        }
        page.due?.let {
            Spacer(Modifier.height(10.dp)); BotanicalBanner(it, BannerTone.Warn, icon = Glyph.Wallet)
            Spacer(Modifier.height(10.dp)); BotanicalButton("Catat pelunasan", "sale-settle", !busy, Modifier.fillMaxWidth(), Glyph.Check, compact = true, click = actions.settle)
        }
        if (page.review) { Spacer(Modifier.height(10.dp)); BotanicalButton("Periksa catatan ini", "history-review", !busy, Modifier.fillMaxWidth(), Glyph.Cek, compact = true, click = actions.review) }
        Spacer(Modifier.height(12.dp))
        FactsCard("Rincian") { BotanicalKv(page.facts, Modifier.testTag("record-facts")) }
        Spacer(Modifier.height(12.dp))
        FactsCard("Pencatatan") {
            BotanicalKv(listOf(KvRow("Dicatat oleh", page.recorder), KvRow("Waktu kejadian", page.at)))
            HorizontalDivider(color = c.outline)
            val (bg, ink) = page.tone.colors()
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Status", style = Type.kv, color = c.muted)
                BotanicalTag(page.status, bg, ink, Modifier.testTag("record-status"))
            }
        }
        extra?.let { Spacer(Modifier.height(12.dp)); it() }
        if (page.editable || actions.house != null) {
            BotanicalOverline("Tindakan")
            BotanicalPanel(Modifier.testTag("record-actions")) {
                if (page.editable) {
                    BotanicalLinkRow(page.editLabel, if (page.draft) "Belum dikirim. Lengkapi lalu simpan." else "Membuat revisi baru. Catatan lama tetap jadi jejak.", Glyph.Pencil, c.sage, c.ink, "finance-edit", !busy, click = actions.edit)
                    if (actions.house != null) HorizontalDivider(color = c.outline)
                }
                actions.house?.let { BotanicalLinkRow("Buka ${page.house}", "Lihat kondisi greenhouse ini", Glyph.Gh, c.sky, c.onSky, "record-open-house", click = it) }
            }
        }
        if (page.draft) { Spacer(Modifier.height(12.dp)); BotanicalButton("Buang draf", "history-discard-draft", !busy, Modifier.fillMaxWidth(), Glyph.Close, outline = true, danger = true, compact = true, click = actions.discard) }
        page.batch?.let { Spacer(Modifier.height(24.dp)); BotanicalBanner(it, BannerTone.Info) }
        page.cancelNote?.let { Spacer(Modifier.height(12.dp)); BotanicalBanner(it, BannerTone.Info) }
        page.cancelLabel?.let { Spacer(Modifier.height(12.dp)); BotanicalButton(it, "history-cancel", !busy, Modifier.fillMaxWidth(), Glyph.Close, outline = true, danger = true, compact = true, click = actions.cancel) }
        if (page.batch != null) { Spacer(Modifier.height(10.dp)); BotanicalButton(page.batchLabel, "history-cancel-all", !busy, Modifier.fillMaxWidth(), Glyph.Close, outline = true, danger = true, compact = true, click = actions.cancelAll) }
        files?.let { BotanicalOverline("Lampiran", 22); it() }
        BotanicalOverline("Riwayat perubahan", 22)
        BotanicalPanel { Column(Modifier.padding(16.dp).testTag("history-audit")) {
            page.trail.forEach { (what, time) ->
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.padding(top = 6.dp).size(10.dp).background(c.leaf, CircleShape))
                    Column(Modifier.weight(1f)) {
                        Text(what, style = Type.chip, color = c.ink)
                        if (time.isNotBlank()) Text(time, style = Type.trailTime, color = c.muted)
                    }
                }
            }
        } }
    }
}

@Composable
internal fun FactsCard(title: String, modifier: Modifier = Modifier, note: String? = null, content: @Composable ColumnScope.() -> Unit) {
    BotanicalPanel(modifier) { Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(title, Modifier.semantics { heading() }, style = Type.cardTitle, color = botanical.ink)
        note?.let { Text(it, Modifier.padding(top = 2.dp, bottom = 4.dp), style = Type.caption, color = botanical.muted) }
        content()
    } }
}

/** A manager's record page wired to [vm]: an entry's sections open as one, readings beside the rest. */
@Composable
internal fun RecordDetailScreen(record: LocalRecord, session: FinanceSession, context: CultivationUiState, state: HistoryUiState, vm: HistoryViewModel, kind: OperationalKind,
    returnToQueue: Boolean, onEdit: (LocalRecord, Boolean) -> Unit, onEditEntry: ((String) -> Unit)?) {
    val links = LocalRecordLinks.current
    val batch = record.body.optString("entry_batch_id").takeUnless { kind != OperationalKind.ACTIVITY || record.body.isNull("entry_batch_id") || it.isBlank() || it == record.id }
    val entry by produceState(listOf(record), record.id, record.revision, record.serverVersion, state.changed) {
        value = if (batch == null) listOf(record) else vm.entryOf(batch).filterNot { EntryDraft.isEntry(it.body) }.ifEmpty { listOf(record) }
    }
    val measurement = record.body.optString("activity_type") == "measurement"
    // Riwayat → Kegiatan opens the entry's work, Pengukuran its readings; each names the other as its sibling.
    val parts = (if (record.id in entry.map { it.id }) entry else listOf(record)).filter { (it.body.optString("activity_type") == "measurement") == measurement }.map { if (it.id == record.id) record else it }.ifEmpty { listOf(record) }
    val others = entry.filter { row -> parts.none { it.id == row.id } }
    LaunchedEffect(record.id, record.serverVersion) { if (record.serverVersion != null) vm.audit(quiet = true) }
    val depreciation by produceState<List<org.json.JSONObject>?>(null, record.id, record.serverVersion, kind) { value = if (kind == OperationalKind.ASSET && record.serverVersion != null) vm.depreciationOf(record.greenhouseId, record.id) else null }
    val reason by produceState<String?>(null, record.id, record.serverVersion, state.checks) { value = vm.reviewReason(record) }
    val page = remember(record, parts, others, state.checks, state.audit, state.pending, context, reason, depreciation) {
        RecordPages.of(parts, others, kind, context, state.checks, reason, state.audit?.entries.orEmpty(), saleStock(context), state.pending, session.name,
            depreciation.orEmpty().any { it.optString("record_state") == "active" })
    }
    rememberShellBar(page.heading, null, if (returnToQueue) "Kembali ke belum terkirim" else "Kembali ke riwayat", onBack = vm::close)
    var ask by rememberSaveable(record.id) { mutableStateOf("") }
    val live = entry.filter { it.syncState == SyncState.ACCEPTED && it.body.optString("record_state") != "cancelled" }
    val houses = when (kind) { OperationalKind.EXPENSE -> batchSiblings(record, context); OperationalKind.ASSET -> assetBatchSiblings(record, context); else -> emptyList() }
    val known = context.greenhouses.any { it.optString("id") == record.greenhouseId }
    val fileKinds = setOf(OperationalKind.ACTIVITY, OperationalKind.HARVEST, OperationalKind.EXPENSE)
    RecordPageView(page, RecordPageActions(
        edit = { if (batch != null && onEditEntry != null && entry.all { it.syncState == SyncState.ACCEPTED }) onEditEntry(batch) else onEdit(record, page.rejected == Rejected.Fix) },
        house = if (links == null || !known) null else ({ links.house(record.greenhouseId, when (kind) { OperationalKind.HARVEST -> "harvest"; OperationalKind.EXPENSE, OperationalKind.SALE, OperationalKind.ASSET -> "finance"; else -> "activity" }) }),
        review = { links?.review?.invoke(parts.firstOrNull { state.checks["${it.id}#${it.serverVersion}"] == null } ?: record) }, settle = { links?.settle?.invoke(record) },
        cancel = { ask = "one" }, cancelAll = { ask = "all" }, compare = vm::compare, discard = { ask = "discard" }, resend = vm::retryClosed),
        state.busy, state.message?.takeUnless { page.status == "Dibatalkan" && it == "Catatan dibatalkan." },
        files = if (kind in fileKinds && record.serverVersion != null) ({ RecordFiles(record, page.editable) }) else null,
        extra = if (kind == OperationalKind.ASSET && record.serverVersion != null) ({ FactsCard("Penyusutan per musim") { DepreciationRows(depreciation, context) } }) else null)
    when (ask) {
        "one" -> BotanicalDialog("Batalkan catatan ini?", "Catatan tidak dihapus. Statusnya menjadi Dibatalkan dan tidak dihitung lagi di stok, biaya atau rekap.", "Batalkan", "Kembali",
            { ask = ""; if (parts.size > 1) vm.cancelBatch(parts, "") else vm.cancel(record, "") }, { ask = "" }, "history-cancel-dialog", "history-action-confirm", bg = botanical.terra, ink = botanical.onTerra)
        "all" -> {
            val titles = if (houses.isEmpty()) RecordPages.siblingTitles(live, context) else (listOf(record.greenhouseId) + houses.map { it.optString("greenhouse_id") })
                .map { id -> "${page.name} ${context.greenhouses.find { it.optString("id") == id }?.optString("name").orEmpty()}".trim() }
            BotanicalDialog(if (houses.isEmpty()) "Batalkan seluruh isian?" else "Batalkan untuk semua GH?", "${titles.size} catatan dibatalkan bersama: ${titles.joinToString(", ")}. Semuanya tetap tersimpan sebagai jejak.",
                "Batalkan semua", "Kembali", { ask = ""; if (houses.isEmpty()) vm.cancelBatch(live, "") else vm.cancel(record, "", true) }, { ask = "" }, "history-cancel-dialog", "history-action-confirm", bg = botanical.terra, ink = botanical.onTerra)
        }
        "discard" -> BotanicalDialog("Buang isian ini?", if (record.serverVersion == null) "Isian ini belum pernah tersimpan di server dan akan dihapus dari HP ini." else "Perubahan ini dibuang. Catatan kembali seperti terakhir disimpan.",
            "Buang", "Kembali", { ask = ""; if (page.draft) vm.discardDraft() else vm.discardRejected() }, { ask = "" }, "history-discard-dialog", "history-action-confirm", bg = botanical.terra, ink = botanical.onTerra)
    }
}

@Composable
private fun DepreciationRows(rows: List<org.json.JSONObject>?, context: CultivationUiState) {
    when {
        rows == null -> Text("Memuat…", Modifier.padding(top = 8.dp), style = Type.note, color = botanical.muted)
        rows.isEmpty() -> Text("Belum ada. Penyusutan dicatat otomatis saat musim greenhouse ini ditutup.", Modifier.padding(top = 8.dp), style = Type.note, color = botanical.muted)
        else -> BotanicalKv(rows.map { row ->
            val season = context.seasons.find { it.optString("id") == row.optString("season_id") }?.optString("name")?.takeIf { it.isNotBlank() } ?: "Musim"
            KvRow(season, FarmFormat.money(row.optString("amount")) + if (row.optString("record_state") == "active") "" else " · dibatalkan", "asset-depreciation-row")
        })
    }
}

/** Two versions of one record side by side in meaning: rows that differ carry "Berbeda". */
internal class ConflictPage(val scope: String, val mineBy: String, val mine: List<KvRow>, val serverBy: String, val server: List<KvRow>, val ready: Boolean = true) {
    fun differs(row: KvRow, other: List<KvRow>) = other.firstOrNull { it.label == row.label }?.value != row.value
}

@Composable
internal fun ConflictPageView(page: ConflictPage, note: String, busy: Boolean, message: String?, edit: (String) -> Unit,
    useServer: () -> Unit, useMine: () -> Unit, worker: Boolean = false, canKeep: Boolean = true) {
    val c = botanical
    Column(with(ShellBleed) { Modifier.bleed(LocalShellInset.current) }.fillMaxSize().testTag("conflict-page")) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            BotanicalBanner("Pilih isian yang dipakai. Yang tidak dipilih tetap ada di riwayat perubahan.", BannerTone.Warn, lead = "Catatan ini baru diubah di HP lain.")
            message?.let { Spacer(Modifier.height(10.dp)); BotanicalBanner(it, BannerTone.Bad) }
            BotanicalOverline(page.scope, 16)
            FactsCard("Isian saya", note = page.mineBy) { DiffRows(page.mine) { page.differs(it, page.server) } }
            Spacer(Modifier.height(12.dp))
            FactsCard("Data terbaru", note = page.serverBy) {
                if (page.ready) DiffRows(page.server) { page.differs(it, page.mine) }
                else Text("Data terbaru belum tersedia. Perbarui lalu buka perbandingan lagi.", style = Type.note, color = c.muted)
            }
            Spacer(Modifier.height(14.dp))
            BotanicalField(if (worker) "Alasan memakai isian saya" else "Catatan", note, { edit(it.take(1000)) },
                "conflict-reason", optional = !worker, placeholder = "Contoh: angka saya dari alat ukur", singleLine = !worker)
        }
        BotanicalBottom {
            BotanicalButton("Pakai data terbaru", "conflict-use-server", !busy && page.ready, Modifier.weight(1f), outline = true, click = useServer)
            BotanicalButton("Pakai isian saya", "conflict-keep-local", !busy && page.ready && canKeep, Modifier.weight(1.305f), click = useMine)
        }
    }
}

@Composable
private fun DiffRows(rows: List<KvRow>, differs: (KvRow) -> Boolean) {
    val c = botanical
    val large = LocalDensity.current.fontScale > 1.4f
    rows.forEachIndexed { i, row ->
        if (i > 0) HorizontalDivider(color = c.outline)
        val box = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = if (differs(row)) 7.5.dp else 9.dp)
        val value: @Composable (Modifier) -> Unit = { m ->
            Row(m, horizontalArrangement = Arrangement.spacedBy(4.dp, if (large) Alignment.Start else Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                Text(row.value, Modifier.weight(1f, fill = false), style = Type.kvValue, color = c.ink)
                if (differs(row)) BotanicalTag("Berbeda", c.honey, c.onHoney)
            }
        }
        if (large) Column(box) { Text(row.label, style = Type.kv, color = c.muted); value(Modifier) }
        else Row(box, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Text(row.label, Modifier.widthIn(max = 170.dp), style = Type.kv, color = c.muted); value(Modifier.weight(1f)) }
    }
}

/** A manager's choice between the device's version and the server's. */
@Composable
internal fun RecordConflictScreen(reviewed: LocalRecord, context: CultivationUiState, kind: OperationalKind, busy: Boolean, message: String?, onResolve: (Boolean, String, String) -> Unit, onClose: () -> Unit) {
    rememberShellBar("Bandingkan isian", null, "Kembali ke catatan", onBack = onClose)
    var note by rememberSaveable(reviewed.id, reviewed.revision, reviewed.serverVersion) { mutableStateOf("") }
    var ask by remember { mutableStateOf(false) }
    val stock = saleStock(context)
    val page = remember(reviewed, context) {
        val server = reviewed.serverBody
        val line = runCatching { if (kind == OperationalKind.ACTIVITY) activityLine(listOf(reviewed), context, emptyMap(), false) else if (kind == OperationalKind.HARVEST) harvestLine(reviewed, context, emptyMap()) else if (kind == OperationalKind.SALE) saleLine(reviewed, context) else costLine(reviewed, context) }.getOrNull()
        ConflictPage(listOfNotNull(line?.title, line?.house, line?.at?.let { dayMonthLabel(it.toLocalDate()) }).joinToString(" · "),
            "Tersimpan di perangkat ini", RecordFactsRows.of(listOf(reviewed), kind, context, stock),
            listOfNotNull(server?.let { s -> "Diubah ${s.optString("updated_by_name").takeUnless { s.isNull("updated_by_name") || it.isBlank() } ?: "di HP lain"}" }, server?.let { RecordText.short(RecordText.moment(it.optString("updated_at"))) }?.ifBlank { null }?.let { "$it WIB" }).joinToString(", "),
            server?.let { RecordFactsRows.of(listOf(reviewed.copy(body = it)), kind, context, stock) }.orEmpty(), server != null)
    }
    // The reference of the correction follows the event time, as for a worker: only a moved time is judged again.
    val policy = CorrectionReference.policyBetween(reviewed.body.optString("occurred_at").takeIf { it.isNotBlank() }, reviewed.serverBody?.optString("occurred_at"))
    ConflictPageView(page, note, busy, message, { note = it }, { ask = true }, { onResolve(true, note, policy) })
    if (ask) BotanicalDialog("Pakai data terbaru?", "Isian Anda diganti dengan data terbaru. Isian lama tetap ada di riwayat.", "Pakai data terbaru", "Kembali", { ask = false; onResolve(false, "", "") }, { ask = false },
        "conflict-dialog", "conflict-confirm-server", danger = false)
}
