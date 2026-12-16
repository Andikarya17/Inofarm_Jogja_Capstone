package com.inofarm.jogja

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File

class ManagerRecordSheetTest {
    @get:Rule val rule = createComposeRule()
    private val houses = listOf(
        RecordHouse("1", "GH1", "Sweet Hami", "4", "Musim 4 · stok panen belum ada", true),
        RecordHouse("3", "GH3", "Yellow Hami", "5", "Musim 5 · stok 2 kg", true),
        RecordHouse("2", "GH2", "Belum semai", "4", "Musim 4 · stok panen belum ada", false),
    )
    private val events = mutableListOf<String>()

    private fun open(mode: ThemeMode, rows: List<RecordHouse> = houses) {
        rule.setContent {
            InofarmTheme(FarmThemeControl(mode) {}) {
                ManagerRecordSheet(rows, null, null, { events += "close" },
                    { action, house -> events += "$action-${house.id}-${house.seasonId}" },
                    { events += "asset-${it.id}" }, { events += "season-$it" }, { events += "sow-$it" })
            }
        }
        rule.waitForIdle()
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("capture") == "true") {
            val image = rule.onNodeWithTag("manager-record-sheet").captureToImage().asAndroidBitmap()
            val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
            File(cache, "catat-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun snapshot(mode: ThemeMode) {
        open(mode)
        rule.onNodeWithTag("record-greenhouse-option-1").assertIsSelected()
        rule.onNodeWithTag("record-greenhouse-option-2").assertIsNotEnabled()
        capture(mode.stored)
        if (mode == ThemeMode.DARK) capture("013")
        rule.onNodeWithTag("record-greenhouse-option-3").performScrollTo().performClick()
        rule.onNodeWithText("Musim 5 · stok 2 kg").assertExists()
        for (tag in listOf("record-activity", "record-harvest", "money-out-variable", "money-out-asset", "record-sale")) {
            rule.onNodeWithTag(tag).performScrollTo().performClick()
        }
        rule.onNodeWithContentDescription("Tutup").performScrollTo().performClick()
        assertEquals(listOf("ACTIVITY-3-5", "HARVEST-3-5", "EXPENSE-3-5", "asset-3", "SALE-3-5", "close"), events)
    }

    @Test fun light() = snapshot(ThemeMode.LIGHT)
    @Test fun dark() = snapshot(ThemeMode.DARK)

    @Test fun closedSeasonLocksRecording() {
        val closed = houses.map { it.copy(warning = "Musim 4 sudah ditutup. Buka kembali musim atau buat musim baru untuk mencatat.") }
        open(ThemeMode.LIGHT, closed)
        capture("060")
        for (tag in listOf("record-activity", "record-harvest", "money-out-variable", "money-out-asset", "record-sale")) {
            rule.onNodeWithTag(tag).assertIsNotEnabled()
        }
        rule.onNodeWithTag("record-open-season").performScrollTo().performClick()
        assertEquals(listOf("season-4"), events)
    }

    @Test fun notPlantedOffersSowing() {
        open(ThemeMode.DARK, listOf(houses.last()))
        rule.onNodeWithTag("record-harvest").assertIsNotEnabled()
        rule.onNodeWithTag("record-start-planting").performScrollTo().performClick()
        assertEquals(listOf("sow-2"), events)
    }
}
