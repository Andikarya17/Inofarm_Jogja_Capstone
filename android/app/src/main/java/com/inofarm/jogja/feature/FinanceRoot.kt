package com.inofarm.jogja.feature

import androidx.compose.foundation.relocation.bringIntoViewRequester

import androidx.activity.compose.BackHandler
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import com.inofarm.jogja.core.design.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.inofarm.jogja.feature.assets.*
import com.inofarm.jogja.feature.reports.*
import com.inofarm.jogja.feature.investments.*
import com.inofarm.jogja.FinanceRuntime
import com.inofarm.jogja.R
import com.inofarm.jogja.core.contracts.OperationalKind
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.cultivation.PlantAge
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.activities.ActivityUiState
import com.inofarm.jogja.feature.activities.ActivityViewModel
import com.inofarm.jogja.feature.activities.domain.CorrectionReference
import com.inofarm.jogja.feature.activities.domain.ObservationField
import com.inofarm.jogja.feature.activities.domain.workerTargetLine
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.activities.domain.ActivityType
import com.inofarm.jogja.feature.activities.domain.MaterialDraft
import com.inofarm.jogja.feature.admin.AdminHost
import com.inofarm.jogja.feature.admin.AdminResource
import com.inofarm.jogja.feature.auth.AuthViewModel
import com.inofarm.jogja.feature.auth.FinanceLogin
import com.inofarm.jogja.feature.auth.LastLoginEmail
import com.inofarm.jogja.feature.context.ContextViewModel
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.context.HomeContext
import com.inofarm.jogja.feature.context.HomeContextCard
import com.inofarm.jogja.feature.context.WorkerContextSheet
import com.inofarm.jogja.feature.context.recordingTarget
import com.inofarm.jogja.feature.context.RecordingTarget
import com.inofarm.jogja.feature.context.caption
import com.inofarm.jogja.feature.context.WorkerCorrectionsCard
import com.inofarm.jogja.feature.context.NutritionRunItem
import com.inofarm.jogja.feature.context.NutritionRunReview
import com.inofarm.jogja.feature.context.nutritionMainLabel
import com.inofarm.jogja.feature.context.nutritionRunTargets
import kotlinx.coroutines.flow.first
import com.inofarm.jogja.feature.context.WorkerGreenhouseHero
import com.inofarm.jogja.feature.context.WorkerGreenhouseList
import com.inofarm.jogja.feature.context.WorkerGroupChips
import com.inofarm.jogja.feature.context.WorkerHomeGreeting
import com.inofarm.jogja.feature.context.WorkerSummaryCard
import com.inofarm.jogja.feature.context.rememberWorkerHome
import com.inofarm.jogja.feature.context.workerAge
import com.inofarm.jogja.feature.context.WorkerCorrectionsScreen
import com.inofarm.jogja.feature.context.rememberWorkerCorrections
import com.inofarm.jogja.feature.context.WorkerEventTime
import com.inofarm.jogja.feature.context.WorkerDayAgenda
import com.inofarm.jogja.feature.context.greenhouseAvailability
import com.inofarm.jogja.feature.context.workerDefault
import com.inofarm.jogja.core.sync.ContextCheck
import com.inofarm.jogja.feature.history.*
import com.inofarm.jogja.feature.verification.ActivityVerificationRepository
import com.inofarm.jogja.feature.verification.ActivityVerificationScreen
import com.inofarm.jogja.feature.verification.ReviewKind
import com.inofarm.jogja.feature.harvest.*
import com.inofarm.jogja.feature.expenses.*
import com.inofarm.jogja.feature.attachments.*
import com.inofarm.jogja.feature.sales.*
import com.inofarm.jogja.feature.managerhome.*
import com.inofarm.jogja.feature.admin.InactiveAction
import org.json.JSONObject
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.delay

