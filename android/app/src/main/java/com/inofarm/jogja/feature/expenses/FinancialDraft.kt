package com.inofarm.jogja.feature.expenses

import com.inofarm.jogja.core.contracts.RecordKind
import com.inofarm.jogja.core.contracts.WireContract
import com.inofarm.jogja.core.cultivation.ManualTime
import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/** Raw text remains local; only payload() can produce a validated financial operation. */
data class FinancialDraft(val id:String=UUID.randomUUID().toString(),val kind:RecordKind,val greenhouseId:String,
    val amount:String="",val categoryId:String="",val paymentKind:String="",val notes:String="",
    val date:String=if(kind==RecordKind.EXPENSE) LocalDate.now(ManualTime.WIB).toString() else "",val time:String=if(kind==RecordKind.EXPENSE) LocalTime.now(ManualTime.WIB).format(DateTimeFormatter.ofPattern("HH:mm")) else "",
    val expenseId:String="",val seasonId:String="",val costClass:String="",val basis:String="",val reason:String="",val baseVersion:Long?=null,
    val replaceValidationRejected:Boolean=false,val lockedParents:Boolean=false) {
    init {require(kind in setOf(RecordKind.EXPENSE,RecordKind.COST_ALLOCATION))}
    fun paidAt()=ManualTime.encode(date,time)
    fun validation(reasonRequired:Boolean=true):Map<String,String> = buildMap {
        if(runCatching {WireContract.uuid(greenhouseId)}.isFailure) put("greenhouse","Pilih greenhouse.")
        if(runCatching {money(amount)}.isFailure) put("amount","Isi nominal rupiah, tidak negatif dan maksimal 2 angka di belakang koma.")
        if(kind==RecordKind.EXPENSE) {
            if(runCatching {WireContract.uuid(categoryId)}.isFailure) put("category","Pilih kategori pengeluaran.")
            if(paymentKind !in setOf("operating","asset_acquisition")) put("payment_kind","Pilih pembayaran operasi atau pembelian aset.")
            if(runCatching {paidAt()}.isFailure) put("paid_at","Pilih tanggal dan jam pembayaran dari kalender dan jam.")
            else if(com.inofarm.jogja.core.cultivation.ManualTime.afterToday(paidAt())) put("paid_at","Tanggal pembayaran tidak boleh sesudah hari ini.")
            if(notes.length>2000) put("notes","Keterangan maksimal 2.000 karakter.")
        } else {
            if(runCatching {WireContract.uuid(expenseId)}.isFailure) put("expense","Pilih pembayaran operasi yang sudah terkirim.")
            if(runCatching {WireContract.uuid(seasonId)}.isFailure) put("season","Pilih musim tujuan alokasi.")
            if(costClass !in setOf("FC","VC")) put("cost_class","Pilih biaya tetap (FC) atau variabel (VC).")
            if(basis.isBlank() || basis.length>2000) put("basis","Dasar alokasi wajib, maksimal 2.000 karakter.")
        }
        if(reasonRequired && baseVersion!=null && reason.isBlank()) put("reason","Isi alasan koreksi.")
        if(reason.length>1000) put("reason","Catatan maksimal 1.000 karakter.")
    }
    fun payload():JSONObject {
        require(validation(false).isEmpty()) {validation(false).values.joinToString("\n")}
        val result=if(kind==RecordKind.EXPENSE) JSONObject().put("greenhouse_id",greenhouseId).put("category_id",categoryId)
            .put("paid_at",paidAt()).put("payment_kind",paymentKind).put("notes",notes)
        else JSONObject().put("expense_id",expenseId).put("season_id",seasonId).put("cost_class",costClass).put("allocation_basis",basis)
        return result.put("amount",money(amount).toPlainString()).apply {if(baseVersion!=null && reason.isNotBlank()) put("reason",reason)}
    }
    fun localJson():JSONObject {
        val form=JSONObject().put("amount",amount).put("category_id",categoryId).put("payment_kind",paymentKind).put("notes",notes)
            .put("expense_id",expenseId).put("season_id",seasonId).put("cost_class",costClass).put("allocation_basis",basis).put("reason",reason)
            .put("replace_validation_rejected",replaceValidationRejected).put("locked_parents",lockedParents)
        val body=JSONObject().put("amount",amount).put("notes",notes).put("completeness","draft").put("_local_form",form)
        if(kind==RecordKind.EXPENSE) {
            form.put("date",date).put("time",time)
            body.put("greenhouse_id",greenhouseId).put("paid_at",runCatching {paidAt()}.getOrNull() ?: JSONObject.NULL)
        } else body.put("expense_id",expenseId).put("season_id",seasonId).put("allocation_basis",basis)
        return body
    }
    companion object {
        /** A new payment in this form: an asset purchase, since operating costs are recorded in Belanja (Fase 1). */
        fun newPayment(gh:String)=FinancialDraft(kind=RecordKind.EXPENSE,greenhouseId=gh,paymentKind="asset_acquisition")
        /**
         * [record] as this form opens it, and whether the payment kind is fixed to an asset purchase: true for a payment
         * never sent (an autosaved new draft). A sent or saved record keeps its kind and the form shows it as it was.
         */
        fun opened(record:com.inofarm.jogja.core.database.LocalRecord,replaceRejected:Boolean=false):Pair<FinancialDraft,Boolean> {
            val kind=RecordKind.entries.single {it.wire==record.kind}
            val draft=from(record.id,kind,record.greenhouseId,record.body,record.baseVersion ?: record.serverVersion)
            val sent=record.serverVersion!=null || record.latestOperationId!=null
            val assetOnly=kind==RecordKind.EXPENSE && !sent
            return draft.copy(paymentKind=if(assetOnly) "asset_acquisition" else draft.paymentKind,replaceValidationRejected=replaceRejected,
                lockedParents=draft.lockedParents || sent) to assetOnly
        }
        fun money(text:String):BigDecimal {
            val value=text.trim().replace(',','.')
            require(!value.startsWith('-')) {"Nominal tidak boleh negatif."}
            return WireContract.decimal(value,2).setScale(2)
        }
        fun from(id:String,kind:RecordKind,gh:String,body:JSONObject,base:Long?):FinancialDraft {
            val local=body.optJSONObject("_local_form");val raw=local ?: body
            // Spend rows carry category_id null; Android's optString turns null into the text "null".
            fun text(key:String)=if(raw.isNull(key)) "" else raw.optString(key)
            val stamp=if(kind==RecordKind.EXPENSE) {
                if(local==null) ManualTime.decode(body.getString("paid_at")) else local.getString("date") to local.getString("time")
            } else "" to ""
            return FinancialDraft(id,kind,gh,com.inofarm.jogja.core.design.FarmFormat.input(text("amount")),text("category_id"),text("payment_kind"),text("notes"),stamp.first,stamp.second,
                text("expense_id"),text("season_id"),text("cost_class"),text("allocation_basis"),text("reason"),base,
                local?.optBoolean("replace_validation_rejected")==true,local?.optBoolean("locked_parents") ?: (base!=null))
        }
    }
}
