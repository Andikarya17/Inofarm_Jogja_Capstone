package com.inofarm.jogja.feature.harvest

import com.inofarm.jogja.core.design.*
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.FarmDraftStatus
import com.inofarm.jogja.core.design.FarmChoiceChips
import com.inofarm.jogja.core.design.FarmIcon
import com.inofarm.jogja.core.design.FarmFact
import com.inofarm.jogja.core.design.FarmPanel
import com.inofarm.jogja.core.design.FarmSection
import com.inofarm.jogja.core.design.FarmShape
import com.inofarm.jogja.core.design.FarmSpace
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.*
import com.inofarm.jogja.feature.activities.domain.CorrectionReference
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.context.WorkerEventTime
import com.inofarm.jogja.feature.harvest.domain.HarvestDraft
import com.inofarm.jogja.feature.harvest.domain.HarvestLine
import com.inofarm.jogja.feature.harvest.domain.HarvestQuality
import com.inofarm.jogja.feature.managerhome.ManagerDraftParents
import org.json.JSONObject
import java.math.BigDecimal

/** [typedAge]: the plant age as Inofarm last typed it ("HSS 27 · diisi 21 Nov"); the app no longer derives it from the sowing date (20 Nov 2026). */
@Composable internal fun HarvestForm(state:HarvestUiState,context:CultivationUiState,vm:HarvestViewModel,worker:Boolean,typedAge:String?=null) {
    val draft=state.draft ?: return
    val group = context.groups.find { it.optString("id") == draft.groupId }
    if (worker && draft.baseVersion != null) {
        val policy = CorrectionReference.policy(draft.date, draft.time, state.records.find { it.id == draft.id }?.serverBody?.optString("occurred_at"))
        LaunchedEffect(policy, draft.referencePolicy) { if (draft.referencePolicy != policy) vm.edit { it.copy(referencePolicy = policy) } }
    }
    if (!worker) {
        // The manager's correction follows the same rule as the worker's: the old reference stays unless the date moved.
        if (draft.baseVersion != null) {
            val policy = CorrectionReference.policy(draft.date, draft.time, state.records.find { it.id == draft.id }?.serverBody?.optString("occurred_at"))
            LaunchedEffect(policy, draft.referencePolicy) { if (draft.referencePolicy != policy) vm.edit { it.copy(referencePolicy = policy) } }
        }
        BotanicalHarvestContent(draft, state.errors, state.message, state.busy, harvestHouse(context, draft), harvestScope(context, group),
            harvestNames(context, draft), rememberEntryCancel(state.busy, vm::hasChanges, vm::cancel), vm::review, vm::edit,
            graded = { part -> Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                HarvestLines(state, context, part, emptyList(), vm::edit, "", "harvest-") } })
        return
    }
    val title = if (draft.baseVersion == null) "Catat panen" else "Koreksi panen"
    run {
        // Workers keep their draft; a manager form has only Batal and Simpan, and Simpan opens the summary.
        val cancel = if (worker) null else rememberEntryCancel(state.busy, vm::hasChanges, vm::cancel)
        FarmFormFrame(errors = state.errors,
            header = { if (cancel == null) FarmFormHeader(title, state.saved, "harvest-draft-status", "harvest-close", vm::saveAndClose, !state.busy, step = 1)
                else FarmFormHeader(title, state.saved, "harvest-draft-status", "harvest-close", cancel, !state.busy, showDraftStatus = false, closeLabel = "Batal", step = 1) },
            bar = { if (cancel == null) FarmFormBar("harvest-save-draft", vm::saveAndClose, "harvest-review", "Periksa", vm::review, enabled = !state.busy, busy = state.busy,
                    saveLabel = "Simpan sebagai draf")
                else FarmFormBar("harvest-cancel", cancel, "harvest-review", "Simpan", vm::review, enabled = !state.busy, busy = state.busy, saveLabel = "Batal",
                    total = { BarTotal(harvestWeight(draft)) }) }
        ) {
            val ghName = context.greenhouses.find { it.optString("id") == draft.greenhouseId }?.optString("name") ?: "Greenhouse terakhir tersimpan"
            FarmContextStrip(if (worker) ghName else com.inofarm.jogja.feature.farmseason.RecordSeasonPick.stripTitle(context.seasons, group?.optString("season_id"), ghName),
                group?.optString("name"), typedAge?.substringBefore(" · "))
            HarvestFormBody(state, context, vm, draft, group, worker = worker, typedAge = typedAge)
        }
    }
}

