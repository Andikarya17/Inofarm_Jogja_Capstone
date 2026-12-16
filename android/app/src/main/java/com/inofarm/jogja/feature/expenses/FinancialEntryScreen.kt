package com.inofarm.jogja.feature.expenses

import com.inofarm.jogja.core.design.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.RecordKind
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.database.QueuedOperation
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.*
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.history.*
import org.json.JSONObject
import java.math.BigDecimal
import java.util.Locale

/** "Rp350.000", or "Rp350.000,50" when there are cents: the same whole-rupiah look as the home and finance heroes. */
internal fun moneyLabel(value:String)=runCatching {com.inofarm.jogja.core.design.FarmFormat.money(BigDecimal(value))}.getOrDefault("Nominal belum lengkap: $value")
private fun option(id:String,name:String)=JSONObject().put("id",id).put("name",name)
private fun sourceName(row:JSONObject)="${moneyLabel(row.optString("amount"))} · ${row.optString("notes").ifBlank {"Pembayaran operasi"}} · ${timeLabel(row.optString("paid_at"))}"

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun FinancialHub(session:FinanceSession,context:CultivationUiState,entry:FinancialEntryViewModel,
    expense:HistoryUiState,expenseVm:HistoryViewModel,allocation:HistoryUiState,allocationVm:HistoryViewModel,queue:List<QueuedOperation>,sales:com.inofarm.jogja.feature.sales.SaleEntryViewModel,saleHistory:HistoryUiState,saleHistoryVm:HistoryViewModel,asset:com.inofarm.jogja.feature.assets.AssetWorkspace,onSync:()->Unit,
    initialKind: String = RecordKind.EXPENSE.wire, linkRevision: Int = 0,
    homeRepository: com.inofarm.jogja.feature.managerhome.ManagerHomeRepository? = null, ticket: Long = 0L, syncUpdate: Long = 0L,
    /** Opens an expense for correction; spend records go to the Belanja form. */
    openExpense: (LocalRecord, Boolean) -> Unit = entry::open,
    openAsset: (LocalRecord, Boolean) -> Unit = asset.vm::open,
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
    // A kind chip keeps the hero and chips in place; only the list under them fades in.
    var kindChanged by remember { mutableStateOf(false) }
    val haptics = com.inofarm.jogja.core.design.rememberFarmHaptics()
    key(kind) {
        HistoryScreen(session,context,when(kind) {RecordKind.ASSET -> asset.history;RecordKind.DEPRECIATION -> asset.depreciation;RecordKind.EXPENSE -> expense;RecordKind.SALE -> saleHistory;else -> allocation},when(kind) {RecordKind.ASSET -> asset.historyVm;RecordKind.DEPRECIATION -> asset.depreciationVm;RecordKind.EXPENSE -> expenseVm;RecordKind.SALE -> saleHistoryVm;else -> allocationVm},queue,
            canopy=true,onEdit={record,replace -> if(kind in setOf(RecordKind.ASSET,RecordKind.DEPRECIATION)) {if(kind==RecordKind.ASSET) openAsset(record,replace) else asset.vm.open(record,replace);if(kind==RecordKind.ASSET) asset.historyVm.close() else asset.depreciationVm.close()} else if(kind==RecordKind.SALE) {sales.open(record,replace,com.inofarm.jogja.feature.sales.saleStock(context));saleHistoryVm.close()} else if(kind==RecordKind.EXPENSE) {openExpense(record,replace);expenseVm.close()} else {entry.open(record,replace);allocationVm.close()}},kind=kind,onSync=onSync,contentFade=kindChanged,
            historyKindPicker={
                LedgerKinds(selected) {
                    if (it != selected) { kindChanged = true; haptics.segmentTick() }
                    selected = it
                }
            }) {
            item("finance-workspace") {
                LedgerHeader(cashSnapshot?.cash, home?.cached == true, gh, greenhouses, context.loading,
                    canRecord, { gh = it }, { onNewPayment(gh) })
            }
        }
    }
}

