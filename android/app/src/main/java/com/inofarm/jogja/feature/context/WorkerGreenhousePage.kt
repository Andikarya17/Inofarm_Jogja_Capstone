package com.inofarm.jogja.feature.context

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.FinanceRuntime
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.OffsetDateTime

/** The stage the worker last wrote down for this group, or null when none was recorded yet. */
internal fun latestStage(stages: List<Pair<String, String>>): String? =
    stages.filter { it.second.isNotBlank() }.maxByOrNull { runCatching { OffsetDateTime.parse(it.first).toInstant() }.getOrNull() ?: java.time.Instant.MIN }?.second?.trim()

internal fun latestStageForGroup(store: com.inofarm.jogja.core.database.LocalFinanceStore, scope: String,
    greenhouse: String, season: String?, group: String): String? =
    latestStage(store.cachedAll(scope, "activity", greenhouse)
        .filter { (it.optString("planting_group_id") == group || it.optString("season_id") == season) &&
            it.optString("record_state", "active") == "active" }
        .map { it.optString("occurred_at") to if (it.isNull("actual_stage")) "" else it.optString("actual_stage") })

/** Season, variety, and the last recorded age and stage for this greenhouse. */
@Composable
internal fun WorkerGreenhouseHero(
    runtime: FinanceRuntime, session: FinanceSession, data: CultivationUiState, selected: HomeContext, today: LocalDate,
    changed: Any?, syncUpdate: Long,
) {
    val greenhouse = selected.greenhouse
    val group = data.groups.find { it.optString("id") == selected.group }
    val season = data.seasons.find { it.optString("id") == selected.season }
    // Stadia is recorded once per greenhouse season since 18 Nov 2026 (no planting group), older records per group.
    val stage by produceState<String?>(null, session.scope.key, greenhouse, selected.season, selected.group, changed, syncUpdate) {
        value = if (greenhouse == null || selected.group == null) null else withContext(Dispatchers.IO) {
            runCatching {
                latestStageForGroup(runtime.store, session.scope.key, greenhouse, selected.season, selected.group)
            }.getOrNull()
        }
    }
    // Plant age as Inofarm last typed it, never computed from the sowing date (decision 17 Nov 2026).
    val age by produceState<Triple<String, String, OffsetDateTime>?>(null, session.scope.key, greenhouse, changed, syncUpdate) {
        value = if (greenhouse == null) null else withContext(Dispatchers.IO) {
            runCatching { runtime.store.latestTypedAge(session.scope.key, greenhouse) }.getOrNull()
        }
    }
    BotanicalPanel(Modifier.testTag("worker-greenhouse-hero")) {
      Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(listOfNotNull(dateLabel(today), season?.optString("name")?.takeIf { it.isNotBlank() }).joinToString(" · "),
            style = BotanicalType.action, color = botanical.muted)
        val activeId = data.greenhouses.find { it.optString("id") == greenhouse }
            ?.takeUnless { it.isNull("running_group_id") }?.optString("running_group_id")?.takeIf(String::isNotBlank)
        val activeGroup = data.groups.find { it.optString("id") == activeId }
        val title = when {
            group != null -> groupHeading(data, group)
            season == null -> "Belum ada musim aktif"
            eligibleGroups(data, selected, today).isEmpty() -> "Belum ada kelompok tanam yang siap"
            else -> "Kelompok tanam belum dipilih"
        }
        Text(title, Modifier.semantics { heading() }, style = BotanicalType.heading)
        val assignment = when {
            activeId == null -> "Pengelola belum menetapkan kelompok aktif."
            activeId == selected.group && group != null -> "Kelompok aktif yang ditetapkan pengelola."
            activeGroup != null -> "Kelompok aktif: ${groupHeading(data, activeGroup)}"
            else -> "Nama kelompok aktif belum tersedia di perangkat."
        }
        Text(assignment, style = BotanicalType.note, color = botanical.muted)
        if (group != null) {
            val typed = age
            val ageTile: @Composable (Modifier) -> Unit = { modifier ->
                HeroTile(typed?.let { "${it.first.uppercase()} ${it.second}" } ?: "Belum dicatat",
                    typed?.let { "Umur terakhir di greenhouse ini · ${shortDate(it.third)}" } ?: "Umur greenhouse", modifier.testTag("worker-hero-age"))
            }
            val stageTile: @Composable (Modifier) -> Unit = { modifier ->
                HeroTile(stage ?: "Belum dicatat", if (stage == null) "Stadia" else "Stadia tercatat", modifier)
            }
            if (LocalDensity.current.fontScale > 1.3f) {
                ageTile(Modifier.fillMaxWidth())
                stageTile(Modifier.fillMaxWidth())
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ageTile(Modifier.weight(1f))
                stageTile(Modifier.weight(1f))
            }
        }
      }
    }
}

/** "18 Nov" in WIB, the way the form's "Terakhir" line reads. */
private fun shortDate(at: OffsetDateTime): String =
    at.atZoneSameInstant(ActivityDraft.WIB).format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.forLanguageTag("id-ID")))

@Composable
private fun HeroTile(value: String, label: String, modifier: Modifier) {
    Column(modifier.background(botanical.variant, FarmShape.Tile).padding(FarmSpace.Medium),
        verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, style = BotanicalType.cardTitle, color = botanical.ink)
        Text(label, style = BotanicalType.note, color = botanical.muted)
    }
}

/** Chips to pick between several active groups of the open season; the hero shows only the chosen one. */
@Composable
internal fun WorkerGroupChips(data: CultivationUiState, selected: HomeContext, today: LocalDate, onSelect: (String) -> Unit) {
    val groups = eligibleGroups(data, selected, today)
    if (groups.size > 1) BotanicalChoices("Kelompok yang dilihat", selected.group,
        groups.map { it.getString("id") to groupHeading(data, it) }, "worker-group", pick = onSelect)
}

private fun eligibleGroups(data: CultivationUiState, selected: HomeContext, today: LocalDate) =
    data.groups.filter {
        it.optString("season_id") == selected.season && it.optBoolean("active", true) &&
            runCatching { LocalDate.parse(it.getString("sowing_date")) <= today }.getOrDefault(false)
    }

private fun groupHeading(data: CultivationUiState, group: org.json.JSONObject): String =
    listOfNotNull(group.optString("name").takeUnless { group.isNull("name") },
        com.inofarm.jogja.feature.harvest.varietyName(data, group))
        .map(String::trim).filter(String::isNotEmpty).distinct().joinToString(" · ").ifBlank { "Kelompok tanam" }
