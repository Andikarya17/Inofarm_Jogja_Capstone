package com.inofarm.jogja.feature.harvest

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.activities.BotanicalDate
import com.inofarm.jogja.feature.activities.BotanicalPair
import com.inofarm.jogja.feature.activities.BotanicalReviewBody
import com.inofarm.jogja.feature.activities.PairErrors
import com.inofarm.jogja.feature.activities.whenText
import com.inofarm.jogja.feature.farmErrorAnchor
import com.inofarm.jogja.feature.harvest.domain.HarvestDraft
import com.inofarm.jogja.feature.harvest.domain.HarvestLine
import com.inofarm.jogja.feature.harvest.domain.HarvestQuality
import java.math.BigDecimal
import java.math.RoundingMode

/** Porsi cacat di batang panen; the same in both themes. */
internal val DefectiveBar = Color(0xFFE0A23A)

private fun kgOf(line: HarvestLine) = runCatching { HarvestDraft.number(line.weightKg) }.getOrNull() ?: BigDecimal.ZERO
private fun HarvestDraft.kg(quality: HarvestQuality) = items.filter { it.quality == quality }.fold(BigDecimal.ZERO) { sum, line -> sum + kgOf(line) }
private fun HarvestDraft.kgTotal() = items.fold(BigDecimal.ZERO) { sum, line -> sum + kgOf(line) }
internal fun BigDecimal.kgText() = "${stripTrailingZeros().toPlainString().replace('.', ',')} kg"

/** Limits of the manager's harvest form (BATAS_ISIAN.md): a weight is more than zero with at most two decimals. */
internal fun harvestLimits(draft: HarvestDraft): Map<String, String> = buildMap {
    fun part(part: HarvestDraft, prefix: String) = part.items.forEachIndexed { index, line ->
        if (line.legacy || line.weightKg.isBlank()) return@forEachIndexed
        val weight = runCatching { HarvestDraft.number(line.weightKg) }.getOrNull()
        val key = "${prefix}items.$index.weight"
        if (weight == null || weight.signum() <= 0) put(key, "Berat ${line.quality?.label?.lowercase().orEmpty()} harus lebih dari nol.")
        else if (draft.baseVersion == null && weight.stripTrailingZeros().scale() > 2) put(key, "Maksimal 2 angka di belakang koma.")
    }
    part(draft, "")
    draft.companion?.let { part(it, "companion.") }
}

/** Layak and Cacat side by side: a rounded track split by share. Nothing is drawn without a total. */
@Composable
internal fun HarvestMeter(good: BigDecimal, bad: BigDecimal, unknown: BigDecimal = BigDecimal.ZERO, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(botanical.variant)) {
        listOf(good to botanical.leaf, bad to DefectiveBar, unknown to Color(0xFF9DA89A)).forEach { (value, color) ->
            if (value.signum() > 0) Box(Modifier.weight(value.toFloat()).fillMaxHeight().background(color))
        }
    }
}

internal fun share(part: BigDecimal, total: BigDecimal) =
    if (total.signum() == 0) 0 else part.multiply(BigDecimal(100)).divide(total, 0, RoundingMode.HALF_UP).toInt()

