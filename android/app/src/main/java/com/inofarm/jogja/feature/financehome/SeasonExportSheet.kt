package com.inofarm.jogja.feature.financehome

import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.network.ExportFile
import com.inofarm.jogja.core.network.FinanceApi
import com.inofarm.jogja.core.network.SeasonExportTransport
import com.inofarm.jogja.core.session.AccountScope
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.core.session.FinanceSessionVault
import com.inofarm.jogja.feature.Notice
import com.inofarm.jogja.feature.auth.userMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId

/** The downloaded workbook waiting for the file picker, bound to the account and sign-in it was fetched for. */
class PendingExportSlot {
    private class Held(val file: ExportFile, val scope: AccountScope, val ticket: Long)
    @Volatile private var held: Held? = null
    val isEmpty get() = held == null
    fun put(file: ExportFile, scope: AccountScope, ticket: Long) { held = Held(file, scope, ticket) }
    fun clear() { held = null }
    /** Takes the file out (the slot is emptied) only while [valid] still accepts the account and sign-in it was fetched for. */
    fun claim(valid: (AccountScope, Long) -> Boolean): ExportFile? {
        val current = held; held = null
        return current?.takeIf { valid(it.scope, it.ticket) }?.file
    }
}

/** Download of the season workbook: fetch first (integrity checked), then the Android file picker, then the bytes are written. */
class SeasonExportRepository(private val context: Context, private val vault: FinanceSessionVault, private val api: FinanceApi) {
    private val slot = PendingExportSlot()

    /** [target]: a farm season id, or "all" for one row per farm season. */
    suspend fun fetch(session: FinanceSession, ticket: Long, target: String, parts: Set<String>): ExportFile = withContext(Dispatchers.IO) {
        check(vault.matches(ticket, session.scope)) { "Akun yang masuk berubah. Buka kembali Keuangan." }
        require(session.role == UserRole.MANAGER) { "Excel keuangan hanya untuk pengelola." }
        slot.clear()
        val file = api.exportSeason(session.scope.server, session.token, target, parts)
        check(vault.matches(ticket, session.scope)) { "Akun yang masuk berubah. Buka kembali Keuangan." }
        file.also { slot.put(it, session.scope, ticket) }
    }

    fun discard() = slot.clear()

    /** Writes the waiting workbook to [uri]; returns its name, or null (nothing written) when it is gone or the account changed. */
    suspend fun save(uri: Uri): String? = withContext(Dispatchers.IO) {
        val file = slot.claim { scope, ticket -> vault.matches(ticket, scope) } ?: return@withContext null
        writeExportFile(context, uri, file)
    }
}

/**
 * Writes a downloaded workbook to the document the picker returned and gives its name. A failed write deletes the
 * half-written document, so no broken file is left behind. Shared by the season export and the farm-season archive.
 */
internal fun writeExportFile(context: Context, uri: Uri, file: ExportFile): String = try {
    require(uri.scheme == "content") { "Pilih tujuan berkas melalui penyimpanan Android." }
    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(file.bytes); it.flush() }
        ?: throw IOException("Berkas tujuan tidak bisa dibuka. Pilih lokasi lain.")
    file.fileName
} catch (error: Exception) {
    runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
    throw error
}

internal data class ExportPart(val wire: String, val title: String, val sub: String)

internal val EXPORT_PARTS = listOf(
    ExportPart("summary", "Ringkasan per GH", "FC, VC, TC, penjualan dan kg terjual"),
    ExportPart("costs", "Rincian biaya standar", "Semua baris FC dan VC per GH"),
    ExportPart("sales", "Daftar penjualan", "Satu baris per transaksi"),
)

/** "inofarm-keuangan-musim-3-20261125.xlsx", the name the server will also send (shown before downloading). */
/** "inofarm-keuangan-musim-akhir-2026-20270104.xlsx" from the season's name (mockup UnduhExcel); null = every season. */
internal fun exportFileName(seasonName: String?, today: LocalDate = LocalDate.now(ZoneId.of("Asia/Jakarta"))): String {
    val slug = seasonName?.lowercase()?.replace(Regex("[^a-z0-9]+"), "-")?.trim('-')?.take(60)?.trim('-')?.ifBlank { null } ?: "musim-semua"
    return "inofarm-keuangan-$slug-${"%04d%02d%02d".format(today.year, today.monthValue, today.dayOfMonth)}.xlsx"
}

/**
 * The "Unduh Excel" flow (artboard EksporExcel): a sheet to pick the season and contents, and a dialog with the result.
 * [defaultSequence] is the season open on the screen.
 */
