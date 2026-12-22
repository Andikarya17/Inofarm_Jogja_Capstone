package com.inofarm.jogja

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.width
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.feature.activities.*
import com.inofarm.jogja.feature.activities.domain.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Screens 014 to 019, 132 and 133: Catat kegiatan for the manager. */
class BotanicalActivityTest : BotanicalScreens() {
    private val house = "GH1 · Sweet Hami"
    private val season = "Musim 4 · semai 11 Des"
    private val a = "11111111-1111-4111-8111-111111111111"
    private val b = "22222222-2222-4222-8222-222222222222"
    private val varieties = listOf(a to "Sweet Hami", b to "Golden Aroma (uji)")
    private val m1 = "33333333-3333-4333-8333-333333333333"
    private val m2 = "44444444-4444-4444-8444-444444444444"
    private val spray = listOf(m1 to "Abamektin", m2 to "Mankozeb")
    private val blank = EntryDraft("55555555-5555-4555-8555-555555555555", b, a, date = "2026-12-13", time = "09:15",
        measurements = listOf(MeasurementDraft("before_injection")))
    private val aged = blank.copy(ageBasis = "hss", ageDay = "9")

    private var entry by mutableStateOf(blank)
    private var errors by mutableStateOf(emptyMap<String, String>())
    private var reviewed = 0

    @Composable private fun Form() = BotanicalActivityContent(entry, errors, null, false, house, season, "HSS 7 · diisi 11 Des", {},
        { errors = EntryRules.check(entry); if (errors.isEmpty()) reviewed++ }, { change -> entry = change(entry) },
        varieties = varieties.map { it.first }.toSet(),
        nutrition = { BotanicalNutrition(entry, errors, { null }, { null }) { change -> entry = change(entry) } },
        spray = { BotanicalSpray(entry, errors, spray, varieties, { null }) { change -> entry = change(entry) } })

    @Test fun form() {
        screen("014", 1554) { Form() }
        rule.onNodeWithTag("entry-age-basis-option-hss").performScrollTo().performClick()
        rule.onNodeWithTag("entry-age-day").performScrollTo().performTextInput("9")
        rule.onNodeWithTag("entry-ec").performScrollTo().performTextReplacement("1.8")
        rule.onNodeWithTag("finance-review").performClick()
        assertEquals("hss", entry.ageBasis)
        assertEquals("1,8", entry.measurements.single().ec)
        assertEquals(1, reviewed)
    }

    /** 28/08/2026 has the widest digits; on a 360 dp phone the date used to break into a second line. */
    @Test fun aWideDateStaysOnOneLine() {
        entry = blank.copy(date = "2026-08-28", time = "20:08")
        show(852) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.width(360.dp)) { Form() } }
        shoot("date")
        rule.onNodeWithTag("entry-date", useUnmergedTree = true).assertTextEquals("28/08/2026")
        rule.onNodeWithTag("entry-date-picker").assertHeightIsEqualTo(52.dp)
    }

    @Test fun validation() {
        entry = blank.copy(measurements = listOf(MeasurementDraft()))
        show(852) { Form() }
        rule.onNodeWithTag("finance-review").performClick()
        shoot("015")
        rule.onNodeWithTag("entry-validation").assertTextContains("Periksa 3 isian", substring = true)
        rule.onNodeWithText("Pilih HSS atau HST.").assertExists()
    }

    @Test fun review() {
        var action = ""
        val done = aged.copy(measurements = listOf(MeasurementDraft("before_injection", "1,9", "1250")))
        screen("016", 852) { BotanicalActivityReview(done, house, season, false, null, activityRows(done, { null }, { null }, varieties.toMap()), { action = "edit" }, { action = "save" }) }
        rule.onNodeWithTag("finance-back").performClick()
        assertEquals("edit", action)
        rule.onNodeWithTag("finance-queue").performClick()
        assertEquals("save", action)
    }

    @Test fun spraying() {
        entry = aged.copy(measurements = listOf(MeasurementDraft()), sprayOpen = true, sprayPeriod = "morning", sprayGroups = setOf(a, b),
            spray = listOf(MaterialDraft(m1, quantity = "1", unitName = "mL"), MaterialDraft(m2, quantity = "2", unitName = "gram")))
        screen("017", 2046) { Form() }
        rule.onNodeWithTag("entry-spray-group-$a").performScrollTo().performClick()
        assertEquals(setOf(a), entry.sprayGroups)
        rule.onNodeWithTag("entry-spray-remove-1").performScrollTo().performClick()
        rule.onNodeWithTag("entry-spray-name-0").performScrollTo().performTextReplacement("mankozeb")
        assertEquals(m2, entry.spray.single().materialId)
        rule.onNodeWithTag("entry-spray-name-0").performTextReplacement("Bahan baru")
        assertEquals("Bahan baru", entry.spray.single().name)
        rule.onNodeWithTag("finance-review").performClick()
        assertTrue(errors.toString(), errors.isEmpty())
        val rows = activityRows(entry, spray.toMap()::get, { null }, varieties.toMap()).associate { it.label to it.value }
        assertEquals("Bahan baru 1 mL · Sweet Hami", rows["Penyemprotan"])
    }

    @Test fun nutrition() {
        entry = aged.copy(measurements = listOf(MeasurementDraft()), abMixQuantity = "2", abMixUnit = "L", sprayOpen = true, sprayPeriod = "morning",
            sprayGroups = setOf(a, b), spray = listOf(MaterialDraft(m1, quantity = "0,5", unitName = "L")))
        screen("132", 1977) { Form() }
        rule.onNodeWithTag("entry-nutrition-name-0").performScrollTo().performTextInput("Kalsium 200 gram")
        assertEquals(MaterialDraft(name = "Kalsium", quantity = "200", unitName = "gram"), entry.nutrition.single())
        rule.onNodeWithTag("entry-ab-mix-unit-option-mL").performScrollTo().performClick()
        assertEquals("mL", entry.abMixUnit)
        rule.onNodeWithTag("entry-nutrition-name-0").performTextReplacement("Kalsium")
        rule.onNodeWithTag("finance-review").performClick()
        rule.onNodeWithText("Tulis nama, jumlah dan satuan. Contoh: Kalsium 200 gram.").assertExists()
    }

    @Test fun limits() {
        entry = aged.copy(measurements = listOf(MeasurementDraft("before_injection", "18", ph = "15")))
        errors = EntryRules.formats(entry)
        screen("133", 1603) { Form() }
        assertEquals(setOf("measurements.0.manual_ec", "measurements.0.manual_ph"), errors.keys)
    }
}
