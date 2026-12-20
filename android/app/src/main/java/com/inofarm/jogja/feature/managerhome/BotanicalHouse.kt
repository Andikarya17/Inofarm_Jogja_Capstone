package com.inofarm.jogja.feature.managerhome

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.activities.BotanicalPair
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.harvest.HarvestMeter
import com.inofarm.jogja.feature.harvest.kgText
import com.inofarm.jogja.feature.harvest.varietyName
import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CardInk = Color(0xFFF6F1E4)
private val CardSoft = Color(0xFFDCE6CB)
private val CardEdge = Color(0xFFC9D9B0)

internal enum class HouseState { Growing, Planned, Empty, Review, Inactive }

/** One planting of the greenhouse for the Panen tab. */
internal class HouseGroup(val id: String, val name: String, val detail: String, val done: Boolean, val good: BigDecimal, val bad: BigDecimal,
    val unknown: BigDecimal, val target: String?) {
    val total: BigDecimal get() = good + bad + unknown
}

internal class HouseCounts(val varieties: Int, val season: String, val schedules: Int, val targets: Int, val materials: Int, val units: String, val grades: String)

internal class HouseCost(val season: String, val fixed: BigDecimal?, val variable: BigDecimal?) {
    val total: BigDecimal? get() = if (fixed == null && variable == null) null else (fixed ?: BigDecimal.ZERO) + (variable ?: BigDecimal.ZERO)
}

/** Everything the greenhouse page shows, already worded. */
internal class HouseView(val id: String, val name: String, val variety: String?, val state: HouseState, val seasonLine: String, val moved: String? = null,
    val age: String? = null, val ageNote: String? = null, val phase: String? = null, val sowingDate: String? = null,
    val ec: String? = null, val ppm: String? = null, val reading: String = "Belum ada pengukuran", val readToday: Boolean = false,
    val lastActivity: String = "Belum ada", val harvest: String = "Belum panen, target belum ditetapkan", val cost: HouseCost? = null,
    val groups: List<HouseGroup> = emptyList(), val counts: HouseCounts? = null,
    /** Already in a running season, so only Mulai semai is left. */
    val joined: Boolean = false)

internal class HouseActions(val back: () -> Unit, val switchPlanting: () -> Unit, val sow: () -> Unit, val measure: () -> Unit, val trend: () -> Unit,
    val record: () -> Unit, val group: (String) -> Unit, val recap: () -> Unit, val rename: () -> Unit, val variety: () -> Unit, val seasons: () -> Unit,
    val schedules: () -> Unit, val targets: () -> Unit, val materials: () -> Unit, val units: () -> Unit, val grades: () -> Unit, val turnOff: () -> Unit,
    val activate: () -> Unit, val delete: () -> Unit)

private val indonesian = Locale.forLanguageTag("id-ID")
internal fun longDay(date: String?): String? = date?.let { runCatching { com.inofarm.jogja.core.design.dateLabel(LocalDate.parse(it)) }.getOrNull() }
internal fun midDay(date: LocalDate): String = date.format(DateTimeFormatter.ofPattern("d MMM yyyy", indonesian))

/** The dark card on top: season and sowing, age and phase as last typed, and "Ganti tanam saat ini". */
@Composable
internal fun HouseHero(view: HouseView, switchPlanting: () -> Unit, enabled: Boolean = true) {
    Column(Modifier.fillMaxWidth().background(botanical.cash, RoundedCornerShape(26.dp)).padding(horizontal = 20.dp, vertical = 18.dp).testTag("manager-detail-hero")) {
        Text(view.seasonLine, style = Type.note, color = CardSoft)
        view.moved?.let { Text(it, Modifier.padding(top = 2.dp), style = Type.note, color = CardSoft) }
        Spacer(Modifier.height(12.dp))
        BotanicalPair({
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text("Umur terakhir dicatat", style = Type.note, color = CardSoft)
                Text(view.age ?: if (view.state == HouseState.Empty) "Belum ditanam" else "Belum dicatat", Modifier.padding(top = 2.dp), style = Type.amount, color = CardInk)
                view.ageNote?.let { Text(it, style = Type.caption, color = CardEdge) }
            }
        }, {
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text("Fase", style = Type.note, color = CardSoft)
                Text(view.phase ?: "–", Modifier.padding(top = 2.dp), style = Type.amount, color = CardInk)
            }
        })
        if (view.state == HouseState.Growing || view.state == HouseState.Review) {
            val shape = RoundedCornerShape(14.dp)
            Row(Modifier.padding(top = 14.dp).heightIn(min = 44.dp).clip(shape).border(1.5.dp, CardEdge, shape).testTag("manager-period-history")
                .clickable(enabled = enabled, role = Role.Button, onClick = switchPlanting).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Glyph.Tunas.Draw(18, CardInk, line = true)
                Text(if (view.state == HouseState.Review) "Pilih tanam saat ini" else "Ganti tanam saat ini", style = Type.action, color = CardInk)
            }
        }
    }
}

