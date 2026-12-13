package com.inofarm.jogja

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.database.FinanceDatabase
import com.inofarm.jogja.core.database.LocalFinanceStore
import com.inofarm.jogja.core.network.FinanceApi
import com.inofarm.jogja.core.network.FinanceApiFailure
import com.inofarm.jogja.core.session.*
import com.inofarm.jogja.feature.farmseason.FarmSeason
import com.inofarm.jogja.feature.farmseason.FarmSeasonErrors
import com.inofarm.jogja.feature.farmseason.FarmSeasonRepository
import com.inofarm.jogja.feature.farmseason.FarmSeasonHomeSection
import com.inofarm.jogja.feature.farmseason.FarmSeasonRules
import com.inofarm.jogja.feature.farmseason.HomeSections
import com.inofarm.jogja.feature.farmseason.FarmSeasonHomeState
import com.inofarm.jogja.feature.farmseason.rememberFarmSeasons
import com.inofarm.jogja.feature.farmseason.CreateFarmSeasonScreen
import com.inofarm.jogja.feature.farmseason.AddGreenhouseSheet
import com.inofarm.jogja.feature.farmseason.FarmSeasonPage
import com.inofarm.jogja.feature.farmseason.FarmSeasonArchiveScreen
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import com.inofarm.jogja.core.network.ExportFile
import com.inofarm.jogja.feature.FinanceToolbar
import com.inofarm.jogja.feature.LocalShellBars
import com.inofarm.jogja.feature.ShellBars
import kotlinx.coroutines.CompletableDeferred
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.inofarm.jogja.core.design.InofarmTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** Repository part of Musim kebun: fixture server, no UI and no real database. */
@RunWith(AndroidJUnit4::class)
class FarmSeasonUiTest {
    @get:Rule val rule = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "finance-test-farm-${UUID.randomUUID()}"
    private val epoch = UUID.randomUUID().toString()
    private val gh1 = "10000000-0000-4000-8000-00000000000a"
    private val gh2 = "10000000-0000-4000-8000-00000000000b"
    private lateinit var vault: FinanceSessionVault
    private lateinit var session: FinanceSession
    private lateinit var helper: FinanceDatabase
    private lateinit var store: LocalFinanceStore

    @Before fun setup() {
        vault = FinanceSessionVault(context, FixtureCipher(), "$name-session")
        session = FinanceSession(AccountScope("http://fixture.invalid/api/v2/", UUID.randomUUID().toString()), "synthetic-token",
            Instant.now().plusSeconds(3600).toString(), "Pengelola", UserRole.MANAGER)
        vault.save(vault.generation, session)
        helper = FinanceDatabase(context, "$name.db"); store = LocalFinanceStore(helper, FixtureCipher())
        store.initialize(session.scope.key, epoch, UserRole.MANAGER)
    }

    @After fun cleanup() {
        helper.close(); context.deleteDatabase("$name.db")
        context.getSharedPreferences("$name-session", 0).edit().clear().commit()
    }

    private fun farmSeason(id: String, version: Int = 1) = JSONObject().put("id", id).put("name", "Musim 1").put("start_date", "2026-09-08")
        .put("notes", JSONObject.NULL).put("status", "open").put("closed_at", JSONObject.NULL).put("closed_by_name", JSONObject.NULL)
        .put("version", version).put("sales_amount", "0.00").put("members", JSONArray(listOf(
            JSONObject().put("season_id", UUID.randomUUID().toString()).put("greenhouse_id", gh1).put("greenhouse_name", "GH A")
                .put("greenhouse_active", true).put("status", "open").put("groups", JSONArray()).put("harvested_kg", "0.000000"))))

    private fun repository(api: FinanceApi) = FarmSeasonRepository(vault, api, store)

    @Test fun listFallsBackToCacheWhenOffline() = runBlocking {
        val online = object : FinanceApi {
            override fun validateBase(base: String) = base
            override suspend fun request(base: String, token: String?, path: String, method: String, body: JSONObject?, query: Map<String, String>) =
                JSONObject().put("data", JSONArray().put(farmSeason(UUID.randomUUID().toString())).put(farmSeason(UUID.randomUUID().toString())))
        }
        val first = repository(online).list(session, vault.generation)
        assertFalse(first.fromCache); assertEquals(2, first.seasons.size)
        val offline = object : FinanceApi {
            override fun validateBase(base: String) = base
            override suspend fun request(base: String, token: String?, path: String, method: String, body: JSONObject?, query: Map<String, String>): JSONObject =
                throw IOException("offline")
        }
        val second = repository(offline).list(session, vault.generation)
        assertTrue(second.fromCache); assertEquals(first.seasons.size, second.seasons.size); assertNotNull(second.savedAt)
        // Without a copy the original network error comes through.
        store.invalidateManagerHome(session.scope.key)
        assertTrue(runCatching { repository(offline).list(session, vault.generation) }.exceptionOrNull() is IOException)
    }

    @Test fun createSendsEnvelopeWithGreenhouses() = runBlocking {
        val id = UUID.randomUUID().toString()
        val sent = mutableListOf<JSONObject>()
        val api = object : FinanceApi {
            override fun validateBase(base: String) = base
            override suspend fun request(base: String, token: String?, path: String, method: String, body: JSONObject?, query: Map<String, String>): JSONObject {
                if (path == "sync/status") return JSONObject().put("sync_epoch", epoch)
                sent += body!!; assertEquals("farm-seasons", path); assertEquals("POST", method)
                return JSONObject().put("data", farmSeason(id))
            }
        }
        repository(api).create(session, vault.generation, id, " Musim 1 ", LocalDate.of(2026, 9, 8), " ", listOf(gh1, gh2))
        val operation = sent.single()
        assertEquals("farm_season", operation.getString("entity_type")); assertEquals("create", operation.getString("action"))
        assertEquals(id, operation.getString("entity_id")); assertTrue(operation.isNull("base_version")); assertEquals(epoch, operation.getString("sync_epoch"))
        val payload = operation.getJSONObject("payload")
        assertEquals(listOf(gh1, gh2), List(2) { payload.getJSONArray("greenhouse_ids").getString(it) })
        assertEquals("Musim 1", payload.getString("name")); assertEquals("2026-09-08", payload.getString("start_date")); assertTrue(payload.isNull("notes"))
        // A changed form keeps the entity and gets a new operation id.
        repository(api).create(session, vault.generation, id, "Musim 1b", LocalDate.of(2026, 9, 8), null, listOf(gh1, gh2))
        assertEquals(id, sent[1].getString("entity_id")); assertNotEquals(sent[0].getString("operation_id"), sent[1].getString("operation_id"))
    }

    private class Recorder(val epoch: String, val seasonJson: () -> JSONObject, val failFirst: Throwable? = null, val failCode: String? = null) : FinanceApi {
        val sent = mutableListOf<JSONObject>(); val paths = mutableListOf<String>()
        override fun validateBase(base: String) = base
        override suspend fun request(base: String, token: String?, path: String, method: String, body: JSONObject?, query: Map<String, String>): JSONObject {
            paths += path
            if (path == "sync/status") return JSONObject().put("sync_epoch", epoch)
            if (body == null) return JSONObject().put("data", seasonJson())
            sent += JSONObject(body.toString())
            if (failFirst != null && sent.size == 1) throw failFirst
            if (failCode != null) throw FinanceApiFailure(422, JSONObject().put("code", failCode).put("message", "raw"))
            return JSONObject().put("data", seasonJson())
        }
    }

    @Test fun retryAfterLostResponseKeepsOperationId() = runBlocking {
        val id = UUID.randomUUID().toString()
        val api = Recorder(epoch, { farmSeason(id) }, failFirst = IOException("lost"))
        val repo = repository(api)
        assertTrue(runCatching { repo.create(session, vault.generation, id, "Musim 1", LocalDate.of(2026, 9, 8), null, listOf(gh1)) }.exceptionOrNull() is IOException)
        val season = repo.create(session, vault.generation, id, "Musim 1", LocalDate.of(2026, 9, 8), null, listOf(gh1))
        assertEquals(id, season.id)
        assertEquals(2, api.sent.size)
        assertEquals(api.sent[0].toString(), api.sent[1].toString())
    }

    @Test fun entityExistsOnCreateReturnsStoredSeason() = runBlocking {
        val id = UUID.randomUUID().toString()
        val api = Recorder(epoch, { farmSeason(id) }, failCode = "entity_exists")
        val season = repository(api).create(session, vault.generation, id, "Musim 1", LocalDate.of(2026, 9, 8), null, listOf(gh1))
        assertEquals(id, season.id); assertEquals("farm-seasons/$id", api.paths.last())
        assertEquals("Musim ini sudah tersimpan. Muat ulang daftar musim.", FarmSeasonErrors.message(FinanceApiFailure(422, JSONObject().put("code", "entity_exists"))))
        assertEquals("Catatan kebun baru dipulihkan dari cadangan. Muat ulang lalu coba lagi.", FarmSeasonErrors.message(FinanceApiFailure(409, JSONObject().put("code", "epoch_mismatch"))))
    }

    @Test fun closeRetryReusesOperationIdUnlessPayloadChanged() = runBlocking {
        val id = UUID.randomUUID().toString()
        val current = FarmSeason.from(farmSeason(id, 3))
        val api = Recorder(epoch, { farmSeason(id, 4) }, failFirst = IOException("lost"))
        val repo = repository(api)
        runCatching { repo.close(session, vault.generation, current, "Catatan") }
        repo.close(session, vault.generation, current, "Catatan")
        repo.close(session, vault.generation, current, "Catatan lain")
        assertEquals(api.sent[0].getString("operation_id"), api.sent[1].getString("operation_id"))
        assertNotEquals(api.sent[1].getString("operation_id"), api.sent[2].getString("operation_id"))
    }

    @Test fun definitiveRejectionDropsPendingEnvelope() = runBlocking {
        val id = UUID.randomUUID().toString()
        val current = FarmSeason.from(farmSeason(id, 3))
        val api = Recorder(epoch, { farmSeason(id, 4) }, failFirst = FinanceApiFailure(409, JSONObject().put("code", "epoch_mismatch").put("message", "raw")))
        val repo = repository(api)
        assertTrue(runCatching { repo.close(session, vault.generation, current, "Catatan") }.exceptionOrNull() is FinanceApiFailure)
        repo.close(session, vault.generation, current, "Catatan")
        assertEquals(2, api.paths.count { it == "sync/status" })
        assertNotEquals(api.sent[0].getString("operation_id"), api.sent[1].getString("operation_id"))
        // A server error (5xx) may have committed: that retry keeps the envelope.
        val flaky = Recorder(epoch, { farmSeason(id, 4) }, failFirst = FinanceApiFailure(503, JSONObject().put("message", "down")))
        val again = repository(flaky)
        runCatching { again.close(session, vault.generation, current, "Catatan") }
        again.close(session, vault.generation, current, "Catatan")
        assertEquals(flaky.sent[0].getString("operation_id"), flaky.sent[1].getString("operation_id"))
    }

