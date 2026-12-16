package com.inofarm.jogja.feature.activities

import com.inofarm.jogja.feature.context.workerDefault
import com.inofarm.jogja.feature.context.applicableTarget
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.ShellBleed
import com.inofarm.jogja.feature.activities.domain.*
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.harvest.varietyName
import com.inofarm.jogja.feature.history.BotanicalOverline
import com.inofarm.jogja.feature.rememberShellBar
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val LOAD_DAYS = 14

/** "2,4", "1.200": readings as people read them. */
internal fun trendNumber(value: BigDecimal, metric: TrendMetric): String =
    if (metric == TrendMetric.PPM) java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("id-ID")).format(value.setScale(0, RoundingMode.HALF_UP))
    else value.stripTrailingZeros().toPlainString().replace('.', ',')

/** Averages and the scale: one decimal for EC is as fine as the meter reads. */
private fun rounded(value: BigDecimal, metric: TrendMetric) = trendNumber(if (metric == TrendMetric.EC) value.setScale(1, RoundingMode.HALF_UP) else value, metric)

private fun JSONObject.text(key: String): String? = optString(key).takeUnless { isNull(key) || it.isBlank() || it == "null" }

/** A greenhouse to look at: its name and what grows there. */
internal class TrendHouse(val id: String, val name: String, val detail: String, val season: String?, val growing: Boolean)

/** One time's before and after readings. */
internal class TrendPair(val id: String, val time: String, val recorder: String, val before: BigDecimal?, val after: BigDecimal?)

internal class TrendView(val houses: List<TrendHouse>, val house: TrendHouse?, val metric: TrendMetric, val days: Int, val series: TrendSeries?, val range: Pair<BigDecimal, BigDecimal>?,
    val pairs: List<TrendPair>, val loading: Boolean = false, val failed: Boolean = false)

private fun rangeText(range: Pair<BigDecimal, BigDecimal>, metric: TrendMetric) =
    if (range.first.compareTo(range.second) == 0) trendNumber(range.first, metric) else "${trendNumber(range.first, metric)} sampai ${trendNumber(range.second, metric)}"

