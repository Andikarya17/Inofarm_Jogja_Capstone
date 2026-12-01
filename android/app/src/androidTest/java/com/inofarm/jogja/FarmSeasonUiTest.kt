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
        assertEquals("Data server baru dipulihkan. Muat ulang lalu coba lagi.", FarmSeasonErrors.message(FinanceApiFailure(409, JSONObject().put("code", "epoch_mismatch"))))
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
        rule.waitUntil(5_000) { seen?.loading == false }
        assertFalse(seen!!.list!!.fromCache); assertNotNull(seen!!.list!!.savedAt)
        // A server error (not only a lost connection) keeps the list on screen, now labelled as saved data.
        fail = true
        rule.runOnIdle { refresh++ }
        rule.waitUntil(5_000) { seen?.list?.fromCache == true && seen?.loading == false }
        assertEquals(1, seen!!.list!!.seasons.size); assertNotNull(seen!!.list!!.savedAt)
        // A fresh screen shows the device's copy first, then marks it saved when the server still fails.
        rule.runOnIdle { second = 1 }
        rule.waitUntil(5_000) { reopened?.loading == false }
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
        override fun validateBase(base: String) = base
        override suspend fun request(base: String, token: String?, path: String, method: String, body: JSONObject?, query: Map<String, String>): JSONObject {
            if (path == "sync/status") return JSONObject().put("sync_epoch", epoch)
            if (method == "GET" && path == "farm-seasons") return JSONObject().put("data", JSONArray(listed))
            if (method == "GET") return JSONObject().put("data", stored!!(path.substringAfterLast("/")))
            posts += JSONObject(body.toString())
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
        rule.waitUntil(5_000) { saved != null }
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
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("form-problems").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Ada greenhouse yang masih ikut musim lain", substring = true).assertExists()
        rule.onNodeWithTag("farm-season-save").assertExists()
        rule.onNodeWithTag("farm-season-gh-${ghIds[1]}").assertIsNotEnabled().assertIsOff()
        rule.onNodeWithText("Masih ikut Musim Pertengahan 2026. Tutup musim itu dulu atau pilih nanti.").assertExists()
        rule.onNodeWithTag("farm-season-gh-${ghIds[0]}").assertIsOn()
        assertEquals(0, saved)
        shot("farm-season-create-conflict.png")
        // Offline: the same bar says the save needs a connection.
        api.fail = IOException("offline")
        rule.onNodeWithTag("farm-season-save").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Butuh koneksi internet untuk menyimpan musim.", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(2, api.posts.size)
        shot("farm-season-create-offline.png")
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
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Nama musim ini sudah dipakai. Pakai nama lain.").fetchSemanticsNodes().isNotEmpty() }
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
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("farm-season-kept").fetchSemanticsNodes().isNotEmpty() }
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
}
