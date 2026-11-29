package com.inofarm.jogja.feature.assets

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import com.inofarm.jogja.feature.FarmFormFrame
import com.inofarm.jogja.feature.FarmFormHeader
import com.inofarm.jogja.feature.FarmFormBar
import com.inofarm.jogja.feature.FarmFormSection
import com.inofarm.jogja.feature.FarmReviewFrame
import com.inofarm.jogja.feature.rememberEntryCancel
import com.inofarm.jogja.core.design.FarmIcon
import com.inofarm.jogja.core.design.FarmHeroCard
import com.inofarm.jogja.feature.FinanceDateField
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.DepreciationAmounts
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.FarmDraftStatus
import com.inofarm.jogja.core.design.FarmFact
import com.inofarm.jogja.core.design.FarmPageTitle
import com.inofarm.jogja.core.design.FarmPanel
import com.inofarm.jogja.core.design.FarmSection
import com.inofarm.jogja.core.design.FarmShape
import com.inofarm.jogja.core.design.FarmSpace
import com.inofarm.jogja.feature.Choice
import com.inofarm.jogja.feature.Notice
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.FinanceField
import com.inofarm.jogja.feature.expenses.moneyLabel
import org.json.JSONObject
import java.util.UUID

data class AssetWorkspace(val entry:AssetEntryState,val vm:AssetEntryViewModel,val history:com.inofarm.jogja.feature.history.HistoryUiState,val historyVm:com.inofarm.jogja.feature.history.HistoryViewModel,val depreciation:com.inofarm.jogja.feature.history.HistoryUiState,val depreciationVm:com.inofarm.jogja.feature.history.HistoryViewModel)

