package com.inofarm.jogja.feature.farmseason

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.financehome.ButtonPair
import com.inofarm.jogja.feature.history.BotanicalLinkRow
import com.inofarm.jogja.feature.history.BotanicalOverline
import java.math.BigDecimal
import java.time.LocalDate

internal val HeroInk = Color(0xFFF6F1E4)
internal val HeroSoft = Color(0xFFDCE6CB)

/** A member greenhouse of the season page. */
internal class SeasonHouse(val id: String, val title: String, val detail: String, val name: String)

internal class SeasonPageView(val name: String, val open: Boolean, val span: String, val harvest: String, val sales: String, val houses: List<SeasonHouse>, val others: List<Pair<String, String>>,
    val costNote: String, val salesNote: String, val start: String, val copies: List<Pair<String, String>> = emptyList()) {
    companion object {
        fun of(season: FarmSeason, split: HarvestSplit?, others: List<Pair<String, String>>, costNote: String?, salesCount: Int?, copies: List<Pair<String, String>>, closedOn: LocalDate?, today: LocalDate): SeasonPageView {
            val harvested = split?.total ?: season.members.fold(BigDecimal.ZERO) { sum, m -> sum + m.harvestedKg }
            return SeasonPageView(season.name, season.open,
                if (season.open) "Berjalan sejak ${dateLabel(season.startDate)}" else listOf(closedOn?.let { "Ditutup ${dateLabel(it)}" } ?: "Ditutup", "mulai ${dayMonthLabel(season.startDate)}").joinToString(" · "),
                FarmFormat.kg(harvested.toPlainString()), FarmFormat.money(season.salesAmount.toPlainString()), season.members.map { m ->
                    val sowing = m.groups.mapNotNull { it.sowingDate }.minOrNull()
                    SeasonHouse(m.greenhouseId, listOf(m.greenhouseName, m.groups.map { it.varietyName }.filter { it.isNotBlank() }.distinct().joinToString(" dan ")).filter { it.isNotBlank() }.joinToString(" · "), when {
                        !m.greenhouseActive -> "Greenhouse nonaktif"
                        m.groups.isEmpty() -> "Masuk musim, belum semai"
                        sowing == null -> "Tanggal semai belum tercatat"
                        sowing.isAfter(today) -> "Semai ${dayMonthLabel(sowing)}, belum tiba"
                        else -> "Aktif · semai ${dayMonthLabel(sowing)}"
                    }, m.greenhouseName)
                }, others, costNote ?: "Biaya tetap per GH", salesCount?.let { "$it transaksi" } ?: "Semua penjualan musim ini", "${season.name} · mulai ${dayMonthLabel(season.startDate)}", copies)
        }
    }
}

internal class SeasonPageActions(val house: (String) -> Unit = {}, val remove: (SeasonHouse) -> Unit = {}, val join: (String) -> Unit = {}, val joinMany: () -> Unit = {}, val costs: () -> Unit = {}, val sales: () -> Unit = {}, val harvest: () -> Unit = {},
    val excel: (() -> Unit)? = null, val edit: () -> Unit = {}, val delete: () -> Unit = {}, val close: () -> Unit = {}, val reopen: () -> Unit = {}, val copy: (String) -> Unit = {})

