package com.inofarm.jogja.feature.history

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.contracts.OperationalKind
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.activities.domain.ActivityType
import com.inofarm.jogja.feature.activities.domain.NutrientText
import com.inofarm.jogja.feature.activities.materialName
import com.inofarm.jogja.feature.activities.unitName
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.harvest.kgText
import com.inofarm.jogja.feature.harvest.plantingLabel
import com.inofarm.jogja.feature.sales.BuyerTypes
import com.inofarm.jogja.feature.sales.SaleDraft
import com.inofarm.jogja.feature.sales.SaleFormModel
import org.json.JSONObject
import java.math.BigDecimal
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal enum class RowTone { Plain, Good, Info, Warn, Bad }
internal enum class RowMark { Activity, Measurement, Harvest, Sale, Expense, Asset }

/** One line of Riwayat and of a greenhouse's Kegiatan tab, already worded. */
internal class RecordLine(val id: String, val title: String, val detail: String, val house: String?, val recorder: String?, val at: ZonedDateTime?,
    val status: String, val tone: RowTone, val mark: RowMark, val amount: String? = null, val cancelled: Boolean = false, val batch: String? = null) {
    val clock: String get() = at?.format(DateTimeFormatter.ofPattern("HH.mm")) ?: "waktu belum ada"
    /** "GH1 · 16.45 · Pengelola", under a day heading. */
    fun meta() = listOfNotNull(house, clock, recorder).joinToString(" · ")
    /** "11 Des 16.45". */
    fun moment() = listOfNotNull(at?.format(DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("id-ID"))), clock).joinToString(" ")
    /** "11 Des 16.45 · Pengelola", where the greenhouse is already known. */
    fun dated() = listOfNotNull(listOfNotNull(at?.format(DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("id-ID"))), clock).joinToString(" "), recorder).joinToString(" · ")
}

private fun JSONObject.filled(key: String) = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
private fun JSONObject.moment(): ZonedDateTime? = listOf("occurred_at", "paid_at", "created_at").firstNotNullOfOrNull { filled(it) }
    ?.let { runCatching { OffsetDateTime.parse(it).atZoneSameInstant(ActivityDraft.WIB) }.getOrNull() }
private fun List<LocalRecord>.cancelled() = all { it.body.optString("record_state") == "cancelled" }

/** The transport and check state in one word: a worker's record shows the manager's decision, others whether it arrived. */
internal fun recordStatus(records: List<LocalRecord>, checks: Map<String, String>): Pair<String, RowTone> {
    if (records.cancelled()) return "Dibatalkan" to RowTone.Plain
    val live = records.filter { it.body.optString("record_state") != "cancelled" }
    if (live.any { it.syncState in setOf(SyncState.REJECTED, SyncState.CONFLICT, SyncState.SCOPE_REVOKED, SyncState.EPOCH_REVIEW) }) return "Perlu dicek" to RowTone.Bad
    if (live.any { it.syncState == SyncState.LOCAL }) return "Draf" to RowTone.Warn
    if (live.any { it.syncState != SyncState.ACCEPTED }) return "Belum terkirim" to RowTone.Warn
    if (live.any { it.body.optString("recorded_by_role") == "worker" }) {
        val decisions = live.map { checks["${it.id}#${it.serverVersion}"] }
        return if ("invalid" in decisions) "Perlu diperbaiki" to RowTone.Bad else if (decisions.any { it == null }) "Belum dicek" to RowTone.Info else "Sesuai" to RowTone.Good
    }
    return "Terkirim" to RowTone.Plain
}

private fun house(records: List<LocalRecord>, context: CultivationUiState) = records.first().let { r ->
    r.body.filled("greenhouse_name") ?: context.greenhouses.find { it.optString("id") == r.greenhouseId }?.optString("name") }

private fun parse(record: LocalRecord) = runCatching { ActivityDraft.from(record.id, record.greenhouseId, record.body, record.serverVersion) }.getOrNull()

