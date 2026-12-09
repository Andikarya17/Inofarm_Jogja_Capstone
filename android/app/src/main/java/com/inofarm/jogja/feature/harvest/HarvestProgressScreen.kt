package com.inofarm.jogja.feature.harvest

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.network.FinanceApiFailure
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.Choice
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.history.ReasonDialog
import com.inofarm.jogja.feature.timeLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
internal fun HarvestProgressScreen(
    session: FinanceSession,
    ticket: Long,
    context: CultivationUiState,
    repository: HarvestRepository,
    defaultGreenhouse: String?,
    defaultGroup: String?,
    syncRevision: Long,
    onBack: () -> Unit,
    onSync: () -> Unit,
    onOutbox: () -> Unit,
    backLabel: String = "Kembali ke Panen",
) {
    var greenhouse by rememberSaveable { mutableStateOf(defaultGreenhouse) }
    var group by rememberSaveable { mutableStateOf(defaultGroup) }
    val seasonById = context.seasons.associateBy { it.optString("id") }
    val groups = context.groups.filter { seasonById[it.optString("season_id")]?.optString("greenhouse_id") == greenhouse }
    LaunchedEffect(greenhouse, groups, context.check) {
        if (group == null) group = groups.singleOrNull()?.optString("id")
    }
    // Manager: the title and back arrow sit in the top bar (UI audit U1); without a shell bar the page keeps its own.
    val inBar = com.inofarm.jogja.feature.rememberShellBar("Rekap panen", null, backLabel, onBack = onBack)
    FarmMenuList(Modifier.testTag("harvest-progress")) {
        if (!inBar) item {
            TextButton(onClick = onBack, modifier = Modifier.heightIn(min = FarmSpace.Touch)) { Text(backLabel) }
            FarmPageTitle("Rekap panen")
        }
        item {
            Choice("Greenhouse", greenhouse, context.greenhouses, "harvest-progress-gh", loading = context.loading) {
                if (greenhouse != it) { greenhouse = it; group = null }
            }
        }
        if (greenhouse != null) item {
            val choices = groups.map { row ->
                val details = listOfNotNull(seasonById[row.optString("season_id")]?.optString("name"), varietyName(context, row))
                JSONObject(row.toString()).put("choice_detail", details.joinToString(" · "))
            }
            Choice("Periode dan kelompok tanam", group, choices, "harvest-progress-group", loading = context.loading) { group = it }
            if (groups.isEmpty() && !context.loading) Text("Kelompok tanam belum tersedia untuk greenhouse ini.")
        }
        val groupId = group
        val gh = greenhouse
        if (groupId != null && gh != null) item("progress-$groupId") {
            Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Large)) {
                HarvestProgressDetail(session, ticket, repository, groupId, gh, syncRevision, onSync, onOutbox)
            }
        }
    }
}

