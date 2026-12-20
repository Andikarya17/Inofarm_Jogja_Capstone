package com.inofarm.jogja.feature.reports

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import com.inofarm.jogja.core.design.farmShadow
import com.inofarm.jogja.core.design.farmCardEdge
import com.inofarm.jogja.core.design.farmCardShadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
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
    val listing=draft==null && selected==null
    val inBar=rememberShellBar(when {draft!=null -> "Evaluasi baru";selected!=null -> "Laporan evaluasi";else -> "Evaluasi musim"},
        if(listing) "Laporan terbit tidak bisa diubah" else null,
        if(draft!=null) "Batal" else if(returnToQueue) "Kembali ke belum terkirim" else "Kembali","report-back") {if(!state.busy) vm.back(returnToQueue)}
    // Mockup Evaluasi: the list keeps "Buat evaluasi musim" in a bar at the bottom.
    var askedGreenhouse by remember {mutableStateOf(false)}
    Column(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("report-list"),verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(vertical=16.dp)) {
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
        else if(state.busy) {item {com.inofarm.jogja.core.design.FarmSkeleton("Memproses evaluasi musim…",tag="report-busy") {com.inofarm.jogja.core.design.SkeletonBlock(56.dp);com.inofarm.jogja.core.design.SkeletonRows(3,88.dp);com.inofarm.jogja.core.design.SkeletonBlock(48.dp,shape=FarmShape.Control)}}}
        else if(draft!=null) {
            item {Text(context.greenhouses.find {it.optString("id")==draft.greenhouseId}?.optString("name") ?: "Greenhouse tersimpan")}
            item {Choice("Musim laporan",draft.seasonId,context.seasons.filter {it.optString("greenhouse_id")==draft.greenhouseId},"report-season") {value->vm.edit {it.copy(seasonId=value)}}}
            item {Coverage("Biaya dan alokasi",draft.costs,"report-costs") {value->vm.edit {it.copy(costs=value)}}}
            item {Coverage("Penjualan lunas",draft.sales,"report-sales") {value->vm.edit {it.copy(sales=value)}}}
            item {Choice("Status laporan",draft.requestedState,listOf(option("provisional","Sementara"),option("reviewed_final","Akhir")),"report-state") {value->vm.edit {it.copy(requestedState=value)}}}
            item {FinanceField("Catatan di HP lain yang belum tersimpan",draft.pending,{value->vm.edit {it.copy(pending=value)}},"report-pending",state.errors["pending"],KeyboardType.Number,hint="Isi jumlahnya. Isi 0 bila tidak ada, kosongkan bila belum tahu.")}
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
            item {
                // Mockup: the two filters side by side.
                Row(horizontalArrangement=Arrangement.spacedBy(FarmSpace.Small)) {
                    Box(Modifier.weight(1f)) {Choice("Greenhouse laporan",state.greenhouse,listOf(option("","Semua greenhouse"))+context.greenhouses,"report-gh",compact=true) {vm.filter(it,"")}}
                    Box(Modifier.weight(1f)) {Choice("Musim",state.season,listOf(option("","Semua musim"))+context.seasons.filter {state.greenhouse.isBlank() || it.optString("greenhouse_id")==state.greenhouse},"report-filter-season",compact=true) {vm.filter(state.greenhouse,it)}}
                }
            }
            // The newest published report leads as the hero, with its downloads (mockup Evaluasi).
            state.records.firstOrNull {it.syncState==SyncState.ACCEPTED && it.serverBody!=null}?.let {latest ->
                runCatching {latest.serverBody!!.getJSONObject("metrics")}.getOrNull()?.let {metrics -> item("report-latest") {LatestReport(latest,metrics,context)}}
            }
            // Mockup `.sl`: a small muted section label.
            if(state.records.isNotEmpty()) item {Text("Laporan tersimpan",Modifier.padding(start=4.dp,top=4.dp).semantics {heading()},
                style=MaterialTheme.typography.labelLarge.copy(fontSize=13.sp),fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.onSurfaceVariant)}
            if(state.records.isEmpty()) item {com.inofarm.jogja.core.design.FarmEmptyState(com.inofarm.jogja.core.design.FarmIcon.Report,"Belum ada laporan evaluasi",
                "Pilih greenhouse, lalu Buat evaluasi musim. Laporan yang diterbitkan muncul di sini.")}
            else item("report-rows") {
                Surface(Modifier.fillMaxWidth().farmCardShadow(),shape=FarmShape.Card,color=MaterialTheme.colorScheme.surface,border=farmCardEdge()) {
                    Column {
                        state.records.forEachIndexed {index,row ->
                            if(index>0) HorizontalDivider(color=MaterialTheme.colorScheme.surfaceVariant)
                            ReportRow(row,context) {vm.select(row.id)}
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant,androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).padding(horizontal=14.dp,vertical=12.dp),
                    horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(18.dp)) {com.inofarm.jogja.core.design.FarmControlIcon(com.inofarm.jogja.core.design.FarmIcon.AlertTriangle,null)}
                    Text("Laporan akhir hanya bisa terbit bila semua baris Biaya Tetap (Fix Cost) terisi dan tidak ada catatan belum terkirim.",
                        style=MaterialTheme.typography.bodyMedium.copy(fontSize=13.sp,lineHeight=19.sp))
                }
            }
            if(state.more) item {OutlinedButton(onClick={vm.reload(true)},modifier=Modifier.testTag("report-more")) {Text("Riwayat berikutnya")}}
        }
        if(!state.accessDenied && !state.busy) state.sources?.let {page ->
            item {Text("Sumber data",style=MaterialTheme.typography.titleLarge);Text("${page.rows.length()} dari ${page.body.getInt("source_count")} sumber · ${if(page.cached) "salinan di perangkat" else "data terbaru"}");Text("Diperbarui: ${timeLabel(Instant.ofEpochMilli(page.body.getLong("fetched_at")).toString())}",style=MaterialTheme.typography.bodySmall)}
            items((0 until page.rows.length()).toList(),key={"source-$it"}) {SourceCard(page.rows.getJSONObject(it))}
            if(page.cursor!=null) item {OutlinedButton(onClick=vm::sources,modifier=Modifier.fillMaxWidth().testTag("report-more-sources")) {Text("Sumber berikutnya")}}
        }
    }
    if(listing && !state.accessDenied && !state.busy) {
        val chosen=context.greenhouses.any {it.optString("id")==state.greenhouse}
        // The main action keeps its colour; without a greenhouse it says what is missing instead of greying out.
        // Same bar as the forms (mockup `.bar`): full width past the page gutter, a soft upward shadow; dark keeps a rule.
        val dark=com.inofarm.jogja.core.design.LocalFarmTheme.current.dark
        Surface(Modifier.fullBleed(FarmSpace.Page).then(if(dark) Modifier else Modifier.farmShadow(androidx.compose.ui.graphics.RectangleShape,
            listOf(com.inofarm.jogja.core.design.FarmShadowLayer((-6).dp,18.dp,0.08f)),MaterialTheme.colorScheme.surface)),
            color=MaterialTheme.colorScheme.surface) {
            if(dark) HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.padding(start=16.dp,end=16.dp,top=12.dp,bottom=18.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                if(!chosen) Text("Pilih satu greenhouse laporan dulu untuk membuat evaluasi.",style=MaterialTheme.typography.bodySmall,
                    color=if(askedGreenhouse) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick={if(chosen) vm.new() else askedGreenhouse=true},shape=androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                    modifier=Modifier.fillMaxWidth().heightIn(min=52.dp).testTag("report-new")) {
                    Box(Modifier.size(18.dp)) {com.inofarm.jogja.core.design.FarmControlIcon(com.inofarm.jogja.core.design.FarmIcon.Add,null)}
                    Spacer(Modifier.width(8.dp));Text("Buat evaluasi musim",fontWeight=FontWeight.Bold)
                }
            }
        }
    }
    }
}

