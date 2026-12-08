package com.inofarm.jogja.feature.expenses

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.core.sync.ManagerDelivery
import com.inofarm.jogja.feature.EntryOrigin
import com.inofarm.jogja.feature.auth.userMessage
import com.inofarm.jogja.feature.financehome.CostSheet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

data class SpendEntryState(
    val draft: SpendDraft? = null, val errors: Map<String, String> = emptyMap(), val busy: Boolean = false,
    val reviewing: Boolean = false, val saved: Boolean = false, val message: String? = null, val changed: Long = 0,
    /** Opened from a record the server accepted (a correction): its greenhouse and Semua GH stay as they are. */
    val locked: Boolean = false,
    /** The sheet line of the record being corrected, kept even when it has left the sheet. */
    val keptLine: KeptLine? = null,
    /** The refused send this form replaces; Simpan supersedes it instead of queueing next to it. */
    val replaceRejected: Boolean = false,
    /** The cost sheet of [sheetFor], read online; [sheetError] when that failed. */
    val sheet: CostSheet? = null, val sheetFor: String? = null, val sheetLoading: Boolean = false, val sheetError: String? = null,
)

/** The Belanja form and its Ringkasan for the shell. */
data class SpendWorkspace(val state: SpendEntryState, val vm: SpendEntryViewModel)

class SpendEntryViewModel(private val repository: SpendRepository) : ViewModel() {
    private val vault get() = repository.vault
    private val reasonRequired get() = vault.current?.role != UserRole.MANAGER
    val reasonLabel get() = if (reasonRequired) "Alasan koreksi" else "Catatan (opsional)"
    private val mutable = MutableStateFlow(SpendEntryState()); val state = mutable.asStateFlow()
    private var saveJob: Job? = null; private var sheetJob: Job? = null; private var scope: String? = null
    private val entry = EntryOrigin<SpendDraft>()
    /** The greenhouse the current draft id was last written under on this device; a record cannot move to another one. */
    private var writtenGh: String? = null

    fun bind(session: FinanceSession?) {
        if (scope == session?.scope?.key) return
        scope = session?.scope?.key; pauseAutosave(); sheetJob?.cancel(); writtenGh = null; mutable.value = SpendEntryState()
    }

    /** A new Belanja; [gh] may be blank when the manager still has to pick one. */
    fun new(gh: String, farmSeasonId: String) {
        pauseAutosave(); writtenGh = null
        val draft = SpendDraft(greenhouseId = gh, farmSeasonId = farmSeasonId)
        mutable.value = state.value.copy(draft = draft, errors = emptyMap(), reviewing = false, saved = false, message = null,
            locked = false, replaceRejected = false, keptLine = null)
        entry.start(null, draft)
    }

    fun open(record: LocalRecord, replaceRejected: Boolean = false) {
        pauseAutosave(); require(record.kind == "expense")
        val draft = SpendDraft.from(record.id, record.greenhouseId, record.body, record.baseVersion ?: record.serverVersion)
        writtenGh = record.greenhouseId
        mutable.value = state.value.copy(draft = draft, errors = SpendErrors.fromServer(record.error), reviewing = false, saved = true, message = null,
            // A refused new spend (members_changed, season_closed, no_running_season) stays open to fix: only a record the
            // server holds keeps its greenhouse.
            locked = record.serverVersion != null, replaceRejected = replaceRejected,
            keptLine = SpendOptions.keptLine(record.serverBody ?: record.body.takeUnless { it.has("_local_form") }))
        entry.start(record, draft)
    }

    /** A choice the form makes for itself before the first edit (the farm season once the list arrives): not a change. */
    fun settle(change: (SpendDraft) -> SpendDraft) {
        val draft = state.value.draft ?: return
        if (state.value.locked) return
        val updated = change(draft)
        if (updated == draft) return
        // A record already on the device (a refused send) cannot move to another greenhouse in place; edit re-creates it.
        if (entry.touched || writtenGh != null) return edit { updated }
        mutable.value = state.value.copy(draft = updated); entry.start(null, updated)
    }

