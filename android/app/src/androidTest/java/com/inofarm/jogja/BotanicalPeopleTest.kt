package com.inofarm.jogja

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.admin.*
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime

/** Screens 076 to 083, 085 and 134 (akun dan greenhouse), 092 to 095 (jadwal dan target). */
class BotanicalPeopleTest : BotanicalScreens() {
    private var action by mutableStateOf("")
    private val manager = AccountView("m", "Pengelola", "pengelola@kebun-contoh.id", true, true, true)
    private val a = AccountView("a", "Pekerja A", "pekerja.a@kebun-contoh.id", false, true, false)
    private val b = AccountView("b", "Pekerja B", "pekerja.b@kebun-contoh.id", false, true, false)

    @Test fun list() {
        screen("076", 852) { AccountListPage(listOf(manager, a, b), null, false, true, {}, { action = it }, { action = "add" }, {}) }
        rule.onNodeWithTag("accounts-manager").performClick()
        rule.onNodeWithTag("person-m").assertExists()
        rule.onNodeWithTag("person-a").assertDoesNotExist()
        rule.onNodeWithTag("accounts-worker").performClick()
        rule.onNodeWithTag("person-m").assertDoesNotExist()
        for ((tag, want) in listOf("person-b" to "b", "admin-new" to "add")) { rule.onNodeWithTag(tag).performClick(); assertEquals(want, action) }
    }

    @Composable private fun Detail(password: String? = null) = AccountDetailPage(a, password, null, false, {}, { action = "edit" }, { action = "reset" }) { action = "delete" }
    @Test fun detail() {
        screen("077", 852) { Detail() }
        for ((tag, want) in listOf("account-edit" to "edit", "account-password" to "reset", "account-delete" to "delete")) { rule.onNodeWithTag(tag).performClick(); assertEquals(want, action) }
    }
    @Test fun reset() {
        screen("078", 852) { Detail("melon-kebun-4821") }
        repeat(200) { AccountRules.temporary().let { word -> assertTrue(word, word.length >= 12 && word.matches(Regex("[a-z]+-[a-z]+-\\d{4}(-inofarm)?"))) } }
    }
    @Test fun used() = screen("080", 852) { Box { Detail(); BotanicalDialogOverlay("Pekerja A tidak bisa dihapus", accountUsedText(a), "Nonaktifkan", "Kembali", {}, {}, bg = botanical.terra, ink = botanical.onTerra, danger = false) } }

    private fun create(name: String) = AdminForm(AdminResource.USER, values = mapOf("role" to "worker", "name" to name, "email" to "pekerja.c@kebun-contoh.id"))
    @Test fun create() {
        var form by mutableStateOf(create("Pekerja C")); var password by mutableStateOf(""); var step by mutableIntStateOf(1); var errors by mutableStateOf(emptyMap<String, String>())
        screen("079", 865) { AccountForm(form, null, step, password, false, false, errors, null, true, { k, v -> form = form.copy(values = form.values + (k to v)) }, { password = it }, { step = 1 },
            { errors = AccountRules.errors(form, password, null); if (errors.isEmpty()) step = 2 }) }
        rule.onNodeWithTag("admin-submit").performClick()
        rule.onNodeWithText("Password minimal 12 karakter.").assertExists()
        rule.onNodeWithTag("admin-password").performScrollTo().performTextInput("melon-kebun-4821")
        rule.onNodeWithTag("admin-role-manager").performClick()
        rule.onNodeWithTag("admin-submit").performClick()
        rule.onNodeWithText("Pengelola").assertExists(); rule.onNodeWithTag("admin-save").assertExists()
    }
    @Test fun createWithDigits() {
        val form = create("Pekerja 2")
        screen("134", 889) { AccountForm(form, null, 1, "", false, false, AccountRules.errors(form, "melon-kebun-4821", null), null, true, { _, _ -> }, {}, {}, {}) }
        // A name from before the rule may stay when something else is changed.
        assertNull(AccountRules.nameError("Pekerja 2", "Pekerja 2")); assertEquals("Nama minimal 2 huruf.", AccountRules.nameError("A"))
        assertEquals("Format email belum sesuai. Contoh: nama@contoh.id.", AccountRules.emailError("pekerja"))
    }

