package com.inofarm.jogja.feature.attachments

import com.inofarm.jogja.core.contracts.AttachmentContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import org.json.JSONObject

/** The attachment state behind a record page; null where files are not offered. */
internal val LocalAttachmentHost = staticCompositionLocalOf<AttachmentViewModel?> { null }

/** A file row: [note] is "1,4 MB · aktif"; [review] rows need the full attachment page. */
internal class FileRow(val id: String, val name: String, val note: String, val active: Boolean, val cancellable: Boolean, val review: Boolean = false)

internal class FilesView(val rows: List<FileRow>, val canAdd: Boolean, val limits: String?, val busy: Boolean = false, val message: String? = null,
    val asking: String? = null, val reason: String = "", val reasonError: String? = null, val more: Boolean = false)

internal class FilesActions(val add: () -> Unit, val open: (FileRow) -> Unit, val ask: (String) -> Unit, val reason: (String) -> Unit, val keep: () -> Unit, val cancel: () -> Unit, val more: () -> Unit)

@Composable
internal fun FilesCard(view: FilesView, actions: FilesActions) {
    val c = botanical
    BotanicalPanel(Modifier.testTag("record-files")) { Column(Modifier.fillMaxWidth().padding(16.dp)) {
        view.message?.let { BotanicalBanner(it, BannerTone.Warn); Spacer(Modifier.height(10.dp)) }
        view.rows.forEach { row ->
            Column(Modifier.padding(vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BotanicalMedal(Glyph.Doc, if (row.active) c.sky else c.variant, if (row.active) c.onSky else c.ink)
                    Column(Modifier.weight(1f).testTag("attachment-${row.id}").clickable(enabled = !view.busy, role = Role.Button) { actions.open(row) }) {
                        // A long file name breaks after its dashes, not in the middle of a word.
                        Text(row.name.replace("-", "-\u200B"), style = Type.action, color = c.ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(row.note, style = Type.caption, color = c.muted)
                    }
                    if (row.cancellable && view.asking != row.id) BotanicalLink("Batalkan", "attachment-cancel-${row.id}", enabled = !view.busy) { actions.ask(row.id) }
                }
                if (view.asking == row.id) Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    BotanicalField("Alasan membatalkan lampiran", view.reason, { actions.reason(it.take(1000)) }, "attachment-reason", placeholder = "Contoh: foto salah greenhouse", error = view.reasonError)
                    val buttons: @Composable (Modifier) -> Unit = { m ->
                        BotanicalButton("Kembali", "attachment-keep", !view.busy, m, outline = true, compact = true, click = actions.keep)
                        BotanicalButton("Batalkan lampiran", "attachment-confirm-cancel", !view.busy, m, danger = true, compact = true, click = actions.cancel)
                    }
                    if (LocalDensity.current.fontScale > 1.4f) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { buttons(Modifier.fillMaxWidth()) }
                    else Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) { buttons(Modifier.weight(1f).fillMaxHeight()) }
                }
            }
            HorizontalDivider(color = c.outline)
        }
        if (view.rows.isEmpty()) Text("Belum ada lampiran. Foto daun, nota atau label bahan membantu pemeriksaan.", Modifier.padding(bottom = 8.dp), style = Type.note, color = c.muted)
        if (view.more) BotanicalLink("Tampilkan lampiran lain", "attachment-more", click = actions.more)
        if (view.canAdd) {
            Spacer(Modifier.height(10.dp))
            BotanicalButton("Tambah foto atau berkas", "attachment-choose", !view.busy, Modifier.fillMaxWidth(), Glyph.Plus, outline = true, compact = true, click = actions.add)
        }
        view.limits?.let { BotanicalHint(it, Modifier.padding(top = if (view.canAdd) 6.dp else 0.dp)) }
    } }
}

private fun fileSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 -> FarmFormat.number(java.math.BigDecimal(bytes).divide(java.math.BigDecimal(1024 * 1024), 1, java.math.RoundingMode.HALF_UP)) + " MB"
    bytes >= 1024 -> "${(bytes + 512) / 1024} KB"
    else -> "$bytes byte"
}

