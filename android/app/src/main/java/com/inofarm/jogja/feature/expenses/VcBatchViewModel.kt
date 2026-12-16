package com.inofarm.jogja.feature.expenses

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inofarm.jogja.core.sync.ManagerDelivery
import com.inofarm.jogja.feature.auth.userMessage
import com.inofarm.jogja.feature.financehome.CostSheet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class VcBatchState(
    val batch: VcBatch? = null, val errors: Map<String, String> = emptyMap(), val reviewing: Boolean = false, val busy: Boolean = false,
    val message: String? = null, val changed: Long = 0,
    val sheet: CostSheet? = null, val sheetFor: String? = null, val sheetLoading: Boolean = false, val sheetError: String? = null,
)

/** Catat biaya variabel: no draft on the device; Simpan sends every filled row at once and waits for the server. */
class VcBatchViewModel(private val repository: SpendRepository) : ViewModel() {
    private val vault get() = repository.vault
    private val mutable = MutableStateFlow(VcBatchState()); val state = mutable.asStateFlow()
    private var sheetJob: Job? = null
    private var opened: VcBatch? = null
    /** True after a Simpan that found problems: errors then follow every edit. */
    private var checked = false

    fun new(greenhouseId: String, farmSeasonId: String) {
        val batch = VcBatch(greenhouseId, farmSeasonId)
        opened = batch
        checked = false
        mutable.value = state.value.copy(batch = batch, errors = emptyMap(), reviewing = false, message = null)
        loadSheet(farmSeasonId)
    }

    fun edit(change: (VcBatch) -> VcBatch) {
        val batch = state.value.batch ?: return
        val updated = change(batch)
        val errors = if (checked) updated.validation() else emptyMap()
        mutable.value = state.value.copy(batch = updated, errors = errors, reviewing = false)
        if (updated.farmSeasonId != batch.farmSeasonId) loadSheet(updated.farmSeasonId)
    }

    fun hasChanges() = state.value.batch?.let { it.filledRows().isNotEmpty() || it.greenhouseId != opened?.greenhouseId || it.allHouses || it.date != opened?.date } ?: false

    fun cancel() { mutable.value = state.value.copy(batch = null, reviewing = false, errors = emptyMap()) }
    fun clearMessage() { mutable.value = state.value.copy(message = null) }
    fun backToForm() { mutable.value = state.value.copy(reviewing = false) }

    fun review(extra: Map<String, String> = emptyMap()) {
        val batch = state.value.batch ?: return
        val errors = batch.validation() + extra
        checked = errors.isNotEmpty()
        mutable.value = state.value.copy(errors = errors, reviewing = errors.isEmpty())
    }

    fun loadSheet(farmSeasonId: String, force: Boolean = false) {
        if (farmSeasonId.isBlank()) return
        val now = state.value
        if (!force && now.sheetFor == farmSeasonId && now.sheet != null) { now.batch?.let { b -> mutable.value = now.copy(batch = b.withSheet(now.sheet)) }; return }
        val session = vault.current ?: return; val ticket = vault.generation
        sheetJob?.cancel()
        mutable.value = now.copy(sheetFor = farmSeasonId, sheetLoading = true, sheetError = null)
        sheetJob = viewModelScope.launch {
            val result = try { Result.success(repository.sheet(session, ticket, farmSeasonId)) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { Result.failure(error) }
            if (!vault.matches(ticket, session.scope) || state.value.sheetFor != farmSeasonId) return@launch
            val sheet = result.getOrNull()
            val batch = state.value.batch?.let { b -> if (sheet != null && b.farmSeasonId == farmSeasonId) b.withSheet(sheet) else b }
            if (batch != null && opened?.farmSeasonId == farmSeasonId && opened?.rows?.isEmpty() == true) opened = opened?.copy(rows = batch.rows)
            mutable.value = state.value.copy(batch = batch, sheet = sheet ?: state.value.sheet, sheetLoading = false,
                sheetError = result.exceptionOrNull()?.let(::userMessage) ?: if (sheet == null) "Lembar biaya musim ini belum ada." else null)
        }
    }

    fun queue() {
        val batch = state.value.batch ?: return
        val errors = batch.validation()
        if (errors.isNotEmpty()) { mutable.value = state.value.copy(errors = errors, reviewing = false); return }
        val session = vault.current ?: return; val ticket = vault.generation
        mutable.value = state.value.copy(busy = true)
        viewModelScope.launch {
            try {
                val drafts = batch.drafts()
                drafts.forEach { repository.save(session, ticket, it, queue = true) }
                val count = drafts.size
                val delivery = ManagerDelivery.deliver(session, drafts.map { it.id }, "Tersimpan: belanja ${com.inofarm.jogja.core.design.FarmFormat.money(batch.total())}.")
                if (!vault.matches(ticket, session.scope)) return@launch
                val message = when (delivery) {
                    is ManagerDelivery.Result.Rejected -> "${delivery.message} Buka Belum terkirim untuk memperbaikinya."
                    else -> delivery.message
                }
                mutable.value = state.value.copy(batch = null, reviewing = false, changed = state.value.changed + 1, message = message)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: SpendValidationFailure) {
                if (vault.matches(ticket, session.scope)) mutable.value = state.value.copy(reviewing = false, message = error.message)
            } catch (error: Exception) {
                if (vault.matches(ticket, session.scope)) mutable.value = state.value.copy(message = userMessage(error))
            } finally { if (vault.matches(ticket, session.scope)) mutable.value = state.value.copy(busy = false) }
        }
    }
}
