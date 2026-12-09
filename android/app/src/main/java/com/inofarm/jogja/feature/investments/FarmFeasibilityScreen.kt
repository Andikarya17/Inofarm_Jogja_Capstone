package com.inofarm.jogja.feature.investments

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.FinanceDateField
import com.inofarm.jogja.feature.FinanceField
import com.inofarm.jogja.feature.LocalCanopyForm
import com.inofarm.jogja.feature.farmseason.FarmSeasonErrors
import com.inofarm.jogja.feature.rememberShellBar
import kotlinx.coroutines.CancellationException
import java.io.IOException

private sealed interface FeasibilityState {
    /** Nothing asked for: an input needs fixing first. */
    data object Idle : FeasibilityState
    data object Loading : FeasibilityState
    data class Failed(val message: String) : FeasibilityState
    /** [input] is what was calculated: once the fields differ, these numbers no longer answer them. */
    data class Ready(val view: FarmFeasibilityView, val input: FeasibilityInput) : FeasibilityState
}

/**
 * Kelayakan kebun (Fase 4): capital, cash per year and NPV/IRR/payback of the whole farm. The server computes it on
 * every read, so the screen keeps no result: a new calculation clears the old numbers before asking.
 */
@Composable
internal fun FarmFeasibilityScreen(session: FinanceSession, ticket: Long, repository: FarmFeasibilityRepository, onBack: () -> Unit) {
    var input by remember { mutableStateOf(LastFeasibilityInput.of(session.scope.key)) }
    var errors by remember { mutableStateOf(emptyMap<String, String>()) }
    var state by remember { mutableStateOf<FeasibilityState>(FeasibilityState.Loading) }
    var automaticBase by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val focus = LocalFocusManager.current
    LaunchedEffect(attempt) {
        val asked = input
        errors = asked.validation()
        if (errors.isNotEmpty()) {
            state = FeasibilityState.Idle
            return@LaunchedEffect
        }
        state = FeasibilityState.Loading
        state = try {
            val view = FarmFeasibilityView.from(repository.load(session, ticket, asked))
            if (asked.baseDate.isBlank()) automaticBase = view.baseDate
            FeasibilityState.Ready(view, asked)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            FeasibilityState.Failed(
                if (error is IOException) "Butuh koneksi internet untuk menghitung kelayakan." else FarmSeasonErrors.message(error)
            )
        }
    }
    fun edit(next: FeasibilityInput) {
        input = next
        LastFeasibilityInput.remember(session.scope.key, next)
    }

    val inBar = rememberShellBar("Kelayakan kebun", null, "Kembali ke Keuangan", "farm-feasibility-back", onBack = onBack)
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().testTag("farm-feasibility")) {
        if (!inBar) Row(Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).padding(horizontal = FarmSpace.Tiny), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack, Modifier.testTag("farm-feasibility-back")) { FarmControlIcon(FarmIcon.ChevronLeft, "Kembali ke Keuangan") }
            Text("Kelayakan kebun", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(letterSpacing = (-0.2).sp), fontWeight = FontWeight.Bold)
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = if (inBar) 0.dp else FarmSpace.Page)
            .padding(top = FarmSpace.Tiny, bottom = FarmSpace.Section), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            FarmPanel(title = "Isian") {
                CompositionLocalProvider(LocalCanopyForm provides true) {
                    FinanceDateField("Tanggal mulai hitung", input.baseDate, { edit(input.copy(baseDate = it)) }, "farm-feasibility-date",
                        error = errors["base_date"],
                        hint = if (input.baseDate.isNotBlank()) null
                            else automaticBase?.let { "Otomatis: musim pertama, ${FarmFormat.date(it)}" } ?: "Otomatis: musim pertama")
                    FinanceField("Jumlah tahun", input.years, { edit(input.copy(years = it)) }, "farm-feasibility-years",
                        errors["years"], KeyboardType.Number)
                    FinanceField("Bunga per tahun (%)", input.ratePercent, { edit(input.copy(ratePercent = it)) }, "farm-feasibility-rate",
                        errors["rate_percent"], KeyboardType.Decimal, hint = "Misalnya bunga deposito atau pinjaman yang jadi pembanding.")
                    FinanceField("Perkiraan kas per tahun (Rp)", input.projection, { edit(input.copy(projection = it)) }, "farm-feasibility-projection",
                        errors["projection"], KeyboardType.Decimal, visual = IdrGrouping,
                        hint = "Untuk tahun yang belum lewat: perkiraan penjualan dikurangi biaya musim tanpa penyusutan, setahun.")
                }
                Button(
                    onClick = { focus.clearFocus(); attempt++ },
                    enabled = state != FeasibilityState.Loading,
                    shape = FarmShape.Control,
                    modifier = Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).testTag("farm-feasibility-calculate")
                ) { Text("Hitung", fontWeight = FontWeight.Bold) }
            }
            when (val shown = state) {
                FeasibilityState.Idle -> Unit
                FeasibilityState.Loading -> Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "Menghitung kelayakan" },
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(3) { Box(Modifier.fillMaxWidth().height(88.dp).background(colors.surfaceVariant, FarmShape.Card)) }
                }
                is FeasibilityState.Failed -> FailureBar(shown.message) { attempt++ }
                is FeasibilityState.Ready -> if (shown.input != input) {
                    Text("Isian berubah. Tekan Hitung untuk melihat hasilnya.", Modifier.testTag("farm-feasibility-stale"),
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                } else if (!shown.view.hasData) {
                    FarmEmptyState(FarmIcon.Investment, "Belum ada musim kebun", "Kelayakan dihitung dari musim, penjualan dan aset yang sudah dicatat.")
                } else {
                    Results(shown.view)
                    InitialOutlay(shown.view)
                    CashPerYear(shown.view.years)
                }
            }
        }
    }
}

