package com.inofarm.jogja.feature.assets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.core.sync.ManagerDelivery
import com.inofarm.jogja.feature.EntryOrigin
import com.inofarm.jogja.feature.auth.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

data class AssetBuyState(
    val draft: AssetBuyDraft? = null, val errors: Map<String, String> = emptyMap(), val busy: Boolean = false,
    val reviewing: Boolean = false, val saved: Boolean = false, val message: String? = null, val changed: Long = 0,
    /** Opened from a record the server accepted (a correction): its greenhouse stays. */
    val locked: Boolean = false,
    /** The season that already depreciated the corrected asset; price, residual, life and date are locked while it holds. */
    val depreciatedIn: String? = null,
    /** The refused send this form replaces; Simpan supersedes it instead of queueing next to it. */
    val replaceRejected: Boolean = false,
)

/** The Catat aset form and its Ringkasan for the shell. */
data class AssetBuyWorkspace(val state: AssetBuyState, val vm: AssetBuyViewModel)

/** Error keys in on-screen order, so "Belum bisa disimpan" names the topmost one. */
val AssetBuyErrorOrder = listOf("greenhouse", "name", "cost", "life", "residual", "paid_at", "notes", "reason", "form")

/** A server refusal as form errors. Keys arrive bare (`cost`) or prefixed (`operation.payload.cost`). */
object AssetBuyErrors {
    private val fields = mapOf("name" to "name", "cost" to "cost", "residual" to "residual", "life_years" to "life", "paid_at" to "paid_at",
        "notes" to "notes", "reason" to "reason", "greenhouse_id" to "greenhouse", "split" to "greenhouse", "entry_batch_id" to "greenhouse")

    fun fromServer(error: org.json.JSONObject?): Map<String, String> = buildMap {
        val all = error?.optJSONObject("field_errors") ?: return@buildMap
        all.keys().forEach { key ->
            val message = all.optJSONArray(key)?.optString(0) ?: all.optString(key)
            if (message.isBlank()) return@forEach
            putIfAbsent(key.split('.').asReversed().firstNotNullOfOrNull { fields[it] } ?: "form", message)
        }
    }
}

class AssetBuyViewModel(private val repository: AssetRepository) : ViewModel() {
    private val vault get() = repository.vault
    private val mutable = MutableStateFlow(AssetBuyState()); val state = mutable.asStateFlow()
    private var saveJob: Job? = null; private var scope: String? = null
    private val entry = EntryOrigin<AssetBuyDraft>()
    /** The greenhouse the current draft id was last written under on this device; a record cannot move to another one. */
    private var writtenGh: String? = null

    fun bind(session: FinanceSession?) {
        if (scope == session?.scope?.key) return
        scope = session?.scope?.key; pauseAutosave(); writtenGh = null; mutable.value = AssetBuyState()
    }

    /** A new purchase; [gh] may be blank when the manager still has to pick one. */
    fun new(gh: String, farmSeasonId: String = "") {
        pauseAutosave(); writtenGh = null
        val draft = AssetBuyDraft(greenhouseId = gh, farmSeasonId = farmSeasonId)
        mutable.value = state.value.copy(draft = draft, errors = emptyMap(), reviewing = false, saved = false, message = null,
            locked = false, depreciatedIn = null, replaceRejected = false)
        entry.start(null, draft)
    }

    /** Opens a saved purchase; a server row reads its payment and depreciation from the device cache first. */
    fun open(record: LocalRecord, replaceRejected: Boolean = false, message: String? = null) {
        pauseAutosave(); require(record.kind == "asset")
        val session = vault.current ?: return
        val base = record.baseVersion ?: record.serverVersion
        viewModelScope.launch {
            val local = record.body.has("_local_form")
            val server = record.serverBody ?: record.body.takeUnless { local }
            val payment = server?.let { repository.payment(session, it.optString("expense_id")) }
            val depreciated = if (server != null && record.serverVersion != null)
                repository.depreciation(session, record.greenhouseId, record.id).firstOrNull { it.active }?.seasonName else null
            val draft = AssetBuyDraft.from(record.id, record.greenhouseId, record.body, base, payment).copy(lockedValues = depreciated != null)
            writtenGh = record.greenhouseId
            mutable.value = state.value.copy(draft = draft, errors = AssetBuyErrors.fromServer(record.error), reviewing = false, saved = true,
                message = message, locked = record.serverVersion != null, depreciatedIn = depreciated, replaceRejected = replaceRejected)
            entry.start(record, draft)
        }
    }

    /** A choice the form makes for itself before the first edit (the only greenhouse, a refreshed split): not a change. */
    fun settle(change: (AssetBuyDraft) -> AssetBuyDraft) {
        val draft = state.value.draft ?: return
        if (state.value.locked) return
        val updated = change(draft)
        if (updated == draft) return
        if (entry.touched || writtenGh != null) return edit { updated }
        mutable.value = state.value.copy(draft = updated); entry.start(null, updated)
    }