internal val HouseTabs = listOf(Triple("summary", "Ringkasan", Glyph.Home), Triple("activity", "Kegiatan", Glyph.Activity), Triple("harvest", "Panen", Glyph.Harvest),
    Triple("finance", "Keuangan", Glyph.Wallet), Triple("settings", "Pengaturan", Glyph.Kelola))

@Composable
internal fun HouseTabRow(selected: String, pick: (String) -> Unit) {
    val c = botanical
    val shape = RoundedCornerShape(20.dp)
    // The labels stay on one line; larger system fonts grow them only as far as five fit.
    val density = LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides androidx.compose.ui.unit.Density(density.density, minOf(density.fontScale, 1.15f))) {
        Row(Modifier.fillMaxWidth().botanicalShadow(shape).background(c.surface, shape).padding(4.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            HouseTabs.forEach { (id, label, icon) ->
                val on = id == selected
                val ink = if (on) c.onPrimary else c.muted
                Column(Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(14.dp)).background(if (on) c.primary else Color.Transparent)
                    .testTag("hub-section-$id").selectable(on, role = Role.Tab) { pick(id) }.padding(horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
                    icon.Draw(20, ink, line = on)
                    FitText(label, Type.tab, ink)
                }
            }
        }
    }
}

/** A plain row in a card: medal, title, detail. */
@Composable
internal fun HouseLine(title: String, detail: String, icon: Glyph, bg: Color, ink: Color, tag: String, open: (() -> Unit)? = null) {
    val c = botanical
    Row(Modifier.fillMaxWidth().testTag(tag).then(if (open == null) Modifier.semantics(mergeDescendants = true) {} else Modifier.clickable(role = Role.Button, onClick = open))
        .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        BotanicalMedal(icon, bg, ink)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = Type.action, color = c.ink)
            Text(detail, style = Type.saleDetail, color = c.muted)
        }
        if (open != null) Glyph.Next.Draw(20, c.ink, line = true)
    }
}

@Composable
internal fun HouseStat(label: String, value: String, unit: String, bg: Color, ink: Color, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.background(bg, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, style = Type.caption, color = ink)
        Text(value, style = Type.stat, color = botanical.ink)
        Text(unit, style = Type.caption, color = ink)
    }
}

@Composable
internal fun HouseSummary(view: HouseView, actions: HouseActions, attention: (@Composable () -> Unit)? = null) {
    val c = botanical
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        attention?.invoke()
        when (view.state) {
            HouseState.Empty -> BotanicalPanel {
                BotanicalEmpty(Glyph.Gh, "Greenhouse ini masih kosong", if (view.joined) "Mulai semai supaya kegiatan dan panen bisa dicatat." else "Masukkan ke musim lalu mulai semai supaya kegiatan dan panen bisa dicatat.", bg = c.variant) {
                    BotanicalButton("Mulai semai", "hub-start-planting", compact = true, click = actions.sow)
                }
            }
            HouseState.Inactive -> BotanicalBanner("Greenhouse nonaktif. Catatan lama tetap ada, dan bisa diaktifkan lagi dari tab Pengaturan.", BannerTone.Info)
            HouseState.Planned -> BotanicalBanner("Tanggal semai ${view.sowingDate.orEmpty()} belum tiba. Umur tanaman mulai dicatat sesudah semai.", BannerTone.Warn, icon = Glyph.Musim)
            else -> Unit
        }
        if (view.state !in setOf(HouseState.Empty, HouseState.Inactive)) BotanicalPanel {
            Column(Modifier.padding(16.dp)) {
                BotanicalCardHead("Pengukuran terakhir", Glyph.Drop, c.sky, c.onSky)
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).testTag("manager-measurement-trend").clickable(role = Role.Button, onClickLabel = "Lihat tren pengukuran", onClick = actions.trend),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HouseStat("EC", view.ec ?: "belum ada", "mS/cm", c.sky, c.onSky, Modifier.weight(1f))
                    HouseStat("PPM", view.ppm ?: if (view.ec == null) "belum ada" else "tidak diisi", "ppm", c.background, c.muted, Modifier.weight(1f))
                }
                Text(view.reading, Modifier.padding(top = 12.dp).testTag("manager-measurement-day-status"), style = Type.note, fontWeight = FontWeight.Bold,
                    color = if (view.readToday) c.success else c.onTerra)
                BotanicalButton("Catat pengukuran", "hub-measure", modifier = Modifier.fillMaxWidth().padding(top = 12.dp), icon = Glyph.Drop, outline = true, compact = true, click = actions.measure)
            }
        }
        BotanicalPanel {
            HouseLine("Kegiatan terakhir", view.lastActivity, Glyph.Activity, c.sage, c.ink, "hub-recent-activities")
            HorizontalDivider(color = c.outline)
            HouseLine("Panen", view.harvest, Glyph.Harvest, c.honey, c.onHoney, "manager-harvest-row")
            HorizontalDivider(color = c.outline)
            HouseLine("Total biaya musim GH ini", costLine(view.cost), Glyph.Wallet, c.terra, c.onTerra, "hub-cost")
        }
    }
}

