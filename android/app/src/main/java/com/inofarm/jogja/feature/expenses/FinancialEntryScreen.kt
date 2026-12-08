package com.inofarm.jogja.feature.expenses

import com.inofarm.jogja.core.design.farmCardEdge
import com.inofarm.jogja.core.design.farmCardShadow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.animateContentSize
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.RecordKind
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.database.QueuedOperation
import com.inofarm.jogja.core.design.FarmPageTitle
import com.inofarm.jogja.core.design.FarmActionRow
import com.inofarm.jogja.core.design.FarmIcon
import com.inofarm.jogja.core.design.FarmRowDivider
import com.inofarm.jogja.core.design.FarmSheetHeading
import com.inofarm.jogja.core.design.FarmDraftStatus
import com.inofarm.jogja.core.design.FarmFact
import com.inofarm.jogja.core.design.FarmMenuHeader
import com.inofarm.jogja.core.design.FarmPanel
import com.inofarm.jogja.core.design.FarmSection
import com.inofarm.jogja.core.design.FarmShape
import com.inofarm.jogja.core.design.FarmSpace
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.*
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.history.*
import org.json.JSONObject
import java.math.BigDecimal
import com.inofarm.jogja.core.design.FarmChoiceChips
import com.inofarm.jogja.core.design.FarmControlIcon
import com.inofarm.jogja.core.design.FarmHeroCard
import com.inofarm.jogja.core.design.FarmIconTile
import com.inofarm.jogja.core.design.FarmTone
import com.inofarm.jogja.core.design.ForestScheme
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.inofarm.jogja.core.design.farmRowFocus
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import java.text.NumberFormat
import java.util.Locale

