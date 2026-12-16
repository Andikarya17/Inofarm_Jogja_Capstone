package com.inofarm.jogja

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import com.inofarm.jogja.core.design.KvRow
import com.inofarm.jogja.feature.admin.*
import org.junit.Assert.assertEquals
import org.junit.Test

/** Screens 031, 128, 129, 130 (Mulai semai) and 075, 135 (Tambah greenhouse). */
class BotanicalSowTest : BotanicalScreens() {
    private var draft by mutableStateOf(SowDraft("GH2", season = "s4", sowing = "2026-12-13"))
    private var action by mutableStateOf("")
    private val musim4 = listOf(SeasonPick("s4", "Musim 4", "11 Des"))
    private val kinds = listOf("Sweet Hami", "Yellow Hami", "Golden Aroma", "Inthanon")
    private val empty = "GH2 · kosong" to "Mulai tanam baru"
    private val joined = "GH2 · Musim 4" to "Musim berjalan sejak 11 Des"

    private fun sow(id: String, height: Int, start: SowDraft, seasons: List<SeasonPick>?, checked: Boolean = false) {
        draft = start
        com.inofarm.jogja.feature.FormScrollMemory.keep("sow-GH2", 0)
        screen(id, height) {
            BotanicalSowForm(draft, if (seasons == null) joined else empty, seasons, kinds, if (checked) draft.errors(seasons) else emptyMap(), null, false,
                { action = "cancel" }, { action = "review" }, { action = "season" }) { draft = it(draft) }
        }
    }

    @Test fun start() {
        sow("031", 852, draft, musim4)
        kinds.take(3).forEach { rule.onNodeWithTag("wizard-variety-$it").performClick() }
        assertEquals(kinds.take(2), draft.picked)
        rule.onNodeWithText("Paling banyak dua varietas dalam satu greenhouse.").assertExists()
        rule.onNodeWithTag("wizard-variety-Yellow Hami").performClick()
        rule.onNodeWithTag("wizard-population-Sweet Hami").performTextInput("7a00")
        assertEquals("700", draft.plants["Sweet Hami"])
        rule.onNodeWithTag("wizard-next").performClick()
        assertEquals("review", action)
    }

    @Test fun transplant() {
        sow("128", 1074, draft.copy(picked = listOf("Golden Aroma"), plants = mapOf("Golden Aroma" to "650"), transplant = "2026-12-27"), musim4)
        rule.onNodeWithTag("wizard-transplant-clear").performScrollTo().performClick()
        assertEquals("", draft.transplant)
    }

    @Test fun twoVarieties() {
        sow("129", 1060, draft.copy(season = null, picked = listOf("Sweet Hami", "Golden Aroma"), plants = mapOf("Sweet Hami" to "400", "Golden Aroma" to "250")), null)
        rule.onNodeWithText("650 tanaman").assertExists()
        rule.onNodeWithTag("wizard-outside-season").assertDoesNotExist()
    }

    @Test fun missingPopulation() {
        sow("130", 1153, draft.copy(season = null, picked = listOf("Sweet Hami", "Inthanon"), plants = mapOf("Sweet Hami" to "400")), null, checked = true)
        rule.onNodeWithTag("form-problems").assertExists()
    }

    @Test fun noSeason() {
        draft = draft.copy(season = null)
        show(852) { BotanicalSowForm(draft, empty, emptyList(), kinds, emptyMap(), null, false, {}, { action = "review" }, { action = "season" }) { draft = it(draft) } }
        rule.onNodeWithTag("wizard-next").assertIsNotEnabled()
        rule.onNodeWithTag("wizard-create-season").performClick()
        assertEquals("season", action)
    }

    @Test fun sowReview() {
        show(852) { BotanicalSowReview(SowDraft("GH2", "s4", kinds.take(2), mapOf(kinds[0] to "400", kinds[1] to "250"), "2026-12-13"), empty, "Musim 4", false, null, { action = "edit" }, { action = "save" }) }
        rule.onNodeWithText("650 tanaman").assertExists()
        rule.onNodeWithText("Belum ditentukan").assertExists()
        rule.onNodeWithTag("wizard-edit").performClick()
        assertEquals("edit", action)
        rule.onNodeWithTag("wizard-save").performClick()
        assertEquals("save", action)
    }

    private var name by mutableStateOf("")
    private var season by mutableStateOf<String?>("s4")

    private fun house(id: String, checked: Boolean) = screen(id, 852) {
        BotanicalHouseForm("Tambah greenhouse", "Greenhouse baru" to "Nama dan musim", name,
            if (checked) WizardRules.greenhouseNameError(name, listOf("GH1")) else null, null, false, musim4, season, { action = "cancel" }, { action = "review" }, { name = it }, { season = it })
    }

    @Test fun addHouse() {
        house("075", false)
        rule.onNodeWithTag("wizard-name").performTextInput("GH4")
        rule.onNodeWithTag("wizard-season-option-later").performClick()
        assertEquals("GH4" to null, name to season)
    }

    @Test fun numericName() {
        name = "12"
        house("135", true)
        rule.onNodeWithTag("form-problems").assertDoesNotExist()
        rule.onNodeWithTag("wizard-next").performClick()
        rule.onNodeWithTag("form-problems").assertExists()
    }

    @Test fun houseReview() {
        show(852) { BotanicalHouseReview("Tambah greenhouse", "Greenhouse baru" to null.orEmpty(), listOf(KvRow("Nama", "GH4")), false, null, {}, { action = "save" }) }
        rule.onNodeWithTag("wizard-save").performClick()
        assertEquals("save", action)
    }
}
