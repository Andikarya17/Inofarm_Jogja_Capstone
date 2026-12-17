package com.inofarm.jogja

import com.inofarm.jogja.core.network.FinanceHttpApi
import com.inofarm.jogja.core.network.SeasonExportTransport
import com.inofarm.jogja.feature.history.ActivityPreview
import com.inofarm.jogja.feature.history.HistoryPick
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest
import java.time.LocalDate

class ActivityExportTest {
    private val day = LocalDate.of(2026, 12, 17)
    private val start = day.minusDays(3)
    private val preview = ActivityPreview("test.xlsx", start, day, start, day, 1, 0)

    @Test fun presetsIntersectSeasonAndDoNotMoveTodayIntoClosedSeason() {
        listOf("", HistoryPick.WEEK, "month").forEach {
            assertEquals(start to day, preview.range(HistoryPick(range = it), day))
        }
        assertEquals(day to day, preview.range(HistoryPick(range = "today"), day))
        assertNull(preview.range(HistoryPick(range = "today"), day.plusDays(1)))
        assertNull(preview.range(HistoryPick(range = HistoryPick.WEEK), day.plusDays(7)))
        assertNull(preview.range(HistoryPick(range = "month"), day.plusMonths(1)))
    }

    @Test fun customMustBeOrderedAndWithinSeason() {
        val pick = HistoryPick(range = HistoryPick.CUSTOM, from = day.toString())
        assertEquals(day to day, preview.range(pick, day))
        assertNull(preview.range(pick.copy(until = start.toString()), day))
        assertNull(preview.range(pick.copy(until = day.plusDays(1).toString()), day))
        assertNull(preview.range(pick.copy(from = start.minusDays(1).toString()), day))
        assertNull(preview.range(pick.copy(from = ""), day))
    }

    @Test fun emptyPreviewRetainsExcludedCountAndSanitizesDocumentName() {
        val result = ActivityPreview.from(JSONObject().put("filename", "GH/a.xlsx").put("window_start", start.toString())
            .put("window_end", day.toString()).put("from", start.toString()).put("to", day.toString())
            .put("count", 0).put("excluded", 3))
        assertEquals(preview.copy(name = "GH_a.xlsx", count = 0, excluded = 3), result)
    }

    @Test fun sendsMemberSeasonAndExactDatesWithBearerAndChecksDigest() {
        MockWebServer().use { server ->
            server.start()
            val body = "PK-fixture".toByteArray()
            val sha = MessageDigest.getInstance("SHA-256").digest(body).joinToString("") { "%02x".format(it) }
            fun response(hash: String) = MockResponse().setBody("PK-fixture").addHeader("Content-Type", SeasonExportTransport.MIME)
                .addHeader("X-Content-SHA256", hash)
            val query = mapOf("greenhouse_id" to "gh", "season_id" to "member", "from" to start.toString(), "to" to day.toString())
            fun fetch() = runBlocking { FinanceHttpApi(true).exportActivities(server.url("/api/v2/").toString(), "test", query) }
            server.enqueue(response(sha))
            assertArrayEquals(body, fetch().bytes)
            val request = server.takeRequest()
            assertEquals("Bearer test", request.getHeader("Authorization"))
            assertEquals("/api/v2/reports/activity-export", request.requestUrl!!.encodedPath)
            assertEquals(query.keys, request.requestUrl!!.queryParameterNames)
            query.forEach { (key, value) -> assertEquals(value, request.requestUrl!!.queryParameter(key)) }
            server.enqueue(response("0".repeat(64)))
            assertThrows(IllegalArgumentException::class.java) { fetch() }
        }
    }
}