/** "Rp350.000", or "Rp350.000,50" when there are cents: the same whole-rupiah look as the home and finance heroes. */
internal fun moneyLabel(value:String)=runCatching {com.inofarm.jogja.core.design.FarmFormat.money(BigDecimal(value))}.getOrDefault("Nominal belum lengkap: $value")
private fun option(id:String,name:String)=JSONObject().put("id",id).put("name",name)
private fun sourceName(row:JSONObject)="${moneyLabel(row.optString("amount"))} · ${row.optString("notes").ifBlank {"Pembayaran operasi"}} · ${timeLabel(row.optString("paid_at"))}"

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun FinancialHub(session:FinanceSession,context:CultivationUiState,entry:FinancialEntryViewModel,
    expense:HistoryUiState,expenseVm:HistoryViewModel,allocation:HistoryUiState,allocationVm:HistoryViewModel,queue:List<QueuedOperation>,sales:com.inofarm.jogja.feature.sales.SaleEntryViewModel,saleHistory:HistoryUiState,saleHistoryVm:HistoryViewModel,asset:com.inofarm.jogja.feature.assets.AssetWorkspace,reports:com.inofarm.jogja.feature.reports.SeasonReportWorkspace,investments:com.inofarm.jogja.feature.investments.InvestmentWorkspace,onSync:()->Unit,
    initialKind: String = RecordKind.EXPENSE.wire, linkRevision: Int = 0,
    homeRepository: com.inofarm.jogja.feature.managerhome.ManagerHomeRepository? = null, ticket: Long = 0L, syncUpdate: Long = 0L,
    /** Opens an expense for correction; spend records go to the Belanja form. */
    openExpense: (LocalRecord, Boolean) -> Unit = entry::open,
    /** "Catat pembayaran": the Belanja form, as Catat → Uang keluar; [String] is the greenhouse picked here. */
    onNewPayment: (String) -> Unit) {
    // The greenhouse picked for real costs stays picked while the app runs (per account), instead of resetting to
    // "Belum dipilih" each time the tab is left (QA 28 Nov 2026).
    var gh by rememberSaveable {mutableStateOf(LastFinanceGreenhouse.of(session.scope.key))}
    LaunchedEffect(gh) {LastFinanceGreenhouse.remember(session.scope.key,gh)}
    var selected by key(linkRevision) { rememberSaveable { mutableStateOf(initialKind) } }
    val greenhouses = context.greenhouses.filter { it.optBoolean("active", true) }
    val canRecord = greenhouses.any { it.optString("id") == gh }
    LaunchedEffect(context.greenhouses,context.lastSyncedAt) {
        if (gh.isNotBlank() && !canRecord && (context.greenhouses.isNotEmpty() || context.lastSyncedAt != null)) gh=""
    }
    val kind=RecordKind.entries.single {it.wire==selected}
    val home = if (homeRepository != null && canRecord)
        com.inofarm.jogja.feature.managerhome.rememberManagerHome(homeRepository, session, ticket, gh, syncUpdate, null, 0L) else null
    val cashSnapshot = home?.snapshot?.takeIf { it.selection == gh }
    var showTools by rememberSaveable { mutableStateOf(false) }
    // A kind chip keeps the hero and chips in place; only the list under them fades in.
    var kindChanged by remember { mutableStateOf(false) }
    val haptics = com.inofarm.jogja.core.design.rememberFarmHaptics()
    key(kind) {
        HistoryScreen(session,context,when(kind) {RecordKind.ASSET -> asset.history;RecordKind.DEPRECIATION -> asset.depreciation;RecordKind.EXPENSE -> expense;RecordKind.SALE -> saleHistory;else -> allocation},when(kind) {RecordKind.ASSET -> asset.historyVm;RecordKind.DEPRECIATION -> asset.depreciationVm;RecordKind.EXPENSE -> expenseVm;RecordKind.SALE -> saleHistoryVm;else -> allocationVm},queue,
            canopy=true,onEdit={record,replace -> if(kind in setOf(RecordKind.ASSET,RecordKind.DEPRECIATION)) {asset.vm.open(record,replace);if(kind==RecordKind.ASSET) asset.historyVm.close() else asset.depreciationVm.close()} else if(kind==RecordKind.SALE) {sales.open(record,replace,com.inofarm.jogja.feature.sales.saleStock(context));saleHistoryVm.close()} else if(kind==RecordKind.EXPENSE) {openExpense(record,replace);expenseVm.close()} else {entry.open(record,replace);allocationVm.close()}},kind=kind,onSync=onSync,contentFade=kindChanged,
            historyKindPicker={
                FarmChoiceChips("Riwayat keuangan",selected,listOf(option(RecordKind.EXPENSE.wire,"Pembayaran"),option(RecordKind.SALE.wire,"Penjualan lunas"),option(RecordKind.COST_ALLOCATION.wire,"Alokasi biaya"),option(RecordKind.ASSET.wire,"Aset"),option(RecordKind.DEPRECIATION.wire,"Penyusutan")),"expense-history-kind",scroll=true) {
                    if (it != selected) { kindChanged = true; haptics.segmentTick() }
                    selected=it
                }
            }) {
            item("finance-workspace") {
                // Mockup Biaya nyata (riwayat): a light card with this month's payments and a count chip, not a forest hero:
                // these are reference costs, the season figures do not use them. The greenhouse picker stays because a new
                // payment needs one.
                val colors = MaterialTheme.colorScheme
                androidx.compose.material3.Surface(Modifier.fillMaxWidth().farmCardShadow().animateContentSize(androidx.compose.animation.core.tween(com.inofarm.jogja.core.design.FarmMotion.State)),
                    shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (cashSnapshot != null) {
                            val cash = cashSnapshot.cash
                            val payments = cash.getJSONObject("payments")
                            val month = java.time.LocalDate.parse(cash.getString("from"))
                                .format(java.time.format.DateTimeFormatter.ofPattern("MMMM", Locale.forLanguageTag("id-ID")))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text("Pembayaran $month${if (home?.cached == true) " · data tersimpan" else ""}", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                        color = colors.onSurfaceVariant)
                                    Text(moneyLabel(payments.getString("amount")), Modifier.testTag("expense-month-total"),
                                        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold)
                                }
                                com.inofarm.jogja.core.design.FarmStatusChip("${payments.getLong("records")} catatan")
                            }
                            HorizontalDivider(color = colors.surfaceVariant)
                        }
                        Choice("Greenhouse pencatatan",gh,greenhouses,"expense-gh",loading=context.loading) {gh=it}
                        if (cashSnapshot == null) Text(if (canRecord) "Pembayaran bulan ini ada di Beranda." else "Pilih greenhouse untuk mencatat pembayaran.",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = colors.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            // Mockup `.btn.sm`: 14 px labels, so both fit on one line at normal font size.
                            val pad = PaddingValues(horizontal = 12.dp)
                            OutlinedButton(onClick={showTools=true},shape=RoundedCornerShape(14.dp), border = BorderStroke(1.dp, colors.outline), contentPadding = pad,
                                modifier=Modifier.weight(1f).heightIn(min=FarmSpace.Touch).testTag("finance-tools")) {
                                Text("Alat keuangan", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                            }
                            Button(onClick={onNewPayment(gh)},enabled=canRecord,shape=RoundedCornerShape(14.dp), contentPadding = pad,
                                modifier=Modifier.weight(1.25f).heightIn(min=FarmSpace.Touch).testTag("expense-new")) {
                                Text("Catat pembayaran", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
    if (showTools) ModalBottomSheet(
        onDismissRequest = { showTools = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = { WindowInsets.safeDrawing }
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = FarmSpace.Page)) {
            FarmSheetHeading("Alat keuangan", { showTools = false }, closeTag = "finance-tools-close")
            greenhouses.find { it.optString("id") == gh }?.optString("name")?.takeIf { it.isNotBlank() }?.let {
                Text("Untuk $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = FarmSpace.Large),
                verticalArrangement = Arrangement.spacedBy(FarmSpace.Large)) {
                if (!canRecord) Notice("Pilih greenhouse pencatatan di Keuangan untuk mencatat transaksi atau aset.")
                FarmSection("Catat dan alokasi") {
                    Column {
                        FinanceTool("Catat pembayaran aset", "Pembelian alat atau bangunan, bebannya lewat penyusutan", FarmIcon.Wallet, "expense-asset-new", canRecord) {
                            showTools = false; entry.newAsset(gh)
                        }
                        FarmRowDivider(44.dp + FarmSpace.Medium)
                        FinanceTool("Catat perolehan aset", "Pilih pembayaran aset, nilai sisa, dan umur pakai", FarmIcon.Asset, "asset-new", canRecord) {
                            showTools = false; asset.vm.new(gh, com.inofarm.jogja.feature.assets.AssetKind.ASSET)
                        }
                        FarmRowDivider(44.dp + FarmSpace.Medium)
                        FinanceTool("Alokasi penyusutan", "Catat beban pemakaian aset per musim", FarmIcon.Depreciation, "depreciation-new", canRecord) {
                            showTools = false; asset.vm.new(gh, com.inofarm.jogja.feature.assets.AssetKind.ALLOCATION)
                        }
                        FarmRowDivider(44.dp + FarmSpace.Medium)
                        FinanceTool("Catat penjualan lunas", "Pilih rincian panen, kg terjual, harga, dan waktu pelunasan", FarmIcon.Payment, "sale-new", canRecord) {
                            showTools = false; sales.new(gh)
                        }
                    }
                }
                FarmSection("Hitung hasil") {
                    val stack = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
                    val cards: @Composable (Modifier) -> Unit = { m ->
                        ResultCard("Evaluasi musim", "Biaya tetap, biaya variabel dan penjualan per musim", FarmIcon.Report, "report-open", m) {
                            showTools = false; reports.vm.show(gh)
                        }
                        ResultCard("Analisis investasi", "Investasi awal dan arus kas tahunan", FarmIcon.Investment, "investment-open", m) {
                            showTools = false; investments.vm.show(gh)
                        }
                    }
                    if (stack) Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) { cards(Modifier.fillMaxWidth()) }
                    else Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                        cards(Modifier.weight(1f).fillMaxHeight())
                    }
                }
                FarmSection("Pemeliharaan") {
                    com.inofarm.jogja.feature.recovery.RecoveryBackupButton(onOpen = { showTools = false })
                }
                Spacer(Modifier.height(FarmSpace.Large))
            }
        }
    }
}

@Composable private fun ResultCard(label: String, detail: String, icon: FarmIcon, tag: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.testTag(tag).clip(FarmShape.Card).background(ForestScheme.background, FarmShape.Card)
        .border(1.dp, ForestScheme.outlineVariant, FarmShape.Card).farmRowFocus().clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).padding(FarmSpace.Medium),
        verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
        FarmIconTile(icon, tone = FarmTone.Forest)
        Text(label, style = MaterialTheme.typography.titleMedium, color = ForestScheme.onBackground)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = ForestScheme.onSurfaceVariant)
    }
}

@Composable private fun FinanceTool(label: String, detail: String, icon: FarmIcon, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.testTag(tag).semantics { if (!enabled) stateDescription = "Pilih greenhouse pencatatan" }
        .fillMaxWidth().heightIn(min = 64.dp).clip(FarmShape.Control)
        .farmRowFocus().clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
        .padding(vertical = FarmSpace.Small), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium),
        verticalAlignment = Alignment.CenterVertically) {
        FarmIconTile(icon, tone = FarmTone.Neutral, modifier = Modifier.then(if (enabled) Modifier else Modifier.alpha(0.5f)))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleMedium, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (enabled) FarmControlIcon(FarmIcon.ChevronRight, null)
    }
}

