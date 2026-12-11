package com.inofarm.jogja.feature.farmseason

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.network.ExportFile
import com.inofarm.jogja.core.network.SeasonExportTransport
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.FarmInfoNote
import com.inofarm.jogja.feature.Notice
import com.inofarm.jogja.feature.auth.userMessage
import com.inofarm.jogja.feature.financehome.writeExportFile
import com.inofarm.jogja.feature.rememberShellBar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.math.BigDecimal

/** One line of a frozen card: a muted label and its value. */
internal data class ArchiveLine(val label: String, val value: String)

/**
 * Uang keluar nyata of a frozen copy: spend per cost line adding up to [total], then depreciation and assets bought
 * ([besides]), which are not part of that sum.
 */
internal data class ArchiveSpending(val lines: List<ArchiveLine>, val total: ArchiveLine, val besides: List<ArchiveLine>)

/** What the frozen copy shows, read from the archive snapshot alone (never from live data). */
internal data class ArchiveView(
    val seasonName: String,
    /** The farm season this copy belongs to, for Buka halaman musim (QA 10 Dec 2026, P0-1); blank on a malformed copy. */
    val farmSeasonId: String = "",
    val closedAt: String,
    val harvest: List<ArchiveLine>,
    val harvestTotal: ArchiveLine,
    val sales: List<ArchiveLine>,
    val salesTotal: ArchiveLine,
    val costs: List<ArchiveLine>,
    val costTotal: ArchiveLine,
    val activities: List<ArchiveLine>,
    val warnings: List<String>,
    val closeNotes: String?,
    /** Which copy of this farm season, 1, 2, ...; the server's closed_version is the season's version, not this. */
    val copyNumber: Int,
    /** Uang keluar nyata; null on a copy written before Fase 3, which then shows no card. */
    val spending: ArchiveSpending?,
) {
    companion object {
        private val ACTIVITY_LABELS = linkedMapOf("measurement" to "Pengukuran EC/PPM", "nutrition" to "Nutrisi", "spray" to "Penyemprotan",
            "stage" to "Stadia/Fase", "general" to "Pekerjaan umum")

        fun from(archive: JSONObject): ArchiveView {
            val snapshot = archive.getJSONObject("snapshot")
            val season = snapshot.getJSONObject("farm_season")
            val harvest = snapshot.getJSONObject("harvest")
            val totals = harvest.getJSONObject("totals")
            val finance = snapshot.getJSONObject("finance")
            val sales = finance.getJSONObject("sales")
            val sheet = finance.getJSONObject("cost_sheet")
            val varieties = snapshot.optJSONArray("greenhouses").objects().associate { gh ->
                gh.getString("id") to gh.optJSONArray("groups").objects().map { it.optString("variety_name") }.filter { it.isNotBlank() }.distinct()
            }
            val harvestRows = harvest.optJSONArray("greenhouses").objects().map { gh ->
                val names = varieties[gh.optString("greenhouse_id")].orEmpty()
                    .ifEmpty { gh.optJSONArray("varieties").objects().map { it.optString("name") }.filter { it.isNotBlank() } }
                val kg = decimal(gh, "saleable_kg") + decimal(gh, "defective_kg")
                ArchiveLine(gh.optString("name") + if (names.isEmpty()) "" else " · ${names.joinToString(", ")}", FarmFormat.kg(kg.toPlainString()))
            }
            val unknown = decimal(totals, "unknown_kg")
            val total = decimal(totals, "saleable_kg") + decimal(totals, "defective_kg") + unknown
            val byGreenhouse = finance.optJSONArray("by_greenhouse").objects()
            val perGh = sheet.getJSONObject("per_greenhouse")
            val farm = sheet.getJSONObject("farm")
            val activityCounts = snapshot.optJSONArray("activities").objects().groupBy { it.optString("type") }
                .mapValues { (_, rows) -> rows.sumOf { it.optInt("count") } }
            val ordered = ACTIVITY_LABELS.keys.filter { it in activityCounts } + activityCounts.keys.filter { it !in ACTIVITY_LABELS }
            val warnings = snapshot.optJSONObject("warnings")
            return ArchiveView(
                seasonName = season.optString("name"),
                farmSeasonId = season.optString("id"),
                closedAt = closedAtLabel(season.optString("closed_at").ifBlank { archive.optString("closed_at") }),
                // Kg without a known quality is only in the totals; its own line lets the rows add up to the total.
                harvest = harvestRows + if (unknown.signum() > 0) listOf(ArchiveLine("Kualitas tidak tercatat", FarmFormat.kg(unknown.toPlainString()))) else emptyList(),
                harvestTotal = ArchiveLine("Total · Layak ${oneDecimal(decimal(totals, "saleable_kg"))} · Cacat ${oneDecimal(decimal(totals, "defective_kg"))}",
                    FarmFormat.kg(total.toPlainString())),
                sales = byGreenhouse.map { ArchiveLine(it.optString("name"), FarmFormat.money(it.optString("amount"))) },
                salesTotal = ArchiveLine("Total · ${FarmFormat.kg(sales.optString("kg"))} · ${sales.optInt("count")} transaksi", FarmFormat.money(sales.optString("amount"))),
                // Revisi pengguna 11 Des 2026: a newer copy has VC per greenhouse (its own spend), so it lists each greenhouse's TC.
                costs = sheet.optJSONArray("greenhouses")?.let { rows ->
                    listOf(ArchiveLine("FC per greenhouse", money(perGh, "fc"))) + rows.objects().map { gh ->
                        ArchiveLine("${gh.optString("name")} · VC ${money(gh, "vc")}", money(gh, "tc"))
                    }
                } ?: listOf(ArchiveLine("FC per greenhouse", money(perGh, "fc")), ArchiveLine("VC per greenhouse", money(perGh, "vc"))),
                costTotal = ArchiveLine("TC musim · ${byGreenhouse.size} greenhouse", money(farm, "tc")),
                activities = ordered.map { ArchiveLine(ACTIVITY_LABELS[it] ?: it, FarmFormat.number(BigDecimal(activityCounts.getValue(it)), 0)) },
                warnings = warnings?.optJSONArray("unfinished_greenhouses").objects().map { "${it.optString("name")} · panen ${it.optInt("open_groups")} kelompok belum selesai" } +
                    warnings?.optJSONArray("unsold").objects().map { UnsoldStock.from(it).let { stock -> "${stock.name} · ${stock.text()} buah belum terjual" } },
                closeNotes = if (snapshot.isNull("close_notes")) null else snapshot.optString("close_notes").takeIf { it.isNotBlank() },
                copyNumber = archive.optInt("copy_number", 1),
                spending = snapshot.optJSONObject("spending")?.let { spent ->
                    val sums = spent.getJSONObject("totals")
                    ArchiveSpending(
                        spent.optJSONArray("lines").objects().map { ArchiveLine("${it.optString("name")} · ${it.optString("cost_class")}", FarmFormat.money(it.optString("amount"))) }
                            .ifEmpty { listOf(ArchiveLine("Belum ada belanja tercatat", FarmFormat.money("0"))) },
                        ArchiveLine("Total belanja", money(sums, "spend")),
                        listOf(ArchiveLine("Penyusutan", money(sums, "depreciation")), ArchiveLine("Aset dibeli", money(sums, "assets_bought"))),
                    )
                },
            )
        }

        private fun decimal(json: JSONObject, key: String): BigDecimal =
            if (json.isNull(key)) BigDecimal.ZERO else json.optString(key).toBigDecimalOrNull() ?: BigDecimal.ZERO

        private fun money(json: JSONObject, key: String): String = if (json.isNull(key)) "Belum diisi" else FarmFormat.money(json.optString(key))

        private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else List(length()) { getJSONObject(it) }
    }
}

