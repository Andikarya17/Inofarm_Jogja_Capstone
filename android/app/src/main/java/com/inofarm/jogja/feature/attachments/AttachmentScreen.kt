package com.inofarm.jogja.feature.attachments

import com.inofarm.jogja.core.design.farmCardEdge
import com.inofarm.jogja.core.design.farmCardShadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.*
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.FarmFact
import com.inofarm.jogja.core.design.FarmPanel
import com.inofarm.jogja.core.design.FarmRecordCard
import com.inofarm.jogja.core.design.FarmSection
import com.inofarm.jogja.core.design.FarmShape
import com.inofarm.jogja.core.design.FarmSpace
import com.inofarm.jogja.core.design.FarmControlIcon
import com.inofarm.jogja.core.design.FarmIcon
import androidx.compose.ui.Alignment
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.*
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.history.RecordFacts
import org.json.JSONObject
import java.time.Instant

val LocalAttachmentAction=staticCompositionLocalOf<((LocalRecord)->Unit)?> {null}
/** Whether the server accepts files for a record (`attachments/policy` says `configured`); the last stored answer when offline. */
val LocalAttachmentConfigured=staticCompositionLocalOf<(suspend (LocalRecord)->Boolean)?> {null}

@Composable fun AttachmentScreen(session:FinanceSession,context:CultivationUiState,state:AttachmentUiState,vm:AttachmentViewModel,ticket:Long) {
    val parent=state.parent ?: return
    val androidContext=LocalContext.current
    var pickerScope by rememberSaveable {mutableStateOf("")};var pickerOwner by rememberSaveable {mutableStateOf("")};var pickerTicket by rememberSaveable {mutableLongStateOf(-1)}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {uri -> uri?.let {vm.importResult(it,pickerScope,pickerOwner,pickerTicket)}}
    LaunchedEffect(state.preview) {state.preview?.let {intent ->
        val error=runCatching {androidContext.startActivity(intent)}.exceptionOrNull()
        vm.previewHandled(if(error!=null) "Berkas tidak bisa dibuka. Pasang aplikasi pembuka PDF atau gambar, lalu coba lagi." else null)
    }}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical=16.dp).testTag("attachment-screen"),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        com.inofarm.jogja.core.design.FarmPageTitle(when {
            state.parentReview!=null -> "Cek catatan terbaru"
            state.reviewing -> "Cek lampiran"
            else -> "Lampiran catatan"
        })
        // Reading the list has a known shape; working on a file does not, so it keeps the bar.
        if(state.busy) {
            Text("Memproses berkas…")
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else if(state.loading) com.inofarm.jogja.core.design.FarmSkeleton("Memuat lampiran…", tag = "attachment-loading") {
            com.inofarm.jogja.core.design.SkeletonRows(3, 64.dp)
        }
        state.message?.let {Notice(it,true)}
        val policy=state.policy
        // Mockup Lampiran: the policy as one muted line under the add tile; warnings stay as notices.
        val limits = policy?.takeIf { it.optBoolean("configured") }?.let {
            "Maks ${sizeLabel(it.optLong("max_bytes"))} per berkas, ${it.optLong("max_files")} berkas · " +
                (it.optJSONArray("allowed_mime_types")?.let { a -> (0 until a.length()).joinToString("/") { i -> typeLabel(a.getString(i)) } } ?: "")
        }
        if(policy==null) Notice("Batas lampiran belum bisa dicek. Berkas tetap bisa disimpan sebagai draf.")
        else {
            if(!policy.optBoolean("configured")) Notice("Lampiran belum diaktifkan. Hubungi operator sistem.")
            policy.optJSONArray("reasons")?.let {reasons -> repeat(reasons.length()) {Notice(reasons.getString(it),true)}}
        }
        if(state.selected==null) {
            Text(RecordKind.entries.single { it.wire == parent.kind }.label.replaceFirstChar { it.uppercaseChar() } +
                (context.greenhouses.find { it.optString("id") == parent.greenhouseId }?.optString("name")?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val canChoose=session.role==UserRole.MANAGER || parent.recorderId()==session.scope.accountId
            if(canChoose) {
                val outline = MaterialTheme.colorScheme.outline
                Column(Modifier.fillMaxWidth().heightIn(min = 120.dp).clip(com.inofarm.jogja.core.design.FarmShape.Card)
                    .background(MaterialTheme.colorScheme.surface)
                    .drawBehind {
                        val stroke = 1.5.dp.toPx()
                        drawRoundRect(outline, cornerRadius = androidx.compose.ui.geometry.CornerRadius(20.dp.toPx()),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))))
                    }
                    .clickable(enabled = !state.busy, role = androidx.compose.ui.semantics.Role.Button) {
                        pickerScope=session.scope.key;pickerOwner=parent.id;pickerTicket=ticket;picker.launch(AttachmentContract.supportedMimes.toTypedArray())
                    }.testTag("attachment-choose").padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                    if (session.role == UserRole.WORKER) {
                        com.inofarm.jogja.core.design.BotanicalMedal(com.inofarm.jogja.core.design.BotanicalIcon.Doc)
                    } else com.inofarm.jogja.core.design.FarmIconTile(FarmIcon.Attach, tone = com.inofarm.jogja.core.design.FarmTone.Good)
                    Text("Tambah foto atau PDF", style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp), fontWeight = FontWeight.SemiBold)
                    Text(limits ?: "Jenis dan ukuran berkas dibatasi", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if(state.rows.isEmpty() && !state.loading) Text("Belum ada lampiran.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if(state.rows.isNotEmpty()) Surface(Modifier.fillMaxWidth().farmCardShadow(), shape = com.inofarm.jogja.core.design.FarmShape.Card,
                color = MaterialTheme.colorScheme.surface, border = farmCardEdge()) {
                Column {
                    state.rows.forEachIndexed { index, row ->
                        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        val cancelled = row.body.optString("record_state") == "cancelled"
                        Row(Modifier.fillMaxWidth().testTag("attachment-${row.id}").clickable(role = androidx.compose.ui.semantics.Role.Button) { vm.select(row.id) }
                            .alpha(if (cancelled) 0.7f else 1f).padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(52.dp).background(MaterialTheme.colorScheme.surfaceVariant, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center) { FarmControlIcon(FarmIcon.Report, null) }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(row.body.optString("original_name","Berkas belum selesai disimpan"), style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp,
                                    textDecoration = if (cancelled) androidx.compose.ui.text.style.TextDecoration.LineThrough else null), fontWeight = FontWeight.Bold,
                                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                Text(if (cancelled) "Dibatalkan. Riwayatnya tetap ada." else listOfNotNull(row.body.optLong("bytes", -1).takeIf { it >= 0 }?.let(::sizeLabel),
                                    typeLabel(row.body.optString("mime")).takeIf { row.body.has("mime") }, copyLabel(row.body).takeIf { row.serverVersion == null }).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            com.inofarm.jogja.core.design.FarmStatusChip(if (cancelled) "Dibatalkan" else row.syncState.label(),
                                tone = when { cancelled -> com.inofarm.jogja.core.design.FarmTone.Neutral; row.syncState == SyncState.ACCEPTED -> com.inofarm.jogja.core.design.FarmTone.Good
                                    row.syncState.needsReview -> com.inofarm.jogja.core.design.FarmTone.Error; else -> com.inofarm.jogja.core.design.FarmTone.Amber })
                        }
                    }
                }
            }
            Text("Berkas disimpan privat. Membatalkan lampiran butuh alasan.", Modifier.padding(horizontal = 4.dp),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = vm::refreshPolicy, enabled = !state.busy, modifier = Modifier.heightIn(min = FarmSpace.Touch)) { Text("Perbarui batas lampiran") }
            if(state.hasMore) OutlinedButton(onClick=vm::more,enabled=!state.loading) {Text("Tampilkan 50 lagi")}
            OutlinedButton(onClick=vm::close,enabled=!state.busy,modifier=Modifier.fillMaxWidth().testTag("attachment-close")) {Text("Kembali ke catatan")}
        } else {
            val row=state.selected
            FarmPanel(title = row.body.optString("original_name").ifBlank { "Rincian berkas" }) {
                RecordStatus(row.syncState)
                Text(copyLabel(row.body))
                if(row.body.has("bytes")) Text("${row.body.getLong("bytes")} byte · ${typeLabel(row.body.optString("mime"))}",
                    style = MaterialTheme.typography.bodySmall)
                FarmFact("Versi catatan saat dicek",
                    row.body.optLong("owner_version").takeIf { it > 0 }?.toString() ?: "Belum tersedia")
            }
            row.error?.let {ErrorReasons(it)};state.pending.forEach {op -> op.error?.let {ErrorReasons(it)}}
            val ready=row.body.optString("_copy_state")=="READY"
            when {
                state.parentReview!=null -> {
                    val snapshot=state.parentReview
                    FarmPanel(title="Catatan terbaru") {
                        RecordFacts(parent.copy(body=snapshot,serverBody=snapshot,serverVersion=snapshot.getLong("version")),session,context,RecordKind.entries.single {it.wire==parent.kind})
                    }
                    Notice("Lampiran dikirim ulang untuk catatan terbaru dengan berkas yang sama.")
                    Button(onClick=vm::confirmParent,enabled=!state.busy,modifier=Modifier.fillMaxWidth().testTag("attachment-confirm-parent")) {Text("Pakai data terbaru")}
                    TextButton(onClick=vm::backToDetails) {Text("Kembali")}
                }
                state.reviewing -> {
                    Notice("Pastikan berkas dan catatan sudah benar sebelum disimpan.")
                    FarmPanel(title="Catatan terkait") {
                        RecordFacts(parent,session,context,RecordKind.entries.single {it.wire==parent.kind})
                    }
                    Button(onClick=vm::queue,enabled=!state.busy && policy?.optBoolean("configured")==true && policy.optBoolean("upload_allowed"),modifier=Modifier.fillMaxWidth().testTag("attachment-queue")) {Text("Simpan lampiran")}
                    TextButton(onClick=vm::backToDetails) {Text("Kembali ke detail berkas")}
                }
                else -> {
                    if(ready && row.serverVersion==null && state.pending.isEmpty()) Button(onClick=vm::review,enabled=!state.busy,modifier=Modifier.fillMaxWidth().testTag("attachment-review")) {Text("Cek lampiran")}
                    if(row.body.optString("_copy_state") in setOf("COPYING","FAILED")) OutlinedButton(onClick=vm::resumeCopy,enabled=!state.busy,modifier=Modifier.fillMaxWidth()) {Text("Salin ulang berkas")}
                    if(ready || row.serverVersion!=null) OutlinedButton(onClick=vm::preview,enabled=!state.busy,modifier=Modifier.fillMaxWidth().testTag("attachment-preview")) {Text("Buka berkas")}
                    if(state.pending.any {it.error?.optString("code")=="parent_version_conflict"}) OutlinedButton(onClick=vm::inspectParent,enabled=!state.busy,modifier=Modifier.fillMaxWidth()) {Text("Pakai data terbaru")}
                    if(state.pending.any {it.state=="REJECTED" && it.error?.optString("code") in setOf("attachment_configuration_missing","attachment_limit_reached","season_closed","local_attachment_unavailable")}) OutlinedButton(onClick=vm::retry,enabled=!state.busy,modifier=Modifier.fillMaxWidth()) {Text("Coba kirim lagi")}
                    if(row.serverVersion!=null) OutlinedButton(onClick={vm.audit()},enabled=!state.busy,modifier=Modifier.fillMaxWidth().testTag("attachment-audit")) {Text("Lihat riwayat lampiran")}
                    if(session.role==UserRole.MANAGER && row.syncState==SyncState.ACCEPTED && row.body.optString("record_state")=="active" && !state.cancelEditing) OutlinedButton(onClick=vm::beginCancel,modifier=Modifier.fillMaxWidth().testTag("attachment-cancel")) {Text("Batalkan lampiran dengan alasan")}
                }
            }
            if(state.cancelEditing) {
                FinanceField("Alasan pembatalan lampiran",state.reason,vm::editReason,"attachment-reason",singleLine=false)
                Text(if(state.reasonSaved) "Alasan tersimpan." else "Menyimpan alasan…")
                Button(onClick=vm::cancel,enabled=!state.busy && state.reason.isNotBlank() && state.reason.length<=1000,modifier=Modifier.fillMaxWidth().testTag("attachment-confirm-cancel")) {Text("Batalkan lampiran")}
            }
            state.audit?.let {audit ->
                if(state.auditCached) Notice("Menampilkan riwayat tersimpan. Belum bisa memuat yang terbaru.")
                audit.getJSONArray("data").let {rows -> repeat(rows.length()) {val entry=rows.getJSONObject(it);Text("${entry.optString("actor_name")} · ${if(entry.optString("action")=="cancel") "Pembatalan" else "Pencatatan"} · versi ${entry.optLong("version")}");if(!entry.isNull("reason")) Text("Alasan: ${entry.optString("reason")}")}}
                if(!audit.isNull("next_cursor")) TextButton(onClick={vm.audit(true)},enabled=!state.busy) {Text("Tampilkan lagi")}
            }
            OutlinedButton(onClick=vm::closeSelected,enabled=!state.busy,modifier=Modifier.fillMaxWidth().testTag("attachment-back-list")) {Text("Kembali ke lampiran")}
        }
    }
}
private fun copyLabel(body:JSONObject)=when(body.optString("_copy_state")) {"COPYING" -> "Salinan berkas belum selesai.";"FAILED" -> "Berkas gagal disalin. Pilih berkas lagi.";"READY" -> "Berkas tersimpan di perangkat.";else -> "Berkas sudah terkirim. Salinan diunduh saat dibuka."}
private fun typeLabel(mime:String)=when(mime) {"image/png" -> "PNG";"image/jpeg" -> "JPEG";"application/pdf" -> "PDF";else -> "Jenis tidak diketahui"}

/** "1,2 MB", "340 KB": file sizes as people read them (the server keeps bytes). */
private fun sizeLabel(bytes: Long): String = when {
    bytes >= 1024L * 1024 -> java.math.BigDecimal(bytes).divide(java.math.BigDecimal(1024 * 1024), 1, java.math.RoundingMode.HALF_UP).toPlainString().replace('.', ',') + " MB"
    bytes >= 1024 -> "${(bytes + 512) / 1024} KB"
    else -> "$bytes byte"
}