/** Halaman musim (054, 059): totals, greenhouses in and outside, what belongs to the season, then edit, delete and close. */
@Composable
internal fun SeasonPage(view: SeasonPageView, actions: SeasonPageActions, busy: Boolean, notice: String?) {
    val c = botanical
    val large = LocalDensity.current.fontScale > 1.3f
    Column(Modifier.fillMaxSize().testTag("farm-season-page").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
        notice?.let { BotanicalBanner(it, BannerTone.Bad, Modifier.padding(bottom = 12.dp).testTag("farm-season-notice")) }
        Column(Modifier.fillMaxWidth().background(c.cash, RoundedCornerShape(26.dp)).testTag("farm-season-hero").padding(horizontal = 20.dp, vertical = 18.dp)) {
            Text(view.span, style = Type.note, color = HeroSoft)
            val facts = listOf("Panen" to view.harvest, "Penjualan" to view.sales, "Greenhouse" to view.houses.size.toString())
            val cell: @Composable (Pair<String, String>, Modifier) -> Unit = { (label, value), m -> Column(m.semantics(mergeDescendants = true) {}) {
                Text(label, style = Type.note, color = HeroSoft); Text(value, Modifier.padding(top = 2.dp), style = Type.total.copy(fontSize = 18.sp, lineHeight = 26.sp), color = HeroInk) } }
            if (large || view.sales.length > 12) Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { facts.forEach { cell(it, Modifier) } }
            else Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { facts.forEach { cell(it, Modifier.weight(if (it.second.length > 9) 1.5f else 1f)) } }
        }
        if (!view.open) {
            BotanicalBanner("Musim ini sudah ditutup. Angkanya dibekukan sebagai salinan laporan. Buka kembali bila masih ada catatan yang tertinggal.", BannerTone.Info, Modifier.padding(top = 12.dp))
            BotanicalButton("Buka kembali musim", "farm-season-reopen", !busy, Modifier.fillMaxWidth().padding(top = 10.dp), compact = true, click = actions.reopen)
        }
        BotanicalOverline("Greenhouse di musim ini")
        BotanicalPanel {
            if (view.houses.isEmpty()) Text("Belum ada greenhouse di musim ini.", Modifier.padding(16.dp), style = Type.note, color = c.muted)
            view.houses.forEachIndexed { i, house ->
                if (i > 0) HorizontalDivider(color = c.outline)
                HouseLine(house.title, house.detail, "farm-season-page-member-${house.id}", c.sage, c.ink, large, { actions.house(house.id) }) {
                    if (view.open) BotanicalLink("Keluarkan", "farm-season-remove-${house.id}", Modifier.semantics { contentDescription = "Keluarkan ${house.name} dari ${view.name}" }, c.muted, enabled = !busy) { actions.remove(house) }
                }
            }
        }
        if (view.open && view.others.isNotEmpty()) {
            BotanicalOverline("Belum ikut musim")
            BotanicalPanel { view.others.forEachIndexed { i, (id, name) ->
                if (i > 0) HorizontalDivider(color = c.outline)
                HouseLine(name, "Kosong", "farm-season-outside-$id", c.honey, c.onHoney, large, null) { SmallButton("Masukkan dan semai", "farm-season-join-$id", !busy) { actions.join(id) } }
            } }
            BotanicalButton("Masukkan beberapa GH sekaligus", "farm-season-add", !busy, Modifier.fillMaxWidth().padding(top = 10.dp), Glyph.Plus, outline = true, compact = true, click = actions.joinMany)
        }
        BotanicalOverline("Isi musim")
        BotanicalPanel {
            BotanicalLinkRow("Biaya Tetap (Fix Cost)", view.costNote, Glyph.Doc, c.sage, c.ink, "farm-season-costs", click = actions.costs)
            HorizontalDivider(color = c.outline)
            BotanicalLinkRow("Penjualan musim", view.salesNote, Glyph.Receipt, c.honey, c.onHoney, "farm-season-sales", click = actions.sales)
            HorizontalDivider(color = c.outline)
            BotanicalLinkRow("Ringkasan panen", "Per GH dan varietas", Glyph.Rekap, c.honey, c.onHoney, "farm-season-harvest-summary", click = actions.harvest)
            actions.excel?.let { HorizontalDivider(color = c.outline); BotanicalLinkRow("Unduh Excel musim", "Biaya dan penjualan", Glyph.Down, c.variant, c.ink, "farm-season-excel", chevron = false, click = it) }
        }
        if (view.copies.isNotEmpty()) {
            BotanicalOverline("Salinan laporan")
            BotanicalPanel { view.copies.forEachIndexed { i, (id, note) ->
                if (i > 0) HorizontalDivider(color = c.outline)
                BotanicalLinkRow("Salinan ke-${view.copies.size - i}", note, Glyph.Doc, c.sky, c.onSky, "farm-season-archive-$id") { actions.copy(id) }
            } }
        }
        BotanicalOverline("Pengaturan musim")
        BotanicalPanel {
            BotanicalLinkRow("Ubah nama dan tanggal", view.start, Glyph.Pencil, c.sage, c.ink, "farm-season-edit-open", !busy, click = actions.edit)
            HorizontalDivider(color = c.outline)
            BotanicalLinkRow("Hapus musim", "Hanya bila belum ada GH yang semai atau catatan", Glyph.Close, c.terra, c.onTerra, "farm-season-delete", !busy, titleColor = c.error, click = actions.delete)
        }
        if (view.open) Column(Modifier.padding(top = 40.dp).fillMaxWidth().border(1.5.dp, c.error, RoundedCornerShape(22.dp)).padding(17.5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Glyph.Warn.Draw(20, c.error, line = true); Text("Tutup musim", Modifier.semantics { heading() }, style = Type.action, color = c.error) }
            Text("Angka musim dibekukan menjadi laporan. Catatan baru tidak bisa masuk sampai dibuka kembali.", Modifier.padding(top = 6.dp, bottom = 12.dp), style = Type.note, color = c.muted)
            BotanicalButton("Periksa dan tutup ${view.name}", "farm-season-close", !busy, outline = true, danger = true, compact = true, click = actions.close)
        }
    }
}