    fun edit(change: (AssetBuyDraft) -> AssetBuyDraft) {
        val draft = state.value.draft ?: return
        var updated = change(draft)
        // A new draft already kept on the device under another greenhouse starts over under a new id; the old copy goes.
        val written = writtenGh
        if (!state.value.locked && written != null && updated.greenhouseId != written) {
            val fresh = UUID.randomUUID().toString()
            updated = updated.copy(id = fresh, splitIds = updated.splitIds.mapValues { (_, id) -> if (id == draft.id) fresh else id })
            pauseAutosave(); writtenGh = null
            mutable.value = state.value.copy(replaceRejected = false)
            entry.undo(viewModelScope, vault, draft.id, { session, ticket, id, origin -> repository.discard(session, ticket, id, origin) }) {
                mutable.value = state.value.copy(changed = state.value.changed + 1, message = it)
            }
            entry.start(null, AssetBuyDraft(id = fresh, greenhouseId = ""))
        }
        entry.touched = true
        mutable.value = state.value.copy(draft = updated, saved = false, reviewing = false, errors = emptyMap())
        pauseAutosave()
        if (updated.greenhouseId.isNotBlank()) saveJob = viewModelScope.launch { delay(350); save(updated, queue = false, close = false) }
    }

    fun hasChanges() = entry.changed(state.value.draft)

    /** "Batal": closes the form and undoes its autosave, so nothing stays behind as a draft. */
    fun cancel() {
        val draft = state.value.draft ?: return; pauseAutosave(); writtenGh = null
        mutable.value = state.value.copy(draft = null, reviewing = false, errors = emptyMap(), message = null)
        entry.undo(viewModelScope, vault, draft.id, { session, ticket, id, origin -> repository.discard(session, ticket, id, origin) }) {
            mutable.value = state.value.copy(changed = state.value.changed + 1, message = it)
        }
    }

    fun pauseAutosave() { saveJob?.cancel(); saveJob = null }
    fun clearMessage() { mutable.value = state.value.copy(message = null) }

    /** [extra]: what only the screen knows, such as a greenhouse that is no longer active. */
    fun review(extra: Map<String, String> = emptyMap()) {
        val draft = state.value.draft ?: return
        val errors = draft.validation() + extra
        mutable.value = state.value.copy(errors = errors, reviewing = errors.isEmpty())
    }

    fun backToForm() { mutable.value = state.value.copy(reviewing = false) }

    fun saveAndClose() {
        val draft = state.value.draft ?: return; pauseAutosave()
        if (draft.greenhouseId.isBlank()) { mutable.value = state.value.copy(draft = null, reviewing = false, errors = emptyMap()); return }
        viewModelScope.launch { save(draft, queue = false, close = true) }
    }

    fun queue() {
        val draft = state.value.draft ?: return
        val errors = draft.validation()
        if (errors.isNotEmpty()) { mutable.value = state.value.copy(errors = errors, reviewing = false); return }
        pauseAutosave(); viewModelScope.launch { save(draft, queue = true, close = true) }
    }

    private suspend fun save(draft: AssetBuyDraft, queue: Boolean, close: Boolean) {
        val session = vault.current ?: return; val ticket = vault.generation
        if (queue || close) mutable.value = state.value.copy(busy = true)
        try {
            repository.saveBuy(session, ticket, draft, queue, replaceRejected = queue && state.value.replaceRejected)
            if (state.value.draft?.id == draft.id) writtenGh = draft.greenhouseId
            // Pengelola waits for the server: a refusal reopens the form with the reason instead of joining the queue.
            val delivery = if (queue) ManagerDelivery.deliver(session, listOf(draft.id)) else null
            if (delivery is ManagerDelivery.Result.Rejected && delivery.replaceable && delivery.record != null && vault.matches(ticket, session.scope) &&
                state.value.draft?.id == draft.id) {
                open(delivery.record, true, delivery.message); mutable.value = state.value.copy(changed = state.value.changed + 1); return
            }
            if (vault.matches(ticket, session.scope) && state.value.draft?.id == draft.id) {
                if (close) writtenGh = null
                mutable.value = state.value.copy(draft = if (close) null else state.value.draft,
                    saved = state.value.draft == draft, reviewing = if (close) false else state.value.reviewing,
                    changed = if (queue || close) state.value.changed + 1 else state.value.changed,
                    message = if (queue) (delivery?.message ?: ManagerDelivery.QUEUED) else if (close) "Draf aset tersimpan di perangkat." else state.value.message)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: AssetValidationFailure) {
            if (vault.matches(ticket, session.scope)) mutable.value = state.value.copy(draft = state.value.draft?.copy(baseVersion = error.baseVersion),
                errors = error.fields, reviewing = false, message = error.message)
        }
        catch (error: Exception) { if (vault.matches(ticket, session.scope)) mutable.value = state.value.copy(message = userMessage(error)) }
        finally { if (vault.matches(ticket, session.scope)) mutable.value = state.value.copy(busy = false) }
    }
}