@Composable fun FinancialForm(state:FinancialEntryState,context:CultivationUiState,vm:FinancialEntryViewModel) {
    val draft=state.draft ?: return
    val greenhouse=context.greenhouses.find {it.optString("id")==draft.greenhouseId}?.optString("name") ?: "Greenhouse terakhir tersimpan"
    val cancel = rememberEntryCancel(state.busy, vm::hasChanges, vm::cancel)
    // A refused Simpan brings the first marked field into view (farmErrorAnchor); Ubah returns to where the form was left.
    FarmFormFrame(errors = state.errors, scrollKey = "finance-${draft.id}",
        header = { FarmFormHeader("${if(draft.baseVersion==null) "Catat" else "Koreksi"} ${if (draft.kind == RecordKind.EXPENSE) "pembayaran" else draft.kind.label}", state.saved, "expense-draft-status", "expense-close", cancel, !state.busy,
            showDraftStatus = false, closeLabel = "Batal", step = 1) },
        bar = { FarmFormBar("expense-cancel", cancel, "expense-review", "Simpan", { vm.review(FinanceLimits.allocation(draft, context)) }, enabled = !state.busy, busy = state.busy, saveLabel = "Batal") }
    ) {
        // Mockup FormBiaya: the strip names the greenhouse's open season under it.
        val season = context.seasons.filter { it.optString("greenhouse_id") == draft.greenhouseId && it.optString("status") == "open" }
            .maxByOrNull { it.optString("start_date") }?.optString("name")?.takeIf { it.isNotBlank() }?.let { "$it · berjalan" }
        FarmContextStrip(greenhouse, season, null)
        if (draft.kind == RecordKind.EXPENSE) ExpenseSections(draft, state, context, vm, greenhouse)
        else {
        FarmFormSection("Nominal alokasi", com.inofarm.jogja.feature.sectionStatus(listOf("amount"), state.errors, draft.amount.isNotBlank()),
            com.inofarm.jogja.core.design.FarmIcon.Wallet, com.inofarm.jogja.core.design.FarmTone.Neutral, "Wajib") {
            FinanceField("Jumlah", draft.amount, { v -> vm.edit { it.copy(amount = v) } },
                "expense-amount", state.errors["amount"], KeyboardType.Decimal,
                hint = "Ketik angka saja, titik ribuan muncul sendiri", suffix = "Rp", prominent = true, visual = com.inofarm.jogja.core.design.IdrGrouping)
        }
        FarmFormSection("Sumber dan musim tujuan",
            com.inofarm.jogja.feature.sectionStatus(listOf("category", "payment_kind", "paid_at", "expense", "season", "cost_class"), state.errors, draft.date.isNotBlank()),
            com.inofarm.jogja.core.design.FarmIcon.Payment, com.inofarm.jogja.core.design.FarmTone.Neutral, "Wajib") {
        run {
            val source=context.expenses.find {it.optString("id")==draft.expenseId}
            if(draft.lockedParents) {
                Text(source?.let(::sourceName) ?: "Pembayaran sumber terakhir tersimpan")
                Text(context.seasons.find {it.optString("id")==draft.seasonId}?.optString("name") ?: "Musim tujuan terakhir tersimpan")
                Notice("Sumber pembayaran dan musim dipertahankan. Perpindahan memerlukan pembatalan lalu alokasi baru.")
            } else {
                Choice("Pembayaran yang dialokasikan",draft.expenseId,context.expenses.filter {it.optString("greenhouse_id")==draft.greenhouseId && it.optString("record_state")=="active" && it.optString("payment_kind")=="operating"}.map {option(it.getString("id"),sourceName(it))},"allocation-source",error=state.errors["expense"]) {v -> vm.edit {it.copy(expenseId=v)}}
                Choice("Musim tujuan",draft.seasonId,context.seasons.filter {it.optString("greenhouse_id")==draft.greenhouseId && it.optString("status")=="open"},"allocation-season",error=state.errors["season"]) {v -> vm.edit {it.copy(seasonId=v)}}
            }
            ExpenseBalanceCard(source,context)
            FarmChoiceChips("Kelas biaya",draft.costClass,listOf(option("FC","Biaya tetap / FC"),option("VC","Biaya variabel / VC")),"allocation-class") {v -> vm.edit {it.copy(costClass=v)}}
            state.errors["cost_class"]?.let { FieldError(it) }
            FinanceField("Dasar alokasi",draft.basis,{v -> vm.edit {it.copy(basis=v)}},"allocation-basis",state.errors["basis"],singleLine=false,hint="Jelaskan dasar nominal untuk musim ini. Tidak dihitung otomatis.")
        }
        }
        }
        if(draft.baseVersion!=null) FinanceField(vm.reasonLabel,draft.reason,{v -> vm.edit {it.copy(reason=v)}},"expense-reason",state.errors["reason"],singleLine=false)
        // Each error sits under its own field; only those without a field (the greenhouse) are listed here.
        state.errors.filterKeys { it !in InlineExpenseErrors }.values.distinct().forEach {Notice(it,true)};state.message?.let {Notice(it,true)}
    }
}