private fun harvestHouse(context: CultivationUiState, draft: HarvestDraft) =
    context.greenhouses.find { it.optString("id") == draft.greenhouseId }?.optString("name") ?: "Greenhouse terakhir tersimpan"

private fun harvestNames(context: CultivationUiState, draft: HarvestDraft): Pair<String, String?> =
    (plantingLabel(context, draft.groupId) ?: "Varietas") to draft.companion?.let { plantingLabel(context, it.groupId) ?: "Varietas kedua" }

/** "Musim 4 · stok saat ini 12 kg": the season and what is left to sell from it. */
private fun harvestScope(context: CultivationUiState, group: JSONObject?): String? {
    val id = group?.optString("season_id").orEmpty()
    val season = context.seasons.firstOrNull { it.optString("id") == id } ?: return null
    val name = season.optString("farm_season_name").takeUnless { it.isBlank() || it == "null" } ?: season.optString("name")
    val stock = com.inofarm.jogja.feature.sales.SaleStock(context.harvests, context.harvestBalances, context.groups, context.varieties, context.grades)
        .options(id).fold(BigDecimal.ZERO) { sum, option -> sum + option.availableKg }
    return "$name · stok saat ini ${stock.kgText()}"
}

@Composable private fun HarvestFormGroup(canopy:Boolean,title:String,content:@Composable ColumnScope.()->Unit) {
    if (canopy) FarmFormSection(title, content = content) else FarmSection(title = title, content = content)
}

