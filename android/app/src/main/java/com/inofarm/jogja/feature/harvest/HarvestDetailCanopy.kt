package com.inofarm.jogja.feature.harvest

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.RecorderFooter
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.harvest.domain.HarvestDraft
import com.inofarm.jogja.feature.harvest.domain.HarvestQuality
import java.math.BigDecimal
import java.math.RoundingMode

/** Cacat in the hero's split bar: the palette's dark-surface warning tone, legible on forest. */
private val DefectiveOnForest = Color(0xFFDCC28C)

/**
 * A manager's harvest detail (28 Nov 2026): the day and planting as chips, the total weight as the one large figure with
 * a Layak/Cacat split bar, one row per condition with how much of it is already sold, then the target and notes, and the
 * recorder. Workers, audits and reviews keep [HarvestFacts]' lines.
 */
@Composable
internal fun ManagerHarvestFacts(record: LocalRecord, session: FinanceSession, context: CultivationUiState) {
    val draft = runCatching { HarvestDraft.from(record.id, record.greenhouseId, record.body, record.baseVersion) }.getOrNull()
    Column(Modifier.fillMaxWidth().testTag("harvest-detail"), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        if (draft == null) {
            FarmPanel { Text("Isian panen belum dapat dibaca lengkap. Catatan tetap tersimpan.") }
            return@Column
        }
        val source = record.body.optJSONObject("reference_snapshot")
        val variety = source?.optJSONObject("variety")?.optString("name")?.takeIf { it.isNotBlank() } ?: plantingLabel(context, draft.groupId)
        val group = context.groups.find { it.optString("id") == draft.groupId }?.optString("name")?.takeIf { it.isNotBlank() && it != variety }
        Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                FarmControlIcon(FarmIcon.Calendar, null)
                Text(harvestDay(draft.date), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small), verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                variety?.let { FarmStatusChip(it, tone = FarmTone.Forest) }
                group?.let { FarmStatusChip("Kelompok $it", tone = FarmTone.Neutral) }
            }
        }
        val lines = draft.items.filter { it.sent }
        // Typed weights keep the decimal comma ("5,5"); the server's use a dot.
        fun kg(v: String) = v.trim().replace(',', '.').toBigDecimalOrNull() ?: BigDecimal.ZERO
        val total = lines.fold(BigDecimal.ZERO) { a, l -> a + kg(l.weightKg) }
        val saleable = lines.filter { it.quality == HarvestQuality.SALEABLE }.fold(BigDecimal.ZERO) { a, l -> a + kg(l.weightKg) }
        val fruits = lines.mapNotNull { it.fruitCount.trim().toLongOrNull() }.takeIf { it.isNotEmpty() }?.sum()
        // The total is the figure a manager came for; the bar says at a glance how much of it can be sold.
        FarmHeroCard(Modifier.testTag("harvest-total"), motif = false) {
            Text("Total panen", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(harvestDecimal(total.toPlainString()), style = FarmType.HeroNumber)
                Text(listOfNotNull("kg", fruits?.let { "· $it buah" }).joinToString(" "), Modifier.padding(bottom = 3.dp),
                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (total.signum() > 0) {
                val share = saleable.divide(total, 4, RoundingMode.HALF_UP).toFloat()
                val defective = total - saleable
                Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))
                    .semantics { contentDescription = "Layak ${harvestDecimal(saleable.toPlainString())} kg, cacat ${harvestDecimal(defective.toPlainString())} kg" }) {
                    if (share > 0f) Box(Modifier.weight(share).fillMaxHeight().background(FarmColors.Sage))
                    if (share < 1f) Box(Modifier.weight(1f - share).fillMaxHeight().background(DefectiveOnForest))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Large)) {
                    LegendDot(FarmColors.Sage, "Layak ${harvestDecimal(saleable.toPlainString())} kg")
                    LegendDot(DefectiveOnForest, "Cacat ${harvestDecimal(defective.toPlainString())} kg")
                }
            }
        }
        // One row per condition, with how much of it is already sold.
        val cancelled = record.body.optString("record_state") == "cancelled"
        if (lines.isNotEmpty()) FarmPanel(title = "Rincian kondisi") {
            lines.forEachIndexed { i, line ->
                if (i > 0) FarmRowDivider(0.dp)
                val balance = context.harvestBalances.find { it.optString("id") == line.id && it.optString("harvest_id") == record.id }
                    ?.takeIf { record.serverVersion != null && it.optLong("harvest_version") == record.serverVersion }
                HarvestLineRow(line.quality, line.quality?.takeIf { !line.legacy }?.label ?: line.gradeName.ifBlank { "Grade" },
                    line.weightKg, line.fruitCount, balance?.optString("available_weight_kg"), balance?.optString("sold_weight_kg"), cancelled)
            }
        }
        val target = source?.optJSONObject("harvest_target")
        if (target != null || draft.notes.isNotBlank()) FarmPanel(title = "Acuan dan catatan") {
            CompositionLocalProvider(LocalFarmFactsInline provides true) {
                target?.let { FarmFact("Target saat dicatat", (it.fruitText() ?: it.harvestAmount().ifBlank { "Tanpa jumlah buah" }) + " · versi ${it.optInt("version")}") }
            }
            if (draft.notes.isNotBlank()) {
                if (target != null) FarmRowDivider(0.dp)
                Text("Catatan", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(draft.notes, style = MaterialTheme.typography.bodyLarge)
            }
        }
        RecorderFooter(record, session)
    }
}

@Composable private fun LegendDot(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(text, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
    }
}

@Composable private fun HarvestLineRow(quality: HarvestQuality?, name: String, weight: String, count: String, available: String?, sold: String?, cancelled: Boolean) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            FarmStatusChip(name, tone = if (quality == HarvestQuality.DEFECTIVE) FarmTone.Amber else FarmTone.Good)
            Text(count.trim().takeIf { it.isNotBlank() }?.let { "$it buah" } ?: "Buah tidak dihitung", Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            Text(if (weight.isBlank()) "Bobot belum diisi" else "${harvestDecimal(weight)} kg",
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
        }
        val left = available?.toBigDecimalOrNull()
        val done = sold?.toBigDecimalOrNull()
        // A cancelled harvest holds no stock, so a "sisa 0 kg" bar would only read as sold out.
        if (cancelled) Text("Dibatalkan · tidak masuk stok penjualan", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        else if (left != null && done != null) {
            val whole = left + done
            val part = if (whole.signum() > 0) done.divide(whole, 4, RoundingMode.HALF_UP).toFloat() else 0f
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(colors.surfaceVariant)) {
                Box(Modifier.fillMaxWidth(part).fillMaxHeight().background(colors.primary))
            }
            Text("Terjual ${FarmFormat.kg(sold)} · sisa ${FarmFormat.kg(available)}",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant)
        } else Text("Sisa stok belum terbaca. Tarik ke bawah untuk memperbarui.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}