    @Test fun newSessionDoesNotResendTheEnvelopeOfTheOldOne() = runBlocking {
        val id = UUID.randomUUID().toString()
        val current = FarmSeason.from(farmSeason(id, 3))
        val api = Recorder(epoch, { farmSeason(id, 4) }, failFirst = IOException("lost"))
        val repo = repository(api)
        runCatching { repo.close(session, vault.generation, current, "Catatan") }
        // Sign out and back in on the same account: the next session starts without the kept envelope.
        vault.logout(); vault.save(vault.beginLogin(), session)
        repo.close(session, vault.generation, current, "Catatan")
        assertNotEquals(api.sent[0].getString("operation_id"), api.sent[1].getString("operation_id"))
        // clear() alone forgets it too.
        val flaky = Recorder(epoch, { farmSeason(id, 4) }, failFirst = IOException("lost"))
        val again = repository(flaky)
        runCatching { again.close(session, vault.generation, current, "Catatan") }
        again.clear()
        again.close(session, vault.generation, current, "Catatan")
        assertNotEquals(flaky.sent[0].getString("operation_id"), flaky.sent[1].getString("operation_id"))
    }

    @Test fun conflictMapsToReadableMessage() = runBlocking {
        val failure = FinanceApiFailure(422, JSONObject().put("code", "greenhouse_in_open_season").put("message", "x"))
        val api = object : FinanceApi {
            override fun validateBase(base: String) = base
            override suspend fun request(base: String, token: String?, path: String, method: String, body: JSONObject?, query: Map<String, String>): JSONObject {
                if (path == "sync/status") return JSONObject().put("sync_epoch", epoch)
                throw failure
            }
        }
        val error = runCatching { repository(api).create(session, vault.generation, UUID.randomUUID().toString(), "Musim 2", LocalDate.of(2026, 12, 1), null, listOf(gh1)) }.exceptionOrNull()!!
        assertTrue(FarmSeasonErrors.greenhouseConflict(error)); assertFalse(FarmSeasonErrors.nameTaken(error))
        assertTrue(FarmSeasonErrors.message(error).startsWith("Ada greenhouse yang masih ikut musim lain"))
        val texts = mapOf("member_has_records" to "Greenhouse ini sudah punya catatan di musim ini, jadi tidak bisa dikeluarkan.",
            "version_conflict" to "Musim ini baru diubah dari HP lain. Muat ulang lalu coba lagi.",
            "already_member" to "Greenhouse ini sudah ada di musim ini.", "last_member" to "Musim harus punya minimal satu greenhouse.",
            "use_farm_season" to "Ubah atau tutup musim ini dari halaman musim kebun.")
        for ((code, text) in texts) assertEquals(text, FarmSeasonErrors.message(FinanceApiFailure(422, JSONObject().put("code", code).put("message", "raw"))))
        assertTrue(FarmSeasonErrors.nameTaken(FinanceApiFailure(422, JSONObject().put("code", "farm_season_name_taken"))))
        assertEquals("raw", FarmSeasonErrors.message(FinanceApiFailure(422, JSONObject().put("code", "other").put("message", "raw"))))
    }

    // Beranda (Task 4): fixture seasons only, no server.
    private val ghIds = (1..5).map { "20000000-0000-4000-8000-00000000000$it" }
    private fun ghRow(index: Int) = JSONObject().put("id", ghIds[index]).put("name", "GH${index + 1}").put("active", true)
    private fun member(index: Int, sowing: String?, kg: String, variety: String = "Golden") = JSONObject()
        .put("season_id", UUID.randomUUID().toString()).put("greenhouse_id", ghIds[index]).put("greenhouse_name", "GH${index + 1}")
        .put("greenhouse_active", true).put("status", "open").put("harvested_kg", kg)
        .put("groups", if (sowing == null) JSONArray() else JSONArray().put(JSONObject().put("id", UUID.randomUUID().toString())
            .put("variety_name", variety).put("sowing_date", sowing)))
    private fun runningSeason(id: String, name: String, start: String, sales: String, members: List<JSONObject>) = FarmSeason.from(
        JSONObject().put("id", id).put("name", name).put("start_date", start).put("notes", JSONObject.NULL).put("status", "open")
            .put("closed_at", JSONObject.NULL).put("closed_by_name", JSONObject.NULL).put("version", 1).put("sales_amount", sales)
            .put("members", JSONArray(members)))

