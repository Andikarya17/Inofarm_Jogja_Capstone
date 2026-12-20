package com.inofarm.jogja.feature.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.ShellBleed
import com.inofarm.jogja.feature.activities.BotanicalDate

internal class HistoryPage(val kind: HistoryKind, val days: List<Pair<String, List<RecordLine>>>, val scope: String, val filters: Int,
    val saleNote: String? = null, val loading: Boolean = false, val error: String? = null, val notice: String? = null, val hasMore: Boolean = false)

internal class HistoryActions(val kind: (HistoryKind) -> Unit, val filter: () -> Unit, val clear: () -> Unit, val open: (RecordLine) -> Unit,
    val trend: () -> Unit, val recap: () -> Unit, val payments: () -> Unit, val assets: () -> Unit, val more: () -> Unit, val retry: () -> Unit, val export: (() -> Unit)? = null)

/** The sun or moon beside a page title: the icon shows what a tap gives. */
@Composable
internal fun BotanicalThemeButton() {
    val theme = LocalFarmTheme.current
    IconButton({ theme.select(if (theme.dark) ThemeMode.LIGHT else ThemeMode.DARK) }, Modifier.testTag("theme-toggle")
        .semantics { contentDescription = if (theme.dark) "Ganti ke tema terang" else "Ganti ke tema gelap" }) { (if (theme.dark) Glyph.Sun else Glyph.Moon).Draw(20) }
}

@Composable
private fun KindTile(kind: HistoryKind, active: Boolean, modifier: Modifier, pick: () -> Unit) {
    val c = botanical
    val shape = RoundedCornerShape(14.dp)
    Column(modifier.fillMaxHeight().heightIn(min = 62.dp).clip(shape).background(if (active) c.sage else c.surface)
        .border(if (active) 2.dp else 1.5.dp, if (active) c.ink else c.outline, shape).testTag("history-chip-${kind.id}")
        .selectable(active, role = Role.Tab, onClick = pick).padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
        kind.icon.Draw(20)
        Text(kind.label, style = Type.step, fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold, color = c.ink, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun WorkerHistoryKinds(selected: String, pick: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val columns = if (maxWidth >= 300.dp && LocalDensity.current.fontScale <= 1.5f) 3 else 2
        Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
            listOf(HistoryKind.Activity, HistoryKind.Measurement, HistoryKind.Harvest).chunked(columns).forEach { kinds ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                    kinds.forEach { kind -> KindTile(kind, selected == kind.id, Modifier.weight(1f)) { pick(kind.id) } }
                    repeat(columns - kinds.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun HistoryKinds(selected: HistoryKind, pick: (HistoryKind) -> Unit) {
    val c = botanical
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HistoryKind.entries.filter { it != HistoryKind.Sale }.chunked(if (LocalDensity.current.fontScale > 1.15f) 2 else 4).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { kind -> KindTile(kind, selected == kind, Modifier.weight(1f)) { pick(kind) } }
            }
        }
        val active = selected == HistoryKind.Sale
        val shape = RoundedCornerShape(14.dp)
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape).background(if (active) c.sage else c.surface)
            .border(if (active) 2.dp else 1.5.dp, if (active) c.ink else c.outline, shape).testTag("history-chip-sale")
            .selectable(active, role = Role.Tab) { pick(HistoryKind.Sale) }.padding(horizontal = if (active) 18.dp else 17.5.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Glyph.Tren.Draw(20)
            Text(HistoryKind.Sale.label, Modifier.weight(1f), style = Type.chip, fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold, color = c.ink)
            if (active) Glyph.Check.Draw(20)
        }
    }
}

/** A row with medal, title, one line and a chevron (`.row`). */
@Composable
internal fun BotanicalLinkRow(title: String, detail: String, icon: Glyph, bg: Color, ink: Color, tag: String, enabled: Boolean = true, chevron: Boolean = true, badge: String? = null, titleColor: Color = botanical.ink, badgeGood: Boolean = false, click: () -> Unit) {
    val large = LocalDensity.current.fontScale > 1.3f
    val mark = @Composable { badge?.let { if (badgeGood) BotanicalTag(it, botanical.successContainer, botanical.success) else BotanicalTag(it) } ?: Unit }
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).testTag(tag).clickable(enabled, role = Role.Button, onClick = click).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        BotanicalMedal(icon, bg, ink)
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.action, color = titleColor)
            Text(detail, style = Type.linkDetail, color = botanical.muted)
            if (large) mark()
        }
        if (!large) mark()
        if (chevron) Glyph.Next.Draw(20, botanical.ink, line = true)
    }
}

