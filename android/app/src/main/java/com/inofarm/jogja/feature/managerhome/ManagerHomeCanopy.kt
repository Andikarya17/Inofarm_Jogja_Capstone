@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.inofarm.jogja.feature.managerhome

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.contracts.OperationalKind
import com.inofarm.jogja.core.database.LocalHistoryFilter
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.activities.domain.ActivityType
import com.inofarm.jogja.feature.expenses.moneyLabel
import com.inofarm.jogja.feature.timeLabel
import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Cash for the current WIB month on forest (mockup Beranda). Only the two recorded totals; no profit and no
 * month-over-month change. [compact] is the shorter hero under "Perlu perhatian": one title line and the two amounts.
 */
@Composable
internal fun CashHero(snapshot: HomeSnapshot, updated: String, loading: Boolean, onOpen: (HomeDestination) -> Unit, compact: Boolean = false) {
    val cash = snapshot.cash
    val from = cash.getString("from")
    val until = cash.getString("until")
    val receipts = cash.getJSONObject("receipts")
    val payments = cash.getJSONObject("payments")
    val month = LocalDate.parse(from).format(DateTimeFormatter.ofPattern("MMMM", Locale.forLanguageTag("id-ID")))
    val empty = receipts.getLong("records") + payments.getLong("records") == 0L
    val filter = LocalHistoryFilter(greenhouseId = snapshot.selection, from = from, until = until, recordState = "active")
    val open = { onOpen(HomeDestination(OperationalKind.EXPENSE, filter)) }
    FarmHeroCard(Modifier.testTag("manager-cash-hero").then(if (compact) Modifier.clip(FarmShape.Hero).clickable(role = Role.Button, onClick = open) else Modifier),
        motifAlpha = 0.16f) {
        // Read inside the hero: it runs under the forest scheme, where the muted ink is #C4CEC3.
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (compact) "Kas $month · WIB · semua greenhouse" else "Kas $month · WIB", style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = muted)
            if (!compact) Text("Semua greenhouse", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp), fontWeight = FontWeight.SemiBold)
        }
        if (empty) {
            Text("Belum ada transaksi tercatat bulan ini.", style = MaterialTheme.typography.bodyMedium)
        } else CashColumns(receipts, payments, compact)
        if (!compact) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(updated, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = muted)
            HeroPill("Lihat keuangan", open, Modifier.testTag("manager-home-finance"))
        }
    }
}

/** A quiet sage pill on the forest hero, the mockup's "Lihat keuangan". */
@Composable
internal fun HeroPill(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(onClick, modifier.heightIn(min = FarmSpace.Touch), shape = RoundedCornerShape(12.dp), color = FarmColors.Sage.copy(alpha = 0.14f),
        contentColor = FarmColors.Sage) {
        Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp), fontWeight = FontWeight.SemiBold)
        }
    }
}

/** The two recorded cash totals with the proportion bar. Meant to sit inside a forest hero. */
@Composable
internal fun CashColumns(receipts: JSONObject, payments: JSONObject, compact: Boolean = false) {
    val longest = listOf(receipts, payments).maxOf { t ->
        if (t.getLong("records") > 0) wholeRupiah(moneyLabel(t.getString("amount"))).length else 0
    }
    val stack = LocalDensity.current.fontScale > 1.3f || longest > 11
    val columns: @Composable (Modifier) -> Unit = { m ->
        HeroTotal("Penerimaan", "Penjualan lunas", receipts, m, FarmColors.Sage, compact)
        HeroTotal("Pengeluaran", "Pembayaran aktual", payments, m, ForestScheme.secondary, compact)
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (stack) Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) { columns(Modifier.fillMaxWidth()) }
        else Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) { columns(Modifier.weight(1f)) }
        val share = cashShare(receipts.optString("amount").toBigDecimalOrNull(), payments.optString("amount").toBigDecimalOrNull())
        if (share != null && !compact) Row(Modifier.fillMaxWidth().height(8.dp).clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (share.first > 0f) Box(Modifier.weight(share.first).fillMaxHeight().background(FarmColors.Sage, RoundedCornerShape(4.dp)))
            if (share.second > 0f) Box(Modifier.weight(share.second).widthIn(min = 8.dp).fillMaxHeight().background(ForestScheme.secondary, RoundedCornerShape(4.dp)))
        }
    }
}

