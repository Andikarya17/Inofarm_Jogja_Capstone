package com.inofarm.jogja.core.design

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cards lift with a soft shadow on the light page and keep a thin edge on the forest page, where a shadow does not read. */
class FarmSurfaceTest {
    @Test fun lightCardsHaveNoBorder() = assertFalse(farmCardBorder(dark = false))

    @Test fun darkCardsKeepTheirEdge() = assertTrue(farmCardBorder(dark = true))
}
