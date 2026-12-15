package com.inofarm.jogja.feature.financehome

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.ShellBleed
import com.inofarm.jogja.feature.history.BotanicalLinkRow
import java.math.BigDecimal
import java.math.RoundingMode

/** Money of this month over every greenhouse, as Beranda shows it. */
internal class FinanceCash(val month: String, val span: String, val income: BigDecimal?, val spent: BigDecimal?)

/** A payment group already worded: "Belanja bahan GH1", "11 Des · benih, nutrisi, media". */
internal class PaidRow(val id: String, val title: String, val note: String, val amount: BigDecimal, val asset: Boolean = false)

/** What the Keuangan page shows. [chart] is the season picked in the weekly card, which may be a closed one. */
internal class FinanceView(val cash: FinanceCash?, val overview: SeasonOverview?, val chart: SeasonDetail?, val chartSeasons: List<Pair<String, String>>, val chartLoading: Boolean, val houses: Map<String, String>,
    val paid: List<PaidRow>, val stock: BigDecimal?, val loading: Boolean = false, val error: String? = null, val stale: Boolean = false, val canExport: Boolean = true)

internal class FinanceActions(val spend: () -> Unit, val sell: () -> Unit, val season: (String) -> Unit, val chartSeason: (String) -> Unit, val standard: () -> Unit, val sales: () -> Unit, val buyers: () -> Unit,
    val paid: (PaidRow) -> Unit, val depreciation: () -> Unit, val reports: () -> Unit, val compare: () -> Unit, val feasibility: () -> Unit, val export: () -> Unit, val retry: () -> Unit)

/** Buyer types in the sales charts, bottom to top; the last is sales from before types were recorded. */
internal val SaleColors = listOf("Mitra" to Color(0xFF8A5A12), "Retail" to Color(0xFFD9962B), "Perorangan" to Color(0xFFF0CF8A), "Tanpa tipe" to Color(0xFF9DA89A))

@Composable
internal fun SectionHead(title: String, note: String? = null, top: Int = 26) {
    Row(Modifier.fillMaxWidth().padding(top = top.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.weight(1f).alignByBaseline().semantics { heading() }, style = Type.heading, color = botanical.ink)
        note?.let { Text(it, Modifier.alignByBaseline(), style = Type.note, color = botanical.muted) }
    }
}

/** Two half-width outline buttons, stacked at large fonts. */
@Composable
internal fun ButtonPair(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit, modifier: Modifier = Modifier) {
    if (LocalDensity.current.fontScale > 1.3f) Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) { first(Modifier.fillMaxWidth()); second(Modifier.fillMaxWidth()) }
    else Row(modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) { first(Modifier.weight(1f).fillMaxHeight()); second(Modifier.weight(1f).fillMaxHeight()) }
}

