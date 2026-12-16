package com.inofarm.jogja

import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.feature.activities.lastTypedAge
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LastTypedAgeTest {
    private fun record(id: String, day: String, at: String, batch: String? = null) = LocalRecord(id, "activity", "gh", 1, null, null,
        JSONObject().put("occurred_at", at).put("age_basis", "hst").put("age_day", day).put("entry_batch_id", batch ?: JSONObject.NULL),
        null, null, SyncState.LOCAL, null)

    /** The form autosaves what is typed; the hint must keep naming the record before it. */
    @Test fun entryBeingFilledInIsNotItsOwnLastAge() {
        val saved = record("a", "30", "2026-12-14T08:00:00+07:00")
        val open = record("b", "4", "2026-12-16T08:00:00+07:00")
        assertEquals("HST 30 · diisi 14 Des", lastTypedAge(listOf(saved, open), "gh", except = "b"))
        assertEquals("HST 4 · diisi 16 Des", lastTypedAge(listOf(saved, open), "gh"))
    }

    @Test fun sectionsOfTheOpenEntryAreLeftOutToo() =
        assertNull(lastTypedAge(listOf(record("s1", "4", "2026-12-16T08:00:00+07:00", batch = "b")), "gh", except = "b"))
}