@Composable
private fun HeroTotal(label: String, note: String, total: JSONObject, modifier: Modifier, marker: androidx.compose.ui.graphics.Color, compact: Boolean) {
    val records = total.getLong("records")
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    // Mockup: label 13, amount 24/800 (22 in the compact hero), note 12.
    val amountStyle = FarmType.HeroAmount.copy(fontSize = if (compact) 22.sp else 24.sp, lineHeight = if (compact) 28.sp else 30.sp,
        fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(8.dp).background(marker, RoundedCornerShape(4.dp)).clearAndSetSemantics {})
            Text(label, style = MaterialTheme.typography.bodySmall.copy(fontSize = if (compact) 12.5.sp else 13.sp), color = muted)
        }
        if (records > 0) {
            val full = moneyLabel(total.getString("amount"))
            // Long amounts break after a thousands dot; clipping would drop digits silently.
            Text(com.inofarm.jogja.core.design.rupiahGroupSeparator.replace(wholeRupiah(full), ".\u200B"), Modifier.clearAndSetSemantics { contentDescription = full },
                style = amountStyle)
        } else Text("Belum ada", style = amountStyle, color = muted)
        if (!compact) Text(if (records > 0) "$note · $records" else note, style = MaterialTheme.typography.bodySmall, color = muted)
    }
}

private class Shortcut(val tag: String, val label: String, val detail: String, val icon: FarmIcon, val badge: Int?, val tone: FarmTone, val onClick: () -> Unit)

/**
 * Four shortcuts to places that already exist. Revisi pengguna 11 Des 2026: they were easy to miss as small icons,
 * so they are tinted cards two by two (the same cards as the Catat sheet), above the cash summary.
 */
@Composable
internal fun HomeShortcuts(
    reviewCount: Int?, onReview: () -> Unit, onAddGreenhouse: () -> Unit, onHarvestProgress: () -> Unit, onSeasonReport: () -> Unit
) {
    val items = listOf(
        Shortcut("manager-review-inbox", "Cek catatan", "Catatan dari pekerja", FarmIcon.CheckList, reviewCount, FarmTone.Info, onReview),
        Shortcut("manager-add-greenhouse", "Tambah greenhouse", "Greenhouse baru", FarmIcon.GreenhouseAdd, null, FarmTone.Neutral, onAddGreenhouse),
        Shortcut("manager-home-harvest-progress", "Rekap panen", "Hasil per greenhouse", FarmIcon.BarChart, null, FarmTone.Good, onHarvestProgress),
        Shortcut("manager-home-season-report", "Laporan musim", "PDF dan Excel", FarmIcon.Report, null, FarmTone.Sales, onSeasonReport),
    )
    val perRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 2
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { ShortcutTile(it, Modifier.weight(1f).fillMaxHeight()) }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ShortcutTile(item: Shortcut, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val (container, ink) = farmToneColors(item.tone)
    val badge = item.badge?.takeIf { it > 0 }
    val described = if (badge != null) "${item.label}, $badge perlu dicek" else item.label
    Column(modifier.farmPressable(interaction, 0.96f).clip(FarmShape.Card).background(container, FarmShape.Card)
        .clickable(interaction, androidx.compose.material3.ripple(), role = Role.Button, onClick = item.onClick)
        .semantics(mergeDescendants = true) { contentDescription = described }.testTag(item.tag)
        .heightIn(min = 112.dp).padding(FarmSpace.Medium), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalContentColor provides ink) { FarmControlIcon(item.icon, null) }
            }
            Spacer(Modifier.weight(1f))
            badge?.let {
                Text(if (it > 99) "99+" else "$it", Modifier.background(FarmColors.Warning, FarmShape.Chip).padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.White)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Text(item.detail, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = ink)
        }
    }
}

