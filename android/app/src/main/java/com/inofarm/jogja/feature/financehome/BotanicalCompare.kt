package com.inofarm.jogja.feature.financehome

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.ShellBleed
import com.inofarm.jogja.feature.auth.userMessage
import com.inofarm.jogja.feature.farmseason.HarvestSplit
import kotlinx.coroutines.CancellationException
import java.math.BigDecimal
import java.time.LocalDate

/** One season's side of the comparison; null is not known (yet). */
internal class SeasonSide(val name: String, val harvest: BigDecimal?, val saleable: BigDecimal?, val sales: BigDecimal, val cost: BigDecimal?, val spent: BigDecimal)

internal class CompareView(val options: List<Pair<String, String>>, val first: String?, val second: String?, val a: SeasonSide?, val b: SeasonSide?, val failure: String? = null)

/** Bandingkan musim (099): two seasons side by side, amounts only. */
@Composable
internal fun ComparePage(view: CompareView, pickFirst: (String) -> Unit, pickSecond: (String) -> Unit, retry: () -> Unit) {
    val c = botanical
    Column(Modifier.fillMaxSize().testTag("compare-page").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        if (view.options.size < 2 || view.a == null || view.b == null) {
            BotanicalPanel { BotanicalEmpty(Glyph.Bandingkan, "Belum bisa dibandingkan", "Butuh paling sedikit dua musim. Perbandingan muncul sesudah musim kedua dibuat.", bg = c.variant) }
            return@Column
        }
        Picker("Musim pertama", view.options, view.first, "compare-a", pickFirst)
        Spacer(Modifier.height(12.dp))
        Picker("Dibandingkan dengan", view.options, view.second, "compare-b", pickSecond)
        Row(Modifier.padding(start = 4.dp, end = 4.dp, top = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) { Key(view.a.name, c.ink); Key(view.b.name, c.leaf) }
        view.failure?.let { BotanicalBanner(it, BannerTone.Bad, Modifier.padding(top = 12.dp)); BotanicalLink("Coba lagi", "compare-retry", click = retry) }
        val unread = if (view.failure == null) "Memuat…" else "Belum dimuat"
        CompareCard("Panen", "Semua GH, layak dan cacat", view.a.harvest, view.b.harvest, unread, ::kgLabel)
        CompareCard("Panen layak", "Bisa dijual", view.a.saleable, view.b.saleable, unread, ::kgLabel)
        CompareCard("Penjualan lunas", "Uang masuk dari penjualan", view.a.sales, view.b.sales, unread, ::rupiah)
        CompareCard("Total biaya musim", "Biaya Tetap (Fix Cost) ditambah biaya variabel", view.a.cost, view.b.cost, "Belum diisi", ::rupiah)
        CompareCard("Uang keluar nyata", "Pembanding saja, bukan angka resmi", view.a.spent, view.b.spent, unread, ::rupiah)
        BotanicalHint("Laba dan rasio tidak ditampilkan, sesuai keputusan pemilik. Musim berjalan memakai angka sampai hari ini.", Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp))
    }
}

