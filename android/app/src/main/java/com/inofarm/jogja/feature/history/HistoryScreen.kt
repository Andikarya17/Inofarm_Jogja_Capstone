@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.inofarm.jogja.feature.history

import com.inofarm.jogja.core.design.farmCardShadow
import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.OperationalKind
import com.inofarm.jogja.core.contracts.ReviewableRejections
import com.inofarm.jogja.feature.harvest.HarvestFacts
import com.inofarm.jogja.feature.expenses.FinancialFacts
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.database.LocalHistoryFilter
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.database.QueuedOperation
import com.inofarm.jogja.core.design.FarmMotion
import com.inofarm.jogja.core.design.FarmActionRow
import com.inofarm.jogja.core.design.FarmIcon
import com.inofarm.jogja.core.design.FarmAmount
import com.inofarm.jogja.core.design.FarmMenuHeader
import com.inofarm.jogja.core.design.FarmMenuList
import com.inofarm.jogja.core.design.FarmPanel
import com.inofarm.jogja.core.design.FarmRecordCard
import com.inofarm.jogja.core.design.FarmShape
import com.inofarm.jogja.core.design.FarmSpace
import com.inofarm.jogja.core.design.FarmSection
import com.inofarm.jogja.core.design.FarmSheetHeading
import com.inofarm.jogja.core.design.LocalFarmDialogPicker
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.*
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.activities.domain.CorrectionReference
import com.inofarm.jogja.feature.activities.domain.ActivityType
import com.inofarm.jogja.feature.assets.AssetDraft
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.expenses.FinancialDraft
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.expenses.moneyLabel
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable fun HistoryScreen(session:FinanceSession,context:CultivationUiState,state:HistoryUiState,vm:HistoryViewModel,queue:List<QueuedOperation>,onEdit:(LocalRecord,Boolean)->Unit,kind:OperationalKind=OperationalKind.ACTIVITY,
    returnToQueue:Boolean=false, recordScope:String?=null, onSync:(()->Unit)?=null,
    historyKindPicker:(@Composable ()->Unit)?=null, canopy:Boolean=false, contentFade:Boolean=false,
    /** Manager "Ubah isian" on a whole Catat kegiatan entry (revisi pengguna 11 Des 2026); null keeps the per-part detail. */
    onEditEntry:((String)->Unit)?=null,
    financeLinks:((String)->Unit)?=null,
    header:LazyListScope.()->Unit={},
    afterFilters:LazyListScope.()->Unit={}) {
    // After a kind chip changes, the chips and filters stay put and only the list under them fades in.
    val ledger = canopy && kind.financial && session.role == UserRole.MANAGER
    val worker = session.role == UserRole.WORKER
    val initialLoading = state.records.isEmpty() && (state.loading || !state.loaded && state.loadError == null)
    val fadeIn = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(if (contentFade) 0f else 1f) }
    androidx.compose.runtime.LaunchedEffect(Unit) { fadeIn.animateTo(1f, androidx.compose.animation.core.tween(com.inofarm.jogja.core.design.FarmMotion.State)) }
    val fade = { fadeIn.value }
    when {
        state.comparison!=null && session.role==UserRole.MANAGER -> RecordConflictScreen(state.comparison,context,kind,state.busy,state.message,vm::resolve,vm::closeComparison)
        state.comparison!=null -> ConflictReview(state.comparison,session,context,state.busy,state.message,vm::resolve,vm::closeComparison,kind)
        state.selected!=null && session.role==UserRole.MANAGER -> RecordDetailScreen(state.selected,session,context,state,vm,kind,returnToQueue,onEdit,onEditEntry)
        state.selected!=null -> HistoryDetail(state.selected,session,context,state,vm,queue,onEdit,kind,returnToQueue)
        else -> FarmMenuList(Modifier.testTag("finance-history-list").then(
            if (worker && onSync != null) Modifier.workerRefreshAction(context.loading, onSync) else Modifier
        )) {
            // A worker picks "Pengukuran" with a chip but other kinds in the filter sheet, so only the chip's type is left out of "filtered".
            val chipType = canopy && (session.role != UserRole.WORKER || state.filter.type == ActivityType.MEASUREMENT.wire)
            if (!kind.financial && !canopy) item("history-heading") {
                FarmMenuHeader(kind.label.replaceFirstChar { it.uppercaseChar() }, "")
            }
            header()
            if (canopy) item("history-filters") {
                Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                    historyKindPicker?.invoke()
                    val updated = context.lastSyncedAt?.let { "diperbarui " + Instant.ofEpochMilli(it).atZone(ActivityDraft.WIB).format(DateTimeFormatter.ofPattern("HH.mm 'WIB'")) }
                    val scope = listOfNotNull(historyScope(context, state, kind, includeType = !worker || !chipType).ifBlank { null },
                        if (worker) if (state.mine) "Catatan saya" else "Semua pencatat" else null,
                        updated.takeUnless { worker && onSync != null }).joinToString(" · ").replaceFirstChar { it.uppercase() }
                    val filters: @Composable () -> Unit = {
                        HistoryFilters(context, state.filter, state.filterSeason, vm::filter, kind, pickDates = worker,
                            ledger = ledger || worker, badge = activeFilterCount(state.filter, state.filterSeason), keepType = state.filter.type.takeIf { chipType })
                    }
                    if ((ledger || LocalBotanicalWorker.current) && androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) {
                        Text(scope, style = BotanicalType.note, color = botanical.muted)
                        filters()
                    } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                        if (worker) Text(scope, Modifier.weight(1f), style = BotanicalType.note, color = botanical.muted)
                        else Text(scope, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        filters()
                    }
                    if (worker && onSync != null) WorkerRefresh(updated?.replaceFirstChar { it.uppercase() }, context.loading, onSync)
                    // An active filter is always visible with a one-tap way out; one carried over from another screen
                    // used to hide today's records without notice (QA 28 Nov 2026).
                    if (activeFilterCount(state.filter, state.filterSeason) > 0) {
                        // The season chip stays selected when filters from the sheet are cleared.
                        val clear = { vm.filter(LocalHistoryFilter(type = state.filter.type.takeIf { chipType }, memberSeasons = state.filter.memberSeasons,
                            memberGroups = state.filter.memberGroups), null) }
                        if (worker) BotanicalLink("Hapus filter, tampilkan semua", "history-clear-filter", click = clear)
                        else TextButton(onClick = clear, modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("history-clear-filter")) {
                            Text("Hapus filter, tampilkan semua")
                        }
                    }
                }
            } else item("history-filters") {
                FarmRecordCard {
                    if (historyKindPicker != null) Text("Riwayat", Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleMedium)
                    historyKindPicker?.invoke()
                    Text(historyScope(context,state,kind),style=MaterialTheme.typography.bodySmall,
                        color=MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(FarmSpace.Small),
                        verticalArrangement=Arrangement.spacedBy(FarmSpace.Small)) {
                        HistoryFilters(context,state.filter,state.filterSeason,vm::filter,kind,pickDates=session.role==UserRole.WORKER)
                    }
                    recordScope?.let {
                        Text("Catatan baru · $it",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            afterFilters()
            if (session.expired()) item("history-session") { Faded(fade) { ExpiredSessionNotice() }}
            // "Semua sudah terbaru." is the normal outcome of a sync, not news; the Canopy list keeps only messages that matter.
            else if ((context.message != null && !(canopy && context.message == "Semua sudah terbaru.") &&
                !(worker && context.loading && (initialLoading || state.records.isNotEmpty()))) || (!canopy && context.lastSyncedAt != null)) item("history-sync") { Faded(fade) {
                FarmRecordCard {
                    context.message?.let { Text(it, Modifier.testTag("finance-sync-message"),
                        style = if (worker) BotanicalType.note else MaterialTheme.typography.bodySmall,
                        color = if (worker) botanical.muted else MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (!canopy) context.lastSyncedAt?.let {
                        Text("Diperbarui ${timeLabel(Instant.ofEpochMilli(it).toString())}",
                            style=MaterialTheme.typography.bodySmall, color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }}
            state.message?.let { item("history-message") { Faded(fade) { Notice(it,true) }} }
            val filtered = (if (chipType) state.filter.copy(type = null) else state.filter) != LocalHistoryFilter()
            when {
                (if (worker) initialLoading else state.loading || !state.loaded && state.loadError == null) -> item("history-loading") { Faded(fade) {
                    com.inofarm.jogja.core.design.FarmSkeleton("Memuat riwayat…", tag = "history-loading") {
                        com.inofarm.jogja.core.design.SkeletonRows(5, 76.dp)
                    }
                }}
                state.loadError != null -> item("history-error") { Faded(fade) {
                    if (worker) BotanicalEmpty(BotanicalIcon.Doc, "Riwayat belum bisa dimuat", state.loadError,
                        bg = botanical.errorContainer, ink = botanical.error) {
                        BotanicalButton("Coba lagi", "history-retry", outline = true, compact = true, click = vm::reload)
                    }
                    else FarmPanel(title="Riwayat belum bisa dimuat") {
                        Text(state.loadError)
                        OutlinedButton(onClick=vm::reload,shape=FarmShape.Control,
                            modifier=Modifier.heightIn(min=FarmSpace.Touch)) { Text("Coba lagi") }
                    }
                }}
                state.records.isEmpty() -> item("history-empty") { Faded(fade) {
                    // Same empty-state language as the rest of the manager pages (U8).
                    if (worker) BotanicalEmpty(if (kind == OperationalKind.HARVEST) BotanicalIcon.Harvest else BotanicalIcon.Activity,
                        if (filtered) "Belum ada catatan yang cocok dengan filter ini." else "Belum ada catatan ${kind.label}.",
                        if (filtered) "Ubah atau hapus filter untuk melihat catatan lain." else "Catatan baru dari Catat muncul di sini.") {
                        if (filtered) BotanicalButton("Hapus filter", "worker-history-reset", outline = true, compact = true) {
                            vm.filter(LocalHistoryFilter(type = state.filter.type.takeIf { chipType }))
                        }
                    }
                    else if (ledger) BotanicalEmpty(BotanicalIcon.Expense,
                        if (filtered) "Belum ada catatan yang cocok dengan filter ini." else "Belum ada catatan ${kind.label}.",
                        if (filtered) "Ubah atau hapus filter untuk melihat catatan lain." else "Catatan baru muncul di sini setelah disimpan.") {
                        if (filtered) BotanicalButton("Hapus filter", "ledger-reset", outline = true, compact = true) {
                            vm.filter(LocalHistoryFilter(type = state.filter.type.takeIf { chipType }))
                        } else if (onSync != null && !session.expired()) {
                            BotanicalButton("Perbarui", "ledger-refresh", outline = true, compact = true, click = onSync)
                        }
                    }
                    else if (filtered) com.inofarm.jogja.core.design.FarmEmptyState(com.inofarm.jogja.core.design.FarmIcon.Search,
                        "Belum ada catatan yang cocok dengan filter ini.", "Ubah atau hapus filter untuk melihat catatan lain.",
                        secondary = "Hapus filter" to { vm.filter(LocalHistoryFilter(type = state.filter.type.takeIf { chipType })) })
                    else com.inofarm.jogja.core.design.FarmEmptyState(com.inofarm.jogja.core.design.FarmIcon.Schedule,
                        "Belum ada catatan ${kind.label}.", "Catatan dari tombol Catat dan dari pekerja muncul di sini.",
                        secondary = if (onSync != null && !session.expired()) ("Perbarui" to onSync) else null)
                }}
            }
            if (canopy) {
                val today = LocalDate.now(ActivityDraft.WIB)
                val days = mutableListOf<Pair<String, MutableList<LocalRecord>>>()
                state.records.forEach { r ->
                    val heading = dayHeading(r, today)
                    if (days.lastOrNull()?.first == heading) days.last().second.add(r) else days.add(heading to mutableListOf(r))
                }
                days.forEach { (heading, rows) ->
                    stickyHeader(key = "day-$heading-${rows.first().id}") { Faded(fade) {
                        if (ledger || worker) Box(Modifier.fillMaxWidth().background(botanical.background)) { BotanicalOverline(heading) }
                        else CanopyDayHeader(heading)
                    }}
                    item(key = "day-rows-$heading-${rows.first().id}") { Faded(fade) {
                        if (worker) {
                            RecordCard(rows.map { workerRecordLine(it, kind, context, state.checks, state.mine) },
                                RecordLine::meta) { vm.select(it.id) }
                            return@Faded
                        }
                        Column(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surface)) {
                            val grouped = groupEntries(rows, kind)
                            grouped.forEachIndexed { i, all ->
                                // A reopened entry's own draft (revisi 11 Des 2026) is not one of its parts.
                                val group = all.filterNot { com.inofarm.jogja.feature.activities.domain.EntryDraft.isEntry(it.body) }.ifEmpty { all }
                                val batch = group.first().body.optString("entry_batch_id").takeUnless { group.first().body.isNull("entry_batch_id") || it.isBlank() || group.first().id == it }
                                val asEntry = kind == OperationalKind.ACTIVITY && batch != null && onEditEntry != null && session.role == UserRole.MANAGER
                                if (group.size == 1 && !asEntry) CanopyRecordRow(group.single(), kind, context, session.scope.accountId, state.checks, i == 0, i == grouped.lastIndex, ledger) { vm.select(group.single().id) }
                                else CanopyEntryGroup(group, context, session.scope.accountId, state.checks, i == 0, i == grouped.lastIndex,
                                    canCancel = session.role == UserRole.MANAGER, busy = state.busy, onOpen = { vm.select(it.id) },
                                    onOpenEntry = if (asEntry) ({ vm.selectEntry(batch!!, group.first().id) }) else null) { reason -> vm.cancelBatch(group, reason) }
                            }
                        }
                    }}
                }
            } else items(state.records, key = { it.id }) { record ->
                // Rows fade and slide into place when the list changes, instead of jumping.
                Column(Modifier.animateItem()) {
                    HistoryRecordRow(record, kind, context, session.scope.accountId.takeIf { session.role == UserRole.WORKER }, state.checks) { vm.select(record.id) }
                }
            }
            if (financeLinks != null && !state.hasMore) item("finance-links") { HistoryFinanceLinks(financeLinks) }
            if(state.hasMore) item { Faded(fade) {
                if (ledger) BotanicalButton("Muat 50 berikutnya", "finance-history-more", !state.loading,
                    Modifier.fillMaxWidth(), outline = true, compact = true, click = vm::more)
                else if (canopy) OutlinedButton(onClick=vm::more,enabled=!state.loading,shape=FarmShape.Control,
                    modifier=Modifier.fillMaxWidth().heightIn(min=FarmSpace.Touch).testTag("finance-history-more")) {Text("Muat 50 berikutnya")}
                else Button(onClick=vm::more,enabled=!state.loading,shape=FarmShape.Control,
                    modifier=Modifier.fillMaxWidth().heightIn(min=FarmSpace.Touch).testTag("finance-history-more")) {Text("Muat 50 berikutnya")}
            }}
        }
    }
}

@Composable
private fun HistoryRecordRow(
    record: LocalRecord, kind: OperationalKind, context: CultivationUiState, workerAccount: String?, checks: Map<String, String>, onOpen: () -> Unit,
) {
    val data = record.body
    val local = data.optJSONObject("_local_form")
    val facts = local ?: data
    val title = if (kind == OperationalKind.ACTIVITY) {
        ActivityType.entries.find { it.wire == data.optString("activity_type") }?.label ?: "Draf kegiatan"
    } else if (kind == OperationalKind.ASSET) facts.optString("name").ifBlank { "Aset" }
    else kind.label.replaceFirstChar { it.uppercaseChar() }
    val time = listOf("occurred_at", "paid_at", "created_at").firstNotNullOfOrNull { key ->
        data.optString(key).takeUnless { data.isNull(key) || it.isBlank() }
    }?.let(::timeLabel)
    val greenhouse = data.optString("greenhouse_name").takeUnless { data.isNull("greenhouse_name") || it.isBlank() }
        ?: context.greenhouses.find { it.optString("id") == record.greenhouseId }?.optString("name")
    val notes = listOf("notes", "allocation_basis").firstNotNullOfOrNull { key ->
        data.optString(key).takeUnless { data.isNull(key) || it.isBlank() }
    }
    val groupId = local?.optString("group_id") ?: data.optString("planting_group_id")
    val group = context.groups.find { it.optString("id") == groupId }?.optString("name")
    val amountKey = when (kind) {
        OperationalKind.SALE -> "total_amount"
        OperationalKind.ASSET -> "cost"
        else -> "amount"
    }
    FarmRecordCard(Modifier.testTag("finance-record-${record.id}"), onOpen) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        val amount = facts.optString(amountKey).takeUnless { facts.isNull(amountKey) || it.isBlank() }
        if (kind.financial && amount != null) {
            val displayAmount = if (local == null) amount else runCatching {
                when (kind) {
                    OperationalKind.ASSET, OperationalKind.DEPRECIATION -> AssetDraft.money(amount)
                    else -> FinancialDraft.money(amount)
                }.toPlainString()
            }.getOrNull()
            if (displayAmount != null) FarmAmount(moneyLabel(displayAmount))
            else Text("Nominal draf belum benar",style=MaterialTheme.typography.bodySmall)
        }
        if (kind == OperationalKind.HARVEST) facts.optJSONArray("items")?.let { grades ->
            repeat(minOf(grades.length(), 2)) { index ->
                grades.optJSONObject(index)?.let { line ->
                    val name = line.optString("grade_name").ifBlank {
                        context.grades.find { it.optString("id") == line.optString("grade_id") }
                            ?.optString("name") ?: "Grade belum tersedia"
                    }
                    val count = line.optString("fruit_count").takeUnless { line.isNull("fruit_count") || it.isBlank() }
                    val weight = line.optString("weight_kg").takeUnless { line.isNull("weight_kg") || it.isBlank() }
                        ?.let { it.toBigDecimalOrNull()?.stripTrailingZeros()?.toPlainString()?.replace('.', ',') ?: it }
                    Text("$name · ${count?.let { "$it buah" } ?: "Jumlah belum diisi"} · ${weight?.let { "$it kg" } ?: "Bobot belum diisi"}",
                        style=MaterialTheme.typography.bodyMedium)
                }
            }
            if (grades.length() > 2) Text("${grades.length() - 2} grade lainnya di detail",style=MaterialTheme.typography.bodySmall)
        }
        if (notes != null) Text(notes, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(listOfNotNull(group, greenhouse, time ?: "Waktu belum tersedia").joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (workerAccount != null) WorkerRecordStatus(record, workerAccount, checks) else RecordStatus(record.syncState)
        if (data.optString("record_state") == "cancelled") Text("Dibatalkan", color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.labelMedium)
        if (kind == OperationalKind.ACTIVITY && (local?.optBoolean("skipped") ?: (data.optString("work_state") == "skipped")))
            Text("Kegiatan dilewati", style = MaterialTheme.typography.labelMedium)
    }
}

/** A worker reads drafts as "Draf" and sent records with the manager's check, not the transport state. */
@Composable
private fun WorkerRecordStatus(record: LocalRecord, account: String, checks: Map<String, String>) {
    val colors = MaterialTheme.colorScheme
    when {
        record.syncState == SyncState.LOCAL ->
            Text("Draf · tersimpan di perangkat", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
        record.syncState == SyncState.ACCEPTED && record.recorderId() == account -> {
            val decision = record.serverVersion?.let { checks["${record.id}#$it"] }
            Text("Terkirim · " + when (decision) { "valid" -> "Sesuai"; "invalid" -> "Perlu diperbaiki"; else -> "Belum dicek" },
                style = MaterialTheme.typography.labelLarge, color = if (decision == "invalid") colors.error else colors.onSurfaceVariant)
        }
        else -> RecordStatus(record.syncState)
    }
}

private fun activeFilterCount(filter: LocalHistoryFilter, season: String?): Int =
    listOfNotNull(filter.greenhouseId, season ?: filter.seasonId, filter.groupId, filter.from, filter.until, filter.recordState).size

/** Human-readable scope for the active filters. The measurement tile already names its type. */
private fun historyScope(context:CultivationUiState,state:HistoryUiState,kind:OperationalKind,includeType:Boolean=true):String {
    val filter=state.filter
    fun name(rows:List<JSONObject>,id:String?,fallback:String) =
        id?.let { rows.find { row -> row.optString("id")==it }?.optString("name") ?: fallback }
    val season=name(context.seasons,state.filterSeason,"Musim terpilih")
    val greenhouse=name(context.greenhouses,filter.greenhouseId,"Greenhouse terpilih")
    val group=name(context.groups,filter.groupId,"Kelompok terpilih")
    val period=listOfNotNull(filter.from?.let { "Dari ${com.inofarm.jogja.core.design.FarmFormat.date(it)}" },filter.until?.let { "Sampai ${com.inofarm.jogja.core.design.FarmFormat.date(it)}" })
        .joinToString(" · ").takeIf { it.isNotEmpty() }?.plus(" WIB")
    val type=ActivityType.entries.find { includeType && it.wire==filter.type }?.label
    val status=when(filter.recordState) {"active" -> "Aktif"; "cancelled" -> "Dibatalkan"; else -> null}
    val scope=listOfNotNull(greenhouse,season,group,type,status,period).joinToString(" · ")
    if(scope.isBlank()) return "Semua greenhouse"
    return when {
        season!=null && kind==OperationalKind.EXPENSE -> "Pembayaran yang dialokasikan · $scope"
        season!=null && kind==OperationalKind.ASSET -> "Aset dengan alokasi penyusutan · $scope"
        else -> scope
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun HistoryFilters(context:CultivationUiState,filter:LocalHistoryFilter,filterSeason:String?,onApply:(LocalHistoryFilter,String?)->Unit,kind:OperationalKind,pickDates:Boolean,badge:Int?=null,keepType:String?=null,ledger:Boolean=false) {
    var expanded by rememberSaveable {mutableStateOf(false)}
    var gh by rememberSaveable {mutableStateOf(filter.greenhouseId.orEmpty())};var season by rememberSaveable {mutableStateOf(filter.seasonId.orEmpty())};var group by rememberSaveable {mutableStateOf(filter.groupId.orEmpty())}
    var type by rememberSaveable {mutableStateOf(filter.type.orEmpty())};var status by rememberSaveable {mutableStateOf(filter.recordState.orEmpty())}
    var from by rememberSaveable {mutableStateOf(filter.from.orEmpty())};var until by rememberSaveable {mutableStateOf(filter.until.orEmpty())};var error by rememberSaveable {mutableStateOf<String?>(null)}
    val open = {
        gh=filter.greenhouseId.orEmpty();season=filterSeason.orEmpty();group=filter.groupId.orEmpty()
        type=filter.type.orEmpty();status=filter.recordState.orEmpty()
        from=filter.from.orEmpty();until=filter.until.orEmpty();error=null;expanded=true
    }
    if (ledger) FilterButton(badge ?: 0, "finance-history-filters", "Filter riwayat", open)
    else OutlinedButton(onClick=open, shape=androidx.compose.foundation.shape.RoundedCornerShape(14.dp),border=null,
        colors=ButtonDefaults.outlinedButtonColors(containerColor=MaterialTheme.colorScheme.surface,contentColor=MaterialTheme.colorScheme.onSurface),
        modifier=Modifier.farmCardShadow(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).heightIn(min=FarmSpace.Touch).testTag("finance-history-filters")
        .semantics { if (badge != null && badge > 0) contentDescription = "Filter riwayat, $badge aktif" }) {
        Text(if (badge != null) (if (badge > 0) "Filter · $badge" else "Filter") else if (filter == LocalHistoryFilter()) "Filter riwayat" else "Ubah filter")
    }
    if (expanded) CompositionLocalProvider(LocalFarmDialogPicker provides true) {
        val fields: @Composable ColumnScope.() -> Unit = {
        fun choices(rows:List<JSONObject>)=listOf(JSONObject().put("id","").put("name","Semua"))+rows
        val groups=context.groups.filter {row -> (season.isBlank() || row.optString("season_id")==season) && (gh.isBlank() || context.seasons.any {it.optString("id")==row.optString("season_id") && it.optString("greenhouse_id")==gh})}
        FarmSection(if (pickDates) "Musim dan tanam" else "Greenhouse dan tanam") {
            // A worker already picks the greenhouse with the chips above the list.
            // An inactive greenhouse stays filterable, named as such (2 Dec 2026).
            if(!pickDates) Choice("Greenhouse",gh,choices(context.greenhouses.map {JSONObject(it.toString()).put("name",greenhouseChoiceName(it))}),"history-gh") {gh=it;season="";group=""}
            Choice("Musim",season,choices(context.seasons.filter {gh.isBlank() || it.optString("greenhouse_id")==gh}),"history-season") {season=it;group=""}
            if(!kind.financial) Choice("Varietas",group,choices(groups.map { row -> JSONObject(row.toString()).put("name",
                context.varieties.firstOrNull { it.optString("id")==row.optString("variety_id") }?.optString("name") ?: row.optString("name")) }),"history-group") {group=it}
        }
        FarmSection(if (kind == OperationalKind.ACTIVITY) "Jenis dan status" else "Status") {
            if(kind==OperationalKind.ACTIVITY && (badge==null || pickDates)) Choice("Jenis kegiatan",type,choices(ActivityType.entries.map {JSONObject().put("id",it.wire).put("name",it.label)}),"history-type") {type=it}
            Choice("Status catatan",status,choices(listOf(JSONObject().put("id","active").put("name","Aktif"),JSONObject().put("id","cancelled").put("name","Dibatalkan"))),"history-state") {status=it}
        }
        FarmSection("Periode WIB") {
            if(pickDates) {
                DateFilterButton("Dari",from,"history-from") {from=it}
                DateFilterButton("Sampai",until,"history-until") {until=it}
            } else {
                FinanceDateField("Dari tanggal",from,{from=it},"history-from",hint="Kosongkan untuk semua tanggal")
                FinanceDateField("Sampai tanggal",until,{until=it},"history-until",hint="Tanggal ini ikut dihitung")
            }
        }
        error?.let {Notice(it,true)}
        Button(onClick={
            val valid=runCatching {val start=from.takeIf {it.isNotBlank()}?.let(LocalDate::parse);val end=until.takeIf {it.isNotBlank()}?.let(LocalDate::parse);require(start==null || end==null || !end.isBefore(start))}.isSuccess
            if(!valid) error="Pilih tanggal dari kalender; tanggal akhir tidak boleh sebelum tanggal awal."
            else {
                val selectedSeason = season.takeIf { it.isNotBlank() }
                onApply(LocalHistoryFilter(
                    groupId = group.takeIf { !kind.financial && it.isNotBlank() },
                    type = type.takeIf { kind == OperationalKind.ACTIVITY && it.isNotBlank() },
                    from = from.takeIf { it.isNotBlank() },
                    until = until.takeIf { it.isNotBlank() },
                    recordState = status.takeIf { it.isNotBlank() },
                    greenhouseId = gh.takeIf { it.isNotBlank() },
                    groups = if (!kind.financial && selectedSeason != null) groups.map { it.getString("id") }.toSet() else null,
                    seasonId = selectedSeason.takeIf { kind.financial },
                    // Greenhouse-level activity records carry a season but no variety (17 Nov 2026).
                    groupSeasons = if (kind == OperationalKind.ACTIVITY) (selectedSeason ?: context.groups.firstOrNull { it.optString("id") == group }?.optString("season_id"))
                        ?.takeIf { it.isNotBlank() }?.let { setOf(it) } else null
                ), selectedSeason)
                expanded=false
            }
        },shape=FarmShape.Control,modifier=Modifier.fillMaxWidth().heightIn(min=FarmSpace.Touch).testTag("history-apply")) {Text("Terapkan filter")}
        TextButton(onClick={onApply(LocalHistoryFilter(type = keepType),null);expanded=false},
            modifier=Modifier.fillMaxWidth().heightIn(min=FarmSpace.Touch)) {Text("Hapus semua filter")}
        }
        val dismiss = { expanded = false }
        if (LocalBotanicalWorker.current) BotanicalSheet(false, dismiss, allowSwipeDismiss = true) {
            BotanicalSheetBody("Filter riwayat", "worker-history-filter-sheet", "worker-history-filter-close", true, dismiss, content = fields)
        } else ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface, contentWindowInsets = { WindowInsets.safeDrawing }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = FarmSpace.Page)) {
                FarmSheetHeading("Filter riwayat", dismiss)
                Column(Modifier.weight(1f, fill = false).imePadding().verticalScroll(rememberScrollState()).padding(bottom = FarmSpace.Large),
                    verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium), content = fields)
            }
        }
    }
}

@Composable private fun DateFilterButton(label:String,value:String,tag:String,onValue:(String)->Unit) {
    val android=LocalContext.current
    var open by remember {mutableStateOf(false)}
    val day=remember(value) {runCatching {LocalDate.parse(value)}.getOrNull()}
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        OutlinedButton(onClick={open=true},shape=FarmShape.Control,modifier=Modifier.heightIn(min=FarmSpace.Touch).testTag(tag)) {
            Text(day?.let {"$label ${it.format(DateTimeFormatter.ofPattern("d MMM yyyy",Locale.forLanguageTag("id-ID")))}"} ?: "$label: pilih tanggal")
        }
        if(day!=null) TextButton(onClick={onValue("")},modifier=Modifier.heightIn(min=FarmSpace.Touch).testTag("$tag-clear")) {Text("Hapus")}
    }
    val update by rememberUpdatedState(onValue)
    DisposableEffect(open,android) {
        val initial=day ?: LocalDate.now(ActivityDraft.WIB)
        val dialog=if(open) DatePickerDialog(android,{_,year,month,dayOfMonth -> update(LocalDate.of(year,month+1,dayOfMonth).toString())},initial.year,initial.monthValue-1,initial.dayOfMonth) else null
        dialog?.setOnDismissListener {open=false}
        dialog?.show()
        onDispose {dialog?.setOnDismissListener(null);dialog?.dismiss()}
    }
}

@Composable private fun HistoryDetail(record:LocalRecord,session:FinanceSession,context:CultivationUiState,state:HistoryUiState,vm:HistoryViewModel,queue:List<QueuedOperation>,onEdit:(LocalRecord,Boolean)->Unit,kind:OperationalKind,returnToQueue:Boolean) {
    var cancelReview by remember {mutableStateOf<LocalRecord?>(null)}
    val pending=state.pending
    val reviewable=pending.isNotEmpty() && pending.all {it.state=="REJECTED" && ReviewableRejections.mayReplace(kind.wire,it.error?.optString("code"),it.envelope.optString("action"))}
    val own=record.recorderId().let {it.isBlank() || it==session.scope.accountId}
    RecordDetail(record,session,context,vm::close,onEdit={onEdit(record,reviewable)},kind=kind,returnToQueue=returnToQueue,
        checks = state.checks) {
        if (kind == OperationalKind.ACTIVITY) com.inofarm.jogja.feature.verification.ActivityVerificationFeedback(session, record)
        if (kind == OperationalKind.HARVEST) com.inofarm.jogja.feature.verification.ActivityVerificationFeedback(
            session, record, com.inofarm.jogja.feature.verification.ReviewKind.HARVEST)
        val attachments=com.inofarm.jogja.feature.attachments.LocalAttachmentAction.current
        if(session.role!=UserRole.MANAGER && attachments!=null && kind in setOf(OperationalKind.ACTIVITY,OperationalKind.HARVEST,OperationalKind.EXPENSE) && record.serverVersion!=null) OutlinedButton(onClick={attachments(record)},modifier=Modifier.fillMaxWidth().testTag("history-attachments")) {Text("Lampiran dan bukti catatan")}
        // The manager header already says "Dibatalkan"; repeating it in red read as a second, different problem.
        state.message?.takeUnless {session.role==UserRole.MANAGER && record.body.optString("record_state")=="cancelled" && it=="Catatan dibatalkan."}?.let {Notice(it,true)}
        pending.forEach {op ->
            var expanded by rememberSaveable(op.id) {mutableStateOf(false)}
            TextButton(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth().testTag("history-operation-${op.id}")) {Text(if(expanded) "Tutup isi yang belum terkirim" else "Lihat isi yang belum terkirim")}
            androidx.compose.animation.AnimatedVisibility(expanded,
                enter=androidx.compose.animation.expandVertically(androidx.compose.animation.core.tween(com.inofarm.jogja.core.design.FarmMotion.State))+androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(com.inofarm.jogja.core.design.FarmMotion.State)),
                exit=androidx.compose.animation.shrinkVertically(androidx.compose.animation.core.tween(com.inofarm.jogja.core.design.FarmMotion.Press))+androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(com.inofarm.jogja.core.design.FarmMotion.Press))) { Column(verticalArrangement=Arrangement.spacedBy(FarmSpace.Medium)) {
                val action=op.envelope.optString("action");val payload=op.envelope.optJSONObject("payload")
                if(payload==null) Notice("Isi catatan belum bisa dibaca lengkap. Data tetap tersimpan.",true)
                else {
                    if(action in setOf("create","update")) RecordFacts(record.copy(body=payload,baseVersion=if(op.envelope.isNull("base_version")) null else op.envelope.getLong("base_version")),session,context,kind)
                    if(payload.has("reason")) Text("Catatan: ${payload.optString("reason")}")
                }
            } }
        }
        if(pending.any {it.state=="CONFLICT"}) Button(onClick=vm::compare,enabled=!state.busy,modifier=Modifier.fillMaxWidth().testTag("history-compare")) {Text("Bandingkan isian saya dengan data terbaru")}
        if(reviewable && (own || session.role==UserRole.MANAGER)) OutlinedButton(onClick={onEdit(record,true)},modifier=Modifier.fillMaxWidth().testTag("history-fix-rejected")) {Text("Perbaiki catatan yang ditolak")}
        // A rejection nobody can resend as is (for example the running period changed) would otherwise stay unsent forever.
        val stuck=pending.isNotEmpty() && !reviewable && pending.all {it.state=="REJECTED" && it.error?.optString("code")!="season_closed"}
        if(stuck && (own || session.role==UserRole.MANAGER)) {
            var confirm by remember {mutableStateOf(false)}
            OutlinedButton(onClick={confirm=true},enabled=!state.busy,modifier=Modifier.fillMaxWidth().testTag("history-discard-rejected")) {Text("Buang isian yang ditolak")}
            if(confirm) AlertDialog(onDismissRequest={confirm=false},
                text={Text(if(record.serverVersion==null) "Isian ini belum pernah tersimpan dan akan dihapus dari HP ini." else "Perubahan ini dibuang. Catatan kembali seperti terakhir disimpan.")},
                confirmButton={TextButton(onClick={confirm=false;vm.discardRejected()}) {Text("Buang")}},
                dismissButton={TextButton(onClick={confirm=false}) {Text("Batal")}})
        }
        if(pending.any {it.state=="REJECTED" && it.error?.optString("code")=="season_closed"}) {
            Notice("Catatan tertahan karena musim ditutup. Setelah musim dibuka, kirim ulang.")
            OutlinedButton(onClick=vm::retryClosed,enabled=!state.busy,modifier=Modifier.fillMaxWidth().testTag("history-retry-closed")) {Text("Kirim ulang")}
        }
        val manager=session.role==UserRole.MANAGER
        val cancellable=manager && record.syncState==SyncState.ACCEPTED && record.body.optString("record_state")!="cancelled"
        if(manager) {
            // UI audit 28 Nov 2026 (U3): follow-ups are rows in one card, Batalkan last and in red.
            val editable=record.body.optString("record_state")!="cancelled"
            // A Belanja offers "Tambah foto nota" only once the server takes files (attachments/policy `configured`).
            val spend=kind==OperationalKind.EXPENSE && com.inofarm.jogja.feature.expenses.isSpendBody(record.body)
            val policyCheck=com.inofarm.jogja.feature.attachments.LocalAttachmentConfigured.current
            val receipts by produceState(false,record.id,record.serverVersion,spend) {value=spend && record.serverVersion!=null && policyCheck?.invoke(record)==true}
            val attach=attachments.takeIf {kind in setOf(OperationalKind.ACTIVITY,OperationalKind.HARVEST,OperationalKind.EXPENSE) && record.serverVersion!=null && (!spend || receipts)}
            val buy=kind==OperationalKind.ASSET && record.body.optString("origin")=="auto"
            val buyPayment by produceState<LocalRecord?>(null,record.id,record.serverVersion,buy) {value=if(buy) vm.recordOf(record.body.optString("expense_id")) else null}
            val buyReceipts by produceState(false,buyPayment?.id) {value=buyPayment?.let {it.serverVersion!=null && policyCheck?.invoke(it)==true} ?: false}
            val depreciation by produceState<List<JSONObject>?>(null,record.id,record.serverVersion,kind) {value=if(kind==OperationalKind.ASSET && record.serverVersion!=null) vm.depreciationOf(record.greenhouseId,record.id) else null}
            // The server refuses to cancel an asset with active depreciation (asset_in_use); say why instead of offering it.
            val depreciated=depreciation.orEmpty().any {it.optString("record_state")=="active"}
            if(kind==OperationalKind.ASSET && record.serverVersion!=null) AssetDepreciation(depreciation,context)
            com.inofarm.jogja.feature.RecordActions(buildList {
                if(editable) add {
                    FarmActionRow(when {
                        record.serverVersion == null -> "Lanjutkan draf"
                        kind == OperationalKind.SALE -> "Ubah penjualan dan pembayaran"
                        else -> "Koreksi catatan"
                    }, "Versi sebelumnya tetap ada di riwayat",
                        FarmIcon.Edit, Modifier.testTag("finance-edit"), enabled=!state.busy) {onEdit(record,reviewable)}
                }
                // Catat aset (Fase 2): the nota belongs to the asset's payment, offered once the server takes files.
                if(buyPayment!=null && attachments!=null && buyReceipts) add {
                    FarmActionRow("Tambah foto nota", "Foto nota pembelian aset ini", FarmIcon.Attach, Modifier.testTag("history-asset-attachments")) {attachments(buyPayment!!)}
                }
                if(attach!=null) add {
                    if(spend) FarmActionRow("Tambah foto nota", "Foto nota belanja ini", FarmIcon.Attach, Modifier.testTag("history-attachments")) {attach(record)}
                    else FarmActionRow("Lampiran dan bukti", "Foto nota atau dokumen pendukung", FarmIcon.Attach, Modifier.testTag("history-attachments")) {attach(record)}
                }
                if(record.serverVersion!=null) add {
                    FarmActionRow(if(state.auditLoading) "Memuat…" else "Riwayat perubahan", "Siapa mengubah apa dan kapan", FarmIcon.Schedule,
                        Modifier.testTag("history-audit"), enabled=!state.auditLoading) {vm.audit()}
                }
                if(cancellable && depreciated) add {
                    FarmActionRow("Batalkan catatan", "Sudah disusutkan. Buka kembali musimnya dulu untuk membatalkan aset ini.", FarmIcon.Trash,
                        Modifier.testTag("history-cancel"), enabled=false, destructive=true) {}
                } else if(cancellable) add {
                    FarmActionRow("Batalkan catatan", "Catatan tetap ada di riwayat dan tidak dihitung lagi", FarmIcon.Trash,
                        Modifier.testTag("history-cancel"), enabled=!state.busy, destructive=true) {cancelReview=record}
                }
            })
        } else if(cancellable) OutlinedButton(onClick={cancelReview=record},enabled=!state.busy,modifier=Modifier.fillMaxWidth().testTag("history-cancel")) {Text("Batalkan catatan")}
        if(record.serverVersion!=null) {
            if(!manager) OutlinedButton(onClick={vm.audit()},enabled=!state.auditLoading,modifier=Modifier.fillMaxWidth().testTag("history-audit")) {Text(if(state.auditLoading) "Memuat…" else "Lihat riwayat perubahan")}
            state.audit?.let {audit ->
                Text("Diperbarui ${timeLabel(Instant.ofEpochMilli(audit.fetchedAt).toString())}",style=MaterialTheme.typography.bodySmall)
                if(audit.cached) Notice("Menampilkan data tersimpan. Belum bisa memperbarui.")
                audit.entries.forEach {entry -> AuditCard(entry,record,session,context,kind)}
                if(audit.cursor!=null) TextButton(onClick={vm.audit(true)},enabled=!state.auditLoading,modifier=Modifier.fillMaxWidth()) {Text("Muat lagi")}
            }
        }
        state.archives.forEachIndexed {index,body ->
            var expanded by rememberSaveable(record.id,index) {mutableStateOf(false)}
            TextButton(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth().testTag("history-archive-$index")) {Text("Isian lama yang disimpan ${index+1}")}
            if(expanded) RecordFacts(record.copy(body=body),session,context,kind)
        }
    }
    cancelReview?.let {reviewed ->
        val siblings=when(kind) {OperationalKind.EXPENSE -> batchSiblings(reviewed,context);OperationalKind.ASSET -> assetBatchSiblings(reviewed,context);else -> emptyList()}
        if(siblings.isEmpty()) ReasonDialog("Batalkan catatan?","Catatan tetap ada di riwayat.","Batalkan catatan",state.busy,onDismiss={cancelReview=null},onConfirm={vm.cancel(reviewed,it);cancelReview=null})
        else BatchCancelDialog(reviewed,siblings,context,state.busy,onDismiss={cancelReview=null}) {reason,whole -> vm.cancel(reviewed,reason,whole);cancelReview=null}
    }
}

/** Other active payments of the same Semua GH Belanja, from the device cache. Old payments have no batch. */
internal fun batchSiblings(record:LocalRecord,context:CultivationUiState):List<JSONObject> {
    val body=record.body
    if(!com.inofarm.jogja.feature.expenses.isSpendBody(body) || body.isNull("entry_batch_id")) return emptyList()
    val batch=body.optString("entry_batch_id").takeIf {it.isNotBlank()} ?: return emptyList()
    return context.expenses.filter {!it.isNull("entry_batch_id") && it.optString("entry_batch_id")==batch && it.optString("id")!=record.id && it.optString("record_state")=="active"}
}

/** Other active assets of the same Semua GH purchase (Catat aset), from the device cache. */
internal fun assetBatchSiblings(record:LocalRecord,context:CultivationUiState):List<JSONObject> {
    val body=record.body
    if(body.optString("origin")!="auto" || body.isNull("entry_batch_id")) return emptyList()
    val batch=body.optString("entry_batch_id").takeIf {it.isNotBlank()} ?: return emptyList()
    return context.assets.filter {!it.isNull("entry_batch_id") && it.optString("entry_batch_id")==batch && it.optString("id")!=record.id && it.optString("record_state")=="active"}
}

/** "Penyusutan per musim" of an asset: season, amount and status, from the device cache. */
@Composable private fun AssetDepreciation(rows:List<JSONObject>?,context:CultivationUiState) {
    FarmPanel(title="Penyusutan per musim") {
        Column(Modifier.testTag("asset-depreciation"),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            when {
                rows==null -> Text("Memuat…",style=MaterialTheme.typography.bodyMedium)
                rows!!.isEmpty() -> Text("Belum ada. Penyusutan dicatat otomatis saat musim greenhouse ini ditutup.",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                else -> rows!!.forEach {row ->
                    val season=context.seasons.find {it.optString("id")==row.optString("season_id")}?.optString("name")?.takeIf {it.isNotBlank()} ?: "Musim"
                    val active=row.optString("record_state")=="active"
                    com.inofarm.jogja.core.design.FarmFact(season,"${runCatching {com.inofarm.jogja.core.design.FarmFormat.money(java.math.BigDecimal(row.optString("amount")))}.getOrDefault(row.optString("amount"))}${if(active) "" else " · dibatalkan (musim dibuka lagi)"}",Modifier.testTag("asset-depreciation-row"))
                }
            }
        }
    }
}

/** Cancel for a Belanja split over several greenhouses: all of them, or only this one. The note stays optional. */
@Composable private fun BatchCancelDialog(record:LocalRecord,siblings:List<JSONObject>,context:CultivationUiState,busy:Boolean,onDismiss:()->Unit,onConfirm:(String,Boolean)->Unit) {
    var reason by rememberSaveable(record.id) {mutableStateOf("")}
    var choice by rememberSaveable(record.id) {mutableStateOf<String?>(null)}
    val names=siblings.map {row -> context.greenhouses.find {it.optString("id")==row.optString("greenhouse_id")}?.optString("name")?.takeIf {it.isNotBlank()} ?: "greenhouse lain"}.distinct()
    AlertDialog(onDismissRequest={if(!busy) onDismiss()},title={Text("Batalkan catatan?")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("${if(record.kind=="asset") "Aset" else "Belanja"} ini juga dicatat di ${names.joinToString(", ")}. Catatan tetap ada di riwayat.")
        com.inofarm.jogja.feature.FarmRadioCards("Yang dibatalkan",choice,listOf(Triple("all","Batalkan semua GH","${names.joinToString(", ")} ikut dibatalkan"),
            Triple("one","Hanya GH ini","Greenhouse lain tetap tercatat")),"history-cancel-scope") {choice=it}
        FinanceField("Catatan (opsional)",reason,{reason=it},"history-action-reason",singleLine=false)
    }},confirmButton={TextButton(onClick={onConfirm(reason,choice=="all")},enabled=!busy && choice!=null && reason.length<=1000,modifier=Modifier.testTag("history-action-confirm")) {Text("Batalkan catatan")}},
        dismissButton={TextButton(onClick=onDismiss,enabled=!busy) {Text("Batal")}})
}

@Composable private fun AuditCard(entry:AuditEntry,record:LocalRecord,session:FinanceSession,context:CultivationUiState,kind:OperationalKind) {
    var expanded by rememberSaveable(entry.id) {mutableStateOf(false)}
    OutlinedCard(Modifier.fillMaxWidth().animateContentSize(tween(FarmMotion.State))) {Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("${when(entry.action) {"create" -> "Pencatatan";"update" -> "Koreksi";"cancel" -> "Pembatalan";else -> "Perubahan"}}${if(session.role==UserRole.MANAGER) " · versi ${entry.version}" else ""}",fontWeight=FontWeight.SemiBold)
        Text("${entry.actor} · ${timeLabel(entry.at)}");if(entry.reason.isNotBlank()) Text("Catatan: ${entry.reason}")
        TextButton(onClick={expanded=!expanded}) {Text(if(expanded) "Tutup perubahan" else "Lihat sebelum dan sesudah")}
        if(expanded) {Text("Sebelum",fontWeight=FontWeight.Bold);entry.before?.let {RecordFacts(record.copy(body=it,serverVersion=entry.version-1),session,context,kind)} ?: Text("Belum ada catatan.")
            HorizontalDivider();Text("Sesudah",fontWeight=FontWeight.Bold);entry.after?.let {RecordFacts(record.copy(body=it,serverVersion=entry.version),session,context,kind)}}
    }}
}

@Composable private fun ConflictReview(reviewed:LocalRecord,session:FinanceSession,context:CultivationUiState,busy:Boolean,message:String?,onResolve:(Boolean,String,String)->Unit,onClose:()->Unit,kind:OperationalKind) {
    var reason by rememberSaveable(reviewed.id,reviewed.revision,reviewed.serverVersion) {mutableStateOf("")}
    var policy by rememberSaveable(reviewed.id,reviewed.revision,reviewed.serverVersion) {mutableStateOf("")}
    var useServer by remember {mutableStateOf(false)}
    val worker=session.role==UserRole.WORKER
    // A worker is never asked for the reference: it is refreshed only when the event time differs from the server revision.
    val chosenPolicy=if(worker) CorrectionReference.policyBetween(reviewed.body.optString("occurred_at").takeIf {it.isNotBlank()},reviewed.serverBody?.optString("occurred_at")) else policy
    if (worker) {
        val server = reviewed.serverBody
        val line = workerRecordLine(reviewed, kind, context, emptyMap(), mine = false)
        val page = ConflictPage(line.house.orEmpty(), session.name, RecordFactsRows.of(listOf(reviewed), kind, context),
            server?.optString("recorded_by_name")?.takeIf(String::isNotBlank).orEmpty(),
            server?.let { RecordFactsRows.of(listOf(reviewed.copy(body = it)), kind, context) }.orEmpty(), ready = server != null)
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                ConflictPageView(page, reason, busy, message, { reason = it }, { useServer = true },
                    { onResolve(true, reason, chosenPolicy) }, worker = true,
                    canKeep = reason.isNotBlank() && (kind.financial || chosenPolicy.isNotBlank()))
            }
            BotanicalLink("Kembali", "conflict-back", enabled = !busy, click = onClose)
        }
        if (useServer) BotanicalDialog("Pakai data terbaru?", "Isian Anda diganti dengan data terbaru. Isian lama tetap ada di riwayat.",
            "Pakai data terbaru", "Kembali", { useServer = false; onResolve(false, "", "") }, { useServer = false },
            confirmTag = "conflict-confirm-server", danger = false)
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical=16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        com.inofarm.jogja.core.design.FarmPageTitle("Catatan ini baru diubah di HP lain")
        FarmFormSection(if(worker) "Isian saya" else "Isian saya · versi ${reviewed.baseVersion ?: "belum terkirim"}", icon = FarmIcon.Edit) {
            RecordFacts(reviewed,session,context,kind)
        }
        FarmFormSection(if(worker) "Data terbaru" else "Data terbaru · versi ${reviewed.serverVersion ?: "belum tersedia"}", icon = FarmIcon.Report) {
            reviewed.serverBody?.let {RecordFacts(reviewed.copy(body=it),session,context,kind)} ?: Notice("Data terbaru belum tersedia. Perbarui lalu buka perbandingan lagi.",true)
        }
        FinanceField(if(session.role==UserRole.MANAGER) "Catatan (opsional)" else "Alasan memakai isian saya",reason,{reason=it},"conflict-reason",singleLine=false)
        if(!kind.financial && !worker) Choice("Acuan untuk koreksi",policy,listOf(JSONObject().put("id","preserve").put("name","Pertahankan acuan historis"),JSONObject().put("id","refresh").put("name","Nilai ulang dengan acuan terkini")),"conflict-policy") {policy=it}
        message?.let {Notice(it,true)}
        Button(onClick={onResolve(true,reason,chosenPolicy)},enabled=!busy && (session.role==UserRole.MANAGER || reason.isNotBlank()) && (kind.financial || chosenPolicy.isNotBlank()) && reviewed.serverBody!=null,modifier=Modifier.fillMaxWidth().testTag("conflict-keep-local")) {Text("Pakai isian saya")}
        OutlinedButton(onClick={useServer=true},enabled=!busy && reviewed.serverBody!=null,modifier=Modifier.fillMaxWidth().testTag("conflict-use-server")) {Text("Pakai data terbaru")}
        TextButton(onClick=onClose,enabled=!busy,modifier=Modifier.fillMaxWidth()) {Text("Kembali")}
    }
    if(useServer) AlertDialog(onDismissRequest={useServer=false},title={Text("Pakai data terbaru?")},text={Text("Isian Anda diganti dengan data terbaru. Isian lama tetap ada di riwayat.")},confirmButton={TextButton(onClick={useServer=false;onResolve(false,"","")},modifier=Modifier.testTag("conflict-confirm-server")) {Text("Pakai data terbaru")}},dismissButton={TextButton(onClick={useServer=false}) {Text("Kembali")}})
}