private val InlineExpenseErrors = setOf("amount", "category", "payment_kind", "paid_at", "notes", "basis", "reason", "expense", "season", "cost_class")

@Composable fun FinancialReview(draft:FinancialDraft,context:CultivationUiState,busy:Boolean,onBack:()->Unit,onQueue:()->Unit) {
    val greenhouse=context.greenhouses.find {it.optString("id")==draft.greenhouseId}?.optString("name") ?: "Greenhouse terakhir tersimpan"
    FarmReviewFrame(draft.kind.label, if(draft.kind==RecordKind.EXPENSE) "$greenhouse · ${whenLabel(draft.date, draft.time)}" else greenhouse,
        FarmIcon.Wallet, busy, "expense-queue", "expense-back", onBack, onQueue, summary = true) {
        FarmFormSection("Rincian") { FinancialDraftFacts(draft,context) }
        if(draft.replaceValidationRejected) Notice("Perbaikan ini dikirim sebagai catatan baru. Catatan yang ditolak tetap ada di riwayat.")
    }
}

@Composable private fun FinancialDraftFacts(draft:FinancialDraft,context:CultivationUiState) {
    FarmFact("Nominal", runCatching { moneyLabel(FinancialDraft.money(draft.amount).toPlainString()) }
        .getOrDefault("Belum lengkap: ${draft.amount}"), Modifier.testTag("expense-amount-fact"), prominent = true)
    FarmFact("Greenhouse", context.greenhouses.find {it.optString("id")==draft.greenhouseId}?.optString("name") ?: "Greenhouse terakhir tersimpan")
    if(draft.kind==RecordKind.EXPENSE) {
        FarmFact("Kategori", context.expenseCategories.find {it.optString("id")==draft.categoryId}?.optString("name") ?: "Kategori tidak tersedia pada daftar acuan terakhir")
        FarmFact("Jenis", when(draft.paymentKind) {"operating" -> "Pembayaran operasi";"asset_acquisition" -> "Pembelian aset · beban musim melalui penyusutan";else -> "Jenis pembayaran belum dipilih"})
        FarmFact("Dibayar", "${com.inofarm.jogja.core.design.FarmFormat.date(draft.date)} · ${draft.time} WIB");if(draft.notes.isNotBlank()) FarmFact("Keterangan", draft.notes)
    } else {
        val source=context.expenses.find {it.optString("id")==draft.expenseId}
        FarmFact("Pembayaran sumber", source?.let(::sourceName) ?: "Belum tersedia pada data tersimpan")
        FarmFact("Musim tujuan", context.seasons.find {it.optString("id")==draft.seasonId}?.optString("name") ?: "Belum tersedia")
        FarmFact("Kelas biaya", when(draft.costClass) {"FC" -> "Biaya tetap (FC)";"VC" -> "Biaya variabel (VC)";else -> "Belum dipilih"})
        FarmFact("Dasar alokasi", draft.basis.ifBlank { "Belum diisi" })
        ExpenseBalanceCard(source,context)
    }
    if(draft.reason.isNotBlank()) Text("Alasan koreksi: ${draft.reason}")
}

