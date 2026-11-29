package com.inofarm.jogja.core.design

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

/** One colour per kind of record (mockup 29 Nov 2026): the container and its content for each tone. */
class FarmToneTest {
    @Test fun salesToneUsesTheFinanceChartAmberInLight() =
        assertEquals(Color(0xFFF6EEDD) to Color(0xFF8A5414), farmTonePair(FarmTone.Sales, dark = false))

    @Test fun salesToneUsesTheSalesPanelPairInDark() =
        assertEquals(FarmColors.WarningSurfaceDark to Color(0xFFDCC28C), farmTonePair(FarmTone.Sales, dark = true))

    @Test fun neutralToneIsInkOnSoft() =
        assertEquals(Color(0xFFE6EBD9) to Color(0xFF142B23), farmTonePair(FarmTone.Neutral, dark = false))

    @Test fun goodToneIsBrandOnSage() =
        assertEquals(Color(0xFFD4E4B7) to Color(0xFF2B503D), farmTonePair(FarmTone.Good, dark = false))

    @Test fun infoToneIsTealOnInfoSurface() =
        assertEquals(Color(0xFFE7F0F2) to Color(0xFF365B66), farmTonePair(FarmTone.Info, dark = false))

    @Test fun amberToneStaysTheDefectWarning() =
        assertEquals(Color(0xFFFFF0D9) to Color(0xFF805016), farmTonePair(FarmTone.Amber, dark = false))
}
