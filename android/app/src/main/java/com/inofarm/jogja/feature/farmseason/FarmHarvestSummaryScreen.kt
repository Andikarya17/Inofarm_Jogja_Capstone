package com.inofarm.jogja.feature.farmseason

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.ShellBleed
import com.inofarm.jogja.feature.financehome.SplitMeter
import com.inofarm.jogja.feature.rememberShellBar
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private val HeroNote = Color(0xFFC9D9B0)
private val DefectColor = Color(0xFFE0A23A)
private val UnratedColor = Color(0xFF9DA89A)

private fun kg(value: BigDecimal) = FarmFormat.kg(value.toPlainString())
private fun parts(saleable: BigDecimal, defective: BigDecimal, unknown: BigDecimal) = listOfNotNull("Layak ${kg(saleable)}", "Cacat ${kg(defective)}", if (unknown.signum() > 0) "Belum dinilai ${kg(unknown)}" else null)

/** Ringkasan panen (121, 122): Layak, Cacat and Belum dinilai of one season, per greenhouse and variety. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HarvestSummaryPage(seasons: List<Pair<String, String>>, selected: String, name: String, open: Boolean, summary: FarmHarvestSummary?, failure: String?, today: LocalDate, pick: (String) -> Unit, retry: () -> Unit) {
    val c = botanical
    Column(Modifier.fillMaxSize().testTag("farm-harvest-screen").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { seasons.forEach { (id, label) -> BotanicalChip(label, "farm-harvest-season-$id", id == selected) { pick(id) } } }
        Spacer(Modifier.height(12.dp))
        if (summary == null) {
            if (failure == null) FarmSkeleton("Memuat ringkasan panen…", tag = "farm-harvest-loading") { SkeletonBlock(150.dp); SkeletonBlock(240.dp) }
            else BotanicalPanel { BotanicalEmpty(Glyph.Cloudoff, "Ringkasan panen belum bisa dibuka", failure, bg = c.honey, ink = c.onHoney) { BotanicalButton("Coba lagi", "farm-harvest-retry", outline = true, compact = true, click = retry) } }
            return@Column
        }
        Column(Modifier.fillMaxWidth().background(c.cash, RoundedCornerShape(26.dp)).testTag("farm-harvest-hero").padding(horizontal = 20.dp, vertical = 18.dp)) {
            Text("Panen $name", style = Type.note, color = HeroSoft)
            Text(kg(summary.total), Modifier.padding(top = 2.dp), style = Type.total.copy(fontSize = 30.sp, lineHeight = 43.sp), color = HeroInk)
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                parts(summary.saleable, summary.defective, summary.unknown).forEachIndexed { i, text ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Box(Modifier.size(10.dp).background(listOf(Color(0xFF9CBF6B), DefectColor, Color(0xFFC9CFC4))[i], RoundedCornerShape(3.dp)))
                        Text(text, style = Type.note.copy(fontFeatureSettings = "tnum"), color = HeroInk)
                    }
                }
            }
            Text("${summary.greenhouses.size} greenhouse, ${summary.harvestedGreenhouses} sudah panen", Modifier.padding(top = 10.dp), style = Type.caption, color = HeroNote)
            val left = summary.unsoldSaleable + (summary.unsoldDefective ?: BigDecimal.ZERO)
            if (left.signum() > 0) Text("Belum terjual: layak ${kg(summary.unsoldSaleable)}" + summary.unsoldDefective?.let { ", cacat ${kg(it)}" }.orEmpty(), Modifier.padding(top = 2.dp), style = Type.caption, color = HeroNote)
        }
        BotanicalPanel(Modifier.padding(top = 12.dp)) {
            Text("Hasil per greenhouse", Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp).semantics { heading() }, style = Type.cardTitle, color = c.ink)
            if (summary.greenhouses.isEmpty()) Text("Belum ada greenhouse di musim ini. Masukkan dari halaman musim.", Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp), style = Type.note, color = c.muted)
            val most = summary.greenhouses.maxOfOrNull { it.total }?.takeIf { it.signum() > 0 } ?: BigDecimal.ONE
            summary.greenhouses.forEachIndexed { i, house -> if (i > 0) HorizontalDivider(color = c.outline); HouseHarvest(house, open, most, today) }
        }
        BotanicalHint(if (summary.unknown.signum() > 0) "Belum dinilai berasal dari panen yang dicatat sebelum pilihan Layak dan Cacat ada."
            else "Pilih musim lain di atas untuk membandingkan hasilnya. Panjang batang dibandingkan dengan GH yang panennya terbanyak.", Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp))
    }
}

@Composable
private fun HouseHarvest(house: GreenhouseHarvest, open: Boolean, most: BigDecimal, today: LocalDate) {
    val c = botanical
    Column(Modifier.fillMaxWidth().testTag("farm-harvest-gh-${house.id}").padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp)) {
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(house.name, Modifier.weight(1f).alignByBaseline(), style = Type.action, color = c.ink)
            if (house.harvested) Text(kg(house.total), Modifier.alignByBaseline(), style = Type.heading, color = c.ink) else BotanicalTag("Belum panen", modifier = Modifier.alignByBaseline())
        }
        val sowing = house.sowingDates.firstOrNull()
        Text(when {
            sowing == null -> "Belum mulai semai"
            sowing.isAfter(today) -> "Rencana semai ${dayMonthLabel(sowing)}"
            house.harvested -> "Semai ${dayMonthLabel(sowing)} · ${if (open && house.status == "open") "panen berjalan" else "panen selesai"}"
            open -> "Semai ${dayMonthLabel(sowing)} · HSS ${ChronoUnit.DAYS.between(sowing, today) + 1}"
            else -> "Semai ${dayMonthLabel(sowing)}"
        }, Modifier.padding(top = 2.dp), style = Type.note, color = c.muted)
        if (house.harvested) SplitMeter(listOf(house.saleable to c.leaf, house.defective to DefectColor, house.unknown to UnratedColor), Modifier.padding(top = 8.dp), most)
        house.varieties.filter { it.total.signum() > 0 }.forEach { v ->
            Row(Modifier.fillMaxWidth().padding(top = 12.dp).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(v.name.ifBlank { "Varietas belum tercatat" }, style = Type.noteStrong, color = c.ink)
                    Text(parts(v.saleable, v.defective, v.unknown).joinToString(" · "), style = Type.linkDetail.copy(fontFeatureSettings = "tnum"), color = c.muted)
                }
                Text(kg(v.total), style = Type.noteStrong.copy(fontFeatureSettings = "tnum"), color = c.ink)
            }
        }
    }
}

/** Reads the harvest of the picked season from the server; every season of the farm can be picked. */
@Composable
internal fun FarmHarvestSummaryScreen(session: FinanceSession, ticket: Long, repository: FarmSeasonRepository, seasons: List<FarmSeason>, initial: String, onBack: () -> Unit, today: LocalDate = LocalDate.now(ZoneId.of("Asia/Jakarta"))) {
    var seasonId by remember(initial) { mutableStateOf(initial) }
    var summary by remember(seasonId) { mutableStateOf<FarmHarvestSummary?>(null) }
    var failure by remember(seasonId) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(seasonId, attempt) {
        try { summary = repository.harvestDetail(session, ticket, seasonId); failure = null }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { failure = if (error is IOException) "Butuh koneksi untuk memuat ringkasan. Periksa internet lalu coba lagi." else FarmSeasonErrors.message(error) }
    }
    val season = seasons.find { it.id == seasonId }
    val chips = remember(seasons) { seasons.sortedWith(compareByDescending<FarmSeason> { it.open }.thenByDescending { it.startDate }).map { it.id to if (it.open) it.name else "${it.name} · selesai" } }
    rememberShellBar("Ringkasan panen", null, "Kembali ke halaman musim", "farm-harvest-back", onBack = onBack)
    Box(with(ShellBleed) { Modifier.bleed(LocalShellInset.current) }.fillMaxSize()) {
        HarvestSummaryPage(chips, seasonId, season?.name ?: "musim", season?.open == true, summary, failure, today, { seasonId = it }) { failure = null; attempt++ }
    }
}