@Composable
private fun FailureBar(message: String, onRetry: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Coba lagi", onClick = onRetry).testTag("farm-feasibility-retry"),
        shape = FarmShape.Control, color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer
    ) {
        Row(Modifier.padding(FarmSpace.Medium).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            FarmControlIcon(FarmIcon.AlertTriangle, null)
            Column(Modifier.weight(1f)) {
                Text(message, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text("Coba lagi", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** A name and its figure on one line; the figure moves under the name when both do not fit (large fonts, 360 dp). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NameAndFigure(modifier: Modifier = Modifier, name: @Composable () -> Unit, figure: @Composable () -> Unit) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(Modifier.padding(end = FarmSpace.Medium).align(Alignment.CenterVertically)) { name() }
        Box(Modifier.align(Alignment.CenterVertically)) { figure() }
    }
}

@Composable
private fun figureStyle() = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum")

@Composable
private fun Results(view: FarmFeasibilityView) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    FarmPanel(Modifier.testTag("farm-feasibility-result"), title = "Hasil") {
        view.metrics.forEachIndexed { index, metric ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                NameAndFigure(
                    name = { Text(metric.label, style = MaterialTheme.typography.bodyMedium) },
                    figure = { Text(metric.value, style = figureStyle(), fontWeight = FontWeight.Bold) }
                )
                metric.reason?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted) }
            }
        }
        view.conclusion?.let { Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) }
        Text("Bahan pertimbangan, bukan keputusan otomatis. Tahun yang belum lewat memakai perkiraan Anda.",
            style = MaterialTheme.typography.bodySmall, color = muted)
    }
}

@Composable
private fun InitialOutlay(view: FarmFeasibilityView) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    FarmPanel(title = "Modal awal") {
        Text(view.initialTotal, style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
        if (view.assets.isEmpty()) Text("Belum ada aset tercatat. Catat lewat Catat → Uang keluar → Beli aset.",
            style = MaterialTheme.typography.bodyMedium, color = muted)
        view.assets.forEach { asset ->
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            NameAndFigure(
                Modifier.semantics(mergeDescendants = true) {},
                name = {
                    Column {
                        Text(asset.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(asset.date, style = MaterialTheme.typography.bodySmall, color = muted)
                    }
                },
                figure = { Text(asset.cost, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")) }
            )
        }
    }
}

@Composable
private fun CashPerYear(years: List<FeasibilityYear>) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    FarmPanel(title = "Arus kas per tahun") {
        years.forEachIndexed { index, year ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(FarmSpace.Tiny)) {
                Text(year.title, style = MaterialTheme.typography.titleSmall)
                NameAndFigure(
                    name = { FarmStatusChip(year.label, tone = if (year.label == "Data") FarmTone.Good else FarmTone.Neutral) },
                    figure = { Text(year.amount, style = figureStyle(), fontWeight = FontWeight.Bold) }
                )
                year.breakdown?.let { Text(it, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = muted) }
                year.seasons?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted) }
                year.reasons.forEach { FarmAttention(it) }
            }
        }
    }
}