private fun costLine(cost: HouseCost?): String {
    val total = cost?.total ?: return "Belum ada biaya"
    if (total.signum() == 0) return "Belum ada biaya"
    return "${FarmFormat.money(total)} · standar ${FarmFormat.money(cost.fixed ?: BigDecimal.ZERO)} + variabel ${FarmFormat.money(cost.variable ?: BigDecimal.ZERO)}"
}

@Composable
internal fun HouseHarvest(view: HouseView, actions: HouseActions) {
    val c = botanical
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (view.groups.isEmpty()) BotanicalPanel { BotanicalEmpty(Glyph.Harvest, "Belum ada kelompok tanam", "Panen bisa dicatat setelah GH mulai semai.", bg = c.honey, ink = c.onHoney) }
        view.groups.forEach { group -> HouseGroupCard(group, "hub-group-${group.id}") { actions.group(group.id) } }
        BotanicalButton("Buka rekap panen semua GH", "hub-recap", modifier = Modifier.fillMaxWidth(), icon = Glyph.Rekap, outline = true, compact = true, click = actions.recap)
    }
}

/** A planting with its result, the share of layak and cacat, and its target (also in Rekap panen). */
@Composable
internal fun HouseGroupCard(group: HouseGroup, tag: String, open: () -> Unit) {
    val c = botanical
    val large = LocalDensity.current.fontScale > 1.3f
    val status = @Composable { if (group.done) BotanicalTag("Selesai") else BotanicalTag("Berjalan", c.successContainer, c.success) }
    BotanicalPanel(Modifier.testTag(tag), onClick = open) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BotanicalMedal(Glyph.Harvest, c.honey, c.onHoney)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(group.name, style = Type.action, color = c.ink)
                    Text(group.detail, style = Type.saleDetail, color = c.muted)
                    if (large) status()
                }
                if (!large) status()
                Glyph.Next.Draw(20, c.ink, line = true)
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                Text("Hasil", Modifier.alignByBaseline(), style = Type.note, color = c.muted)
                Text(group.total.kgText(), Modifier.alignByBaseline(), style = Type.page, color = c.ink)
            }
            HarvestMeter(group.good, group.bad, group.unknown, Modifier.padding(top = 6.dp))
            Text(if (group.total.signum() == 0) "Belum ada panen" else listOfNotNull("Layak ${group.good.kgText()}", "Cacat ${group.bad.kgText()}", group.unknown.takeIf { it.signum() > 0 }?.let { "Belum dinilai ${it.kgText()}" }).joinToString(" · "),
                Modifier.padding(top = 6.dp), style = Type.note, color = c.muted)
            BotanicalBanner(group.target ?: "Target belum ditetapkan", if (group.target == null) BannerTone.Warn else BannerTone.Info, Modifier.padding(top = 10.dp), Glyph.Rekap)
        }
    }
}

