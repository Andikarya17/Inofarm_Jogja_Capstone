package com.inofarm.jogja.feature.farmseason

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.rememberShellBar
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Ringkasan panen per musim (Fase 4, artboard RingkasanPanen): Layak and Cacat kg of one farm season, a stacked bar per
 * greenhouse and each greenhouse's varieties. Chips switch between every farm season, closed ones marked "selesai".
 */
@Composable
internal fun FarmHarvestSummaryScreen(
    session: FinanceSession, ticket: Long, repository: FarmSeasonRepository, seasons: List<FarmSeason>, initial: String, onBack: () -> Unit,
    today: LocalDate = LocalDate.now(ZoneId.of("Asia/Jakarta")),
) {
    var seasonId by remember(initial) { mutableStateOf(initial) }
    var summary by remember(seasonId) { mutableStateOf<FarmHarvestSummary?>(null) }
    var failure by remember(seasonId) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(seasonId, attempt) {
        try {
            summary = repository.harvestDetail(session, ticket, seasonId); failure = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure = if (error is IOException) "Butuh koneksi untuk memuat ringkasan panen. Periksa internet lalu coba lagi." else FarmSeasonErrors.message(error)
        }
    }
    val season = seasons.find { it.id == seasonId }
    val inBar = rememberShellBar("Ringkasan panen", "Per musim", "Kembali ke halaman musim", "farm-harvest-back", onBack = onBack)
    Column(Modifier.fillMaxWidth().testTag("farm-harvest-screen")) {
        if (!inBar) Row(Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).padding(horizontal = FarmSpace.Tiny), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack, Modifier.testTag("farm-harvest-back")) { FarmControlIcon(FarmIcon.ChevronLeft, "Kembali ke halaman musim") }
            Column(Modifier.weight(1f).padding(vertical = FarmSpace.Small)) {
                Text("Ringkasan panen", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Per musim", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = if (inBar) 0.dp else FarmSpace.Page)
            .padding(top = FarmSpace.Tiny, bottom = FarmSpace.Section), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SeasonChipRow(seasons, seasonId) { seasonId = it }
            val shown = summary
            when {
                shown != null -> {
                    SummaryHero(season?.name ?: "musim ini", shown)
                    GreenhouseBars(shown)
                    shown.greenhouses.forEach { GreenhouseCard(it, season?.open == true, today) }
                    if (seasons.size > 1) Text("Pilih musim lain di atas untuk membandingkan hasil antar musim.", Modifier.padding(horizontal = FarmSpace.Tiny),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                failure != null -> FarmEmptyState(FarmIcon.Basket, "Ringkasan panen belum bisa dibuka", failure.orEmpty(), tone = FarmTone.Amber,
                    action = "Coba lagi" to { failure = null; attempt++ }, actionTag = "farm-harvest-retry")
                else -> Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "Memuat ringkasan panen" }, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(3) { Box(Modifier.fillMaxWidth().height(120.dp).background(MaterialTheme.colorScheme.surfaceVariant, FarmShape.Card)) }
                }
            }
        }
    }
}

