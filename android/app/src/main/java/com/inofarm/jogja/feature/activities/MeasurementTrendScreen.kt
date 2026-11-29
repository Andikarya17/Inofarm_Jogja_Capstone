package com.inofarm.jogja.feature.activities

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.FarmInfoNote
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.activities.domain.ManualMeasurement
import com.inofarm.jogja.feature.activities.domain.MeasurementTrend
import com.inofarm.jogja.feature.activities.domain.TrendMetric
import com.inofarm.jogja.feature.activities.domain.TrendSeries
import com.inofarm.jogja.feature.activities.domain.TrendStatus
import com.inofarm.jogja.feature.context.applicableTarget
import com.inofarm.jogja.feature.context.workerDefault
import com.inofarm.jogja.feature.rememberShellBar
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Wib = ActivityDraft.WIB
private val dayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("id-ID"))
private val dateTime = DateTimeFormatter.ofPattern("d MMM yyyy, HH.mm", Locale.forLanguageTag("id-ID"))
private const val LoadDays = 14

private fun JSONObject.text(key: String): String? = optString(key).takeUnless { isNull(key) || it.isBlank() || it == "null" }

/** "2,4", "1.200": readings as people read them. */
internal fun trendNumber(value: BigDecimal, metric: TrendMetric): String =
    if (metric == TrendMetric.PPM) java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("id-ID")).format(value.setScale(0, java.math.RoundingMode.HALF_UP))
    else value.stripTrailingZeros().toPlainString().replace('.', ',')

private fun rangeText(range: Pair<BigDecimal, BigDecimal>, metric: TrendMetric) =
    if (range.first.compareTo(range.second) == 0) trendNumber(range.first, metric) else "${trendNumber(range.first, metric)}–${trendNumber(range.second, metric)}"

private fun statusChip(status: TrendStatus): Pair<String, FarmTone> = when (status) {
    TrendStatus.Within -> "Dalam target" to FarmTone.Good
    TrendStatus.Above -> "Di atas target" to FarmTone.Amber
    TrendStatus.Below -> "Di bawah target" to FarmTone.Amber
    TrendStatus.NoTarget -> "Target belum diatur" to FarmTone.Neutral
    is TrendStatus.Stale -> "${status.days} hari tanpa ukur" to FarmTone.Amber
    TrendStatus.Empty -> "Belum ada pengukuran" to FarmTone.Neutral
}

/**
 * Dasbor pengukuran (manager, 29 Nov 2026). With [focus] null: one card per greenhouse with a small EC chart of the last
 * 7 or 14 days; with a greenhouse: its larger chart, EC/PPM, averages and the reading pairs. Readings marked
 * "Perlu diperbaiki" stay out of the charts; the target band shows only when the running group has one.
 */