/**
 * Laporan musim (mockup SalinanBeku, Fase 3): the numbers the server froze when the season closed. Only the archive is
 * read; nothing live is shown, so a reopened and corrected season does not change this page. "Unduh PDF laporan" and
 * "Unduh Excel" fetch the file made from that copy, then ask Android where to save it, as the season export does.
 */
@Composable
internal fun FarmSeasonArchiveScreen(session: FinanceSession, ticket: Long, repository: FarmSeasonRepository, archiveId: String,
                                     onBack: () -> Unit, backLabel: String = "Kembali ke halaman musim",
                                     /** Opens the farm season page, where a closed season is opened again (QA 10 Dec 2026, P0-1); null hides the row. */
                                     onOpenSeason: ((String) -> Unit)? = null) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var view by remember(archiveId) { mutableStateOf<ArchiveView?>(null) }
    var failure by remember(archiveId) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(archiveId, attempt) {
        try {
            view = ArchiveView.from(repository.archive(session, ticket, archiveId)); failure = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure = if (error is IOException) "Belum bisa memuat salinan. Periksa internet lalu coba lagi." else FarmSeasonErrors.message(error)
        }
    }

    // The format being fetched ("pdf" or "xlsx"), so only the pressed button says Menyiapkan.
    var downloading by remember { mutableStateOf<String?>(null) }
    var downloadFailure by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<Pair<String, String>?>(null) }
    // The file waits here between the download and the picker's answer, and is dropped with the screen.
    var waiting by remember { mutableStateOf<ExportFile?>(null) }
    fun saved(kind: String, uri: android.net.Uri?) {
        val file = waiting; waiting = null
        when {
            uri == null -> result = kind to "Belum disimpan. File $kind tidak dibuat."
            file == null || !repository.signedIn(session, ticket) -> result = kind to "Hasil unduhan sudah hilang. Unduh lagi."
            else -> scope.launch {
                result = kind to runCatching { withContext(Dispatchers.IO) { writeExportFile(context, uri, file) } }
                    .fold({ "$kind tersimpan: $it" }, { "Berkas belum terkonfirmasi tersimpan lengkap. ${userMessage(it)}" })
            }
        }
    }
    val excelLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(SeasonExportTransport.MIME)) { saved("Excel", it) }
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(SeasonExportTransport.PDF_MIME)) { saved("PDF", it) }
    fun download(format: String) {
        if (downloading != null) return
        val kind = if (format == "pdf") "PDF" else "Excel"
        downloading = format; downloadFailure = null
        scope.launch {
            try {
                val file = repository.exportArchive(session, ticket, archiveId, format)
                waiting = file
                runCatching { (if (format == "pdf") pdfLauncher else excelLauncher).launch(file.fileName) }
                    .onFailure { waiting = null; downloadFailure = "$kind belum bisa diunduh. ${userMessage(it)}" }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                downloadFailure = "$kind belum bisa diunduh. " +
                    if (error is IOException) "Butuh koneksi internet untuk mengunduh $kind." else FarmSeasonErrors.message(error)
            } finally {
                downloading = null
            }
        }
    }

    // The copy number before the date: the shell bar keeps one line, and the date is also in the report itself.
    val subtitle = view?.let { "${it.seasonName} · Salinan ke-${it.copyNumber} · ${it.closedAt}" }
    val inBar = rememberShellBar("Laporan musim", subtitle, backLabel, "farm-season-archive-back", onBack = onBack)
    Column(Modifier.fillMaxWidth().testTag("farm-season-archive-screen")) {
        if (!inBar) Row(Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).padding(horizontal = FarmSpace.Tiny), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack, Modifier.testTag("farm-season-archive-back")) { FarmControlIcon(FarmIcon.ChevronLeft, backLabel) }
            Column(Modifier.weight(1f).padding(vertical = FarmSpace.Small)) {
                Text("Laporan musim", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(letterSpacing = (-0.2).sp), fontWeight = FontWeight.Bold)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        }
        // Inside the shell the content area already has the page gutter.
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = if (inBar) 0.dp else FarmSpace.Page)
            .padding(top = FarmSpace.Tiny, bottom = FarmSpace.Section),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val shown = view
            when {
                shown != null -> {
                    FarmInfoNote("Angka di halaman ini disimpan saat musim ditutup dan tidak berubah, walaupun musim dibuka kembali dan dikoreksi.")
                    // The only way back to a closed season's page once it was left: Buka kembali lives there.
                    if (onOpenSeason != null && shown.farmSeasonId.isNotBlank()) FarmRecordCard(Modifier.testTag("farm-season-archive-open-season")) {
                        FarmActionRow("Buka halaman musim", "Lihat musim ini atau buka kembali untuk koreksi", FarmIcon.Calendar) { onOpenSeason(shown.farmSeasonId) }
                    }
                    FrozenCard("Panen", shown.harvest, shown.harvestTotal, "farm-season-archive-harvest")
                    FrozenCard("Penjualan", shown.sales, shown.salesTotal, "farm-season-archive-sales")
                    FrozenCard("Biaya standar", shown.costs, shown.costTotal, "farm-season-archive-costs")
                    shown.spending?.let {
                        FrozenCard("Uang keluar nyata", it.lines, it.total, "farm-season-archive-spending",
                            note = "Pembanding saja. Angka resmi musim memakai biaya standar di atas.", besides = it.besides)
                    }
                    FrozenCard("Kegiatan tercatat", shown.activities.ifEmpty { listOf(ArchiveLine("Belum ada kegiatan tercatat", "0")) }, null, "farm-season-archive-activities")
                    ClosingNote(shown)
                    downloadFailure?.let { Notice(it, true) }
                    DownloadButton("Unduh PDF laporan", downloading, "pdf", "farm-season-archive-download-pdf", ::download)
                    DownloadButton("Unduh Excel", downloading, "xlsx", "farm-season-archive-download", ::download)
                }
                failure != null -> FarmEmptyState(FarmIcon.Report, "Salinan belum bisa dibuka", failure.orEmpty(), tone = FarmTone.Amber,
                    action = "Coba lagi" to { failure = null; attempt++ }, actionTag = "farm-season-archive-retry")
                else -> Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "Memuat salinan" }, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(3) { Box(Modifier.fillMaxWidth().height(140.dp).background(MaterialTheme.colorScheme.surfaceVariant, FarmShape.Card)) }
                }
            }
        }
    }
    result?.let { (kind, text) ->
        AlertDialog(onDismissRequest = { result = null }, containerColor = MaterialTheme.colorScheme.surface, title = { Text("Unduh $kind") },
            text = { Text(text, Modifier.testTag("farm-season-archive-result")) },
            confirmButton = { TextButton({ result = null }, Modifier.heightIn(min = FarmSpace.Touch)) { Text("Tutup") } })
    }
}

