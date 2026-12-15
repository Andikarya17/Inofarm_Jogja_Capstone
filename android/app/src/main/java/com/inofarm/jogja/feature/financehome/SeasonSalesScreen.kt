package com.inofarm.jogja.feature.financehome

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.ShellBleed
import com.inofarm.jogja.feature.auth.userMessage
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.history.BotanicalLinkRow
import com.inofarm.jogja.feature.history.RecordCard
import com.inofarm.jogja.feature.history.RecordLine
import com.inofarm.jogja.feature.history.saleLine
import org.json.JSONObject
import java.math.BigDecimal
import java.time.OffsetDateTime

/** Filters of "Penjualan Musim n"; [type] "all" or a wire buyer type, [greenhouse] null = all. */
data class SalesFilter(val query: String = "", val type: String = "all", val greenhouse: String? = null) {
    val any: Boolean get() = query.isNotBlank() || type != "all" || greenhouse != null
}

/** One sale of the season, paid or not, ready for its row. */
internal class SeasonSale(val line: RecordLine, val type: String, val houses: Set<String>, val paid: Boolean, val amount: BigDecimal, val kg: BigDecimal) {
    companion object {
        private fun JSONObject.word(key: String) = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
        private fun JSONObject.amount(key: String) = word(key)?.toBigDecimalOrNull() ?: BigDecimal.ZERO

        /** Active sales, newest first; unreadable bodies are left out. */
        fun list(bodies: List<JSONObject>): List<SeasonSale> = bodies.filter { it.optString("record_state", "active") == "active" }.mapNotNull { body -> runCatching {
            val lines = (body.optJSONArray("lines") ?: body.optJSONArray("items"))?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty()
            val own = body.word("greenhouse_id").orEmpty()
            val record = LocalRecord(body.getString("id"), "sale", own, 1, null, body.optLong("version", 1), body, body, null, SyncState.ACCEPTED, null)
            SeasonSale(saleLine(record, CultivationUiState()), body.word("customer_type") ?: "unspecified", (lines.mapNotNull { it.word("greenhouse_id") } + own).filter { it.isNotBlank() }.toSet(),
                body.optString("payment_status", "paid") == "paid", body.amount("total_amount"), lines.fold(BigDecimal.ZERO) { sum, l -> sum + l.amount("quantity_kg") }) to OffsetDateTime.parse(body.getString("paid_at")).toInstant()
        }.getOrNull() }.sortedByDescending { it.second }.map { it.first }

        fun filter(all: List<SeasonSale>, by: SalesFilter): List<SeasonSale> = all.filter { (by.query.isBlank() || it.line.title.contains(by.query.trim(), ignoreCase = true)) && (by.type == "all" || it.type == by.type) && (by.greenhouse == null || by.greenhouse in it.houses) }
        /** Paid sales only, as in the season totals. */
        fun total(rows: List<SeasonSale>) = rows.filter { it.paid }.let { p -> SalesSlot(p.fold(BigDecimal.ZERO) { a, r -> a + r.amount }, p.fold(BigDecimal.ZERO) { a, r -> a + r.kg }, p.size) }
    }
}

