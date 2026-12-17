package com.inofarm.jogja.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.database.LocalHistoryFilter
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.database.QueuedOperation
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.auth.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

data class HistoryUiState(val records:List<LocalRecord> = emptyList(),val filter:LocalHistoryFilter=LocalHistoryFilter(),val hasMore:Boolean=false,val loading:Boolean=false,
    val selected:LocalRecord?=null,val comparison:LocalRecord?=null,val audit:AuditPage?=null,val archives:List<JSONObject> = emptyList(),val auditLoading:Boolean=false,
    val message:String?=null,val busy:Boolean=false,val changed:Long=0,val pending:List<QueuedOperation> = emptyList(),
    val loaded:Boolean=false,val loadError:String?=null,val filterSeason:String?=null,
    /** The farm season chip picked on the manager's Riwayat (Fase 4); null = Semua musim. */
    val farmSeason:String?=null,
    val mine:Boolean=false,val checks:Map<String,String> = emptyMap(),
    /** The Catat kegiatan entry opened as one page (revisi pengguna 11 Des 2026); [selected] is one of its records. */
    val entryBatch:String?=null)

class HistoryViewModel(private val repository:HistoryRepository):ViewModel() {
    internal val export = ActivityExport(repository, viewModelScope)
    private val vault get()=repository.vault
    private val mutable=MutableStateFlow(HistoryUiState());val state=mutable.asStateFlow()
    private var boundScope:String?=null;private var query:Job?=null;private var auditJob:Job?=null;private var selectJob:Job?=null;private var count=50
    private var selectionVersion=0L
    fun bind(session:FinanceSession?) {
        if(boundScope==session?.scope?.key) return
        export.reset()
        boundScope=session?.scope?.key;selectionVersion++;query?.cancel();auditJob?.cancel();selectJob?.cancel();mutable.value=HistoryUiState(mine=session?.role==UserRole.WORKER);count=50;if(session!=null) reload()
    }
    fun filter(filter:LocalHistoryFilter, season:String?=filter.seasonId) {
        count=50
        mutable.value=state.value.copy(filter=filter,filterSeason=season,records=emptyList(),hasMore=false,loaded=false,loadError=null)
        reload()
    }
    /**
     * Riwayat per musim (Fase 4, manager): [farmSeasonId] null shows every season; otherwise only records of its memberships
     * (greenhouse-level rows such as measurements) or of its planting groups (spray, harvest).
     */
    fun applySeason(farmSeasonId:String?,running:Set<String>?,seasons:List<org.json.JSONObject>,groups:List<org.json.JSONObject>) {
        val members=HistorySeason.members(farmSeasonId?.let {setOf(it)} ?: running,seasons,groups)
        filter(state.value.filter.copy(memberSeasons=members?.first,memberGroups=members?.second),state.value.filterSeason)
        mutable.value=state.value.copy(farmSeason=farmSeasonId)
    }
    /** Keeps the picked season's filter in step with synced seasons and groups, so new groups show without another tap. */
    fun refreshSeason(running:Set<String>?,seasons:List<org.json.JSONObject>,groups:List<org.json.JSONObject>) {
        val current=state.value
        // Revisi 11 Des 2026: a picked season that has since closed falls back to every running season.
        val picked=current.farmSeason?.takeIf {running==null || it in running}
        if(picked!=current.farmSeason) mutable.value=current.copy(farmSeason=picked)
        val next=HistorySeason.refreshed(picked?.let {setOf(it)} ?: running,current.filter.memberSeasons,current.filter.memberGroups,seasons,groups) ?: return
        filter(state.value.filter.copy(memberSeasons=next.first,memberGroups=next.second),state.value.filterSeason)
    }
    private var pick:Any?=null;private var keeps:((LocalRecord,Map<String,String>)->Boolean)?=null
    /**
     * Pengelola's Filter riwayat: [filter] is the part the device query answers, [keep] what only the record body can.
     * [key] names the choice, so the same choice does not read the list again.
     */
    internal fun applyPick(key:Any?,filter:LocalHistoryFilter,keep:((LocalRecord,Map<String,String>)->Boolean)?) {
        if(key==pick && state.value.filter==filter) {keeps=keep;return}
        pick=key;keeps=keep;filter(filter,null)
    }
    suspend fun reviewReason(record:LocalRecord):String? = vault.current?.let {repository.reviewReason(it,record)}
    fun mine(on:Boolean) {
        count=50
        mutable.value=state.value.copy(mine=on,records=emptyList(),hasMore=false,loaded=false,loadError=null)
        reload()
    }
    fun more() {count+=50;reload()}
    fun reload() {
        val session=vault.current ?: return;val ticket=vault.generation
        val selectedId=state.value.selected?.id;val selection=selectionVersion
        query?.cancel();query=viewModelScope.launch {
            mutable.value=state.value.copy(loading=true)
            try {
                // Both roles read the cached decisions: the row label for a worker's record is the same on every screen
                // (QA 28 Nov 2026: pengelola saw "Belum dicek" here for records Cek catatan showed as "Sesuai").
                val checks=repository.checks(session)
                val keep=keeps
                val rows=if(keep==null) repository.records(session,state.value.filter,count+1,state.value.mine)
                    else repository.records(session,state.value.filter,5000,state.value.mine).filter {keep(it,checks)}.take(count+1)
                val detail=selectedId?.let {repository.detail(session,it)}
                val selected=detail?.record;val pending=detail?.pending ?: emptyList();val archives=detail?.archives ?: emptyList()
                if(vault.matches(ticket,session.scope)) {
                    val current=state.value;val sameSelection=selectionVersion==selection && current.selected?.id==selectedId
                    mutable.value=current.copy(records=rows.take(count),hasMore=rows.size>count,loaded=true,loadError=null,checks=checks,selected=if(sameSelection) selected else current.selected,
                        pending=if(sameSelection) pending else current.pending,archives=if(sameSelection) archives else current.archives,
                        comparison=if(sameSelection && selected==null) null else current.comparison)
                }
            } catch(cancelled:CancellationException) {throw cancelled}
            catch(error:Exception) {if(vault.matches(ticket,session.scope)) mutable.value=state.value.copy(loadError=userMessage(error))}
            finally {if(vault.matches(ticket,session.scope)) mutable.value=state.value.copy(loading=false)}
        }
    }
    fun select(id:String, expectedVersion: Long? = null, onResult: ((String?) -> Unit)? = null) {
        val session=vault.current ?: return;val ticket=vault.generation
        selectionVersion++
        auditJob?.cancel();selectJob?.cancel();selectJob=viewModelScope.launch {
            try {
                val local=repository.detail(session,id)
                val versionMismatch = expectedVersion != null && local != null && local.record.serverVersion != expectedVersion
                val detail = local.takeUnless { versionMismatch }
                val record=detail?.record;val archived=detail?.archives ?: emptyList();val pending=detail?.pending ?: emptyList()
                if(vault.matches(ticket,session.scope)) {
                    val error = when {
                        versionMismatch -> "Revisi di perangkat berbeda dari daftar. Perbarui untuk membandingkan."
                        record == null -> "Catatan belum tersedia di perangkat. Perbarui lalu coba lagi."
                        else -> null
                    }
                    selectionVersion++
                    mutable.value=state.value.copy(selected=record,comparison=null,audit=null,archives=archived,pending=pending,message=error.takeIf { onResult == null })
                    onResult?.invoke(error)
                    reload()
                }
            } catch(cancelled:CancellationException) {throw cancelled}
            catch(error:Exception) {
                if(vault.matches(ticket,session.scope)) {
                    if(onResult == null) mutable.value=state.value.copy(message=userMessage(error))
                    else onResult(userMessage(error))
                }
            }
        }
    }
    fun close() {selectionVersion++;selectJob?.cancel();auditJob?.cancel();mutable.value=state.value.copy(selected=null,comparison=null,audit=null,archives=emptyList(),pending=emptyList(),entryBatch=null)}
    /** Opens a whole entry: its day's sections as one page with "Ubah" (revisi pengguna 11 Des 2026). */
    fun selectEntry(batchId:String,firstId:String) {mutable.value=state.value.copy(entryBatch=batchId);select(firstId)}
    suspend fun entryOf(batchId:String):List<LocalRecord> = vault.current?.let {repository.entryOf(it,batchId)}.orEmpty()
    fun compare() {mutable.value=state.value.copy(comparison=state.value.selected,message=null)}
    fun closeComparison() {mutable.value=state.value.copy(comparison=null)}
    /** [quiet]: the record page reads the trail by itself, so being offline is not worth a message. */
    fun audit(more:Boolean=false,quiet:Boolean=false) {
        val session=vault.current ?: return;val ticket=vault.generation;val selected=state.value.selected ?: return
        if(state.value.auditLoading) return
        auditJob=viewModelScope.launch {
            mutable.value=state.value.copy(auditLoading=true,message=if(quiet) state.value.message else null)
            try {
                if(!more) repository.cachedAudit(session,selected.id)?.let {if(vault.matches(ticket,session.scope) && state.value.selected?.id==selected.id) mutable.value=state.value.copy(audit=it)}
                val previous=if(more) state.value.audit else null
                val page=repository.audit(session,ticket,selected,previous?.cursor,previous)
                if(vault.matches(ticket,session.scope) && state.value.selected?.id==selected.id) mutable.value=state.value.copy(audit=page)
            } catch(cancelled:CancellationException) {throw cancelled}
            catch(error:Exception) {if(!quiet && vault.matches(ticket,session.scope)) mutable.value=state.value.copy(message="Riwayat perubahan belum bisa dimuat. ${userMessage(error)}")}
            finally {if(vault.matches(ticket,session.scope)) mutable.value=state.value.copy(auditLoading=false)}
        }
    }
    /** [deliver]: the record the action queued; pengelola then waits for the server's answer before the message. */
    private fun mutate(done:String="Tersimpan. Terkirim otomatis saat ada internet.",deliver:String?=null,action:suspend (FinanceSession,Long)->Unit) {
        if(state.value.busy) return
        val session=vault.current ?: return;val ticket=vault.generation
        viewModelScope.launch {
            mutable.value=state.value.copy(busy=true,message=null)
            try {
                action(session,ticket)
                val message=deliver?.let { com.inofarm.jogja.core.sync.ManagerDelivery.deliver(session,listOf(it),done).message } ?: done
                if(vault.matches(ticket,session.scope)) {mutable.value=state.value.copy(comparison=null,message=message,changed=state.value.changed+1);reload()}
            } catch(cancelled:CancellationException) {throw cancelled}
            catch(error:Exception) {if(vault.matches(ticket,session.scope)) mutable.value=state.value.copy(message=userMessage(error))}
            finally {if(vault.matches(ticket,session.scope)) mutable.value=state.value.copy(busy=false)}
        }
    }
    fun resolve(keepLocal:Boolean,reason:String,policy:String) {val reviewed=state.value.comparison ?: return;mutate {session,ticket -> repository.resolve(session,ticket,reviewed,keepLocal,reason,policy)}}
    /** "Batalkan seluruh isian": every active section of one entry, sent together; pengelola waits for the answer. */
    fun cancelBatch(records:List<LocalRecord>,reason:String) {
        val eligible=records.filter {it.syncState==com.inofarm.jogja.core.contracts.SyncState.ACCEPTED && it.body.optString("record_state")!="cancelled"}
        if(eligible.isEmpty() || state.value.busy) return
        val session=vault.current ?: return;val ticket=vault.generation
        viewModelScope.launch {
            mutable.value=state.value.copy(busy=true,message=null)
            try {
                eligible.forEach {repository.cancel(session,ticket,it,reason)}
                val message=com.inofarm.jogja.core.sync.ManagerDelivery.deliver(session,eligible.map {it.id},"${eligible.size} bagian isian dibatalkan.").message
                if(vault.matches(ticket,session.scope)) {mutable.value=state.value.copy(message=message,changed=state.value.changed+1);reload()}
            } catch(cancelled:CancellationException) {throw cancelled}
            catch(error:Exception) {if(vault.matches(ticket,session.scope)) mutable.value=state.value.copy(message=userMessage(error))}
            finally {if(vault.matches(ticket,session.scope)) mutable.value=state.value.copy(busy=false)}
        }
    }
    suspend fun depreciationOf(greenhouseId:String,assetId:String):List<org.json.JSONObject> = vault.current?.let {repository.depreciationOf(it,greenhouseId,assetId)}.orEmpty()
    suspend fun recordOf(id:String):LocalRecord? = vault.current?.let {repository.recordOf(it,id)}
    fun cancel(reviewed:LocalRecord,reason:String,wholeBatch:Boolean=false)=mutate("Catatan dibatalkan.",reviewed.id) {session,ticket -> repository.cancel(session,ticket,reviewed,reason,wholeBatch)}
    fun season(reviewed:JSONObject,reason:String)=mutate {session,ticket -> repository.season(session,ticket,reviewed,reason)}
    fun retryClosed() {val reviewed=state.value.selected ?: return;mutate {session,ticket -> repository.retryClosed(session,ticket,reviewed)}}
    /** A draft that never left this phone; nothing on the server changes. */
    fun discardDraft() {val reviewed=state.value.selected ?: return;mutate("Draf dibuang.") {session,ticket -> repository.discardDraft(session,ticket,reviewed)}}
    fun discardRejected() {val reviewed=state.value.selected ?: return;mutate("Isian yang ditolak sudah dibuang.") {session,ticket -> repository.discardRejected(session,ticket,reviewed)}}
}

/** Which cached seasons and planting groups belong to a farm season, for the Riwayat season chip. */
object HistorySeason {
    /** [farmSeasonIds] null means no season filter; an empty set matches nothing (no season is running). */
    fun members(farmSeasonIds:Set<String>?,seasons:List<org.json.JSONObject>,groups:List<org.json.JSONObject>):Pair<Set<String>,Set<String>>? {
        if(farmSeasonIds==null) return null
        val own=seasons.filter {!it.isNull("farm_season_id") && it.optString("farm_season_id") in farmSeasonIds}.map {it.optString("id")}.toSet()
        return own to groups.filter {it.optString("season_id") in own}.map {it.optString("id")}.toSet()
    }
    /** New members of the picked season when synced seasons or groups changed them; null when the filter is still right. */
    fun refreshed(farmSeasonIds:Set<String>?,seasons:Set<String>?,groups:Set<String>?,allSeasons:List<org.json.JSONObject>,allGroups:List<org.json.JSONObject>):Pair<Set<String>,Set<String>>? {
        val now=members(farmSeasonIds,allSeasons,allGroups) ?: return null
        return now.takeIf {it.first!=seasons || it.second!=groups}
    }
}