/** Fields shared by the worker and manager layouts. Only the manager layout (canopy) changes shape; the worker body is as before. */
@Composable private fun ColumnScope.HarvestFormBody(state:HarvestUiState,context:CultivationUiState,vm:HarvestViewModel,draft:HarvestDraft,group:JSONObject?,worker:Boolean,typedAge:String?) {
    val canopy = true
    val grades=context.grades.filter {it.optString("greenhouse_id")==draft.greenhouseId && it.optBoolean("active",true)}
    if (worker && draft.baseVersion != null) {
        // The correction reason comes first so nobody scrolls past it.
        HarvestFormGroup(canopy, "Alasan koreksi") {
            FinanceField(vm.reasonLabel,draft.reason,{value -> vm.edit {it.copy(reason=value)}},"harvest-reason",state.errors["reason"],singleLine=false)
            if (draft.referencePolicy == "preserve") FarmInfoCard { Text("Waktu panen tidak berubah, acuan lama dipakai otomatis.") }
        }
    }
    FarmFormSection(if (worker) "Waktu" else "Tanggal panen", com.inofarm.jogja.feature.sectionStatus(listOf("occurred_at"), state.errors, draft.date.isNotBlank()),
        FarmIcon.Calendar, FarmTone.Neutral, "Wajib") {
        if (worker) {
            WorkerEventTime(context, draft.greenhouseId, draft.groupId, draft.date, draft.time,
                { value -> vm.edit { it.copy(date = value) } }, { value -> vm.edit { it.copy(time = value) } },
                "harvest", state.errors["occurred_at"], draft.baseVersion != null && draft.referencePolicy == "preserve",
                state.records.find { it.id == draft.id }?.serverBody?.optJSONObject("reference_snapshot")?.optJSONObject("age"), showTime = false)
        } else {
            // Recorded by date only (Inofarm, 20 Nov 2026); a correction keeps the time it already has.
            FinanceDateField("Tanggal panen",draft.date,{value -> vm.edit {it.copy(date=value)}},"harvest-date",state.errors["occurred_at"])
        }
        if (draft.companion == null) FarmFact("Varietas", plantingLabel(context, draft.groupId) ?: "Belum tersedia")
        group?.optJSONObject("harvest_target")?.fruitText()?.let { FarmFact("Target buah", it) }
    }
    // One editor for each variety: the second variety of a greenhouse edits its own lines through the companion (17 Nov 2026).
    val second = draft.companion
    // Mockup Form panen: each variety is one card (sage tile, name, its kilograms on the right) holding its Layak and
    // Cacat panels.
    VarietySection(plantingLabel(context, draft.groupId) ?: if (second == null) "Varietas" else "Varietas pertama", draft, state.errors, "",
        if (second != null) "Kosongkan bila varietas ini tidak dipanen." else null) {
        HarvestLines(state, context, draft, grades, vm::edit, "", "harvest-")
    }
    if (second != null) VarietySection(plantingLabel(context, second.groupId) ?: "Varietas kedua", second, state.errors, "companion.",
        "Dicatat sebagai panen tersendiri untuk varietas ini. Kosongkan bila tidak dipanen.") {
        HarvestLines(state, context, second, grades, { change -> vm.edit { it.copy(companion = change(it.companion ?: second)) } }, "companion.", "harvest-v2-")
    }
    if (worker) HarvestTotalCard(draft)
    val notes: @Composable () -> Unit = {
        FinanceField("Keterangan panen",draft.notes,{value -> vm.edit {it.copy(notes=value)}},"harvest-notes",state.errors["notes"],singleLine=false)
    }
    if (canopy) FarmFormSection("Keterangan", com.inofarm.jogja.feature.sectionStatus(listOf("notes"), state.errors, draft.notes.isNotBlank()), FarmIcon.Edit, FarmTone.Neutral, "Opsional") { notes() } else notes()
    if(draft.baseVersion!=null) {
        if (!worker) FinanceField(vm.reasonLabel,draft.reason,{value -> vm.edit {it.copy(reason=value)}},"harvest-reason",state.errors["reason"],singleLine=false)
        if(!worker) Choice("Acuan koreksi",draft.referencePolicy,listOf(org.json.JSONObject().put("id","preserve").put("name","Pertahankan tanggal/grade historis"),org.json.JSONObject().put("id","refresh").put("name","Nilai ulang dengan acuan terkini")),"harvest-reference-policy") {value -> vm.edit {it.copy(referencePolicy=value)}}
    }
    if(!worker && (draft.baseVersion==null || draft.referencePolicy=="refresh")) {
        FarmInfoCard {Text(typedAge?.let {"Umur tanaman terakhir dicatat: $it"} ?: "Umur tanaman belum dicatat. Isi lewat Catat kegiatan.")}
    } else if (!worker && draft.baseVersion != null && draft.referencePolicy == "preserve") {
        Notice("Perubahan waktu panen memerlukan pilihan nilai ulang.")
    }
    state.errors.values.distinct().forEach {Notice(it,true)};state.message?.let {Notice(it,true)}
}

/**
 * Lines of one variety. [edit] changes that variety's draft; errors and tags are prefixed per variety. A harvest
 * recorded from 20 Nov 2026 has fixed Layak and Cacat lines; one with graded lines keeps its grades as they are.
 */
