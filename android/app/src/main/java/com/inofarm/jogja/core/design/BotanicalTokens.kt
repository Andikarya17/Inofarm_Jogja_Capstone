package com.inofarm.jogja.core.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.R

/** Scoped to migrated manager screens. The worker theme stays independent. */
internal class BotanicalPalette(dark: Boolean) {
    val background = if (dark) Color(0xFF121A15) else Color(0xFFF6F1E4)
    val surface = if (dark) Color(0xFF1B261F) else Color(0xFFFFFCF3)
    val variant = if (dark) Color(0xFF233029) else Color(0xFFF1EBD9)
    val ink = if (dark) Color(0xFFE9EFE0) else Color(0xFF1E3B2C)
    val muted = if (dark) Color(0xFFB2BFAE) else Color(0xFF4E5F53)
    val outline = if (dark) Color(0xFF33433A) else Color(0xFFE4DDC8)
    val sage = if (dark) Color(0xFF26372B) else Color(0xFFE3EAD2)
    val duo = if (dark) Color(0xFF3F5E43) else Color(0xFFC9D9B0)
    val honey = if (dark) Color(0xFF3A3020) else Color(0xFFF4E6C4)
    val onHoney = if (dark) Color(0xFFF1D48E) else Color(0xFF6B4A12)
    val onTerra = if (dark) Color(0xFFF0A882) else Color(0xFF8E3F1F)
    val scrim = if (dark) Color.Black.copy(alpha = .6f) else Color(0x80142119)
}

private val day = BotanicalPalette(false)
private val night = BotanicalPalette(true)
internal val botanical: BotanicalPalette
    @Composable get() = if (LocalFarmTheme.current.dark) night else day

@OptIn(ExperimentalTextApi::class)
private fun fraunces(size: Int) = FontFamily(Font(R.font.fraunces_variable, FontWeight.SemiBold,
    variationSettings = FontVariation.Settings(FontVariation.weight(600), FontVariation.Setting("opsz", size.toFloat()),
        FontVariation.Setting("SOFT", 0f), FontVariation.Setting("WONK", 0f))))

internal object BotanicalType {
    private fun style(size: Double, weight: Int, height: Double = size * 1.4, serif: Boolean = false) =
        TextStyle(fontFamily = if (serif) fraunces(size.toInt()) else FarmFamily,
            fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = height.sp,
            letterSpacing = (if (!serif) 0.0 else if (size == 24.0) -.48 else -.27).sp,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
    val sheetTitle = style(24.0, 600, serif = true)
    val section = style(18.0, 600, 25.0, serif = true)
    val activity = style(18.0, 600, 20.7, true)
    val label = style(13.0, 600, 18.0)
    val chip = style(14.0, 600, 19.5)
    val chipDetail = style(12.0, 500)
    val caption = style(12.0, 400)
    val action = style(15.0, 700)
    val expense = style(13.5, 700, 16.0)
    val detail = style(12.0, 600, 14.0)
    val saleDetail = style(13.0, 400, 18.0)
}