@Composable
internal fun LedgerKinds(selected: String, pick: (String) -> Unit) {
    BotanicalChoices("Riwayat keuangan", selected, listOf(
        RecordKind.EXPENSE.wire to "Pembayaran", RecordKind.SALE.wire to "Penjualan lunas",
        RecordKind.COST_ALLOCATION.wire to "Alokasi biaya", RecordKind.ASSET.wire to "Aset",
        RecordKind.DEPRECIATION.wire to "Penyusutan"
    ), "expense-history-kind", pick = pick)
}

@Composable
internal fun LedgerHeader(cash: JSONObject?, cached: Boolean, gh: String, greenhouses: List<JSONObject>,
    loading: Boolean, canRecord: Boolean, pick: (String) -> Unit, newPayment: () -> Unit) {
    BotanicalFormCard {
        if (cash != null) {
            val payments = cash.getJSONObject("payments")
            val month = java.time.LocalDate.parse(cash.getString("from"))
                .format(java.time.format.DateTimeFormatter.ofPattern("MMMM", Locale.forLanguageTag("id-ID")))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Pembayaran $month", style = BotanicalType.section, color = botanical.ink)
                FitText(moneyLabel(payments.getString("amount")), BotanicalType.total, botanical.ink,
                    Modifier.testTag("expense-month-total"))
                BotanicalHint("${payments.getLong("records")} catatan" + if (cached) " · data tersimpan" else "")
            }
            HorizontalDivider(color = botanical.outline)
        }
        Choice("Greenhouse pencatatan", gh, greenhouses, "expense-gh", loading = loading, onSelect = pick)
        if (cash == null) BotanicalHint(if (canRecord) "Pembayaran bulan ini ada di Beranda."
            else "Pilih greenhouse untuk mencatat pembayaran.")
        BotanicalButton("Catat pembayaran", "expense-new", canRecord, Modifier.fillMaxWidth(),
            compact = true, click = newPayment)
    }
}

@Composable fun FinancialForm(state:FinancialEntryState,context:CultivationUiState,vm:FinancialEntryViewModel) {
    val draft = state.draft ?: return
    val cancel = rememberEntryCancel(state.busy, vm::hasChanges, vm::cancel)
    FinancialEditor(state, context, vm.reasonLabel, vm::edit, cancel) {
        vm.review(FinanceLimits.allocation(draft, context))
    }
}