@Composable fun AssetForm(state:AssetEntryState,context:CultivationUiState,vm:AssetEntryViewModel) {
    val draft=state.draft ?: return
    val cancel = rememberEntryCancel(state.busy, vm::hasChanges, vm::cancel)
    FarmFormFrame(errors = state.errors, header = { FarmFormHeader(if(draft.kind==AssetKind.ASSET) "Catat aset" else "Catat penyusutan", state.saved, "asset-draft-status", "asset-close", cancel, !state.busy,
        showDraftStatus = false, closeLabel = "Batal", step = 1) },
        bar = { FarmFormBar("asset-cancel", cancel, "asset-review", "Simpan", { vm.review(com.inofarm.jogja.feature.expenses.FinanceLimits.asset(draft, context)) }, enabled = !state.busy, busy = state.busy, saveLabel = "Batal") }) {
        if(draft.kind==AssetKind.ASSET) {
            FarmFormSection("Identitas dan nilai aset", com.inofarm.jogja.feature.sectionStatus(listOf("name", "cost"), state.errors, draft.name.isNotBlank() && draft.cost.isNotBlank()), com.inofarm.jogja.core.design.FarmIcon.Asset, com.inofarm.jogja.core.design.FarmTone.Neutral, "Wajib") {
                FinanceField("Nama aset",draft.name,{value -> vm.edit {it.copy(name=value)}},"asset-name",state.errors["name"])
                FinanceField("Harga perolehan (IDR)",draft.cost,{value -> vm.edit {it.copy(cost=value)}},"asset-cost",state.errors["cost"],KeyboardType.Decimal, suffix = "IDR", prominent = true, visual = com.inofarm.jogja.core.design.IdrGrouping)
                FinanceField("Nilai sisa (IDR)",draft.residual,{value -> vm.edit {it.copy(residual=value)}},"asset-residual",state.errors["cost"],KeyboardType.Decimal, suffix = "IDR", visual = com.inofarm.jogja.core.design.IdrGrouping)
            }
            FarmFormSection("Pembayaran sumber", com.inofarm.jogja.feature.sectionStatus(listOf("expense"), state.errors, draft.expenseId.isNotBlank()), com.inofarm.jogja.core.design.FarmIcon.Payment, com.inofarm.jogja.core.design.FarmTone.Neutral, "Wajib") {
            val sources=context.expenses.filter {it.optString("greenhouse_id")==draft.greenhouseId && it.optString("payment_kind")=="asset_acquisition" && it.optString("record_state")=="active"}.map {JSONObject(it.toString()).put("name","${moneyLabel(it.optString("amount"))} · ${it.optString("notes")} · ${it.optString("id").take(8)}")}
            if(draft.lockedParents) Text("Pembayaran sumber: ${sources.find {it.optString("id")==draft.expenseId}?.optString("name") ?: "terakhir tersimpan"}")
            else Choice("Pembayaran pembelian aset",draft.expenseId,sources,"asset-expense") {value -> vm.edit {it.copy(expenseId=value)}}
            }
            FarmFormSection("Masa pemakaian", com.inofarm.jogja.feature.sectionStatus(listOf("usage_year"), state.errors, draft.lifeYears.isNotBlank() && draft.inServiceDate.isNotBlank()), com.inofarm.jogja.core.design.FarmIcon.Calendar, com.inofarm.jogja.core.design.FarmTone.Neutral, "Wajib") {
            FinanceField("Umur pemakaian (tahun)",draft.lifeYears,{value -> vm.edit {it.copy(lifeYears=value)}},"asset-life",state.errors["depreciation"],KeyboardType.Number, suffix = "tahun")
            FinanceDateField("Mulai dipakai",draft.inServiceDate,{value -> vm.edit {it.copy(inServiceDate=value)}},"asset-start",state.errors["depreciation"])
            runCatching {DepreciationAmounts.year(AssetDraft.money(draft.cost).toPlainString(),AssetDraft.money(draft.residual).toPlainString(),AssetDraft.year(draft.lifeYears),1,AssetDraft.date(draft.inServiceDate))}.getOrNull()?.let {
                FarmFact("Perkiraan anggaran tahun pertama", moneyLabel(it.amount.toPlainString()))
                Text(com.inofarm.jogja.core.design.FarmFormat.period(it.start.toString(), it.end.toString()), style = MaterialTheme.typography.bodySmall)
            }
            }
        } else {
            val sources=context.assets.filter {it.optString("greenhouse_id")==draft.greenhouseId && it.optString("record_state")=="active"}
            FarmFormSection("Aset dan musim tujuan", com.inofarm.jogja.feature.sectionStatus(listOf("season", "depreciation"), state.errors, draft.assetId.isNotBlank() && draft.seasonId.isNotBlank()), com.inofarm.jogja.core.design.FarmIcon.Asset, com.inofarm.jogja.core.design.FarmTone.Neutral, "Wajib") {
            if(draft.lockedParents) Text("Aset: ${sources.find {it.optString("id")==draft.assetId}?.optString("name") ?: "terakhir tersimpan"} · musim ${context.seasons.find {it.optString("id")==draft.seasonId}?.optString("name") ?: "terakhir tersimpan"}")
            else {
                Choice("Aset sumber",draft.assetId,sources,"asset-source") {value -> vm.edit {it.copy(assetId=value)}}
                Choice("Musim tujuan",draft.seasonId,context.seasons.filter {it.optString("greenhouse_id")==draft.greenhouseId && it.optString("status")=="open"},"asset-season") {value -> vm.edit {it.copy(seasonId=value)}}
            }
            }
            FarmFormSection("Periode pemakaian", com.inofarm.jogja.feature.sectionStatus(listOf("period"), state.errors, draft.usageYear.isNotBlank() && draft.periodStart.isNotBlank() && draft.periodEnd.isNotBlank()), com.inofarm.jogja.core.design.FarmIcon.Calendar, com.inofarm.jogja.core.design.FarmTone.Neutral, "Wajib") {
            if(draft.lockedParents) Text("Tahun ${draft.usageYear} · ${draft.periodStart} hingga ${draft.periodEnd} (akhir eksklusif)")
            else {
                FinanceField("Tahun pemakaian ke",draft.usageYear,{value -> vm.edit {it.copy(usageYear=value)}},"asset-usage-year",state.errors["usage_year"],KeyboardType.Number)
                // Mockup FormAset: start and end side by side; the end date itself is not counted.
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) {FinanceDateField("Mulai",draft.periodStart,{value -> vm.edit {it.copy(periodStart=value)}},"asset-period-start",state.errors["period"])}
                    Box(Modifier.weight(1f)) {FinanceDateField("Sampai (tidak ikut)",draft.periodEnd,{value -> vm.edit {it.copy(periodEnd=value)}},"asset-period-end",null)}
                }
            }
            if(draft.usageReference.isBlank()) OutlinedButton(onClick={vm.edit {it.copy(usageReference=UUID.randomUUID().toString())}},modifier=Modifier.testTag("asset-new-usage")) {Text("Buat referensi pemakaian baru")}
            else Text("Pastikan pemakaian aset untuk periode ini belum pernah dicatat.")
            }
            FarmFormSection("Nominal alokasi", com.inofarm.jogja.feature.sectionStatus(listOf("amount"), state.errors, draft.amount.isNotBlank()), com.inofarm.jogja.core.design.FarmIcon.Wallet, com.inofarm.jogja.core.design.FarmTone.Neutral, "Wajib") {
            FinanceField("Nominal alokasi (IDR)",draft.amount,{value -> vm.edit {it.copy(amount=value)}},"asset-amount",state.errors["amount"],KeyboardType.Decimal,
                hint = "Isi nominal pemakaian untuk musim tujuan.", suffix = "IDR", prominent = true, visual = com.inofarm.jogja.core.design.IdrGrouping)
            runCatching {val source=sources.single {it.getString("id")==draft.assetId};DepreciationAmounts.year(source.getString("cost"),source.getString("residual"),source.getInt("life_years"),AssetDraft.year(draft.usageYear),AssetDraft.date(source.getString("in_service_date")))}.getOrNull()?.let {
                BudgetPanel(it.amount, runCatching {AssetDraft.money(draft.amount)}.getOrNull())
            }
            }
        }
        FarmFormSection("Dasar dan catatan", com.inofarm.jogja.feature.sectionStatus(listOf("basis", "notes"), state.errors, false), com.inofarm.jogja.core.design.FarmIcon.Edit, com.inofarm.jogja.core.design.FarmTone.Neutral, "Opsional") {
        FinanceField("Dasar pemakaian / pembagian",draft.basis,{value -> vm.edit {it.copy(basis=value)}},"asset-basis",state.errors["basis"],singleLine=false)
        if(draft.baseVersion!=null) FinanceField(vm.reasonLabel,draft.reason,{value -> vm.edit {it.copy(reason=value)}},"asset-reason",state.errors["reason"],singleLine=false)
        }
        com.inofarm.jogja.feature.FarmInfoNote("Harga pembelian aset terpisah dari biaya operasi dan alokasi penyusutan. Anggaran dan sumber diperiksa ulang saat catatan terkirim.")
        state.errors.values.distinct().forEach {Notice(it,true)};state.message?.let {Notice(it,true)}
    }
}

