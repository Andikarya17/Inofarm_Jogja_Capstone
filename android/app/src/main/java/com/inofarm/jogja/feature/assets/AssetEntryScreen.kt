package com.inofarm.jogja.feature.assets

import com.inofarm.jogja.feature.expenses.CorrectionFact
import androidx.compose.foundation.background
import com.inofarm.jogja.feature.rememberEntryCancel
import com.inofarm.jogja.feature.FinanceDateField
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.DepreciationAmounts
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.feature.Choice
import com.inofarm.jogja.feature.Notice
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.FinanceField
import com.inofarm.jogja.feature.expenses.moneyLabel
import org.json.JSONObject
import java.util.UUID
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.expenses.CorrectionAmount
import com.inofarm.jogja.feature.expenses.CorrectionErrors
import com.inofarm.jogja.feature.expenses.FinanceLimits

data class AssetWorkspace(val entry:AssetEntryState,val vm:AssetEntryViewModel,val history:com.inofarm.jogja.feature.history.HistoryUiState,val historyVm:com.inofarm.jogja.feature.history.HistoryViewModel,val depreciation:com.inofarm.jogja.feature.history.HistoryUiState,val depreciationVm:com.inofarm.jogja.feature.history.HistoryViewModel)

@Composable fun AssetForm(state:AssetEntryState,context:CultivationUiState,vm:AssetEntryViewModel) {
    val draft = state.draft ?: return
    val cancel = rememberEntryCancel(state.busy, vm::hasChanges, vm::cancel)
    AssetEditor(state, context, vm.reasonLabel, vm::edit, cancel) {
        vm.review(FinanceLimits.asset(draft, context))
    }
}