@Composable
private fun VarietyFields(part: HarvestDraft, errors: Map<String, String>, prefix: String, tag: String,
    worker: Boolean = false, edit: ((HarvestDraft) -> HarvestDraft) -> Unit) {
    fun change(index: Int, line: HarvestLine) = edit { it.copy(items = it.items.mapIndexed { i, old -> if (i == index) line else old }) }
    val good = part.items.indexOfFirst { it.quality == HarvestQuality.SALEABLE }
    val bad = part.items.indexOfFirst { it.quality == HarvestQuality.DEFECTIVE }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val weights: List<@Composable () -> Unit> = listOf(good to "Layak", bad to "Cacat").map { (index, label) -> {
                if (index >= 0) BotanicalField(label, part.items[index].weightKg, { change(index, part.items[index].copy(weightKg = it.replace('.', ','))) },
                    "${tag}weight-$index", placeholder = "0", invalid = errors["${prefix}items.$index.weight"] != null || errors["${prefix}items"] != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), suffix = "kg")
            } }
            BotanicalPair(weights[0], weights[1])
            PairErrors(errors["${prefix}items.$good.weight"], errors["${prefix}items.$bad.weight"], errors["${prefix}items"])
        }
        // The count belongs to the saleable fruit, the figure the harvest target is measured with.
        if (good >= 0) BotanicalField("Jumlah buah", part.items[good].fruitCount, { change(good, part.items[good].copy(fruitCount = it.filter(Char::isDigit))) },
            "${tag}count-$good", optional = true, error = errors["${prefix}items.$good.count"],
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), suffix = "buah")
        if (bad >= 0 && (worker || part.items[bad].fruitCount.isNotBlank())) BotanicalField("Jumlah buah cacat", part.items[bad].fruitCount,
            { change(bad, part.items[bad].copy(fruitCount = it.filter(Char::isDigit))) }, "${tag}count-$bad", optional = true,
            error = errors["${prefix}items.$bad.count"], keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), suffix = "buah")
        val total = part.kgTotal()
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HarvestMeter(part.kg(HarvestQuality.SALEABLE), part.kg(HarvestQuality.DEFECTIVE))
            FlowRow(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(buildAnnotatedString { append("Total "); withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(total.kgText()) } },
                    style = Type.note, color = botanical.ink)
                val percent = share(part.kg(HarvestQuality.SALEABLE), total)
                Text("Layak $percent% · Cacat ${if (total.signum() == 0) 0 else 100 - percent}%", style = Type.note, color = botanical.muted)
            }
        }
    }
}

/** [names]: the varieties of the draft and its companion. [graded] draws harvests recorded by grade before 20 Nov 2026. */
@Composable
internal fun BotanicalHarvestContent(draft: HarvestDraft, errors: Map<String, String>, message: String?, busy: Boolean, house: String,
    detail: String?, names: Pair<String, String?>, cancel: () -> Unit, review: () -> Unit, edit: ((HarvestDraft) -> HarvestDraft) -> Unit,
    workerActions: WorkerFormActions? = null, workerReference: (@Composable () -> Unit)? = null,
    graded: (@Composable (HarvestDraft) -> Unit)? = null) {
    val c = botanical
    val worker = workerActions != null
    val second = draft.companion
    val secondError = errors.keys.any { it.startsWith("companion.") }
    var openSecond by rememberSaveable(draft.id) { mutableStateOf(second?.items.orEmpty().any { it.sent }) }
    BotanicalForm(if (draft.baseVersion == null) "Catat panen" else "Koreksi panen", 1, busy, cancel, review, "botanical-harvest", errors = errors,
        hint = if (worker) "Periksa membuka ringkasan dulu. Catatan dikirim saat ada koneksi." else FORM_HINT,
        message = message, scrollKey = "harvest-${draft.id}", closeTag = "harvest-close",
        backTag = "harvest-cancel", saveTag = "harvest-review", liveErrors = true, workerActions = workerActions) {
        if (draft.baseVersion != null) {
            if (worker) WorkerCorrectionCard(draft.reason, errors["reason"], "harvest-reason") { reason -> edit { it.copy(reason = reason) } }
            else BotanicalBanner("Mengoreksi panen ${names.first}. Catatan lama tetap tersimpan sebagai jejak.", BannerTone.Info, icon = Glyph.Pencil)
        }
        BotanicalScope(listOfNotNull(house, listOfNotNull(names.first, names.second).joinToString(" dan ")).joinToString(" · "), detail, Glyph.Harvest)
        BotanicalFormCard(invalid = errors["occurred_at"] != null, gap = 6.dp) {
            BotanicalDate("Tanggal panen", draft.date, "harvest-date", errors["occurred_at"] != null) { value -> edit { it.copy(date = value) } }
            errors["occurred_at"]?.let { Box(Modifier.farmErrorAnchor(it)) { BotanicalError(it) } }
            if (draft.time == HarvestDraft.NOON) BotanicalHint("Jam panen dicatat 12.00 WIB.")
            workerReference?.invoke()
        }
        BotanicalFormCard(invalid = errors.keys.any { it.startsWith("items") }) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${names.first}, hasil petik", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
                Text(if (worker) "Pisahkan buah layak jual dan cacat." else "Pisahkan buah layak jual dan cacat. Grade penjualan dipilih saat menjual.",
                    style = Type.note, color = c.muted)
            }
            if (graded != null && draft.items.any { it.legacy }) graded(draft)
            else VarietyFields(draft, errors, "", "harvest-", worker, edit)
        }
        if (second != null) BotanicalFormCard(invalid = secondError, gap = 10.dp) {
            val open = openSecond || secondError
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("harvest-second").clickable(role = Role.Button) { openSecond = !openSecond }
                .semantics { stateDescription = if (open) "Terbuka" else "Tertutup" }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BotanicalMedal(Glyph.Harvest, c.honey, c.onHoney)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(names.second.orEmpty(), style = Type.action, color = c.ink)
                    Text("Varietas lain di $house. Buka bila ikut dipanen.", style = Type.saleDetail, color = c.muted)
                }
                (if (open) Glyph.Cu else Glyph.Cd).Draw(20, c.ink, line = true)
            }
            if (open) {
                if (worker && graded != null && second.items.any { it.legacy }) graded(second)
                else VarietyFields(second, errors, "companion.", "harvest-v2-", worker) { change ->
                    edit { it.copy(companion = change(it.companion ?: second)) }
                }
            }
        }
        if (second != null) BotanicalBanner("Total panen $house:", BannerTone.Ok, icon = Glyph.Harvest, strong = (draft.kgTotal() + second.kgTotal()).kgText())
        if (worker || draft.notes.isNotBlank()) BotanicalFormCard {
            BotanicalField("Keterangan", draft.notes, { value -> edit { it.copy(notes = value) } }, "harvest-notes", optional = true, error = errors["notes"], singleLine = false)
        }
        (errors["group"] ?: errors["reference_policy"] ?: errors["reason"])?.let { BotanicalBanner(it, BannerTone.Bad) }
    }
}