/** "AB Mix 2 Liter, Kalsium 200 gram", "Abamektin 1 mL", the stage or the note of one activity part. */
internal fun activityText(record: LocalRecord, context: CultivationUiState): String {
    val draft = parse(record) ?: return record.body.filled("notes") ?: "Isian belum lengkap"
    if (draft.skipped) return "Dilewati" + draft.skippedReason.ifBlank { null }?.let { ": $it" }.orEmpty()
    return when (draft.type) {
        ActivityType.NUTRITION, ActivityType.SPRAY -> draft.materials.joinToString(", ") { row ->
            NutrientText.write(context.materialName(row.materialId) ?: row.name.ifBlank { "Bahan" }, row.quantity, row.unitName.ifBlank { context.unitName(row.unitId).orEmpty() }) }
        ActivityType.STAGE -> draft.stage
        ActivityType.MEASUREMENT -> readingText(listOf(draft))
        else -> draft.notes
    }.ifBlank { draft.notes.ifBlank { "Tanpa keterangan" } }
}

private fun ec(draft: ActivityDraft) = measureText(draft.ec)
private fun readingText(rows: List<ActivityDraft>): String {
    val before = rows.firstOrNull { it.measurementMoment == "before_injection" }
    val after = rows.firstOrNull { it.measurementMoment == "after_injection" }
    val moment = when {
        before != null && after != null -> "Sebelum ${ec(before)}, sesudah inject ${ec(after)}"
        after != null -> "Sesudah inject"
        before != null -> "Sebelum inject"
        else -> null
    }
    val last = after ?: before ?: rows.first()
    return listOfNotNull(moment, if (last.ppm.isBlank()) "PPM tidak diisi" else "PPM ${measureText(last.ppm)}").joinToString(" · ")
}

private val PartWords = mapOf("measurement" to "ukur", "nutrition" to "nutrisi", "spray" to "semprot", "stage" to "stadia")
private fun partTitle(type: String) = when (type) { "nutrition" -> "Nutrisi"; "spray" -> "Penyemprotan"; "stage" -> "Stadia"; "measurement" -> "Pengukuran"; else -> "Catatan" }

/** [records] are the parts of one Catat kegiatan entry, or one older record. */
internal fun activityLine(records: List<LocalRecord>, context: CultivationUiState, checks: Map<String, String>, measurementOnly: Boolean): RecordLine {
    val rows = if (measurementOnly) records.filter { it.body.optString("activity_type") == "measurement" }.ifEmpty { records } else records
    val head = rows.first().body
    val gh = house(rows, context)
    val types = rows.map { it.body.optString("activity_type") }.distinct()
    val (status, tone) = recordStatus(rows, checks)
    val readings = rows.filter { it.body.optString("activity_type") == "measurement" }.mapNotNull(::parse)
    val measured = types == listOf("measurement") && readings.isNotEmpty()
    val last = readings.firstOrNull { it.measurementMoment == "after_injection" } ?: readings.firstOrNull()
    return RecordLine(rows.first().id, title = when {
        measured -> "EC ${ec(last!!)} mS/cm"
        types.size == 1 -> partTitle(types.single())
        else -> "Kegiatan ${gh.orEmpty()}".trim()
    }, detail = if (measured) readingText(readings) else if (types.size == 1) activityText(rows.first(), context)
        else types.joinToString(", ") { PartWords[it] ?: "catatan" }.replaceFirstChar(Char::uppercaseChar),
        house = gh, recorder = head.filled("recorded_by_name"), at = head.moment(), status = status, tone = tone,
        mark = if (measured) RowMark.Measurement else RowMark.Activity, cancelled = rows.cancelled(),
        batch = head.filled("entry_batch_id"))
}

internal fun harvestLine(record: LocalRecord, context: CultivationUiState, checks: Map<String, String>): RecordLine {
    val facts = record.body.optJSONObject("_local_form") ?: record.body
    val items = facts.optJSONArray("items")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty()
    fun weight(row: JSONObject) = row.optString("weight_kg").replace(',', '.').toBigDecimalOrNull() ?: BigDecimal.ZERO
    val total = items.fold(BigDecimal.ZERO) { sum, row -> sum + weight(row) }
    val variety = plantingLabel(context, record.body.filled("planting_group_id") ?: facts.optString("group_id"))
    val (status, tone) = recordStatus(listOf(record), checks)
    val detail = items.filter { weight(it).signum() > 0 }.joinToString(" · ") { row ->
        val label = when (row.optString("quality")) { "saleable" -> "Layak"; "defective" -> "Cacat"; else -> row.filled("grade_name") ?: "Belum dinilai" }
        "$label ${weight(row).kgText()}" }
    return RecordLine(record.id, "Panen ${variety ?: house(listOf(record), context).orEmpty()} ${total.kgText()}", detail.ifBlank { "Berat belum diisi" }, house(listOf(record), context),
        record.body.filled("recorded_by_name"), record.body.moment(), status, tone, RowMark.Harvest, cancelled = listOf(record).cancelled())
}

