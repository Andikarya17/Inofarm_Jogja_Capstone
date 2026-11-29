@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.inofarm.jogja.feature.managerhome

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.expenses.moneyLabel
import org.json.JSONObject

/**
 * Forest header of one greenhouse (mockup GHDetail): the current planting, its group and sowing date, the plant age and
 * phase in two columns under a rule, and the planting action as a sage pill. Active or not sits in the top bar.
 */
@Composable
internal fun GreenhouseHero(selected: JSONObject, updated: String, onPeriod: () -> Unit) {
    val active = selected.optBoolean("active", true)
    val period = selected.optJSONObject("period") ?: JSONObject()
    val ready = period.text("state") == "ready"
    val phase = if (ready) period.optJSONObject("phase")?.text("value") else null
    FarmHeroCard(Modifier.testTag("manager-detail-hero")) {
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (active) "Tanam saat ini" else "Greenhouse nonaktif", style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = muted)
            when {
                ready -> {
                    Text(period.getString("variety"), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, lineHeight = 30.sp), fontWeight = FontWeight.ExtraBold)
                    Text(listOfNotNull(period.text("group_name")?.let { "Kelompok $it" }, period.text("sowing_date")?.let { "semai ${dateLabel(it)}" })
                        .joinToString(" · "), style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = muted)
                }
                period.text("state") == "needs_review" -> Text("Tanam saat ini belum dipilih", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                period.text("state") == "inactive" -> Text("Greenhouse tidak aktif", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                else -> Text("Belum ada tanam saat ini", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
        if (ready) {
            // Plant age as Inofarm last typed it (K6), not computed from the sowing date.
            val manual = period.optJSONObject("manual_age")
            val typed = manual?.let { "${(it.text("basis") ?: "").uppercase()} ${it.text("day").orEmpty()}".trim() }
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                HorizontalDivider(color = ForestScheme.onSurfaceVariant.copy(alpha = 0.22f))
                val stack = LocalDensity.current.fontScale > 1.3f
                val facts: @Composable (Modifier) -> Unit = { m ->
                    HeroFact("Umur tanaman", typed?.takeIf { it.isNotBlank() } ?: "Belum diisi", m)
                    HeroFact("Fase", phase ?: "Belum diisi", m)
                }
                if (stack) Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) { facts(Modifier.fillMaxWidth()) }
                else Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) { facts(Modifier.weight(1f)) }
            }
        }
        if (active) HeroPill(if (ready) "Ganti tanam saat ini" else "Pilih tanam saat ini", onPeriod, Modifier.testTag("manager-period-history"))
    }
}

@Composable
private fun HeroFact(label: String, value: String, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp), fontWeight = FontWeight.Bold, maxLines = 2)
    }
}

/** The current planting's harvest as a card (mockup "Panen musim ini"): sage tile, title, the kilograms on the right. */
@Composable
internal fun HarvestRow(title: String, headline: String, note: String?, tag: String = "manager-harvest-row", onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick, Modifier.farmCardShadow().fillMaxWidth().testTag(tag), shape = FarmShape.Card, color = colors.surface,
        border = farmCardEdge()) {
        Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FarmIconTile(FarmIcon.Basket, tone = FarmTone.Good, size = 36.dp, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                // A figure ("29,7 kg") sits on the right; a sentence goes under the title instead (Riwayat's Rekap panen link).
                val figure = headline.length <= 14
                Column(Modifier.weight(1f)) {
                    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (!figure) Text(headline, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
                }
                if (figure) Text(headline, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.ExtraBold)
                else Box(Modifier.size(18.dp)) { CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) { FarmControlIcon(FarmIcon.ChevronRight, null) } }
            }
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant) }
        }
    }
}

