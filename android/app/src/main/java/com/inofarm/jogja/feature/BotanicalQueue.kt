package com.inofarm.jogja.feature

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.OperationalKind
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.database.QueuedOperation
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.activities.domain.ActivityType
import com.inofarm.jogja.feature.auth.userMessage
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.history.RecordText
import com.inofarm.jogja.feature.recovery.LocalRecoveryActions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

/** What can be done about a record the server refused: open it, compare it, or check it after a restore. */
internal enum class QueueFix(val label: String) { Open("Buka catatan"), Repair("Perbaiki isian"), Compare("Bandingkan"), Recheck("Cek catatan ini") }

/** One record in Belum terkirim. [problem] is null while it only waits for a connection. */
internal class QueueLine(val id: String, val title: String, val place: String, val measured: Boolean, val problem: String?, val fix: QueueFix? = null, val discard: Boolean = false)

internal object QueueLines {
    private fun JSONObject.word(key: String) = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
    private val names = mapOf("activity_review" to "Keputusan cek kegiatan", "harvest_review" to "Keputusan cek panen", "season_report" to "Laporan musim", "investment_scenario" to "Skenario investasi", "investment_report" to "Laporan investasi",
        "seasons" to "Musim", "planting_groups" to "Target atau selesai panen", "expense" to "Uang keluar", "asset" to "Aset", "sale" to "Penjualan", "harvest" to "Panen", "cost_allocation" to "Pembagian biaya", "depreciation_allocation" to "Penyusutan")

    fun of(operation: QueuedOperation, record: LocalRecord?, context: CultivationUiState, canReview: Boolean, recheck: Boolean): QueueLine {
        val kind = operation.envelope.optString("entity_type")
        val body = operation.envelope.optJSONObject("payload") ?: JSONObject()
        val state = SyncState.entries.find { it.name == operation.state }
        val measured = kind == "activity" && body.word("activity_type") == ActivityType.MEASUREMENT.wire
        val season = body.word("season_id") ?: context.groups.firstOrNull { it.optString("id") == body.word("planting_group_id") }?.word("season_id")
        val house = (body.word("greenhouse_id") ?: record?.greenhouseId ?: context.seasons.firstOrNull { it.optString("id") == season }?.word("greenhouse_id"))?.let { id -> context.greenhouses.firstOrNull { it.optString("id") == id }?.word("name") }
        val title = when {
            measured -> body.word("manual_ec")?.let { "EC ${measureText(it)} mS/cm" } ?: "Pengukuran"
            kind == "activity" -> ActivityType.entries.firstOrNull { it.wire == body.word("activity_type") }?.label?.takeIf { it.isNotBlank() && body.word("activity_type") != "general" } ?: listOfNotNull("Kegiatan", house).joinToString(" ")
            kind.endsWith("_attachment") -> "Lampiran"
            kind == "expense" -> body.word("cost_line_name") ?: names.getValue(kind)
            kind == "sale" -> listOfNotNull("Penjualan", body.word("customer_name")).joinToString(" ")
            else -> names[kind] ?: "Catatan"
        }
        val code = operation.error?.word("code")
        val conflict = state == SyncState.CONFLICT || code == "version_conflict"
        val problem = when {
            recheck -> "Data kebun baru dipulihkan dari cadangan. Cek dulu catatan ini."
            state?.needsReview != true && operation.state != "SUPERSEDED" -> null
            conflict -> "Baru diubah di HP lain."
            state == SyncState.AUTH_REQUIRED -> "Sesi berakhir. Masuk lagi untuk melanjutkan pengiriman."
            state == SyncState.SCOPE_REVOKED -> "Greenhouse ini tidak lagi tersedia untuk akun Anda. Catatan tetap tersimpan."
            else -> operation.error?.word("message")?.substringBefore('\n') ?: "Ditolak server. Buka untuk melihat alasannya."
        }
        val record2 = OperationalKind.entries.any { it.wire == kind }
        return QueueLine(operation.id, title, listOf(house.orEmpty(), RecordText.short(RecordText.happened(body))).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Tersimpan di HP ini" }, measured, problem,
            if (problem == null) null else if (recheck) QueueFix.Recheck else if (!canReview) null else if (conflict) QueueFix.Compare else if (state == SyncState.REJECTED && record2) QueueFix.Repair else QueueFix.Open,
            problem != null && state == SyncState.REJECTED && !conflict && record2)
    }
}

