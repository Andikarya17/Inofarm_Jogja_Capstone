package com.inofarm.jogja.feature.recovery

import com.inofarm.jogja.core.design.botanical
import com.inofarm.jogja.core.design.BotanicalDialog
import com.inofarm.jogja.core.design.BotanicalKv
import com.inofarm.jogja.core.design.KvRow
import androidx.compose.foundation.background
import com.inofarm.jogja.core.design.FarmSection
import com.inofarm.jogja.core.design.FarmFact
import com.inofarm.jogja.core.design.FarmSpace
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.inofarm.jogja.core.database.QueuedOperation
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.auth.userMessage
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.util.UUID

data class RecoveryActions(val backups:()->Unit,val review:(QueuedOperation)->Unit,val canReview:(QueuedOperation)->Boolean)
val LocalRecoveryActions=staticCompositionLocalOf<RecoveryActions?> {null}
data class RecoveryState(val active:Boolean=false,/** Backups made while the page is open. */ val created:Int=0,/** Result of Cek cadangan by backup id, with the moment it was asked. */ val checks:Map<String,Pair<String,java.time.Instant>> = emptyMap(),val busy:Boolean=false,val policy:JSONObject?=null,val rows:List<JSONObject> = emptyList(),val cursor:String?=null,val restores:List<JSONObject> = emptyList(),val restoreCursor:String?=null,val operation:QueuedOperation?=null,val review:JSONObject?=null,val message:String?=null)
class RecoveryViewModel(private val repository:RecoveryRepository):ViewModel() {
    private val mutable=MutableStateFlow(RecoveryState());val state=mutable.asStateFlow();private var job:Job?=null
    fun close() {job?.cancel();mutable.value=RecoveryState()}
    private fun work(block:suspend ()->Unit) {if(state.value.busy)return;val session=repository.vault.current ?: return;val ticket=repository.vault.generation;mutable.value=state.value.copy(busy=true,message=null);job=viewModelScope.launch {try {block()} catch(c:CancellationException){throw c} catch(e:Exception){if(repository.vault.matches(ticket,session.scope)) mutable.value=state.value.copy(message=userMessage(e))} finally {if(repository.vault.matches(ticket,session.scope)) mutable.value=state.value.copy(busy=false)}}}
    fun open() {mutable.value=RecoveryState(active=true);work {val policy=repository.policy();mutable.value=state.value.copy(policy=policy);if(policy.getBoolean("available")) {load(false);loadRestores(false)}}}
    private suspend fun load(more:Boolean) {val response=repository.list(if(more) state.value.cursor else null);val array=response.getJSONArray("data");val rows=(0 until array.length()).map(array::getJSONObject);mutable.value=state.value.copy(rows=(if(more) state.value.rows+rows else rows).distinctBy {it.getString("id")},cursor=response.optString("next_cursor").takeIf {it.isNotBlank() && it!="null"})}
    fun refresh(more:Boolean=false)=work {load(more)}
    private suspend fun loadRestores(more:Boolean) {val response=repository.restores(if(more) state.value.restoreCursor else null);val rows=response.getJSONArray("data");mutable.value=state.value.copy(restores=(if(more) state.value.restores else emptyList())+(0 until rows.length()).map(rows::getJSONObject),restoreCursor=response.optString("next_cursor").takeIf {it.isNotBlank() && it!="null"})}
    fun moreRestores()=work {loadRestores(true)}
    fun create(id:String,reason:String)=work {val result=repository.create(id,reason);load(false);mutable.value=state.value.copy(created=state.value.created+1,message=if(result.getString("state")=="completed") "Cadangan dibuat." else "Permintaan cadangan tercatat. Cek lagi sebentar lagi.")}
    fun validate(row:JSONObject)=work {val result=repository.validate(row);mutable.value=state.value.copy(checks=state.value.checks+(row.getString("id") to (result.getString("message") to java.time.Instant.now())))}
    fun review(op:QueuedOperation) {mutable.value=RecoveryState(active=true,operation=op);work {mutable.value=state.value.copy(review=repository.inspect(op))}}
    fun acknowledge(changed:()->Unit)=work {val op=state.value.operation!!;repository.acknowledge(op,state.value.review!!);mutable.value=state.value.copy(review=null,message="Selesai dicek. Catatan tidak dikirim ulang.");changed()}
}