/** Month cash of one greenhouse (mockup "Keuangan bulan ini"): a dot per kind, the amounts on the right, then the links. */
@Composable
internal fun CashCard(snapshot: HomeSnapshot, onFinance: () -> Unit, onSales: () -> Unit) {
    val cash = snapshot.cash
    val receipts = cash.getJSONObject("receipts")
    val payments = cash.getJSONObject("payments")
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.farmCardShadow().fillMaxWidth(), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
        Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Keuangan bulan ini", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Caption("${dateLabel(cash.getString("from"))} – ${dateLabel(cash.getString("until"))} WIB")
            CashLine("Penerimaan", receipts, farmToneColors(FarmTone.Sales).second)
            CashLine("Pengeluaran", payments, colors.outline)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                TextButton(onClick = onFinance, modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("manager-home-finance")) { Text("Lihat keuangan") }
                TextButton(onClick = onSales, modifier = Modifier.heightIn(min = FarmSpace.Touch)) { Text("Lihat penjualan lunas") }
            }
        }
    }
}

@Composable
private fun CashLine(label: String, total: JSONObject, dot: androidx.compose.ui.graphics.Color) {
    val records = total.getLong("records")
    val amount = if (records > 0) wholeRupiah(moneyLabel(total.getString("amount"))) else "Rp0"
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        Box(Modifier.size(8.dp).background(dot, androidx.compose.foundation.shape.CircleShape))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(amount, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
    }
}

/**
 * The hero in one line, pinned with the section tabs once the full hero has scrolled away (UI audit 28 Nov 2026, U4):
 * variety, group and the plant age Inofarm last typed, on the same forest as the hero it stands for.
 */
@Composable
internal fun CompactGreenhouseHero(selected: JSONObject) {
    val period = selected.optJSONObject("period") ?: JSONObject()
    val ready = period.text("state") == "ready"
    val manual = if (ready) period.optJSONObject("manual_age") else null
    val age = manual?.let { "${(it.text("basis") ?: "").uppercase()} ${it.text("day").orEmpty()}".trim() }
    val line = if (ready) listOfNotNull(period.text("variety"), period.text("group_name")?.let { "Kelompok $it" }).joinToString(" · ")
        else "Belum ada tanam saat ini"
    MaterialTheme(colorScheme = ForestScheme, typography = MaterialTheme.typography) {
        val dark = LocalFarmTheme.current.dark
        Row(Modifier.fillMaxWidth().background(if (dark) FarmColors.ForestContainer else ForestScheme.background, FarmShape.Tile)
            .then(if (dark) Modifier.border(1.dp, ForestScheme.outlineVariant, FarmShape.Tile) else Modifier).padding(horizontal = FarmSpace.Medium, vertical = FarmSpace.Small)
            .semantics(mergeDescendants = true) {}.testTag("manager-detail-compact"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            FarmIconTile(FarmIcon.Greenhouse, tone = FarmTone.Forest, size = 32.dp)
            Text(line, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                color = ForestScheme.onBackground, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            age?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = FarmType.HeroAmount.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize), color = FarmColors.Sage)
            }
        }
    }
}

/**
 * Still outlines while the cached summary has not answered (no shimmer, DESIGN.md): the hero's section tabs and two
 * reading cards on a detail, three greenhouse cards on the list. TalkBack reads one sentence for all of it.
 */
@Composable
internal fun HomeSkeleton(detail: Boolean) {
    val shade = MaterialTheme.colorScheme.surfaceVariant
    val block: @Composable (Modifier) -> Unit = { m -> Box(m.background(shade, FarmShape.Card)) }
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "Memuat ringkasan greenhouse" }
        .testTag("manager-home-skeleton"), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        if (detail) {
            block(Modifier.fillMaxWidth().height(48.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                block(Modifier.weight(1f).height(112.dp)); block(Modifier.weight(1f).height(112.dp))
            }
            block(Modifier.fillMaxWidth().height(72.dp))
        } else repeat(3) { block(Modifier.fillMaxWidth().height(104.dp)) }
    }
}