private fun <T:ViewModel> factory(create:()->T)=object:ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST") override fun <V:ViewModel> create(modelClass:Class<V>):V=create() as V
}
internal fun SyncState.label()=when(this) {
    SyncState.LOCAL -> "Tersimpan di perangkat";SyncState.QUEUED -> "Belum terkirim";SyncState.ACCEPTED -> "Terkirim"
    SyncState.CONFLICT -> "Data berubah di perangkat lain";SyncState.REJECTED -> "Perlu diperbaiki";SyncState.AUTH_REQUIRED -> "Perlu masuk lagi"
    SyncState.SCOPE_REVOKED -> "Perlu dicek";SyncState.EPOCH_REVIEW -> "Perlu dicek setelah data dipulihkan"
}
internal fun timeLabel(value:String)=runCatching { OffsetDateTime.parse(value).atZoneSameInstant(ActivityDraft.WIB).format(DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm 'WIB'",Locale.forLanguageTag("id-ID"))) }.getOrDefault(value)
internal fun LocalRecord.recorderId():String=body.optString("recorded_by").ifBlank {serverBody?.optString("recorded_by").orEmpty()}

@Composable fun FinanceRoot(runtime:FinanceRuntime) {
    val auth:AuthViewModel=viewModel(factory=remember(runtime){factory { AuthViewModel(runtime.auth) }})
    val context:ContextViewModel=viewModel(factory=remember(runtime){factory { ContextViewModel(runtime.context) }})
    val activities:ActivityViewModel=viewModel(factory=remember(runtime){factory { ActivityViewModel(runtime.activities) }})
    val history:HistoryViewModel=viewModel(factory=remember(runtime){factory { HistoryViewModel(runtime.history) }})
    val harvest:HarvestViewModel=viewModel(factory=remember(runtime){factory {HarvestViewModel(runtime.harvest)}})
    val harvestHistory:HistoryViewModel=viewModel(key="harvest-history",factory=remember(runtime){factory {HistoryViewModel(runtime.harvestHistory)}})
    val financial:FinancialEntryViewModel=viewModel(factory=remember(runtime){factory {FinancialEntryViewModel(runtime.financialEntry)}})
    val spend:com.inofarm.jogja.feature.expenses.SpendEntryViewModel=viewModel(factory=remember(runtime){factory {com.inofarm.jogja.feature.expenses.SpendEntryViewModel(runtime.spend)}})
    val spendState by spend.state.collectAsStateWithLifecycle()
    val vcBatch:com.inofarm.jogja.feature.expenses.VcBatchViewModel=viewModel(key="vc-batch",factory=remember(runtime){factory {com.inofarm.jogja.feature.expenses.VcBatchViewModel(runtime.spend)}})
    val vcBatchState by vcBatch.state.collectAsStateWithLifecycle()
    val buy:com.inofarm.jogja.feature.assets.AssetBuyViewModel=viewModel(factory=remember(runtime){factory {com.inofarm.jogja.feature.assets.AssetBuyViewModel(runtime.assets)}})
    val buyState by buy.state.collectAsStateWithLifecycle()
    val assetBatch:com.inofarm.jogja.feature.assets.AssetBatchViewModel=viewModel(key="asset-batch",factory=remember(runtime){factory {com.inofarm.jogja.feature.assets.AssetBatchViewModel(runtime.assets)}})
    val assetBatchState by assetBatch.state.collectAsStateWithLifecycle()
    val expenseHistory:HistoryViewModel=viewModel(key="expense-history",factory=remember(runtime){factory {HistoryViewModel(runtime.expenseHistory)}})
    val allocationHistory:HistoryViewModel=viewModel(key="allocation-history",factory=remember(runtime){factory {HistoryViewModel(runtime.allocationHistory)}})
    val attachments:AttachmentViewModel=viewModel(factory=remember(runtime){factory {AttachmentViewModel(runtime.attachments,runtime.viewer)}})
    val attachmentFiles by attachments.state.collectAsStateWithLifecycle()
    // Files shown inside a record's page are that page's business; the shell only sees the full attachment page.
    val attachmentState = if (attachmentFiles.inline) com.inofarm.jogja.feature.attachments.AttachmentUiState(changed = attachmentFiles.changed) else attachmentFiles
    val sales:SaleEntryViewModel=viewModel(factory=remember(runtime){factory {SaleEntryViewModel(runtime.sales)}})
    val saleHistory:HistoryViewModel=viewModel(key="sale-history",factory=remember(runtime){factory {HistoryViewModel(runtime.saleHistory)}})
    val investments:InvestmentViewModel=viewModel(factory=remember(runtime){factory {InvestmentViewModel(runtime.investments)}})
    val investmentState by investments.state.collectAsStateWithLifecycle()
    val investmentWorkspace=InvestmentWorkspace(investmentState,investments)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {investments.pauseAutosave();val session=auth.state.value.session;if(session!=null) investments.persist(session,runtime.vault.generation,investments.state.value)}
    val reports:SeasonReportViewModel=viewModel(factory=remember(runtime){factory {SeasonReportViewModel(runtime.reports)}})
    val reportState by reports.state.collectAsStateWithLifecycle()
    val reportWorkspace=SeasonReportWorkspace(reportState,reports)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {reports.pauseAutosave();val session=auth.state.value.session;val draft=reports.state.value.draft;if(session!=null && draft!=null) reports.persist(session,runtime.vault.generation,draft)}
    val assets:AssetEntryViewModel=viewModel(factory=remember(runtime){factory {AssetEntryViewModel(runtime.assets)}})
    val assetHistory:HistoryViewModel=viewModel(key="asset-history",factory=remember(runtime){factory {HistoryViewModel(runtime.assetHistory)}})
    val depreciationHistory:HistoryViewModel=viewModel(key="depreciation-history",factory=remember(runtime){factory {HistoryViewModel(runtime.depreciationHistory)}})
    val assetState by assets.state.collectAsStateWithLifecycle();val assetHistoryState by assetHistory.state.collectAsStateWithLifecycle();val depreciationHistoryState by depreciationHistory.state.collectAsStateWithLifecycle()
    val assetWorkspace=AssetWorkspace(assetState,assets,assetHistoryState,assetHistory,depreciationHistoryState,depreciationHistory)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {assets.pauseAutosave();val session=auth.state.value.session;val snapshot=assets.state.value.draft;if(session!=null && snapshot!=null) assets.persist(session,runtime.vault.generation,snapshot)}
    val saleState by sales.state.collectAsStateWithLifecycle();val saleHistoryState by saleHistory.state.collectAsStateWithLifecycle()
    val authState by auth.state.collectAsStateWithLifecycle();val contextState by context.state.collectAsStateWithLifecycle();val activityState by activities.state.collectAsStateWithLifecycle()
    val completedSync by runtime.sync.updates.collectAsStateWithLifecycle()
    LaunchedEffect(completedSync, authState.session?.scope, authState.session?.role) {
        if (completedSync > 0 && authState.session?.role == UserRole.WORKER) context.reloadCache()
    }
    val historyState by history.state.collectAsStateWithLifecycle()
    val harvestState by harvest.state.collectAsStateWithLifecycle();val harvestHistoryState by harvestHistory.state.collectAsStateWithLifecycle()
    val financialState by financial.state.collectAsStateWithLifecycle();val expenseHistoryState by expenseHistory.state.collectAsStateWithLifecycle();val allocationHistoryState by allocationHistory.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { runtime.viewer.clearViews();if(authState.session!=null) context.refresh() }
    LaunchedEffect(authState.session?.scope?.key,authState.session?.role) {attachments.bind(authState.session)}
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {attachments.pauseAutosave();val snapshot=attachments.formSnapshot();val session=auth.state.value.session;val ticket=runtime.vault.generation;if(snapshot!=null && session!=null) attachments.persistForm(session,ticket,snapshot)}
    LaunchedEffect(contextState.lastSyncedAt) {if(attachmentFiles.parent!=null) attachments.reload()}
    LaunchedEffect(attachmentState.changed) {if(attachmentState.changed>0) {activities.reload();context.refresh()}}
    LaunchedEffect(authState.session?.scope?.key,authState.session?.role) { context.bind(authState.session);activities.bind(authState.session);history.bind(authState.session);harvest.bind(authState.session);harvestHistory.bind(authState.session) }
    LaunchedEffect(authState.session?.scope?.key,authState.session?.role) {val manager=authState.session?.takeIf {it.role==UserRole.MANAGER};financial.bind(manager);spend.bind(manager);buy.bind(manager);assetBatch.bind(manager?.scope?.key);expenseHistory.bind(manager);allocationHistory.bind(manager);sales.bind(manager);saleHistory.bind(manager);assets.bind(manager);assetHistory.bind(manager);depreciationHistory.bind(manager);reports.bind(manager);investments.bind(manager)}
    LaunchedEffect(contextState.loading,contextState.message) { if(authState.session!=null && !contextState.loading) {activities.reload();history.reload();harvest.reload();harvestHistory.reload()} }
    // A run started elsewhere (the background job, a manager's delivery) changes the queue and the cache under an open screen.
    val finishedRuns by runtime.sync.updates.collectAsStateWithLifecycle()
    LaunchedEffect(finishedRuns) {if(finishedRuns>0 && authState.session?.role==UserRole.MANAGER && !contextState.loading) {activities.reload();context.reloadCache()}}
    LaunchedEffect(activityState.records,historyState.changed) {if(authState.session!=null) history.reload()}
    LaunchedEffect(historyState.changed) {if(historyState.changed>0 && authState.session!=null) {activities.reload();context.refresh()} }
    LaunchedEffect(harvestState.records) {if(authState.session!=null) harvestHistory.reload()}
    LaunchedEffect(harvestState.changed,harvestHistoryState.changed) {if((harvestState.changed>0 || harvestHistoryState.changed>0) && authState.session!=null) {activities.reload();context.refresh()} }
    LaunchedEffect(contextState.lastSyncedAt) {if(authState.session?.role==UserRole.MANAGER) {expenseHistory.reload();allocationHistory.reload();saleHistory.reload();assetHistory.reload();depreciationHistory.reload();reports.reload();investments.reload()}}
    LaunchedEffect(contextState.lastSyncedAt, authState.session?.role) {
        if (authState.session?.role == UserRole.WORKER && contextState.lastSyncedAt != null) {
            activities.reload()
            history.reload()
            harvest.reload()
            harvestHistory.reload()
        }
    }
    LaunchedEffect(financialState.changed,spendState.changed,vcBatchState.changed,expenseHistoryState.changed,allocationHistoryState.changed,saleState.changed,saleHistoryState.changed) {
        if(authState.session?.role==UserRole.MANAGER) {expenseHistory.reload();allocationHistory.reload();saleHistory.reload();if(financialState.changed>0 || spendState.changed>0 || vcBatchState.changed>0 || expenseHistoryState.changed>0 || allocationHistoryState.changed>0 || saleState.changed>0 || saleHistoryState.changed>0) {activities.reload();context.refresh()}}
    }
    LaunchedEffect(assetState.changed,buyState.changed,assetBatchState.changed,assetHistoryState.changed,depreciationHistoryState.changed) {if(authState.session?.role==UserRole.MANAGER) {assetHistory.reload();depreciationHistory.reload();expenseHistory.reload();if(assetState.changed>0 || buyState.changed>0 || assetHistoryState.changed>0 || depreciationHistoryState.changed>0) {activities.reload();context.refresh()}}}
    LaunchedEffect(reportState.changed) {if(reportState.changed>0 && authState.session?.role==UserRole.MANAGER) {activities.reload();context.refresh();reports.reload()}}
    LaunchedEffect(investmentState.changed) {if(investmentState.changed>0 && authState.session?.role==UserRole.MANAGER) {activities.reload();context.refresh();investments.reload()}}
    val pending=activityState.queue.firstOrNull { it.state=="QUEUED" }?.id
    LaunchedEffect(pending,authState.session?.scope?.key) { if(pending!=null && authState.session!=null) context.refresh() }
    val logout:()->Unit={
        val session=auth.state.value.session
        if(session!=null) {
            activities.pauseAutosave();harvest.pauseAutosave();financial.pauseAutosave();spend.pauseAutosave();buy.pauseAutosave();attachments.pauseAutosave();sales.pauseAutosave();assets.pauseAutosave();reports.pauseAutosave();investments.pauseAutosave()
            val investmentSnapshot=investments.state.value
            val draft=activities.state.value.draft;val harvestDraft=harvest.state.value.draft;val ticket=runtime.vault.generation
            val financialDraft=financial.state.value.draft;val spendDraft=spend.state.value.draft?.takeIf {it.greenhouseId.isNotBlank()};val buyDraft=buy.state.value.draft?.takeIf {it.greenhouseId.isNotBlank()};val attachmentForm=attachments.formSnapshot();val saleDraft=sales.state.value.draft;val assetDraft=assets.state.value.draft;val reportDraft=reports.state.value.draft
            auth.logout {
                check(runtime.vault.matches(ticket,session.scope)) {"Sesi berubah sebelum penyimpanan."}
                draft?.let {runtime.activities.flush(session,ticket,it)}
                harvestDraft?.let {runtime.harvest.flush(session,ticket,it)}
                financialDraft?.let {runtime.financialEntry.flush(session,ticket,it)}
                spendDraft?.let {runtime.spend.flush(session,ticket,it)}
                buyDraft?.let {runtime.assets.flushBuy(session,ticket,it)}
                attachmentForm?.let {attachments.flush(session,ticket,it)}
                saleDraft?.let {runtime.sales.flush(session,ticket,it)}
                assetDraft?.let {runtime.assets.flush(session,ticket,it)}
                reportDraft?.let {runtime.reports.flush(session,ticket,it)}
                investments.flush(session,ticket,investmentSnapshot)
                runtime.viewer.clearViews();runtime.farmSeasons.clear()
                check(runtime.vault.matches(ticket,session.scope)) {"Sesi berubah selama penyimpanan."}
            }
        }
    }
    var adminEntry by rememberSaveable(authState.session?.scope?.key) { mutableStateOf<AdminResource?>(null) }
    var adminPeriodRequest by rememberSaveable(authState.session?.scope?.key) { mutableStateOf<String?>(null) }
    // Kelola → Buka kembali on a season shared by several greenhouses opens that farm season's page (QA 10 Dec 2026, P0-1).
    var seasonPageRequest by rememberSaveable(authState.session?.scope?.key) { mutableStateOf<String?>(null) }
    var adminGreenhouse by rememberSaveable(authState.session?.scope?.key) { mutableStateOf<String?>(null) }
    // null: closed; "": a new greenhouse; an id: start planting in that existing greenhouse.
    var wizardOpen by rememberSaveable(authState.session?.scope?.key) { mutableStateOf<String?>(null) }
    var wizardTarget by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var adminEdit by rememberSaveable(authState.session?.scope?.key) { mutableStateOf(false) }
    // The farm season screens: the page and frozen copy live in the Beranda tab, Buat musim also opens from the wizard.
    var farmSeasonNav by rememberSaveable(authState.session?.scope?.key, stateSaver = com.inofarm.jogja.feature.farmseason.FarmSeasonNav.Saver) {
        mutableStateOf(com.inofarm.jogja.feature.farmseason.FarmSeasonNav()) }
    // Raised after any farm season write, so the Beranda reads its season list and manager-home again.
    var farmSeasonRevision by remember { mutableIntStateOf(0) }
    var inactiveAction by rememberSaveable(authState.session?.scope?.key) { mutableStateOf<InactiveAction?>(null) }
    val openAdmin: (AdminResource) -> Unit = { inactiveAction = null; adminGreenhouse = null; adminEdit = false; adminEntry = it }
    BackHandler(authState.loading && authState.session!=null) { /* Wait for the bounded local persistence boundary. */ }
    // The email is remembered only after the server accepted the login, never the password.
    var pendingLoginEmail by remember { mutableStateOf<String?>(null) }
    // Set by a login in this process, so a stored session on cold start opens without the canopy moment.
    var canopyHandoff by remember { mutableStateOf(false) }
    val loginContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(authState.session?.scope?.key) {
        val accepted = pendingLoginEmail
        if (authState.session != null && accepted != null) { LastLoginEmail.save(loginContext, accepted, authState.session?.name.orEmpty()); pendingLoginEmail = null }
    }
    BotanicalTheme(authState.session?.role == UserRole.MANAGER) {
    Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
        if(authState.session==null) {
            val configured = runtime.configuredLoginEndpoint.value
            val endpoint = remember(configured) { runCatching { runtime.api.validateBase(configured) }.getOrNull() }
            BotanicalTheme { FinanceLogin(authState, endpoint) { base, email, password -> pendingLoginEmail = email; canopyHandoff = true; auth.login(base, email, password) } }
        }
        else if(authState.loading) Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),verticalArrangement=Arrangement.Center) {CircularProgressIndicator();Spacer(Modifier.height(16.dp));Text("Menyimpan isian terakhir sebelum keluar…")}
        else {
            val session = requireNotNull(authState.session)
            key(session.scope.key, session.role, session.token) {
                Box(Modifier.fillMaxSize().farmFadeEntrance()) {
                    val addMaster: ((AdminResource, String) -> Unit)? = if (session.role == UserRole.MANAGER)
                        ({ resource, greenhouse -> adminGreenhouse = greenhouse; adminEdit = true; adminEntry = resource }) else null
                    val attachmentConfigured: suspend (LocalRecord) -> Boolean = { record ->
                        val live = runCatching { runtime.attachments.policy(session, runtime.vault.generation, record) }.getOrNull()
                        (live ?: runCatching { runtime.attachments.cachedPolicy(session, record) }.getOrNull())?.optBoolean("configured") == true
                    }
                    CompositionLocalProvider(LocalAttachmentAction provides { record -> attachments.open(record) }, com.inofarm.jogja.feature.attachments.LocalAttachmentHost provides attachments, LocalAddMaster provides addMaster,
                        com.inofarm.jogja.feature.attachments.LocalAttachmentConfigured provides attachmentConfigured) {
                        com.inofarm.jogja.feature.exports.ReportExportHost(session, runtime.reportExports) {
                            com.inofarm.jogja.feature.recovery.RecoveryHost(session, runtime.recovery, activities::reload) {
                                FinanceHome(session, contextState, activityState, context::refresh, logout, activities,
                                    historyState, history, harvestState, harvest, harvestHistoryState, harvestHistory,
                                    financialState, financial, expenseHistoryState, expenseHistory, allocationHistoryState,
                                    allocationHistory, attachmentState, attachments, runtime.vault.generation, saleState,
                                    sales, saleHistoryState, saleHistory, assetWorkspace, reportWorkspace,
                                    investmentWorkspace, openAdmin, { adminEntry = null },
                                    adminPeriodRequest, { adminPeriodRequest = null }, { id, edit -> adminGreenhouse = id; adminEdit = edit },
                                    { wizardOpen = "" }, wizardTarget, { wizardTarget = null }, { id -> wizardOpen = id }, adminEntry != null,
                                    onInactive = { id, action ->
                                        openAdmin(AdminResource.GREENHOUSE)
                                        adminGreenhouse = id
                                        inactiveAction = action
                                    },
                                    farmSeasonNav = farmSeasonNav, onFarmSeasonNav = { farmSeasonNav = it },
                                    farmSeasonRevision = farmSeasonRevision, onFarmSeasonChanged = { farmSeasonRevision++ },
                                    spendWork = com.inofarm.jogja.feature.expenses.SpendWorkspace(spendState, spend),
                                    vcWork = vcBatchState to vcBatch,
                                    assetBatch = assetBatchState to assetBatch,
                                    buyWork = com.inofarm.jogja.feature.assets.AssetBuyWorkspace(buyState, buy),
                                    seasonPageRequest = seasonPageRequest, onSeasonPageOpened = { seasonPageRequest = null })
                            }
                        }
                    }
                }
                if (canopyHandoff) com.inofarm.jogja.feature.auth.LoginCanopyHandoff { canopyHandoff = false }
            }
        }
    }
    val admin = adminEntry
    val adminSession = authState.session
    if (admin != null && adminSession?.role == UserRole.MANAGER && !adminSession.rejected) {
        AdminHost(adminSession, runtime.admin, context::refresh, admin,
            onReviewPeriod = { greenhouse -> adminPeriodRequest = greenhouse; adminEntry = null; adminGreenhouse = null; adminEdit = false },
            onClose = { adminEntry = null; adminGreenhouse = null; adminEdit = false },
            initialGreenhouse = adminGreenhouse, initialEdit = adminEdit, inactiveAction = inactiveAction,
            onAddGreenhouse = { adminEntry = null; adminGreenhouse = null; adminEdit = false; wizardOpen = "" },
            onStartPlanting = { id -> adminEntry = null; adminGreenhouse = null; adminEdit = false; wizardOpen = id },
            onOpenFarmSeason = { id -> adminEntry = null; adminGreenhouse = null; adminEdit = false; seasonPageRequest = id },
            sharedFarmSeason = { id -> contextState.seasons.count { it.optString("farm_season_id") == id } > 1 },
            unsentFor = { greenhouse ->
                val waiting = activityState.queue.filter { it.state != "ACCEPTED" && it.state != "SUPERSEDED" }.map { it.entityId }.toSet()
                activityState.records.count { it.id in waiting && it.greenhouseId == greenhouse }
            })
    }
    val wizard = wizardOpen
    if (wizard != null && adminSession?.role == UserRole.MANAGER && !adminSession.rejected) {
        val plantIn = wizard.takeIf { it.isNotEmpty() }?.let { id ->
            contextState.greenhouses.find { it.optString("id") == id }?.let { row ->
                com.inofarm.jogja.feature.admin.WizardRules.plantIn(row, contextState.seasons)
            } }
        com.inofarm.jogja.feature.admin.GreenhouseWizardHost(adminSession, runtime.admin, { context.refresh(); farmSeasonRevision++ },
            // A season page under the wizard (its Mulai semai) is where Back from the greenhouse page returns.
            onOpenGreenhouse = { id -> farmSeasonNav = farmSeasonNav.openGreenhouse(); wizardTarget = id to false; wizardOpen = null },
            onRecord = { id -> farmSeasonNav = farmSeasonNav.openGreenhouse(); wizardTarget = id to true; wizardOpen = null },
            onClose = { wizardOpen = null }, plantIn = plantIn, farmSeasons = runtime.farmSeasons,
            varieties = contextState.varieties, houseNames = contextState.greenhouses.map { it.optString("name") },
            onCreateSeason = { id -> wizardOpen = null; farmSeasonNav = farmSeasonNav.startCreate(id) })
    }
    if(authState.session!=null && !authState.loading && authState.error!=null) AlertDialog(onDismissRequest=auth::clearError,title={Text("Belum keluar")},text={Text(authState.error!!)},confirmButton={TextButton(onClick=auth::clearError) {Text("Kembali ke isian")}})
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun FinanceHome(session:FinanceSession,context:CultivationUiState,activity:ActivityUiState,onSync:()->Unit,onLogout:()->Unit,vm:ActivityViewModel,history:HistoryUiState,historyVm:HistoryViewModel,
    harvest:HarvestUiState,harvestVm:HarvestViewModel,harvestHistory:HistoryUiState,harvestHistoryVm:HistoryViewModel,financial:FinancialEntryState,financialVm:FinancialEntryViewModel,
    expenseHistory:HistoryUiState,expenseHistoryVm:HistoryViewModel,allocationHistory:HistoryUiState,allocationHistoryVm:HistoryViewModel,attachment:AttachmentUiState,attachmentVm:AttachmentViewModel,ticket:Long,sale:SaleEntryState,saleVm:SaleEntryViewModel,saleHistory:HistoryUiState,saleHistoryVm:HistoryViewModel,asset:AssetWorkspace,reports:SeasonReportWorkspace,investments:InvestmentWorkspace,onAdmin:(AdminResource)->Unit,onAccessDenied:()->Unit,
    adminPeriodRequest: String?, onAdminPeriodOpened: () -> Unit, onAdminGreenhouse: (String?, Boolean) -> Unit,
    onAddGreenhouse: () -> Unit, wizardTarget: Pair<String, Boolean>?, onWizardTargetUsed: () -> Unit,
    onStartPlanting: (String) -> Unit, adminOpen: Boolean = false,
    farmSeasonNav: com.inofarm.jogja.feature.farmseason.FarmSeasonNav = com.inofarm.jogja.feature.farmseason.FarmSeasonNav(),
    onFarmSeasonNav: (com.inofarm.jogja.feature.farmseason.FarmSeasonNav) -> Unit = {},
    onInactive: (String, InactiveAction) -> Unit,
    farmSeasonRevision: Int = 0, onFarmSeasonChanged: () -> Unit = {},
    spendWork: com.inofarm.jogja.feature.expenses.SpendWorkspace,
    vcWork: Pair<com.inofarm.jogja.feature.expenses.VcBatchState, com.inofarm.jogja.feature.expenses.VcBatchViewModel>,
    assetBatch: Pair<com.inofarm.jogja.feature.assets.AssetBatchState, com.inofarm.jogja.feature.assets.AssetBatchViewModel>,
    buyWork: com.inofarm.jogja.feature.assets.AssetBuyWorkspace,
    seasonPageRequest: String? = null, onSeasonPageOpened: () -> Unit = {}) {
    val spend = spendWork.state
    val spendVm = spendWork.vm
    val (vc, vcVm) = vcWork
    val (batch, batchVm) = assetBatch
    val buy = buyWork.state
    val buyVm = buyWork.vm
    val runtime:FinanceRuntime=viewModel()
    val tabState = rememberSaveableStateHolder()
    var tab by rememberSaveable { mutableStateOf(0) };var gh by rememberSaveable { mutableStateOf<String?>(null) };var season by rememberSaveable { mutableStateOf<String?>(null) };var group by rememberSaveable { mutableStateOf<String?>(null) }
    var queueReviewError by rememberSaveable { mutableStateOf<String?>(null) }
    var queueReviewOperation by rememberSaveable { mutableStateOf<String?>(null) }
    var queueFocus by rememberSaveable { mutableStateOf<String?>(null) }
    var queueOpening by remember { mutableStateOf(false) }
    var showOutbox by rememberSaveable { mutableStateOf(false) }
    var recordSheet by rememberSaveable { mutableStateOf(false) }
    // The farm season the manager recorded under last in this session (Fase 4 default for the Catat sheet); memory only.
    var recordFarmSeason by remember(session.scope.key) { mutableStateOf<String?>(null) }
    // Halaman musim → Keuangan musim: the farm season Keuangan opens on (Fase 4); the counter repeats a request for the same one.
    var financeFarmSeason by rememberSaveable(session.scope.key) { mutableStateOf<String?>(null) }
    var financeFarmSeasonRequest by rememberSaveable(session.scope.key) { mutableIntStateOf(0) }
    /** The tab a requested Keuangan page returns to: Beranda for a season page, Riwayat for Aset. */
    var financeRequestFrom by rememberSaveable(session.scope.key) { mutableIntStateOf(0) }
    var financeFarmSeasonPage by rememberSaveable(session.scope.key) { mutableStateOf(com.inofarm.jogja.feature.financehome.FinancePage.OVERVIEW) }
    var moneyPick by rememberSaveable { mutableStateOf<String?>(null) }
    /** The greenhouse marked in the "Pilih greenhouse" picker: the one chosen in the Catat sheet, if any. */
    var moneyPickFrom by rememberSaveable { mutableStateOf("") }
    var historyChip by rememberSaveable { mutableStateOf("activity") }
    var historyPick by rememberSaveable(stateSaver = com.inofarm.jogja.feature.history.HistoryPick.Saver) { mutableStateOf(com.inofarm.jogja.feature.history.HistoryPick()) }
    var historyChipFade by remember { mutableStateOf(false) }
    val chipHaptics = com.inofarm.jogja.core.design.rememberFarmHaptics()
    var lastGreenhouse by rememberSaveable { mutableStateOf<String?>(null) }
    var reviewActivity by rememberSaveable { mutableStateOf<String?>(null) }
    var reviewKind by rememberSaveable { mutableStateOf(ReviewKind.ACTIVITY) }
    val verification = remember(runtime) { ActivityVerificationRepository(runtime.api, runtime.store, runtime.vault) }
    val manager = session.role == UserRole.MANAGER
    var managerRefresh by remember { mutableLongStateOf(0L) }
    var periodReview by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(adminPeriodRequest, manager) {
        if (manager && adminPeriodRequest != null) {
            gh = adminPeriodRequest
            onFarmSeasonNav(farmSeasonNav.openedElsewhere())
            tab = 0
            periodReview = true
            onAdminPeriodOpened()
        }
    }
    LaunchedEffect(seasonPageRequest, manager) {
        val id = seasonPageRequest
        if (manager && id != null) {
            gh = null
            onFarmSeasonNav(com.inofarm.jogja.feature.farmseason.FarmSeasonNav().openSeason(id))
            tab = 0
            onSeasonPageOpened()
        }
    }
    LaunchedEffect(wizardTarget, manager) {
        val target = wizardTarget
        if (manager && target != null) {
            gh = target.first
            tab = 0
            periodReview = false
            if (target.second) recordSheet = true
            onWizardTargetUsed()
        }
    }
    var financeKind by rememberSaveable { mutableStateOf(OperationalKind.EXPENSE.wire) }
    var financeLink by rememberSaveable { mutableIntStateOf(0) }
    // Kelayakan kebun (Fase 4) covers the Keuangan tab; a link into Keuangan closes it so the list it asks for shows.
    var feasibilityOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(gh) { if (gh != null) lastGreenhouse = gh }
    val homeRepository = remember(runtime) { ManagerHomeRepository(runtime.vault, runtime.store, runtime.api) }
    val customerRepository = remember(runtime) { com.inofarm.jogja.feature.customers.CustomerRepository(runtime.vault, runtime.api) }
    val consumerPriceRepository = remember(runtime) { com.inofarm.jogja.feature.admin.ConsumerPriceRepository(runtime.vault, runtime.api) }
    val financeHomeRepository = remember(runtime) { com.inofarm.jogja.feature.financehome.FinanceHomeRepository(runtime.vault, runtime.api) }
    val syncUpdates by runtime.sync.updates.collectAsStateWithLifecycle()
    var reviewCount by remember { mutableStateOf<Int?>(null) }
    if (manager) LaunchedEffect(syncUpdates, session.scope) {
        val readTicket = runtime.vault.generation
        reviewCount = runCatching {
            ReviewKind.entries.sumOf { kind ->
                verification.read(session, readTicket, kind.inbox, mapOf("status" to "pending", "limit" to "50"))
                    .optJSONArray("data")?.length() ?: 0
            }
        }.getOrNull()
    }
    var workerToday by remember { mutableStateOf(LocalDate.now(ActivityDraft.WIB)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    if (!manager) LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = ZonedDateTime.now(ActivityDraft.WIB)
                workerToday = now.toLocalDate()
                delay(Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay(ActivityDraft.WIB)).toMillis() + 1_000)
            }
        }
    }
    val workerCorrections = if (manager) emptyList() else
        rememberWorkerCorrections(runtime, session, Triple(activity.records, harvest.records, activity.queue), syncUpdates)
    val managerHome = if (manager) rememberManagerHome(homeRepository, session, ticket, gh, syncUpdates, activity.records, managerRefresh)
        else ManagerHomeState()
    // Read beside manager-home (kept while a greenhouse is open, so going back does not flash the plain list); a failure
    // with no copy on the device leaves the plain greenhouse list.
    val farmSeasons = if (manager) com.inofarm.jogja.feature.farmseason.rememberFarmSeasons(runtime.farmSeasons, session, ticket,
        syncUpdates, managerRefresh) else null
    // A farm season write (page, Buat musim, Masukkan, wizard) changes seasons and running periods on the Beranda.
    LaunchedEffect(farmSeasonRevision) { if (manager && farmSeasonRevision > 0) managerRefresh++ }
    // Fase 4: cached season rows of seasons backfilled into a farm season (migration 25) carry no farm_season_id; the farm
    // season list fills it, so the sale form, Riwayat and Keuangan see those memberships too. Shadows the parameter on purpose.
    @Suppress("NAME_SHADOWING")
    val context = if (manager) remember(context, farmSeasons?.list?.seasons) {
        context.copy(seasons = com.inofarm.jogja.feature.farmseason.FarmMembership.enrich(context.seasons, farmSeasons?.list?.seasons.orEmpty()))
    } else context
    val farmSeasonChanged: () -> Unit = { onSync(); onFarmSeasonChanged() }
    // "Masukkan" on a Beranda row: the greenhouse waiting to be added to a running season.
    var addToSeason by rememberSaveable { mutableStateOf<String?>(null) }
    val seasonPageOpen = manager && tab == 0 && farmSeasonNav.pageOpen
    // Back on the Beranda tab: the season screens first, then a greenhouse page (which used to close the app).
    // The greenhouse page: its tab, the tab of the shell it was opened from, and this season's cost for it.
    var houseTab by rememberSaveable(gh) { mutableStateOf("summary") }
    var houseFrom by rememberSaveable { mutableStateOf<Int?>(null) }
    var houseOpens by remember { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(houseOpens, gh) { houseOpens?.takeIf { it.first == gh }?.let { houseTab = it.second; houseOpens = null } }
    LaunchedEffect(gh) { if (gh == null) houseFrom = null }
    val houseCost by androidx.compose.runtime.produceState<com.inofarm.jogja.feature.managerhome.HouseCost?>(null, gh, syncUpdates, managerRefresh) {
        value = null
        val id = gh?.takeIf { manager } ?: return@produceState
        val row = context.seasons.filter { it.optString("greenhouse_id") == id && it.optString("status") == "open" }.maxByOrNull { it.optString("start_date") } ?: return@produceState
        val farmId = row.optString("farm_season_id").takeUnless { it.isBlank() || it == "null" } ?: return@produceState
        fun pick(overview: com.inofarm.jogja.feature.financehome.SeasonOverview?) = overview?.selected?.costs?.let { costs ->
            (costs.greenhouses?.firstOrNull { it.greenhouseId == id }?.cost ?: costs.perGreenhouse).let { com.inofarm.jogja.feature.managerhome.HouseCost(row.optString("farm_season_name"), it.fc, it.vc) } }
        value = pick(financeHomeRepository.cachedOverview(session, ticket, farmId))
        runCatching { financeHomeRepository.seasonOverview(session, ticket, farmId) }.onSuccess { value = pick(it) }
    }
    val houseLines = remember(gh, activity.records, context) {
        if (!manager || gh == null) emptyList() else com.inofarm.jogja.feature.history.groupEntries(activity.records.filter { it.greenhouseId == gh && it.kind == "activity" &&
            !com.inofarm.jogja.feature.activities.domain.EntryDraft.isEntry(it.body) }.sortedByDescending { it.body.optString("occurred_at") }, com.inofarm.jogja.core.contracts.OperationalKind.ACTIVITY)
            .take(12).map { com.inofarm.jogja.feature.history.activityLine(it, context, emptyMap(), false) }
    }
    val berandaBack = if (manager && tab == 0) com.inofarm.jogja.feature.farmseason.BerandaPlace(gh, farmSeasonNav).back() else null
    val greenhouseOpening = com.inofarm.jogja.feature.managerhome.rememberGreenhouseOpening()
    if (session.rejected || managerHome.sessionRejected) {
        LaunchedEffect(Unit) { onAccessDenied() }
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(FarmSpace.Page),
            verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            FarmPageTitle("Periksa akses akun")
            FarmPanel {
                Text("Akses akun berubah. Masuk lagi untuk melanjutkan.")
                Text("Draf dan catatan yang belum terkirim tetap tersimpan.")
                Button(onClick = onLogout, shape = FarmShape.Control,
                    modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("manager-home-relogin")) { Text("Keluar dari sesi ini") }
            }
        }
        return
    }
    LaunchedEffect(managerHome.selectionRevoked) {
        if (managerHome.selectionRevoked) {
            onFarmSeasonNav(farmSeasonNav.openedElsewhere())
            gh = null
            periodReview = false
        }
    }
    val homeSnapshot = managerHome.snapshot
    // Keuangan shows the month over every greenhouse, also while one greenhouse is open on Beranda.
    var farmCash by remember(session.scope.key) { mutableStateOf<com.inofarm.jogja.feature.financehome.FinanceCash?>(null) }
    LaunchedEffect(homeSnapshot, gh) { if (gh == null && homeSnapshot != null) farmCash = com.inofarm.jogja.feature.financehome.FinanceDeviceData.cash(homeSnapshot.cash) }
    val runningGroup = homeSnapshot?.period?.text("group_id")
    val runningVersion = homeSnapshot?.selected?.getLong("version")
    val canRecordFromHome = gh != null && runningGroup != null && runningVersion != null && !session.expired()
    val openHomeDestination: (HomeDestination) -> Unit = { destination ->
        val target = when (destination.kind) {
            OperationalKind.ACTIVITY -> historyVm
            OperationalKind.HARVEST -> harvestHistoryVm
            OperationalKind.SALE -> saleHistoryVm
            else -> expenseHistoryVm
        }
        val destinationTab = when (destination.kind) {
            OperationalKind.ACTIVITY -> 2
            OperationalKind.HARVEST -> 3
            else -> 4
        }
        target.filter(destination.filter, destination.seasonLabelId)
        if (destinationTab == 4) {
            financeKind = destination.kind.wire
            financeLink++
            feasibilityOpen = false
        }
        val shownTab = if (manager && destinationTab in 2..3) 5 else destinationTab
        if (shownTab == 5) historyChip = if (destinationTab == 2) "activity" else "harvest"
        val id = destination.recordId
        if (id == null) tab = shownTab
        else target.select(id) { error -> if (error != null) tab = shownTab }
    }
    val queueHistory = buildMap {
        put(OperationalKind.ACTIVITY.wire, historyVm)
        put(OperationalKind.HARVEST.wire, harvestHistoryVm)
        if (manager) {
            put(OperationalKind.EXPENSE.wire, expenseHistoryVm)
            put(OperationalKind.COST_ALLOCATION.wire, allocationHistoryVm)
            put(OperationalKind.SALE.wire, saleHistoryVm)
            put(OperationalKind.ASSET.wire, asset.historyVm)
            put(OperationalKind.DEPRECIATION.wire, asset.depreciationVm)
        }
    }
    val investmentQueueKinds = setOf("investment_scenario", "investment_report")
    val writing=investments.state.busy || reports.state.busy || asset.entry.busy || asset.history.busy || asset.depreciation.busy || sale.busy || saleHistory.busy || attachment.busy || activity.busy || harvest.busy || history.busy || harvestHistory.busy || financial.busy || spend.busy || buy.busy || expenseHistory.busy || allocationHistory.busy
    val keyboard=LocalSoftwareKeyboardController.current;val ime=WindowInsets.ime.getBottom(LocalDensity.current)>0
    val selectedGreenhouse = context.greenhouses.find { it.optString("id") == gh && it.optBoolean("active", true) }
        ?.takeUnless { context.check == ContextCheck.ACCESS_CHANGED }
    val selectedSeason = context.seasons.find { it.optString("id") == season && it.optString("greenhouse_id") == gh }
    val selectedGroup = context.groups.find { it.optString("id") == group && it.optString("season_id") == season && it.optBoolean("active", true) }
    var contextSheet by rememberSaveable { mutableStateOf<String?>(null) }
    var contextChange by rememberSaveable { mutableStateOf<String?>(null) }
    var managerRecording by rememberSaveable { mutableStateOf<String?>(null) }
    var harvestProgressOpen by rememberSaveable { mutableStateOf(false) }
    // Rekap panen of every group (Beranda shortcut, 29 Nov 2026); a card opens the per-group rekap and back returns here.
    var harvestRecapList by rememberSaveable { mutableStateOf(false) }
    // Dasbor pengukuran: a null focus lists every greenhouse, an id shows that one.
    var measurementOpen by rememberSaveable { mutableStateOf(false) }
    var measurementFocus by rememberSaveable { mutableStateOf<String?>(null) }
    var correctionsOpen by rememberSaveable { mutableStateOf(false) }
    // Nutrition run: 0 off, 1 filling a greenhouse, 2 saving it, 3 reviewing all, 4 sending. Ids are kept as text so the run survives recreation.
    var runPhase by rememberSaveable { mutableIntStateOf(0) }
    var runIds by rememberSaveable { mutableStateOf("") }
    var runIndex by rememberSaveable { mutableIntStateOf(0) }
    var runSaved by rememberSaveable { mutableStateOf("") }
    var runSkipped by rememberSaveable { mutableStateOf("") }
    var runNotReady by rememberSaveable { mutableStateOf("") }
    var runPendingId by rememberSaveable { mutableStateOf("") }
    var detailFromOutbox by rememberSaveable { mutableStateOf(false) }
    var harvestProgressGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var harvestProgressGreenhouse by rememberSaveable { mutableStateOf<String?>(null) }
    var workerProgressSourceError by remember { mutableStateOf<String?>(null) }
    fun openWorkerHarvestProgress() {
        harvestProgressGreenhouse = gh
        harvestProgressGroup = group
        workerProgressSourceError = null
        harvestProgressOpen = true
    }
    var entryGreenhouse by rememberSaveable { mutableStateOf<String?>(null) }
    var entrySeason by rememberSaveable { mutableStateOf<String?>(null) }
    var entryGroup by rememberSaveable { mutableStateOf<String?>(null) }
    // The greenhouse's other sown variety, harvested in the same form (17 Nov 2026); null with one variety.
    fun companionOf(greenhouse: String, group: String): String? =
        (context.recordingTarget(greenhouse, workerToday) as? com.inofarm.jogja.feature.context.RecordingTarget.Ready)
            ?.groups?.map { it.getString("id") }?.firstOrNull { it != group }
    managerRecording?.let { destination -> WorkerContextSheet(
        context, HomeContext(entryGreenhouse, entrySeason, entryGroup),
        when (destination) { "harvest" -> "Catat panen"; "measurement" -> "Catat pengukuran"; else -> "Catat kegiatan" },
        onSelect = { entryGreenhouse = it.greenhouse; entrySeason = it.season; entryGroup = it.group },
        onClose = { managerRecording = null },
        onContinue = {
            val parent = entryGreenhouse
            val plantingGroup = entryGroup
            if (parent != null && plantingGroup != null) {
                managerRecording = null
                val seasonId = context.groups.find { it.optString("id") == plantingGroup }?.optString("season_id")
                if (destination == "harvest") harvestVm.new(parent, plantingGroup, null, companionOf(parent, plantingGroup))
                else if (seasonId != null) vm.newEntry(parent, seasonId)
            }
        },
        onSync = onSync,
        onStartPlanting = { id -> managerRecording = null; onStartPlanting(id) },
    ) }
    LaunchedEffect(context.lastSyncedAt, context.greenhouses, context.seasons, context.groups) {
        if (!manager && (context.lastSyncedAt != null || context.greenhouses.isNotEmpty())) {
            if (gh != null && selectedGreenhouse == null) {
                contextChange = if (context.greenhouses.any { it.optString("id") == gh })
                    "Greenhouse yang dipilih sekarang nonaktif. Draf tetap tersimpan."
                else "Greenhouse ini tidak lagi tersedia. Draf tetap tersimpan."
                gh = null
            }
            if (gh == null || selectedSeason == null) season = null
            if (season == null || selectedGroup == null) group = null
        }
    }
    val backEnabled = berandaBack != null || measurementOpen || harvestProgressOpen || correctionsOpen || !manager && selectedGreenhouse != null || investments.state.active || reports.state.active || asset.entry.draft!=null || asset.history.selected!=null || asset.depreciation.selected!=null || sale.draft!=null || saleHistory.selected!=null || attachment.parent!=null || writing || activity.draft!=null || activity.entry!=null || harvest.draft!=null || financial.draft!=null || spend.draft!=null || vc.batch!=null || batch.items!=null || buy.draft!=null || history.selected!=null || harvestHistory.selected!=null || expenseHistory.selected!=null || allocationHistory.selected!=null || tab!=0
    // One back action for the system Back button, the gesture and the predictive preview below.
    val handleBack: () -> Unit = {
        when {
            writing || queueOpening -> Unit
            ime -> keyboard?.hide()
            investments.state.active -> investments.vm.back(tab==1)
            reports.state.active -> reports.vm.back(tab==1)
            asset.entry.draft!=null && asset.entry.reviewing -> asset.vm.backToForm()
            asset.entry.draft!=null -> asset.vm.saveAndClose()
            asset.history.comparison!=null -> asset.historyVm.closeComparison()
            asset.history.selected!=null -> asset.historyVm.close()
            asset.depreciation.comparison!=null -> asset.depreciationVm.closeComparison()
            asset.depreciation.selected!=null -> asset.depreciationVm.close()
            attachment.parentReview!=null || attachment.reviewing -> attachmentVm.backToDetails()
            attachment.selected!=null -> attachmentVm.closeSelected()
            attachment.parent!=null -> attachmentVm.close()
            sale.draft!=null && sale.reviewing -> saleVm.backToForm()
            sale.draft!=null -> saleVm.saveAndClose()
            saleHistory.comparison!=null -> saleHistoryVm.closeComparison()
            saleHistory.selected!=null -> saleHistoryVm.close()
            (activity.draft!=null || activity.entry!=null) && activity.reviewing -> vm.backToForm()
            activity.entry!=null -> vm.saveEntryAndClose()
            activity.draft!=null -> vm.saveAndClose()
            harvest.draft!=null && harvest.reviewing -> harvestVm.backToForm()
            harvest.draft!=null -> harvestVm.saveAndClose()
            financial.draft!=null && financial.reviewing -> financialVm.backToForm()
            financial.draft!=null -> financialVm.saveAndClose()
            spend.draft!=null && spend.reviewing -> spendVm.backToForm()
            spend.draft!=null -> spendVm.saveAndClose()
            vc.batch!=null && vc.reviewing -> vcVm.backToForm()
            vc.batch!=null -> vcVm.cancel()
            batch.items!=null && batch.reviewing -> batchVm.backToForm()
            batch.items!=null -> batchVm.cancel()
            buy.draft!=null && buy.reviewing -> buyVm.backToForm()
            buy.draft!=null -> buyVm.saveAndClose()
            expenseHistory.comparison!=null -> expenseHistoryVm.closeComparison()
            expenseHistory.selected!=null -> expenseHistoryVm.close()
            allocationHistory.comparison!=null -> allocationHistoryVm.closeComparison()
            allocationHistory.selected!=null -> allocationHistoryVm.close()
            history.comparison!=null -> historyVm.closeComparison()
            history.selected!=null -> historyVm.close()
            harvestHistory.comparison!=null -> harvestHistoryVm.closeComparison()
            harvestHistory.selected!=null -> harvestHistoryVm.close()
            measurementOpen -> { measurementOpen = false; measurementFocus = null }
            harvestProgressOpen -> if (manager && harvestRecapList && harvestProgressGroup != null) harvestProgressGroup = null
                else { harvestProgressOpen = false; harvestRecapList = false }
            correctionsOpen -> correctionsOpen = false
            tab == 4 && feasibilityOpen -> feasibilityOpen = false
            berandaBack != null -> {
                if (berandaBack.greenhouse == null && gh != null) { houseFrom?.let { tab = it }; gh = null; periodReview = false }
                onFarmSeasonNav(berandaBack.nav)
            }
            tab == 1 && reviewActivity != null -> reviewActivity = null
            tab == 0 && !manager && selectedGreenhouse != null -> { gh = null; season = null; group = null }
            else -> tab=0
        }
    }
    BackHandler(backEnabled, handleBack)
    // The shell's place, in the same order as the screen chain below; it drives the transition between screens.
    val destination: FinanceDestination = when {
        manager && investments.state.active -> FinanceDestination.Page("investment")
        manager && reports.state.active -> FinanceDestination.Page("report")
        attachment.parent != null -> FinanceDestination.Page("attachment")
        runPhase == 3 || runPhase == 4 -> FinanceDestination.Review("nutrition")
        manager && asset.entry.draft != null -> if (asset.entry.reviewing) FinanceDestination.Review("asset") else FinanceDestination.Form("asset")
        manager && asset.history.selected != null -> FinanceDestination.Detail("asset")
        manager && asset.depreciation.selected != null -> FinanceDestination.Detail("depreciation")
        activity.draft != null || activity.entry != null -> if (activity.reviewing) FinanceDestination.Review("activity") else FinanceDestination.Form("activity")
        harvest.draft != null -> if (harvest.reviewing) FinanceDestination.Review("harvest") else FinanceDestination.Form("harvest")
        manager && sale.draft != null -> if (sale.reviewing) FinanceDestination.Review("sale") else FinanceDestination.Form("sale")
        manager && saleHistory.selected != null -> FinanceDestination.Detail("sale")
        manager && financial.draft != null -> if (financial.reviewing) FinanceDestination.Review("financial") else FinanceDestination.Form("financial")
        manager && spend.draft != null -> if (spend.reviewing) FinanceDestination.Review("spend") else FinanceDestination.Form("spend")
        manager && vc.batch != null -> if (vc.reviewing) FinanceDestination.Review("vc_batch") else FinanceDestination.Form("vc_batch")
        manager && batch.items != null -> if (batch.reviewing) FinanceDestination.Review("asset_batch") else FinanceDestination.Form("asset_batch")
        manager && buy.draft != null -> if (buy.reviewing) FinanceDestination.Review("asset_buy") else FinanceDestination.Form("asset_buy")
        manager && expenseHistory.selected != null -> FinanceDestination.Detail("expense")
        manager && allocationHistory.selected != null -> FinanceDestination.Detail("allocation")
        history.selected != null -> FinanceDestination.Detail("activity")
        harvestHistory.selected != null -> FinanceDestination.Detail("harvest")
        tab == 0 && manager && !harvestProgressOpen -> farmSeasonNav.pageDestination ?: FinanceDestination.Tab(0)
        tab == 0 && correctionsOpen -> FinanceDestination.Page("corrections")
        tab == 0 && !harvestProgressOpen -> if (selectedGreenhouse != null) FinanceDestination.Page("greenhouse") else FinanceDestination.Tab(0)
        harvestProgressOpen -> FinanceDestination.Page("harvest-progress")
        tab == 1 && manager && reviewActivity != null -> FinanceDestination.Detail("verification")
        tab == 4 && manager && feasibilityOpen -> FinanceDestination.Page("farm-feasibility")
        else -> FinanceDestination.Tab(tab)
    }
    // Predictive Back previews only screens that leave without losing input: the greenhouse page and record details.
    val comparing = history.comparison != null || harvestHistory.comparison != null || saleHistory.comparison != null ||
        expenseHistory.comparison != null || allocationHistory.comparison != null || asset.history.comparison != null || asset.depreciation.comparison != null
    // The verification detail keeps its own Back handling, and Back with the keyboard open only hides the keyboard.
    val previewBack = !writing && !comparing && !ime && !queueOpening && destination != FinanceDestination.Detail("verification") &&
        (destination == FinanceDestination.Page("greenhouse") || destination is FinanceDestination.Detail ||
            destination == FinanceDestination.Page("farm-season") || destination == FinanceDestination.Page("farm-season-archive") ||
            destination == FinanceDestination.Page("farm-harvest-summary") || destination == FinanceDestination.Page("season-report-list") ||
            destination == FinanceDestination.Page("farm-feasibility"))
    var backPreview by remember { mutableFloatStateOf(0f) }
    var backFromLeft by remember { mutableStateOf(true) }
    val backScope = rememberCoroutineScope()
    var backSettle by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(destination, previewBack) { backSettle?.cancel(); backPreview = 0f }
    val haptics = com.inofarm.jogja.core.design.rememberFarmHaptics()
    // A tick when the dock tab changes, never on the first composition.
    var tickedTab by remember { mutableIntStateOf(tab) }
    LaunchedEffect(tab) { if (tab != tickedTab) { tickedTab = tab; haptics.segmentTick() } }
    // Validation refused a form when its review produced field errors.
    val formRejected = activity.errors.isNotEmpty() || harvest.errors.isNotEmpty() || sale.errors.isNotEmpty() ||
        financial.errors.isNotEmpty() || spend.errors.isNotEmpty() || buy.errors.isNotEmpty() || asset.entry.errors.isNotEmpty()
    LaunchedEffect(formRejected) { if (formRejected) haptics.reject() }
    androidx.activity.compose.PredictiveBackHandler(enabled = previewBack) { events ->
        backSettle?.cancel()
        try {
            events.collect { event ->
                backPreview = event.progress
                backFromLeft = event.swipeEdge == androidx.activity.BackEventCompat.EDGE_LEFT
            }
            handleBack()
            // The shell reads the preview once more when it swaps screens; after that frame the preview is cleared either way.
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            backPreview = 0f
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            backSettle = backScope.launch { androidx.compose.animation.core.animate(backPreview, 0f, animationSpec = backCancelSpring()) { value, _ -> backPreview = value } }
            throw cancelled
        }
    }
    // A Keuangan page with its own close button (cost sheet, investor summary, buyers) takes the whole screen.
    var financeFullScreen by remember { mutableStateOf(false) }
    val financePageOpen = manager && tab == 4 && financeFullScreen
    // Manager forms carry their own header (X, title, step): the greeting bar above them only takes room from the fields.
    val managerFormOpen = manager && (activity.draft != null || activity.entry != null || harvest.draft != null || sale.draft != null ||
        financial.draft != null || spend.draft != null || vc.batch != null || batch.items != null || buy.draft != null || asset.entry.draft != null || reports.state.draft != null ||
        investments.state.scenarioDraft != null || investments.state.reportDraft != null)
    val showNavigation = !financePageOpen && !seasonPageOpen && !(tab == 4 && feasibilityOpen) && runPhase != 3 && (manager || runPhase != 4) && !harvestProgressOpen && !measurementOpen && !(tab == 1 && reviewActivity != null) && !investments.state.active && !reports.state.active && asset.entry.draft==null && asset.history.selected==null && asset.depreciation.selected==null && sale.draft==null && saleHistory.selected==null && attachment.parent==null && activity.draft==null && activity.entry==null && harvest.draft==null && financial.draft==null && spend.draft==null && vc.batch==null && batch.items==null && buy.draft==null && history.selected==null && harvestHistory.selected==null && expenseHistory.selected==null && allocationHistory.selected==null
    val sessionExpired = session.expired()
    val detailOpen = history.selected != null || harvestHistory.selected != null
    val formOpen = activity.draft != null || activity.entry != null || harvest.draft != null
    LaunchedEffect(detailOpen, formOpen) {
        if (formOpen) detailFromOutbox = false
        else if (!manager && detailFromOutbox && !detailOpen) { showOutbox = true; detailFromOutbox = false }
    }
    // A saved tab id from before the worker had two tabs would show a blank body.
    LaunchedEffect(manager, tab) { if (!manager && tab !in WorkerScreenIds.toList()) tab = 0 }
    val workerReady = selectedGreenhouse != null && selectedGroup != null &&
        selectedSeason?.optString("status") == "open" && context.check != ContextCheck.ACCESS_CHANGED &&
        runCatching { LocalDate.parse(selectedGroup.getString("sowing_date")) <= workerToday }.getOrDefault(false)
    fun setWorkerContext(value: HomeContext) {
        gh = value.greenhouse
        season = value.season
        group = value.group
        contextChange = null
    }
    fun recordWorker(destination: String) {
        val greenhouse = selectedGreenhouse?.getString("id")
        val plantingGroup = selectedGroup?.getString("id")
        if (!workerReady || greenhouse == null || plantingGroup == null) {
            contextSheet = destination
            return
        }
        contextSheet = null
        val version = selectedGreenhouse.takeIf { it?.optString("running_group_id") == plantingGroup }
            ?.optLong("version")?.takeIf { it > 0 }
        if (destination == "harvest") harvestVm.new(greenhouse, plantingGroup, version, companionOf(greenhouse, plantingGroup))
        else vm.newEntry(greenhouse, selectedGroup.getString("season_id"), version)
    }
    // A schedule (or a planned activity type) opens the one greenhouse form; the matching section carries the schedule.
    fun openScheduled(greenhouseId: String, groupId: String, scheduleId: String?, version: Long?) {
        val seasonId = context.groups.find { it.optString("id") == groupId }?.optString("season_id") ?: return
        vm.newEntry(greenhouseId, seasonId, version, scheduleId?.let { id -> context.schedules.find { it.optString("id") == id } })
    }
    // Recording from the Catat sheet: the worker picked a greenhouse there, so open its current planting directly.
    fun recordWorkerIn(greenhouseId: String?, choice: RecordChoice) {
        val destination = when (choice) { RecordChoice.HARVEST -> "harvest"; RecordChoice.MEASUREMENT -> "measurement"; else -> "activity" }
        val row = context.greenhouses.find { it.optString("id") == greenhouseId && it.optBoolean("active", true) }
        if (row == null || row.getString("id") == selectedGreenhouse?.optString("id")) return recordWorker(destination)
        val picked = context.workerDefault(row, workerToday)
        setWorkerContext(picked)
        val pickedGroup = context.groups.find { it.optString("id") == picked.group }
        val pickedSeason = context.seasons.find { it.optString("id") == picked.season }
        val ready = pickedGroup != null && pickedSeason?.optString("status") == "open" &&
            runCatching { LocalDate.parse(pickedGroup.getString("sowing_date")) <= workerToday }.getOrDefault(false)
        if (!ready || pickedGroup == null) { contextSheet = destination; return }
        val version = row.takeIf { it.optString("running_group_id") == pickedGroup.getString("id") }?.optLong("version")?.takeIf { it > 0 }
        if (destination == "harvest") harvestVm.new(row.getString("id"), pickedGroup.getString("id"), version, companionOf(row.getString("id"), pickedGroup.getString("id")))
        else vm.newEntry(row.getString("id"), pickedGroup.getString("season_id"), version)
    }
    // --- Nutrition run: one measurement draft per ready greenhouse, then a review of all of them.
    val runList = runIds.split(',').filter { it.isNotBlank() }
    fun runOpen(greenhouseId: String) {
        val row = context.greenhouses.find { it.optString("id") == greenhouseId } ?: return
        val ctx = context.workerDefault(row, workerToday)
        val grp = context.groups.find { it.optString("id") == ctx.group } ?: return
        val version = row.takeIf { it.optString("running_group_id") == grp.getString("id") }?.optLong("version")?.takeIf { it > 0 }
        vm.newEntry(greenhouseId, grp.getString("season_id"), version)
    }
    fun runEnd() { runPhase = 0; runIds = ""; runSaved = ""; runSkipped = ""; runNotReady = ""; runIndex = 0; runPendingId = "" }
    fun runAdvance() {
        val next = runIndex + 1
        if (next < runList.size) {
            runIndex = next
            runPhase = 1
            runOpen(runList[next])
        } else runPhase = 3
    }
    fun runStart() {
        val (ready, notReady) = nutritionRunTargets(context, workerToday)
        if (ready.isEmpty()) return
        recordSheet = false
        runIds = ready.joinToString(",") { it.getString("id") }
        runNotReady = notReady.joinToString("|") { it.optString("name") }
        runSaved = ""
        runSkipped = ""
        runIndex = 0
        runPhase = 1
        runOpen(ready.first().getString("id"))
    }
    LaunchedEffect(runPhase, activity.entry == null) {
        val live = vm.state.value
        if (runPhase == 2 && live.entry == null && !live.busy) {
            runSaved = listOf(runSaved, runPendingId).filter { it.isNotBlank() }.joinToString(",")
            runAdvance()
        } else if (runPhase == 1 && live.entry == null && !live.busy) runEnd() // the worker left the form
    }
    LaunchedEffect(runPhase) {
        if (runPhase == 4) {
            for (id in runSaved.split(',').filter { it.isNotBlank() }) {
                val row = vm.state.value.records.find { it.id == id } ?: continue
                vm.open(row)
                vm.queueEntry()
                kotlinx.coroutines.withTimeoutOrNull(15_000) { vm.state.first { it.entry == null && !it.busy } } ?: vm.discard()
            }
            runEnd()
        }
    }
    BackHandler(enabled = runPhase == 3) { runEnd() }
    BackHandler(enabled = runPhase == 4) { /* Each queued record is being saved; wait for the local persistence boundary. */ }
    val nutritionForm: com.inofarm.jogja.feature.activities.EntryRun? = if (runPhase == 1 && runList.isNotEmpty()) {
        val names = runList.map { id -> context.greenhouses.find { it.optString("id") == id }?.optString("name").orEmpty() }
        com.inofarm.jogja.feature.activities.EntryRun(runIndex + 1, names, nutritionMainLabel(runIndex + 1, names),
            onSkip = {
                runSkipped = listOf(runSkipped, names[runIndex]).filter { it.isNotBlank() }.joinToString("|")
                vm.discard()
                runAdvance()
            },
            onMain = {
                val entry = vm.state.value.entry
                if (entry != null) {
                    if (entry.validation().isNotEmpty()) vm.reviewEntry()
                    else {
                        runPendingId = entry.id
                        runPhase = 2
                        vm.saveEntryAndClose()
                    }
                }
            })
    } else null
    if (!manager) contextSheet?.let { destination ->
        WorkerContextSheet(context, HomeContext(gh, season, group), when (destination) {
            "harvest" -> "Catat panen"
            "activity" -> "Catat kegiatan"
            "measurement" -> "Catat pengukuran"
            else -> null
        }, onSelect = ::setWorkerContext, onClose = { contextSheet = null }, onContinue = { recordWorker(destination) }, onSync = onSync,
            botanicalWorker = true)
    }
    val queueReview: (com.inofarm.jogja.core.database.QueuedOperation) -> Unit = { op ->
        queueReviewError = null
        queueReviewOperation = op.id
        // Leaving the dashboard and the rekap list first, or they would cover where the item opens.
        measurementOpen = false; measurementFocus = null; harvestRecapList = false
        val kind = op.envelope.optString("entity_type")
        val destination = queueHistory[kind]
        if (manager) showOutbox = false
        when {
            destination != null -> {
                queueOpening = true
                destination.select(op.entityId) { error ->
                    queueOpening = false
                    queueReviewError = error
                    // A worker's sheet stays open on failure so the reason is visible, and returns after the detail closes.
                    if (!manager && error == null) { showOutbox = false; detailFromOutbox = true }
                }
            }
            manager && kind in investmentQueueKinds -> investments.vm.select(op.entityId,fromQueue=true)
            manager && kind == "season_report" -> reports.vm.select(op.entityId)
            manager && kind == "planting_groups" -> {
                val parent = context.groups.find { it.optString("id") == op.entityId }
                harvestProgressGroup = parent?.optString("id")
                harvestProgressGreenhouse = context.seasons.find {
                    it.optString("id") == parent?.optString("season_id")
                }?.optString("greenhouse_id")
                historyChip = "harvest"
                tab = 5
                harvestProgressOpen = true
            }
            manager && kind in setOf("activity_review", "harvest_review") -> {
                reviewKind = ReviewKind.entries.first { it.operationKind == kind }
                reviewActivity = op.envelope.getJSONObject("payload").getString(reviewKind.parentKey)
                tab = 1
            }
        }
    }
    val queueCanReview: (com.inofarm.jogja.core.database.QueuedOperation) -> Boolean = { op ->
        val kind = op.envelope.optString("entity_type")
        kind in queueHistory || manager && (kind in investmentQueueKinds || kind in setOf("season_report", "activity_review", "harvest_review", "planting_groups"))
    }
    val queueScreen: @Composable () -> Unit = {
        QueueScreen(activity, context, sessionExpired, queueReviewOperation, queueReviewError, queueOpening, vm::reload,
            onReview = queueReview,
            canReview = queueCanReview, focusOperation = queueFocus,
            onSendNow = onSync,
            title = "Belum terkirim", worker = !manager,
            onClose = { showOutbox = false; queueFocus = null })
    }
    val unsent = activity.queue.count { it.state != "ACCEPTED" && it.state != "SUPERSEDED" }
    // Manager recording asks only for the greenhouse; season and planting follow from it (see recordingTarget).
    fun recordManagerIn(greenhouseId: String?, choice: RecordChoice) {
        val destination = when (choice) { RecordChoice.HARVEST -> "harvest"; RecordChoice.MEASUREMENT -> "measurement"; else -> "activity" }
        val ready = context.recordingTarget(greenhouseId, workerToday) as? com.inofarm.jogja.feature.context.RecordingTarget.Ready
        if (ready == null) {
            entryGreenhouse = greenhouseId
            entrySeason = null
            entryGroup = null
            managerRecording = destination
            return
        }
        val id = ready.greenhouse.getString("id")
        val plantingGroup = ready.group.getString("id")
        val version = ready.greenhouse.takeIf { it.optString("running_group_id") == plantingGroup }?.optLong("version")?.takeIf { it > 0 }
        if (destination == "harvest") harvestVm.new(id, plantingGroup, version, companionOf(id, plantingGroup))
        else vm.newEntry(id, ready.season.getString("id"), version)
    }
    // A spend record (cost sheet line, or a Belanja draft) opens the Belanja form; older payments keep their form.
    fun openExpense(record: LocalRecord, replace: Boolean) {
        // A payment made by Catat aset (Fase 2) is corrected through its asset, which carries price and date for both.
        if (record.body.optInt("asset_purchase") == 1) {
            val asset = context.assets.firstOrNull { it.optString("expense_id") == record.id }?.optString("id")
            val stored = asset?.let { id -> runCatching { runtime.store.record(session.scope.key, id) }.getOrNull() }
            if (stored != null) buyVm.open(stored, false)
            return
        }
        if (com.inofarm.jogja.feature.expenses.SpendRepository.isSpend(record)) spendVm.open(record, replace) else financialVm.open(record, replace)
    }
    // An asset bought through Catat aset (or its draft) opens that form; older assets keep theirs.
    fun openAsset(record: LocalRecord, replace: Boolean) {
        if (com.inofarm.jogja.feature.assets.AssetRepository.isBuy(record)) buyVm.open(record, replace) else asset.vm.open(record, replace)
    }
    // "Mulai musim dulu" in Catat belanja: the running season's page, or Buat musim when none runs.
    fun openSeasonsForSpend() {
        val running = com.inofarm.jogja.feature.expenses.SpendOptions.runningSeasons(farmSeasons?.list?.seasons.orEmpty()).firstOrNull()
        spendVm.cancel()
        gh = null; periodReview = false; tab = 0
        onFarmSeasonNav(if (running != null) com.inofarm.jogja.feature.farmseason.FarmSeasonNav().openSeason(running.id)
            else com.inofarm.jogja.feature.farmseason.FarmSeasonNav().startCreate())
    }
    // Catat belanja (Fase 1): the greenhouse from the sheet or the page when it is in a running season, else the form asks.
    fun startSpend(target: String?, farmSeasonId: String?) {
        val seasons = farmSeasons?.list?.seasons
        if (seasons == null) spendVm.new(target.orEmpty(), "")
        else {
            val eligible = com.inofarm.jogja.feature.expenses.SpendOptions.eligibleGreenhouses(seasons, context.greenhouses)
            // A season picked in the sheet wins: the greenhouse is kept only when it belongs to that season, as for a sale.
            val preferred = if (farmSeasonId == null) target else target?.takeIf { id -> eligible.any { it.id == id && it.farmSeasonId == farmSeasonId } }
            val (greenhouse, season) = com.inofarm.jogja.feature.expenses.SpendOptions.start(eligible, seasons, preferred, farmSeasonId ?: recordFarmSeason)
            spendVm.new(greenhouse, season)
        }
    }
    val buySeasons = farmSeasons?.list?.seasons.orEmpty().filter { it.open }
    val seasonPick = com.inofarm.jogja.feature.farmseason.RecordSeasonPick
    fun buySeason(id: String?, target: String?) = if (!id.isNullOrBlank()) buySeasons.find { it.id == id }
        else buySeasons.find { farm -> farm.members.any { it.open && it.greenhouseId == target } }
            ?: seasonPick.default(buySeasons, recordFarmSeason)
    val assetSeason = buy.draft?.takeUnless { buy.locked }?.let { buySeason(it.farmSeasonId, it.greenhouseId) }
    val assetGreenhouses = if (buy.locked) context.greenhouses else seasonPick.greenhouses(assetSeason, context.greenhouses)
    fun startBuy(target: String?, seasonId: String) {
        val farm = buySeason(seasonId, target)
        val eligible = seasonPick.greenhouses(farm, context.greenhouses)
        batchVm.new(seasonPick.keepGreenhouse(farm, target) ?: eligible.singleOrNull()?.optString("id").orEmpty(), farm?.id.orEmpty())
    }
    fun startRecord(choice: RecordChoice, pickedGreenhouse: String? = null, farmSeasonId: String? = null) {
        farmSeasonId?.let { recordFarmSeason = it }
        recordSheet = false
        if (!manager) return recordWorkerIn(pickedGreenhouse ?: gh, choice)
        val target = pickedGreenhouse ?: gh ?: lastGreenhouse ?: context.greenhouses.singleOrNull()?.optString("id")
        when (choice) {
            RecordChoice.ACTIVITY, RecordChoice.MEASUREMENT, RecordChoice.HARVEST -> recordManagerIn(target, choice)
            RecordChoice.EXPENSE -> vcVm.new(target.orEmpty(), farmSeasonId.orEmpty())
            RecordChoice.SALE -> {
                // Fase 4: a sale belongs to a running farm season (the one picked in the sheet, else the newest); its lines may
                // come from any member greenhouse. Before the season list is read the older one-greenhouse sale form opens.
                val farm = com.inofarm.jogja.feature.farmseason.RecordSeasonPick.default(farmSeasons?.list?.seasons.orEmpty(), recordFarmSeason)
                if (farm != null) saleVm.newFarm(farm.id, com.inofarm.jogja.feature.farmseason.RecordSeasonPick.keepGreenhouse(farm, target)
                    ?: com.inofarm.jogja.feature.farmseason.RecordSeasonPick.greenhouses(farm, context.greenhouses).firstOrNull()?.optString("id").orEmpty())
                else if (target != null) saleVm.new(target)
                else { moneyPickFrom = ""; moneyPick = "sale" }
            }
        }
    }
    moneyPick?.let { kind ->
        FarmPicker(
            title = "Pilih greenhouse",
            options = context.greenhouses.filter { it.optBoolean("active", true) }.map { FarmOption(it.getString("id"), it.getString("name")) },
            selected = moneyPickFrom,
            optionTag = { "record-greenhouse-$it" },
            onDismiss = { moneyPick = null },
            onSelect = { id ->
                moneyPick = null
                saleVm.new(id)
            },
            sheet = true
        )
    }
    // Buat musim draws edge to edge with its own insets, as the greenhouse wizard does, so it is a full-screen dialog.
    if (manager && farmSeasonNav.create) com.inofarm.jogja.core.design.FarmFullScreenDialog(onDismissRequest = {}) {
        com.inofarm.jogja.feature.farmseason.CreateFarmSeasonScreen(session, ticket, runtime.farmSeasons, context.greenhouses,
            farmSeasons?.list?.seasons.orEmpty(), setOfNotNull(farmSeasonNav.createFor),
            admin = runtime.admin, onGreenhousesChanged = farmSeasonChanged,
            onClose = { onFarmSeasonNav(farmSeasonNav.back()) },
            onSaved = { saved ->
                tab = 0; gh = null; periodReview = false
                onFarmSeasonNav(farmSeasonNav.saved(saved.id))
                farmSeasonChanged()
            })
    }
    addToSeason?.let { id ->
        if (manager) com.inofarm.jogja.feature.farmseason.AddToSeasonFlow(session, ticket, runtime.farmSeasons, id,
            farmSeasons?.list?.seasons.orEmpty(), context.greenhouses, onDismiss = { addToSeason = null }, onChanged = farmSeasonChanged)
    }
    // Master names for an entry reopened from Catat when the day already has one (revisi 11 Des 2026).
    SideEffect {
        vm.entryNames = Pair({ id: String -> context.materials.find { it.optString("id") == id }?.optString("name") },
            { id: String -> context.units.find { it.optString("id") == id }?.optString("name") })
    }
    var expenseSheet by rememberSaveable(session.scope.key) { mutableStateOf(false) }
    if (expenseSheet && manager) {
        val farm = seasonPick.default(buySeasons, recordFarmSeason)
        val target = seasonPick.keepGreenhouse(farm, lastGreenhouse)
            ?: seasonPick.greenhouses(farm, context.greenhouses).singleOrNull()?.optString("id")
        ExpenseShortcutSheet(
            close = { expenseSheet = false },
            supplies = { expenseSheet = false; vcVm.new(target.orEmpty(), farm?.id.orEmpty()) },
            asset = { expenseSheet = false; startBuy(target, farm?.id.orEmpty()) })
    }
    if (recordSheet && manager) {
        val farms = farmSeasons?.list?.seasons
        val houses = remember(context, farms, workerToday) { recordHouses(context, farms, workerToday) }
        ManagerRecordSheet(houses, gh ?: lastGreenhouse, recordFarmSeason,
            onDismiss = { recordSheet = false },
            onPick = { choice, house -> startRecord(choice, house.id, house.seasonId) },
            onAsset = { house ->
                recordSheet = false
                recordFarmSeason = house.seasonId
                startBuy(house.id, house.seasonId.orEmpty())
            },
            onOpenSeason = { id ->
                recordSheet = false
                tab = 0
                gh = null
                onFarmSeasonNav(if (id == null) farmSeasonNav.startCreate() else farmSeasonNav.openSeason(id))
            },
            onSow = { id -> recordSheet = false; onStartPlanting(id) })
    } else if (recordSheet) WorkerBotanicalTheme(true) {
        val active = context.greenhouses.filter { it.optBoolean("active", true) }
        val target = WorkerRecordTarget(active, gh ?: lastGreenhouse ?: active.singleOrNull()?.optString("id"),
            caption = { id -> context.recordingTarget(id, workerToday).caption(false) },
            onPick = { choice, id -> startRecord(choice, id) },
            onNutritionRun = if (nutritionRunTargets(context, workerToday).first.isNotEmpty()) ::runStart else null)
        val houses = recordHouses(context, null, workerToday).map { house ->
            val recording = context.recordingTarget(house.id, workerToday)
            val closed = context.seasons.any { it.optString("greenhouse_id") == house.id && it.optString("status") == "closed" }
            val warning = when {
                recording is RecordingTarget.Ready -> null
                recording is RecordingTarget.NotPlanted && recording.season == null && closed ->
                    "Musim greenhouse ini sudah ditutup. Pengelola perlu membuka musim sebelum pencatatan."
                else -> target.caption(house.id)
            }
            house.copy(warning = warning)
        }
        ManagerRecordSheet(houses, target.chosen, null, { recordSheet = false },
            onPick = { choice, house -> target.onPick(choice, house.id) }, onAsset = {}, onOpenSeason = {}, onSow = {},
            worker = true, onNutritionRun = target.onNutritionRun)
    }
    if (showOutbox && manager) {
        val byId = remember(activity.records) { activity.records.associateBy { it.id } }
        QueueSheet(activity.queue, byId::get, activity.queueLoaded, activity.queueLoadError, context, sessionExpired, queueOpening, queueReviewError, { showOutbox = false; queueFocus = null; queueReviewError = null }, vm::reload, onSync, queueCanReview, queueReview) { op ->
            val ticketNow = runtime.vault.generation
            val record = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runtime.store.record(session.scope.key, op.entityId) }
            check(runtime.vault.matches(ticketNow, session.scope)) { "Akun berubah. Coba lagi." }
            if (record != null) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runtime.store.discardRejected(session.scope.key, record.id, record.revision) }
            vm.reload()
        }
    } else if (showOutbox) WorkerBotanicalTheme(true) {
        BotanicalSheet(false, { showOutbox = false; queueFocus = null }, allowSwipeDismiss = true) {
            Box(Modifier.fillMaxHeight(.92f).padding(horizontal = 20.dp)) { queueScreen() }
        }
    }
    val translucentNavigation = false
    val wibNow = remember { java.time.ZonedDateTime.now(java.time.ZoneId.of("Asia/Jakarta")) }
    val shellBars = remember { ShellBars() }
    var financeRoot by remember { mutableIntStateOf(0) }
    val workerHouseName = selectedGreenhouse?.optString("name").orEmpty()
    val houseNameInContent = !manager && workerHouseName.length > 24 &&
        (LocalDensity.current.fontScale > 1.3f || LocalConfiguration.current.screenHeightDp < 400)
    val managerBar: ManagerBar? = if (!manager) when {
        activity.draft != null || activity.entry != null || harvest.draft != null || runPhase >= 3 -> null
        attachment.parent != null -> null
        history.comparison != null -> ManagerBar("Bandingkan catatan", null, historyVm::closeComparison,
            "Kembali ke detail catatan", backTag = "worker-conflict-back")
        harvestHistory.comparison != null -> ManagerBar("Bandingkan catatan", null, harvestHistoryVm::closeComparison,
            "Kembali ke detail catatan", backTag = "worker-conflict-back")
        history.selected != null -> ManagerBar("Detail kegiatan", null, historyVm::close,
            "Kembali", backTag = "worker-record-detail-back")
        harvestHistory.selected != null -> ManagerBar("Detail panen", null, harvestHistoryVm::close,
            "Kembali", backTag = "worker-record-detail-back")
        harvestProgressOpen -> ManagerBar("Progres panen", null, { harvestProgressOpen = false },
            "Kembali", backTag = "worker-progress-back")
        tab == 0 && !correctionsOpen && !harvestProgressOpen && selectedGreenhouse == null -> ManagerBar("${greetingForWib(wibNow.hour, wibNow.minute)}, ${session.name.trim().substringBefore(' ')}",
            dateLabel(wibNow.toLocalDate()), null)
        tab == 0 && correctionsOpen -> ManagerBar("Perlu diperbaiki", null, { correctionsOpen = false }, "Kembali ke Beranda")
        tab == 0 && !harvestProgressOpen && selectedGreenhouse != null ->
            ManagerBar(if (houseNameInContent) "Greenhouse" else workerHouseName, null,
            { setWorkerContext(HomeContext()) }, "Kembali ke semua greenhouse")
        tab == 5 -> ManagerBar("Riwayat", null, null)
        else -> null
    } else shellBars.top ?: when {
        tab == 0 && gh != null -> {
            val view = com.inofarm.jogja.feature.managerhome.houseView(gh!!, homeSnapshot?.selected ?: greenhouseOpening.card(gh), homeSnapshot?.detail, managerHome.measurement, context, workerToday, null, null)
            with(com.inofarm.jogja.feature.managerhome.HouseHeading) { ManagerBar(title(view), null,
                onBack = { houseFrom?.let { tab = it }; gh = null; periodReview = false; if (farmSeasonNav.from != null) onFarmSeasonNav(farmSeasonNav.backFromGreenhouse()) },
                badge = badge(view)) }
        }
        tab == 0 -> ManagerBar(greetingForWib(wibNow.hour, wibNow.minute), dateLabel(wibNow.toLocalDate()), null)
        tab == 5 -> ManagerBar("Riwayat", null, null, theme = true)
        tab == 4 -> ManagerBar("Keuangan", null, null, theme = true)
        tab == 6 -> ManagerBar("Kelola", null, null)
        tab == 1 -> ManagerBar("Cek catatan pekerja", null, { if (reviewActivity != null) reviewActivity = null else tab = 0 },
            if (reviewActivity != null) "Kembali ke daftar" else "Kembali ke Beranda")
        else -> null
    }
    val snackbar = remember { SnackbarHostState() }
    // A worker's save message belongs to the screen the form returned to, so it shows there and clears itself.
    val savedMessage = if (manager || activity.draft != null || activity.entry != null || harvest.draft != null) null else activity.message ?: harvest.message
    LaunchedEffect(savedMessage) {
        if (savedMessage != null) {
            snackbar.showSnackbar(savedMessage)
            vm.clearMessage()
            harvestVm.clearMessage()
        }
    }
    // Pengelola: once a form closes after Simpan, its result ("Tersimpan.", or why it is still queued)
    // shows here; before, nothing confirmed the save (QA 28 Nov 2026).
    // Which list holds the record, so the snackbar's "Lihat" can open it (UI audit 28 Nov 2026, U6 M4).
    val managerSavedWhere = if (!manager) null else listOfNotNull(
        activity.message.takeIf { activity.draft == null && activity.entry == null }?.let { it to "activity" },
        harvest.message.takeIf { harvest.draft == null }?.let { it to "harvest" },
        sale.message.takeIf { sale.draft == null }?.let { it to "finance" },
        financial.message.takeIf { financial.draft == null }?.let { it to "finance" },
        spend.message.takeIf { spend.draft == null }?.let { it to "finance" },
        vc.message.takeIf { vc.batch == null }?.let { it to "finance" },
        buy.message.takeIf { buy.draft == null }?.let { it to "finance" },
        batch.message.takeIf { batch.items == null }?.let { it to "finance" },
        asset.entry.message.takeIf { asset.entry.draft == null }?.let { it to "finance" },
    ).firstOrNull()
    val managerSaved = managerSavedWhere?.first
    LaunchedEffect(managerSaved) {
        if (managerSavedWhere != null) {
            val (text, where) = managerSavedWhere
            // A save the server accepted answers with the confirm buzz; a queued or refused one stays quiet.
            val accepted = text.startsWith("Tersimpan")
            if (accepted) haptics.confirm()
            // Show first, then clear: clearing first changes the key and cancels this effect before the snackbar shows.
            // A refusal stays until dismissed: a short snackbar vanished before it could be read (QA 4 Dec 2026).
            val result = snackbar.showSnackbar(text, actionLabel = "Lihat", duration = if (accepted) SnackbarDuration.Short else SnackbarDuration.Long)
            vm.clearMessage(); harvestVm.clearMessage(); saleVm.clearMessage(); financialVm.clearMessage(); spendVm.clearMessage(); vcVm.clearMessage(); buyVm.clearMessage(); batchVm.clearMessage(); asset.vm.clearMessage()
            if (result == SnackbarResult.ActionPerformed) when (where) {
                "activity", "harvest" -> { historyChip = where; tab = 5 }
                else -> tab = 4
            }
        }
    }
    var manageBuyers by rememberSaveable(session.scope.key) { mutableStateOf(false) }
    if (manager && manageBuyers) FarmFullScreenDialog({ manageBuyers = false }) {
        BackHandler { manageBuyers = false }
        Box(Modifier.fillMaxSize().background(botanical.background).safeDrawingPadding().imePadding()) {
            com.inofarm.jogja.feature.customers.CustomerListScreen(session, ticket, customerRepository) { manageBuyers = false }
        }
    }
    val manageOverview = manager && tab == 6 && showNavigation
    val homeOverview = manager && tab == 0 && gh == null && showNavigation && !measurementOpen
    val workerOverview = !manager && tab == 0 && selectedGreenhouse == null && !correctionsOpen && showNavigation
    val workerActivityForm = !manager && (activity.draft != null || activity.entry != null)
    val workerHarvestForm = !manager && harvest.draft != null
    val workerNutritionReview = !manager && runPhase in 3..4
    val workerHistory = !manager && (tab == 5 || history.selected != null || harvestHistory.selected != null || attachment.parent != null)
    val workerReviewPages = !manager && (correctionsOpen || harvestProgressOpen)
    val pageInset = when {
        homeOverview || manageOverview -> 0.dp
        workerOverview -> 20.dp
        else -> FarmSpace.Page
    }
    var profile by rememberSaveable(session.scope.key) { mutableStateOf(false) }
    if (manager && profile) ManagerAccount(session.name, writing, { profile = false }, { profile = false; onLogout() })
    Scaffold(
        containerColor = if (manager || workerOverview || workerActivityForm || workerHarvestForm || workerNutritionReview || workerHistory || workerReviewPages ||
            (showNavigation && tab == 0 && selectedGreenhouse != null)) botanical.background else MaterialTheme.colorScheme.background,
        contentWindowInsets=WindowInsets.safeDrawing,snackbarHost={
            WorkerBotanicalTheme(!manager) { SnackbarHost(snackbar) { data -> FarmSnackbar(data) } }
        },topBar={ Column(
            // The header sits on the page itself, not on a cream band (mockup 29 Nov 2026).
            Modifier.fillMaxWidth()
                .background(when {
                    homeOverview || workerOverview -> botanical.variant
                    workerActivityForm || workerHarvestForm || workerNutritionReview -> botanical.background
                    manageOverview || (!manager && showNavigation) -> botanical.background
                    else -> MaterialTheme.colorScheme.background
                })
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = if (manageOverview) 0.dp else FarmSpace.Page)
        ) {
        if (manageOverview) com.inofarm.jogja.feature.admin.ManagerTitle("Kelola", session.name) { profile = true }
        else if (managerFormOpen || financePageOpen || homeOverview || workerActivityForm || workerHarvestForm || workerNutritionReview) Unit
        else if((attachment.parent!=null && (ime || LocalDensity.current.fontScale>1.5f || LocalConfiguration.current.screenHeightDp<400)) || (ime && (investments.state.scenarioDraft!=null || investments.state.reportDraft!=null || investments.state.cancelReason!=null || reports.state.draft!=null || (!manager && (asset.entry.draft!=null || sale.draft!=null || activity.draft!=null || activity.entry!=null || harvest.draft!=null || financial.draft!=null))))) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) { Text(if(attachment.parent!=null) "Lampiran" else if(investments.state.active) "Investasi" else if(reports.state.draft!=null) "Evaluasi" else if(asset.entry.draft!=null) "Aset" else if(sale.draft!=null) "Penjualan" else if(financial.draft!=null && LocalDensity.current.fontScale>1.5f) "Isian" else if(financial.draft!=null) "Catat ${financial.draft.kind.label}" else if(harvest.draft!=null) "Catat panen" else "Catat kegiatan",Modifier.weight(1f),style=MaterialTheme.typography.titleMedium);TextButton(onClick={keyboard?.hide();if(attachment.parent!=null) {if(attachment.selected!=null) attachmentVm.closeSelected() else attachmentVm.close()} else if(investments.state.active) investments.vm.back() else if(reports.state.draft!=null) reports.vm.back() else if(asset.entry.draft!=null) asset.vm.saveAndClose() else if(sale.draft!=null) saleVm.saveAndClose() else if(financial.draft!=null) financialVm.saveAndClose() else if(harvest.draft!=null) harvestVm.saveAndClose() else vm.saveAndClose()},enabled=!writing) {Text(if(attachment.parent!=null) "Kembali" else if(manager) "Batal" else "Simpan draf")} }
        } else {
            FinanceToolbar(session, context.loading, writing, sessionExpired, onLogout, onAdmin,
                unsent = unsent, onUnsent = { queueFocus = null; showOutbox = true }, bar = managerBar,
                workerBotanical = !manager && (showNavigation || managerBar != null), workerOverview = workerOverview)
        }
    } },bottomBar={
        if (showNavigation) {
            val internalTabs = if (manager) ManagerScreenIds else WorkerScreenIds
            val selectTab: (Int) -> Unit = { index ->
                if (!queueOpening) {
                    val target = internalTabs[index]
                    queueFocus = null
                    if (target != tab) { showOutbox = false; reviewActivity = null }
                    // Riwayat from the dock always starts unfiltered, so an old filter never hides today's records.
                    if (manager && target == 5) historyPick = com.inofarm.jogja.feature.history.HistoryPick()
                    // Tapping the tab you are on returns it to its first page (UI audit 28 Nov 2026, U1).
                    else if (manager) when (target) {
                        0 -> { gh = null; periodReview = false; onFarmSeasonNav(com.inofarm.jogja.feature.farmseason.FarmSeasonNav()) }
                        4 -> financeRoot++
                    }
                    correctionsOpen = false
                    tab = target
                }
            }
            if (manager) ManagerNavigation(navIndex(tab), selectTab, { recordSheet = true }, !writing)
            else WorkerNavigation(navIndex(tab), selectTab, { recordSheet = true }, !writing)
        }
    }) { padding ->
        val systemBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val contentPadding = if (translucentNavigation) {
            PaddingValues(start = padding.calculateStartPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
                end = padding.calculateEndPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
                top = padding.calculateTopPadding(), bottom = systemBottom)
        } else if (managerFormOpen) PaddingValues(top = padding.calculateTopPadding()) else padding
        // A manager form paints its own bar behind the system navigation, so it keeps the bottom inset.
        Box(Modifier.fillMaxSize().padding(contentPadding).consumeWindowInsets(if (managerFormOpen) contentPadding else padding).imePadding().padding(horizontal = pageInset),
            contentAlignment = Alignment.TopCenter) {
        // The Catat button grows with the font, so a worker's list keeps more room behind it at large sizes.
        val recordInset = 8.dp
        CompositionLocalProvider(LocalFarmListBottomInset provides recordInset, LocalShellBars provides shellBars.takeIf { manager },
            com.inofarm.jogja.feature.expenses.LocalHouseVariety provides { id ->
                val open = context.seasons.filter { it.optString("greenhouse_id") == id && it.optString("status") == "open" }.map { it.optString("id") }
                context.groups.filter { it.optString("season_id") in open && it.optBoolean("active", true) }.sortedBy { it.optString("sowing_date") }
                    .mapNotNull { com.inofarm.jogja.feature.harvest.varietyName(context, it) }.distinct().joinToString(" dan ").ifBlank { null }
            },
            com.inofarm.jogja.feature.history.LocalRecordLinks provides remember(session.scope.key, context) { com.inofarm.jogja.feature.history.RecordLinks(
                house = { id, section ->
                    val from = tab
                    historyVm.close(); harvestHistoryVm.close(); expenseHistoryVm.close(); saleHistoryVm.close(); asset.historyVm.close()
                    houseOpens = id to section; tab = 0; gh = id; houseFrom = from.takeIf { it != 0 && it != 1 }; periodReview = false
                },
                review = { record ->
                    val kind = if (record.kind == "harvest") ReviewKind.HARVEST else ReviewKind.ACTIVITY
                    historyVm.close(); harvestHistoryVm.close()
                    reviewKind = kind; reviewActivity = record.id; tab = 1
                },
                settle = { record -> saleVm.settle(record, saleStock(context)); saleHistoryVm.close() }) },
            LocalShellInset provides if (manager && !homeOverview && !manageOverview) FarmSpace.Page else 0.dp) {
        // Built when the run or its records change, not on every recomposition of the shell.
        val runItems = remember(runSaved, activity.records, context.greenhouses) {
            runSaved.split(',').filter { it.isNotBlank() }.mapNotNull { id ->
                activity.records.find { it.id == id }?.let { record ->
                    val draft = com.inofarm.jogja.feature.activities.domain.EntryDraft.from(record.body)
                    fun value(text: String) = text.replace('.', ',')
                    NutritionRunItem(context.greenhouses.find { it.optString("id") == record.greenhouseId }?.optString("name") ?: "Greenhouse",
                        draft.measurements.filter { it.filled }.joinToString(" · ") { m ->
                            listOfNotNull(m.ec.takeIf { it.isNotBlank() }?.let { "EC ${value(it)} mS/cm" },
                                m.ppm.takeIf { it.isNotBlank() }?.let { "PPM ${value(it)} ppm" },
                                m.ph.takeIf { it.isNotBlank() }?.let { "pH ${value(it)}" }).joinToString(" · ")
                        })
                }
            }
        }
        // A form stays visible while its save runs, so touches are held until the save has settled.
        val saving = batch.busy || vc.busy || asset.entry.busy || sale.busy || activity.busy || harvest.busy || financial.busy || spend.busy || buy.busy || runPhase == 4
        val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
        LaunchedEffect(saving) { if (saving) focusManager.clearFocus() }
        FarmDestinationMotion(destination, tab, Modifier.widthIn(max = 900.dp).fillMaxSize().holdTouches(saving), { backPreview }, { backFromLeft }) {
            when {
                session.role==UserRole.MANAGER && investments.state.active -> InvestmentScreen(investments,context,returnToQueue=tab==1)
                session.role==UserRole.MANAGER && reports.state.active -> SeasonReportScreen(reports,context,returnToQueue=tab==1)
                attachment.parent != null -> WorkerBotanicalTheme(!manager) {
                    AttachmentScreen(session, context, attachment, attachmentVm, ticket)
                }
                // Phase 4 keeps the review on screen; its main button reports the sending in place.
                runPhase == 3 || runPhase == 4 -> WorkerBotanicalTheme(workerNutritionReview) {
                    NutritionRunReview(
                        saved = runItems,
                        skipped = runSkipped.split('|').filter { it.isNotBlank() }, notReady = runNotReady.split('|').filter { it.isNotBlank() },
                        busy = activity.busy || runPhase == 4, onExit = { runEnd() }, onSend = { runPhase = 4 })
                }
                session.role==UserRole.MANAGER && asset.entry.draft!=null -> if(asset.entry.reviewing) FarmReviewEntrance { AssetReview(asset.entry.draft,context,asset.entry.busy,asset.vm::backToForm,asset.vm::queue) } else AssetForm(asset.entry,context,asset.vm)
                session.role==UserRole.MANAGER && asset.history.selected!=null -> HistoryScreen(session,context,asset.history,asset.historyVm,activity.queue,onEdit={record,replace -> openAsset(record,replace);asset.historyVm.close()},kind=OperationalKind.ASSET,returnToQueue=tab==1)
                session.role==UserRole.MANAGER && asset.depreciation.selected!=null -> HistoryScreen(session,context,asset.depreciation,asset.depreciationVm,activity.queue,onEdit={record,replace -> asset.vm.open(record,replace);asset.depreciationVm.close()},kind=OperationalKind.DEPRECIATION,returnToQueue=tab==1)
                activity.entry != null -> WorkerBotanicalTheme(workerActivityForm) {
                    if (activity.reviewing) FarmReviewEntrance { com.inofarm.jogja.feature.activities.EntryReview(activity, context, vm, worker = !manager) }
                    else com.inofarm.jogja.feature.activities.EntryForm(activity, context, vm, worker = !manager, run = nutritionForm)
                }
                activity.draft != null -> WorkerBotanicalTheme(workerActivityForm) {
                    if (activity.reviewing) FarmReviewEntrance { ActivityReview(activity.draft, context, activity.busy, vm::backToForm, vm::queue, worker = !manager, message = activity.message) }
                    else ActivityForm(activity, context, vm, worker = !manager)
                }
                harvest.draft != null -> WorkerBotanicalTheme(workerHarvestForm) {
                    if (harvest.reviewing) FarmReviewEntrance {
                        HarvestReview(harvest.draft, context, harvest.busy, harvestVm::backToForm, harvestVm::queue,
                            worker = !manager, message = harvest.message)
                    } else HarvestForm(harvest, context, harvestVm, worker = !manager)
                }
                session.role==UserRole.MANAGER && sale.draft!=null -> if(sale.reviewing) FarmReviewEntrance { SaleReview(sale.draft,context,sale.busy,saleVm::backToForm,saleVm::queue,sale.credit) } else SaleForm(sale,context,saleVm,
                    buyerSearch = { type, q -> customerRepository.search(session, ticket, type, q) },
                    consumerPrices = { consumerPriceRepository.list(session, ticket).map { org.json.JSONObject().put("variety_name", it.varietyName).put("quality", it.quality).put("price_per_kg", it.pricePerKg) } },
                    pastSales = { runtime.sales.pastSales(session, ticket) },
                    onHarvest = { val house = sale.draft.greenhouseId; saleVm.cancel(); startRecord(RecordChoice.HARVEST, house.ifBlank { null }) })
                session.role==UserRole.MANAGER && saleHistory.selected!=null -> HistoryScreen(session,context,saleHistory,saleHistoryVm,activity.queue,onEdit={record,replace -> saleVm.open(record,replace,saleStock(context));saleHistoryVm.close()},kind=OperationalKind.SALE,returnToQueue=tab==1)
                session.role==UserRole.MANAGER && financial.draft!=null -> if(financial.reviewing) FarmReviewEntrance { FinancialReview(financial.draft,context,financial.busy,financialVm::backToForm,financialVm::queue,financial.message) } else FinancialForm(financial,context,financialVm)
                session.role==UserRole.MANAGER && spend.draft!=null -> if(spend.reviewing) FarmReviewEntrance { com.inofarm.jogja.feature.expenses.SpendReview(spend,farmSeasons?.list?.seasons,context.greenhouses,spendVm::backToForm,spendVm::queue) }
                    else com.inofarm.jogja.feature.expenses.SpendForm(spend,spendVm,farmSeasons?.list?.seasons,farmSeasons?.loading == true,context.greenhouses,
                        onOpenSeasons = { openSeasonsForSpend() }, onRetrySeasons = { managerRefresh++ })
                session.role==UserRole.MANAGER && vc.batch!=null -> if(vc.reviewing) FarmReviewEntrance { com.inofarm.jogja.feature.expenses.VcBatchReview(vc,vcVm,farmSeasons?.list?.seasons,context.greenhouses) }
                    else com.inofarm.jogja.feature.expenses.VcBatchForm(vc,vcVm,farmSeasons?.list?.seasons,context.greenhouses)
                session.role==UserRole.MANAGER && batch.items!=null -> {
                    val eligible = com.inofarm.jogja.feature.expenses.SpendOptions.eligibleGreenhouses(farmSeasons?.list?.seasons.orEmpty(), context.greenhouses)
                    if(batch.reviewing) FarmReviewEntrance { com.inofarm.jogja.feature.assets.AssetBatchReview(batch, batchVm, eligible) }
                    else com.inofarm.jogja.feature.assets.AssetBatchForm(batch, batchVm, eligible)
                }
                session.role==UserRole.MANAGER && buy.draft!=null -> if(buy.reviewing) FarmReviewEntrance { com.inofarm.jogja.feature.assets.AssetBuyReview(buy,assetGreenhouses,buyVm::backToForm,buyVm::queue) }
                    else com.inofarm.jogja.feature.assets.AssetBuyForm(buy, buyVm, assetGreenhouses, assetSeason)
                session.role==UserRole.MANAGER && expenseHistory.selected!=null -> HistoryScreen(session,context,expenseHistory,expenseHistoryVm,activity.queue,onEdit={record,replace -> openExpense(record,replace);expenseHistoryVm.close()},kind=OperationalKind.EXPENSE,returnToQueue=tab==1)
                session.role==UserRole.MANAGER && allocationHistory.selected!=null -> HistoryScreen(session,context,allocationHistory,allocationHistoryVm,activity.queue,onEdit={record,replace -> financialVm.open(record,replace);allocationHistoryVm.close()},kind=OperationalKind.COST_ALLOCATION,returnToQueue=tab==1)
                history.selected!=null -> WorkerBotanicalTheme(!manager) {
                    HistoryScreen(session,context,history,historyVm,activity.queue,onEdit={record,replace -> vm.open(record,replace);historyVm.close()},returnToQueue=tab==1 || detailFromOutbox,
                        onEditEntry=if (manager) {batch -> vm.reopenEntry(batch,{id -> context.materials.find {it.optString("id")==id}?.optString("name")},{id -> context.units.find {it.optString("id")==id}?.optString("name")})} else null)
                }
                harvestHistory.selected!=null -> WorkerBotanicalTheme(!manager) {
                    HistoryScreen(session,context,harvestHistory,harvestHistoryVm,activity.queue,onEdit={record,replace -> harvestVm.open(record,replace);harvestHistoryVm.close()},kind=OperationalKind.HARVEST,returnToQueue=tab==1 || detailFromOutbox)
                }
                manager && measurementOpen -> com.inofarm.jogja.feature.activities.MeasurementTrendScreen(session, ticket, runtime.measurementTrend,
                    com.inofarm.jogja.feature.activities.trendCards(context), context.targets, syncUpdates, measurementFocus,
                    onFocus = { measurementFocus = it }, onOpen = { historyVm.select(it) }, onBack = { measurementOpen = false; measurementFocus = null })
                tab == 0 && manager && !harvestProgressOpen && farmSeasonNav.archive != null ->
                    com.inofarm.jogja.feature.farmseason.FarmSeasonArchiveScreen(session, ticket, runtime.farmSeasons, farmSeasonNav.archive,
                        onBack = { onFarmSeasonNav(farmSeasonNav.back()) },
                        backLabel = if (farmSeasonNav.reports && farmSeasonNav.open == null) "Kembali ke Laporan musim" else "Kembali ke halaman musim",
                        // From a copy opened in Laporan musim; a copy opened from the season page goes back to that page instead.
                        onOpenSeason = if (farmSeasonNav.open == null) ({ id -> onFarmSeasonNav(farmSeasonNav.openSeasonFromArchive(id)) }) else null)
                tab == 0 && manager && !harvestProgressOpen && farmSeasonNav.reports && farmSeasonNav.open == null ->
                    com.inofarm.jogja.feature.farmseason.SeasonReportListScreen(session, ticket, runtime.farmSeasons,
                        onOpen = { id -> onFarmSeasonNav(farmSeasonNav.openArchive(id)) }, onBack = { onFarmSeasonNav(farmSeasonNav.back()) })
                tab == 0 && manager && !harvestProgressOpen && farmSeasonNav.harvest != null ->
                    com.inofarm.jogja.feature.farmseason.FarmHarvestSummaryScreen(session, ticket, runtime.farmSeasons, farmSeasons?.list?.seasons.orEmpty(),
                        farmSeasonNav.harvest, onBack = { onFarmSeasonNav(farmSeasonNav.back()) })
                tab == 0 && manager && !harvestProgressOpen && farmSeasonNav.open != null ->
                    com.inofarm.jogja.feature.farmseason.FarmSeasonPage(session, ticket, runtime.farmSeasons, farmSeasonNav.open, context.greenhouses,
                        onBack = { onFarmSeasonNav(farmSeasonNav.back()) },
                        // Fase 4: the season's own Ringkasan panen opens over the season page.
                        onOpenHarvestSummary = { id -> onFarmSeasonNav(farmSeasonNav.openHarvest(id)) },
                        // Keuangan opens on this farm season, on its cost sheet or its sales.
                        onOpenCosts = { id -> financeFarmSeason = id; financeFarmSeasonPage = com.inofarm.jogja.feature.financehome.FinancePage.COSTS; financeRequestFrom = 0; financeFarmSeasonRequest++; tab = 4 },
                        onOpenSales = { id -> financeFarmSeason = id; financeFarmSeasonPage = com.inofarm.jogja.feature.financehome.FinancePage.SALES; financeRequestFrom = 0; financeFarmSeasonRequest++; tab = 4 },
                        onOpenRecap = { harvestRecapList = true; harvestProgressGreenhouse = null; harvestProgressGroup = null; harvestProgressOpen = true },
                        finance = financeHomeRepository, exports = runtime.seasonExports, pendingChecks = reviewCount,
                        onStartPlanting = onStartPlanting,
                        onOpenGreenhouse = { id -> onFarmSeasonNav(farmSeasonNav.openGreenhouse()); gh = id; periodReview = false },
                        onOpenArchive = { id -> onFarmSeasonNav(farmSeasonNav.openArchive(id)) },
                        onChanged = farmSeasonChanged, revision = farmSeasonRevision,
                        backLabel = if (farmSeasonNav.fromArchive != null) "Kembali ke Laporan musim" else "Kembali ke Beranda")
                // The home shortcut opens Rekap panen on this tab, so the progress screen below must win over the home list.
                tab == 0 && manager && !harvestProgressOpen -> tabState.SaveableStateProvider("manager-home-${gh.orEmpty()}") {
                    ManagerHomeScreen(gh, managerHome, activity.queue, PaddingValues(
                        top = FarmSpace.Medium,
                        bottom = FarmSpace.Large + LocalFarmListBottomInset.current + if (translucentNavigation) (padding.calculateBottomPadding() - systemBottom).coerceAtLeast(0.dp) else 0.dp,
                    ), periodReview, { periodReview = it }, { id -> gh = id; periodReview = false; onFarmSeasonNav(farmSeasonNav.openedElsewhere()) }, {
                        managerRefresh++
                        onSync()
                    }, openHomeDestination, { operation -> queueFocus = operation.id; showOutbox = true },
                        onRecord = { _, schedule ->
                            if (canRecordFromHome) openScheduled(gh!!, runningGroup!!, schedule, runningVersion)
                        },
                        onHarvest = { if (canRecordFromHome) harvestVm.new(gh!!, runningGroup!!, runningVersion, companionOf(gh!!, runningGroup!!)) },
                        onAdmin = { onAdmin(AdminResource.GREENHOUSE); onAdminGreenhouse(gh, false) },
                        seasonActions = { row -> SeasonActions(row, history.busy, history.message, historyVm::season) },
                        onDesignate = { groupId, reason ->
                            try {
                                homeRepository.designate(session, ticket, requireNotNull(homeSnapshot), groupId, reason)
                            } finally {
                                managerRefresh++
                                onSync()
                            }
                        },
                        reviewCount = reviewCount,
                        onReviewInbox = { reviewActivity = null; tab = 1 },
                        overviewHeader = {
                            BotanicalGreeting(session.name, java.time.ZonedDateTime.now(ActivityDraft.WIB), unsent, sessionExpired,
                                account = { profile = true }, queue = { queueFocus = null; showOutbox = true },
                                queueReady = activity.queueLoaded, queueFailed = activity.queueLoadError != null)
                        },
                        queueClear = activity.queueLoaded && activity.queueLoadError == null && unsent == 0,
                        onFinance = { tab = 4 },
                        onExpense = { expenseSheet = true },
                        onAddGreenhouse = onAddGreenhouse,
                        onAdminFor = { resource, edit -> onAdmin(resource); onAdminGreenhouse(gh, edit) },
                        onHarvestProgress = {
                            // From Beranda (no greenhouse) the shortcut opens the list of every group.
                            harvestRecapList = gh == null
                            harvestProgressGreenhouse = gh
                            harvestProgressGroup = if (gh == null) null else runningGroup
                            harvestProgressOpen = true
                        },
                        onMeasurementTrend = { measurementFocus = gh; measurementOpen = true },
                        onRecordFor = { id -> lastGreenhouse = id; recordSheet = true },
                        onSeasonReport = { onFarmSeasonNav(farmSeasonNav.openReports()) },
                        opening = greenhouseOpening,
                        harvestPattern = { ghId -> HarvestPatternSection(ghId, context, harvest.records) },
                        farmSeasons = farmSeasons,
                        onOpenFarmSeason = { id -> onFarmSeasonNav(farmSeasonNav.openSeason(id)) },
                        onCreateFarmSeason = { onFarmSeasonNav(farmSeasonNav.startCreate()) },
                        onStartPlanting = onStartPlanting,
                        onAddToFarmSeason = { id -> addToSeason = id },
                        house = { snapshot, attention ->
                            val id = gh!!
                            val view = com.inofarm.jogja.feature.managerhome.houseView(id, snapshot?.selected ?: greenhouseOpening.card(id), snapshot?.detail, managerHome.measurement, context, workerToday,
                                houseLines.firstOrNull { it.mark == com.inofarm.jogja.feature.history.RowMark.Activity }?.let { line ->
                                    "${line.detail} · ${line.at?.format(DateTimeFormatter.ofPattern("d MMM HH.mm", Locale.forLanguageTag("id-ID"))).orEmpty()}" }, houseCost)
                            fun admin(resource: AdminResource) { onAdmin(resource); onAdminGreenhouse(id, false) }
                            val member = farmSeasons?.list?.seasons.orEmpty().any { farm -> farm.open && farm.members.any { it.open && it.greenhouseId == id } }
                            com.inofarm.jogja.feature.managerhome.HousePage(view, houseTab, { houseTab = it }, managerHome.loading,
                                if (managerHome.cached) "Belum bisa memperbarui. Yang tampil adalah data tersimpan." else managerHome.message,
                                com.inofarm.jogja.feature.managerhome.HouseActions(
                                    back = {}, switchPlanting = { periodReview = true }, sow = { if (member) onStartPlanting(id) else addToSeason = id },
                                    measure = { startRecord(RecordChoice.MEASUREMENT, id) }, trend = { measurementFocus = id; measurementOpen = true },
                                    record = { startRecord(RecordChoice.ACTIVITY, id) },
                                    group = { group -> harvestRecapList = false; harvestProgressGreenhouse = id; harvestProgressGroup = group; harvestProgressOpen = true },
                                    recap = { harvestRecapList = true; harvestProgressGreenhouse = null; harvestProgressGroup = null; harvestProgressOpen = true },
                                    rename = { onInactive(id, InactiveAction.RENAME) }, variety = { admin(AdminResource.VARIETY) },
                                    seasons = {
                                        val farm = farmSeasons?.list?.seasons.orEmpty().firstOrNull { f -> f.open && f.members.any { it.open && it.greenhouseId == id } }
                                        if (farm != null) onFarmSeasonNav(farmSeasonNav.openSeason(farm.id)).also { gh = null } else addToSeason = id
                                    },
                                    schedules = { admin(AdminResource.SCHEDULE) }, targets = { admin(AdminResource.TARGET) }, materials = { admin(AdminResource.MATERIAL) },
                                    units = { admin(AdminResource.UNIT) }, grades = { admin(AdminResource.GRADE) }, turnOff = { onInactive(id, InactiveAction.DEACTIVATE) },
                                    activate = { onInactive(id, InactiveAction.ACTIVATE) }, delete = { onInactive(id, InactiveAction.DELETE) }),
                                houseLines, { line -> if (line.batch != null && line.batch != line.id) historyVm.selectEntry(line.batch, line.id) else historyVm.select(line.id) },
                                schedules = if (!canRecordFromHome) emptyList() else snapshot?.detail?.optJSONArray("schedules")?.let { rows -> (0 until rows.length()).map { rows.getJSONObject(it) } }.orEmpty().map { row ->
                                    val type = ActivityType.entries.find { it.wire == row.optString("activity_type") }?.label ?: "Kegiatan"
                                    "$type · ${timeLabel(row.optString("planned_at"))}" to { openScheduled(id, runningGroup!!, row.getString("id"), runningVersion) } },
                                refresh = { managerRefresh++; onSync() }, attention = attention)
                        })
                }
                tab==0 && correctionsOpen -> WorkerBotanicalTheme(true) {
                    WorkerCorrectionsScreen(workerCorrections, context, onOpen = { row ->
                        if (row.kind == "harvest") harvestHistoryVm.select(row.id) else historyVm.select(row.id)
                    })
                }
                tab==0 && !harvestProgressOpen -> tabState.SaveableStateProvider("worker-home-${selectedGreenhouse?.optString("id").orEmpty()}") {
                WorkerBotanicalTheme(true) { FarmPullRefresh(context.loading, onSync) {
                val homeState = if (selectedGreenhouse == null) rememberWorkerHome(runtime, session, context, workerToday,
                    Triple(activity.records, harvest.records, activity.queue), syncUpdates) else null
                LazyColumn(
                    modifier=Modifier.fillMaxSize().testTag("finance-home-list").workerRefreshAction(context.loading, onSync),
                    verticalArrangement=Arrangement.spacedBy(FarmSpace.Medium),
                    contentPadding=PaddingValues(
                        top = if (workerOverview) 0.dp else 12.dp,
                        bottom = FarmSpace.Large + LocalFarmListBottomInset.current + if (translucentNavigation) {
                            (padding.calculateBottomPadding() - systemBottom).coerceAtLeast(0.dp)
                        } else 0.dp
                    )
                ) {
                    if (workerOverview) item("greeting") {
                        WorkerHomeGreeting(session.name, wibNow, unsent, activity.queueLoaded, activity.queueLoadError != null,
                            onQueue = { queueFocus = null; showOutbox = true }, modifier = Modifier.fullBleed(pageInset))
                    }
                    if (homeState != null) item("summary") { WorkerSummaryCard(homeState) }
                    if (selectedGreenhouse != null) item("context") {
                        Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                            if (houseNameInContent) Text(workerHouseName, Modifier.semantics { heading() }, style = BotanicalType.heading)
                            WorkerGroupChips(context, HomeContext(gh, season, group), workerToday) { picked -> group = picked }
                            WorkerGreenhouseHero(runtime, session, context, HomeContext(gh, season, group), workerToday,
                                Triple(activity.records, harvest.records, activity.queue), syncUpdates)
                        }
                    }
                    if (homeState != null && workerCorrections.isNotEmpty()) item("corrections") {
                        WorkerCorrectionsCard(workerCorrections.size) { correctionsOpen = true }
                    }
                    if (homeState != null) item("greenhouses") {
                        WorkerGreenhouseList(homeState, context, onSync) { greenhouse ->
                            setWorkerContext(context.workerDefault(greenhouse, workerToday))
                        }
                    }
                    contextChange?.let { message -> item("context-changed") { Notice(message) } }
                    context.greenhouseAvailability()?.takeIf { homeState == null || context.greenhouses.isNotEmpty() }
                        ?.let { message -> item("context-availability") {
                        val tone = if (context.check in setOf(ContextCheck.OFFLINE, ContextCheck.FAILED)) BannerTone.Warn else BannerTone.Info
                        BotanicalBanner(message, tone)
                    } }
                    if (sessionExpired) item("expired-session") { ExpiredSessionNotice() }
                    if (selectedGreenhouse != null && selectedSeason?.optString("status") == "closed") item("recording") {
                        FarmAttention("Musim ditutup. Pilih musim terbuka untuk mencatat.")
                    }
                    if (selectedGreenhouse != null && selectedSeason != null && selectedGroup != null) {
                        val greenhouseId = selectedGreenhouse.getString("id")
                        val groupId = selectedGroup.getString("id")
                        val open = selectedSeason.optString("status") == "open"
                        item("measurements") {
                            com.inofarm.jogja.feature.activities.MeasurementDashboard(
                                runtime, session, greenhouseId, groupId, activity.records, context.lastSyncedAt,
                                context.message.takeUnless { sessionExpired },
                                lastKnown = context.check in setOf(ContextCheck.OFFLINE, ContextCheck.FAILED),
                                season = selectedSeason.optString("id")
                            )
                        }
                        item("worker-day") {
                            WorkerDayAgenda(runtime, session, greenhouseId, groupId, workerToday, context.schedules,
                                Triple(activity.records, harvest.records, activity.queue), syncUpdates, open,
                                onSchedule = { _, schedule ->
                                    val version = selectedGreenhouse?.takeIf { it.optString("running_group_id") == groupId }?.optLong("version")?.takeIf { it > 0 }
                                    openScheduled(greenhouseId, groupId, schedule, version)
                                },
                                onRecord = { row ->
                                    if (row.kind == "harvest") harvestHistoryVm.select(row.id) else historyVm.select(row.id)
                                },
                                onQueue = { queueFocus = null; showOutbox = true }, season = selectedSeason.optString("id"))
                        }
                    }
                    if (selectedGreenhouse != null) item("harvest-progress-link") {
                        FarmActionRow("Progres panen", "Target, hasil tercatat dan hasil yang sudah dicek", FarmIcon.Report,
                            Modifier.testTag("worker-harvest-progress-open"), onClick = ::openWorkerHarvestProgress)
                    }
                    if (selectedGreenhouse != null) item("record-outside-schedule") {
                        OutlinedButton(onClick = { recordSheet = true }, shape = FarmShape.Control,
                            modifier = Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).testTag("worker-record-outside")) {
                            Text("Catat di luar jadwal")
                        }
                    }
                }  }}}
                harvestProgressOpen && manager && harvestProgressGroup == null ->
                    // Kept across a visit to a group's rekap, so its tab and greenhouse filter are still set on return.
                    tabState.SaveableStateProvider("harvest-recap") {
                        com.inofarm.jogja.feature.harvest.HarvestRecapScreen(session, ticket, context, runtime.harvest, syncUpdates,
                            onBack = { harvestProgressOpen = false; harvestRecapList = false },
                            onOpen = { ghId, groupId -> harvestProgressGreenhouse = ghId; harvestProgressGroup = groupId })
                    }
                harvestProgressOpen && manager && harvestProgressGroup != null -> HarvestProgressScreen(session, ticket, context, runtime.harvest, runtime.admin, harvestProgressGroup!!, syncUpdates,
                    { if (harvestRecapList) harvestProgressGroup = null else harvestProgressOpen = false }, onSync, { queueFocus = null; showOutbox = true }, { harvestHistoryVm.select(it) },
                    if (harvestRecapList) "Kembali ke Rekap panen" else "Kembali")
                harvestProgressOpen -> WorkerBotanicalTheme(true) { tabState.SaveableStateProvider("worker-progress-${harvestProgressGreenhouse.orEmpty()}-${harvestProgressGroup.orEmpty()}") {
                    WorkerHarvestProgress(session, ticket, context, runtime.harvest,
                        harvestProgressGreenhouse, harvestProgressGroup, syncUpdates,
                        onSource = { id, version -> harvestHistoryVm.select(id, expectedVersion = version) { workerProgressSourceError = it } },
                        sourceSelectionError = workerProgressSourceError)
                } }
                tab == 1 && manager -> tabState.SaveableStateProvider("verification-${reviewKind.wire}") {
                    ActivityVerificationScreen(session, ticket, context, verification, syncUpdates, reviewActivity,
                        { reviewActivity = it }, { showOutbox = true }, onSync, reviewKind, { reviewKind = it })
                }
                tab == 4 && manager && feasibilityOpen -> com.inofarm.jogja.feature.investments.FarmFeasibilityScreen(
                    session, ticket, runtime.farmFeasibility, onBack = { feasibilityOpen = false })
                tab==4 && manager -> tabState.SaveableStateProvider(4) {
                    FarmPullRefresh(context.loading, onSync) {
                    // Keuangan per musim kebun (Fase 4): standard cost and paid sales per farm season, no profit or ratios;
                    // the real-cost ledger sits behind the eye toggle; Excel opens the export sheet.
                    com.inofarm.jogja.feature.financehome.FinanceOverviewScreen(session, ticket, financeHomeRepository, syncUpdates,
                        onRecordSale = { farmSeasonId -> startRecord(RecordChoice.SALE, farmSeasonId = farmSeasonId) }, customers = customerRepository, exports = runtime.seasonExports,
                        loadSales = { farmSeasonId ->
                            // Sales from before migration 24 carry items only; the cached harvests name their varieties. A sale
                            // across greenhouses has no season_id, so the farm season is matched on the body (Fase 4).
                            val stock = com.inofarm.jogja.feature.sales.saleStock(context)
                            val bodies = runtime.saleHistory.records(session, com.inofarm.jogja.core.database.LocalHistoryFilter(), 5000)
                                .mapNotNull { it.serverBody ?: it.body.takeUnless { body -> body.has("_local_form") } }
                            com.inofarm.jogja.feature.financehome.salesOfFarmSeason(bodies, farmSeasonId, context.seasons).map(stock::withLines)
                        },
                        onOpenSale = { id ->
                            financeKind = OperationalKind.SALE.wire
                            financeLink++
                            saleHistoryVm.select(id) {}
                        },
                        cash = farmCash, paid = { com.inofarm.jogja.feature.financehome.FinanceDeviceData.paid(context, it, farmSeasons?.list?.seasons?.find { farm -> farm.id == it && !farm.open }?.closedAt) },
                        stock = { com.inofarm.jogja.feature.financehome.FinanceDeviceData.stock(context, saleStock(context), it) },
                        stockText = { com.inofarm.jogja.feature.financehome.FinanceDeviceData.stockText(context, saleStock(context), it) },
                        houses = context.greenhouses.associate { it.optString("id") to com.inofarm.jogja.feature.history.sownNow(context, it.optString("id")) },
                        onSpend = { expenseSheet = true }, farmSeasons = runtime.farmSeasons,
                        depreciation = { seasons -> com.inofarm.jogja.feature.financehome.FinanceDeviceData.depreciation(context, runtime.assets.allocations(session), seasons, LocalDate.now(java.time.ZoneId.of("Asia/Jakarta"))) },
                        onFullScreen = { financeFullScreen = it }, rootRequest = financeRoot,
                        onLedgerKind = { kind -> financeKind = kind; financeLink++ },
                        initialFarmSeason = financeFarmSeason, initialRequest = financeFarmSeasonRequest, initialPage = financeFarmSeasonPage, onRequestBack = { tab = financeRequestFrom },
                        onSeasonReports = { onFarmSeasonNav(com.inofarm.jogja.feature.farmseason.FarmSeasonNav().openReports()); gh = null; tab = 0 },
                        onFarmFeasibility = { feasibilityOpen = true }) { onBack ->
                        Column(Modifier.fillMaxSize()) {
                            // The real-cost ledger names itself in the bar; the arrow returns to the season overview.
                            rememberShellBar("Biaya nyata", "Rujukan, tidak dipakai angka musim", "Kembali ke ringkasan keuangan", onBack = onBack)
                            FinancialHub(session,context,financialVm,expenseHistory,expenseHistoryVm,allocationHistory,allocationHistoryVm,activity.queue,saleVm,saleHistory,saleHistoryVm,asset,onSync,financeKind,financeLink,homeRepository,ticket,syncUpdates,
                                openExpense = ::openExpense, openAsset = ::openAsset, onNewPayment = { picked -> startSpend(picked.ifBlank { null }, null) })
                        }
                    }
                 }}
                tab==6 && manager -> tabState.SaveableStateProvider(6) {
                    // Kelola (21 Nov 2026): greenhouses, people and the manager's own account; each greenhouse opens its settings page.
                    com.inofarm.jogja.feature.admin.KelolaHome(session, runtime.admin, listOf(context.lastSyncedAt, adminOpen, syncUpdates), enabled = !writing,
                        onOpenGreenhouse = { id -> houseOpens = id to "settings"; tab = 0; gh = id; houseFrom = 6; periodReview = false },
                        onAddGreenhouse = onAddGreenhouse, onStartPlanting = onStartPlanting,
                        onPeople = { onAdmin(AdminResource.USER) }, onLogout = onLogout, consumerPrices = consumerPriceRepository,
                        farms = farmSeasons?.list?.seasons?.filter { it.open },
                        counts = if (context.lastSyncedAt == null) emptyMap() else mapOf(
                            AdminResource.VARIETY to context.varieties, AdminResource.MATERIAL to context.materials,
                            AdminResource.UNIT to context.units, AdminResource.GRADE to context.grades
                        ).mapValues { (_, rows) -> rows.count { it.optBoolean("active", true) } },
                        onSeason = { id -> tab = 0; gh = null; onFarmSeasonNav(farmSeasonNav.openSeason(id)) },
                        onCreate = { tab = 0; gh = null; onFarmSeasonNav(farmSeasonNav.startCreate()) },
                        onMaster = { resource, id -> onAdmin(resource); onAdminGreenhouse(id, false) },
                        onInactive = onInactive, onBuyers = { manageBuyers = true }, onAccount = { profile = true })
                }
                tab==5 && manager -> tabState.SaveableStateProvider("history-$historyChip") {
                    FarmPullRefresh(context.loading, onSync) {
                        val kind = com.inofarm.jogja.feature.history.HistoryKind.of(historyChip)
                        com.inofarm.jogja.feature.history.ManagerHistory(session, context, farmSeasons?.list?.seasons, kind, historyPick, activity.queue,
                            mapOf(OperationalKind.ACTIVITY to historyVm, OperationalKind.HARVEST to harvestHistoryVm, OperationalKind.EXPENSE to expenseHistoryVm, OperationalKind.SALE to saleHistoryVm),
                            mapOf(OperationalKind.ACTIVITY to history, OperationalKind.HARVEST to harvestHistory, OperationalKind.EXPENSE to expenseHistory, OperationalKind.SALE to saleHistory),
                            onKind = { picked -> if (picked.id != historyChip) chipHaptics.segmentTick(); historyChip = picked.id }, onPick = { historyPick = it },
                            onTrend = { measurementFocus = null; measurementOpen = true },
                            onRecap = { harvestRecapList = true; harvestProgressGreenhouse = null; harvestProgressGroup = null; harvestProgressOpen = true },
                            onPayments = { financeKind = OperationalKind.EXPENSE.wire; financeLink++; tab = 4 },
                            onAssets = { financeFarmSeason = null; financeFarmSeasonPage = com.inofarm.jogja.feature.financehome.FinancePage.DEPRECIATION; financeRequestFrom = 5; financeFarmSeasonRequest++; tab = 4 })
                    }
                }
                tab==5 -> WorkerBotanicalTheme(!manager) { tabState.SaveableStateProvider("history-$historyChip") {
                    FarmPullRefresh(context.loading, onSync) {
                    val isActivity = historyChip != "harvest"
                    // Read once by the new screen; cleared after this composition so a dock tap back here does not fade again.
                    val chipFade = historyChipFade
                    if (chipFade) SideEffect { historyChipFade = false }
                    val choose: (String) -> Unit = { id ->
                        if (id in setOf("activity", "measurement", "harvest") && id != historyChip) { historyChipFade = true; chipHaptics.segmentTick() }
                        when (id) {
                            "mine" -> { historyVm.mine(!history.mine); harvestHistoryVm.mine(!history.mine) }
                            "activity", "measurement" -> {
                                historyChip = id
                                historyVm.filter(history.filter.copy(type = if (id == "measurement") ActivityType.MEASUREMENT.wire else null), history.filterSeason)
                            }
                            "harvest" -> historyChip = id
                        }
                    }
                    val kindPicker: @Composable () -> Unit = {
                            Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                                com.inofarm.jogja.feature.history.WorkerHistoryKinds(historyChip, choose)
                                Row(Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch)
                                    .toggleable(value = history.mine, role = androidx.compose.ui.semantics.Role.Checkbox,
                                        onValueChange = { choose("mine") }).testTag("history-chip-mine"),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                                    Checkbox(checked = history.mine, onCheckedChange = null)
                                    Text("Hanya catatan saya", style = BotanicalType.action)
                                }
                                com.inofarm.jogja.feature.history.WorkerGreenhouseChips(context, history.filter.greenhouseId) { picked ->
                                    historyVm.filter(history.filter.copy(greenhouseId = picked), history.filterSeason)
                                    harvestHistoryVm.filter(harvestHistory.filter.copy(greenhouseId = picked), harvestHistory.filterSeason)
                                }
                            }
                        }
                    HistoryScreen(session,context,if (isActivity) history else harvestHistory,
                        if (isActivity) historyVm else harvestHistoryVm,activity.queue,
                        onEdit={record,replace ->
                            if (isActivity) { vm.open(record,replace);historyVm.close() }
                            else { harvestVm.open(record,replace);harvestHistoryVm.close() }
                        },
                        kind=if (isActivity) OperationalKind.ACTIVITY else OperationalKind.HARVEST,
                        onSync=onSync, canopy = true, contentFade = chipFade,
                        historyKindPicker = kindPicker,
                        afterFilters = {
                            if (!isActivity) item("worker-harvest-progress-link") {
                                BotanicalPanel {
                                    com.inofarm.jogja.feature.history.BotanicalLinkRow("Progres panen", "Target dan hasil kelompok tanam",
                                        BotanicalIcon.Harvest, botanical.honey, botanical.onHoney, "worker-harvest-progress-open",
                                        click = ::openWorkerHarvestProgress)
                                }
                            }
                        })
                 } } }
            }
        }
        }
        }
    }
}

