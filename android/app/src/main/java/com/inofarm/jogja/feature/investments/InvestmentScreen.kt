package com.inofarm.jogja.feature.investments

import com.inofarm.jogja.core.design.farmCardEdge
import com.inofarm.jogja.core.design.farmCardShadow
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.animation.animateContentSize
import com.inofarm.jogja.core.design.FarmAmount
import com.inofarm.jogja.core.design.FarmDraftStatus
import com.inofarm.jogja.core.design.FarmFact
import com.inofarm.jogja.core.design.FarmPanel
import com.inofarm.jogja.core.design.FarmResultRow
import com.inofarm.jogja.core.design.FarmSectionHeading
import com.inofarm.jogja.core.design.FarmSpace
import com.inofarm.jogja.core.design.FarmSection
import com.inofarm.jogja.core.design.FarmShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.*
import com.inofarm.jogja.feature.*
import com.inofarm.jogja.feature.context.CultivationUiState
import org.json.JSONObject
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

data class InvestmentWorkspace(val state:InvestmentState,val vm:InvestmentViewModel)
private fun option(id:String,name:String)=JSONObject().put("id",id).put("name",name)
private fun sourceLabel(kind:String)=when(kind) {"actual"->"Aktual yang dinyatakan";"projection"->"Proyeksi";else->"Belum dinyatakan"}
private fun nullable(body:JSONObject,key:String)=if(body.isNull(key)) "Belum diketahui" else body.getString(key)
/** NPV as rupiah, IRR with two decimals, payback in years with one: the stored precision stays in "Rumus dan asumsi". */
internal fun investmentValue(value:String,unit:String,@Suppress("UNUSED_PARAMETER") scale:Int):String = when(unit) {
    "IDR"->com.inofarm.jogja.core.design.FarmFormat.money(BigDecimal(value))
    "percent"->com.inofarm.jogja.core.design.FarmFormat.number(BigDecimal(value),2)+"%"
    else->com.inofarm.jogja.core.design.FarmFormat.number(BigDecimal(value),1)+" tahun"
}

/** One plain sentence on what NPV says at the chosen discount rate; nothing when NPV is not available. */
internal fun investmentConclusion(metrics:JSONObject,discount:String):String? {
    val npv=metrics.optJSONObject("NPV")?.takeUnless {it.isNull("value")}?.getString("value")?.toBigDecimalOrNull() ?: return null
    val provisional=metrics.optJSONObject("NPV")?.optString("status")=="provisional"
    val text=if(npv.signum()>=0) "Pada diskonto $discount, nilai kas masa depan menutup investasi awal (NPV ${com.inofarm.jogja.core.design.FarmFormat.money(npv)}). Skenario ini layak dari sisi NPV."
        else "Pada diskonto $discount, nilai kas masa depan belum menutup investasi awal (NPV ${com.inofarm.jogja.core.design.FarmFormat.money(npv)}). Skenario ini belum layak dari sisi NPV."
    return if(provisional) "$text Hasil sementara karena sumber data belum lengkap." else text
}
@Composable private fun SourceChoice(label:String,value:String,tag:String,change:(String)->Unit) {
    Choice(label,value,listOf(option("","Belum dinyatakan"),option("actual","Aktual yang dinyatakan"),option("projection","Proyeksi")),tag,onSelect=change)
}

