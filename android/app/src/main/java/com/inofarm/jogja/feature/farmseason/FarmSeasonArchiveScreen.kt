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

/** What the frozen copy shows, read from the archive snapshot alone (never from live data). */
internal data class ArchiveView(
    val seasonName: String,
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
                closedAt = closedAtLabel(season.optString("closed_at").ifBlank { archive.optString("closed_at") }),
                // Kg without a known quality is only in the totals; its own line lets the rows add up to the total.
                harvest = harvestRows + if (unknown.signum() > 0) listOf(ArchiveLine("Kualitas tidak tercatat", FarmFormat.kg(unknown.toPlainString()))) else emptyList(),
                harvestTotal = ArchiveLine("Total · Layak ${oneDecimal(decimal(totals, "saleable_kg"))} · Cacat ${oneDecimal(decimal(totals, "defective_kg"))}",
                    FarmFormat.kg(total.toPlainString())),
                sales = byGreenhouse.map { ArchiveLine(it.optString("name"), FarmFormat.money(it.optString("amount"))) },
                salesTotal = ArchiveLine("Total · ${FarmFormat.kg(sales.optString("kg"))} · ${sales.optInt("count")} transaksi", FarmFormat.money(sales.optString("amount"))),
                costs = listOf(ArchiveLine("FC per greenhouse", money(perGh, "fc")), ArchiveLine("VC per greenhouse", money(perGh, "vc"))),
                costTotal = ArchiveLine("TC musim · ${byGreenhouse.size} greenhouse", money(farm, "tc")),
                activities = ordered.map { ArchiveLine(ACTIVITY_LABELS[it] ?: it, FarmFormat.number(BigDecimal(activityCounts.getValue(it)), 0)) },
                warnings = warnings?.optJSONArray("unfinished_greenhouses").objects().map { "${it.optString("name")} · panen ${it.optInt("open_groups")} kelompok belum selesai" } +
                    warnings?.optJSONArray("unsold").objects().map { "${it.optString("name")} · ${FarmFormat.kg(it.optString("saleable_kg"))} buah belum terjual" },
                closeNotes = if (snapshot.isNull("close_notes")) null else snapshot.optString("close_notes").takeIf { it.isNotBlank() },
            )
        }

        private fun decimal(json: JSONObject, key: String): BigDecimal =
            if (json.isNull(key)) BigDecimal.ZERO else json.optString(key).toBigDecimalOrNull() ?: BigDecimal.ZERO

        private fun money(json: JSONObject, key: String): String = if (json.isNull(key)) "Belum diisi" else FarmFormat.money(json.optString(key))

        private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else List(length()) { getJSONObject(it) }
    }
}

/**
 * Salinan saat ditutup (mockup SalinanBeku): the numbers the server froze when the season closed. Only the archive is
 * read; nothing live is shown, so a reopened and corrected season does not change this page. "Unduh Excel salinan ini"
 * fetches the archive workbook, then asks Android where to save it, as the season export does.
 */