/** Three seasons or fewer fit in segments; more become chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Picker(label: String, options: List<Pair<String, String>>, picked: String?, tag: String, pick: (String) -> Unit) {
    Box(Modifier.padding(start = 4.dp, bottom = 6.dp)) { BotanicalLabel(label) }
    if (options.size <= 3 && options.all { it.second.length <= 10 } && LocalDensity.current.fontScale <= 1.3f)
        BotanicalSegments(options.map { it.second }, options.indexOfFirst { it.first == picked }, tags = options.map { "$tag-${it.first}" }) { pick(options[it].first) }
    else FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { options.forEach { (id, name) -> BotanicalChip(name, "$tag-$id", id == picked) { pick(id) } } }
}

@Composable
private fun Key(name: String, color: Color) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Box(Modifier.size(12.dp).background(color, RoundedCornerShape(3.dp))); Text(name, style = Type.tag.copy(fontSize = Type.note.fontSize), color = botanical.ink)
}

@Composable
private fun CompareCard(title: String, note: String, a: BigDecimal?, b: BigDecimal?, unknown: String, text: (BigDecimal) -> String) {
    val c = botanical
    val most = listOfNotNull(a, b).maxOrNull()?.takeIf { it.signum() > 0 } ?: BigDecimal.ONE
    BotanicalFormCard(Modifier.padding(top = 12.dp).semantics(mergeDescendants = true) {}, gap = 0.dp) {
        Text(title, style = Type.cardTitle, color = c.ink)
        BotanicalHint(note, Modifier.padding(top = 2.dp, bottom = 8.dp))
        listOf(a to c.ink, b to c.leaf).forEachIndexed { i, (value, color) ->
            Row(Modifier.padding(top = if (i == 0) 0.dp else 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SplitMeter(listOf((value ?: BigDecimal.ZERO).max(BigDecimal.ZERO) to color), Modifier.weight(1f), most)
                Text(value?.let(text) ?: unknown, Modifier.widthIn(min = 112.dp), style = Type.kvValue.copy(fontSize = Type.note.fontSize, lineHeight = 18.sp, fontFeatureSettings = "tnum"), color = c.ink, textAlign = TextAlign.End)
            }
        }
    }
}

/** Reads the harvest of the two picked seasons; the other figures are already on the Keuangan page. */
@Composable
internal fun SeasonCompareScreen(seasons: List<FarmSeasonTotals>, harvest: suspend (String) -> HarvestSplit, spent: (String) -> BigDecimal, onBack: () -> Unit) {
    val ordered = remember(seasons) { seasons.sortedWith(compareBy<FarmSeasonTotals> { it.start }.thenBy { it.name }) }
    var second by rememberSaveable { mutableStateOf((ordered.lastOrNull { it.running } ?: ordered.lastOrNull())?.id) }
    var first by rememberSaveable { mutableStateOf((ordered.lastOrNull { !it.running && it.id != second } ?: ordered.lastOrNull { it.id != second })?.id) }
    var read by remember { mutableStateOf(emptyMap<String, HarvestSplit>()) }
    var failure by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(first, second, attempt) {
        failure = null
        listOfNotNull(first, second).distinct().filter { it !in read }.forEach { id ->
            try { val value = harvest(id); read = read + (id to value) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { failure = "Panen belum bisa dimuat. ${userMessage(error)}" }
        }
    }
    fun side(id: String?) = ordered.find { it.id == id }?.let { SeasonSide(it.name, read[it.id]?.total, read[it.id]?.saleable, it.salesAmount, it.tc, spent(it.id)) }
    Column(with(ShellBleed) { Modifier.bleed(LocalShellInset.current) }.fillMaxSize()) {
        BotanicalTop("Bandingkan musim", onBack, "compare-back")
        ComparePage(CompareView(ordered.map { it.id to it.name }, first, second, side(first), side(second), failure), { first = it }, { second = it }) { attempt++ }
    }
}

/** [perSeason] is null once the useful life is over. */
internal class DepreciationAsset(val id: String, val name: String, val detail: String, val perSeason: BigDecimal?)
internal class DepreciationView(val assets: List<DepreciationAsset>, val booked: List<Pair<String, BigDecimal>>, val next: List<Pair<String, BigDecimal>>)

/** Penyusutan aset (070): what each asset costs a season and what has been booked. */
@Composable
internal fun DepreciationPage(view: DepreciationView) {
    val c = botanical
    Column(Modifier.fillMaxSize().testTag("depreciation-page").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        BotanicalBanner("Dicatat otomatis saat musim ditutup: harga beli dibagi masa manfaat, lalu dibagi 4 musim per tahun.", BannerTone.Info, icon = Glyph.Susut)
        BotanicalPanel(Modifier.padding(top = 12.dp)) {
            if (view.assets.isEmpty()) BotanicalEmpty(Glyph.Asset, "Belum ada aset", "Aset yang dibeli lewat Catat, Uang keluar, Beli aset muncul di sini dengan penyusutannya.", bg = c.sky, ink = c.onSky)
            view.assets.forEachIndexed { i, asset ->
                if (i > 0) HorizontalDivider(color = c.outline)
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.testTag("depreciation-${asset.id}").padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    BotanicalMedal(Glyph.Asset, c.sky, c.onSky)
                    Column(Modifier.weight(1f)) { Text(asset.name, style = Type.action, color = c.ink); Text(asset.detail, style = Type.linkDetail, color = c.muted) }
                    Column(horizontalAlignment = Alignment.End) { Text(asset.perSeason?.let(::rupiah) ?: "Selesai", style = Type.kvValue.copy(fontSize = Type.linkDetail.fontSize, fontFeatureSettings = "tnum"), color = c.ink)
                        Text(if (asset.perSeason == null) "masa manfaat habis" else "per musim", style = Type.caption, color = c.muted) }
                }
            }
        }
        if (view.booked.isNotEmpty() || view.next.isNotEmpty()) BotanicalFormCard(Modifier.padding(top = 12.dp), gap = 0.dp) {
            Text("Sudah dicatat", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
            BotanicalKv((view.booked + view.next).map { (name, amount) -> KvRow(name, rupiah(amount)) }, labelColor = c.ink, labelMax = 240.dp)
        }
    }
}

@Composable
internal fun DepreciationScreen(load: suspend () -> DepreciationView, refresh: Long, onBack: () -> Unit) {
    var view by remember { mutableStateOf<DepreciationView?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh, attempt) { try { view = load(); failure = null } catch (cancelled: CancellationException) { throw cancelled } catch (error: Exception) { failure = userMessage(error) } }
    Column(with(ShellBleed) { Modifier.bleed(LocalShellInset.current) }.fillMaxSize()) {
        BotanicalTop("Penyusutan aset", onBack, "depreciation-back")
        view?.let { DepreciationPage(it) } ?: Column(Modifier.padding(horizontal = 20.dp)) {
            if (failure == null) FarmSkeleton("Membaca aset…", tag = "depreciation-loading") { SkeletonRows(3, 88.dp) }
            else { BotanicalBanner(failure.orEmpty(), BannerTone.Bad); BotanicalLink("Coba lagi", "depreciation-retry") { attempt++ } }
        }
    }
}
