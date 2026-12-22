package com.inofarm.jogja.feature.activities

import com.inofarm.jogja.core.database.LocalFinanceStore
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.database.QueuedOperation
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.core.session.FinanceSessionVault
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.activities.domain.EntryDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ActivityRecords(val records:List<LocalRecord>,val queue:List<QueuedOperation>)
class DraftValidationFailure(val fields:Map<String,String>,val baseVersion:Long?):IllegalArgumentException(fields.values.joinToString("\n"))
class ActivityRepository(val vault:FinanceSessionVault,private val store:LocalFinanceStore) {
    private val writes=Mutex()
    suspend fun snapshot(session:FinanceSession)=withContext(Dispatchers.IO) { ActivityRecords(store.records(session.scope.key,1000),store.outbox(session.scope.key,1000)) }
    suspend fun flush(session:FinanceSession,ticket:Long,draft:ActivityDraft)=save(session,ticket,draft,false,onlyIfChanged=true)
    /** "Batal": undoes the autosaved edits of [id] back to [origin], the row as the form opened it (null when new). */
    suspend fun discard(session:FinanceSession,ticket:Long,id:String,origin:com.inofarm.jogja.core.database.LocalRecord?)=withContext(Dispatchers.IO) {writes.withLock {
        check(vault.matches(ticket,session.scope)) {"Sesi berubah."};store.restoreDraft(session.scope.key,id,origin)
    }}
    /**
     * A greenhouse entry: [queue] false keeps it as one local draft; true turns it into its section records and their
     * operations in one local transaction (see LocalFinanceStore.queueEntry). Returns the entry with fixed section ids.
     */
    suspend fun saveEntry(session:FinanceSession,ticket:Long,entry:EntryDraft,queue:Boolean):EntryDraft=withContext(Dispatchers.IO) { writes.withLock {
        check(vault.matches(ticket,session.scope)) { "Sesi berubah." }
        val existing=store.record(session.scope.key,entry.id)
        if(!queue) {
            store.saveDraft(session.scope.key,entry.id,entry.greenhouseId,entry.localJson(),existing?.revision,null)
            return@withLock entry
        }
        val fixed=entry.withSectionIds()
        val errors=fixed.validation()
        if(errors.isNotEmpty()) throw DraftValidationFailure(errors,null)
        // Fix the section ids on the device first, so a later retry after any failure reuses the same UUIDs.
        val kept=store.saveDraft(session.scope.key,fixed.id,fixed.greenhouseId,fixed.localJson(),existing?.revision,null)
        store.queueEntry(session.scope.key,fixed.id,fixed.greenhouseId,fixed.sections().map { section ->
            val payload=section.payload()
            com.inofarm.jogja.core.database.QueuedSection(section.id,payload,payload)
        },kept.revision)
        fixed
    } }
    /** The active, accepted records of one entry, read back as drafts with their server versions. */
    private fun entryRecords(session:FinanceSession,batchId:String):List<Pair<ActivityDraft,Long>> =
        store.records(session.scope.key,100,filter=com.inofarm.jogja.core.database.LocalHistoryFilter(entryBatchId=batchId))
            .filter { it.id!=batchId && !EntryDraft.isEntry(it.body) && it.syncState==com.inofarm.jogja.core.contracts.SyncState.ACCEPTED
                && it.body.optString("record_state")!="cancelled" && it.serverVersion!=null }
            .map { ActivityDraft.from(it.id,it.greenhouseId,it.body,it.serverVersion) to it.serverVersion!! }

    /**
     * The sections of the season's entry on [date] (WIB) held on this phone, from any recorder: accepted or still on
     * their way. Forms and sections the server refused are not part of that day's entry.
     */
    suspend fun dayRecords(session:FinanceSession,seasonId:String,date:String):List<com.inofarm.jogja.core.database.LocalRecord> = withContext(Dispatchers.IO) {
        store.records(session.scope.key,300,filter=com.inofarm.jogja.core.database.LocalHistoryFilter(from=date,until=date))
            .filter { !EntryDraft.isEntry(it.body) && it.body.optString("season_id")==seasonId && it.body.optString("record_state")!="cancelled"
                && it.body.optString("entry_batch_id").let { batch -> batch.isNotBlank() && batch!="null" }
                && (it.serverVersion!=null || it.syncState !in setOf(com.inofarm.jogja.core.contracts.SyncState.LOCAL,com.inofarm.jogja.core.contracts.SyncState.REJECTED)) }
    }