internal fun workerRecordLine(record: LocalRecord, kind: OperationalKind, context: CultivationUiState,
    checks: Map<String, String>, mine: Boolean): RecordLine {
    val line = if (kind == OperationalKind.HARVEST) harvestLine(record, context, checks)
        else activityLine(listOf(record), context, checks, measurementOnly = false)
    val facts = record.body.optJSONObject("_local_form") ?: record.body
    val skipped = facts.optBoolean("skipped") || record.body.optString("work_state") == "skipped"
    val (status, tone) = when {
        line.cancelled -> "Dibatalkan" to RowTone.Plain
        record.syncState == SyncState.LOCAL -> "Draf" to RowTone.Plain
        record.syncState == SyncState.QUEUED -> "Belum terkirim" to RowTone.Warn
        record.syncState == SyncState.REJECTED -> "Ditolak" to RowTone.Bad
        record.syncState == SyncState.CONFLICT -> "Konflik" to RowTone.Bad
        record.syncState != SyncState.ACCEPTED -> line.status to line.tone
        checks["${record.id}#${record.serverVersion}"] == "invalid" -> "Perlu diperbaiki" to RowTone.Bad
        checks["${record.id}#${record.serverVersion}"] == "valid" -> "Sesuai" to RowTone.Good
        record.body.optString("recorded_by_role") == "manager" -> "Terkirim" to RowTone.Plain
        else -> "Belum dicek" to RowTone.Info
    }
    val title = if (record.syncState == SyncState.LOCAL && kind == OperationalKind.ACTIVITY &&
        record.body.optString("activity_type").isBlank()) "Draf kegiatan" else line.title
    val detail = when {
        skipped -> listOfNotNull("Kegiatan dilewati", facts.filled("skipped_reason")).joinToString(" · ")
        kind == OperationalKind.HARVEST -> {
            val items = facts.optJSONArray("items")
            val fruit = (0 until (items?.length() ?: 0)).mapNotNull { items?.optJSONObject(it)?.filled("fruit_count")?.toLongOrNull() }
            listOfNotNull(line.detail, fruit.takeIf { it.isNotEmpty() }?.let { "${it.sum()} buah" }).joinToString(" · ")
        }
        else -> line.detail
    }
    val mark = if (record.body.optString("activity_type") == "measurement") RowMark.Measurement else line.mark
    return RecordLine(line.id, title, detail, line.house, line.recorder.takeUnless { mine }, line.at,
        status, tone, mark, line.amount, line.cancelled, line.batch)
}

internal fun saleLine(record: LocalRecord, context: CultivationUiState): RecordLine {
    val draft = runCatching { SaleDraft.from(record.id, record.greenhouseId, record.body, record.serverVersion) }.getOrNull()
    val total = record.body.filled("total_amount")?.toBigDecimalOrNull() ?: draft?.let { runCatching { it.preview().total }.getOrNull() }
    val kg = draft?.items.orEmpty().fold(BigDecimal.ZERO) { sum, line -> sum + SaleFormModel.kgOf(line) }
    val due = draft?.paid == false
    val detail = if (draft == null) "Isian belum dapat dibaca" else if (due) listOfNotNull(draft.deposit()?.let { "DP ${FarmFormat.money(it)}" } ?: "Belum dibayar", draft.methodLabel,
        total?.let(draft::balance)?.let { "Sisa ${FarmFormat.money(it)}" }).joinToString(" · ")
        else listOfNotNull("Lunas", draft.methodLabel, kg.kgText()).joinToString(" · ")
    val (status, tone) = recordStatus(listOf(record), emptyMap())
    val paid = if (due) "Belum lunas" to RowTone.Warn else "Lunas" to RowTone.Good
    val shown = if (status == "Terkirim") paid else status to tone
    return RecordLine(record.id, draft?.customer?.trim()?.ifBlank { null } ?: record.body.filled("customer_name")?.trim() ?: draft?.buyerType?.ifBlank { null }?.let(BuyerTypes::label) ?: "Penjualan", detail,
        record.body.optJSONArray("lines")?.let { rows -> (0 until rows.length()).mapNotNull { rows.getJSONObject(it).filled("greenhouse_name") }.distinct().sorted().joinToString(", ").ifBlank { null } }
            ?: house(listOf(record), context), record.body.filled("recorded_by_name"), record.body.moment(), shown.first, shown.second, RowMark.Sale,
        amount = total?.let { FarmFormat.money(it) }, cancelled = listOf(record).cancelled())
}

