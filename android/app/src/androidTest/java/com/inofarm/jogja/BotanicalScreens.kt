package com.inofarm.jogja

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.inofarm.jogja.core.design.*
import org.junit.Rule
import java.io.File

/**
 * Draws one manager screen at the height of its reference in docs/design/claude-inofarm and, with the instrumentation
 * argument `capture=true`, saves it light and dark as cache/catat-<id>.png. Dark references are phone height (852). Full-height captures need a tall display
 * (`adb shell wm size 786x4400`, density 320); without it the assertions still run.
 */
abstract class BotanicalScreens {
    @get:Rule val rule = createComposeRule()
    private var theme by mutableStateOf(ThemeMode.LIGHT)

    protected fun show(height: Int, content: @Composable () -> Unit) {
        rule.setContent {
            InofarmTheme(FarmThemeControl(theme) { theme = it }) {
                BotanicalTheme { Box(Modifier.fillMaxWidth().height((if (theme == ThemeMode.DARK) minOf(height, 852) else height).dp).testTag("shot")) { content() } }
            }
        }
    }

    protected fun shoot(id: String, tag: String = "shot") {
        for (mode in listOf(ThemeMode.DARK to "-dark", ThemeMode.LIGHT to "")) {
            rule.runOnIdle { theme = mode.first }
            rule.waitForIdle()
            if (InstrumentationRegistry.getArguments().getString("capture") != "true") continue
            val image = rule.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
            File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "catat-$id${mode.second}.png")
                .outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    protected fun screen(id: String, height: Int, content: @Composable () -> Unit) {
        show(height, content)
        shoot(id)
    }
}