/** One greenhouse: state tile, name, planting line, age figure, then fact chips. */
@Composable
internal fun GreenhouseCard(card: JSONObject, index: Int, outsideRange: Boolean, onClick: (androidx.compose.ui.geometry.Rect?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val id = card.getString("id")
    val name = card.getString("name")
    val period = card.getJSONObject("period")
    val state = period.text("state")
    val ready = state == "ready"
    val inactive = state == "inactive"
    val age = if (ready) period.getJSONObject("age") else null
    // Plant age as Inofarm last typed it (K6, period.manual_age), not computed from the sowing date.
    val manualAge = if (ready) period.optJSONObject("manual_age") else null
    val figure = manualAge?.let { m -> m.text("day")?.toIntOrNull()?.let { it to (m.text("basis") ?: "").uppercase() } }
    val line = when {
        ready -> listOfNotNull(period.getString("variety"), period.text("group_name")?.let { "Kelompok $it" }).joinToString(" · ")
        state == "needs_review" -> "Tanam saat ini belum dipilih"
        inactive -> "Greenhouse tidak aktif"
        else -> "Belum ada tanam saat ini"
    }
    val phase = if (ready) period.optJSONObject("phase")?.text("value") else null
    val harvest = card.optJSONObject("harvest")?.let { h ->
        BigDecimal(h.getString("weight_kg")).stripTrailingZeros().toPlainString().replace('.', ',')
    }
    val last = card.text("last_operational_at")?.let { "Catatan ${timeLabel(it)}" }
    val summary = listOfNotNull(name, line, figure?.let { "${it.first} ${it.second}" }, phase?.let { "Fase $it" },
        harvest?.let { "Panen $it kg" }, last ?: "Belum ada catatan", if (outsideRange) "PPM di luar acuan" else null).joinToString(", ")
    val interaction = remember { MutableInteractionSource() }
    val large = LocalDensity.current.fontScale > 1.3f
    // Where the card sits on screen, so the detail hero can open out of it. Read only when tapped.
    val bounds = remember { arrayOfNulls<androidx.compose.ui.geometry.Rect>(1) }
    Surface(
        Modifier.farmCardShadow().fillMaxWidth().onGloballyPositioned { bounds[0] = it.boundsInRoot() }
            .farmStaggerEntrance(index, "greenhouse-$id").farmPressable(interaction)
            .testTag("manager-greenhouse-$id")
            .clip(FarmShape.Card).clickable(interaction, androidx.compose.material3.ripple(), role = Role.Button) { onClick(bounds[0]) }
            .semantics(mergeDescendants = true) { contentDescription = summary },
        shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()
    ) {
        // Mockup Beranda card: tile, name and planting line, the age figure on the right, then the last record under a rule.
        Column(Modifier.padding(horizontal = FarmSpace.Large, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                val attention = state == "needs_review" || (!ready && !inactive)
                Box(Modifier.then(if (inactive) Modifier.graphicsAlpha(0.6f) else Modifier)) {
                    FarmIconTile(if (attention) FarmIcon.AlertTriangle else FarmIcon.Greenhouse,
                        tone = if (attention) FarmTone.Amber else if (inactive) FarmTone.Neutral else FarmTone.Good)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(line, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = colors.onSurfaceVariant,
                        maxLines = if (large) 3 else 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    if (large && figure != null) AgeFigure(figure, Alignment.Start)
                }
                if (!large && figure != null) AgeFigure(figure, Alignment.End)
            }
            // Facts the mockup sample had no data for (phase, harvest, PPM warning) stay as chips when the greenhouse has them.
            if (phase != null || harvest != null || outsideRange) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                phase?.let { FarmStatusChip("Fase $it") }
                harvest?.let { FarmStatusChip("Panen $it kg", tone = FarmTone.Good) }
                if (outsideRange) FarmStatusChip("PPM di luar acuan", tone = FarmTone.Amber)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HorizontalDivider(color = colors.surfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                    Box(Modifier.size(16.dp)) {
                        CompositionLocalProvider(LocalContentColor provides farmToneColors(FarmTone.Info).second) { FarmControlIcon(FarmIcon.Schedule, null) }
                    }
                    Text(last?.replaceFirst("Catatan ", "Catatan terakhir ") ?: "Belum ada catatan",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

private fun Modifier.graphicsAlpha(alpha: Float): Modifier = this.then(Modifier.graphicsLayer { this.alpha = alpha })

@Composable
private fun AgeFigure(figure: Pair<Int, String>, align: Alignment.Horizontal) {
    Column(horizontalAlignment = align) {
        Text(figure.first.toString(), style = FarmType.HeroNumber.copy(fontSize = 24.sp, lineHeight = 26.sp, letterSpacing = 0.sp), color = MaterialTheme.colorScheme.onSurface)
        Text(figure.second, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * One "Perlu perhatian" item as a card row (mockup Beranda): a tone tile, a bold title over a short line, and either an
 * action button or a chevron when the whole row opens something.
 */
@Composable
internal fun AttentionRow(
    title: String, detail: String, icon: FarmIcon, tone: FarmTone, modifier: Modifier = Modifier,
    action: String? = null, onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val row: @Composable RowScope.() -> Unit = {
        FarmIconTile(icon, tone = tone)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
        }
        if (action != null) Button(onClick, Modifier.heightIn(min = 40.dp), shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceVariant, contentColor = colors.onSurface),
            contentPadding = PaddingValues(horizontal = 14.dp)) {
            Text(action, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        } else Box(Modifier.size(18.dp)) {
            CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) { FarmControlIcon(FarmIcon.ChevronRight, null) }
        }
    }
    val inner = Modifier.padding(horizontal = FarmSpace.Large, vertical = 13.dp)
    if (action == null) Surface(onClick, modifier.farmCardShadow().fillMaxWidth(), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
        Row(inner, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium), content = row)
    } else Surface(modifier.farmCardShadow().fillMaxWidth(), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
        Row(inner, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium), content = row)
    }
}

/** An amber card for things that need a decision; the icon and the written title carry the meaning. */
@Composable
internal fun AttentionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val (container, onContainer) = farmToneColors(FarmTone.Amber)
    Surface(Modifier.fillMaxWidth(), shape = FarmShape.Card, color = container, contentColor = onContainer) {
        Row(Modifier.padding(FarmSpace.Medium), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            FarmControlIcon(FarmIcon.AlertTriangle, null)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                CompositionLocalProvider(LocalContentColor provides onContainer) { content() }
            }
        }
    }
}

/** Latest records in one card: a tile per kind, title, greenhouse and recorder, time on the right. */
@Composable
internal fun RecentRecords(
    records: List<JSONObject>, unreadable: Boolean, names: Map<String, String>, showAllLinks: Boolean,
    onOpen: (JSONObject) -> Unit, onAllActivities: () -> Unit, onAllHarvests: () -> Unit,
    title: String = "Catatan terbaru",
    /** A "Semua" link beside the title (mockup GH Ringkasan "Kegiatan terakhir"). */
    onAll: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.farmCardShadow().fillMaxWidth(), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
        Column(Modifier.padding(bottom = FarmSpace.Tiny)) {
            Row(Modifier.fillMaxWidth().padding(start = FarmSpace.Large, end = FarmSpace.Small, top = FarmSpace.Small), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).padding(vertical = FarmSpace.Small).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp), fontWeight = FontWeight.Bold)
                onAll?.let { TextButton(it, Modifier.heightIn(min = FarmSpace.Touch)) { Text("Semua", fontWeight = FontWeight.SemiBold) } }
            }
            if (unreadable) Caption2("Catatan terbaru belum dapat dibaca lengkap.")
            else if (records.isEmpty()) Caption2("Belum ada catatan.")
            records.forEachIndexed { index, record ->
                val type = record.text("activity_type")
                val harvest = record.text("kind") == "harvest"
                val measurement = type == ActivityType.MEASUREMENT.wire
                // One Catat kegiatan entry arrives as one record with its sections (QA 28 Nov 2026: it showed as 4-5 rows).
                val sections = record.optJSONArray("sections")?.let { array -> (0 until array.length()).map { array.optString(it) } }.orEmpty()
                val label = when {
                    harvest -> "Panen"
                    sections.size > 1 -> "Isian kegiatan · " + sections.map { when (it) { "measurement" -> "ukur"; "nutrition" -> "nutrisi"; "spray" -> "semprot"; "stage" -> "stadia"; else -> "catatan" } }.distinct().joinToString(", ")
                    else -> ActivityType.entries.find { it.wire == type }?.label ?: "Kegiatan"
                }
                val gh = record.getString("greenhouse_id")
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button) { onOpen(record) }
                        .padding(horizontal = FarmSpace.Large, vertical = FarmSpace.Small),
                    horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium), verticalAlignment = Alignment.CenterVertically
                ) {
                    // Mockup: kegiatan teal, panen sage, small 36 tiles; title 15/700.
                    FarmIconTile(if (harvest) FarmIcon.Basket else if (measurement) FarmIcon.Droplet else FarmIcon.Schedule,
                        tone = if (harvest) FarmTone.Good else FarmTone.Info, size = 36.dp, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(label, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold)
                        // Mockup: "Pengelola 1 · 18 Nov, 21.44" on one line instead of a wrapped time column.
                        val at = runCatching { java.time.Instant.parse(record.getString("occurred_at")).atZone(java.time.ZoneId.of("Asia/Jakarta"))
                            .format(java.time.format.DateTimeFormatter.ofPattern("d MMM, HH.mm", java.util.Locale.forLanguageTag("id-ID"))) }.getOrNull()
                        Text(listOfNotNull(names[gh], record.text("recorded_by_name") ?: "Pencatat belum tersedia", at).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
                    }
                    FarmControlIcon(FarmIcon.ChevronRight, null)
                }
                if (index < records.lastIndex) HorizontalDivider(color = colors.surfaceVariant)
            }
            if (showAllLinks) FlowRow(Modifier.padding(horizontal = FarmSpace.Small), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                TextButton(onClick = onAllActivities, modifier = Modifier.heightIn(min = FarmSpace.Touch)) { Text("Lihat semua kegiatan") }
                TextButton(onClick = onAllHarvests, modifier = Modifier.heightIn(min = FarmSpace.Touch)) { Text("Lihat semua panen") }
            }
        }
    }
}

@Composable
private fun Caption2(label: String) {
    Text(label, Modifier.padding(horizontal = FarmSpace.Large, vertical = FarmSpace.Small),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
