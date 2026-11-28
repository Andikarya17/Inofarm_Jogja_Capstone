package com.inofarm.jogja.feature

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.activities.domain.ActivityType
import com.inofarm.jogja.feature.context.CultivationUiState
import org.json.JSONObject

/** The icon and title of an activity record, from its type: a measurement reads as a droplet, a spray as a check list. */
internal fun activityHeading(body: JSONObject): Pair<String, FarmIcon>? {
    val wire = body.optString("activity_type").ifBlank { body.optJSONObject("_local_form")?.optString("type").orEmpty() }
    val type = ActivityType.entries.find { it.wire == wire } ?: return null
    return type.label to when (type) {
        ActivityType.MEASUREMENT -> FarmIcon.Droplet
        ActivityType.NUTRITION -> FarmIcon.Droplet
        ActivityType.SPRAY -> FarmIcon.CheckList
        ActivityType.STAGE -> FarmIcon.Report
        ActivityType.GENERAL -> FarmIcon.CheckList
    }
}

/** One reading's comparison with the target of its time, as a short verdict and a tone. */
private data class Verdict(val text: String, val tone: FarmTone)

private fun verdictOf(check: JSONObject?): Verdict = when (check?.optString("status")) {
    "within_range" -> Verdict("Sesuai acuan", FarmTone.Good)
    "outside_range" -> Verdict("Di luar acuan", FarmTone.Error)
    "delta_only" -> Verdict("Selisih ${check.optString("delta")}", FarmTone.Info)
    else -> Verdict("Tanpa acuan", FarmTone.Muted)
}

/**
 * A manager's activity detail (28 Nov 2026, from the user's screenshot of a detail that was only lines of text):
 * the occasion as one line of chips, each reading as a figure tile with its verdict, then label/value rows, and the
 * recorder as a quiet footer. Workers, audits and the review keep [ActivityFacts]' plain lines.
 */
@Composable
internal fun ManagerActivityFacts(record: LocalRecord, session: FinanceSession, context: CultivationUiState) {
    val draft = runCatching { ActivityDraft.from(record.id, record.greenhouseId, record.body, record.baseVersion) }.getOrNull()
    val checks = record.body.optJSONObject("reference_snapshot")?.optJSONObject("checks")
    Column(Modifier.fillMaxWidth().testTag("activity-detail"), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        if (draft == null) {
            FarmPanel { Text(record.body.optString("notes").ifBlank { "Isi catatan belum dapat dibaca lengkap. Data tetap tersimpan." }) }
            return@Column
        }
        // When, where and what state: the line a manager reads first.
        Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                FarmControlIcon(FarmIcon.Calendar, null)
                Text(whenLabel(draft.date, draft.time), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small), verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                FarmStatusChip(if (draft.greenhouseLevel) "Seluruh greenhouse" else com.inofarm.jogja.feature.harvest.varietyName(context,
                    context.groups.find { it.optString("id") == draft.groupId }) ?: "Satu varietas", tone = FarmTone.Neutral)
                if (draft.ageBasis.isNotBlank()) FarmStatusChip("${draft.ageBasis.uppercase()} ${draft.ageDay}", tone = FarmTone.Forest)
                com.inofarm.jogja.feature.activities.MeasureMoments[draft.measurementMoment]?.let { FarmStatusChip(it, tone = FarmTone.Info) }
                if (draft.skipped) FarmStatusChip("Dilewati", tone = FarmTone.Amber) else FarmStatusChip("Selesai", tone = FarmTone.Good)
            }
        }
        // Readings: the numbers this record exists for, each with how it compares to the target of its time.
        val readings = listOfNotNull(
            draft.ec.takeIf { it.isNotBlank() }?.let { Triple("EC", measureText(it) to "mS/cm", verdictOf(checks?.optJSONObject("manual_ec"))) },
            draft.ppm.takeIf { it.isNotBlank() }?.let { Triple("PPM", measureText(it) to "ppm", verdictOf(checks?.optJSONObject("manual_ppm"))) },
            draft.ph.takeIf { it.isNotBlank() }?.let { Triple("pH", measureText(it) to "", verdictOf(checks?.optJSONObject("manual_ph"))) },
        )
        if (readings.isNotEmpty()) {
            val stack = LocalDensity.current.fontScale > 1.3f || readings.size > 3
            val tile: @Composable (Triple<String, Pair<String, String>, Verdict>, Modifier) -> Unit = { (name, value, verdict), m -> ReadingTile(name, value.first, value.second, verdict, m) }
            if (stack) Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) { readings.forEach { tile(it, Modifier.fillMaxWidth()) } }
            else Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                readings.forEach { tile(it, Modifier.weight(1f).fillMaxHeight()) }
            }
            // The same "no target yet" reason under every reading said one thing three times; it is said once.
            // Only the readings on screen: a pH that was never typed explained "Nilai aktual belum diisi" under EC and PPM.
            val shownKeys = buildSet { if (draft.ec.isNotBlank()) add("manual_ec"); if (draft.ppm.isNotBlank()) add("manual_ppm"); if (draft.ph.isNotBlank()) add("manual_ph") }
            val reasons = checks?.let { c -> c.keys().asSequence().filter { it in shownKeys }.mapNotNull { c.optJSONObject(it)?.optJSONArray("reasons") }
                .flatMap { a -> (0 until a.length()).map { a.getString(it) } }.distinct().toList() }.orEmpty()
            if (reasons.isNotEmpty()) Text(reasons.joinToString(" "), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val rows = buildList<Pair<String, String>> {
            if (draft.skipped && draft.skippedReason.isNotBlank()) add("Alasan dilewati" to draft.skippedReason)
            if (draft.sprayDate.isNotBlank()) add("Disemprot" to "${dayText(draft.sprayDate)} · ${com.inofarm.jogja.feature.activities.SprayPeriods[draft.sprayPeriod].orEmpty()}".trimEnd(' ', '·'))
            draft.materials.forEach { m ->
                val name = context.materials.find { it.optString("id") == m.materialId }?.optString("name") ?: m.name.trim().ifBlank { "Bahan" }
                add(name to if (m.quantity.isBlank()) "Dosis tidak dicatat" else "${measureText(m.quantity)} ${context.units.find { it.optString("id") == m.unitId }?.optString("name") ?: m.unitName}".trim())
            }
            draft.observations.filterValues { it.isNotBlank() }.forEach { (field, value) -> add(field.label to "$value ${field.unit}".trim()) }
            if (draft.stage.isNotBlank()) add("Stadia/Fase" to draft.stage)
        }
        if (rows.isNotEmpty() || draft.notes.isNotBlank()) FarmPanel(title = "Rincian") {
            androidx.compose.runtime.CompositionLocalProvider(LocalFarmFactsInline provides true) {
                rows.forEachIndexed { i, (label, value) ->
                    if (i > 0) FarmRowDivider(0.dp)
                    FarmFact(label, value)
                }
            }
            if (draft.notes.isNotBlank()) {
                if (rows.isNotEmpty()) FarmRowDivider(0.dp)
                Text("Catatan", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(draft.notes, style = MaterialTheme.typography.bodyLarge)
            }
        }
        RecorderFooter(record, session)
    }
}

