package com.inofarm.jogja

import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.feature.activities.dayEntryLines
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class DayEntryLinesTest {
    private fun section(id: String, type: String, at: String, by: String?, batch: String = "a") = LocalRecord(id, "activity", "gh", 1, null, null,
        JSONObject().put("occurred_at", at).put("activity_type", type).put("entry_batch_id", batch).put("recorded_by_name", by ?: JSONObject.NULL),
        null, null, SyncState.QUEUED, null)

    @Test fun oneLinePerTimeAndRecorderInWibOrder() = assertEquals(
        listOf("08.10 · Sari: Pengukuran, Nutrisi AB Mix", "16.00 · Anda: Penyemprotan"),
        dayEntryLines(listOf(
            section("3", "spray", "2026-12-22T16:00:00+07:00", null),
            section("1", "measurement", "2026-12-22T01:10:00Z", "Sari"),
            section("4", "measurement", "2026-12-22T01:10:00Z", "Sari"),
            section("2", "nutrition", "2026-12-22T01:10:00Z", "Sari")), own = "b"))

    @Test fun theOpenEntryIsNotAnnouncedToItself() =
        assertEquals(emptyList<String>(), dayEntryLines(listOf(section("1", "measurement", "2026-12-22T01:10:00Z", "Sari", batch = "b")), own = "b"))
}
