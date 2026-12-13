package com.inofarm.jogja.feature.history

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.farmToneColors
import com.inofarm.jogja.core.design.farmCardShadow
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.contracts.OperationalKind
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.activities.domain.ActivityType
import com.inofarm.jogja.feature.assets.AssetDraft
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.expenses.FinancialDraft
import com.inofarm.jogja.feature.expenses.moneyLabel
import com.inofarm.jogja.feature.label
import com.inofarm.jogja.feature.recorderId
import com.inofarm.jogja.feature.timeLabel
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

/**
 * The record types as one cream segmented control with a coloured dot each (mockup Riwayat), then the money records
 * that live in Keuangan as soft pills. Tags are history-chip-*.
 */
@Composable
internal fun CanopyTypeChips(selected: String, onSelect: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        Row(Modifier.fillMaxWidth().farmCardShadow(RoundedCornerShape(16.dp)).background(colors.surface, RoundedCornerShape(16.dp)).padding(4.dp)
            .selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            // Revisi 11 Des 2026: "Biaya GH" is the VC history per greenhouse; widths follow the label length.
            listOf(Triple("activity", "Kegiatan", FarmTone.Info), Triple("measurement", "Pengukuran", FarmTone.Info),
                Triple("harvest", "Panen", FarmTone.Good), Triple("vc", "Biaya GH", FarmTone.Amber)).forEach { (id, label, tone) ->
                val on = selected == id
                val container by androidx.compose.animation.animateColorAsState(if (on) colors.primary else androidx.compose.ui.graphics.Color.Transparent,
                    androidx.compose.animation.core.tween(com.inofarm.jogja.core.design.FarmMotion.State), label = "Chip riwayat")
                val content by androidx.compose.animation.animateColorAsState(if (on) colors.onPrimary else colors.onSurface,
                    androidx.compose.animation.core.tween(com.inofarm.jogja.core.design.FarmMotion.State), label = "Teks chip riwayat")
                Row(Modifier.weight(label.length + 4f).heightIn(min = FarmSpace.Touch).clip(RoundedCornerShape(12.dp)).background(container)
                    .selectable(on, role = Role.Tab) { onSelect(id) }.testTag("history-chip-$id").padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Box(Modifier.size(8.dp).background(if (on) com.inofarm.jogja.core.design.FarmColors.Sage else farmToneColors(tone).second, RoundedCornerShape(4.dp)))
                    Spacer(Modifier.width(6.dp))
                    Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = content, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Di Keuangan", style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = colors.onSurfaceVariant)
            listOf("expense" to "Biaya", "sale" to "Penjualan", "asset" to "Aset").forEach { (id, label) ->
                Row(Modifier.heightIn(min = FarmSpace.Touch).testTag("history-chip-$id")
                    .semantics { contentDescription = "$label, buka di Keuangan" }
                    .clickable(role = Role.Button) { onSelect(id) }, verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.height(32.dp).background(colors.surfaceVariant, RoundedCornerShape(16.dp)).padding(start = 12.dp, end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(label, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp), color = colors.onSurface, fontWeight = FontWeight.SemiBold)
                        Box(Modifier.size(16.dp)) {
                            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides colors.onSurfaceVariant) {
                                FarmControlIcon(FarmIcon.ChevronRight, null)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.clip10(): Modifier = this.then(Modifier.clip(RoundedCornerShape(10.dp)))

@Composable
internal fun CanopyDayHeader(label: String) {
    Text(label, Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(start = FarmSpace.Tiny, top = 14.dp, bottom = FarmSpace.Small)
        .semantics { heading() },
        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun recordInstant(data: org.json.JSONObject): OffsetDateTime? =
    listOf("occurred_at", "paid_at", "created_at").firstNotNullOfOrNull { key ->
        data.optString(key).takeUnless { data.isNull(key) || it.isBlank() }
    }?.let { runCatching { OffsetDateTime.parse(it) }.getOrNull() }

/** Day heading for a record: "Hari ini · Kamis, 12 Nov 2026", "Kemarin · ..." or the date alone; null when the time is unknown. */
internal fun dayHeading(record: LocalRecord, today: LocalDate): String {
    val day = recordInstant(record.body)?.atZoneSameInstant(ActivityDraft.WIB)?.toLocalDate()
        ?: return if (record.syncState == SyncState.LOCAL || record.syncState == SyncState.QUEUED) "Draf dan belum terkirim" else "Waktu belum tersedia"
    return when (day) {
        today -> "Hari ini · ${dateLabel(day)}"
        today.minusDays(1) -> "Kemarin · ${dateLabel(day)}"
        else -> dateLabel(day)
    }
}

/** The tile of a record in its kind's colour (mockup 29 Nov 2026). */
private fun tileFor(kind: OperationalKind, activityType: String?): Pair<FarmIcon, FarmTone> = when (kind) {
    OperationalKind.ACTIVITY -> if (activityType == ActivityType.MEASUREMENT.wire) FarmIcon.Droplet to FarmTone.Info else FarmIcon.Schedule to FarmTone.Info
    OperationalKind.HARVEST -> FarmIcon.Basket to FarmTone.Good
    OperationalKind.EXPENSE -> FarmIcon.Wallet to FarmTone.Neutral
    OperationalKind.SALE -> FarmIcon.TrendUp to FarmTone.Sales
    else -> FarmIcon.Report to FarmTone.Neutral
}

/** A record as one row of a day card. [ownAccount] hides the worker check chip on the manager's own records. */
@Composable
internal fun CanopyRecordRow(
    record: LocalRecord, kind: OperationalKind, context: CultivationUiState, ownAccount: String?, checks: Map<String, String>,
    first: Boolean, last: Boolean, onOpen: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val data = record.body
    val local = data.optJSONObject("_local_form")
    val facts = local ?: data
    val type = data.optString("activity_type")
    val moment = data.optJSONObject("observations")?.optString("measurement_moment").orEmpty()
    val title = if (kind == OperationalKind.ACTIVITY) {
        // Two readings of one entry used to show as two identical "Pengukuran manual" rows (QA 28 Nov 2026).
        when {
            type == "measurement" && moment == "before_injection" -> "Pengukuran sebelum inject"
            type == "measurement" && moment == "after_injection" -> "Pengukuran sesudah inject"
            else -> ActivityType.entries.find { it.wire == type }?.label ?: "Draf kegiatan"
        }
    } else if (kind == OperationalKind.ASSET) facts.optString("name").ifBlank { "Aset" }
    else kind.label.replaceFirstChar { it.uppercaseChar() }
    val instant = recordInstant(data)
    val clock = instant?.atZoneSameInstant(ActivityDraft.WIB)?.format(DateTimeFormatter.ofPattern("HH.mm"))
    val greenhouse = data.optString("greenhouse_name").takeUnless { data.isNull("greenhouse_name") || it.isBlank() }
        ?: context.greenhouses.find { it.optString("id") == record.greenhouseId }?.optString("name")
    val groupId = local?.optString("group_id") ?: data.optString("planting_group_id")
    val group = context.groups.find { it.optString("id") == groupId }?.optString("name")
    val recorder = data.optString("recorded_by_name").takeUnless { data.isNull("recorded_by_name") || it.isBlank() }
    // A reading shows its values; other rows show their note.
    val reading = if (kind == OperationalKind.ACTIVITY && type == "measurement") listOfNotNull(
        data.optString("manual_ec").takeUnless { data.isNull("manual_ec") || it.isBlank() }?.let { "EC ${FarmFormat.number(it)}" },
        data.optString("manual_ppm").takeUnless { data.isNull("manual_ppm") || it.isBlank() }?.let { "PPM ${FarmFormat.input(it)}" },
        data.optString("manual_ph").takeUnless { data.isNull("manual_ph") || it.isBlank() }?.let { "pH ${FarmFormat.number(it, 1)}" },
    ).joinToString(" · ").ifBlank { null } else null
    val notes = reading ?: listOf("notes", "allocation_basis").firstNotNullOfOrNull { key ->
        data.optString(key).takeUnless { data.isNull(key) || it.isBlank() }
    }
    val amountKey = when (kind) { OperationalKind.SALE -> "total_amount"; OperationalKind.ASSET -> "cost"; else -> "amount" }
    val rawAmount = facts.optString(amountKey).takeUnless { facts.isNull(amountKey) || it.isBlank() }
    val amountText = if (kind.financial && rawAmount != null) {
        val shown = if (local == null) rawAmount else runCatching {
            when (kind) {
                OperationalKind.ASSET, OperationalKind.DEPRECIATION -> AssetDraft.money(rawAmount)
                else -> FinancialDraft.money(rawAmount)
            }.toPlainString()
        }.getOrNull()
        shown?.let { moneyLabel(it) }
    } else null
    val unpaid = kind == OperationalKind.SALE && (data.optString("payment_status") == "unpaid" || local?.optBoolean("paid", true) == false)
    val signed = when (kind) {
        OperationalKind.EXPENSE -> amountText?.let { "−$it" }
        OperationalKind.SALE -> amountText?.let { if (unpaid) "Belum lunas · $it" else "+$it" }
        else -> amountText
    }
    val spoken = when (kind) {
        OperationalKind.EXPENSE -> amountText?.let { "Pembayaran $it" }
        OperationalKind.SALE -> amountText?.let { if (unpaid) "Penjualan belum lunas $it" else "Penjualan lunas $it" }
        else -> amountText
    }
    val grades = if (kind == OperationalKind.HARVEST) facts.optJSONArray("items")?.let { arr ->
        List(minOf(arr.length(), 2)) { index ->
            val line = arr.optJSONObject(index)
            val name = line?.optString("grade_name").orEmpty().ifBlank {
                context.grades.find { it.optString("id") == line?.optString("grade_id") }?.optString("name") ?: "Grade belum tersedia"
            }
            val count = line?.optString("fruit_count")?.takeUnless { line.isNull("fruit_count") || it.isBlank() }
            val weight = line?.optString("weight_kg")?.takeUnless { line.isNull("weight_kg") || it.isBlank() }
                ?.let { it.toBigDecimalOrNull()?.stripTrailingZeros()?.toPlainString()?.replace('.', ',') ?: it }
            "$name · ${count?.let { "$it buah" } ?: "Jumlah belum diisi"} · ${weight?.let { "$it kg" } ?: "Bobot belum diisi"}"
        }
    }.orEmpty() else emptyList()
    val cancelled = data.optString("record_state") == "cancelled"
    val skipped = kind == OperationalKind.ACTIVITY && (local?.optBoolean("skipped") ?: (data.optString("work_state") == "skipped"))
    val checkDecision = if (record.syncState == SyncState.ACCEPTED && kind in setOf(OperationalKind.ACTIVITY, OperationalKind.HARVEST) &&
        data.optString("recorded_by_role") == "worker")
        record.serverVersion?.let { checks["${record.id}#$it"] ?: "pending" } else null
    val (chipText, chipTone) = when {
        cancelled -> "Dibatalkan" to FarmTone.Muted
        checkDecision == "valid" -> "Sesuai" to FarmTone.Good
        checkDecision == "invalid" -> "Perlu diperbaiki" to FarmTone.Error
        checkDecision != null -> "Belum dicek" to FarmTone.Amber
        record.syncState == SyncState.ACCEPTED -> "Terkirim" to FarmTone.Good
        record.syncState == SyncState.LOCAL -> "Draf" to FarmTone.Amber
        record.syncState == SyncState.QUEUED -> "Belum terkirim" to FarmTone.Amber
        else -> record.syncState.label() to FarmTone.Error
    }
    val meta = listOfNotNull(greenhouse, group, recorder).joinToString(" · ")
    val summary = listOfNotNull(title, spoken ?: grades.firstOrNull() ?: notes, meta.ifBlank { null }, clock, chipText).joinToString(", ")
    val large = LocalDensity.current.fontScale > 1.3f
    val (icon, tone) = tileFor(kind, type)
    // Mockup Riwayat: a harvest reads "Panen · GH2", its conditions on one line and the total kilograms on the right.
    val harvestLine = if (kind == OperationalKind.HARVEST) facts.optJSONArray("items")?.let { arr ->
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.joinToString(" · ") { line ->
            val name = line.optString("grade_name").ifBlank {
                context.grades.find { it.optString("id") == line.optString("grade_id") }?.optString("name") ?: "Grade"
            }
            val weight = line.optString("weight_kg").takeUnless { line.isNull("weight_kg") || it.isBlank() }?.let { FarmFormat.number(it) + " kg" } ?: "belum diisi"
            val count = line.optString("fruit_count").takeUnless { line.isNull("fruit_count") || it.isBlank() }?.let { " · $it buah" }.orEmpty()
            "$name $weight$count"
        }.ifBlank { null }
    } else null
    val harvestTotal = if (kind == OperationalKind.HARVEST) facts.optJSONArray("items")?.let { arr ->
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("weight_kg")?.toBigDecimalOrNull() }
            .takeIf { it.isNotEmpty() }?.fold(java.math.BigDecimal.ZERO, java.math.BigDecimal::add)
    }?.let { FarmFormat.number(it.toPlainString()) + " kg" } else null
    val heading = if (kind == OperationalKind.HARVEST && greenhouse != null) "$title · $greenhouse" else title
    val line = harvestLine ?: notes
    val metaLine = listOfNotNull(if (kind == OperationalKind.HARVEST) group else greenhouse?.let { g -> listOfNotNull(g, group).joinToString(" · ") },
        recorder, clock).joinToString(" · ")
    val figure = signed ?: harvestTotal
    val struck = if (cancelled) androidx.compose.ui.text.style.TextDecoration.LineThrough else null
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen)
        .testTag("finance-record-${record.id}").semantics(mergeDescendants = true) { contentDescription = summary }) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = FarmSpace.Large, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium), verticalAlignment = Alignment.CenterVertically) {
            FarmIconTile(icon, tone = if (record.syncState == SyncState.LOCAL) FarmTone.Amber else tone)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(heading, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, textDecoration = struck), fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                line?.let { Text(it, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant, maxLines = 2,
                    overflow = TextOverflow.Ellipsis) }
                if (metaLine.isNotBlank()) Text(metaLine, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2)
                if (skipped) Text("Kegiatan dilewati", style = MaterialTheme.typography.labelMedium)
                if (clock == null) Text("Waktu belum tersedia", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                if (large) {
                    figure?.let { Text(it, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, textDecoration = struck), fontWeight = FontWeight.ExtraBold,
                        color = if (cancelled) colors.onSurfaceVariant else colors.onSurface) }
                    FarmStatusChip(chipText, tone = chipTone)
                }
            }
            if (!large) Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // A cancelled amount no longer counts: struck through and dimmed, so it cannot be read as money spent.
                figure?.let { Text(it, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, textDecoration = struck, fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.ExtraBold, color = if (cancelled) colors.onSurfaceVariant else colors.onSurface) }
                FarmStatusChip(chipText, tone = chipTone)
            }
        }
        if (!last) HorizontalDivider(Modifier.padding(start = 72.dp, end = FarmSpace.Large), color = colors.surfaceVariant)
    }
}

/** One row of greenhouse chips for the worker's Riwayat: all greenhouses, then one chip per assigned greenhouse. Tags are history-gh-*. */
@Composable
internal fun WorkerGreenhouseChips(context: CultivationUiState, selected: String?, onSelect: (String?) -> Unit) {
    val greenhouses = context.greenhouses.filter { it.optBoolean("active", true) }
    if (greenhouses.size < 2) return
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        (listOf<String?>(null) + greenhouses.map { it.optString("id") }).forEach { id ->
            val on = selected == id
            val label = if (id == null) "Semua greenhouse" else greenhouses.first { it.optString("id") == id }.optString("name")
            Surface(Modifier.heightIn(min = FarmSpace.Touch).testTag("history-gh-${id ?: "all"}").selectable(on, role = Role.RadioButton) { onSelect(id) },
                shape = FarmShape.Control, color = if (on) colors.primary else colors.surface,
                contentColor = if (on) colors.onPrimary else colors.onSurface, border = if (on) null else BorderStroke(1.dp, colors.outline)) {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                    Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
                }
            }
        }
    }
}


