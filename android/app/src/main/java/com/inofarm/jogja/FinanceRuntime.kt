package com.inofarm.jogja

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import com.inofarm.jogja.core.database.FinanceDatabase
import com.inofarm.jogja.core.database.LocalFinanceStore
import com.inofarm.jogja.core.network.FinanceHttpApi
import com.inofarm.jogja.core.session.AndroidPayloadCipher
import com.inofarm.jogja.core.session.FinanceSessionVault
import com.inofarm.jogja.core.sync.FinanceSyncCoordinator
import com.inofarm.jogja.feature.auth.AuthRepository
import com.inofarm.jogja.feature.activities.ActivityRepository
import com.inofarm.jogja.feature.context.ContextRepository
import com.inofarm.jogja.feature.history.HistoryRepository
import com.inofarm.jogja.feature.harvest.HarvestRepository
import com.inofarm.jogja.core.contracts.OperationalKind
import com.inofarm.jogja.feature.expenses.FinancialEntryRepository
import com.inofarm.jogja.core.files.EncryptedAttachmentStore
import com.inofarm.jogja.core.files.AttachmentViewer
import com.inofarm.jogja.core.sync.AttachmentTransfer
import com.inofarm.jogja.feature.attachments.AttachmentRepository

/** One database/session generation per application process, shared across activity recreation. */
class InofarmApplication:Application() {
    val finance:FinanceDependencies by lazy {FinanceDependencies(this)}
    val theme by lazy {com.inofarm.jogja.core.design.ThemePreference(com.inofarm.jogja.core.design.SharedPreferencesThemeStorage(this))}
}

class FinanceDependencies(application:Application) {
    private val cipher=AndroidPayloadCipher()
    val vault=FinanceSessionVault(application,cipher)
    val store=LocalFinanceStore(FinanceDatabase(application),cipher)
    val api=FinanceHttpApi(BuildConfig.DEBUG)
    val files=EncryptedAttachmentStore(application)
    val sync=FinanceSyncCoordinator(api,vault,store,AttachmentTransfer(store,files)).also { com.inofarm.jogja.core.sync.ManagerDelivery.install(it,store) }
    val attachments=AttachmentRepository(application,vault,store,api,files)
    val viewer=AttachmentViewer(application,vault,store,files)
    val auth=AuthRepository(api,vault,store) {com.inofarm.jogja.core.sync.FinanceSyncSchedule.ensure(application)}
    val admin=com.inofarm.jogja.feature.admin.AdminRepository(application,vault,store,api,cipher)
    val activities=ActivityRepository(vault,store)
    val context=ContextRepository(vault,store,sync)
    val history=HistoryRepository(vault,store,api)
    val harvest=HarvestRepository(vault,store,api)
    val measurementTrend=com.inofarm.jogja.feature.activities.MeasurementTrendRepository(vault,store)
    val harvestHistory=HistoryRepository(vault,store,api,OperationalKind.HARVEST)
    val recovery=com.inofarm.jogja.feature.recovery.RecoveryRepository(vault,store,api)
    val reportExports=com.inofarm.jogja.feature.exports.ReportExportRepository(application,vault,store,api)
    val seasonExports=com.inofarm.jogja.feature.financehome.SeasonExportRepository(application,vault,api)
    val investments=com.inofarm.jogja.feature.investments.InvestmentRepository(vault,store,api)
    val farmFeasibility=com.inofarm.jogja.feature.investments.FarmFeasibilityRepository(vault,api)
    val reports=com.inofarm.jogja.feature.reports.SeasonReportRepository(vault,store,api)
    val assets=com.inofarm.jogja.feature.assets.AssetRepository(vault,store)
    val assetHistory=HistoryRepository(vault,store,api,OperationalKind.ASSET)
    val depreciationHistory=HistoryRepository(vault,store,api,OperationalKind.DEPRECIATION)
    val sales=com.inofarm.jogja.feature.sales.SaleRepository(vault,store) {session,ticket -> farmSeasons.cached(session,ticket)?.seasons.orEmpty()}
    val saleHistory=HistoryRepository(vault,store,api,OperationalKind.SALE)
    val financialEntry=FinancialEntryRepository(vault,store)
    val spend=com.inofarm.jogja.feature.expenses.SpendRepository(vault,store) {session,ticket,id ->
        com.inofarm.jogja.feature.financehome.FinanceHomeRepository(vault,api).sheets(session,ticket,id)}
    val expenseHistory=HistoryRepository(vault,store,api,OperationalKind.EXPENSE)
    val allocationHistory=HistoryRepository(vault,store,api,OperationalKind.COST_ALLOCATION)
    /** One instance for the whole app: its retry memory (same operation id for an unchanged resend) lives here. */
    val farmSeasons=com.inofarm.jogja.feature.farmseason.FarmSeasonRepository(vault,api,store)
}

class FinanceRuntime(application:Application):AndroidViewModel(application) {
    private val dependencies=(application as InofarmApplication).finance
    internal val configuredLoginEndpoint = mutableStateOf(BuildConfig.FINANCE_API_BASE_URL)
    val vault get()=dependencies.vault
    val store get()=dependencies.store
    val api get()=dependencies.api
    val sync get()=dependencies.sync
    val auth get()=dependencies.auth
    val admin get()=dependencies.admin
    val activities get()=dependencies.activities
    val context get()=dependencies.context
    val history get()=dependencies.history
    val harvest get()=dependencies.harvest
    val measurementTrend get()=dependencies.measurementTrend
    val harvestHistory get()=dependencies.harvestHistory
    val recovery get()=dependencies.recovery
    val reportExports get()=dependencies.reportExports
    val seasonExports get()=dependencies.seasonExports
    val investments get()=dependencies.investments
    val farmFeasibility get()=dependencies.farmFeasibility
    val reports get()=dependencies.reports
    val assets get()=dependencies.assets
    val assetHistory get()=dependencies.assetHistory
    val depreciationHistory get()=dependencies.depreciationHistory
    val sales get()=dependencies.sales
    val farmSeasons get()=dependencies.farmSeasons
    val saleHistory get()=dependencies.saleHistory
    val financialEntry get()=dependencies.financialEntry
    val spend get()=dependencies.spend
    val expenseHistory get()=dependencies.expenseHistory
    val allocationHistory get()=dependencies.allocationHistory
    val files get()=dependencies.files
    val attachments get()=dependencies.attachments
    val viewer get()=dependencies.viewer
}