@Composable
internal fun HouseFinance(view: HouseView) {
    val c = botanical
    BotanicalPanel {
        Column(Modifier.padding(16.dp)) {
            val cost = view.cost
            Text(if (cost == null) "Biaya musim ${view.name}" else "Biaya ${cost.season} untuk ${view.name}", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
            fun amount(value: BigDecimal?) = value?.let { FarmFormat.money(it) } ?: "Belum diisi"
            BotanicalKv(listOf(KvRow("Biaya Tetap (Fix Cost)", amount(cost?.fixed)), KvRow("Biaya variabel tercatat", amount(cost?.variable)),
                KvRow("Total biaya musim", amount(cost?.total), strong = true)))
            BotanicalHint("Biaya Tetap (Fix Cost) adalah angka rencana per GH. Belanja bahan yang dicatat menambah biaya variabel GH ini.", Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun SettingRow(label: String, value: String, icon: Glyph, bg: Color, ink: Color, tag: String, enabled: Boolean, go: () -> Unit) {
    val c = botanical
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).testTag(tag).clickable(enabled = enabled, role = Role.Button, onClick = go).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        BotanicalMedal(icon, bg, ink)
        val large = LocalDensity.current.fontScale > 1.3f
        Column(Modifier.weight(1f)) {
            Text(label, style = Type.action, color = c.ink)
            if (large) Text(value, style = Type.saleDetail, color = c.muted)
        }
        if (!large) Text(value, Modifier.widthIn(max = 120.dp), style = Type.saleDetail, color = c.muted, textAlign = TextAlign.End)
        Glyph.Next.Draw(20, c.ink, line = true)
    }
}

/** Pengaturan: also the page Kelola opens for a greenhouse. */
@Composable
internal fun HouseSettings(view: HouseView, actions: HouseActions, enabled: Boolean = true) {
    val c = botanical
    val n = view.counts
    Column(Modifier.testTag("gh-settings")) {
        Text("Budidaya", Modifier.padding(start = 4.dp, bottom = 8.dp, top = 4.dp).semantics { heading() }, style = Type.error, color = c.muted)
        BotanicalPanel {
            // Greenhouses have no location on the server yet, so the row names only what can be changed.
            Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).testTag("gh-rename").clickable(enabled = enabled, role = Role.Button, onClick = actions.rename).padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                BotanicalMedal(Glyph.Gh)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Nama greenhouse", style = Type.action, color = c.ink)
                    Text(view.name, style = Type.saleDetail, color = c.muted)
                }
                Glyph.Pencil.Draw(20, c.ink, line = true)
            }
            HorizontalDivider(color = c.outline)
            HouseLine("Varietas", "${n?.varieties ?: 0} aktif · tambah, ubah, nonaktifkan", Glyph.Tunas, c.sage, c.ink, "gh-varieties", actions.variety)
            HorizontalDivider(color = c.outline)
            SettingRow("Musim dan kelompok tanam", n?.season.orEmpty(), Glyph.Musim, c.sage, c.ink, "gh-seasons", enabled, actions.seasons)
            HorizontalDivider(color = c.outline)
            SettingRow("Jadwal kegiatan", "${n?.schedules ?: 0}", Glyph.Cal, c.variant, c.ink, "gh-schedules", enabled, actions.schedules)
            HorizontalDivider(color = c.outline)
            SettingRow("Target EC, PPM, pH", if ((n?.targets ?: 0) > 0) "Diatur" else "Belum diatur", Glyph.Drop, c.sky, c.onSky, "gh-targets", enabled, actions.targets)
        }
        Text("Bahan dan panen", Modifier.padding(start = 4.dp, bottom = 8.dp, top = 18.dp).semantics { heading() }, style = Type.error, color = c.muted)
        BotanicalPanel {
            SettingRow("Bahan", "${n?.materials ?: 0} aktif", Glyph.Bag, c.sky, c.onSky, "gh-materials", enabled, actions.materials)
            HorizontalDivider(color = c.outline)
            SettingRow("Satuan", n?.units.orEmpty(), Glyph.Ruler, c.variant, c.ink, "gh-units", enabled, actions.units)
            HorizontalDivider(color = c.outline)
            SettingRow("Kualitas panen", n?.grades.orEmpty(), Glyph.Harvest, c.honey, c.onHoney, "gh-grades", enabled, actions.grades)
        }
        val shape = RoundedCornerShape(22.dp)
        Column(Modifier.padding(top = 40.dp, bottom = 24.dp).fillMaxWidth().border(1.5.dp, c.error, shape).padding(17.5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Glyph.Warn.Draw(20, c.error, line = true)
                Text("Tindakan berisiko", Modifier.semantics { heading() }, style = Type.action, color = c.error)
            }
            val off = view.state == HouseState.Inactive
            Text(if (off) "Greenhouse ini nonaktif. Hapus permanen hanya untuk greenhouse yang belum pernah dipakai catatan."
                else "Menonaktifkan greenhouse menghentikan pencatatan di GH ini. Data lama tetap tersimpan.", Modifier.padding(top = 6.dp, bottom = 12.dp), style = Type.note, color = c.muted)
            if (off) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BotanicalButton("Aktifkan lagi", "admin-toggle-active", enabled, outline = true, compact = true, click = actions.activate)
                BotanicalButton("Hapus permanen", "admin-delete-greenhouse", enabled, outline = true, danger = true, compact = true, click = actions.delete)
            } else BotanicalButton("Nonaktifkan ${view.name}", "admin-toggle-active", enabled, outline = true, danger = true, compact = true, click = actions.turnOff)
        }
    }
}