/** The small semibold line above a card. */
@Composable
internal fun BotanicalOverline(text: String, top: Int = 18) {
    Text(text, Modifier.padding(start = 4.dp, end = 4.dp, top = top.dp, bottom = 8.dp).semantics { heading() }, style = Type.label, color = botanical.muted)
}

@Composable
internal fun HistoryPageView(page: HistoryPage, actions: HistoryActions, list: LazyListState = rememberLazyListState()) {
    val c = botanical
    LazyColumn(with(ShellBleed) { Modifier.bleed(LocalShellInset.current) }.fillMaxSize().testTag("finance-history-list"), list, PaddingValues(bottom = 24.dp)) {
        item("kinds") { Box(Modifier.padding(horizontal = 20.dp)) { HistoryKinds(page.kind, actions.kind) } }
        item("head-${page.kind.id}") { Column(Modifier.padding(horizontal = 20.dp)) {
            if (page.kind == HistoryKind.Activity) actions.export?.let { export ->
                Spacer(Modifier.height(12.dp))
                BotanicalPanel(color = c.background) {
                    BotanicalLinkRow("Ekspor Excel", "Kegiatan per GH dan musim", Glyph.Rekap, c.sage, c.ink, "activity-export-open", click = export)
                }
            }
            page.saleNote?.let { Text(it, Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp), style = Type.note, color = c.muted) }
            if (page.kind == HistoryKind.Measurement) { Spacer(Modifier.height(12.dp)); BotanicalPanel(color = c.background) {
                BotanicalLinkRow("Tren pengukuran", "EC sebelum dan sesudah inject per GH", Glyph.Tren, c.sky, c.onSky, "measurement-trend-open", click = actions.trend) } }
            if (page.kind == HistoryKind.Harvest) { Spacer(Modifier.height(12.dp)); BotanicalPanel(color = c.background) {
                BotanicalLinkRow("Rekap panen", "Hasil, target dan layak atau cacat per GH", Glyph.Rekap, c.honey, c.onHoney, "harvest-progress-open", click = actions.recap) } }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(page.scope, Modifier.weight(1f), style = Type.note, color = c.muted)
                FilterButton(page.filters, "finance-history-filters", "Filter riwayat", actions.filter)
            }
            page.notice?.let { Spacer(Modifier.height(12.dp)); BotanicalBanner(it, BannerTone.Warn) }
        } }
        when {
            page.error != null -> item("error") { Column(Modifier.padding(horizontal = 20.dp).padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BotanicalBanner(page.error, BannerTone.Bad, title = "Riwayat belum bisa dimuat")
                BotanicalButton("Coba lagi", "history-retry", outline = true, compact = true, modifier = Modifier.fillMaxWidth(), click = actions.retry)
            } }
            page.loading && page.days.isEmpty() -> item("loading") { FarmSkeleton("Memuat riwayat…", Modifier.padding(horizontal = 20.dp).padding(top = 18.dp), tag = "history-loading") { SkeletonRows(4, 88.dp) } }
            page.days.isEmpty() && !page.hasMore -> item("empty") {
                val filtered = page.filters > 0
                BotanicalEmpty(Glyph.Filter, if (filtered) "Belum ada catatan untuk pilihan ini" else "Belum ada catatan ${if (page.kind == HistoryKind.Sale) "penjualan" else page.kind.label.lowercase()}",
                    when {
                        filtered -> "Ubah atau hapus filter untuk melihat catatan lain."
                        page.kind == HistoryKind.Sale -> "Penjualan yang dicatat muncul di sini, lunas maupun DP."
                        page.kind == HistoryKind.Harvest -> "Panen yang dicatat akan muncul di sini."
                        else -> "Catatan baru muncul di sini setelah disimpan."
                    }, bg = c.variant, action = if (!filtered) null else ({ BotanicalButton("Hapus semua filter", "history-clear-filter", outline = true, compact = true, click = actions.clear) }))
            }
        }
        page.days.forEach { (day, lines) ->
            item("day-$day") { Column(Modifier.padding(horizontal = 20.dp)) {
                BotanicalOverline(day)
                RecordCard(lines, RecordLine::meta, actions.open)
            } }
        }
        if (page.hasMore) item("more") { BotanicalButton("Muat 50 berikutnya", "finance-history-more", !page.loading, Modifier.padding(horizontal = 20.dp).padding(top = 18.dp).fillMaxWidth(),
            outline = true, compact = true, click = actions.more) }
        item("finance-links") {
            val shape = RoundedCornerShape(22.dp)
            Column(Modifier.padding(horizontal = 20.dp).padding(top = 22.dp).fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.outline, shape).padding(1.dp)) {
                Text("Catatan lain di Keuangan", Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp), style = Type.label, color = c.muted)
                BotanicalLinkRow("Pembayaran biaya", "Biaya Tetap (Fix Cost) dan belanja bahan", Glyph.Expense, c.terra, c.onTerra, "history-chip-expense", click = actions.payments)
                HorizontalDivider(color = c.outline)
                BotanicalLinkRow("Aset", "Daftar aset dan penyusutannya", Glyph.Asset, c.sky, c.onSky, "history-chip-asset", click = actions.assets)
            }
        }
    }
}

