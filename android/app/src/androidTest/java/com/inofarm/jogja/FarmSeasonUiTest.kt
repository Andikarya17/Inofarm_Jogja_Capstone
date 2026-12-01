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
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** Repository part of Musim kebun: fixture server, no UI and no real database. */
@RunWith(AndroidJUnit4::class)
class FarmSeasonUiTest {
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
}