/** Mockup Evaluasi hero: the newest published report with FC, VC, TC and paid sales, and its PDF / CSV downloads. */
@Composable private fun LatestReport(row:com.inofarm.jogja.core.database.LocalRecord,metrics:JSONObject,context:CultivationUiState) {
    val body=row.serverBody ?: return
    val scope=body.optJSONObject("scope")
    val season=scope?.optJSONObject("season")
    val title=listOfNotNull(scope?.optJSONObject("greenhouse")?.optString("name")?.takeIf {it.isNotBlank()},season?.optString("name")?.takeIf {it.isNotBlank()}).joinToString(" · ")
        .ifBlank {"Laporan terakhir"}
    val final=body.optString("report_state")=="reviewed_final"
    com.inofarm.jogja.core.design.FarmHeroCard(Modifier.testTag("report-latest"),motif=false) {
        val muted=MaterialTheme.colorScheme.onSurfaceVariant
        Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                Text(title,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium.copy(fontSize=13.sp),color=muted)
                Text(if(final) "Terbit · akhir" else "Terbit · sementara",Modifier.background(com.inofarm.jogja.core.design.FarmColors.Sage.copy(alpha=0.16f),
                    androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).padding(horizontal=10.dp,vertical=4.dp),
                    style=MaterialTheme.typography.labelMedium,fontWeight=FontWeight.Bold,color=com.inofarm.jogja.core.design.FarmColors.Sage)
            }
            val start=season?.takeUnless {it.isNull("start_date")}?.let {com.inofarm.jogja.feature.dayText(it.getString("start_date"))}
            val end=season?.takeUnless {it.isNull("end_date")}?.let {com.inofarm.jogja.feature.dayText(it.getString("end_date"))} ?: "sekarang"
            Text(listOfNotNull(start?.let {"$it sampai $end"},"dasar: Biaya Tetap (Fix Cost)".takeIf {body.optString("formula_version")==SeasonReportContract.VERSION}).joinToString(" · "),
                style=MaterialTheme.typography.bodySmall.copy(fontSize=12.5.sp),color=muted)
        }
        val cells=listOf("FC","VC","TC","TR")
        cells.chunked(2).forEach {pair ->
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                pair.forEach {key ->
                    val metric=metrics.optJSONObject(key)
                    val value=if(metric==null || metric.isNull("value")) "Belum dapat dihitung"
                        else reportValue(metric.getString("value"),metric.getString("unit"),metric.getInt("display_scale"))
                    Column(Modifier.weight(1f).testTag("report-latest-$key")) {
                        Text(SeasonReportContract.labels.getValue(key),style=MaterialTheme.typography.bodySmall.copy(fontSize=12.5.sp),color=muted)
                        Text(value,style=MaterialTheme.typography.titleMedium.copy(fontSize=17.sp,fontFeatureSettings="tnum"),fontWeight=FontWeight.Bold,
                            color=if(key=="TR") MaterialTheme.colorScheme.secondary else androidx.compose.ui.graphics.Color.Unspecified)
                    }
                }
            }
        }
        com.inofarm.jogja.feature.exports.LocalReportExport.current?.let {download ->
            Row(Modifier.padding(top=4.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                listOf("pdf" to "PDF","csv" to "CSV").forEach {(format,label) ->
                    val primary=format=="pdf"
                    Button({download(row,format)},Modifier.weight(1f).heightIn(min=44.dp).testTag("report-latest-$format"),
                        shape=androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                        colors=ButtonDefaults.buttonColors(containerColor=if(primary) com.inofarm.jogja.core.design.FarmColors.Sage else com.inofarm.jogja.core.design.FarmColors.Sage.copy(alpha=0.14f),
                            contentColor=if(primary) com.inofarm.jogja.core.design.FarmColors.Ink else com.inofarm.jogja.core.design.FarmColors.Sage)) {
                        Box(Modifier.size(18.dp)) {com.inofarm.jogja.core.design.FarmControlIcon(com.inofarm.jogja.core.design.FarmIcon.Download,null)}
                        Spacer(Modifier.width(8.dp));Text(label,fontWeight=FontWeight.Bold)
                    }
                }
            }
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
    // Mockup Evaluasi: a plain row inside the shared card; the status chip sits at the end.
    Column(Modifier.fillMaxWidth().testTag("report-record-${row.id}").clickable(role=androidx.compose.ui.semantics.Role.Button,onClick=onOpen)
        .padding(horizontal=16.dp,vertical=13.dp),verticalArrangement=Arrangement.spacedBy(FarmSpace.Small)) {
        Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            com.inofarm.jogja.core.design.FarmIconTile(com.inofarm.jogja.core.design.FarmIcon.Report)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                Text(listOfNotNull(greenhouse,season).joinToString(" · "),style=MaterialTheme.typography.titleSmall.copy(fontSize=15.sp),fontWeight=FontWeight.Bold)
                Text(listOfNotNull(published?.let {"Terbit $it"},if(final) "akhir" else "sementara").joinToString(" · "),
                    style=MaterialTheme.typography.bodySmall.copy(fontSize=12.5.sp),color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val (label,tone)=when {
                row.syncState==SyncState.ACCEPTED -> (if(final) "Akhir" else "Sementara") to (if(final) com.inofarm.jogja.core.design.FarmTone.Good else com.inofarm.jogja.core.design.FarmTone.Amber)
                row.syncState.needsReview -> row.syncState.label() to com.inofarm.jogja.core.design.FarmTone.Error
                else -> row.syncState.label() to com.inofarm.jogja.core.design.FarmTone.Amber
            }
            com.inofarm.jogja.core.design.FarmStatusChip(label,tone=tone)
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
        val basis = if (data.optString("formula_version") == SeasonReportContract.VERSION) "Biaya Tetap (Fix Cost) musim" else "biaya yang dibayar"
        FarmFact("Dihitung dari", "${data.getInt("source_count")} catatan · $basis")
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