/** Manager app bar content: a title, an optional second line, and a back action when a greenhouse is open. */
internal class ManagerBar(val title: String, val subtitle: String?, val onBack: (() -> Unit)?, val backLabel: String = "Kembali ke semua greenhouse",
    /** Test tag of the back arrow; a page that used to own its back button keeps that button's tag. */
    val backTag: String = "manager-back",
    /** A state chip at the right of the title, such as "Aktif" on a greenhouse (mockup GHDetail). */
    val badge: Pair<String, FarmTone>? = null,
    /** One icon action at the right of the title, such as "Ubah" on a farm season page (mockup DetailMusim). */
    val action: BarAction? = null,
    /** The sun or moon stands at the right instead of the account. */
    val theme: Boolean = false)

/** An icon button in the shell bar; [label] is what TalkBack reads. */
internal class BarAction(val icon: FarmIcon, val label: String, val tag: String, val onClick: () -> Unit)

@Composable internal fun FinanceToolbar(
    session: FinanceSession,
    syncing: Boolean,
    writing: Boolean,
    sessionExpired: Boolean,
    onLogout: () -> Unit,
    onAdmin: (AdminResource) -> Unit,
    unsent: Int = 0,
    onUnsent: () -> Unit = {},
    bar: ManagerBar? = null,
    workerBotanical: Boolean = false,
    workerOverview: Boolean = false,
) {
    var accountOpen by rememberSaveable { mutableStateOf(false) }
    val manager = session.role == UserRole.MANAGER
    if (manager && accountOpen) {
        ManagerAccount(session.name, writing, { accountOpen = false }, { accountOpen = false; onLogout() })
    }
    if (manager && bar != null) {
        BotanicalTop(bar.title, bar.onBack, bar.backTag, Modifier.fullBleed(FarmSpace.Page), bar.subtitle?.takeIf { bar.onBack != null }) {
            bar.badge?.let { (label, tone) -> val (bg, ink) = if (tone == FarmTone.Good) botanical.successContainer to botanical.success else farmToneColors(tone); BotanicalTag(label, bg, ink, Modifier.padding(end = 12.dp)) }
            bar.action?.let { action ->
                IconButton(onClick = action.onClick, modifier = Modifier.testTag(action.tag)) { FarmControlIcon(action.icon, action.label) }
            }
            if (unsent > 0) IconButton(onClick = onUnsent, modifier = Modifier.testTag("finance-unsent").semantics { contentDescription = "$unsent belum terkirim" }) {
                Box { BotanicalIcon.Cloudoff.Draw(22, botanical.onHoney); BotanicalTag("$unsent", botanical.honey, botanical.onHoney, Modifier.align(Alignment.TopEnd).offset(10.dp, (-8).dp)) }
            }
            if (bar.theme) com.inofarm.jogja.feature.history.BotanicalThemeButton()
            else if (bar.onBack == null) BotanicalAvatar(session.name) { accountOpen = true }
        }
        return
    }
    val largeFont = LocalDensity.current.fontScale > 1.3f
    val haptics = com.inofarm.jogja.core.design.rememberFarmHaptics()
    val allSent = rememberAllSent(unsent, haptics::confirm)
    // The worker's greeting needs the full row, so the unsent button always sits on its own row below it.
    val stackUnsent = !workerOverview && (largeFont || !manager) && unsent > 0
    val amber = if (workerBotanical) botanical.onHoney else farmToneColors(FarmTone.Amber).second
    val unsentButton: @Composable () -> Unit = {
        // A filled amber chip with the upload mark (mockup `.chip.warn`): it asks for attention without shouting.
        val amberSurface = if (workerBotanical) botanical.honey else farmToneColors(FarmTone.Amber).first
        Button(onClick = onUnsent, shape = FarmShape.Chip,
            colors = ButtonDefaults.buttonColors(containerColor = amberSurface, contentColor = amber),
            contentPadding = PaddingValues(horizontal = 10.dp),
            modifier = (if (workerBotanical) Modifier.padding(vertical = 6.dp).heightIn(min = FarmSpace.Touch)
                else Modifier.heightIn(min = FarmSpace.Touch).padding(vertical = 6.dp)).testTag("finance-unsent")
                .semantics { liveRegion = LiveRegionMode.Polite }) {
            if (workerBotanical) BotanicalIcon.Send.Draw(18, amber, line = true)
            else Box(Modifier.size(15.dp)) { FarmControlIcon(FarmIcon.Upload, null) }
            Spacer(Modifier.width(4.dp))
            // The count changes by crossfade, never by counting up or down.
            androidx.compose.animation.AnimatedContent(unsent, transitionSpec = {
                androidx.compose.animation.fadeIn(tween(FarmMotion.State)) togetherWith androidx.compose.animation.fadeOut(tween(FarmMotion.State))
            }, label = "Jumlah belum terkirim") { count -> Text("$count belum terkirim",
                style = if (workerBotanical) BotanicalType.hint else MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp),
                fontWeight = FontWeight.Bold) }
        }
    }
    val allSentChip: @Composable () -> Unit = {
        androidx.compose.animation.AnimatedVisibility(allSent, enter = androidx.compose.animation.fadeIn(tween(FarmMotion.State)),
            exit = androidx.compose.animation.fadeOut(tween(FarmMotion.State))) {
            Row(Modifier.heightIn(min = FarmSpace.Touch).background(FarmColors.Sage, FarmShape.Control)
                .padding(horizontal = FarmSpace.Medium).testTag("finance-all-sent")
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite; contentDescription = "Semua catatan terkirim" },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                CompositionLocalProvider(LocalContentColor provides FarmColors.Ink) { FarmControlIcon(FarmIcon.Check, null) }
                Text("Semua terkirim", style = MaterialTheme.typography.labelLarge, color = FarmColors.Ink)
            }
        }
    }
    val actionsBelow = workerBotanical && !workerOverview && bar?.onBack != null &&
        (largeFont || bar.title.length > 24) && LocalConfiguration.current.screenHeightDp >= 400
    val tools: @Composable () -> Unit = {
        if (unsent > 0) { if (!workerOverview && !stackUnsent) unsentButton() }
        else if (allSent) { if (!largeFont && manager) allSentChip() }
        else if (syncing && !workerBotanical && (manager || !largeFont)) Text("Memperbarui",
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelMedium)
        // Revisi pengguna 11 Des 2026: one button next to the account switches light and dark; the icon shows what a tap gives.
        val theme = LocalFarmTheme.current
        val themeLabel = if (theme.dark) "Ganti ke tampilan terang" else "Ganti ke tampilan gelap"
        IconButton(onClick = { theme.select(if (theme.dark) ThemeMode.LIGHT else ThemeMode.DARK) },
            modifier = Modifier.testTag("theme-toggle").then(if (workerBotanical) Modifier.semantics {
                contentDescription = themeLabel
            } else Modifier)) {
            if (workerBotanical) (if (theme.dark) BotanicalIcon.Sun else BotanicalIcon.Moon).Draw(20)
            else FarmControlIcon(if (theme.dark) FarmIcon.Sun else FarmIcon.Moon, themeLabel)
        }
        Box {
            Box(Modifier.size(FarmSpace.Touch).clickable(role = androidx.compose.ui.semantics.Role.Button) { accountOpen = true }
                .semantics { contentDescription = if (sessionExpired) "Menu akun. Sesi berakhir." else "Menu akun" }
                .testTag("finance-account"), contentAlignment = Alignment.Center) {
                val circle = androidx.compose.foundation.shape.CircleShape
                Box(Modifier.size(44.dp).background(if (workerBotanical) botanical.surface else FarmColors.Sage, circle)
                    .then(if (workerBotanical) Modifier.border(1.5.dp, botanical.ink, circle) else Modifier),
                    contentAlignment = Alignment.Center) {
                    FontCap(if (workerBotanical) 1.3f else LocalDensity.current.fontScale) {
                        Text(initialsOf(session.name), Modifier.clearAndSetSemantics {},
                            style = if (workerBotanical) BotanicalType.action else MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold, color = if (workerBotanical) botanical.ink else FarmColors.Ink)
                    }
                }
            }
            DropdownMenu(expanded = !manager && accountOpen, onDismissRequest = { accountOpen = false },
                containerColor = if (manager) MaterialTheme.colorScheme.surface else botanical.surface) {
                Column(Modifier.widthIn(max = 248.dp).padding(horizontal = FarmSpace.Page, vertical = FarmSpace.Small)) {
                    Text(session.name, style = BotanicalType.cardTitle, color = botanical.ink)
                    Text(if (session.role == UserRole.WORKER) "Pekerja" else "Pengelola",
                        style = BotanicalType.note, color = botanical.muted)
                    Text(appVersion, Modifier.testTag("app-version"), style = BotanicalType.note, color = botanical.muted)
                }
                HorizontalDivider(Modifier.padding(horizontal = FarmSpace.Page), color = botanical.outline)
                DropdownMenuItem(
                    text = { Text("Keluar", style = BotanicalType.action) },
                    leadingIcon = { BotanicalIcon.Logout.Draw(20, botanical.ink) },
                    onClick = { accountOpen = false; onLogout() },
                    enabled = !writing,
                    modifier = Modifier.testTag("finance-logout")
                )
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (workerBotanical) 64.dp else FarmSpace.Touch),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (workerOverview) {
            BotanicalIcon.Leaf.Draw(28)
            Spacer(Modifier.width(8.dp))
            FontCap { FitText("inofarm", BotanicalType.brand, botanical.ink, Modifier.weight(1f)) }
        } else if (bar != null) {
            bar.onBack?.let { back ->
                IconButton(onClick = back, modifier = Modifier.testTag(bar.backTag).semantics { contentDescription = bar.backLabel }) {
                    if (workerBotanical) BotanicalIcon.Back.Draw()
                    else Box(Modifier.graphicsLayer { rotationZ = 180f }) { FarmControlIcon(FarmIcon.ChevronRight, null) }
                }
            }
            // Tab pages carry a large title (25/700) and the date (14); inner pages a 20/700 title beside the back arrow (mockup `.top`).
            val root = bar.onBack == null
            Column(Modifier.weight(1f).padding(top = if (root) FarmSpace.Medium else FarmSpace.Small, bottom = if (root) 6.dp else FarmSpace.Small)) {
                if (workerBotanical) {
                    Text(bar.title, Modifier.semantics { heading() }, style = BotanicalType.page, color = botanical.ink)
                } else Text(bar.title, Modifier.semantics { heading() }, maxLines = if (!manager && largeFont) 2 else 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        style = if (root) MaterialTheme.typography.headlineSmall.copy(fontSize = 25.sp, lineHeight = 31.sp, letterSpacing = (-0.3).sp)
                            else MaterialTheme.typography.titleLarge.copy(letterSpacing = (-0.2).sp),
                        fontWeight = FontWeight.Bold)
                bar.subtitle?.let { Text(it, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium.copy(fontSize = if (root) 14.sp else 13.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            bar.badge?.let { (label, tone) -> FarmStatusChip(label, Modifier.padding(end = FarmSpace.Small), tone = tone) }
            bar.action?.let { action ->
                IconButton(onClick = action.onClick, modifier = Modifier.testTag(action.tag)) { FarmControlIcon(action.icon, action.label) }
            }
        } else Text("Inofarm", Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleLarge)
        if (!actionsBelow) tools()
    }
    if (actionsBelow) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically) { tools() }
    if (stackUnsent) unsentButton()
    if (allSent && manager && largeFont) allSentChip()
    if (sessionExpired) Text(
        "Sesi berakhir",
        Modifier.padding(bottom = FarmSpace.Tiny).semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error
    )
}

@Composable
internal fun ExpiredSessionNotice() {
    Notice("Sesi berakhir. Masuk lagi untuk mengirim catatan. Draf tetap bisa disimpan.", true)
}

@Composable private fun ActivityForm(state:ActivityUiState,context:CultivationUiState,vm:ActivityViewModel,worker:Boolean) {
    val draft=state.draft ?: return
    if (worker && draft.baseVersion != null) {
        val policy = CorrectionReference.policy(draft.date, draft.time, state.records.find { it.id == draft.id }?.serverBody?.optString("occurred_at"))
        LaunchedEffect(policy, draft.referencePolicy) { if (draft.referencePolicy != policy) vm.edit { it.copy(referencePolicy = policy) } }
    }
    val title = when {
        draft.baseVersion != null -> "Koreksi kegiatan"
        draft.type == ActivityType.MEASUREMENT -> "Catat pengukuran"
        else -> "Catat kegiatan"
    }
    if (worker) {
        val house = context.greenhouses.find { it.optString("id") == draft.greenhouseId }?.optString("name")
            ?: "Greenhouse terakhir tersimpan"
        val group = context.groups.find { it.optString("id") == draft.groupId }
        val action = WorkerFormActions(vm::saveAndClose, "Simpan sebagai draf", "finance-save-draft",
            "Periksa", "finance-review", state.saved)
        BotanicalForm(title, 1, state.busy, vm::saveAndClose, vm::review,
            "worker-activity-correction", hint = "Periksa membuka ringkasan dulu. Catatan dikirim saat ada koneksi.",
            errors = state.errors, message = state.message, workerActions = action) {
            if (draft.baseVersion != null) WorkerCorrectionCard(draft.reason, state.errors["reason"], "finance-reason") { reason ->
                vm.edit { it.copy(reason = reason) }
            }
            BotanicalScope(house, workerDraftScope(context, group))
            ActivityFormBody(state, context, vm, draft, worker = true)
        }
        return
    }
    run {
        val groupData = context.groups.find { it.optString("id") == draft.groupId }
        val age = runCatching {
            if (groupData == null) null else PlantAge.calculate(groupData.getString("sowing_date"),
                if (groupData.isNull("transplant_date")) null else groupData.getString("transplant_date"), draft.occurredAt())
        }.getOrNull()
        val figure = ageFigure(age?.hst?.toString()?.toIntOrNull(), age?.hss?.toString()?.toIntOrNull())
        val cancel = rememberEntryCancel(state.busy, vm::hasChanges, vm::cancel)
        FarmFormFrame(errors = state.errors,
            header = {
                FarmFormHeader(title, state.saved, "finance-draft-status", "finance-close", cancel, !state.busy,
                    showDraftStatus = false, closeLabel = "Batal", step = 1)
            },
            bar = {
                FarmFormBar("finance-cancel", cancel, "finance-review", "Simpan", vm::review, enabled = !state.busy, busy = state.busy, saveLabel = "Batal")
            }
        ) {
            val ghName = context.greenhouses.find { it.optString("id") == draft.greenhouseId }?.optString("name") ?: "Greenhouse terakhir tersimpan"
            FarmContextStrip(com.inofarm.jogja.feature.farmseason.RecordSeasonPick.stripTitle(context.seasons, groupData?.optString("season_id"), ghName),
                groupData?.optString("name"),
                figure?.let { (value, unit) -> "$unit $value" })
            ActivityFormBody(state, context, vm, draft, worker = false)
        }
    }
}

private fun workerDraftScope(context: CultivationUiState, group: org.json.JSONObject?): String? {
    val season = context.seasons.find { it.optString("id") == group?.optString("season_id") }
    return listOfNotNull(season?.optString("name"), group?.optString("name")).filter(String::isNotBlank)
        .distinct().joinToString(" · ").ifBlank { null }
}

@Composable private fun ActivityFormGroup(canopy:Boolean,title:String,content:@Composable ColumnScope.()->Unit) {
    if (LocalBotanicalWorker.current) BotanicalFormCard {
        Text(title, Modifier.semantics { heading() }, style = BotanicalType.cardTitle, color = botanical.ink)
        content()
    } else if (canopy) FarmFormSection(title, content = content) else FarmSection(title = title, content = content)
}

/** The form fields shared by the worker and manager layouts. Only the manager layout (canopy) changes shape; the worker body is as before. */
@Composable private fun ColumnScope.ActivityFormBody(state:ActivityUiState,context:CultivationUiState,vm:ActivityViewModel,draft:ActivityDraft,worker:Boolean) {
    val canopy = true
    ActivityFormGroup(canopy, if (worker) "Waktu (WIB)" else "Jenis dan waktu") {
        // A schedule, a correction or a measurement fixes the type; a worker's plain activity never offers Pengukuran.
        val typeLocked = worker && (draft.scheduleId != null || draft.baseVersion != null || draft.type == ActivityType.MEASUREMENT)
        val typeOptions = ActivityType.entries.filter { !worker || it != ActivityType.MEASUREMENT }.map { JSONObject().put("id",it.wire).put("name",it.label) }
        val pickType = { value: String -> vm.edit { it.copy(type=ActivityType.entries.single { type -> type.wire==value }) } }
        if (!typeLocked) {
            if (canopy) FarmChoiceChips("Jenis kegiatan", draft.type.wire, typeOptions, "finance-type", onSelect = pickType)
            else Choice("Jenis kegiatan",draft.type.wire,typeOptions,"finance-type") { value -> pickType(value) }
        } else Text(draft.type.label, style = BotanicalType.action, color = botanical.ink)
        if (worker) {
            WorkerEventTime(context, draft.greenhouseId, draft.groupId, draft.date, draft.time,
                { value -> vm.edit { it.copy(date = value) } }, { value -> vm.edit { it.copy(time = value) } },
                "finance", state.errors["occurred_at"], draft.baseVersion != null && draft.referencePolicy == "preserve",
                state.records.find { it.id == draft.id }?.serverBody?.optJSONObject("reference_snapshot")?.optJSONObject("age"))
        } else {
            val dateField: @Composable () -> Unit = {
                FinanceDateField("Tanggal kejadian",draft.date,{value -> vm.edit {it.copy(date=value)}},"finance-date",state.errors["occurred_at"])
            }
            val timeField: @Composable () -> Unit = {
                FinanceTimeField("Jam kejadian (WIB)",draft.time,{value -> vm.edit {it.copy(time=value)}},"finance-time")
            }
            if (draft.type == ActivityType.MEASUREMENT) {
                FarmWhenCard(draft.date, draft.time, "finance-time-edit", forceOpen = state.errors["occurred_at"] != null) { dateField(); timeField() }
            } else FarmFieldPair(dateField, timeField, minPairWidth = 340.dp) // side by side only where a date still fits
        }
    }
    // Managers see the results first; the skip toggle follows the details.
    val skippedGroup: @Composable () -> Unit = {
        ActivityFormGroup(canopy, "Pelaksanaan") {
            FarmCheckbox("Kegiatan dilewati", draft.skipped, { value -> vm.edit { it.copy(skipped = value) } },
                Modifier.testTag("finance-skipped"))
            if(draft.skipped) FinanceField("Alasan kegiatan dilewati",draft.skippedReason,{value -> vm.edit {it.copy(skippedReason=value)}},"finance-skipped-reason",state.errors["skipped_reason"],singleLine=false)
        }
    }
    if (worker) skippedGroup()
    if(draft.type in setOf(ActivityType.MEASUREMENT,ActivityType.NUTRITION) || draft.ec.isNotBlank() || draft.ppm.isNotBlank() || draft.ph.isNotBlank()) {
        ActivityFormGroup(canopy, if (worker) "Hasil ukur" else "Hasil ukur aktual") {
            val ecField: @Composable () -> Unit = {
                FinanceField("EC manual (mS/cm)",draft.ec,{value -> vm.edit {it.copy(ec=value)}},"finance-ec",state.errors["manual_ec"],keyboard=KeyboardType.Decimal,
                    suffix = if (canopy) "mS/cm" else null, prominent = canopy)
            }
            val ppmField: @Composable () -> Unit = {
                FinanceField("PPM manual (ppm)",draft.ppm,{value -> vm.edit {it.copy(ppm=value)}},"finance-ppm",state.errors["manual_ppm"],KeyboardType.Decimal,
                    suffix = if (canopy) "ppm" else null, prominent = canopy)
            }
            if (canopy) FarmFieldPair(ecField, ppmField) else { ecField(); ppmField() }
            if (worker && draft.type == ActivityType.MEASUREMENT) PpmReferenceWarning(context, draft)
            FinanceField("pH manual (0–14)",draft.ph,{value -> vm.edit {it.copy(ph=value)}},"finance-ph",state.errors["manual_ph"],KeyboardType.Decimal)
            if (worker && draft.type == ActivityType.MEASUREMENT) Text("EC dan PPM wajib diisi dan tidak dikonversi satu sama lain. Desimal pakai koma.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
    if(draft.type==ActivityType.STAGE || draft.stage.isNotBlank()) FinanceField("Kondisi stadia aktual",draft.stage,{value -> vm.edit {it.copy(stage=value)}},"finance-stage",state.errors["actual_stage"],hint="Dipilih dari kondisi aktual, bukan umur")
    if(draft.type in setOf(ActivityType.NUTRITION,ActivityType.SPRAY) || draft.materials.isNotEmpty()) {
        val materials=context.materials.filter {it.optString("greenhouse_id")==draft.greenhouseId}
        val units=context.units.filter {it.optString("greenhouse_id")==draft.greenhouseId}
        ActivityFormGroup(canopy, "Bahan aktual") {
        if(!draft.skipped && !context.loading && (materials.none {it.optBoolean("active",true)} || units.none {it.optBoolean("active",true)}))
            Notice("Bahan atau satuan belum tersedia untuk greenhouse ini. Perbarui, atau tambahkan di Kelola.")
        draft.materials.forEachIndexed { index,row ->
            val rowContent: @Composable ColumnScope.() -> Unit = {
                fun change(updated:MaterialDraft) { vm.edit {it.copy(materials=it.materials.toMutableList().apply {set(index,updated)})} }
                val material=materials.find {it.optString("id")==row.materialId}
                val compatibleUnits=units.filter {it.optString("dimension")==material?.optString("dimension") && (it.optBoolean("active",true) || it.optString("id")==row.unitId)}
                Choice("Bahan ${index+1}",row.materialId,materials.filter {it.optBoolean("active",true) || it.optString("id")==row.materialId},"finance-material-$index",master=MasterGap(AdminResource.MATERIAL,draft.greenhouseId)) {change(row.copy(materialId=it,unitId=""))}
                Choice("Satuan ${index+1}",row.unitId,compatibleUnits,"finance-unit-$index",master=MasterGap(AdminResource.UNIT,draft.greenhouseId)) {change(row.copy(unitId=it))}
                if(material!=null && compatibleUnits.isEmpty() && !context.loading)
                    Text("Belum ada satuan aktif dengan dimensi yang sesuai. Minta pengelola menambahkannya.")
                FinanceField("Jumlah ${index+1}",row.quantity,{change(row.copy(quantity=it))},"finance-quantity-$index",state.errors["materials.$index"],KeyboardType.Decimal,hint="Contoh 2,5")
            }
            val remove = { vm.edit {it.copy(materials=it.materials.filterIndexed { i,_ -> i!=index })} }
            if (canopy) FarmDetailCard("Hapus bahan ${index+1}", remove, "finance-material-remove-$index", rowContent)
            else FarmPanel {
                rowContent()
                TextButton(onClick=remove, modifier=Modifier.heightIn(min=FarmSpace.Touch)) {Text("Hapus bahan ${index+1}")}
            }
        }
        OutlinedButton(onClick={vm.edit {it.copy(materials=it.materials+MaterialDraft())}},enabled=draft.materials.size<30,
            shape=FarmShape.Control,modifier=Modifier.fillMaxWidth().heightIn(min=FarmSpace.Touch).testTag("finance-add-material")) {Text("Tambah bahan")}
        state.errors["materials"]?.let { Notice(it,true) }
        }
    }
    if (!worker) skippedGroup()
    var observationsOpen by rememberSaveable(draft.id) { mutableStateOf(draft.observations.values.any { it.isNotBlank() }) }
    ActivityFormGroup(canopy, "Catatan lapangan") {
        if(draft.type==ActivityType.GENERAL) Text(
            "Jelaskan pekerjaan seperti persemaian, kebersihan, polinasi, seleksi buah, atau penanganan hama.",
            style=MaterialTheme.typography.bodySmall
        )
        TextButton(onClick = { observationsOpen = !observationsOpen }, modifier = Modifier.heightIn(min = FarmSpace.Touch)
            .testTag("activity-observations")) {
            Text(if (observationsOpen) "Tutup isian pengamatan" else "Tambah pengamatan (opsional)")
        }
        Column(Modifier.animateContentSize(tween(190)), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        if (observationsOpen) ObservationField.entries.forEach { field ->
            val label = if (field.unit.isBlank()) field.label else "${field.label} (${field.unit})"
            val keyboard = when (field) {
                ObservationField.LEAF_COUNT -> KeyboardType.Number
                ObservationField.SAMPLE_BASIS -> KeyboardType.Text
                else -> KeyboardType.Decimal
            }
            FinanceField(label, draft.observations[field].orEmpty(),
                { value -> vm.edit { it.copy(observations = it.observations + (field to value)) } },
                "activity-${field.wire}", state.errors["observations.${field.wire}"], keyboard,
                hint = if (worker && field == ObservationField.SAMPLE_BASIS) "Misalnya 5 tanaman baris tengah, pohon tak berbuah 0" else null)
        }
        }
        FinanceField("Keterangan pekerjaan",draft.notes,{value -> vm.edit {it.copy(notes=value)}},"finance-notes",state.errors["notes"],singleLine=false)
    }
    if(draft.baseVersion!=null) {
        if (!worker) FinanceField(vm.reasonLabel,draft.reason,{value -> vm.edit {it.copy(reason=value)}},"finance-reason",state.errors["reason"])
        if(!worker) Choice("Acuan koreksi",draft.referencePolicy,listOf(JSONObject().put("id","preserve").put("name","Pertahankan tanggal/target historis"),JSONObject().put("id","refresh").put("name","Nilai ulang dengan acuan terkini")),"finance-reference-policy") {value -> vm.edit {it.copy(referencePolicy=value)}}
    }
    if(worker) {
        if (draft.type in setOf(ActivityType.NUTRITION, ActivityType.SPRAY, ActivityType.MEASUREMENT)) FarmInfoCard {
            ReferenceCards(context,draft.groupId,draft,worker=true)
            if (draft.type != ActivityType.MEASUREMENT) Text("Isi jumlah yang benar-benar dipakai, bukan angka anjuran.")
        }
    } else if(draft.baseVersion!=null && draft.referencePolicy=="preserve") {
        Notice("Koreksi mempertahankan tanggal dan target historis. Pilih nilai ulang bila acuan memang perlu diperbarui.")
        val historical=state.records.find {it.id==draft.id}?.serverBody?.optJSONObject("reference_snapshot")
        historical?.optJSONObject("age")?.let { age -> Text("HSS acuan: ${if(age.isNull("hss")) "belum tersedia" else age.optString("hss")} · HST acuan: ${if(age.isNull("hst")) "belum berlaku" else age.optString("hst")}") }
    } else ReferenceCards(context,draft.groupId,draft)
    state.message?.let { Notice(it,true) }
    state.errors.values.distinct().forEach { Notice(it,true) }
}

@Composable private fun ActivityReview(draft:ActivityDraft,context:CultivationUiState,busy:Boolean,onBack:()->Unit,onQueue:()->Unit,worker:Boolean=false,message:String?=null) {
    if (!worker) {
        val greenhouse = context.greenhouses.find { it.optString("id") == draft.greenhouseId }?.optString("name") ?: "Greenhouse terakhir tersimpan"
        FarmReviewFrame(if (draft.type == ActivityType.MEASUREMENT) "pengukuran" else "kegiatan", "$greenhouse · ${whenLabel(draft.date, draft.time)}",
            FarmIcon.CheckList, busy, "finance-queue", "finance-back", onBack, onQueue, summary = true) {
            // A refused save (for example a rejection still waiting) must be visible here, not only on the closed form.
            message?.let { Notice(it, true) }
            if(draft.replaceValidationRejected) Notice("Perbaikan ini dikirim sebagai catatan baru. Catatan yang ditolak tetap ada di riwayat dan tidak dikirim ulang.")
            FarmFormSection("Rincian") { ActivityReviewFacts(draft, context, readable = true) }
        }
        return
    }
    val greenhouse = context.greenhouses.find { it.optString("id") == draft.greenhouseId }?.optString("name") ?: "Greenhouse terakhir tersimpan"
    val group = context.groups.find { it.optString("id") == draft.groupId }
    val rows = buildList {
        add(KvRow("Waktu", whenLabel(draft.date, draft.time)))
        add(KvRow("Kegiatan", draft.type.label))
        if (draft.ageBasis.isNotBlank()) add(KvRow("Umur tanaman", "${draft.ageBasis.uppercase()} ${draft.ageDay}"))
        if (draft.skipped) add(KvRow("Alasan kegiatan dilewati", draft.skippedReason))
        if (draft.ec.isNotBlank()) add(KvRow("EC", "${measureText(draft.ec)} mS/cm"))
        if (draft.ppm.isNotBlank()) add(KvRow("PPM", "${measureText(draft.ppm)} ppm"))
        add(KvRow("pH", draft.ph))
        add(KvRow("Fase", draft.stage))
        draft.materials.forEach { item ->
            add(KvRow(context.materials.find { it.optString("id") == item.materialId }?.optString("name") ?: "Bahan",
                "${item.quantity} ${context.units.find { it.optString("id") == item.unitId }?.optString("name").orEmpty()}".trim()))
        }
        draft.observations.forEach { (field, value) -> add(KvRow(field.label, "$value ${field.unit}".trim())) }
        add(KvRow("Catatan", draft.notes))
        add(KvRow("Alasan koreksi", draft.reason))
    }
    BotanicalForm(if (draft.baseVersion == null) "Catat kegiatan" else "Koreksi kegiatan", 2, busy,
        onBack, onQueue, "worker-activity-review", hint = "Catatan dikirim saat ada koneksi.",
        message = message, closeTag = "finance-back-close", workerActions = workerReviewActions(onBack)) {
        com.inofarm.jogja.feature.activities.BotanicalReviewBody(greenhouse, workerDraftScope(context, group), rows, worker = true) {
            if (draft.replaceValidationRejected) BotanicalBanner(
                "Perbaikan ini dikirim sebagai catatan baru. Catatan yang ditolak tetap ada di riwayat dan tidak dikirim ulang.", BannerTone.Info)
        }
    }
}

@Composable private fun ColumnScope.ActivityReviewFacts(draft:ActivityDraft,context:CultivationUiState,readable:Boolean=false) {
            if (draft.runningPeriodVersion != null) ManagerDraftParents(context, draft.greenhouseId, draft.groupId)
            FarmFact(if (draft.greenhouseLevel) "Greenhouse" else "Varietas", if (draft.greenhouseLevel) (context.greenhouses.find { it.optString("id") == draft.greenhouseId }?.optString("name") ?: "Greenhouse")
                else com.inofarm.jogja.feature.harvest.varietyName(context, context.groups.find {it.optString("id")==draft.groupId})
                    ?: context.groups.find {it.optString("id")==draft.groupId}?.optString("name") ?: "Nama belum tersedia")
            FarmFact("Waktu kejadian", if (readable) whenLabel(draft.date, draft.time) else "${draft.date} ${draft.time} WIB")
            if (draft.ageBasis.isNotBlank()) FarmFact("Umur tanaman", "${draft.ageBasis.uppercase()} ${draft.ageDay}")
            if (draft.skipped) FarmFact("Alasan kegiatan dilewati", draft.skippedReason)
            else Text("Kegiatan selesai",style=MaterialTheme.typography.labelMedium)
            if(draft.ec.isNotBlank()) FarmFact("EC manual", "${measureText(draft.ec)} mS/cm", prominent = true)
            if(draft.ppm.isNotBlank()) FarmFact("PPM manual", "${measureText(draft.ppm)} ppm", prominent = true)
            if(draft.ph.isNotBlank()) FarmFact("pH manual", measureText(draft.ph))
            if(draft.stage.isNotBlank()) FarmFact("Stadia/Fase aktual", draft.stage)
            draft.materials.forEach { item ->
                val name=context.materials.find {it.optString("id")==item.materialId}?.optString("name") ?: "Bahan"
                val unit=context.units.find {it.optString("id")==item.unitId}?.optString("name").orEmpty()
                FarmFact(name, "${item.quantity} $unit".trim())
            }
            ObservationFacts(draft)
            if (draft.notes.isNotBlank()) FarmFact("Keterangan", draft.notes)
            if(draft.reason.isNotBlank()) FarmFact("Alasan koreksi", draft.reason)
}

internal fun OperationalKind.icon(): FarmIcon = when (this) {
    OperationalKind.ACTIVITY -> FarmIcon.CheckList; OperationalKind.HARVEST -> FarmIcon.Basket
    OperationalKind.EXPENSE -> FarmIcon.Wallet; OperationalKind.COST_ALLOCATION -> FarmIcon.Allocate
    OperationalKind.SALE -> FarmIcon.TrendUp; OperationalKind.ASSET -> FarmIcon.Asset
    OperationalKind.DEPRECIATION -> FarmIcon.Depreciation
}

/** "Dibatalkan" wins over the sync state; otherwise the sync state with a tone that matches its meaning. */
internal fun recordStatus(record: LocalRecord): Pair<String, FarmTone> = when {
    record.body.optString("record_state") == "cancelled" -> "Dibatalkan" to FarmTone.Muted
    record.syncState.needsReview -> record.syncState.label() to FarmTone.Error
    record.syncState == SyncState.ACCEPTED -> record.syncState.label() to FarmTone.Good
    else -> record.syncState.label() to FarmTone.Amber
}

/**
 * A manager's record detail (UI audit 28 Nov 2026, U3): the shell bar carries the title and back arrow, a forest
 * header names the kind, greenhouse and status once, facts read as label/value rows, and every follow-up action is a
 * row in one "Tindakan" card instead of a stack of outlined buttons.
 */
@Composable private fun ManagerRecordDetail(record: LocalRecord, context: CultivationUiState, kind: OperationalKind, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = FarmSpace.Large),
        verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        val (status, tone) = recordStatus(record)
        val greenhouse = context.greenhouses.find { it.optString("id") == record.greenhouseId }?.optString("name")
        // The header grows out of the row that was tapped and the facts follow a beat later (UI audit 28 Nov 2026, U6 M2):
        // a short scale and fade, never a slide, so the shell's shared axis stays the only movement across the screen.
        val arrive = remember(record.id) { Animatable(0f) }
        LaunchedEffect(record.id) { arrive.animateTo(1f, tween(FarmMotion.Depth, easing = FarmMotion.EmphasizedDecelerate)) }
        // Mockup detail pages: a light header (the kind's tinted tile, "Panen · GH2", the day) so the figure below is the
        // screen's one dark block.
        Row(Modifier.testTag("record-detail-header").graphicsLayer {
            val t = arrive.value
            alpha = 0.4f + 0.6f * t
            val s = 0.94f + 0.06f * t
            scaleX = s; scaleY = s
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
        }.padding(horizontal = FarmSpace.Tiny), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            // An activity names its type (Pengukuran manual, Nutrisi…) instead of the generic "Kegiatan".
            val typed = if (kind == OperationalKind.ACTIVITY) activityHeading(record.body) else null
            val kindTone = when (kind) {
                OperationalKind.ACTIVITY -> FarmTone.Info
                OperationalKind.HARVEST -> FarmTone.Good
                OperationalKind.SALE -> FarmTone.Sales
                else -> FarmTone.Neutral
            }
            FarmIconTile(typed?.second ?: kind.icon(), tone = kindTone, size = 56.dp, shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                // Mockup: title 19/700 alone, "GH1 · 18 Nov 2026, 21.44 WIB" under it.
                Text(typed?.first ?: kind.label.replaceFirstChar { it.uppercase() },
                    Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, lineHeight = 24.sp), fontWeight = FontWeight.Bold)
                val day = listOf("occurred_at", "paid_at", "created_at").firstNotNullOfOrNull { key ->
                    record.body.optString(key).takeUnless { record.body.isNull(key) || it.isBlank() }
                }?.let { runCatching {
                    val at = java.time.OffsetDateTime.parse(it).atZoneSameInstant(java.time.ZoneId.of("Asia/Jakarta"))
                    val clock = if (kind == OperationalKind.HARVEST) "" else ", %02d.%02d WIB".format(at.hour, at.minute)
                    listOfNotNull(greenhouse?.takeIf { g -> g.isNotBlank() }, com.inofarm.jogja.core.design.dateLabel(at.toLocalDate()) + clock).joinToString(" · ")
                }.getOrNull() }
                day?.let { Text(it, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            FarmStatusChip(status, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, tone = tone)
        }
        Column(Modifier.graphicsLayer {
            val t = ((arrive.value - 0.25f) / 0.75f).coerceIn(0f, 1f)
            alpha = t; translationY = (1f - t) * 12.dp.toPx()
        }, verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            CompositionLocalProvider(LocalRecordHeaderShown provides true) { content() }
        }
    }
}

/** One card of follow-up actions; rows are [FarmActionRow]s separated by inset dividers. */
@Composable internal fun RecordActions(rows: List<@Composable () -> Unit>) {
    if (rows.isEmpty()) return
    FarmPanel(Modifier.testTag("record-actions"), title = "Tindakan") {
        Column {
            rows.forEachIndexed { index, row ->
                if (index > 0) com.inofarm.jogja.core.design.FarmRowDivider(44.dp)
                row()
            }
        }
    }
}

@Composable internal fun RecordDetail(record:LocalRecord,session:FinanceSession,context:CultivationUiState,onClose:()->Unit,onEdit:()->Unit,
    kind:OperationalKind=OperationalKind.ACTIVITY,returnToQueue:Boolean=false,checks: Map<String, String> = emptyMap(),
    actions:@Composable ()->Unit={}) {
    val inBar = session.role == UserRole.MANAGER &&
        rememberShellBar("Detail ${kind.label}", null, if (returnToQueue) "Kembali ke belum terkirim" else "Kembali ke riwayat", onBack = onClose)
    if (inBar) {
        ManagerRecordDetail(record, context, kind) {
            // An activity lays out its own tiles and panels; a card around them would nest cards.
            if ((kind == OperationalKind.ACTIVITY && !com.inofarm.jogja.feature.activities.domain.EntryDraft.isEntry(record.body)) || kind == OperationalKind.HARVEST) {
                RecordFacts(record, session, context, kind)
                record.error?.let { FarmPanel { ErrorReasons(it) } }
            } else FarmPanel {
                CompositionLocalProvider(com.inofarm.jogja.core.design.LocalFarmFactsInline provides true) {
                    RecordFacts(record, session, context, kind)
                }
                record.error?.let { ErrorReasons(it) }
            }
            actions()
        }
        return
    }
    val worker = LocalBotanicalWorker.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = FarmSpace.Medium),
        verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        if (worker) {
            val line = com.inofarm.jogja.feature.history.workerRecordLine(record, kind, context, checks, mine = false)
            val season = com.inofarm.jogja.feature.history.RecordPages.season(record, context)
            val seasonName = season?.optString("farm_season_name")?.takeUnless { it.isBlank() || it == "null" }
                ?: season?.optString("name")?.takeIf(String::isNotBlank)
            val glyph = when (line.mark) {
                com.inofarm.jogja.feature.history.RowMark.Measurement -> BotanicalIcon.Drop
                com.inofarm.jogja.feature.history.RowMark.Harvest -> BotanicalIcon.Harvest
                else -> BotanicalIcon.Activity
            }
            BotanicalScope(line.title, listOfNotNull(line.house, seasonName).joinToString(" · "), glyph)
            val tone = when (line.tone) {
                com.inofarm.jogja.feature.history.RowTone.Bad -> BannerTone.Bad
                com.inofarm.jogja.feature.history.RowTone.Warn -> BannerTone.Warn
                com.inofarm.jogja.feature.history.RowTone.Good -> BannerTone.Ok
                else -> BannerTone.Info
            }
            BotanicalBanner(line.status, tone)
            com.inofarm.jogja.feature.history.FactsCard("Rincian") {
                RecordFacts(record, session, context, kind)
            }
            com.inofarm.jogja.feature.history.FactsCard("Pencatatan") {
                BotanicalKv(listOf(KvRow("Dicatat oleh", line.recorder ?: if (record.recorderId() == session.scope.accountId ||
                    record.serverVersion == null) session.name else "Nama pencatat belum tersedia"),
                    KvRow("Waktu kejadian", com.inofarm.jogja.feature.history.RecordText.full(line.at))))
            }
            record.error?.let { BotanicalFormCard { ErrorReasons(it) } }
        } else {
            FarmPageTitle("Detail ${kind.label}")
            FarmPanel {
                if (session.role == UserRole.WORKER) FarmStatusChip(record.syncState.label(), tone = when {
                    record.syncState.needsReview -> FarmTone.Error
                    record.syncState == SyncState.ACCEPTED -> FarmTone.Good
                    else -> FarmTone.Amber
                }) else RecordStatus(record.syncState)
                RecordFacts(record,session,context,kind)
                record.error?.let { ErrorReasons(it) }
            }
        }
        val own=record.recorderId().let {it.isBlank() || it==session.scope.accountId}
        if(record.body.optString("record_state")!="cancelled" && (own || session.role==UserRole.MANAGER)) {
            val editLabel = if(record.serverVersion==null) "Lanjutkan draf" else "Koreksi catatan"
            if (session.role == UserRole.WORKER) {
                if (LocalBotanicalWorker.current) BotanicalButton(editLabel, "finance-edit", modifier = Modifier.fillMaxWidth(),
                    icon = BotanicalIcon.Pencil, click = onEdit)
                else Button(onClick=onEdit,shape=FarmShape.Control,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp).testTag("finance-edit")) {Text(editLabel)}
                if (record.serverVersion != null) Text("Koreksi membuat revisi baru dan dicek ulang oleh pengelola. Alasan koreksi wajib. Pembatalan hanya bisa dilakukan pengelola.",
                    style = if (worker) BotanicalType.note else MaterialTheme.typography.bodySmall,
                    color = if (worker) botanical.muted else MaterialTheme.colorScheme.onSurfaceVariant)
            } else OutlinedButton(onClick=onEdit,modifier=Modifier.fillMaxWidth().testTag("finance-edit")) {Text(editLabel)}
        }
        actions()
        OutlinedButton(onClick=onClose,shape=FarmShape.Control,modifier=Modifier.fillMaxWidth().heightIn(min=FarmSpace.Touch)) {
            Text(if (returnToQueue) "Kembali ke belum terkirim" else "Kembali ke riwayat")
        }
    }
}
@Composable private fun ObservationFacts(draft: ActivityDraft) {
    draft.observations.filterValues { it.isNotBlank() }.forEach { (field, value) ->
        FarmFact(field.label, "$value ${field.unit}".trim())
    }
}

@Composable internal fun ActivityFacts(record:LocalRecord,session:FinanceSession,context:CultivationUiState, showComparison: Boolean = true) {
        if(session.role==UserRole.MANAGER && LocalRecordHeaderShown.current && !com.inofarm.jogja.feature.activities.domain.EntryDraft.isEntry(record.body)) {
            ManagerActivityFacts(record,session,context); return
        }
        if(record.body.optString("record_state")=="cancelled") Text("Dibatalkan",color=MaterialTheme.colorScheme.error)
        if(com.inofarm.jogja.feature.activities.domain.EntryDraft.isEntry(record.body)) {
            // A greenhouse entry still on the device: it becomes one record per section when sent.
            val entry=com.inofarm.jogja.feature.activities.domain.EntryDraft.from(record.body)
            Text("Isian kegiatan · ${whenLabel(entry.date, entry.time)}")
            if(entry.ageBasis.isNotBlank()) Text("Umur tanaman: ${entry.ageBasis.uppercase()} ${entry.ageDay}")
            entry.measurements.filter { it.filled }.forEach { m ->
                Text(listOfNotNull(com.inofarm.jogja.feature.activities.MeasureMoments[m.moment], "EC ${m.ec}", m.ppm.takeIf { it.isNotBlank() }?.let { "PPM $it" },
                    m.ph.takeIf { it.isNotBlank() }?.let { "pH $it" }).joinToString(" · "))
            }
            if(entry.nutritionMaterials.isNotEmpty()) Text("Nutrisi AB Mix: ${entry.nutritionMaterials.size} bahan")
            if(entry.hasSpray) Text("Penyemprotan: ${entry.spray.size} bahan")
            if(entry.stage.isNotBlank()) Text("Stadia/Fase: ${entry.stage}")
            if(entry.notes.isNotBlank()) Text(entry.notes)
            return
        }
        val shown=runCatching {ActivityDraft.from(record.id,record.greenhouseId,record.body,record.baseVersion)}.getOrNull()
        shown?.let { draft ->
            // Greenhouse-level records cover every variety; only a spray names one (17 Nov 2026).
            Text(if(draft.greenhouseLevel) (context.greenhouses.find { it.optString("id") == draft.greenhouseId }?.optString("name") ?: "Greenhouse") else com.inofarm.jogja.feature.harvest.varietyName(context, context.groups.find {it.optString("id")==draft.groupId})
                ?: context.groups.find {it.optString("id")==draft.groupId}?.optString("name") ?: "Varietas")
            Text("${draft.type.label} · ${whenLabel(draft.date, draft.time)}")
            if(draft.ageBasis.isNotBlank()) Text("Umur tanaman: ${draft.ageBasis.uppercase()} ${draft.ageDay}")
            if(draft.sprayDate.isNotBlank()) Text("Disemprot ${dayText(draft.sprayDate)} ·${com.inofarm.jogja.feature.activities.SprayPeriods[draft.sprayPeriod].orEmpty()}")
            com.inofarm.jogja.feature.activities.MeasureMoments[draft.measurementMoment]?.let { Text("Diukur $it".replaceFirstChar { c -> c.uppercase() }) }
            Text(if(draft.skipped) "Dilewati: ${draft.skippedReason}" else "Kegiatan selesai")
            if(draft.ec.isNotBlank()) Text("EC manual: ${measureText(draft.ec)} mS/cm")
            if(draft.ppm.isNotBlank()) Text("PPM manual: ${measureText(draft.ppm)} ppm")
            if(draft.ph.isNotBlank()) Text("pH manual: ${measureText(draft.ph)}")
            if(draft.stage.isNotBlank()) Text("Stadia/Fase aktual: ${draft.stage}")
            draft.materials.forEach { material -> Text("${context.materials.find {it.optString("id")==material.materialId}?.optString("name") ?: material.name.trim().ifBlank { "Bahan ${material.materialId.take(8)}" }}: ${
                if(material.quantity.isBlank()) "dosis tidak dicatat" else "${measureText(material.quantity)} ${context.units.find {it.optString("id")==material.unitId}?.optString("name").orEmpty()}"}") }
            ObservationFacts(draft)
            Text(draft.notes)
        } ?: Text(record.body.optString("notes"))
        val recorder=record.body.optString("recorded_by_name").ifBlank {record.serverBody?.optString("recorded_by_name").orEmpty()}.ifBlank {
            if(record.serverVersion==null || record.recorderId()==session.scope.accountId) session.name else "Nama pencatat belum tersedia"
        }
        Text("Pencatat: $recorder")
        if(session.role==UserRole.MANAGER) Text(record.serverVersion?.let { if(it>1) "Sudah diubah ${it-1} kali" else "Belum pernah diubah" } ?: "Belum tersimpan")
        val snapshot=record.body.optJSONObject("reference_snapshot")
        snapshot?.let { snap -> val age=snap.optJSONObject("age")
            // A typed plant age (K6) replaces the computed one; the computed age stays for older records only.
            if(shown?.ageBasis.isNullOrBlank()) {
                Text("HSS ${if(age?.isNull("hss")==false) age.optString("hss") else "belum tersedia"} · HST ${if(age?.isNull("hst")==false) age.optString("hst") else "belum berlaku"}")
                age?.optJSONArray("reasons")?.let { a -> repeat(a.length()) {Text(a.getString(it))} }
            }
            if (showComparison) snap.optJSONObject("checks")?.let { checks -> checks.keys().forEach { parameter -> val check=checks.getJSONObject(parameter)
                val worker=session.role==UserRole.WORKER
                val verdict=when(check.optString("status")) {"delta_only" -> if(worker) null else "selisih ${check.optString("delta")}";"within_range" -> "dalam rentang";"outside_range" -> "di luar rentang";else -> if(worker) null else "belum dapat dibandingkan"}
                verdict?.let { Text("${when(parameter) {"manual_ec" -> "EC";"manual_ppm" -> "PPM";else -> "pH"}}: $it") }
                if(!worker) check.optJSONArray("reasons")?.let { a -> repeat(a.length()) {Text(a.getString(it),style=MaterialTheme.typography.bodySmall)} } } }
        }
}

@Composable private fun ReferenceCards(context:CultivationUiState,group:String,draft:ActivityDraft?,worker:Boolean=false) {
    val instant=draft?.let { runCatching {OffsetDateTime.parse(it.occurredAt()).toInstant()}.getOrNull() }
    if(draft!=null && !worker) {
        val groupData=context.groups.find {it.optString("id")==group}
        val age=runCatching { if(groupData==null) null else PlantAge.calculate(groupData.getString("sowing_date"),if(groupData.isNull("transplant_date")) null else groupData.getString("transplant_date"),draft.occurredAt()) }.getOrNull()
        if(age!=null) { Text("HSS ${age.hss ?: "belum tersedia"} · HST ${age.hst ?: "belum berlaku"}");age.reasons.forEach {Text(it,style=MaterialTheme.typography.bodySmall)} }
        else Text("Umur belum dapat ditentukan dari tanggal yang tersedia.",style=MaterialTheme.typography.bodySmall)
    }
    val targets=context.targets.filter { it.optString("planting_group_id")==group && it.optBoolean("active",true) && (draft!=null || it.optString("parameter")!="manual_ph") && (draft==null || it.optString("activity_type")==draft.type.wire) }.filter { target ->
        instant==null || runCatching { !instant.isBefore(OffsetDateTime.parse(target.getString("effective_from")).toInstant()) && (target.isNull("effective_until") || instant.isBefore(OffsetDateTime.parse(target.getString("effective_until")).toInstant())) }.getOrDefault(false)
    }
    if(worker) {
        targets.forEach { target ->
            fun text(key:String)=target.takeUnless {it.isNull(key)}?.optString(key)
            workerTargetLine(target.optString("parameter"),target.optString("unit"),text("target_value"),text("minimum"),text("maximum"))?.let { Text(it,style=MaterialTheme.typography.bodyMedium) }
        }
        return
    }
    if(targets.isEmpty()) Notice("Belum ada target untuk waktu ini. Nilai aktual tetap dicatat.")
    targets.forEach { target -> ReferenceCard {
        Text("Acuan ${if(target.optString("parameter")=="manual_ppm") "PPM" else "pH"} · versi ${target.optInt("version")}",fontWeight=FontWeight.SemiBold)
        val single=if(target.isNull("target_value")) null else target.optString("target_value")
        Text(if(single!=null) "$single ${target.optString("unit")}" else if(!target.isNull("minimum") && !target.isNull("maximum")) "${target.optString("minimum")} – ${target.optString("maximum")} ${target.optString("unit")}" else "Aturan acuan belum lengkap")
        if(single!=null && target.isNull("tolerance")) Text("Tanpa toleransi: hanya selisih, belum dapat menyimpulkan kesesuaian.",style=MaterialTheme.typography.bodySmall)
        Text("Aktual tidak diisi dari target.",style=MaterialTheme.typography.bodySmall)
    } }
}

@Composable private fun ReferenceCard(content:@Composable ColumnScope.()->Unit) {
    if (LocalCanopyForm.current) FarmInfoCard(content)
    else OutlinedCard { Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp),content=content) }
}

@Composable internal fun ErrorReasons(error:JSONObject) {
    val messages=mutableListOf<String>()
    error.optString("message").takeIf {it.isNotBlank()}?.let {messages.add(it)}
    error.optJSONArray("reasons")?.let { reasons -> repeat(reasons.length()) {messages.add(reasons.getString(it))} }
    error.optJSONObject("field_errors")?.let { fields ->
        fields.keys().forEach { key -> fields.optJSONArray(key)?.let { values -> repeat(values.length()) {messages.add("$key: ${values.getString(it)}")} } }
    }
    messages.distinct().forEach { Text(it,color=MaterialTheme.colorScheme.error) }
}
/** A field's error in the same place and style as a text field's supporting text, for pickers and chips. */
@Composable internal fun FieldError(message: String) {
    Text(message, Modifier.farmErrorAnchor(message).padding(start = FarmSpace.Medium).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}
@Composable internal fun Notice(message:String,error:Boolean=false) {
    if (LocalBotanicalUi.current) { BotanicalBanner(message, if (error) BannerTone.Bad else BannerTone.Info); return }
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (error) colors.errorContainer else colors.secondaryContainer,
        contentColor = if (error) colors.onErrorContainer else colors.onSecondaryContainer,
        shape = FarmShape.Control,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
    ) { Text(message, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium) }
}
/** Field corner in Canopy forms (mockup `.in`, 13 px). */
internal val CanopyFieldShape = androidx.compose.foundation.shape.RoundedCornerShape(13.dp)
@Composable internal fun FinanceField(label:String,value:String,onChange:(String)->Unit,tag:String,error:String?=null,keyboard:KeyboardType=KeyboardType.Text,hint:String?=null,singleLine:Boolean=true,enabled:Boolean=true,suffix:String?=null,prominent:Boolean=false,visual:androidx.compose.ui.text.input.VisualTransformation=androidx.compose.ui.text.input.VisualTransformation.None,placeholder:String?=null,leadingIcon:(@Composable ()->Unit)?=null,trailingAction:(@Composable ()->Unit)?=null) {
    if (LocalBotanicalUi.current) {
        val optional = label.endsWith("(opsional)")
        val money = visual === com.inofarm.jogja.core.design.IdrGrouping
        BotanicalField(label.removeSuffix("(opsional)").trim(), value, if (money) ({ onChange(it.replace('.', ',')) }) else onChange, tag, optional,
            placeholder.orEmpty(), enabled, error, KeyboardOptions(keyboardType = keyboard), if (suffix == "Rp") suffix else null, visual,
            suffix.takeIf { it != "Rp" }, singleLine, hint = hint, leading = leadingIcon, trailing = trailingAction)
        return
    }
    val canopy = LocalCanopyForm.current
    val labelAbove = LocalDensity.current.fontScale > 1.5f || canopy
    // Grouped amounts show dots as thousands separators, so a typed dot becomes the decimal comma: what is shown is what is saved.
    val grouped = visual === com.inofarm.jogja.core.design.IdrGrouping
    val change: (String) -> Unit = if (grouped) { text -> onChange(text.replace('.', ',')) } else onChange
    // At large font sizes a long amount scrolls inside its single line, so the whole value is read back where it can wrap.
    val largeAmount = grouped && LocalDensity.current.fontScale > 1.3f
    val support = listOfNotNull(error ?: hint, if (largeAmount && value.isNotBlank()) "Tertulis: " + com.inofarm.jogja.core.design.IdrGrouping.group(value) else null)
        .joinToString("\n").ifEmpty { null }
    Column(Modifier.fillMaxWidth().farmErrorAnchor(error), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Canopy fields follow the mockup `.fl`/`.in`: label 12.5/600 above, radius 13, divider edge, brand when focused.
        if (labelAbove) Text(label, Modifier.clearAndSetSemantics {}, style = if (canopy) MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp) else MaterialTheme.typography.labelLarge,
            fontWeight = if (canopy) androidx.compose.ui.text.font.FontWeight.SemiBold else null)
        OutlinedTextField(
            value, change, shape = if (canopy) CanopyFieldShape else FarmShape.Control,
            suffix = if (largeAmount) null else suffix?.let { unit -> { Text(unit) } },
            textStyle = if (prominent && largeAmount) MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum")
                else if (prominent && canopy) MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontFeatureSettings = "tnum")
                else if (prominent) MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum")
                else if (canopy) LocalTextStyle.current.copy(fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                else LocalTextStyle.current,
            colors = if (canopy) OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                focusedBorderColor = MaterialTheme.colorScheme.primary
            ) else OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedContainerColor = MaterialTheme.colorScheme.surface
            ),
            label = if (labelAbove) null else ({ Text(label) }),
            placeholder = placeholder?.let { example -> { Text(example) } },
            isError = error != null,
            supportingText = support?.let { message -> { Text(message) } }, trailingIcon = trailingAction, leadingIcon = leadingIcon, visualTransformation = visual,
            singleLine = singleLine, enabled = enabled, keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            modifier = Modifier.fillMaxWidth().testTag(tag).semantics { if (labelAbove) contentDescription = label }
        )
    }
}
/** A picker whose list comes from one greenhouse's master data, so an empty list can say what is missing and where to add it. */
internal class MasterGap(val resource: AdminResource, val greenhouseId: String)

