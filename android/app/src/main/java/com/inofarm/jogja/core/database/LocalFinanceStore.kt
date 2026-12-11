package com.inofarm.jogja.core.database

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.contracts.WireContract
import com.inofarm.jogja.core.contracts.ReviewableRejections
import com.inofarm.jogja.core.session.PayloadCipher
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import com.inofarm.jogja.core.contracts.AttachmentContract
import com.inofarm.jogja.core.contracts.AttachmentBytes

/** greenhouse_id of farm-level rows (null on the wire, e.g. a sale spanning greenhouses). Managers only; never part of visibleGreenhouses. */
const val FARM_SCOPE_GREENHOUSE = "__farm__"

data class LocalRecord(val id: String, val kind: String, val greenhouseId: String, val revision: Long, val baseVersion: Long?, val serverVersion: Long?,
    val body: JSONObject, val serverBody: JSONObject?, val latestOperationId: String?, val syncState: SyncState, val error: JSONObject?)
data class QueuedOperation(val id: String, val entityId: String, val revision: Long, val envelope: JSONObject, val hash: String, val state: String, val attempts: Int, val error: JSONObject?,val blobId:String?=null)
/** [groupSeasons]: with a group filter, also keep greenhouse-level records (no group) of these seasons (17 Nov 2026). */
data class LocalHistoryFilter(val groupId:String?=null,val type:String?=null,val from:String?=null,val until:String?=null,val recordState:String?=null,val greenhouseId:String?=null,val groups:Set<String>?=null,val seasonId:String?=null,val expenseId:String?=null,val ownerId:String?=null,val scenarioId:String?=null,
    val groupSeasons:Set<String>?=null,val entryBatchId:String?=null,
    /** Fase 4 Riwayat per musim: records of these memberships (greenhouse-level rows) or of these planting groups. */
    val memberSeasons:Set<String>?=null,val memberGroups:Set<String>?=null)
/** One record of a multi-record entry: [body] is stored on the device, [payload] is sent. */
data class QueuedSection(val id:String,val body:JSONObject,val payload:JSONObject)
data class LocalBlob(val id:String,val entityId:String,val kind:String,val greenhouseId:String,val state:String,val body:JSONObject)
data class LocalDetail(val record:LocalRecord,val pending:List<QueuedOperation>,val archives:List<JSONObject>)

/** Blocking DAO. Repository invokes it on Dispatchers.IO. Every query binds account/server scope. */
class LocalFinanceStore(private val helper: FinanceDatabase, private val cipher: PayloadCipher, private val afterRecordWrite: () -> Unit = {}) {
    private val db get() = helper.writableDatabase
    private fun Cursor.string(key: String) = getString(getColumnIndexOrThrow(key))
    private fun Cursor.nullableString(key: String) = getColumnIndexOrThrow(key).let { if(isNull(it)) null else getString(it) }
    private fun Cursor.long(key: String) = getLong(getColumnIndexOrThrow(key))
    private fun Cursor.nullableLong(key: String) = getColumnIndexOrThrow(key).let { if(isNull(it)) null else getLong(it) }
    private fun values(vararg pairs: Pair<String, Any?>) = ContentValues().apply { pairs.forEach { (key,value) -> when(value) {
        null -> putNull(key); is String -> put(key,value); is Int -> put(key,value); is Long -> put(key,value); else -> error("Unsupported database value")
    } } }
    @Synchronized private fun <T> transaction(block: (SQLiteDatabase) -> T): T {
        val connection = db; connection.beginTransaction()
        try { return block(connection).also { connection.setTransactionSuccessful() } } finally { connection.endTransaction() }
    }
    private fun encrypt(scope: String, value: JSONObject?) = value?.let { cipher.encode(scope,it.toString()) }
    private fun decode(scope: String, value: String?) = value?.let { JSONObject(cipher.decode(scope,it)) }
    private fun Cursor.record(scope: String) = LocalRecord(string("entity_id"),string("kind"),string("greenhouse_id"),long("revision"),nullableLong("base_version"),nullableLong("server_version"),
        decode(scope,string("body"))!!,decode(scope,nullableString("server_body")),nullableString("latest_operation_id"),SyncState.valueOf(string("sync_state")),decode(scope,nullableString("error")))
    private fun Cursor.operation(scope: String) = QueuedOperation(string("operation_id"),string("entity_id"),long("local_revision"),decode(scope,string("envelope"))!!,
        string("canonical_hash"),string("state"),getInt(getColumnIndexOrThrow("attempts")),decode(scope,nullableString("error")),nullableString("blob_id"))