@Composable
internal fun FinancialEditor(state: FinancialEntryState, context: CultivationUiState, reasonLabel: String,
    edit: ((FinancialDraft) -> FinancialDraft) -> Unit, cancel: () -> Unit, review: () -> Unit) {
    val draft = state.draft ?: return
    val greenhouse = context.greenhouses.find { it.optString("id") == draft.greenhouseId }?.optString("name")
        ?: "Greenhouse terakhir tersimpan"
    val title = if (draft.kind == RecordKind.EXPENSE) "pembayaran" else draft.kind.label
    BotanicalForm("${if (draft.baseVersion == null) "Catat" else "Koreksi"} $title", 1, state.busy, cancel, review,
        "expense-form", errors = state.errors, message = state.message, scrollKey = "finance-${draft.id}",
        closeTag = "expense-close", backTag = "expense-cancel", saveTag = "expense-review") {
        val inline = if (draft.kind == RecordKind.EXPENSE) {
            setOf("amount", "category", "paid_at", "notes") + if (draft.lockedParents || state.assetOnly) emptySet() else setOf("payment_kind")
        } else {
            setOf("amount", "basis", "cost_class") + if (draft.lockedParents) emptySet() else setOf("expense", "season")
        }
        CorrectionErrors(state.errors, if (draft.baseVersion != null) inline + "reason" else inline)
        val season = context.seasons.filter { it.optString("greenhouse_id") == draft.greenhouseId && it.optString("status") == "open" }
            .maxByOrNull { it.optString("start_date") }?.optString("name")?.takeIf { it.isNotBlank() }?.let { "$it · berjalan" }
        BotanicalScope(greenhouse, season)
        if (draft.kind == RecordKind.EXPENSE) {
            ExpenseSections(draft, state, context, edit)
        } else {
            BotanicalFormCard {
                CorrectionAmount("Jumlah", draft.amount, "expense-amount", state.errors["amount"],
                    "Ketik angka saja, titik ribuan muncul sendiri") { value -> edit { it.copy(amount = value) } }
            }
            BotanicalFormCard {
                val source=context.expenses.find {it.optString("id")==draft.expenseId}
                if(draft.lockedParents) {
                    Text(source?.let(::sourceName) ?: "Pembayaran sumber terakhir tersimpan")
                    Text(context.seasons.find {it.optString("id")==draft.seasonId}?.optString("name") ?: "Musim tujuan terakhir tersimpan")
                    Notice("Sumber pembayaran dan musim dipertahankan. Perpindahan memerlukan pembatalan lalu alokasi baru.")
                } else {
                    Choice("Pembayaran yang dialokasikan",draft.expenseId,context.expenses.filter {it.optString("greenhouse_id")==draft.greenhouseId && it.optString("record_state")=="active" && it.optString("payment_kind")=="operating"}.map {option(it.getString("id"),sourceName(it))},"allocation-source",error=state.errors["expense"]) {v -> edit {it.copy(expenseId=v)}}
                    Choice("Musim tujuan",draft.seasonId,context.seasons.filter {it.optString("greenhouse_id")==draft.greenhouseId && it.optString("status")=="open"},"allocation-season",error=state.errors["season"]) {v -> edit {it.copy(seasonId=v)}}
                }
                ExpenseBalanceCard(source,context)
                BotanicalChoices("Kelas biaya", draft.costClass, listOf("FC" to "Biaya tetap / FC", "VC" to "Biaya variabel / VC"),
                    "allocation-class", error = state.errors["cost_class"]) { value -> edit { it.copy(costClass = value) } }
                FinanceField("Dasar alokasi", draft.basis, { value -> edit { it.copy(basis = value) } }, "allocation-basis",
                    state.errors["basis"], singleLine = false, hint = "Jelaskan dasar nominal untuk musim ini. Tidak dihitung otomatis.")
            }
        }
        if (draft.baseVersion != null) BotanicalFormCard {
            FinanceField(reasonLabel, draft.reason, { value -> edit { it.copy(reason = value) } },
                "expense-reason", state.errors["reason"], singleLine = false)
        }
    }
}

/** Locked fields and errors without an input still need a visible scroll target. */
@Composable
internal fun CorrectionErrors(errors: Map<String, String>, inline: Set<String>) {
    errors.filterKeys { it !in inline }.values.distinct().forEach {
        BotanicalBanner(it, BannerTone.Bad, Modifier.farmErrorAnchor(it))
    }
}

/** Historical payments and depreciation accept fractional rupiah. */
@Composable
internal fun CorrectionAmount(label: String, value: String, tag: String, error: String?, hint: String? = null,
    change: (String) -> Unit) {
    var fieldWidth by remember { mutableIntStateOf(0) }
    val padding = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.roundToPx() }
    Column(Modifier.fillMaxWidth().onSizeChanged { fieldWidth = it.width - padding }) {
        FinanceField(label, value, change, tag, error, KeyboardType.Decimal, hint = hint, suffix = "Rp", visual = IdrGrouping)
    }
    if (value.isNotBlank()) {
        // Read back a long value only when it cannot fit beside the Rp prefix.
        val grouped = IdrGrouping.group(value)
        val measure = androidx.compose.ui.text.rememberTextMeasurer()
        val width = measure.measure(grouped, BotanicalType.field, softWrap = false).size.width +
            measure.measure("Rp", BotanicalType.unit).size.width
        if (width > fieldWidth && fieldWidth > 0) FitText("Rp$grouped", BotanicalType.noteStrong, botanical.ink)
    }
}

