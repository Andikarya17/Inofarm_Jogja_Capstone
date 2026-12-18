package com.inofarm.jogja.feature.sales

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.*
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.expenses.moneyLabel
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode

internal fun saleStock(context: CultivationUiState, credit: Map<String, BigDecimal> = emptyMap()) =
    SaleStock(context.harvests, context.harvestBalances, context.groups, context.varieties, context.grades, credit)

private fun greenhouseName(context: CultivationUiState, id: String) = context.greenhouses.find { it.optString("id") == id }?.optString("name")?.ifBlank { null } ?: "Greenhouse"
private fun seasonName(context: CultivationUiState, id: String) = context.seasons.find { it.optString("id") == id }?.optString("name")?.ifBlank { null }

private fun saleSource(draft: SaleDraft, context: CultivationUiState, stock: SaleStock, scope: SaleScope, prices: List<JSONObject>, sales: List<JSONObject>): SaleSource {
    // A corrected line whose fruit is sold out stays choosable: the credit of this sale puts its kg back in the stock.
    val options = SaleFormModel.options(draft, stock, scope)
    val houses = context.greenhouses.associate { it.optString("id") to it.optString("name") }
    return SaleSource(scope.name.ifBlank { seasonName(context, draft.seasonId) ?: "musim berjalan" }, options, if (scope.members.isEmpty()) houses else scope.names, prices, sales)
}

/**
 * Catat penjualan: buyer, one line per variety and quality, then payment. Step 1 of 2; Simpan opens the Ringkasan. A new
 * buyer joins the list when the sale is saved.
 */
@Composable fun SaleForm(
    state: SaleEntryState, context: CultivationUiState, vm: SaleEntryViewModel,
    buyerSearch: (suspend (String, String) -> List<com.inofarm.jogja.feature.customers.Customer>)? = null,
    consumerPrices: (suspend () -> List<JSONObject>)? = null,
    pastSales: (suspend () -> List<JSONObject>)? = null,
    onHarvest: () -> Unit = {},
) {
    val draft = state.draft ?: return
    val cancel = rememberEntryCancel(state.busy, vm::hasChanges, vm::cancel)
    val stock = remember(context.harvests, context.harvestBalances, context.groups, context.varieties, context.grades, state.credit) { saleStock(context, state.credit) }
    var prices by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var sales by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    LaunchedEffect(Unit) { consumerPrices?.let { load -> runCatching { load() }.onSuccess { prices = it } } }
    LaunchedEffect(Unit) { pastSales?.let { load -> runCatching { load() }.onSuccess { sales = it } } }
    val farm = SaleFormModel.farm(draft)
    val scope = remember(context.seasons, context.greenhouses, draft.farmSeasonId) { SaleScope.of(draft.farmSeasonId, context.seasons, context.greenhouses) }
    val openSeason = if (farm) null else SaleFormModel.openSeason(context.seasons, draft.greenhouseId)
    LaunchedEffect(draft.greenhouseId, openSeason) { if (openSeason != null) vm.settleSeason(openSeason) }
    val source = remember(draft.farmSeasonId, draft.seasonId, stock, scope, prices, sales) { saleSource(draft, context, stock, scope, prices, sales) }
    // A new sale opens with one line on the first fruit in stock, the greenhouse picked in the Catat sheet first.
    LaunchedEffect(source.options, draft.id, draft.items.isEmpty()) {
        if (draft.baseVersion == null && draft.items.isEmpty() && source.options.isNotEmpty()) vm.settle { open ->
            val first = SaleSource(source.season, source.options.sortedBy { it.greenhouseId != open.greenhouseId }, source.houses, prices, sales)
            if (open.items.isEmpty()) nextLine(open, first) else open
        }
    }
    // Prices that arrive after a Perorangan line was added fill its empty price; typed prices stay.
    LaunchedEffect(prices, draft.buyerType, draft.items.size) {
        if (SaleFormModel.fillConsumerPrices(draft, stock, prices, scope) != null) vm.edit { SaleFormModel.fillConsumerPrices(it, stock, prices, scope) ?: it }
    }
    var query by remember(draft.buyerType) { mutableStateOf("") }
    var hits by remember(draft.buyerType) { mutableStateOf<List<com.inofarm.jogja.feature.customers.Customer>?>(null) }
    var offline by remember { mutableStateOf(buyerSearch == null) }
    LaunchedEffect(draft.buyerType, query) {
        if (buyerSearch == null || draft.buyerType.isBlank()) return@LaunchedEffect
        kotlinx.coroutines.delay(250)
        runCatching { buyerSearch(draft.buyerType, query) }.onSuccess { hits = it; offline = false }.onFailure { hits = emptyList(); offline = true }
    }
    var pendingType by remember { mutableStateOf<String?>(null) }
    BotanicalSaleContent(draft, state.errors, state.message, state.busy, source, BuyerFinder(query, hits, offline) { query = it }, SaleActions(cancel, {
        vm.review { d -> SaleFormModel.stockErrors(d, stock, scope) +
            (if (d.baseVersion == null && d.paymentMethod.isBlank()) mapOf("payment_method" to "Pilih metode pembayaran.") else emptyMap()) }
    }, onHarvest, vm::selectPaid, { type ->
        // Leaving Mitra drops grade B and C lines; the manager confirms first instead of losing kg silently.
        if (type != draft.buyerType) { if (SaleFormModel.switchLoss(draft, type) != null) pendingType = type else vm.edit { SaleFormModel.switchType(it, type, stock, prices, scope) } }
    }), vm::edit)
    pendingType?.let { type ->
        val loss = SaleFormModel.switchLoss(draft, type)
        if (loss == null) { LaunchedEffect(type) { pendingType = null }; return@let }
        com.inofarm.jogja.core.design.BotanicalDialog("Ganti ke ${BuyerTypes.label(type)}?", loss, "Ganti", "Tetap Mitra",
            { pendingType = null; vm.edit { SaleFormModel.switchType(it, type, stock, prices, scope) } }, { pendingType = null },
            tag = "sale-switch-loss", confirmTag = "sale-switch-confirm", dismissTag = "sale-switch-cancel")
    }
}

