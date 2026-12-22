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
    /** The edge of something to fill in: 3:1 on [surface] and [background], so an empty field shows in sunlight. */
    val fieldEdge = if (dark) Color(0xFF6B7D71) else Color(0xFF8F8770)
    val sage = if (dark) Color(0xFF26372B) else Color(0xFFE3EAD2)
    val duo = if (dark) Color(0xFF3F5E43) else Color(0xFFC9D9B0)
    val honey = if (dark) Color(0xFF3A3020) else Color(0xFFF4E6C4)
    val onHoney = if (dark) Color(0xFFF1D48E) else Color(0xFF6B4A12)
    val onTerra = if (dark) Color(0xFFF0A882) else Color(0xFF8E3F1F)
    val primary = if (dark) Color(0xFFB9D38A) else ink
    val onPrimary = if (dark) Color(0xFF12210F) else surface
    val pill = if (dark) Color(0xFF2E4A33) else Color(0xFFD7E4B4)
    val leaf = if (dark) Color(0xFF8DB35A) else Color(0xFF9CBF6B)
    val sky = if (dark) Color(0xFF1F3036) else Color(0xFFDCE7EA)
    val onSky = if (dark) Color(0xFF9CC3CF) else Color(0xFF365B66)
    val terra = if (dark) Color(0xFF3B2419) else Color(0xFFF6E2D6)
    val error = if (dark) Color(0xFFF2B8B5) else Color(0xFFB3261E)
    val errorContainer = if (dark) Color(0xFF3A1D1A) else Color(0xFFFBE4E0)
    val success = if (dark) Color(0xFFA8D59A) else Color(0xFF2F6A35)
    val successContainer = if (dark) Color(0xFF22352A) else Color(0xFFE1EDD5)
    val cash = if (dark) Color(0xFF22352A) else ink
    val scrim = if (dark) Color.Black.copy(alpha = .6f) else Color(0x80142119)
}

private val day = BotanicalPalette(false)
private val night = BotanicalPalette(true)
internal val botanical: BotanicalPalette
    @Composable get() = if (LocalFarmTheme.current.dark) night else day

@OptIn(ExperimentalTextApi::class)
private fun fraunces(size: Int, weight: Int) = FontFamily(Font(R.font.fraunces_variable, FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.Setting("opsz", size.toFloat()),
        FontVariation.Setting("SOFT", 0f), FontVariation.Setting("WONK", 0f))))

internal object BotanicalType {
    private fun style(size: Double, weight: Int, height: Double = size * 1.4, serif: Boolean = false) =
        TextStyle(fontFamily = if (serif) fraunces(size.toInt(), weight) else FarmFamily,
            fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = height.sp,
            letterSpacing = (if (!serif) 0.0 else if (size == 24.0) -.48 else -.015 * size).sp,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
    val greeting = style(30.0, 500, 33.0, true)
    val brand = style(19.0, 600, serif = true)
    val page = style(22.0, 600, serif = true)
    val heading = style(20.0, 600, serif = true)
    val headingMedium = style(20.0, 500, serif = true)
    val seasonTotal = style(32.0, 600, serif = true).copy(letterSpacing = 0.sp, fontFeatureSettings = "tnum")
    val name = style(20.0, 700, serif = true)
    val body = style(15.0, 400)
    val field = style(16.0, 400)
    val fieldLabel = style(13.5, 700)
    val hint = style(12.5, 400)
    val cardTitle = style(16.0, 700)
    val amount = style(21.0, 700).copy(fontFeatureSettings = "tnum")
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
    val note = style(13.0, 400)
    /** The second line of a `.row`: 13 inside a 21 line. */
    val linkDetail = style(13.0, 400, 21.0)
    val trailTime = style(12.0, 400, 21.0)
    val error = style(13.0, 600)
    val noteStrong = style(13.0, 700).copy(fontFeatureSettings = "tnum")
    val banner = style(14.0, 400)
    val step = style(12.5, 600)
    val tag = style(12.0, 700)
    val optional = style(13.5, 500, 18.9)
    val unit = style(14.0, 400)
    val total = style(26.0, 700).copy(fontFeatureSettings = "tnum")
    val result = style(30.0, 600, serif = true).copy(letterSpacing = 0.sp, fontFeatureSettings = "tnum")
    val kv = style(14.5, 400)
    val stat = style(18.0, 700).copy(fontFeatureSettings = "tnum")
    val tab = style(11.0, 600)
    val kvValue = style(14.5, 700)
}
