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
    val open = snapshot.detail?.rows("seasons").orEmpty().filter { it.text("status") == "open" }.map { it.getString("id") }.toSet()
    // Plantings of a closed season stay in history; only the running season's can be tended now.
    val shown = candidates.filter { it.getString("group_id") == current || it.text("season_id") in open }
    val options = shown.map { row ->
        val id = row.getString("group_id")
        val day = row.text("sowing_date")?.let { date -> runCatching { java.time.LocalDate.parse(date).format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.forLanguageTag("id-ID"))) }.getOrNull() }
        PeriodOption(id, row.getString("variety"), listOfNotNull(row.text("population")?.let { "$it tanaman" }, day?.let { "semai $it" },
            if (id == current) "sekarang" else null).joinToString(" · "), (row.optBoolean("eligible") || id == current) && greenhouse.optBoolean("active") && pending == null)
    }
    com.inofarm.jogja.core.design.BotanicalSheet(busy, { onVisible(false) }) {
        PeriodSheetBody(greenhouse.getString("name"), options, choice, reason, busy, when {
            error != null -> error
            state.cached -> "Perlu internet untuk mengganti tanam saat ini."
            pending != null -> "Pilihan sebelumnya belum terkirim. Kirim ulang untuk menyelesaikannya."
            else -> null
        }, canSave = if (pending != null) !busy && !state.cached else canSave, save = if (pending != null) "Kirim ulang" else "Simpan tanam saat ini",
            pick = { choice = it }, note = { reason = it }, close = { onVisible(false) }, submit = submit)
    }
}

internal class PeriodOption(val id: String, val name: String, val detail: String, val enabled: Boolean)

/** The sheet under "Ganti tanam saat ini": the season's plantings, an optional note, one save. */
@Composable
internal fun PeriodSheetBody(house: String, options: List<PeriodOption>, selected: String?, reason: String, busy: Boolean, message: String?, canSave: Boolean,
    save: String, pick: (String) -> Unit, note: (String) -> Unit, close: () -> Unit, submit: () -> Unit) {
    val c = com.inofarm.jogja.core.design.botanical
    val type = com.inofarm.jogja.core.design.BotanicalType
    com.inofarm.jogja.core.design.BotanicalSheetBody("Tanam saat ini", "manager-period-sheet", "manager-period-cancel", !busy, close) {
        Text("Pilih kelompok tanam yang sedang dirawat di $house. Kegiatan dan panen berikutnya tercatat untuk kelompok ini.", Modifier.padding(top = 0.dp), style = type.note, color = c.muted)
        message?.let { com.inofarm.jogja.core.design.BotanicalBanner(it, com.inofarm.jogja.core.design.BannerTone.Warn) }
        val shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)
        if (options.isEmpty()) Text("Belum ada kelompok tanam di musim ini.", style = type.body, color = c.muted)
        else Column(Modifier.fillMaxWidth().clip(shape).border(1.dp, c.outline, shape)) {
            options.forEachIndexed { index, option ->
                if (index > 0) HorizontalDivider(color = c.outline)
                val on = option.id == selected
                Row(Modifier.fillMaxWidth().testTag("manager-period-option-${option.id}")
                    .selectable(on, enabled = option.enabled && !busy, role = androidx.compose.ui.semantics.Role.RadioButton) { pick(option.id) }
                    .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    com.inofarm.jogja.core.design.BotanicalMedal(if (on) com.inofarm.jogja.core.design.BotanicalIcon.Check else com.inofarm.jogja.core.design.BotanicalIcon.Tunas,
                        if (on) c.sage else c.variant)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(option.name, style = type.action, color = if (option.enabled) c.ink else c.muted)
                        Text(if (option.enabled) option.detail else "${option.detail} · belum bisa dipilih", style = type.saleDetail, color = c.muted)
                    }
                }
            }
        }
        com.inofarm.jogja.core.design.BotanicalField("Catatan", reason, { note(it.take(1000)) }, "manager-period-reason", optional = true, placeholder = "Contoh: kelompok uji dipindah ke depan", enabled = !busy)
        com.inofarm.jogja.core.design.BotanicalButton(if (busy) "Menyimpan…" else save, "manager-period-confirm", canSave, Modifier.fillMaxWidth(), compact = true, click = submit)
    }
}
