package com.inofarm.jogja.feature

import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.inofarm.jogja.core.contracts.OperationalKind
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.database.QueuedOperation
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.activities.ActivityUiState
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.recovery.LocalRecoveryActions
import java.time.Instant

internal val SyncState.needsReview: Boolean
    get() = when (this) {
        SyncState.CONFLICT, SyncState.REJECTED, SyncState.AUTH_REQUIRED,
        SyncState.SCOPE_REVOKED, SyncState.EPOCH_REVIEW -> true
        else -> false
    }

@Composable
internal fun RecordStatus(state: SyncState) {
    val colors = MaterialTheme.colorScheme
    val color by animateColorAsState(when {
        state.needsReview -> colors.error
        state == SyncState.ACCEPTED -> colors.primary
        else -> colors.onSurfaceVariant
    }, tween(FarmMotion.State), label = "Status catatan")
    Text(
        state.label(),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.labelLarge,
        color = color
    )
}

private fun QueuedOperation.syncState() = SyncState.entries.find { it.name == state }

@Composable
internal fun QueueScreen(
    activity: ActivityUiState,
    context: CultivationUiState,
    expired: Boolean,
    reviewOperation: String?,
    reviewError: String?,
    opening: Boolean,
    onReload: () -> Unit,
    onReview: (QueuedOperation) -> Unit,
    canReview: (QueuedOperation) -> Boolean,
    focusOperation: String? = null,
    onVerification: (() -> Unit)? = null,
    onSendNow: (() -> Unit)? = null,
    title: String = "Belum terkirim",
    worker: Boolean = false,
    onClose: (() -> Unit)? = null,
) {
    val recovery = LocalRecoveryActions.current
    // Workers only see what still needs sending or checking; sent records are in Riwayat.
    val queue = if (worker) activity.queue.filter {
        it.state != SyncState.ACCEPTED.name && it.state != "SUPERSEDED" || recovery?.canReview?.invoke(it) == true
    } else activity.queue
    val displayOrder = remember(queue, focusOperation) {
        queue.sortedWith(compareBy({ it.id != focusOperation }, { it.syncState()?.needsReview != true }))
    }
    FarmMenuList(Modifier.testTag("finance-queue-list")) {
        item("queue-header") {
            val waiting = queue.count { it.state == SyncState.QUEUED.name }
            // Mockup Belum terkirim: an amber tile, the title 20/700 and "Tersimpan aman di perangkat ini" under it.
            Column(Modifier.fillMaxWidth().then(if (worker) Modifier.padding(top = 12.dp) else Modifier),
                verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (worker) BotanicalMedal(BotanicalIcon.Send, botanical.honey, botanical.onHoney)
                else FarmIconTile(FarmIcon.Upload, tone = FarmTone.Amber)
                Column(Modifier.weight(1f)) {
                    Text(title, Modifier.semantics { heading() },
                        style = if (worker) BotanicalType.sheetTitle else MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp),
                        fontWeight = if (worker) null else FontWeight.Bold)
                    if (!worker || waiting > 0) Text(if (worker) "$waiting catatan menunggu dikirim"
                        else if (waiting > 0) "$waiting catatan tersimpan aman di perangkat ini" else "Tersimpan aman di perangkat ini",
                        style = if (worker) BotanicalType.note else MaterialTheme.typography.bodySmall,
                        color = if (worker) botanical.muted else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                onClose?.let { dismiss ->
                    IconButton(dismiss, Modifier.testTag("worker-queue-close").semantics { contentDescription = "Tutup" }) {
                        BotanicalIcon.Close.Draw(20)
                    }
                }
            }
            run {
                if (onVerification != null) TextButton(onClick = onVerification, modifier = Modifier.heightIn(min = FarmSpace.Touch)) {
                    Text("Kembali ke cek catatan")
                }
                if (worker && onSendNow != null) BotanicalButton("Kirim sekarang", "queue-send-now", modifier = Modifier.fillMaxWidth(),
                    icon = BotanicalIcon.Send, click = onSendNow)
                else if (onSendNow != null) Button(onClick = onSendNow, shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("queue-send-now")) {
                    FarmControlIcon(FarmIcon.Sync, null)
                    Spacer(Modifier.width(FarmSpace.Small))
                    Text("Kirim sekarang", fontWeight = FontWeight.Bold)
                }
                if (activity.queueLoaded && activity.queueLoadError == null && queue.isNotEmpty()) {
                    val counts = listOf(
                        queue.count { it.syncState()?.needsReview == true } to "Perlu dicek",
                        queue.count { it.state == SyncState.QUEUED.name } to "Menunggu",
                        (if (worker) 0 else queue.count { it.state == SyncState.ACCEPTED.name }) to "Terkirim"
                    ).filter { it.first > 0 }
                    // The counts as toned chips: rejected red, waiting amber, sent sage.
                    if (counts.isNotEmpty() && !worker) FlowRow(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small),
                        verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                        counts.forEach { (count, label) ->
                            FarmStatusChip("$count ${label.lowercase()}", tone = when (label) { "Perlu dicek" -> FarmTone.Error; "Menunggu" -> FarmTone.Amber; else -> FarmTone.Good })
                        }
                    }
                    if (queue.size == 1000) Text("Menampilkan 1.000 catatan terbaru.",
                        style = if (worker) BotanicalType.note else MaterialTheme.typography.bodySmall)
                }
            }
            }
        }
        if (expired) item("queue-session") { ExpiredSessionNotice() }
        else if (context.message != null || context.lastSyncedAt != null) item("queue-sync") {
            // Mockup: the connection state as one amber note.
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // Amber only when something is wrong (no signal, a failed send); a plain update reads teal.
                context.message?.takeUnless { worker && it == "Semua sudah terbaru." }?.let { message ->
                    val trouble = listOf("belum", "tidak", "gagal", "sinyal", "offline", "koneksi").any { message.lowercase().contains(it) }
                    if (worker) BotanicalBanner(message, if (trouble) BannerTone.Warn else BannerTone.Info,
                        Modifier.testTag("finance-sync-message"))
                    else FarmInfoNote(message, Modifier.testTag("finance-sync-message"), tone = if (trouble) FarmTone.Amber else FarmTone.Info)
                }
                context.lastSyncedAt?.let {
                    Text("Diperbarui ${timeLabel(Instant.ofEpochMilli(it).toString())}", Modifier.padding(start = 4.dp),
                        style = if (worker) BotanicalType.note else MaterialTheme.typography.bodySmall,
                        color = if (worker) botanical.muted else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        when {
            activity.queueLoadError != null -> item("queue-error") {
                if (worker) FarmEmptyState(FarmIcon.Upload, "Daftar belum bisa dimuat", activity.queueLoadError,
                    tone = FarmTone.Error, action = "Coba lagi" to onReload)
                else FarmPanel(title = "Daftar belum bisa dimuat") {
                    Text(activity.queueLoadError)
                    OutlinedButton(onClick = onReload, shape = FarmShape.Control,
                        modifier = Modifier.heightIn(min = FarmSpace.Touch)) { Text("Coba lagi") }
                }
            }
            !activity.queueLoaded -> item("queue-loading") {
                if (worker) FarmSkeleton("Memuat catatan…", tag = "worker-queue-loading") { SkeletonRows(3, 64.dp) }
                else FarmPanel {
                    Text("Memuat…")
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            queue.isEmpty() -> item("queue-empty") {
                FarmEmptyState(FarmIcon.Check, "Semua catatan sudah terkirim.", "Catatan yang baru disimpan muncul di sini sampai terkirim.", tone = FarmTone.Good)
            }
        }
        // Each heading is its own keyed row, so sending the first record of a group does not fade its heading with it.
        val groups = if (worker && queue.isNotEmpty())
            displayOrder.groupBy<_, Boolean?> { it.syncState()?.needsReview == true } else mapOf<Boolean?, _>(null to displayOrder)
        groups.forEach { (needsReview, operations) ->
            if (needsReview != null) item("queue-heading-$needsReview") {
                FarmSectionHeading(if (needsReview) "Perlu ditangani" else "Menunggu dikirim", Modifier.animateItem())
            }
            items(operations, key = { it.id }) { operation ->
                // Rows fade and slide into place when the list changes, instead of jumping.
                Column(Modifier.animateItem()) {
                    QueueRecord(operation, opening, reviewError.takeIf { reviewOperation == operation.id },
                        if (canReview(operation)) ({ onReview(operation) }) else null, operation.id == focusOperation, worker, context)
                }
            }
        }
        if (worker && activity.queueLoaded && queue.isNotEmpty() &&
            context.message?.contains("terkirim otomatis", ignoreCase = true) != true
        ) item("queue-footnote") {
            Text("Catatan dikirim otomatis saat ada internet.", style = BotanicalType.note, color = botanical.muted)
        }
    }
}

@Composable
private fun QueueRecord(operation: QueuedOperation, opening: Boolean, reviewError: String?, onReview: (() -> Unit)?, initiallyExpanded: Boolean, worker: Boolean, context: CultivationUiState) {
    val kind = operation.envelope.optString("entity_type")
    val state = operation.syncState()
    val label = OperationalKind.entries.find { it.wire == kind }?.label ?: when (kind) {
        "activity_review" -> "keputusan cek kegiatan"
        "harvest_review" -> "keputusan cek panen"
        "season_report" -> "evaluasi musim"
        "investment_scenario" -> "skenario investasi"
        "investment_report" -> "evaluasi investasi"
        "activity_attachment", "harvest_attachment", "expense_attachment" -> "lampiran"
        "seasons" -> "musim"
        else -> "catatan"
    }
    val payload = operation.envelope.optJSONObject("payload")
    fun field(key: String) = payload?.optString(key)?.takeUnless { payload.isNull(key) || it.isBlank() }
    val workerTitle = if (worker && kind == OperationalKind.ACTIVITY.wire) {
        com.inofarm.jogja.feature.activities.domain.ActivityType.entries.firstOrNull { it.wire == field("activity_type") }?.label
    } else null
    val group = if (worker) context.groups.find { it.optString("id") == field("planting_group_id") } else null
    val season = if (worker) context.seasons.find { it.optString("id") == (field("season_id") ?: group?.optString("season_id")) } else null
    val house = if (worker) context.greenhouses.find { it.optString("id") == (field("greenhouse_id") ?: season?.optString("greenhouse_id")) } else null
    val workerContext = listOfNotNull(house?.optString("name") ?: field("greenhouse_name"), group?.optString("name") ?: season?.optString("name"))
        .filter(String::isNotBlank).distinct().joinToString(" · ")
    val reading = if (worker) listOfNotNull(field("manual_ec")?.let { "EC ${it.replace('.', ',')} mS/cm" },
        field("manual_ppm")?.let { "PPM ${it.replace('.', ',')} ppm" }).joinToString(" · ") else ""
    val time = listOf("occurred_at", "paid_at").firstNotNullOfOrNull { key ->
        payload?.optString(key)?.takeUnless { payload.isNull(key) || it.isBlank() }
    }
    val recovery = LocalRecoveryActions.current
    val reviewReceipt = recovery?.canReview?.invoke(operation) == true
    var expanded by rememberSaveable(operation.id) { mutableStateOf(initiallyExpanded) }
    // Mockup Belum terkirim: the kind's tile, what it is and when, its state as a chip on the right.
    val (tileIcon, tileTone) = when (kind) {
        OperationalKind.HARVEST.wire -> FarmIcon.Basket to FarmTone.Good
        OperationalKind.SALE.wire -> FarmIcon.TrendUp to FarmTone.Sales
        OperationalKind.ACTIVITY.wire -> FarmIcon.Schedule to FarmTone.Info
        else -> FarmIcon.Payment to FarmTone.Neutral
    }
    val chip = when {
        state == SyncState.ACCEPTED && reviewReceipt -> "Perlu dicek" to FarmTone.Error
        state == SyncState.QUEUED -> (if (worker) "Belum terkirim" else "Menunggu") to FarmTone.Amber
        state == SyncState.ACCEPTED -> "Terkirim" to FarmTone.Good
        state?.needsReview == true -> state.label() to FarmTone.Error
        state != null -> state.label() to FarmTone.Neutral
        else -> (if (operation.state == "SUPERSEDED") "Sudah diganti" else "Perlu dicek") to FarmTone.Neutral
    }
    FarmRecordCard(Modifier.animateContentSize(tween(FarmMotion.State))) {
        val stackStatus = worker
        val status: @Composable () -> Unit = {
            Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                if (worker) Text(chip.first, style = BotanicalType.action,
                    color = if (chip.second == FarmTone.Error) botanical.error else botanical.muted)
                else FarmStatusChip(chip.first, tone = chip.second)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (worker) {
                val glyph = when {
                    kind == OperationalKind.HARVEST.wire -> BotanicalIcon.Harvest
                    reading.isNotBlank() -> BotanicalIcon.Drop
                    else -> BotanicalIcon.Activity
                }
                BotanicalMedal(glyph, if (glyph == BotanicalIcon.Drop) botanical.sky else if (glyph == BotanicalIcon.Harvest) botanical.honey else botanical.sage,
                    if (glyph == BotanicalIcon.Drop) botanical.onSky else if (glyph == BotanicalIcon.Harvest) botanical.onHoney else botanical.ink)
            } else FarmIconTile(tileIcon, tone = tileTone, size = 36.dp, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text((workerTitle ?: label).replaceFirstChar { it.uppercaseChar() },
                    style = if (worker) BotanicalType.cardTitle else MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp),
                    fontWeight = FontWeight.Bold)
                if (workerContext.isNotBlank()) Text(workerContext, style = BotanicalType.note, color = botanical.muted)
                if (reading.isNotBlank()) Text(reading, style = BotanicalType.note, color = botanical.muted)
                if (worker && reading.isBlank()) field("notes")?.let {
                    Text(it, style = BotanicalType.note, color = botanical.muted, maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                time?.let { Text(timeLabel(it), style = if (worker) BotanicalType.hint else MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = if (worker) botanical.muted else MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (!stackStatus) status()
        }
        if (stackStatus) status()
        if (state == SyncState.ACCEPTED && reviewReceipt) Text("Catatan sebelum data dipulihkan",
            style = if (worker) BotanicalType.note else MaterialTheme.typography.labelMedium)
        operation.error?.let { ErrorReasons(it) }
        reviewError?.let { Notice(it,true) }
        when (state) {
            SyncState.AUTH_REQUIRED -> Text("Masuk lagi untuk melanjutkan pengiriman.")
            SyncState.SCOPE_REVOKED -> Text("Greenhouse ini tidak lagi tersedia untuk akun Anda. Catatan tetap tersimpan.")
            SyncState.EPOCH_REVIEW -> Text("Catatan kebun baru dipulihkan dari cadangan. Beberapa catatan perlu dicek sebelum dikirim.")
            else -> Unit
        }
        if (reviewReceipt) OutlinedButton(
            onClick = { recovery.review(operation) }, shape = FarmShape.Control,
            modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("recovery-review-${operation.id}")
        ) { Text("Cek catatan ini") }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small),
            verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
            if (onReview != null) FilledTonalButton(
                onClick = onReview, enabled = !opening, shape = FarmShape.Control,
                modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("finance-review-${operation.id}")
            ) { Text("Buka catatan") }
            if (!worker) TextButton(
                onClick = { expanded = !expanded }, shape = FarmShape.Control,
                modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("queue-operation-${operation.id}")
            ) { Text(if (expanded) "Tutup rincian" else "Rincian") }
        }
        if (expanded && !worker) {
            HorizontalDivider()
            if (kind in setOf("activity_review", "harvest_review") && payload != null) {
                val parent = if (kind == "harvest_review") "panen" else "kegiatan"
                FarmFact("Revisi $parent", payload.optLong("${kind.removeSuffix("_review")}_version").toString())
                FarmFact("Keputusan", if (payload.optString("decision") == "valid") "Sesuai" else "Perlu diperbaiki")
                payload.optString("reason").takeUnless { payload.isNull("reason") || it.isBlank() }?.let { FarmFact("Alasan", it) }
            } else if (state == SyncState.ACCEPTED) Text("Catatan sudah terkirim. Buka catatan untuk melihat hasil pembandingan dengan acuan.")
        }
    }
}
