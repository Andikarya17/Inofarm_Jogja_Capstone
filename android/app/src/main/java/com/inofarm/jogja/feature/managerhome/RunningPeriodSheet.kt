package com.inofarm.jogja.feature.managerhome

import androidx.compose.foundation.selection.selectable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.inofarm.jogja.core.contracts.OperationalKind
import com.inofarm.jogja.core.database.LocalHistoryFilter
import com.inofarm.jogja.core.design.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.font.FontWeight
import com.inofarm.jogja.core.design.FarmPanel
import com.inofarm.jogja.core.design.FarmFact
import com.inofarm.jogja.core.design.FarmSheetHeading
import com.inofarm.jogja.core.design.FarmRowDivider
import com.inofarm.jogja.core.design.FarmShape
import com.inofarm.jogja.core.design.FarmSpace
import com.inofarm.jogja.feature.Notice
import com.inofarm.jogja.feature.auth.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RunningPeriodSheet(
    snapshot: HomeSnapshot,
    state: ManagerHomeState,
    onVisible: (Boolean) -> Unit,
    onAdmin: () -> Unit,
    onOpen: (HomeDestination) -> Unit,
    seasonActions: @Composable (JSONObject) -> Unit,
    onDesignate: suspend (String?, String) -> Unit,
) {
    val greenhouse = requireNotNull(snapshot.selected)
    val gh = greenhouse.getString("id")
    val current = snapshot.period?.text("group_id")
    val candidates = snapshot.detail?.rows("periods").orEmpty()
    val pending = state.pendingPeriod?.optJSONObject("payload")
    // Mockup sheet Tanam saat ini: pick a group card, add a note, then Batal / Simpan at the bottom.
    var choice by rememberSaveable(current) { mutableStateOf(current) }
    var reason by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val changed = choice != current
    val canSave = changed && !busy && !state.cached && pending == null && reason.length <= 1000
    val submit = {
        busy = true
        error = null
        scope.launch {
            try {
                onDesignate(if (pending != null) pending.optString("group_id").ifBlank { null } else choice, reason)
                onVisible(false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = userMessage(failure)
            } finally {
                busy = false
            }
        }
        Unit
    }
    val colors = MaterialTheme.colorScheme
    val seasons = snapshot.detail?.rows("seasons").orEmpty()
    val running = seasons.find { it.getString("id") == snapshot.period?.text("season_id") }
    ModalBottomSheet(onDismissRequest = { if (!busy) onVisible(false) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = colors.surface,
        contentWindowInsets = { WindowInsets.safeDrawing }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = FarmSpace.Page).padding(bottom = 18.dp)) {
        FarmSheetHeading("Tanam saat ini", { onVisible(false) }, enabled = !busy)
        Text(listOfNotNull(greenhouse.getString("name"), running?.getString("name")).joinToString(" · "), Modifier.padding(bottom = FarmSpace.Small),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).imePadding().testTag("manager-period-list"),
            contentPadding = PaddingValues(bottom = FarmSpace.Medium), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item("title") {
                Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                    Text("Kelompok yang dipakai catatan baru di greenhouse ini. Catatan lama tidak berpindah.",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, lineHeight = 20.sp), color = colors.onSurfaceVariant)
                    if (state.cached) Caption("Perlu internet untuk mengganti tanam saat ini.")
                    if (error != null) Notice(error!!, true)
                }
            }
            if (pending != null) item("pending") {
                FarmPanel(title = "Belum terkirim") {
                    pending.optString("reason").takeIf { it.isNotBlank() }?.let { Caption(it) }
                    Button(onClick = submit, enabled = !busy && !state.cached, modifier = Modifier.heightIn(min = FarmSpace.Touch)) {
                        Text("Kirim ulang")
                    }
                }
            }
            if (candidates.isEmpty()) item("empty") { Caption("Belum ada kelompok tanam di greenhouse ini.") }
            val manySeasons = candidates.map { it.text("season_id") }.distinct().size > 1
            items(candidates, key = { "group-${it.getString("group_id")}" }) { candidate ->
                val id = candidate.getString("group_id")
                val on = id == choice
                val choosable = (candidate.optBoolean("eligible") || id == current) && greenhouse.optBoolean("active") && pending == null
                val groupLabel = candidate.text("group_name")?.let { "Kelompok $it" } ?: candidate.getString("variety")
                val detail = listOfNotNull(candidate.getString("variety"), candidate.text("season_name")?.takeIf { manySeasons },
                    "semai ${dateLabel(candidate.getString("sowing_date"))}").joinToString(" · ")
                val shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
                Row(Modifier.fillMaxWidth().clip(shape)
                    .background(if (on) farmToneColors(FarmTone.Good).first else colors.surfaceVariant)
                    .then(if (on) Modifier.border(1.5.dp, colors.primary, shape) else Modifier)
                    .selectable(on, enabled = choosable && !state.cached && !busy, role = androidx.compose.ui.semantics.Role.RadioButton) { choice = id }
                    .testTag("manager-period-option-$id")
                    .padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(22.dp).border(2.dp, if (on) colors.primary else colors.outline, androidx.compose.foundation.shape.CircleShape),
                        contentAlignment = Alignment.Center) {
                        if (on) Box(Modifier.size(10.dp).background(colors.primary, androidx.compose.foundation.shape.CircleShape))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(groupLabel, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold)
                        Text(detail, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = if (on) colors.primary else colors.onSurfaceVariant)
                        if (!choosable && id != current) Text("Belum bisa dipilih", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    if (id == current) Text("Sekarang", Modifier.background(colors.surface, androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = colors.primary)
                }
            }
            if (current != null && pending == null) item("end") {
                TextButton(onClick = { choice = null }, enabled = !state.cached && !busy && choice != null,
                    modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("manager-period-clear")) {
                    Text(if (choice == null) "Tanam saat ini akan dikosongkan" else "Kosongkan tanam saat ini")
                }
            }
            if (pending == null) item("reason") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Catatan (opsional)", style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp), fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(reason, { reason = it }, placeholder = { Text("Misalnya alasan ganti kelompok") }, enabled = !busy,
                        shape = com.inofarm.jogja.feature.CanopyFieldShape, minLines = 2,
                        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant, focusedBorderColor = colors.primary),
                        modifier = Modifier.fillMaxWidth().testTag("manager-period-reason"))
                }
            }
            // Season tools stay reachable under the choice: history per season, close/open, and the master data.
            items(seasons, key = { "season-${it.getString("id")}" }) { season ->
                val seasonId = season.getString("id")
                val seasonGroups = candidates.filter { it.text("season_id") == seasonId }
                Column(Modifier.fillMaxWidth().padding(top = FarmSpace.Small), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(season.getString("name"), style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp), fontWeight = FontWeight.Bold, color = colors.onSurfaceVariant)
                    Caption("Mulai ${dateLabel(season.getString("start_date"))} · ${if (season.text("status") == "open") "Terbuka untuk transaksi" else "Ditutup"}")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                        val filter = LocalHistoryFilter(greenhouseId = gh, groups = seasonGroups.map { it.getString("group_id") }.toSet())
                        TextButton(onClick = { onVisible(false); onOpen(HomeDestination(OperationalKind.ACTIVITY, filter, seasonLabelId = seasonId)) },
                            modifier = Modifier.heightIn(min = FarmSpace.Touch)) { Text("Lihat kegiatan") }
                        TextButton(onClick = { onVisible(false); onOpen(HomeDestination(OperationalKind.HARVEST, filter, seasonLabelId = seasonId)) },
                            modifier = Modifier.heightIn(min = FarmSpace.Touch)) { Text("Lihat panen") }
                    }
                    if (greenhouse.optBoolean("active") && !state.cached && seasonId != snapshot.period?.text("season_id")) seasonActions(season)
                }
            }
            if (seasons.isEmpty()) item("no-season") { Caption("Belum ada musim di greenhouse ini.") }
            item("admin") {
                TextButton(onClick = { onVisible(false); onAdmin() }, enabled = !busy, modifier = Modifier.heightIn(min = FarmSpace.Touch)) {
                    Text("Kelola musim dan kelompok")
                }
            }
        }
        if (pending == null) Row(Modifier.fillMaxWidth().padding(top = FarmSpace.Small), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton({ onVisible(false) }, Modifier.weight(1f).heightIn(min = 52.dp).testTag("manager-period-cancel"), enabled = !busy,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.dp, colors.outline)) {
                Text("Batal", fontWeight = FontWeight.SemiBold, color = colors.onSurface)
            }
            Button(submit, Modifier.weight(1.4f).heightIn(min = 52.dp).testTag("manager-period-confirm"), enabled = canSave,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)) {
                Text(if (busy) "Menyimpan…" else "Simpan", fontWeight = FontWeight.Bold)
            }
        }
        }
    }
}