/**
 * The page of one greenhouse: hero, five tabs that stay under the top bar, and the tab's content. [activities] are the
 * newest activity lines of the greenhouse; [schedules] today's plans with a way to record them.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun HousePage(view: HouseView, tab: String, pick: (String) -> Unit, loading: Boolean, notice: String?, actions: HouseActions,
    activities: List<com.inofarm.jogja.feature.history.RecordLine>, openActivity: (com.inofarm.jogja.feature.history.RecordLine) -> Unit,
    schedules: List<Pair<String, () -> Unit>> = emptyList(), refresh: () -> Unit, attention: (@Composable () -> Unit)? = null) {
    val c = botanical
    var pulled by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(loading) { if (!loading) pulled = false }
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = pulled && loading, onRefresh = { pulled = true; refresh() }, modifier = Modifier.fillMaxSize()) {
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fullBleedPage().fillMaxSize().background(c.background).testTag("finance-home-list"),
            contentPadding = PaddingValues(bottom = 24.dp)) {
            item("hero") { Box(Modifier.padding(horizontal = 20.dp)) { HouseHero(view, actions.switchPlanting) } }
            stickyHeader("hub-sections") {
                Box(Modifier.fillMaxWidth().background(c.background).padding(horizontal = 10.dp).padding(top = 12.dp, bottom = 14.dp)) { HouseTabRow(tab, pick) }
            }
            if (notice != null) item("coverage") {
                Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 12.dp)) {
                    BotanicalBanner(notice, BannerTone.Warn)
                    BotanicalLink("Coba lagi", "house-retry", click = refresh)
                }
            }
            item("section-$tab") {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    when (tab) {
                        "activity" -> HouseActivities(view, activities, openActivity, schedules, actions.record)
                        "harvest" -> HouseHarvest(view, actions)
                        "finance" -> HouseFinance(view)
                        "settings" -> HouseSettings(view, actions)
                        else -> HouseSummary(view, actions, attention)
                    }
                }
            }
        }
    }
}

@Composable
private fun Modifier.fullBleedPage() = this.then(with(com.inofarm.jogja.feature.ShellBleed) { Modifier.bleed(LocalShellInset.current) })

@Composable
internal fun HouseActivities(view: HouseView, lines: List<com.inofarm.jogja.feature.history.RecordLine>, open: (com.inofarm.jogja.feature.history.RecordLine) -> Unit,
    schedules: List<Pair<String, () -> Unit>>, record: () -> Unit) {
    val c = botanical
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (schedules.isNotEmpty()) BotanicalPanel {
            schedules.forEachIndexed { index, (label, go) ->
                if (index > 0) HorizontalDivider(color = c.outline)
                HouseLine("Dari jadwal", label, Glyph.Cal, c.variant, c.ink, "hub-schedule-$index", go)
            }
        }
        if (lines.isEmpty()) BotanicalPanel { BotanicalEmpty(Glyph.Activity, "Belum ada kegiatan", "Kegiatan yang dicatat di GH ini akan muncul di sini.") }
        else com.inofarm.jogja.feature.history.RecordCard(lines, { it.dated() }, open)
        BotanicalButton("Catat kegiatan di ${view.name}", "hub-record", view.state !in setOf(HouseState.Empty, HouseState.Inactive), Modifier.fillMaxWidth(), Glyph.Plus, compact = true, click = record)
    }
}

/** Title and status of the page's top bar. */
internal object HouseHeading {
    fun title(view: HouseView) = "${view.name} · ${view.variety ?: "kosong"}"
    fun badge(view: HouseView): Pair<String, FarmTone> = when (view.state) {
    HouseState.Growing -> "Aktif" to FarmTone.Good
    HouseState.Planned -> "Menunggu semai" to FarmTone.Amber
    HouseState.Review -> "Perlu dipilih" to FarmTone.Amber
    HouseState.Empty -> "Kosong" to FarmTone.Muted
    HouseState.Inactive -> "Nonaktif" to FarmTone.Muted
    }
}

