package com.inofarm.jogja.feature.assets

import com.inofarm.jogja.core.contracts.DepreciationAmounts
import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.database.LocalFinanceStore
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.core.session.FinanceSessionVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

class AssetValidationFailure(val fields:Map<String,String>,val baseVersion:Long?):IllegalArgumentException(fields.values.joinToString("\n"))

class AssetRepository(val vault:FinanceSessionVault,private val store:LocalFinanceStore) {
    private val writes=Mutex()
    suspend fun flush(session:FinanceSession,ticket:Long,draft:AssetDraft)=save(session,ticket,draft,false,true)
    /** "Batal": undoes the autosaved edits of [id] back to [origin], the row as the form opened it (null when new). */
    suspend fun discard(session:FinanceSession,ticket:Long,id:String,origin:com.inofarm.jogja.core.database.LocalRecord?)=withContext(Dispatchers.IO) {writes.withLock {
        check(vault.matches(ticket,session.scope)) {"Sesi berubah."};store.restoreDraft(session.scope.key,id,origin)
    }}
    suspend fun save(session:FinanceSession,ticket:Long,draft:AssetDraft,queue:Boolean,onlyIfChanged:Boolean=false)=withContext(Dispatchers.IO) {writes.withLock {
        check(vault.matches(ticket,session.scope));require(session.role==UserRole.MANAGER) {"Aset hanya untuk pengelola."}
        var existing=store.record(session.scope.key,draft.id)
        require(existing==null || existing.kind==draft.kind.wire) {"Identitas draf tidak sesuai jenis aset."}
        val known=existing?.baseVersion ?: existing?.serverVersion
        if(!queue && onlyIfChanged && existing!=null && runCatching {AssetDraft.from(existing.id,existing.greenhouseId,draft.kind,existing.body,known)}.getOrNull()==draft.copy(baseVersion=draft.baseVersion ?: known)) return@withLock existing
        val effective=draft.copy(baseVersion=draft.baseVersion ?: known)
        if(!queue) return@withLock store.saveDraft(session.scope.key,draft.id,draft.greenhouseId,draft.localJson(),existing?.revision,draft.baseVersion,kind=draft.kind.wire)
        require(existing?.serverBody?.optString("record_state")!="cancelled") {"Catatan telah dibatalkan. Lihat riwayat."}
        existing=store.saveDraft(session.scope.key,draft.id,draft.greenhouseId,draft.localJson(),existing?.revision,draft.baseVersion,kind=draft.kind.wire)
        val errors=effective.validation(session.role!=UserRole.MANAGER);if(errors.isNotEmpty()) throw AssetValidationFailure(errors,effective.baseVersion)
        if(draft.kind==AssetKind.ASSET) {
            val payment=store.cachedOne(session.scope.key,"expense",effective.expenseId) ?: error("Pembayaran sumber belum tersedia di perangkat. Perbarui dulu.")
            require(payment.getString("greenhouse_id")==draft.greenhouseId && payment.getString("record_state")=="active" && payment.getString("payment_kind")=="asset_acquisition") {"Pilih pembayaran pembelian aset aktif pada greenhouse yang sama."}
            require(AssetDraft.money(effective.cost)<=AssetDraft.money(payment.getString("amount"))) {"Harga aset melebihi pembayaran sumber terakhir diketahui."}
        } else {
            val asset=store.cachedOne(session.scope.key,"asset",effective.assetId) ?: error("Aset sumber belum tersedia di perangkat. Perbarui dulu.")
            val season=store.cachedOne(session.scope.key,"seasons",effective.seasonId) ?: error("Musim belum tersedia di perangkat. Perbarui dulu.")
            require(asset.getString("greenhouse_id")==draft.greenhouseId && asset.getString("record_state")=="active" && season.getString("greenhouse_id")==draft.greenhouseId && season.getString("status")=="open") {"Aset aktif dan musim terbuka harus satu greenhouse."}
            val budget=DepreciationAmounts.year(asset.getString("cost"),asset.getString("residual"),asset.getInt("life_years"),AssetDraft.year(effective.usageYear),AssetDraft.date(asset.getString("in_service_date")))
            require(!AssetDraft.date(effective.periodStart).isBefore(budget.start) && !AssetDraft.date(effective.periodEnd).isAfter(budget.end)) {"Periode di luar tahun pemakaian aset."}
            require(AssetDraft.money(effective.amount)<=budget.amount) {"Nominal melebihi anggaran tahunan terakhir diketahui."}
        }
        store.saveAndQueue(session.scope.key,effective.id,effective.greenhouseId,effective.copy(lockedParents=true).localJson().put("completeness","ready"),existing.revision,effective.baseVersion,effective.replaceValidationRejected,kind=draft.kind.wire,queuePayload=effective.payload())
    }}