    @Test fun rename() = screen("081", 852) { BotanicalHouseForm("Ubah greenhouse", "GH1" to "Ubah nama", "GH1", null, null, false, null, null, {}, {}, {}, {}) }

    @Test fun offBlocked() {
        screen("082", 852) { TurnOffPage("GH1", turnOffChecks("Musim 4", true, 0), turnOffBlocked("GH1", "Musim 4", true, 0), null, null, false, {}, { action = "off" }, {}, { action = "clear" }) }
        rule.onNodeWithTag("admin-toggle-active-off").assertIsNotEnabled()
        rule.onNodeWithTag("deactivate-clear-period").performClick(); assertEquals("clear", action)
        assertEquals("Masih ada catatan GH1 di HP ini. Kirim dulu dari Belum terkirim.", turnOffBlocked("GH1", null, false, 2))
    }
    @Test fun offReady() {
        screen("083", 852) { TurnOffPage("GH2", turnOffChecks(null, false, 0), turnOffBlocked("GH2", null, false, 0), null, null, false, {}, { action = "off" }, {}) }
        rule.onNodeWithTag("admin-toggle-active-off").performClick(); assertEquals("off", action)
    }
    @Test fun deleteHouse() {
        var typed by mutableStateOf("GH2")
        screen("085", 852) { Box { Column(Modifier.fillMaxSize().background(botanical.background)) { BotanicalTop("Kelola") }; Box(Modifier.matchParentSize().background(botanical.scrim)); Box(Modifier.align(Alignment.BottomCenter)) {
            DeleteHouseBody("GH2", typed, null, null, null, false, { typed = it }, {}) { action = "delete" } } } }
        rule.onNodeWithTag("delete-house-name").performTextReplacement("GH")
        rule.onNodeWithTag("danger-confirm").assertIsNotEnabled()
        rule.onNodeWithTag("delete-house-name").performTextReplacement("gh 2")
        rule.onNodeWithTag("danger-confirm").performClick(); assertEquals("delete", action)
    }

    private val now = OffsetDateTime.parse("2026-12-13T01:00:00Z")
    private fun plan(id: String, type: String, notes: String, at: String) = ScheduleLine.of(JSONObject().put("id", id).put("activity_type", type).put("notes", notes).put("planned_at", at), now)
    private val plans = listOf(plan("s1", "measurement", "Ukur EC dan PPM", "2026-12-14T00:00:00Z"), plan("s2", "spray", "Semprot pencegahan", "2026-12-16T08:00:00Z"))
    @Composable private fun Plans(rows: List<ScheduleLine>) = SchedulePage("GH1", rows, null, false, true, {}, { action = it }, { action = "add" }, {})
    @Test fun schedules() {
        screen("092", 852) { Plans(plans) }
        assertEquals("Pengukuran · 14 Des · 07.00 WIB", plans[0].detail)
        for ((tag, want) in listOf("admin-row-s2" to "s2", "admin-new" to "add")) { rule.onNodeWithTag(tag).performClick(); assertEquals(want, action) }
        assertTrue(plan("s3", "general", "", "2026-12-12T00:00:00Z").past)
    }
    private fun sheet(id: String, rows: List<ScheduleLine>, body: @Composable () -> Unit) = screen(id, 852) { Box { Plans(rows); Box(Modifier.matchParentSize().background(botanical.scrim)); Box(Modifier.align(Alignment.BottomCenter)) { body() } } }
    @Test fun scheduleAdd() {
        var values by mutableStateOf(mapOf("notes" to "Cek pH air", "planned_at" to "2026-12-14T08:00:00+07:00", "activity_type" to "measurement", "planting_group_id" to "g1")); var reviewing by mutableStateOf(false)
        sheet("093", emptyList()) { ScheduleBody(false, values, listOf("g1" to "Sweet Hami"), reviewing, false, false, scheduleErrors(values), null, true, { k, v -> values = values + (k to v) }, {}, { if (scheduleErrors(values).isEmpty()) reviewing = true }, { reviewing = false }, { action = "save" }, {}) }
        rule.onNodeWithTag("admin-notes").performTextClearance()
        rule.onNodeWithText("Isi nama kegiatannya.").assertExists()
        rule.onNodeWithTag("admin-notes").performTextInput("Cek pH")
        rule.onNodeWithTag("admin-submit").performScrollTo().performClick()
        rule.onNodeWithText("Senin, 14 Des 2026, 08.00 WIB").assertExists()
        rule.onNodeWithTag("admin-save").performClick(); assertEquals("save", action)
    }
    @Test fun scheduleEdit() {
        sheet("094", plans.take(1)) { ScheduleBody(true, mapOf("notes" to "Ukur EC dan PPM", "planned_at" to "2026-12-14T07:00:00+07:00", "activity_type" to "measurement", "planting_group_id" to "g1"), emptyList(), false, false, false, emptyMap(), null, true, { _, _ -> }, {}, {}, {}, {}, { action = "delete" }) }
        rule.onNodeWithTag("admin-delete").performScrollTo().performClick(); assertEquals("delete", action)
    }