@Composable
private fun HarvestProgressDetail(
    session: FinanceSession,
    ticket: Long,
    repository: HarvestRepository,
    group: String,
    greenhouse: String,
    syncRevision: Long,
    onSync: () -> Unit,
    onOutbox: () -> Unit,
) {
    var data by remember(group) { mutableStateOf<JSONObject?>(null) }
    var transition by remember(group) { mutableStateOf<LocalRecord?>(null) }
    var loading by remember(group) { mutableStateOf(true) }
    var error by remember(group) { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableIntStateOf(0) }
    var decision by rememberSaveable(group) { mutableStateOf<Boolean?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(group, greenhouse, syncRevision, refreshing, ticket) {
        loading = true
        error = null
        try {
            transition = repository.transitionState(session, ticket, group)
            val next = repository.progress(session, ticket, group)
            check(next.getString("greenhouse_id") == greenhouse) { "Pilihan rekap berubah." }
            data = next
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (failure is FinanceApiFailure && failure.status in setOf(401, 403, 404)) {
                data = null
                transition = null
            }
            error = failure.message ?: "Rekap belum tersedia."
        } finally {
            loading = false
        }
    }
    if (loading && data == null) com.inofarm.jogja.core.design.FarmSkeleton("Memuat progres panen…", tag = "harvest-progress-loading") {
        com.inofarm.jogja.core.design.SkeletonBlock(168.dp); com.inofarm.jogja.core.design.SkeletonRows(2, 88.dp)
    } else if (loading) com.inofarm.jogja.core.design.FarmBusyReveal { LinearProgressIndicator(Modifier.fillMaxWidth()) }
    error?.let {
        FarmAttention(if (data == null) it else "Menampilkan rekap tersimpan. $it")
        TextButton(onClick = { refreshing++ }) { Text("Coba lagi") }
    }
    val progress = data ?: return
    val completion = progress.optJSONObject("completion")
    val target = progress.optJSONObject("target")
    // Mockup Rekap panen: one card per planting group — sage tile, name and place, the state chip, the result in kg with
    // the Layak/Cacat split, then the target as a note.
    val colors = MaterialTheme.colorScheme
    val records = progress.getInt("records")
    val totals = progress.optJSONObject("totals")
    fun kgOf(key: String) = totals?.optJSONObject(key)?.optString("weight_kg")?.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO
    val saleable = kgOf("saleable")
    val defective = kgOf("defective")
    val unknown = kgOf("unknown")
    val total = saleable + defective + unknown
    Surface(Modifier.farmCardShadow().fillMaxWidth(), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
        Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                FarmIconTile(FarmIcon.Basket, tone = FarmTone.Good)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(progress.optJSONObject("variety")?.optString("name")?.takeIf { it.isNotBlank() } ?: progress.getString("group"),
                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold)
                    Text("${progress.getString("greenhouse")} · Kelompok ${progress.getString("group")} · ${progress.getString("season")}",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
                }
                FarmStatusChip(if (completion == null) "Berjalan" else "Selesai", tone = if (completion == null) FarmTone.Good else FarmTone.Muted)
            }
            Text("Populasi ${progress.getLong("population")} tanaman · semai ${com.inofarm.jogja.core.design.FarmFormat.date(progress.getString("sowing_date"))}",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Text("Hasil", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                Text("${harvestDecimal(total.toPlainString())} kg", style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold)
            }
            if (records > 0 && total.signum() > 0) {
                Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (saleable.signum() > 0) Box(Modifier.weight(saleable.toFloat()).fillMaxHeight().background(colors.primary))
                    if (defective.signum() > 0) Box(Modifier.weight(defective.toFloat()).fillMaxHeight().background(ForestScheme.secondary))
                    if (unknown.signum() > 0) Box(Modifier.weight(unknown.toFloat()).fillMaxHeight().background(colors.outlineVariant))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Large)) {
                    Legend(colors.primary, "Layak ${harvestDecimal(saleable.toPlainString())} kg")
                    Legend(ForestScheme.secondary, "Cacat ${harvestDecimal(defective.toPlainString())} kg")
                }
                if (!progress.getBoolean("complete_quality")) Text("Kondisi belum diketahui ${harvestDecimal(unknown.toPlainString())} kg · capaian menunggu klasifikasi rincian lama.",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            } else {
                Box(Modifier.fillMaxWidth().height(10.dp).background(colors.surfaceVariant, RoundedCornerShape(5.dp)))
                Text("Belum ada panen. Panen tampil di sini begitu dicatat.", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
            }
            val (noteBg, noteInk) = farmToneColors(if (target == null) FarmTone.Amber else FarmTone.Info)
            Column(Modifier.fillMaxWidth().background(noteBg, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = FarmSpace.Medium),
                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (target == null) Text("Target belum ada", style = MaterialTheme.typography.bodyMedium, color = noteInk)
                else {
                    Text(listOfNotNull("Target ${target.fruitText() ?: "tanpa jumlah buah"}",
                        if (!target.isNull("weight_kg")) "${harvestDecimal(target.getString("weight_kg"))} kg" else null).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = noteInk)
                    if (!progress.isNull("achievement_percent")) {
                        val remaining = progress.getLong("difference_fruit")
                        Text("Capaian ${harvestDecimal(progress.getString("achievement_percent"))}% · " + when {
                            remaining > 0 -> "selisih $remaining buah"
                            remaining < 0 -> "melampaui ${-remaining} buah"
                            else -> "target tercapai"
                        }, style = MaterialTheme.typography.bodySmall, color = noteInk)
                    }
                    Text("Versi ${target.getInt("version")} · ${target.getString("set_by_name")} · ${target.getString("basis")}",
                        style = MaterialTheme.typography.bodySmall, color = noteInk)
                }
            }
            completion?.let {
                Text("Selesai · ${it.getString("by_name")} · ${timeLabel(it.getString("at"))}" + (if (!it.isNull("reason")) " · ${it.optString("reason")}" else ""),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Text("Diperbarui ${timeLabel(progress.getString("as_of"))}", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
    val local = transition?.takeUnless { it.syncState == SyncState.ACCEPTED }
    if (local != null) FarmSection(title = "Belum terkirim") {
        Text(if (local.syncState == SyncState.QUEUED) "Perubahan belum terkirim." else "Perubahan perlu dicek.")
        local.error?.optString("message")?.takeIf { it.isNotBlank() }?.let { Text(it) }
        if (local.syncState == SyncState.CONFLICT && error == null && !loading) {
            TextButton(onClick = {
                scope.launch {
                    try {
                        repository.useCurrentTransition(session, ticket, progress, local)
                        refreshing++
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        error = failure.message
                    }
                }
            }) { Text("Pakai data terbaru") }
        }
        OutlinedButton(onClick = onOutbox) { Text("Lihat belum terkirim") }
    } else if (progress.getString("season_status") == "open" && (completion != null || progress.getInt("records") > 0)) {
        Button(onClick = { decision = completion == null }, enabled = !busy && !loading && error == null, shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).testTag("harvest-progress-transition")) {
            Text(if (completion == null) "Tandai panen selesai" else "Buka kembali panen")
        }
    }
    decision?.let { complete ->
        ReasonDialog(if (complete) "Tandai panen selesai?" else "Buka kembali panen?",
            if (complete) "Catatan panen baru ditahan sampai panen dibuka lagi. Musim tetap terbuka."
            else "Pekerja dan pengelola bisa mencatat panen lagi untuk kelompok ini.",
            if (complete) "Tandai selesai" else "Buka panen",
            busy, onDismiss = { decision = null }, onConfirm = { reason ->
                busy = true
                scope.launch {
                    try {
                        transition = repository.queueTransition(session, ticket, progress, complete, reason)
                        decision = null
                        onSync()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        error = failure.message
                        decision = null
                    } finally {
                        busy = false
                    }
                }
            })
    }
}

@Composable private fun Legend(color: androidx.compose.ui.graphics.Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).background(color, RoundedCornerShape(4.dp)))
        Text(text, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
