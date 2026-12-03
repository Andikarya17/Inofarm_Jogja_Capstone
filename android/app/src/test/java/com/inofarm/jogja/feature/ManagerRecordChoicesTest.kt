package com.inofarm.jogja.feature

import org.junit.Assert.assertTrue
import org.junit.Test

class ManagerRecordChoicesTest {
    /** The eye toggle is gone (2 Dec 2026): real costs always show, so Catat always offers an expense. */
    @Test fun recordSheetAlwaysOffersExpense() {
        assertTrue(RecordChoice.EXPENSE in managerRecordChoices())
        assertTrue(RecordChoice.SALE in managerRecordChoices())
    }
}
