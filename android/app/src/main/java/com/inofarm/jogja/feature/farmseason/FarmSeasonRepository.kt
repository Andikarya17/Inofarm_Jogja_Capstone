package com.inofarm.jogja.feature.farmseason

import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.design.FarmFormat
import com.inofarm.jogja.core.contracts.WireContract
import com.inofarm.jogja.core.database.LocalFinanceStore
import com.inofarm.jogja.core.network.ExportFile
import com.inofarm.jogja.core.network.FinanceApi
import com.inofarm.jogja.core.network.FinanceApiFailure
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.core.session.FinanceSessionVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import com.inofarm.jogja.feature.admin.DeleteOutcome
import com.inofarm.jogja.feature.admin.deleteOperation
import com.inofarm.jogja.feature.admin.runDelete
import org.json.JSONObject
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

data class FarmSeasonList(val seasons: List<FarmSeason>, val fromCache: Boolean, val savedAt: Long?)

/** What closing would leave behind, as names plus numbers; the manager reads it before confirming. */
data class CloseCheck(
    val unfinished: List<Pair<String, Int>>,
    val unsold: List<UnsoldStock>,
    val runningPeriods: List<String>,
    val unpaidSales: List<UnpaidSale> = emptyList(),
) {
    val canClose: Boolean get() = unpaidSales.isEmpty()

    companion object {
        fun from(data: JSONObject) = CloseCheck(
            unfinished = data.optJSONArray("unfinished_greenhouses").objects().map { it.optString("name") to it.optInt("open_groups") },
            unsold = data.optJSONArray("unsold").objects().map(UnsoldStock::from),
            runningPeriods = data.optJSONArray("running_periods").objects().map { it.optString("name") },
            unpaidSales = data.optJSONArray("unpaid_sales").objects().map { sale ->
                UnpaidSale(sale.getString("sale_id"), sale.optString("customer_name"), sale.getString("paid_at"),
                    BigDecimal(sale.getString("total_amount")), sale.optString("down_payment").takeUnless { sale.isNull("down_payment") }?.let(::BigDecimal))
            },
        )
    }
}

data class UnpaidSale(val saleId: String, val customer: String, val date: String, val total: BigDecimal, val deposit: BigDecimal?)

/**
 * Kg of one greenhouse not sold yet: Layak and Cacat, since Cacat is sold too (QA 10 Dec 2026, P2-3). [defective] is null
 * for a frozen copy from before that, which only counted Layak.
 */
data class UnsoldStock(val name: String, val saleable: BigDecimal, val defective: BigDecimal?) {
    val total: BigDecimal get() = saleable + (defective ?: BigDecimal.ZERO)

    /** "63 kg (Layak 45 kg, Cacat 18 kg)", or "45 kg" for an old copy without Cacat. */
    fun text(): String = unsoldText(saleable, defective)

    companion object {
        fun from(json: JSONObject) = UnsoldStock(json.optString("name"), BigDecimal(json.getString("saleable_kg")),
            json.optString("defective_kg").takeIf { json.has("defective_kg") && !json.isNull("defective_kg") && it.isNotBlank() }?.let(::BigDecimal))
    }
}

/** Unsold kg with its Layak/Cacat parts; only the Layak kg when [defective] is unknown. */
internal fun unsoldText(saleable: BigDecimal, defective: BigDecimal?): String =
    if (defective == null) FarmFormat.kg(saleable.toPlainString())
    else "${FarmFormat.kg((saleable + defective).toPlainString())} (Layak ${FarmFormat.kg(saleable.toPlainString())}, Cacat ${FarmFormat.kg(defective.toPlainString())})"

/** Layak, Cacat and unknown-quality kg of a farm season's active harvests (GET farm-seasons/{id}/harvest-summary totals). */
data class HarvestSplit(val saleable: BigDecimal, val defective: BigDecimal, val unknown: BigDecimal) {
    val total: BigDecimal get() = saleable + defective + unknown
}

data class ArchiveRow(val id: String, val closedVersion: Int, val closedAt: String, val closedByName: String, val snapshotHash: String)

/**
 * Online reads and writes for farm seasons. The list keeps a copy on the device for reading offline; every write
 * needs the server, like other admin writes. A retry of an unchanged payload sends the same `operation_id` and
 * envelope, a changed payload gets a new one, and the kept envelope is dropped on success or on a 4xx answer.
 */
