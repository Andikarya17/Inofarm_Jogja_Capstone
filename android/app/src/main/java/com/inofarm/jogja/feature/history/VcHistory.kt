package com.inofarm.jogja.feature.history

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.database.LocalHistoryFilter
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import org.json.JSONObject
import java.math.BigDecimal
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A payment that bought an asset. The server sends 1 or 0, which optBoolean reads as false. */
internal fun JSONObject.assetPurchase(): Boolean = opt("asset_purchase").let { it == true || (it as? Number)?.toInt() == 1 }

/**
 * Riwayat biaya variabel per GH (revisi 11 Des 2026): the VC payments of running seasons, grouped by greenhouse.
 * A row opens the payment's detail (Koreksi, Batalkan); "Tambah biaya" opens the VC form for that greenhouse.
 */
object VcHistory {
    class Group(val greenhouseId: String, val farmSeasonId: String?, val rows: List<LocalRecord>) {
        val total: BigDecimal get() = rows.fold(BigDecimal.ZERO) { sum, row -> sum + (row.body.optString("amount").toBigDecimalOrNull() ?: BigDecimal.ZERO) }
    }

    /** True for an active, non-asset VC payment of one of [running] (null: the season list has not loaded, keep all). */
    fun counts(record: LocalRecord, running: Set<String>?): Boolean {
        val body = record.body
        if (body.optString("record_state", "active") != "active") return false
        if (body.assetPurchase()) return false
        if (body.optString("cost_class") != "VC") return false
        val season = body.optString("farm_season_id").takeUnless { body.isNull("farm_season_id") || it.isBlank() }
        return running == null || season in running
    }

    /**
     * One group per greenhouse of a running season ([members]: greenhouse → farm season), plus any greenhouse that
     * has payments; payments newest first.
     */
    fun group(records: List<LocalRecord>, running: Set<String>?, members: Map<String, String>): List<Group> {
        val byGh = records.filter { counts(it, running) }.groupBy { it.greenhouseId }
        return (members.keys + byGh.keys).distinct().map { gh ->
            Group(gh, members[gh] ?: byGh[gh]?.firstOrNull()?.body?.optString("farm_season_id"),
                byGh[gh].orEmpty().sortedByDescending { it.body.optString("paid_at") })
        }
    }

    internal fun date(paidAt: String): String = runCatching {
        OffsetDateTime.parse(paidAt).atZoneSameInstant(ActivityDraft.WIB).format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("id")))
    }.getOrDefault(paidAt.take(10))
}

@Composable
internal fun VcHistoryList(session: FinanceSession, repository: HistoryRepository, reloadKey: Any?, running: Set<String>?,
    members: Map<String, String>, greenhouseName: (String) -> String, onOpen: (String) -> Unit, onAdd: (String, String) -> Unit,
    header: @Composable () -> Unit) {
    val records by produceState<List<LocalRecord>?>(null, session.scope.key, reloadKey, running) {
        value = runCatching { repository.records(session, LocalHistoryFilter(recordState = "active"), 1000) }.getOrDefault(emptyList())
    }
    val groups = records?.let { VcHistory.group(it, running, members) }
    FarmMenuList(Modifier.testTag("vc-history-list")) {
        item("vc-history-header") { header() }
        when {
            groups == null -> item("vc-history-loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            groups.isEmpty() -> item("vc-history-empty") {
                FarmEmptyState(FarmIcon.Wallet, "Belum ada musim berjalan", "Biaya variabel tampil di sini selama musimnya berjalan.")
            }
            else -> groups.forEach { group ->
                item("vc-gh-${group.greenhouseId}") { VcGreenhouseCard(group, greenhouseName(group.greenhouseId), onOpen, onAdd) }
            }
        }
    }
}

@Composable
private fun VcGreenhouseCard(group: VcHistory.Group, name: String, onOpen: (String) -> Unit, onAdd: (String, String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().farmCardShadow().testTag("vc-history-${group.greenhouseId}"), shape = FarmShape.Card, color = colors.surface,
        border = farmCardEdge()) {
        Column(Modifier.padding(FarmSpace.Medium), verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                Text(FarmFormat.money(group.total), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            if (group.rows.isEmpty()) Text("Belum ada biaya variabel.", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            group.rows.forEach { row ->
                val body = row.body
                Surface({ onOpen(row.id) }, Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).testTag("vc-row-${row.id}"),
                    shape = FarmShape.Card, color = colors.surfaceVariant.copy(alpha = 0.5f)) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(body.optString("cost_line_name").ifBlank { "Biaya variabel" }, style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(VcHistory.date(body.optString("paid_at")),
                                "Belum terkirim".takeIf { row.syncState != SyncState.ACCEPTED }).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                        Text(FarmFormat.money(body.optString("amount")), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            val season = group.farmSeasonId
            if (season != null) TextButton({ onAdd(group.greenhouseId, season) }, Modifier.heightIn(min = FarmSpace.Touch)
                .testTag("vc-add-${group.greenhouseId}")) { Text("+ Tambah biaya") }
        }
    }
}