/** Where the newest reading stands against the target. */
private fun standing(series: TrendSeries, range: Pair<BigDecimal, BigDecimal>?): String {
    val last = series.days.lastOrNull { it.after != null }?.after ?: series.days.lastOrNull { it.before != null }?.before
    return if (range == null || last == null) "Target belum diatur" else if (last < range.first) "Di bawah target" else if (last > range.second) "Di atas target" else "Dalam target"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrendPage(view: TrendView, pickHouse: (String) -> Unit, pickMetric: (TrendMetric) -> Unit, pickDays: (Int) -> Unit, open: (String) -> Unit) {
    val c = botanical
    val metric = view.metric
    Column(with(ShellBleed) { Modifier.bleed(LocalShellInset.current) }.fillMaxSize().testTag("measurement-trend").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            view.houses.forEach { h -> BotanicalChip(h.name, "measurement-trend-${h.id}", h.id == view.house?.id, detail = h.detail, modifier = Modifier.heightIn(min = 56.dp)) { pickHouse(h.id) } }
        }
        Spacer(Modifier.height(10.dp))
        val metrics: @Composable () -> Unit = { BotanicalSegments(TrendMetric.entries.map { it.label }, metric.ordinal, tags = TrendMetric.entries.map { "measurement-trend-metric-${it.name}" }) { pickMetric(TrendMetric.entries[it]) } }
        val spans: @Composable () -> Unit = { BotanicalSegments(listOf("7 hari", "14 hari"), if (view.days == 7) 0 else 1, tags = listOf("measurement-trend-days-7", "measurement-trend-days-14")) { pickDays(if (it == 0) 7 else 14) } }
        if (LocalDensity.current.fontScale > 1.3f) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { metrics(); spans() }
        else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Box(Modifier.weight(1f)) { metrics() }; Box(Modifier.weight(1f)) { spans() } }
        Spacer(Modifier.height(12.dp))
        val house = view.house
        val series = view.series
        when {
            view.failed -> BotanicalBanner("Pengukuran di perangkat belum bisa dibaca. Coba buka lagi.", BannerTone.Bad)
            house == null -> BotanicalPanel { BotanicalEmpty(Glyph.Drop, "Belum ada greenhouse aktif", "Greenhouse aktif tampil di sini.", bg = c.sky, ink = c.onSky) }
            view.loading || series == null -> FarmSkeleton("Memuat pengukuran…", tag = "measurement-trend-loading") { SkeletonRows(3, 120.dp) }
            series.lastDate == null -> BotanicalPanel { BotanicalEmpty(Glyph.Drop, if (!house.growing) "${house.name} belum ditanami" else "Belum ada ${metric.label} ${view.days} hari terakhir",
                if (metric == TrendMetric.EC) "Grafik muncul begitu EC dicatat di greenhouse ini." else "PPM opsional. Grafik muncul bila PPM ikut diisi saat mengukur.", bg = c.sky, ink = c.onSky) }
            else -> {
                ChartCard(house, series, view.range)
                BotanicalOverline("Pasangan ukur")
                BotanicalPanel { view.pairs.forEachIndexed { i, pair ->
                    if (i > 0) HorizontalDivider(color = c.outline)
                    Column(Modifier.fillMaxWidth().testTag("measurement-pair-${pair.id}").clickable(role = Role.Button) { open(pair.id) }.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(pair.time, Modifier.weight(1f), style = Type.action, color = c.ink)
                            Text(pair.recorder, style = Type.trailTime, color = c.muted)
                        }
                        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Stat("Sebelum inject", pair.before?.let { "${trendNumber(it, metric)} ${metric.unit}" } ?: "Tidak diukur", Modifier.weight(1f), c.honey, c.onHoney)
                            Stat("Sesudah inject", pair.after?.let { "${trendNumber(it, metric)} ${metric.unit}" } ?: "Tidak diukur", Modifier.weight(1f), c.sky, c.onSky)
                        }
                    }
                } }
            }
        }
        if (series != null && series.excluded > 0) { Spacer(Modifier.height(12.dp)); BotanicalBanner("${series.excluded} pengukuran bertanda Perlu diperbaiki tidak masuk grafik. Catatannya tetap ada di Riwayat.", BannerTone.Info) }
        if (house != null) BotanicalHint(if (view.range != null) "Area hijau adalah target ${metric.label} ${house.name}. Target hanya pembanding, tidak mengubah dosis."
            else "Target ${metric.label} belum diatur untuk ${house.name}. Atur di Detail GH, Pengaturan, Target EC, PPM, pH.", Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp))
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier, bg: Color = botanical.background, ink: Color = botanical.muted) {
    Column(modifier.fillMaxHeight().background(bg, RoundedCornerShape(14.dp)).semantics(mergeDescendants = true) {}.padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, style = Type.caption, color = ink)
        Text(value, style = Type.stat, color = botanical.ink)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChartCard(house: TrendHouse, series: TrendSeries, range: Pair<BigDecimal, BigDecimal>?) {
    val c = botanical
    val metric = series.metric
    BotanicalPanel { Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${metric.label} ${house.name}, ${metric.unit}", Modifier.weight(1f).semantics { heading() }, style = Type.cardTitle, color = c.ink)
            val state = standing(series, range)
            BotanicalTag(state, if (range == null) c.variant else if (state == "Dalam target") c.successContainer else c.honey, if (range == null) c.muted else if (state == "Dalam target") c.success else c.onHoney)
        }
        Text("Catatan manual" + house.season?.let { " $it" }.orEmpty(), Modifier.padding(top = 2.dp), style = Type.note, color = c.muted)
        TrendChart(house.name, series, range, Modifier.padding(top = 10.dp).fillMaxWidth().aspectRatio(320f / 180f))
        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Legend("Sesudah inject") { Canvas(Modifier.size(22.dp, 10.dp)) { drawLine(c.onSky, Offset(1.dp.toPx(), center.y), Offset(21.dp.toPx(), center.y), 2.5.dp.toPx()) } }
            Legend("Sebelum inject") { Canvas(Modifier.size(22.dp, 10.dp)) { drawLine(c.onHoney, Offset(1.dp.toPx(), center.y), Offset(21.dp.toPx(), center.y), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))) } }
            if (range != null) Legend("Target ${rangeText(range, metric)}") { Box(Modifier.size(16.dp, 10.dp).background(c.successContainer, RoundedCornerShape(3.dp)).border(1.dp, c.success, RoundedCornerShape(3.dp))) }
        }
        Row(Modifier.padding(top = 14.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("Rata-rata sesudah", series.averageAfter()?.let { rounded(it, metric) } ?: "Belum ada", Modifier.weight(1f))
            Stat("Rata-rata naik saat inject", series.averageRise()?.let { (if (it.signum() > 0) "+" else "") + rounded(it, metric) } ?: "Belum ada", Modifier.weight(1f))
        }
    } }
}