/** Belum terkirim (072, 115): refused records first, then the ones waiting for a connection. */
@Composable
internal fun QueueBody(lines: List<QueueLine>?, offline: String?, sending: Boolean, busy: Boolean, message: String?, close: () -> Unit, send: () -> Unit, fix: (QueueLine) -> Unit, discard: (QueueLine) -> Unit, retry: () -> Unit) {
    val c = botanical
    val bad = lines.orEmpty().filter { it.problem != null }
    val waiting = lines.orEmpty().filter { it.problem == null }
    BotanicalSheetBody("Belum terkirim", "finance-queue-list", "queue-close", true, close) {
        if (lines == null) {
            if (message == null) FarmSkeleton("Memuat antrean…", tag = "queue-loading") { SkeletonRows(2, 72.dp) }
            else { BotanicalBanner(message, BannerTone.Bad); BotanicalLink("Coba lagi", "queue-retry", click = retry) }
            return@BotanicalSheetBody
        }
        Column {
            Text(if (lines.isEmpty()) "Catatan yang baru disimpan muncul di sini sampai terkirim." else if (bad.isEmpty()) "Ketuk Kirim sekarang untuk mengirim semuanya." else "Kirim sekarang hanya mengirim yang menunggu. Yang ditolak perlu Anda cek dulu.", Modifier.padding(bottom = 12.dp), style = Type.note, color = c.muted)
            message?.let { BotanicalBanner(it, BannerTone.Bad, Modifier.padding(bottom = 12.dp)) }
            if (bad.isNotEmpty()) {
                Text("Ditolak, perlu dicek", Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp), style = Type.label, color = c.error)
                Frame { bad.forEachIndexed { i, line ->
                    if (i > 0) HorizontalDivider(color = c.outline)
                    Row(Modifier.fillMaxWidth().testTag("queue-operation-${line.id}").padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        BotanicalMedal(Glyph.Warn, c.terra, c.onTerra)
                        Column(Modifier.weight(1f)) {
                            Column(Modifier.semantics(mergeDescendants = true) {}) {
                                Text(line.title, style = Type.action, color = c.ink); Text(line.problem.orEmpty(), style = Type.linkDetail, color = c.muted); Text(line.place, style = Type.caption, color = c.muted) }
                            if (line.fix != null || line.discard) Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                line.fix?.let { BotanicalLink(it.label, "finance-review-${line.id}", enabled = !busy) { fix(line) } }
                                if (line.discard) BotanicalLink("Buang isian", "queue-discard-${line.id}", color = c.error, enabled = !busy) { discard(line) }
                            }
                        }
                    }
                } }
                Spacer(Modifier.height(14.dp))
                if (waiting.isNotEmpty()) Text("Menunggu dikirim", Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp), style = Type.label, color = c.muted)
            }
            if (waiting.isNotEmpty()) Frame { waiting.forEachIndexed { i, line ->
                if (i > 0) HorizontalDivider(color = c.outline)
                val (icon, bg, ink) = look(line)
                val words: @Composable (Modifier) -> Unit = { m -> Column(m) { Text(line.title, style = Type.action, color = c.ink); Text(line.place, style = Type.caption, color = c.muted) } }
                val row = Modifier.fillMaxWidth().testTag("queue-operation-${line.id}").semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 14.dp)
                if (LocalDensity.current.fontScale > 1.3f) Column(row, verticalArrangement = Arrangement.spacedBy(8.dp)) { words(Modifier); BotanicalTag("Menunggu", c.honey, c.onHoney) }
                else Row(row, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) { BotanicalMedal(icon, bg, ink); words(Modifier.weight(1f)); BotanicalTag("Menunggu", c.honey, c.onHoney) }
            } }
            if (lines.isEmpty()) BotanicalEmpty(Glyph.Check, "Semua catatan terkirim", "Tidak ada yang tertahan di HP ini.")
            offline?.let { BotanicalBanner(it, BannerTone.Warn, Modifier.padding(top = 12.dp).testTag("finance-sync-message"), Glyph.Cloudoff) }
            BotanicalButton(if (sending) "Mengirim…" else "Kirim sekarang", "queue-send-now", !sending && waiting.isNotEmpty(), Modifier.fillMaxWidth().padding(top = 14.dp), Glyph.Send, compact = true, click = send)
        }
    }
}