@Composable fun InvestmentScreen(workspace:InvestmentWorkspace,context:CultivationUiState,returnToQueue:Boolean=false) {
    val state=workspace.state;val vm=workspace.vm
    if(state.confirmDiscard) com.inofarm.jogja.feature.FarmDiscardDialog(onDiscard=vm::discard,onKeep=vm::keepEditing)
    val backLabel=if(state.scenarioReview) "Ubah" else if(state.scenarioDraft!=null || state.reportDraft!=null) "Batal"
        else if(state.cancelReason!=null) "Simpan dan kembali" else if(returnToQueue) "Kembali ke belum terkirim" else "Kembali"
    // The page names itself in the shell bar; the arrow keeps the old button's label and tag (UI audit 28 Nov 2026, U1).
    val inBar=com.inofarm.jogja.feature.rememberShellBar(when {state.scenarioDraft!=null -> "Skenario investasi";state.reportDraft!=null -> "Laporan investasi";else -> "Analisis investasi"},
        "Investasi awal dan arus kas tahunan".takeIf {state.scenarioDraft==null && state.reportDraft==null},backLabel,"investment-back") {if(!state.busy) vm.back(returnToQueue)}
    LazyColumn(Modifier.fillMaxSize().testTag("investment-list"),verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(vertical=16.dp)) {
        item {
            if(!inBar) {
                com.inofarm.jogja.core.design.FarmPageTitle("Evaluasi investasi")
                TextButton(onClick={vm.back(returnToQueue)},enabled=!state.busy,modifier=Modifier.heightIn(min=48.dp).testTag("investment-back")) {Text(backLabel)}
            }
            val entryStep=when {
                state.busy -> null
                state.scenarioDraft!=null -> if(state.scenarioReview) 2 else 1
                state.reportDraft!=null -> if(runCatching {state.reportDraft.preview()}.getOrNull()!=null) 2 else 1
                else -> null
            }
            entryStep?.let {com.inofarm.jogja.feature.FarmEntrySteps(it)}
        }
        state.message?.let {item {Notice(it,true)}}
        if(state.denied) item {Notice("Akses akun berubah. Perbarui atau masuk ulang. Draf tetap tersimpan.",true)}
        else if(state.busy) item {com.inofarm.jogja.core.design.FarmSkeleton("Memproses skenario investasi…",tag="investment-busy") {com.inofarm.jogja.core.design.SkeletonBlock(96.dp);com.inofarm.jogja.core.design.SkeletonRows(3,72.dp);com.inofarm.jogja.core.design.SkeletonBlock(48.dp,shape=FarmShape.Control)}}
        else if(state.scenarioDraft!=null && state.scenarioReview) scenarioSummary(state.scenarioDraft,context,vm)
        else if(state.scenarioDraft!=null) scenarioForm(state.scenarioDraft,state,vm,context,returnToQueue)
        else if(state.reportDraft!=null) {
            val draft=state.reportDraft
            item {FarmPanel(title = "Laporan investasi") { Text("Laporan memakai skenario yang sudah terkirim. Kirim dulu perubahan yang belum terkirim.") }}
            item {FinanceField("Catatan laporan",draft.note,{v->vm.editReport {it.copy(note=v)}},"investment-report-note")}
            val preview=runCatching {draft.preview()}.getOrNull()
            item {Button(onClick=vm::preview,shape=FarmShape.Control,modifier=Modifier.fillMaxWidth().testTag("investment-preview")) {Text(if(preview==null) "Lihat ringkasan" else "Hitung ulang ringkasan")}}
            if(preview!=null) {
                item {com.inofarm.jogja.core.design.FarmPageTitle("Ringkasan evaluasi");Text("Dihitung pada: ${draft.previewFetchedAt?.let {timeLabel(java.time.Instant.ofEpochMilli(it).toString())} ?: "belum tercatat"}")}
                report(preview,false)
                item {Button(onClick=vm::queueReport,shape=FarmShape.Control,modifier=Modifier.fillMaxWidth().testTag("investment-report-queue")) {Text("Simpan")}}
            }
            item {OutlinedButton(onClick={vm.back(returnToQueue)},shape=FarmShape.Control,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("investment-entry-cancel")) {Text("Batal")}}
        } else if(state.selected!=null) {
            val row=state.selected;val accepted=row.serverVersion!=null;val body=row.serverBody ?: row.body
            item {Notice(if(accepted) {if(state.fresh) "Salinan sudah dicocokkan dengan data terbaru." else "Menampilkan salinan di perangkat. Belum bisa dicocokkan dengan data terbaru."} else "Catatan ini belum terkirim.",!state.fresh)
                Text("Status: ${row.syncState.label()}",Modifier.padding(start=4.dp,top=6.dp),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
            row.error?.let {item {ErrorReasons(it)}}
            if(row.kind==InvestmentContract.SCENARIO) {
                if(accepted) scenario(body,context.greenhouses.find {it.optString("id")==row.greenhouseId}?.optString("name")) else rawScenario(InvestmentScenarioDraft.from(row.id,row.greenhouseId,row.body,row.baseVersion))
                if(row.syncState==SyncState.CONFLICT) {
                    item {Notice("Data ini baru diubah di perangkat lain. Pakai data terbaru atau simpan koreksi Anda.",true)}
                    if(row.body.has("_local_form")) rawScenario(InvestmentScenarioDraft.from(row.id,row.greenhouseId,row.body,row.baseVersion))
                    item {OutlinedButton(onClick={vm.resolve(false)},modifier=Modifier.fillMaxWidth().testTag("investment-use-server")) {Text("Pakai data terbaru")}}
                    if(row.body.has("_local_form")) item {OutlinedButton(onClick={vm.resolve(true)},modifier=Modifier.fillMaxWidth().testTag("investment-rebase")) {Text("Simpan koreksi saya")}}
                } else if(state.cancelReason!=null) {
                    item {FinanceField("Alasan pembatalan",state.cancelReason,vm::editCancel,"investment-cancel-reason")}
                    item {Button(onClick=vm::cancel,modifier=Modifier.fillMaxWidth().testTag("investment-cancel-confirm")) {Text("Simpan pembatalan")}}
                    item {OutlinedButton(onClick=vm::discardCancel,modifier=Modifier.fillMaxWidth().testTag("investment-cancel-discard")) {Text("Jangan batalkan skenario")}}
                } else if(accepted && row.syncState==SyncState.ACCEPTED && body.getString("record_state")=="active") {
                    item {Button(onClick={vm.newReport(row)},modifier=Modifier.fillMaxWidth().testTag("investment-evaluate")) {Text("Evaluasi skenario ini")}}
                    item {OutlinedButton(onClick=vm::editSelected,modifier=Modifier.fillMaxWidth().testTag("investment-edit")) {Text("Koreksi skenario")}}
                    item {OutlinedButton(onClick=vm::beginCancel,modifier=Modifier.fillMaxWidth().testTag("investment-cancel")) {Text("Batalkan skenario")}}
                }
                if(accepted) item {OutlinedButton(onClick=vm::audit,modifier=Modifier.fillMaxWidth().testTag("investment-audit")) {Text("Riwayat perubahan skenario")}}
            } else {
                val snapshot=if(accepted) body else row.body.optJSONObject("_local_form")?.optJSONObject("preview")
                if(snapshot!=null) report(snapshot,accepted)
                if(accepted) {
                    item {com.inofarm.jogja.feature.exports.ReportExportActions(row)}
                    item {Notice("Laporan ini sudah terbit dan tidak bisa diubah.")}
                    item {OutlinedButton(onClick=vm::sources,modifier=Modifier.fillMaxWidth().testTag("investment-sources")) {Text("Lihat sumber data")}}
                    item {OutlinedButton(onClick=vm::reevaluate,modifier=Modifier.fillMaxWidth().testTag("investment-reevaluate")) {Text("Buat evaluasi baru dari skenario ini")}}
                }
            }
            state.sources?.let {page->
                item {Text(if(page.cached) "Sumber data dari salinan di perangkat." else "Sumber data terbaru.");Text("${page.rows.length()} dari ${page.body.getInt("source_count")} sumber")}
                items((0 until page.rows.length()).map {page.rows.getJSONObject(it)},key={"source-${it.getString("source_key")}"}) {SourceCard(it)}
                if(page.cursor!=null) item {OutlinedButton(onClick=vm::sources,modifier=Modifier.fillMaxWidth().testTag("investment-sources-more")) {Text("Sumber berikutnya")}}
            }
            state.audit?.let {audit->
                items((0 until audit.getJSONArray("data").length()).map {audit.getJSONArray("data").getJSONObject(it)},key={"audit-${it.getLong("id")}"}) {event->AuditCard(event)}
                if(!audit.isNull("next_cursor")) item {OutlinedButton(onClick=vm::audit,modifier=Modifier.fillMaxWidth().testTag("investment-audit-more")) {Text("Perubahan berikutnya")}}
            }
        } else {
            // Mockup Investasi: the two kinds as a segmented control, the records as rows in one card.
            item {com.inofarm.jogja.core.design.FarmSegmentedTabs(listOf(InvestmentContract.SCENARIO to "Skenario dan arus kas",InvestmentContract.REPORT to "Laporan investasi"),
                state.kind,vm::filter,tagPrefix="investment-kind-",equalWidth=true,lifted=true)}
            if(state.records.isEmpty()) item {com.inofarm.jogja.core.design.FarmEmptyState(com.inofarm.jogja.core.design.FarmIcon.Investment,
                if(state.kind==InvestmentContract.SCENARIO) "Belum ada skenario" else "Belum ada laporan investasi",
                if(state.kind==InvestmentContract.SCENARIO) "Tambah skenario dengan investasi awal dan kas neto tiap tahun." else "Buka satu skenario, lalu Evaluasi skenario ini.")}
            else item("investment-rows") {
                Surface(Modifier.fillMaxWidth().farmCardShadow(),shape=FarmShape.Card,color=MaterialTheme.colorScheme.surface,border=farmCardEdge()) {
                    Column {
                        state.records.forEachIndexed {index,row ->
                            if(index>0) HorizontalDivider(color=MaterialTheme.colorScheme.surfaceVariant)
                            InvestmentRow(row) {vm.select(row.id)}
                        }
                    }
                }
            }
            item {
                Button(onClick={vm.newScenario()},enabled=state.greenhouse.isNotBlank(),shape=androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                    modifier=Modifier.fillMaxWidth().heightIn(min=52.dp).testTag("investment-new")) {
                    Box(Modifier.size(18.dp)) {com.inofarm.jogja.core.design.FarmControlIcon(com.inofarm.jogja.core.design.FarmIcon.Add,null)}
                    Spacer(Modifier.width(8.dp));Text("Tambah skenario investasi",fontWeight=FontWeight.Bold)
                }
                if(state.greenhouse.isBlank()) Text("Pilih greenhouse di halaman Keuangan untuk skenario baru.",Modifier.padding(top=FarmSpace.Tiny),
                    style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if(state.more) item {OutlinedButton(onClick={vm.reload(true)},modifier=Modifier.fillMaxWidth().testTag("investment-history-more")) {Text("Catatan berikutnya")}}
        }
    }
}

private fun LazyListScope.scenarioForm(draft:InvestmentScenarioDraft,state:InvestmentState,vm:InvestmentViewModel,context:CultivationUiState,returnToQueue:Boolean) {
    item {FarmSection(title = if(draft.baseVersion==null) "Skenario baru" else "Koreksi skenario versi ${draft.baseVersion}") {
        Text(context.greenhouses.find {it.optString("id")==draft.greenhouseId}?.optString("name") ?: "Greenhouse tersimpan")
    }}
    item {Notice("Kosongkan isian yang belum diketahui. Isi kas neto tiap tahun sendiri, lengkap dengan sumber dan dasarnya.")}
    item {FinanceField("Nama skenario",draft.name,{v->vm.editScenario {it.copy(name=v)}},"investment-name",state.errors["name"])}
    item {FinanceDateField("Tanggal dasar (contoh 2026-01-31)",draft.baseDate,{v->vm.editScenario {it.copy(baseDate=v)}},"investment-base-date",state.errors["base_date"])}
    item {FinanceField("Jumlah tahun (1–100)",draft.horizon,{v->vm.editScenario {it.withHorizon(v)}},"investment-horizon",state.errors["horizon"],hint="Tiap tahun dihitung dari tanggal dasar. Kas dicatat di akhir tahun.")}
    item {FinanceField("Investasi awal (Rp)",draft.initial,{v->vm.editScenario {it.copy(initial=v)}},"investment-initial",state.errors["initial"])}
    item {SourceChoice("Sumber investasi awal",draft.initialKind,"investment-initial-kind") {v->vm.editScenario {it.copy(initialKind=v)}}}
    item {FinanceField("Referensi investasi awal",draft.initialReference,{v->vm.editScenario {it.copy(initialReference=v)}},"investment-initial-reference")}
    item {FinanceField("Dasar investasi awal",draft.initialBasis,{v->vm.editScenario {it.copy(initialBasis=v)}},"investment-initial-basis",state.errors["initial_source"])}
    item {FinanceField("Diskonto tahunan (%)",draft.discountPercent,{v->vm.editScenario {it.copy(discountPercent=v)}},"investment-discount",state.errors["discount"],hint="Tulis dengan koma desimal, misalnya 10,5. Contoh ini hanya format penulisan.")}
    item {Choice("Cara hitung waktu pengembalian",draft.convention,listOf(option("","Belum dipilih"),option("interpolation","Interpolasi bagian tahun"),option("end_of_year","Akhir tahun penerimaan")),"investment-convention") {v->vm.editScenario {it.copy(convention=v)}}}
    val count=runCatching {InvestmentInputs.horizon(draft.horizon)}.getOrNull()
    draft.flows.forEachIndexed {index,flow->
        val year=index+1
        item(key="year-heading-$year") {
            FarmSection("Tahun $year") {
                if (count != null && year > count) Text("Di luar jumlah tahun, tidak dipakai.", style = MaterialTheme.typography.bodySmall)
                state.errors["flow-$year"]?.let { Notice(it, true) }
            }
        }
        item(key="year-amount-$year") {FinanceField("Kas neto tahun $year (Rp, boleh negatif)",flow.amount,{v->vm.editScenario {d->d.copy(flows=d.flows.mapIndexed {i,f->if(i==index) f.copy(amount=v) else f})}},"investment-flow-$year", visual = com.inofarm.jogja.core.design.IdrGrouping)}
        item(key="year-kind-$year") {SourceChoice("Sumber tahun $year",flow.kind,"investment-flow-kind-$year") {v->vm.editScenario {d->d.copy(flows=d.flows.mapIndexed {i,f->if(i==index) f.copy(kind=v) else f})}}}
        item(key="year-reference-$year") {FinanceField("Referensi tahun $year",flow.reference,{v->vm.editScenario {d->d.copy(flows=d.flows.mapIndexed {i,f->if(i==index) f.copy(reference=v) else f})}},"investment-flow-reference-$year")}
        item(key="year-basis-$year") {FinanceField("Dasar kas neto tahun $year",flow.basis,{v->vm.editScenario {d->d.copy(flows=d.flows.mapIndexed {i,f->if(i==index) f.copy(basis=v) else f})}},"investment-flow-basis-$year")}
    }
    item {FinanceField("Catatan dan asumsi skenario",draft.notes,{v->vm.editScenario {it.copy(notes=v)}},"investment-notes",state.errors["notes"])}
    if(draft.baseVersion!=null) item {FinanceField(vm.reasonLabel,draft.reason,{v->vm.editScenario {it.copy(reason=v)}},"investment-reason",state.errors["reason"])}
    state.errors.filterKeys {it !in setOf("name","base_date","horizon","initial","discount","initial_source","notes","reason") && !it.startsWith("flow-")}.values.forEach {item {Notice(it,true)}}
    item {Button(onClick=vm::reviewScenario,shape=FarmShape.Control,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("investment-scenario-review")) {Text("Simpan")}}
    item {OutlinedButton(onClick={vm.back(returnToQueue)},shape=FarmShape.Control,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("investment-entry-cancel")) {Text("Batal")}}
}
/** Step 2 of a scenario: what will be saved, year by year, then Simpan queues it and Ubah goes back to the form. */
private fun LazyListScope.scenarioSummary(d:InvestmentScenarioDraft,context:CultivationUiState,vm:InvestmentViewModel) {
    fun money(value:String)=value.ifBlank {null}?.let { com.inofarm.jogja.core.design.FarmFormat.money(it.replace(',','.')) } ?: "Belum diketahui"
    item {FarmPanel(title = "Ringkasan skenario") {
        FarmFact("Nama", d.name.ifBlank {"Belum diisi"}, prominent = true)
        FarmFact("Greenhouse", context.greenhouses.find {it.optString("id")==d.greenhouseId}?.optString("name") ?: "Greenhouse tersimpan")
        FarmFact("Tanggal dasar", com.inofarm.jogja.core.design.FarmFormat.date(d.baseDate))
        FarmFact("Jumlah tahun", d.horizon.ifBlank {"Belum diisi"})
        FarmFact("Investasi awal", "${money(d.initial)} · ${sourceLabel(d.initialKind)}")
        FarmFact("Diskonto tahunan", d.discountPercent.ifBlank {null}?.let {"$it%"} ?: "Belum diketahui")
        FarmFact("Cara hitung pengembalian", when(d.convention) {"interpolation"->"Interpolasi bagian tahun";"end_of_year"->"Akhir tahun penerimaan";else->"Belum dipilih"})
    }}
    val count=runCatching {InvestmentInputs.horizon(d.horizon)}.getOrNull() ?: d.flows.size
    item {FarmPanel(title = "Kas neto per tahun") {
        d.flows.take(count).forEachIndexed {index,flow -> FarmFact("Tahun ${index+1}", "${money(flow.amount)} · ${sourceLabel(flow.kind)}")}
    }}
    if(d.notes.isNotBlank() || d.reason.isNotBlank()) item {FarmPanel(title = "Catatan") {
        if(d.notes.isNotBlank()) Text(d.notes)
        if(d.reason.isNotBlank()) FarmFact(vm.reasonLabel, d.reason)
    }}
    item {Button(onClick=vm::queueScenario,shape=FarmShape.Control,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("investment-scenario-queue")) {Text("Simpan")}}
    item {OutlinedButton(onClick={vm.back()},shape=FarmShape.Control,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("investment-scenario-edit")) {Text("Ubah")}}
}
private fun LazyListScope.rawScenario(d:InvestmentScenarioDraft) {
    item {Text("Isian Anda",style=MaterialTheme.typography.titleLarge);Text("${d.name} · tanggal ${d.baseDate} · ${d.horizon} tahun");Text("Investasi awal: ${d.initial.ifBlank {"belum diketahui"}} rupiah; ${sourceLabel(d.initialKind)}");Text("${d.initialReference}\n${d.initialBasis}");Text("Diskonto: ${d.discountPercent.ifBlank {"belum diketahui"}}%; cara hitung: ${d.convention.ifBlank {"belum dipilih"}}");Text("${d.notes}\nAlasan: ${d.reason}")}
    d.flows.forEachIndexed {i,f->item {Text(listOf("Tahun ${i+1}: ${f.amount.ifBlank {null}?.let { com.inofarm.jogja.core.design.FarmFormat.money(it.replace(",",".")) } ?: "belum diketahui"} · ${sourceLabel(f.kind)}",f.reference,f.basis).filter {it.isNotBlank()}.joinToString("\n"))}}
}
/** Mockup Investasi: hero with the initial outlay, the yearly cash flows with their source, then the formula and assumptions. */
private fun LazyListScope.scenario(data:JSONObject,greenhouse:String?) {
    val cancelled=data.getString("record_state")=="cancelled"
    item("scenario-hero") {
        com.inofarm.jogja.core.design.FarmHeroCard(Modifier.testTag("investment-scenario-hero"),motif=false) {
            val muted=MaterialTheme.colorScheme.onSurfaceVariant
            Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                    Text(listOfNotNull("Skenario",greenhouse).joinToString(" · "),Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium.copy(fontSize=13.sp),color=muted)
                    Text("Versi ${data.getInt("version")} · ${if(cancelled) "Dibatalkan" else "Aktif"}",Modifier.background(com.inofarm.jogja.core.design.FarmColors.Sage.copy(alpha=0.16f),
                        androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).padding(horizontal=10.dp,vertical=4.dp),
                        style=MaterialTheme.typography.labelMedium,fontWeight=FontWeight.Bold,color=com.inofarm.jogja.core.design.FarmColors.Sage)
                }
                Text(data.getString("name"),style=MaterialTheme.typography.titleLarge.copy(fontSize=20.sp),fontWeight=FontWeight.Bold)
            }
            Column {
                Text("Investasi awal (I0)",style=MaterialTheme.typography.bodySmall.copy(fontSize=12.5.sp),color=muted)
                Text(if(data.isNull("initial_outlay")) "Belum diketahui" else com.inofarm.jogja.core.design.FarmFormat.money(data.getString("initial_outlay")),
                    style=com.inofarm.jogja.core.design.FarmType.HeroNumber.copy(fontFeatureSettings="tnum"))
                val source=data.getJSONObject("initial_source")
                Text("Sumber: "+listOf(sourceLabel(source.optString("kind")).lowercase(),source.getString("reference")).filter {it.isNotBlank()}.joinToString(" · "),
                    style=MaterialTheme.typography.bodySmall.copy(fontSize=12.5.sp),color=muted)
            }
        }
    }
    item("scenario-flows") {
        val flows=data.getJSONArray("cash_flows")
        val baseYear=runCatching {java.time.LocalDate.parse(data.getString("base_date")).year}.getOrNull()
        Surface(Modifier.fillMaxWidth().farmCardShadow(),shape=FarmShape.Card,color=MaterialTheme.colorScheme.surface,border=farmCardEdge()) {
            Column {
                Text("Arus kas tahunan",Modifier.padding(start=16.dp,end=16.dp,top=16.dp,bottom=6.dp).semantics {heading()},
                    style=MaterialTheme.typography.titleMedium.copy(fontSize=16.sp),fontWeight=FontWeight.Bold)
                repeat(flows.length()) {i ->
                    val f=flows.getJSONObject(i)
                    if(i>0) HorizontalDivider(color=MaterialTheme.colorScheme.surfaceVariant)
                    Row(Modifier.fillMaxWidth().semantics(mergeDescendants=true) {}.padding(horizontal=16.dp,vertical=13.dp),
                        verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                            Text("Tahun ${f.getInt("year")}",style=MaterialTheme.typography.bodyLarge.copy(fontSize=14.5.sp),fontWeight=FontWeight.Bold)
                            val sub=listOfNotNull(baseYear?.let {(it+f.getInt("year")-1).toString()},f.getString("source_reference").takeIf {it.isNotBlank()}).joinToString(" · ")
                            if(sub.isNotBlank()) Text(sub,style=MaterialTheme.typography.bodySmall.copy(fontSize=12.5.sp),color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment=androidx.compose.ui.Alignment.End,verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            Text(if(f.isNull("amount")) "—" else com.inofarm.jogja.core.design.FarmFormat.money(f.getString("amount")),
                                style=MaterialTheme.typography.bodyLarge.copy(fontSize=15.sp,fontFeatureSettings="tnum"),fontWeight=FontWeight.ExtraBold,
                                color=if(f.isNull("amount")) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                            val kind=f.optString("source_kind")
                            com.inofarm.jogja.core.design.FarmStatusChip(sourceLabel(kind),tone=when(kind) {"actual"->com.inofarm.jogja.core.design.FarmTone.Good
                                "projection"->com.inofarm.jogja.core.design.FarmTone.Info;else->com.inofarm.jogja.core.design.FarmTone.Neutral})
                        }
                    }
                }
            }
        }
    }
    item("scenario-assumptions") {
        Surface(Modifier.fillMaxWidth().farmCardShadow(),shape=FarmShape.Card,color=MaterialTheme.colorScheme.surface,border=farmCardEdge()) {
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text("Rumus dan asumsi",Modifier.semantics {heading()},style=MaterialTheme.typography.titleMedium.copy(fontSize=16.sp),fontWeight=FontWeight.Bold)
                Kv("Tingkat diskonto",if(data.isNull("discount_rate")) "Belum diketahui" else InvestmentInputs.percentFromRate(data.getString("discount_rate"))+"%")
                Kv("Cara hitung pengembalian",when(nullable(data,"payback_convention")) {"interpolation"->"Interpolasi bagian tahun";"end_of_year"->"Akhir tahun penerimaan";else->"Belum dipilih"})
                Kv("Tanggal dasar","${com.inofarm.jogja.core.design.FarmFormat.date(data.getString("base_date"))} · ${data.getInt("horizon_years")} tahun")
                Text(listOf(if(data.getString("source_provenance")=="declared_complete") "Sumber dan dasar dinyatakan lengkap oleh pengelola." else "Sumber atau dasar belum lengkap.",
                    "NPV, IRR, PP dan DPP dihitung aplikasi saat evaluasi dibuat, bukan dari satu panen.",data.getString("notes"),"Dicatat ${data.getString("recorded_by_name")}")
                    .filter {it.isNotBlank()}.joinToString("\n"),style=MaterialTheme.typography.bodySmall.copy(fontSize=12.5.sp),color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
@Composable private fun Kv(label:String,value:String) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(label,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value,style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.Bold)
    }
}
/** One scenario or report in the shared card: tile, name, sync state and version, chevron. */
@Composable private fun InvestmentRow(row:com.inofarm.jogja.core.database.LocalRecord,onOpen:()->Unit) {
    val data=row.serverBody ?: row.body
    val scenario=row.kind==InvestmentContract.SCENARIO
    val name=if(scenario) data.optString("name").ifBlank {data.optJSONObject("_local_form")?.optString("name").orEmpty().ifBlank {"Draf skenario"}}
        else data.optJSONObject("scope")?.optJSONObject("scenario")?.optString("name") ?: "Laporan investasi"
    Row(Modifier.fillMaxWidth().testTag("investment-record-${row.id}").clickable(role=androidx.compose.ui.semantics.Role.Button,onClick=onOpen)
        .padding(horizontal=16.dp,vertical=13.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        com.inofarm.jogja.core.design.FarmIconTile(if(scenario) com.inofarm.jogja.core.design.FarmIcon.Investment else com.inofarm.jogja.core.design.FarmIcon.Report,
            tone=if(scenario) com.inofarm.jogja.core.design.FarmTone.Good else com.inofarm.jogja.core.design.FarmTone.Neutral)
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
            Text(name,style=MaterialTheme.typography.titleSmall.copy(fontSize=15.sp),fontWeight=FontWeight.Bold)
            Text(listOfNotNull(row.syncState.label(),row.serverVersion?.let {"versi $it"}).joinToString(" · "),
                style=MaterialTheme.typography.bodySmall.copy(fontSize=12.5.sp),color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        com.inofarm.jogja.core.design.FarmControlIcon(com.inofarm.jogja.core.design.FarmIcon.ChevronRight,null)
    }
}
private fun LazyListScope.report(data:JSONObject,accepted:Boolean) {
    item {
        val scope = data.getJSONObject("scope")
        val scenario = scope.getJSONObject("scenario")
        val summary = data.getJSONObject("source_summary")
        val discount = if (scenario.isNull("discount_rate")) "belum diketahui"
            else InvestmentInputs.percentFromRate(scenario.getString("discount_rate")) + "%"
        FarmPanel(title = scenario.getString("name")) {
            Text("${scope.getJSONObject("greenhouse").getString("name")} · skenario versi ${data.getInt("scenario_version")}")
            FarmFact("Periode", "Tanggal dasar ${com.inofarm.jogja.core.design.FarmFormat.date(scenario.getString("base_date"))} · ${scenario.getInt("horizon_years")} tahun")
            FarmFact("Sumber arus kas", listOfNotNull(summary.getInt("actual").takeIf { it > 0 }?.let { "$it aktual" }, summary.getInt("projection").takeIf { it > 0 }?.let { "$it proyeksi" },
                summary.getInt("unknown").takeIf { it > 0 }?.let { "$it belum diberi sumber" }).joinToString(", ").ifEmpty { "Belum ada" })
            Text("Pengembalian dihitung dengan ${when(nullable(scenario, "payback_convention")) {"interpolation"->"interpolasi bagian tahun";"end_of_year"->"akhir tahun penerimaan";else->"belum dipilih"}} · diskonto $discount", style = MaterialTheme.typography.bodyMedium)
            investmentConclusion(data.getJSONObject("metrics"), discount)?.let { FarmFact("Kesimpulan", it) }
            if (accepted) Text("Diterbitkan ${timeLabel(data.getString("generated_at"))} oleh ${data.getString("recorded_by_name")}",
                style = MaterialTheme.typography.bodySmall)
            FarmFact("Catatan", data.getString("review_note"))
        }
    }
    for ((title, keys) in listOf("Nilai dan imbal hasil" to listOf("NPV", "IRR"), "Waktu pengembalian" to listOf("PP", "DPP"))) {
        item("result-$title") { FarmSectionHeading(title, Modifier.padding(top = FarmSpace.Medium)) }
        items(keys, key = { "metric-$it" }) { key -> InvestmentIndicator(key, data.getJSONObject("metrics").getJSONObject(key)) }
    }
    item {
        FarmSection("Asumsi evaluasi") {
            val assumptions = data.getJSONArray("assumptions")
            repeat(assumptions.length()) { Text(assumptions.getString(it)) }
        }
    }
}
@Composable private fun InvestmentIndicator(key:String,m:JSONObject) {
    var expanded by androidx.compose.runtime.saveable.rememberSaveable(key, m.toString()) { mutableStateOf(false) }
    FarmResultRow("$key · ${InvestmentContract.labels.getValue(key)}", Modifier.testTag("investment-metric-$key").animateContentSize(androidx.compose.animation.core.tween(com.inofarm.jogja.core.design.FarmMotion.State))) {
        val unit = m.getString("unit")
        val value = when {
            !m.isNull("value") -> investmentValue(m.getString("value"), unit, m.getInt("display_scale"))
            m.getString("status") == "not_recovered" -> "Belum kembali dalam periode skenario"
            else -> "Belum dapat dihitung"
        }
        if (!m.isNull("value") && unit == "IDR") FarmAmount(value, MaterialTheme.typography.headlineSmall)
        else Text(value, style = if (m.isNull("value")) MaterialTheme.typography.titleMedium
            else MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"))
        if(m.getString("status")=="provisional") Text("Hasil sementara karena data belum lengkap.")
        val reasons=m.getJSONArray("reasons");repeat(reasons.length()) {Text(reasons.getString(it))}
        TextButton(onClick={expanded=!expanded},modifier=Modifier.testTag("investment-detail-$key")) {Text(if(expanded) "Tutup perhitungan" else "Rumus dan asumsi")}
        if (expanded) {
            FarmFact("Rumus", m.getString("formula"))
            val input = m.getJSONObject("inputs")
            FarmSection("Isian dan arus kas") {
                FarmFact("Investasi awal (Rp)", nullable(input, "initial_outlay"))
                val flows = input.getJSONArray("annual_cash_flows")
                repeat(flows.length()) { year ->
                    FarmFact("Kas neto tahun ${year + 1} (Rp)", if (flows.isNull(year)) "Belum diketahui" else flows.getString(year))
                }
                FarmFact("Diskonto", if (input.isNull("discount_rate")) "Belum diketahui" else InvestmentInputs.percentFromRate(input.getString("discount_rate")) + "%")
                FarmFact("Cara hitung pengembalian", when (nullable(input, "payback_convention")) { "interpolation" -> "Interpolasi bagian tahun"; "end_of_year" -> "Akhir tahun penerimaan"; else -> "Belum dipilih" })
                val assumptions = m.getJSONArray("assumptions")
                repeat(assumptions.length()) { Text(assumptions.getString(it)) }
            }
            val detail = m.getJSONObject("calculation_detail")
            val fraction = m.optJSONObject("exact_fraction")
            if (detail.length() > 0 || fraction != null) FarmSection("Rincian teknis") {
                detail.keys().forEach { name -> Text("$name: ${detail.get(name)}", style = MaterialTheme.typography.bodySmall) }
                fraction?.let { FarmFact("Pecahan sebelum pembulatan", "${it.getString("numerator")} / ${it.getString("denominator")}") }
            }
        }
    }
}
@Composable private fun SourceCard(source:JSONObject) {
    val d=source.getJSONObject("data");val year=source.getInt("year")
    OutlinedCard(Modifier.fillMaxWidth()) {Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {Text(if(year==0) "Investasi awal · tahun 0" else "Kas neto tahun $year",style=MaterialTheme.typography.titleMedium);Text("${nullable(d,"amount")} rupiah · ${sourceLabel(d.optString("source_kind"))}");Text(if(year==0) "Tanggal ${d.getString("at_date")}" else "${d.getString("period_start")} sampai ${d.getString("period_end")} · kas akhir periode");Text("Referensi: ${d.getString("source_reference")}\nDasar: ${d.getString("basis")}");Text("Perubahan ke-${source.getInt("version")}",style=MaterialTheme.typography.bodySmall)}}
}
@Composable private fun AuditCard(event:JSONObject) {
    var expanded by remember(event.getLong("id")) {mutableStateOf(false)}
    OutlinedCard(Modifier.fillMaxWidth().animateContentSize(androidx.compose.animation.core.tween(com.inofarm.jogja.core.design.FarmMotion.State))) {Column(Modifier.padding(14.dp)) {Text("Versi ${event.getInt("version")} · ${event.getString("actor_name")}");Text(timeLabel(event.getString("server_at")));Text("${event.getString("action")} · ${nullable(event,"reason")}");TextButton(onClick={expanded=!expanded}) {Text("Lihat perubahan")};if(expanded) Text(event.getJSONObject("changes").toString(2))}}
}