@Composable
internal fun MeasurementTrendScreen(
    session: FinanceSession, ticket: Long, repository: MeasurementTrendRepository, cards: List<JSONObject>, targets: List<JSONObject>,
    syncRevision: Long, focus: String?, onFocus: (String?) -> Unit, onBack: () -> Unit,
    /** True when the greenhouse was opened from the list, so back returns to the list. */
    focusFromList: Boolean = true,
) {
    val focused = focus?.let { id -> cards.find { it.optString("id") == id } }
    rememberShellBar(focused?.let { "Pengukuran ${it.optString("name")}" } ?: "Pengukuran",
        focused?.optJSONObject("period")?.text("variety") ?: if (focus == null) "EC larutan per greenhouse" else null,
        if (focus != null && focusFromList) "Kembali ke semua greenhouse" else "Kembali",
        onBack = { if (focus != null && focusFromList) onFocus(null) else onBack() })
    val shown = cards.filter { it.optBoolean("active", true) }
    var data by remember { mutableStateOf<Map<String, GreenhouseReadings>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var days by rememberSaveable { mutableIntStateOf(7) }
    var metric by rememberSaveable { mutableStateOf(TrendMetric.EC.name) }
    val today = Instant.now().atZone(Wib).toLocalDate()
    val ids = (shown.map { it.optString("id") } + listOfNotNull(focused?.optString("id"))).distinct()
    LaunchedEffect(ids, syncRevision, ticket) {
        try {
            data = ids.associateWith { repository.readings(session, ticket, it, today, LoadDays) }
            failed = false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    val chosen = if (focus == null) TrendMetric.EC else TrendMetric.valueOf(metric)
    // Built once per load, window and metric, not on every recomposition.
    val built = remember(data, days, chosen, cards, targets) {
        val now = Instant.now()
        (shown + listOfNotNull(focused)).associate { card ->
            val readings = data?.get(card.optString("id"))
            card.optString("id") to readings?.let {
                val group = card.optJSONObject("period")?.text("group_id")
                val range = group?.let { g -> MeasurementTrend.range(applicableTarget(targets, g, chosen.parameter, now)) }
                Triple(MeasurementTrend.build(it.readings, it.invalid, today, days, chosen), range, it)
            }
        }
    }
    fun seriesFor(card: JSONObject, @Suppress("UNUSED_PARAMETER") m: TrendMetric) = built[card.optString("id")]
    FarmMenuList(Modifier.testTag(if (focus == null) "measurement-trend" else "measurement-trend-gh")) {
        item("controls") {
            // Side by side normally; stacked at large font, where "14 hari" would break inside a half-width pill.
            val metricTabs: @Composable (Modifier) -> Unit = { m ->
                FarmSegmentedTabs(TrendMetric.entries.map { it.name to it.label }, metric, { metric = it },
                    m, tagPrefix = "measurement-trend-metric-", equalWidth = true, lifted = true)
            }
            val dayTabs: @Composable (Modifier) -> Unit = { m ->
                FarmSegmentedTabs(listOf("7" to "7 hari", "14" to "14 hari"), days.toString(), { days = it.toInt() },
                    m, tagPrefix = "measurement-trend-days-", equalWidth = true, lifted = true)
            }
            if (largeFont()) Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                if (focus != null) metricTabs(Modifier.fillMaxWidth())
                dayTabs(Modifier.fillMaxWidth())
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                if (focus != null) metricTabs(Modifier.weight(1f))
                dayTabs(Modifier.weight(1f))
            }
        }
        if (failed) item("failed") { FarmInfoNote("Pengukuran di perangkat belum bisa dibaca. Coba buka lagi.", tone = FarmTone.Amber) }
        if (data == null && !failed) item("loading") {
            Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                repeat(if (focus == null) 2 else 1) { Box(Modifier.fillMaxWidth().height(230.dp).background(MaterialTheme.colorScheme.surfaceVariant, FarmShape.Card)) }
            }
        }
        if (data != null && focus == null) {
            item("legend") { Legend(null, chosen, showTarget = shown.any { seriesFor(it, TrendMetric.EC)?.second != null }) }
            if (shown.isEmpty()) item("none") { FarmEmptyState(FarmIcon.Droplet, "Belum ada greenhouse aktif", "Greenhouse aktif tampil di sini.", tone = FarmTone.Info) }
            // Greenhouses measured most recently first; those without a reading in the window go last.
            val ordered = shown.sortedByDescending { seriesFor(it, TrendMetric.EC)?.first?.lastDate ?: LocalDate.MIN }
            items(ordered.size, key = { ordered[it].optString("id") }) { index ->
                val card = ordered[index]
                seriesFor(card, TrendMetric.EC)?.let { (series, range, _) -> GreenhouseTrendCard(card, series, range, today) { onFocus(card.optString("id")) } }
            }
            val excluded = shown.sumOf { seriesFor(it, TrendMetric.EC)?.first?.excluded ?: 0 }
            if (excluded > 0) item("excluded") {
                FarmInfoNote("$excluded pengukuran bertanda Perlu diperbaiki tidak masuk grafik. Catatannya tetap ada di Riwayat.", tone = FarmTone.Info)
            }
        }
        if (data != null && focused != null) seriesFor(focused, chosen)?.let { (series, range, readings) ->
            if (series.lastDate == null) item("empty") {
                FarmEmptyState(FarmIcon.Droplet, "Belum ada pengukuran $days hari terakhir",
                    "Grafik muncul begitu ${chosen.label} sebelum atau sesudah inject dicatat di greenhouse ini.", tone = FarmTone.Info)
            } else {
                item("chart") { FocusChartCard(series, range, today) }
                item("pairs-title") {
                    Text("Pasangan ukur", Modifier.padding(start = 4.dp, top = 8.dp), style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val first = today.minusDays(days - 1L)
                val pairs = readings.readings.filter { !it.at.atZone(Wib).toLocalDate().isBefore(first) }
                    .groupBy { it.at }.toSortedMap(compareByDescending { it }).values.toList()
                items(pairs.size, key = { pairs[it].first().id }) { index -> PairCard(pairs[index], readings.invalid) }
            }
        }
    }
}

@Composable
private fun Legend(range: Pair<BigDecimal, BigDecimal>?, metric: TrendMetric, showTarget: Boolean = range != null) {
    val colors = MaterialTheme.colorScheme
    val (_, teal) = farmToneColors(FarmTone.Info)
    FlowRowCompat {
        LegendItem("Sesudah inject") { Canvas(Modifier.size(20.dp, 8.dp)) { drawLine(teal, Offset(1f, size.height / 2), Offset(size.width - 1f, size.height / 2), 2.5.dp.toPx(), StrokeCap.Round) } }
        LegendItem("Sebelum inject") {
            Canvas(Modifier.size(20.dp, 8.dp)) {
                drawLine(colors.outline, Offset(1f, size.height / 2), Offset(size.width - 1f, size.height / 2), 2.dp.toPx(), StrokeCap.Round,
                    PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
            }
        }
        // The band key only where a band is drawn.
        if (showTarget) LegendItem(range?.let { "Target ${rangeText(it, metric)}" } ?: "Rentang target") {
            Box(Modifier.size(14.dp, 10.dp).background(bandColor(), RoundedCornerShape(3.dp)))
        }
    }
}

@Composable private fun FlowRowCompat(content: @Composable () -> Unit) {
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Large),
        verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
}

@Composable private fun LegendItem(text: String, mark: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        mark()
        Text(text, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable private fun bandColor(): Color = if (LocalFarmTheme.current.dark) FarmColors.Sage.copy(alpha = 0.22f) else FarmColors.Sage.copy(alpha = 0.75f)

@Composable
private fun GreenhouseTrendCard(card: JSONObject, series: TrendSeries, range: Pair<BigDecimal, BigDecimal>?, today: LocalDate, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val id = card.optString("id")
    val period = card.optJSONObject("period")
    val latest = series.lastReading
    Surface(Modifier.farmCardShadow().fillMaxWidth().clip(FarmShape.Card).clickable(role = Role.Button, onClick = onClick)
        .testTag("measurement-trend-$id"), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
        Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                FarmIconTile(FarmIcon.Droplet, tone = FarmTone.Info)
                // No reading: the line under the header says so, a chip would repeat it.
                val status = MeasurementTrend.status(series, range, today)
                val large = largeFont()
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(card.optString("name"), style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold)
                    Text(listOfNotNull(period?.text("variety") ?: "Belum ada tanam saat ini",
                        latest?.let { "terakhir ${whenText(it, today)}" }).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
                    if (large && status != TrendStatus.Empty) statusChip(status).let { (text, tone) -> FarmStatusChip(text, Modifier.padding(top = 4.dp), tone = tone) }
                }
                if (!large && status != TrendStatus.Empty) statusChip(status).let { (text, tone) -> FarmStatusChip(text, tone = tone) }
            }
            if (series.lastDate == null) {
                Text("Belum ada pengukuran ${series.days.size} hari terakhir.", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = colors.onSurfaceVariant)
            } else {
                LatestPair(series)
                TrendChart(series, range, Modifier.fillMaxWidth().height(120.dp), dayLabels = false)
                Row(Modifier.fillMaxWidth().padding(start = 30.dp)) {
                    Text(series.days.first().date.format(dayMonth), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    Text(range?.let { "Target ${rangeText(it, series.metric)}" } ?: "", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Text(series.days.last().date.format(dayMonth), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

private fun whenText(m: ManualMeasurement, today: LocalDate): String {
    val at = m.at.atZone(Wib)
    val time = at.format(DateTimeFormatter.ofPattern("HH.mm"))
    return when (at.toLocalDate()) { today -> "hari ini, $time"; today.minusDays(1) -> "kemarin, $time"; else -> "${at.format(dayMonth)}, $time" }
}

/** The last day's two readings side by side: cream before, teal after (mockup "Pasangan ukur"). */
@Composable
private fun LatestPair(series: TrendSeries) {
    val day = series.days.last { it.date == series.lastDate }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ReadingBox("Sebelum inject", day.before, series.metric, false, Modifier.weight(1f))
        ReadingBox("Sesudah inject", day.after, series.metric, true, Modifier.weight(1f))
    }
}

@Composable
private fun ReadingBox(label: String, value: BigDecimal?, metric: TrendMetric, after: Boolean, modifier: Modifier) {
    val (tealSurface, teal) = farmToneColors(FarmTone.Info)
    val colors = MaterialTheme.colorScheme
    Column(modifier.background(if (after) tealSurface else colors.surfaceVariant, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = if (after) teal else colors.onSurfaceVariant)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(metric.label, style = MaterialTheme.typography.bodyMedium)
            Text(value?.let { trendNumber(it, metric) } ?: "—", style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun FocusChartCard(series: TrendSeries, range: Pair<BigDecimal, BigDecimal>?, today: LocalDate) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.farmCardShadow().fillMaxWidth(), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
        Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            val (chipText, chipTone) = statusChip(MeasurementTrend.status(series, range, today))
            val title: @Composable (Modifier) -> Unit = { m ->
                Text("${series.metric.label} ${series.days.size} hari terakhir", m, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            if (largeFont()) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { title(Modifier); FarmStatusChip(chipText, tone = chipTone) }
            else Row(verticalAlignment = Alignment.CenterVertically) { title(Modifier.weight(1f)); FarmStatusChip(chipText, tone = chipTone) }
            TrendChart(series, range, Modifier.fillMaxWidth().height(190.dp), dayLabels = true)
            Legend(range, series.metric)
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.surfaceVariant))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Rata-rata sesudah", series.averageAfter()?.let { trendNumber(it, series.metric) } ?: "—", Modifier.weight(1f))
                Stat("Rata-rata naik saat inject", series.averageRise()?.let { (if (it.signum() > 0) "+" else "") + trendNumber(it, series.metric) } ?: "—",
                    Modifier.weight(1f))
            }
        }
    }
}

@Composable private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.ExtraBold)
    }
}

/** One time's readings (an entry records before and after together): the two boxes, who, and its state. */
@Composable
private fun PairCard(readings: List<ManualMeasurement>, invalid: Set<String>) {
    val colors = MaterialTheme.colorScheme
    val before = readings.find { it.moment == "before_injection" }
    val after = readings.find { it.moment != "before_injection" }
    val bad = readings.any { it.id in invalid }
    val queued = readings.any { it.queued }
    Surface(Modifier.farmCardShadow().fillMaxWidth().testTag("measurement-pair-${readings.first().id}"), shape = FarmShape.Card, color = colors.surface,
        border = farmCardEdge()) {
        Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FarmIconTile(FarmIcon.Droplet, tone = if (bad) FarmTone.Error else FarmTone.Info, size = 36.dp, shape = RoundedCornerShape(12.dp))
                Text(readings.first().at.atZone(Wib).format(dateTime), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                when {
                    bad -> FarmStatusChip("Perlu diperbaiki", tone = FarmTone.Error)
                    queued -> FarmStatusChip("Belum terkirim", tone = FarmTone.Amber)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PairBox("Sebelum inject", before, false, Modifier.weight(1f))
                PairBox("Sesudah inject", after, true, Modifier.weight(1f))
            }
            Text(listOfNotNull(readings.firstNotNullOfOrNull { it.recorder }?.let { "Pencatat: $it" }, "tidak masuk grafik".takeIf { bad },
                "PPM tidak diisi".takeIf { !bad && readings.all { it.ppm == null } }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun PairBox(label: String, m: ManualMeasurement?, after: Boolean, modifier: Modifier) {
    val (tealSurface, teal) = farmToneColors(FarmTone.Info)
    val colors = MaterialTheme.colorScheme
    Column(modifier.background(if (after) tealSurface else colors.surfaceVariant, RoundedCornerShape(14.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = if (after) teal else colors.onSurfaceVariant)
        listOf(TrendMetric.EC to m?.ec, TrendMetric.PPM to m?.ppm).forEach { (metric, raw) ->
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(metric.label, style = MaterialTheme.typography.bodyMedium)
                Text(raw?.toBigDecimalOrNull()?.let { trendNumber(it, metric) } ?: "—",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * The line chart: three gridlines with values on the left, the target band, before injection dashed and after injection
 * solid. A day without a reading breaks the line instead of joining across it; a lone day is a dot.
 */
@Composable
private fun TrendChart(series: TrendSeries, range: Pair<BigDecimal, BigDecimal>?, modifier: Modifier, dayLabels: Boolean) {
    val colors = MaterialTheme.colorScheme
    val (_, teal) = farmToneColors(FarmTone.Info)
    val dashed = colors.outline
    val grid = colors.surfaceVariant
    val band = bandColor()
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 10.sp, color = colors.onSurfaceVariant)
    val values = series.days.flatMap { listOfNotNull(it.before, it.after) } + listOfNotNull(range?.first, range?.second)
    val metric = series.metric
    val pad = if (metric == TrendMetric.EC) BigDecimal("0.3") else BigDecimal("100")
    val lo = (values.minOrNull() ?: BigDecimal.ONE) - pad
    val hi = (values.maxOrNull() ?: BigDecimal("2")) + pad
    val description = buildString {
        append("${metric.label} sesudah inject")
        series.days.mapNotNull { it.after }.let { when (it.size) { 0 -> append(" belum ada"); 1 -> append(" satu bacaan ${trendNumber(it.single(), metric)}")
            else -> append(" dari ${trendNumber(it.first(), metric)} ke ${trendNumber(it.last(), metric)}") } }
        append(" dalam ${series.days.size} hari")
        range?.let { append(", target ${rangeText(it, metric)}") }
    }
    Canvas(modifier.semantics { contentDescription = description }) {
        val left = 30.dp.toPx()
        val bottom = if (dayLabels) size.height - 18.dp.toPx() else size.height - 4.dp.toPx()
        val top = 6.dp.toPx()
        val span = (hi - lo).toFloat().takeIf { it > 0f } ?: 1f
        fun y(v: BigDecimal) = bottom - ((v - lo).toFloat() / span) * (bottom - top)
        val step = if (series.days.size > 1) (size.width - left - 6.dp.toPx()) / (series.days.size - 1) else 0f
        fun x(i: Int) = left + 4.dp.toPx() + i * step - (if (i == series.days.lastIndex) 4.dp.toPx() else 0f)
        range?.let { (a, b) ->
            val y1 = y(b); val y2 = y(a)
            drawRoundRect(band, Offset(left, y1 - (if (y2 - y1 < 2f) 1.5f else 0f)), Size(size.width - left, maxOf(y2 - y1, 3f)), CornerRadius(4.dp.toPx()))
        }
        (1..3).forEach { k ->
            // The line sits on a round value (EC to 0,1, PPM to 10), so its label is exactly where it is drawn.
            val raw = lo + (hi - lo).multiply(BigDecimal(k)).divide(BigDecimal(4), 6, java.math.RoundingMode.HALF_UP)
            val v = if (metric == TrendMetric.EC) raw.setScale(1, java.math.RoundingMode.HALF_UP)
                else raw.divide(BigDecimal.TEN, 0, java.math.RoundingMode.HALF_UP).multiply(BigDecimal.TEN)
            val gy = y(v)
            drawLine(grid, Offset(left, gy), Offset(size.width, gy), 1.dp.toPx())
            val label = trendNumber(v, metric)
            val layout = measurer.measure(label, labelStyle)
            drawText(layout, topLeft = Offset(0f, gy - layout.size.height / 2f))
        }
        fun line(pick: (Int) -> BigDecimal?, color: Color, width: Float, effect: PathEffect?, lastDot: Boolean) {
            var path: Path? = null
            var run = 0
            series.days.indices.forEach { i ->
                val v = pick(i)
                if (v == null) {
                    path?.let { if (run > 1) drawPath(it, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect)) }
                    path = null; run = 0
                } else {
                    val p = Offset(x(i), y(v))
                    if (path == null) { path = Path().apply { moveTo(p.x, p.y) } } else path!!.lineTo(p.x, p.y)
                    run++
                    val lone = (i == 0 || pick(i - 1) == null) && (i == series.days.lastIndex || pick(i + 1) == null)
                    if (lone) drawCircle(color, 3.5.dp.toPx(), p)
                }
            }
            path?.let { if (run > 1) drawPath(it, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect)) }
            if (lastDot) series.days.indices.lastOrNull { pick(it) != null }?.let { drawCircle(color, 4.5.dp.toPx(), Offset(x(it), y(pick(it)!!))) }
        }
        line({ series.days[it].before }, dashed, 2.dp.toPx(), PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())), false)
        line({ series.days[it].after }, teal, 2.5.dp.toPx(), null, true)
        if (dayLabels) series.days.forEachIndexed { i, d ->
            if (series.days.size <= 7 || i % 2 == series.days.lastIndex % 2) {
                val layout = measurer.measure(d.date.dayOfMonth.toString(), labelStyle)
                drawText(layout, topLeft = Offset(x(i) - layout.size.width / 2f, size.height - layout.size.height))
            }
        }
    }
}

/**
 * One card per greenhouse for the dashboard, from the device context: its name and active flag, and the group the
 * calendar records into today (open season, sown) as the period whose target band applies.
 */
internal fun trendCards(context: com.inofarm.jogja.feature.context.CultivationUiState): List<JSONObject> {
    val today = Instant.now().atZone(Wib).toLocalDate()
    return context.greenhouses.map { gh ->
        val pick = runCatching { context.workerDefault(gh, today).group }.getOrNull()
        val group = context.groups.find { it.optString("id") == pick }
        JSONObject().put("id", gh.optString("id")).put("name", gh.optString("name")).put("active", gh.optBoolean("active", true))
            .put("period", JSONObject().put("group_id", group?.optString("id") ?: JSONObject.NULL)
                .put("variety", com.inofarm.jogja.feature.harvest.varietyName(context, group) ?: JSONObject.NULL))
    }
}

/** Font scale above 1,3: rows that put a chip beside a title stack instead (U8 rule). */
@Composable private fun largeFont() = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