/** Opens Kelola on [AdminResource] for a greenhouse with its add form open. Provided for the manager only; a worker asks a manager. */
internal val LocalAddMaster = staticCompositionLocalOf<((AdminResource, String) -> Unit)?> { null }

@Composable internal fun Choice(
    label: String, selected: String?, options: List<JSONObject>, tag: String,
    loading: Boolean = false, master: MasterGap? = null, error: String? = null,
    /** A filter button (mockup `.in` on cream, lifted): the value on one line, the label read by TalkBack only. */
    compact: Boolean = false, onSelect: (String) -> Unit
) {
    val addMaster = LocalAddMaster.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    var sheet by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    var restoreFocus by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (!expanded && restoreFocus) {
            focus.requestFocus()
            restoreFocus = false
        }
    }
    val dialogOnly = LocalFarmDialogPicker.current
    val value = options.find { it.optString("id") == selected }?.optString("name")
        ?: if (selected.isNullOrEmpty()) "Belum dipilih" else "Pilihan tersimpan belum tersedia"
    if (LocalBotanicalUi.current) BotanicalSelect(if (compact) "" else label, value, tag, error != null, selected.isNullOrEmpty(),
        Modifier.focusRequester(focus).onFocusChanged { focused = it.isFocused }, label) {
        restoreFocus = focused; sheet = !dialogOnly; expanded = true
    }
    else OutlinedButton(
        onClick = {
            restoreFocus = focused
            sheet = !dialogOnly && options.size > 6
            expanded = true
        }, shape = if (compact) CanopyFieldShape else if (LocalCanopyForm.current) CanopyFieldShape else FarmShape.Control,
        colors = ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface),
        border = if (compact && error == null) null else BorderStroke(if (error != null) 2.dp else 1.dp, if (error != null) MaterialTheme.colorScheme.error
            else if (LocalCanopyForm.current) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.outline),
        contentPadding = if (compact) PaddingValues(start = 14.dp, end = 12.dp) else ButtonDefaults.ContentPadding,
        modifier = Modifier.fillMaxWidth().then(if (compact) Modifier.farmShadow(CanopyFieldShape, listOf(com.inofarm.jogja.core.design.FarmShadowLayer(1.dp, 2.dp, 0.08f)),
                MaterialTheme.colorScheme.surface).semantics { contentDescription = "$label: $value" } else Modifier)
            .heightIn(min = if (compact) 46.dp else FarmSpace.Touch).testTag(tag)
            .focusRequester(focus).onFocusChanged { focused = it.isFocused }
    ) {
        if (compact) Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp), fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        else Column(Modifier.weight(1f).padding(vertical = FarmSpace.Tiny), verticalArrangement = Arrangement.spacedBy(FarmSpace.Tiny)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
        Spacer(Modifier.width(if (compact) 6.dp else FarmSpace.Small))
        if (compact) Box(Modifier.size(18.dp)) { FarmControlIcon(FarmIcon.ChevronDown, null) } else FarmControlIcon(FarmIcon.ChevronDown, null)
    }
    error?.let { FieldError(it) }
    if (expanded) FarmPicker(
        title = "Pilih ${label.replaceFirstChar { it.lowercaseChar() }}",
        options = options.map {
            FarmOption(it.getString("id"), it.optString("choice_label").ifBlank { it.getString("name") },
                it.optString("choice_detail").takeIf(String::isNotBlank))
        },
        selected = selected,
        optionTag = { "$tag-option-$it" },
        onDismiss = { expanded = false },
        onSelect = { expanded = false; onSelect(it) },
        sheet = sheet && !dialogOnly,
        loading = loading,
        emptyMessage = master?.let { gap ->
            val thing = gap.resource.label.lowercase()
            if (addMaster != null) "Belum ada $thing di greenhouse ini. Tambahkan dulu, isian ini tetap tersimpan."
            else "Belum ada $thing di greenhouse ini. Minta pengelola menambahkannya di Kelola."
        } ?: "Belum ada pilihan pada data yang tersedia.",
        emptyAction = if (master != null && addMaster != null)
            "Tambah ${master.resource.label.lowercase()}" to { expanded = false; addMaster(master.resource, master.greenhouseId) }
            else null
    )
}


