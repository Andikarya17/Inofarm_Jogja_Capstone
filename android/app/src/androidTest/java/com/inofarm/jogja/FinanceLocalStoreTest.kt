package com.inofarm.jogja

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.database.FARM_SCOPE_GREENHOUSE
import com.inofarm.jogja.core.database.FinanceDatabase
import com.inofarm.jogja.core.database.LocalFinanceStore
import com.inofarm.jogja.core.database.LocalHistoryFilter
import com.inofarm.jogja.feature.harvest.domain.HarvestDraft
import com.inofarm.jogja.feature.harvest.domain.HarvestLine
import com.inofarm.jogja.core.session.AndroidPayloadCipher
import com.inofarm.jogja.core.session.PayloadCipher
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

internal class FixtureCipher : PayloadCipher {
    override fun encode(scope: String,value: String) = value
    override fun decode(scope: String,value: String) = value
}

@RunWith(AndroidJUnit4::class)
class FinanceLocalStoreTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val name="finance-test-${UUID.randomUUID()}.db"
    private val epoch=UUID.randomUUID().toString()
    private val gh=UUID.randomUUID().toString()
    private lateinit var helper: FinanceDatabase
    private lateinit var store: LocalFinanceStore
    @Before fun setUp() {
        assertTrue("Use a finance debug application identity",context.packageName.endsWith(".finance") || context.packageName.endsWith(".finance.performance"))
        helper=FinanceDatabase(context,name);store=LocalFinanceStore(helper,FixtureCipher())
        store.initialize("account-a",epoch,UserRole.WORKER);store.applyPull("account-a",page())
    }
    @After fun tearDown() { helper.close();assertTrue(name.startsWith("finance-test-"));context.deleteDatabase(name) }
    private fun body(note: String="Fixture")=JSONObject().put("planting_group_id",UUID.randomUUID().toString()).put("activity_type","general")
        .put("occurred_at","2026-10-29T08:00:00+07:00").put("work_state","completed").put("materials",JSONArray()).put("notes",note)
    private fun page(rows: JSONArray=JSONArray(),scope: JSONArray=JSONArray().put(JSONObject().put("id",gh)))=JSONObject()
        .put("sync_epoch",epoch).put("scope",scope).put("data",rows).put("next_cursor","fixture-cursor").put("has_more",false)
    private fun receipt(id: String,op: String,note: String="Accepted",version: Int=1)=JSONObject().put("operation_id",op).put("entity_id",id).put("version",version)
        .put("data",body(note).put("id",id).put("version",version))

    @Test fun managerHomeCacheFollowsScopeRoleAndEpochWithoutDeletingDraft() {
        val account = "account-a"
        val month = "2026-11"
        val draft = UUID.randomUUID().toString()
        store.initialize(account, epoch, UserRole.MANAGER)
        store.saveDraft(account, draft, gh, body("Draf pada greenhouse asal"))
        val snapshot = JSONObject().put("test", "synthetic snapshot")
        store.cacheManagerHome(account, gh, month, snapshot, epoch, setOf(gh))
        assertEquals("synthetic snapshot", store.managerHomeCache(account, gh, month)?.getString("test"))
        store.initialize("account-b", epoch, UserRole.MANAGER)
        assertNull(store.managerHomeCache("account-b", gh, month))
        assertNull(store.managerHomeCache(account, gh, "2026-12"))
        store.applyPull(account, page(scope = JSONArray()))
        assertNull(store.managerHomeCache(account, gh, month))
        store.applyPull(account, page())
        store.cacheManagerHome(account, gh, month, snapshot, epoch, setOf(gh))
        store.initialize(account, epoch, UserRole.WORKER)
        assertTrue(runCatching { store.managerHomeCache(account, gh, month) }.isFailure)
        store.initialize(account, epoch, UserRole.MANAGER)
        assertNull(store.managerHomeCache(account, gh, month))
        store.cacheManagerHome(account, gh, month, snapshot, epoch, setOf(gh))
        store.initialize(account, UUID.randomUUID().toString(), UserRole.MANAGER)
        assertNull(store.managerHomeCache(account, gh, month))
        assertEquals("Draf pada greenhouse asal", store.record(account, draft)?.body?.getString("notes"))
    }

    @Test fun batalUndoesAutosaveWithoutTouchingQueuedOrAcceptedRecords() {
        // A new record cancelled before Simpan leaves nothing behind.
        val fresh=UUID.randomUUID().toString()
        store.saveDraft("account-a",fresh,gh,body("Isian yang dibatalkan"))
        store.restoreDraft("account-a",fresh,null)
        assertNull(store.record("account-a",fresh))
        // An accepted record opened for correction goes back to the server copy, still accepted.
        val accepted=UUID.randomUUID().toString()
        store.saveAndQueue("account-a",accepted,gh,body("Diterima"))
        val op=store.outbox("account-a").single {it.entityId==accepted}
        store.acknowledge("account-a",op.id,receipt(accepted,op.id,"Diterima"))
        val origin=store.record("account-a",accepted)!!
        assertEquals(SyncState.ACCEPTED,origin.syncState)
        store.saveDraft("account-a",accepted,gh,body("Koreksi yang dibatalkan"),origin.revision)
        assertEquals(SyncState.LOCAL,store.record("account-a",accepted)!!.syncState)
        store.restoreDraft("account-a",accepted,origin)
        val restored=store.record("account-a",accepted)!!
        assertEquals(SyncState.ACCEPTED,restored.syncState);assertEquals("Diterima",restored.body.getString("notes"));assertEquals(origin.serverVersion,restored.baseVersion)
        // Something queued since the form opened belongs to the outbox and is left alone.
        val sent=UUID.randomUUID().toString()
        store.saveAndQueue("account-a",sent,gh,body("Sudah disimpan"))
        store.restoreDraft("account-a",sent,null)
        assertEquals(SyncState.QUEUED,store.record("account-a",sent)!!.syncState)
    }
    @Test fun durableOutboxSurvivesCloseReopenAndDoesNotCrossAccountOrServer() {
        val id=UUID.randomUUID().toString()
        store.saveAndQueue("account-a",id,gh,body())
        val op=store.next("account-a")!!
        helper.close();helper=FinanceDatabase(context,name);store=LocalFinanceStore(helper,FixtureCipher())
        assertEquals(op.id,store.next("account-a")!!.id)
        assertEquals(op.hash,store.next("account-a")!!.hash)
        store.initialize("account-b",epoch,UserRole.WORKER)
        assertNull(store.record("account-b",id));assertNull(store.next("account-b"));assertTrue(store.records("account-b").isEmpty())
        store.initialize("same-account-other-server",epoch,UserRole.WORKER)
        assertNull(store.next("same-account-other-server"))
        assertEquals(1,store.outbox("account-a").size)
    }
    @Test fun faultBetweenRecordAndOperationRollsBackBothRows() {
        val failing=LocalFinanceStore(helper,FixtureCipher()) { error("Synthetic crash boundary") }
        val id=UUID.randomUUID().toString()
        assertThrows(IllegalStateException::class.java) { failing.saveAndQueue("account-a",id,gh,body()) }
        assertNull(store.record("account-a",id));assertTrue(store.outbox("account-a").isEmpty())
    }
    @Test fun lateAckCannotEraseNewDraftAndDuplicateAckCannotDowngradeServerVersion() {
        val id=UUID.randomUUID().toString()
        val queued=store.saveAndQueue("account-a",id,gh,body("Awal"))
        val op=store.next("account-a")!!
        store.saveDraft("account-a",id,gh,body("Edit baru saat antre"),queued.revision)
        store.acknowledge("account-a",op.id,receipt(id,op.id))
        val current=store.record("account-a",id)!!
        assertEquals("Edit baru saat antre",current.body.getString("notes"));assertEquals(SyncState.LOCAL,current.syncState)
        assertEquals(1L,current.serverVersion);assertEquals("ACCEPTED",store.outbox("account-a").single().state)
        assertEquals(1L,current.baseVersion)
        val remote=JSONObject().put("entity_type","activity").put("entity_id",id).put("greenhouse_id",gh).put("version",3).put("tombstone",false).put("data",body("Server v3").put("id",id).put("version",3))
        store.applyPull("account-a",page(JSONArray().put(remote)))
        store.acknowledge("account-a",op.id,receipt(id,op.id))
        assertEquals(3L,store.record("account-a",id)!!.serverVersion)
        assertEquals("Server v3",store.record("account-a",id)!!.serverBody!!.getString("notes"))
        assertEquals("Edit baru saat antre",store.record("account-a",id)!!.body.getString("notes"))
    }
    @Test fun revokedScopeAndRestoredEpochHoldQueueAndKeepPayloadIdentity() {
        val id=UUID.randomUUID().toString();store.saveAndQueue("account-a",id,gh,body())
        val original=store.next("account-a")!!
        store.applyPull("account-a",page(scope=JSONArray()))
        assertNull(store.next("account-a"));assertEquals("SCOPE_REVOKED",store.outbox("account-a").single().state)
        assertTrue(store.records("account-a").isEmpty());assertNotNull(store.record("account-a",id))
        store.initialize("account-a",UUID.randomUUID().toString(),UserRole.WORKER)
        val held=store.outbox("account-a").single()
        assertEquals("EPOCH_REVIEW",held.state);assertEquals(original.hash,held.hash);assertEquals(original.id,held.id)
        assertThrows(IllegalArgumentException::class.java) { store.acknowledge("account-a",original.id,receipt(id,original.id)) }
    }
    @Test fun encryptionIsBoundToAccountScopeAndWorkerCannotReadManagerCache() {
        val cipher=AndroidPayloadCipher();val encrypted=cipher.encode("account-a","Private fixture")
        assertFalse(encrypted.contains("Private fixture"));assertEquals("Private fixture",cipher.decode("account-a",encrypted))
        assertThrows(Exception::class.java) { cipher.decode("account-b",encrypted) }
        assertThrows(IllegalArgumentException::class.java) { store.cached("account-a","expense_categories") }
    }

    @Test fun contextCacheReadsBeyondOneThousandAndRetainsScopeChecks() {
        val rows = JSONArray()
        val expected = mutableSetOf<String>()
        repeat(1005) {
            val id = UUID.randomUUID().toString()
            expected.add(id)
            rows.put(JSONObject().put("entity_type", "varieties").put("entity_id", id)
                .put("greenhouse_id", gh).put("version", 1).put("tombstone", false)
                .put("data", JSONObject().put("id", id).put("name", "Varietas sintetis $it").put("active", true)))
        }
        store.applyPull("account-a", page(rows))
        assertEquals(1000, store.cached("account-a", "varieties", limit = 1000).size)
        val all = store.cachedAll("account-a", "varieties")
        assertEquals(1005, all.size)
        assertEquals(expected, all.map { it.getString("id") }.toSet())
        assertTrue(store.cachedAll("account-a", "varieties", UUID.randomUUID().toString()).isEmpty())
        store.initialize("account-b", epoch, UserRole.WORKER)
        assertTrue(store.cachedAll("account-b", "varieties").isEmpty())
        assertThrows(IllegalArgumentException::class.java) { store.cachedAll("account-a", "expenses") }
        store.applyPull("account-a", page(scope = JSONArray()))
        assertTrue(store.cachedAll("account-a", "varieties").isEmpty())
    }
    @Test fun remotePullBeforeFirstDraftSaveDoesNotRebaseAnEditSilently() {
        val id=UUID.randomUUID().toString()
        fun row(version:Int)=JSONObject().put("entity_type","activity").put("entity_id",id).put("greenhouse_id",gh).put("version",version).put("tombstone",false).put("data",body("Server $version").put("id",id).put("version",version))
        store.applyPull("account-a",page(JSONArray().put(row(1))))
        val opened=store.record("account-a",id)!!
        store.applyPull("account-a",page(JSONArray().put(row(2))))
        store.saveDraft("account-a",id,gh,body("Edit dari versi1"),opened.revision,editingBaseVersion=1)
        assertEquals(1L,store.record("account-a",id)!!.baseVersion)
        assertEquals(2L,store.record("account-a",id)!!.serverVersion)
    }
    @Test fun migrationOneToCurrentKeepsDraftAndOutbox() {
        val migrationName="finance-test-migration-${UUID.randomUUID()}.db"
        val id=UUID.randomUUID().toString();val operationId=UUID.randomUUID().toString()
        context.openOrCreateDatabase(migrationName,Context.MODE_PRIVATE,null).use { old ->
            FinanceDatabase.createVersionOne(old);old.version=1
            old.execSQL("INSERT INTO scope_metadata(scope,epoch,role,visible_greenhouses) VALUES(?,?,?,?)",arrayOf("migrate",epoch,"worker",JSONArray().put(gh).toString()))
            old.execSQL("INSERT INTO local_records(scope,entity_id,kind,greenhouse_id,revision,body,sync_state,updated_at) VALUES(?,?,?,?,?,?,?,?)",arrayOf<Any>("migrate",id,"activity",gh,1,body().toString(),"QUEUED",1))
            old.execSQL("INSERT INTO outbox(scope,operation_id,entity_id,local_revision,envelope,canonical_hash,state,created_at) VALUES(?,?,?,?,?,?,?,?)",arrayOf<Any>("migrate",operationId,id,1,"{}","fixture","QUEUED",1))
        }
        val upgraded=FinanceDatabase(context,migrationName)
        try {
            val migrated=LocalFinanceStore(upgraded,FixtureCipher())
            assertNotNull(migrated.record("migrate",id));assertEquals(operationId,migrated.outbox("migrate").single().id)
            assertNull(migrated.pullCursor("migrate"));assertEquals(FinanceDatabase.VERSION,upgraded.readableDatabase.version)
        } finally { upgraded.close();context.deleteDatabase(migrationName) }
    }
    /**
     * Schema 11 (17 Nov 2026), through the full upgrade path that runs migrateVersionEleven: an old single-type draft
     * and a queued operation survive unchanged, are re-indexed, and the entry_batch_id column exists.
     */
    @Test fun upgradeToElevenKeepsOldSingleTypeDraftsAndOutbox() {
        val migrationName="finance-test-migration-${UUID.randomUUID()}.db"
        val draft=UUID.randomUUID().toString();val queued=UUID.randomUUID().toString();val operationId=UUID.randomUUID().toString()
        context.openOrCreateDatabase(migrationName,Context.MODE_PRIVATE,null).use { old ->
            FinanceDatabase.createVersionOne(old);old.version=1
            old.execSQL("INSERT INTO scope_metadata(scope,epoch,role,visible_greenhouses) VALUES(?,?,?,?)",arrayOf("migrate",epoch,"worker",JSONArray().put(gh).toString()))
            old.execSQL("INSERT INTO scope_access(scope,greenhouse_id) VALUES(?,?)",arrayOf("migrate",gh))
            val legacy=JSONObject().put("activity_type","measurement").put("completeness","draft").put("_local_form",JSONObject().put("id",draft)
                .put("greenhouse_id",gh).put("group_id",UUID.randomUUID().toString()).put("type","measurement").put("date","2026-11-10").put("time","08:00")
                .put("ec","1.5").put("ppm","800").put("ph","").put("stage","").put("skipped",false).put("skipped_reason","").put("notes","Draf lama satu jenis")
                .put("materials",JSONArray()))
            old.execSQL("INSERT INTO local_records(scope,entity_id,kind,greenhouse_id,revision,body,sync_state,updated_at) VALUES(?,?,?,?,?,?,?,?)",arrayOf<Any>("migrate",draft,"activity",gh,1,legacy.toString(),"LOCAL",1))
            old.execSQL("INSERT INTO local_records(scope,entity_id,kind,greenhouse_id,revision,body,sync_state,updated_at) VALUES(?,?,?,?,?,?,?,?)",arrayOf<Any>("migrate",queued,"activity",gh,1,body("Antrean lama").toString(),"QUEUED",1))
            old.execSQL("INSERT INTO outbox(scope,operation_id,entity_id,local_revision,envelope,canonical_hash,state,created_at) VALUES(?,?,?,?,?,?,?,?)",arrayOf<Any>("migrate",operationId,queued,1,"{}","fixture","QUEUED",1))
        }
        val upgraded=FinanceDatabase(context,migrationName)
        try {
            val migrated=LocalFinanceStore(upgraded,FixtureCipher())
            assertEquals(11,upgraded.readableDatabase.version)
            val kept=migrated.record("migrate",draft)!!
            val opened=com.inofarm.jogja.feature.activities.domain.ActivityDraft.from(kept.id,kept.greenhouseId,kept.body,null)
            assertEquals("Draf lama satu jenis",opened.notes);assertEquals("800",opened.ppm);assertFalse(opened.greenhouseLevel)
            assertEquals(operationId,migrated.outbox("migrate").single().id)
            assertEquals(2,migrated.records("migrate",10).size)
            upgraded.readableDatabase.rawQuery("SELECT entry_batch_id FROM local_records",null).use { assertEquals(2,it.count) }
        } finally { upgraded.close();context.deleteDatabase(migrationName) }
    }

    /** One greenhouse entry: every section record and operation is written, and the entry draft goes, or nothing changes. */
    @Test fun queueEntryWritesAllSectionsAtomicallyAndKeepsTheirIds() {
        store.initialize("account-a",epoch,UserRole.WORKER)
        val season=UUID.randomUUID().toString();val group=UUID.randomUUID().toString()
        val entry=com.inofarm.jogja.feature.activities.domain.EntryDraft(greenhouseId=gh,seasonId=season,date="2026-11-17",time="08:00",
            ageBasis="hst",ageDay="30",measurements=listOf(com.inofarm.jogja.feature.activities.domain.MeasurementDraft(ec="1,8",ppm="900")),sprayOpen=true,sprayPeriod="morning",sprayGroups=setOf(group),
            spray=listOf(com.inofarm.jogja.feature.activities.domain.MaterialDraft(name="Bion M")),notes="Isian uji").withSectionIds()
        val kept=store.saveDraft("account-a",entry.id,gh,entry.localJson())
        val sections=entry.sections()
        val ids=sections.map { it.id }
        // A section id already taken makes the whole entry fail; nothing is half written.
        store.saveDraft("account-a",ids.last(),gh,body("Bentrok"))
        assertThrows(IllegalArgumentException::class.java) {
            store.queueEntry("account-a",entry.id,gh,sections.map { com.inofarm.jogja.core.database.QueuedSection(it.id,it.payload(),it.payload()) },kept.revision)
        }
        assertNull(store.record("account-a",ids.first()))
        assertTrue(store.outbox("account-a").isEmpty())
        assertNotNull(store.record("account-a",entry.id))
        store.restoreDraft("account-a",ids.last(),null)
        val queued=store.queueEntry("account-a",entry.id,gh,sections.map { com.inofarm.jogja.core.database.QueuedSection(it.id,it.payload(),it.payload()) },kept.revision)
        assertEquals(ids,queued.map { it.id })
        assertTrue(queued.all { it.syncState==SyncState.QUEUED })
        assertEquals(ids.toSet(),store.outbox("account-a").map { it.entityId }.toSet())
        assertNull("The entry draft itself is never sent",store.record("account-a",entry.id))
        assertEquals(ids.toSet(),store.records("account-a",10,filter=LocalHistoryFilter(entryBatchId=entry.id)).map { it.id }.toSet())
        // Greenhouse-level records show under a variety filter when its season is given.
        assertEquals(2,store.records("account-a",10,filter=LocalHistoryFilter(groupId=group,groupSeasons=setOf(season))).size)
    }
    private fun remote(id:String,version:Int,note:String)=JSONObject().put("entity_type","activity").put("entity_id",id).put("greenhouse_id",gh).put("version",version)
        .put("tombstone",false).put("data",body(note).put("id",id).put("version",version))
    private fun conflict(id:String):com.inofarm.jogja.core.database.QueuedOperation {
        store.applyPull("account-a",page(JSONArray().put(remote(id,1,"Awal"))))
        val old=store.record("account-a",id)!!
        store.saveAndQueue("account-a",id,gh,body("Lokal"),old.revision,1)
        val op=store.next("account-a")!!
        store.mark("account-a",op,SyncState.CONFLICT,JSONObject().put("code","version_conflict").put("current_version",2).put("current_data",body("Server dua").put("id",id).put("version",2)))
        return op
    }
    @Test fun conflictUseServerRequiresReviewedVersionAndArchivesLocalBody() {
        val id=UUID.randomUUID().toString();val op=conflict(id);val review=store.record("account-a",id)!!
        assertThrows(IllegalArgumentException::class.java) {store.resolveConflict("account-a",id,1,review.revision,null)}
        assertEquals("CONFLICT",store.outbox("account-a").single().state)
        store.resolveConflict("account-a",id,2,review.revision,null)
        assertNull(store.next("account-a"));assertEquals("SUPERSEDED",store.outbox("account-a").single().state)
        assertEquals("Server dua",store.record("account-a",id)!!.body.getString("notes"))
        assertEquals("Lokal",store.archived("account-a",id).single().getString("notes"))
        store.mark("account-a",op,SyncState.CONFLICT,JSONObject().put("message","Delayed failure"))
        assertEquals(SyncState.ACCEPTED,store.record("account-a",id)!!.syncState)
    }
    @Test fun keepLocalMakesNewOperationAndStaleConflictCannotDowngradeServer() {
        val id=UUID.randomUUID().toString();val original=conflict(id)
        store.applyPull("account-a",page(JSONArray().put(remote(id,3,"Server tiga"))))
        store.mark("account-a",original,SyncState.CONFLICT,JSONObject().put("current_version",2).put("current_data",body("Server dua").put("id",id).put("version",2)))
        val reviewed=store.record("account-a",id)!!
        assertEquals(3L,reviewed.serverVersion)
        assertThrows(IllegalArgumentException::class.java) {store.resolveConflict("account-a",id,2,reviewed.revision,body("Lokal"))}
        store.resolveConflict("account-a",id,3,reviewed.revision,body("Lokal diperiksa").put("reason","Koreksi sintetis").put("reference_policy","preserve"))
        val next=store.next("account-a")!!
        assertNotEquals(original.id,next.id);assertEquals(3L,next.envelope.getLong("base_version"));assertEquals("update",next.envelope.getString("action"))
        assertEquals(original.hash,store.outbox("account-a").single {it.id==original.id}.hash)
        assertEquals("Lokal",store.archived("account-a",id).single().getString("notes"))
    }
    @Test fun editingDraftAfterComparisonRequiresAnotherReview() {
        val id=UUID.randomUUID().toString();conflict(id);val review=store.record("account-a",id)!!
        store.saveDraft("account-a",id,gh,body("Edit setelah dibandingkan"),review.revision)
        assertThrows(IllegalArgumentException::class.java) {store.resolveConflict("account-a",id,2,review.revision,null)}
        assertEquals("Edit setelah dibandingkan",store.record("account-a",id)!!.body.getString("notes"))
    }
    @Test fun filteringOccursBeforePaginationWithInclusiveWibDates() {
        val group=UUID.randomUUID().toString();val rows=JSONArray()
        repeat(120) {n -> val id=UUID.randomUUID().toString();val data=body("Baris $n").put("id",id).put("version",1).put("planting_group_id",group)
            .put("activity_type",if(n<105) "nutrition" else "general").put("occurred_at","2026-10-28T17:30:00Z").put("record_state",if(n==0) "cancelled" else "active")
            rows.put(JSONObject().put("entity_type","activity").put("entity_id",id).put("greenhouse_id",gh).put("version",1).put("tombstone",false).put("data",data)) }
        store.applyPull("account-a",page(rows))
        val filter=LocalHistoryFilter(group,"nutrition","2026-10-29","2026-10-29","active",gh,setOf(group))
        val first=store.records("account-a",50,filter=filter);val second=store.records("account-a",50,filter=filter,offset=50);val third=store.records("account-a",50,filter=filter,offset=100)
        assertEquals(50,first.size);assertEquals(50,second.size);assertEquals(4,third.size)
        assertEquals(104,(first+second+third).map {it.id}.toSet().size)
        assertTrue(store.records("account-a",filter=filter.copy(groups=emptySet())).isEmpty())
        assertTrue(store.records("account-a",filter=filter.copy(until="2026-10-28")).isEmpty())
    }
    @Test fun rejectedValidationRequiresExplicitReplacementAndKeepsOriginalEnvelope() {
        val id=UUID.randomUUID().toString();val row=store.saveAndQueue("account-a",id,gh,body("Ditolak"));val original=store.next("account-a")!!
        store.mark("account-a",original,SyncState.REJECTED,JSONObject().put("code","validation_failed"))
        assertThrows(IllegalArgumentException::class.java) {store.saveAndQueue("account-a",id,gh,body("Perbaikan"),row.revision)}
        store.saveAndQueue("account-a",id,gh,body("Perbaikan"),row.revision,replaceValidationRejected=true)
        val next=store.next("account-a")!!
        assertNotEquals(original.id,next.id);assertEquals("create",next.envelope.getString("action"))
        assertEquals(original.hash,store.outbox("account-a").single {it.id==original.id}.hash)
        assertEquals("Ditolak",store.archived("account-a",id).single().getString("notes"))
    }
    @Test fun aRejectionThatCannotBeResentCanBeDiscarded() {
        val id=UUID.randomUUID().toString();store.saveAndQueue("account-a",id,gh,body("Periode lama"));val original=store.next("account-a")!!
        // Still waiting: nothing to discard yet.
        assertThrows(IllegalArgumentException::class.java) {store.discardRejected("account-a",id,store.record("account-a",id)!!.revision)}
        store.mark("account-a",original,SyncState.REJECTED,JSONObject().put("code","running_period_changed"))
        val rejected=store.record("account-a",id)!!
        assertThrows(IllegalArgumentException::class.java) {store.discardRejected("account-a",id,rejected.revision+1)}
        store.discardRejected("account-a",id,rejected.revision)
        // Never accepted by the server: the record goes, and the "belum terkirim" count no longer sees its operation.
        assertNull(store.record("account-a",id))
        assertTrue(store.outbox("account-a").none {it.id==original.id})
        assertNull(store.next("account-a"))
    }
    @Test fun aDiscardedRejectedEditFallsBackToTheServerCopy() {
        val id=UUID.randomUUID().toString();store.saveAndQueue("account-a",id,gh,body("Asli"));val create=store.next("account-a")!!
        store.acknowledge("account-a",create.id,receipt(id,create.id,"Diterima"))
        val accepted=store.record("account-a",id)!!
        store.saveAndQueue("account-a",id,gh,body("Koreksi"),accepted.revision,accepted.serverVersion)
        val edit=store.next("account-a")!!;store.mark("account-a",edit,SyncState.REJECTED,JSONObject().put("code","running_period_changed"))
        store.discardRejected("account-a",id,store.record("account-a",id)!!.revision)
        val back=store.record("account-a",id)!!
        assertEquals(SyncState.ACCEPTED,back.syncState);assertEquals("Diterima",back.body.getString("notes"));assertEquals(1L,back.baseVersion)
        assertEquals("SUPERSEDED",store.outbox("account-a").single {it.id==edit.id}.state)
        assertEquals("Koreksi",store.archived("account-a",id).first().getString("notes"))
    }
    @Test fun demotedManagerCannotReadOrSendOldManagerRecords() {
        store.initialize("account-a",epoch,UserRole.MANAGER)
        val id=UUID.randomUUID().toString()
        store.queueAction("account-a",id,gh,"expense_categories",JSONObject().put("id",id).put("version",1).put("name","Kategori privat"),JSONObject().put("name","Perbaikan").put("reason","Uji"),"update",1)
        assertNotNull(store.next("account-a"));store.initialize("account-a",epoch,UserRole.WORKER)
        assertThrows(IllegalArgumentException::class.java) {store.record("account-a",id)}
        assertTrue(store.outbox("account-a").isEmpty());assertNull(store.next("account-a"))
        assertThrows(IllegalArgumentException::class.java) {store.saveDraft("account-a",UUID.randomUUID().toString(),gh,JSONObject(),kind="seasons")}
        store.initialize("account-a",epoch,UserRole.MANAGER);assertEquals(1,store.outbox("account-a").size)
    }
    @Test fun reviewedClosedSeasonRetryKeepsOriginalOperationAndPayload() {
        val id=UUID.randomUUID().toString();store.saveAndQueue("account-a",id,gh,body("Tertahan musim"));val original=store.next("account-a")!!
        store.mark("account-a",original,SyncState.REJECTED,JSONObject().put("code","season_closed"))
        assertNull(store.next("account-a"));store.retryClosedSeason("account-a",original.id)
        val retry=store.next("account-a")!!;assertEquals(original.id,retry.id);assertEquals(original.hash,retry.hash);assertEquals(original.envelope.toString(),retry.envelope.toString())
        store.mark("account-a",retry,SyncState.REJECTED,JSONObject().put("code","operation_conflict"))
        assertThrows(IllegalArgumentException::class.java) {store.retryClosedSeason("account-a",original.id)}
    }
    @Test fun aCrossKindUuidCollisionCannotOverwriteAnotherRecordOrAdvanceCursor() {
        store.initialize("account-a",epoch,UserRole.MANAGER);val id=UUID.randomUUID().toString()
        store.queueAction("account-a",id,gh,"seasons",JSONObject().put("id",id).put("version",1).put("name","Musim asli"),JSONObject().put("reason","Uji"),"close",1)
        val cursor=store.pullCursor("account-a")
        assertThrows(IllegalArgumentException::class.java) {store.applyPull("account-a",page(JSONArray().put(remote(id,2,"Collision"))).put("next_cursor","bad-cursor"))}
        assertEquals("seasons",store.record("account-a",id)!!.kind);assertEquals("Musim asli",store.record("account-a",id)!!.body.getString("name"))
        assertEquals(cursor,store.pullCursor("account-a"));assertNull(store.cachedOne("account-a","activity",id))
    }
    @Test fun harvestRawLocalFormAndValidatedOutboxPayloadAreAtomicAndStaySeparate() {
        val draft=HarvestDraft(greenhouseId=gh,groupId=UUID.randomUUID().toString(),items=listOf(HarvestLine(gradeId=UUID.randomUUID().toString(),fruitCount="10",weightKg="15,25")))
        store.saveAndQueue("account-a",draft.id,gh,draft.localJson(),kind="harvest",queuePayload=draft.payload())
        val op=store.next("account-a")!!
        assertEquals("harvest",op.envelope.getString("entity_type"));assertFalse(op.envelope.getJSONObject("payload").has("_local_form"))
        assertEquals("15.25",op.envelope.getJSONObject("payload").getJSONArray("items").getJSONObject(0).getString("weight_kg"))
        assertEquals("15,25",store.record("account-a",draft.id)!!.body.getJSONObject("_local_form").getJSONArray("items").getJSONObject(0).getString("weight_kg"))
        helper.close();helper=FinanceDatabase(context,name);store=LocalFinanceStore(helper,FixtureCipher())
        assertEquals(op.hash,store.next("account-a")!!.hash)
        assertTrue(store.records("account-a").isEmpty());assertEquals(draft.id,store.records("account-a",kind="harvest").single().id)
        val data=JSONObject(draft.payload().toString()).put("id",draft.id).put("version",1).put("recorded_by",UUID.randomUUID().toString())
        store.acknowledge("account-a",op.id,JSONObject().put("operation_id",op.id).put("entity_id",draft.id).put("version",1).put("data",data))
        assertEquals(SyncState.ACCEPTED,store.record("account-a",draft.id)!!.syncState)
    }
    @Test fun workerCanReadScopedHarvestBalanceAndAuditCacheWithoutManagerData() {
        val id=UUID.randomUUID().toString()
        val data=JSONObject().put("id",id).put("version",1).put("available_weight_kg","0.000000")
        val row=JSONObject().put("entity_type","harvest_balance").put("entity_id",id).put("greenhouse_id",gh).put("version",1).put("tombstone",false).put("data",data)
        store.applyPull("account-a",page(JSONArray().put(row)))
        assertEquals("0.000000",store.cachedOne("account-a","harvest_balance",id)!!.getString("available_weight_kg"))
        store.cacheAudit("account-a",id,gh,JSONObject().put("data",JSONArray()).put("fetched_at",1),"harvest_audit")
        assertNotNull(store.cachedOne("account-a","harvest_audit",id));assertNull(store.cachedOne("account-a","activity_audit",id))
        assertThrows(IllegalArgumentException::class.java) {store.cacheAudit("account-a",id,gh,JSONObject(),"expense_audit")}
        store.applyPull("account-a",page(scope=JSONArray()))
        assertNull(store.cachedOne("account-a","harvest_balance",id));assertNull(store.cachedOne("account-a","harvest_audit",id))
    }
    @Test fun harvestUsedBalanceRejectionRequiresReviewAndNewOperationWithoutRewritingTheRejectedPayload() {
        val draft=HarvestDraft(greenhouseId=gh,groupId=UUID.randomUUID().toString(),items=listOf(HarvestLine(gradeId=UUID.randomUUID().toString(),fruitCount="10",weightKg="15")))
        val data=draft.payload().put("id",draft.id).put("version",1)
        val row=JSONObject().put("entity_type","harvest").put("entity_id",draft.id).put("greenhouse_id",gh).put("version",1).put("tombstone",false).put("data",data)
        store.applyPull("account-a",page(JSONArray().put(row)))
        val old=store.record("account-a",draft.id)!!
        store.saveAndQueue("account-a",draft.id,gh,draft.copy(baseVersion=1,reason="Koreksi sintetis").payload(),old.revision,1,kind="harvest")
        val rejected=store.next("account-a")!!
        store.mark("account-a",rejected,SyncState.REJECTED,JSONObject().put("code","harvest_in_use"))
        val review=store.record("account-a",draft.id)!!
        assertThrows(IllegalArgumentException::class.java) {store.saveAndQueue("account-a",draft.id,gh,draft.payload(),review.revision,1,kind="harvest")}
        store.saveAndQueue("account-a",draft.id,gh,draft.copy(baseVersion=1,reason="Diperiksa ulang").payload(),review.revision,1,true,kind="harvest")
        val next=store.next("account-a")!!
        assertNotEquals(rejected.id,next.id);assertEquals(1L,next.envelope.getLong("base_version"))
        assertEquals(rejected.hash,store.outbox("account-a").single {it.id==rejected.id}.hash)
        assertEquals("SUPERSEDED",store.outbox("account-a").single {it.id==rejected.id}.state)
    }
    @Test fun revokedAssignmentKeepsLatestOwnedDraftButCannotQueueOrReadItsOldContext() {
        val ghRow=JSONObject().put("entity_type","greenhouses").put("entity_id",gh).put("greenhouse_id",gh).put("version",1).put("tombstone",false).put("data",JSONObject().put("id",gh).put("version",1).put("name","Known fixture GH"))
        store.applyPull("account-a",page(JSONArray().put(ghRow)))
        val id=UUID.randomUUID().toString();val first=store.saveDraft("account-a",id,gh,body("Sebelum dicabut"))
        store.applyPull("account-a",page(scope=JSONArray()))
        val saved=store.saveDraft("account-a",id,gh,body("Teks terakhir tetap disimpan"),first.revision)
        assertEquals(SyncState.SCOPE_REVOKED,saved.syncState);assertEquals("Teks terakhir tetap disimpan",saved.body.getString("notes"))
        assertThrows(IllegalArgumentException::class.java) {store.saveAndQueue("account-a",id,gh,body("Tidak boleh dikirim"),saved.revision)}
        val unsavedId=UUID.randomUUID().toString()
        val held=store.saveDraft("account-a",unsavedId,gh,body("Draf dimulai sebelum penugasan dicabut"))
        assertEquals(SyncState.SCOPE_REVOKED,held.syncState)
        assertTrue(store.records("account-a").isEmpty());assertNull(store.cachedOne("account-a","greenhouses",gh));assertNull(store.next("account-a"))
        val foreign=UUID.randomUUID().toString()
        assertThrows(IllegalArgumentException::class.java) {store.saveDraft("account-a",foreign,UUID.randomUUID().toString(),body("Unknown"))}
        assertNull(store.record("account-a",foreign))
    }
    @Test fun migrationTwoToCurrentKeepsCursorDraftAndOutbox() {
        val migrationName="finance-test-migration-${UUID.randomUUID()}.db"
        val id=UUID.randomUUID().toString();val op=UUID.randomUUID().toString()
        context.openOrCreateDatabase(migrationName,Context.MODE_PRIVATE,null).use {old ->
            FinanceDatabase.createVersionOne(old);old.execSQL("ALTER TABLE scope_metadata ADD COLUMN pull_cursor TEXT");old.version=2
            old.execSQL("INSERT INTO scope_metadata(scope,epoch,role,visible_greenhouses,pull_cursor) VALUES(?,?,?,?,?)",arrayOf("migrate",epoch,"worker","[]","cursor-v2"))
            old.execSQL("INSERT INTO scope_access(scope,greenhouse_id) VALUES(?,?)",arrayOf("migrate",gh))
            old.execSQL("INSERT INTO local_records(scope,entity_id,kind,greenhouse_id,revision,body,sync_state,updated_at) VALUES(?,?,?,?,?,?,?,?)",arrayOf<Any>("migrate",id,"activity",gh,1,body().toString(),"QUEUED",1))
            old.execSQL("INSERT INTO outbox(scope,operation_id,entity_id,local_revision,envelope,canonical_hash,state,created_at) VALUES(?,?,?,?,?,?,?,?)",arrayOf<Any>("migrate",op,id,1,"{}","fixture","QUEUED",1))
        }
        val upgraded=FinanceDatabase(context,migrationName)
        try {
            val migrated=LocalFinanceStore(upgraded,FixtureCipher())
            assertEquals("cursor-v2",migrated.pullCursor("migrate"));assertEquals(FinanceDatabase.VERSION,upgraded.readableDatabase.version)
            assertEquals(op,migrated.outbox("migrate").single().id)
            assertEquals(id,migrated.records("migrate",filter=LocalHistoryFilter(type="general")).single().id)
        } finally {upgraded.close();context.deleteDatabase(migrationName)}
    }
    @Test fun financialPullFiltersBeforePaginationKeepsIndependentBalanceAndGuardsDemotion() {
        store.initialize("account-a",epoch,UserRole.MANAGER)
        val source=UUID.randomUUID().toString();val target=UUID.randomUUID().toString();val allocation=UUID.randomUUID().toString();val balance=UUID.randomUUID().toString()
        fun row(kind:String,id:String,body:JSONObject,version:Int=1)=JSONObject().put("entity_type",kind).put("entity_id",id).put("greenhouse_id",gh).put("version",version).put("tombstone",false).put("data",body.put("id",id).put("version",version))
        val rows=JSONArray()
        repeat(65) {index -> val id=if(index==0) source else UUID.randomUUID().toString()
            rows.put(row("expense",id,JSONObject().put("greenhouse_id",gh).put("amount","100.01").put("paid_at",if(index==0) "2026-10-28T17:30:00Z" else "2026-10-30T08:00:00+07:00").put("record_state","active")))
        }
        val allocated=JSONObject().put("expense_id",source).put("season_id",target).put("amount","60.01").put("record_state","active").put("created_at","2026-10-30T00:00:00+07:00")
        rows.put(row("cost_allocation",allocation,allocated));rows.put(row("expense_balance",balance,JSONObject().put("expense_id",source).put("expense_version",1).put("available_amount","40.00")))
        store.applyPull("account-a",page(rows))
        assertEquals(source,store.records("account-a",limit=1,kind="expense",filter=LocalHistoryFilter(seasonId=target,from="2026-10-29",until="2026-10-29")).single().id)
        assertEquals(allocation,store.records("account-a",kind="cost_allocation",filter=LocalHistoryFilter(seasonId=target,expenseId=source)).single().id)
        assertNull(store.record("account-a",balance));assertEquals("40.00",store.cachedOne("account-a","expense_balance",balance)!!.getString("available_amount"))
        store.cacheAudit("account-a",source,gh,JSONObject().put("data",JSONArray()),"expense_audit")
        assertNotNull(store.cachedOne("account-a","expense_audit",source));assertEquals(setOf(target),store.allocationSeasons("account-a",source))
        store.applyPull("account-a",page(JSONArray().put(row("cost_allocation",allocation,JSONObject(allocated.toString()).put("record_state","cancelled"),2))))
        assertTrue(store.records("account-a",kind="expense",filter=LocalHistoryFilter(seasonId=target)).isEmpty());assertTrue(store.allocationSeasons("account-a",source).isEmpty())
        val queued=UUID.randomUUID().toString();store.saveAndQueue("account-a",queued,gh,JSONObject().put("amount","1.00"),kind="expense");val original=store.next("account-a")!!
        store.initialize("account-a",epoch,UserRole.WORKER)
        assertThrows(IllegalArgumentException::class.java) {store.record("account-a",source)}
        assertThrows(IllegalArgumentException::class.java) {store.cachedOne("account-a","expense_audit",source)}
        assertThrows(IllegalArgumentException::class.java) {store.cached("account-a","expense_balance")}
        assertNull(store.next("account-a"));assertTrue(store.outbox("account-a").isEmpty())
        store.initialize("account-a",epoch,UserRole.MANAGER)
        val held=store.outbox("account-a").single();assertEquals(original.id,held.id);assertEquals(original.hash,held.hash);assertEquals("SCOPE_REVOKED",held.state)
    }
    @Test fun migrationFourAndFiveToCurrentRetainsFinancialRawDraftOutboxCursorAndArchive() {
        for(priorVersion in listOf(4,5)) {
        val migrationName="finance-test-migration-${UUID.randomUUID()}.db";val id=UUID.randomUUID().toString();val operation=UUID.randomUUID().toString()
        val raw=JSONObject().put("amount","1,2,3").put("paid_at",JSONObject.NULL).put("_local_form",JSONObject().put("date","belum").put("amount","1,2,3"))
        context.openOrCreateDatabase(migrationName,Context.MODE_PRIVATE,null).use {old ->
            FinanceDatabase.createVersionOne(old);old.execSQL("ALTER TABLE scope_metadata ADD COLUMN pull_cursor TEXT")
            for(column in listOf("occurred_date","activity_type","group_id","record_state")) old.execSQL("ALTER TABLE local_records ADD COLUMN $column TEXT")
            old.execSQL("ALTER TABLE local_records ADD COLUMN indexed INTEGER NOT NULL DEFAULT 0");old.execSQL("ALTER TABLE local_records ADD COLUMN occurred_millis INTEGER")
            old.execSQL("CREATE INDEX local_history_filter ON local_records(scope,kind,group_id,occurred_date)")
            old.execSQL("CREATE TABLE local_record_revisions(scope TEXT NOT NULL,entity_id TEXT NOT NULL,revision INTEGER NOT NULL,kind TEXT NOT NULL,greenhouse_id TEXT NOT NULL,body TEXT NOT NULL,server_body TEXT,base_version INTEGER,server_version INTEGER,resolution TEXT NOT NULL,saved_at INTEGER NOT NULL,PRIMARY KEY(scope,entity_id,revision),FOREIGN KEY(scope,entity_id) REFERENCES local_records(scope,entity_id))")
            if(priorVersion==5) {
                old.execSQL("ALTER TABLE local_records ADD COLUMN season_id TEXT");old.execSQL("ALTER TABLE local_records ADD COLUMN expense_id TEXT")
                old.execSQL("CREATE INDEX local_cost_parent ON local_records(scope,kind,expense_id,season_id,record_state)")
            }
            old.version=priorVersion
            old.execSQL("INSERT INTO scope_metadata(scope,epoch,role,visible_greenhouses,pull_cursor) VALUES(?,?,?,?,?)",arrayOf("migrate",epoch,"manager",JSONArray().put(gh).toString(),"cursor-v4"))
            old.execSQL("INSERT INTO scope_access(scope,greenhouse_id) VALUES(?,?)",arrayOf("migrate",gh))
            old.execSQL("INSERT INTO local_records(scope,entity_id,kind,greenhouse_id,revision,body,sync_state,updated_at,indexed) VALUES(?,?,?,?,?,?,?,?,?)",arrayOf<Any>("migrate",id,"expense",gh,1,raw.toString(),"QUEUED",1,1))
            old.execSQL("INSERT INTO outbox(scope,operation_id,entity_id,local_revision,envelope,canonical_hash,state,created_at) VALUES(?,?,?,?,?,?,?,?)",arrayOf<Any>("migrate",operation,id,1,"{}","immutable-v4-hash","QUEUED",1))
            old.execSQL("INSERT INTO local_record_revisions(scope,entity_id,revision,kind,greenhouse_id,body,resolution,saved_at) VALUES(?,?,?,?,?,?,?,?)",arrayOf<Any>("migrate",id,1,"expense",gh,raw.toString(),"keep_local",1))
        }
        val upgraded=FinanceDatabase(context,migrationName)
        try {
            val migrated=LocalFinanceStore(upgraded,FixtureCipher());assertEquals(FinanceDatabase.VERSION,upgraded.readableDatabase.version);assertEquals("cursor-v4",migrated.pullCursor("migrate"))
            assertEquals(raw.toString(),migrated.records("migrate",kind="expense").single().body.toString())
            assertEquals(operation,migrated.outbox("migrate").single().id);assertEquals("immutable-v4-hash",migrated.outbox("migrate").single().hash)
            assertNull(migrated.outbox("migrate").single().blobId)
            assertEquals(raw.toString(),migrated.archived("migrate",id).single().toString());assertTrue(migrated.records("migrate",kind="expense",filter=LocalHistoryFilter(from="2026-10-29")).isEmpty())
        } finally {upgraded.close();context.deleteDatabase(migrationName)}
        }
    }
    @Test fun migrationThreeKeepsArchivedDraftAndOrdersByOccurrenceInsteadOfArrival() {
        val migrationName="finance-test-migration-${UUID.randomUUID()}.db";val id=UUID.randomUUID().toString();val older=UUID.randomUUID().toString()
        context.openOrCreateDatabase(migrationName,Context.MODE_PRIVATE,null).use {old ->
            FinanceDatabase.createVersionOne(old);old.execSQL("ALTER TABLE scope_metadata ADD COLUMN pull_cursor TEXT")
            for(column in listOf("occurred_date","activity_type","group_id","record_state")) old.execSQL("ALTER TABLE local_records ADD COLUMN $column TEXT")
            old.execSQL("ALTER TABLE local_records ADD COLUMN indexed INTEGER NOT NULL DEFAULT 0")
            old.execSQL("CREATE INDEX local_history_filter ON local_records(scope,kind,group_id,occurred_date)")
            old.execSQL("CREATE TABLE local_record_revisions(scope TEXT NOT NULL,entity_id TEXT NOT NULL,revision INTEGER NOT NULL,kind TEXT NOT NULL,greenhouse_id TEXT NOT NULL,body TEXT NOT NULL,server_body TEXT,base_version INTEGER,server_version INTEGER,resolution TEXT NOT NULL,saved_at INTEGER NOT NULL,PRIMARY KEY(scope,entity_id,revision),FOREIGN KEY(scope,entity_id) REFERENCES local_records(scope,entity_id))")
            old.version=3
            old.execSQL("INSERT INTO scope_metadata(scope,epoch,role,visible_greenhouses) VALUES(?,?,?,?)",arrayOf("migrate",epoch,"worker",JSONArray().put(gh).toString()))
            old.execSQL("INSERT INTO scope_access(scope,greenhouse_id) VALUES(?,?)",arrayOf("migrate",gh))
            for((recordId,time,arrival) in listOf(Triple(id,"2026-10-29T09:00:00+07:00",1),Triple(older,"2026-10-29T08:00:00+07:00",2)))
                old.execSQL("INSERT INTO local_records(scope,entity_id,kind,greenhouse_id,revision,body,sync_state,updated_at,indexed) VALUES(?,?,?,?,?,?,?,?,?)",arrayOf<Any>("migrate",recordId,"activity",gh,1,body().put("occurred_at",time).toString(),"LOCAL",arrival,1))
            old.execSQL("INSERT INTO local_record_revisions(scope,entity_id,revision,kind,greenhouse_id,body,resolution,saved_at) VALUES(?,?,?,?,?,?,?,?)",arrayOf<Any>("migrate",id,1,"activity",gh,body("Arsip v3 utuh").toString(),"keep_local",1))
        }
        val upgraded=FinanceDatabase(context,migrationName)
        try {
            val migrated=LocalFinanceStore(upgraded,FixtureCipher());assertEquals(FinanceDatabase.VERSION,upgraded.readableDatabase.version)
            assertEquals("Arsip v3 utuh",migrated.archived("migrate",id).single().getString("notes"))
            assertEquals(listOf(id,older),migrated.records("migrate").map {it.id})
        } finally {upgraded.close();context.deleteDatabase(migrationName)}
    }

    private fun farmRow(kind:String,id:String,version:Int=1)=JSONObject().put("entity_type",kind).put("entity_id",id).put("greenhouse_id",JSONObject.NULL)
        .put("version",version).put("tombstone",false).put("data",JSONObject().put("id",id).put("version",version).put("notes","Tingkat kebun"))
    @Test fun managerKeepsFarmLevelRecordFromFeed() {
        store.initialize("account-a",epoch,UserRole.MANAGER);val id=UUID.randomUUID().toString()
        store.applyPull("account-a",page(JSONArray().put(farmRow("sale",id))).put("next_cursor","farm-cursor"))
        assertEquals("Tingkat kebun",store.cachedOne("account-a","sale",id)!!.getString("notes"))
        assertEquals(1,store.cached("account-a","sale").size)
        assertEquals(FARM_SCOPE_GREENHOUSE,store.record("account-a",id)!!.greenhouseId)
        assertEquals(SyncState.ACCEPTED,store.record("account-a",id)!!.syncState)
        assertEquals("farm-cursor",store.pullCursor("account-a"))
        // Replaying the feed after the scope key changes (farm_rows=1) upserts instead of duplicating.
        store.applyPull("account-a",page(JSONArray().put(farmRow("sale",id))))
        assertEquals(1,store.cached("account-a","sale").size)
        assertEquals(1,store.records("account-a",kind="sale").size)
    }
    @Test fun acceptedRecordFollowsItsNewGreenhouseFromAnotherDevice() {
        store.initialize("account-a",epoch,UserRole.MANAGER);val id=UUID.randomUUID().toString();val gh2=UUID.randomUUID().toString()
        val scope=JSONArray().put(JSONObject().put("id",gh)).put(JSONObject().put("id",gh2))
        fun sale(owner:Any,version:Int)=JSONObject().put("entity_type","sale").put("entity_id",id).put("greenhouse_id",owner)
            .put("version",version).put("tombstone",false).put("data",JSONObject().put("id",id).put("version",version).put("notes","Penjualan"))
        store.applyPull("account-a",page(JSONArray().put(sale(gh,1)),scope))
        assertEquals(gh,store.record("account-a",id)!!.greenhouseId)
        // Another phone moves every line to GH2: the sale now belongs to GH2.
        store.applyPull("account-a",page(JSONArray().put(sale(gh2,2)),scope))
        assertEquals(gh2,store.record("account-a",id)!!.greenhouseId)
        // Then to lines in both greenhouses: a farm-level sale.
        store.applyPull("account-a",page(JSONArray().put(sale(JSONObject.NULL,3)),scope))
        assertEquals(FARM_SCOPE_GREENHOUSE,store.record("account-a",id)!!.greenhouseId)
    }
    @Test fun cachedRecordsOfRemovedGreenhouseAreDropped() {
        store.initialize("account-a",epoch,UserRole.MANAGER);val ghB=UUID.randomUUID().toString()
        val both=JSONArray().put(JSONObject().put("id",gh)).put(JSONObject().put("id",ghB))
        fun row(kind:String,owner:Any)=UUID.randomUUID().toString().let { id -> JSONObject().put("entity_type",kind).put("entity_id",id).put("greenhouse_id",owner)
            .put("version",1).put("tombstone",false).put("data",JSONObject().put("id",id).put("version",1).put("name","Fixture")) }
        store.applyPull("account-a",page(JSONArray().put(row("materials",gh)).put(row("materials",ghB)).put(row("varieties",ghB)).put(row("farm_season",JSONObject.NULL)),both))
        val draft=UUID.randomUUID().toString();store.saveDraft("account-a",draft,ghB,body("Draf GH yang dihapus"))
        fun cachedIn(owner:String)=helper.readableDatabase.rawQuery("SELECT COUNT(*) FROM cached_records WHERE scope=? AND greenhouse_id=? AND kind!='greenhouses'",arrayOf("account-a",owner)).use {it.moveToFirst();it.getInt(0)}
        assertEquals(2,cachedIn(ghB))

        // GH B was deleted on the server: it is gone from the scope of the next pull.
        store.applyPull("account-a",page(scope=JSONArray().put(JSONObject().put("id",gh))))

        assertEquals(0,cachedIn(ghB))
        assertEquals(1,cachedIn(gh))
        assertEquals(1,cachedIn(FARM_SCOPE_GREENHOUSE))
        assertEquals(SyncState.SCOPE_REVOKED,store.record("account-a",draft)!!.syncState)
    }
    @Test fun workerNeverSeesFarmLevelRecord() {
        val id=UUID.randomUUID().toString();val cursor=store.pullCursor("account-a")
        assertThrows(IllegalArgumentException::class.java) {store.applyPull("account-a",page(JSONArray().put(farmRow("seasons",id))).put("next_cursor","bad-cursor"))}
        assertNull(store.cachedOne("account-a","seasons",id));assertEquals(cursor,store.pullCursor("account-a"))
        // A manager demoted to worker loses farm rows right away, before the next pull.
        store.initialize("account-a",epoch,UserRole.MANAGER)
        store.applyPull("account-a",page(JSONArray().put(farmRow("seasons",id))))
        assertNotNull(store.cachedOne("account-a","seasons",id))
        store.initialize("account-a",epoch,UserRole.WORKER)
        assertNull(store.cachedOne("account-a","seasons",id))
        assertTrue(store.cached("account-a","seasons").isEmpty())
    }
    @Test fun managerVisibleGreenhousesNeverContainFarmSentinel() {
        store.initialize("account-a",epoch,UserRole.MANAGER)
        store.applyPull("account-a",page(JSONArray().put(farmRow("sale",UUID.randomUUID().toString()))))
        assertEquals(setOf(gh),store.visibleGreenhouses("account-a"))
        assertFalse(FARM_SCOPE_GREENHOUSE in store.visibleGreenhouses("account-a"))
        val snapshot=JSONObject().put("test","beranda")
        store.cacheManagerHome("account-a",gh,"2026-12",snapshot,epoch,setOf(gh))
        store.applyPull("account-a",page(JSONArray().put(farmRow("sale",UUID.randomUUID().toString()))))
        assertEquals("beranda",store.managerHomeCache("account-a",gh,"2026-12")?.getString("test"))
    }
    @Test fun managerSavesQueuesAndSendsFarmLevelSaleDraft() {
        store.initialize("account-a",epoch,UserRole.MANAGER);store.applyPull("account-a",page())
        val id=UUID.randomUUID().toString();val sale=JSONObject().put("farm_season_id",UUID.randomUUID().toString()).put("notes","Dua GH")
        val draft=store.saveDraft("account-a",id,FARM_SCOPE_GREENHOUSE,sale,kind="sale")
        assertEquals(FARM_SCOPE_GREENHOUSE,draft.greenhouseId)
        val queued=store.saveAndQueue("account-a",id,FARM_SCOPE_GREENHOUSE,sale,draft.revision,kind="sale")
        val op=store.next("account-a")!!;assertEquals(id,op.entityId)
        store.acknowledge("account-a",op.id,JSONObject().put("operation_id",op.id).put("entity_id",id).put("version",1).put("data",JSONObject(sale.toString()).put("id",id).put("version",1)))
        assertEquals(SyncState.ACCEPTED,store.record("account-a",id)!!.syncState);assertEquals(1L,queued.revision.let {store.record("account-a",id)!!.serverVersion})
        assertTrue(store.canAccess("account-a",FARM_SCOPE_GREENHOUSE))
        // A correction that leaves one greenhouse moves the sale from farm level to that greenhouse; an activity never moves.
        val moved=store.saveDraft("account-a",id,gh,sale,store.record("account-a",id)!!.revision,1,kind="sale")
        assertEquals(gh,moved.greenhouseId)
        val activity=UUID.randomUUID().toString();store.saveDraft("account-a",activity,gh,body())
        assertThrows(IllegalArgumentException::class.java) {store.saveDraft("account-a",activity,FARM_SCOPE_GREENHOUSE,body(),store.record("account-a",activity)!!.revision)}
        // A worker never gets the farm scope, so the same draft cannot be queued.
        store.initialize("account-a",epoch,UserRole.WORKER)
        assertFalse(store.canAccess("account-a",FARM_SCOPE_GREENHOUSE))
        assertTrue(store.canAccess("account-a",gh))
    }
    @Test fun seasonFilterIncludesGreenhouseLevelAndGroupRecords() {
        store.initialize("account-a",epoch,UserRole.MANAGER)
        val s1=UUID.randomUUID().toString();val s2=UUID.randomUUID().toString();val g1=UUID.randomUUID().toString();val g2=UUID.randomUUID().toString()
        fun row(kind:String,id:String,data:JSONObject)=JSONObject().put("entity_type",kind).put("entity_id",id).put("greenhouse_id",gh).put("version",1).put("tombstone",false)
            .put("data",data.put("id",id).put("version",1).put("record_state","active").put("occurred_at","2026-11-20T08:00:00+07:00"))
        val measureIn=UUID.randomUUID().toString();val measureOut=UUID.randomUUID().toString();val sprayIn=UUID.randomUUID().toString();val harvestIn=UUID.randomUUID().toString();val harvestOut=UUID.randomUUID().toString()
        store.applyPull("account-a",page(JSONArray()
            .put(row("activity",measureIn,JSONObject().put("season_id",s1).put("planting_group_id",JSONObject.NULL).put("activity_type","measurement")))
            .put(row("activity",measureOut,JSONObject().put("season_id",s2).put("planting_group_id",JSONObject.NULL).put("activity_type","measurement")))
            .put(row("activity",sprayIn,JSONObject().put("season_id",s1).put("planting_group_id",g1).put("activity_type","spray")))
            .put(row("harvest",harvestIn,JSONObject().put("planting_group_id",g1).put("items",JSONArray())))
            .put(row("harvest",harvestOut,JSONObject().put("planting_group_id",g2).put("items",JSONArray())))))
        val filter=LocalHistoryFilter(memberSeasons=setOf(s1),memberGroups=setOf(g1))
        assertEquals(setOf(measureIn,sprayIn),store.records("account-a",kind="activity",filter=filter).map {it.id}.toSet())
        assertEquals(setOf(harvestIn),store.records("account-a",kind="harvest",filter=filter).map {it.id}.toSet())
        // A farm season with no membership on this device shows nothing, not everything.
        assertTrue(store.records("account-a",kind="activity",filter=LocalHistoryFilter(memberSeasons=emptySet(),memberGroups=emptySet())).isEmpty())
        assertEquals(3,store.records("account-a",kind="activity").size)
    }
}
