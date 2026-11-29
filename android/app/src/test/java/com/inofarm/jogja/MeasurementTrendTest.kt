package com.inofarm.jogja

import com.inofarm.jogja.feature.activities.domain.ManualMeasurement
import com.inofarm.jogja.feature.activities.domain.MeasurementTrend
import com.inofarm.jogja.feature.activities.domain.TrendCandidate
import com.inofarm.jogja.feature.activities.domain.TrendMetric
import com.inofarm.jogja.feature.activities.domain.TrendStatus
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/** Dasbor pengukuran (manager, 29 Nov 2026): EC before and after injection per day, from readings on the device. */
class MeasurementTrendTest {
    private val today = LocalDate.parse("2026-11-29")
    private fun m(id: String, at: String, ec: String?, moment: String?, ppm: String? = null) =
        ManualMeasurement(id, Instant.parse(at), ec, ppm, "Pekerja 1", false, "pending", moment)

    @Test fun oneValuePerDayAndMomentTheLatestWins() {
        val t = MeasurementTrend.build(listOf(
            m("1", "2026-11-28T23:10:00Z", "1.8", "before_injection"), // 29 Nov 06.10 WIB
            m("2", "2026-11-29T00:10:00Z", "2.4", "after_injection"),
            m("3", "2026-11-28T22:00:00Z", "2.1", "after_injection"), // earlier on 29 Nov WIB
            m("4", "2026-11-27T01:00:00Z", "2.2", "after_injection")), emptySet(), today, 7, TrendMetric.EC)
        assertEquals(7, t.days.size)
        assertEquals(LocalDate.parse("2026-11-23"), t.days.first().date)
        assertEquals(0, t.days.last().after!!.compareTo(BigDecimal("2.4")))
        assertEquals(0, t.days.last().before!!.compareTo(BigDecimal("1.8")))
        assertNull(t.days[5].after) // 28 Nov: not measured
        assertEquals(0, t.days[4].after!!.compareTo(BigDecimal("2.2")))
        assertEquals("2", t.latest?.id)
    }

    @Test fun lastReadingIsTheNewestOfEitherMoment() {
        val t = MeasurementTrend.build(listOf(
            m("1", "2026-11-18T11:54:00Z", "2.3", "after_injection"),
            m("2", "2026-11-21T01:00:00Z", "2.1", "before_injection")), emptySet(), today, 14, TrendMetric.EC)
        assertEquals("2", t.lastReading?.id)
        assertEquals(LocalDate.parse("2026-11-21"), t.lastDate)
    }

    @Test fun queuedCancelIsDroppedAndQueuedCorrectionWaitsForANewDecision() {
        val decisions = mapOf("a#2" to "invalid", "b#3" to "invalid", "c#1" to "valid")
        val screen = MeasurementTrend.screen(listOf(
            TrendCandidate("a", queued = false, cancelQueued = false, serverVersion = 2), // accepted and marked invalid
            TrendCandidate("b", queued = true, cancelQueued = false, serverVersion = 3),  // correction of an invalid revision, not sent yet
            TrendCandidate("c", queued = false, cancelQueued = false, serverVersion = 1),
            TrendCandidate("d", queued = true, cancelQueued = true, serverVersion = 4)), decisions)
        assertEquals(setOf("a"), screen.invalid)
        assertEquals(setOf("d"), screen.dropped)
    }

    @Test fun invalidReadingsAndOlderDaysAreLeftOut() {
        val t = MeasurementTrend.build(listOf(
            m("1", "2026-11-29T00:00:00Z", "4.2", "after_injection"),
            m("2", "2026-11-28T00:00:00Z", "2.3", "after_injection"),
            m("3", "2026-11-10T00:00:00Z", "2.0", "after_injection")), setOf("1"), today, 7, TrendMetric.EC)
        assertEquals(1, t.excluded)
        assertNull(t.days.last().after)
        assertEquals("2", t.latest?.id)
        assertEquals(1, t.days.count { it.after != null })
    }