/** A variable cost payment of one greenhouse: what it was for and the amount. */
internal fun costLine(record: LocalRecord, context: CultivationUiState): RecordLine {
    val form = record.body.optJSONObject("_local_form")
    val name = record.body.filled("cost_line_name") ?: form?.filled("name") ?: "Belanja bahan"
    val amount = (record.body.filled("amount") ?: form?.filled("amount"))?.replace(',', '.')?.toBigDecimalOrNull()
    val (status, tone) = recordStatus(listOf(record), emptyMap())
    return RecordLine(record.id, name, record.body.filled("notes") ?: "Biaya variabel", house(listOf(record), context), record.body.filled("recorded_by_name"),
        record.body.moment(), status, tone, RowMark.Expense, amount = amount?.let { FarmFormat.money(it) }, cancelled = listOf(record).cancelled(), batch = record.body.filled("entry_batch_id"))
}

@Composable
internal fun RowTone.colors(): Pair<Color, Color> = botanical.run { when (this@colors) {
    RowTone.Plain -> variant to muted
    RowTone.Good -> successContainer to success
    RowTone.Info -> sky to onSky
    RowTone.Warn -> honey to onHoney
    RowTone.Bad -> errorContainer to error
} }

@Composable
internal fun RowMark.look(): Triple<Glyph, Color, Color> = botanical.run { when (this@look) {
    RowMark.Activity -> Triple(Glyph.Activity, sage, ink)
    RowMark.Measurement -> Triple(Glyph.Drop, sky, onSky)
    RowMark.Harvest -> Triple(Glyph.Harvest, honey, onHoney)
    RowMark.Sale -> Triple(Glyph.Receipt, honey, onHoney)
    RowMark.Expense -> Triple(Glyph.Expense, terra, onTerra)
    RowMark.Asset -> Triple(Glyph.Asset, sky, onSky)
} }

@Composable
internal fun BotanicalRecordRow(line: RecordLine, meta: String, ledger: Boolean = false, open: () -> Unit) {
    val c = botanical
    val (icon, bg, ink) = line.mark.look()
    val (tagBg, tagInk) = line.tone.colors()
    val large = ledger || LocalDensity.current.fontScale > 1.3f
    val struck = if (line.cancelled) TextDecoration.LineThrough else null
    Row(Modifier.fillMaxWidth().testTag("finance-record-${line.id}").clickable(role = Role.Button, onClick = open).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        if (!ledger || LocalDensity.current.fontScale <= 1.3f) BotanicalMedal(icon, bg, ink)
        Column(Modifier.weight(1f)) {
            Text(line.title, style = Type.action, color = c.ink, textDecoration = struck)
            if (line.detail.isNotEmpty()) Text(line.detail, style = Type.note, color = c.muted)
            if (meta.isNotEmpty()) Text(meta, style = Type.trailTime, color = c.muted)
            if (ledger) {
                line.amount?.let { FitText(it, Type.action.copy(textDecoration = struck), if (line.cancelled) c.muted else c.ink) }
                BotanicalTag(line.status, tagBg, tagInk)
            } else if (large) { line.amount?.let { Text(it, style = Type.action, color = c.ink, textDecoration = struck) }; BotanicalTag(line.status, tagBg, tagInk) }
        }
        if (!large) Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            line.amount?.let { Text(it, style = Type.action.copy(fontFeatureSettings = "tnum"), color = if (line.cancelled) c.muted else c.ink, textDecoration = struck) }
            BotanicalTag(line.status, tagBg, tagInk)
        }
        Glyph.Next.Draw(if (line.amount == null) 18 else 20, c.ink, line = true)
    }
}

/** A card of record rows with hairlines between them. */
@Composable
internal fun RecordCard(lines: List<RecordLine>, meta: (RecordLine) -> String, open: (RecordLine) -> Unit) {
    BotanicalPanel {
        lines.forEachIndexed { index, line ->
            if (index > 0) HorizontalDivider(color = botanical.outline)
            BotanicalRecordRow(line, meta(line)) { open(line) }
        }
    }
}