@Composable fun RecoveryHost(session:FinanceSession,repository:RecoveryRepository,onChanged:()->Unit,content: @Composable () -> Unit) {
    val vm:RecoveryViewModel=viewModel(key="finance-recovery",factory=remember(repository){object:ViewModelProvider.Factory {@Suppress("UNCHECKED_CAST") override fun <T:ViewModel> create(modelClass:Class<T>):T=RecoveryViewModel(repository) as T}})
    val state by vm.state.collectAsStateWithLifecycle();var reason by rememberSaveable(session.scope.key){mutableStateOf("")};var requestId by rememberSaveable(session.scope.key){mutableStateOf(UUID.randomUUID().toString())};var confirm by remember {mutableStateOf(false)}
    DisposableEffect(session.scope.key){onDispose {vm.close()}}
    CompositionLocalProvider(LocalRecoveryActions provides RecoveryActions(vm::open,vm::review,repository::canReview)){content()}
    BackHandler(state.active){vm.close()}
    if(state.active && state.operation!=null) AlertDialog(onDismissRequest=vm::close,containerColor=MaterialTheme.colorScheme.surface,
        title={Text("Cek setelah pemulihan")},text={LazyColumn(Modifier.fillMaxWidth().heightIn(max=520.dp),verticalArrangement=Arrangement.spacedBy(FarmSpace.Medium)) {
        if(state.busy)item {Text("Memeriksa…"); LinearProgressIndicator(Modifier.fillMaxWidth())}
        state.message?.let {item {Text(it,Modifier.testTag("recovery-message"))}}
        if(state.operation!=null) {
            item {Text("Pengecekan ini tidak mengirim ulang catatan.")}
            state.review?.let {review->item {FarmSection("Hasil cek") {
                Text(review.getString("message"))
                FarmFact("Kode catatan", state.operation!!.id)
                FarmFact("Kode pemulihan data", review.getString("sync_epoch"))
            }}
                if(review.getString("state")=="receipt_found")item {Button(onClick={vm.acknowledge(onChanged)},enabled=!state.busy,modifier=Modifier.testTag("recovery-ack")){Text("Tandai sudah dicek")}}
            }
        }
    }},confirmButton={TextButton(onClick=vm::close){Text("Tutup")}})
    if(state.active && state.operation==null) com.inofarm.jogja.core.design.FarmFullScreenDialog(onDismissRequest={}) {
        BackHandler {vm.close()}
        var tried by rememberSaveable(session.scope.key){mutableStateOf(false)}
        val view=remember(state) {BackupView.of(state)}
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(botanical.background).safeDrawingPadding().imePadding()) {
            BackupPage(view,reason,"Isi alasan cadangan.".takeIf {tried && reason.isBlank()},state.busy,state.message,vm::close,{reason=it;tried=false},{if(reason.isBlank()) tried=true else confirm=true},
                {id->state.rows.find {it.getString("id")==id}?.let(vm::validate)},vm::open,if(state.cursor==null) null else ({vm.refresh(true)}),if(state.restoreCursor==null) null else vm::moreRestores)
        }
        // A finished request gets a new id, so the next backup is not taken for a repeat of this one.
        LaunchedEffect(state.created) {if(state.created>0) {requestId=UUID.randomUUID().toString();reason=""}}
        if(confirm) BotanicalDialog("Buat cadangan?","Cadangan berisi seluruh data dan lampiran. Catatan yang belum terkirim tidak ikut.","Buat cadangan","Ubah",{confirm=false;vm.create(requestId,reason.trim())},{confirm=false},"recovery-confirm","recovery-confirm-create",
            icon=com.inofarm.jogja.core.design.BotanicalIcon.Box,bg=botanical.sky,ink=botanical.onSky,danger=false) {BotanicalKv(listOf(KvRow("Alasan",reason.trim())))}
    }
}

@Composable fun RecoveryBackupButton(onOpen: () -> Unit = {}) {
    val actions = LocalRecoveryActions.current ?: return
    com.inofarm.jogja.core.design.FarmActionRow(
        label = "Cadangan data",
        detail = "Buat dan cek cadangan",
        icon = com.inofarm.jogja.core.design.FarmIcon.Backup,
        onClick = { onOpen(); actions.backups() },
        modifier = Modifier.testTag("recovery-open")
    )
}