@Composable
private fun HouseLine(title: String, detail: String, tag: String, bg: Color, ink: Color, stacked: Boolean, open: (() -> Unit)?, end: @Composable () -> Unit) {
    val words: @Composable (Modifier) -> Unit = { m ->
        Column(m.then(if (open == null) Modifier else Modifier.testTag(tag).clickable(role = Role.Button, onClick = open)).heightIn(min = 44.dp), verticalArrangement = Arrangement.Center) {
            Text(title, style = Type.action, color = botanical.ink); Text(detail, style = Type.linkDetail, color = botanical.muted) }
    }
    if (stacked) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { words(Modifier.fillMaxWidth()); end() }
    else Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        BotanicalMedal(Glyph.Gh, bg, ink); words(Modifier.weight(1f)); end() }
}

/** A 44 dp outline button inside a row. */
@Composable
private fun SmallButton(label: String, tag: String, enabled: Boolean, click: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(Modifier.heightIn(min = 44.dp).clip(shape).border(1.5.dp, botanical.ink, shape).testTag(tag).clickable(enabled, role = Role.Button, onClick = click).padding(horizontal = 13.5.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Text(label, style = Type.action, color = botanical.ink) }
}

/** One thing to look at before closing; [good] draws it in the calm tone. */
internal class CloseLine(val title: String, val detail: String, val icon: Glyph, val good: Boolean)

internal object CloseText {
    /** [checks] is the number of worker records waiting, null when it is not known. */
    fun lines(season: FarmSeason, check: CloseCheck, checks: Int?, copiedFrom: String?): List<CloseLine> = buildList {
        val open = check.unfinished.sumOf { it.second }
        if (open == 0) add(CloseLine("Semua panen sudah ditandai selesai", "Tidak ada kelompok yang masih dipanen.", Glyph.Check, true))
        else add(CloseLine("$open kelompok panen belum ditandai selesai", check.unfinished.flatMap { (house, count) ->
            // The server counts groups per greenhouse; the varieties can be named only when all of them are open.
            val groups = season.members.firstOrNull { it.greenhouseName == house }?.groups.orEmpty().map { it.varietyName }.filter { it.isNotBlank() }
            if (groups.size == count) groups.map { "$house $it" } else listOf("$house ($count kelompok)")
        }.joinToString(", ") + ". Boleh dibiarkan bila memang belum habis.", Glyph.Harvest, false))
        val left = check.unsold.fold(BigDecimal.ZERO) { sum, stock -> sum + stock.total }
        if (left.signum() == 0) add(CloseLine("Tidak ada sisa buah", "Semua panen tercatat sudah terjual atau belum ada panen.", Glyph.Check, true))
        else add(CloseLine("Sisa buah ${FarmFormat.kg(left.toPlainString())} belum terjual", check.unsold.joinToString(", ") { "${it.name} ${it.text()}" } + ". Tercatat di laporan sebagai buah belum terjual.", Glyph.Warn, false))
        if (checks != null) add(if (checks == 0) CloseLine("Semua catatan pekerja sudah dicek", "Tidak ada yang menunggu.", Glyph.Check, true)
            else CloseLine("$checks catatan pekerja belum dicek", "Boleh ditutup, tetapi sebaiknya dicek dulu.", Glyph.Cek, false))
        copiedFrom?.let { add(CloseLine("Biaya Tetap (Fix Cost) masih salinan $it", "Periksa dulu supaya angka laporan benar.", Glyph.Doc, false)) }
    }
}

/** Tutup musim (058): unpaid sales block closing; the other warnings are recorded in the report. */
@Composable
internal fun ClosePage(lines: List<CloseLine>, figures: List<Pair<String, String>>, openHarvest: Boolean, notes: String, busy: Boolean, error: String?, edit: (String) -> Unit, recap: () -> Unit, cancel: () -> Unit, unpaidSales: List<UnpaidSale> = emptyList(), closeBlocked: Boolean = false, close: () -> Unit) {
    val c = botanical
    val canClose = unpaidSales.isEmpty() && !closeBlocked
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).testTag("farm-season-close-page").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("Periksa dulu. Selain penjualan belum lunas, peringatan dicatat di laporan.", Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp), style = Type.note, color = c.muted)
            if (unpaidSales.isNotEmpty()) {
                BotanicalBanner(FarmSeasonErrors.unpaidMessage(unpaidSales.size), BannerTone.Bad, Modifier.padding(bottom = 12.dp).testTag("farm-season-unpaid-reason"))
                BotanicalFormCard(Modifier.padding(bottom = 12.dp).testTag("farm-season-unpaid-sales")) {
                    Text("Penjualan belum lunas", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
                    unpaidSales.forEachIndexed { index, sale ->
                        if (index > 0) HorizontalDivider(color = c.outline)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(sale.customer.ifBlank { "Pembeli tidak dicatat" }, style = Type.action, color = c.ink)
                            Text(FarmFormat.date(sale.date), style = Type.note, color = c.muted)
                            BotanicalKv(listOf(KvRow("Total", FarmFormat.money(sale.total)), KvRow("DP", sale.deposit?.let(FarmFormat::money) ?: "Belum ada")))
                        }
                    }
                }
            }
            error?.takeUnless { unpaidSales.isNotEmpty() && it == FarmSeasonErrors.unpaidMessage(unpaidSales.size) }?.let { BotanicalBanner(it, BannerTone.Bad, Modifier.padding(bottom = 12.dp)) }
            BotanicalPanel { lines.forEachIndexed { i, line ->
                if (i > 0) HorizontalDivider(color = c.outline)
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (line.good) BotanicalMedal(line.icon) else if (line.icon == Glyph.Warn) BotanicalMedal(line.icon, c.terra, c.onTerra) else BotanicalMedal(line.icon, c.honey, c.onHoney)
                    Column(Modifier.weight(1f)) { Text(line.title, style = Type.action, color = c.ink); Text(line.detail, style = Type.linkDetail, color = c.muted) }
                }
            } }
            if (openHarvest) BotanicalButton("Buka rekap untuk menandai selesai", "farm-season-close-recap", !busy, Modifier.fillMaxWidth().padding(top = 12.dp), Glyph.Rekap, outline = true, compact = true, click = recap)
            BotanicalFormCard(Modifier.padding(top = 12.dp), gap = 0.dp) {
                Text("Angka yang dibekukan", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
                BotanicalKv(figures.map { KvRow(it.first, it.second) })
            }
            Spacer(Modifier.height(14.dp))
            BotanicalField("Catatan penutupan", notes, { edit(it.take(1000)) }, "farm-season-close-notes", optional = true, placeholder = "Contoh: sisa buah GH1 dijual ke mitra minggu depan", singleLine = false, enabled = !busy)
        }
        BotanicalBottom {
            BotanicalButton("Batal", "farm-season-close-cancel", !busy, Modifier.weight(1f), outline = true, click = cancel)
            BotanicalButton(if (busy) "Menutup…" else "Tutup musim", "farm-season-close-next", !busy && canClose, Modifier.weight(1.305f), danger = true, click = close)
        }
    }
}