@Composable
internal fun AssetEditor(state: AssetEntryState, context: CultivationUiState, reasonLabel: String,
    edit: ((AssetDraft) -> AssetDraft) -> Unit, cancel: () -> Unit, review: () -> Unit) {
    val draft = state.draft ?: return
    val acquisition = draft.kind == AssetKind.ASSET
    val title = if (acquisition) "aset" else "penyusutan"
    BotanicalForm("${if (draft.baseVersion == null) "Catat" else "Koreksi"} $title", 1, state.busy, cancel, review,
        "asset-form", errors = state.errors, message = state.message, scrollKey = "asset-${draft.id}",
        closeTag = "asset-close", backTag = "asset-cancel", saveTag = "asset-review") {
        val inline = buildSet {
            add("basis")
            if (draft.baseVersion != null) add("reason")
            if (acquisition) {
                addAll(listOf("name", "cost", "depreciation"))
                if (!draft.lockedParents) add("expense")
            } else {
                add("amount")
                if (!draft.lockedParents) addAll(listOf("asset", "season", "usage_year", "period"))
            }
        }
        CorrectionErrors(state.errors, inline)
        if (acquisition) {
            BotanicalFormCard {
                BotanicalCardHead("Nilai aset", BotanicalIcon.Asset)
                FinanceField("Nama aset", draft.name, { value -> edit { it.copy(name = value) } }, "asset-name", state.errors["name"])
                CorrectionAmount("Harga perolehan", draft.cost, "asset-cost", state.errors["cost"]) { v -> edit { it.copy(cost = v) } }
                CorrectionAmount("Nilai sisa", draft.residual, "asset-residual", state.errors["cost"]) { v -> edit { it.copy(residual = v) } }
            }
            BotanicalFormCard {
                val sources = context.expenses.filter {
                    it.optString("greenhouse_id") == draft.greenhouseId && it.optString("payment_kind") == "asset_acquisition" &&
                        it.optString("record_state") == "active"
                }.map {
                    JSONObject(it.toString()).put("name", "${moneyLabel(it.optString("amount"))} · ${it.optString("notes")} · ${FarmFormat.date(it.optString("paid_at"))}")
                }
                if (draft.lockedParents) FarmFact("Pembayaran sumber", sources.find { it.optString("id") == draft.expenseId }?.optString("name") ?: "Terakhir tersimpan")
                else Choice("Pembayaran pembelian aset", draft.expenseId, sources, "asset-expense", error = state.errors["expense"]) { v -> edit { it.copy(expenseId = v) } }
                FinanceField("Umur pemakaian (tahun)", draft.lifeYears, { v -> edit { it.copy(lifeYears = v) } },
                    "asset-life", state.errors["depreciation"], KeyboardType.Number, suffix = "tahun")
                FinanceDateField("Mulai dipakai", draft.inServiceDate, { v -> edit { it.copy(inServiceDate = v) } }, "asset-start", state.errors["depreciation"])
                runCatching {
                    DepreciationAmounts.year(AssetDraft.money(draft.cost).toPlainString(), AssetDraft.money(draft.residual).toPlainString(),
                        AssetDraft.year(draft.lifeYears), 1, AssetDraft.date(draft.inServiceDate))
                }.getOrNull()?.let {
                    FarmFact("Perkiraan anggaran tahun pertama", moneyLabel(it.amount.toPlainString()))
                    BotanicalHint(FarmFormat.period(it.start.toString(), it.end.toString()))
                }
            }
        } else {
            val sources = context.assets.filter { it.optString("greenhouse_id") == draft.greenhouseId && it.optString("record_state") == "active" }
            BotanicalFormCard {
                if (draft.lockedParents) {
                    FarmFact("Aset sumber", sources.find { it.optString("id") == draft.assetId }?.optString("name") ?: "Terakhir tersimpan")
                    FarmFact("Musim tujuan", context.seasons.find { it.optString("id") == draft.seasonId }?.optString("name") ?: "Terakhir tersimpan")
                } else {
                    Choice("Aset sumber", draft.assetId, sources, "asset-source", error = state.errors["asset"]) { v -> edit { it.copy(assetId = v) } }
                    Choice("Musim tujuan", draft.seasonId, context.seasons.filter {
                        it.optString("greenhouse_id") == draft.greenhouseId && it.optString("status") == "open"
                    }, "asset-season", error = state.errors["season"]) { v -> edit { it.copy(seasonId = v) } }
                }
            }
            BotanicalFormCard {
                BotanicalCardHead("Periode pemakaian", BotanicalIcon.Susut)
                if (draft.lockedParents) {
                    BotanicalHint("Tahun ${draft.usageYear} · ${draft.periodStart} hingga ${draft.periodEnd} (akhir eksklusif)")
                } else {
                    FinanceField("Tahun pemakaian ke", draft.usageYear, { v -> edit { it.copy(usageYear = v) } },
                        "asset-usage-year", state.errors["usage_year"], KeyboardType.Number)
                    FinanceDateField("Mulai", draft.periodStart, { v -> edit { it.copy(periodStart = v) } }, "asset-period-start", state.errors["period"])
                    FinanceDateField("Sampai (tidak ikut)", draft.periodEnd, { v -> edit { it.copy(periodEnd = v) } }, "asset-period-end", null)
                }
                if (draft.usageReference.isBlank()) {
                    BotanicalButton("Catat pemakaian periode ini", "asset-new-usage", !state.busy, Modifier.fillMaxWidth(), outline = true, compact = true) {
                        edit { it.copy(usageReference = UUID.randomUUID().toString()) }
                    }
                } else BotanicalHint("Pastikan pemakaian aset untuk periode ini belum pernah dicatat.")
            }
            BotanicalFormCard {
                CorrectionAmount("Nominal penyusutan", draft.amount, "asset-amount", state.errors["amount"],
                    "Isi nominal pemakaian untuk musim tujuan.") { v -> edit { it.copy(amount = v) } }
                runCatching {
                    val source = sources.single { it.getString("id") == draft.assetId }
                    DepreciationAmounts.year(source.getString("cost"), source.getString("residual"), source.getInt("life_years"),
                        AssetDraft.year(draft.usageYear), AssetDraft.date(source.getString("in_service_date")))
                }.getOrNull()?.let {
                    BudgetPanel(it.amount, runCatching { AssetDraft.money(draft.amount) }.getOrNull())
                }
            }
        }
        BotanicalFormCard {
            FinanceField("Dasar pemakaian / pembagian", draft.basis, { v -> edit { it.copy(basis = v) } },
                "asset-basis", state.errors["basis"], singleLine = false)
            if (draft.baseVersion != null) FinanceField(reasonLabel, draft.reason, { v -> edit { it.copy(reason = v) } },
                "asset-reason", state.errors["reason"], singleLine = false)
        }
        BotanicalHint("Harga beli aset tidak dihitung dua kali dengan biaya operasi. Anggaran penyusutan dicek lagi saat disimpan.")
    }
}

@Composable fun AssetReview(draft: AssetDraft, context: CultivationUiState, busy: Boolean, onBack: () -> Unit, onQueue: () -> Unit) {
    val title = if (draft.kind == AssetKind.ASSET) "perolehan aset" else "alokasi penyusutan"
    BotanicalForm("Ringkasan $title", 2, busy, onBack, onQueue, "asset-summary",
        closeTag = "asset-summary-close", backTag = "asset-back", saveTag = "asset-queue") {
        BotanicalFormCard(gap = 0.dp) { AssetDraftFacts(draft, context, review = true) }
        if (draft.replaceValidationRejected) BotanicalBanner("Perbaikan ini dikirim sebagai catatan baru. Catatan yang ditolak tetap ada di riwayat.", BannerTone.Info)
    }
}

