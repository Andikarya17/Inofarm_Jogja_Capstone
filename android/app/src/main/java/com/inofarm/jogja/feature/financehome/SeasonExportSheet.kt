package com.inofarm.jogja.feature.financehome

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.farmseason.DownloadBody
import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.network.ExportFile
import com.inofarm.jogja.core.network.FinanceApi
import com.inofarm.jogja.core.network.SeasonExportTransport
import com.inofarm.jogja.core.session.AccountScope
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.core.session.FinanceSessionVault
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

/** Every sheet the workbook has: totals per greenhouse, cost lines and sales. */
internal val EXPORT_PARTS = setOf("summary", "costs", "sales")

/** "inofarm-keuangan-musim-akhir-2026-20270104.xlsx" from the season's name (mockup UnduhExcel); null = every season. */
internal fun exportFileName(seasonName: String?, today: LocalDate = LocalDate.now(ZoneId.of("Asia/Jakarta"))): String {
    val slug = seasonName?.lowercase()?.replace(Regex("[^a-z0-9]+"), "-")?.trim('-')?.take(60)?.trim('-')?.ifBlank { null } ?: "musim-semua"
    return "inofarm-keuangan-$slug-${"%04d%02d%02d".format(today.year, today.monthValue, today.dayOfMonth)}.xlsx"
}

internal class ExportSeason(val id: String, val name: String, val detail: String)

/** Seasons newest first; [closedAt] gives the closing moment of a closed season. */
internal fun exportSeasons(seasons: List<FarmSeasonTotals>, closedAt: Map<String, String?>): List<ExportSeason> =
    seasons.sortedWith(compareByDescending<FarmSeasonTotals> { it.start }.thenBy { it.name }).map { season ->
        ExportSeason(season.id, season.name, if (season.running) "Berjalan, angka sampai hari ini" else closedAt[season.id]?.let { "Ditutup ${FarmFormat.date(it)}" } ?: "Selesai")
    }

/** Unduh Excel (098): pick the season; the workbook has everything the server writes for it. */
@Composable
internal fun ExportSheetBody(seasons: List<ExportSeason>, picked: String?, busy: Boolean, failure: String?, close: () -> Unit, pick: (String) -> Unit, download: () -> Unit) {
    val c = botanical
    val name = seasons.find { it.id == picked }?.name.orEmpty()
    BotanicalSheetBody("Unduh Excel", "season-export-sheet", "season-export-cancel", !busy, close) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Pilih musim. Isinya biaya per GH dan penjualan.", style = Type.note, color = c.muted)
        val shape = RoundedCornerShape(22.dp)
        Column(Modifier.fillMaxWidth().clip(shape).border(1.dp, c.outline, shape).selectableGroup()) {
            seasons.forEachIndexed { i, season ->
                val on = season.id == picked
                if (i > 0) HorizontalDivider(color = c.outline)
                Row(Modifier.fillMaxWidth().selectable(on, !busy, Role.RadioButton) { pick(season.id) }.testTag("season-export-opt-${season.id}").padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    BotanicalMedal(if (on) Glyph.Check else Glyph.Musim, if (on) c.sage else c.variant)
                    Column(Modifier.weight(1f)) { Text(season.name, style = Type.action, color = c.ink); Text(season.detail, style = Type.linkDetail, color = c.muted) }
                }
            }
        }
        }
        failure?.let { BotanicalBanner("Excel belum bisa diunduh. $it", BannerTone.Bad) }
        BotanicalButton(if (busy) "Menyiapkan…" else "Unduh Excel $name", "season-export-download", !busy && picked != null, Modifier.fillMaxWidth(), Glyph.Down, compact = true, click = download)
    }
}

/** Fetch first (the file is checked), then Android asks where to keep it, then the result. */
@Composable internal fun SeasonExportFlow(
    session: FinanceSession, ticket: Long, repository: SeasonExportRepository, seasons: List<FarmSeasonTotals>, defaultSeason: String?, closedAt: suspend () -> Map<String, String?>, onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<Pair<String?, String>?>(null) }
    var picking by remember { mutableStateOf(false) }
    var picked by rememberSaveable { mutableStateOf(defaultSeason) }
    val closed by produceState(emptyMap<String, String?>()) { value = runCatching { closedAt() }.getOrDefault(emptyMap()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(SeasonExportTransport.MIME)) { uri ->
        picking = false
        if (uri == null) { repository.discard(); result = null to "Belum disimpan. File Excel tidak dibuat." }
        else scope.launch {
            runCatching { repository.save(uri) }
                .onSuccess { name -> result = if (name == null) null to "Hasil unduhan sudah hilang. Unduh lagi." else name to "Tersimpan di lokasi yang Anda pilih" }
                .onFailure { result = null to "Berkas belum terkonfirmasi tersimpan lengkap. ${userMessage(it)}" }
        }
    }
    DisposableEffect(repository) { onDispose { repository.discard() } }
    result?.let { (file, text) -> BotanicalSheet(false, onClose) { DownloadBody("Excel", file, text, onClose) }; return }
    if (picking) return
    val options = exportSeasons(seasons, closed)
    BotanicalSheet(busy, onClose) {
        ExportSheetBody(options, picked ?: options.firstOrNull()?.id, busy, failure, onClose, { picked = it }) {
            val target = picked ?: options.firstOrNull()?.id ?: return@ExportSheetBody
            busy = true; failure = null
            scope.launch {
                runCatching { repository.fetch(session, ticket, target, EXPORT_PARTS) }
                    .onSuccess { picking = true; runCatching { launcher.launch(it.fileName) }.onFailure { error -> picking = false; repository.discard(); failure = userMessage(error) } }
                    .onFailure { failure = userMessage(it) }
                busy = false
            }
        }
    }
}