    fun initialize(scope: String, epoch: String, role: UserRole) = transaction { connection ->
        WireContract.uuid(epoch)
        val previous = connection.rawQuery("SELECT epoch FROM scope_metadata WHERE scope=?",arrayOf(scope)).use { if(it.moveToFirst()) it.getString(0) else null }
        if(previous == null) connection.insertOrThrow("scope_metadata",null,values("scope" to scope,"epoch" to epoch,"role" to role.wire,"visible_greenhouses" to "[]"))
        else {
            if(previous != epoch) {
                connection.update("outbox",values("state" to "EPOCH_REVIEW"),"scope=? AND state NOT IN ('ACCEPTED','SUPERSEDED')",arrayOf(scope))
                connection.execSQL("""INSERT OR IGNORE INTO local_record_revisions(scope,entity_id,revision,kind,greenhouse_id,body,server_body,base_version,server_version,resolution,saved_at)
                    SELECT scope,entity_id,revision,kind,greenhouse_id,body,server_body,base_version,server_version,'restore_epoch_changed',? FROM local_records WHERE scope=?""",arrayOf<Any>(System.currentTimeMillis(),scope))
                val cached=encrypt(scope,JSONObject().put("code","restore_cached_copy").put("message","Salinan lama diarsipkan. Menunggu data pemulihan."))
                connection.update("local_records",values("error" to cached),"scope=? AND sync_state='ACCEPTED'",arrayOf(scope))
                connection.update("local_records",values("sync_state" to "EPOCH_REVIEW","server_version" to null,"server_body" to null,"base_version" to null),"scope=?",arrayOf(scope))
                connection.delete("cached_records","scope=?",arrayOf(scope))
                connection.delete("manager_home_cache","scope=?",arrayOf(scope))
                connection.delete("scope_access","scope=?",arrayOf(scope))
                connection.update("scope_metadata",values("pull_cursor" to null,"visible_greenhouses" to "[]"),"scope=?",arrayOf(scope))
            }
            connection.update("scope_metadata",values("epoch" to epoch,"role" to role.wire),"scope=?",arrayOf(scope))
        }
        if(role == UserRole.WORKER) {
            connection.delete("scope_access","scope=? AND greenhouse_id=?",arrayOf(scope,FARM_SCOPE_GREENHOUSE))
            connection.delete("manager_home_cache","scope=?",arrayOf(scope))
            connection.delete("cached_records","scope=? AND kind NOT IN ('greenhouses','varieties','units','materials','grades','seasons','planting_groups','schedules','targets','activity','activity_review','harvest','harvest_review','activity_audit','harvest_audit','harvest_balance','activity_attachment','harvest_attachment','activity_attachment_policy','harvest_attachment_policy','activity_attachment_audit','harvest_attachment_audit','worker_harvest_progress')",arrayOf(scope))
            val reason=encrypt(scope,JSONObject().put("message","Peran Anda sekarang tidak bisa mengubah data ini. Catatan tetap tersimpan."))
            connection.execSQL("UPDATE outbox SET state='SCOPE_REVOKED',error=? WHERE scope=? AND state NOT IN ('ACCEPTED','SUPERSEDED','EPOCH_REVIEW') AND entity_id IN (SELECT entity_id FROM local_records WHERE scope=? AND kind NOT IN ('activity','harvest','activity_attachment','harvest_attachment'))",arrayOf(reason,scope,scope))
        }
    }
    fun epoch(scope: String): String? = db.rawQuery("SELECT epoch FROM scope_metadata WHERE scope=?",arrayOf(scope)).use { if(it.moveToFirst()) it.getString(0) else null }
    fun pullCursor(scope: String): String? = db.rawQuery("SELECT pull_cursor FROM scope_metadata WHERE scope=?",arrayOf(scope)).use { if(it.moveToFirst() && !it.isNull(0)) it.getString(0) else null }
    fun lastSyncedAt(scope:String):Long? = db.rawQuery("SELECT last_synced_at FROM scope_metadata WHERE scope=?",arrayOf(scope)).use {if(it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null}
    fun visibleGreenhouses(scope: String): Set<String> = db.rawQuery("SELECT visible_greenhouses FROM scope_metadata WHERE scope=?",arrayOf(scope)).use {
        if(!it.moveToFirst()) emptySet() else JSONArray(it.getString(0)).let { rows -> (0 until rows.length()).map(rows::getString).toSet() }
    }
    /** A record of [gh] is the account's: a visible greenhouse, or a farm-level record (sale across greenhouses) for a manager. */
    fun canAccess(scope: String, gh: String): Boolean = gh in visibleGreenhouses(scope) ||
        (gh == FARM_SCOPE_GREENHOUSE && db.rawQuery("SELECT role FROM scope_metadata WHERE scope=?",arrayOf(scope)).use {it.moveToFirst() && it.getString(0)==UserRole.MANAGER.wire})
    fun managerHomeCache(scope: String, selection: String, month: String): JSONObject? = transaction {
        requireKind(scope, "manager_home")
        db.rawQuery("SELECT body FROM manager_home_cache WHERE scope=? AND selection=? AND month=?",
            arrayOf(scope, selection, month)).use { if (it.moveToFirst()) decode(scope, it.getString(0)) else null }
    }
    fun cacheManagerHome(scope: String, selection: String, month: String, body: JSONObject, expectedEpoch: String, expectedIds: Set<String>) = transaction {
        requireKind(scope, "manager_home")
        if (epoch(scope) == expectedEpoch && visibleGreenhouses(scope) == expectedIds) {
            db.insertWithOnConflict("manager_home_cache", null,
                values("scope" to scope, "selection" to selection, "month" to month, "body" to encrypt(scope, body)),
                SQLiteDatabase.CONFLICT_REPLACE)
        }
    }
    fun invalidateManagerHome(scope: String) = transaction {
        db.delete("manager_home_cache", "scope=?", arrayOf(scope))
    }
    fun cacheWorkerHarvestProgress(scope: String, gh: String, group: String, body: JSONObject, expectedEpoch: String?) = transaction {
        requireKind(scope, "worker_harvest_progress")
        require(epoch(scope) == expectedEpoch && gh in visibleGreenhouses(scope)) { "Pilihan rekap berubah. Perbarui lagi." }
        db.insertWithOnConflict("cached_records", null,
            values("scope" to scope, "kind" to "worker_harvest_progress", "entity_id" to group, "greenhouse_id" to gh,
                "version" to 1, "tombstone" to 0, "body" to encrypt(scope, body)), SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun forgetWorkerHarvestProgress(scope: String, group: String) = transaction {
        db.delete("cached_records", "scope=? AND kind='worker_harvest_progress' AND entity_id=?", arrayOf(scope, group))
    }
    fun runningPeriodRequest(scope: String, gh: String): JSONObject? = transaction {
        requireMutationKind(scope, "greenhouses")
        require(gh in visibleGreenhouses(scope)) { "Akses greenhouse perlu diperiksa lagi." }
        db.rawQuery("SELECT body FROM running_period_requests WHERE scope=? AND greenhouse_id=?",
            arrayOf(scope, gh)).use { if (it.moveToFirst()) decode(scope, it.getString(0)) else null }
    }
    fun storeRunningPeriodRequest(scope: String, gh: String, operation: JSONObject): JSONObject = transaction {
        runningPeriodRequest(scope, gh)?.let { return@transaction it }
        require(operation.getString("sync_epoch") == epoch(scope)) { "Catatan kebun baru dipulihkan dari cadangan. Beberapa catatan perlu dicek." }
        db.insertOrThrow("running_period_requests", null, values("scope" to scope, "greenhouse_id" to gh, "body" to encrypt(scope, operation)))
        operation
    }
    fun finishRunningPeriodRequest(scope: String, gh: String, operation: JSONObject) = transaction {
        if (runningPeriodRequest(scope, gh)?.optString("operation_id") == operation.getString("operation_id")) {
            db.delete("running_period_requests", "scope=? AND greenhouse_id=?", arrayOf(scope, gh))
        }
    }
    /** The row waits to be sent and what waits is a cancel: for the manager it is already gone. */
    fun cancelQueued(scope:String,row:LocalRecord):Boolean = row.syncState==SyncState.QUEUED && row.latestOperationId?.let {id ->
        db.rawQuery("SELECT envelope FROM outbox WHERE scope=? AND operation_id=?",arrayOf(scope,id)).use {c -> c.moveToFirst() && decode(scope,c.getString(0))?.optString("action")=="cancel"}}==true
    fun record(scope: String, id: String): LocalRecord? = db.rawQuery("SELECT * FROM local_records WHERE scope=? AND entity_id=?",arrayOf(scope,id)).use { if(it.moveToFirst()) it.record(scope).also {row -> requireKind(scope,row.kind)} else null }
    /** Scan indexed candidates in bounded batches, independent of loaded history pages or the 1000-row UI cap. */
    /** [season]: one tank per greenhouse, so the group's season's greenhouse-level readings count too (17 Nov 2026). */
    fun latestMeasurement(scope:String,gh:String,group:String,today:LocalDate,queuedOnly:Boolean=false,season:String?=null):com.inofarm.jogja.feature.activities.domain.ManualMeasurement? = transaction {
        ensureIndexed(scope)
        var offset=0
        // Readings of one entry share their time; the one after injection is the latest (Inofarm, 20 Nov 2026).
        val tied=mutableListOf<com.inofarm.jogja.feature.activities.domain.ManualMeasurement>()
        while(true) {
            val rows=db.rawQuery("""SELECT * FROM local_records r WHERE scope=? AND greenhouse_id=? AND (group_id=? OR (group_id IS NULL AND season_id=?)) AND kind='activity'
                AND greenhouse_id IN (SELECT greenhouse_id FROM scope_access WHERE scope=?)
                AND sync_state IN ('ACCEPTED','QUEUED') ${if (queuedOnly) "AND sync_state='QUEUED'" else ""} AND record_state='active' AND occurred_date<=?
                ORDER BY occurred_millis DESC,entity_id DESC LIMIT 100 OFFSET ?""",arrayOf(scope,gh,group,season.orEmpty(),scope,today.toString(),offset.toString())).use {cursor -> buildList {while(cursor.moveToNext()) add(cursor.record(scope))}}
            for(row in rows) {
                if (cancelQueued(scope,row)) continue
                val pair = com.inofarm.jogja.feature.activities.domain.ManualMeasurement.from(row,today) ?: continue
                if (tied.isNotEmpty() && pair.at != tied[0].at) return@transaction com.inofarm.jogja.feature.activities.domain.ManualMeasurement.latestOf(tied)
                val decision = if (pair.queued) null else measurementDecision(scope, gh, row.id, row.serverVersion)
                if (decision != "invalid") tied += pair.copy(verification = decision ?: pair.verification)
            }
            if(rows.size<100) return@transaction com.inofarm.jogja.feature.activities.domain.ManualMeasurement.latestOf(tied)
            offset+=rows.size
        }
        @Suppress("UNREACHABLE_CODE") null
    }
    /**
     * The plant age as Inofarm last typed it in this greenhouse (K6, 17 Nov 2026): basis, day and when, from sent or
     * queued records only. Null when never typed; the computed age is not a fallback.
     */
    fun latestTypedAge(scope:String,gh:String):Triple<String,String,java.time.OffsetDateTime>? = transaction {
        ensureIndexed(scope)
        var offset=0
        while(true) {
            val rows=db.rawQuery("""SELECT * FROM local_records WHERE scope=? AND greenhouse_id=? AND kind='activity' AND record_state='active'
                AND greenhouse_id IN (SELECT greenhouse_id FROM scope_access WHERE scope=?) AND sync_state IN ('ACCEPTED','QUEUED')
                ORDER BY occurred_millis DESC,entity_id DESC LIMIT 100 OFFSET ?""",arrayOf(scope,gh,scope,offset.toString())).use {c -> buildList {while(c.moveToNext()) add(c.record(scope))}}
            for(row in rows) {
                val basis=row.body.optString("age_basis").takeIf {it=="hss" || it=="hst"} ?: continue
                val day=row.body.optString("age_day").takeUnless {it.isBlank() || it=="null"} ?: continue
                val at=runCatching {java.time.OffsetDateTime.parse(row.body.optString("occurred_at"))}.getOrNull() ?: continue
                return@transaction Triple(basis,day,at)
            }
            if(rows.size<100) return@transaction null
            offset+=rows.size
        }
        @Suppress("UNREACHABLE_CODE") null
    }
    private fun measurementDecision(scope: String, greenhouse: String, activity: String, version: Long?): String? =
        db.rawQuery("""SELECT c.body FROM local_records r JOIN cached_records c
            ON c.scope=r.scope AND c.kind=r.kind AND c.entity_id=r.entity_id
            WHERE r.scope=? AND r.kind='activity_review' AND r.owner_id=? AND c.greenhouse_id=? AND c.tombstone=0""",
            arrayOf(scope, activity, greenhouse)).use { rows ->
            while (rows.moveToNext()) {
                val review = decode(scope, rows.getString(0)) ?: continue
                if (review.optLong("activity_version") == version) return@use review.optString("decision")
            }
            null
        }
    private fun indexValues(body:JSONObject):ContentValues {
        val form=body.optJSONObject("_local_form")
        val timestamp=listOf("occurred_at","paid_at","created_at").firstNotNullOfOrNull {key -> body.optString(key).takeUnless {it.isBlank() || it=="null"}}
        val day=runCatching { if(form?.has("date")==true) LocalDate.parse(form.getString("date")).toString() else OffsetDateTime.parse(timestamp).atZoneSameInstant(ZoneId.of("Asia/Jakarta")).toLocalDate().toString() }.getOrNull()
        return values("occurred_date" to day,"activity_type" to (form?.optString("type") ?: body.optString("activity_type")).takeIf {it.isNotBlank()},
            "group_id" to (form?.optString("group_id") ?: body.optString("planting_group_id")).takeUnless {it.isBlank() || it=="null"},
            "record_state" to body.optString("record_state","active"),"occurred_millis" to runCatching {OffsetDateTime.parse(timestamp).toInstant().toEpochMilli()}.getOrNull(),
            "season_id" to (form?.optString("season_id") ?: body.optString("season_id")).takeUnless {it.isBlank() || it=="null"},
            "entry_batch_id" to (if(form?.optBoolean("entry")==true) form.optString("id") else (form?.optString("entry_batch_id") ?: body.optString("entry_batch_id"))).takeUnless {it.isNullOrBlank() || it=="null"},
            "expense_id" to (form?.optString("expense_id") ?: body.optString("expense_id")).takeIf {it.isNotBlank()},"asset_id" to (form?.optString("asset_id") ?: body.optString("asset_id")).takeIf {it.isNotBlank()},"scenario_id" to (form?.optString("scenario_id") ?: body.optString("scenario_id")).takeUnless {it.isBlank() || it=="null"},"owner_id" to body.optString("owner_id").ifBlank { body.optString("activity_id") }.ifBlank { body.optString("harvest_id") }.takeIf {it.isNotBlank()},"indexed" to 1)
    }
    private fun ensureIndexed(scope:String)=transaction {
        while(true) {
            val pending=db.rawQuery("SELECT entity_id,body FROM local_records WHERE scope=? AND indexed=0 LIMIT 100",arrayOf(scope)).use { rows -> buildList {while(rows.moveToNext()) add(rows.getString(0) to rows.getString(1))} }
            if(pending.isEmpty()) break
            pending.forEach { (id,body) -> db.update("local_records",indexValues(decode(scope,body)!!),"scope=? AND entity_id=?",arrayOf(scope,id)) }
        }
    }
    fun records(scope: String, limit: Int = 100,kind:String="activity",filter:LocalHistoryFilter=LocalHistoryFilter(),offset:Int=0): List<LocalRecord> {
        require(limit in 1..1000)
        require(offset>=0);requireKind(scope,kind);ensureIndexed(scope)
        val where=StringBuilder("scope=? AND greenhouse_id IN (SELECT greenhouse_id FROM scope_access WHERE scope=?) AND kind=?")
        val args=mutableListOf(scope,scope,kind)
        val seasons=filter.groupSeasons.orEmpty().toList()
        fun greenhouseLevel():String = if(seasons.isEmpty()) "" else " OR (group_id IS NULL AND season_id IN (${seasons.joinToString(",") {"?"}}))"
        filter.groupId?.let {where.append(" AND (group_id=?${greenhouseLevel()})");args.add(it);args.addAll(seasons)}
        for((column,value) in listOf("activity_type" to filter.type,"record_state" to filter.recordState,"entry_batch_id" to filter.entryBatchId)) if(value!=null) {where.append(" AND $column=?");args.add(value)}
        filter.greenhouseId?.let {where.append(" AND greenhouse_id=?");args.add(it)}
        filter.expenseId?.let {where.append(" AND expense_id=?");args.add(it)}
        filter.ownerId?.let {where.append(" AND owner_id=?");args.add(it)}
        filter.scenarioId?.let {where.append(" AND scenario_id=?");args.add(it)}
        filter.seasonId?.let {season ->
            if(kind=="expense") {where.append(" AND entity_id IN (SELECT expense_id FROM local_records WHERE scope=? AND kind='cost_allocation' AND season_id=? AND record_state='active')");args.add(scope);args.add(season)}
            else if(kind=="asset") {where.append(" AND entity_id IN (SELECT asset_id FROM local_records WHERE scope=? AND kind='depreciation_allocation' AND season_id=? AND record_state='active')");args.add(scope);args.add(season)}
            else {where.append(" AND season_id=?");args.add(season)}
        }
        filter.groups?.let { groups ->
            require(groups.size<=1000)
            if(groups.isEmpty() && seasons.isEmpty()) where.append(" AND 0=1")
            else {where.append(" AND (group_id IN (${(groups.ifEmpty { setOf("") }).joinToString(",") {"?"}})${greenhouseLevel()})");args.addAll(groups.ifEmpty { setOf("") });args.addAll(seasons)}
        }
        if(filter.memberSeasons!=null || filter.memberGroups!=null) {
            val members=filter.memberSeasons.orEmpty().toList();val memberGroups=filter.memberGroups.orEmpty().toList()
            require(members.size+memberGroups.size<=1000)
            val parts=listOfNotNull(members.takeIf {it.isNotEmpty()}?.let {"season_id IN (${it.joinToString(",") {"?"}})"},
                memberGroups.takeIf {it.isNotEmpty()}?.let {"group_id IN (${it.joinToString(",") {"?"}})"})
            if(parts.isEmpty()) where.append(" AND 0=1") else {where.append(" AND (${parts.joinToString(" OR ")})");args.addAll(members);args.addAll(memberGroups)}
        }
        filter.from?.let {LocalDate.parse(it);where.append(" AND occurred_date>=?");args.add(it)}
        filter.until?.let {LocalDate.parse(it);where.append(" AND occurred_date<=?");args.add(it)}
        args.add(limit.toString());args.add(offset.toString())
        return db.rawQuery("SELECT * FROM local_records WHERE $where ORDER BY COALESCE(occurred_millis,updated_at) DESC,entity_id LIMIT ? OFFSET ?",args.toTypedArray()).use { rows -> buildList { while(rows.moveToNext()) add(rows.record(scope)) } }
    }
    private fun requireKind(scope:String,kind:String) {
        val role=db.rawQuery("SELECT role FROM scope_metadata WHERE scope=?",arrayOf(scope)).use {if(it.moveToFirst()) it.getString(0) else null}
        require(role=="manager" || kind in setOf("activity","activity_review","harvest","harvest_review","activity_audit","harvest_audit","harvest_balance","greenhouses","varieties","units","materials","grades","seasons","planting_groups","schedules","targets","activity_attachment","harvest_attachment","activity_attachment_policy","harvest_attachment_policy","activity_attachment_audit","harvest_attachment_audit","worker_harvest_progress")) {"Data ini hanya untuk pengelola."}
    }
    private fun requireMutationKind(scope:String,kind:String) {
        requireKind(scope,kind)
        if(kind !in setOf("activity","harvest","activity_attachment","harvest_attachment")) {
            val role=db.rawQuery("SELECT role FROM scope_metadata WHERE scope=?",arrayOf(scope)).use {if(it.moveToFirst()) it.getString(0) else null}
            require(role=="manager") {"Perubahan ini hanya untuk pengelola."}
        }
    }
    fun allocationSeasons(scope:String,expenseId:String):Set<String> {
        requireKind(scope,"cost_allocation");ensureIndexed(scope)
        return db.rawQuery("SELECT DISTINCT season_id FROM local_records WHERE scope=? AND kind='cost_allocation' AND expense_id=? AND record_state='active' AND season_id IS NOT NULL AND greenhouse_id IN (SELECT greenhouse_id FROM scope_access WHERE scope=?)",arrayOf(scope,expenseId,scope)).use {rows -> buildSet {while(rows.moveToNext()) add(rows.getString(0))}}
    }
    fun cached(scope: String, kind: String, greenhouse: String? = null, limit: Int = 100, offset: Int = 0): List<JSONObject> {
        require(limit in 1..1000)
        require(offset >= 0)
        requireKind(scope,kind)
        val args = mutableListOf(scope,kind,scope)
        val filter = if(greenhouse != null) { args.add(greenhouse); " AND greenhouse_id=?" } else ""
        args.add(limit.toString())
        args.add(offset.toString())
        return db.rawQuery("SELECT body FROM cached_records WHERE scope=? AND kind=? AND greenhouse_id IN (SELECT greenhouse_id FROM scope_access WHERE scope=?)$filter ORDER BY entity_id LIMIT ? OFFSET ?",args.toTypedArray()).use { rows -> buildList { while(rows.moveToNext()) add(decode(scope,rows.getString(0))!!) } }
    }

    fun cachedAll(scope: String, kind: String, greenhouse: String? = null): List<JSONObject> = transaction {
        buildList {
            do {
                val page = cached(scope, kind, greenhouse, limit = 1000, offset = size)
                addAll(page)
            } while (page.size == 1000)
        }
    }
    fun cachedOne(scope:String,kind:String,id:String):JSONObject? {
        requireKind(scope,kind)
        return db.rawQuery("SELECT body FROM cached_records WHERE scope=? AND kind=? AND entity_id=? AND greenhouse_id IN (SELECT greenhouse_id FROM scope_access WHERE scope=?)",arrayOf(scope,kind,id,scope)).use {if(it.moveToFirst()) decode(scope,it.getString(0)) else null}
    }
    fun blob(scope:String,id:String):LocalBlob? = db.rawQuery("SELECT * FROM local_blobs WHERE scope=? AND blob_id=?",arrayOf(scope,id)).use {rows ->
        if(!rows.moveToFirst()) null else {
            val kind=rows.string("kind");requireKind(scope,kind)
            LocalBlob(rows.string("blob_id"),rows.string("entity_id"),kind,rows.string("greenhouse_id"),rows.string("state"),decode(scope,rows.string("body"))!!)
        }
    }
    fun blobsFor(scope:String,id:String):List<LocalBlob> {
        val record=record(scope,id) ?: return emptyList();require(canAccess(scope,record.greenhouseId)) {"Greenhouse ini tidak lagi tersedia untuk akun Anda."}
        return db.rawQuery("SELECT blob_id FROM local_blobs WHERE scope=? AND entity_id=? ORDER BY updated_at DESC,blob_id",arrayOf(scope,id)).use {rows -> buildList {while(rows.moveToNext()) add(blob(scope,rows.getString(0))!!)}}
    }
    fun beginAttachmentCopy(scope:String,id:String,gh:String,kind:String,body:JSONObject,blobId:String,source:JSONObject):LocalRecord=transaction {
        require(kind in AttachmentContract.kinds);requireMutationKind(scope,kind);WireContract.uuid(blobId)
        require(record(scope,id)==null) {"Lampiran sudah ada. Pilih berkas sebagai lampiran baru."}
        val draft=JSONObject(body.toString()).put("_local_blob_id",blobId).put("_copy_state","COPYING")
        val saved=persistDraft(scope,id,gh,draft,null,kind=kind)
        db.insertOrThrow("local_blobs",null,values("scope" to scope,"blob_id" to blobId,"entity_id" to id,"kind" to kind,"greenhouse_id" to gh,"state" to "COPYING","body" to encrypt(scope,source),"updated_at" to System.currentTimeMillis()))
        saved
    }
    fun finishAttachmentCopy(scope:String,blobId:String,metadata:AttachmentBytes):LocalRecord=transaction {
        val blob=blob(scope,blobId) ?: error("Salinan berkas tidak ditemukan.");require(blob.state in setOf("COPYING","FAILED")) {"Salinan siap tidak dapat ditimpa."}
        val record=record(scope,blob.entityId)!!;if(blob.body.optString("copy_mode")!="download") require(record.latestOperationId==null) {"Salinan berkas sudah terikat pada catatan."}
        val details=JSONObject(blob.body.toString()).apply {metadata.json().keys().forEach {key -> put(key,metadata.json().get(key))}}
        db.update("local_blobs",values("state" to "READY","body" to encrypt(scope,details),"updated_at" to System.currentTimeMillis()),"scope=? AND blob_id=?",arrayOf(scope,blobId))
        if(blob.body.optString("copy_mode")=="download") {
            require(AttachmentBytes.parse(blob.body)==metadata) {"Berkas unduhan tidak cocok dengan data lampiran."}
            return@transaction record
        }
        val body=JSONObject(record.body.toString()).apply {metadata.json().keys().forEach {key -> put(key,metadata.json().get(key))}}.put("_copy_state","READY")
        val patch=values("body" to encrypt(scope,body),"revision" to record.revision+1,"error" to null,"updated_at" to System.currentTimeMillis());patch.putAll(indexValues(body))
        db.update("local_records",patch,"scope=? AND entity_id=?",arrayOf(scope,record.id));record(scope,record.id)!!
    }
    fun failAttachmentCopy(scope:String,blobId:String,message:String)=transaction {
        val blob=blob(scope,blobId) ?: return@transaction;require(blob.state!="READY")
        val details=JSONObject(blob.body.toString()).put("copy_error",message)
        db.update("local_blobs",values("state" to "FAILED","body" to encrypt(scope,details),"updated_at" to System.currentTimeMillis()),"scope=? AND blob_id=?",arrayOf(scope,blobId))
        if(blob.body.optString("copy_mode")=="download") return@transaction
        val record=record(scope,blob.entityId)!!
        db.update("local_records",values("body" to encrypt(scope,JSONObject(record.body.toString()).put("_copy_state","FAILED")),"error" to encrypt(scope,JSONObject().put("message",message))),"scope=? AND entity_id=?",arrayOf(scope,record.id))
    }
    fun cacheAttachmentPolicy(scope:String,ownerId:String,kind:String,gh:String,policy:JSONObject)=transaction {
        require(kind in AttachmentContract.kinds);requireKind(scope,kind);require(gh in visibleGreenhouses(scope))
        db.insertWithOnConflict("cached_records",null,values("scope" to scope,"kind" to kind+"_policy","entity_id" to ownerId,"greenhouse_id" to gh,"version" to policy.getLong("owner_version"),"tombstone" to 0,"body" to encrypt(scope,policy)),SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun beginAttachmentDownload(scope:String,id:String,blobId:String):LocalBlob=transaction {
        val record=record(scope,id) ?: error("Metadata berkas belum tersimpan.")
        require(record.kind in AttachmentContract.kinds && record.serverBody!=null && record.greenhouseId in visibleGreenhouses(scope))
        WireContract.uuid(blobId)
        val metadata=AttachmentBytes.parse(record.serverBody).json().put("copy_mode","download")
        db.insertOrThrow("local_blobs",null,values("scope" to scope,"blob_id" to blobId,"entity_id" to id,"kind" to record.kind,"greenhouse_id" to record.greenhouseId,"state" to "COPYING","body" to encrypt(scope,metadata),"updated_at" to System.currentTimeMillis()))
        blob(scope,blobId)!!
    }
    fun attachmentForm(scope:String,id:String):JSONObject? {
        val row=record(scope,id) ?: return null;require(row.kind in AttachmentContract.kinds);require(row.greenhouseId in visibleGreenhouses(scope))
        return db.rawQuery("SELECT body FROM local_attachment_forms WHERE scope=? AND entity_id=? AND submitted=0",arrayOf(scope,id)).use {if(it.moveToFirst()) decode(scope,it.getString(0)) else null}
    }
    fun saveAttachmentForm(scope:String,id:String,form:JSONObject)=transaction {
        val row=record(scope,id) ?: error("Lampiran tidak ditemukan.");require(row.kind in AttachmentContract.kinds);requireMutationKind(scope,row.kind)
        db.insertWithOnConflict("local_attachment_forms",null,values("scope" to scope,"entity_id" to id,"kind" to row.kind,"greenhouse_id" to row.greenhouseId,"body" to encrypt(scope,form),"submitted" to 0,"updated_at" to System.currentTimeMillis()),SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun queueAttachmentCancel(scope:String,id:String,reason:String,expectedRevision:Long):LocalRecord=transaction {
        val row=record(scope,id) ?: error("Lampiran tidak ditemukan.");require(row.kind in AttachmentContract.kinds && row.revision==expectedRevision && row.serverVersion!=null)
        val result=queueAction(scope,id,row.greenhouseId,row.kind,row.body,JSONObject().put("reason",reason),"cancel",row.serverVersion!!,expectedRevision)
        db.update("local_attachment_forms",values("submitted" to 1),"scope=? AND entity_id=?",arrayOf(scope,id));result
    }
    fun retryAttachment(scope:String,operationId:String)=transaction {
        val op=db.rawQuery("SELECT * FROM outbox WHERE scope=? AND operation_id=?",arrayOf(scope,operationId)).use {if(it.moveToFirst()) it.operation(scope) else null} ?: error("Catatan kiriman tidak ditemukan.")
        require(op.envelope.getString("entity_type") in AttachmentContract.kinds && op.state=="REJECTED" && op.error?.optString("code") in setOf("attachment_configuration_missing","attachment_limit_reached","season_closed","local_attachment_unavailable")) {"Penolakan ini perlu ditangani dengan cara lain."}
        require(op.envelope.getString("sync_epoch")==epoch(scope)) {"Catatan kebun baru dipulihkan dari cadangan. Beberapa catatan perlu dicek."}
        val row=record(scope,op.entityId)!!;requireMutationKind(scope,row.kind);require(canAccess(scope,row.greenhouseId))
        db.update("outbox",values("state" to "QUEUED","next_attempt_at" to 0L,"error" to null),"scope=? AND operation_id=?",arrayOf(scope,op.id))
        if(row.revision==op.revision) db.update("local_records",values("sync_state" to "QUEUED","error" to null),"scope=? AND entity_id=?",arrayOf(scope,row.id))
    }
    fun reviewAttachmentParent(scope:String,id:String,parentVersion:Long,expectedRevision:Long,blobId:String):LocalRecord=transaction {
        val row=record(scope,id) ?: error("Lampiran tidak ditemukan.");require(row.kind in AttachmentContract.kinds && row.revision==expectedRevision && parentVersion>0 && row.baseVersion==null)
        val pending=pending(scope,id)
        require(pending.isEmpty() || pending.all {it.state=="REJECTED" && it.error?.optString("code")=="parent_version_conflict"}) {"Catatan lama belum bisa diganti."}
        archive(scope,row,"review_attachment_parent_version")
        db.update("outbox",values("state" to "SUPERSEDED"),"scope=? AND entity_id=? AND state='REJECTED'",arrayOf(scope,id))
        val body=JSONObject(row.body.toString()).put("owner_version",parentVersion)
        val saved=persistDraft(scope,id,row.greenhouseId,body,row.revision,kind=row.kind)
        val payload=JSONObject().put("owner_type",body.getString("owner_type")).put("owner_id",body.getString("owner_id")).put("owner_version",parentVersion)
        AttachmentBytes.parse(body).json().let {data -> data.keys().forEach {payload.put(it,data.get(it))}}
        putQueued(scope,saved,"create",payload,blobId)
    }
    fun cacheAudit(scope:String,id:String,gh:String,body:JSONObject,kind:String="activity_audit")=transaction {
        require(kind in setOf("activity_audit","harvest_audit","expense_audit","cost_allocation_audit","sale_audit","asset_audit","depreciation_allocation_audit","activity_attachment_audit","harvest_attachment_audit","expense_attachment_audit","investment_scenario_audit"));requireKind(scope,kind);require(canAccess(scope,gh)) {"Greenhouse ini tidak lagi tersedia untuk akun Anda."}
        db.insertWithOnConflict("cached_records",null,values("scope" to scope,"kind" to kind,"entity_id" to id,"greenhouse_id" to gh,"version" to 1L,
            "tombstone" to 0,"body" to encrypt(scope,body)),SQLiteDatabase.CONFLICT_REPLACE)
    }
    /** New report consumers also materialize accepted cache rows received by an older client. */
    fun hydrateReportCache(scope:String,kind:String="season_report")=transaction {
        require(kind in setOf("season_report","investment_scenario","investment_report"));requireKind(scope,kind)
        while(true) {
            val rows=db.rawQuery("""SELECT c.entity_id,c.greenhouse_id,c.version,c.body,c.tombstone FROM cached_records c
                LEFT JOIN local_records r ON r.scope=c.scope AND r.entity_id=c.entity_id
                WHERE c.scope=? AND c.kind=? AND (c.tombstone=0 OR c.kind='investment_scenario') AND r.entity_id IS NULL
                AND c.greenhouse_id IN (SELECT greenhouse_id FROM scope_access WHERE scope=?) LIMIT 100""",arrayOf(scope,kind,scope)).use {cursor ->buildList {
                while(cursor.moveToNext()) add(listOf(cursor.getString(0),cursor.getString(1),cursor.getLong(2),cursor.getString(3),cursor.getInt(4)))
            }}
            if(rows.isEmpty()) break
            rows.forEach {row ->
                val id=row[0] as String;val gh=row[1] as String;val version=row[2] as Long
                val decoded=decode(scope,row[3] as String)!!
                val body=when(kind) {
                    "season_report" -> com.inofarm.jogja.core.contracts.SeasonReportContract.validate(decoded,true)
                    "investment_scenario" -> com.inofarm.jogja.core.contracts.InvestmentContract.scenario(decoded)
                    else -> com.inofarm.jogja.core.contracts.InvestmentContract.report(decoded,true)
                }
                require(body.getString("id")==id && body.getString("greenhouse_id")==gh && body.getLong("version")==version)
                require(row[4]==0 || kind=="investment_scenario" && body.getString("record_state")=="cancelled") {"Status histori skenario tidak konsisten."}
                val data=values("scope" to scope,"entity_id" to id,"kind" to kind,"greenhouse_id" to gh,"revision" to 1L,
                    "base_version" to version,"server_version" to version,"body" to encrypt(scope,body),"server_body" to encrypt(scope,body),"sync_state" to "ACCEPTED","updated_at" to System.currentTimeMillis())
                data.putAll(indexValues(body));db.insertOrThrow("local_records",null,data)
            }
        }
    }
    fun pendingForSeasonReport(scope:String,gh:String,season:String):Int {
        requireKind(scope,"season_report");ensureIndexed(scope)
        val groups=cached(scope,"planting_groups",gh,1000).filter {it.optString("season_id")==season}.map {it.getString("id")}.toSet()
        var count=0
        db.rawQuery("""SELECT r.* FROM local_records r WHERE r.scope=? AND r.greenhouse_id=?
            AND EXISTS(SELECT 1 FROM outbox o WHERE o.scope=r.scope AND o.entity_id=r.entity_id AND o.state NOT IN ('ACCEPTED','SUPERSEDED'))
            AND r.kind IN ('activity','harvest','expense','cost_allocation','sale','asset','depreciation_allocation')""",arrayOf(scope,gh)).use {cursor ->while(cursor.moveToNext()) {
                val row=cursor.record(scope);val body=row.body;val form=body.optJSONObject("_local_form") ?: body
                val related=when(row.kind) {
                    "activity","harvest" -> (form.optString("group_id").ifBlank {body.optString("planting_group_id")} in groups)
                    "asset" -> db.rawQuery("SELECT 1 FROM local_records WHERE scope=? AND kind='depreciation_allocation' AND asset_id=? AND season_id=? LIMIT 1",arrayOf(scope,row.id,season)).use {it.moveToFirst()}
                    "expense" -> db.rawQuery("""SELECT 1 FROM local_records WHERE scope=? AND season_id=? AND kind='cost_allocation' AND expense_id=?
                        UNION SELECT 1 FROM local_records d JOIN local_records a ON a.scope=d.scope AND a.entity_id=d.asset_id
                        WHERE d.scope=? AND d.season_id=? AND d.kind='depreciation_allocation' AND a.kind='asset' AND a.expense_id=? LIMIT 1""",arrayOf(scope,season,row.id,scope,season,row.id)).use {it.moveToFirst()}
                    else -> form.optString("season_id")==season
                }
                if(related) count++
            }}
        return count
    }
    fun cacheReportSources(scope:String,id:String,gh:String,body:JSONObject,kind:String="season_report")=transaction {
        require(kind in setOf("season_report","investment_report"));val sourceKind="${kind}_sources";requireKind(scope,sourceKind);WireContract.uuid(id)
        require(gh in visibleGreenhouses(scope));val row=record(scope,id) ?: error("Laporan belum tersimpan.")
        require(row.kind==kind && row.greenhouseId==gh)
        db.insertWithOnConflict("cached_records",null,values("scope" to scope,"kind" to sourceKind,"entity_id" to id,"greenhouse_id" to gh,
            "version" to 1L,"tombstone" to 0,"body" to encrypt(scope,body)),SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun outbox(scope: String, limit: Int = 100): List<QueuedOperation> {
        require(limit in 1..1000)
        return db.rawQuery("""SELECT * FROM outbox WHERE scope=? AND entity_id IN (SELECT entity_id FROM local_records WHERE scope=?
            AND (kind IN ('activity','harvest','activity_attachment','harvest_attachment') OR EXISTS(SELECT 1 FROM scope_metadata WHERE scope=? AND role='manager')))
            ORDER BY created_at DESC,operation_id LIMIT ?""",arrayOf(scope,scope,scope,limit.toString())).use {rows -> buildList {while(rows.moveToNext()) add(rows.operation(scope))}}
    }
    private fun persistDraft(scope: String, id: String, gh: String, body: JSONObject, expectedRevision: Long?, editingBaseVersion:Long?=null,kind:String="activity"): LocalRecord {
        requireKind(scope,kind)
        WireContract.uuid(id)
        val old = record(scope,id)
        val visible=canAccess(scope,gh)
        val known=visible || old?.greenhouseId==gh || db.rawQuery("SELECT 1 FROM cached_records WHERE scope=? AND kind='greenhouses' AND entity_id=?",arrayOf(scope,gh)).use {it.moveToFirst()}
        require(known) {"Greenhouse belum pernah tersedia untuk akun ini."}
        // A farm-season sale may gain or lose a greenhouse when corrected (one GH <-> farm level); other records never move.
        require(old==null || old.greenhouseId==gh || (kind=="sale" && old.kind=="sale" && canAccess(scope,old.greenhouseId))) { "Greenhouse catatan tidak dapat dipindah." }
        require(old==null || old.kind==kind) {"Jenis catatan tidak dapat diganti."}
        require(if(old == null) expectedRevision == null else expectedRevision == old.revision) { "Draf berubah. Perbarui sebelum menyimpan." }
        val revision = (old?.revision ?: 0) + 1
        val base = if(old?.syncState == SyncState.ACCEPTED) editingBaseVersion ?: old.serverVersion else old?.baseVersion
        val held=old?.syncState?.takeIf {it==SyncState.EPOCH_REVIEW} ?: if(!visible) SyncState.SCOPE_REVOKED else old?.syncState?.takeIf {it==SyncState.SCOPE_REVOKED}
        val heldError=if(!visible) JSONObject().put("message","Greenhouse ini tidak lagi tersedia untuk akun Anda. Draf tersimpan di perangkat dan belum dikirim.") else old?.error
        val data = values("scope" to scope,"entity_id" to id,"kind" to kind,"greenhouse_id" to gh,"revision" to revision,
            "base_version" to base,"server_version" to old?.serverVersion,"body" to encrypt(scope,body),"server_body" to encrypt(scope,old?.serverBody),
            "latest_operation_id" to old?.latestOperationId,"sync_state" to (held?.name ?: "LOCAL"),"error" to if(held != null) encrypt(scope,heldError) else null,"updated_at" to System.currentTimeMillis())
        data.putAll(indexValues(body))
        if(old == null) db.insertOrThrow("local_records",null,data) else db.update("local_records",data,"scope=? AND entity_id=?",arrayOf(scope,id))
        return record(scope,id)!!
    }
    fun saveDraft(scope: String, id: String, gh: String, body: JSONObject, expectedRevision: Long? = null, editingBaseVersion:Long?=null,kind:String="activity"): LocalRecord = transaction {
        requireMutationKind(scope,kind)
        persistDraft(scope,id,gh,body,expectedRevision,editingBaseVersion,kind)
    }
    fun saveAndQueue(scope: String, id: String, gh: String, body: JSONObject, expectedRevision: Long? = null, editingBaseVersion:Long?=null,replaceValidationRejected:Boolean=false,kind:String="activity",queuePayload:JSONObject?=null,blobId:String?=null): LocalRecord = transaction {
        require(record(scope,id)?.syncState !in setOf(SyncState.EPOCH_REVIEW,SyncState.SCOPE_REVOKED)) { "Catatan ditahan karena data dipulihkan atau akses berubah. Draf tetap tersimpan." }
        val pending=pending(scope,id)
        if(replaceValidationRejected) {
            require(pending.isNotEmpty() && pending.all {it.state=="REJECTED" && ReviewableRejections.mayReplace(kind,it.error?.optString("code"),it.envelope.optString("action"))}) {"Penolakan ini tidak dapat diganti tanpa rekonsiliasi."}
            record(scope,id)?.let {archive(scope,it,"replace_reviewed_rejection")}
            db.update("outbox",values("state" to "SUPERSEDED"),"scope=? AND entity_id=? AND state='REJECTED'",arrayOf(scope,id))
        } else require(pending.isEmpty()) { "Kiriman sebelumnya untuk catatan ini masih menunggu atau ditolak. Buka catatannya di Riwayat untuk mengirim ulang atau membuangnya." }
        val saved = persistDraft(scope,id,gh,body,expectedRevision,editingBaseVersion,kind)
        afterRecordWrite()
        putQueued(scope,saved,if(saved.baseVersion==null) "create" else "update",queuePayload ?: body,blobId)
    }
    /**
     * One greenhouse entry becomes several activity records queued together: every record and operation, or none.
     * The entry's own local draft goes away in the same transaction; it was never sent. [sections] are id to payload.
     */
    fun queueEntry(scope:String,entryId:String,gh:String,sections:List<QueuedSection>,expectedEntryRevision:Long?,kind:String="activity"):List<LocalRecord> = transaction {
        requireMutationKind(scope,kind)
        require(sections.isNotEmpty()) {"Isian belum punya bagian yang terisi."}
        val entry=record(scope,entryId)
        if(entry!=null) require(entry.kind==kind && entry.syncState==SyncState.LOCAL && entry.revision==expectedEntryRevision && entry.latestOperationId==null) {"Draf berubah. Perbarui sebelum mengirim."}
        else require(expectedEntryRevision==null) {"Draf berubah. Perbarui sebelum mengirim."}
        // A section may reuse the entry's own draft record (a harvest form is the first variety's record).
        val queued=sections.map { section ->
            val reuse=section.id==entryId && entry!=null
            require(reuse || record(scope,section.id)==null) {"Isian ini sudah tersimpan untuk dikirim."}
            val saved=persistDraft(scope,section.id,gh,section.body,if(reuse) expectedEntryRevision else null,null,kind)
            putQueued(scope,saved,"create",section.payload)
        }
        if(entry!=null && sections.none { it.id==entryId }) {
            db.delete("local_record_revisions","scope=? AND entity_id=?",arrayOf(scope,entryId))
            db.delete("local_records","scope=? AND entity_id=?",arrayOf(scope,entryId))
        }
        afterRecordWrite()
        queued
    }
    /**
     * "Ubah" on an entry saved earlier (revisi pengguna 11 Des 2026): changed sections are updated, new sections are
     * created with the same entry_batch_id and sections taken out are cancelled, all queued in one local transaction.
     * [updates] and [cancels] carry the server version each operation is based on. The entry's local draft goes away.
     */
    fun queueEntryEdit(scope:String,entryId:String,gh:String,expectedEntryRevision:Long?,updates:List<Pair<QueuedSection,Long>>,
                       creates:List<QueuedSection>,cancels:List<Pair<QueuedSection,Long>>,kind:String="activity"):List<LocalRecord> = transaction {
        requireMutationKind(scope,kind)
        require(updates.isNotEmpty() || creates.isNotEmpty() || cancels.isNotEmpty()) {"Belum ada yang diubah."}
        val entry=record(scope,entryId)
        if(entry!=null) require(entry.kind==kind && entry.syncState==SyncState.LOCAL && entry.revision==expectedEntryRevision && entry.latestOperationId==null) {"Draf berubah. Perbarui sebelum mengirim."}
        else require(expectedEntryRevision==null) {"Draf berubah. Perbarui sebelum mengirim."}
        fun current(id:String,version:Long):LocalRecord {
            val old=record(scope,id) ?: error("Bagian isian ini belum ada di HP. Tarik layar ke bawah, lalu coba lagi.")
            require(old.kind==kind && old.syncState==SyncState.ACCEPTED && pending(scope,id).isEmpty() && old.serverVersion==version) {"Isian ini berubah sejak dibuka. Tutup, perbarui, lalu ubah lagi."}
            return old
        }
        val queued=mutableListOf<LocalRecord>()
        updates.forEach { (section,version) ->
            val old=current(section.id,version)
            val saved=persistDraft(scope,section.id,gh,section.body,old.revision,version,kind)
            queued+=putQueued(scope,saved,"update",section.payload)
        }
        creates.forEach { section ->
            require(record(scope,section.id)==null) {"Isian ini sudah tersimpan untuk dikirim."}
            val saved=persistDraft(scope,section.id,gh,section.body,null,null,kind)
            queued+=putQueued(scope,saved,"create",section.payload)
        }
        cancels.forEach { (section,version) ->
            val old=current(section.id,version)
            archive(scope,old,"cancel")
            val saved=persistDraft(scope,section.id,gh,old.body,old.revision,version,kind)
            queued+=putQueued(scope,saved,"cancel",section.payload)
        }
        if(entry!=null) {
            db.delete("local_record_revisions","scope=? AND entity_id=?",arrayOf(scope,entryId))
            db.delete("local_records","scope=? AND entity_id=?",arrayOf(scope,entryId))
        }
        afterRecordWrite()
        queued
    }
    private fun putQueued(scope:String,saved:LocalRecord,action:String,payload:JSONObject,blobId:String?=null):LocalRecord {
        requireMutationKind(scope,saved.kind)
        require(canAccess(scope,saved.greenhouseId) && saved.syncState !in setOf(SyncState.SCOPE_REVOKED,SyncState.EPOCH_REVIEW)) {"Draf tersimpan di perangkat. Akses atau data pemulihan perlu dicek sebelum dikirim."}
        require((action=="create" && saved.baseVersion==null) || (action!="create" && (saved.baseVersion ?: 0)>0)) {"Versi catatan tidak sesuai. Perbarui lalu coba lagi."}
        if(saved.kind in AttachmentContract.kinds) {
            require(action in setOf("create","cancel")) {"Berkas tidak bisa diganti. Tambahkan lampiran baru."}
            if(action=="create") {
                val blob=blobId?.let {blob(scope,it)} ?: error("Salinan berkas belum terikat pada catatan.")
                require(blob.entityId==saved.id && blob.kind==saved.kind && blob.greenhouseId==saved.greenhouseId && blob.state=="READY") {"Salinan berkas belum siap atau milik catatan lain."}
                val metadata=AttachmentBytes.parse(blob.body)
                require(metadata==AttachmentBytes.parse(payload)) {"Data lampiran tidak cocok dengan salinan berkas."}
            } else require(db.rawQuery("SELECT role FROM scope_metadata WHERE scope=?",arrayOf(scope)).use {it.moveToFirst() && it.getString(0)=="manager"}) {"Pembatalan lampiran hanya untuk pengelola."}
        } else require(blobId==null)
        val operationId=UUID.randomUUID().toString()
        val operation=JSONObject().put("schema_version","2").put("sync_epoch",epoch(scope) ?: error("Aplikasi belum memuat catatan terbaru. Tarik layar ke bawah, lalu coba lagi."))
            .put("operation_id",operationId).put("entity_id",saved.id).put("entity_type",saved.kind).put("action",action)
            .put("base_version",saved.baseVersion ?: JSONObject.NULL).put("payload",JSONObject(payload.toString()))
        db.insertOrThrow("outbox",null,values("scope" to scope,"operation_id" to operationId,"entity_id" to saved.id,"local_revision" to saved.revision,
            "envelope" to encrypt(scope,operation),"canonical_hash" to WireContract.hash(operation),"state" to "QUEUED","created_at" to System.currentTimeMillis(),"blob_id" to blobId))
        db.update("local_records",values("latest_operation_id" to operationId,"sync_state" to "QUEUED","error" to null),"scope=? AND entity_id=?",arrayOf(scope,saved.id))
        return record(scope,saved.id)!!
    }
    private fun archive(scope:String,current:LocalRecord,resolution:String) {
        db.insertWithOnConflict("local_record_revisions",null,values("scope" to scope,"entity_id" to current.id,"revision" to current.revision,"kind" to current.kind,
            "greenhouse_id" to current.greenhouseId,"body" to encrypt(scope,current.body),"server_body" to encrypt(scope,current.serverBody),
            "base_version" to current.baseVersion,"server_version" to current.serverVersion,"resolution" to resolution,"saved_at" to System.currentTimeMillis()),SQLiteDatabase.CONFLICT_IGNORE)
    }
    private fun pending(scope:String,id:String):List<QueuedOperation> = db.rawQuery("SELECT * FROM outbox WHERE scope=? AND entity_id=? AND state NOT IN ('ACCEPTED','SUPERSEDED')",arrayOf(scope,id)).use {rows -> buildList {while(rows.moveToNext()) add(rows.operation(scope))}}
    fun pendingFor(scope:String,id:String):List<QueuedOperation> {
        val record=record(scope,id) ?: return emptyList()
        require(canAccess(scope,record.greenhouseId)) {"Greenhouse ini tidak lagi tersedia untuk akun Anda."}
        return pending(scope,id)
    }
    fun detail(scope:String,id:String):LocalDetail?=transaction {
        val current=record(scope,id) ?: return@transaction null
        if(!canAccess(scope,current.greenhouseId)) return@transaction null
        LocalDetail(current,pending(scope,id),archived(scope,id))
    }
    fun queueAction(scope:String,id:String,gh:String,kind:String,body:JSONObject,payload:JSONObject,action:String,baseVersion:Long,expectedRevision:Long?=null,replaceValidationRejected:Boolean=false):LocalRecord = transaction {
        val outstanding=pending(scope,id);val old=record(scope,id)
        if(replaceValidationRejected) {
            require(kind=="investment_scenario" && action=="cancel" && outstanding.isNotEmpty() && outstanding.all {it.state=="REJECTED" && it.envelope.getString("action")==action && ReviewableRejections.mayReplace(kind,it.error?.optString("code"))}) {"Penolakan ini perlu rekonsiliasi lain."}
            old?.let {archive(scope,it,"replace_reviewed_rejection")}
            db.update("outbox",values("state" to "SUPERSEDED"),"scope=? AND entity_id=? AND state='REJECTED'",arrayOf(scope,id))
        } else require(outstanding.isEmpty()) {"Catatan sebelumnya masih menunggu atau perlu dicek."}
        val savedCancel=old!=null && kind=="investment_scenario" && action=="cancel" && old.body.has("_local_cancel") && old.serverBody!=null &&
            old.syncState in setOf(SyncState.LOCAL,SyncState.REJECTED) && WireContract.hash(JSONObject(old.body.toString()).apply {remove("_local_cancel")})==WireContract.hash(old.serverBody)
        require(old==null || old.syncState==SyncState.ACCEPTED || savedCancel) {"Selesaikan draf atau perubahan yang bentrok sebelum tindakan ini."}
        if(old!=null && !replaceValidationRejected) archive(scope,old,action)
        val saved=persistDraft(scope,id,gh,body,expectedRevision,baseVersion,kind)
        if(saved.baseVersion==null) db.update("local_records",values("base_version" to baseVersion,"server_version" to baseVersion,"server_body" to encrypt(scope,body)),"scope=? AND entity_id=?",arrayOf(scope,id))
        putQueued(scope,record(scope,id)!!,action,payload)
    }
    /**
     * Undoes the autosaved edits of a form the user cancelled, so "Batal" leaves no draft behind. [origin] is the row as
     * it was when the form opened (null for a new record). Anything queued since then belongs to the outbox and stays.
     */
    fun restoreDraft(scope:String,id:String,origin:LocalRecord?) = transaction {
        val current=record(scope,id) ?: return@transaction
        requireMutationKind(scope,current.kind)
        if(current.syncState!=SyncState.LOCAL || current.latestOperationId!=origin?.latestOperationId) return@transaction
        if(origin==null) {
            val sent=db.rawQuery("SELECT 1 FROM outbox WHERE scope=? AND entity_id=?",arrayOf(scope,id)).use {it.moveToFirst()}
            if(sent) return@transaction
            db.delete("local_record_revisions","scope=? AND entity_id=?",arrayOf(scope,id))
            db.delete("local_records","scope=? AND entity_id=?",arrayOf(scope,id))
            return@transaction
        }
        archive(scope,current,"discard_local_edit")
        // An accepted record goes back to the server copy, which a pull may have refreshed while the form was open.
        val accepted=origin.syncState==SyncState.ACCEPTED && current.serverBody!=null
        val body=if(accepted) current.serverBody!! else origin.body
        val patch=values("body" to encrypt(scope,body),"revision" to current.revision+1,
            "base_version" to if(accepted) current.serverVersion else origin.baseVersion,"sync_state" to origin.syncState.name,
            "error" to encrypt(scope,origin.error),"updated_at" to System.currentTimeMillis())
        patch.putAll(indexValues(body))
        db.update("local_records",patch,"scope=? AND entity_id=?",arrayOf(scope,id))
    }
    /**
     * Drops a rejection that cannot be resent as it is (running period changed, record already gone on the server). A record
     * the server never accepted leaves the device with its operations, since nothing of it exists on the server; a rejected
     * edit falls back to the server copy and keeps the edit archived.
     */
    fun discardRejected(scope:String,id:String,expectedRevision:Long) = transaction {
        val current=record(scope,id) ?: error("Catatan tidak ditemukan.")
        requireMutationKind(scope,current.kind)
        require(current.kind !in AttachmentContract.kinds) {"Lampiran tidak bisa dibuang dari sini."}
        require(current.revision==expectedRevision && canAccess(scope,current.greenhouseId)) {"Catatan berubah. Perbarui lalu coba lagi."}
        val pending=pending(scope,id)
        require(pending.isNotEmpty() && pending.all {it.state=="REJECTED"}) {"Hanya isian yang ditolak yang bisa dibuang."}
        val server=current.serverBody
        if(current.serverVersion==null || server==null) {
            val args=arrayOf(scope,id)
            db.delete("outbox","scope=? AND entity_id=?",args)
            db.delete("local_record_revisions","scope=? AND entity_id=?",args)
            db.delete("local_records","scope=? AND entity_id=?",args)
        } else {
            archive(scope,current,"discard_rejected")
            db.update("outbox",values("state" to "SUPERSEDED"),"scope=? AND entity_id=? AND state='REJECTED'",arrayOf(scope,id))
            val patch=values("body" to encrypt(scope,server),"revision" to current.revision+1,"base_version" to current.serverVersion,
                "sync_state" to "ACCEPTED","latest_operation_id" to null,"error" to null,"updated_at" to System.currentTimeMillis())
            patch.putAll(indexValues(server))
            db.update("local_records",patch,"scope=? AND entity_id=?",arrayOf(scope,id))
        }
        afterRecordWrite()
    }
    fun discardInvestmentCancel(scope:String,id:String,expectedRevision:Long):LocalRecord = transaction {
        val current=record(scope,id) ?: error("Skenario tidak ditemukan.");requireMutationKind(scope,current.kind)
        require(current.kind=="investment_scenario" && current.revision==expectedRevision && current.greenhouseId in visibleGreenhouses(scope) && pending(scope,id).isEmpty())
        if(current.syncState==SyncState.ACCEPTED) return@transaction current
        require(current.syncState==SyncState.LOCAL && current.body.has("_local_cancel") && current.serverBody!=null)
        archive(scope,current,"discard_local_cancellation")
        val patch=values("body" to encrypt(scope,current.serverBody),"revision" to current.revision+1,"base_version" to current.serverVersion,"sync_state" to "ACCEPTED","error" to null,"updated_at" to System.currentTimeMillis());patch.putAll(indexValues(current.serverBody))
        db.update("local_records",patch,"scope=? AND entity_id=?",arrayOf(scope,id));record(scope,id)!!
    }
    fun resolveConflict(scope:String,id:String,reviewedVersion:Long,expectedRevision:Long,keepLocalPayload:JSONObject?):LocalRecord = transaction {
        val current=record(scope,id) ?: error("Catatan tidak ditemukan.")
        requireMutationKind(scope,current.kind)
        require(current.revision==expectedRevision) {"Draf berubah. Buka perbandingan lagi."}
        require(canAccess(scope,current.greenhouseId)) {"Greenhouse ini tidak lagi tersedia untuk akun Anda."}
        val pending=pending(scope,id)
        require(pending.isNotEmpty() && pending.all {it.state=="CONFLICT"}) {"Tidak ada perubahan bentrok yang bisa diselesaikan."}
        require(current.serverVersion==reviewedVersion && current.serverBody?.optLong("version")==reviewedVersion) {"Data ini baru diubah di perangkat lain. Perbarui lalu coba lagi."}
        archive(scope,current,if(keepLocalPayload==null) "use_server" else "keep_local")
        db.update("outbox",values("state" to "SUPERSEDED"),"scope=? AND entity_id=? AND state='CONFLICT'",arrayOf(scope,id))
        val body=keepLocalPayload ?: current.serverBody!!
        val patch=values("body" to encrypt(scope,body),"base_version" to reviewedVersion,"revision" to current.revision+1,"sync_state" to if(keepLocalPayload==null) "ACCEPTED" else "LOCAL",
            "error" to null,"latest_operation_id" to null,"updated_at" to System.currentTimeMillis());patch.putAll(indexValues(body))
        db.update("local_records",patch,"scope=? AND entity_id=?",arrayOf(scope,id))
        val result=record(scope,id)!!
        if(keepLocalPayload==null) result else putQueued(scope,result,"update",keepLocalPayload)
    }
    fun retryClosedSeason(scope:String,operationId:String) = transaction {
        val op=db.rawQuery("SELECT * FROM outbox WHERE scope=? AND operation_id=?",arrayOf(scope,operationId)).use {if(it.moveToFirst()) it.operation(scope) else null} ?: error("Catatan kiriman tidak ditemukan.")
        require(op.state=="REJECTED" && op.error?.optString("code")=="season_closed") {"Catatan ini perlu diperbaiki dengan cara lain."}
        require(op.envelope.getString("sync_epoch")==epoch(scope)) {"Catatan kebun baru dipulihkan dari cadangan. Beberapa catatan perlu dicek."}
        val row=record(scope,op.entityId)!!;require(canAccess(scope,row.greenhouseId)) {"Greenhouse ini tidak lagi tersedia untuk akun Anda."}
        db.update("outbox",values("state" to "QUEUED","next_attempt_at" to 0L,"error" to null),"scope=? AND operation_id=?",arrayOf(scope,operationId))
        if(row.revision==op.revision) db.update("local_records",values("sync_state" to "QUEUED","error" to null),"scope=? AND entity_id=?",arrayOf(scope,row.id))
    }
    fun archived(scope:String,id:String):List<JSONObject> {
        val current=record(scope,id) ?: return emptyList();requireKind(scope,current.kind)
        require(canAccess(scope,current.greenhouseId)) {"Greenhouse ini tidak lagi tersedia untuk akun Anda."}
        return db.rawQuery("SELECT body FROM local_record_revisions WHERE scope=? AND entity_id=? ORDER BY revision DESC LIMIT 100",arrayOf(scope,id)).use {rows -> buildList {while(rows.moveToNext()) add(decode(scope,rows.getString(0))!!)}}
    }
    fun next(scope: String, now: Long = System.currentTimeMillis()): QueuedOperation? = db.rawQuery("SELECT * FROM outbox WHERE scope=? AND state='QUEUED' AND next_attempt_at<=? ORDER BY created_at,operation_id",arrayOf(scope,now.toString())).use { rows ->
        var result:QueuedOperation?=null
        while(rows.moveToNext() && result==null) {val op=rows.operation(scope);if(runCatching {requireMutationKind(scope,op.envelope.getString("entity_type"))}.isSuccess) result=op}
        result
    }
    fun acknowledge(scope: String, id: String, receipt: JSONObject, historicalReview:JSONObject?=null) = transaction {
        val op = db.rawQuery("SELECT * FROM outbox WHERE scope=? AND operation_id=?",arrayOf(scope,id)).use { if(it.moveToFirst()) it.operation(scope) else null } ?: error("Konfirmasi kiriman tidak ditemukan.")
        if(historicalReview==null) require(op.envelope.getString("sync_epoch") == epoch(scope)) { "Konfirmasi berasal dari data sebelum pemulihan. Perlu dicek." }
        else {
            require(op.state in setOf("EPOCH_REVIEW","ACCEPTED") && record(scope,op.entityId)?.syncState==SyncState.EPOCH_REVIEW && op.envelope.getString("sync_epoch")!=epoch(scope))
            require(historicalReview.getString("sync_epoch")==epoch(scope) && historicalReview.getString("state")=="receipt_found")
            require(historicalReview.getString("operation_id")==id && historicalReview.getString("entity_id")==op.entityId && historicalReview.getString("request_hash")==op.hash && WireContract.hash(op.envelope)==op.hash)
            require(WireContract.hash(historicalReview.getJSONObject("receipt"))==WireContract.hash(receipt))
        }
        require(receipt.getString("operation_id") == id && receipt.getString("entity_id") == op.entityId && receipt.getLong("version") > 0) { "Konfirmasi kiriman tidak cocok dengan catatan." }
        val authoritative = receipt.getJSONObject("data"); require(authoritative.getString("id") == op.entityId)
        val version = receipt.getLong("version")
        require(authoritative.getLong("version")==version) {"Versi konfirmasi dan data tidak cocok."}
        val current = record(scope,op.entityId) ?: error("Catatan untuk konfirmasi tidak ditemukan.")
        db.update("outbox",values("state" to "ACCEPTED","error" to null),"scope=? AND operation_id=?",arrayOf(scope,id))
        val patch = values()
        if(version >= (current.serverVersion ?: 0)) { patch.put("server_version",version);patch.put("server_body",encrypt(scope,authoritative)) }
        if(current.latestOperationId == id && version>=(current.baseVersion ?: 0)) patch.put("base_version",version)
        val keepRecoveredCache=historicalReview!=null && current.error?.optString("code")=="restore_cached_copy" && WireContract.hash(current.body)!=WireContract.hash(authoritative)
        if(keepRecoveredCache && current.latestOperationId==id) {patch.put("sync_state","LOCAL");patch.putNull("error")}
        else if(current.revision == op.revision && current.latestOperationId == id && version >= (current.serverVersion ?: 0)) {
            patch.put("body",encrypt(scope,authoritative));patch.put("sync_state","ACCEPTED");patch.put("base_version",version);patch.putNull("error")
            patch.putAll(indexValues(authoritative))
        } else if(current.latestOperationId == id && current.revision != op.revision && (current.syncState != SyncState.EPOCH_REVIEW || historicalReview!=null)) patch.put("sync_state","LOCAL")
        else if(historicalReview!=null && current.latestOperationId==id && current.revision==op.revision && current.serverBody!=null && (current.serverVersion ?: 0)>version) {
            patch.put("body",encrypt(scope,current.serverBody));patch.put("sync_state","ACCEPTED");patch.put("base_version",current.serverVersion);patch.putNull("error")
        }
        if(patch.size() > 0) db.update("local_records",patch,"scope=? AND entity_id=?",arrayOf(scope,op.entityId))
    }
    fun mark(scope: String, op: QueuedOperation, state: SyncState, error: JSONObject, nextAttemptAt: Long = 0) = transaction {
        val changed=db.update("outbox",values("state" to state.name,"attempts" to op.attempts + 1,"next_attempt_at" to nextAttemptAt,"error" to encrypt(scope,error)),"scope=? AND operation_id=? AND state NOT IN ('ACCEPTED','SUPERSEDED')",arrayOf(scope,op.id))
        if(changed==0) return@transaction
        val record = record(scope,op.entityId)
        if(record?.latestOperationId == op.id) {
            val patch=values("error" to encrypt(scope,error))
            if(record.revision==op.revision || state in setOf(SyncState.AUTH_REQUIRED,SyncState.SCOPE_REVOKED,SyncState.EPOCH_REVIEW)) patch.put("sync_state",state.name)
            if(error.has("current_data") && !error.isNull("current_data") && error.optLong("current_version")>=(record.serverVersion ?: 0)) {
                val remote=error.getJSONObject("current_data")
                require(remote.getString("id")==op.entityId && remote.getLong("version")==error.getLong("current_version")) {"Data yang bentrok tidak cocok dengan catatan."}
                patch.put("server_body",encrypt(scope,remote));patch.put("server_version",error.getLong("current_version"))
            }
            db.update("local_records",patch,"scope=? AND entity_id=?",arrayOf(scope,op.entityId))
        }
    }
    fun resumeAuthentication(scope: String) = transaction {
        db.update("outbox",values("state" to "QUEUED","next_attempt_at" to 0L),"scope=? AND state='AUTH_REQUIRED'",arrayOf(scope))
        db.update("local_records",values("sync_state" to "QUEUED"),"scope=? AND sync_state='AUTH_REQUIRED'",arrayOf(scope))
    }
    fun hold(scope: String,state: SyncState,error: JSONObject) = transaction {
        require(state in setOf(SyncState.AUTH_REQUIRED,SyncState.SCOPE_REVOKED,SyncState.EPOCH_REVIEW))
        db.delete("manager_home_cache","scope=?",arrayOf(scope))
        db.update("outbox",values("state" to state.name,"error" to encrypt(scope,error)),"scope=? AND state NOT IN ('ACCEPTED','SUPERSEDED','EPOCH_REVIEW')",arrayOf(scope))
        db.update("local_records",values("sync_state" to state.name,"error" to encrypt(scope,error)),"scope=? AND latest_operation_id IN (SELECT operation_id FROM outbox WHERE scope=? AND state=?)",arrayOf(scope,scope,state.name))
    }
    fun applyPull(scope: String, page: JSONObject) = transaction {
        require(page.getString("sync_epoch") == epoch(scope)) { "Catatan kebun baru dipulihkan dari cadangan. Beberapa catatan perlu dicek." }
        val scopes=page.getJSONArray("scope");val visible=(0 until scopes.length()).map { scopes.getJSONObject(it).getString("id") }.toSet()
        if (visible != visibleGreenhouses(scope)) {
            db.delete("manager_home_cache", "scope=?", arrayOf(scope))
            db.delete("cached_records", "scope=? AND kind='worker_harvest_progress'", arrayOf(scope))
        }
        // scope_access gains the farm sentinel for managers; visible_greenhouses keeps only real greenhouse ids.
        val manager=db.rawQuery("SELECT role FROM scope_metadata WHERE scope=?",arrayOf(scope)).use {it.moveToFirst() && it.getString(0)==UserRole.MANAGER.wire}
        val access=if(manager) visible + FARM_SCOPE_GREENHOUSE else visible
        db.delete("scope_access","scope=?",arrayOf(scope))
        access.forEach { db.insertOrThrow("scope_access",null,values("scope" to scope,"greenhouse_id" to it)) }
        // A greenhouse gone from the scope (deleted, or no longer reachable) leaves no cached copies behind; drafts stay, held below.
        // Its own "greenhouses" row stays as the identity a draft begun before the change needs; every read filters it out by scope.
        db.delete("cached_records","scope=? AND kind!='greenhouses' AND greenhouse_id NOT IN (SELECT greenhouse_id FROM scope_access WHERE scope=?)",arrayOf(scope,scope))
        db.update("scope_metadata",values("visible_greenhouses" to JSONArray(visible.toList()).toString(),"pull_cursor" to page.getString("next_cursor"),"last_synced_at" to System.currentTimeMillis()),"scope=?",arrayOf(scope))
        val rows=page.getJSONArray("data")
        for(i in 0 until rows.length()) {
            val row=rows.getJSONObject(i);val kind=row.getString("entity_type");val id=row.getString("entity_id");val version=row.getLong("version")
            val gh=if(row.isNull("greenhouse_id")) FARM_SCOPE_GREENHOUSE else row.getString("greenhouse_id")
            require(gh in access) { "Data yang diterima di luar akses Anda. Perbarui lalu coba lagi." }
            requireKind(scope,kind)
            val existing=record(scope,id)
            require(existing==null || existing.kind==kind) {"ID catatan bentrok dengan jenis data lain. Pembaruan ditahan sampai dicek."}
            val old=db.rawQuery("SELECT version FROM cached_records WHERE scope=? AND kind=? AND entity_id=?",arrayOf(scope,kind,id)).use { if(it.moveToFirst()) it.getLong(0) else 0L }
            if(version > old) {
                db.insertWithOnConflict("cached_records",null,values("scope" to scope,"kind" to kind,"entity_id" to id,"greenhouse_id" to gh,"version" to version,
                    "tombstone" to if(row.getBoolean("tombstone")) 1 else 0,"body" to encrypt(scope,row.getJSONObject("data"))),SQLiteDatabase.CONFLICT_REPLACE)
                if(kind in setOf("activity","activity_review","harvest","harvest_review","expense","cost_allocation","sale","asset","depreciation_allocation") || kind in AttachmentContract.kinds || existing!=null) {
                    val local=existing;val body=row.getJSONObject("data")
                    if(local == null) {
                        val data=values("scope" to scope,"entity_id" to id,"kind" to kind,"greenhouse_id" to gh,"revision" to 1L,
                            "base_version" to version,"server_version" to version,"body" to encrypt(scope,body),"server_body" to encrypt(scope,body),"sync_state" to "ACCEPTED","updated_at" to System.currentTimeMillis());data.putAll(indexValues(body))
                        db.insertOrThrow("local_records",null,data)
                    }
                    else if(version > (local.serverVersion ?: 0)) {
                        val patch=values("server_version" to version,"server_body" to encrypt(scope,body))
                        // An accepted copy also takes the feed row's greenhouse: a sale moved to another greenhouse (or across
                        // greenhouses, the farm sentinel) on another phone is filed and scoped where the server now keeps it.
                        if(local.syncState == SyncState.ACCEPTED || (local.syncState==SyncState.EPOCH_REVIEW && local.error?.optString("code")=="restore_cached_copy" && pending(scope,id).isEmpty() && WireContract.hash(local.body)==WireContract.hash(body))) {patch.put("body",encrypt(scope,body));patch.put("base_version",version);patch.put("sync_state","ACCEPTED");patch.putNull("error");patch.put("greenhouse_id",gh);patch.putAll(indexValues(body))}
                        db.update("local_records",patch,"scope=? AND entity_id=?",arrayOf(scope,id))
                    }
                }
            }
        }
        val heldError=encrypt(scope,JSONObject().put("message","Greenhouse ini tidak lagi tersedia untuk akun Anda. Draf tetap tersimpan."))
        db.execSQL("""UPDATE outbox SET state='SCOPE_REVOKED',error=? WHERE scope=? AND state NOT IN ('ACCEPTED','SUPERSEDED','EPOCH_REVIEW')
            AND entity_id IN (SELECT entity_id FROM local_records WHERE scope=? AND greenhouse_id NOT IN (SELECT greenhouse_id FROM scope_access WHERE scope=?))""",arrayOf(heldError,scope,scope,scope))
        db.execSQL("""UPDATE local_records SET sync_state='SCOPE_REVOKED',error=? WHERE scope=? AND sync_state!='EPOCH_REVIEW'
            AND greenhouse_id NOT IN (SELECT greenhouse_id FROM scope_access WHERE scope=?)""",arrayOf(heldError,scope,scope))
    }
    @Synchronized fun close() = helper.close()
}