private fun fileRow(row: LocalRecord): FileRow {
    val body = row.body
    val cancelled = body.optString("record_state") == "cancelled"
    val state = when {
        cancelled -> "dibatalkan"
        row.syncState == SyncState.ACCEPTED -> "aktif"
        body.optString("_copy_state") in setOf("COPYING", "FAILED") -> "belum selesai disalin"
        row.syncState == SyncState.LOCAL -> "belum disimpan"
        row.syncState == SyncState.QUEUED -> "belum terkirim"
        else -> "perlu dicek"
    }
    return FileRow(row.id, body.optString("original_name").ifBlank { "Berkas" }, listOfNotNull(body.optLong("bytes", -1).takeIf { it >= 0 }?.let(::fileSize), state).joinToString(" · "),
        !cancelled, !cancelled && row.syncState == SyncState.ACCEPTED, state in setOf("belum selesai disalin", "perlu dicek"))
}

/** "JPG, PNG atau PDF, paling besar 5 MB. …" from the server's policy, or why no file can be added. */
internal fun fileLimits(policy: JSONObject?): String? {
    if (policy == null) return null
    if (!policy.optBoolean("configured")) return "Lampiran belum diaktifkan di server."
    val types = policy.optJSONArray("allowed_mime_types")?.let { a -> (0 until a.length()).map { when (a.getString(it)) { "image/jpeg" -> "JPG"; "image/png" -> "PNG"; "application/pdf" -> "PDF"; else -> a.getString(it) } } }.orEmpty()
    val kinds = if (types.size < 2) types.joinToString() else types.dropLast(1).joinToString(", ") + " atau " + types.last()
    return "$kinds, paling besar ${fileSize(policy.optLong("max_bytes"))}. Hanya bisa dilihat pengelola dan pencatat."
}

/** The Lampiran card of [record]: list, add, open and cancel with a reason, all on the record's own page. */
@Composable
internal fun RecordFiles(record: LocalRecord, editable: Boolean) {
    val vm = LocalAttachmentHost.current ?: return
    val state by vm.state.collectAsStateWithLifecycle()
    val android = LocalContext.current
    LaunchedEffect(record.id, record.serverVersion) { vm.open(record, inline = true) }
    DisposableEffect(record.id) { onDispose { if ((android as? android.app.Activity)?.isChangingConfigurations != true) vm.leaveInline(record.id) } }
    var pickerScope by rememberSaveable { mutableStateOf("") }
    var pickerTicket by rememberSaveable { mutableLongStateOf(-1) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importResult(it, pickerScope, record.id, pickerTicket) } }
    LaunchedEffect(state.preview) { state.preview?.let { intent ->
        vm.previewHandled(if (runCatching { android.startActivity(intent) }.isFailure) "Berkas tidak bisa dibuka. Pasang aplikasi pembuka PDF atau gambar, lalu coba lagi." else null) } }
    var checked by remember(state.selected?.id) { mutableStateOf(false) }
    val mine = state.parent?.id == record.id && state.inline
    val policy = state.policy.takeIf { mine }
    val ready = state.selected?.takeIf { mine && it.serverVersion == null && it.body.optString("_copy_state") == "READY" && state.pending.isEmpty() && !state.cancelEditing }
    FilesCard(FilesView(if (mine) state.rows.map(::fileRow) else emptyList(), editable && policy?.optBoolean("configured") == true && policy.optBoolean("upload_allowed", true),
        fileLimits(policy).takeIf { editable }, state.busy, state.message.takeIf { mine }, state.selected?.id.takeIf { mine && state.cancelEditing }, state.reason,
        "Isi alasan pembatalan.".takeIf { checked && state.reason.isBlank() }, mine && state.hasMore), FilesActions(
        add = { vm.pickerTarget()?.let { (scope, ticket) -> pickerScope = scope; pickerTicket = ticket; picker.launch(AttachmentContract.supportedMimes.toTypedArray()) } },
        open = { row -> if (row.review) vm.expand(row.id) else vm.openFile(row.id) }, ask = vm::askCancel, reason = vm::editReason, keep = vm::closeSelected,
        cancel = { if (state.reason.isBlank()) checked = true else vm.cancel() }, more = vm::more))
    // Nothing is sent before this confirmation, like the Ringkasan of every form.
    ready?.let { file ->
        val row = fileRow(file)
        BotanicalDialog("Simpan lampiran ini?", "${row.name}, ${row.note.substringBefore(" · ")}. Berkas disimpan bersama catatan ini dan hanya bisa dilihat pengelola dan pencatat.", "Simpan", "Nanti saja",
            vm::queue, vm::closeSelected, "attachment-dialog", "attachment-queue", icon = Glyph.Doc, bg = botanical.sky, ink = botanical.onSky, danger = false, busy = state.busy)
    }
}