@Composable
internal fun BotanicalHarvestReview(draft: HarvestDraft, house: String, detail: String?, names: Pair<String, String?>, busy: Boolean,
    back: () -> Unit, save: () -> Unit, worker: Boolean = false, message: String? = null, lineName: (HarvestLine) -> String) {
    BotanicalForm(if (draft.baseVersion == null) "Catat panen" else "Koreksi panen", 2, busy, back, save, "botanical-harvest-review",
        hint = if (worker) "Catatan dikirim saat ada koneksi." else "Simpan untuk menyimpan catatan ini. Ubah untuk kembali mengisi.",
        closeTag = if (worker) "harvest-back-close" else "harvest-close", backTag = "harvest-back", saveTag = "harvest-queue",
        message = message, workerActions = if (worker) workerReviewActions(back, "harvest") else null) {
        val parts = draft.parts()
        val rows = buildList {
            if (!worker) add(KvRow("Greenhouse", house))
            add(KvRow("Tanggal", whenText(draft.date, draft.time)))
            parts.forEach { part ->
                val name = if (part.groupId == draft.groupId) names.first else names.second ?: "Varietas"
                add(KvRow(name, part.items.filter { it.sent }.joinToString(" · ") { line ->
                    "${lineName(line)} ${kgOf(line).kgText()}" + if (line.legacy) line.fruitCount.takeIf { it.isNotBlank() }?.let { " ($it buah)" }.orEmpty() else ""
                } + part.items.filter { it.sent && !it.legacy }.mapNotNull { HarvestDraft.count(it.fruitCount) }.takeIf { it.isNotEmpty() }?.let { " · ${it.sum()} buah" }.orEmpty()))
            }
            add(KvRow("Total", parts.fold(BigDecimal.ZERO) { sum, part -> sum + part.kgTotal() }.kgText()))
            if (draft.notes.isNotBlank()) add(KvRow("Keterangan", draft.notes))
        }
        BotanicalReviewBody("$house · ${listOfNotNull(names.first, names.second).joinToString(" dan ")}", detail, rows, Glyph.Harvest, worker = worker) {
            if (draft.replaceValidationRejected) BotanicalBanner(
                "Panen yang ditolak diganti dengan catatan ini. Catatan lama tetap ada di riwayat.", BannerTone.Info)
            if (worker && draft.baseVersion != null) BotanicalBanner(
                "Hasil panen yang sudah dijual perlu dicek pengelola sebelum diubah.", BannerTone.Info)
        }
    }
}