@Composable private fun ColumnScope.HarvestLines(state:HarvestUiState,context:CultivationUiState,part:HarvestDraft,grades:List<JSONObject>,
    edit:((HarvestDraft)->HarvestDraft)->Unit,errorPrefix:String,tagPrefix:String) {
    if (part.items.none { it.legacy }) { QualityLines(state, part, edit, errorPrefix, tagPrefix); return }
    val canopy = true
    part.items.forEachIndexed {index,line -> key(line.id) {
        val lineContent: @Composable ColumnScope.() -> Unit = {
            if (canopy) Text("Rincian grade ${index+1}", style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            if(line.id in part.lockedItems) {
                Text("Grade: ${line.gradeName.ifBlank {context.grades.find {it.optString("id")==line.gradeId}?.optString("name") ?: "belum tersedia"}}")
                Text("Untuk mengganti grade, hapus rincian ini dan tambahkan rincian baru.",style=MaterialTheme.typography.bodySmall)
            } else Text("Grade: ${gradeName(line, context)}")
            state.errors["${errorPrefix}items.$index.grade"]?.let {Notice(it,true)}
            val qualityOptions = HarvestQuality.entries.map { JSONObject().put("id", it.wire).put("name", it.label) }
            val pickQuality = { value: String ->
                edit { it.copy(items = it.items.map { row ->
                    if (row.id == line.id) row.copy(quality = HarvestQuality.entries.single { it.wire == value }) else row
                }) }
            }
            if (canopy) FarmChoiceChips("Kondisi buah", line.quality?.wire, qualityOptions, "${tagPrefix}quality-$index",
                warningId = HarvestQuality.DEFECTIVE.wire, onSelect = pickQuality)
            else Choice("Kondisi buah", line.quality?.wire, qualityOptions, "${tagPrefix}quality-$index") { value -> pickQuality(value) }
            state.errors["${errorPrefix}items.$index.quality"]?.let { Notice(it, true) }
            val countField: @Composable () -> Unit = {
                FinanceField("Jumlah (buah)",line.fruitCount,{value -> edit {it.copy(items=it.items.mapIndexed {i,row -> if(i==index) row.copy(fruitCount=value) else row})}},"${tagPrefix}count-$index",state.errors["${errorPrefix}items.$index.count"],KeyboardType.Number,"Boleh kosong; bobot yang utama",
                    suffix = if (canopy) "buah" else null, prominent = canopy)
            }
            val weightField: @Composable () -> Unit = {
                FinanceField("Bobot panen (kg)",line.weightKg,{value -> edit {it.copy(items=it.items.mapIndexed {i,row -> if(i==index) row.copy(weightKg=value) else row})}},"${tagPrefix}weight-$index",state.errors["${errorPrefix}items.$index.weight"],KeyboardType.Decimal,"Contoh 15,25",
                    suffix = if (canopy) "kg" else null, prominent = canopy)
            }
            if (canopy) FarmFieldPair(countField, weightField) else { countField(); weightField() }
        }
        val remove = { edit {it.copy(items=it.items.filterIndexed {i,_ -> i!=index})} }
        if (canopy) FarmDetailCard("Hapus rincian ${index+1}", remove, "${tagPrefix}remove-$index", lineContent)
        else FarmPanel(title = "Rincian grade ${index+1}") {
            lineContent()
            TextButton(onClick=remove, modifier=Modifier.heightIn(min=FarmSpace.Touch).testTag("${tagPrefix}remove-$index")) {Text("Hapus rincian ${index+1}")}
        }
    }}
}

/** Layak and Cacat of one variety as tinted panels (mockup Form panen): weight and an optional fruit count each. */
@Composable private fun ColumnScope.QualityLines(state:HarvestUiState,part:HarvestDraft,edit:((HarvestDraft)->HarvestDraft)->Unit,errorPrefix:String,tagPrefix:String) {
    part.items.forEachIndexed { index, line -> key(line.id) {
        fun change(updated: HarvestLine) = edit { it.copy(items = it.items.mapIndexed { i, row -> if (i == index) updated else row }) }
        val (panel, ink) = farmToneColors(if (line.quality == HarvestQuality.DEFECTIVE) FarmTone.Amber else FarmTone.Good)
        Column(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(16.dp)).padding(FarmSpace.Medium),
            verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
            Text(line.quality?.label ?: "Rincian ${index + 1}", Modifier.background(MaterialTheme.colorScheme.surface, FarmShape.Chip)
                .padding(horizontal = 10.dp, vertical = 4.dp).semantics { heading() },
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = ink)
            FarmFieldPair({
                FinanceField("Bobot", line.weightKg, { change(line.copy(weightKg = it)) }, "${tagPrefix}weight-$index",
                    state.errors["${errorPrefix}items.$index.weight"], KeyboardType.Decimal, "Contoh 15,25", suffix = "kg")
            }, {
                FinanceField("Buah", line.fruitCount, { change(line.copy(fruitCount = it)) }, "${tagPrefix}count-$index",
                    state.errors["${errorPrefix}items.$index.count"], KeyboardType.Number, "Opsional", suffix = "buah")
            })
        }
    }}
}