@Composable fun FinancialFacts(record:LocalRecord,context:CultivationUiState) {
    val kind=RecordKind.entries.single {it.wire==record.kind}
    if(kind==RecordKind.EXPENSE && isSpendBody(record.body)) {SpendFacts(record,context);return}
    val draft=runCatching {FinancialDraft.from(record.id,kind,record.greenhouseId,record.body,record.baseVersion)}.getOrNull()
    if(draft==null) {Notice("Isi catatan belum dapat dibaca lengkap. Data tetap tersimpan.",true);return}
    FinancialDraftFacts(draft,context)
    // The name at acceptance only matters when the category was renamed since.
    val currentCategory=context.expenseCategories.find {it.optString("id")==draft.categoryId}?.optString("name")
    if(record.body.has("category_name") && record.body.getString("category_name")!=currentCategory) FarmFact("Kategori saat diterima", record.body.getString("category_name"))
    if(record.body.has("season_name")) FarmFact("Musim saat diterima", record.body.getString("season_name"))
    record.body.optString("recorded_by_name").takeIf {it.isNotBlank()}?.let {FarmFact("Dicatat oleh", it)}
    if(kind==RecordKind.EXPENSE && record.body.has("version")) ExpenseBalanceCard(record.body,context)
    // A manager detail shows "Dibatalkan" in its header; elsewhere (audit, review) the notice stays.
    if(record.body.optString("record_state")=="cancelled" && !LocalRecordHeaderShown.current) Notice("Catatan telah dibatalkan.",true)
}

