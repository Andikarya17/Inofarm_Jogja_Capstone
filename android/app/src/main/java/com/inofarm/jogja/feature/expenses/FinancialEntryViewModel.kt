package com.inofarm.jogja.feature.expenses

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inofarm.jogja.core.contracts.RecordKind
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.EntryOrigin
import com.inofarm.jogja.feature.auth.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class FinancialEntryState(val draft:FinancialDraft?=null,val errors:Map<String,String> = emptyMap(),val busy:Boolean=false,
    val reviewing:Boolean=false,val saved:Boolean=false,val message:String?=null,val changed:Long=0,
    /** Opened from "Catat pembayaran aset": the kind is fixed, so the form shows it without the choice. */
    val assetOnly:Boolean=false)
class FinancialEntryViewModel(private val repository:FinancialEntryRepository):ViewModel() {
    private val vault get()=repository.vault
    private val reasonRequired get()=vault.current?.role!=com.inofarm.jogja.core.contracts.UserRole.MANAGER
    val reasonLabel get()=if(reasonRequired) "Alasan koreksi" else "Catatan (opsional)"
    private val mutable=MutableStateFlow(FinancialEntryState());val state=mutable.asStateFlow()
    private var saveJob:Job?=null;private var scope:String?=null
    fun bind(session:FinanceSession?) {
        if(scope==session?.scope?.key) return
        scope=session?.scope?.key;pauseAutosave();mutable.value=FinancialEntryState()
    }
    private val entry=EntryOrigin<FinancialDraft>()
    fun new(kind:RecordKind,gh:String) {pauseAutosave();mutable.value=state.value.copy(draft=FinancialDraft(kind=kind,greenhouseId=gh),errors=emptyMap(),reviewing=false,saved=false,message=null,assetOnly=false);entry.start(null,state.value.draft)}
    /** A payment for an asset; its kind cannot be changed in the form. */
    fun newAsset(gh:String) {new(RecordKind.EXPENSE,gh);mutable.value=state.value.copy(draft=state.value.draft?.copy(paymentKind="asset_acquisition"),assetOnly=true);entry.start(null,state.value.draft)}
    fun open(record:LocalRecord,replaceRejected:Boolean=false) {
        pauseAutosave();val kind=RecordKind.entries.single {it.wire==record.kind}
        val draft=FinancialDraft.from(record.id,kind,record.greenhouseId,record.body,record.baseVersion ?: record.serverVersion)
        mutable.value=state.value.copy(draft=draft.copy(replaceValidationRejected=replaceRejected,lockedParents=draft.lockedParents || record.serverVersion!=null || record.latestOperationId!=null),errors=emptyMap(),reviewing=false,saved=true,message=null,assetOnly=false)
        entry.start(record,state.value.draft)
    }
    fun hasChanges()=entry.changed(state.value.draft)
    /** "Batal": closes the form and undoes its autosave, so nothing stays behind as a draft. */
    fun cancel() {
        val draft=state.value.draft ?: return;pauseAutosave()
        mutable.value=state.value.copy(draft=null,reviewing=false,errors=emptyMap(),message=null)
        entry.undo(viewModelScope,vault,draft.id,{session,ticket,id,origin -> repository.discard(session,ticket,id,origin)}) {
            mutable.value=state.value.copy(changed=state.value.changed+1,message=it)
        }
    }
    fun edit(change:(FinancialDraft)->FinancialDraft) {
        val draft=state.value.draft ?: return;val updated=change(draft);entry.touched=true
        mutable.value=state.value.copy(draft=updated,saved=false,reviewing=false,errors=emptyMap())
        pauseAutosave();saveJob=viewModelScope.launch {delay(350);save(updated,false,false)}
    }
    fun pauseAutosave() {saveJob?.cancel();saveJob=null}
    fun clearMessage() {mutable.value=state.value.copy(message=null)}
    fun review(limits:Map<String,String> = emptyMap()) {val draft=state.value.draft ?: return;val errors=draft.validation(reasonRequired)+limits;mutable.value=state.value.copy(errors=errors,reviewing=errors.isEmpty())}
    fun backToForm() {mutable.value=state.value.copy(reviewing=false)}
    fun saveAndClose() {val draft=state.value.draft ?: return;pauseAutosave();viewModelScope.launch {save(draft,false,true)}}
    fun queue() {val draft=state.value.draft ?: return;val errors=draft.validation(reasonRequired);if(errors.isNotEmpty()) {mutable.value=state.value.copy(errors=errors,reviewing=false);return};pauseAutosave();viewModelScope.launch {save(draft,true,true)}}
    private suspend fun save(draft:FinancialDraft,queue:Boolean,close:Boolean) {
        val session=vault.current ?: return;val ticket=vault.generation
        if(queue || close) mutable.value=state.value.copy(busy=true)
        try {
            repository.save(session,ticket,draft,queue)
            // Pengelola waits for the server: a refusal reopens the form with the reason instead of joining the queue.
            val delivery=if(queue) com.inofarm.jogja.core.sync.ManagerDelivery.deliver(session,listOf(draft.id)) else null
            if(delivery is com.inofarm.jogja.core.sync.ManagerDelivery.Result.Rejected && delivery.replaceable && delivery.record!=null && vault.matches(ticket,session.scope) && state.value.draft?.id==draft.id) {
                open(delivery.record,true);mutable.value=state.value.copy(message=delivery.message,changed=state.value.changed+1);return
            }
            if(vault.matches(ticket,session.scope) && state.value.draft?.id==draft.id) mutable.value=state.value.copy(draft=if(close) null else state.value.draft,
                saved=state.value.draft==draft,reviewing=if(close) false else state.value.reviewing,changed=if(queue || close) state.value.changed+1 else state.value.changed,
                message=if(queue) (delivery?.message ?: com.inofarm.jogja.core.sync.ManagerDelivery.QUEUED) else if(close) "Draf keuangan tersimpan di perangkat." else state.value.message)
        } catch(cancelled:CancellationException) {throw cancelled}
        catch(error:FinancialValidationFailure) {if(vault.matches(ticket,session.scope)) mutable.value=state.value.copy(draft=state.value.draft?.copy(baseVersion=error.baseVersion),errors=error.fields,reviewing=false,message=error.message)}
        catch(error:Exception) {if(vault.matches(ticket,session.scope)) mutable.value=state.value.copy(message=userMessage(error))}
        finally {if(vault.matches(ticket,session.scope)) mutable.value=state.value.copy(busy=false)}
    }
}
