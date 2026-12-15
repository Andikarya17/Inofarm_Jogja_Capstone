package com.inofarm.jogja.core.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Cards lift with a soft shadow on the light page; on the forest page a shadow does not read, so they keep a thin edge. */
internal fun farmCardBorder(dark: Boolean): Boolean = dark

/** One layer of a CSS-like box shadow: vertical offset, blur, and the opacity of the ink it is drawn in. */
internal data class FarmShadowLayer(val offsetY: Dp, val blur: Dp, val alpha: Float, val ink: Color = FarmColors.Ink)

/** The mockup card shadow: `0 1px 2px rgba(20,43,35,.06), 0 6px 18px rgba(20,43,35,.07)`. */
internal val FarmCardShadow = listOf(FarmShadowLayer(1.dp, 2.dp, 0.06f), FarmShadowLayer(6.dp, 18.dp, 0.07f))

/** The mockup hero shadow: `0 10px 24px rgba(19,40,32,.22)`. */
internal val FarmHeroShadow = listOf(FarmShadowLayer(10.dp, 24.dp, 0.22f, Color(0xFF132820)))

/**
 * Draws [layers] behind the element in its [shape], the way CSS `box-shadow` does: an offset, soft blur and no halo.
 * Compose's elevation shadow cannot take these values, so the shape is painted with an Android shadow layer
 * (a CSS blur of b is a shadow radius of b / 2).
 */
internal fun Modifier.farmShadow(shape: Shape, layers: List<FarmShadowLayer>, fill: Color = FarmColors.Surface): Modifier =
    drawBehind {
        val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawBehind)) }.asAndroidPath()
        drawIntoCanvas { canvas ->
            layers.forEach { layer ->
                val paint = Paint().asFrameworkPaint().apply {
                    isAntiAlias = true
                    color = fill.toArgb()
                    setShadowLayer(layer.blur.toPx() / 2f, 0f, layer.offsetY.toPx(), layer.ink.copy(alpha = layer.alpha).toArgb())
                }
                canvas.nativeCanvas.drawPath(path, paint)
            }
        }
    }

/** The card shadow in the light theme, nothing in the dark one. Put it on the card's modifier, before its own clip. */
@Composable internal fun Modifier.farmCardShadow(shape: Shape = FarmShape.Card): Modifier =
    if (LocalBotanicalUi.current) botanicalShadow(shape) else if (LocalFarmTheme.current.dark) this else farmShadow(shape, FarmCardShadow, MaterialTheme.colorScheme.surface)

/** The card edge: none on the light page, the thin outline on the forest page. */
@Composable internal fun farmCardEdge(): BorderStroke? =
    if (!LocalBotanicalUi.current && farmCardBorder(LocalFarmTheme.current.dark)) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null

/**
 * Start and end of a CSS `linear-gradient(<angle>deg, …)` across a box of [size]: 0° points up, 90° right, and the
 * line is long enough that the first and last colour stops touch the box's far corners, as in a browser.
 */
internal fun cssGradientLine(angleDegrees: Float, size: androidx.compose.ui.geometry.Size): Pair<androidx.compose.ui.geometry.Offset, androidx.compose.ui.geometry.Offset> {
    val radians = Math.toRadians(angleDegrees.toDouble())
    val dx = kotlin.math.sin(radians).toFloat()
    val dy = -kotlin.math.cos(radians).toFloat()
    val half = (kotlin.math.abs(size.width * dx) + kotlin.math.abs(size.height * dy)) / 2f
    val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
    val reach = androidx.compose.ui.geometry.Offset(dx * half, dy * half)
    return (center - reach) to (center + reach)
}

/** A CSS-angled linear gradient as a Compose brush. */
internal fun cssLinearGradient(angleDegrees: Float, vararg stops: Pair<Float, Color>): androidx.compose.ui.graphics.Brush =
    object : androidx.compose.ui.graphics.ShaderBrush() {
        override fun createShader(size: androidx.compose.ui.geometry.Size): androidx.compose.ui.graphics.Shader {
            val (start, end) = cssGradientLine(angleDegrees, size)
            return androidx.compose.ui.graphics.LinearGradientShader(start, end, stops.map { it.second }, stops.map { it.first })
        }
    }

/** The one dark block per screen: brand into forest at 150° (mockup `.hero`). */
internal val FarmHeroBrush = cssLinearGradient(150f, 0f to FarmColors.Brand, 0.48f to Color(0xFF1F3D30), 1f to Color(0xFF132820))

/** The form context strip: the hero gradient with its middle stop at 55% (mockup `.ctx`). */
internal val FarmStripBrush = cssLinearGradient(150f, 0f to FarmColors.Brand, 0.55f to Color(0xFF1F3D30), 1f to Color(0xFF132820))
