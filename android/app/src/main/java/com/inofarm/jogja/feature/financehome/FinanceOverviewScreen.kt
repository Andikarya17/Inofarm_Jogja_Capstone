package com.inofarm.jogja.feature.financehome

import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.drawBehind
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.Notice
import com.inofarm.jogja.feature.auth.userMessage
import org.json.JSONObject
import java.math.BigDecimal

/** Chart colours from the plan: costs in greens, sales in ambers (darker = mitra at the base of each stack). */
internal object FinanceChart {
    val Fc = Color(0xFF2B503D)
    val Vc = Color(0xFF9DB58A)
    val FcOnDark = Color(0xFFD4E4B7)
    val VcOnDark = Color(0xFF7E9481)
    val Partner = Color(0xFFB87424)
    // Retail takes the palette's info teal: three ambers side by side could not be told apart (UI audit 28 Nov 2026, U7).
    val Retail = Color(0xFF365B66)
    val Consumer = Color(0xFFE8C48A)
    val Untyped = Color(0xFFC9D1C2)
    val SalesInk = FarmColors.SalesInk
    val SalesPanel = FarmColors.SalesSurface
    val SalesPanelLabel = Color(0xFF6B4A1C)
    val SalesTrack = Color(0xFFF2EADB)
    val SelectedColumn = Color(0xFFF1F3E8)
    val CostTrack = Color(0xFFECEFE2)
}

private enum class FinancePage { OVERVIEW, COSTS, LEDGER, CUSTOMERS, SALES }

/**
 * Manager Keuangan tab per Musim ke-n (25 Nov 2026, artboard KeuanganMusim): the season's standard cost (TC, FC, VC),
 * paid sales by week and greenhouse, and costs against sales across seasons. No profit or ratio is shown by decision; the
 * real-cost card below always opens the ledger (the eye toggle was removed 2 Dec 2026).
 */