    suspend fun flushBuy(session: FinanceSession, ticket: Long, draft: AssetBuyDraft) = saveBuy(session, ticket, draft, queue = false, onlyIfChanged = true)

    /** Catat aset (Fase 2): an asset record on the device and on the wire, saved with the purchase payload. */
    suspend fun saveBuy(session: FinanceSession, ticket: Long, draft: AssetBuyDraft, queue: Boolean, onlyIfChanged: Boolean = false,
                        replaceRejected: Boolean = false) = withContext(Dispatchers.IO) {
        writes.withLock {
            check(vault.matches(ticket, session.scope)) { "Sesi berubah." }
            require(session.role == UserRole.MANAGER) { "Aset hanya untuk pengelola." }
            val key = session.scope.key
            val existing = store.record(key, draft.id)
            require(existing == null || existing.kind == "asset") { "Identitas draf tidak sesuai jenis aset." }
            val known = existing?.baseVersion ?: existing?.serverVersion
            if (!queue && onlyIfChanged && existing != null) {
                val saved = runCatching { AssetBuyDraft.from(existing.id, existing.greenhouseId, existing.body, known) }.getOrNull()
                if (saved == draft.copy(baseVersion = draft.baseVersion ?: known)) return@withLock existing
            }
            if (queue) {
                require(existing?.serverBody?.optString("record_state") != "cancelled") { "Aset ini sudah dibatalkan. Lihat riwayat sebelum mencatat lagi." }
                val effective = draft.copy(baseVersion = draft.baseVersion ?: known)
                val errors = effective.validation()
                if (errors.isNotEmpty()) throw AssetValidationFailure(errors, effective.baseVersion)
                store.saveAndQueue(key, draft.id, draft.greenhouseId, effective.localJson().put("completeness", "ready"), existing?.revision,
                    effective.baseVersion, replaceRejected, kind = "asset", queuePayload = effective.payload())
            } else store.saveDraft(key, draft.id, draft.greenhouseId, draft.localJson(), existing?.revision, draft.baseVersion, kind = "asset")
        }
    }

    /** The payment row of a Catat aset asset (purchase date and note live there), from the device cache. */
    suspend fun payment(session: FinanceSession, expenseId: String): JSONObject? = withContext(Dispatchers.IO) {
        if (expenseId.isBlank()) null else store.cachedOne(session.scope.key, "expense", expenseId)
    }

    /** Active and cancelled depreciation of [assetId] from the device cache, newest period first. */
    suspend fun depreciation(session: FinanceSession, greenhouseId: String, assetId: String): List<AssetSeasonDepreciation> = withContext(Dispatchers.IO) {
        val seasons = store.cachedAll(session.scope.key, "seasons", greenhouseId).associate { it.optString("id") to it.optString("name") }
        store.cachedAll(session.scope.key, "depreciation_allocation", greenhouseId).filter { it.optString("asset_id") == assetId }
            .map { AssetSeasonDepreciation(seasons[it.optString("season_id")]?.ifBlank { null } ?: "Musim", it.optString("amount"),
                it.optString("record_state") == "active", it.optString("period_start")) }
            .sortedByDescending { it.periodStart }
    }

    /** Every depreciation allocation on this phone, of any greenhouse. */
    suspend fun allocations(session: FinanceSession): List<JSONObject> = withContext(Dispatchers.IO) { store.cachedAll(session.scope.key, "depreciation_allocation") }

    companion object {
        /** A record the Catat aset form opens: an asset bought through it, or a local draft of that form. */
        fun isBuy(record: com.inofarm.jogja.core.database.LocalRecord): Boolean = record.kind == "asset" &&
            (record.body.optJSONObject("_local_form")?.optString("form") == "asset_buy" || record.body.optString("origin") == "auto" ||
                record.serverBody?.optString("origin") == "auto")
    }
}

/** One season's depreciation of an asset, for its detail page. */
data class AssetSeasonDepreciation(val seasonName: String, val amount: String, val active: Boolean, val periodStart: String)