    fun edit(change: (SpendDraft) -> SpendDraft) {
        val draft = state.value.draft ?: return
        var updated = change(draft)
        // A new draft already kept on the device under another greenhouse starts over under a new id; the old copy goes.
        val written = writtenGh
        if (!state.value.locked && written != null && updated.greenhouseId != written) {
            val fresh = UUID.randomUUID().toString()
            updated = updated.copy(id = fresh, splitIds = updated.splitIds.mapValues { (_, id) -> if (id == draft.id) fresh else id })
            pauseAutosave(); writtenGh = null
            // The new id has no refused send to replace; the refused one stays in Belum terkirim to be discarded.
            mutable.value = state.value.copy(replaceRejected = false)
            entry.undo(viewModelScope, vault, draft.id, { session, ticket, id, origin -> repository.discard(session, ticket, id, origin) }) {
                mutable.value = state.value.copy(changed = state.value.changed + 1, message = it)
            }
            entry.start(null, SpendDraft(id = fresh, greenhouseId = ""))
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

    /** Reads the sheet of [farmSeasonId] unless it is already here; [force] for "Coba lagi". */
    fun loadSheet(farmSeasonId: String, force: Boolean = false) {
        if (farmSeasonId.isBlank()) return
        val now = state.value
        if (!force && now.sheetFor == farmSeasonId && (now.sheet != null || now.sheetLoading)) return
        val session = vault.current ?: return; val ticket = vault.generation
        sheetJob?.cancel()
        mutable.value = now.copy(sheetFor = farmSeasonId, sheet = if (now.sheetFor == farmSeasonId) now.sheet else null, sheetLoading = true, sheetError = null)
        sheetJob = viewModelScope.launch {
            val result = try { Result.success(repository.sheet(session, ticket, farmSeasonId)) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { Result.failure(error) }
            if (!vault.matches(ticket, session.scope) || state.value.sheetFor != farmSeasonId) return@launch
            val sheet = result.getOrNull()
            mutable.value = state.value.copy(sheet = sheet ?: state.value.sheet, sheetLoading = false,
                sheetError = result.exceptionOrNull()?.let(::userMessage) ?: if (sheet == null) "Lembar biaya musim ini belum ada." else null)
        }
    }

    fun pauseAutosave() { saveJob?.cancel(); saveJob = null }
    fun clearMessage() { mutable.value = state.value.copy(message = null) }

    /** [extra]: what only the screen knows, such as a greenhouse that left the season or a line gone from the sheet. */
    fun review(extra: Map<String, String> = emptyMap()) {
        val draft = state.value.draft ?: return
        val errors = draft.validation(reasonRequired) + extra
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
        val errors = draft.validation(reasonRequired)
        if (errors.isNotEmpty()) { mutable.value = state.value.copy(errors = errors, reviewing = false); return }
        pauseAutosave(); viewModelScope.launch { save(draft, queue = true, close = true) }
    }

    private suspend fun save(draft: SpendDraft, queue: Boolean, close: Boolean) {
        val session = vault.current ?: return; val ticket = vault.generation
        if (queue || close) mutable.value = state.value.copy(busy = true)
        try {
            repository.save(session, ticket, draft, queue, replaceRejected = queue && state.value.replaceRejected)
            if (state.value.draft?.id == draft.id) writtenGh = draft.greenhouseId
            // Pengelola waits for the server: a refusal reopens the form with the reason instead of joining the queue.
            val delivery = if (queue) ManagerDelivery.deliver(session, listOf(draft.id)) else null
            if (delivery is ManagerDelivery.Result.Rejected && delivery.replaceable && delivery.record != null && vault.matches(ticket, session.scope) &&
                state.value.draft?.id == draft.id) {
                open(delivery.record, true); mutable.value = state.value.copy(message = delivery.message, changed = state.value.changed + 1); return
            }
            if (vault.matches(ticket, session.scope) && state.value.draft?.id == draft.id) {
                if (close) writtenGh = null
                mutable.value = state.value.copy(draft = if (close) null else state.value.draft,
                    saved = state.value.draft == draft, reviewing = if (close) false else state.value.reviewing,
                    changed = if (queue || close) state.value.changed + 1 else state.value.changed,
                    message = if (queue) (delivery?.message ?: ManagerDelivery.QUEUED) else if (close) "Draf belanja tersimpan di perangkat." else state.value.message)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: SpendValidationFailure) {
            if (vault.matches(ticket, session.scope)) mutable.value = state.value.copy(draft = state.value.draft?.copy(baseVersion = error.baseVersion),
                errors = error.fields, reviewing = false, message = error.message)
        }
        catch (error: Exception) { if (vault.matches(ticket, session.scope)) mutable.value = state.value.copy(message = userMessage(error)) }
        finally { if (vault.matches(ticket, session.scope)) mutable.value = state.value.copy(busy = false) }
    }
}
