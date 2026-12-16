package com.inofarm.jogja.feature.farmseason

import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.harvest.kg2
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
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
internal data class SeasonReportRow(val season: FarmSeason, val archiveId: String?, val harvested: java.math.BigDecimal?, val copy: Int)

/**
 * The newest copy of every closed farm season, with its harvest read from that copy.
 * shortcut: two requests per closed season; fine for a farm with a handful of seasons, add a server list if it grows to dozens.
 */
private suspend fun reportRows(session: FinanceSession, ticket: Long, repository: FarmSeasonRepository): List<SeasonReportRow> = coroutineScope {
    SeasonReportList.closed(repository.list(session, ticket).seasons).map { season ->
        async {
            val newest = repository.archives(session, ticket, season.id).maxByOrNull { it.closedVersion }
            val copy = newest?.let { repository.archive(session, ticket, it.id) }
            val totals = copy?.optJSONObject("snapshot")?.optJSONObject("harvest")?.optJSONObject("totals")
            SeasonReportRow(season, newest?.id, totals?.let { t -> listOf("saleable_kg", "defective_kg", "unknown_kg").fold(java.math.BigDecimal.ZERO) { sum, key -> sum + (t.optString(key).toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO) } },
                copy?.optInt("copy_number", 1) ?: 0)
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
    rememberShellBar("Laporan musim", null, "Kembali", "season-report-list-back", onBack = onBack)
    val shown = rows
    when {
        shown != null -> ReportListPage(shown.map { row -> ReportListRow(row.season.id, row.season.name, listOfNotNull("Ditutup ${closedAtLabel(row.season.closedAt)}", row.harvested?.kg2(), row.copy.takeIf { it > 0 }?.let { "Salinan ke-$it" }).joinToString(" · ")) }, missing) { id ->
            shown.first { it.season.id == id }.archiveId?.let(onOpen) ?: run { missing = true } }
        failure != null -> Column { BotanicalBanner(failure.orEmpty(), BannerTone.Bad, title = "Laporan belum bisa dibuka"); BotanicalLink("Coba lagi", "season-report-retry") { failure = null; attempt++ } }
        else -> FarmSkeleton("Memuat laporan musim…", tag = "season-report-loading") { SkeletonRows(2, 88.dp) }
    }
}