/** One variety of a harvest: its card with the typed kilograms on the right; complete once a weight is typed. */
@Composable private fun VarietySection(title: String, part: HarvestDraft, errors: Map<String, String>, errorPrefix: String, note: String?,
                                       content: @Composable ColumnScope.() -> Unit) {
    val weight = harvestWeight(part.copy(companion = null))
    val typed = part.items.any { it.weightKg.isNotBlank() }
    FarmFormSection(title, com.inofarm.jogja.feature.sectionStatus(listOf("${errorPrefix}items"), errors.filterKeys { errorPrefix.isNotEmpty() || !it.startsWith("companion.") }, typed),
        FarmIcon.Basket, FarmTone.Good, "Belum diisi",
        trailing = if (typed) ({ Text("${weight.stripTrailingZeros().toPlainString().replace('.', ',')} kg", style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold) }) else null) {
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        content()
    }
}

/** Typed kilograms of a harvest and its second variety; blank or invalid lines count as zero until review. */
private fun harvestWeight(draft: HarvestDraft): BigDecimal = (draft.items + draft.companion?.items.orEmpty())
    .fold(BigDecimal.ZERO) { total, line -> total + (runCatching { HarvestDraft.number(line.weightKg) }.getOrNull() ?: BigDecimal.ZERO) }

