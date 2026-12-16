package com.inofarm.jogja

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.test.platform.app.InstrumentationRegistry
import com.inofarm.jogja.core.database.QueuedOperation
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.*
import com.inofarm.jogja.feature.auth.*
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.managerhome.BotanicalGreeting
import com.inofarm.jogja.feature.recovery.*
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.time.ZonedDateTime

/** Screens 001 to 004 (Masuk), 072 and 115 (Belum terkirim), 120 (Cadangan data). */
class BotanicalEntryTest : BotanicalScreens() {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private var action by mutableStateOf("")
    @Before fun known() = LastLoginEmail.save(app, "pengelola@kebun-contoh.id", "Pengelola")
    @After fun forget() = LastLoginEmail.forget(app)

    private fun login(id: String, state: AuthUiState) = screen(id, 852) { FinanceLogin(state, "https://example.invalid/api/v2/") { _, email, password -> action = "$email $password" } }

    @Test fun login() {
        login("001", AuthUiState(loading = false))
        rule.onNodeWithTag("finance-login").performClick()
        rule.onNodeWithText("Isi password.").assertExists(); assertEquals("", action)
        rule.onNodeWithTag("finance-password").performTextInput("melon-kebun-4821")
        rule.onNodeWithTag("finance-login").performClick()
        assertEquals("pengelola@kebun-contoh.id melon-kebun-4821", action)
        rule.onNodeWithTag("login-forgot").performScrollTo().performClick()
        rule.onNodeWithText("Mengerti").performClick()
        rule.onNodeWithTag("finance-forget-email").performScrollTo().performClick()
        rule.onNodeWithTag("finance-email").assertExists(); assertEquals("", LastLoginEmail.read(app))
    }
    @Test fun wrong() = login("002", AuthUiState(loading = false, error = "x", failure = LoginFailure.Credentials))
    @Test fun offline() = login("003", AuthUiState(loading = false, error = "x", failure = LoginFailure.Offline))
    @Test fun expired() = login("004", AuthUiState(loading = false, logoutStatus = LogoutStatus.Confirmed, expired = true))

    private val context = CultivationUiState(greenhouses = listOf(JSONObject().put("id", "gh1").put("name", "GH1")), seasons = listOf(JSONObject().put("id", "s1").put("greenhouse_id", "gh1")))
    private fun line(id: String, type: String, at: String, state: String = "QUEUED", code: String? = null, message: String = "", ec: String? = null) = QueueLines.of(QueuedOperation(id, "r$id", 1,
        JSONObject().put("entity_type", "activity").put("payload", JSONObject().put("activity_type", type).put("season_id", "s1").put("occurred_at", at).put("manual_ec", ec ?: JSONObject.NULL)), "h", state, 1, code?.let { JSONObject().put("code", it).put("message", message) }), null, context, true, false)
    private fun queue(id: String, lines: List<QueueLine>) = screen(id, 852) { Box {
        Column(Modifier.fillMaxSize().background(botanical.background)) { BotanicalGreeting("Pengelola", ZonedDateTime.parse("2026-12-13T08:40:00+07:00"), 2, false, {}, {}) }
        Box(Modifier.matchParentSize().background(botanical.scrim)); Box(Modifier.align(Alignment.BottomCenter)) {
            QueueBody(lines, null, false, false, null, {}, { action = "send" }, { action = "${it.fix} ${it.id}" }, { action = "discard ${it.id}" }, {}) } } }

    @Test fun waiting() {
        queue("072", listOf(line("1", "general", "2026-12-13T01:40:00Z"), line("2", "measurement", "2026-12-13T01:40:00Z", ec = "1.900000")))
        rule.onNodeWithText("EC 1,9 mS/cm").assertExists()
        rule.onNodeWithTag("queue-send-now").performClick(); assertEquals("send", action)
    }
    @Test fun refused() {
        queue("115", listOf(line("1", "nutrition", "2026-12-12T08:30:00Z", "CONFLICT", "version_conflict", "raw"), line("2", "spray", "2026-12-14T00:00:00Z", "REJECTED", "validation_failed", "Tanggal kegiatan sesudah hari ini."), line("3", "general", "2026-12-13T01:40:00Z")))
        for ((tag, want) in listOf("finance-review-1" to "Compare 1", "finance-review-2" to "Repair 2", "queue-discard-2" to "discard 2")) { rule.onNodeWithTag(tag).performClick(); assertEquals(want, action) }
        rule.onNodeWithTag("queue-discard-1").assertDoesNotExist()
        assertNull(line("4", "general", "2026-12-13T01:40:00Z").fix)
    }

    @Test fun backup() {
        val state = RecoveryState(active = true, policy = JSONObject().put("available", true), rows = listOf(
            JSONObject().put("id", "3f0c7a52-9d1e-4b6a-8c33-51e2a7b0d914").put("state", "completed").put("reason", "Sesudah Musim 2 ditutup").put("manifest_hash", "a41f90c2d7e85b3364f0c19e7be32d58").put("created_at", "2026-12-12 16:00:00"),
            JSONObject().put("id", "b2").put("state", "failed").put("reason", "Sebelum menutup Musim 2").put("manifest_hash", JSONObject.NULL).put("created_at", "2026-12-11T01:10:00Z")),
            restores = listOf(JSONObject().put("id", "r1").put("state", "verified_isolated").put("created_at", "2026-12-10 03:00:00")), checks = mapOf("3f0c7a52-9d1e-4b6a-8c33-51e2a7b0d914" to ("Cadangan utuh." to java.time.Instant.parse("2026-12-12T16:05:00Z"))))
        screen("120", 1053) { Column(Modifier.background(botanical.background)) { BackupPage(BackupView.of(state), "", null, false, null, {}, {}, { action = "create" }, { action = "check $it" }, {}, opened = "3f0c7a52-9d1e-4b6a-8c33-51e2a7b0d914") } }
        rule.onNodeWithText("12 Des 2026, 23.00 WIB").assertExists()
        rule.onNodeWithTag("recovery-check-3f0c7a52-9d1e-4b6a-8c33-51e2a7b0d914").performScrollTo().performClick(); assertEquals("check 3f0c7a52-9d1e-4b6a-8c33-51e2a7b0d914", action)
        rule.onNodeWithTag("recovery-details-b2").performScrollTo().performClick()
        rule.onNodeWithTag("recovery-check-b2").assertDoesNotExist()
        rule.onNodeWithTag("recovery-create").performScrollTo().performClick(); assertEquals("create", action)
    }
}