/**
 * The greenhouse page from its card in manager-home plus what the device already holds: names, plantings and harvests.
 * [card] is null while nothing has been read; the name then comes from the cached greenhouse list.
 */
internal fun houseView(gh: String, card: JSONObject?, detail: JSONObject?, reading: com.inofarm.jogja.feature.activities.domain.ManualMeasurement?, context: CultivationUiState,
    today: LocalDate, lastActivity: String?, cost: HouseCost?): HouseView {
    fun JSONObject.text(key: String) = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
    val row = context.greenhouses.find { it.optString("id") == gh }
    val period = card?.optJSONObject("period")
    val open = context.seasons.filter { it.optString("greenhouse_id") == gh && it.optString("status") == "open" }
    val season = open.maxByOrNull { it.optString("start_date") }
    val seasonName = season?.let { it.text("farm_season_name") ?: it.text("name") }
    val groups = houseGroups(context, open.map { it.optString("id") }.toSet())
    val sown = context.groups.filter { g -> open.any { it.optString("id") == g.optString("season_id") } && g.optBoolean("active", true) }
    val sowing = period?.text("sowing_date") ?: sown.mapNotNull { it.text("sowing_date") }.minOrNull()
    val day = sowing?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val active = (card ?: row)?.optBoolean("active", true) != false
    val state = when {
        !active || period?.text("state") == "inactive" -> HouseState.Inactive
        sown.isEmpty() && period?.text("state") != "ready" -> HouseState.Empty
        day != null && day > today -> HouseState.Planned
        period?.text("state") == "needs_review" -> HouseState.Review
        else -> HouseState.Growing
    }
    val moving = sown.mapNotNull { it.text("transplant_date") ?: it.text("planting_date") }.minOrNull()?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val manual = period?.optJSONObject("manual_age")
    val typed = manual?.let { "${it.text("basis").orEmpty().uppercase()} ${it.text("day").orEmpty()}".trim() }?.ifBlank { null }
    val total = groups.fold(BigDecimal.ZERO) { sum, g -> sum + g.total }
    val harvest = (if (total.signum() > 0) "${total.kgText()} tercatat musim ini" else "Belum panen") +
        (if (groups.isNotEmpty() && groups.all { it.done }) " · selesai" else if (groups.any { it.target != null }) "" else ", target belum ditetapkan")
    val readDay = reading?.at?.atZone(com.inofarm.jogja.feature.activities.domain.ActivityDraft.WIB)?.toLocalDate()
    return HouseView(gh, card?.text("name") ?: row?.text("name") ?: "Greenhouse",
        groups.map { it.name }.distinct().joinToString(" dan ").ifBlank { null } ?: period?.text("variety"), state,
        seasonLine = when (state) {
            HouseState.Empty -> seasonName?.let { "$it, belum semai" } ?: "Belum ikut musim"
            HouseState.Inactive -> "Greenhouse nonaktif"
            HouseState.Planned -> "${seasonName.orEmpty()} · tanggal semai ${longDay(sowing).orEmpty()}, belum tiba"
            else -> listOfNotNull(seasonName, longDay(sowing)?.let { "semai $it" }).joinToString(" · ")
        }, moved = moving?.let { "Pindah tanam ${it.format(DateTimeFormatter.ofPattern("d MMM", indonesian))}${if (it > today) ", belum tiba" else ""}" },
        age = typed, ageNote = manual?.text("occurred_at")?.let { at -> runCatching { "dicatat " + midDay(java.time.OffsetDateTime.parse(at).atZoneSameInstant(com.inofarm.jogja.feature.activities.domain.ActivityDraft.WIB).toLocalDate()) }.getOrNull() },
        phase = period?.optJSONObject("phase")?.text("value"), sowingDate = day?.format(DateTimeFormatter.ofPattern("d MMM", indonesian)),
        ec = reading?.ec?.let(::measureText), ppm = reading?.ppm?.let(::measureText),
        reading = if (readDay == today) "Sudah diukur hari ini" else if (state == HouseState.Planned) "Belum ada pengukuran" else "Belum ada pengukuran hari ini",
        readToday = readDay == today, lastActivity = lastActivity ?: "Belum ada", harvest = harvest, cost = cost, groups = groups, counts = houseCounts(context, gh), joined = season != null)
}