@Composable fun SeasonActions(season:JSONObject,busy:Boolean,message:String?,onAction:(JSONObject,String)->Unit) {
    var reviewed by remember {mutableStateOf<JSONObject?>(null)}
    val open=season.optString("status")=="open"
    Text("Musim ${if(open) "terbuka" else "ditutup"}",style=MaterialTheme.typography.bodySmall)
    OutlinedButton(onClick={reviewed=JSONObject(season.toString())},enabled=!busy,modifier=Modifier.fillMaxWidth().testTag("finance-season-transition")) {Text(if(open) "Tutup musim" else "Buka musim")}
    message?.let {Notice(it)}
    reviewed?.let {snapshot -> ReasonDialog(if(snapshot.getString("status")=="open") "Tutup musim?" else "Buka musim?",if(snapshot.getString("status")=="open") "Catatan baru ditahan sampai musim dibuka lagi." else "Catatan baru bisa dibuat lagi.",if(snapshot.getString("status")=="open") "Tutup musim" else "Buka musim",busy,onDismiss={reviewed=null},onConfirm={onAction(snapshot,it);reviewed=null})}
}

@Composable internal fun ReasonDialog(title:String,description:String,action:String,busy:Boolean,onDismiss:()->Unit,onConfirm:(String)->Unit) {
    var reason by rememberSaveable(title) {mutableStateOf("")}
    AlertDialog(onDismissRequest={if(!busy) onDismiss()},title={Text(title)},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(description);FinanceField("Catatan (opsional)",reason,{reason=it},"history-action-reason",singleLine=false)
    }},confirmButton={TextButton(onClick={onConfirm(reason)},enabled=!busy && reason.length<=1000,modifier=Modifier.testTag("history-action-confirm")) {Text(action)}},dismissButton={TextButton(onClick=onDismiss,enabled=!busy) {Text("Batal")}})
}

@Composable internal fun RecordFacts(record:LocalRecord,session:FinanceSession,context:CultivationUiState,kind:OperationalKind) {
    when(kind) {
        OperationalKind.ACTIVITY -> ActivityFacts(record,session,context)
        OperationalKind.HARVEST -> HarvestFacts(record,session,context)
        OperationalKind.EXPENSE,OperationalKind.COST_ALLOCATION -> FinancialFacts(record,context)
        OperationalKind.ASSET,OperationalKind.DEPRECIATION -> com.inofarm.jogja.feature.assets.AssetFacts(record,context)
        OperationalKind.SALE -> com.inofarm.jogja.feature.sales.SaleFacts(record,context)
    }
}

@Composable private fun Faded(alpha: () -> Float, content: @Composable () -> Unit) {
    Box(Modifier.graphicsLayer { this.alpha = alpha() }) { content() }
}

/** A greenhouse in the Riwayat filter: "GH3 (nonaktif)" once it is turned off. */
internal fun greenhouseChoiceName(row: JSONObject): String =
    row.optString("name") + if (row.optBoolean("active", true)) "" else " (nonaktif)"
