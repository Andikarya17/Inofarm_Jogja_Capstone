package com.inofarm.jogja.feature.harvest

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.FarmInfoNote
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.harvest.domain.HarvestRecap
import com.inofarm.jogja.feature.harvest.domain.RecapRow
import com.inofarm.jogja.feature.harvest.domain.RecapTab
import com.inofarm.jogja.feature.rememberShellBar
import com.inofarm.jogja.feature.timeLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/**
 * Rekap panen for every planting group of the open seasons (manager, 29 Nov 2026): Berjalan / Selesai / Semua, a
 * greenhouse filter, and one card per group. A card opens the per-group rekap, which keeps "Tandai panen selesai".
 */
@Composable
internal fun HarvestRecapScreen(
    session: FinanceSession, ticket: Long, context: CultivationUiState, repository: HarvestRepository, syncRevision: Long,
    onBack: () -> Unit, onOpen: (greenhouse: String, group: String) -> Unit,
) {
    rememberShellBar("Rekap panen", "Semua greenhouse · musim berjalan", "Kembali ke Beranda", onBack = onBack)
    val toLoad = remember(context.groups, context.seasons) { HarvestRecap.groupsToLoad(context.groups, context.seasons) }
    var rows by remember { mutableStateOf<List<RecapRow>?>(null) }
    var failed by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var asOf by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var tab by rememberSaveable { mutableStateOf(RecapTab.RUNNING.name) }
    var greenhouse by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(toLoad, syncRevision, refresh, ticket) {
        loading = true
        val results = coroutineScope {
            toLoad.map { (group, gh) ->
                async {
                    try {
                        repository.progress(session, ticket, group).takeIf { it.optString("greenhouse_id") == gh }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                }
            }.awaitAll()
        }
        val loaded = results.filterNotNull()
        rows = loaded.map(HarvestRecap::row).sortedWith(compareBy({ it.greenhouse }, { it.title }))
        asOf = loaded.firstOrNull()?.optString("as_of")?.takeIf { it.isNotBlank() }
        failed = results.size - loaded.size
        loading = false
    }
    val all = rows.orEmpty()
    val selectedTab = RecapTab.valueOf(tab)
    val shown = HarvestRecap.filter(all, selectedTab, greenhouse)
    val today = Instant.now().atZone(ActivityDraft.WIB).toLocalDate()
    val houses = context.greenhouses.filter { gh -> all.any { it.greenhouseId == gh.optString("id") } }
    // A saved filter whose greenhouse dropped out of the list would leave no chip to clear it.
    LaunchedEffect(houses, loading) { if (greenhouse != null && !loading && rows != null && houses.none { it.optString("id") == greenhouse }) greenhouse = null }
    FarmMenuList(Modifier.testTag("harvest-recap")) {
        if (rows == null && loading) item("loading") {
            Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                repeat(3) { Box(Modifier.fillMaxWidth().height(if (it == 0) 120.dp else 168.dp).background(MaterialTheme.colorScheme.surfaceVariant, FarmShape.Card)) }
            }
        }
        if (rows != null) {
            item("hero") { RecapPad { RecapHero(shown, selectedTab, greenhouse != null) } }
            item("tabs") {
                RecapPad {
                    val scoped = HarvestRecap.filter(all, RecapTab.ALL, greenhouse)
                    // At large font the counts would split "Berjalan" mid-word; the hero still says how many.
                    val counts = androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.3f
                    fun label(name: String, n: Int) = if (counts) "$name · $n" else name
                    FarmSegmentedTabs(listOf(
                        RecapTab.RUNNING.name to label("Berjalan", scoped.count { !it.completed }),
                        RecapTab.DONE.name to label("Selesai", scoped.count { it.completed }),
                        RecapTab.ALL.name to label("Semua", scoped.size)), tab, { tab = it }, tagPrefix = "harvest-recap-tab-",
                        equalWidth = true, lifted = true)
                }
            }

            if (houses.size > 1) item("greenhouses") {
                RecapPad {
                    FarmChoiceChips("Greenhouse", greenhouse ?: "all",
                        listOf(JSONObject().put("id", "all").put("name", "Semua GH")) + houses, "harvest-recap-gh", scroll = true, showLabel = false) {
                        greenhouse = it.takeUnless { id -> id == "all" }
                    }
                }
            }
            if (loading) item("refreshing") { RecapPad { LinearProgressIndicator(Modifier.fillMaxWidth()) } }
            if (failed > 0) item("failed") {
                RecapPad {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FarmInfoNote("$failed kelompok belum bisa dimuat. Periksa koneksi lalu coba lagi.", tone = FarmTone.Amber)
                        TextButton({ refresh++ }, Modifier.heightIn(min = FarmSpace.Touch).testTag("harvest-recap-retry")) { Text("Coba lagi") }
                    }
                }
            }
            // A failed load says so above; "nothing here" would then be untrue.
            if (shown.isEmpty() && !loading && failed == 0) item("empty") {
                val place = greenhouse?.let { id -> context.greenhouses.find { it.optString("id") == id }?.optString("name") }
                FarmEmptyState(FarmIcon.Basket, when (selectedTab) {
                    RecapTab.DONE -> "Belum ada kelompok selesai" + (place?.let { " di $it" } ?: "")
                    RecapTab.RUNNING -> "Tidak ada kelompok berjalan" + (place?.let { " di $it" } ?: "")
                    RecapTab.ALL -> "Belum ada kelompok tanam"
                }, when (selectedTab) {
                    RecapTab.DONE -> "Kelompok pindah ke sini setelah ditandai selesai panen dari rinciannya."
                    else -> "Kelompok tanam di musim yang masih berjalan tampil di sini."
                }, tone = FarmTone.Good, action = if (selectedTab == RecapTab.DONE) "Lihat yang berjalan" to { tab = RecapTab.RUNNING.name } else null,
                    actionTag = "harvest-recap-empty-action")
            }
            items(shown.size, key = { shown[it].groupId }) { index ->
                val row = shown[index]
                RecapPad { RecapCard(row, today) { onOpen(row.greenhouseId, row.groupId) } }
            }
            if (shown.isNotEmpty()) item("as-of") {
                RecapPad {
                    Text(listOfNotNull(asOf?.let { "Diperbarui ${timeLabel(it)}" }, "Ketuk kartu untuk rincian dan Tandai panen selesai").joinToString(" · "),
                        Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable private fun RecapPad(content: @Composable () -> Unit) = Box(Modifier.fillMaxWidth()) { content() }

private fun kgText(value: BigDecimal) = "${harvestDecimal(value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString())} kg"

@Composable
private fun RecapHero(rows: List<RecapRow>, tab: RecapTab, filtered: Boolean) {
    val totals = HarvestRecap.totals(rows)
    FarmHeroCard(Modifier.testTag("harvest-recap-hero"), motif = false) {
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        Text(when (tab) { RecapTab.RUNNING -> "Dipanen dari kelompok berjalan"; RecapTab.DONE -> "Dipanen dari kelompok selesai"; RecapTab.ALL -> "Dipanen musim berjalan" },
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = muted)
        Text(kgText(totals.total), style = MaterialTheme.typography.headlineMedium.copy(fontSize = 30.sp, fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold)
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            HeroLegend(FarmColors.Sage, "Layak ${kgText(totals.saleable)}")
            HeroLegend(MaterialTheme.colorScheme.secondary, "Cacat ${kgText(totals.defective)}")
            // Older harvest lines carry no Layak/Cacat; they still count in the total, so they are named.
            if (totals.unknown.signum() > 0) HeroLegend(MaterialTheme.colorScheme.outline, "Belum diklasifikasi ${kgText(totals.unknown)}")
        }
        val noTarget = rows.count { !it.hasTarget }
        val houses = rows.map { it.greenhouseId }.distinct().size
        Text(listOfNotNull("${rows.size} kelompok" + (if (!filtered && houses > 1) " di $houses greenhouse" else ""),
            "$noTarget belum punya target".takeIf { noTarget > 0 }).joinToString(" · "),
            Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = muted)
    }
}

@Composable private fun HeroLegend(color: androidx.compose.ui.graphics.Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).background(color, RoundedCornerShape(4.dp)))
        Text(text, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RecapCard(row: RecapRow, today: LocalDate, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.farmCardShadow().fillMaxWidth().clip(FarmShape.Card).clickable(role = Role.Button, onClick = onClick)
        .testTag("harvest-recap-${row.groupId}"), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
        Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                FarmIconTile(FarmIcon.Basket, tone = if (row.completed) FarmTone.Neutral else FarmTone.Good)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(row.title, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold)
                    Text(listOfNotNull(row.greenhouse, if (row.group.startsWith("Kelompok", ignoreCase = true)) row.group else "Kelompok ${row.group}", row.hss(today)?.takeIf { !row.completed }?.let { "HSS $it" }).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
                }
                if (row.completed) FarmStatusChip("Selesai", tone = FarmTone.Neutral)
                else Box(Modifier.size(20.dp)) { FarmControlIcon(FarmIcon.ChevronRight, null) }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Text("Hasil", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                Text(kgText(row.totalKg), style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold)
            }
            if (row.records > 0 && row.totalKg.signum() > 0) {
                Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (row.saleableKg.signum() > 0) Box(Modifier.weight(row.saleableKg.toFloat()).fillMaxHeight().background(colors.primary))
                    if (row.defectiveKg.signum() > 0) Box(Modifier.weight(row.defectiveKg.toFloat()).fillMaxHeight().background(ForestScheme.secondary))
                    if (row.unknownKg.signum() > 0) Box(Modifier.weight(row.unknownKg.toFloat()).fillMaxHeight().background(colors.outlineVariant))
                }
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (row.saleableKg.signum() > 0 || row.unknownKg.signum() == 0) HeroLegend(colors.primary, "Layak ${kgText(row.saleableKg)}")
                    if (row.defectiveKg.signum() > 0 || row.unknownKg.signum() == 0) HeroLegend(ForestScheme.secondary, "Cacat ${kgText(row.defectiveKg)}")
                    if (row.unknownKg.signum() > 0) HeroLegend(colors.outlineVariant, "Belum diklasifikasi ${kgText(row.unknownKg)}")
                }
            } else Text("Belum ada panen.", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
            when {
                !row.hasTarget -> FarmInfoNote("Target belum ada. Atur dari rincian kelompok atau Kelola.", tone = FarmTone.Amber)
                row.achievementPercent != null || row.weightAchievementPercent != null -> {
                    HorizontalLine()
                    val byFruit = row.achievementPercent != null
                    val percent = row.achievementPercent ?: row.weightAchievementPercent!!
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth()) {
                            Text(if (byFruit) "Capaian dari target ${row.targetFruit} buah" else "Capaian dari target ${row.targetKg?.let(::kgText)}",
                                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = colors.onSurfaceVariant)
                            Text("$percent%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        }
                        Box(Modifier.fillMaxWidth().height(6.dp).background(colors.surfaceVariant, RoundedCornerShape(3.dp))) {
                            Box(Modifier.fillMaxWidth((percent.coerceIn(0, 100)) / 100f).fillMaxHeight().background(colors.primary, RoundedCornerShape(3.dp)))
                        }
                        if (byFruit) row.differenceFruit?.let { diff ->
                            Text("${row.saleableFruit ?: 0} buah layak · " + when {
                                diff > 0 -> "selisih $diff buah"; diff < 0 -> "melampaui ${-diff} buah"; else -> "target tercapai"
                            }, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
                        }
                    }
                }
                else -> Text("Capaian belum bisa dihitung: jumlah buah belum lengkap.", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = colors.onSurfaceVariant)
            }
            if (row.completed) Text(listOfNotNull("Selesai", row.completedAt?.let(::timeLabel), row.completedBy).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
        }
    }
}

@Composable private fun HorizontalLine() = Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.surfaceVariant))