/** The archive's outlined download button; while any file is being fetched both wait, and the pressed one says so. */
@Composable
private fun DownloadButton(label: String, downloading: String?, format: String, tag: String, onClick: (String) -> Unit) {
    OutlinedButton({ onClick(format) }, Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag(tag), enabled = downloading == null,
        shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
        if (downloading != format) { Box(Modifier.size(18.dp)) { FarmControlIcon(FarmIcon.Download, null) }; Spacer(Modifier.width(8.dp)) }
        Text(if (downloading == format) "Menyiapkan…" else label, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Mockup `.card.cp`: title, an optional muted note, muted label rows, a divider and the bold total, then rows outside the total. */
@Composable
private fun FrozenCard(title: String, lines: List<ArchiveLine>, total: ArchiveLine?, tag: String, note: String? = null,
                       besides: List<ArchiveLine> = emptyList()) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.farmCardShadow().fillMaxWidth().testTag(tag), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
        Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp), fontWeight = FontWeight.Bold)
            note?.let { Text(it, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = colors.onSurfaceVariant) }
            lines.forEach { LineRow(it, colors.onSurfaceVariant, bold = false) }
            total?.let {
                HorizontalDivider(color = colors.surfaceVariant)
                LineRow(it, colors.onSurface, bold = true)
            }
            // Figures shown next to the total but not summed into it.
            if (besides.isNotEmpty()) HorizontalDivider(color = colors.surfaceVariant)
            besides.forEach { LineRow(it, colors.onSurfaceVariant, bold = false) }
        }
    }
}

@Composable
private fun LineRow(line: ArchiveLine, labelColor: androidx.compose.ui.graphics.Color, bold: Boolean) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        Text(line.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp), color = labelColor)
        Text(line.value, style = (if (bold) MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp) else MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp))
            .copy(fontFeatureSettings = "tnum"), fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.Bold)
    }
}

/** Mockup `.note.warn`: what the close-check warned about when the season closed, and the closing note. */
@Composable
private fun ClosingNote(view: ArchiveView) {
    if (view.warnings.isEmpty() && view.closeNotes == null) return
    val (surface, ink) = if (view.warnings.isEmpty()) MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurface else farmToneColors(FarmTone.Amber)
    Column(Modifier.fillMaxWidth().background(surface, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp)
        .testTag("farm-season-archive-warnings").semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(if (view.warnings.isEmpty()) "Catatan penutupan" else "Peringatan saat ditutup", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
            fontWeight = FontWeight.Bold, color = ink)
        view.warnings.forEach { Text(it, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp), color = ink) }
        view.closeNotes?.let { Text(if (view.warnings.isEmpty()) it else "Catatan: $it", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp), color = ink) }
    }
}