    @Test fun readingWithoutMomentGoesOnTheMainLine() {
        val t = MeasurementTrend.build(listOf(m("1", "2026-11-29T00:00:00Z", "2.0", null)), emptySet(), today, 7, TrendMetric.EC)
        assertEquals(0, t.days.last().after!!.compareTo(BigDecimal("2.0")))
        assertNull(t.days.last().before)
    }

    @Test fun ppmIsReadWhenAsked() {
        val t = MeasurementTrend.build(listOf(m("1", "2026-11-29T00:00:00Z", "2.0", "after_injection", "1200")), emptySet(), today, 14, TrendMetric.PPM)
        assertEquals(14, t.days.size)
        assertEquals(0, t.days.last().after!!.compareTo(BigDecimal("1200")))
    }

    @Test fun targetRangeFromBoundsOrValueAndTolerance() {
        val bounds = MeasurementTrend.range(JSONObject().put("minimum", "1.8").put("maximum", "2.4").put("target_value", JSONObject.NULL).put("tolerance", JSONObject.NULL))!!
        assertEquals(0, bounds.first.compareTo(BigDecimal("1.8"))); assertEquals(0, bounds.second.compareTo(BigDecimal("2.4")))
        val single = MeasurementTrend.range(JSONObject().put("minimum", JSONObject.NULL).put("maximum", JSONObject.NULL).put("target_value", "2.0").put("tolerance", "0.2"))!!
        assertEquals(0, single.first.compareTo(BigDecimal("1.8"))); assertEquals(0, single.second.compareTo(BigDecimal("2.2")))
        assertNull(MeasurementTrend.range(JSONObject().put("minimum", JSONObject.NULL).put("maximum", JSONObject.NULL).put("target_value", JSONObject.NULL).put("tolerance", JSONObject.NULL)))
        assertNull(MeasurementTrend.range(null))
    }

    @Test fun statusSaysStaleThenRange() {
        val recent = MeasurementTrend.build(listOf(m("1", "2026-11-29T00:00:00Z", "2.6", "after_injection")), emptySet(), today, 7, TrendMetric.EC)
        assertEquals(TrendStatus.Above, MeasurementTrend.status(recent, BigDecimal("1.8") to BigDecimal("2.4"), today))
        assertEquals(TrendStatus.NoTarget, MeasurementTrend.status(recent, null, today))
        val inside = MeasurementTrend.build(listOf(m("1", "2026-11-28T00:00:00Z", "2.4", "after_injection")), emptySet(), today, 7, TrendMetric.EC)
        assertEquals(TrendStatus.Within, MeasurementTrend.status(inside, BigDecimal("1.8") to BigDecimal("2.4"), today))
        val old = MeasurementTrend.build(listOf(m("1", "2026-11-25T00:00:00Z", "2.0", "after_injection")), emptySet(), today, 7, TrendMetric.EC)
        assertEquals(TrendStatus.Stale(4), MeasurementTrend.status(old, BigDecimal("1.8") to BigDecimal("2.4"), today))
        val none = MeasurementTrend.build(emptyList(), emptySet(), today, 7, TrendMetric.EC)
        assertEquals(TrendStatus.Empty, MeasurementTrend.status(none, null, today))
    }

    @Test fun averagesRoundHalfUpToTwoPlaces() {
        val t = MeasurementTrend.build(listOf(
            m("1", "2026-11-29T00:00:00Z", "2.4", "after_injection"), m("2", "2026-11-28T23:00:00Z", "1.8", "before_injection"),
            m("3", "2026-11-28T00:00:00Z", "2.25", "after_injection"), m("4", "2026-11-27T23:00:00Z", "1.8", "before_injection"),
            m("5", "2026-11-27T00:00:00Z", "2.0", "after_injection")), emptySet(), today, 7, TrendMetric.EC)
        assertEquals("2.22", t.averageAfter()!!.toPlainString())
        assertEquals("0.53", t.averageRise()!!.toPlainString())
    }
}