@Composable internal fun SeasonExportFlow(
    session: FinanceSession, ticket: Long, repository: SeasonExportRepository, sequences: List<FarmSeasonTotals>, defaultSequence: String?, onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(SeasonExportTransport.MIME)) { uri ->
        picking = false
        if (uri == null) { repository.discard(); result = "Belum disimpan. File Excel tidak dibuat." }
        else scope.launch {
                runCatching { repository.save(uri) }
                    .onSuccess { name -> result = if (name == null) "Hasil unduhan sudah hilang. Buka Excel dan unduh lagi." else "Excel tersimpan: $name" }
                    .onFailure { result = "Berkas belum terkonfirmasi tersimpan lengkap. ${userMessage(it)}" }
        }
    }
    DisposableEffect(repository) { onDispose { repository.discard() } }
    if (result != null) {
        AlertDialog(onDismissRequest = onClose, containerColor = MaterialTheme.colorScheme.surface, title = { Text("Unduh Excel") },
            text = { Text(result.orEmpty(), Modifier.testTag("season-export-result")) },
            confirmButton = { TextButton(onClose, Modifier.testTag("season-export-result-close")) { Text("Tutup") } })
        return
    }
    if (picking) return
    SeasonExportSheet(sequences, defaultSequence, busy, failure, onDismiss = { if (!busy) onClose() }) { sequence, parts ->
        busy = true; failure = null
        scope.launch {
            runCatching { repository.fetch(session, ticket, sequence, parts) }
                .onSuccess { picking = true; runCatching { launcher.launch(it.fileName) }.onFailure { error -> picking = false; repository.discard(); failure = userMessage(error) } }
                .onFailure { failure = userMessage(it) }
            busy = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun SeasonExportSheet(
    sequences: List<FarmSeasonTotals>, defaultSequence: String?, busy: Boolean, failure: String?, onDismiss: () -> Unit, onDownload: (target: String, parts: Set<String>) -> Unit,
) {
    // Fase 4: farm seasons by name, newest start first; the one picked on Keuangan is chosen.
    val options = remember(sequences) { sequences.sortedWith(compareByDescending<FarmSeasonTotals> { it.start }.thenBy { it.name }) }
    var choice by rememberSaveable { mutableStateOf(defaultSequence ?: options.firstOrNull()?.id ?: "all") }
    var chosen by rememberSaveable { mutableStateOf(EXPORT_PARTS.map { it.wire }) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surface, shape = FarmShape.Sheet,
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal) }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = FarmSpace.Page).padding(bottom = FarmSpace.Large).testTag("season-export-sheet"),
            verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            // Mockup Unduh Excel: sage tile, title 19/700 and one line under it.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FarmIconTile(FarmIcon.Report, tone = FarmTone.Good)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Unduh Excel keuangan", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp), fontWeight = FontWeight.Bold)
                    Text("Angka biaya dan penjualan apa adanya", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            SheetLabel("Musim")
            // Two season cards per row; the chosen one is sage with a brand edge.
            val cards = options.map { Triple(it.id, it.name, if (it.running) "Berjalan" else "Selesai") } +
                Triple("all", "Semua musim", "Satu baris per musim")
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                cards.chunked(2).forEach { pair ->
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { (id, title, sub) ->
                            SeasonOption(title, sub, choice == id, "season-export-opt-$id", Modifier.weight(1f).fillMaxHeight()) { choice = id }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            SheetLabel("Isi file, satu sheet per pilihan")
            val well = if (LocalFarmTheme.current.dark) MaterialTheme.colorScheme.surfaceVariant else FarmColors.Background
            Column(Modifier.fillMaxWidth().background(well, RoundedCornerShape(18.dp))) {
                EXPORT_PARTS.forEachIndexed { index, part ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    PartRow(part, part.wire in chosen) { on -> chosen = if (on) chosen + part.wire else chosen - part.wire }
                }
            }
            val fileName = exportFileName(options.find { it.id == choice }?.name)
            Text(fileName, Modifier.testTag("season-export-file").semantics { contentDescription = "Nama file $fileName" },
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (chosen.isEmpty()) Text("Pilih minimal satu isi file.", Modifier.testTag("season-export-empty"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            failure?.let { Notice("Excel belum bisa diunduh. $it", true) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onDismiss, enabled = !busy, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("season-export-cancel")) { Text("Batal", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface) }
                Button({ onDownload(choice, chosen.toSet()) }, enabled = !busy && chosen.isNotEmpty(), shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1.4f).heightIn(min = 52.dp).testTag("season-export-download")) {
                    if (!busy) { FarmControlIcon(FarmIcon.Download, null); Spacer(Modifier.width(8.dp)) }
                    Text(if (busy) "Menyiapkan…" else "Unduh .xlsx", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable private fun SheetLabel(text: String) =
    Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Mockup season card: sage with a 1.5 brand edge when chosen, soft fill otherwise. */
@Composable private fun SeasonOption(title: String, sub: String, on: Boolean, tag: String, modifier: Modifier, onPick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.heightIn(min = FarmSpace.Touch).clip(shape).background(if (on) colors.primaryContainer else colors.surfaceVariant, shape)
        .then(if (on) Modifier.border(1.5.dp, colors.primary, shape) else Modifier)
        .selectable(on, role = Role.RadioButton, onClick = onPick).testTag(tag).padding(12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 14.5.sp), fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold)
        Text(sub, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), fontWeight = FontWeight.Medium,
            color = if (on) colors.primary else colors.onSurfaceVariant)
    }
}

/** Mockup check row: a 24 px brand square with a tick, title 14.5/700 and one muted line. */
@Composable private fun PartRow(part: ExportPart, on: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val box = RoundedCornerShape(7.dp)
    Row(Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch)
        .toggleable(on, role = Role.Checkbox, onValueChange = onChange).testTag("season-export-part-${part.wire}")
        .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(24.dp).background(if (on) colors.primary else colors.surface, box)
            .then(if (on) Modifier else Modifier.border(1.5.dp, colors.outline, box)), contentAlignment = Alignment.Center) {
            if (on) androidx.compose.runtime.CompositionLocalProvider(LocalContentColor provides colors.onPrimary) {
                Box(Modifier.size(15.dp)) { FarmControlIcon(FarmIcon.Check, null) }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(part.title, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 14.5.sp), fontWeight = FontWeight.Bold)
            Text(part.sub, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
        }
    }
}