class FarmSeasonRepository(
    private val vault: FinanceSessionVault,
    private val api: FinanceApi,
    private val store: LocalFinanceStore,
) {
    private fun check(session: FinanceSession, ticket: Long) {
        check(vault.matches(ticket, session.scope)) { "Akun yang masuk berubah. Muat ulang musim." }
        require(session.role == UserRole.MANAGER) { "Musim kebun hanya untuk pengelola." }
    }

    /** The device's last copy of the list, or null; read before the network so the Beranda never waits on it. */
    suspend fun cached(session: FinanceSession, ticket: Long): FarmSeasonList? = withContext(Dispatchers.IO) {
        check(session, ticket)
        val saved = runCatching { store.managerHomeCache(session.scope.key, CACHE_SELECTION, CACHE_MONTH) }.getOrNull()
            ?: return@withContext null
        check(session, ticket)
        FarmSeasonList(FarmSeason.list(saved.getJSONArray("data")), true, saved.optLong("saved_at").takeIf { it > 0 })
    }

    suspend fun list(session: FinanceSession, ticket: Long): FarmSeasonList = withContext(Dispatchers.IO) {
        check(session, ticket)
        val key = session.scope.key
        val data = try {
            api.request(session.scope.server, session.token, "farm-seasons").getJSONArray("data")
        } catch (error: IOException) {
            return@withContext cached(session, ticket) ?: throw error
        }
        check(session, ticket)
        val seasons = FarmSeason.list(data)
        // The cache accepts a write only for the epoch and greenhouse scope the store already holds.
        store.epoch(key)?.let { epoch ->
            runCatching {
                store.cacheManagerHome(key, CACHE_SELECTION, CACHE_MONTH,
                    JSONObject().put("data", data).put("saved_at", System.currentTimeMillis()), epoch, store.visibleGreenhouses(key))
            }
        }
        FarmSeasonList(seasons, false, null)
    }

    suspend fun show(session: FinanceSession, ticket: Long, id: String): FarmSeason = withContext(Dispatchers.IO) {
        check(session, ticket)
        FarmSeason.from(api.request(session.scope.server, session.token, "farm-seasons/${uuid(id)}").getJSONObject("data"))
    }

    suspend fun create(session: FinanceSession, ticket: Long, id: String, name: String, start: LocalDate, notes: String?, greenhouseIds: List<String>): FarmSeason =
        write(session, ticket, "farm-seasons", "POST", id, "create", null,
            JSONObject().put("name", name.trim()).put("start_date", start.toString()).put("notes", nullable(notes))
                .put("greenhouse_ids", JSONArray(greenhouseIds)))

    suspend fun update(session: FinanceSession, ticket: Long, season: FarmSeason, name: String, start: LocalDate, notes: String?): FarmSeason =
        write(session, ticket, "farm-seasons/${season.id}", "PATCH", season.id, "update", season.version,
            JSONObject().put("name", name.trim()).put("start_date", start.toString()).put("notes", nullable(notes)))

    suspend fun addMembers(session: FinanceSession, ticket: Long, season: FarmSeason, greenhouseIds: List<String>): FarmSeason =
        write(session, ticket, "farm-seasons/${season.id}/members", "POST", season.id, "add_members", season.version,
            JSONObject().put("greenhouse_ids", JSONArray(greenhouseIds)))

    suspend fun removeMember(session: FinanceSession, ticket: Long, season: FarmSeason, greenhouseId: String): FarmSeason =
        write(session, ticket, "farm-seasons/${season.id}/members/${uuid(greenhouseId)}/remove", "POST", season.id, "remove_member", season.version, JSONObject())

    /** Read only; the season page shows the split when it arrives and its plain total when it does not. */
    suspend fun harvestSummary(session: FinanceSession, ticket: Long, id: String): HarvestSplit = withContext(Dispatchers.IO) {
        check(session, ticket)
        val totals = api.request(session.scope.server, session.token, "farm-seasons/${uuid(id)}/harvest-summary").getJSONObject("data").getJSONObject("totals")
        HarvestSplit(BigDecimal(totals.getString("saleable_kg")), BigDecimal(totals.getString("defective_kg")), BigDecimal(totals.optString("unknown_kg", "0")))
    }

    /** Ringkasan panen (Fase 4): the whole harvest summary of farm season [id]. Read only, needs a connection. */
    suspend fun harvestDetail(session: FinanceSession, ticket: Long, id: String): FarmHarvestSummary = withContext(Dispatchers.IO) {
        check(session, ticket)
        FarmHarvestSummary.from(api.request(session.scope.server, session.token, "farm-seasons/${uuid(id)}/harvest-summary").getJSONObject("data"))
    }

    /** False once another account signed in or this sign-in ended; a downloaded file is not written then. */
    fun signedIn(session: FinanceSession, ticket: Long): Boolean = vault.matches(ticket, session.scope)

    suspend fun closeCheck(session: FinanceSession, ticket: Long, id: String): CloseCheck = withContext(Dispatchers.IO) {
        check(session, ticket)
        val data = api.request(session.scope.server, session.token, "farm-seasons/${uuid(id)}/close-check").getJSONObject("data")
        CloseCheck.from(data)
    }

    suspend fun close(session: FinanceSession, ticket: Long, season: FarmSeason, notes: String?): FarmSeason =
        write(session, ticket, "farm-seasons/${season.id}/close", "POST", season.id, "close", season.version,
            JSONObject().put("notes", nullable(notes)))

    suspend fun reopen(session: FinanceSession, ticket: Long, season: FarmSeason, reason: String?): FarmSeason =
        write(session, ticket, "farm-seasons/${season.id}/reopen", "POST", season.id, "reopen", season.version,
            JSONObject().also { body -> reason?.trim()?.takeIf { it.isNotEmpty() }?.let { body.put("reason", it) } })

    /** Deletes a farm season nobody has used (online only); the server refuses a used one with in_use. */
    suspend fun delete(session: FinanceSession, ticket: Long, id: String, version: Long): DeleteOutcome = withContext(Dispatchers.IO) {
        check(session, ticket)
        uuid(id)
        runDelete {
            val epoch = api.request(session.scope.server, session.token, "sync/status").getString("sync_epoch").also { uuid(it) }
            val operation = deleteOperation(epoch, id, "farm_season", version)
            val result = api.request(session.scope.server, session.token, "farm-seasons/$id/delete", "POST", operation)
            require(result.getString("operation_id") == operation.getString("operation_id"))
        }
    }

    suspend fun archives(session: FinanceSession, ticket: Long, id: String): List<ArchiveRow> = withContext(Dispatchers.IO) {
        check(session, ticket)
        api.request(session.scope.server, session.token, "farm-seasons/${uuid(id)}/archives").getJSONArray("data").objects().map {
            ArchiveRow(it.getString("id"), it.optInt("closed_version"), it.optString("closed_at"), it.optString("closed_by_name"), it.optString("snapshot_hash"))
        }
    }

    suspend fun archive(session: FinanceSession, ticket: Long, archiveId: String): JSONObject = withContext(Dispatchers.IO) {
        check(session, ticket)
        api.request(session.scope.server, session.token, "farm-season-archives/${uuid(archiveId)}").getJSONObject("data")
    }

    /** [format]: "xlsx" for the workbook, "pdf" for the Laporan musim. */
    suspend fun exportArchive(session: FinanceSession, ticket: Long, archiveId: String, format: String = "xlsx"): ExportFile = withContext(Dispatchers.IO) {
        check(session, ticket)
        api.exportFarmArchive(session.scope.server, session.token, uuid(archiveId), format)
    }

    /** The envelope of a write that has not succeeded yet, kept so a retry sends the very same operation. */
    private class Pending(val fingerprint: String, val operationId: String, val epoch: String)
    private val pending = mutableMapOf<String, Pending>()
    /** The vault generation the kept envelopes belong to; a sign-out or new sign-in starts with none. */
    private var pendingGeneration = -1L

    /** Forgets every kept envelope; called on sign-out so the next session never resends one. */
    fun clear() = synchronized(pending) { pending.clear() }

    private fun kept(ticket: Long, key: String, fingerprint: String): Pending? = synchronized(pending) {
        if (pendingGeneration != ticket) { pending.clear(); pendingGeneration = ticket }
        pending[key]?.takeIf { it.fingerprint == fingerprint }
    }

    private fun uuid(value: String) = WireContract.uuid(value)

    /**
     * One write. The entity id is the caller's, stable per form. A retry with the same payload and base version reuses
     * the operation id and epoch, so the server replays its stored receipt if the first try committed but the reply was
     * lost. A changed payload gets a new operation id. The record is dropped once the server answers with success.
     */
    private suspend fun write(session: FinanceSession, ticket: Long, path: String, method: String, entityId: String, action: String, baseVersion: Long?, payload: JSONObject): FarmSeason =
        withContext(Dispatchers.IO) {
            check(session, ticket)
            uuid(entityId)
            payload.optJSONArray("greenhouse_ids")?.let { ids -> for (i in 0 until ids.length()) uuid(ids.getString(i)) }
            val key = listOf(session.scope.key, method, path, action, entityId).joinToString("|")
            val fingerprint = "$baseVersion|$payload"
            val previous = kept(ticket, key, fingerprint)
            val epoch = previous?.epoch ?: api.request(session.scope.server, session.token, "sync/status").getString("sync_epoch").also { uuid(it) }
            val attempt = previous ?: Pending(fingerprint, UUID.randomUUID().toString(), epoch)
            synchronized(pending) { pending[key] = attempt }
            val operation = JSONObject().put("schema_version", "2").put("sync_epoch", epoch).put("operation_id", attempt.operationId)
                .put("entity_id", entityId).put("entity_type", "farm_season").put("action", action)
                .put("base_version", baseVersion ?: JSONObject.NULL).put("payload", payload)
            val season = try {
                FarmSeason.from(api.request(session.scope.server, session.token, path, method, operation).getJSONObject("data"))
            } catch (error: FinanceApiFailure) {
                // Created before and the payload changed since: the stored season is the answer.
                if (action == "create" && error.code == "entity_exists") {
                    synchronized(pending) { pending.remove(key) }
                    return@withContext FarmSeason.from(api.request(session.scope.server, session.token, "farm-seasons/$entityId").getJSONObject("data"))
                }
                // A 4xx means the server did not commit: the next try reads a fresh epoch and gets a new operation id.
                // Transport errors and 5xx keep the entry, since those may have committed.
                if (error.status in 400..499) synchronized(pending) { pending.remove(key) }
                throw error
            }
            synchronized(pending) { pending.remove(key) }
            season
        }

    private fun nullable(text: String?): Any = text?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL


    companion object {
        const val CACHE_SELECTION = "__farm_seasons__"
        const val CACHE_MONTH = "-"
    }
}