@Composable fun AssetReview(draft:AssetDraft,context:CultivationUiState,busy:Boolean,onBack:()->Unit,onQueue:()->Unit) {
    val acquisition = draft.kind == AssetKind.ASSET
    FarmReviewFrame(if (acquisition) "perolehan aset" else "alokasi penyusutan",
        if (acquisition) draft.name.ifBlank { "Aset belum diberi nama" } else "Musim tujuan dan periode pemakaian",
        FarmIcon.Asset, busy, "asset-queue", "asset-back", onBack, onQueue, summary = true) {
        FarmFormSection("Rincian") { AssetDraftFacts(draft,context) }
        if(draft.replaceValidationRejected) Notice("Perbaikan ini dikirim sebagai catatan baru. Catatan yang ditolak tetap ada di riwayat.")
    }
}

@Composable private fun AssetDraftFacts(draft:AssetDraft,context:CultivationUiState) {
    fun nominal(value:String) = runCatching { moneyLabel(AssetDraft.money(value).toPlainString()) }
        .getOrDefault(if (value.isBlank()) "Belum diisi" else "Isian belum benar")
    if(draft.kind==AssetKind.ASSET) {
        FarmFact("Aset",draft.name.ifBlank { "Belum diisi" })
        FarmFact("Harga perolehan",nominal(draft.cost),Modifier.testTag("asset-cost-fact"),prominent=true)
        FarmFact("Nilai sisa",nominal(draft.residual))
        FarmFact("Umur pemakaian",draft.lifeYears.takeIf { it.isNotBlank() }?.let { "$it tahun" } ?: "Belum diisi")
        FarmFact("Mulai dipakai",com.inofarm.jogja.core.design.FarmFormat.date(draft.inServiceDate))
        val source=context.expenses.find { it.optString("id")==draft.expenseId && it.optString("greenhouse_id")==draft.greenhouseId }
        val payment=source?.let { listOf(nominal(it.optString("amount")), it.optString("notes")).filter(String::isNotBlank).joinToString(" · ") }
        FarmFact("Pembayaran sumber",payment ?: draft.expenseId.takeIf { it.isNotBlank() } ?: "Belum tersedia")
    } else {
        FarmFact("Nominal alokasi",nominal(draft.amount),prominent=true)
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
    val dark = com.inofarm.jogja.core.design.LocalFarmTheme.current.dark
    Column(Modifier.fillMaxWidth().background(if (dark) MaterialTheme.colorScheme.background else com.inofarm.jogja.core.design.FarmColors.Background,
        androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).padding(12.dp).testTag("asset-budget"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Anggaran tahun pemakaian", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(moneyLabel(budget.toPlainString()), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        }
        val share = if (amount != null && budget.signum() > 0) amount.divide(budget, 4, java.math.RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth().height(6.dp).background(MaterialTheme.colorScheme.surfaceVariant, androidx.compose.foundation.shape.RoundedCornerShape(3.dp))) {
            if (share > 0f) Box(Modifier.fillMaxWidth(share).fillMaxHeight().background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.RoundedCornerShape(3.dp)))
        }
        val left = amount?.let { budget - it }
        Text(when {
            left == null -> "Sisa anggaran diperiksa saat catatan terkirim."
            left.signum() < 0 -> "Melebihi anggaran ${moneyLabel(left.negate().toPlainString())}."
            else -> "Sesudah ini tersisa paling banyak ${moneyLabel(left.toPlainString())}; sisa pasti diperiksa saat terkirim."
        }, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = if (left != null && left.signum() < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