@Composable private fun AssetDraftFacts(draft:AssetDraft,context:CultivationUiState, review: Boolean = false) {
    fun nominal(value:String) = runCatching { moneyLabel(AssetDraft.money(value).toPlainString()) }
        .getOrDefault(if (value.isBlank()) "Belum diisi" else "Isian belum benar")
    if(draft.kind==AssetKind.ASSET) {
        FarmFact("Aset",draft.name.ifBlank { "Belum diisi" })
        if (review) CorrectionFact("Harga perolehan", nominal(draft.cost), "asset-cost-fact")
        else FarmFact("Harga perolehan",nominal(draft.cost),Modifier.testTag("asset-cost-fact"),prominent=true)
        FarmFact("Nilai sisa",nominal(draft.residual))
        FarmFact("Umur pemakaian",draft.lifeYears.takeIf { it.isNotBlank() }?.let { "$it tahun" } ?: "Belum diisi")
        FarmFact("Mulai dipakai",com.inofarm.jogja.core.design.FarmFormat.date(draft.inServiceDate))
        val source=context.expenses.find { it.optString("id")==draft.expenseId && it.optString("greenhouse_id")==draft.greenhouseId }
        val payment=source?.let { listOf(nominal(it.optString("amount")), it.optString("notes")).filter(String::isNotBlank).joinToString(" · ") }
        FarmFact("Pembayaran sumber",payment ?: draft.expenseId.takeIf { it.isNotBlank() } ?: "Belum tersedia")
    } else {
        if (review) CorrectionFact("Nominal alokasi", nominal(draft.amount), "asset-amount-fact")
        else FarmFact("Nominal alokasi",nominal(draft.amount),prominent=true)
        val asset=context.assets.find { it.optString("id")==draft.assetId && it.optString("greenhouse_id")==draft.greenhouseId }
        val season=context.seasons.find { it.optString("id")==draft.seasonId && it.optString("greenhouse_id")==draft.greenhouseId }
        FarmFact("Aset sumber",asset?.optString("name") ?: draft.assetId.ifBlank { "Belum tersedia" })
        FarmFact("Musim tujuan",season?.optString("name") ?: draft.seasonId.ifBlank { "Belum tersedia" })
        FarmFact("Tahun pemakaian ke",draft.usageYear.ifBlank { "Belum diisi" })
        FarmFact("Periode pemakaian", com.inofarm.jogja.core.design.FarmFormat.period(draft.periodStart, draft.periodEnd))
    }
    FarmFact("Dasar pemakaian / pembagian",draft.basis.ifBlank { "Belum diisi" })
    if(draft.reason.isNotBlank()) FarmFact("Alasan koreksi",draft.reason)
}

@Composable fun AssetFacts(record:LocalRecord,context:CultivationUiState) {
    val kind=AssetKind.entries.single {it.wire==record.kind}
    AssetDraftFacts(AssetDraft.from(record.id,record.greenhouseId,kind,record.body,record.baseVersion ?: record.serverVersion),context)
    record.body.optString("formula_version").takeIf {it.isNotBlank()}?.let {Text("Penyusutan dihitung rata setiap tahun pemakaian.")}
    if(record.body.has("year_budget")) Text("Anggaran tahun saat diterima: ${moneyLabel(record.body.getString("year_budget"))}")
    if(record.body.optString("record_state")=="cancelled") Notice("Dibatalkan; tidak dihitung sebagai alokasi aktif.",true)
}

/**
 * Mockup FormAset: the year's depreciation budget on cream with a bar for this entry and what would be left. Earlier
 * allocations of the same year are not known on the device, so the remainder is an upper bound checked on send.
 */
@Composable private fun BudgetPanel(budget: java.math.BigDecimal, amount: java.math.BigDecimal?) {
    Column(Modifier.fillMaxWidth().testTag("asset-budget"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BotanicalLabel("Anggaran tahun pemakaian")
        FitText(moneyLabel(budget.toPlainString()), BotanicalType.amount, botanical.ink)
        val share = if (amount != null && budget.signum() > 0) amount.divide(budget, 4, java.math.RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth().height(6.dp).background(botanical.variant, androidx.compose.foundation.shape.RoundedCornerShape(3.dp))) {
            if (share > 0f) Box(Modifier.fillMaxWidth(share).fillMaxHeight().background(botanical.primary, androidx.compose.foundation.shape.RoundedCornerShape(3.dp)))
        }
        val left = amount?.let { budget - it }
        Text(when {
            left == null -> "Sisa anggaran dicek lagi saat disimpan."
            left.signum() < 0 -> "Melebihi anggaran ${moneyLabel(left.negate().toPlainString())}."
            else -> "Sesudah ini tersisa paling banyak ${moneyLabel(left.toPlainString())}. Sisa pastinya dicek lagi saat disimpan."
        }, style = BotanicalType.hint,
            color = if (left != null && left.signum() < 0) botanical.error else botanical.muted)
    }
}