/**
 * The sections of one Catat kegiatan entry (same entry_batch_id) as one card (QA 28 Nov 2026: one entry showed as
 * four or five loose rows). The card opens to its sections, each still opened and cancelled on its own; pengelola
 * can also cancel the whole entry at once.
 */
@Composable
internal fun CanopyEntryGroup(
    records: List<LocalRecord>, context: CultivationUiState, ownAccount: String?, checks: Map<String, String>,
    first: Boolean, last: Boolean, canCancel: Boolean, busy: Boolean, onOpen: (LocalRecord) -> Unit,
    /** Manager (revisi pengguna 11 Des 2026): the row opens the whole entry as one page instead of listing its parts. */
    onOpenEntry: (() -> Unit)? = null, onCancelAll: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var open by androidx.compose.runtime.saveable.rememberSaveable(records.first().body.optString("entry_batch_id")) { androidx.compose.runtime.mutableStateOf(false) }
    var confirm by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val head = records.first().body
    val parts = records.map { r ->
        val t = r.body.optString("activity_type")
        when (t) { "measurement" -> "ukur"; "nutrition" -> "nutrisi"; "spray" -> "semprot"; "stage" -> "stadia"; else -> "catatan" }
    }.distinct().joinToString(", ")
    val active = records.filter { it.syncState == SyncState.ACCEPTED && it.body.optString("record_state") != "cancelled" }
    val cancelled = records.count { it.body.optString("record_state") == "cancelled" }
    val status = when {
        cancelled == records.size -> "Dibatalkan" to FarmTone.Muted
        cancelled > 0 -> "$cancelled dari ${records.size} dibatalkan" to FarmTone.Amber
        records.any { it.syncState != SyncState.ACCEPTED } -> "Belum terkirim" to FarmTone.Amber
        else -> "Terkirim" to FarmTone.Muted
    }
    val clock = recordInstant(head)?.atZoneSameInstant(ActivityDraft.WIB)?.format(java.time.format.DateTimeFormatter.ofPattern("HH.mm"))
    val greenhouse = head.optString("greenhouse_name").takeUnless { head.isNull("greenhouse_name") || it.isBlank() }
        ?: context.greenhouses.find { it.optString("id") == records.first().greenhouseId }?.optString("name")
    val recorder = head.optString("recorded_by_name").takeUnless { head.isNull("recorded_by_name") || it.isBlank() }
    Column(Modifier.fillMaxWidth().testTag("finance-entry-${head.optString("entry_batch_id")}")) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { if (onOpenEntry != null) onOpenEntry() else open = !open }.heightIn(min = 64.dp)
            .padding(horizontal = FarmSpace.Medium, vertical = FarmSpace.Medium)
            .semantics(mergeDescendants = true) { contentDescription = "Isian kegiatan, ${records.size} bagian: $parts, ${status.first}" },
            horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium), verticalAlignment = Alignment.Top) {
            FarmIconTile(FarmIcon.Schedule, tone = FarmTone.Info, size = 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (onOpenEntry != null) "Isian kegiatan" else "Isian kegiatan · ${records.size} bagian", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(parts.replaceFirstChar { it.uppercaseChar() }, style = MaterialTheme.typography.bodyMedium)
                listOfNotNull(greenhouse, recorder).joinToString(" · ").takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                if (onOpenEntry == null) Text(if (open) "Tutup rincian" else "Lihat ${records.size} bagian", style = MaterialTheme.typography.labelLarge, color = colors.primary)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                clock?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant) }
                FarmStatusChip(status.first, tone = status.second)
            }
        }
        if (open && onOpenEntry == null) {
            Column(Modifier.padding(start = FarmSpace.Large)) {
                records.forEachIndexed { i, r ->
                    CanopyRecordRow(r, OperationalKind.ACTIVITY, context, ownAccount, checks, i == 0, i == records.lastIndex) { onOpen(r) }
                }
            }
            if (canCancel && active.isNotEmpty()) OutlinedButton(onClick = { confirm = true }, enabled = !busy, shape = FarmShape.Control,
                modifier = Modifier.padding(horizontal = FarmSpace.Medium, vertical = FarmSpace.Small).fillMaxWidth().heightIn(min = FarmSpace.Touch)
                    .testTag("finance-entry-cancel-all")) { Text(if (active.size == records.size) "Batalkan seluruh isian" else "Batalkan ${active.size} bagian yang masih aktif") }
        }
        if (!last) HorizontalDivider(Modifier.padding(start = 68.dp, end = FarmSpace.Medium), color = colors.outlineVariant)
    }
    if (confirm) {
        var reason by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
        AlertDialog(onDismissRequest = { confirm = false },
            title = { Text("Batalkan seluruh isian?") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                Text("${active.size} bagian ($parts) dibatalkan sekaligus. Catatan tetap ada di riwayat.")
                OutlinedTextField(reason, { reason = it.take(1000) }, label = { Text("Catatan (opsional)") }, modifier = Modifier.fillMaxWidth())
            } },
            confirmButton = { TextButton(onClick = { confirm = false; onCancelAll(reason) }) { Text("Batalkan isian") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Kembali") } })
    }
}

/** Day rows with the sections of one entry gathered together; other records stay single. */
internal fun groupEntries(rows: List<LocalRecord>, kind: OperationalKind): List<List<LocalRecord>> {
    if (kind != OperationalKind.ACTIVITY) return rows.map { listOf(it) }
    val batches = rows.groupBy { it.body.optString("entry_batch_id").takeUnless { id -> it.body.isNull("entry_batch_id") || id.isBlank() } }
    val seen = mutableSetOf<String>()
    return rows.mapNotNull { r ->
        val batch = r.body.optString("entry_batch_id").takeUnless { r.body.isNull("entry_batch_id") || it.isBlank() }
        when {
            batch == null -> listOf(r)
            batch in seen -> null
            else -> { seen += batch; batches.getValue(batch) }
        }
    }
}

/**
 * Riwayat per musim (Fase 4, mockup RiwayatMusim): "Semua musim" then every farm season, newest start first, above the
 * record type chips. Picking one narrows the list to that season's greenhouses and planting groups.
 */
@Composable
internal fun HistorySeasonChips(seasons: List<com.inofarm.jogja.feature.farmseason.FarmSeason>, selected: String?, onSelect: (String?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    // Revisi 11 Des 2026: Riwayat shows running seasons only; closed seasons stay in the database and in Laporan musim.
    val ordered = seasons.filter { it.open }.sortedWith(compareByDescending<com.inofarm.jogja.feature.farmseason.FarmSeason> { it.startDate }.thenBy { it.name })
    if (ordered.size < 2) return
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        (listOf<Pair<String?, String>>(null to "Semua musim berjalan") + ordered.map { it.id to it.name }).forEach { (id, label) ->
            val on = id == selected
            Surface({ if (!on) onSelect(id) }, Modifier.widthIn(max = 240.dp).then(if (on) Modifier else Modifier.farmCardShadow(RoundedCornerShape(16.dp)))
                .heightIn(min = FarmSpace.Touch).semantics { this.selected = on }.testTag("history-season-${id ?: "all"}"),
                shape = RoundedCornerShape(16.dp), color = if (on) colors.primary else colors.surface, contentColor = if (on) colors.onPrimary else colors.onSurface) {
                Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
                    Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }
    }
}
