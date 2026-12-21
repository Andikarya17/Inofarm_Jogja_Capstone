package com.inofarm.jogja

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.database.FinanceDatabase
import com.inofarm.jogja.core.database.LocalFinanceStore
import com.inofarm.jogja.core.network.FinanceApi
import com.inofarm.jogja.core.network.FinanceApiFailure
import com.inofarm.jogja.core.session.AccountScope
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.core.session.FinanceSessionVault
import com.inofarm.jogja.core.sync.FinanceSyncCoordinator
import kotlinx.coroutines.delay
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
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FinanceSyncCoordinatorTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="finance-test-sync-${UUID.randomUUID()}.db"
    private val pref="finance-test-session-${UUID.randomUUID()}"
    private val epoch=UUID.randomUUID().toString();private val gh=UUID.randomUUID().toString()
    private val scope=AccountScope("http://fixture.invalid/api/v2/",UUID.randomUUID().toString())
    private lateinit var helper: FinanceDatabase;private lateinit var store: LocalFinanceStore;private lateinit var vault: FinanceSessionVault
    @Before fun prepare() {
        assertTrue(context.packageName.endsWith(".finance") || context.packageName.endsWith(".finance.performance"))
        helper=FinanceDatabase(context,name);store=LocalFinanceStore(helper,FixtureCipher());vault=FinanceSessionVault(context,FixtureCipher(),pref)
        val ticket=vault.beginLogin();vault.save(ticket,FinanceSession(scope,"synthetic-token",Instant.now().plusSeconds(3600).toString(),"Sintetis",UserRole.WORKER))
        store.initialize(scope.key,epoch,UserRole.WORKER);store.applyPull(scope.key,page())
    }
    @After fun cleanup() { helper.close();context.deleteDatabase(name);context.getSharedPreferences(pref,0).edit().clear().commit() }
    private fun page()=JSONObject().put("sync_epoch",epoch).put("scope",JSONArray().put(JSONObject().put("id",gh))).put("data",JSONArray()).put("next_cursor","fixture").put("has_more",false)
    private fun queue(): String {
        val id=UUID.randomUUID().toString()
        store.saveAndQueue(scope.key,id,gh,JSONObject().put("planting_group_id",UUID.randomUUID().toString()).put("activity_type","general").put("occurred_at","2026-10-29T08:00:00+07:00").put("work_state","completed").put("materials",JSONArray()).put("notes","Antre sintetis"))
        return id
    }
    @Test fun responseLossRetriesIdenticalOperationAndAccountLogoutDoesNotDeleteQueue() = runBlocking {
        val id=queue();val original=store.next(scope.key)!!
        var commits=0;val receipts=mutableMapOf<String,JSONObject>();val attempts=mutableListOf<String>()
        val api=object : FinanceApi {
            override fun validateBase(base:String)=base
            override suspend fun request(base:String,token:String?,path:String,method:String,body:JSONObject?,query:Map<String,String>):JSONObject = when(path) {
                "sync/status" -> JSONObject().put("sync_epoch",epoch)
                "sync/changes" -> page()
                else -> {
                    val op=body!!;attempts+=op.toString();val key=op.getString("operation_id")
                    val receipt=receipts.getOrPut(key) { commits++;JSONObject().put("operation_id",key).put("entity_id",id).put("version",1).put("data",JSONObject(op.getJSONObject("payload").toString()).put("id",id).put("version",1)) }
                    if(attempts.size==1) throw IOException("Synthetic response loss after commit")
                    receipt
                }
            }
        }
        FinanceSyncCoordinator(api,vault,store).run()
        assertEquals(1,commits);assertEquals("QUEUED",store.outbox(scope.key).single().state)
        vault.logout();assertNotNull(store.record(scope.key,id));assertEquals(original.id,store.outbox(scope.key).single().id)
        val ticket=vault.beginLogin();vault.save(ticket,FinanceSession(scope,"new-synthetic-token",Instant.now().plusSeconds(3600).toString(),"Sintetis",UserRole.WORKER))
        delay(1100)
        FinanceSyncCoordinator(api,vault,store).run()
        assertEquals(1,commits);assertEquals(attempts[0],attempts[1]);assertEquals(SyncState.ACCEPTED,store.record(scope.key,id)!!.syncState)
    }
    @Test fun longFeedIsPulledToTheEndInOneRunBeforeTheQueueIsSent() = runBlocking {
        val id=queue();val pages=150;var pulled=0;var sentAfter=-1;val limits=mutableSetOf<String?>()
        val api=object : FinanceApi {
            override fun validateBase(base:String)=base
            override suspend fun request(base:String,token:String?,path:String,method:String,body:JSONObject?,query:Map<String,String>):JSONObject = when(path) {
                "sync/status" -> JSONObject().put("sync_epoch",epoch)
                "sync/changes" -> {limits+=query["limit"];pulled++;page().put("next_cursor","page-$pulled").put("has_more",pulled<pages)}
                else -> {
                    sentAfter=pulled
                    JSONObject().put("operation_id",body!!.getString("operation_id")).put("entity_id",id).put("version",1)
                        .put("data",JSONObject(body.getJSONObject("payload").toString()).put("id",id).put("version",1))
                }
            }
        }
        val outcome=FinanceSyncCoordinator(api,vault,store).run()
        assertEquals(1,outcome.accepted);assertEquals(pages,sentAfter);assertEquals(setOf<String?>("100"),limits)
        assertEquals(SyncState.ACCEPTED,store.record(scope.key,id)!!.syncState)
    }
    @Test fun feedThatDoesNotMoveStopsInsteadOfLooping() = runBlocking {
        val id=queue();var pulled=0
        val api=object : FinanceApi {
            override fun validateBase(base:String)=base
            override suspend fun request(base:String,token:String?,path:String,method:String,body:JSONObject?,query:Map<String,String>):JSONObject = when(path) {
                "sync/status" -> JSONObject().put("sync_epoch",epoch)
                else -> {pulled++;page().put("has_more",true)}
            }
        }
        assertTrue(runCatching {FinanceSyncCoordinator(api,vault,store).run()}.exceptionOrNull() is IllegalStateException)
        assertEquals(1,pulled);assertEquals("QUEUED",store.outbox(scope.key).single().state);assertNotNull(store.record(scope.key,id))
    }
    @Test fun oldAccountFailureCannotHoldNewAccountQueue() = runBlocking {
        val id=queue();val newScope=AccountScope(scope.server,UUID.randomUUID().toString())
        val api=object : FinanceApi {
            override fun validateBase(base:String)=base
            override suspend fun request(base:String,token:String?,path:String,method:String,body:JSONObject?,query:Map<String,String>):JSONObject {
                val ticket=vault.beginLogin();vault.save(ticket,FinanceSession(newScope,"other-synthetic-token",Instant.now().plusSeconds(3600).toString(),"B",UserRole.WORKER))
                store.initialize(newScope.key,epoch,UserRole.WORKER);store.applyPull(newScope.key,page())
                store.saveAndQueue(newScope.key,UUID.randomUUID().toString(),gh,JSONObject().put("notes","Akun B"))
                throw FinanceApiFailure(401,JSONObject().put("code","authentication_required"))
            }
        }
        FinanceSyncCoordinator(api,vault,store).run()
        assertEquals("QUEUED",store.outbox(newScope.key).single().state)
        assertEquals("QUEUED",store.outbox(scope.key).single().state)
        assertNotNull(store.record(scope.key,id));assertNull(store.record(newScope.key,id))
    }
    @Test fun mismatchedCanonicalHashIsHeldWithoutRewritingOrSendingTheOperation() = runBlocking {
        queue();val original=store.next(scope.key)!!;val legacyHash="0".repeat(64)
        helper.writableDatabase.execSQL("UPDATE outbox SET canonical_hash=? WHERE scope=? AND operation_id=?",arrayOf(legacyHash,scope.key,original.id))
        var mutations=0
        val api=object:FinanceApi {
            override fun validateBase(base:String)=base
            override suspend fun request(base:String,token:String?,path:String,method:String,body:JSONObject?,query:Map<String,String>):JSONObject=when(path) {
                "sync/status" -> JSONObject().put("sync_epoch",epoch)
                "sync/changes" -> page()
                else -> {mutations++;error("A mismatched operation must not be sent.")}
            }
        }
        val coordinator=FinanceSyncCoordinator(api,vault,store);coordinator.run();coordinator.run()
        val held=store.outbox(scope.key).single()
        assertEquals(0,mutations);assertEquals(original.id,held.id);assertEquals(legacyHash,held.hash)
        assertEquals(original.envelope.toString(),held.envelope.toString());assertEquals("REJECTED",held.state)
        assertEquals("canonical_hash_mismatch",held.error!!.getString("code"))
    }
    @Test fun currentProfileDemotionHoldsManagerQueueBeforeAnyMutation()=runBlocking {
        vault.save(vault.generation,vault.current!!.copy(role=UserRole.MANAGER))
        store.initialize(scope.key,epoch,UserRole.MANAGER)
        val id=UUID.randomUUID().toString()
        store.saveAndQueue(scope.key,id,gh,JSONObject().put("notes","Manager queue"),kind="expense")
        var mutations=0
        val api=object:FinanceApi {
            override fun validateBase(base:String)=base
            override suspend fun request(base:String,token:String?,path:String,method:String,body:JSONObject?,query:Map<String,String>):JSONObject=when(path) {
                "sync/status" -> JSONObject().put("schema_version","2").put("sync_epoch",epoch).put("user",JSONObject().put("id",scope.accountId).put("name","Nama baru").put("role","worker"))
                "sync/changes" -> page()
                else -> {mutations++;error("Manager operation must be held after demotion")}
            }
        }
        FinanceSyncCoordinator(api,vault,store).run()
        assertEquals(UserRole.WORKER,vault.current!!.role);assertEquals("Nama baru",vault.sessions.value!!.name);assertEquals(0,mutations)
        helper.readableDatabase.rawQuery("SELECT state FROM outbox WHERE entity_id=?",arrayOf(id)).use {assertTrue(it.moveToFirst());assertEquals("SCOPE_REVOKED",it.getString(0))}
        vault.save(vault.generation,vault.current!!.copy(role=UserRole.MANAGER));store.initialize(scope.key,epoch,UserRole.MANAGER)
        assertNotNull(store.record(scope.key,id))
    }
    @Test fun onlyManagerPullAsksForFarmRows()=runBlocking {
        val queries=mutableListOf<Map<String,String>>()
        fun api(role:String)=object:FinanceApi {
            override fun validateBase(base:String)=base
            override suspend fun request(base:String,token:String?,path:String,method:String,body:JSONObject?,query:Map<String,String>):JSONObject=when(path) {
                "sync/status" -> JSONObject().put("schema_version","2").put("sync_epoch",epoch).put("user",JSONObject().put("id",scope.accountId).put("name","Sintetis").put("role",role))
                "sync/changes" -> {queries+=query;page()}
                else -> error("No mutation expected")
            }
        }
        FinanceSyncCoordinator(api("worker"),vault,store).run()
        assertEquals("1",queries.single()["activity_reviews"]);assertFalse("farm_rows" in queries.single())
        queries.clear();FinanceSyncCoordinator(api("manager"),vault,store).run()
        assertEquals(UserRole.MANAGER,vault.current!!.role)
        assertEquals("1",queries.single()["farm_rows"]);assertEquals("1",queries.single()["activity_reviews"])
    }
    @Test fun foreignProfileCannotChangeLocalRoleOrSendTheQueue()=runBlocking {
        queue();var pulls=0
        val api=object:FinanceApi {
            override fun validateBase(base:String)=base
            override suspend fun request(base:String,token:String?,path:String,method:String,body:JSONObject?,query:Map<String,String>):JSONObject {
                if(path!="sync/status") pulls++
                return JSONObject().put("sync_epoch",epoch).put("user",JSONObject().put("id",UUID.randomUUID().toString()).put("name","Foreign").put("role","manager"))
            }
        }
        assertTrue(runCatching {FinanceSyncCoordinator(api,vault,store).run()}.isFailure)
        assertEquals(UserRole.WORKER,vault.current!!.role);assertEquals(0,pulls);assertEquals("QUEUED",store.outbox(scope.key).single().state)
    }
}