// ---- from the device cache --------------------------------------------------------------------------------------------

private fun JSONObject.on(gh: String) = optString("greenhouse_id") == gh && optBoolean("active", true)

internal fun houseCounts(context: CultivationUiState, gh: String): HouseCounts {
    val open = context.seasons.filter { it.optString("greenhouse_id") == gh && it.optString("status") == "open" }
    val groups = context.groups.filter { g -> open.any { it.optString("id") == g.optString("season_id") } }.map { it.optString("id") }.toSet()
    fun names(rows: List<JSONObject>) = rows.filter { it.on(gh) }.map { it.optString("name") }.let { all -> all.take(4).joinToString(", ") + if (all.size > 4) ", …" else "" }
    return HouseCounts(context.varieties.count { it.on(gh) },
        open.map { row -> row.optString("farm_season_name").takeUnless { it.isBlank() || it == "null" } ?: row.optString("name") }.distinct().joinToString(", ").ifBlank { "Belum ikut" },
        context.schedules.count { it.optBoolean("active", true) && it.optString("planting_group_id") in groups },
        context.targets.count { it.optBoolean("active", true) && it.optString("planting_group_id") in groups },
        context.materials.count { it.on(gh) }, names(context.units), names(context.grades))
}

/** Plantings of [seasons] with their harvests so far, oldest sowing first. */
internal fun houseGroups(context: CultivationUiState, seasons: Set<String>): List<HouseGroup> {
    val harvests = context.harvests.filter { it.optString("record_state", "active") == "active" }.groupBy { it.optString("planting_group_id") }
    return context.groups.filter { it.optString("season_id") in seasons && it.optBoolean("active", true) }.sortedBy { it.optString("sowing_date") + it.optString("name") }.map { group ->
        val totals = mutableMapOf<String, BigDecimal>()
        harvests[group.optString("id")].orEmpty().forEach { harvest ->
            val items = harvest.optJSONArray("items") ?: return@forEach
            for (i in 0 until items.length()) items.getJSONObject(i).let { item ->
                val key = item.optString("quality").takeIf { it == "saleable" || it == "defective" } ?: "unknown"
                totals[key] = (totals[key] ?: BigDecimal.ZERO) + (item.optString("weight_kg").toBigDecimalOrNull() ?: BigDecimal.ZERO)
            }
        }
        fun of(key: String) = totals[key] ?: BigDecimal.ZERO
        val season = context.seasons.firstOrNull { it.optString("id") == group.optString("season_id") }
        val name = season?.optString("farm_season_name")?.takeUnless { it.isBlank() || it == "null" } ?: season?.optString("name")
        val day = runCatching { LocalDate.parse(group.optString("sowing_date")).format(DateTimeFormatter.ofPattern("d MMM", indonesian)) }.getOrNull()
        HouseGroup(group.optString("id"), varietyName(context, group) ?: group.optString("name"), listOfNotNull(name, day?.let { "semai $it" }).joinToString(" · "),
            !group.isNull("harvest_completion") && group.has("harvest_completion"), of("saleable"), of("defective"), of("unknown"), targetText(group, of("saleable")))
    }
}

/** "Target 250 kg layak · tercapai 5%", or null when no target is set. */
internal fun targetText(group: JSONObject, good: BigDecimal): String? {
    val target = group.optJSONObject("harvest_target") ?: return null
    val weight = target.optString("weight_kg").toBigDecimalOrNull()?.takeIf { it.signum() > 0 }
    if (weight != null) return "Target ${weight.kgText()} layak · tercapai ${com.inofarm.jogja.feature.harvest.share(good, weight)}%"
    return target.optString("fruit_count").toIntOrNull()?.let { "Target $it buah" }
}