@Composable
internal fun FarmSeasonArchiveScreen(session: FinanceSession, ticket: Long, repository: FarmSeasonRepository, archiveId: String, onBack: () -> Unit) {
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

    var downloading by remember { mutableStateOf(false) }
    var downloadFailure by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    // The workbook waits here between the download and the picker's answer, and is dropped with the screen.
    var waiting by remember { mutableStateOf<ExportFile?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(SeasonExportTransport.MIME)) { uri ->
        val file = waiting; waiting = null
        when {
            uri == null -> result = "Belum disimpan. File Excel tidak dibuat."
            file == null || !repository.signedIn(session, ticket) -> result = "Hasil unduhan sudah hilang. Unduh lagi."
            else -> scope.launch {
                result = runCatching { withContext(Dispatchers.IO) { writeExportFile(context, uri, file) } }
                    .fold({ "Excel tersimpan: $it" }, { "Berkas belum terkonfirmasi tersimpan lengkap. ${userMessage(it)}" })
            }
        }
    }
    fun download() {
        if (downloading) return
        downloading = true; downloadFailure = null
        scope.launch {
            try {
                val file = repository.exportArchive(session, ticket, archiveId)
                waiting = file
                runCatching { launcher.launch(file.fileName) }.onFailure { waiting = null; downloadFailure = userMessage(it) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                downloadFailure = if (error is IOException) "Butuh koneksi internet untuk mengunduh Excel." else FarmSeasonErrors.message(error)
            } finally {
                downloading = false
            }
        }
    }

    val subtitle = view?.let { "${it.seasonName} · ${it.closedAt}" }
    val inBar = rememberShellBar("Salinan saat ditutup", subtitle, "Kembali ke halaman musim", "farm-season-archive-back", onBack = onBack)
    Column(Modifier.fillMaxWidth().testTag("farm-season-archive-screen")) {
        if (!inBar) Row(Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).padding(horizontal = FarmSpace.Tiny), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack, Modifier.testTag("farm-season-archive-back")) { FarmControlIcon(FarmIcon.ChevronLeft, "Kembali ke halaman musim") }
            Column(Modifier.weight(1f).padding(vertical = FarmSpace.Small)) {
                Text("Salinan saat ditutup", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(letterSpacing = (-0.2).sp), fontWeight = FontWeight.Bold)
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
                    FrozenCard("Panen", shown.harvest, shown.harvestTotal, "farm-season-archive-harvest")
                    FrozenCard("Penjualan", shown.sales, shown.salesTotal, "farm-season-archive-sales")
                    FrozenCard("Biaya standar", shown.costs, shown.costTotal, "farm-season-archive-costs")
                    FrozenCard("Kegiatan tercatat", shown.activities.ifEmpty { listOf(ArchiveLine("Belum ada kegiatan tercatat", "0")) }, null, "farm-season-archive-activities")
                    ClosingNote(shown)
                    downloadFailure?.let { Notice("Excel belum bisa diunduh. $it", true) }
                    OutlinedButton(::download, Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("farm-season-archive-download"), enabled = !downloading,
                        shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                        if (!downloading) { Box(Modifier.size(18.dp)) { FarmControlIcon(FarmIcon.Download, null) }; Spacer(Modifier.width(8.dp)) }
                        Text(if (downloading) "Menyiapkan…" else "Unduh Excel salinan ini", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
                failure != null -> FarmEmptyState(FarmIcon.Report, "Salinan belum bisa dibuka", failure.orEmpty(), tone = FarmTone.Amber,
                    action = "Coba lagi" to { failure = null; attempt++ }, actionTag = "farm-season-archive-retry")
                else -> Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "Memuat salinan" }, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(3) { Box(Modifier.fillMaxWidth().height(140.dp).background(MaterialTheme.colorScheme.surfaceVariant, FarmShape.Card)) }
                }
            }
        }
    }
    result?.let { text ->
        AlertDialog(onDismissRequest = { result = null }, containerColor = MaterialTheme.colorScheme.surface, title = { Text("Unduh Excel") },
            text = { Text(text, Modifier.testTag("farm-season-archive-result")) },
            confirmButton = { TextButton({ result = null }, Modifier.heightIn(min = FarmSpace.Touch)) { Text("Tutup") } })
    }
}

/** Mockup `.card.cp`: title, muted label rows, a divider and the bold total. */
@Composable
private fun FrozenCard(title: String, lines: List<ArchiveLine>, total: ArchiveLine?, tag: String) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.farmCardShadow().fillMaxWidth().testTag(tag), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
        Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp), fontWeight = FontWeight.Bold)
            lines.forEach { LineRow(it, colors.onSurfaceVariant, bold = false) }
            total?.let {
                HorizontalDivider(color = colors.surfaceVariant)
                LineRow(it, colors.onSurface, bold = true)
            }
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
