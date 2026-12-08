package com.inofarm.jogja

import com.inofarm.jogja.feature.FinanceDestination
import com.inofarm.jogja.feature.farmseason.FarmSeason
import com.inofarm.jogja.feature.farmseason.FarmSeasonNav
import com.inofarm.jogja.feature.farmseason.SeasonReportList
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class SeasonReportListTest {
    private fun season(id: String, start: String, closedAt: String?) = FarmSeason(id, "Musim $id", LocalDate.parse(start), null,
        open = closedAt == null, closedAt = closedAt, closedByName = null, version = 2, members = emptyList(), salesAmount = BigDecimal.ZERO)

    @Test fun closedOnlyNewestFirst() {
        val running = season("berjalan", "2026-11-01", null)
        val older = season("lama", "2026-01-10", "2026-04-01T03:00:00.000000Z")
        val newer = season("baru", "2026-05-01", "2026-08-01T03:00:00.000000Z")

        assertEquals(listOf("baru", "lama"), SeasonReportList.closed(listOf(older, running, newer)).map { it.id })
    }

    @Test fun reportArchiveBackReturnsToTheList() {
        val list = FarmSeasonNav().openReports()
        assertEquals(FinanceDestination.Page("season-report-list"), list.pageDestination)

        val opened = list.openArchive("a1")

        assertEquals(FinanceDestination.Page("farm-season-archive"), opened.pageDestination)
        assertEquals(list, opened.back())
        assertEquals(FarmSeasonNav(), list.back())
    }
}