/** "Filter", or "Filter · 2" filled in when something is chosen. */
@Composable
internal fun FilterButton(count: Int, tag: String, spoken: String, click: () -> Unit) {
    val c = botanical
    val on = count > 0
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.heightIn(min = if (LocalBotanicalWorker.current) FarmSpace.Touch else 44.dp)
        .clip(shape).background(if (on) c.sage else c.surface).border(if (on) 2.dp else 1.5.dp, if (on) c.ink else c.outline, shape)
        .testTag(tag).clickable(role = Role.Button, onClick = click).semantics { contentDescription = if (on) "$spoken, $count aktif" else spoken }
        .padding(horizontal = if (on) 16.dp else 15.5.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Glyph.Filter.Draw(20)
        Text(if (on) "Filter · $count" else "Filter", style = Type.chip, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, color = c.ink)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FilterChips(label: String, options: List<Pair<String, String>>, selected: String, tag: String, pick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BotanicalLabel(label)
        FlowRow(Modifier.selectableGroup().testTag(tag), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (id, name) -> BotanicalChip(name, "$tag-option-${id.ifEmpty { "any" }}", id == selected) { pick(id) } }
        }
    }
}

/** The whole Filter riwayat sheet; nothing applies before Terapkan filter. */
@Composable
internal fun HistoryFilterBody(start: HistoryPick, options: HistoryOptions, close: () -> Unit, apply: (HistoryPick) -> Unit) {
    var pick by rememberSaveable(stateSaver = HistoryPick.Saver) { mutableStateOf(start) }
    var checked by remember { mutableStateOf(false) }
    BotanicalSheetBody("Filter riwayat", "history-filter-sheet", "history-filter-close", true, close, footer = {
        BotanicalButton("Hapus semua filter", "history-filter-clear", modifier = Modifier.weight(1f), outline = true, compact = true) { apply(HistoryPick()) }
        BotanicalButton("Terapkan filter", "history-apply", modifier = Modifier.weight(1f), compact = true) { checked = true; if (pick.dateError == null) apply(pick) }
    }) {
        Column(Modifier.padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            FilterChips("Greenhouse", listOf("" to "Semua GH") + options.houses, pick.house.orEmpty(), "history-gh") { pick = pick.copy(house = it.ifEmpty { null }) }
            FilterChips("Musim", options.shown, pick.season.orEmpty(), "history-season") { pick = pick.copy(season = it.ifEmpty { null }) }
            if (options.varieties.isNotEmpty()) FilterChips("Varietas", listOf("" to "Semua") + options.varieties.map { it to it }, pick.variety.orEmpty(), "history-group") { pick = pick.copy(variety = it.ifEmpty { null }) }
            FilterChips("Status", listOf("" to "Semua") + HistoryPick.statuses.map { it to it }, pick.status.orEmpty(), "history-state") { pick = pick.copy(status = it.ifEmpty { null }) }
            FilterChips("Tanggal", listOf("" to "Semua tanggal", HistoryPick.WEEK to "7 hari terakhir", HistoryPick.CUSTOM to "Pilih tanggal"), pick.range, "history-range") { pick = pick.copy(range = it) }
            if (pick.range == HistoryPick.CUSTOM) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DateRange(pick.from, pick.until, "history", checked && pick.dateError != null, { pick = pick.copy(from = it) }) { pick = pick.copy(until = it) }
                if (checked) pick.dateError?.let { BotanicalError(it) }
            }
            BotanicalHint("Pengukuran dan kegiatan dicatat per GH, jadi tampil untuk semua varietas di GH itu.")
        }
    }
}

/** "Dari tanggal" and "Sampai tanggal" side by side, stacked at large fonts. */
@Composable
internal fun DateRange(from: String, until: String, tag: String, invalid: Boolean, start: (String) -> Unit, end: (String) -> Unit) {
    if (LocalDensity.current.fontScale > 1.4f) Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        BotanicalDate("Dari tanggal", from, "$tag-from", invalid, start); BotanicalDate("Sampai tanggal", until, "$tag-until", invalid, end)
    } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f)) { BotanicalDate("Dari tanggal", from, "$tag-from", invalid, start) }
        Box(Modifier.weight(1f)) { BotanicalDate("Sampai tanggal", until, "$tag-until", invalid, end) }
    }
}
