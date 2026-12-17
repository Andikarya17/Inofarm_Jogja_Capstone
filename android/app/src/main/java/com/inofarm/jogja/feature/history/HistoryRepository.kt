package com.inofarm.jogja.feature.history

import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.contracts.OperationalKind
import com.inofarm.jogja.core.database.LocalFinanceStore
import com.inofarm.jogja.core.database.LocalHistoryFilter
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.network.FinanceApi
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.core.session.FinanceSessionVault
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.harvest.domain.HarvestDraft
import com.inofarm.jogja.feature.expenses.FinancialDraft
import com.inofarm.jogja.feature.recorderId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class AuditEntry(val id:String,val actor:String,val action:String,val version:Long,val reason:String,val at:String,val before:JSONObject?,val after:JSONObject?) {
    companion object {
        fun from(row:JSONObject)=AuditEntry(row.getString("id"),row.optString("actor_name").ifBlank {row.getString("actor_id")},row.getString("action"),row.getLong("version"),
            row.optString("reason").takeUnless {row.isNull("reason")}.orEmpty(),row.getString("server_at"),row.getJSONObject("changes").optJSONObject("before"),row.getJSONObject("changes").optJSONObject("after"))
    }
}
data class AuditPage(val entries:List<AuditEntry>,val cursor:String?,val fetchedAt:Long,val cached:Boolean)

class HistoryRepository(val vault:FinanceSessionVault,private val store:LocalFinanceStore,private val api:FinanceApi,private val kind:OperationalKind=OperationalKind.ACTIVITY) {
    internal suspend fun previewExport(query: Map<String, String>) = withManager { session ->
        val data = api.request(session.scope.server, session.token, "reports/activity-export/preview", query = query)
        ActivityPreview.from(data.getJSONObject("data"))
    }

    internal suspend fun downloadExport(query: Map<String, String>) = withManager { session ->
        api.exportActivities(session.scope.server, session.token, query).bytes
    }

    private suspend fun <T> withManager(block: suspend (FinanceSession) -> T): T {
        val ticket = vault.generation
        val session = checkNotNull(vault.current) { "Masuk lagi untuk mengekspor kegiatan." }
        check(session.role == UserRole.MANAGER && !session.expired()) { "Sesi berakhir. Masuk lagi sebagai pengelola." }
        return block(session).also { check(session, ticket) }
    }

