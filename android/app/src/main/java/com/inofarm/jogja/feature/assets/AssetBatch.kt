package com.inofarm.jogja.feature.assets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inofarm.jogja.core.design.FarmFormat
import com.inofarm.jogja.core.sync.ManagerDelivery
import com.inofarm.jogja.feature.auth.userMessage
import com.inofarm.jogja.feature.expenses.EligibleGh
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.math.BigDecimal

/** Error keys of one asset in a batch: "<draft id>.<field>". */
internal fun assetErrors(items: List<AssetBuyDraft>): Map<String, String> = buildMap {
    items.forEach { draft ->
        draft.validation().forEach { (key, message) -> put("${draft.id}.$key", if (key == "life") "Isi 1 sampai 100 tahun." else message) }
        if (draft.name.isNotBlank() && draft.name.none(Char::isLetter)) put("${draft.id}.name", "Nama aset harus memuat huruf.")
    }
}

internal fun assetTotal(items: List<AssetBuyDraft>): BigDecimal =
    items.fold(BigDecimal.ZERO) { sum, draft -> sum + (runCatching { AssetBuyDraft.money(draft.cost) }.getOrNull() ?: BigDecimal.ZERO) }

data class AssetBatchState(val items: List<AssetBuyDraft>? = null, val errors: Map<String, String> = emptyMap(), val reviewing: Boolean = false,
    val busy: Boolean = false, val message: String? = null, val changed: Long = 0)

/**
 * Beli aset for one to five assets. The API takes one asset per operation, so Simpan sends them one after another, each
 * with its own ids; nothing is kept on the device before that. Corrections still use [AssetBuyViewModel].
 */
class AssetBatchViewModel(private val repository: AssetRepository) : ViewModel() {
    private val vault get() = repository.vault
    private val mutable = MutableStateFlow(AssetBatchState()); val state = mutable.asStateFlow()
    private var opened: List<AssetBuyDraft> = emptyList()
    private var checked = false
    private var scope: String? = null

    fun bind(key: String?) { if (scope != key) { scope = key; mutable.value = AssetBatchState() } }

    fun new(gh: String, farmSeasonId: String) {
        opened = listOf(AssetBuyDraft(greenhouseId = gh, farmSeasonId = farmSeasonId, residual = "0"))
        checked = false
        mutable.value = state.value.copy(items = opened, errors = emptyMap(), reviewing = false, message = null)
    }

    fun edit(change: (List<AssetBuyDraft>) -> List<AssetBuyDraft>) {
        val items = change(state.value.items ?: return)
        mutable.value = state.value.copy(items = items, errors = if (checked) assetErrors(items) else emptyMap(), reviewing = false)
    }

    /** The greenhouse the form takes by itself when there is only one: not an edit of the manager. */
    fun settle(house: EligibleGh) {
        val only = state.value.items?.singleOrNull() ?: return
        if (only != opened.singleOrNull()) return
        opened = listOf(only.copy(greenhouseId = house.id, farmSeasonId = house.farmSeasonId))
        mutable.value = state.value.copy(items = opened)
    }

    fun hasChanges() = state.value.items?.let { it != opened } ?: false
    fun cancel() { mutable.value = state.value.copy(items = null, errors = emptyMap(), reviewing = false) }
    fun clearMessage() { mutable.value = state.value.copy(message = null) }
    fun backToForm() { mutable.value = state.value.copy(reviewing = false) }

    fun review() {
        val errors = assetErrors(state.value.items ?: return)
        checked = errors.isNotEmpty()
        mutable.value = state.value.copy(errors = errors, reviewing = errors.isEmpty())
    }

    fun queue() {
        val items = state.value.items ?: return
        val errors = assetErrors(items)
        if (errors.isNotEmpty()) { mutable.value = state.value.copy(errors = errors, reviewing = false); return }
        val session = vault.current ?: return; val ticket = vault.generation
        mutable.value = state.value.copy(busy = true)
        viewModelScope.launch {
            try {
                items.forEach { repository.saveBuy(session, ticket, it, queue = true) }
                val what = if (items.size == 1) items.first().name.trim() else "${items.size} aset"
                val delivery = ManagerDelivery.deliver(session, items.map { it.id }, "Tersimpan: $what, ${FarmFormat.money(assetTotal(items))}.")
                if (!vault.matches(ticket, session.scope)) return@launch
                mutable.value = state.value.copy(items = null, reviewing = false, changed = state.value.changed + 1,
                    message = if (delivery is ManagerDelivery.Result.Rejected) "${delivery.message} Buka Belum terkirim untuk memperbaikinya." else delivery.message)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { if (vault.matches(ticket, session.scope)) mutable.value = state.value.copy(message = userMessage(error)) }
            finally { if (vault.matches(ticket, session.scope)) mutable.value = state.value.copy(busy = false) }
        }
    }
}
