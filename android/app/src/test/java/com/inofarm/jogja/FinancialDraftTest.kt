package com.inofarm.jogja

import com.inofarm.jogja.core.contracts.RecordKind
import com.inofarm.jogja.feature.expenses.FinancialDraft
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class FinancialDraftTest {
    private val gh=UUID.randomUUID().toString();private val category=UUID.randomUUID().toString();private val expense=UUID.randomUUID().toString();private val season=UUID.randomUUID().toString()
    private fun payment()=FinancialDraft(kind=RecordKind.EXPENSE,greenhouseId=gh,amount="100,01",categoryId=category,paymentKind="operating",date="2026-10-30",time="00:12:34",notes="Pembayaran sintetis")
    private fun allocation()=FinancialDraft(kind=RecordKind.COST_ALLOCATION,greenhouseId=gh,amount="60,01",expenseId=expense,seasonId=season,costClass="VC",basis="Nominal eksplisit sintetis")
    @Test fun rawIncompleteMoneyAndDateSurviveWithoutBecomingZeroOrReady() {
        for(invalid in listOf(payment().copy(amount="1,2,3",date="belum"),allocation().copy(amount="",basis=""))) {
            val restored=FinancialDraft.from(invalid.id,invalid.kind,gh,invalid.localJson(),null)
            assertEquals(invalid,restored);assertTrue(restored.validation().isNotEmpty())
            assertThrows(IllegalArgumentException::class.java) {restored.payload()}
        }
    }
    @Test fun localeMoneyUsesExactFixedTwoAndPayloadContainsOnlyItsDomainFields() {
        val payment=payment().payload();assertEquals("100.01",payment.get("amount"));assertEquals("2026-10-30T00:12:34+07:00",payment.getString("paid_at"))
        assertFalse(payment.has("expense_id"));assertFalse(payment.has("recorded_by"));assertFalse(payment.has("_local_form"))
        val allocation=allocation().payload();assertEquals("60.01",allocation.get("amount"));assertFalse(allocation.has("paid_at"));assertFalse(allocation.has("category_id"))
        assertEquals("0.00",payment().copy(amount="0").payload().getString("amount"))
        assertEquals("999999999999999999.99",payment().copy(amount="999999999999999999,99").payload().getString("amount"))
    }
    @Test fun negativeExponentExtraScaleOverflowAndUnchosenBusinessFieldsAreRejected() {
        for(invalid in listOf("", "-0", "-1", "1e2", "NaN", "01", "1.001", "1000000000000000000", "1.000,50")) assertTrue(payment().copy(amount=invalid).validation().containsKey("amount"))
        assertTrue(payment().copy(paymentKind="").validation().containsKey("payment_kind"))
        assertTrue(allocation().copy(costClass="",basis="  ").validation().keys.containsAll(listOf("cost_class","basis")))
    }
    @Test fun acceptedRevisionPreservesWibSecondsAndRequiresReasonWithoutAgronomyPolicy() {
        for(original in listOf(payment(),allocation())) {
            val accepted=original.payload();if(original.kind==RecordKind.EXPENSE) accepted.put("paid_at","2026-10-29T17:12:34.000000Z")
            val restored=FinancialDraft.from(original.id,original.kind,gh,accepted,2)
            assertTrue(restored.lockedParents);assertTrue(restored.validation().containsKey("reason"))
            if(restored.kind==RecordKind.EXPENSE) {assertEquals("2026-10-30",restored.date);assertEquals("00:12:34",restored.time)}
            val corrected=restored.copy(reason="Koreksi eksplisit")
            assertEquals(corrected,FinancialDraft.from(corrected.id,corrected.kind,gh,corrected.localJson(),2))
            assertFalse(corrected.payload().has("reference_policy"));assertEquals("Koreksi eksplisit",corrected.payload().getString("reason"))
        }
    }
    @Test fun from_spend_row_without_category_does_not_crash() {
        val row=org.json.JSONObject().put("id",UUID.randomUUID().toString()).put("greenhouse_id",gh).put("amount","150000.00").put("paid_at","2026-12-07T03:00:00.000000Z")
            .put("notes","").put("payment_kind","operating").put("category_id",org.json.JSONObject.NULL).put("category_name",org.json.JSONObject.NULL)
            .put("cost_line_id",org.json.JSONObject.NULL).put("cost_line_name","Pupuk").put("cost_class","VC").put("entry_batch_id",org.json.JSONObject.NULL).put("version",1)
        val draft=FinancialDraft.from(row.getString("id"),RecordKind.EXPENSE,gh,row,1)
        assertEquals("",draft.categoryId);assertEquals("2026-12-07",draft.date)
    }
    @Test fun batch_cancel_choice_only_for_spend_with_active_siblings() {
        val batch=UUID.randomUUID().toString()
        fun row(id:String,state:String="active",batchId:Any=batch)=org.json.JSONObject().put("id",id).put("greenhouse_id",gh).put("cost_line_name","Pupuk").put("cost_class","VC")
            .put("entry_batch_id",batchId).put("record_state",state)
        val main=row("a");val sibling=row("b");val cancelled=row("c","cancelled")
        fun record(body:org.json.JSONObject)=com.inofarm.jogja.core.database.LocalRecord(body.getString("id"),"expense",gh,1,1,1,body,body,null,com.inofarm.jogja.core.contracts.SyncState.ACCEPTED,null)
        val context=com.inofarm.jogja.feature.context.CultivationUiState(expenses=listOf(main,sibling,cancelled))
        assertEquals(listOf("b"),com.inofarm.jogja.feature.history.batchSiblings(record(main),context).map {it.getString("id")})
        val old=org.json.JSONObject().put("id","d").put("greenhouse_id",gh).put("category_id",category).put("payment_kind","operating").put("record_state","active")
        assertTrue(com.inofarm.jogja.feature.history.batchSiblings(record(old),context).isEmpty())
        assertTrue(com.inofarm.jogja.feature.history.batchSiblings(record(row("e",batchId=org.json.JSONObject.NULL)),context).isEmpty())
    }
    @Test fun new_payment_is_an_asset_purchase_and_an_unsent_draft_reopens_as_one() {
        assertEquals("asset_acquisition",FinancialDraft.newPayment(gh).paymentKind)
        // An autosaved new draft (never sent) reopens asset-only, even one kept as an operating payment before Belanja.
        val draft=payment()
        fun record(server:Long?,operation:String?)=com.inofarm.jogja.core.database.LocalRecord(draft.id,"expense",gh,1,null,server,draft.localJson(),null,operation,
            com.inofarm.jogja.core.contracts.SyncState.LOCAL,null)
        val (unsent,assetOnly)=FinancialDraft.opened(record(null,null))
        assertTrue(assetOnly);assertEquals("asset_acquisition",unsent.paymentKind);assertFalse(unsent.lockedParents)
        // A sent or saved old payment opens for correction with its own kind.
        for(sent in listOf(record(3,null),record(null,UUID.randomUUID().toString()))) {
            val (opened,fixed)=FinancialDraft.opened(sent,replaceRejected=true)
            assertFalse(fixed);assertEquals("operating",opened.paymentKind);assertTrue(opened.lockedParents);assertTrue(opened.replaceValidationRejected)
        }
        // An allocation is never asset-only.
        val allocation=allocation()
        val (reopened,allocationOnly)=FinancialDraft.opened(com.inofarm.jogja.core.database.LocalRecord(allocation.id,"cost_allocation",gh,1,null,null,allocation.localJson(),null,null,
            com.inofarm.jogja.core.contracts.SyncState.LOCAL,null))
        assertFalse(allocationOnly);assertEquals("",reopened.paymentKind)
    }
}