/** Masukkan ke musim (113): pick greenhouses, then read them back before saving. */
@Composable
internal fun JoinBody(season: String, choices: List<Pair<String, String>>, picked: Set<String>, reviewing: Boolean, busy: Boolean, error: String?, close: () -> Unit, pick: (Set<String>) -> Unit, review: () -> Unit, back: () -> Unit, save: () -> Unit) {
    val c = botanical
    BotanicalSheetBody(if (reviewing) "Ringkasan" else "Masukkan ke $season", "farm-season-add-sheet", "farm-season-add-close", !busy, close) {
        error?.let { BotanicalBanner(it, BannerTone.Bad, Modifier.testTag("farm-season-add-error")) }
        if (reviewing) {
            BotanicalKv(listOf(KvRow("Musim", season), KvRow("Greenhouse", choices.filter { it.first in picked }.joinToString(", ") { it.second })))
            ButtonPair({ BotanicalButton("Ubah", "farm-season-add-edit", !busy, it, outline = true, compact = true, click = back) },
                { BotanicalButton(if (busy) "Menyimpan…" else "Simpan", "farm-season-add-save", !busy, it, Glyph.Check, compact = true, click = save) })
            return@BotanicalSheetBody
        }
        Text("GH masuk musim tanpa langsung semai. Mulai semai bisa dicatat nanti dari tiap GH.", style = Type.note, color = c.muted)
        if (choices.isEmpty()) { BotanicalBanner("Semua greenhouse aktif sudah ikut musim.", BannerTone.Info); return@BotanicalSheetBody }
        Column {
            BotanicalLink("Pilih semua yang tersedia", "farm-season-select-all", enabled = !busy && picked.size < choices.size) { pick(choices.map { it.first }.toSet()) }
            val shape = RoundedCornerShape(22.dp)
            Column(Modifier.padding(top = 8.dp).fillMaxWidth().clip(shape).border(1.dp, c.outline, shape)) { choices.forEachIndexed { i, (id, name) ->
                val on = id in picked
                if (i > 0) HorizontalDivider(color = c.outline)
                Row(Modifier.fillMaxWidth().toggleable(on, !busy, Role.Checkbox) { pick(if (on) picked - id else picked + id) }.testTag("farm-season-gh-$id").padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    BotanicalMedal(if (on) Glyph.Check else Glyph.Gh, if (on) c.sage else c.variant)
                    Column(Modifier.weight(1f)) { Text(name, style = Type.action, color = c.ink); Text("Kosong", style = Type.linkDetail, color = c.muted) }
                }
            } }
        }
        BotanicalButton(if (picked.isEmpty()) "Pilih GH dulu" else "Masukkan ${picked.size} GH", "farm-season-add-next", !busy && picked.isNotEmpty(), Modifier.fillMaxWidth(), compact = true, click = review)
    }
}

