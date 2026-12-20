package com.inofarm.jogja.feature.farmseason

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.ShellBleed
import com.inofarm.jogja.feature.financehome.ButtonPair
import com.inofarm.jogja.feature.financehome.NotedRow
import com.inofarm.jogja.feature.harvest.HarvestMeter
import com.inofarm.jogja.feature.harvest.kg2
import com.inofarm.jogja.feature.history.BotanicalLinkRow
import com.inofarm.jogja.feature.history.FactsCard

/** The list and the frozen report of closed farm seasons, as the manager sees them (screens 046 to 048). */
internal class ReportListRow(val id: String, val name: String, val note: String)

@Composable
internal fun ReportListPage(rows: List<ReportListRow>, missing: Boolean, open: (String) -> Unit) {
    val c = botanical
    Column(with(ShellBleed) { Modifier.bleed(LocalShellInset.current) }.fillMaxSize().testTag("season-report-list").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        Text("Salinan angka yang dibekukan saat musim ditutup. Musim yang masih berjalan ada di Keuangan.", Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp), style = Type.note, color = c.muted)
        if (missing) { BotanicalBanner("Laporan untuk musim ini belum ada. Buka lalu tutup lagi musimnya untuk membuatnya.", BannerTone.Warn); Spacer(Modifier.height(12.dp)) }
        BotanicalPanel {
            if (rows.isEmpty()) BotanicalEmpty(Glyph.Doc, "Belum ada musim yang ditutup", "Laporan dibuat otomatis saat musim ditutup di halaman musim.", bg = c.sky, ink = c.onSky)
            rows.forEachIndexed { i, row -> if (i > 0) HorizontalDivider(color = c.outline); BotanicalLinkRow(row.name, row.note, Glyph.Doc, c.sky, c.onSky, "season-report-${row.id}") { open(row.id) } }
        }
    }
}

@Composable
private fun DownloadPair(downloading: String?, tag: String, download: (String) -> Unit, modifier: Modifier) =
    ButtonPair({ BotanicalButton(if (downloading == "pdf") "Menyiapkan…" else "Unduh PDF", "farm-season-archive-download-pdf$tag", downloading == null, it, Glyph.Down, compact = true) { download("pdf") } },
        { BotanicalButton(if (downloading == "xlsx") "Menyiapkan…" else "Unduh Excel", "farm-season-archive-download$tag", downloading == null, it, Glyph.Down, outline = true, compact = true) { download("xlsx") } }, modifier)

/** Every number is the frozen copy's own; nothing live is read here. */
@Composable
internal fun ReportPage(view: ArchiveView, downloading: String?, failure: String?, download: (String) -> Unit, openSeason: (() -> Unit)?) {
    val c = botanical
    @Composable fun rows(list: List<ArchiveLine>, strongLast: Boolean = false) = list.forEachIndexed { i, line -> if (i > 0) HorizontalDivider(color = c.outline); NotedRow(line.label, line.value, strong = strongLast && i == list.lastIndex) }
    Column(with(ShellBleed) { Modifier.bleed(LocalShellInset.current) }.fillMaxSize().testTag("farm-season-archive-screen").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        Text(listOfNotNull("Ditutup ${view.closedAt}", "salinan ke-${view.copyNumber}", view.houses.joinToString(", ").ifBlank { null }).joinToString(" · "), Modifier.padding(horizontal = 4.dp), style = Type.note, color = c.muted)
        DownloadPair(downloading, "", download, Modifier.padding(top = 12.dp))
        failure?.let { Spacer(Modifier.height(12.dp)); BotanicalBanner(it, BannerTone.Bad) }
        Spacer(Modifier.height(14.dp))
        FactsCard("Panen", Modifier.testTag("farm-season-archive-harvest")) {
            Text((view.saleable + view.defective + view.unknown).kg2(), Modifier.padding(top = 6.dp), style = Type.result, color = c.ink)
            HarvestMeter(view.saleable, view.defective, view.unknown, Modifier.padding(top = 10.dp, bottom = 6.dp))
            rows(listOfNotNull(ArchiveLine("Layak", view.saleable.kg2()), ArchiveLine("Cacat", view.defective.kg2()), view.unknown.takeIf { it.signum() > 0 }?.let { ArchiveLine("Belum dinilai", it.kg2()) }))
        }
        Spacer(Modifier.height(12.dp)); FactsCard("Penjualan", Modifier.testTag("farm-season-archive-sales")) { rows(view.saleFacts) }
        Spacer(Modifier.height(12.dp)); FactsCard("Biaya Tetap (Fix Cost)", Modifier.testTag("farm-season-archive-costs")) { rows(view.costFacts, true) }
        view.spending?.let { spent -> Spacer(Modifier.height(12.dp)); FactsCard("Uang keluar nyata", Modifier.testTag("farm-season-archive-spending")) {
            BotanicalHint("Pembanding saja. Angka resmi memakai Biaya Tetap (Fix Cost) di atas.", Modifier.padding(top = 2.dp, bottom = 4.dp))
            rows(listOf(ArchiveLine("Belanja tercatat", spent.total.value)) + spent.besides.map { if (it.label == "Penyusutan") ArchiveLine("Penyusutan penutupan", it.value) else it })
        } }
        Spacer(Modifier.height(12.dp)); FactsCard("Kegiatan tercatat", Modifier.testTag("farm-season-archive-activities")) { rows(view.activities.ifEmpty { listOf(ArchiveLine("Belum ada kegiatan tercatat", "0")) }) }
        if (view.warnings.isNotEmpty()) { Spacer(Modifier.height(12.dp)); BotanicalBanner(view.warnings.joinToString(". ") + ".", BannerTone.Warn, Modifier.testTag("farm-season-archive-warnings"), lead = "Peringatan saat ditutup:") }
        view.closeNotes?.let { Spacer(Modifier.height(12.dp)); BotanicalBanner(it, BannerTone.Info, lead = "Catatan penutupan:") }
        DownloadPair(downloading, "-bottom", download, Modifier.padding(top = 16.dp))
        // The way back to a closed season's own page, where it can be opened again.
        openSeason?.let { Spacer(Modifier.height(12.dp)); BotanicalPanel { BotanicalLinkRow("Buka halaman musim", "Lihat musim ini atau buka kembali untuk koreksi", Glyph.Musim, c.sage, c.ink, "farm-season-archive-open-season", click = it) } }
    }
}

/** The end of a download: which file was written, or why none was. */
@Composable
internal fun DownloadBody(kind: String, file: String?, text: String, done: () -> Unit) {
    val c = botanical
    BotanicalSheetBody("Unduh $kind", "farm-season-archive-result", "farm-season-archive-result-close", true, done) {
        val shape = RoundedCornerShape(22.dp)
        Row(Modifier.fillMaxWidth().border(1.dp, c.outline, shape).padding(horizontal = 17.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            BotanicalMedal(if (file == null) Glyph.Warn else Glyph.Doc, if (file == null) c.honey else c.sky, if (file == null) c.onHoney else c.onSky)
            Column(Modifier.weight(1f)) { file?.let { Text(it, style = Type.action, color = c.ink) }; Text(text, style = Type.linkDetail, color = c.muted) }
        }
        BotanicalButton("Selesai", "farm-season-archive-done", modifier = Modifier.fillMaxWidth(), compact = true, click = done)
    }
}
