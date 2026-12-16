package com.inofarm.jogja.feature.farmseason

import com.inofarm.jogja.core.design.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.network.ExportFile
import com.inofarm.jogja.core.network.SeasonExportTransport
import com.inofarm.jogja.core.session.FinanceSession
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
    /** Greenhouses of the season, and the season's own totals as the report page shows them. */
    val houses: List<String> = emptyList(),
    val saleable: BigDecimal = BigDecimal.ZERO, val defective: BigDecimal = BigDecimal.ZERO, val unknown: BigDecimal = BigDecimal.ZERO,
    val saleFacts: List<ArchiveLine> = emptyList(), val costFacts: List<ArchiveLine> = emptyList(),
) {
    companion object {
        private val ACTIVITY_LABELS = linkedMapOf("measurement" to "Pengukuran EC/PPM", "nutrition" to "Nutrisi", "spray" to "Penyemprotan",
            "stage" to "Stadia atau fase", "general" to "Pekerjaan umum")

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
                houses = snapshot.optJSONArray("greenhouses").objects().map { it.optString("name") }.filter { it.isNotBlank() }.ifEmpty { byGreenhouse.map { it.optString("name") } },
                saleable = decimal(totals, "saleable_kg"), defective = decimal(totals, "defective_kg"), unknown = unknown,
                saleFacts = listOf(ArchiveLine("Total penjualan lunas", FarmFormat.money(sales.optString("amount"))), ArchiveLine("Buah terjual", FarmFormat.kg(sales.optString("kg"))), ArchiveLine("Transaksi", sales.optInt("count").toString())),
                costFacts = listOf(ArchiveLine("Biaya tetap", money(farm, "fc")), ArchiveLine("Biaya variabel", money(farm, "vc")), ArchiveLine("Total biaya musim", money(farm, "tc"))),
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

    rememberShellBar(view?.let { "Laporan ${it.seasonName}" } ?: "Laporan musim", null, backLabel, "farm-season-archive-back", onBack = onBack)
    val shown = view
    when {
        shown != null -> ReportPage(shown, downloading, downloadFailure, ::download, onOpenSeason?.takeIf { shown.farmSeasonId.isNotBlank() }?.let { open -> { open(shown.farmSeasonId) } })
        failure != null -> Column { BotanicalBanner(failure.orEmpty(), BannerTone.Bad, title = "Salinan belum bisa dibuka"); BotanicalLink("Coba lagi", "farm-season-archive-retry") { failure = null; attempt++ } }
        else -> FarmSkeleton("Memuat salinan…", tag = "farm-season-archive-loading") { repeat(3) { SkeletonBlock(160.dp) } }
    }
    result?.let { (kind, text) ->
        val file = text.substringAfter(" tersimpan: ", "").ifBlank { null }
        BotanicalSheet(false, { result = null }) { DownloadBody(kind, file, if (file == null) text else "Tersimpan di lokasi yang Anda pilih", { result = null }) }
    }
}