/** What Buat musim and Ubah musim hold. */
internal data class SeasonDraft(val name: String, val start: String, val houses: List<String> = emptyList())

/** Buat musim and Ubah musim (055, 056) with their Ringkasan. [choices] is null for Ubah. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SeasonForm(old: FarmSeason?, draft: SeasonDraft, choices: List<Pair<String, String>>?, step: Int, errors: Map<String, String>, message: String?, busy: Boolean, back: () -> Unit, next: () -> Unit,
    addHouse: (() -> Unit)? = null, change: (SeasonDraft) -> Unit) {
    val c = botanical
    BotanicalForm(if (old == null) "Buat musim" else "Ubah musim", step, busy, back, next, "farm-season-form", errors = errors, message = message, closeTag = "farm-season-form-close",
        backTag = if (step == 1) "farm-season-cancel" else "farm-season-back", saveTag = if (step == 1) "farm-season-next" else "farm-season-save", hint = if (step == 1) FORM_HINT else "Simpan untuk menyimpan musim ini. Ubah untuk kembali mengisi.") {
        BotanicalScope(old?.name ?: "Musim baru", if (old == null) "Wadah untuk beberapa GH sekaligus" else "Ubah nama dan tanggal mulai", Glyph.Musim)
        if (step == 2) {
            BotanicalFormCard(gap = 0.dp) { BotanicalKv(listOfNotNull(KvRow("Nama musim", draft.name.trim()), KvRow("Tanggal mulai", runCatching { dateLabel(LocalDate.parse(draft.start)) }.getOrDefault(draft.start)),
                choices?.let { all -> KvRow("Greenhouse", all.filter { it.first in draft.houses }.joinToString(", ") { it.second }) })) }
            return@BotanicalForm
        }
        BotanicalFormCard(invalid = "name" in errors || "start" in errors) {
            BotanicalField("Nama musim", draft.name, { change(draft.copy(name = it.take(150))) }, "farm-season-name", placeholder = "Contoh: Musim 5", enabled = !busy, error = errors["name"])
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                com.inofarm.jogja.feature.activities.BotanicalDate("Tanggal mulai", draft.start, "farm-season-start", "start" in errors) { change(draft.copy(start = it)) }
                errors["start"]?.let { BotanicalError(it) }
            }
            if (old != null) BotanicalHint("Greenhouse yang ikut diatur dari halaman musim. Laporan yang sudah dibuat tidak berubah.")
        }
        if (choices != null) {
            BotanicalFormCard(invalid = "greenhouses" in errors, gap = 0.dp) {
                Text("Greenhouse yang ikut", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
                Text("Satu GH hanya bisa ikut satu musim berjalan. GH yang masih di musim lain tidak tampil.", Modifier.padding(top = 2.dp, bottom = 12.dp), style = Type.note, color = c.muted)
                if (choices.isEmpty()) Text("Semua greenhouse aktif masih ikut musim lain.", style = Type.note, color = c.ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { choices.forEach { (id, name) ->
                    val on = id in draft.houses
                    BotanicalChip(name, "farm-season-gh-$id", on, !busy, "Kosong", invalid = "greenhouses" in errors) { change(draft.copy(houses = if (on) draft.houses - id else draft.houses + id)) } } }
                if (choices.isEmpty() && addHouse != null) BotanicalLink("Tambah greenhouse", "farm-season-create-gh", icon = Glyph.Plus, enabled = !busy, click = addHouse)
                errors["greenhouses"]?.let { Spacer(Modifier.height(6.dp)); BotanicalError(it) }
            }
            BotanicalBanner("Biaya Tetap (Fix Cost) musim baru disalin dari musim terakhir. Anda diminta memeriksanya sesudah musim dibuat.", BannerTone.Info, icon = Glyph.Doc)
        }
    }
}
