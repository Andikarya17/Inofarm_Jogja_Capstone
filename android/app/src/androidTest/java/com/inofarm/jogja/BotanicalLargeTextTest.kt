package com.inofarm.jogja

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.managerhome.ManagerNavigation
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Font size 2.0 on a 360 dp phone: names and rupiah amounts are never cut in the middle. */
class BotanicalLargeTextTest {
    @get:Rule val rule = createComposeRule()

    private fun large(content: @Composable () -> Unit) = rule.setContent { InofarmTheme { BotanicalTheme {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) { Box(Modifier.width(360.dp)) { content() } }
    } } }

    private fun layout(text: String): TextLayoutResult = mutableListOf<TextLayoutResult>().also { out ->
        rule.onNodeWithText(text, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(out) }
    }.first()

    @Test fun tabNamesStayOnOneLine() {
        large { ManagerNavigation(0, {}, {}, true) }
        for (name in listOf("Beranda", "Riwayat", "Catat", "Keuangan", "Kelola")) layout(name).let {
            assertEquals(name, 1, it.lineCount); assertFalse(name, it.hasVisualOverflow)
        }
    }

    @Test fun longAmountShrinksInsteadOfBreaking() {
        large { FitText("Rp1.234.567.890,50", BotanicalType.seasonTotal, Color.Black, Modifier.width(280.dp)) }
        layout("Rp1.234.567.890,50").let { assertEquals(1, it.lineCount); assertFalse(it.hasVisualOverflow) }
    }

    @Test fun headingKeepsItsWordsWhole() {
        large { HeadWithNote("Greenhouse saya", "Musim Uji Des · 2 dari 2 GH", BotanicalType.heading, BotanicalType.saleDetail, Color.Black, Color.Black) }
        val text = layout("Greenhouse saya")
        repeat(text.lineCount - 1) { assertEquals(' ', "Greenhouse saya"[text.getLineEnd(it) - 1]) }
    }
}