@Composable
internal fun FinancePageView(view: FinanceView, actions: FinanceActions) {
    val c = botanical
    val selected = view.overview?.selected
    Column(with(ShellBleed) { Modifier.bleed(LocalShellInset.current) }.fillMaxSize().testTag("finance-overview").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        view.cash?.let { CashCard(it) }
        ButtonPair({ BotanicalButton("Catat keluar", "finance-spend", modifier = it, icon = Glyph.Expense, outline = true, compact = true, click = actions.spend) },
            { BotanicalButton("Catat jual", "finance-sell", modifier = it, icon = Glyph.Receipt, outline = true, compact = true, click = actions.sell) }, Modifier.padding(top = if (view.cash == null) 0.dp else 12.dp))
        view.error?.let {
            Spacer(Modifier.height(12.dp)); BotanicalBanner("Keuangan belum bisa dimuat. $it", BannerTone.Bad)
            BotanicalLink("Coba lagi", "finance-retry", click = actions.retry)
        }
        if (view.stale) { Spacer(Modifier.height(12.dp)); BotanicalBanner("Angka dari pembukaan terakhir. Belum bisa diperbarui karena tidak ada koneksi.", BannerTone.Warn, Modifier.testTag("finance-stale"), Glyph.Cloudoff) }
        when {
            view.overview == null && view.error == null -> FarmSkeleton("Memuat keuangan musim…", Modifier.padding(top = 26.dp), tag = "finance-loading") { SkeletonBlock(300.dp); SkeletonBlock(180.dp); SkeletonBlock(160.dp) }
            view.overview != null && selected == null -> { SectionHead("Biaya musim"); BotanicalPanel { BotanicalEmpty(Glyph.Musim, "Belum ada musim", "Buat musim dan masukkan greenhouse dulu. Biaya standar dan penjualan musim itu muncul di sini.") } }
            selected != null -> {
                val running = view.overview.seasons.filter { it.running }.sortedByDescending { it.start }
                // With one running season the page is simply that season; otherwise the manager picks which.
                if (running.size > 1 || running.none { it.id == selected.farmSeasonId }) SeasonPickRow((running + view.overview.seasons.filter { it.id == selected.farmSeasonId && !it.running }).map { it.id to it.label() }, selected.farmSeasonId, actions.season)
                CostSection(selected, view.overview.totals(selected.farmSeasonId)?.greenhouseCount ?: 0, actions)
                SalesSection(selected, view.stock, actions)
                Spacer(Modifier.height(12.dp)); WeeklyCard(view, actions.chartSeason)
                view.chart?.let { Spacer(Modifier.height(12.dp)); HouseSalesCard(it, view.houses) }
            }
        }
        SectionHead("Uang yang sudah dibayar dan aset")
        BotanicalPanel {
            view.paid.forEach { row ->
                Row(Modifier.fillMaxWidth().testTag("finance-paid-${row.id}").clickable(role = Role.Button) { actions.paid(row) }.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    BotanicalMedal(if (row.asset) Glyph.Asset else Glyph.Seed, if (row.asset) c.sky else c.sage, if (row.asset) c.onSky else c.ink)
                    Column(Modifier.weight(1f)) { Text(row.title, style = Type.action, color = c.ink); Text(row.note, style = Type.linkDetail, color = c.muted) }
                    Text(FarmFormat.money(row.amount), style = Type.action.copy(fontFeatureSettings = "tnum"), color = c.ink)
                }
                HorizontalDivider(color = c.outline)
            }
            BotanicalLinkRow("Penyusutan aset", "Dicatat otomatis saat musim ditutup", Glyph.Susut, c.variant, c.ink, "finance-depreciation", click = actions.depreciation)
        }
        SectionHead("Laporan dan evaluasi")
        BotanicalPanel {
            BotanicalLinkRow("Laporan musim", "Musim selesai, PDF dan Excel", Glyph.Doc, c.sky, c.onSky, "finance-season-reports", click = actions.reports)
            HorizontalDivider(color = c.outline)
            BotanicalLinkRow("Bandingkan musim", "Panen, penjualan dan biaya antarmusim", Glyph.Bandingkan, c.sage, c.ink, "finance-compare", click = actions.compare)
            HorizontalDivider(color = c.outline)
            BotanicalLinkRow("Kelayakan kebun", "Modal, arus kas tahunan, NPV dan IRR", Glyph.Calc, c.honey, c.onHoney, "finance-feasibility", click = actions.feasibility)
            if (view.canExport && selected != null) {
                HorizontalDivider(color = c.outline)
                BotanicalLinkRow("Unduh Excel ${selected.name}", "Biaya dan penjualan", Glyph.Down, c.variant, c.ink, "finance-excel", chevron = false, click = actions.export)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SeasonPickRow(seasons: List<Pair<String, String>>, selected: String, pick: (String) -> Unit) {
    FlowRow(Modifier.padding(top = 18.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        seasons.forEach { (id, label) -> BotanicalChip(label, "finance-season-$id", id == selected) { pick(id) } }
    }
}

@Composable
private fun CashCard(cash: FinanceCash) {
    val ink = Color(0xFFF6F1E4); val soft = Color(0xFFC9D9B0)
    Column(Modifier.fillMaxWidth().background(botanical.cash, RoundedCornerShape(26.dp)).testTag("finance-cash").padding(20.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Kas ${cash.month}", Modifier.weight(1f).alignByBaseline().semantics { heading() }, style = Type.headingMedium, color = ink)
            Text(cash.span, Modifier.alignByBaseline(), style = Type.caption, color = soft)
        }
        val amounts = listOf("Uang masuk" to cash.income, "Uang keluar" to cash.spent)
        // A billion-rupiah figure or a large font needs the whole width.
        val stacked = LocalDensity.current.fontScale > 1.05f || amounts.any { (_, v) -> v != null && v.precision() - v.scale() > 8 }
        val cell: @Composable (Pair<String, BigDecimal?>, Modifier) -> Unit = { (label, value), m ->
            Column(m.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) { Text(label, style = Type.note, color = Color(0xFFDCE6CB)); Text(value?.let(FarmFormat::money) ?: "Belum tersedia", style = Type.amount, color = ink) } }
        if (stacked) Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { amounts.forEach { cell(it, Modifier) } }
        else Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { amounts.forEach { cell(it, Modifier.weight(1f)) } }
        Text("Dari penjualan dan pembayaran yang tercatat di semua GH.", Modifier.padding(top = 12.dp), style = Type.caption, color = soft)
    }
}

/** A `.kv` row whose label carries a muted note, with [swatch] for chart rows. */
@Composable
internal fun NotedRow(label: String, value: String, note: String? = null, swatch: Color? = null, strong: Boolean = false, tag: String? = null) {
    val c = botanical
    val text: @Composable (Modifier) -> Unit = { m -> Row(m, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        swatch?.let { Box(Modifier.size(12.dp).background(it, RoundedCornerShape(4.dp))) }
        Text(buildAnnotatedString { append(label); if (note != null) { append(' '); withStyle(SpanStyle(color = c.muted, fontWeight = FontWeight.Medium)) { append(note) } } }, style = if (strong) Type.kvValue else Type.kv, color = c.ink)
    } }
    val box = Modifier.fillMaxWidth().then(tag?.let { Modifier.testTag(it) } ?: Modifier).semantics(mergeDescendants = true) {}.padding(vertical = 9.dp)
    if (LocalDensity.current.fontScale > 1.4f) Column(box) { text(Modifier); Text(value, style = Type.kvValue.copy(fontFeatureSettings = "tnum"), color = c.ink) }
    else Row(box, horizontalArrangement = Arrangement.spacedBy(12.dp)) { text(Modifier.weight(1f)); Text(value, style = Type.kvValue.copy(fontFeatureSettings = "tnum"), color = c.ink, textAlign = TextAlign.End) }
}

/** The split bar (`.meter`) of any parts in their colours. */
@Composable
internal fun SplitMeter(parts: List<Pair<BigDecimal, Color>>, modifier: Modifier = Modifier, whole: BigDecimal? = null) {
    val total = whole ?: parts.fold(BigDecimal.ZERO) { a, p -> a + p.first }
    Row(modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(botanical.variant)) {
        var used = 0f
        if (total.signum() > 0) parts.forEach { (value, color) -> val w = value.divide(total, 6, RoundingMode.HALF_UP).toFloat(); if (w > 0f) { Box(Modifier.weight(w).fillMaxHeight().background(color)); used += w } }
        if (used in 0.0001f..0.9999f) Spacer(Modifier.weight(1f - used))
    }
}

@Composable
private fun CostSection(detail: SeasonDetail, houses: Int, actions: FinanceActions) {
    val c = botanical
    val costs = detail.costs
    SectionHead("Biaya ${detail.name}", "$houses GH ${if (detail.running) "aktif" else "ikut"}")
    BotanicalPanel(Modifier.testTag("finance-tc")) { Column(Modifier.padding(16.dp)) {
        Text("Total biaya musim", style = Type.note, color = c.muted)
        Text(moneyOrBlank(costs.farm.tc), Modifier.padding(top = 2.dp).testTag("finance-tc-value"), style = Type.seasonTotal, color = c.ink)
        SplitMeter(listOf((costs.farm.fc ?: BigDecimal.ZERO) to c.ink, (costs.farm.vc ?: BigDecimal.ZERO) to c.leaf), Modifier.padding(top = 12.dp))
        Spacer(Modifier.height(6.dp))
        NotedRow("Biaya tetap", moneyOrBlank(costs.farm.fc), "(sewa, upah, penyusutan)")
        HorizontalDivider(color = c.outline); NotedRow("Biaya variabel", moneyOrBlank(costs.farm.vc), "(benih, media, nutrisi)")
        val per = costs.greenhouses
        if (per != null) per.forEach { gh -> HorizontalDivider(color = c.outline); NotedRow("Total biaya ${gh.name}", moneyOrBlank(gh.cost.tc), tag = "finance-tc-gh-${gh.greenhouseId}") }
        else { HorizontalDivider(color = c.outline); NotedRow("Total biaya per GH", moneyOrBlank(costs.perGreenhouse.tc)) }
        Spacer(Modifier.height(10.dp))
        BotanicalBanner(", angka rencana per GH yang sudah memuat sewa dan upah. Biaya variabel naik setiap Anda mencatat belanja bahan (Variabel Cost).", BannerTone.Info, lead = "Biaya tetap memakai biaya standar", tight = true)
        costs.copiedNote()?.let { Spacer(Modifier.height(10.dp)); BotanicalBanner(it, BannerTone.Warn) }
        BotanicalButton("Lihat dan ubah biaya standar", "finance-edit-costs", modifier = Modifier.padding(top = 12.dp).fillMaxWidth(), icon = Glyph.Doc, outline = true, compact = true, click = actions.standard)
    } }
}

@Composable
internal fun MiniStat(label: String, value: String, modifier: Modifier) {
    Column(modifier.fillMaxHeight().background(botanical.background, RoundedCornerShape(14.dp)).semantics(mergeDescendants = true) {}.padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, style = Type.caption, color = botanical.muted); Text(value, style = Type.action.copy(fontFeatureSettings = "tnum"), color = botanical.ink)
    }
}

/** Total, Terjual and Transaksi in three boxes; stacked when the money would not fit a third. */
@Composable
internal fun SalesStats(slot: SalesSlot) {
    val cells = listOf("Total" to rupiah(slot.amount), "Terjual" to kgLabel(slot.kg), "Transaksi" to slot.count.toString())
    if (LocalDensity.current.fontScale > 1.15f) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { cells.forEach { (l, v) -> Row(Modifier.height(IntrinsicSize.Min)) { MiniStat(l, v, Modifier.weight(1f)) } } }
    // A total in the millions takes more than a third of the card.
    else Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) { cells.forEachIndexed { i, (l, v) -> MiniStat(l, v, Modifier.weight(if (i == 0 && cells[0].second.length > 9) 1.45f else 1f)) } }
}

@Composable
private fun SalesSection(detail: SeasonDetail, stock: BigDecimal?, actions: FinanceActions) {
    val c = botanical
    val total = detail.sales.total
    SectionHead("Penjualan ${detail.name}")
    BotanicalPanel { Column(Modifier.padding(16.dp)) {
        SalesStats(total)
        Text(listOfNotNull(if (total.count == 0) "Belum ada penjualan ${detail.name}." else "Hanya penjualan yang sudah lunas.", stock?.let { "Stok siap jual: ${kgLabel(it)}." }).joinToString(" "), Modifier.padding(top = 10.dp), style = Type.note, color = c.muted)
        ButtonPair({ BotanicalButton("Penjualan", "finance-all-sales", modifier = it, icon = Glyph.Receipt, outline = true, compact = true, click = actions.sales) },
            { BotanicalButton("Pembeli", "finance-buyers", modifier = it, icon = Glyph.Orang, outline = true, compact = true, click = actions.buyers) }, Modifier.padding(top = 12.dp))
    } }
}

@Composable
private fun WeeklyCard(view: FinanceView, pick: (String) -> Unit) {
    val c = botanical
    BotanicalPanel(Modifier.testTag("finance-weekly")) { Column(Modifier.padding(16.dp)) {
        Text("Penjualan per minggu", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
        BotanicalHint("Penjualan lunas. Ketuk batang untuk melihat rincian.", Modifier.padding(top = 2.dp, bottom = 10.dp))
        val chart = view.chart
        if (view.chartSeasons.size > 1) BotanicalSegments(view.chartSeasons.map { it.second }, view.chartSeasons.indexOfFirst { it.first == chart?.farmSeasonId }, tags = view.chartSeasons.map { "finance-chart-${it.first}" }) { pick(view.chartSeasons[it].first) }
        val bars = chart?.let { SeasonOverview(emptyList(), it).weeklyBars() }.orEmpty().filter { it.total().signum() > 0 }
        when {
            chart == null || view.chartLoading -> Text("Memuat penjualan…", Modifier.padding(top = 14.dp), style = Type.note, color = c.muted)
            bars.isEmpty() -> Text("Belum ada penjualan lunas di ${chart.name}. Grafik muncul setelah penjualan pertama lunas.", Modifier.padding(top = 14.dp), style = Type.note, color = c.muted)
            else -> WeekBars(chart, bars)
        }
    } }
}

@Composable
private fun WeekBars(detail: SeasonDetail, bars: List<WeekBar>) {
    val c = botanical
    var chosen by rememberSaveable(detail.farmSeasonId) { mutableStateOf<String?>(null) }
    val on = bars.find { it.key == chosen } ?: bars.last()
    val heights = stackHeights(bars, 120f)
    // Up to three weeks fit at the reference width; a long season scrolls sideways and opens on its newest weeks.
    val scroll = rememberScrollState(Int.MAX_VALUE)
    val many = bars.size > 4
    Column(Modifier.padding(top = 14.dp).then(if (many) Modifier.horizontalScroll(scroll) else Modifier.fillMaxWidth())) {
        Row(Modifier.then(if (many) Modifier else Modifier.fillMaxWidth()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            bars.forEachIndexed { i, bar ->
                val width = if (many) Modifier.width(72.dp) else Modifier.weight(1f, fill = false).widthIn(max = 96.dp).fillMaxWidth()
                Column(width.height(168.dp).clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)).background(if (bar.key == on.key) c.variant else Color.Transparent).testTag("finance-week-${bar.key}")
                    .selectable(bar.key == on.key, role = Role.RadioButton) { chosen = bar.key }.semantics { contentDescription = "Minggu ${bar.label}, ${rupiah(bar.total())}" }.padding(start = 8.dp, end = 8.dp, top = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    Text(shortMillions(bar.total()), Modifier.padding(bottom = 4.dp), style = Type.tag, color = c.ink, maxLines = 1)
                    val parts = heights[i].mapIndexed { k, h -> h to SaleColors[k].second }.filter { it.first > 0f }.reversed()
                    parts.forEachIndexed { k, (h, color) -> Box(Modifier.widthIn(max = 44.dp).fillMaxWidth().height(h.dp).background(color, if (k == 0) RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp) else RoundedCornerShape(0.dp))) }
                }
            }
        }
        HorizontalDivider(color = c.outline, modifier = if (many) Modifier.width((bars.size * 80 - 8).dp) else Modifier)
        Row(Modifier.padding(top = 6.dp).then(if (many) Modifier else Modifier.fillMaxWidth()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            bars.forEach { Text(it.label, if (many) Modifier.width(72.dp) else Modifier.weight(1f, fill = false).widthIn(max = 96.dp).fillMaxWidth(), style = Type.caption, color = c.muted, textAlign = TextAlign.Center) }
        }
    }
    val count = detail.weekly.find { it.key == on.key }?.sales?.total?.count ?: 0
    Column(Modifier.padding(top = 12.dp).fillMaxWidth().background(c.background, RoundedCornerShape(16.dp)).testTag("finance-week-detail").padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text("${on.label} · ${rupiah(on.total())} · $count transaksi", style = Type.label, color = c.ink)
        val rows = listOf(on.partner, on.retail, on.consumer, on.unspecified).mapIndexed { i, v -> SaleColors[i] to v }.filterIndexed { i, (_, v) -> i < 3 || v.signum() > 0 }
        rows.forEachIndexed { i, (kind, value) -> if (i > 0) HorizontalDivider(color = c.outline); NotedRow(kind.first, rupiah(value), swatch = kind.second) }
    }
}

@Composable
private fun HouseSalesCard(detail: SeasonDetail, houses: Map<String, String>) {
    val c = botanical
    BotanicalPanel(Modifier.testTag("finance-by-greenhouse")) { Column(Modifier.padding(16.dp)) {
        Text("Penjualan per GH, ${detail.name}", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
        val most = detail.byGreenhouse.maxOfOrNull { it.sales.amount } ?: BigDecimal.ZERO
        detail.byGreenhouse.forEach { row -> Column(Modifier.padding(top = 12.dp).semantics(mergeDescendants = true) {}) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(listOfNotNull(row.name, houses[row.id]?.takeIf { it.isNotBlank() }).joinToString(" · "), Modifier.weight(1f), style = Type.body, fontWeight = FontWeight.SemiBold, color = c.ink)
                Text(rupiah(row.sales.amount), style = Type.action.copy(fontFeatureSettings = "tnum"), color = c.ink)
            }
            SplitMeter(listOf(row.sales.amount to SaleColors[1].second), Modifier.padding(top = 6.dp), most)
            Text(if (row.sales.amount.signum() > 0) "${kgLabel(row.sales.kg)} terjual" else "Belum ada penjualan lunas", Modifier.padding(top = 4.dp), style = Type.caption, color = c.muted)
        } }
    } }
}
