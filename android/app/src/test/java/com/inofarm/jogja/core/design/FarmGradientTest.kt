package com.inofarm.jogja.core.design

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

/** The hero gradient follows CSS `linear-gradient(<angle>deg, …)`: 0° points up, 90° right, and the line spans the box. */
class FarmGradientTest {
    private fun assertNear(expected: Offset, actual: Offset) {
        assertEquals(expected.x, actual.x, 0.01f)
        assertEquals(expected.y, actual.y, 0.01f)
    }

    @Test fun downwardGradientRunsTopToBottom() {
        val (start, end) = cssGradientLine(180f, Size(100f, 200f))
        assertNear(Offset(50f, 0f), start)
        assertNear(Offset(50f, 200f), end)
    }

    @Test fun rightwardGradientRunsLeftToRight() {
        val (start, end) = cssGradientLine(90f, Size(100f, 200f))
        assertNear(Offset(0f, 100f), start)
        assertNear(Offset(100f, 100f), end)
    }

    @Test fun mockupAngleLeansDownAndRight() {
        // 150°: the CSS gradient line length is |w·sin a| + |h·cos a| = 100·0.5 + 100·0.866 = 136.6 for a square.
        val (start, end) = cssGradientLine(150f, Size(100f, 100f))
        assertNear(Offset(50f - 0.5f * 68.30f, 50f - 0.866f * 68.30f), start)
        assertNear(Offset(50f + 0.5f * 68.30f, 50f + 0.866f * 68.30f), end)
    }
}