/** Amber note under the PPM field when the typed value sits outside the reference that applies at the chosen time. */
@Composable private fun PpmReferenceWarning(context: CultivationUiState, draft: ActivityDraft) {
    val at = runCatching { OffsetDateTime.parse(draft.occurredAt()).toInstant() }.getOrNull() ?: return
    val target = com.inofarm.jogja.feature.context.applicableTarget(context.targets, draft.groupId, "manual_ppm", at) ?: return
    fun text(key: String) = target.takeUnless { it.isNull(key) }?.optString(key)
    val ppm = draft.ppm.replace(',', '.')
    val position = com.inofarm.jogja.feature.context.ppmPosition(text("minimum"), text("maximum"), text("target_value"), text("tolerance"), ppm)
    val bounds = com.inofarm.jogja.feature.context.ppmBounds(text("minimum"), text("maximum"), text("target_value"), text("tolerance")) ?: return
    val format = java.text.DecimalFormat("#,##0.##", java.text.DecimalFormatSymbols(Locale.forLanguageTag("id-ID")))
    val message = when (position) {
        com.inofarm.jogja.feature.context.PpmPosition.BELOW -> "PPM di bawah acuan ${format.format(bounds.first)} ppm. Tetap bisa dikirim."
        com.inofarm.jogja.feature.context.PpmPosition.ABOVE -> "PPM di atas acuan ${format.format(bounds.second)} ppm. Tetap bisa dikirim."
        else -> return
    }
    val (container, content) = farmToneColors(FarmTone.Amber)
    Row(Modifier.fillMaxWidth().background(container, FarmShape.Tile).padding(FarmSpace.Medium).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small), verticalAlignment = Alignment.CenterVertically) {
        CompositionLocalProvider(LocalContentColor provides content) { FarmControlIcon(FarmIcon.AlertTriangle, null) }
        Text(message, style = MaterialTheme.typography.bodyMedium, color = content)
    }
}