    private fun target(id: String, parameter: String, low: String, high: String) = JSONObject().put("id", id).put("version", 3).put("active", true).put("planting_group_id", "g1").put("activity_type", "measurement").put("parameter", parameter).put("unit", if (parameter == "manual_ec") "mS/cm" else "ppm")
        .put("effective_from", "2026-12-01T00:00:00.000000Z").put("effective_until", JSONObject.NULL).put("target_value", JSONObject.NULL).put("minimum", low).put("maximum", high).put("tolerance", JSONObject.NULL)
    @Test fun targets() {
        val rows = listOf(target("t1", "manual_ec", "1.600000", "2.200000"), target("t2", "manual_ppm", "1000.000000", "1400.000000"))
        var draft by mutableStateOf(TargetDraft.of(rows, listOf("g1"))); var errors by mutableStateOf(emptyMap<String, String>()); var step by mutableIntStateOf(1)
        screen("095", 852) { TargetForm("GH1", draft, step, false, false, errors, null, null, { draft = it; errors = emptyMap() }, { step = 1 }, { errors = draft.errors(); if (errors.isEmpty()) step = 2 }) { action = "delete" } }
        rule.onNodeWithTag("target-manual_ph-low").performScrollTo().performTextInput("7")
        rule.onNodeWithTag("target-next").performClick()
        rule.onNodeWithText("Isi batas terendah dan tertinggi pH.").assertExists()
        rule.onNodeWithTag("target-manual_ph-high").performScrollTo().performTextInput("6")
        rule.onNodeWithTag("target-next").performClick()
        rule.onNodeWithText("Batas terendah pH harus lebih kecil dari yang tertinggi.").assertExists()
        rule.onNodeWithTag("target-manual_ph-low").performScrollTo().performTextReplacement("5,5")
        rule.onNodeWithTag("target-next").performClick()
        rule.onNodeWithText("5,5 sampai 6").assertExists(); rule.onNodeWithText("1,6 sampai 2,2 mS/cm").assertExists()

        // Only what changed is written: pH is new, PPM is cleared, EC stays as it is.
        val next = draft.copy(low = draft.low + ("manual_ppm" to ""), high = draft.high + ("manual_ppm" to ""))
        val forms = TargetDraft.changes(next, rows, listOf("g1"), "2026-12-13T08:00:00+07:00") { "11111111-1111-4111-8111-111111111111" }
        assertEquals(listOf("t2" to "update", "11111111-1111-4111-8111-111111111111" to "create"), forms.map { it.id to it.action })
        assertEquals("false", forms[0].values["active"]); assertEquals("5.5", forms[1].values["minimum"])
        assertTrue(TargetDraft.changes(TargetDraft.of(rows, listOf("g1")), rows, listOf("g1"), "x") { "" }.isEmpty())
    }
}
