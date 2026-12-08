package com.inofarm.jogja.feature.financehome

import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.contracts.WireContract
import com.inofarm.jogja.core.network.FinanceApi
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.core.session.FinanceSessionVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.math.BigDecimal
import java.util.UUID

/**
 * Online reads and writes for the manager's Keuangan screen. Cost sheets are farm-wide (no greenhouse), so they never
 * enter the sync feed; like admin forms they need a connection.
 */
class FinanceHomeRepository(private val vault: FinanceSessionVault, private val api: FinanceApi) {
    private fun check(session: FinanceSession, ticket: Long) {
        check(vault.matches(ticket, session.scope)) { "Akun yang masuk berubah. Muat ulang Keuangan." }
        require(session.role == UserRole.MANAGER) { "Keuangan hanya untuk pengelola." }
    }

    /** The standard cost sheet of farm season [farmSeasonId] (made or linked on first read), or every numbered sheet when null. */
    suspend fun sheets(session: FinanceSession, ticket: Long, farmSeasonId: String? = null): List<CostSheet> = withContext(Dispatchers.IO) {
        check(session, ticket)
        farmSeasonId?.let(WireContract::uuid)
        val data = api.request(session.scope.server, session.token, "season-cost-sheets",
            query = farmSeasonId?.let { mapOf("farm_season_id" to it) } ?: emptyMap()).getJSONArray("data")
        (0 until data.length()).map { CostSheet.from(data.getJSONObject(it)) }
    }

    suspend fun save(session: FinanceSession, ticket: Long, sheet: CostSheet): CostSheet = withContext(Dispatchers.IO) {
        check(session, ticket)
        val epoch = api.request(session.scope.server, session.token, "sync/status").getString("sync_epoch")
        WireContract.uuid(epoch)
        val operation = JSONObject().put("schema_version", "2").put("sync_epoch", epoch).put("operation_id", UUID.randomUUID().toString())
            .put("entity_id", sheet.id).put("entity_type", "season_cost_sheet").put("action", "update").put("base_version", sheet.version)
            .put("payload", JSONObject().put("lines", sheet.payloadLines()))
        CostSheet.from(api.request(session.scope.server, session.token, "season-cost-sheets/${sheet.id}", "PATCH", operation).getJSONObject("data")).keepRecordedFrom(sheet)
    }

    /**
     * Last overview per account and farm season, in memory only. Opening a sale from "Penjualan <musim>" takes the
     * Keuangan screen out of composition; on Back it shows this copy at once, and offline it is the last copy read.
     */
    private var cacheOwner: Pair<String, Long>? = null
    private val overviews = mutableMapOf<String, SeasonOverview>()

    /** The overview last read for [farmSeasonId] (null = the server's pick) by this account and sign-in, or null. */
    fun cachedOverview(session: FinanceSession, ticket: Long, farmSeasonId: String?): SeasonOverview? = synchronized(overviews) {
        if (cacheOwner != (session.scope.key to ticket) || !vault.matches(ticket, session.scope)) null else overviews[farmSeasonId.orEmpty()]
    }

    private fun store(session: FinanceSession, ticket: Long, farmSeasonId: String?, overview: SeasonOverview) = synchronized(overviews) {
        // Another account or a new sign-in starts an empty cache.
        if (cacheOwner != (session.scope.key to ticket)) { overviews.clear(); cacheOwner = session.scope.key to ticket }
        overviews[farmSeasonId.orEmpty()] = overview
        overview.selected?.farmSeasonId?.let { overviews[it] = overview }
    }

    /**
     * GET reports/season-overview per farm season (Fase 4): `farm_season_id`, or `view=farm` to let the server pick the
     * running farm season that started last. The older `?sequence=` view misses sales across greenhouses.
     */
    suspend fun seasonOverview(session: FinanceSession, ticket: Long, farmSeasonId: String?): SeasonOverview = withContext(Dispatchers.IO) {
        check(session, ticket)
        farmSeasonId?.let(WireContract::uuid)
        val body = api.request(session.scope.server, session.token, "reports/season-overview",
            query = farmSeasonId?.let { mapOf("farm_season_id" to it) } ?: mapOf("view" to "farm"))
        SeasonOverview.from(body.getJSONObject("data")).also { store(session, ticket, farmSeasonId, it) }
    }

    companion object {
        /** Typed amount (dots are shown as thousands separators, a comma is the decimal mark); blank means not filled. */
        fun amount(raw: String): BigDecimal? {
            val text = raw.trim()
            if (text.isEmpty()) return null
            val value = text.replace(',', '.')
            require(!value.startsWith("-")) { "Nominal tidak boleh negatif." }
            return WireContract.decimal(value, 2).setScale(2)
        }
    }
}