/**
 * A payment of the Belanja shape: a server row with a cost line (cost_line_name/cost_class, or cost_line_id in a payload
 * waiting to be sent) or a local Belanja draft. Old payments carry a category instead.
 */
internal fun isSpendBody(body:JSONObject):Boolean {
    fun has(key:String)=body.has(key) && !body.isNull(key)
    return body.optJSONObject("_local_form")?.optString("form")=="spend" || has("cost_line_name") || has("cost_class") || has("cost_line_id")
}

/** Belanja facts: what it was for, fixed or variable, and the farm season; no category and no allocation balance. */
@Composable private fun SpendFacts(record:LocalRecord,context:CultivationUiState) {
    val body=record.body
    val local=body.optJSONObject("_local_form")?.takeIf {it.optString("form")=="spend"}
    fun text(source:JSONObject?,key:String)=if(source==null || source.isNull(key)) "" else source.optString(key)
    val draft=runCatching {SpendDraft.from(record.id,record.greenhouseId,body,record.baseVersion)}.getOrNull()
    if(draft==null) {Notice("Isi catatan belum dapat dibaca lengkap. Data tetap tersimpan.",true);return}
    // A typed Lainnya keeps its own name and class; a picked line's name comes from the server row of the same line.
    val lineId=if(local!=null) (if(local.optBoolean("other")) "" else draft.costLineId) else text(body,"cost_line_id")
    val server=record.serverBody?.takeIf {lineId.isNotBlank() && text(it,"cost_line_id")==lineId}
    val name=if(local?.optBoolean("other")==true) draft.otherName.trim() else text(body,"cost_line_name").ifBlank {text(server,"cost_line_name")}
    val costClass=if(local?.optBoolean("other")==true) draft.otherClass else text(body,"cost_class").ifBlank {text(server,"cost_class")}
    val farmSeasonId=text(body,"farm_season_id").ifBlank {draft.farmSeasonId}
    val season=context.seasons.firstOrNull {it.optString("farm_season_id")==farmSeasonId && !it.isNull("farm_season_name")}?.optString("farm_season_name")
    FarmFact("Nominal", runCatching { moneyLabel(FinancialDraft.money(draft.amount).toPlainString()) }
        .getOrDefault("Belum lengkap: ${draft.amount}"), Modifier.testTag("expense-amount-fact"), prominent = true)
    FarmFact("Greenhouse", context.greenhouses.find {it.optString("id")==record.greenhouseId}?.optString("name") ?: "Greenhouse terakhir tersimpan")
    FarmFact("Untuk apa", name.ifBlank {"Belum tersedia pada data tersimpan"})
    FarmFact("Jenis", when(costClass) {"FC" -> "Biaya tetap";"VC" -> "Biaya variabel";else -> "Belum tersedia pada data tersimpan"})
    FarmFact("Musim", season?.takeIf {it.isNotBlank()} ?: "Belum tersedia pada data tersimpan")
    FarmFact("Dibayar", "${com.inofarm.jogja.core.design.FarmFormat.date(draft.date)} · ${draft.time} WIB")
    if(draft.notes.isNotBlank()) FarmFact("Keterangan", draft.notes)
    if(draft.reason.isNotBlank()) Text("Alasan koreksi: ${draft.reason}")
    body.optString("recorded_by_name").takeIf {it.isNotBlank()}?.let {FarmFact("Dicatat oleh", it)}
    if(body.optString("record_state")=="cancelled" && !LocalRecordHeaderShown.current) Notice("Catatan telah dibatalkan.",true)
}