@Composable internal fun FinanceOverviewScreen(
    session: FinanceSession, ticket: Long, repository: FinanceHomeRepository,
    refresh: Long, onRecordSale: (String) -> Unit, customers: com.inofarm.jogja.feature.customers.CustomerRepository,
    /** Cached sale bodies of one farm season (Penjualan <musim>). */
    loadSales: suspend (String) -> List<JSONObject> = { emptyList() },
    /** Opens one sale's detail in the ledger. */
    onOpenSale: ((String) -> Unit)? = null,
    /** Opens the "Unduh Excel" sheet; without it the Excel buttons stay hidden. */
    exports: SeasonExportRepository? = null,
    /** True while a page with its own close button (cost sheet, buyers, season sales) is open, so the shell hides its bars. */
    onFullScreen: (Boolean) -> Unit = {},
    /** Grows when the Keuangan tab is tapped again; the overview then returns to its first page. */
    rootRequest: Int = 0,
    /** Picks the record kind the real-cost ledger opens on (the four buttons on the Biaya nyata card). */
    onLedgerKind: (String) -> Unit = {},
    /** A farm season to open on (Halaman musim → Keuangan musim); null lets the server pick. */
    initialFarmSeason: String? = null,
    /** Grows with each request to open [initialFarmSeason], so asking again for the same season still switches to it. */
    initialRequest: Int = 0,
    /** Laporan musim (Fase 3): the list of closed farm seasons on the Beranda tab. */
    onSeasonReports: () -> Unit,
    /** Kelayakan kebun (Fase 4): a page of its own on the Keuangan tab. */
    onFarmFeasibility: () -> Unit,
    ledger: @Composable (onBack: () -> Unit) -> Unit,
) {
    var page by rememberSaveable { mutableStateOf(FinancePage.OVERVIEW) }
    var ledgerReturn by rememberSaveable { mutableStateOf(FinancePage.OVERVIEW) }
    /** The farm season the manager picked; null lets the server pick the running one that started last (shown from the response). */
    var farmSeason by rememberSaveable(session.scope.key) { mutableStateOf(initialFarmSeason) }
    // Only a new request switches season; coming back to this screen (e.g. from a sale detail) keeps the page and season.
    var seenRequest by rememberSaveable(session.scope.key) { mutableIntStateOf(initialRequest) }
    LaunchedEffect(initialRequest) {
        if (initialRequest != seenRequest) { seenRequest = initialRequest; if (initialFarmSeason != null) farmSeason = initialFarmSeason; page = FinancePage.OVERVIEW }
    }
    var salesFilter by remember(session.scope.key) { mutableStateOf(SalesFilter()) }
    var reload by remember { mutableIntStateOf(0) }
    // Starts from the repository's copy, so coming back from a sale detail (which replaces this screen) keeps the season.
    var overview by remember(session.scope.key) { mutableStateOf(repository.cachedOverview(session, ticket, farmSeason)) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    /** A picked season that could not be read and has no copy here: its chip stays picked, the numbers are not shown. */
    var unreadable by remember { mutableStateOf<String?>(null) }
    /** The overview on screen is the copy read earlier, because this read failed. */
    var stale by remember { mutableStateOf(false) }
    var exportOpen by rememberSaveable { mutableStateOf(false) }
    val onExcel: ((String?) -> Unit)? = exports?.let { { _: String? -> exportOpen = true } }
    LaunchedEffect(farmSeason, refresh, session.scope.key, reload) {
        loading = true; error = null
        runCatching { repository.seasonOverview(session, ticket, farmSeason) }
            .onSuccess { overview = it; unreadable = null; stale = false }
            .onFailure {
                // A picked farm season that no longer exists falls back to the server's choice.
                if (it is com.inofarm.jogja.core.network.FinanceApiFailure && it.status == 404 && farmSeason != null) { farmSeason = null; return@onFailure }
                val copy = repository.cachedOverview(session, ticket, farmSeason)
                if (copy != null) { overview = copy; stale = true; unreadable = null }
                else if (overview != null && farmSeason != null && overview?.selected?.farmSeasonId != farmSeason) unreadable = farmSeason
                else error = userMessage(it)
            }
        loading = false
    }
    // Skips the first composition, so opening the tab never resets a page restored after rotation.
    var seenRoot by rememberSaveable { mutableIntStateOf(rootRequest) }
    LaunchedEffect(rootRequest) { if (rootRequest != seenRoot) { seenRoot = rootRequest; page = FinancePage.OVERVIEW } }
    BackHandler(page != FinancePage.OVERVIEW) { page = if (page == FinancePage.LEDGER) ledgerReturn else FinancePage.OVERVIEW }
    val fullScreen = page in setOf(FinancePage.COSTS, FinancePage.CUSTOMERS, FinancePage.SALES)
    DisposableEffect(fullScreen) {
        onFullScreen(fullScreen)
        onDispose { onFullScreen(false) }
    }
    // The root shows the sale detail over this screen, so the page stays where it is and Back returns to the list.
    val openSale: ((String) -> Unit)? = onOpenSale
    when (page) {
        FinancePage.COSTS -> StandardCostScreen(session, ticket, repository, farmSeasonId = overview?.selected?.farmSeasonId) {
            page = FinancePage.OVERVIEW; reload++
        }
        FinancePage.LEDGER -> ledger { page = ledgerReturn }
        FinancePage.CUSTOMERS -> com.inofarm.jogja.feature.customers.CustomerListScreen(session, ticket, customers) { page = FinancePage.OVERVIEW }
        FinancePage.SALES -> SeasonSalesScreen(overview?.selected, overview?.totals(overview?.selected?.farmSeasonId)?.greenhouseCount,
            loadSales, onBack = { page = FinancePage.OVERVIEW; salesFilter = SalesFilter() }, onOpen = openSale, onExcel = onExcel,
            filter = salesFilter, onFilter = { salesFilter = it }, refresh = refresh,
            seasonLoading = overview == null && error == null, seasonError = error.takeIf { overview == null }, onRetry = { reload++ })
        FinancePage.OVERVIEW -> Overview(session, overview, error, loading, onSeason = { if (it != farmSeason) unreadable = null; farmSeason = it }, onRetry = { reload++ },
            unreadable = unreadable, stale = stale,
            onRecordSale = onRecordSale, onExcel = onExcel, open = { ledgerReturn = FinancePage.OVERVIEW; page = it },
            openLedger = { kind -> onLedgerKind(kind); ledgerReturn = FinancePage.OVERVIEW; page = FinancePage.LEDGER },
            onSeasonReports = onSeasonReports, onFarmFeasibility = onFarmFeasibility)
    }
    if (exportOpen && exports != null) SeasonExportFlow(session, ticket, exports, overview?.seasons.orEmpty(), overview?.selected?.farmSeasonId) { exportOpen = false }
}

@Composable private fun Overview(
    session: FinanceSession, overview: SeasonOverview?, error: String?, loading: Boolean,
    onSeason: (String) -> Unit, onRetry: () -> Unit, onRecordSale: (String) -> Unit, onExcel: ((String?) -> Unit)?, open: (FinancePage) -> Unit,
    openLedger: (String) -> Unit = { open(FinancePage.LEDGER) }, unreadable: String? = null, stale: Boolean = false,
    onSeasonReports: () -> Unit, onFarmFeasibility: () -> Unit,
) {
    val selected = overview?.selected
    // The shell already pads the page and shows "Keuangan" in its app bar.
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("finance-overview").padding(top = FarmSpace.Small, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
            Text("Biaya standar dan penjualan per musim", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (onExcel != null) Button({ onExcel(selected?.farmSeasonId) }, Modifier.heightIn(min = FarmSpace.Touch).testTag("finance-excel"),
                shape = RoundedCornerShape(24.dp), contentPadding = PaddingValues(start = 12.dp, end = 16.dp)) {
                FarmControlIcon(FarmIcon.Download, null)
                Spacer(Modifier.width(6.dp))
                Text("Excel", fontWeight = FontWeight.Bold)
            }
        }
        error?.let { message ->
            Notice("Keuangan belum bisa dimuat. $message", true)
            OutlinedButton(onRetry, shape = FarmShape.Control, modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("finance-retry")) { Text("Muat ulang") }
        }
        when {
            // Season chips, the TC card, cost rows and the sales section, in the order they arrive.
            overview == null && error == null -> FarmSkeleton("Memuat keuangan musim…", tag = "finance-loading") {
                SkeletonChips(); SkeletonBlock(140.dp); SkeletonBlock(120.dp); SkeletonBlock(160.dp)
            }
            overview != null && selected == null -> FinanceCard {
                Text("Belum ada musim", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                Text("Buat musim dan masukkan greenhouse dulu. Biaya standar dan penjualan musim itu muncul di sini.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            overview != null && selected != null && unreadable != null -> {
                SeasonChips(overview, unreadable, loading, onSeason)
                // Review Focus 4: a season never read on this device asks for a connection instead of showing zeros.
                FinanceCard(Modifier.testTag("finance-season-offline")) {
                    Text("Butuh koneksi untuk memuat ${overview.totals(unreadable)?.name ?: "musim ini"}.", style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onRetry, shape = FarmShape.Control, modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("finance-season-retry")) { Text("Coba lagi") }
                }
            }
            overview != null && selected != null -> {
                SeasonChips(overview, selected.farmSeasonId, loading, onSeason)
                if (stale) Text("Angka dari pembukaan terakhir. Belum bisa diperbarui karena tidak ada koneksi.", Modifier.testTag("finance-stale"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val totals = overview.totals(selected.farmSeasonId)
                TcCard(selected, totals?.greenhouseCount ?: 0)
                CostDetail(selected.costs) { open(FinancePage.COSTS) }
                SalesSection(overview, selected, onRecordSale, onAll = { open(FinancePage.SALES) }, onBuyers = { open(FinancePage.CUSTOMERS) })
                if (overview.seasons.isNotEmpty()) CompareSection(overview.compareBars(), excel = onExcel != null)
            }
        }
        ReportShortcuts(onSeasonReports, onFarmFeasibility)
        // Mockup Biaya nyata: a reference card with a dashed edge, a neutral tile and a "Rujukan" chip.
        Surface(Modifier.fillMaxWidth().dashedEdge(MaterialTheme.colorScheme.outline), shape = FarmShape.Card, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FarmIconTile(FarmIcon.Report, tone = FarmTone.Neutral, size = 36.dp, shape = RoundedCornerShape(12.dp))
                    Text("Biaya nyata", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp), fontWeight = FontWeight.Bold)
                    FarmStatusChip("Rujukan")
                }
                Text("Catatan pembayaran, alokasi, aset dan penyusutan. Biaya tetap musim memakai biaya standar. Pembayaran biaya variabel di sini ikut masuk ke TC GH-nya.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, lineHeight = 20.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                // Mockup Biaya nyata: the four kinds as soft buttons, two per row; each opens the ledger on that kind.
                val kinds = listOf(
                    Triple(com.inofarm.jogja.core.contracts.RecordKind.EXPENSE.wire, "Pembayaran", FarmIcon.Payment),
                    Triple(com.inofarm.jogja.core.contracts.RecordKind.COST_ALLOCATION.wire, "Alokasi", FarmIcon.Allocate),
                    Triple(com.inofarm.jogja.core.contracts.RecordKind.ASSET.wire, "Aset", FarmIcon.Asset),
                    Triple(com.inofarm.jogja.core.contracts.RecordKind.DEPRECIATION.wire, "Penyusutan", FarmIcon.Depreciation))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    kinds.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { (wire, label, icon) ->
                                FilledTonalButton({ openLedger(wire) }, Modifier.weight(1f).heightIn(min = 52.dp).testTag("finance-ledger-$wire"),
                                    shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(horizontal = 14.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        contentColor = MaterialTheme.colorScheme.onSurface)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Box(Modifier.size(18.dp)) { FarmControlIcon(icon, null) }
                                        Text(label, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
                OutlinedButton({ open(FinancePage.LEDGER) }, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("finance-open-ledger")) {
                    Text("Buka riwayat biaya nyata", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(6.dp)); Box(Modifier.size(18.dp)) { FarmControlIcon(FarmIcon.ChevronRight, null) }
                }
            }
        }
    }
}

@Composable internal fun FinanceCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.farmCardShadow().fillMaxWidth(), shape = FarmShape.Card, color = MaterialTheme.colorScheme.surface,
        border = farmCardEdge()) {
        Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium), content = content)
    }
}

/**
 * Farm season chips (mockup KeuanganMusim): the season's name, newest start first, "· selesai" once closed. They scroll
 * sideways and each keeps its whole name up to 240 dp.
 */
@Composable private fun SeasonChips(overview: SeasonOverview, selected: String, loading: Boolean, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        overview.chips().forEach { (id, label) ->
            val on = id == selected
            // Mockup Keuangan: cream lifted buttons for the seasons, the chosen one brand.
            Surface({ if (!on) onSelect(id) }, Modifier.widthIn(max = 240.dp)
                .then(if (on) Modifier else Modifier.farmCardShadow(RoundedCornerShape(16.dp)))
                .heightIn(min = FarmSpace.Touch).semantics { this.selected = on }.testTag("finance-season-$id"),
                shape = RoundedCornerShape(16.dp), color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                contentColor = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) {
                Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
                    Text(if (on && loading) "$label · memuat…" else label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable private fun TcCard(detail: SeasonDetail, greenhouses: Int) {
    val farm = detail.costs.farm
    FarmHeroCard(Modifier.testTag("finance-tc").animateContentSize(tween(FarmMotion.State)), motifAlpha = 0.14f) {
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Biaya total (TC) · ${detail.name} · $greenhouses GH", style = MaterialTheme.typography.labelLarge, color = muted,
                modifier = Modifier.semantics { heading() })
            Text(moneyOrBlank(farm.tc), style = (if (farm.tc == null) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineLarge)
                .copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold, modifier = Modifier.testTag("finance-tc-value"))
            Text(detail.dateLabel(), style = MaterialTheme.typography.bodySmall, color = muted)
        }
        val fc = farm.fc; val vc = farm.vc
        if (fc != null && vc != null && (fc + vc).signum() > 0) {
            val fcShare = fc.divide(fc + vc, 4, java.math.RoundingMode.HALF_UP).toFloat()
            Row(Modifier.fillMaxWidth().height(10.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (fcShare > 0f) Box(Modifier.weight(fcShare).fillMaxHeight().background(FinanceChart.FcOnDark, RoundedCornerShape(5.dp)))
                if (fcShare < 1f) Box(Modifier.weight(1f - fcShare).fillMaxHeight().background(FinanceChart.VcOnDark, RoundedCornerShape(5.dp)))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            TcPart("Biaya tetap (FC)", fc, FinanceChart.FcOnDark, Modifier.weight(1f))
            TcPart("Biaya variabel (VC)", vc, FinanceChart.VcOnDark, Modifier.weight(1f))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        val perGh = detail.costs.greenhouses
        if (perGh != null) perGh.forEach { gh ->
            // Revisi pengguna 11 Des 2026: VC is each greenhouse's own spend, so each greenhouse has its own TC.
            Row(Modifier.testTag("finance-tc-gh-${gh.greenhouseId}"), verticalAlignment = Alignment.CenterVertically) {
                Text("TC ${gh.name}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(moneyOrBlank(gh.cost.tc), style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
            }
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Per GH, sama untuk $greenhouses GH", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = muted)
            Text(moneyOrBlank(detail.costs.perGreenhouse.tc), style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
        }
        if (farm.tc == null) Text("Ada baris biaya standar yang belum diisi. Isi lewat Ubah di bawah.", style = MaterialTheme.typography.bodySmall, color = muted)
    }
}

@Composable private fun TcPart(label: String, value: BigDecimal?, swatch: Color, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(10.dp).background(swatch, RoundedCornerShape(3.dp)))
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(moneyOrBlank(value), style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
    }
}

@Composable private fun CostDetail(costs: SeasonCosts, onEdit: () -> Unit) {
    val dark = LocalFarmTheme.current.dark
    FinanceCard(Modifier.testTag("finance-costs")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Rincian biaya per GH", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            TextButton(onEdit, Modifier.heightIn(min = FarmSpace.Touch).testTag("finance-cost-edit")) { Text("Ubah", fontWeight = FontWeight.SemiBold) }
        }
        // Warning ink on the card, not a nested surface: the numbers below are another season's until someone saves the sheet.
        costs.copiedNote()?.let { note ->
            Text(note, Modifier.testTag("finance-cost-copied-from"), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                color = if (dark) ForestScheme.secondary else FarmColors.Warning)
        }
        var index = 0
        // Revisi pengguna 11 Des 2026: VC is no longer a sheet line, so only Biaya tetap is listed here.
        listOf("FC" to "Biaya tetap", "VC" to "Biaya variabel").filter { !costs.vcPerGreenhouse || it.first == "FC" }.forEachIndexed { group, (costClass, title) ->
            if (group > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val subtotal = if (costClass == "FC") costs.perGreenhouse.fc else costs.perGreenhouse.vc
            Row {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(moneyOrBlank(subtotal), style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val color = when { costClass == "FC" && dark -> FinanceChart.FcOnDark; costClass == "FC" -> FinanceChart.Fc; dark -> FinanceChart.VcOnDark; else -> FinanceChart.Vc }
            costs.lines.filter { it.costClass == costClass }.forEach { line ->
                Column(Modifier.testTag("finance-cost-line-${index++}").semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                        Text(line.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text(moneyOrBlank(line.amount), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = if (line.amount == null) FontWeight.Normal else FontWeight.SemiBold,
                            color = if (line.amount == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                    }
                    ShareBar(costs.costShare(line), color, if (dark) FarmColors.ForestPill else FinanceChart.CostTrack, minimum = line.amount != null)
                }
            }
        }
        if (costs.vcPerGreenhouse) Text(costs.perGreenhouse.fc?.let { "Panjang garis = bagian dari biaya tetap satu GH (${rupiah(it)})." }
            ?: "Panjang garis = bagian dari baris yang sudah diisi. Biaya tetap menunggu semua baris terisi.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else Text(if (costs.perGreenhouse.tc != null) "Panjang garis = bagian dari biaya total satu GH (${rupiah(costs.perGreenhouse.tc)})."
            else "Panjang garis = bagian dari baris yang sudah diisi. Biaya total menunggu semua baris terisi.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable private fun ShareBar(share: Float, color: Color, track: Color, minimum: Boolean = true) {
    val shown = if (minimum && share > 0f) share.coerceIn(0.015f, 1f) else share.coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(track)) {
        if (shown > 0f) Box(Modifier.fillMaxWidth(shown).fillMaxHeight().background(color, RoundedCornerShape(3.dp)))
    }
}

private data class Series(val label: String, val color: Color)
private val PartnerSeries = Series("Mitra", FinanceChart.Partner)
private val RetailSeries = Series("Retail", FinanceChart.Retail)
private val ConsumerSeries = Series("Perorangan", FinanceChart.Consumer)
private val UntypedSeries = Series("Tanpa tipe", FinanceChart.Untyped)

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Legend(items: List<Series>, trailing: String? = null) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(10.dp).background(item.color, RoundedCornerShape(3.dp)))
                Text(item.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        trailing?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable private fun SalesSection(overview: SeasonOverview, detail: SeasonDetail, onRecordSale: (String) -> Unit, onAll: () -> Unit, onBuyers: () -> Unit) {
    val dark = LocalFarmTheme.current.dark
    val sales = detail.sales
    FinanceCard(Modifier.testTag("finance-sales")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Penjualan ${detail.name}", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            TextButton(onBuyers, Modifier.heightIn(min = FarmSpace.Touch).testTag("finance-customers")) { Text("Daftar pembeli", fontWeight = FontWeight.SemiBold) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // Mockup Keuangan: the season's sales in the sales amber, 28/800.
            Text(rupiah(sales.total.amount), style = MaterialTheme.typography.headlineMedium.copy(fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp,
                fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold, color = farmToneColors(FarmTone.Sales).second,
                modifier = Modifier.testTag("finance-sales-total"))
            Text("${kgLabel(sales.total.kg)} terjual · ${sales.total.count} transaksi lunas", style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val bars = overview.weeklyBars()
        if (bars.isEmpty()) {
            Text("Belum ada penjualan lunas di ${detail.name}.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // The sale goes into the season on screen; a closed season takes no new sale.
            if (detail.running) OutlinedButton({ onRecordSale(detail.farmSeasonId) }, shape = FarmShape.Control,
                modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("finance-record-sale")) { Text("Catat penjualan") }
        } else {
            val untyped = bars.any { it.unspecified.signum() > 0 }
            // Mockup: no legend over the chart; the panel under it names each buyer type with its colour.
            Text("Per minggu · ketuk batang", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            var picked by rememberSaveable(detail.farmSeasonId) { mutableIntStateOf(-1) }
            // The latest week with a sale opens selected, not an empty current week (UI audit 28 Nov 2026, U7).
            val index = if (picked in bars.indices) picked else bars.indexOfLast { it.total().signum() > 0 }.takeIf { it >= 0 } ?: bars.lastIndex
            WeeklyChart(bars, index) { picked = it }
            WeekPanel(bars[index], untyped, dark)
        }
    }
    // Mockup KeuGrafik: the greenhouse split is a card of its own, with the link to every sale of the season.
    FinanceCard(Modifier.testTag("finance-sales-gh")) {
        Text("Penjualan ${detail.name} per GH", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
            fontWeight = FontWeight.Bold)
        // The server lists the greenhouses it counts: active ones in a running season, every member in a closed one (3 Dec 2026).
        val counted = detail.byGreenhouse
        if (counted.isNotEmpty()) {
            val largest = counted.maxOf { it.sales.amount }
            // Greenhouses without a sale this season share one line instead of a column of empty bars (U7).
            val (selling, idle) = counted.partition { it.sales.amount.signum() > 0 || it.sales.count > 0 }
            selling.forEach { gh ->
                Column(Modifier.testTag("finance-gh-${gh.id}").semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                        Text(gh.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(rupiah(gh.sales.amount), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
                    }
                    ShareBar(if (largest.signum() > 0) gh.sales.amount.divide(largest, 4, java.math.RoundingMode.HALF_UP).toFloat() else 0f,
                        FinanceChart.Partner, if (dark) FarmColors.ForestPill else FinanceChart.SalesTrack)
                    Text("${kgLabel(gh.sales.kg)} terjual · ${gh.sales.count} transaksi", style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (idle.isNotEmpty()) Text(
                "${if (selling.isEmpty()) "Semua" else idle.size.toString()} greenhouse belum ada penjualan: ${idle.joinToString(", ") { it.name }}",
                Modifier.testTag("finance-gh-idle"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Surface(onAll, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("finance-season-sales"), shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
            Row(Modifier.padding(horizontal = FarmSpace.Large, vertical = FarmSpace.Medium), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text("Lihat semua penjualan ${detail.name}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(4.dp))
                FarmControlIcon(FarmIcon.ChevronRight, null)
            }
        }
    }
}

/** Weekly stacked bars (mitra at the base). Up to seven share the width; a longer season scrolls and starts at its latest week. */
@Composable private fun WeeklyChart(bars: List<WeekBar>, selected: Int, onSelect: (Int) -> Unit) {
    val area = 108f
    val heights = stackHeights(bars, area)
    val scroll = bars.size > 7
    val state = rememberScrollState()
    if (scroll) LaunchedEffect(bars.size) { state.scrollTo(state.maxValue) }
    val dark = LocalFarmTheme.current.dark
    Row(Modifier.fillMaxWidth().height(176.dp).then(if (scroll) Modifier.horizontalScroll(state) else Modifier)
        .semantics { contentDescription = "Penjualan per minggu. Ketuk batang untuk melihat rincian." },
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        bars.forEachIndexed { i, bar ->
            val on = i == selected
            Column((if (scroll) Modifier.width(44.dp) else Modifier.weight(1f)).fillMaxHeight().clip(RoundedCornerShape(12.dp))
                .background(if (on) (if (dark) FarmColors.WarningSurfaceDark else FinanceChart.SalesPanel) else Color.Transparent)
                .clickable(role = Role.Button) { onSelect(i) }
                .semantics(mergeDescendants = true) {
                    this.selected = on
                    contentDescription = "Minggu ${bar.label}: ${shortMillions(bar.total())}, mitra ${shortMillions(bar.partner)}, " +
                        "retail ${shortMillions(bar.retail)}, perorangan ${shortMillions(bar.consumer)}"
                }
                .testTag("finance-week-$i"),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Text(shortMillions(bar.total()), style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold,
                    maxLines = 1, color = if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent)
                Spacer(Modifier.height(4.dp))
                Column(Modifier.widthIn(max = 34.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    // Top to bottom: tanpa tipe, perorangan, retail, mitra.
                    Segment(heights[i][3], FinanceChart.Untyped)
                    Segment(heights[i][2], FinanceChart.Consumer)
                    Segment(heights[i][1], FinanceChart.Retail)
                    Segment(heights[i][0], FinanceChart.Partner)
                }
                HorizontalDivider(Modifier.padding(top = 2.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Text(bar.label, Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1,
                    color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable private fun Segment(px: Float, color: Color) {
    if (px <= 0f) return
    val height by animateDpAsState(px.dp, tween(FarmMotion.State), label = "Tinggi batang")
    Box(Modifier.fillMaxWidth().height(height).background(color, RoundedCornerShape(3.dp)))
}

/**
 * The tapped week split by buyer type (mockup KeuGrafik): one row per type with its colour dot and kg, then the week's
 * total kg and average price per kg.
 */
@Composable private fun WeekPanel(bar: WeekBar, untyped: Boolean, dark: Boolean) {
    val label = if (dark) FarmColors.Sage else FinanceChart.SalesPanelLabel
    val ink = if (dark) MaterialTheme.colorScheme.onSurface else FarmColors.Ink
    val kgOf = { i: Int -> bar.kg.getOrNull(i) }
    Column(Modifier.fillMaxWidth().background(if (dark) FarmColors.WarningSurfaceDark else FinanceChart.SalesPanel, RoundedCornerShape(14.dp))
        .padding(12.dp).testTag("finance-week-detail").semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PanelRow("Minggu ${bar.label}", rupiah(bar.total()), label, ink, bold = true)
        val types = listOfNotNull(Triple("Mitra", bar.partner, 0), Triple("Retail", bar.retail, 1), Triple("Perorangan", bar.consumer, 2),
            Triple("Tanpa tipe", bar.unspecified, 3).takeIf { untyped })
        val colorsOf = listOf(FinanceChart.Partner, FinanceChart.Retail, FinanceChart.Consumer, FinanceChart.Untyped)
        types.filter { it.second.signum() > 0 }.ifEmpty { types.take(1) }.forEach { (name, amount, i) ->
            PanelRow(name + (kgOf(i)?.takeIf { it.signum() > 0 }?.let { " · ${kgLabel(it)}" } ?: ""), rupiah(amount), label, ink, dot = colorsOf[i])
        }
        val kg = bar.totalKg()
        if (kg.signum() > 0 && bar.total().signum() > 0) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(if (dark) FarmColors.ForestPill else Color(0xFFE8DCC4)))
            PanelRow("Total ${kgLabel(kg)}", "rata-rata ${rupiah(bar.total().divide(kg, 0, java.math.RoundingMode.HALF_UP))}/kg", label, ink)
        }
    }
}

@Composable private fun PanelRow(name: String, value: String, label: Color, ink: Color, dot: Color? = null, bold: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        dot?.let { Box(Modifier.size(8.dp).background(it, CircleShape)) }
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontFeatureSettings = "tnum"),
            color = if (bold) ink else label, fontWeight = if (bold) FontWeight.Bold else null)
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold, color = ink)
    }
}

/** FC+VC of the whole farm against sales, one group per season number, scaled to the largest value on the chart. */
@Composable private fun CompareSection(bars: List<CompareBar>, excel: Boolean) {
    val dark = LocalFarmTheme.current.dark
    val fcColor = if (dark) FinanceChart.FcOnDark else FinanceChart.Fc
    val vcColor = if (dark) FinanceChart.VcOnDark else FinanceChart.Vc
    FinanceCard {
        Text("Antar musim · seluruh kebun", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        // One season is not a comparison: say it in a sentence until there is a second one to set beside it (U7).
        if (bars.size < 2) {
            val only = bars.firstOrNull()
            Text(if (only == null) "Perbandingan muncul setelah ada musim berjalan."
                else "Baru ada ${only.name}: biaya total ${only.tc?.let(::shortMillions) ?: "belum diisi"}, penjualan ${shortMillions(only.salesAmount)}. Grafik perbandingan muncul setelah ada musim kedua.",
                Modifier.testTag("finance-compare"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@FinanceCard
        }
        Legend(listOf(Series("FC", fcColor), Series("VC", vcColor), Series("Penjualan", FinanceChart.Partner)))
        val scroll = bars.size > 4
        val area = 112f
        Row(Modifier.fillMaxWidth().then(if (scroll) Modifier.horizontalScroll(rememberScrollState()) else Modifier).testTag("finance-compare")
            .semantics { contentDescription = bars.joinToString("; ") { "${it.name}: TC ${it.tc?.let(::shortMillions) ?: "belum diisi"}, penjualan ${shortMillions(it.salesAmount)}" } },
            horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
            bars.forEach { bar ->
                Column((if (scroll) Modifier.width(96.dp) else Modifier.weight(1f)).clip(RoundedCornerShape(14.dp))
                    .background(if (bar.selected) (if (dark) FarmColors.ForestSurface else FinanceChart.SelectedColumn) else Color.Transparent)
                    .padding(top = FarmSpace.Small), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(Modifier.height(150.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(bar.tc?.let(::shortMillions) ?: "-", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold, maxLines = 1)
                            Column(Modifier.width(26.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                CompareSegment((bar.vc * area).dp, vcColor)
                                CompareSegment((bar.fc * area).dp, fcColor)
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(shortMillions(bar.salesAmount), style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold, maxLines = 1)
                            Box(Modifier.width(26.dp)) { CompareSegment((bar.sales * area).dp, FinanceChart.Partner) }
                        }
                    }
                    HorizontalDivider(Modifier.padding(top = FarmSpace.Small), color = MaterialTheme.colorScheme.outlineVariant)
                    Text(bar.name, Modifier.padding(top = FarmSpace.Small, bottom = 10.dp), style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (bar.selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (bar.selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Text(if (excel) "Hanya angka biaya dan penjualan. Hitungan lain bisa dibuat sendiri dari file Excel." else "Hanya angka biaya dan penjualan.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable private fun CompareSegment(height: Dp, color: Color) {
    if (height <= 0.dp) return
    val shown by animateDpAsState(maxOf(height, 3.dp), tween(FarmMotion.State), label = "Tinggi batang musim")
    Box(Modifier.fillMaxWidth().height(shown).background(color, RoundedCornerShape(4.dp)))
}

@Composable internal fun Line(label: String, value: String) {
    Row { Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant); Text(value, fontWeight = FontWeight.SemiBold, style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")) }
}

/** A 1.5 dp dashed edge in the card shape, for reference-only cards (mockup Biaya nyata). */
private fun Modifier.dashedEdge(color: androidx.compose.ui.graphics.Color): Modifier = drawBehind {
    val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx(),
        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
    drawRoundRect(color, cornerRadius = androidx.compose.ui.geometry.CornerRadius(20.dp.toPx()), style = stroke)
}
