package com.inofarm.jogja.feature.history

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.inofarm.jogja.core.contracts.OperationalKind
import com.inofarm.jogja.core.database.LocalHistoryFilter
import com.inofarm.jogja.core.design.BotanicalSheet
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.farmseason.FarmSeason
import com.inofarm.jogja.feature.harvest.varietyName
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Riwayat of the manager: five kinds over one filter. [seasons] is null until the season list has loaded. Each kind
 * reads its own cached records; opening one is the shell's job, through the kind's [HistoryViewModel] selection.
 */
@Composable
internal fun ManagerHistory(session: FinanceSession, context: CultivationUiState, seasons: List<FarmSeason>?, kind: HistoryKind, pick: HistoryPick,
    queue: List<com.inofarm.jogja.core.database.QueuedOperation>,
    vms: Map<OperationalKind, HistoryViewModel>, states: Map<OperationalKind, HistoryUiState>, onKind: (HistoryKind) -> Unit, onPick: (HistoryPick) -> Unit,
    onTrend: () -> Unit, onRecap: () -> Unit, onPayments: () -> Unit, onAssets: () -> Unit) {
    val vm = vms.getValue(kind.record)
    val state = states.getValue(kind.record)
    val running = remember(seasons) { seasons?.filter { it.open }?.map { it.id }?.toSet() }
    val options = remember(context, seasons) { HistoryOptions.of(context, seasons.orEmpty()) }
    val today = LocalDate.now(ActivityDraft.WIB)
    LaunchedEffect(kind, pick, running, context.seasons, context.groups, today) {
        val filter = HistoryQuery.filter(kind, pick, running, context.seasons, context.groups, { varietyName(context, it) }, today)
        val rows = context.seasons
        vm.applyPick(listOf(kind, pick, running), filter, if (!HistoryQuery.needsBody(kind, pick)) null else { record, checks -> HistoryQuery.keeps(kind, pick, running, rows, record, checks) })
    }
    // Keuangan lists the same payments and sales without this filter; a record opened from here keeps it for the way back.
    val selected by rememberUpdatedState(state.selected)
    if (kind.record.financial) DisposableEffect(kind) { onDispose { if (selected == null) vm.applyPick(null, LocalHistoryFilter(), null) } }
    val days = remember(kind, state.records, state.checks, context) { historyDays(kind, state.records, context, state.checks) }
    LaunchedEffect(days, state.hasMore, state.loading) { if (days.isEmpty() && state.hasMore && !state.loading) vm.more() }
    var exporting by rememberSaveable(session.scope.key, kind) { mutableStateOf(false) }
    val canExport = kind == HistoryKind.Activity && session.role == com.inofarm.jogja.core.contracts.UserRole.MANAGER
    if (canExport && exporting) ActivityExportSheet(vm, options, seasons, pick, queue) {
        vm.export.reset()
        exporting = false
    }
    var filtering by rememberSaveable { mutableStateOf(false) }
    val updated = context.lastSyncedAt?.let { Instant.ofEpochMilli(it).atZone(ActivityDraft.WIB).format(DateTimeFormatter.ofPattern("HH.mm")) }
    HistoryPageView(HistoryPage(kind, days, historyScopeText(pick, options, { id -> context.greenhouses.find { it.optString("id") == id }?.optString("name") }, updated), pick.count,
        saleNote = if (kind == HistoryKind.Sale && state.loaded) saleSummary(state.records) else null, loading = state.loading || !state.loaded, error = state.loadError,
        notice = if (session.expired()) "Sesi berakhir. Masuk lagi untuk mengirim catatan. Draf tetap bisa disimpan." else context.message?.takeUnless { it == "Semua sudah terbaru." },
        hasMore = state.hasMore),
        HistoryActions(onKind, { filtering = true }, { onPick(HistoryPick()) }, { line ->
            if (line.batch != null && kind.record == OperationalKind.ACTIVITY) vm.selectEntry(line.batch, line.id) else vm.select(line.id)
        }, onTrend, onRecap, onPayments, onAssets, vm::more, vm::reload, if (canExport) ({ exporting = true }) else null), rememberLazyListState())
    if (filtering) BotanicalSheet(false, { filtering = false }) {
        HistoryFilterBody(pick, options, { filtering = false }) { filtering = false; onPick(it) }
    }
}
