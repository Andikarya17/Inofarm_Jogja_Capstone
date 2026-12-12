package com.inofarm.jogja.feature

import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.unit.sp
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
        // Mockup DetailKegiatan: the readings as the page's one dark block, the first reading large and the rest beside.
        val moment = com.inofarm.jogja.feature.activities.MeasureMoments[draft.measurementMoment]
        val readings = listOfNotNull(
            draft.ec.takeIf { it.isNotBlank() }?.let { Triple("EC", measureText(it) to "mS/cm", verdictOf(checks?.optJSONObject("manual_ec"))) },
            draft.ppm.takeIf { it.isNotBlank() }?.let { Triple("PPM", measureText(it) to "ppm", verdictOf(checks?.optJSONObject("manual_ppm"))) },
            draft.ph.takeIf { it.isNotBlank() }?.let { Triple("pH", measureText(it) to "", verdictOf(checks?.optJSONObject("manual_ph"))) },
        )
        if (readings.isNotEmpty()) {
            ReadingHero(readings, moment)
            // The same "no target yet" reason under every reading said one thing three times; it is said once.
            // Only the readings on screen: a pH that was never typed explained "Nilai aktual belum diisi" under EC and PPM.
            val shownKeys = buildSet { if (draft.ec.isNotBlank()) add("manual_ec"); if (draft.ppm.isNotBlank()) add("manual_ppm"); if (draft.ph.isNotBlank()) add("manual_ph") }
            val reasons = checks?.let { c -> c.keys().asSequence().filter { it in shownKeys }.mapNotNull { c.optJSONObject(it)?.optJSONArray("reasons") }
                .flatMap { a -> (0 until a.length()).map { a.getString(it) } }.distinct().toList() }.orEmpty()
            if (reasons.isNotEmpty()) Text(reasons.joinToString(" "), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // Everything else as rows with a tile: label small above, value bold (mockup `.rt` with span then b).
        val rows = buildList<DetailRow> {
            if (draft.ageBasis.isNotBlank()) add(DetailRow(FarmIcon.Leaf, FarmTone.Good, "Umur tanaman", "${draft.ageBasis.uppercase()} ${draft.ageDay}"))
            add(DetailRow(FarmIcon.Greenhouse, FarmTone.Neutral, if (draft.greenhouseLevel) "Greenhouse" else "Varietas", if (draft.greenhouseLevel) (context.greenhouses.find { it.optString("id") == draft.greenhouseId }?.optString("name") ?: "Greenhouse") else com.inofarm.jogja.feature.harvest.varietyName(context,
                context.groups.find { it.optString("id") == draft.groupId }) ?: "Satu varietas"))
            if (readings.isEmpty() && moment != null) add(DetailRow(FarmIcon.Droplet, FarmTone.Info, "Momen ukur", moment))
            if (draft.skipped) add(DetailRow(FarmIcon.AlertTriangle, FarmTone.Amber, "Dilewati", draft.skippedReason.ifBlank { "Tanpa alasan tercatat" }))
            if (draft.sprayDate.isNotBlank()) add(DetailRow(FarmIcon.Spray, FarmTone.Info, "Disemprot",
                "${dayText(draft.sprayDate)} · ${com.inofarm.jogja.feature.activities.SprayPeriods[draft.sprayPeriod].orEmpty()}".trimEnd(' ', '·')))
            draft.materials.forEach { m ->
                val name = context.materials.find { it.optString("id") == m.materialId }?.optString("name") ?: m.name.trim().ifBlank { "Bahan" }
                add(DetailRow(FarmIcon.Flask, FarmTone.Good, name, if (m.quantity.isBlank()) "Dosis tidak dicatat"
                    else "${measureText(m.quantity)} ${context.units.find { it.optString("id") == m.unitId }?.optString("name") ?: m.unitName}".trim()))
            }
            draft.observations.filterValues { it.isNotBlank() }.forEach { (field, value) -> add(DetailRow(FarmIcon.BarChart, FarmTone.Info, field.label, "$value ${field.unit}".trim())) }
            if (draft.stage.isNotBlank()) add(DetailRow(FarmIcon.Leaf, FarmTone.Good, "Stadia/Fase", draft.stage))
            if (draft.notes.isNotBlank()) add(DetailRow(FarmIcon.Edit, FarmTone.Neutral, "Catatan", draft.notes, note = true))
        }
        DetailRows(rows)
        RecorderFooter(record, session)
    }
}

