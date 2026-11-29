package com.inofarm.jogja.feature.activities

import com.inofarm.jogja.core.database.LocalFinanceStore
import com.inofarm.jogja.core.database.LocalHistoryFilter
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.core.session.FinanceSessionVault
import com.inofarm.jogja.feature.activities.domain.ActivityType
import com.inofarm.jogja.feature.activities.domain.ManualMeasurement
import com.inofarm.jogja.feature.activities.domain.MeasurementTrend
import com.inofarm.jogja.feature.activities.domain.TrendCandidate
import com.inofarm.jogja.core.contracts.SyncState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Readings of one greenhouse from the device cache, and which of them the manager marked "Perlu diperbaiki". */
data class GreenhouseReadings(val readings: List<ManualMeasurement>, val invalid: Set<String>)

/** Dasbor pengukuran (29 Nov 2026): reads only what sync already put on the phone; nothing is fetched or written. */
class MeasurementTrendRepository(private val vault: FinanceSessionVault, private val store: LocalFinanceStore) {
    suspend fun readings(session: FinanceSession, ticket: Long, greenhouse: String, today: LocalDate, days: Int): GreenhouseReadings =
        withContext(Dispatchers.IO) {
            check(vault.matches(ticket, session.scope)) { "Sesi berubah." }
            val scope = session.scope.key
            val filter = LocalHistoryFilter(type = ActivityType.MEASUREMENT.wire, greenhouseId = greenhouse, recordState = "active",
                from = today.minusDays(days - 1L).toString(), until = today.toString())
            val rows = store.records(scope, 1000, kind = "activity", filter = filter)
            // The latest decision per revision, as the history list reads it; only the revision now on the device counts.
            val decisions = store.cachedAll(scope, "activity_review", greenhouse)
                .associate { "${it.optString("activity_id")}#${it.optLong("activity_version")}" to it.optString("decision") }
            val screen = MeasurementTrend.screen(rows.map { row ->
                TrendCandidate(row.id, row.syncState == SyncState.QUEUED, store.cancelQueued(scope, row), row.serverVersion)
            }, decisions)
            GreenhouseReadings(rows.filter { it.id !in screen.dropped }.mapNotNull { ManualMeasurement.from(it, today) }, screen.invalid)
        }
}
