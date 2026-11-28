package com.inofarm.jogja.feature.reports

import androidx.compose.animation.animateContentSize
import com.inofarm.jogja.core.design.FarmAmount
import com.inofarm.jogja.core.design.FarmDraftStatus
import com.inofarm.jogja.core.design.FarmFact
import com.inofarm.jogja.core.design.FarmPageTitle
import com.inofarm.jogja.core.design.FarmPanel
import com.inofarm.jogja.core.design.FarmResultRow
import com.inofarm.jogja.core.design.FarmSectionHeading
import com.inofarm.jogja.core.design.FarmSpace
import com.inofarm.jogja.core.design.FarmShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.SeasonReportContract
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.feature.*
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.expenses.moneyLabel
import org.json.JSONObject
import java.time.Instant
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

data class SeasonReportWorkspace(val state:SeasonReportState,val vm:SeasonReportViewModel)

@Composable fun SeasonReportScreen(workspace:SeasonReportWorkspace,context:CultivationUiState,returnToQueue:Boolean=false) {
    val state=workspace.state;val vm=workspace.vm;val draft=state.draft;val selected=state.selected
    val accepted=selected?.serverVersion!=null
    val data=runCatching {draft?.preview() ?: if(accepted) selected?.serverBody ?: selected?.body else selected?.body?.optJSONObject("_local_form")?.optJSONObject("preview")}.getOrNull()
    if(state.confirmDiscard) com.inofarm.jogja.feature.FarmDiscardDialog(onDiscard=vm::discard,onKeep=vm::keepEditing)
    // The shell bar names the page and carries the back arrow (UI audit 28 Nov 2026, U1); it keeps the old tag.
    val inBar=rememberShellBar(when {draft!=null -> "Evaluasi baru";selected!=null -> "Laporan evaluasi";else -> "Evaluasi musim"},null,
        if(draft!=null) "Batal" else if(returnToQueue) "Kembali ke belum terkirim" else "Kembali","report-back") {if(!state.busy) vm.back(returnToQueue)}
    LazyColumn(Modifier.fillMaxSize().testTag("report-list"),verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(vertical=16.dp)) {
        item {
            if(!inBar) {
                FarmPageTitle("Evaluasi musim")
                TextButton(onClick = {vm.back(returnToQueue)}, enabled = !state.busy, modifier = Modifier.heightIn(min=48.dp).testTag("report-back")) {
                    Text(if (draft != null) "Batal" else if(returnToQueue) "Kembali ke belum terkirim" else "Kembali")
                }
            }
            // Step 2 is the server's computed summary of the evaluation; only after it can the report be saved.
            if (draft != null && !state.busy) com.inofarm.jogja.feature.FarmEntrySteps(if (data != null) 2 else 1)
        }
        state.message?.let {message -> item {Notice(message,true)}}
        if(state.accessDenied) {item {Notice("Akses akun berubah. Perbarui atau masuk ulang. Data di perangkat tidak dihapus.",true)}}
        else if(state.busy) {item {com.inofarm.jogja.core.design.FarmBusyReveal {CircularProgressIndicator();Text("Sedang memproses…")}}}
        else if(draft!=null) {
            item {Text(context.greenhouses.find {it.optString("id")==draft.greenhouseId}?.optString("name") ?: "Greenhouse tersimpan")}
            item {Choice("Musim laporan",draft.seasonId,context.seasons.filter {it.optString("greenhouse_id")==draft.greenhouseId},"report-season") {value->vm.edit {it.copy(seasonId=value)}}}
            item {Coverage("Biaya dan alokasi",draft.costs,"report-costs") {value->vm.edit {it.copy(costs=value)}}}
            item {Coverage("Penjualan lunas",draft.sales,"report-sales") {value->vm.edit {it.copy(sales=value)}}}
            item {Choice("Status laporan",draft.requestedState,listOf(option("provisional","Sementara"),option("reviewed_final","Akhir")),"report-state") {value->vm.edit {it.copy(requestedState=value)}}}
            item {FinanceField("Jumlah catatan belum terkirim",draft.pending,{value->vm.edit {it.copy(pending=value)}},"report-pending",state.errors["pending"],KeyboardType.Number,hint="Kosongkan jika belum tahu. Isi 0 jika semua sudah terkirim.")}
            item {FinanceField("Catatan pengelola",draft.note,{value->vm.edit {it.copy(note=value)}},"report-note",state.errors["note"],singleLine=false)}
            item {Notice("Pilih Sudah lengkap hanya jika semua biaya dan penjualan sudah tercatat, termasuk dari perangkat lain.")}
            state.errors.values.distinct().forEach {message->item {Notice(message,true)}}
            item {Button(onClick=vm::preview,shape=FarmShape.Control,modifier=Modifier.fillMaxWidth().testTag("report-preview")) {Text(if(data==null) "Lihat ringkasan" else "Hitung ulang ringkasan")}}
            if(data!=null) {
                item {FarmPageTitle("Ringkasan evaluasi");Notice("Belum menjadi laporan terbit. Periksa sekali lagi, lalu Simpan.");draft.previewFetchedAt?.let {Text("Dihitung pada: ${timeLabel(Instant.ofEpochMilli(it).toString())}")}}
                item {ReportHeader(data,false)}
                seasonIndicators(data.getJSONObject("metrics"))
                item {ReportAssumptions(data)}
                item {OutlinedButton(onClick=vm::sources,modifier=Modifier.fillMaxWidth().testTag("report-sources")) {Text("Lihat sumber data")}}
                item {Button(onClick=vm::queue,shape=FarmShape.Control,modifier=Modifier.fillMaxWidth().testTag("report-queue")) {Text("Simpan")}}
            }
            item {OutlinedButton(onClick={vm.back(returnToQueue)},shape=FarmShape.Control,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("report-cancel")) {Text("Batal")}}
        } else if(selected!=null) {
            item {Notice(if(accepted) {if(state.fresh) "Laporan sudah dicocokkan dengan data terbaru." else "Menampilkan salinan di perangkat. Belum bisa dicocokkan dengan data terbaru."} else "Laporan ini belum terkirim. Yang tampil hanya tampilan awal.",!accepted)}
            selected.error?.let {error ->item {ErrorReasons(error)}}
            if(data!=null) {
                item {ReportHeader(data,accepted)}
                seasonIndicators(data.getJSONObject("metrics"))
                item {ReportAssumptions(data)}
                if(accepted) {
                    item {OutlinedButton(onClick=vm::sources,modifier=Modifier.fillMaxWidth().testTag("report-sources")) {Text("Lihat sumber data")}}
                    item {OutlinedButton(onClick={vm.new(selected.greenhouseId,data.getString("season_id"))},modifier=Modifier.fillMaxWidth().testTag("report-evaluate-again")) {Text("Buat evaluasi baru")}}
                }
            } else item {Notice("Laporan belum bisa ditampilkan. Catatan Anda tetap tersimpan.")}
            if(accepted) item {com.inofarm.jogja.feature.exports.ReportExportActions(selected)}
        } else {
            item {Choice("Greenhouse laporan",state.greenhouse,listOf(option("","Semua greenhouse"))+context.greenhouses,"report-gh") {vm.filter(it,"")}}
            item {Choice("Musim",state.season,listOf(option("","Semua musim"))+context.seasons.filter {state.greenhouse.isBlank() || it.optString("greenhouse_id")==state.greenhouse},"report-filter-season") {vm.filter(state.greenhouse,it)}}
            item {
                // The main action keeps its colour; without a greenhouse it says what is missing instead of greying out.
                val chosen=context.greenhouses.any {it.optString("id")==state.greenhouse}
                var asked by remember {mutableStateOf(false)}
                Button(onClick={if(chosen) vm.new() else asked=true},shape=FarmShape.Control,modifier=Modifier.fillMaxWidth().heightIn(min=FarmSpace.Touch).testTag("report-new")) {Text("Buat evaluasi musim")}
                if(!chosen) Text("Pilih satu greenhouse laporan dulu untuk membuat evaluasi.",Modifier.padding(top=FarmSpace.Tiny),style=MaterialTheme.typography.bodySmall,
                    color=if(asked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if(state.records.isNotEmpty()) item {com.inofarm.jogja.core.design.FarmSectionHeading("Laporan tersimpan",Modifier.padding(top=FarmSpace.Small))}
            if(state.records.isEmpty()) item {com.inofarm.jogja.core.design.FarmEmptyState(com.inofarm.jogja.core.design.FarmIcon.Report,"Belum ada laporan evaluasi",
                "Pilih greenhouse, lalu Buat evaluasi musim. Laporan yang diterbitkan muncul di sini.")}
            items(state.records,key={it.id}) {row -> ReportRow(row,context) {vm.select(row.id)}}
            if(state.more) item {OutlinedButton(onClick={vm.reload(true)},modifier=Modifier.testTag("report-more")) {Text("Riwayat berikutnya")}}
        }
        if(!state.accessDenied && !state.busy) state.sources?.let {page ->
            item {Text("Sumber data",style=MaterialTheme.typography.titleLarge);Text("${page.rows.length()} dari ${page.body.getInt("source_count")} sumber · ${if(page.cached) "salinan di perangkat" else "data terbaru"}");Text("Diperbarui: ${timeLabel(Instant.ofEpochMilli(page.body.getLong("fetched_at")).toString())}",style=MaterialTheme.typography.bodySmall)}
            items((0 until page.rows.length()).toList(),key={"source-$it"}) {SourceCard(page.rows.getJSONObject(it))}
            if(page.cursor!=null) item {OutlinedButton(onClick=vm::sources,modifier=Modifier.fillMaxWidth().testTag("report-more-sources")) {Text("Sumber berikutnya")}}
        }
    }
}

private fun option(id:String,name:String)=JSONObject().put("id",id).put("name",name)

/** One saved evaluation: season, greenhouse and date, with its status as a toned chip (UI audit 28 Nov 2026, U3). */
@Composable private fun ReportRow(row:com.inofarm.jogja.core.database.LocalRecord,context:CultivationUiState,onOpen:()->Unit) {
    val scope=row.serverBody?.optJSONObject("scope")
    val season=scope?.optJSONObject("season")?.optString("name")?.takeIf {it.isNotBlank()}
        ?: context.seasons.find {it.optString("id")==row.body.optString("season_id")}?.optString("name") ?: "Evaluasi tersimpan"
    val greenhouse=scope?.optJSONObject("greenhouse")?.optString("name")?.takeIf {it.isNotBlank()}
        ?: context.greenhouses.find {it.optString("id")==row.greenhouseId}?.optString("name")
    val published=row.serverBody?.optString("generated_at")?.takeIf {it.isNotBlank()}?.let {timeLabel(it)}
    val final=(row.serverBody ?: row.body).optString("report_state")=="reviewed_final"
    com.inofarm.jogja.core.design.FarmPanel(Modifier.testTag("report-record-${row.id}").clip(com.inofarm.jogja.core.design.FarmShape.Card)
        .clickable(role=androidx.compose.ui.semantics.Role.Button,onClick=onOpen)) {
        Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(FarmSpace.Medium)) {
            com.inofarm.jogja.core.design.FarmIconTile(com.inofarm.jogja.core.design.FarmIcon.Report)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(FarmSpace.Tiny)) {
                Text(season,style=MaterialTheme.typography.titleMedium)
                Text(listOfNotNull(greenhouse,published).joinToString(" · "),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                val (label,tone)=when {
                    row.syncState==SyncState.ACCEPTED -> (if(final) "Terbit · akhir" else "Terbit · sementara") to com.inofarm.jogja.core.design.FarmTone.Good
                    row.syncState.needsReview -> row.syncState.label() to com.inofarm.jogja.core.design.FarmTone.Error
                    else -> row.syncState.label() to com.inofarm.jogja.core.design.FarmTone.Amber
                }
                com.inofarm.jogja.core.design.FarmStatusChip(label,tone=tone)
            }
            com.inofarm.jogja.core.design.FarmControlIcon(com.inofarm.jogja.core.design.FarmIcon.ChevronRight,null)
        }
        row.error?.let {ErrorReasons(it)}
    }
}
@Composable private fun Coverage(label:String,value:String,tag:String,onChange:(String)->Unit) {
    Choice("Kelengkapan $label",value,listOf(option("unknown","Belum diketahui"),option("partial","Belum lengkap"),option("complete","Sudah lengkap")),tag,onSelect=onChange)
}
@Composable private fun ReportHeader(data:JSONObject,accepted:Boolean) {
    val scope = data.getJSONObject("scope")
    val season = scope.getJSONObject("season")
    val coverage = data.getJSONObject("coverage")
    fun coverageLabel(value: String) = when (value) {
        "complete" -> "lengkap"
        "partial" -> "belum lengkap"
        else -> "belum diketahui"
    }
    FarmPanel(title = season.getString("name")) {
        Text(scope.getJSONObject("greenhouse").getString("name"), style = MaterialTheme.typography.bodyMedium)
        Text(if (data.getString("report_state") == "reviewed_final") "Akhir" else "Sementara",
            modifier = Modifier.testTag("report-status"), style = MaterialTheme.typography.labelLarge)
        val start = if (season.isNull("start_date")) "Awal belum tersedia" else com.inofarm.jogja.feature.dayText(season.getString("start_date"))
        val end = if (season.isNull("end_date")) "belum selesai" else com.inofarm.jogja.feature.dayText(season.getString("end_date"))
        FarmFact("Periode musim", "$start sampai $end")
        val basis = if (data.optString("formula_version") == SeasonReportContract.VERSION) "biaya standar musim" else "biaya yang dibayar"
        FarmFact("Dasar evaluasi", "${data.getInt("source_count")} sumber · $basis")
        Text("Biaya dan alokasi ${coverageLabel(coverage.getString("costs"))}. Penjualan ${coverageLabel(coverage.getString("sales"))}.")
        if (accepted) {
            Text("Diterbitkan ${timeLabel(data.getString("generated_at"))}", style = MaterialTheme.typography.bodySmall)
            Text("Oleh ${data.getString("recorded_by_name")}", style = MaterialTheme.typography.bodySmall)
        }
        FarmFact("Catatan", data.getString("review_note"))
    }
}
/** Costs, sales and kg only; ratio metrics stay in older snapshots and their PDF/CSV but are not shown here. */
private fun LazyListScope.seasonIndicators(metrics: JSONObject) {
    item("result-heading") { FarmSectionHeading("Biaya dan penjualan", Modifier.padding(top = FarmSpace.Medium)) }
    items(SeasonReportContract.labels.keys.toList(), key = { "result-$it" }) { key -> Indicator(key, metrics.getJSONObject(key)) }
}

@Composable private fun Indicator(key:String,metric:JSONObject) {
    var expanded by androidx.compose.runtime.saveable.rememberSaveable(key, metric.toString()) { mutableStateOf(false) }
    FarmResultRow(SeasonReportContract.labels.getValue(key), Modifier.testTag("report-metric-$key").animateContentSize(androidx.compose.animation.core.tween(com.inofarm.jogja.core.design.FarmMotion.State))) {
        val unit = metric.getString("unit")
        val value = if (metric.isNull("value")) "Belum dapat dihitung"
            else reportValue(metric.getString("value"), unit, metric.getInt("display_scale"))
        if (!metric.isNull("value") && unit in setOf("IDR", "IDR/kg")) FarmAmount(value, MaterialTheme.typography.headlineSmall)
        else Text(value, style = if (metric.isNull("value")) MaterialTheme.typography.titleMedium
            else MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"))
        if(metric.getString("status")=="provisional") Text("Hasil sementara karena data belum lengkap.",
            style = MaterialTheme.typography.bodyMedium)
        val reasons = metric.getJSONArray("reasons")
        repeat(reasons.length()) { Text(reasons.getString(it), style = MaterialTheme.typography.bodyMedium) }
        TextButton(onClick={expanded=!expanded}) {Text(if(expanded) "Tutup perhitungan" else "Rumus dan asumsi")}
        if(expanded) {
            FarmFact("Rumus", metric.getString("formula"))
            val inputs=metric.getJSONObject("inputs")
            inputs.keys().forEach { name ->
                FarmFact(inputLabel(name), if(inputs.isNull(name)) "Belum diketahui" else inputs.getString(name))
            }
            val assumptions=metric.getJSONArray("assumptions");repeat(assumptions.length()) {Text(assumptions.getString(it))}
            metric.optJSONObject("exact_fraction")?.let {Text("Pecahan sebelum pembulatan: ${it.getString("numerator")} / ${it.getString("denominator")}",style=MaterialTheme.typography.bodySmall)}
        }
    }
}
@Composable private fun ReportAssumptions(data:JSONObject) {Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
    Text("Asumsi",style=MaterialTheme.typography.titleMedium)
    val assumptions=data.getJSONArray("assumptions");repeat(assumptions.length()) {Text(assumptions.getString(it))}
    Text("Catatan belum terkirim: ${if(data.isNull("known_pending_count")) "belum diketahui" else data.getInt("known_pending_count").toString()}")
}}
@Composable private fun SourceCard(source:JSONObject) {
    val data=source.getJSONObject("data");var expanded by remember(source.getString("id")) {mutableStateOf(false)}
    val label=when(source.getString("kind")) {"asset"->"Aset";"expense"->"Pembayaran";"cost_allocation"->"Alokasi biaya";"depreciation_allocation"->"Alokasi penyusutan";else->"Penjualan"}
    OutlinedCard(Modifier.fillMaxWidth().animateContentSize(androidx.compose.animation.core.tween(com.inofarm.jogja.core.design.FarmMotion.State))) {Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Text("$label · versi ${source.getInt("version")}",style=MaterialTheme.typography.titleMedium);Text(source.getString("reason"))
        source.optJSONObject("contribution")?.let {values->values.keys().asSequence().filter {it in SeasonReportContract.labels}.forEach {key->Text("${SeasonReportContract.labels.getValue(key)}: ${reportValue(values.getString(key),if(key=="Q") "kg" else "IDR",if(key=="Q") 6 else 2)}")}}
        TextButton(onClick={expanded=!expanded}) {Text(if(expanded) "Tutup rincian" else "Lihat rincian")}
        if(expanded) {
            for(key in listOf("name","category_name","season_name","customer_name","recorded_by_name")) data.optString(key).takeUnless {it.isBlank() || it=="null"}?.let {Text(it)}
            for((key,labelText) in listOf("amount" to "Nominal", "cost" to "Harga perolehan", "residual" to "Nilai sisa", "total_amount" to "Total lunas")) if(data.has(key)) Text("$labelText: ${moneyLabel(data.getString(key))}")
            if(data.has("total_weight_kg")) Text("Terjual: ${reportValue(data.getString("total_weight_kg"),"kg",6)}")
            if(data.has("paid_at")) Text("Pembayaran: ${timeLabel(data.getString("paid_at"))}")
            if(data.has("cost_class")) Text("Kelompok biaya: ${if(data.getString("cost_class")=="FC") "biaya tetap" else "biaya variabel"}")
            if(data.has("usage_year")) Text("Tahun pemakaian ke-${data.getInt("usage_year")}: ${com.inofarm.jogja.core.design.FarmFormat.period(data.getString("period_start"),data.getString("period_end"))}")
            for(key in listOf("notes","allocation_basis","usage_basis")) data.optString(key).takeUnless {it.isBlank() || it=="null"}?.let {Text(it)}
            if(data.has("life_years")) Text("Umur manfaat: ${data.getInt("life_years")} tahun; mulai digunakan ${data.getString("in_service_date")}")
            if(data.has("year_budget")) Text("Anggaran penyusutan tahun pemakaian: ${moneyLabel(data.getString("year_budget"))}")
            data.optJSONArray("items")?.let {rows->repeat(rows.length()) {index->val line=rows.getJSONObject(index)
                Text("${line.getString("grade_name")}: ${reportValue(line.getString("quantity_kg"),"kg",6)} × ${reportValue(line.getString("price_per_kg"),"IDR/kg",6)}")
                Text("Sumber panen: ${line.getString("harvest_id")} · versi ${line.getInt("harvest_version")}",style=MaterialTheme.typography.bodySmall)
            }}
            Text("Referensi sumber: ${source.getString("id")}",style=MaterialTheme.typography.bodySmall)
        }
    }}
}

/** Formula inputs keep plain names; a metric outside the shown set keeps its wire key. */
private fun inputLabel(name:String)=SeasonReportContract.labels[name] ?: if(name=="P") "Harga rata-rata" else name

private fun reportValue(value:String,unit:String,scale:Int):String {
    val amount=BigDecimal(value)
    if(unit=="IDR") return moneyLabel(value)
    val formatter=if(unit=="IDR/kg") NumberFormat.getCurrencyInstance(Locale.forLanguageTag("id-ID")) else NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID"))
    // The screen reads like the finance tab (0,08 · 128,57 kg · Rp450.000/kg); the PDF and CSV keep the server's full scale.
    formatter.minimumFractionDigits=if(unit=="IDR/kg" && amount.stripTrailingZeros().scale()>0) 2 else 0
    formatter.maximumFractionDigits=minOf(scale,2)
    return formatter.format(amount)+when(unit) {"IDR/kg"->"/kg";"ratio"->"";else->" $unit"}
}