@Composable fun ExpenseBalanceCard(expense:JSONObject?,context:CultivationUiState) {
    val balance=expense?.let {source -> context.expenseBalances.find {it.optString("expense_id")==source.optString("id") && it.optLong("expense_version")==source.optLong("version")}}
    if(balance==null) Notice("Sisa pembayaran ini belum terbaca. Tarik layar ke bawah untuk memuat ulang.")
    else FarmSection("Saldo alokasi") {
        FarmFact("Sisa untuk alokasi", moneyLabel(balance.getString("available_amount")),
            Modifier.testTag("expense-remaining-fact").semantics(mergeDescendants = true) {}, prominent = true)
        FarmFact("Terbayar", moneyLabel(balance.getString("amount")))
        FarmFact("Teralokasi", moneyLabel(balance.getString("allocated_amount")))
        if(!balance.optBoolean("active")) Text("Sumber tidak tersedia untuk alokasi biaya operasi.",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Sisa dicek lagi saat disimpan.",style=MaterialTheme.typography.bodySmall)
        Text(context.lastSyncedAt?.let {"Diperbarui: ${timeLabel(java.time.Instant.ofEpochMilli(it).toString())}"} ?: "Waktu pemeriksaan terakhir belum tersedia.",style=MaterialTheme.typography.bodySmall)
    }
}


/** The last greenhouse picked under Biaya nyata, per account, for the life of the app process. */
internal object LastFinanceGreenhouse {
    private val picked=java.util.concurrent.ConcurrentHashMap<String,String>()
    fun of(scope:String)=picked[scope].orEmpty()
    fun remember(scope:String,gh:String) {if(gh.isBlank()) picked.remove(scope) else picked[scope]=gh}
}

/**
 * Mockup FormBiaya: the kind of payment first as two cards, then one "Keterangan" section with category, amount, date and
 * an optional note, and a hint that a receipt is attached after saving.
 */
@Composable private fun ExpenseSections(draft: FinancialDraft, state: FinancialEntryState, context: CultivationUiState, vm: FinancialEntryViewModel,
                                        @Suppress("UNUSED_PARAMETER") greenhouse: String) {
    FarmFormSection("Jenis pembayaran", com.inofarm.jogja.feature.sectionStatus(listOf("payment_kind"), state.errors, draft.paymentKind.isNotBlank()),
        com.inofarm.jogja.core.design.FarmIcon.Payment, com.inofarm.jogja.core.design.FarmTone.Neutral, "Wajib") {
        if (draft.lockedParents || state.assetOnly) Text(if (draft.paymentKind == "asset_acquisition") "Pembelian aset" else "Pembayaran operasi")
        else FarmRadioCards("Jenis pembayaran", draft.paymentKind, listOf(Triple("operating", "Pembayaran operasi", "Pengeluaran harian, sebagai rujukan"),
            Triple("asset_acquisition", "Pembelian aset", "Beban lewat penyusutan")), "expense-payment-kind", state.errors["payment_kind"]) { v -> vm.edit { it.copy(paymentKind = v) } }
    }
    FarmFormSection("Keterangan", com.inofarm.jogja.feature.sectionStatus(listOf("category", "amount", "paid_at", "notes"), state.errors,
        draft.categoryId.isNotBlank() && draft.amount.isNotBlank() && draft.date.isNotBlank()),
        com.inofarm.jogja.core.design.FarmIcon.Wallet, com.inofarm.jogja.core.design.FarmTone.Neutral, "Wajib") {
        Choice("Kategori biaya",draft.categoryId,context.expenseCategories.filter {it.optString("greenhouse_id")==draft.greenhouseId && (it.optBoolean("active",true) || it.optString("id")==draft.categoryId)},"expense-category",error=state.errors["category"],master=com.inofarm.jogja.feature.MasterGap(com.inofarm.jogja.feature.admin.AdminResource.CATEGORY,draft.greenhouseId)) {v -> vm.edit {it.copy(categoryId=v)}}
        FinanceField("Nominal", draft.amount, { v -> vm.edit { it.copy(amount = v) } },
            "expense-amount", state.errors["amount"], KeyboardType.Decimal,
            hint = "Ketik angka saja, titik ribuan muncul sendiri", suffix = "Rp", prominent = true, visual = com.inofarm.jogja.core.design.IdrGrouping)
        FinanceDateField("Tanggal bayar",draft.date,{v -> vm.edit {it.copy(date=v)}},"expense-date",state.errors["paid_at"])
        FinanceTimeField("Jam bayar (WIB)",draft.time,{v -> vm.edit {it.copy(time=v)}},"expense-time")
        FinanceField("Catatan (opsional)",draft.notes,{v -> vm.edit {it.copy(notes=v)}},"expense-notes",state.errors["notes"],singleLine=false,hint="Misalnya nama toko")
    }
    FarmInfoNote("Bukti bayar bisa dilampirkan sesudah tersimpan.")
}
