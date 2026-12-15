package com.inofarm.jogja.feature.investments

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.ShellBleed
import com.inofarm.jogja.feature.rememberShellBar
import com.inofarm.jogja.feature.farmseason.FarmSeasonErrors
import com.inofarm.jogja.feature.financehome.ButtonPair
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.IOException

/** What the page shows besides the typed values: [result] stays on screen, dimmed by nothing, while a new one is [loading]. */
internal class FeasibilityPageView(val result: FarmFeasibilityView?, val loading: Boolean, val failure: String?)

/** Kelayakan kebun (069): typed rate and projection, cash per year, the four indicators and one conclusion. */
@Composable
internal fun FeasibilityPage(input: FeasibilityInput, errors: Map<String, String>, view: FeasibilityPageView, edit: (FeasibilityInput) -> Unit, retry: () -> Unit) {
    val c = botanical
    val result = view.result
    Column(Modifier.fillMaxSize().testTag("farm-feasibility").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        Text("Menghitung apakah kas kebun menutup modal awal dan bunganya. Tidak ada angka bawaan: isi sesuai keadaan kebun.", Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp), style = Type.note, color = c.muted)
        BotanicalFormCard {
            // The server adds up the recorded assets, so the outlay is read here and typed in Beli aset.
            BotanicalField("Modal awal", result?.outlay.orEmpty(), {}, "farm-feasibility-outlay", placeholder = "0", enabled = false, prefix = "Rp",
                hint = if (result != null && result.assets.isEmpty()) "Belum ada aset tercatat. Catat lewat Catat, Uang keluar, Beli aset." else "Jumlah aset yang dicatat di Beli aset.")
            val rate: @Composable () -> Unit = { BotanicalField("Bunga per tahun", input.ratePercent, { edit(input.copy(ratePercent = it.take(8))) }, "farm-feasibility-rate", suffix = "%", error = errors["rate_percent"], keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)) }
            val cash: @Composable () -> Unit = { BotanicalField("Proyeksi kas bersih", input.projection, { edit(input.copy(projection = it.take(24))) }, "farm-feasibility-projection", labelNote = "per tahun", placeholder = "0", prefix = "Rp", visual = IdrGrouping, error = errors["projection"],
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) }
            if (LocalDensity.current.fontScale > 1.3f) { rate(); cash() }
            else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Box(Modifier.weight(1f)) { rate() }; Box(Modifier.weight(1f)) { cash() } }
        }
        view.failure?.let { Spacer(Modifier.height(12.dp)); BotanicalBanner(it, BannerTone.Bad); BotanicalLink("Coba lagi", "farm-feasibility-retry", click = retry) }
        if (result == null) { if (view.loading) FarmSkeleton("Menghitung kelayakan…", Modifier.padding(top = 12.dp), tag = "farm-feasibility-loading") { SkeletonBlock(260.dp); SkeletonBlock(70.dp) }; return@Column }
        if (!result.hasData) { BotanicalPanel(Modifier.padding(top = 12.dp)) { BotanicalEmpty(Glyph.Calc, "Belum ada musim kebun", "Kelayakan dihitung dari musim, penjualan dan aset yang sudah dicatat.", bg = c.honey, ink = c.onHoney) }; return@Column }
        BotanicalFormCard(Modifier.padding(top = 12.dp).testTag("farm-feasibility-cash"), gap = 0.dp) {
            Text("Arus kas", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
            CashRow("Tahun 0 · modal awal", "Sebelum musim pertama", if (result.assets.isEmpty()) "Belum ada" else "-${result.initialTotal}")
            result.years.forEach { HorizontalDivider(color = c.outline); CashRow(it.heading, it.detail, it.amount) }
        }
        result.metrics.chunked(2).forEachIndexed { i, pair ->
            ButtonPair({ Metric(pair[0], it) }, { m -> pair.getOrNull(1)?.let { Metric(it, m) } }, Modifier.padding(top = if (i == 0) 12.dp else 10.dp)) }
        BotanicalBanner(result.verdict, when (result.covers) { true -> BannerTone.Ok; false -> BannerTone.Warn; null -> BannerTone.Info }, Modifier.padding(top = 12.dp).testTag("farm-feasibility-conclusion"), Glyph.Calc)
    }
}

@Composable
private fun CashRow(title: String, detail: String, amount: String) {
    val c = botanical
    val text: @Composable (Modifier) -> Unit = { m -> Column(m) { Text(title, style = Type.kv, color = c.ink); Text(detail, style = Type.caption.copy(lineHeight = 20.5.sp), color = c.muted) } }
    val row = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = 9.dp)
    if (LocalDensity.current.fontScale > 1.4f) Column(row) { text(Modifier); Text(amount, style = Type.kvValue, color = c.ink) }
    else Row(row, horizontalArrangement = Arrangement.spacedBy(12.dp)) { text(Modifier.weight(1f)); Text(amount, style = Type.kvValue, color = c.ink, textAlign = TextAlign.End) }
}

@Composable
private fun Metric(metric: FeasibilityMetric, modifier: Modifier) {
    val c = botanical
    Column(modifier.background(c.surface, RoundedCornerShape(14.dp)).semantics(mergeDescendants = true) {}.padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(metric.label, style = Type.caption, color = c.muted)
        Text(if (metric.reason == null) metric.value else "Belum ada", Modifier.padding(top = 2.dp), style = if (metric.reason == null) Type.cardTitle.copy(fontSize = 17.sp, fontFeatureSettings = "tnum") else Type.action, color = c.ink)
        metric.reason?.let { Text(it, style = Type.caption, color = c.muted) }
    }
}

/** Kelayakan kebun, calculated by the server a moment after the last key; nothing is stored. */
@Composable
internal fun FarmFeasibilityScreen(session: FinanceSession, ticket: Long, repository: FarmFeasibilityRepository, onBack: () -> Unit) {
    // Start day and number of years are the server's: the first season and five years.
    var input by remember { mutableStateOf(LastFeasibilityInput.of(session.scope.key).copy(baseDate = "", years = "5")) }
    var result by remember { mutableStateOf<FarmFeasibilityView?>(null) }
    var loading by remember { mutableStateOf(true) }
    var failure by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val errors = input.validation()
    LaunchedEffect(input, attempt) {
        if (errors.isNotEmpty()) return@LaunchedEffect
        if (result != null) delay(600)
        loading = true
        try { result = FarmFeasibilityView.from(repository.load(session, ticket, input)); failure = null }
        catch (cancelled: CancellationException) { throw cancelled }
        // Old numbers would no longer answer what is typed.
        catch (error: Exception) { result = null; failure = if (error is IOException) "Butuh koneksi internet untuk menghitung kelayakan." else FarmSeasonErrors.message(error) }
        finally { loading = false }
    }
    rememberShellBar("Kelayakan kebun", null, "Kembali ke Keuangan", "farm-feasibility-back", onBack = onBack)
    Box(with(ShellBleed) { Modifier.bleed(LocalShellInset.current) }.fillMaxSize()) {
        FeasibilityPage(input, errors, FeasibilityPageView(result, loading, failure), { input = it; LastFeasibilityInput.remember(session.scope.key, it) }) { attempt++ }
    }
}