    private fun home(sections: HomeSections, cachedAt: Long? = null, created: () -> Unit = {}, fontScale: Float? = null) {
        rule.setContent { InofarmTheme {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides if (fontScale == null) density else Density(density.density, fontScale)) {
                Column(Modifier.requiredWidth(360.dp).background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(16.dp)) {
                    FarmSeasonHomeSection(sections, LocalDate.of(2027, 1, 4), cachedAt, {}, created, {}, {})
                }
            }
        } }
    }

    private fun shot(file: String) {
        rule.waitForIdle()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        java.io.File(context.getExternalFilesDir(null), file).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val seasonA = "30000000-0000-4000-8000-00000000000a"
    private val seasonB = "30000000-0000-4000-8000-00000000000b"

    @Test fun homeGroupsGreenhousesByRunningSeason() {
        val seasons = listOf(
            runningSeason(seasonA, "Musim Akhir 2026", "2026-10-20", "2430000.00", listOf(
                member(0, "2026-10-20", "18.400000", "Golden"), member(1, "2026-10-22", "28.500000"), member(2, "2026-10-27", "0.000000"))),
            runningSeason(seasonB, "Uji varietas GH4", "2026-12-28", "0.00", listOf(member(3, null, "0.000000"))))
        val sections = FarmSeasonRules.homeSections(seasons, (0..4).map(::ghRow))
        var created = 0
        home(sections, created = { created++ })
        rule.onNodeWithTag("farm-season-card-$seasonA").assertExists()
        rule.onNodeWithTag("farm-season-card-$seasonB").assertExists()
        rule.onNodeWithTag("farm-season-outside-${ghIds[4]}").assertExists()
        rule.onNodeWithTag("farm-season-outside-${ghIds[0]}").assertDoesNotExist()
        rule.onNodeWithText("Musim berjalan · 2").assertExists()
        rule.onNodeWithText("Belum ikut musim").assertExists()
        rule.onNodeWithText("Mulai semai").assertExists()
        // GH3 is sown but has no harvest and no running period here: it is still not offered Mulai semai.
        rule.onAllNodes(hasText("Mulai semai") and hasAnyAncestor(hasTestTag("farm-season-member-${ghIds[2]}")), useUnmergedTree = true).assertCountEquals(0)
        rule.onNodeWithText("Masukkan").assertExists()
        rule.onNodeWithText("Semai 20 Okt · HSS 77").assertExists()
        rule.onNodeWithTag("farm-season-empty").assertDoesNotExist()
        rule.onNodeWithTag("farm-season-create").performClick()
        assertEquals(1, created)
        shot("farm-season-home.png")
    }

    @Test fun homeShowsEmptyStateWithoutRunningSeason() {
        val saved = java.time.ZonedDateTime.of(2027, 1, 4, 7, 10, 0, 0, java.time.ZoneId.of("Asia/Jakarta")).toInstant().toEpochMilli()
        home(FarmSeasonRules.homeSections(emptyList(), (0..4).map(::ghRow)), cachedAt = saved)
        rule.onNodeWithTag("farm-season-empty").assertExists()
        rule.onNodeWithText("Belum ada musim berjalan").assertExists()
        rule.onNodeWithText("Buat musim dulu, pilih greenhouse yang ikut, lalu mulai semai di tiap greenhouse. Panen, penjualan dan biaya akan dikelompokkan per musim.").assertExists()
        rule.onNodeWithTag("farm-season-create").assertExists()
        rule.onNodeWithTag("farm-season-outside-${ghIds[2]}").assertExists()
        rule.onNodeWithText("Masukkan").assertDoesNotExist()
        rule.onNodeWithText("Terakhir diperbarui 07.10 WIB", substring = true).assertExists()
        shot("farm-season-home-empty.png")
    }

    @Test fun homeLongNameAtFontScaleTwo() {
        val long = ("Musim panjang uji tampilan font besar di greenhouse Inofarm Jogja dengan nama yang sengaja dibuat sangat panjang " +
            "sampai seratus lima puluh huruf").padEnd(150, 'x').take(150)
        assertEquals(150, long.length)
        val season = runningSeason(seasonA, long, "2026-10-20", "12430000.00",
            (0..4).map { member(it, if (it == 4) null else "2026-10-2$it", if (it < 2) "118.400000" else "0.000000", "Golden Inthanon Sweet") })
        home(FarmSeasonRules.homeSections(listOf(season), (0..4).map(::ghRow)), fontScale = 2f)
        rule.onNodeWithTag("farm-season-create").assertIsDisplayed()
        rule.onNodeWithTag("farm-season-card-$seasonA").assertExists()
        shot("farm-season-home-font2.png")
        ghIds.forEach { rule.onNodeWithTag("farm-season-member-$it").assertExists() }
        rule.onNodeWithTag("farm-season-member-${ghIds[4]}").performScrollTo()
        rule.onNodeWithText("Mulai semai").assertIsDisplayed()
        shot("farm-season-home-font2-end.png")
        val card = rule.onNodeWithTag("farm-season-card-$seasonA").captureToImage().asAndroidBitmap()
        java.io.File(context.getExternalFilesDir(null), "farm-season-home-font2-card.png").outputStream().use { card.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun homeListKeepsShownSeasonsAndMarksThemSavedWhenRefreshFails() {
        var fail = false
        val api = object : FinanceApi {
            override fun validateBase(base: String) = base
            override suspend fun request(base: String, token: String?, path: String, method: String, body: JSONObject?, query: Map<String, String>): JSONObject {
                if (fail) throw FinanceApiFailure(500, JSONObject().put("message", "down"))
                return JSONObject().put("data", JSONArray().put(farmSeason(UUID.randomUUID().toString())))
            }
        }
        val repository = repository(api)
        var refresh by mutableIntStateOf(0)
        var seen: FarmSeasonHomeState? = null
        var reopened: FarmSeasonHomeState? = null
        var second by mutableIntStateOf(0)
        rule.setContent {
            seen = rememberFarmSeasons(repository, session, vault.generation, refresh)
            if (second > 0) reopened = rememberFarmSeasons(repository(api), session, vault.generation, second)
        }
        rule.waitUntil(15_000) { seen?.loading == false }
        assertFalse(seen!!.list!!.fromCache); assertNotNull(seen!!.list!!.savedAt)
        // A server error (not only a lost connection) keeps the list on screen, now labelled as saved data.
        fail = true
        rule.runOnIdle { refresh++ }
        rule.waitUntil(15_000) { seen?.list?.fromCache == true && seen?.loading == false }
        assertEquals(1, seen!!.list!!.seasons.size); assertNotNull(seen!!.list!!.savedAt)
        // A fresh screen shows the device's copy first, then marks it saved when the server still fails.
        rule.runOnIdle { second = 1 }
        rule.waitUntil(15_000) { reopened?.loading == false }
        assertTrue(reopened!!.list!!.fromCache); assertEquals(1, reopened!!.list!!.seasons.size)
    }
    // Buat musim (Task 5): fixture server answering the form's reads and writes.
    private fun seasonJson(id: String, name: String, start: String, members: List<Int>) = JSONObject().put("id", id).put("name", name)
        .put("start_date", start).put("notes", JSONObject.NULL).put("status", "open").put("closed_at", JSONObject.NULL)
        .put("closed_by_name", JSONObject.NULL).put("version", 1).put("sales_amount", "0.00")
        .put("members", JSONArray(members.map { member(it, null, "0.000000") }))

    private inner class FormApi(var listed: List<JSONObject> = emptyList(), var fail: Throwable? = null,
                                val stored: ((String) -> JSONObject)? = null) : FinanceApi {
        val posts = java.util.Collections.synchronizedList(mutableListOf<JSONObject>())
        /** When set, a create waits here, so a test can look at the form while the save runs. */
        @Volatile var gate: CompletableDeferred<Unit>? = null
        override fun validateBase(base: String) = base
        override suspend fun request(base: String, token: String?, path: String, method: String, body: JSONObject?, query: Map<String, String>): JSONObject {
            if (path == "sync/status") return JSONObject().put("sync_epoch", epoch)
            if (method == "GET" && path == "farm-seasons") return JSONObject().put("data", JSONArray(listed))
            if (method == "GET") return JSONObject().put("data", stored!!(path.substringAfterLast("/")))
            posts += JSONObject(body.toString())
            gate?.await()
            fail?.let { throw it }
            val payload = body!!.getJSONObject("payload")
            val ids = List(payload.getJSONArray("greenhouse_ids").length()) { payload.getJSONArray("greenhouse_ids").getString(it) }
            return JSONObject().put("data", seasonJson(body.getString("entity_id"), payload.getString("name"), payload.getString("start_date"),
                ids.map { ghIds.indexOf(it) }))
        }
    }

    private val otherSeason = "30000000-0000-4000-8000-00000000000c"
    private fun pertengahan(vararg members: Int) = seasonJson(otherSeason, "Musim Pertengahan 2026", "2026-06-01", members.toList())

    private fun form(api: FormApi, seasons: List<FarmSeason>, preselected: Set<String> = emptySet(), fontScale: Float? = null,
                     onClose: () -> Unit = {}, onSaved: (FarmSeason) -> Unit = {}) {
        val repository = repository(api)
        rule.setContent { InofarmTheme {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides if (fontScale == null) density else Density(density.density, fontScale)) {
                androidx.compose.foundation.layout.Box(if (fontScale == null) Modifier else Modifier.requiredWidth(360.dp).testTag("farm-season-form-360")) {
                    CreateFarmSeasonScreen(session, vault.generation, repository, (0..4).map(::ghRow), seasons, preselected, onClose, onSaved)
                }
            }
        } }
    }

    private fun fillStepOne(name: String = "Musim Akhir 2026") {
        rule.onNodeWithTag("farm-season-name").performTextReplacement(name)
        rule.onNodeWithTag("farm-season-start").performTextReplacement("2026-10-20")
        rule.onNodeWithTag("farm-season-next").performClick()
    }

    @Test fun createGreenhouseReturnsToSameSeasonWithBothSelections() {
        val api = WizardApi(emptyList())
        val admin = com.inofarm.jogja.feature.admin.AdminRepository(context, vault, store, api, FixtureCipher(), "$name-admin")
        val seasons = repository(FormApi())
        rule.setContent { InofarmTheme {
            CreateFarmSeasonScreen(session, vault.generation, seasons, listOf(ghRow(0)), emptyList(),
                setOf(ghIds[0]), {}, {}, admin)
        } }
        fillStepOne()
        rule.onNodeWithTag("farm-season-create-gh").performScrollTo().performClick()
        rule.onNodeWithTag("wizard-name").performTextReplacement("GH6")
        rule.onNodeWithTag("wizard-next").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithText("2 dipilih").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Musim Akhir 2026").assertExists()
        rule.onNodeWithText("GH6").assertExists()
        assertEquals("greenhouses", api.posts.single().first)
        rule.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        java.io.File(context.filesDir, "revisi-musim.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun createFlowSendsSelectedGreenhouses() {
        val api = FormApi()
        var saved: FarmSeason? = null
        form(api, listOf(FarmSeason.from(pertengahan(3))), onSaved = { saved = it })
        rule.onNodeWithText("Langkah 1 dari 2").assertExists()
        fillStepOne("Musim Akhir 2026")
        rule.onNodeWithText("Langkah 2 dari 2").assertExists()
        rule.onNodeWithText("Mulai Selasa, 20 Okt 2026").assertExists()
        rule.onNodeWithTag("farm-season-gh-${ghIds[0]}").performClick()
        rule.onNodeWithTag("farm-season-gh-${ghIds[1]}").performClick()
        rule.onNodeWithText("2 dipilih").assertExists()
        rule.onNodeWithTag("farm-season-save").performClick()
        rule.waitUntil(15_000) { saved != null }
        val payload = api.posts.single().getJSONObject("payload")
        assertEquals(listOf(ghIds[0], ghIds[1]), List(payload.getJSONArray("greenhouse_ids").length()) { payload.getJSONArray("greenhouse_ids").getString(it) })
        assertEquals("Musim Akhir 2026", payload.getString("name")); assertEquals("2026-10-20", payload.getString("start_date"))
        assertEquals(api.posts.single().getString("entity_id"), saved!!.id)
    }

    @Test fun stepOneScreenshot() {
        form(FormApi(), emptyList())
        rule.onNodeWithTag("farm-season-name").performTextReplacement("Musim Akhir 2026")
        rule.onNodeWithTag("farm-season-start").performTextReplacement("2026-10-20")
        shot("farm-season-create-step1.png")
    }

    @Test fun disabledGreenhouseShowsReason() {
        form(FormApi(), listOf(FarmSeason.from(pertengahan(3))))
        fillStepOne()
        rule.onNodeWithTag("farm-season-gh-${ghIds[3]}").assertIsNotEnabled().assertIsOff()
        rule.onNodeWithText("Masih ikut Musim Pertengahan 2026. Tutup musim itu dulu atau pilih nanti.").assertExists()
        rule.onNodeWithTag("farm-season-gh-${ghIds[3]}").performClick().assertIsOff()
        rule.onNodeWithTag("farm-season-select-all").performScrollTo().performClick()
        listOf(0, 1, 2, 4).forEach { rule.onNodeWithTag("farm-season-gh-${ghIds[it]}").assertIsOn() }
        rule.onNodeWithTag("farm-season-gh-${ghIds[3]}").assertIsOff()
        rule.onNodeWithTag("farm-season-gh-${ghIds[0]}").performScrollTo()
        shot("farm-season-create-step2.png")
    }

    @Test fun serverConflictKeepsStepTwo() {
        // A second manager put GH2 into another season between loading the form and saving it.
        val api = FormApi(listed = listOf(pertengahan(1)),
            fail = FinanceApiFailure(422, JSONObject().put("code", "greenhouse_in_open_season").put("message", "raw")))
        var saved = 0
        form(api, emptyList(), onSaved = { saved++ })
        fillStepOne()
        rule.onNodeWithTag("farm-season-gh-${ghIds[0]}").performClick()
        rule.onNodeWithTag("farm-season-gh-${ghIds[1]}").performClick()
        rule.onNodeWithTag("farm-season-save").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("form-problems").fetchSemanticsNodes().isNotEmpty() }
        // The reason sits in the error bar and under the greenhouse list it belongs to (key "greenhouses").
        rule.onAllNodesWithText("Ada greenhouse yang masih ikut musim lain", substring = true).assertCountEquals(2)
        rule.onNodeWithTag("farm-season-save").assertExists()
        rule.onNodeWithTag("farm-season-gh-${ghIds[1]}").assertIsNotEnabled().assertIsOff()
        rule.onNodeWithText("Masih ikut Musim Pertengahan 2026. Tutup musim itu dulu atau pilih nanti.").assertExists()
        rule.onNodeWithTag("farm-season-gh-${ghIds[0]}").assertIsOn()
        assertEquals(0, saved)
        shot("farm-season-create-conflict.png")
        // Offline: the same bar says the save needs a connection.
        api.fail = IOException("offline")
        rule.onNodeWithTag("farm-season-save").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Butuh koneksi internet untuk menyimpan musim.", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(2, api.posts.size)
        shot("farm-season-create-offline.png")
    }

    @Test fun retryAfterLostConnectionSendsTheSameOperationAndLocksSimpan() {
        val api = FormApi(fail = IOException("offline"))
        var saved = 0
        form(api, emptyList(), onSaved = { saved++ })
        fillStepOne()
        rule.onNodeWithTag("farm-season-gh-${ghIds[0]}").performClick()
        rule.onNodeWithTag("farm-season-save").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Butuh koneksi internet untuk menyimpan musim.", substring = true).fetchSemanticsNodes().isNotEmpty() }
        // The connection is back; the retry waits at the gate so the form can be looked at while it runs.
        api.fail = null
        api.gate = CompletableDeferred()
        rule.onNodeWithTag("farm-season-save").performClick()
        rule.waitUntil(15_000) { api.posts.size == 2 }
        rule.onNodeWithTag("farm-season-save").assertIsNotEnabled()
        rule.onNodeWithTag("farm-season-gh-${ghIds[1]}").assertIsNotEnabled()
        api.gate!!.complete(Unit)
        rule.waitUntil(15_000) { saved == 1 }
        val (first, second) = api.posts
        assertEquals(first.getString("entity_id"), second.getString("entity_id"))
        assertEquals(first.getString("operation_id"), second.getString("operation_id"))
    }

    @Test fun duplicateNameStopsAtStepOne() {
        val api = FormApi(listed = listOf(pertengahan(3)))
        form(api, listOf(FarmSeason.from(pertengahan(3))))
        fillStepOne(" musim pertengahan 2026 ")
        rule.onNodeWithText("Nama ini sudah dipakai musim lain.").assertExists()
        rule.onNodeWithTag("farm-season-save").assertDoesNotExist()
        assertTrue(api.posts.isEmpty())
        // The server can still refuse a name taken meanwhile: the form goes back to step 1 with the error under the name.
        api.fail = FinanceApiFailure(422, JSONObject().put("code", "farm_season_name_taken").put("message", "raw"))
        fillStepOne("Musim Baru")
        rule.onNodeWithTag("farm-season-gh-${ghIds[0]}").performClick()
        rule.onNodeWithTag("farm-season-save").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Nama musim ini sudah dipakai. Pakai nama lain.").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("farm-season-next").assertExists()
        rule.onNodeWithTag("farm-season-save").assertDoesNotExist()
    }

    @Test fun cancelWithFilledFieldsAsksFirst() {
        var closed = 0
        form(FormApi(), emptyList(), onClose = { closed++ })
        rule.onNodeWithTag("farm-season-close").performClick()
        assertEquals(1, closed)
        rule.onNodeWithTag("farm-season-name").performTextReplacement("Musim Akhir 2026")
        rule.onNodeWithTag("farm-season-cancel").performClick()
        rule.onNodeWithText("Buang isian ini?").assertExists()
        rule.onNodeWithTag("entry-discard-confirm").performClick()
        assertEquals(2, closed)
    }

    @Test fun earlierSaveKeptIsSaidAfterRecovery() {
        // The first try committed under another name and its reply was lost; the retry with edited fields meets entity_exists.
        val api = FormApi(fail = FinanceApiFailure(422, JSONObject().put("code", "entity_exists").put("message", "raw")),
            stored = { id -> seasonJson(id, "Musim Lama", "2026-10-19", listOf(0)) })
        var saved: FarmSeason? = null
        form(api, emptyList(), onSaved = { saved = it })
        fillStepOne()
        rule.onNodeWithTag("farm-season-gh-${ghIds[0]}").performClick()
        rule.onNodeWithTag("farm-season-save").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-kept").fetchSemanticsNodes().isNotEmpty() }
        assertNull(saved)
        rule.onNodeWithText("Musim Lama", substring = true).assertExists()
        rule.onNodeWithTag("farm-season-kept-open").performClick()
        assertEquals("Musim Lama", saved!!.name)
    }

    private fun narrowShot(file: String) {
        rule.waitForIdle()
        val bitmap = rule.onNodeWithTag("farm-season-form-360").captureToImage().asAndroidBitmap()
        java.io.File(context.getExternalFilesDir(null), file).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun stepTwoAtFontScaleTwo() {
        form(FormApi(), listOf(FarmSeason.from(pertengahan(3))), preselected = setOf(ghIds[0], ghIds[3]), fontScale = 2f)
        narrowShot("farm-season-create-step1-font2.png")
        fillStepOne()
        // A preselected GH that sits in another running season is not carried over.
        rule.onNodeWithTag("farm-season-gh-${ghIds[0]}").assertIsOn()
        rule.onNodeWithTag("farm-season-gh-${ghIds[3]}").assertIsOff()
        narrowShot("farm-season-create-step2-font2.png")
        rule.onNodeWithTag("farm-season-gh-${ghIds[4]}").performScrollTo()
        narrowShot("farm-season-create-step2-font2-end.png")
    }

    @Test fun addGreenhouseSheetSendsSelection() {
        val season = FarmSeason.from(seasonJson(seasonA, "Musim Akhir 2026", "2026-10-20", listOf(0, 1)))
        val choices = FarmSeasonRules.choices((0..4).map(::ghRow), listOf(season, FarmSeason.from(pertengahan(3))), season)
        assertEquals(listOf(ghIds[2], ghIds[3], ghIds[4]), choices.map { it.id })
        var sent: Set<String>? = null
        var error by androidx.compose.runtime.mutableStateOf<String?>(null)
        rule.setContent { InofarmTheme { AddGreenhouseSheet(season, choices, false, error, {}, { sent = it }) } }
        rule.onNodeWithTag("farm-season-add-save").performClick()
        rule.onNodeWithText("Pilih sedikitnya satu greenhouse.").assertExists()
        assertNull(sent)
        rule.onNodeWithTag("farm-season-gh-${ghIds[3]}").assertIsNotEnabled()
        rule.onNodeWithTag("farm-season-gh-${ghIds[2]}").performClick()
        rule.onNodeWithTag("farm-season-add-save").performClick()
        assertEquals(setOf(ghIds[2]), sent)
        rule.runOnIdle { error = "Greenhouse ini sudah ada di musim ini." }
        rule.onNodeWithText("Greenhouse ini sudah ada di musim ini.").assertExists()
        rule.waitForIdle()
        val sheet = rule.onNodeWithTag("farm-season-add-sheet").captureToImage().asAndroidBitmap()
        java.io.File(context.getExternalFilesDir(null), "farm-season-add-sheet.png").outputStream().use { sheet.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    // Halaman musim, tutup/buka dan salinan beku (Task 6): fixture server only.
    private val archiveId = "40000000-0000-4000-8000-00000000000a"

    private fun pageSeason(open: Boolean, members: List<JSONObject>, sales: String = "2430000.00", name: String = "Musim Akhir 2026") = JSONObject()
        .put("id", seasonA).put("name", name).put("start_date", if (open) "2026-10-20" else "2026-06-10").put("notes", JSONObject.NULL)
        .put("status", if (open) "open" else "closed").put("closed_at", if (open) JSONObject.NULL else "2026-10-15T09:05:00Z")
        .put("closed_by_name", if (open) JSONObject.NULL else "Pengelola").put("version", if (open) 3 else 4).put("sales_amount", sales)
        .put("members", JSONArray(members))

    private val emptyCheck = JSONObject().put("unfinished_greenhouses", JSONArray()).put("unsold", JSONArray()).put("running_periods", JSONArray())

    private inner class PageApi(var season: JSONObject, val check: JSONObject = emptyCheck, val archives: JSONArray = JSONArray(),
                                var failPost: Throwable? = null, val archive: JSONObject? = null) : FinanceApi {
        /** When set, a write waits here, so a test can look at the screen while the save runs. */
        @Volatile var gate: CompletableDeferred<Unit>? = null
        var export: () -> ExportFile = { throw FinanceApiFailure(503, JSONObject().put("message", "Server sedang sibuk.")) }
        override suspend fun exportFarmArchive(base: String, token: String, archiveId: String, format: String): ExportFile { calls += "GET farm-season-archives/$archiveId/$format"; return export() }
        val posts = java.util.Collections.synchronizedList(mutableListOf<JSONObject>())
        val calls = java.util.Collections.synchronizedList(mutableListOf<String>())
        override fun validateBase(base: String) = base
        override suspend fun request(base: String, token: String?, path: String, method: String, body: JSONObject?, query: Map<String, String>): JSONObject {
            calls += "$method $path"
            if (path == "sync/status") return JSONObject().put("sync_epoch", epoch)
            if (method == "GET") return when {
                path.startsWith("farm-season-archives/") -> JSONObject().put("data", archive!!)
                path == "farm-seasons" -> JSONObject().put("data", JSONArray().put(season))
                path.endsWith("/harvest-summary") -> JSONObject().put("data", JSONObject().put("greenhouses", JSONArray()).put("totals", JSONObject()
                    .put("saleable_kg", "43.100000").put("defective_kg", "3.800000").put("unknown_kg", "0.000000").put("fruit_count", JSONObject.NULL)))
                path.endsWith("/close-check") -> JSONObject().put("data", check)
                path.endsWith("/archives") -> JSONObject().put("data", archives)
                else -> JSONObject().put("data", season)
            }
            posts += JSONObject(body.toString())
            gate?.await()
            failPost?.let { throw it }
            if (body!!.getString("action") == "delete") return JSONObject().put("operation_id", body.getString("operation_id")).put("entity_id", body.getString("entity_id"))
                .put("version", season.getInt("version") + 1).put("data", JSONObject(season.toString()).put("deleted", true))
            season = JSONObject(season.toString()).put("version", season.getInt("version") + 1).also { next ->
                when (body!!.getString("action")) {
                    "update" -> next.put("name", body.getJSONObject("payload").getString("name"))
                    "close" -> next.put("status", "closed").put("closed_at", "2027-01-04T09:05:00Z").put("closed_by_name", "Pengelola")
                    "reopen" -> next.put("status", "open").put("closed_at", JSONObject.NULL).put("closed_by_name", JSONObject.NULL)
                }
            }
            return JSONObject().put("data", season)
        }
    }

    private var openedArchive: String? = null
    private var startedPlanting: String? = null
    /** Stands for FinanceRoot's farm season revision, raised by a write made outside the page. */
    private var pageRevision by mutableIntStateOf(0)

    private fun page(api: PageApi, fontScale: Float? = null, onBack: () -> Unit = {}) {
        val repository = repository(api)
        rule.setContent { InofarmTheme {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides if (fontScale == null) density else Density(density.density, fontScale)) {
                Column(Modifier.fillMaxSize().then(if (fontScale == null) Modifier else Modifier.requiredWidth(360.dp)).background(MaterialTheme.colorScheme.background)) {
                    FarmSeasonPage(session, vault.generation, repository, seasonA, (0..4).map(::ghRow), onBack, {}, {}, { startedPlanting = it }, {},
                        { openedArchive = it }, revision = pageRevision)
                }
            }
        } }
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-hero").fetchSemanticsNodes().isNotEmpty() }
    }

    /** The whole screen, sheets and dialogs included (they live in their own windows). */
    private fun screen(file: String, settle: Long = 1200) {
        rule.waitForIdle()
        // The device capture reads the last frame on screen. The emulator's software GPU can take seconds for the first
        // frame of a new page, so the capture waits for it.
        Thread.sleep(settle)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        java.io.File(context.getExternalFilesDir(null), file).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun openMembers() = listOf(member(0, "2026-10-20", "18.400000", "Golden"), member(1, "2026-10-22", "28.500000"), member(2, null, "0.000000"))

    @Test fun homeHidesInactiveMember() {
        val off = member(1, "2026-10-22", "0.000000").put("greenhouse_active", false)
        home(HomeSections(listOf(runningSeason(seasonA, "Musim 1", "2026-10-20", "0.00", listOf(member(0, "2026-10-20", "0.000000"), off))), emptyList()))
        assertTrue(rule.onAllNodesWithText("GH1", substring = true).fetchSemanticsNodes().isNotEmpty())
        rule.onAllNodesWithText("GH2", substring = true).assertCountEquals(0)
        rule.onNodeWithText("1 greenhouse", substring = true).assertExists()
    }
    @Test fun seasonPageDeletesUnusedSeason() {
        var left = false
        val api = PageApi(pageSeason(true, listOf(member(0, null, "0.000000"), member(1, null, "0.000000")), sales = "0.00"))
        page(api, onBack = { left = true })
        rule.onNodeWithTag("farm-season-page").performScrollToNode(hasTestTag("farm-season-delete"))
        rule.onNodeWithTag("farm-season-delete").performClick()
        rule.onNodeWithText("Hapus Musim Akhir 2026?").assertIsDisplayed()
        rule.onNodeWithText("Musim, keanggotaan 2 greenhouse dan kelompok tanam kosongnya ikut terhapus.").assertIsDisplayed();screen("farm-season-delete.png")
        rule.onNodeWithTag("danger-confirm").performClick()
        rule.waitUntil(10_000) { left }
        val sent = api.posts.single()
        assertEquals("delete", sent.getString("action"));assertEquals(3, sent.getInt("base_version"))
        assertTrue(api.calls.contains("POST farm-seasons/$seasonA/delete"))
    }
    @Test fun seasonWithHarvestOffersNoDelete() {
        page(PageApi(pageSeason(true, openMembers())))
        rule.onAllNodesWithTag("farm-season-delete").assertCountEquals(0)
    }
    @Test fun recordSheetAsksSeasonThenGreenhouse() {
        val seasons = listOf(FarmSeason.from(seasonJson(seasonA, "Musim Akhir 2026", "2026-10-20", listOf(0, 1, 2))),
            FarmSeason.from(seasonJson(seasonB, "Uji varietas GH4", "2026-12-28", listOf(3))))
        val picked = mutableListOf<Pair<String, String?>>()
        var lastSeason: String? = null
        rule.setContent { InofarmTheme {
            com.inofarm.jogja.feature.RecordSheet({}, {}, com.inofarm.jogja.feature.managerRecordChoices(),
                worker = com.inofarm.jogja.feature.WorkerRecordTarget((0..4).map(::ghRow), ghIds[0], caption = { null },
                    onPick = { choice, gh -> picked += choice.name to gh }, workerDetails = false,
                    seasons = seasons, lastSeason = seasonB, onSeason = { lastSeason = it }))
        } }
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("record-season-option-$seasonB").fetchSemanticsNodes().isNotEmpty() }
        // Season B was used last: only its greenhouse is offered, and GH1 of season A is not.
        rule.onNodeWithTag("record-greenhouse-option-${ghIds[3]}").assertExists()
        rule.onNodeWithTag("record-greenhouse-option-${ghIds[0]}").assertDoesNotExist()
        rule.onNodeWithTag("record-greenhouse-option-${ghIds[4]}").assertDoesNotExist()
        rule.onNodeWithTag("record-harvest").performScrollTo().performClick()
        assertEquals(listOf("HARVEST" to ghIds[3]), picked)
        assertEquals(seasonB, lastSeason)
        // Switching to season A drops GH4 and offers GH1 to GH3.
        rule.onNodeWithTag("record-season-option-$seasonA").performScrollTo().performClick()
        rule.onNodeWithTag("record-greenhouse-option-${ghIds[3]}").assertDoesNotExist()
        // Three greenhouses: the picker is a dropdown (revisi pengguna 11 Des 2026).
        rule.onNodeWithTag("record-greenhouse").performScrollTo().performClick()
        rule.onNodeWithTag("record-greenhouse-option-${ghIds[1]}").performClick()
        rule.onNodeWithTag("record-sale").performScrollTo().performClick()
        assertEquals("SALE" to ghIds[1], picked.last())
        assertEquals(seasonA, lastSeason)
    }

    @Test fun recordSheetSeasonWithoutActiveGreenhouseOffersOnlyCosts() {
        val seasons = listOf(FarmSeason.from(seasonJson(seasonA, "Musim Akhir 2026", "2026-10-20", listOf(0, 1, 2))),
            FarmSeason.from(seasonJson(seasonB, "Uji varietas GH4", "2026-12-28", listOf(3))))
        // GH4, the only member of season B, is turned off.
        val rows = (0..4).map { if (it == 3) ghRow(it).put("active", false) else ghRow(it) }
        val picked = mutableListOf<Pair<String, String?>>()
        rule.setContent { InofarmTheme {
            com.inofarm.jogja.feature.RecordSheet({}, {}, com.inofarm.jogja.feature.managerRecordChoices(),
                worker = com.inofarm.jogja.feature.WorkerRecordTarget(rows, ghIds[0], caption = { null },
                    onPick = { choice, gh -> picked += choice.name to gh }, workerDetails = false, seasons = seasons, lastSeason = seasonB))
        } }
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("record-season-no-greenhouse").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Uji varietas GH4 belum punya greenhouse aktif", substring = true).assertExists()
        // Nothing would land on GH1 of the other season: only Biaya, which is not filed under a season.
        rule.onNodeWithTag("record-harvest").assertDoesNotExist()
        rule.onNodeWithTag("record-activity").assertDoesNotExist()
        rule.onNodeWithTag("record-sale").assertDoesNotExist()
        rule.onNodeWithTag("record-expense").performScrollTo().performClick()
        assertEquals("EXPENSE", picked.single().first)
    }

    @Test fun recordSheetWithoutRunningSeasonOffersCreate() {
        var created = 0
        rule.setContent { InofarmTheme {
            com.inofarm.jogja.feature.RecordSheet({}, {}, com.inofarm.jogja.feature.managerRecordChoices(),
                worker = com.inofarm.jogja.feature.WorkerRecordTarget((0..4).map(::ghRow), null, caption = { null },
                    onPick = { _, _ -> }, workerDetails = false, seasons = emptyList(), onCreateSeason = { created++ }))
        } }
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("record-no-season").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Belum ada musim berjalan").assertExists()
        rule.onNodeWithTag("record-harvest").assertDoesNotExist()
        rule.onNodeWithTag("record-sale").assertDoesNotExist()
        rule.onNodeWithTag("record-create-season").performClick()
        assertEquals(1, created)
    }

    @Test fun summaryOpensFromSeasonPage() {
        val season = seasonJson(seasonA, "Musim Akhir 2026", "2026-10-20", listOf(0, 1, 2))
        val base = PageApi(season)
        fun gh(index: Int, saleable: String, defective: String, vararg varieties: Triple<String, String, String>) = JSONObject().put("greenhouse_id", ghIds[index])
            .put("name", "GH${index + 1}").put("sowing_dates", JSONArray().put("2026-10-2$index")).put("status", "open").put("saleable_kg", saleable)
            .put("defective_kg", defective).put("unsold_saleable_kg", "2.800000").put("varieties", JSONArray(varieties.map { (name, l, c) ->
                JSONObject().put("name", name).put("saleable_kg", l).put("defective_kg", c).put("fruit_count", JSONObject.NULL) }))
        val api = object : FinanceApi by base {
            override suspend fun request(base0: String, token: String?, path: String, method: String, body: JSONObject?, query: Map<String, String>): JSONObject =
                if (path.endsWith("/harvest-summary")) JSONObject().put("data", JSONObject().put("totals", JSONObject().put("saleable_kg", "43.100000")
                    .put("defective_kg", "3.800000").put("unknown_kg", "0.000000").put("fruit_count", JSONObject.NULL)).put("greenhouses", JSONArray(listOf(
                    gh(0, "17.000000", "1.400000", Triple("Golden", "9.500000", "0.700000"), Triple("Inthanon", "7.500000", "0.700000")),
                    gh(1, "26.100000", "2.400000", Triple("Golden", "14.200000", "1.400000"), Triple("Inthanon", "11.900000", "1.000000")),
                    gh(2, "0.000000", "0.000000")))))
                else base.request(base0, token, path, method, body, query)
        }
        val repository = repository(api)
        var opened by androidx.compose.runtime.mutableStateOf<String?>(null)
        rule.setContent { InofarmTheme {
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                val id = opened
                if (id == null) FarmSeasonPage(session, vault.generation, repository, seasonA, (0..4).map(::ghRow), {}, { opened = it }, {}, {}, {}, {})
                else com.inofarm.jogja.feature.farmseason.FarmHarvestSummaryScreen(session, vault.generation, repository, listOf(FarmSeason.from(season)), id,
                    onBack = { opened = null }, today = LocalDate.of(2027, 1, 4))
            }
        } }
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-harvest-summary").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("farm-season-harvest-summary").performScrollTo().performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-harvest-hero").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(seasonA, opened)
        // The hero reads as one block to TalkBack, so its parts are checked in the unmerged tree.
        rule.onNodeWithTag("farm-harvest-total", useUnmergedTree = true).assertTextEquals("46,9 kg")
        rule.onNodeWithText("3 greenhouse · 2 sudah panen · stok belum terjual 8,4 kg", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("farm-harvest-bars").performScrollTo()
        rule.onNode(hasContentDescription("GH2 28,5 kg", substring = true)).assertExists()
        rule.onNodeWithTag("farm-harvest-gh-${ghIds[1]}").performScrollTo()
        rule.onNode(hasText("Layak 14,2 kg · Cacat 1,4 kg") and hasAnyAncestor(hasTestTag("farm-harvest-gh-${ghIds[1]}")), useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("farm-harvest-gh-${ghIds[2]}").performScrollTo()
        rule.onNode(hasText("Belum ada panen") and hasAnyAncestor(hasTestTag("farm-harvest-gh-${ghIds[2]}")), useUnmergedTree = true).assertExists()
        shot("farm-harvest-summary.png")
        rule.onNodeWithTag("farm-harvest-back").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-hero").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun historySeasonChipsPickAFarmSeason() {
        val seasons = listOf(FarmSeason.from(seasonJson(seasonA, "Musim Akhir 2026", "2026-10-20", listOf(0, 1))),
            FarmSeason.from(seasonJson(seasonB, "Uji varietas GH4", "2026-12-28", listOf(3))))
        var picked by androidx.compose.runtime.mutableStateOf<String?>(null)
        val calls = mutableListOf<String?>()
        rule.setContent { InofarmTheme {
            com.inofarm.jogja.feature.history.HistorySeasonChips(seasons, picked) { calls += it; picked = it }
        } }
        rule.onNodeWithTag("history-season-all").assertIsSelected().assertTextEquals("Semua musim")
        val left = { tag: String -> rule.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.x }
        // Newest start first, after Semua musim.
        assertTrue(left("history-season-$seasonB") < left("history-season-$seasonA"))
        rule.onNodeWithTag("history-season-$seasonA").performScrollTo().performClick()
        rule.onNodeWithTag("history-season-$seasonA").assertIsSelected()
        rule.onNodeWithTag("history-season-all").performScrollTo().performClick()
        assertEquals(listOf(seasonA, null), calls)
    }

    @Test fun masukkanWithTwoRunningSeasonsAsksWhichSeasonFirst() {
        val a = seasonJson(seasonA, "Musim Akhir 2026", "2026-10-20", listOf(0, 1))
        val b = seasonJson(seasonB, "Uji varietas GH4", "2026-12-28", listOf(3))
        val api = PageApi(b)
        val seasons = listOf(FarmSeason.from(a), FarmSeason.from(b))
        var changed = 0
        var dismissed = false
        rule.setContent { InofarmTheme {
            com.inofarm.jogja.feature.farmseason.AddToSeasonFlow(session, vault.generation, repository(api), ghIds[4], seasons,
                (0..4).map(::ghRow), onDismiss = { dismissed = true }, onChanged = { changed++ })
        } }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("farm-season-pick-$seasonB").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Masukkan ke musim mana?").assertExists()
        rule.onNodeWithTag("farm-season-pick-$seasonA").assertExists()
        rule.onNodeWithTag("farm-season-add-sheet").assertDoesNotExist()
        screen("farm-season-masukkan-pick.png")
        rule.onNodeWithTag("farm-season-pick-$seasonB").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("farm-season-add-sheet").fetchSemanticsNodes().isNotEmpty() }
        // The greenhouse whose Masukkan was tapped is already ticked.
        rule.onNodeWithTag("farm-season-gh-${ghIds[4]}").assertIsOn()
        rule.onNodeWithTag("farm-season-gh-${ghIds[2]}").assertIsOff()
        rule.onNodeWithTag("farm-season-add-save").performClick()
        rule.waitUntil(10_000) { dismissed }
        val sent = api.posts.single()
        assertEquals("add_members", sent.getString("action")); assertEquals(seasonB, sent.getString("entity_id"))
        assertEquals(listOf(ghIds[4]), sent.getJSONObject("payload").getJSONArray("greenhouse_ids").let { ids -> (0 until ids.length()).map(ids::getString) })
        assertEquals(1, changed)
    }

    @Test fun mulaiSemaiFromThePageShowsTheVarietyAfterTheWizard() {
        val api = PageApi(pageSeason(true, openMembers()))
        page(api)
        rule.onNode(hasText("Mulai semai") and hasAnyAncestor(hasTestTag("farm-season-page-member-${ghIds[2]}")), useUnmergedTree = true)
            .performScrollTo().performClick()
        assertEquals(ghIds[2], startedPlanting)
        // The wizard sowed GH3 on the server and FinanceRoot raised the revision when it closed.
        api.season = pageSeason(true, listOf(openMembers()[0], openMembers()[1], member(2, "2026-12-02", "0.000000", "Melon Sky")))
        pageRevision++
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Melon Sky").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("Mulai semai").assertCountEquals(0)
    }

    @Test fun closeDialogListsWarningsAndStillCloses() {
        val check = JSONObject()
            .put("unfinished_greenhouses", JSONArray().put(JSONObject().put("greenhouse_id", ghIds[0]).put("name", "GH1").put("open_groups", 2)))
            .put("unsold", JSONArray().put(JSONObject().put("greenhouse_id", ghIds[1]).put("name", "GH2").put("saleable_kg", "12.400000")))
            .put("running_periods", JSONArray().put(JSONObject().put("greenhouse_id", ghIds[0]).put("name", "GH1"))
                .put(JSONObject().put("greenhouse_id", ghIds[1]).put("name", "GH2")))
        val api = PageApi(pageSeason(true, openMembers()), check)
        page(api)
        rule.onNodeWithTag("farm-season-page").assertExists()
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Layak 43,1 kg").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("46,9 kg").assertExists()
        rule.onNodeWithText("Terjual Rp2.430.000").assertExists()
        rule.onNodeWithText("Greenhouse · 3").assertExists()
        rule.onNodeWithText("Mulai semai").assertExists()
        rule.onNodeWithTag("farm-season-edit-open").assertExists()
        screen("farm-season-page-open.png")
        rule.onNodeWithTag("farm-season-close").performScrollTo()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-close-preview").fetchSemanticsNodes().isNotEmpty() }
        screen("farm-season-page-open-end.png")
        rule.onNodeWithTag("farm-season-close").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-close-sheet").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Tutup Musim Akhir 2026?").assertExists()
        rule.onNodeWithText("GH1 · 2 kelompok").assertExists()
        rule.onNodeWithText("GH2 · 12,4 kg").assertExists()
        rule.onNodeWithText("Periode berjalan GH1 dan GH2 akan diakhiri", substring = true).assertExists()
        screen("farm-season-close-dialog.png")
        rule.onNodeWithTag("farm-season-close-notes").performTextReplacement("Sisa buah dibagikan ke pekerja")
        rule.onNodeWithTag("farm-season-close-confirm").performClick()
        // The warnings do not block: the season closes and the page turns into the closed view (slow first frame on swiftshader).
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-reopen").fetchSemanticsNodes().isNotEmpty() }
        val close = api.posts.single()
        assertEquals("close", close.getString("action")); assertEquals(3, close.getInt("base_version"))
        assertEquals("Sisa buah dibagikan ke pekerja", close.getJSONObject("payload").getString("notes"))
        rule.onNodeWithTag("farm-season-close-sheet").assertDoesNotExist()
        rule.onNodeWithTag("farm-season-edit-open").assertDoesNotExist()
    }

    @Test fun closedSeasonShowsReopenAndArchive() {
        val archives = JSONArray().put(JSONObject().put("id", archiveId).put("closed_version", 4).put("closed_at", "2026-10-15T09:05:00Z")
            .put("closed_by_name", "Pengelola").put("snapshot_hash", "a".repeat(64)))
        val api = PageApi(pageSeason(false, listOf(member(0, "2026-06-10", "17.500000"), member(1, "2026-06-12", "20.300000"), member(3, "2026-06-15", "14.200000")),
            "2880000.00", "Musim Pertengahan 2026"), archives = archives)
        page(api)
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-archive-$archiveId").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Selesai · 15 Okt 2026").assertExists()
        rule.onNodeWithTag("farm-season-closed-note").assertExists()
        rule.onNodeWithText("Terjual Rp2.880.000 · 3 greenhouse · mulai 10 Jun 2026").assertExists()
        rule.onNodeWithText("15 Okt 2026, 16.05 WIB").assertExists()
        rule.onNodeWithText("Ditutup oleh Pengelola").assertExists()
        rule.onNodeWithTag("farm-season-edit-open").assertDoesNotExist()
        // A closed season offers no Keluarkan menu, and a sown greenhouse is never offered Mulai semai.
        rule.onAllNodesWithContentDescription("Pilihan untuk", substring = true).assertCountEquals(0)
        rule.onAllNodesWithText("Mulai semai").assertCountEquals(0)
        rule.onNodeWithTag("farm-season-close").assertDoesNotExist()
        rule.onNodeWithTag("farm-season-add").assertDoesNotExist()
        screen("farm-season-page-closed.png", settle = 6000)
        rule.onNodeWithTag("farm-season-archive-$archiveId").performScrollTo().performClick()
        assertEquals(archiveId, openedArchive)
        rule.onNodeWithTag("farm-season-reopen").performScrollTo()
        screen("farm-season-page-closed-end.png")
        rule.onNodeWithTag("farm-season-reopen").performClick()
        rule.onNodeWithTag("farm-season-reopen-dialog").assertExists()
        rule.onNodeWithTag("farm-season-reopen-reason").performTextReplacement("Koreksi panen GH2")
        screen("farm-season-reopen-dialog.png")
        rule.onNodeWithTag("farm-season-reopen-confirm").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-close").fetchSemanticsNodes().isNotEmpty() }
        val reopen = api.posts.single()
        assertEquals("reopen", reopen.getString("action")); assertEquals("Koreksi panen GH2", reopen.getJSONObject("payload").getString("reason"))
        rule.onNodeWithTag("farm-season-reopen-dialog").assertDoesNotExist()
    }

    @Test fun removeMemberWithRecordsShowsServerReason() {
        val api = PageApi(pageSeason(true, openMembers()),
            failPost = FinanceApiFailure(422, JSONObject().put("code", "member_has_records").put("message", "raw")))
        page(api)
        // Keluarkan moved from the Ubah sheet to each greenhouse row's own menu (owner, 2 Dec 2026).
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("farm-season-member-menu-${ghIds[2]}").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Pilihan untuk GH3").assertExists()
        rule.onNodeWithTag("farm-season-edit-open").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-edit-sheet").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Greenhouse belum semai").assertDoesNotExist()
        rule.onNodeWithTag("farm-season-remove-${ghIds[2]}").assertDoesNotExist()
        rule.onNodeWithTag("farm-season-edit-cancel").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-edit-sheet").fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithTag("farm-season-member-menu-${ghIds[2]}").performScrollTo().performClick()
        rule.onNodeWithTag("farm-season-remove-${ghIds[2]}").performClick()
        rule.onNodeWithText("Keluarkan GH3 dari Musim Akhir 2026?").assertExists()
        rule.onNodeWithTag("farm-season-remove-confirm").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Greenhouse ini sudah punya catatan di musim ini, jadi tidak bisa dikeluarkan.").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("farm-season-remove-dialog").assertExists()
        val sent = api.posts.single()
        assertEquals("remove_member", sent.getString("action")); assertEquals(3, sent.getInt("base_version"))
        screen("farm-season-remove-refused.png")
        // Offline: the same dialog says the change needs a connection.
        api.failPost = IOException("offline")
        rule.onNodeWithTag("farm-season-remove-confirm").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Butuh koneksi internet untuk menyimpan musim.").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("farm-season-remove-cancel").performClick()
        rule.onNodeWithTag("farm-season-remove-dialog").assertDoesNotExist()
        rule.onNodeWithTag("farm-season-edit-sheet").assertDoesNotExist()
    }

    @Test fun seasonPageAtFontScaleTwo() {
        val long = "Musim panjang uji tampilan font besar di greenhouse Inofarm Jogja dengan nama yang sengaja dibuat panjang"
        page(PageApi(pageSeason(true, openMembers(), name = long)), fontScale = 2f)
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Layak 43,1 kg").fetchSemanticsNodes().isNotEmpty() }
        screen("farm-season-page-font2.png")
        rule.onNodeWithTag("farm-season-page-member-${ghIds[2]}").performScrollTo()
        rule.onNodeWithText("Mulai semai").assertIsDisplayed()
        screen("farm-season-page-font2-mid.png")
        rule.onNodeWithTag("farm-season-close").performScrollTo().assertIsDisplayed()
        screen("farm-season-page-font2-end.png")
    }

    private fun archiveJson() = JSONObject().put("id", archiveId).put("farm_season_id", seasonA).put("closed_version", 4)
        .put("closed_at", "2026-10-15T09:05:00Z").put("snapshot_hash", "b".repeat(64)).put("snapshot", JSONObject()
            .put("farm_season", JSONObject().put("id", seasonA).put("name", "Musim Pertengahan 2026").put("start_date", "2026-06-10")
                .put("closed_at", "2026-10-15T09:05:00Z").put("closed_by_name", "Pengelola").put("notes", JSONObject.NULL))
            .put("greenhouses", JSONArray(listOf(
                JSONObject().put("id", ghIds[0]).put("name", "GH1").put("groups", JSONArray().put(JSONObject().put("variety_name", "Golden").put("sowing_date", "2026-06-10").put("population", 200))),
                JSONObject().put("id", ghIds[1]).put("name", "GH2").put("groups", JSONArray()
                    .put(JSONObject().put("variety_name", "Golden").put("sowing_date", "2026-06-12").put("population", 100))
                    .put(JSONObject().put("variety_name", "Inthanon").put("sowing_date", "2026-06-12").put("population", 100))))))
            .put("harvest", JSONObject().put("totals", JSONObject().put("saleable_kg", "35.800000").put("defective_kg", "2.000000").put("unknown_kg", "0.500000").put("fruit_count", JSONObject.NULL))
                .put("greenhouses", JSONArray(listOf(
                    JSONObject().put("greenhouse_id", ghIds[0]).put("name", "GH1").put("sowing_dates", JSONArray()).put("status", "open")
                        .put("saleable_kg", "16.500000").put("defective_kg", "1.000000").put("unsold_saleable_kg", "0.000000").put("varieties", JSONArray()),
                    JSONObject().put("greenhouse_id", ghIds[1]).put("name", "GH2").put("sowing_dates", JSONArray()).put("status", "open")
                        .put("saleable_kg", "19.300000").put("defective_kg", "1.000000").put("unsold_saleable_kg", "1.200000").put("varieties", JSONArray())))))
            .put("finance", JSONObject().put("farm_season_id", seasonA).put("name", "Musim Pertengahan 2026")
                .put("date_range", JSONObject().put("from", "2026-06-10").put("until", "2026-10-15").put("running", false))
                .put("cost_sheet", JSONObject().put("id", "1").put("version", 1).put("lines", JSONArray())
                    .put("per_greenhouse", JSONObject().put("fc", "3000000.00").put("vc", "5000000.00").put("tc", "8000000.00"))
                    .put("farm", JSONObject().put("fc", "6000000.00").put("vc", "10000000.00").put("tc", "16000000.00")))
                .put("sales", JSONObject().put("amount", "2130000.00").put("kg", "34.600000").put("count", 5).put("by_type", JSONObject()))
                .put("by_greenhouse", JSONArray(listOf(
                    JSONObject().put("greenhouse_id", ghIds[0]).put("name", "GH1").put("active", true).put("amount", "980000.00").put("kg", "16.000000").put("count", 2),
                    JSONObject().put("greenhouse_id", ghIds[1]).put("name", "GH2").put("active", true).put("amount", "1150000.00").put("kg", "18.600000").put("count", 3))))
                .put("weekly", JSONArray()))
            .put("sales", JSONArray())
            .put("activities", JSONArray(listOf(
                JSONObject().put("greenhouse_id", ghIds[0]).put("type", "measurement").put("count", 50),
                JSONObject().put("greenhouse_id", ghIds[1]).put("type", "measurement").put("count", 46),
                JSONObject().put("greenhouse_id", ghIds[0]).put("type", "spray").put("count", 21))))
            .put("warnings", JSONObject().put("unfinished_greenhouses", JSONArray())
                .put("unsold", JSONArray().put(JSONObject().put("greenhouse_id", ghIds[1]).put("name", "GH2").put("saleable_kg", "1.200000")))
                .put("running_periods", JSONArray()))
            .put("close_notes", "dibagikan ke pekerja"))

    @Test fun archiveScreenReadsSnapshotOnly() {
        val api = PageApi(pageSeason(false, emptyList()), archive = archiveJson())
        val repository = repository(api)
        rule.setContent { InofarmTheme {
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                FarmSeasonArchiveScreen(session, vault.generation, repository, archiveId, {})
            }
        } }
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-archive-harvest").fetchSemanticsNodes().isNotEmpty() }
        // The copy number comes before the date so the one-line shell bar keeps it; no copy_number in the archive reads as the first.
        rule.onNodeWithText("Musim Pertengahan 2026 · Salinan ke-1 · 15 Okt 2026, 16.05 WIB").assertExists()
        rule.onNodeWithText("GH2 · Golden, Inthanon").assertExists()
        rule.onNodeWithText("20,3 kg").assertExists()
        rule.onNodeWithText("Total · Layak 35,8 · Cacat 2,0").assertExists()
        // Kg without a known quality gets its own line, so the rows add up to the total.
        rule.onNodeWithText("Kualitas tidak tercatat").assertExists()
        rule.onNodeWithText("0,5 kg").assertExists()
        rule.onNodeWithText("38,3 kg").assertExists()
        rule.onNodeWithText("Rp980.000").assertExists()
        rule.onNodeWithText("Total · 34,6 kg · 5 transaksi").assertExists()
        rule.onNodeWithText("Rp2.130.000").assertExists()
        rule.onNodeWithText("TC musim · 2 greenhouse").assertExists()
        rule.onNodeWithText("Rp16.000.000").assertExists()
        rule.onNodeWithText("96").assertExists()
        rule.onNodeWithText("Penyemprotan").assertExists()
        rule.onNodeWithText("GH2 · 1,2 kg buah belum terjual").assertExists()
        rule.onNodeWithText("Catatan: dibagikan ke pekerja").assertExists()
        screen("farm-season-archive.png")
        rule.onNodeWithTag("farm-season-archive-download").performScrollTo().assertIsDisplayed()
        screen("farm-season-archive-end.png")
        // Nothing live: the only request is the archive itself.
        assertEquals(listOf("GET farm-season-archives/$archiveId"), api.calls.toList())
    }

    @Test fun archiveOpensItsSeasonPageAndNamesUnsoldCacat() {
        // QA 10 Dec 2026: P0-1, the closed season's page is reached from its copy; P2-3, a new copy names unsold Cacat.
        val archive = archiveJson()
        archive.getJSONObject("snapshot").getJSONObject("warnings").put("unsold", JSONArray().put(JSONObject().put("greenhouse_id", ghIds[1])
            .put("name", "GH2").put("saleable_kg", "1.200000").put("defective_kg", "0.800000")))
        val repository = repository(PageApi(pageSeason(false, emptyList()), archive = archive))
        var opened: String? = null
        rule.setContent { InofarmTheme {
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                FarmSeasonArchiveScreen(session, vault.generation, repository, archiveId, {}, onOpenSeason = { opened = it })
            }
        } }
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-archive-open-season").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Buka halaman musim").assertIsDisplayed()
        screen("farm-season-archive-open-season.png")
        rule.onNodeWithText("GH2 · 2 kg (Layak 1,2 kg, Cacat 0,8 kg) buah belum terjual").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Buka halaman musim").performScrollTo().performClick()
        assertEquals(seasonA, opened)
    }

    @Test fun archiveWithoutSeasonCallbackHasNoSeasonRow() {
        val repository = repository(PageApi(pageSeason(false, emptyList()), archive = archiveJson()))
        rule.setContent { InofarmTheme { FarmSeasonArchiveScreen(session, vault.generation, repository, archiveId, {}) } }
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-archive-harvest").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithTag("farm-season-archive-open-season").assertCountEquals(0)
    }

    // Fix round 1: write-flow risks, the shell bar at font 2,0 and the archive download.
    private fun seasonReads(api: PageApi) = api.calls.count { it == "GET farm-seasons/$seasonA" }

    @Test fun versionConflictClosesSheetAndReloads() {
        val api = PageApi(pageSeason(true, openMembers()),
            failPost = FinanceApiFailure(409, JSONObject().put("code", "version_conflict").put("message", "raw")))
        page(api)
        val before = seasonReads(api)
        rule.onNodeWithTag("farm-season-edit-open").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-edit-sheet").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("farm-season-edit-name").performTextReplacement("Musim Akhir 2026 B")
        rule.onNodeWithTag("farm-season-edit-save").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-notice").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Musim ini baru diubah dari HP lain. Muat ulang lalu coba lagi.").assertExists()
        rule.onNodeWithTag("farm-season-edit-sheet").assertDoesNotExist()
        rule.waitUntil(15_000) { seasonReads(api) > before }
    }

    @Test fun editSendsUpdateWithBaseVersion() {
        val api = PageApi(pageSeason(true, openMembers()))
        page(api)
        rule.onNodeWithTag("farm-season-edit-open").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-edit-sheet").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("farm-season-edit-name").performTextReplacement("Musim Akhir 2026 B")
        // Back with a changed name asks first; "Lanjut mengisi" keeps the sheet and the text. The first Back may only
        // close the keyboard the text field opened.
        androidx.test.espresso.Espresso.pressBack()
        rule.waitForIdle()
        if (rule.onAllNodesWithText("Buang isian ini?").fetchSemanticsNodes().isEmpty()) androidx.test.espresso.Espresso.pressBack()
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Buang isian ini?").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("entry-discard-keep").performClick()
        rule.onNodeWithTag("farm-season-edit-save").assertIsDisplayed()
        rule.onNodeWithTag("farm-season-edit-save").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-edit-sheet").fetchSemanticsNodes().isEmpty() }
        val sent = api.posts.single()
        assertEquals("update", sent.getString("action")); assertEquals(3, sent.getInt("base_version"))
        assertEquals("Musim Akhir 2026 B", sent.getJSONObject("payload").getString("name"))
        assertEquals("2026-10-20", sent.getJSONObject("payload").getString("start_date"))
        rule.onNodeWithText("Musim Akhir 2026 B").assertExists()
    }

    @Test fun busyWriteLocksSheetsUntilServerAnswers() {
        val api = PageApi(pageSeason(true, openMembers()))
        page(api)
        // Tambah greenhouse: the request waits; Batal is off and Back does not close the sheet.
        api.gate = CompletableDeferred()
        rule.onNodeWithTag("farm-season-add").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-add-sheet").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("farm-season-gh-${ghIds[3]}").performClick()
        rule.onNodeWithTag("farm-season-add-save").performClick()
        rule.waitUntil(15_000) { api.posts.size == 1 }
        rule.onNodeWithTag("farm-season-add-cancel").assertIsNotEnabled()
        rule.onNodeWithTag("farm-season-add-save").assertIsNotEnabled()
        androidx.test.espresso.Espresso.pressBack()
        rule.waitForIdle()
        rule.onNodeWithTag("farm-season-add-sheet").assertExists()
        rule.onNodeWithTag("farm-season-add-save").assertIsDisplayed()
        api.gate!!.complete(Unit)
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-add-sheet").fetchSemanticsNodes().isEmpty() }
        val add = api.posts.single()
        assertEquals("add_members", add.getString("action")); assertEquals(3, add.getInt("base_version"))
        assertEquals(ghIds[3], add.getJSONObject("payload").getJSONArray("greenhouse_ids").getString(0))
        assertEquals(1, add.getJSONObject("payload").getJSONArray("greenhouse_ids").length())
        // Tutup musim: the same lock on the close sheet.
        api.gate = CompletableDeferred()
        rule.onNodeWithTag("farm-season-close").performScrollTo().performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-close-sheet").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("farm-season-close-confirm").performClick()
        rule.waitUntil(15_000) { api.posts.size == 2 }
        rule.onNodeWithTag("farm-season-close-cancel").assertIsNotEnabled()
        rule.onNodeWithTag("farm-season-close-confirm").assertIsNotEnabled()
        rule.onNodeWithText("Menutup…").assertExists()
        androidx.test.espresso.Espresso.pressBack()
        rule.waitForIdle()
        rule.onNodeWithTag("farm-season-close-sheet").assertExists()
        rule.onNodeWithTag("farm-season-close-confirm").assertIsDisplayed()
        screen("farm-season-close-busy.png")
        api.gate!!.complete(Unit)
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-reopen").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("close", api.posts[1].getString("action")); assertEquals(4, api.posts[1].getInt("base_version"))
    }

    @Test fun shellBarAtFontScaleTwo() {
        val long = "Musim panjang uji tampilan font besar di greenhouse Inofarm Jogja dengan nama yang sengaja dibuat panjang"
        val api = PageApi(pageSeason(true, openMembers(), name = long))
        val repository = repository(api)
        val bars = ShellBars()
        rule.setContent { InofarmTheme {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalShellBars provides bars, LocalDensity provides Density(density.density, 2f)) {
                Column(Modifier.requiredWidth(360.dp).fillMaxHeight().background(MaterialTheme.colorScheme.background)) {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        FinanceToolbar(session, syncing = false, writing = false, sessionExpired = false, onSync = {}, onLogout = {}, onAdmin = {}, bar = bars.top)
                    }
                    FarmSeasonPage(session, vault.generation, repository, seasonA, (0..4).map(::ghRow), {}, {}, {}, {}, {}, {})
                }
            }
        } }
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-hero").fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Berjalan · mulai 20 Okt 2026").fetchSemanticsNodes().isNotEmpty() }
        // In the shell the page draws no header of its own: one back arrow, one edit icon.
        rule.onAllNodesWithTag("farm-season-page-back").assertCountEquals(1)
        rule.onNodeWithTag("farm-season-edit-open").assertIsDisplayed()
        screen("farm-season-page-shell-font2.png", settle = 3000)
        rule.onNodeWithTag("farm-season-edit-open").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-edit-sheet").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun archiveDownloadReportsFailureAndSavesFile() {
        val api = PageApi(pageSeason(false, emptyList()), archive = archiveJson())
        val repository = repository(api)
        val resolver = context.contentResolver
        val target = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, android.content.ContentValues().apply {
            put(android.provider.MediaStore.Downloads.DISPLAY_NAME, "finance-test-arsip-${UUID.randomUUID()}.xlsx")
            put(android.provider.MediaStore.Downloads.MIME_TYPE, com.inofarm.jogja.core.network.SeasonExportTransport.MIME)
        })!!
        // The picker answers with a document at once, as if the manager chose where to save.
        val registry = object : androidx.activity.result.ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: androidx.activity.result.contract.ActivityResultContract<I, O>, input: I,
                                         options: androidx.core.app.ActivityOptionsCompat?) { dispatchResult(requestCode, target) }
        }
        val owner = object : androidx.activity.result.ActivityResultRegistryOwner {
            override val activityResultRegistry: androidx.activity.result.ActivityResultRegistry get() = registry
        }
        try {
            rule.setContent { InofarmTheme {
                CompositionLocalProvider(androidx.activity.compose.LocalActivityResultRegistryOwner provides owner) {
                    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        FarmSeasonArchiveScreen(session, vault.generation, repository, archiveId, {})
                    }
                }
            } }
            rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-archive-download").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("farm-season-archive-download").performScrollTo().performClick()
            rule.waitUntil(15_000) { rule.onAllNodesWithText("Excel belum bisa diunduh.", substring = true).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("Excel belum bisa diunduh. Server sedang sibuk.").assertExists()
            val bytes = byteArrayOf(80, 75, 3, 4, 1, 2, 3)
            api.export = { ExportFile(bytes, "inofarm-arsip-musim-pertengahan-2026.xlsx") }
            rule.onNodeWithTag("farm-season-archive-download").performScrollTo().performClick()
            rule.waitUntil(15_000) { rule.onAllNodesWithTag("farm-season-archive-result").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("Excel tersimpan: inofarm-arsip-musim-pertengahan-2026.xlsx").assertExists()
            assertArrayEquals(bytes, resolver.openInputStream(target)!!.use { it.readBytes() })
            screen("farm-season-archive-saved.png")
        } finally {
            resolver.delete(target, null, null)
        }
    }

    // Mulai semai di dalam musim (Task 7): the wizard against one fixture server for admin and farm-season writes.
    private val ghSeason = "50000000-0000-4000-8000-00000000000a"

    private inner class WizardApi(val running: List<JSONObject>, val listGate: CompletableDeferred<Unit>? = null) : FinanceApi {
        val posts = java.util.Collections.synchronizedList(mutableListOf<Pair<String, JSONObject>>())
        override fun validateBase(base: String) = base
        override suspend fun request(base: String, token: String?, path: String, method: String, body: JSONObject?, query: Map<String, String>): JSONObject {
            if (path == "sync/status") return JSONObject().put("sync_epoch", epoch)
            if (method == "GET" && path == "farm-seasons") { listGate?.await(); return JSONObject().put("data", JSONArray(running)) }
            if (method == "GET" && path == "greenhouses") return JSONObject().put("data", JSONArray(listOf(ghRow(3).put("version", 2)) +
                posts.filter { it.first == "greenhouses" }.map { JSONObject().put("id", it.second.getString("entity_id")).put("name", "GH6").put("version", 1) }))
                .put("next_cursor", JSONObject.NULL)
            check(method == "POST") { "Tidak diharapkan: $method $path" }
            posts += path to JSONObject(body.toString())
            if (path.startsWith("farm-seasons/") && path.endsWith("/members")) {
                val joined = running.first { path == "farm-seasons/${it.getString("id")}/members" }
                val members = joined.getJSONArray("members")
                return JSONObject().put("data", JSONObject(joined.toString()).put("version", joined.getInt("version") + 1)
                    .put("members", JSONArray(List(members.length()) { members.getJSONObject(it) } + JSONObject().put("season_id", ghSeason)
                        .put("greenhouse_id", body!!.getJSONObject("payload").getJSONArray("greenhouse_ids").getString(0)).put("greenhouse_name", "GH4").put("greenhouse_active", true).put("status", "open")
                        .put("groups", JSONArray()).put("harvested_kg", "0.000000"))))
            }
            return JSONObject().put("operation_id", body!!.getString("operation_id")).put("entity_id", body.getString("entity_id"))
                .put("data", body.getJSONObject("payload").put("id", body.getString("entity_id")).put("version", 1))
        }
    }

    private fun wizard(api: WizardApi, plantIn: com.inofarm.jogja.feature.admin.PlantIn?, onCreateSeason: ((String) -> Unit)? = null) {
        val admin = com.inofarm.jogja.feature.admin.AdminRepository(context, vault, store, api, FixtureCipher(), "$name-admin")
        rule.setContent { InofarmTheme {
            com.inofarm.jogja.feature.admin.GreenhouseWizardHost(session, admin, {}, {}, {}, {}, plantIn, repository(api), onCreateSeason)
        } }
    }


    private fun fillPlanting(variety: String = "Golden", population: String = "250") {
        rule.onNodeWithTag("wizard-variety-0").performScrollTo().performTextReplacement(variety)
        rule.onNodeWithTag("wizard-population-0").performScrollTo().performTextReplacement(population)
        rule.onNodeWithTag("wizard-next").performClick()
    }

    @Test fun plantInWithMembershipDoesNotPostSeasons() {
        val api = WizardApi(emptyList())
        wizard(api, com.inofarm.jogja.feature.admin.PlantIn(ghIds[3], "GH4", ghSeason, "Uji varietas GH4", "2026-12-28"))
        rule.onNodeWithText("Uji varietas GH4").assertExists()
        rule.onNodeWithText("Mulai 28 Des 2026 · GH4 ikut musim ini").assertExists()
        rule.onNodeWithText("Nama musim").assertDoesNotExist()
        rule.onNodeWithText("Tanggal mulai musim").assertDoesNotExist()
        screen("t7-mulai-semai-in-season.png", 6000)
        fillPlanting()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("wizard-open").fetchSemanticsNodes().isNotEmpty() }
        val paths = api.posts.map { it.first }
        assertEquals(listOf("varieties", "planting-groups", "greenhouses/${ghIds[3]}/running-period"), paths)
        assertTrue(paths.none { it == "seasons" || it.startsWith("farm-seasons") })
        assertEquals(ghSeason, api.posts[1].second.getJSONObject("payload").getString("season_id"))
    }

    @Test fun plantInOutsideSeasonAsksToJoinOrCreate() {
        val running = seasonJson(seasonA, "Musim Akhir 2026", "2026-10-20", listOf(0, 1))
        val api = WizardApi(listOf(running))
        var create: String? = null
        wizard(api, com.inofarm.jogja.feature.admin.PlantIn(ghIds[3], "GH4"), onCreateSeason = { create = it })
        rule.onNodeWithText("Greenhouse ini belum masuk musim").assertExists()
        rule.onNodeWithText("Masukkan ke musim berjalan atau buat musim baru.").assertExists()
        // The season list has answered once its outline is gone; the emulator's first frames can take seconds.
        rule.waitUntil(30_000) { rule.onAllNodesWithTag("wizard-seasons-loading").fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText("Daftar musim belum terbaca. Coba lagi").assertDoesNotExist()
        rule.onNodeWithTag("wizard-join-season").assertExists()
        rule.onNodeWithTag("wizard-next").assertDoesNotExist()
        rule.onNodeWithTag("wizard-variety-0").assertDoesNotExist()
        screen("t7-mulai-semai-belum-masuk-musim.png", 6000)
        rule.onNodeWithTag("wizard-create-season").performClick()
        assertEquals(ghIds[3], create)
        rule.onNodeWithTag("wizard-join-season").performClick()
        rule.onNodeWithTag("wizard-season-option-$seasonA").assertExists()
        rule.onNodeWithText("Nanti saja").assertDoesNotExist()
        fillPlanting()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("wizard-open").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf("farm-seasons/$seasonA/members", "varieties", "planting-groups", "greenhouses/${ghIds[3]}/running-period"), api.posts.map { it.first })
        val join = api.posts[0].second
        assertEquals("add_members", join.getString("action")); assertEquals(1, join.getInt("base_version"))
        assertEquals(ghIds[3], join.getJSONObject("payload").getJSONArray("greenhouse_ids").getString(0))
        assertEquals(ghSeason, api.posts[2].second.getJSONObject("payload").getString("season_id"))
    }

    @Test fun plantInOutsideSeasonWithoutRunningSeasonOnlyOffersCreate() {
        wizard(WizardApi(emptyList()), com.inofarm.jogja.feature.admin.PlantIn(ghIds[3], "GH4"), onCreateSeason = {})
        rule.onNodeWithTag("wizard-create-season").assertExists()
        // The list has answered once its outline is gone.
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("wizard-seasons-loading").fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithTag("wizard-join-season").assertDoesNotExist()
    }

    @Test fun newGreenhouseChoosesRunningSeasonOrLater() {
        val api = WizardApi(listOf(seasonJson(seasonA, "Musim Akhir 2026", "2026-10-20", listOf(0)), pertengahan(1)))
        wizard(api, null)
        rule.onNodeWithTag("wizard-name").performTextReplacement("GH6")
        rule.onNodeWithTag("wizard-next").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("wizard-season-option-$seasonA").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("wizard-season-option-$otherSeason").assertExists()
        rule.onNodeWithTag("wizard-season-option-later").assertExists()
        rule.onNodeWithTag("wizard-variety-0").assertExists()
        screen("t7-wizard-semai-pilih-musim.png", 6000)
        rule.onNodeWithTag("wizard-season-option-later").performClick()
        rule.onNodeWithTag("wizard-variety-0").assertDoesNotExist()
        rule.onNodeWithTag("wizard-next").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("wizard-open").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf("greenhouses"), api.posts.map { it.first })
    }

    // Fix round 1: Simpan while the season list is still loading never finishes the wizard or drops typed fields.
    @Test fun savingWhileSeasonsLoadKeepsThePlanting() {
        val gate = CompletableDeferred<Unit>()
        val api = WizardApi(listOf(seasonJson(seasonA, "Musim Akhir 2026", "2026-10-20", listOf(0))), gate)
        wizard(api, null)
        rule.onNodeWithTag("wizard-name").performTextReplacement("GH6")
        rule.onNodeWithTag("wizard-next").performClick()
        rule.waitUntil(15_000) { api.posts.any { it.first == "greenhouses" } && rule.onAllNodesWithTag("wizard-variety-0").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("wizard-variety-0").performScrollTo().performTextReplacement("Golden")
        rule.onNodeWithTag("wizard-population-0").performScrollTo().performTextReplacement("250")
        rule.onNodeWithTag("wizard-next").assertIsNotEnabled().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("wizard-open").assertDoesNotExist()
        rule.onNodeWithTag("wizard-variety-0").assertTextContains("Golden")
        assertEquals(listOf("greenhouses"), api.posts.map { it.first })
        gate.complete(Unit)
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("wizard-season-option-$seasonA").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("wizard-variety-0").assertTextContains("Golden")
        rule.onNodeWithTag("wizard-next").assertIsEnabled().performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("wizard-open").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf("greenhouses", "farm-seasons/$seasonA/members", "varieties", "planting-groups"),
            api.posts.map { it.first }.filterNot { it.endsWith("/running-period") })
    }

    /**
     * Evidence only: the card and the season chips at the device's font and width. Run once with the emulator set to
     * font 2.0 and 360 dp (`settings put system font_scale 2.0`, `wm density 480`); the file names carry the scale.
     */
    @Test fun wizardSeasonPartsAtDeviceFontAndWidth() {
        val config = context.resources.configuration
        val suffix = "font${config.fontScale}-${config.screenWidthDp}dp"
        val running = listOf(seasonJson(seasonA, "Musim Akhir 2026 untuk uji varietas melon premium di semua greenhouse", "2026-10-20", listOf(0)), pertengahan(1))
        val api = WizardApi(running)
        var plant by androidx.compose.runtime.mutableStateOf<com.inofarm.jogja.feature.admin.PlantIn?>(com.inofarm.jogja.feature.admin.PlantIn(ghIds[3], "GH4"))
        val admin = com.inofarm.jogja.feature.admin.AdminRepository(context, vault, store, api, FixtureCipher(), "$name-admin")
        rule.setContent { InofarmTheme {
            androidx.compose.runtime.key(plant) {
                com.inofarm.jogja.feature.admin.GreenhouseWizardHost(session, admin, {}, {}, {}, {}, plant, repository(api), {})
            }
        } }
        rule.waitUntil(30_000) { rule.onAllNodesWithTag("wizard-join-season").fetchSemanticsNodes().isNotEmpty() }
        screen("t7-belum-masuk-musim-$suffix.png", 6000)
        rule.runOnIdle { plant = null }
        rule.onNodeWithTag("wizard-name").performTextReplacement("GH6")
        rule.onNodeWithTag("wizard-next").performClick()
        rule.waitUntil(30_000) { rule.onAllNodesWithTag("wizard-season-option-$seasonA").fetchSemanticsNodes().isNotEmpty() }
        screen("t7-wizard-pilih-musim-$suffix.png", 6000)
    }
}
