package com.inofarm.jogja

import com.inofarm.jogja.feature.admin.AdminForm
import com.inofarm.jogja.feature.admin.AdminResource
import com.inofarm.jogja.feature.admin.WizardRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GreenhouseWizardRulesTest {
    private val id = "11111111-1111-4111-8111-111111111111"

    private val gh = org.json.JSONObject().put("id", id).put("name", "GH4")
    private fun season(status: String, farm: String? = "Uji varietas GH4") = org.json.JSONObject().put("id", "s-$status")
        .put("greenhouse_id", id).put("status", status).put("name", "GH4 Musim 1").put("start_date", "2026-12-28")
        .put("farm_season_id", if (farm == null) org.json.JSONObject.NULL else "f1").put("farm_season_name", farm ?: org.json.JSONObject.NULL)

    // Musim kebun (Task 7): Mulai semai files the planting under the greenhouse's open membership and never makes a season.
    @Test fun plantInUsesTheOpenMembershipOfTheGreenhouse() {
        val plant = WizardRules.plantIn(gh, listOf(season("closed"), season("open")))
        assertEquals("s-open", plant.seasonId)
        assertEquals("Uji varietas GH4", plant.seasonName)
        assertEquals("2026-12-28", plant.seasonStart)
        assertEquals("GH4", plant.name)
    }

    @Test fun plantInWithoutOpenMembershipHasNoSeason() {
        val plant = WizardRules.plantIn(gh, listOf(season("closed")))
        assertNull(plant.seasonId)
        assertEquals("", plant.seasonName)
    }

    @Test fun plantInFallsBackToTheSeasonNameWithoutAFarmSeason() {
        assertEquals("GH4 Musim 1", WizardRules.plantIn(gh, listOf(season("open", farm = null))).seasonName)
    }

    @Test fun greenhouseNameMustBeFilledAndNotTooLong() {
        assertEquals("Isi nama greenhouse.", WizardRules.greenhouseNameError("  "))
        assertEquals("Nama maksimal 150 karakter.", WizardRules.greenhouseNameError("x".repeat(151)))
        assertNull(WizardRules.greenhouseNameError("GH Utara"))
        assertEquals("Nama greenhouse harus memuat huruf, tidak boleh hanya angka atau simbol.", WizardRules.greenhouseNameError("12"))
        assertEquals("Nama ini mirip dengan GH1 yang sudah ada. Pakai nama lain.", WizardRules.greenhouseNameError("gh 1", listOf("GH1")))
    }

    @Test fun completePlantingWithOneOrTwoVarietiesHasNoErrors() {
        assertTrue(WizardRules.plantingErrors(listOf("Inthanon" to "120"), "2026-11-10", "").isEmpty())
        assertTrue(WizardRules.plantingErrors(listOf("Inthanon" to "120", "Sweetnet" to "80"), "2026-11-10", "2026-11-20").isEmpty())
    }

    @Test fun eachPlantingFieldReportsItsOwnErrorPerVariety() {
        val errors = WizardRules.plantingErrors(listOf("" to "-3", " " to "x"), "salah", "")
        assertEquals(setOf("variety0", "population0", "variety1", "population1", "sowing"), errors.keys)
    }

    @Test fun secondVarietyMustDifferIgnoringCaseAndSpaces() {
        val errors = WizardRules.plantingErrors(listOf("Inthanon" to "10", " inthanon " to "10"), "2026-11-10", "")
        assertEquals(setOf("variety1"), errors.keys)
    }

    @Test fun transplantMayNotBeBeforeSowing() {
        val errors = WizardRules.plantingErrors(listOf("V" to "10"), "2026-11-10", "2026-11-09")
        assertEquals(setOf("transplant"), errors.keys)
    }

    @Test fun wizardFormsProducePayloadsTheServerAccepts() {
        val season = AdminForm(AdminResource.SEASON, values = mapOf("greenhouse_id" to id, "name" to "Musim 1", "start_date" to "2026-11-10")).payload()
        assertEquals(setOf("greenhouse_id", "name", "start_date", "end_date"), season.keys().asSequence().toSet())
        val group = AdminForm(AdminResource.GROUP, values = mapOf("season_id" to id, "variety_id" to id, "name" to "A",
            "population" to "120", "sowing_date" to "2026-11-10", "transplant_date" to "")).payload()
        assertTrue(group.isNull("transplant_date"))
        assertFalse(group.has("reason"))
    }
}
