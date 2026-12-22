package com.inofarm.jogja.feature.activities

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.database.QueuedOperation
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.activities.domain.ActivityType
import com.inofarm.jogja.feature.activities.domain.EntryDraft
import com.inofarm.jogja.feature.auth.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import com.inofarm.jogja.feature.activities.domain.EntryRules
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ActivityUiState(val records:List<LocalRecord> = emptyList(),val queue:List<QueuedOperation> = emptyList(),val draft:ActivityDraft?=null,val errors:Map<String,String> = emptyMap(),val busy:Boolean=false,val reviewing:Boolean=false,val saved:Boolean=false,val message:String?=null,
    val queueLoaded:Boolean=false,val queueLoadError:String?=null,
    /** The greenhouse entry form ("Catat kegiatan", 17 Nov 2026); open instead of [draft]. */
    val entry:EntryDraft?=null)
class ActivityViewModel(private val repository:ActivityRepository):ViewModel() {
    private val vault get()=repository.vault
    private val reasonRequired get()=vault.current?.role!=com.inofarm.jogja.core.contracts.UserRole.MANAGER
    val reasonLabel get()=if(reasonRequired) "Alasan koreksi" else "Catatan (opsional)"
    private val mutable=MutableStateFlow(ActivityUiState());val state=mutable.asStateFlow();private var saveJob:Job?=null
    private var boundScope:String?=null
    fun bind(session:FinanceSession?) {
        if(boundScope==session?.scope?.key) {if(session!=null) reload();return}
        boundScope=session?.scope?.key;saveJob?.cancel();mutable.value=ActivityUiState();if(session!=null) reload()
    }
    fun reload() {
        val session=vault.current ?: return;val ticket=vault.generation
        viewModelScope.launch {
            try {
                val data=repository.snapshot(session)
                if(vault.matches(ticket,session.scope)) {
                    val draft=state.value.draft
                    val known=draft?.let { d -> data.records.find {it.id==d.id}?.baseVersion }
                    mutable.value=state.value.copy(records=data.records,queue=data.queue,
                        draft=if(draft?.baseVersion==null && known!=null) draft?.copy(baseVersion=known) else draft,
                        queueLoaded=true,queueLoadError=null)
                }
            } catch(cancelled:CancellationException) {
                throw cancelled
            } catch(error:Exception) {
                if(vault.matches(ticket,session.scope)) mutable.value=state.value.copy(queueLoadError=userMessage(error))
            }
        }
    }
    fun clearMessage() {mutable.value=state.value.copy(message=null)}
    private val entry=com.inofarm.jogja.feature.EntryOrigin<ActivityDraft>()
    fun new(gh:String,group:String,type:ActivityType=ActivityType.GENERAL,scheduleId:String?=null,runningPeriodVersion:Long?=null) { saveJob?.cancel();mutable.value=state.value.copy(draft=ActivityDraft(greenhouseId=gh,groupId=group,type=type,scheduleId=scheduleId,runningPeriodVersion=runningPeriodVersion),errors=emptyMap(),saved=false,reviewing=false,message=null);entry.start(null,state.value.draft) }
    fun open(record:LocalRecord,replaceRejected:Boolean=false) {
        if(EntryDraft.isEntry(record.body)) return openEntry(record)
        saveJob?.cancel()
        mutable.value=state.value.copy(draft=ActivityDraft.from(record.id,record.greenhouseId,record.body,record.baseVersion ?: record.serverVersion).let {if(replaceRejected) it.copy(replaceValidationRejected=true) else it},saved=true,errors=emptyMap(),reviewing=false,message=null)
        entry.start(record,state.value.draft)
    }
    fun hasChanges()=entry.changed(state.value.draft)
    /** Manager "Batal": closes the form and undoes its autosave, so nothing stays behind as a draft. */
    fun cancel() {
        val draft=state.value.draft ?: return;saveJob?.cancel()
        mutable.value=state.value.copy(draft=null,reviewing=false,errors=emptyMap(),message=null)
        entry.undo(viewModelScope,vault,draft.id,{session,ticket,id,origin -> repository.discard(session,ticket,id,origin)}) {
            mutable.value=state.value.copy(message=it);reload()
        }
    }
    fun edit(change:(ActivityDraft)->ActivityDraft) {
        val draft=state.value.draft ?: return;entry.touched=true
        val updated=change(draft);mutable.value=state.value.copy(draft=updated,saved=false,reviewing=false,errors=emptyMap())
        saveJob?.cancel();saveJob=viewModelScope.launch { delay(350);save(updated,false,false) }
    }
    fun review() { val draft=state.value.draft ?: return;val errors=draft.validation(reasonRequired);mutable.value=state.value.copy(errors=errors,reviewing=errors.isEmpty()) }
    /** Drops the open draft without saving it again; anything already autosaved stays on the device as a draft. */
    fun discard() { saveJob?.cancel(); mutable.value = state.value.copy(draft = null, entry = null, reviewing = false, errors = emptyMap(), message = null) }
    fun backToForm() { mutable.value=state.value.copy(reviewing=false) }
    fun pauseAutosave() {saveJob?.cancel();saveJob=null}
    fun saveAndClose() { val draft=state.value.draft ?: return;saveJob?.cancel();viewModelScope.launch { save(draft,false,true) } }
    fun queue() { val draft=state.value.draft ?: return;val errors=draft.validation(reasonRequired);if(errors.isNotEmpty()) { mutable.value=state.value.copy(errors=errors,reviewing=false);return };saveJob?.cancel();viewModelScope.launch { save(draft,true,true) } }
    // --- Greenhouse entry form ---
    private val entryOrigin=com.inofarm.jogja.feature.EntryOrigin<EntryDraft>()
    fun newEntry(gh:String,season:String,runningPeriodVersion:Long?=null,schedule:org.json.JSONObject?=null) {
        saveJob?.cancel()
        val type=schedule?.optString("activity_type").orEmpty()
        mutable.value=state.value.copy(draft=null,entry=EntryDraft(greenhouseId=gh,seasonId=season,runningPeriodVersion=runningPeriodVersion,
            scheduleId=schedule?.optString("id").orEmpty(),scheduleType=type,scheduleGroup=schedule?.optString("planting_group_id").orEmpty(),
            sprayOpen=type=="spray",sprayGroups=if(type=="spray") setOfNotNull(schedule?.optString("planting_group_id")?.takeIf(String::isNotBlank)) else emptySet()),
            errors=emptyMap(),saved=false,reviewing=false,message=null)
        entryChecked=false
        entryOrigin.start(null,state.value.entry)
        if(!reasonRequired) openTodayEntry(state.value.entry!!.id,season)
    }
    /**
     * Revisi 11 Des 2026: a greenhouse has one entry per day. When today already has one, the manager gets that entry to
     * change ("Ubah isian"). Everyone else keeps an empty form: the server adds its sections to that day's entry, by the
     * date finally chosen, and [dayRecords] lets the form say so (22 Des 2026).
     */
    private fun openTodayEntry(freshId:String,season:String) {
        val session=vault.current ?: return;val ticket=vault.generation
        val today=java.time.LocalDate.now(ActivityDraft.WIB).toString()
        viewModelScope.launch {
            val batch=dayRecords(season,today).firstOrNull { it.serverVersion!=null }?.body?.optString("entry_batch_id") ?: return@launch
            val opened=try { repository.openEntryEdit(session,batch,entryNames.first,entryNames.second) }
                catch(cancelled:CancellationException) { throw cancelled } catch(_:Exception) { null } ?: return@launch
            if(!vault.matches(ticket,session.scope) || state.value.entry?.id!=freshId || entryOrigin.touched) return@launch
            saveJob?.cancel()
            mutable.value=state.value.copy(draft=null,entry=opened.first,saved=true,errors=emptyMap(),reviewing=false,message=null)
            entryOrigin.start(opened.second,opened.first)
        }
    }
    /** What this phone knows is already recorded for that greenhouse season on [date]; empty when it cannot be read. */
    suspend fun dayRecords(season:String,date:String):List<LocalRecord> {
        val session=vault.current ?: return emptyList()
        return try { repository.dayRecords(session,season,date) } catch(cancelled:CancellationException) { throw cancelled } catch(_:Exception) { emptyList() }
    }
    /** Master names for a reopened entry: the AB Mix row and its unit go back to their own fields. */
    internal var entryNames:Pair<(String)->String?,(String)->String?> = Pair({ _ -> null },{ _ -> null })
    /**
     * "Ubah" on an entry saved earlier (revisi pengguna 11 Des 2026): opens the same form filled with that entry, or the
     * draft of an earlier "Ubah" still on this phone.
     */
    fun reopenEntry(batchId:String,materialName:(String)->String?,unitName:(String)->String?) {
        val session=vault.current ?: return;val ticket=vault.generation
        entryNames=materialName to unitName
        viewModelScope.launch {
            try {
                val opened=repository.openEntryEdit(session,batchId,materialName,unitName)
                if(!vault.matches(ticket,session.scope)) return@launch
                if(opened==null) { mutable.value=state.value.copy(message="Isian ini tidak punya bagian yang masih aktif.");return@launch }
                saveJob?.cancel()
                mutable.value=state.value.copy(draft=null,entry=opened.first,saved=true,errors=emptyMap(),reviewing=false,message=null)
                entryOrigin.start(opened.second,opened.first)
            } catch(cancelled:CancellationException) { throw cancelled }
            catch(error:Exception) { if(vault.matches(ticket,session.scope)) mutable.value=state.value.copy(message=userMessage(error)) }
        }
    }
    private fun openEntry(record:LocalRecord) {
        saveJob?.cancel()
        mutable.value=state.value.copy(draft=null,entry=EntryDraft.from(record.body),saved=true,errors=emptyMap(),reviewing=false,message=null)
        entryOrigin.start(record,state.value.entry)
    }
    fun entryChanged()=entryOrigin.changed(state.value.entry)
    fun editEntry(change:(EntryDraft)->EntryDraft) {
        val entry=state.value.entry ?: return;entryOrigin.touched=true
        val updated=change(entry);mutable.value=state.value.copy(entry=updated,saved=false,reviewing=false,
            errors=if(reasonRequired) emptyMap() else if(entryChecked) checkEntry(updated) else EntryRules.formats(updated))
        saveJob?.cancel();saveJob=viewModelScope.launch { delay(350);saveEntry(updated,queue=false,close=false) }
    }
    /** A manager form keeps its errors current after the first Simpan; before that only wrong formats show while typing. */
    private var entryChecked=false
    private fun checkEntry(entry:EntryDraft):Map<String,String> =if(reasonRequired) entry.validation() else EntryRules.check(entry)
    fun reviewEntry() { val entry=state.value.entry ?: return;val errors=checkEntry(entry);entryChecked=errors.isNotEmpty();mutable.value=state.value.copy(errors=errors,reviewing=errors.isEmpty()) }
    fun queueEntry() {
        val entry=state.value.entry ?: return;val errors=checkEntry(entry)
        if(errors.isNotEmpty()) { mutable.value=state.value.copy(errors=errors,reviewing=false);return }
        saveJob?.cancel();viewModelScope.launch { saveEntry(entry,queue=true,close=true) }
    }
    /** Worker "Simpan sebagai draf": keeps the entry on the device and closes it. */
    fun saveEntryAndClose() { val entry=state.value.entry ?: return;saveJob?.cancel();viewModelScope.launch { saveEntry(entry,queue=false,close=true) } }
    /** Manager "Batal": closes the entry and undoes its autosave. */
    fun cancelEntry() {
        val entry=state.value.entry ?: return;saveJob?.cancel()
        mutable.value=state.value.copy(entry=null,reviewing=false,errors=emptyMap(),message=null)
        entryOrigin.undo(viewModelScope,vault,entry.id,{session,ticket,id,origin -> repository.discard(session,ticket,id,origin)}) {
            mutable.value=state.value.copy(message=it);reload()
        }
    }
    fun closeEntry() { saveJob?.cancel(); mutable.value=state.value.copy(entry=null,reviewing=false,errors=emptyMap(),message=null) }
    private suspend fun saveEntry(entry:EntryDraft,queue:Boolean,close:Boolean) {
        val session=vault.current ?: return;val ticket=vault.generation
        if(queue || close) mutable.value=state.value.copy(busy=true)
        try {
            val edit=queue && entry.editing
            val saved=if(edit) entry else repository.saveEntry(session,ticket,entry,queue)
            val ids=if(edit) repository.saveEntryEdit(session,ticket,entry,entryNames.first,entryNames.second) else saved.sections().map { it.id }
            // Pengelola waits for the server. When one section is refused the others are already saved, so the entry
            // closes: kept open, a second Simpan sent every section again as new records (QA 4 Dec 2026). The refused
            // section waits in "Belum terkirim" with its reason.
            val delivery=when {
                edit -> com.inofarm.jogja.core.sync.ManagerDelivery.deliver(session,ids,"Perubahan isian tersimpan.")
                queue -> com.inofarm.jogja.core.sync.ManagerDelivery.deliver(session,ids)
                else -> null
            }
            if(delivery is com.inofarm.jogja.core.sync.ManagerDelivery.Result.Rejected && vault.matches(ticket,session.scope) && state.value.entry?.id==entry.id) {
                val reason=delivery.message.removePrefix("Belum tersimpan: ")
                mutable.value=state.value.copy(entry=null,reviewing=false,errors=emptyMap(),
                    message="Sebagian isian belum tersimpan: $reason Bagian lain sudah tersimpan. Perbaiki dari \"Belum terkirim\".");reload();return
            }
            if(vault.matches(ticket,session.scope) && state.value.entry?.id==entry.id) {
                mutable.value=state.value.copy(entry=if(close) null else state.value.entry?.let { if(it==entry) saved else it },
                    saved=state.value.entry==entry,reviewing=if(close) false else state.value.reviewing,
                    message=if(queue) (delivery?.message ?: com.inofarm.jogja.core.sync.ManagerDelivery.QUEUED) else if(close) "Draf tersimpan di perangkat." else state.value.message)
                reload()
            }
        } catch(cancelled:CancellationException) { throw cancelled }
        catch(error:DraftValidationFailure) { if(vault.matches(ticket,session.scope)) mutable.value=state.value.copy(errors=error.fields,reviewing=false,message=error.message) }
        catch(error:Exception) { if(vault.matches(ticket,session.scope)) mutable.value=state.value.copy(message=userMessage(error)) }
        finally { if(vault.matches(ticket,session.scope)) mutable.value=state.value.copy(busy=false) }
    }
    private suspend fun save(draft:ActivityDraft,queue:Boolean,close:Boolean) {
        val session=vault.current ?: return;val ticket=vault.generation
        if(queue || close) mutable.value=state.value.copy(busy=true)
        try {
            repository.save(session,ticket,draft,queue)
            // Pengelola waits for the server: a refusal reopens the form with the reason instead of joining the queue.
            val delivery=if(queue) com.inofarm.jogja.core.sync.ManagerDelivery.deliver(session,listOf(draft.id)) else null
            if(delivery is com.inofarm.jogja.core.sync.ManagerDelivery.Result.Rejected && delivery.replaceable && delivery.record!=null && vault.matches(ticket,session.scope) && state.value.draft?.id==draft.id) {
                open(delivery.record,true);mutable.value=state.value.copy(message=delivery.message);return
            }
            if(vault.matches(ticket,session.scope) && state.value.draft?.id==draft.id) {
                mutable.value=state.value.copy(draft=if(close) null else state.value.draft,saved=state.value.draft==draft,reviewing=if(close) false else state.value.reviewing,
                    message=if(queue) (delivery?.message ?: com.inofarm.jogja.core.sync.ManagerDelivery.QUEUED) else if(close) "Draf tersimpan di perangkat." else state.value.message)
                reload()
            }
        } catch(cancelled:CancellationException) { throw cancelled }
        catch(error:DraftValidationFailure) { if(vault.matches(ticket,session.scope)) mutable.value=state.value.copy(draft=state.value.draft?.copy(baseVersion=error.baseVersion),errors=error.fields,reviewing=false,message=error.message) }
        catch(error:Exception) { if(vault.matches(ticket,session.scope)) mutable.value=state.value.copy(message=userMessage(error)) }
        finally { if(vault.matches(ticket,session.scope)) mutable.value=state.value.copy(busy=false) }
    }
}
