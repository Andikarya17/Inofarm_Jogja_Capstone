package com.inofarm.jogja

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import com.inofarm.jogja.feature.admin.*
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class BotanicalUnitGradeTest : BotanicalScreens() {
    private var reviewed: AdminForm? = null

    private fun editor(initial: AdminForm) {
        show(852) {
            var form by remember { mutableStateOf(initial) }
            BotanicalMasterEditor(form.resource, form, initial.version?.let { JSONObject().put("active", true) },
                false, false, false, {}, { key, value -> form = form.copy(values = form.values + (key to value)) },
                {}, { reviewed = form }, {})
        }
    }

    @Test fun unitDimension() {
        editor(AdminForm(AdminResource.UNIT, values = mapOf("greenhouse_id" to java.util.UUID.randomUUID().toString())))
        rule.onNodeWithTag("admin-name").performTextInput("Liter")
        rule.onNodeWithTag("admin-dimension-option-volume").performScrollTo().performClick()
        shoot("unit", "admin-sheet")
        rule.onNodeWithTag("admin-submit").performScrollTo().performClick()
        assertEquals("volume", reviewed!!.payload().getString("dimension"))
    }

    @Test fun gradeChange() {
        editor(AdminForm(AdminResource.GRADE, version = 1, values = mapOf("name" to "Layak", "active" to "true")))
        rule.onNodeWithTag("admin-reason").performTextInput("Tidak dipakai")
        rule.onNodeWithTag("admin-active").performScrollTo().performClick()
        rule.onNodeWithText("Aktifkan").assertExists()
        shoot("grade", "admin-sheet")
        rule.onNodeWithTag("admin-submit").performScrollTo().performClick()
        assertEquals("false", reviewed!!.values["active"])
        assertEquals("Tidak dipakai", reviewed!!.values["reason"])
    }
}