@Composable fun SaleReview(draft: SaleDraft, context: CultivationUiState, busy: Boolean, onBack: () -> Unit, onQueue: () -> Unit, credit: Map<String, BigDecimal> = emptyMap()) {
    val stock = remember(context.harvests, context.harvestBalances, credit) { saleStock(context, credit) }
    val scope = remember(context.seasons, context.greenhouses, draft.farmSeasonId) { SaleScope.of(draft.farmSeasonId, context.seasons, context.greenhouses) }
    BotanicalSaleReview(draft, remember(draft, stock, scope) { saleSource(draft, context, stock, scope, emptyList(), emptyList()) }, busy, onBack, onQueue)
}


/** Detail of a sale in Riwayat: the server's total, buyer, payment and the fruit lines. */
@Composable private fun SaleDraftFacts(draft: SaleDraft, context: CultivationUiState, acceptedTotal: String?) {
    val stock = saleStock(context)
    val preview = runCatching { draft.preview() }.getOrNull()
    if (acceptedTotal != null) FarmFact("Total tercatat", moneyLabel(acceptedTotal), Modifier.testTag("sale-accepted-total").semantics(mergeDescendants = true) {}, prominent = true)
    else if (preview != null) FarmFact("Total penjualan", moneyLabel(preview.total.toPlainString()), Modifier.testTag("sale-total-fact").semantics(mergeDescendants = true) {}, prominent = true)
    else Notice("Total belum dapat dihitung dari isian ini.", true)
    preview?.let { FarmFact("Bobot terjual", "${measureText(it.weightKg.toPlainString())} kg") }
    val farm = SaleFormModel.farm(draft)
    val scope = SaleScope.of(draft.farmSeasonId, context.seasons, context.greenhouses)
    FarmFact("Musim", (if (farm) scope.name.ifBlank { null } else seasonName(context, draft.seasonId)) ?: "Nama belum tersedia")
    FarmFact("Pembayaran", "${whenLabel(draft.date, draft.time)} · ${draft.paymentLabel}")
    draft.methodLabel?.let { FarmFact("Metode pembayaran", it) }
    val total = acceptedTotal?.toBigDecimalOrNull() ?: preview?.total
    if (draft.hasSettlement) {
        draft.deposit()?.let { FarmFact("DP", "${FarmFormat.money(it)} · ${FarmFormat.date(draft.date)}") }
        total?.let { FarmFact("Pelunasan", "${FarmFormat.money(it - (draft.deposit() ?: BigDecimal.ZERO))} · ${FarmFormat.date(draft.settledDate)}") }
    } else {
        draft.deposit()?.let { FarmFact("Jumlah DP", SaleFormModel.money(it)) }
        total?.let(draft::balance)?.let { FarmFact("Sisa pembayaran", SaleFormModel.money(it), prominent = true) }
    }
    if (draft.customer.isNotBlank()) FarmFact("Pembeli", draft.customer)
    if (draft.hasBuyer()) FarmFact("Tipe pembeli", BuyerTypes.label(draft.buyerType))
    val names = (if (farm) context.seasons.filter { it.optString("farm_season_id") == draft.farmSeasonId }.map { it.optString("id") } else listOf(draft.seasonId))
        .flatMap { stock.options(it) }.associateBy { it.groupId to it.gradeId }
    draft.items.forEach { line ->
        HorizontalDivider()
        // Riwayat → Penjualan names the greenhouse of each line (Fase 4); an older sale has one greenhouse.
        val fruit = names[line.groupId to line.gradeId]?.let(SaleFormModel::optionName) ?: "Buah"
        val name = if (farm && line.greenhouseId.isNotBlank()) "${greenhouseName(context, line.greenhouseId)} · $fruit" else fruit
        FarmFact(name + if (line.buyerGrade.isNotBlank()) " · grade ${line.buyerGrade}" else "",
            SaleFormModel.amountLine(listOf(line)) + " · " + (line.price.takeIf(String::isNotBlank)?.let { "${moneyLabel(it.replace(',', '.'))}/kg" } ?: "harga belum diisi"))
    }
    if (draft.notes.isNotBlank()) FarmFact("Keterangan", draft.notes)
    if (draft.reason.isNotBlank()) FarmFact("Alasan koreksi", draft.reason)
}

@Composable fun SaleFacts(record: LocalRecord, context: CultivationUiState) {
    val draft = runCatching { SaleDraft.from(record.id, record.greenhouseId, record.body, record.baseVersion, saleStock(context)) }.getOrNull()
    if (draft == null) { Notice("Rincian penjualan belum lengkap. Data tetap tersimpan.", true); return }
    SaleDraftFacts(draft, context, record.body.optString("total_amount").takeUnless { record.body.isNull("total_amount") || it.isBlank() })
    saleStock(context).withLines(record.body).optJSONArray("lines")?.let { lines ->
        repeat(lines.length()) { i -> val line = lines.getJSONObject(i); if (line.has("variety_name") && !line.isNull("variety_name")) Text("${line.getString("variety_name")} · ${line.optString("grade_name")}", style = MaterialTheme.typography.bodySmall) }
    }
    if (record.body.optString("record_state") == "cancelled") Notice("Penjualan dibatalkan dan tidak dihitung lagi di penjualan aktif.", true)
    record.body.optString("recorded_by_name").takeIf { it.isNotBlank() }?.let { Text("Dicatat oleh: $it") }
}
