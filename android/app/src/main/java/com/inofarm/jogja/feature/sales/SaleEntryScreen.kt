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

private val BuyerTypeCards = listOf(
    Triple("consumer", "Perorangan", "Pembeli akhir, harga tetap"),
    Triple("retail", "Retail", "Toko atau pedagang, harga ditawar"),
    Triple("partner", "Mitra", "Tengkulak, grade A, B, C"),
)

/** Sold share on the stock bars of the Ringkasan, the Perorangan sales orange of the finance charts. */
private val SoldShare = Color(0xFFE8C48A)

private fun greenhouseName(context: CultivationUiState, id: String) = context.greenhouses.find { it.optString("id") == id }?.optString("name")?.ifBlank { null } ?: "Greenhouse"
private fun seasonName(context: CultivationUiState, id: String) = context.seasons.find { it.optString("id") == id }?.optString("name")?.ifBlank { null }

/**
 * Catat penjualan (25 Nov 2026): buyer type first, then the fruit of the greenhouse's running season as one card per
 * variety and Layak/Cacat with its stock, then payment and the running total. Step 1 of 2; Simpan opens the Ringkasan.
 */
@Composable fun SaleForm(
    state: SaleEntryState, context: CultivationUiState, vm: SaleEntryViewModel,
    buyerSearch: (suspend (String, String) -> List<com.inofarm.jogja.feature.customers.Customer>)? = null,
    /** Saves a new buyer before the sale: type, id, name, WhatsApp; returns the buyer's id (revisi 11 Des 2026). */
    buyerSave: (suspend (String, String, String, String?) -> String)? = null,
    consumerPrices: (suspend () -> List<JSONObject>)? = null,
    pastSales: (suspend () -> List<JSONObject>)? = null,
) {
    val draft = state.draft ?: return
    val cancel = rememberEntryCancel(state.busy, vm::hasChanges, vm::cancel)
    val stock = remember(context.harvests, context.harvestBalances, context.groups, context.varieties, context.grades, state.credit) { saleStock(context, state.credit) }
    var prices by remember { mutableStateOf(emptyList<JSONObject>()) }
    var sales by remember { mutableStateOf(emptyList<JSONObject>()) }
    LaunchedEffect(consumerPrices) { if (consumerPrices != null) runCatching { consumerPrices() }.onSuccess { prices = it } }
    LaunchedEffect(pastSales) { if (pastSales != null) runCatching { pastSales() }.onSuccess { sales = it } }
    val farm = SaleFormModel.farm(draft)
    val scope = remember(context.seasons, context.greenhouses, draft.farmSeasonId) { SaleScope.of(draft.farmSeasonId, context.seasons, context.greenhouses) }
    val openSeason = if (farm) null else SaleFormModel.openSeason(context.seasons, draft.greenhouseId)
    LaunchedEffect(draft.greenhouseId, openSeason) { if (openSeason != null) vm.settleSeason(openSeason) }
    // Prices that arrive after a Perorangan line was added fill its empty price; typed prices stay.
    LaunchedEffect(prices, draft.buyerType, draft.items.size) {
        if (SaleFormModel.fillConsumerPrices(draft, stock, prices, scope) != null) vm.edit { SaleFormModel.fillConsumerPrices(it, stock, prices, scope) ?: it }
    }
    var pickGreenhouse by remember { mutableStateOf(false) }
    var pickSeason by remember { mutableStateOf(false) }
    var pendingType by remember { mutableStateOf<String?>(null) }
    val correcting = draft.baseVersion != null || draft.lockedSeason
    FarmFormFrame(errors = state.errors, order = SaleErrorOrder, scrollKey = "sale-${draft.id}", header = {
        FarmFormHeader(if (draft.baseVersion == null) "Catat penjualan" else "Koreksi penjualan", state.saved, "sale-draft-status", "sale-close", cancel, !state.busy,
            showDraftStatus = false, closeLabel = "Batal", step = 1)
    }, bar = { FarmFormBar("sale-cancel", cancel, "sale-review", "Simpan", { vm.review(SaleFormModel.stockErrors(draft, stock, scope)) }, enabled = !state.busy, busy = state.busy, saveLabel = "Batal",
        total = {
            // Mockup Form penjualan: the running total in amber at the left of the bar.
            val totals = SaleFormModel.totals(draft, stock, scope)
            Column {
                Text("Total", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // The total gets a third of the bar; a sale in the millions shrinks to fit there instead of losing its last digit.
                androidx.compose.foundation.text.BasicText(totals.total?.let(SaleFormModel::money) ?: "Rp0", Modifier.testTag("sale-total"),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold,
                        color = farmToneColors(FarmTone.Sales).second), maxLines = 1,
                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 17.sp))
            }
        }) }) {
        val season = seasonName(context, draft.seasonId)
        // Fase 4 (mockup CatatPenjualan): the strip names the farm season; each fruit card names its greenhouse.
        if (farm) FarmContextStrip(scope.name.ifBlank { "Musim" },
            if (correcting) "Musim penjualan ini tetap" else listOf("Musim dipilih di sheet Catat", scope.names.values.sortedBy { it.lowercase() }.joinToString(", "))
                .filter { it.isNotBlank() }.joinToString(" · "), null, FarmIcon.Calendar,
            action = if (correcting) null else ({
                FarmStripAction("Ganti musim", { pickSeason = true }, Modifier.testTag("sale-season-change"), enabled = !state.busy)
            }))
        else FarmContextStrip(listOfNotNull(greenhouseName(context, draft.greenhouseId), season).joinToString(" · "),
            if (correcting) "Musim penjualan ini tetap" else if (season != null) "Musim berjalan, dipilih otomatis" else "Belum ada musim berjalan", null,
            action = if (correcting) null else ({
                FarmStripAction("Ganti GH", { pickGreenhouse = true }, Modifier.testTag("sale-gh-change"), enabled = !state.busy)
            }))
        if (!farm && !correcting && openSeason == null) Notice("Greenhouse ini belum punya musim berjalan. Mulai semai dulu atau pilih greenhouse lain.", true)
        state.errors["season"]?.let { FieldError(it) }

        FarmFormSection("Pembeli", com.inofarm.jogja.feature.sectionStatus(listOf("buyer_type", "customer", "buyer_whatsapp"), state.errors, draft.buyerType.isNotBlank()),
            FarmIcon.Account, FarmTone.Sales, "Wajib") {
            BuyerTypePicker(draft.buyerType, state.errors["buyer_type"]) { type ->
                // Leaving Mitra drops grade B and C lines; the manager confirms first instead of losing kg silently.
                if (type != draft.buyerType) { if (SaleFormModel.switchLoss(draft, type) != null) pendingType = type else vm.edit { SaleFormModel.switchType(it, type, stock, prices, scope) } }
            }
            state.errors["buyer_type"]?.let { Text(it, Modifier.padding(start = FarmSpace.Medium), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            com.inofarm.jogja.feature.customers.BuyerSection(draft, state.errors["customer"], state.errors["buyer_whatsapp"], buyerSearch, buyerSave) { change -> vm.edit(change) }
        }

        FruitSection(draft, context, stock, prices, sales, state.errors, vm, scope,
            onChangeGreenhouse = if (correcting) null else if (farm) ({ pickSeason = true }) else ({ pickGreenhouse = true }))
        // Mockup CatatPenjualan: kg and money per greenhouse above Pembayaran.
        val perGreenhouse = if (farm) SaleFormModel.greenhouseTotals(draft, scope) else emptyList()
        if (perGreenhouse.isNotEmpty()) Surface(Modifier.fillMaxWidth().testTag("sale-per-greenhouse"), shape = FarmShape.Card,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
            Column(Modifier.padding(horizontal = FarmSpace.Large, vertical = FarmSpace.Medium), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                perGreenhouse.forEach { (name, value) ->
                    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                        Text("Dari $name", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        val saleTotal = runCatching { draft.preview().total }.getOrNull()
        FarmFormSection("Pembayaran", com.inofarm.jogja.feature.sectionStatus(listOf("paid_at", "down_payment", "payment_method"), state.errors,
            draft.date.isNotBlank() && (draft.paid || (saleTotal?.let(draft::balance) != null && draft.paymentMethod.isNotBlank()))),
            FarmIcon.Wallet, FarmTone.Sales, "Wajib") {
            Text("Tipe pembayaran", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(true to "Lunas", false to "DP").forEach { (paid, label) ->
                    androidx.compose.material3.FilterChip(selected = draft.paid == paid,
                        onClick = { vm.edit { it.copy(paid = paid) } },
                        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary),
                        leadingIcon = if (draft.paid == paid) ({ FarmControlIcon(FarmIcon.Check, null) }) else null,
                        label = { Text(label) }, modifier = Modifier.testTag(if (paid) "sale-paid" else "sale-dp"))
                }
            }
            if (!draft.paid) {
                FinanceField("Jumlah DP", draft.downPayment, { value -> vm.edit { it.copy(downPayment = value) } },
                    "sale-down-payment", state.errors["down_payment"], KeyboardType.Decimal, visual = IdrGrouping, leadingIcon = { Text("Rp") })
                FarmFact("Total penjualan", saleTotal?.let(SaleFormModel::money) ?: "Belum dihitung")
                FarmFact("Sisa pembayaran", saleTotal?.let(draft::balance)?.let(SaleFormModel::money) ?: "Belum dihitung",
                    Modifier.testTag("sale-balance"), prominent = true)
            }
            FarmFieldPair({ FinanceDateField(if (draft.paid) "Tanggal lunas" else "Tanggal jual", draft.date, { value -> vm.edit { it.copy(date = value) } }, "sale-date", state.errors["paid_at"]) },
                { FinanceTimeField("Jam (WIB)", draft.time, { value -> vm.edit { it.copy(time = value) } }, "sale-time") }, minPairWidth = 320.dp)
            FarmChoiceChips("Metode pembayaran", draft.paymentMethod.ifBlank { null },
                listOf("qris" to "QRIS", "transfer" to "Transfer", "cash" to "Tunai").map { (id, name) -> JSONObject().put("id", id).put("name", name) }, "sale-payment") { id ->
                vm.edit { it.copy(paymentMethod = id) }
            }
            state.errors["payment_method"]?.let { FieldError(it) }
            FinanceField("Keterangan (opsional)", draft.notes, { value -> vm.edit { it.copy(notes = value) } }, "sale-notes", state.errors["notes"], singleLine = false)
            if (draft.baseVersion != null) FinanceField(vm.reasonLabel, draft.reason, { value -> vm.edit { it.copy(reason = value) } }, "sale-reason", state.errors["reason"], singleLine = false)
        }

        val lineErrors = state.errors.keys.any { it.startsWith("items.") }
        val shown = setOf("season", "buyer_type", "customer", "paid_at", "down_payment", "payment_method", "notes", "reason")
        val rest = state.errors.filterKeys { it !in shown && !it.startsWith("items.") }.values.distinct()
        if (lineErrors) Notice("Periksa baris buah yang ditandai merah.", true)
        rest.forEach { Notice(it, true) }
        state.message?.let { Notice(it, true) }
    }
    pendingType?.let { type ->
        val loss = SaleFormModel.switchLoss(draft, type)
        if (loss == null) { LaunchedEffect(type) { pendingType = null }; return@let }
        AlertDialog(onDismissRequest = { pendingType = null }, containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Ganti ke ${BuyerTypes.label(type)}?") },
            text = { Text(loss, Modifier.testTag("sale-switch-loss")) },
            confirmButton = { TextButton({ pendingType = null; vm.edit { SaleFormModel.switchType(it, type, stock, prices, scope) } }, Modifier.testTag("sale-switch-confirm")) { Text("Ganti dan hapus") } },
            dismissButton = { TextButton({ pendingType = null }, Modifier.testTag("sale-switch-cancel")) { Text("Tetap Mitra") } })
    }
    if (pickGreenhouse) FarmPicker(
        title = "Pilih greenhouse",
        options = context.greenhouses.filter { it.optBoolean("active", true) }.map { FarmOption(it.getString("id"), it.optString("name")) },
        selected = draft.greenhouseId, optionTag = { "sale-gh-option-$it" }, onDismiss = { pickGreenhouse = false },
        onSelect = { id -> pickGreenhouse = false; vm.changeGreenhouse(id) }, sheet = true)
    if (pickSeason) FarmPicker(
        title = "Pilih musim",
        options = SaleScope.running(context.seasons).map { (id, name) -> FarmOption(id, name.ifBlank { "Musim" }) },
        selected = draft.farmSeasonId, optionTag = { "sale-season-option-$it" }, onDismiss = { pickSeason = false },
        onSelect = { id -> pickSeason = false; vm.changeFarmSeason(id) }, sheet = true)
}

/** The greenhouse of a fruit card (Fase 4); a button when the line may move to another member greenhouse. */
@Composable private fun GreenhouseChip(name: String, tag: String, onClick: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val label = @Composable { Text(name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
    // At most 132 dp, so a long greenhouse name never pushes the variety name off the card (real-device run, Fase 4).
    if (onClick == null) Surface(Modifier.widthIn(max = 132.dp).testTag(tag), shape = RoundedCornerShape(10.dp), color = colors.surfaceVariant) {
        Box(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) { label() }
    } else Surface(onClick, Modifier.widthIn(max = 132.dp).heightIn(min = FarmSpace.Touch).testTag(tag).semantics { contentDescription = "Greenhouse $name, ganti greenhouse" },
        shape = RoundedCornerShape(10.dp), color = colors.surfaceVariant) {
        Row(Modifier.padding(start = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f, fill = false)) { label() }
            CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) { Box(Modifier.size(18.dp)) { FarmControlIcon(FarmIcon.ChevronDown, null) } }
        }
    }
}

/** Error keys in the order the form shows them, so "Belum bisa disimpan" names the topmost problem (UI audit 28 Nov 2026). */
private val SaleErrorOrder = listOf("reason", "season", "buyer_type", "customer", "buyer_whatsapp", "items", "total", "paid_at", "payment_method", "down_payment", "notes")

/**
 * Who bought (mockup Form penjualan): a "Pembeli" card in the sales amber with three type cards — the chosen one amber
 * with an amber edge, the others soft — and the buyer search under them.
 */
@Composable private fun BuyerTypePicker(selected: String, error: String? = null, onSelect: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val (amberSurface, amberInk) = farmToneColors(FarmTone.Sales)
    Column(Modifier.fillMaxWidth().farmErrorAnchor(error), verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        val cards: @Composable (Modifier) -> Unit = { modifier ->
            BuyerTypeCards.forEach { (id, name, about) ->
                val on = id == selected
                Surface(modifier.testTag("sale-type-$id").semantics { contentDescription = "$name, $about" }
                    .selectable(on, role = Role.RadioButton, onClick = { onSelect(id) }),
                    shape = FarmShape.Card, color = if (on) amberSurface else colors.surfaceVariant, contentColor = if (on) amberInk else colors.onSurface,
                    border = if (on) BorderStroke(1.5.dp, amberInk) else if (error != null) BorderStroke(1.dp, colors.error) else null) {
                    Column(Modifier.padding(horizontal = FarmSpace.Small, vertical = FarmSpace.Medium), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FarmControlIcon(when (id) { "retail" -> FarmIcon.Store; "partner" -> FarmIcon.Truck; else -> FarmIcon.Account }, null)
                        Text(name, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp), fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1)
                    }
                }
            }
        }
        // Three cards side by side only fit at the default font; from 1.15 a word such as "Perorangan" broke mid-word (U8).
        if (LocalDensity.current.fontScale > 1.15f) Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) { cards(Modifier.fillMaxWidth()) }
        else Row(Modifier.selectableGroup().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) { cards(Modifier.weight(1f).fillMaxHeight()) }
    }
}

@Composable private fun QualityChip(quality: String?) {
    val label = SaleFormModel.qualityLabel(quality)
    if (label.isNotBlank()) FarmStatusChip(label, tone = if (quality == "defective") FarmTone.Amber else FarmTone.Good)
}

@Composable private fun FruitSection(draft: SaleDraft, context: CultivationUiState, stock: SaleStock, prices: List<JSONObject>, sales: List<JSONObject>,
                                     errors: Map<String, String>, vm: SaleEntryViewModel, scope: SaleScope, onChangeGreenhouse: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val farm = SaleFormModel.farm(draft)
    val options = SaleFormModel.options(draft, stock, scope)
    var moveCard by remember { mutableStateOf<Pair<String, String>?>(null) }
    /** Why the last "Pindah ke greenhouse" was refused, shown under the fruit until the next move. */
    var moveNotice by remember { mutableStateOf<String?>(null) }
    val byKey = options.associateBy { it.groupId to it.gradeId }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // The stock line wraps under the heading instead of squeezing it into one word per line (U8).
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = FarmSpace.Tiny), verticalArrangement = Arrangement.spacedBy(2.dp),
            horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.Bottom) {
            Text("Buah yang dijual", Modifier.padding(end = FarmSpace.Small).semantics { heading() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (farm) Text("Stok ${scope.name.ifBlank { "musim ini" }}", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            else seasonName(context, draft.seasonId)?.let { Text("Stok ${greenhouseName(context, draft.greenhouseId)} · $it", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant) }
        }
        fun indexOf(line: SaleLine) = draft.items.indexOfFirst { it.id == line.id }
        fun editLine(updated: SaleLine) = vm.edit { d -> d.copy(items = d.items.map { if (it.id == updated.id) updated else it }) }
        val cards = SaleFormModel.cards(draft, stock, scope)
        val groupCounts = cards.groupingBy { it.groupId }.eachCount()
        cards.forEach { card -> key(card.groupId, card.gradeId) {
            val option = byKey[card.groupId to card.gradeId]
            Surface(Modifier.farmCardShadow().fillMaxWidth().testTag("sale-stock-${card.groupId}-${card.gradeId}"), shape = FarmShape.Card, color = colors.surface,
                border = farmCardEdge()) {
                Column(Modifier.padding(start = FarmSpace.Large, end = FarmSpace.Large, top = 6.dp, bottom = FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                        if (farm) GreenhouseChip(card.greenhouseName, "sale-line-gh-${card.groupId}-${card.gradeId}",
                            if (scope.members.size > 1) ({ moveCard = card.groupId to card.gradeId }) else null)
                        Text(card.varietyName.ifBlank { "Buah" }, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        QualityChip(card.quality)
                        Spacer(Modifier.weight(1f))
                        if (!farm) Text("sisa ${SaleFormModel.kg(card.availableKg)} kg", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant)
                        IconButton({ vm.edit { SaleFormModel.removeCard(it, card.groupId, card.gradeId) } }, Modifier.offset(x = 10.dp).testTag("sale-remove-${card.groupId}-${card.gradeId}")) {
                            CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                                FarmControlIcon(FarmIcon.Close, "Hapus ${SaleFormModel.optionName(option ?: StockOption(card.groupId, card.gradeId, card.varietyName, card.quality, card.availableKg), scope)}")
                            }
                        }
                    }
                    if (farm) Text("Sisa ${card.greenhouseName} ${SaleFormModel.kg(card.availableKg)} kg", Modifier.testTag("sale-stock-left-${card.groupId}-${card.gradeId}"),
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant)
                    card.lines.forEach { line -> key(line.id) {
                        val index = indexOf(line)
                        val graded = line.buyerGrade.isNotBlank()
                        val body: @Composable ColumnScope.() -> Unit = {
                            if (graded) Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Grade ${line.buyerGrade}", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                                    color = farmToneColors(FarmTone.Amber).second)
                                if (card.lines.size > 1) TextButton({ vm.edit { d -> d.copy(items = d.items.filterNot { it.id == line.id }) } },
                                    Modifier.heightIn(min = FarmSpace.Touch).testTag("sale-remove-grade-${line.id}")) { Text("Hapus grade") }
                            }
                            errors["items.$index.buyer_grade"]?.let { FieldError(it) }
                            FarmFieldPair({
                                FinanceField("Bobot", line.quantity, { editLine(line.copy(quantity = it)) }, "sale-kg-${line.id}", errors["items.$index.quantity"],
                                    KeyboardType.Decimal, suffix = "kg", prominent = true)
                            }, {
                                FinanceField(if (graded) "Buah (opsional)" else "Jumlah buah (opsional)", line.fruitCount, { editLine(line.copy(fruitCount = it)) }, "sale-fruit-${line.id}", errors["items.$index.fruit_count"],
                                    KeyboardType.Number, suffix = "buah", prominent = true)
                            })
                            FinanceField("Harga per kg", line.price, { editLine(line.copy(price = it)) }, "sale-price-${line.id}", errors["items.$index.price"],
                                KeyboardType.Decimal, suffix = "/kg", prominent = true, visual = IdrGrouping, leadingIcon = { Text("Rp", color = colors.onSurfaceVariant) })
                            Text(SaleFormModel.priceHint(draft, option, prices, sales, line), Modifier.testTag("sale-price-hint-${line.id}"),
                                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            errors["items.$index.source"]?.let { FieldError(it) }
                            SaleFormModel.lineCalc(line)?.let { (calc, amount) ->
                                Row(Modifier.fillMaxWidth()) {
                                    Text(calc, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant)
                                    Text(amount, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        if (graded) Surface(Modifier.fillMaxWidth(), shape = FarmShape.Tile, color = colors.surfaceVariant.copy(alpha = 0.35f), border = BorderStroke(1.dp, colors.outlineVariant)) {
                            Column(Modifier.padding(FarmSpace.Medium), verticalArrangement = Arrangement.spacedBy(10.dp), content = body)
                        } else Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = body)
                    } }
                    if (card.canAddGrade) {
                        val tag = if ((groupCounts[card.groupId] ?: 0) > 1) "sale-add-grade-${card.groupId}-${card.gradeId}" else "sale-add-grade-${card.groupId}"
                        OutlinedButton({ vm.edit { SaleFormModel.addGrade(it, card.groupId, card.gradeId) } }, shape = FarmShape.Control,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag(tag)) { Text("Tambah grade ${card.varietyName}") }
                    }
                    HorizontalDivider(color = colors.outlineVariant)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                        Text(card.after(), Modifier.weight(1f).testTag("sale-after-${card.groupId}-${card.gradeId}"), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = if (card.short) colors.error else colors.onSurfaceVariant, fontWeight = if (card.short) FontWeight.Bold else null)
                        Text(card.sum(), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant)
                    }
                }
            }
        } }
        // Lines from older drafts whose harvest is no longer known: they stay, with their numbers, until fruit is picked again.
        draft.items.filter { it.groupId.isBlank() || it.gradeId.isBlank() }.forEach { line -> key(line.id) {
            val index = indexOf(line)
            FarmFormSection("Buah belum dipilih") {
                FieldError(errors["items.$index.source"] ?: "Pilih buah lagi.")
                Text("Bobot ${line.quantity.ifBlank { "-" }} kg, harga ${line.price.ifBlank { "-" }} per kg.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                // A line moved to another greenhouse picks its fruit from that greenhouse only.
                val choices = options.filter { !farm || line.greenhouseId.isBlank() || it.greenhouseId == line.greenhouseId }
                FarmChoiceChips("Buah dan kualitas", null, choices.map { JSONObject().put("id", "${it.groupId}|${it.gradeId}").put("name", SaleFormModel.optionName(it, scope)) }, "sale-pick-${line.id}") { id ->
                    val picked = choices.find { "${it.groupId}|${it.gradeId}" == id }
                    editLine(line.copy(groupId = id.substringBefore('|'), gradeId = id.substringAfter('|'), greenhouseId = if (farm) picked?.greenhouseId.orEmpty() else line.greenhouseId))
                }
                TextButton({ vm.edit { d -> d.copy(items = d.items.filterNot { it.id == line.id }) } }, Modifier.heightIn(min = FarmSpace.Touch)) { Text("Hapus baris ini") }
            }
        } }
        val more = SaleFormModel.more(draft, stock, scope)
        if (more.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
            Text(if (cards.isEmpty()) "Pilih buah" else "Tambah buah lain", Modifier.padding(horizontal = FarmSpace.Tiny), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            // Mockup: soft full-width rows, the stock left on the right.
            Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                more.forEach { option ->
                    // Revisi 11 Des 2026: Layak reads green and Cacat amber, so the two never look alike.
                    val (toneBg, toneInk) = when (option.quality) {
                        "saleable" -> farmToneColors(FarmTone.Good)
                        "defective" -> farmToneColors(FarmTone.Amber)
                        else -> colors.surfaceVariant to colors.onSurface
                    }
                    Button({ vm.edit { SaleFormModel.addLine(it, option, if (it.buyerType == "consumer") SaleFormModel.consumerPrice(prices, option) else null) } },
                        enabled = draft.items.size < 30, shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = toneBg, contentColor = toneInk),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("sale-add-${option.groupId}-${option.gradeId}")) {
                        CompositionLocalProvider(LocalContentColor provides colors.primary) { Box(Modifier.size(18.dp)) { FarmControlIcon(FarmIcon.Add, null) } }
                        Spacer(Modifier.width(6.dp))
                        Text(SaleFormModel.optionName(option, scope), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width(6.dp))
                        Text("sisa ${SaleFormModel.kg(option.availableKg)} kg", color = toneInk.copy(alpha = 0.8f), fontWeight = FontWeight.Normal)
                    }
                }
            }
        } else if (cards.isEmpty() && (farm || draft.seasonId.isNotBlank())) {
            // Nothing to sell stops the form here with the reason and a way out, instead of letting the manager fill
            // in payment details only to read "Pilih buah yang dijual" (UI audit 28 Nov 2026, U2).
            val text = if (farm) "${scope.name.ifBlank { "Musim ini" }} belum punya panen tercatat yang masih tersisa. Catat panen dulu, atau jual dari musim lain."
                else "${greenhouseName(context, draft.greenhouseId)} belum punya panen tercatat yang masih tersisa di musim ini. Catat panen dulu, atau jual dari greenhouse lain."
            com.inofarm.jogja.core.design.FarmEmptyState(FarmIcon.Basket, "Belum ada buah untuk dijual", text,
                Modifier.farmErrorAnchor(errors["items"]).testTag("sale-no-stock"), tone = FarmTone.Amber,
                action = onChangeGreenhouse?.let { (if (farm) "Ganti musim" else "Ganti GH") to it })
        }
        if (!(cards.isEmpty() && more.isEmpty() && (farm || draft.seasonId.isNotBlank()))) errors["items"]?.let { FieldError(it) }
        moveNotice?.let { Box(Modifier.testTag("sale-move-conflict")) { FieldError(it) } }
        moveCard?.let { (group, grade) ->
            val from = cards.find { it.groupId == group && it.gradeId == grade }?.greenhouseId
            FarmPicker(title = "Pindah ke greenhouse", options = scope.names.entries.sortedBy { it.value.lowercase() }.map { FarmOption(it.key, it.value) },
                selected = from.orEmpty(), optionTag = { "sale-line-gh-option-$it" }, onDismiss = { moveCard = null },
                onSelect = { id ->
                    moveCard = null
                    moveNotice = if (id == from) null else SaleFormModel.moveConflict(draft, group, grade, id, stock, scope)
                    if (id != from && moveNotice == null) vm.edit { SaleFormModel.changeCardGreenhouse(it, group, grade, id, stock, scope) }
                }, sheet = true)
        }
    }
}


/** Ringkasan, step 2 of 2: total, who and when, the fruit sold, and how much stock each harvest keeps after the sale. */
@Composable fun SaleReview(draft: SaleDraft, context: CultivationUiState, busy: Boolean, onBack: () -> Unit, onQueue: () -> Unit, credit: Map<String, BigDecimal> = emptyMap()) {
    val colors = MaterialTheme.colorScheme
    val stock = remember(context, credit) { saleStock(context, credit) }
    val farm = SaleFormModel.farm(draft)
    val scope = remember(context.seasons, context.greenhouses, draft.farmSeasonId) { SaleScope.of(draft.farmSeasonId, context.seasons, context.greenhouses) }
    val cards = SaleFormModel.cards(draft, stock, scope)
    val totals = SaleFormModel.totals(draft, stock, scope)
    FarmFormFrame(header = {
        Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                IconButton(onBack, enabled = !busy, modifier = Modifier.testTag("sale-back-top")) { FarmControlIcon(FarmIcon.ChevronLeft, "Kembali ke isian") }
                Text("Ringkasan penjualan", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            FarmEntrySteps(2)
        }
    }, bar = { FarmFormBar("sale-back", onBack, "sale-queue", "Simpan", onQueue, enabled = !busy, mainIcon = true, saveLabel = "Ubah", busy = busy) }) {
        FarmHeroCard(motif = false) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (draft.customer.isNotBlank()) "Total penjualan ke ${draft.customer}" else "Total penjualan", style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(totals.total?.let(SaleFormModel::money) ?: "Rp0", Modifier.testTag("sale-total-fact"),
                    style = FarmType.HeroNumber.copy(fontSize = 34.sp, lineHeight = 40.sp), color = MaterialTheme.colorScheme.secondary)
                Text(listOfNotNull("${SaleFormModel.kg(totals.kg)} kg", totals.fruit?.let { "$it buah" }, totals.average?.let { "rata-rata ${SaleFormModel.money(it)}/kg" }).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text("Rincian penjualan", Modifier.padding(horizontal = FarmSpace.Tiny).semantics { heading() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Surface(Modifier.farmCardShadow().fillMaxWidth(), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
            Column(Modifier.padding(horizontal = FarmSpace.Large, vertical = 6.dp)) {
                val rows = buildList {
                    add(Triple("Pembeli", draft.customer.ifBlank { "Tidak dicatat" }, listOfNotNull(BuyerTypes.label(draft.buyerType),
                        draft.buyerWhatsapp.ifBlank { null }, if (draft.buyerId.isNotBlank() && !draft.buyerExisting) "pembeli baru, masuk daftar" else null).joinToString(" · ")))
                    if (farm) add(Triple("Musim", scope.name.ifBlank { "Musim" }, draft.items.map { it.greenhouseId }.filter { it.isNotBlank() }.distinct()
                        .map(scope::greenhouseName).joinToString(", ").ifBlank { null }))
                    else add(Triple("Greenhouse", listOfNotNull(greenhouseName(context, draft.greenhouseId), seasonName(context, draft.seasonId)).joinToString(" · "), null))
                    add(Triple(draft.paymentLabel, whenLabel(draft.date, draft.time).substringAfter(", ").replace(" · ", ", "), null))
                    draft.methodLabel?.let { add(Triple("Metode pembayaran", it, null)) }
                    draft.deposit()?.let { add(Triple("Jumlah DP", SaleFormModel.money(it), null)) }
                    totals.total?.let(draft::balance)?.let { add(Triple("Sisa pembayaran", SaleFormModel.money(it), null)) }
                    if (draft.notes.isNotBlank()) add(Triple("Keterangan", draft.notes, null))
                    if (draft.reason.isNotBlank()) add(Triple("Alasan koreksi", draft.reason, null))
                }
                rows.forEachIndexed { index, (label, value, note) ->
                    if (index > 0) HorizontalDivider(color = colors.outlineVariant)
                    Row(Modifier.fillMaxWidth().padding(vertical = FarmSpace.Medium).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                        Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.End) }
                        }
                    }
                }
            }
        }
        Text("Buah yang dijual", Modifier.padding(horizontal = FarmSpace.Tiny).semantics { heading() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Surface(Modifier.farmCardShadow().fillMaxWidth(), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
            Column {
                draft.items.forEachIndexed { index, line ->
                    if (index > 0) HorizontalDivider(Modifier.padding(horizontal = FarmSpace.Large), color = colors.outlineVariant)
                    val card = cards.find { it.lines.any { l -> l.id == line.id } }
                    Column(Modifier.fillMaxWidth().padding(horizontal = FarmSpace.Large, vertical = 14.dp).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                            Text(listOfNotNull(if (farm && line.greenhouseId.isNotBlank()) scope.greenhouseName(line.greenhouseId) else null,
                                card?.varietyName?.ifBlank { null } ?: "Buah belum dipilih").joinToString(" · "), Modifier.weight(1f, fill = false),
                                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            QualityChip(card?.quality)
                            if (line.buyerGrade.isNotBlank()) FarmStatusChip("Grade ${line.buyerGrade}", tone = FarmTone.Amber)
                            Spacer(Modifier.weight(1f))
                            SaleFormModel.lineCalc(line)?.let { Text(it.second, style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold) }
                        }
                        val price = runCatching { SaleFormModel.money(SaleDraft.decimal(line.price, false)) + "/kg" }.getOrDefault("harga belum diisi")
                        Text(SaleFormModel.amountLine(listOf(line)) + " · " + price, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        val perGreenhouse = if (farm) SaleFormModel.greenhouseTotals(draft, scope) else emptyList()
        if (perGreenhouse.size > 1) {
            Text("Per greenhouse", Modifier.padding(horizontal = FarmSpace.Tiny).semantics { heading() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Surface(Modifier.farmCardShadow().fillMaxWidth().testTag("sale-summary-per-greenhouse"), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
                Column(Modifier.padding(horizontal = FarmSpace.Large, vertical = 6.dp)) {
                    perGreenhouse.forEachIndexed { index, (name, value) ->
                        if (index > 0) HorizontalDivider(color = colors.outlineVariant)
                        Row(Modifier.fillMaxWidth().padding(vertical = FarmSpace.Medium).semantics(mergeDescendants = true) {}) {
                            Text("Dari $name", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                            Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        if (cards.isNotEmpty()) {
            Text("Stok panen sesudah disimpan", Modifier.padding(horizontal = FarmSpace.Tiny).semantics { heading() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Surface(Modifier.farmCardShadow().fillMaxWidth(), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
                Column(Modifier.padding(horizontal = FarmSpace.Large, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    cards.forEach { card ->
                        val name = listOf(card.greenhouseName, card.varietyName.ifBlank { "Buah" } + " " + SaleFormModel.qualityLabel(card.quality))
                            .map { it.trim() }.filter { it.isNotBlank() }.joinToString(" · ")
                        Column(Modifier.fillMaxWidth().testTag("sale-summary-stock-${card.groupId}-${card.gradeId}").semantics(mergeDescendants = true) {},
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth()) {
                                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("${SaleFormModel.kg(card.availableKg)} kg → ", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant)
                                Text(if (card.short) "kurang" else "${SaleFormModel.kg(card.afterKg)} kg", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold, color = if (card.short) colors.error else colors.onSurface)
                            }
                            val left = if (card.availableKg.signum() > 0) card.afterKg.divide(card.availableKg, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f) else 0f
                            Row(Modifier.fillMaxWidth().height(8.dp).background(colors.surfaceVariant, RoundedCornerShape(4.dp))) {
                                if (left > 0f) Box(Modifier.weight(left).fillMaxHeight().background(colors.primary, RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp)))
                                if (left < 1f) Box(Modifier.weight(1f - left).fillMaxHeight().background(SoldShare, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)))
                            }
                            (if (card.short) card.after() else card.fifoText())?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = if (card.short) colors.error else colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        FarmInfoCard {
            Text("Sesudah disimpan, penjualan ini masuk ke Penjualan ${(if (farm) scope.name.ifBlank { null } else seasonName(context, draft.seasonId)) ?: "musim ini"} di tab Keuangan sebagai ${BuyerTypes.label(draft.buyerType)}.",
                style = MaterialTheme.typography.bodyMedium)
        }
        if (draft.replaceValidationRejected) Notice("Perbaikan ini dikirim sebagai catatan baru. Catatan yang ditolak tetap ada di riwayat.")
    }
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
    draft.deposit()?.let { FarmFact("Jumlah DP", SaleFormModel.money(it)) }
    (acceptedTotal?.toBigDecimalOrNull() ?: preview?.total)?.let(draft::balance)?.let {
        FarmFact("Sisa pembayaran", SaleFormModel.money(it), prominent = true)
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
