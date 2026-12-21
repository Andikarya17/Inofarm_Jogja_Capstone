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
import com.inofarm.jogja.feature.context.WorkerEventReference
import com.inofarm.jogja.feature.harvest.domain.HarvestDraft
import com.inofarm.jogja.feature.harvest.domain.HarvestLine
import com.inofarm.jogja.feature.harvest.domain.HarvestQuality
import com.inofarm.jogja.feature.managerhome.ManagerDraftParents
import org.json.JSONObject
import java.math.BigDecimal

@Composable
internal fun HarvestForm(state: HarvestUiState, context: CultivationUiState, vm: HarvestViewModel, worker: Boolean) {
    val draft = state.draft ?: return
    val group = context.groups.find { it.optString("id") == draft.groupId }
    val original = state.records.find { it.id == draft.id }?.serverBody
    if (draft.baseVersion != null) {
        val policy = CorrectionReference.policy(draft.date, draft.time, original?.optString("occurred_at"))
        LaunchedEffect(policy, draft.referencePolicy) { if (draft.referencePolicy != policy) vm.edit { it.copy(referencePolicy = policy) } }
    }
    val cancel = if (worker) vm::saveAndClose else rememberEntryCancel(state.busy, vm::hasChanges, vm::cancel)
    BotanicalHarvestContent(draft, state.errors, state.message, state.busy, harvestHouse(context, draft), harvestScope(context, group),
        harvestNames(context, draft), cancel, vm::review, vm::edit,
        workerActions = if (worker) WorkerFormActions(vm::saveAndClose, "Simpan sebagai draf", "harvest-save-draft",
            "Periksa", "harvest-review", state.saved, "harvest-draft-status") else null,
        workerReference = if (worker && draft.baseVersion != null) ({
            WorkerEventReference(context, draft.groupId, draft.date, draft.time, draft.referencePolicy == "preserve",
                original?.optJSONObject("reference_snapshot")?.optJSONObject("age"))
        }) else null,
        graded = { part -> Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            val companion = part.groupId != draft.groupId
            val edit: ((HarvestDraft) -> HarvestDraft) -> Unit = if (companion) { change ->
                vm.edit { it.copy(companion = change(it.companion ?: part)) }
            } else vm::edit
            val grades = if (worker) context.grades.filter { it.optString("greenhouse_id") == draft.greenhouseId && it.optBoolean("active", true) }
                else emptyList()
            HarvestLines(state, context, part, grades, edit, if (companion) "companion." else "",
                if (companion) "harvest-v2-" else "harvest-")
        } })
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

@Composable internal fun BarTotal(weight: BigDecimal) {
    Column {
        Text("Total", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("${weight.stripTrailingZeros().toPlainString().replace('.', ',')} kg", style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
            fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Preview only: the sums of what is typed so far. Blank or invalid lines count as zero until the review validates them. */

@Composable
internal fun HarvestReview(draft: HarvestDraft, context: CultivationUiState, busy: Boolean, onBack: () -> Unit,
    onQueue: () -> Unit, worker: Boolean, message: String? = null) {
    val group = context.groups.find { it.optString("id") == draft.groupId }
    BotanicalHarvestReview(draft, harvestHouse(context, draft), harvestScope(context, group), harvestNames(context, draft),
        busy, onBack, onQueue, worker = worker, message = message.takeIf { worker }) { gradeName(it, context) }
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