    /**
     * "Ubah" on a saved entry (revisi pengguna 11 Des 2026): the draft kept on this phone when one is open, otherwise
     * the entry rebuilt from its records. Null when the entry has no active record left.
     */
    suspend fun openEntryEdit(session:FinanceSession,batchId:String,materialName:(String)->String?,unitName:(String)->String?):Pair<EntryDraft,LocalRecord?>? = withContext(Dispatchers.IO) {
        val draft=store.record(session.scope.key,batchId)?.takeIf { EntryDraft.isEntry(it.body) && it.syncState==com.inofarm.jogja.core.contracts.SyncState.LOCAL }
        if(draft!=null) return@withContext EntryDraft.from(draft.body) to draft
        val records=entryRecords(session,batchId).takeIf { it.isNotEmpty() } ?: return@withContext null
        EntryDraft.fromRecords(batchId,records,materialName,unitName) to null
    }

    /**
     * Queues the changes of a reopened entry: sections that differ from the records are updated, new ones created,
     * emptied ones cancelled. The records are read again here, so a sync since the form opened is compared too.
     * Returns the ids of every record queued.
     */
    suspend fun saveEntryEdit(session:FinanceSession,ticket:Long,entry:EntryDraft,materialName:(String)->String?,unitName:(String)->String?):List<String> = withContext(Dispatchers.IO) { writes.withLock {
        check(vault.matches(ticket,session.scope)) { "Sesi berubah." }
        val fixed=entry.withSectionIds()
        val errors=fixed.validation()
        if(errors.isNotEmpty()) throw DraftValidationFailure(errors,null)
        val records=entryRecords(session,entry.id)
        val versions=records.associate { it.first.id to it.second }
        val stored=records.associate { it.first.id to it.first }
        val before=if(records.isEmpty()) emptyMap() else EntryDraft.fromRecords(entry.id,records,materialName,unitName).sections().associateBy { it.id }
        val after=fixed.sections()
        val updates=mutableListOf<Pair<com.inofarm.jogja.core.database.QueuedSection,Long>>()
        val creates=mutableListOf<com.inofarm.jogja.core.database.QueuedSection>()
        after.forEach { section ->
            val version=versions[section.id]
            if(version==null) { val payload=section.payload();creates+=com.inofarm.jogja.core.database.QueuedSection(section.id,payload,payload);return@forEach }
            if(before[section.id]==section) return@forEach
            // The server keeps the old targets unless the time changed; then they are read again for the new time.
            val moved=runCatching { java.time.OffsetDateTime.parse(section.occurredAt()).toInstant()!=java.time.OffsetDateTime.parse(stored.getValue(section.id).occurredAt()).toInstant() }.getOrDefault(true)
            val payload=section.copy(baseVersion=version,referencePolicy=if(moved) "refresh" else "preserve").payload()
            updates+=com.inofarm.jogja.core.database.QueuedSection(section.id,payload,payload) to version
        }
        val kept=after.map { it.id }.toSet()
        val cancels=records.filter { it.first.id !in kept }.map { (draft,version) ->
            com.inofarm.jogja.core.database.QueuedSection(draft.id,org.json.JSONObject(),org.json.JSONObject()) to version
        }
        val existing=store.record(session.scope.key,entry.id)?.takeIf { EntryDraft.isEntry(it.body) }
        store.queueEntryEdit(session.scope.key,entry.id,entry.greenhouseId,existing?.revision,updates,creates,cancels).map { it.id }
    } }
    suspend fun save(session:FinanceSession,ticket:Long,draft:ActivityDraft,queue:Boolean,onlyIfChanged:Boolean=false)=withContext(Dispatchers.IO) { writes.withLock {
        check(vault.matches(ticket,session.scope)) { "Sesi berubah." }
        val existing=store.record(session.scope.key,draft.id)
        if(!queue && onlyIfChanged && existing!=null) {
            val known=existing.baseVersion ?: existing.serverVersion
            val stored=runCatching {ActivityDraft.from(existing.id,existing.greenhouseId,existing.body,known)}.getOrNull()
            if(stored==draft.copy(baseVersion=draft.baseVersion ?: known)) return@withLock existing
        }
        if(queue) {
            val effective=draft.copy(baseVersion=draft.baseVersion ?: existing?.baseVersion)
            val errors=effective.validation(session.role!=com.inofarm.jogja.core.contracts.UserRole.MANAGER)
            if(errors.isNotEmpty()) throw DraftValidationFailure(errors,effective.baseVersion)
            store.saveAndQueue(session.scope.key,draft.id,draft.greenhouseId,effective.payload(),existing?.revision,effective.baseVersion,effective.replaceValidationRejected)
        }
        else store.saveDraft(session.scope.key,draft.id,draft.greenhouseId,draft.localJson(),existing?.revision,draft.baseVersion)
    } }
}