/** Every farm season, newest start first; closed ones read "· selesai" (same chips as Keuangan). */
@Composable
private fun SeasonChipRow(seasons: List<FarmSeason>, selected: String, onSelect: (String) -> Unit) {
    val ordered = seasons.sortedWith(compareByDescending<FarmSeason> { it.startDate }.thenBy { it.name })
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        ordered.forEach { season ->
            val on = season.id == selected
            Surface({ if (!on) onSelect(season.id) }, Modifier.widthIn(max = 240.dp).then(if (on) Modifier else Modifier.farmCardShadow(RoundedCornerShape(16.dp)))
                .heightIn(min = FarmSpace.Touch).semantics { this.selected = on }.testTag("farm-harvest-season-${season.id}"),
                shape = RoundedCornerShape(16.dp), color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                contentColor = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) {
                Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
                    Text(if (season.open) season.name else "${season.name} · selesai", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun SummaryHero(name: String, summary: FarmHarvestSummary) {
    FarmHeroCard(Modifier.testTag("farm-harvest-hero").semantics(mergeDescendants = true) {}) {
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Panen $name", style = MaterialTheme.typography.labelLarge, color = muted)
            Text(FarmFormat.kg(summary.total.toPlainString()), Modifier.testTag("farm-harvest-total"),
                style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            HeroSwatch(FarmColors.Sage, "Layak ${FarmFormat.kg(summary.saleable.toPlainString())}")
            HeroSwatch(DefectiveAmber, "Cacat ${FarmFormat.kg(summary.defective.toPlainString())}")
            if (summary.unknown.signum() > 0) HeroSwatch(UngradedGrey, "Belum dinilai ${FarmFormat.kg(summary.unknown.toPlainString())}")
        }
        Text("${summary.greenhouses.size} greenhouse · ${summary.harvestedGreenhouses} sudah panen · stok belum terjual ${unsoldText(summary.unsoldSaleable, summary.unsoldDefective)}",
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = muted)
    }
}

/** Cacat in this screen, from the mockup (#DCC28C); the forest scheme's secondary. */
private val DefectiveAmber = Color(0xFFDCC28C)

/** Harvest from before Layak/Cacat was recorded: one grey that reads on the forest hero and on the light card alike. */
private val UngradedGrey = Color(0xFF9DA89A)

@Composable
private fun HeroSwatch(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).background(color, RoundedCornerShape(4.dp)))
        Text(label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Mockup "Hasil per greenhouse": Layak (brand) and Cacat (amber) side by side, scaled to the greenhouse with the most kg. */
@Composable
private fun GreenhouseBars(summary: FarmHarvestSummary) {
    if (summary.greenhouses.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    // Mockup Ringkasan panen: Cacat is the same pale amber in the hero, the bars and the legend.
    val defective = DefectiveAmber
    // At large font sizes a 56 dp label cuts the greenhouse name, so the name sits above its bar instead.
    val stacked = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    val spoken = summary.greenhouses.joinToString(", ") { gh ->
        if (gh.harvested) "${gh.name} ${FarmFormat.kg(gh.total.toPlainString())}, Layak ${FarmFormat.kg(gh.saleable.toPlainString())}, Cacat ${FarmFormat.kg(gh.defective.toPlainString())}" +
            (if (gh.unknown.signum() > 0) ", belum dinilai ${FarmFormat.kg(gh.unknown.toPlainString())}" else "")
        else "${gh.name} belum panen"
    }
    Surface(Modifier.farmCardShadow().fillMaxWidth().testTag("farm-harvest-bars"), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
        Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Hasil per greenhouse", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp), fontWeight = FontWeight.Bold)
            Column(Modifier.semantics(mergeDescendants = true) { contentDescription = spoken }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                summary.greenhouses.zip(summary.barShares()).forEach { (gh, share) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (stacked) Text(gh.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (!stacked) Text(gh.name, Modifier.width(56.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(Modifier.weight(1f).height(14.dp).background(colors.surfaceVariant, RoundedCornerShape(4.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (share.first > 0f) Box(Modifier.fillMaxWidth(share.first.coerceIn(0f, 1f)).fillMaxHeight().background(colors.primary, RoundedCornerShape(4.dp)))
                                val rest = 1f - share.first
                                if (share.second > 0f && rest > 0f) Box(Modifier.fillMaxWidth((share.second / rest).coerceIn(0f, 1f)).fillMaxHeight().background(defective, RoundedCornerShape(4.dp)))
                                val left = 1f - share.first - share.second
                                if (share.third > 0f && left > 0f) Box(Modifier.fillMaxWidth((share.third / left).coerceIn(0f, 1f)).fillMaxHeight().background(UngradedGrey, RoundedCornerShape(4.dp)))
                            }
                            Text(if (gh.harvested) FarmFormat.kg(gh.total.toPlainString()) else "Belum", Modifier.widthIn(min = 64.dp),
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant,
                                textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Large)) {
                LegendDot(colors.primary, "Layak"); LegendDot(defective, "Cacat")
                if (summary.unknown.signum() > 0) LegendDot(UngradedGrey, "Belum dinilai")
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).background(color, RoundedCornerShape(3.dp)))
        Text(label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One greenhouse: its kg, sowing date and what the harvest is doing, then a row per variety. */
@Composable
private fun GreenhouseCard(gh: GreenhouseHarvest, seasonOpen: Boolean, today: LocalDate) {
    val colors = MaterialTheme.colorScheme
    val sowing = gh.sowingDates.firstOrNull()
    val state = when {
        gh.harvested -> if (seasonOpen && gh.status == "open") "panen berjalan" else "panen selesai"
        sowing != null && seasonOpen && !sowing.isAfter(today) -> "HSS ${ChronoUnit.DAYS.between(sowing, today) + 1}"
        else -> null
    }
    val sub = listOfNotNull(sowing?.let { "Semai ${FarmFormat.dayMonth(it)}" }, state).joinToString(" · ").ifBlank { null }
    Surface(Modifier.farmCardShadow().fillMaxWidth().testTag("farm-harvest-gh-${gh.id}"), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
        Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val pill: @Composable () -> Unit = {
                Box(Modifier.background(colors.surfaceVariant, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text(gh.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            val figures: @Composable (Modifier) -> Unit = { m ->
                Column(m) {
                    Text(if (gh.harvested) FarmFormat.kg(gh.total.toPlainString()) else "Belum ada panen", style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold)
                    sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
                }
            }
            // At large font sizes the name pill leaves the figures a sliver, so the pill sits above them instead.
            if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f)
                Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(8.dp)) { pill(); figures(Modifier) }
            else Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pill(); figures(Modifier.weight(1f))
            }
            gh.varieties.filter { it.total.signum() > 0 }.forEach { variety ->
                HorizontalDivider(color = colors.surfaceVariant)
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(variety.name.ifBlank { "Varietas belum tercatat" }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        Text("Layak ${FarmFormat.kg(variety.saleable.toPlainString())} · Cacat ${FarmFormat.kg(variety.defective.toPlainString())}" +
                            (if (variety.unknown.signum() > 0) " · Belum dinilai ${FarmFormat.kg(variety.unknown.toPlainString())}" else ""),
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant)
                    }
                    Text(FarmFormat.kg(variety.total.toPlainString()), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