/** Swallows every touch while [hold] is true. The controls underneath stay visible and keep their own disabled state. */
private fun Modifier.holdTouches(hold: Boolean): Modifier = if (!hold) this else pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.forEach { it.consume() }
    }
}

/**
 * True for [FarmMotion.AllSentHold] after the unsent count falls from above zero to zero in front of the user; a count
 * that starts at zero, or only goes down to another positive number, never shows it. [onAllSent] fires once per moment.
 */
@Composable
internal fun rememberAllSent(unsent: Int, onAllSent: () -> Unit): Boolean {
    var lastUnsent by remember { mutableIntStateOf(unsent) }
    var allSent by remember { mutableStateOf(false) }
    LaunchedEffect(unsent) {
        val before = lastUnsent
        lastUnsent = unsent
        if (unsent > 0) allSent = false
        else if (before > 0) {
            allSent = true
            onAllSent()
            kotlinx.coroutines.delay(FarmMotion.AllSentHold)
            allSent = false
        }
    }
    return allSent
}

/** Pull to refresh that only shows its indicator for a sync the pull itself started. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun FarmPullRefresh(syncing: Boolean, onSync: () -> Unit, content: @Composable () -> Unit) {
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(syncing) { if (!syncing) pulled = false }
    // A pull that did not start a sync (offline, or one already finished) must not leave the indicator armed for a later one.
    LaunchedEffect(pulled) { if (pulled) { kotlinx.coroutines.delay(FarmMotion.BusyReveal); if (!syncing) pulled = false } }
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = pulled && syncing,
        onRefresh = { pulled = true; onSync() }, modifier = Modifier.fillMaxSize()) { content() }
}

/** One chart per variety of the greenhouse's open season, from the harvests on this device (Inofarm, 20 Nov 2026). */
@Composable
private fun HarvestPatternSection(greenhouseId: String, context: com.inofarm.jogja.feature.context.CultivationUiState,
                                  records: List<com.inofarm.jogja.core.database.LocalRecord>) {
    val open = context.seasons.filter { it.optString("greenhouse_id") == greenhouseId && it.optString("status") == "open" }.map { it.optString("id") }.toSet()
    val groups = context.groups.filter { it.optString("season_id") in open && it.optBoolean("active", true) }
    val patterns = remember(records, groups) {
        com.inofarm.jogja.feature.harvest.domain.HarvestPattern.build(
            records.filter { it.greenhouseId == greenhouseId }.map { it.serverBody ?: it.body }, groups.map { it.optString("id") })
    }
    // Mockup GH Panen: each variety's harvest pattern is the page's dark block.
    if (patterns.isEmpty()) com.inofarm.jogja.core.design.FarmRecordCard { Text("Belum ada musim berjalan.", style = MaterialTheme.typography.bodyMedium) }
    patterns.forEach { pattern ->
        val group = groups.first { it.optString("id") == pattern.groupId }
        val name = context.varieties.firstOrNull { it.optString("id") == group.optString("variety_id") }?.optString("name") ?: group.optString("name")
        com.inofarm.jogja.core.design.FarmHeroCard(motif = false) { com.inofarm.jogja.feature.harvest.HarvestPatternChart(pattern, name, onDark = true) }
    }
}

/** Mockup Umpan: a forest card with a sage tick, the message bold, and "Lihat" in sage. */
@Composable private fun FarmSnackbar(data: SnackbarData) {
    if (LocalBotanicalUi.current) { BotanicalSnack(data.visuals.message, data.visuals.actionLabel) { data.performAction() }; return }
    Surface(Modifier.padding(horizontal = FarmSpace.Page, vertical = 8.dp).fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
        color = FarmColors.ForestContainer, contentColor = FarmColors.Surface, shadowElevation = 8.dp) {
        Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(36.dp).background(FarmColors.Sage, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalContentColor provides FarmColors.Ink) { Box(Modifier.size(18.dp)) { FarmControlIcon(FarmIcon.Check, null) } }
            }
            Text(data.visuals.message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp), fontWeight = FontWeight.Bold)
            data.visuals.actionLabel?.let { label ->
                TextButton(onClick = { data.performAction() }, Modifier.heightIn(min = FarmSpace.Touch)) {
                    Text(label, color = FarmColors.Sage, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
