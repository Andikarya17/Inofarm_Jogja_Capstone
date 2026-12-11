package com.inofarm.jogja.feature.activities

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.FarmControlIcon
import com.inofarm.jogja.core.design.FarmIcon
import com.inofarm.jogja.core.design.FarmShape
import com.inofarm.jogja.core.design.FarmSpace
import com.inofarm.jogja.core.design.FarmStatusChip
import com.inofarm.jogja.core.design.FarmTone
import com.inofarm.jogja.feature.FarmSummaryCard
import com.inofarm.jogja.feature.Notice
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.activities.domain.EntryDraft
import com.inofarm.jogja.feature.rememberShellBar
import com.inofarm.jogja.feature.whenLabel

/**
 * One Catat kegiatan entry as one page in the manager's Riwayat (revisi pengguna 11 Des 2026): the day's sections read
 * like Ringkasan kegiatan, with one "Ubah isian" that opens the same form to change or add sections (after-inject
 * readings, an afternoon spray). Cancelling the whole entry sits in the small ⋮ menu.
 */
@Composable
internal fun EntryDetailPage(
    batchId: String, context: CultivationUiState, refresh: Long, busy: Boolean, message: String?,
    load: suspend (String) -> List<LocalRecord>, onClose: () -> Unit, onEdit: () -> Unit, onCancel: (List<LocalRecord>, String) -> Unit,
) {
    rememberShellBar("Isian kegiatan", null, "Kembali ke riwayat", onBack = onClose)
    val records by produceState<List<LocalRecord>?>(null, batchId, refresh) { value = load(batchId) }
    val rows = records ?: return
    val active = rows.filter { it.body.optString("record_state") != "cancelled" }
    val materialName = { id: String -> context.materials.find { it.optString("id") == id }?.optString("name") }
    val unitName = { id: String -> context.units.find { it.optString("id") == id }?.optString("name") }
    val entry = remember(active) {
        runCatching {
            EntryDraft.fromRecords(batchId, active.map { ActivityDraft.from(it.id, it.greenhouseId, it.body, it.serverVersion) to (it.serverVersion ?: 0L) }, materialName, unitName)
        }.getOrNull()
    }
    val first = rows.firstOrNull()
    val greenhouse = context.greenhouses.find { it.optString("id") == (entry?.greenhouseId ?: first?.greenhouseId) }?.optString("name") ?: "Greenhouse"
    val sent = active.isNotEmpty() && active.all { it.syncState == SyncState.ACCEPTED }
    val cancelled = rows.size - active.size
    val status = when {
        active.isEmpty() -> "Dibatalkan" to FarmTone.Muted
        !sent -> "Belum terkirim" to FarmTone.Amber
        cancelled > 0 -> "$cancelled bagian dibatalkan" to FarmTone.Amber
        else -> "Terkirim" to FarmTone.Muted
    }
    val recorder = first?.body?.let { body -> body.optString("recorded_by_name").takeUnless { body.isNull("recorded_by_name") || it.isBlank() } }
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = FarmSpace.Medium).testTag("entry-detail"),
        verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(entry?.let { "$greenhouse · ${whenLabel(it.date, it.time)}" } ?: greenhouse,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                recorder?.let { Text("Dicatat oleh $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                FarmStatusChip(status.first, tone = status.second)
            }
            if (sent) Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.testTag("entry-more")) { FarmControlIcon(FarmIcon.More, "Pilihan isian") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("Batalkan isian", color = MaterialTheme.colorScheme.error) },
                        onClick = { menu = false; confirm = true }, modifier = Modifier.testTag("entry-cancel"))
                }
            }
        }
        message?.let { Notice(it, true) }
        when {
            active.isEmpty() -> Text("Semua bagian isian ini sudah dibatalkan. Catatannya tetap ada di riwayat.", style = MaterialTheme.typography.bodyMedium)
            entry == null -> Notice("Isian ini belum bisa dibaca lengkap. Data tetap tersimpan.", true)
            else -> {
                FarmSummaryCard(entrySummaryParts(entry, context, greenhouse), onEdit, editable = sent && !busy)
                if (!sent) Text("Ada bagian yang belum terkirim. Isian bisa diubah setelah semuanya terkirim.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onEdit, enabled = sent && !busy, shape = FarmShape.Control,
                    modifier = Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).testTag("entry-edit")) { Text("Ubah isian") }
            }
        }
    }
    if (confirm) {
        var reason by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { confirm = false },
            title = { Text("Batalkan isian ini?") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                Text("${active.size} bagian dibatalkan sekaligus. Catatan tetap ada di riwayat.")
                OutlinedTextField(reason, { reason = it.take(1000) }, label = { Text("Catatan (opsional)") }, modifier = Modifier.fillMaxWidth())
            } },
            confirmButton = { TextButton(onClick = { confirm = false; onCancel(active, reason) }, modifier = Modifier.testTag("entry-cancel-confirm")) { Text("Batalkan isian") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Kembali") } })
    }
}