private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else List(length()) { getJSONObject(it) }

/** Plain Indonesian text for the failures farm-season writes can return; other failures keep the server's message. */
object FarmSeasonErrors {
    private fun code(failure: Throwable): String? = (failure as? FinanceApiFailure)?.code?.takeIf { it.isNotEmpty() }

    fun greenhouseConflict(failure: Throwable) = code(failure) == "greenhouse_in_open_season"
    fun nameTaken(failure: Throwable) = code(failure) == "farm_season_name_taken"
    fun unpaidSales(failure: Throwable) = code(failure) == "unpaid_sales"
    fun unpaidMessage(count: Int) = "Masih ada $count penjualan belum lunas di musim ini. Catat pelunasan, koreksi, atau batalkan dulu."

    fun message(failure: Throwable): String = when (code(failure)) {
        "greenhouse_in_open_season" -> "Ada greenhouse yang masih ikut musim lain yang berjalan. Tutup atau keluarkan dulu dari musim itu."
        "farm_season_name_taken" -> "Nama musim ini sudah dipakai. Pakai nama lain."
        "member_has_records" -> "Greenhouse ini sudah punya catatan di musim ini, jadi tidak bisa dikeluarkan."
        "unpaid_sales" -> (failure as FinanceApiFailure).detail.optJSONArray("reasons").objects()
            .firstOrNull { it.optString("kind") == "unpaid_sales" }?.optInt("count")?.takeIf { it > 0 }?.let(::unpaidMessage)
            ?: failure.message.orEmpty()
        "farm_season_closed" -> "Musim ini sudah ditutup. Buka kembali dulu untuk mengubahnya."
        "already_member" -> "Greenhouse ini sudah ada di musim ini."
        "last_member" -> "Musim harus punya minimal satu greenhouse."
        "use_farm_season" -> "Ubah atau tutup musim ini dari halaman musim kebun."
        "entity_exists" -> "Musim ini sudah tersimpan. Muat ulang daftar musim."
        "epoch_mismatch" -> "Catatan kebun baru dipulihkan dari cadangan. Muat ulang lalu coba lagi."
        "version_conflict" -> "Musim ini baru diubah dari HP lain. Muat ulang lalu coba lagi."
        else -> failure.message?.takeIf { it.isNotBlank() } ?: "Permintaan belum berhasil. Coba lagi."
    }
}