private data class DetailRow(val icon: FarmIcon, val tone: FarmTone, val label: String, val value: String, val note: Boolean = false)

@Composable
private fun DetailRows(rows: List<DetailRow>) {
    if (rows.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().farmCardShadow().testTag("activity-detail-rows"), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
        Column {
            rows.forEachIndexed { i, row ->
                if (i > 0) HorizontalDivider(color = colors.surfaceVariant)
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FarmIconTile(row.icon, tone = row.tone, size = 36.dp, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(row.label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
                        Text(row.value, style = if (row.note) MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp)
                            else MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = if (row.note) FontWeight.Medium else FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** Mockup DetailKegiatan hero: the first reading large with its moment, the others in a row under a rule, each with its verdict. */
@Composable
private fun ReadingHero(readings: List<Triple<String, Pair<String, String>, Verdict>>, moment: String?) {
    FarmHeroCard(Modifier.testTag("activity-detail-readings"), motif = false) {
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        val (name, value, verdict) = readings.first()
        Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "$name ${value.first} ${value.second}, ${verdict.text}".replace("  ", " ") },
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(listOfNotNull(name, moment?.lowercase()).joinToString(" · "), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = muted)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(value.first, style = FarmType.HeroNumber)
                if (value.second.isNotBlank()) Text(value.second, Modifier.padding(bottom = 5.dp), style = MaterialTheme.typography.labelMedium, color = muted)
            }
            VerdictLine(verdict)
        }
        if (readings.size > 1) {
            HorizontalDivider(color = FarmColors.ForestPill)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                readings.drop(1).forEach { (other, reading, check) ->
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = "$other ${reading.first} ${reading.second}, ${check.text}".replace("  ", " ") },
                        verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(other, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = muted)
                        Text("${reading.first} ${reading.second}".trim(), style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold)
                        VerdictLine(check)
                    }
                }
                if (readings.size == 2) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun VerdictLine(verdict: Verdict) {
    // On the forest hero a verdict reads in the light tones: sage for within range, amber-light for outside.
    val ink = when (verdict.tone) {
        FarmTone.Good -> FarmColors.Sage
        FarmTone.Error -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).background(ink, androidx.compose.foundation.shape.CircleShape))
        Text(verdict.text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = ink)
    }
}

/** Who recorded it and how often it changed: context, not content, so it sits quietly at the end of a detail. */
@Composable
internal fun RecorderFooter(record: LocalRecord, session: FinanceSession) {
    val recorder = record.body.optString("recorded_by_name").ifBlank { record.serverBody?.optString("recorded_by_name").orEmpty() }
        .ifBlank { if (record.serverVersion == null || record.recorderId() == session.scope.accountId) session.name else "Nama pencatat belum tersedia" }
    val revisions = record.serverVersion?.let { if (it > 1) "Sudah diubah ${it - 1} kali" else "Belum pernah diubah" } ?: "Belum tersimpan"
    // Mockup DetailKegiatan: the recorder as a row in a card, like the facts above it.
    Surface(Modifier.fillMaxWidth().farmCardShadow(), shape = FarmShape.Card, color = MaterialTheme.colorScheme.surface, border = farmCardEdge()) {
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "Pencatat: $recorder. $revisions" }.padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FarmIconTile(FarmIcon.Account, size = 36.dp, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(recorder, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold)
                Text(revisions, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ReadingTile(name: String, value: String, unit: String, verdict: Verdict, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.farmCardShadow().semantics(mergeDescendants = true) { contentDescription = "$name $value $unit, ${verdict.text}".replace("  ", " ") },
        shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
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