@Composable
private fun Legend(text: String, mark: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { mark(); Text(text, style = Type.caption, color = botanical.ink) }
}

/** The prototype's 320 by 180 drawing: target band, three values, dashed squares before and solid dots after injection. */
@Composable
private fun TrendChart(house: String, series: TrendSeries, range: Pair<BigDecimal, BigDecimal>?, modifier: Modifier) {
    val c = botanical
    val metric = series.metric
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val values = series.days.flatMap { listOfNotNull(it.before, it.after) } + listOfNotNull(range?.first, range?.second)
    val min = values.min(); val max = values.max()
    val pad = if (metric == TrendMetric.EC) .2f else 100f
    val spoken = "${metric.label} $house: " + series.days.filter { it.before != null || it.after != null }.joinToString(", ") { d ->
        listOfNotNull(dayMonthLabel(d.date), d.before?.let { "sebelum ${trendNumber(it, metric)}" }, d.after?.let { "sesudah ${trendNumber(it, metric)}" }).joinToString(" ") }
    Canvas(modifier.semantics { contentDescription = spoken }) {
        val u = size.width / 320f
        val low = min.toFloat() - pad; val high = max.toFloat() + pad
        fun y(v: Float) = (150f - (v - low) / (high - low) * 130f) * u
        fun x(i: Int) = (48f + i * 252f / (series.days.size - 1)) * u
        // Labels are drawn at the chart's own scale, so they stay inside it at any font size.
        val style = Type.caption.copy(fontSize = with(density) { (11f * u).toSp() }, lineHeight = with(density) { (14f * u).toSp() }, color = c.muted)
        range?.let { (a, b) -> drawRect(c.successContainer, Offset(38f * u, y(b.toFloat())), Size(272f * u, maxOf(y(a.toFloat()) - y(b.toFloat()), 2f * u))) }
        listOf(max, (max + min).divide(BigDecimal(2), 3, RoundingMode.HALF_UP), min).distinctBy { it.toDouble() }.forEach { v ->
            val at = y(v.toFloat())
            drawLine(c.outline, Offset(38f * u, at), Offset(310f * u, at), 1f * u)
            val text = measurer.measure(rounded(v, metric), style)
            drawText(text, topLeft = Offset(0f, at - text.size.height / 2f))
        }
        fun points(pick: (TrendDay) -> BigDecimal?) = series.days.mapIndexedNotNull { i, d -> pick(d)?.let { Offset(x(i), y(it.toFloat())) } }
        fun line(points: List<Offset>, color: Color, width: Float, effect: PathEffect?) {
            if (points.size > 1) drawPath(Path().apply { moveTo(points[0].x, points[0].y); points.drop(1).forEach { lineTo(it.x, it.y) } }, color, style = Stroke(width * u, join = StrokeJoin.Round, pathEffect = effect))
        }
        val before = points { it.before }; val after = points { it.after }
        line(before, c.onHoney, 2f, PathEffect.dashPathEffect(floatArrayOf(5f * u, 4f * u)))
        line(after, c.onSky, 2.5f, null)
        before.forEach { p -> val corner = Offset(p.x - 4f * u, p.y - 4f * u); drawRect(c.surface, corner, Size(8f * u, 8f * u)); drawRect(c.onHoney, corner, Size(8f * u, 8f * u), style = Stroke(2f * u)) }
        after.forEach { drawCircle(c.onSky, 4.5f * u, it) }
        listOf(0, (series.days.size - 1) / 2, series.days.size - 1).forEach { i ->
            val text = measurer.measure(dayMonthLabel(series.days[i].date), style)
            drawText(text, topLeft = Offset((x(i) - text.size.width / 2f).coerceAtMost(size.width - text.size.width), 162f * u))
        }
    }
}

