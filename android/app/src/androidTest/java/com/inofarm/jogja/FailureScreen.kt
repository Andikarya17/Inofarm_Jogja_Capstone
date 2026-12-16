package com.inofarm.jogja

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.io.File

/**
 * On a failed test, saves what was on screen as files/failures/<test>.png and the tags and texts as .txt, so a failure is
 * judged from the screen instead of a guess. Declare it with a higher order than the compose rule: it then runs before
 * the activity closes.
 */
class FailureScreen(private val rule: ComposeTestRule) : TestWatcher() {
    override fun failed(e: Throwable, description: Description) {
        runCatching {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val folder = File(instrumentation.targetContext.filesDir, "failures").apply { mkdirs() }
            instrumentation.uiAutomation.takeScreenshot()?.let { shot ->
                File(folder, "${description.methodName}.png").outputStream().use { shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 80, it) }
            }
            val nodes = rule.onAllNodes(SemanticsMatcher("semua") { true }).fetchSemanticsNodes(atLeastOneRootRequired = false)
            File(folder, "${description.methodName}.txt").writeText(nodes.mapNotNull { node ->
                val tag = node.config.getOrNull(SemanticsProperties.TestTag)
                val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" / ") { it.text } ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
                if (tag == null && text.isNullOrBlank()) null else "[${tag.orEmpty()}] ${text.orEmpty()}"
            }.joinToString("\n"))
        }
    }
}
