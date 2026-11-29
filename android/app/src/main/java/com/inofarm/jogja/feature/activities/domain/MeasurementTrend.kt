package com.inofarm.jogja.feature.activities.domain

import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class TrendMetric(val parameter: String, val label: String, val unit: String) {
    EC("manual_ec", "EC", "mS/cm"), PPM("manual_ppm", "PPM", "ppm")
}

/** One calendar day (WIB): the day's last reading before and after injection, null when not measured. */
data class TrendDay(val date: LocalDate, val before: BigDecimal?, val after: BigDecimal?)

data class TrendSeries(val days: List<TrendDay>, val latest: ManualMeasurement?, val latestBefore: ManualMeasurement?,
                       /** Readings in the window left out because the manager marked them "Perlu diperbaiki". */
                       val excluded: Int, val metric: TrendMetric) {
    val lastDate: LocalDate? get() = days.lastOrNull { it.after != null || it.before != null }?.date
    /** The newest reading kept, before or after injection: what "terakhir" refers to. */
    val lastReading: ManualMeasurement? get() = listOfNotNull(latest, latestBefore).maxByOrNull { it.at }
    private fun mean(values: List<BigDecimal>) = values.takeIf { it.isNotEmpty() }
        ?.fold(BigDecimal.ZERO, BigDecimal::add)?.divide(BigDecimal(values.size), 2, RoundingMode.HALF_UP)
    fun averageAfter(): BigDecimal? = mean(days.mapNotNull { it.after })
    /** How much a day's injection raised the reading, averaged over days with both readings. */
    fun averageRise(): BigDecimal? = mean(days.mapNotNull { d -> d.after?.let { a -> d.before?.let { a - it } } })
}

sealed interface TrendStatus {
    data object Empty : TrendStatus
    data class Stale(val days: Long) : TrendStatus
    data object NoTarget : TrendStatus
    data object Within : TrendStatus
    data object Above : TrendStatus
    data object Below : TrendStatus
}

/** A device row before parsing: whether it waits to be sent, whether that wait is a cancel, and its server revision. */
data class TrendCandidate(val id: String, val queued: Boolean, val cancelQueued: Boolean, val serverVersion: Long?)

/** [dropped]: cancels not sent yet (gone for the manager already); [invalid]: the sent revision marked "Perlu diperbaiki". */
data class TrendScreen(val dropped: Set<String>, val invalid: Set<String>)

object MeasurementTrend {
    /**
     * As Beranda's latest reading does: a queued cancel hides the reading, and a queued revision has no decision yet
     * (a correction of a reading marked "Perlu diperbaiki" shows as "Belum terkirim", not as still invalid).
     */
    fun screen(rows: List<TrendCandidate>, decisions: Map<String, String>): TrendScreen = TrendScreen(
        rows.filter { it.cancelQueued }.map { it.id }.toSet(),
        rows.filter { !it.queued && it.serverVersion != null && decisions["${it.id}#${it.serverVersion}"] == "invalid" }.map { it.id }.toSet())

    private fun value(m: ManualMeasurement, metric: TrendMetric) =
        (if (metric == TrendMetric.EC) m.ec else m.ppm)?.toBigDecimalOrNull()

    /**
     * [readings] are parsed device records; [invalid] holds the ids whose current revision the manager marked
     * "Perlu diperbaiki". A reading without a moment (before 20 Nov 2026) counts as the day's main reading.
     */
    fun build(readings: List<ManualMeasurement>, invalid: Set<String>, today: LocalDate, days: Int, metric: TrendMetric): TrendSeries {
        val first = today.minusDays(days - 1L)
        val inWindow = readings.filter { it.at.atZone(ActivityDraft.WIB).toLocalDate().let { d -> !d.isBefore(first) && !d.isAfter(today) } }
            .filter { value(it, metric) != null }
        val kept = inWindow.filter { it.id !in invalid }
        val byDay = kept.groupBy { it.at.atZone(ActivityDraft.WIB).toLocalDate() }
        val series = (0 until days).map { first.plusDays(it.toLong()) }.map { date ->
            val day = byDay[date].orEmpty()
            fun last(before: Boolean) = day.filter { (it.moment == "before_injection") == before }.maxByOrNull { it.at }?.let { value(it, metric) }
            TrendDay(date, last(true), last(false))
        }
        return TrendSeries(series, kept.filter { it.moment != "before_injection" }.maxByOrNull { it.at },
            kept.filter { it.moment == "before_injection" }.maxByOrNull { it.at }, inWindow.size - kept.size, metric)
    }

    /** The target band: minimum..maximum, or value ± tolerance (a single value without tolerance is a line). */
    fun range(target: JSONObject?): Pair<BigDecimal, BigDecimal>? {
        target ?: return null
        fun d(key: String) = target.takeUnless { it.isNull(key) }?.optString(key)?.toBigDecimalOrNull()
        val min = d("minimum"); val max = d("maximum")
        if (min != null && max != null) return min to max
        val value = d("target_value") ?: return null
        val tolerance = d("tolerance") ?: BigDecimal.ZERO
        return (value - tolerance) to (value + tolerance)
    }

    fun status(series: TrendSeries, range: Pair<BigDecimal, BigDecimal>?, today: LocalDate): TrendStatus {
        val last = series.lastDate ?: return TrendStatus.Empty
        val gap = ChronoUnit.DAYS.between(last, today)
        if (gap >= 2) return TrendStatus.Stale(gap)
        range ?: return TrendStatus.NoTarget
        val reading = series.days.last { it.date == last }.let { it.after ?: it.before } ?: return TrendStatus.NoTarget
        return when {
            reading > range.second -> TrendStatus.Above
            reading < range.first -> TrendStatus.Below
            else -> TrendStatus.Within
        }
    }
}