@Composable
private fun Frame(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().border(1.dp, botanical.outline, RoundedCornerShape(22.dp)), content = content)

@Composable
private fun look(line: QueueLine): Triple<Glyph, Color, Color> {
    val c = botanical
    return when {
        line.measured -> Triple(Glyph.Drop, c.sky, c.onSky)
        line.title.startsWith("Panen") || line.title.startsWith("Target") -> Triple(Glyph.Harvest, c.honey, c.onHoney)
        line.title.startsWith("Penjualan") -> Triple(Glyph.Receipt, c.honey, c.onHoney)
        line.title.startsWith("Aset") || line.title.startsWith("Penyusutan") -> Triple(Glyph.Asset, c.sky, c.onSky)
        else -> Triple(Glyph.Activity, c.sage, c.ink)
    }
}

/** The manager's sheet over any page; the phone's queue decides what is in it. */
@Composable
internal fun QueueSheet(queue: List<QueuedOperation>, records: (String) -> LocalRecord?, loaded: Boolean, loadError: String?, context: CultivationUiState, expired: Boolean, opening: Boolean, reviewError: String?, close: () -> Unit, reload: () -> Unit, send: () -> Unit,
    canReview: (QueuedOperation) -> Boolean, review: (QueuedOperation) -> Unit, discard: suspend (QueuedOperation) -> Unit) {
    val recovery = LocalRecoveryActions.current
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf<QueueLine?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    val open = remember(queue) { queue.filter { it.state != SyncState.ACCEPTED.name && it.state != "SUPERSEDED" || recovery?.canReview?.invoke(it) == true } }
    val lines = if (!loaded) null else open.map { QueueLines.of(it, records(it.entityId), context, canReview(it), recovery?.canReview?.invoke(it) == true) }
    val trouble = context.message?.takeIf { text -> listOf("belum", "tidak", "gagal", "sinyal", "offline", "koneksi").any { text.contains(it, ignoreCase = true) } }
    BotanicalSheet(busy, close) {
        QueueBody(lines, if (expired) "Sesi berakhir. Masuk lagi dari menu akun supaya catatan terkirim. Catatan tetap aman di HP ini." else trouble?.let { "Sedang luring. Catatan tetap aman di perangkat dan terkirim otomatis saat online." }, context.loading, busy || opening, failure ?: reviewError ?: loadError, close, send,
            { line -> open.find { it.id == line.id }?.let { if (line.fix == QueueFix.Recheck) recovery?.review?.invoke(it) else review(it) } }, { failure = null; asking = it }, reload)
    }
    asking?.let { line ->
        BotanicalDialog("Buang ${line.title}?", "Isian ini ditolak server dan hanya ada di HP ini. Sesudah dibuang tidak bisa dikembalikan. Bila ini koreksi, catatan di server tetap seperti semula.", "Buang", "Kembali", {
            val operation = open.find { it.id == line.id }
            asking = null
            if (operation != null) { busy = true; scope.launch {
                try { discard(operation) } catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { failure = userMessage(error) } finally { busy = false }
            } }
        }, { asking = null }, "queue-discard-dialog", "queue-discard-confirm", bg = botanical.terra, ink = botanical.onTerra)
    }
}