/** The running total at the left of the form bar (mockup `.bar` with Total). */
@Composable internal fun BarTotal(weight: BigDecimal) {
    Column {
        Text("Total", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("${weight.stripTrailingZeros().toPlainString().replace('.', ',')} kg", style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
            fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Preview only: the sums of what is typed so far. Blank or invalid lines count as zero until the review validates them. */
@Composable private fun HarvestTotalCard(draft:HarvestDraft) {
    val lines = draft.items + draft.companion?.items.orEmpty()
    val counts = lines.mapNotNull { HarvestDraft.count(it.fruitCount)?.toLong() }
    val weight = lines.fold(BigDecimal.ZERO) { total, line -> total + (runCatching { HarvestDraft.number(line.weightKg) }.getOrNull() ?: BigDecimal.ZERO) }
    val title = if (draft.companion != null) "Total isian semua varietas" else "Total isian"
    val summary: @Composable () -> Unit = {
        // Counts are optional, so only the counted fruit is summed; the weight is the measure Inofarm records.
        Text(listOfNotNull("${weight.stripTrailingZeros().toPlainString().replace('.', ',')} kg", counts.takeIf { it.isNotEmpty() }?.let { "${it.sum()} buah" })
            .joinToString(" · "), style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    }
    if (LocalBotanicalWorker.current) BotanicalPanel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BotanicalCardHead(title, BotanicalIcon.Harvest, botanical.honey, botanical.onHoney)
            summary()
        }
    } else FarmInfoCard {
        Text(title, style = MaterialTheme.typography.labelLarge)
        summary()
    }
}

@Composable internal fun HarvestReview(draft:HarvestDraft,context:CultivationUiState,busy:Boolean,onBack:()->Unit,onQueue:()->Unit,worker:Boolean) {
    if (!worker) {
        val greenhouse = context.greenhouses.find { it.optString("id") == draft.greenhouseId }?.optString("name") ?: "Greenhouse terakhir tersimpan"
        val group = context.groups.find { it.optString("id") == draft.groupId }
        BotanicalHarvestReview(draft, greenhouse, harvestScope(context, group), harvestNames(context, draft), busy, onBack, onQueue) { gradeName(it, context) }
        return
    }
    val greenhouse = context.greenhouses.find { it.optString("id") == draft.greenhouseId }?.optString("name") ?: "Greenhouse terakhir tersimpan"
    FarmReviewFrame("panen", "$greenhouse · ${harvestDay(draft.date)}", FarmIcon.Basket, busy, "harvest-queue", "harvest-back", onBack, onQueue,
        mainLabel = "Kirim", hint = "Pastikan isinya benar. Setelah dikirim, catatan terkirim otomatis saat ada internet.") {
        FarmFormSection("Waktu", icon = FarmIcon.Calendar, tone = FarmTone.Neutral) { HarvestReviewTime(draft, context, readable = true) }
        HarvestReviewParts(draft, context)
        if(draft.replaceValidationRejected) Notice("Panen yang ditolak diganti dengan catatan ini. Catatan lama tetap ada di riwayat.")
        if (draft.baseVersion != null) Notice("Hasil panen yang sudah dijual perlu dicek pengelola sebelum diubah.")
        FarmInfoCard { Text("Muncul di Riwayat dengan label Belum terkirim sampai diterima, lalu menunggu cek pengelola.") }
    }
}

@Composable private fun ColumnScope.HarvestReviewTime(draft:HarvestDraft,context:CultivationUiState,readable:Boolean=false) {
    if (draft.runningPeriodVersion != null && draft.companion == null) ManagerDraftParents(context, draft.greenhouseId, draft.groupId)
    FarmFact("Tanggal panen", harvestDay(draft.date))
    // Varieties, not planting groups (K2); with two varieties each has its own section below.
    if (draft.companion == null) FarmFact("Varietas", plantingLabel(context, draft.groupId) ?: "Belum tersedia")
}

/** One results section per variety that has lines; a single-variety harvest keeps its "Hasil per grade" section. */
@Composable private fun HarvestReviewParts(draft:HarvestDraft,context:CultivationUiState) {
    if (draft.companion == null) { FarmFormSection("Hasil panen", icon = FarmIcon.Basket, tone = FarmTone.Good) { HarvestReviewResults(draft, context) }; return }
    draft.parts().forEach { part ->
        FarmFormSection(plantingLabel(context, part.groupId) ?: "Varietas", icon = FarmIcon.Basket, tone = FarmTone.Good) { HarvestReviewResults(part, context) }
    }
}

@Composable private fun ColumnScope.HarvestReviewResults(draft:HarvestDraft,context:CultivationUiState) {
    draft.items.filter { it.sent }.forEachIndexed { index, line ->
        if (index > 0) HorizontalDivider()
        FarmFact(gradeName(line, context), listOfNotNull(line.fruitCount.takeIf { it.isNotBlank() }?.let { "$it buah" }, "${com.inofarm.jogja.core.design.measureText(line.weightKg.replace(',', '.'))} kg",
            line.quality?.label ?: "Kondisi belum diketahui").joinToString(" · "), prominent = true)
    }
    val counts = draft.items.filter { it.sent }.mapNotNull { HarvestDraft.count(it.fruitCount)?.toLong() }
    val weight = draft.items.filter { it.sent }.fold(BigDecimal.ZERO) { total, line -> total + HarvestDraft.number(line.weightKg) }
    FarmFact("Total panen", listOfNotNull("${harvestDecimal(weight.toPlainString())} kg", counts.takeIf { it.isNotEmpty() }?.let { "${it.sum()} buah" }).joinToString(" · "))
    if(draft.notes.isNotBlank()) FarmFact("Keterangan", draft.notes)
    if(draft.reason.isNotBlank()) FarmFact("Alasan koreksi", draft.reason)
}

@Composable fun HarvestFacts(record:LocalRecord,session:FinanceSession,context:CultivationUiState) {
    if(session.role==UserRole.MANAGER && com.inofarm.jogja.feature.LocalRecordHeaderShown.current) { ManagerHarvestFacts(record,session,context); return }
    val draft=runCatching {HarvestDraft.from(record.id,record.greenhouseId,record.body,record.baseVersion)}.getOrNull()
    if(record.body.optString("record_state")=="cancelled") Text("Dibatalkan",color=MaterialTheme.colorScheme.error)
    if(draft!=null) {
        Text(context.groups.find {it.optString("id")==draft.groupId}?.optString("name") ?: "Kelompok tanam")
        val source = record.body.optJSONObject("reference_snapshot")
        FarmFact("Varietas saat dicatat", source?.optJSONObject("variety")?.optString("name") ?: "Belum terekam pada revisi ini")
        source?.optJSONObject("harvest_target")?.let {
            FarmFact("Target saat dicatat", (it.fruitText() ?: it.harvestAmount().ifBlank { "Tanpa jumlah buah" }) + if (session.role == UserRole.MANAGER) " · versi ${it.optInt("version")}" else "")
        }
        Text("Panen · ${harvestDay(draft.date)}")
        draft.items.forEach {line ->
            HorizontalDivider()
            val count=line.fruitCount.takeIf { it.isNotBlank() }?.let { "$it buah" } ?: "Jumlah belum diisi"
            val weight=line.weightKg.takeIf { it.isNotBlank() }?.let { "${harvestDecimal(it)} kg" } ?: "Bobot belum diisi"
            FarmFact(gradeName(line, context), "$count · $weight · ${line.quality?.label ?: "Kondisi belum diketahui"}", prominent = true)
            if (session.role == UserRole.MANAGER) {
                val balance=context.harvestBalances.find {it.optString("id")==line.id && it.optString("harvest_id")==record.id}
                Text(if(balance!=null && record.serverVersion!=null && balance.optLong("harvest_version")==record.serverVersion) "Belum terjual ${com.inofarm.jogja.core.design.FarmFormat.kg(balance.optString("available_weight_kg"))} · sudah terjual ${com.inofarm.jogja.core.design.FarmFormat.kg(balance.optString("sold_weight_kg"))}" else "Sisa stok panen ini belum terbaca. Tarik ke bawah untuk memperbarui.",style=MaterialTheme.typography.bodySmall)
            }
        }
        if(draft.notes.isNotBlank()) Text(draft.notes)
    } else Notice("Isian panen belum dapat dibaca lengkap. Catatan tetap tersimpan.",true)
    val name=record.body.optString("recorded_by_name").ifBlank {record.serverBody?.optString("recorded_by_name").orEmpty()}.ifBlank {if(record.serverVersion==null || record.recorderId()==session.scope.accountId) session.name else "Nama pencatat belum tersedia"}
    Text("Pencatat: $name");if(session.role==UserRole.MANAGER) Text(record.serverVersion?.let { if(it>1) "Sudah diubah ${it-1} kali" else "Belum pernah diubah" } ?: "Belum tersimpan")
    // No age computed from the sowing date here: Inofarm types the age (HSS/HST) with each activity (decision 20 Nov
    // 2026), and the computed one contradicted it ("HSS 6" next to "HSS 27", QA 28 Nov 2026).
}

/** "20 Nov 2026": a harvest is recorded by date only (Inofarm, 20 Nov 2026). */
internal fun harvestDay(date: String): String = runCatching {
    java.time.LocalDate.parse(date).format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.forLanguageTag("id-ID")))
}.getOrDefault(date)

private fun gradeName(line:HarvestLine,context:CultivationUiState) = line.quality?.takeIf { !line.legacy }?.label ?: line.gradeName.ifBlank {
    context.grades.find { it.optString("id") == line.gradeId }?.optString("name") ?: "Grade belum tersedia"
}

/** "12 buah", or null when the count was not recorded: harvests may be weighed only (17 Nov 2026); empty is not zero. */
internal fun JSONObject.fruitText(key: String = "fruit_count"): String? =
    if (!has(key) || isNull(key)) null else optString(key).toLongOrNull()?.let { "$it buah" }

/** "12 buah · 3,5 kg", or just the weight when no count was recorded. */
internal fun JSONObject.harvestAmount(): String =
    listOfNotNull(fruitText(), optString("weight_kg").takeIf { it.isNotBlank() && it != "null" }?.let { "${harvestDecimal(it)} kg" }).joinToString(" · ")

/** The variety a planting stands for; plantings are named after their variety since 17 Nov 2026, so that name is the fallback. */
internal fun plantingLabel(context: CultivationUiState, groupId: String): String? =
    context.groups.find { it.optString("id") == groupId }?.let { group -> varietyName(context, group) ?: group.optString("name").ifBlank { null } }

internal fun varietyName(context: CultivationUiState, group: JSONObject?): String? =
    context.varieties.firstOrNull { it.optString("id") == group?.optString("variety_id") }?.optString("name")

internal fun harvestDecimal(value: String): String =
    value.toBigDecimalOrNull()?.stripTrailingZeros()?.toPlainString()?.replace('.', ',') ?: value
