package com.inofarm.jogja.feature.expenses

import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.database.LocalFinanceStore
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.core.session.FinanceSessionVault
import com.inofarm.jogja.feature.financehome.CostSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class SpendValidationFailure(val fields: Map<String, String>, val baseVersion: Long?) : IllegalArgumentException(fields.values.joinToString("\n"))

/** Belanja records are expenses on the device and on the wire; the cost sheet is read online like the Keuangan screen. */
class SpendRepository(
    val vault: FinanceSessionVault,
    private val store: LocalFinanceStore,
    private val sheets: suspend (FinanceSession, Long, String) -> List<CostSheet>,
) {
    private val writes = Mutex()

    /** The standard cost sheet of [farmSeasonId], made on the server when it is read for the first time. */
    suspend fun sheet(session: FinanceSession, ticket: Long, farmSeasonId: String): CostSheet? =
        sheets(session, ticket, farmSeasonId).let { all -> all.firstOrNull { it.farmSeasonId == farmSeasonId } ?: all.firstOrNull() }

    suspend fun flush(session: FinanceSession, ticket: Long, draft: SpendDraft) = save(session, ticket, draft, queue = false, onlyIfChanged = true)

    /** "Batal": undoes the autosaved edits of [id] back to [origin], the row as the form opened it (null when new). */
    suspend fun discard(session: FinanceSession, ticket: Long, id: String, origin: LocalRecord?) = withContext(Dispatchers.IO) {
        writes.withLock { check(vault.matches(ticket, session.scope)) { "Sesi berubah." }; store.restoreDraft(session.scope.key, id, origin) }
    }

    suspend fun save(session: FinanceSession, ticket: Long, draft: SpendDraft, queue: Boolean, onlyIfChanged: Boolean = false,
                     replaceRejected: Boolean = false) = withContext(Dispatchers.IO) {
        writes.withLock {
            check(vault.matches(ticket, session.scope)) { "Sesi berubah." }
            require(session.role == UserRole.MANAGER) { "Keuangan hanya untuk pengelola." }
            val key = session.scope.key
            val existing = store.record(key, draft.id)
            val known = existing?.baseVersion ?: existing?.serverVersion
            if (!queue && onlyIfChanged && existing != null) {
                val saved = runCatching { SpendDraft.from(existing.id, existing.greenhouseId, existing.body, known) }.getOrNull()
                if (saved == draft.copy(baseVersion = draft.baseVersion ?: known)) return@withLock existing
            }
            if (queue) {
                require(existing?.serverBody?.optString("record_state") != "cancelled") { "Belanja ini sudah dibatalkan. Lihat riwayat sebelum mencatat lagi." }
                val effective = draft.copy(baseVersion = draft.baseVersion ?: known)
                val errors = effective.validation(session.role != UserRole.MANAGER)
                if (errors.isNotEmpty()) throw SpendValidationFailure(errors, effective.baseVersion)
                store.saveAndQueue(key, draft.id, draft.greenhouseId, effective.localJson().put("completeness", "ready"), existing?.revision,
                    effective.baseVersion, replaceRejected, kind = "expense", queuePayload = effective.payload())
            } else store.saveDraft(key, draft.id, draft.greenhouseId, draft.localJson(), existing?.revision, draft.baseVersion, kind = "expense")
        }
    }

    companion object {
        /** A record the Belanja form opens: an expense saved from a cost sheet line, or a local draft of this form. */
        fun isSpend(record: LocalRecord): Boolean = record.kind == "expense" &&
            (record.body.optJSONObject("_local_form")?.optString("form") == "spend" ||
                (record.body.has("cost_line_name") && !record.body.isNull("cost_line_name")))
    }
}