internal class SalesPageView(val season: String, val running: Boolean, val rows: List<SeasonSale>?, val houses: List<Pair<String, String>>, val filter: SalesFilter, val stock: String?, val error: String? = null, val buyers: Int? = null)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SalesPage(view: SalesPageView, change: (SalesFilter) -> Unit, open: (String) -> Unit, buyers: () -> Unit, sell: () -> Unit, retry: () -> Unit) {
    val c = botanical
    val by = view.filter
    val shown = view.rows?.let { SeasonSale.filter(it, by) }
    Column(Modifier.fillMaxSize().testTag("season-sales-page")) {
        LazyColumn(Modifier.weight(1f).testTag("season-sales-list"), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            item("totals") { Column {
                SalesStats(SeasonSale.total(shown.orEmpty()))
                Text(if (by.any) "Hasil pencarian, penjualan lunas saja." else "Total penjualan lunas ${view.season}.", Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp), style = Type.note, color = c.muted)
            } }
            item("search") { Box(Modifier.padding(top = 14.dp)) { BotanicalField("Cari pembeli", by.query, { change(by.copy(query = it)) }, "season-sales-search", placeholder = "Contoh: Toko Buah") } }
            item("filters") { Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("all" to "Semua", "consumer" to "Perorangan", "retail" to "Retail", "partner" to "Mitra").forEach { (id, name) -> BotanicalChip(name, "season-sales-type-$id", by.type == id) { change(by.copy(type = id)) } } }
                FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotanicalChip("Semua GH", "season-sales-gh-all", by.greenhouse == null) { change(by.copy(greenhouse = null)) }
                    view.houses.forEach { (id, name) -> BotanicalChip(name, "season-sales-gh-$id", by.greenhouse == id) { change(by.copy(greenhouse = id)) } } }
                view.stock?.let { Text("Stok siap jual: $it", Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp), style = Type.note, color = c.muted) }
            } }
            when {
                view.error != null -> item("error") { Column(Modifier.padding(top = 12.dp)) { BotanicalBanner("Penjualan belum bisa dibaca. ${view.error}", BannerTone.Bad); BotanicalLink("Coba lagi", "season-sales-retry", click = retry) } }
                shown == null -> item("loading") { FarmSkeleton("Membaca penjualan…", Modifier.padding(top = 12.dp), tag = "season-sales-loading") { SkeletonRows(3, 88.dp) } }
                shown.isEmpty() -> item("empty") { BotanicalPanel(Modifier.padding(top = 12.dp)) {
                    if (view.rows.isNotEmpty()) BotanicalEmpty(Glyph.Filter, "Tidak ada penjualan yang cocok", "Ubah kata pencarian atau pilihan di atas.", bg = c.variant) { BotanicalButton("Hapus pencarian dan filter", "season-sales-clear", outline = true, compact = true) { change(SalesFilter()) } }
                    else BotanicalEmpty(Glyph.Receipt, "Belum ada penjualan di ${view.season}", "Penjualan yang dicatat muncul di sini, lunas maupun DP, lengkap dengan pembelinya.", bg = c.honey, ink = c.onHoney) } }
                // Long seasons are drawn in cards of twenty so scrolling stays smooth.
                else -> shown.chunked(20).forEachIndexed { i, part -> item("rows-$i") { Box(Modifier.padding(top = 12.dp)) { RecordCard(part.map { it.line }, { it.moment() }) { open(it.id) } } } }
            }
            item("buyers") { BotanicalPanel(Modifier.padding(top = 12.dp), color = c.background) { BotanicalLinkRow("Pembeli", if (view.buyers == null) "Perorangan, retail, mitra" else "${view.buyers} pembeli · perorangan, retail, mitra", Glyph.Orang, c.sage, c.ink, "season-sales-buyers", click = buyers) } }
        }
        BotanicalBottom { BotanicalButton("Catat penjualan", "season-sales-add", view.running, Modifier.weight(1f), Glyph.Plus, click = sell) }
    }
}

/** Penjualan of one season, read from the records on this phone. */
@Composable internal fun SeasonSalesScreen(detail: SeasonDetail?, loadSales: suspend (String) -> List<JSONObject>, onBack: () -> Unit, onOpen: ((String) -> Unit)?, onBuyers: () -> Unit, onSell: () -> Unit, stock: (String) -> String?,
    /** Search, type and greenhouse filters, held by the caller so they survive opening a sale and coming back. */
    filter: SalesFilter = SalesFilter(), onFilter: (SalesFilter) -> Unit = {}, refresh: Long = 0L, seasonError: String? = null, countBuyers: suspend () -> Int? = { null }, onRetry: () -> Unit = {}) {
    var rows by remember(detail?.farmSeasonId) { mutableStateOf<List<SeasonSale>?>(null) }
    var error by remember(detail?.farmSeasonId) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    // Buyers live on the server; without a connection the row shows no number.
    val buyers by produceState<Int?>(null) { value = runCatching { countBuyers() }.getOrNull() }
    LaunchedEffect(detail?.farmSeasonId, refresh, attempt) { if (detail != null) runCatching { SeasonSale.list(loadSales(detail.farmSeasonId)) }.onSuccess { rows = it; error = null }.onFailure { error = userMessage(it) } }
    Column(with(ShellBleed) { Modifier.bleed(LocalShellInset.current) }.fillMaxSize()) {
        BotanicalTop(detail?.let { "Penjualan ${it.name}" } ?: "Penjualan musim", onBack, "season-sales-back")
        if (detail == null) Column(Modifier.padding(horizontal = 20.dp)) {
            if (seasonError == null) FarmSkeleton("Memuat musim…", tag = "season-sales-loading") { SkeletonRows(4, 88.dp) }
            else { BotanicalBanner("Musim belum bisa dimuat. $seasonError", BannerTone.Bad); BotanicalLink("Coba lagi", "season-sales-retry", click = onRetry) }
        } else SalesPage(SalesPageView(detail.name, detail.running, rows?.let { all -> all.filter { sale -> sale.houses.isEmpty() || detail.byGreenhouse.isEmpty() || detail.byGreenhouse.any { it.id in sale.houses } } }, detail.byGreenhouse.map { it.id to it.name }, filter, if (detail.running) stock(detail.farmSeasonId) else null, error, buyers), onFilter, { onOpen?.invoke(it) }, onBuyers, onSell) { attempt++ }
    }
}