@Composable fun FinancialReview(draft: FinancialDraft, context: CultivationUiState, busy: Boolean, onBack: () -> Unit,
    onQueue: () -> Unit, message: String? = null) {
    BotanicalForm("Ringkasan ${draft.kind.label}", 2, busy, onBack, onQueue, "expense-summary",
        message = message, closeTag = "expense-summary-close", backTag = "expense-back", saveTag = "expense-queue") {
        BotanicalFormCard(gap = 0.dp) { FinancialDraftFacts(draft, context, review = true) }
        if (draft.replaceValidationRejected) BotanicalBanner("Perbaikan ini dikirim sebagai catatan baru. Catatan yang ditolak tetap ada di riwayat.", BannerTone.Info)
    }
}

@Composable internal fun CorrectionFact(label: String, amount: String, tag: String) {
    Column(Modifier.fillMaxWidth().testTag(tag).semantics(mergeDescendants = true) {}.padding(vertical = 9.dp)) {
        BotanicalHint(label)
        FitText(amount, BotanicalType.amount, botanical.ink)
    }
}

@Composable private fun FinancialDraftFacts(draft:FinancialDraft,context:CultivationUiState, review: Boolean = false) {
    val amount = runCatching { moneyLabel(FinancialDraft.money(draft.amount).toPlainString()) }
        .getOrDefault("Belum lengkap: ${draft.amount}")
    if (review) CorrectionFact("Nominal", amount, "expense-amount-fact")
    else FarmFact("Nominal", amount, Modifier.testTag("expense-amount-fact"), prominent = true)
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

@Composable
private fun ExpenseSections(draft: FinancialDraft, state: FinancialEntryState, context: CultivationUiState,
    edit: ((FinancialDraft) -> FinancialDraft) -> Unit) {
    BotanicalFormCard {
        BotanicalLabel("Jenis pembayaran")
        if (draft.lockedParents || state.assetOnly) {
            Text(if (draft.paymentKind == "asset_acquisition") "Pembelian aset" else "Pembayaran operasi",
                style = BotanicalType.body, color = botanical.ink)
        } else {
            val error = state.errors["payment_kind"]
            Column(Modifier.testTag("expense-payment-kind").farmErrorAnchor(error), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Triple("operating", "Pembayaran operasi", "Pengeluaran harian, sebagai rujukan"),
                    Triple("asset_acquisition", "Pembelian aset", "Beban lewat penyusutan")).forEach { (id, title, detail) ->
                    BotanicalChip(title, "expense-payment-kind-option-$id", draft.paymentKind == id,
                        detail = detail, modifier = Modifier.fillMaxWidth(), invalid = error != null) { edit { it.copy(paymentKind = id) } }
                }
                error?.let { BotanicalError(it) }
            }
        }
    }
    BotanicalFormCard {
        Choice("Kategori biaya",draft.categoryId,context.expenseCategories.filter {it.optString("greenhouse_id")==draft.greenhouseId && (it.optBoolean("active",true) || it.optString("id")==draft.categoryId)},"expense-category",error=state.errors["category"]) {v -> edit {it.copy(categoryId=v)}}
        CorrectionAmount("Nominal", draft.amount, "expense-amount", state.errors["amount"],
            "Ketik angka saja, titik ribuan muncul sendiri") { value -> edit { it.copy(amount = value) } }
        FinanceDateField("Tanggal bayar",draft.date,{v -> edit {it.copy(date=v)}},"expense-date",state.errors["paid_at"])
        FinanceTimeField("Jam bayar (WIB)",draft.time,{v -> edit {it.copy(time=v)}},"expense-time")
        FinanceField("Catatan (opsional)",draft.notes,{v -> edit {it.copy(notes=v)}},"expense-notes",state.errors["notes"],singleLine=false,hint="Misalnya nama toko")
    }
    BotanicalHint("Bukti bayar bisa dilampirkan sesudah tersimpan.")
}
