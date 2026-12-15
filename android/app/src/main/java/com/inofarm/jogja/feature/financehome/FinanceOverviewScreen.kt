package com.inofarm.jogja.feature.financehome

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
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

internal enum class FinancePage { OVERVIEW, COSTS, LEDGER, CUSTOMERS, SALES, COMPARE, DEPRECIATION }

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
    /** Month cash, payments already made and what else comes from the device; see [FinanceView]. */
    cash: FinanceCash? = null, paid: (String) -> List<PaidRow> = { emptyList() }, stock: (String) -> BigDecimal? = { null }, houses: Map<String, String> = emptyMap(),
    stockText: (String) -> String? = { null },
    onSpend: () -> Unit = {},
    /** Farm seasons with their closing day and harvest; without it Bandingkan musim cannot read the harvest. */
    farmSeasons: com.inofarm.jogja.feature.farmseason.FarmSeasonRepository? = null,
    /** Assets and booked depreciation from this phone, given the farm seasons. */
    depreciation: suspend (List<com.inofarm.jogja.feature.farmseason.FarmSeason>) -> DepreciationView = { DepreciationView(emptyList(), emptyList(), emptyList()) },
    /** Grows when the Keuangan tab is tapped again; the overview then returns to its first page. */
    rootRequest: Int = 0,
    /** Picks the record kind the real-cost ledger opens on (the four buttons on the Biaya nyata card). */
    onLedgerKind: (String) -> Unit = {},
    /** A farm season to open on (Halaman musim → Keuangan musim); null lets the server pick. */
    initialFarmSeason: String? = null,
    /** Grows with each request to open [initialFarmSeason], so asking again for the same season still switches to it. */
    initialRequest: Int = 0,
    /** The page that request opens on: the cost sheet or the sales of that season. */
    initialPage: FinancePage = FinancePage.OVERVIEW,
    /** Leaves a page opened by that request for where it came from; null stays on the overview. */
    onRequestBack: (() -> Unit)? = null,
    /** Laporan musim (Fase 3): the list of closed farm seasons on the Beranda tab. */
    onSeasonReports: () -> Unit,
    /** Kelayakan kebun (Fase 4): a page of its own on the Keuangan tab. */
    onFarmFeasibility: () -> Unit,
    ledger: @Composable (onBack: () -> Unit) -> Unit,
) {
    var page by rememberSaveable { mutableStateOf(if (initialRequest > 0) initialPage else FinancePage.OVERVIEW) }
    var ledgerReturn by rememberSaveable { mutableStateOf(FinancePage.OVERVIEW) }
    /** The farm season the manager picked; null lets the server pick the running one that started last (shown from the response). */
    var farmSeason by rememberSaveable(session.scope.key) { mutableStateOf(initialFarmSeason) }
    // Only a new request switches season; coming back to this screen (e.g. from a sale detail) keeps the page and season.
    var requested by rememberSaveable(session.scope.key) { mutableStateOf(initialRequest > 0 && initialPage != FinancePage.OVERVIEW) }
    var seenRequest by rememberSaveable(session.scope.key) { mutableIntStateOf(initialRequest) }
    LaunchedEffect(initialRequest) {
        if (initialRequest != seenRequest) { seenRequest = initialRequest; if (initialFarmSeason != null) farmSeason = initialFarmSeason; page = initialPage; requested = initialPage != FinancePage.OVERVIEW }
    }
    var salesFilter by remember(session.scope.key) { mutableStateOf(SalesFilter()) }
    var buyersFromSales by rememberSaveable { mutableStateOf(false) }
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
    BackHandler(page != FinancePage.OVERVIEW) { if (page == FinancePage.LEDGER) page = ledgerReturn else if (requested && page != FinancePage.CUSTOMERS) { requested = false; page = FinancePage.OVERVIEW; onRequestBack?.invoke() } else page = FinancePage.OVERVIEW }
    val fullScreen = page in setOf(FinancePage.COSTS, FinancePage.CUSTOMERS, FinancePage.SALES, FinancePage.COMPARE, FinancePage.DEPRECIATION)
    DisposableEffect(fullScreen) {
        onFullScreen(fullScreen)
        onDispose { onFullScreen(false) }
    }
    // The phone's copy answers without a connection.
    suspend fun seasonList() = farmSeasons?.let { seasons -> runCatching { seasons.list(session, ticket) }.getOrNull() ?: seasons.cached(session, ticket) }?.seasons.orEmpty()
    // The root shows the sale detail over this screen, so the page stays where it is and Back returns to the list.
    val openSale: ((String) -> Unit)? = onOpenSale
    fun leave() { val back = onRequestBack.takeIf { requested }; requested = false; page = FinancePage.OVERVIEW; back?.invoke() }
    when (page) {
        FinancePage.COSTS -> StandardCostScreen(session, ticket, repository, farmSeason ?: overview?.selected?.farmSeasonId, { reload++; leave() }, overview?.selected?.costs)
        FinancePage.LEDGER -> ledger { page = ledgerReturn }
        FinancePage.CUSTOMERS -> com.inofarm.jogja.feature.customers.CustomerListScreen(session, ticket, customers) { page = if (buyersFromSales) FinancePage.SALES else FinancePage.OVERVIEW; buyersFromSales = false }
        FinancePage.SALES -> SeasonSalesScreen(overview?.selected, loadSales, { salesFilter = SalesFilter(); leave() }, openSale, { buyersFromSales = true; page = FinancePage.CUSTOMERS }, { onRecordSale(overview?.selected?.farmSeasonId.orEmpty()) }, stockText,
            salesFilter, { salesFilter = it }, refresh, error.takeIf { overview == null }, { customers.count(session, ticket) }) { reload++ }
        FinancePage.COMPARE -> SeasonCompareScreen(overview?.seasons.orEmpty(), { requireNotNull(farmSeasons).harvestSummary(session, ticket, it) }, { id -> paid(id).fold(BigDecimal.ZERO) { sum, row -> sum + row.amount } }) { page = FinancePage.OVERVIEW }
        FinancePage.DEPRECIATION -> DepreciationScreen({ depreciation(seasonList()) }, refresh) { page = FinancePage.OVERVIEW }
        FinancePage.OVERVIEW -> {
            val shown = overview
            val current = shown?.selected
            val options = shown?.seasons.orEmpty().let { all -> (listOfNotNull(all.find { it.id == current?.farmSeasonId }) + all.filter { !it.running && it.id != current?.farmSeasonId }.sortedByDescending { it.start }.take(1)).map { it.id to it.name } }
            // The weekly card may look at the last closed season while the page stays on the running one.
            var chartSeason by rememberSaveable(current?.farmSeasonId) { mutableStateOf(current?.farmSeasonId) }
            var other by remember(session.scope.key) { mutableStateOf<SeasonOverview?>(null) }
            LaunchedEffect(chartSeason, refresh, reload) {
                val wanted = chartSeason
                if (wanted != null && wanted != current?.farmSeasonId) {
                    repository.cachedOverview(session, ticket, wanted)?.let { other = it }
                    runCatching { repository.seasonOverview(session, ticket, wanted) }.onSuccess { other = it }.onFailure { if (other?.selected?.farmSeasonId != wanted) { chartSeason = current?.farmSeasonId; error = userMessage(it) } }
                }
            }
            val chart = if (chartSeason == current?.farmSeasonId) current else other?.selected?.takeIf { it.farmSeasonId == chartSeason }
            val missing = unreadable?.let { "Butuh koneksi untuk memuat ${shown?.totals(it)?.name ?: "musim ini"}." }
            FinancePageView(FinanceView(cash, shown, chart, options, chart == null && current != null, houses, current?.let { paid(it.farmSeasonId) }.orEmpty(), current?.takeIf { it.running }?.let { stock(it.farmSeasonId) },
                loading, error ?: missing, stale, exports != null),
                FinanceActions(onSpend, { onRecordSale(current?.farmSeasonId.orEmpty()) }, { if (it != farmSeason) unreadable = null; farmSeason = it }, { chartSeason = it }, { page = FinancePage.COSTS }, { page = FinancePage.SALES }, { page = FinancePage.CUSTOMERS },
                    { row -> onLedgerKind(if (row.asset) com.inofarm.jogja.core.contracts.RecordKind.ASSET.wire else com.inofarm.jogja.core.contracts.RecordKind.EXPENSE.wire); ledgerReturn = FinancePage.OVERVIEW; page = FinancePage.LEDGER },
                    { page = FinancePage.DEPRECIATION }, onSeasonReports, { page = FinancePage.COMPARE }, onFarmFeasibility, { exportOpen = true }, { reload++ }))
        }
    }
    if (exportOpen && exports != null) SeasonExportFlow(session, ticket, exports, overview?.seasons.orEmpty(), overview?.selected?.farmSeasonId, { seasonList().associate { it.id to it.closedAt } }) { exportOpen = false }
}

@Composable internal fun FinanceCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.farmCardShadow().fillMaxWidth(), shape = FarmShape.Card, color = MaterialTheme.colorScheme.surface,
        border = farmCardEdge()) {
        Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium), content = content)
    }
}

@Composable internal fun Line(label: String, value: String) {
    Row { Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant); Text(value, fontWeight = FontWeight.SemiBold, style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")) }
}

/** A 1.5 dp dashed edge in the card shape, for reference-only cards (mockup Biaya nyata). */