    private fun check(session:FinanceSession,ticket:Long) {check(vault.matches(ticket,session.scope)) {"Sesi berubah."}}
    /** [ownOnly] keeps this account's records and unsent drafts; the recorder is inside the encrypted body, so it filters after the query. */
    suspend fun records(session:FinanceSession,filter:LocalHistoryFilter,count:Int,ownOnly:Boolean=false)=withContext(Dispatchers.IO) {
        buildList {var offset=0;while(size<count) {
            val requested=minOf(1000,count-size)
            val page=store.records(session.scope.key,requested,kind=kind.wire,filter=filter,offset=offset)
            addAll(if(ownOnly) page.filter {row -> row.recorderId().let {it.isBlank() || it==session.scope.accountId}} else page)
            offset+=page.size;if(page.size<requested) break
        }}
    }
    /** Latest manager decision per record revision, keyed "id#version", for the check label in the worker's list. */
    suspend fun checks(session:FinanceSession):Map<String,String> = withContext(Dispatchers.IO) {
        val review=when(kind) {OperationalKind.ACTIVITY -> "activity";OperationalKind.HARVEST -> "harvest";else -> return@withContext emptyMap()}
        store.cachedAll(session.scope.key,"${review}_review").associate {"${it.optString("${review}_id")}#${it.optLong("${review}_version")}" to it.optString("decision")}
    }
    /** The manager's note on the decision about this revision. */
    suspend fun reviewReason(session:FinanceSession,record:LocalRecord):String? = withContext(Dispatchers.IO) {
        val review=when(kind) {OperationalKind.ACTIVITY -> "activity";OperationalKind.HARVEST -> "harvest";else -> return@withContext null}
        store.cachedAll(session.scope.key,"${review}_review").lastOrNull {it.optString("${review}_id")==record.id && it.optLong("${review}_version")==record.serverVersion}
            ?.let {row -> row.optString("reason").takeUnless {row.isNull("reason") || it.isBlank()}}
    }
    suspend fun detail(session:FinanceSession,id:String)=withContext(Dispatchers.IO) {store.detail(session.scope.key,id)?.takeIf {it.record.kind==kind.wire}}
    suspend fun cachedAudit(session:FinanceSession,id:String)=withContext(Dispatchers.IO) {
        store.cachedOne(session.scope.key,"${kind.wire}_audit",id)?.let {parseAudit(it,true)}
    }
    private fun parseAudit(body:JSONObject,cached:Boolean):AuditPage {
        val rows=body.getJSONArray("data")
        return AuditPage((0 until rows.length()).map {AuditEntry.from(rows.getJSONObject(it))},body.optString("next_cursor").takeUnless {body.isNull("next_cursor") || it.isBlank()},body.getLong("fetched_at"),cached)
    }
    suspend fun audit(session:FinanceSession,ticket:Long,record:LocalRecord,cursor:String?,previous:AuditPage?):AuditPage=withContext(Dispatchers.IO) {
        check(session,ticket)
        require(store.canAccess(session.scope.key,record.greenhouseId)) {"Greenhouse ini tidak lagi tersedia untuk akun Anda."}
        require(record.kind==kind.wire)
        val result=api.request(session.scope.server,session.token,"${kind.resource}/${record.id}/audit",query=mapOf("limit" to "50")+(cursor?.let {mapOf("cursor" to it)} ?: emptyMap()))
        check(session,ticket)
        val data=JSONArray()
        if(cursor!=null && previous!=null) previous.entries.forEach {entry -> data.put(JSONObject().put("id",entry.id).put("actor_id",entry.actor).put("actor_name",entry.actor)
            .put("action",entry.action).put("version",entry.version).put("reason",entry.reason).put("server_at",entry.at).put("changes",JSONObject().put("before",entry.before ?: JSONObject.NULL).put("after",entry.after ?: JSONObject.NULL))) }
        val rows=result.getJSONArray("data");repeat(rows.length()) {data.put(rows.getJSONObject(it))}
        val snapshot=JSONObject().put("data",data).put("next_cursor",result.opt("next_cursor") ?: JSONObject.NULL).put("fetched_at",System.currentTimeMillis())
        store.cacheAudit(session.scope.key,record.id,record.greenhouseId,snapshot,"${kind.wire}_audit")
        parseAudit(snapshot,false)
    }
    suspend fun resolve(session:FinanceSession,ticket:Long,reviewed:LocalRecord,keepLocal:Boolean,reason:String,policy:String)=withContext(Dispatchers.IO) {
        check(session,ticket)
        require(reviewed.kind==kind.wire)
        val version=reviewed.serverVersion ?: error("Versi terbaru belum tersedia. Perbarui dulu.")
        val payload=if(keepLocal) {
            require((session.role==UserRole.MANAGER || reason.isNotBlank()) && reason.length<=1000) {"Isi alasan koreksi, maksimal 1.000 karakter."}
            require(kind.financial || policy in setOf("preserve","refresh")) {"Pilih kebijakan acuan historis."}
            when(kind) {
                OperationalKind.ACTIVITY -> ActivityDraft.from(reviewed.id,reviewed.greenhouseId,reviewed.body,version).copy(reason=reason,referencePolicy=policy).payload()
                OperationalKind.HARVEST -> HarvestDraft.from(reviewed.id,reviewed.greenhouseId,reviewed.body,version).copy(reason=reason,referencePolicy=policy).payload()
                // A Belanja keeps its own shape; the old form would send a category it never had.
                OperationalKind.EXPENSE -> if(com.inofarm.jogja.feature.expenses.SpendRepository.isSpend(reviewed)) com.inofarm.jogja.feature.expenses.SpendDraft.from(reviewed.id,reviewed.greenhouseId,reviewed.body,version).copy(reason=reason).payload()
                    else FinancialDraft.from(reviewed.id,kind,reviewed.greenhouseId,reviewed.body,version).copy(reason=reason).payload()
                OperationalKind.COST_ALLOCATION -> FinancialDraft.from(reviewed.id,kind,reviewed.greenhouseId,reviewed.body,version).copy(reason=reason).payload()
                OperationalKind.ASSET,OperationalKind.DEPRECIATION -> com.inofarm.jogja.feature.assets.AssetDraft.from(reviewed.id,reviewed.greenhouseId,com.inofarm.jogja.feature.assets.AssetKind.entries.single {it.wire==kind.wire},reviewed.body,version).copy(reason=reason).payload()
                OperationalKind.SALE -> com.inofarm.jogja.feature.sales.SaleDraft.from(reviewed.id,reviewed.greenhouseId,reviewed.body,version).copy(reason=reason).payload()
            }
        } else null
        store.resolveConflict(session.scope.key,reviewed.id,version,reviewed.revision,payload)
    }
    /** [wholeBatch]: "Batalkan semua GH", every active payment of the Belanja's entry batch. Old payments refuse the key, so it is sent only when true. */
    suspend fun cancel(session:FinanceSession,ticket:Long,reviewed:LocalRecord,reason:String,wholeBatch:Boolean=false)=withContext(Dispatchers.IO) {
        check(session,ticket);require(session.role==UserRole.MANAGER) {"Pembatalan memerlukan pengelola."}
        require(reason.length<=1000) {"Catatan maksimal 1.000 karakter."}
        require(reviewed.syncState==SyncState.ACCEPTED && reviewed.body.optString("record_state")!="cancelled") {"Catatan harus sudah terkirim dan masih aktif."}
        require(reviewed.kind==kind.wire)
        require(!wholeBatch || (((kind==OperationalKind.EXPENSE && com.inofarm.jogja.feature.expenses.SpendRepository.isSpend(reviewed)) || (kind==OperationalKind.ASSET && com.inofarm.jogja.feature.assets.AssetRepository.isBuy(reviewed))) && !reviewed.body.isNull("entry_batch_id") && reviewed.body.optString("entry_batch_id").isNotBlank())) {"Catatan ini tidak dicatat untuk beberapa greenhouse."}
        val payload=JSONObject().apply {if(reason.isNotBlank()) put("reason",reason);if(wholeBatch) put("whole_batch",true)}
        store.queueAction(session.scope.key,reviewed.id,reviewed.greenhouseId,kind.wire,reviewed.body,payload,"cancel",reviewed.serverVersion!!,reviewed.revision)
    }
    /** The asset's depreciation rows from the device cache (Fase 2: made when a season closes), newest period first. */
    suspend fun depreciationOf(session:FinanceSession,greenhouseId:String,assetId:String):List<JSONObject> = withContext(Dispatchers.IO) {
        store.cachedAll(session.scope.key,"depreciation_allocation",greenhouseId).filter {it.optString("asset_id")==assetId}.sortedByDescending {it.optString("period_start")}
    }
    /** A record on the device by id, for a payment that belongs to an asset bought through Catat aset. */
    /** Every record of one Catat kegiatan entry (same entry_batch_id), its local "Ubah" draft left out. */
    suspend fun entryOf(session:FinanceSession,batchId:String):List<LocalRecord> = withContext(Dispatchers.IO) {
        store.records(session.scope.key,100,filter=com.inofarm.jogja.core.database.LocalHistoryFilter(entryBatchId=batchId))
            .filter { it.id!=batchId && !com.inofarm.jogja.feature.activities.domain.EntryDraft.isEntry(it.body) }
    }
    suspend fun recordOf(session:FinanceSession,id:String):LocalRecord? = withContext(Dispatchers.IO) { if(id.isBlank()) null else store.record(session.scope.key,id) }
    suspend fun season(session:FinanceSession,ticket:Long,reviewed:JSONObject,reason:String)=withContext(Dispatchers.IO) {
        check(session,ticket);require(session.role==UserRole.MANAGER) {"Tindakan ini memerlukan pengelola."}
        require(reason.length<=1000) {"Catatan maksimal 1.000 karakter."}
        val id=reviewed.getString("id");val gh=reviewed.getString("greenhouse_id")
        val action=if(reviewed.getString("status")=="open") "close" else "reopen"
        val old=store.record(session.scope.key,id)
        store.queueAction(session.scope.key,id,gh,"seasons",reviewed,JSONObject().apply {if(reason.isNotBlank()) put("reason",reason)},action,reviewed.getLong("version"),old?.revision)
    }
    suspend fun discardDraft(session:FinanceSession,ticket:Long,record:LocalRecord)=withContext(Dispatchers.IO) {
        check(session,ticket);require(record.kind==kind.wire && record.serverVersion==null) {"Hanya draf yang belum dikirim yang bisa dibuang."}
        store.restoreDraft(session.scope.key,record.id,null)
    }
    suspend fun discardRejected(session:FinanceSession,ticket:Long,record:LocalRecord)=withContext(Dispatchers.IO) {
        check(session,ticket);require(record.kind==kind.wire)
        store.discardRejected(session.scope.key,record.id,record.revision)
    }
    suspend fun retryClosed(session:FinanceSession,ticket:Long,record:LocalRecord)=withContext(Dispatchers.IO) {
        check(session,ticket)
        if(kind.financial) {
            val form=record.body.optJSONObject("_local_form") ?: record.body
            val seasons=if(kind in setOf(OperationalKind.COST_ALLOCATION,OperationalKind.SALE,OperationalKind.DEPRECIATION)) setOf(form.getString("season_id")) else store.allocationSeasons(session.scope.key,record.id)
            require(seasons.isNotEmpty()) {"Data musim belum lengkap. Perbarui lalu coba lagi."}
            seasons.forEach {id -> require(store.cachedOne(session.scope.key,"seasons",id)?.optString("status")=="open") {"Musim masih ditutup. Buka musim dulu, lalu perbarui."}}
            val op=store.pendingFor(session.scope.key,record.id).singleOrNull {it.state=="REJECTED" && it.error?.optString("code")=="season_closed"} ?: error("Catatan tertahan tidak ditemukan.")
            store.retryClosedSeason(session.scope.key,op.id)
            return@withContext
        }
        val groupId=record.body.optJSONObject("_local_form")?.optString("group_id") ?: record.body.getString("planting_group_id")
        val group=store.cachedOne(session.scope.key,"planting_groups",groupId) ?: error("Kelompok tanam belum tersedia. Perbarui dulu.")
        val season=store.cachedOne(session.scope.key,"seasons",group.getString("season_id")) ?: error("Musim belum tersedia. Perbarui dulu.")
        require(season.getString("status")=="open") {"Musim masih ditutup. Minta pengelola membukanya, lalu perbarui."}
        val op=store.pendingFor(session.scope.key,record.id).singleOrNull {it.state=="REJECTED" && it.error?.optString("code")=="season_closed"} ?: error("Catatan tertahan tidak ditemukan.")
        store.retryClosedSeason(session.scope.key,op.id)
    }
}