/** Who recorded it and how often it changed: context, not content, so it sits quietly at the end of a detail. */
@Composable
internal fun RecorderFooter(record: LocalRecord, session: FinanceSession) {
    val recorder = record.body.optString("recorded_by_name").ifBlank { record.serverBody?.optString("recorded_by_name").orEmpty() }
        .ifBlank { if (record.serverVersion == null || record.recorderId() == session.scope.accountId) session.name else "Nama pencatat belum tersedia" }
    val revisions = record.serverVersion?.let { if (it > 1) "Sudah diubah ${it - 1} kali" else "Belum pernah diubah" } ?: "Belum diterima server"
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "Pencatat: $recorder. $revisions" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        FarmIconTile(FarmIcon.Account, size = 36.dp)
        Column(Modifier.weight(1f)) {
            Text(recorder, style = MaterialTheme.typography.titleSmall)
            Text(revisions, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ReadingTile(name: String, value: String, unit: String, verdict: Verdict, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.semantics(mergeDescendants = true) { contentDescription = "$name $value $unit, ${verdict.text}".replace("  ", " ") },
        shape = FarmShape.Card, color = colors.surface, border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(FarmSpace.Medium), verticalArrangement = Arrangement.spacedBy(FarmSpace.Tiny)) {
            Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(value, style = FarmType.HeroNumber, color = colors.onSurface)
                if (unit.isNotBlank()) Text(unit, Modifier.padding(bottom = 3.dp), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f, fill = false))
            // The verdict is a word in its tone's colour, not a chip: a chip in a third of the width broke words mid-way.
            val (_, ink) = farmToneColors(verdict.tone)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(8.dp).background(if (verdict.tone == FarmTone.Muted) colors.outline else ink, androidx.compose.foundation.shape.CircleShape))
                Text(verdict.text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                    color = if (verdict.tone == FarmTone.Muted) colors.onSurfaceVariant else ink)
            }
        }
    }
}

/** The verdict tone used for the "Cek pengelola" chip and the review rows. */
internal fun verificationTone(label: String): FarmTone = when {
    label == "Sesuai" -> FarmTone.Good
    "perbaiki" in label -> FarmTone.Error
    label.startsWith("Belum") -> FarmTone.Amber
    else -> FarmTone.Muted
}
