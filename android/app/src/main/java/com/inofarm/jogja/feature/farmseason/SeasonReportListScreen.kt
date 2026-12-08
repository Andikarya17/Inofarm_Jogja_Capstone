package com.inofarm.jogja.feature.farmseason

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.Notice
import com.inofarm.jogja.feature.rememberShellBar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.IOException

internal object SeasonReportList {
    /** Laporan musim exist only for closed farm seasons; the newest close first. */
    fun closed(seasons: List<FarmSeason>): List<FarmSeason> =
        seasons.filter { !it.open }.sortedWith(compareByDescending<FarmSeason> { it.closedAt.orEmpty() }.thenByDescending { it.startDate })
}

/** One closed farm season and its newest copy; [archiveId] is null for a season closed before copies were written. */
internal data class SeasonReportRow(val season: FarmSeason, val archiveId: String?, val farmTc: String?)

/**
 * The newest copy of every closed farm season, with its TC kebun read from that copy.
 * shortcut: two requests per closed season; fine for a farm with a handful of seasons, add a server list if it grows to dozens.
 */
private suspend fun reportRows(session: FinanceSession, ticket: Long, repository: FarmSeasonRepository): List<SeasonReportRow> = coroutineScope {
    SeasonReportList.closed(repository.list(session, ticket).seasons).map { season ->
        async {
            val newest = repository.archives(session, ticket, season.id).maxByOrNull { it.closedVersion }
            val farm = newest?.let { repository.archive(session, ticket, it.id).optJSONObject("snapshot")?.optJSONObject("finance")
                ?.optJSONObject("cost_sheet")?.optJSONObject("farm") }
            SeasonReportRow(season, newest?.id, farm?.takeUnless { it.isNull("tc") }?.optString("tc"))
        }
    }.awaitAll()
}

/**
 * Laporan musim (Fase 3): the closed farm seasons, each opening its newest frozen copy. A report is made when the
 * season is closed on its season page, so this list only reads.
 */
@Composable
internal fun SeasonReportListScreen(session: FinanceSession, ticket: Long, repository: FarmSeasonRepository, onOpen: (String) -> Unit, onBack: () -> Unit) {
    var rows by remember { mutableStateOf<List<SeasonReportRow>?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var missing by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        try {
            rows = reportRows(session, ticket, repository); failure = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure = if (error is IOException) "Belum bisa memuat laporan. Periksa internet lalu coba lagi." else FarmSeasonErrors.message(error)
        }
    }
    val inBar = rememberShellBar("Laporan musim", null, "Kembali ke Beranda", "season-report-list-back", onBack = onBack)
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().testTag("season-report-list")) {
        if (!inBar) Row(Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).padding(horizontal = FarmSpace.Tiny), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack, Modifier.testTag("season-report-list-back")) { FarmControlIcon(FarmIcon.ChevronLeft, "Kembali ke Beranda") }
            Text("Laporan musim", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(letterSpacing = (-0.2).sp), fontWeight = FontWeight.Bold)
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = if (inBar) 0.dp else FarmSpace.Page)
            .padding(top = FarmSpace.Tiny, bottom = FarmSpace.Section), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val shown = rows
            when {
                failure != null && shown == null -> FarmEmptyState(FarmIcon.Report, "Laporan belum bisa dibuka", failure.orEmpty(), tone = FarmTone.Amber,
                    action = "Coba lagi" to { failure = null; attempt++ }, actionTag = "season-report-retry")
                shown == null -> Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "Memuat laporan musim" },
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(2) { Box(Modifier.fillMaxWidth().height(88.dp).background(colors.surfaceVariant, FarmShape.Card)) }
                }
                shown.isEmpty() -> FarmEmptyState(FarmIcon.Report, "Belum ada musim yang ditutup",
                    "Laporan musim dibuat otomatis saat musim kebun ditutup di halaman musim.")
                else -> {
                    if (missing) Notice("Laporan untuk musim ini belum ada. Buka lalu tutup lagi musimnya untuk membuatnya.", true)
                    Surface(Modifier.farmCardShadow().fillMaxWidth(), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
                        Column {
                            shown.forEachIndexed { index, row ->
                                if (index > 0) HorizontalDivider(color = colors.surfaceVariant)
                                ReportRow(row) { row.archiveId?.let(onOpen) ?: run { missing = true } }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Name, when it closed, and the two figures the report is about; text wraps rather than truncates at large font sizes. */
@Composable
private fun ReportRow(row: SeasonReportRow, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Buka laporan") { onOpen() }.testTag("season-report-${row.season.id}")
        .heightIn(min = 64.dp).padding(horizontal = FarmSpace.Large, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        FarmIconTile(FarmIcon.Report, tone = FarmTone.Good, size = 36.dp, shape = RoundedCornerShape(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(row.season.name, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold)
            Text("Ditutup ${closedAtLabel(row.season.closedAt)}", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
            Text("TC kebun ${FarmFormat.money(row.farmTc)} · Penjualan ${FarmFormat.money(row.season.salesAmount)}",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, fontFeatureSettings = "tnum"), fontWeight = FontWeight.SemiBold)
        }
        Box(Modifier.size(18.dp)) {
            CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) { FarmControlIcon(FarmIcon.ChevronRight, null) }
        }
    }
}