/**
 * Tren pengukuran of the manager, from readings already on the phone. [focus] picks the greenhouse; without one the
 * greenhouse measured last opens. Readings marked "Perlu diperbaiki" stay out; the band shows only with a target.
 */
@Composable
internal fun MeasurementTrendScreen(session: FinanceSession, ticket: Long, repository: MeasurementTrendRepository, houses: List<JSONObject>, targets: List<JSONObject>,
    syncRevision: Long, focus: String?, onFocus: (String?) -> Unit, onOpen: (String) -> Unit, onBack: () -> Unit) {
    rememberShellBar("Tren pengukuran", null, "Kembali", onBack = onBack)
    val shown = houses.filter { it.optBoolean("active", true) || it.optString("id") == focus }
    val ids = shown.map { it.optString("id") }
    var data by remember { mutableStateOf<Map<String, GreenhouseReadings>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var days by rememberSaveable { mutableIntStateOf(7) }
    var metric by rememberSaveable { mutableStateOf(TrendMetric.EC) }
    val today = LocalDate.now(ActivityDraft.WIB)
    LaunchedEffect(ids, syncRevision, ticket) {
        try { data = ids.associateWith { repository.readings(session, ticket, it, today, LOAD_DAYS) }; failed = false }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { failed = true }
    }
    val views = shown.map { h -> val period = h.optJSONObject("period")
        TrendHouse(h.optString("id"), h.optString("name"), period?.text("variety") ?: "Kosong", period?.text("season"), period?.text("group_id") != null) }
    val house = views.find { it.id == focus } ?: data?.let { read -> views.maxByOrNull { h -> read[h.id]?.readings?.maxOfOrNull { it.at } ?: Instant.MIN } } ?: views.firstOrNull()
    val readings = data?.get(house?.id)
    val series = remember(readings, days, metric, today) { readings?.let { MeasurementTrend.build(it.readings, it.invalid, today, days, metric) } }
    val range = house?.let { h -> shown.find { it.optString("id") == h.id }?.optJSONObject("period")?.text("group_id") }
        ?.let { MeasurementTrend.range(applicableTarget(targets, it, metric.parameter, Instant.now())) }
    val pairs = remember(readings, days, metric, today) {
        fun read(m: ManualMeasurement?) = (if (metric == TrendMetric.EC) m?.ec else m?.ppm)?.toBigDecimalOrNull()
        readings?.readings.orEmpty().filter { it.id !in readings!!.invalid && !it.at.atZone(ActivityDraft.WIB).toLocalDate().isBefore(today.minusDays(days - 1L)) && read(it) != null }
            .groupBy { it.at }.toSortedMap(compareByDescending { it }).map { (at, rows) ->
                val local = at.atZone(ActivityDraft.WIB)
                val before = rows.find { it.moment == "before_injection" }; val after = rows.find { it.moment != "before_injection" }
                TrendPair((after ?: before)!!.id, "${dayMonthLabel(local.toLocalDate())}, ${local.format(DateTimeFormatter.ofPattern("HH.mm"))}",
                    listOfNotNull(rows.firstNotNullOfOrNull { it.recorder }, "belum terkirim".takeIf { rows.any { r -> r.queued } }).joinToString(" · "), read(before), read(after))
            }
    }
    TrendPage(TrendView(views, house, metric, days, series, range, pairs, data == null, failed), { onFocus(it) }, { metric = it }, { days = it }, onOpen)
}

/**
 * Greenhouses for the trend, from the device context: name, active flag, and the group the calendar records into today
 * (open season, sown) as the period whose target band applies.
 */
internal fun trendCards(context: CultivationUiState): List<JSONObject> {
    val today = LocalDate.now(ActivityDraft.WIB)
    return context.greenhouses.map { gh ->
        val pick = runCatching { context.workerDefault(gh, today).group }.getOrNull()
        val group = context.groups.find { it.optString("id") == pick }
        val season = context.seasons.find { it.optString("id") == group?.optString("season_id") }
        JSONObject().put("id", gh.optString("id")).put("name", gh.optString("name")).put("active", gh.optBoolean("active", true))
            .put("period", JSONObject().put("group_id", group?.optString("id") ?: JSONObject.NULL).put("variety", varietyName(context, group) ?: JSONObject.NULL)
                .put("season", season?.text("farm_season_name") ?: season?.text("name") ?: JSONObject.NULL))
    }
}
