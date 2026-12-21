package com.inofarm.jogja.feature.context

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.FinanceRuntime
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.cultivation.PlantAge
import com.inofarm.jogja.core.database.LocalFinanceStore
import com.inofarm.jogja.core.database.LocalHistoryFilter
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.core.sync.ContextCheck
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.activities.domain.ActivityType
import com.inofarm.jogja.feature.activities.domain.ManualMeasurement
import com.inofarm.jogja.feature.harvest.varietyName
import com.inofarm.jogja.feature.managerhome.BotanicalHomeLandscape
import com.inofarm.jogja.feature.managerhome.GreenhouseCardHead
import com.inofarm.jogja.feature.managerhome.GreenhouseCardStats
import com.inofarm.jogja.feature.managerhome.botanicalLoadingFill
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One scheduled job for today; [done] means a realization or a skipped record carries its schedule id. */
internal data class WorkerTask(val id: String, val title: String, val type: String, val plannedAt: String, val done: Boolean)

/** Everything one Beranda greenhouse card shows, read from the device cache. */
internal data class GreenhouseDay(
    val greenhouse: JSONObject, val active: Boolean, val hasGroup: Boolean, val groupName: String?, val variety: String?,
    val ageUnit: String?, val age: Long?, val tasks: List<WorkerTask>, val measurement: ManualMeasurement?,
    val checkedToday: Boolean, val ppm: PpmPosition, val unsent: Int, val unreadable: Boolean = false,
    val season: String? = null, val sowing: LocalDate? = null, val ageDate: LocalDate? = null, val phase: String? = null,
) {
    val id: String get() = greenhouse.getString("id")
    val name: String get() = greenhouse.optString("name")
    /** The manager has set "Tanam saat ini" for this greenhouse. */
    val designated: Boolean get() = greenhouse.optString("running_group_id").let { it.isNotBlank() && it != "null" }
    val tasksLeft: Int get() = tasks.count { !it.done }
}

internal data class WorkerHomeState(val days: List<GreenhouseDay>?, val failed: Boolean)

private val clockFormat = DateTimeFormatter.ofPattern("HH.mm")

/** The target for [parameter] that applies to [group] at [at], or null when the manager set none for that time. */
internal fun applicableTarget(targets: List<JSONObject>, group: String, parameter: String, at: Instant): JSONObject? = targets.firstOrNull { t ->
    t.optString("planting_group_id") == group && t.optBoolean("active", true) &&
        t.optString("parameter") == parameter && t.optString("activity_type") == ActivityType.MEASUREMENT.wire &&
        runCatching {
            !at.isBefore(OffsetDateTime.parse(t.getString("effective_from")).toInstant()) &&
                (t.isNull("effective_until") || at.isBefore(OffsetDateTime.parse(t.getString("effective_until")).toInstant()))
        }.getOrDefault(false)
}

private fun measurementPosition(targets: List<JSONObject>, group: String, m: ManualMeasurement): PpmPosition {
    val target = applicableTarget(targets, group, "manual_ppm", m.at) ?: return PpmPosition.UNKNOWN
    fun text(key: String) = target.takeUnless { it.isNull(key) }?.optString(key)
    return ppmPosition(text("minimum"), text("maximum"), text("target_value"), text("tolerance"), m.ppm ?: return PpmPosition.UNKNOWN)
}

private fun readDay(store: LocalFinanceStore, session: FinanceSession, data: CultivationUiState, greenhouse: JSONObject, today: LocalDate): GreenhouseDay {
    val scope = session.scope.key
    val id = greenhouse.getString("id")
    val active = greenhouse.optBoolean("active", true)
    // A greenhouse the device cache no longer lists stays on the card as unreadable instead of vanishing.
    if (id !in store.visibleGreenhouses(scope)) return GreenhouseDay(greenhouse, active, false, null, null, null, null, emptyList(), null, false, PpmPosition.UNKNOWN, 0, unreadable = true)
    val preferred = data.workerDefault(greenhouse, today)
    val group = data.groups.find { it.optString("id") == preferred.group }
    if (!active || group == null) return GreenhouseDay(greenhouse, active, false, null, null, null, null, emptyList(), null, false, PpmPosition.UNKNOWN, 0)
    val groupId = group.getString("id")
    val due = data.schedules.filter {
        it.optString("planting_group_id") == groupId && it.optBoolean("active", true) && dateWib(it.optString("planned_at")) == today
    }.sortedBy { it.optString("planned_at") }
    val season = group.optString("season_id")
    val filter = LocalHistoryFilter(groupId = groupId, greenhouseId = id, from = today.toString(), until = today.toString(), recordState = "active",
        groupSeasons = setOf(season))
    val records = dayRecords(store, scope, "activity", filter)
    val realized = records.filter { it.syncState == SyncState.ACCEPTED || it.syncState == SyncState.QUEUED }
        .mapNotNull { row -> row.body.takeUnless { it.isNull("schedule_id") }?.optString("schedule_id")?.takeIf(String::isNotBlank) }.toSet()
    val tasks = due.map { schedule ->
        val type = schedule.optString("activity_type")
        WorkerTask(schedule.getString("id"),
            taskTitle(schedule.optString("notes"), ActivityType.entries.find { it.wire == type }?.label ?: "Kegiatan"),
            type, schedule.optString("planned_at"), schedule.getString("id") in realized)
    }
    val measurement = store.latestMeasurement(scope, id, groupId, today, season = season)
    val checkedToday = measurement != null && measurement.at.atZone(ActivityDraft.WIB).toLocalDate() == today
    // Plant age as Inofarm last typed it (K6), never computed from the sowing date.
    val typed = store.latestTypedAge(scope, id)
    val seasonRow = data.seasons.find { it.optString("id") == season }
    val phase = latestStageForGroup(store, scope, id, season, groupId)
    return GreenhouseDay(greenhouse, true, true, group.optString("name"), varietyName(data, group), typed?.first?.uppercase(), typed?.second?.toLongOrNull(), tasks,
        measurement, checkedToday, if (measurement != null && checkedToday) measurementPosition(data.targets, groupId, measurement) else PpmPosition.UNKNOWN,
        records.count { it.syncState == SyncState.QUEUED },
        season = seasonRow?.optString("farm_season_name")?.takeIf { it.isNotBlank() && it != "null" }
            ?: seasonRow?.optString("name")?.takeIf(String::isNotBlank),
        sowing = runCatching { LocalDate.parse(group.optString("sowing_date")) }.getOrNull(),
        ageDate = typed?.third?.atZoneSameInstant(ActivityDraft.WIB)?.toLocalDate(), phase = phase)
}

/** One state for the whole Beranda: every assigned greenhouse, ordered by what needs doing first. */
@Composable
internal fun rememberWorkerHome(
    runtime: FinanceRuntime, session: FinanceSession, data: CultivationUiState, today: LocalDate, changed: Any?, syncUpdate: Long,
): WorkerHomeState {
    var days by remember(session.scope.key, today) { mutableStateOf<List<GreenhouseDay>?>(null) }
    var failed by remember(session.scope.key, today) { mutableStateOf(false) }
    // JSONObject has no equals, so key on ids and versions to avoid re-reading the cache on every reload.
    // Built once per loaded list, not on every recomposition of the Beranda.
    val stamp = remember(data.greenhouses, data.seasons, data.groups, data.schedules, data.targets) {
        (data.greenhouses + data.seasons + data.groups + data.schedules + data.targets).map {
            "${it.optString("id")}:${it.optLong("version")}:${it.optBoolean("active", true)}:${it.optString("running_group_id")}"
        }
    }
    LaunchedEffect(session.scope.key, stamp, today, changed, syncUpdate) {
        if (data.check == ContextCheck.ACCESS_CHANGED) return@LaunchedEffect
        val generation = runtime.vault.generation
        try {
            val next = withContext(Dispatchers.IO) {
                orderForHome(data.greenhouses.map { readDay(runtime.store, session, data, it, today) }) {
                    HomeRank(it.active, it.hasGroup, it.tasksLeft, it.checkedToday, it.name)
                }
            }
            if (runtime.vault.matches(generation, session.scope)) {
                days = next
                failed = false
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (runtime.vault.matches(generation, session.scope)) failed = true
        }
    }
    return WorkerHomeState(days, failed)
}

private fun clock(instant: Instant) = instant.atZone(ActivityDraft.WIB).format(clockFormat)

@Composable
internal fun WorkerHomeGreeting(name: String, now: ZonedDateTime, pending: Int, queueReady: Boolean, queueFailed: Boolean,
    onQueue: () -> Unit, modifier: Modifier = Modifier) {
    val colors = botanical
    BotanicalHomeLandscape(modifier, 215.dp) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 96.dp)) {
            Text("${greetingForWib(now.hour, now.minute)},\n${name.trim().substringBefore(' ')}",
                Modifier.testTag("worker-home-greeting").semantics { heading() },
                style = BotanicalType.greeting, color = colors.ink)
            Text(now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.forLanguageTag("id-ID"))),
                Modifier.padding(top = 8.dp), style = BotanicalType.chip, color = colors.muted)
            Spacer(Modifier.height(10.dp))
            val status = when {
                pending > 0 -> "$pending belum terkirim"
                queueFailed -> "Antrean belum bisa dibaca"
                !queueReady -> "Memeriksa antrean…"
                else -> "Semua catatan terkirim"
            }
            val showQueue = pending > 0 || queueFailed
            val pill: @Composable () -> Unit = {
                val ready = pending == 0 && queueReady && !queueFailed
                val ink = if (ready) colors.success else colors.onHoney
                Row(Modifier.background(if (ready) colors.surface else colors.honey,
                    androidx.compose.foundation.shape.CircleShape).padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (if (ready) BotanicalIcon.Check else if (queueFailed) BotanicalIcon.Alert
                        else if (pending > 0) BotanicalIcon.Send else BotanicalIcon.Clock).Draw(18, ink)
                    Text(status, style = BotanicalType.label, color = ink)
                }
            }
            if (showQueue) Box(Modifier.heightIn(min = 48.dp).testTag("finance-unsent")
                .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onQueue)
                .semantics { liveRegion = LiveRegionMode.Polite }, contentAlignment = Alignment.CenterStart) { pill() }
            else Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) { pill() }
        }
    }
}

/** Completed tasks for today across greenhouses visible to the worker. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkerSummaryCard(state: WorkerHomeState) {
    val colors = botanical
    val active = state.days?.filter { it.active }.orEmpty()
    val total = active.sumOf { it.tasks.size }
    val done = active.sumOf { day -> day.tasks.count { it.done } }
    if (total == 0) {
        if (state.days != null && active.isNotEmpty()) Text("Belum ada jadwal hari ini",
            Modifier.testTag("worker-home-summary"), style = BotanicalType.note, color = colors.muted)
        return
    }
    BotanicalPanel(Modifier.testTag("worker-home-summary").farmStaggerEntrance(0, "worker-summary")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BotanicalCardHead("Pekerjaan hari ini · ${active.size} greenhouse", BotanicalIcon.Cal)
                Text("$done dari $total tugas selesai", style = BotanicalType.cardTitle, color = colors.ink)
            LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth(),
                color = colors.leaf, trackColor = colors.variant)
        }
    }
}

/** The list of greenhouse cards, or the one honest message when there is nothing to list. */
@Composable
internal fun WorkerGreenhouseList(state: WorkerHomeState, data: CultivationUiState, onSync: () -> Unit, onSelect: (JSONObject) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            HeadWithNote("Greenhouse saya", "${data.greenhouses.size} GH", BotanicalType.heading, BotanicalType.saleDetail,
                botanical.ink, botanical.muted, center = true)
            val updated = data.lastSyncedAt?.let { "Diperbarui ${clock(Instant.ofEpochMilli(it))} WIB" }
            val order = "Urut dari yang belum selesai".takeIf { (state.days?.size ?: 0) > 1 }
            com.inofarm.jogja.feature.WorkerRefresh(updated, data.loading, onSync)
            order?.let {
                Text(it, style = BotanicalType.note, color = botanical.muted)
            }
        }
        val days = state.days
        when {
            data.greenhouses.isEmpty() && data.check == ContextCheck.CHECKED -> BotanicalPanel {
                BotanicalEmpty(BotanicalIcon.Gh, "Belum ada greenhouse aktif.", "Hubungi pengelola.")
            }
            data.greenhouses.isEmpty() -> {
                val tone = if (data.check in setOf(ContextCheck.OFFLINE, ContextCheck.FAILED)) BannerTone.Warn else BannerTone.Info
                data.greenhouseAvailability()?.let { BotanicalBanner(it, tone) }
                    ?: Text("Memuat data perangkat…", style = BotanicalType.note, color = botanical.muted)
            }
            days == null && state.failed -> BotanicalBanner("Data perangkat belum bisa dibaca. Perbarui untuk mencoba lagi.", BannerTone.Bad)
            else -> {
                // The device cache usually answers at once. Placeholders only appear when it does not, then hand over to the cards.
                var slow by remember { mutableStateOf(false) }
                LaunchedEffect(days == null) { if (days == null) { delay(FarmMotion.PlaceholderReveal); slow = true } }
                val stage = if (days != null) HomeListStage.Cards else if (slow) HomeListStage.Placeholder else HomeListStage.Waiting
                AnimatedContent(stage, transitionSpec = {
                    if (initialState == HomeListStage.Placeholder) fadeIn(tween(FarmMotion.State)) togetherWith fadeOut(tween(FarmMotion.State))
                    else EnterTransition.None togetherWith ExitTransition.None
                }, label = "Daftar greenhouse") { shown ->
                    Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                        when (shown) {
                            HomeListStage.Waiting -> Unit
                            HomeListStage.Placeholder -> {
                                Text("Memuat data perangkat…", Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    style = BotanicalType.note, color = botanical.muted)
                                repeat(data.greenhouses.size.coerceIn(1, 3)) { WorkerGreenhousePlaceholder() }
                            }
                            HomeListStage.Cards -> {
                                val hasSchedule = days.orEmpty().any { it.tasks.isNotEmpty() }
                                days.orEmpty().forEachIndexed { index, day ->
                                    WorkerGreenhouseCard(day, index + 1, showEmptySchedule = hasSchedule) { onSelect(day.greenhouse) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class HomeListStage { Waiting, Placeholder, Cards }

@Composable
private fun WorkerGreenhousePlaceholder() {
    val fill = botanicalLoadingFill()
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
    BotanicalPanel(Modifier.clearAndSetSemantics {}) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.size(56.dp).clip(shape).then(fill))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Spacer(Modifier.fillMaxWidth(.55f).height(22.dp).clip(shape).then(fill))
                    Spacer(Modifier.fillMaxWidth(.8f).height(14.dp).clip(shape).then(fill))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(3) { Spacer(Modifier.weight(1f).height(72.dp).clip(shape).then(fill)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkerGreenhouseCard(day: GreenhouseDay, index: Int, showEmptySchedule: Boolean, onOpen: () -> Unit) {
    val colors = botanical
    val modifier = Modifier.testTag("worker-greenhouse-${day.id}").farmStaggerEntrance(index.coerceAtMost(6), "worker-gh-${day.id}")
    BotanicalPanel(modifier, onClick = onOpen.takeIf { day.active }) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val detail = when {
                !day.active -> "Greenhouse nonaktif. Belum bisa dicatat."
                day.unreadable -> "Belum bisa dibaca dari perangkat"
                else -> listOfNotNull(day.season ?: "Belum ikut musim", day.sowing?.format(
                    DateTimeFormatter.ofPattern("'semai' d MMM yyyy", Locale.forLanguageTag("id-ID")))).joinToString(" · ")
            }
            GreenhouseCardHead(day.name, day.variety, detail, showNext = day.active, worker = true)
            GreenhouseCardStats(day.age?.let { "${day.ageUnit} $it" }, day.ageDate, day.phase, day.measurement,
                large = LocalDensity.current.fontScale > 1.15f, worker = true)
            if (day.active && !day.hasGroup && !day.unreadable) {
                Text("Belum ada kelompok tanam yang siap", style = BotanicalType.note, color = botanical.muted)
            }
            if (day.active && day.hasGroup) {
                if (!day.designated) Text("Pengelola belum menetapkan kelompok aktif.", style = BotanicalType.note, color = botanical.muted)
                if (day.checkedToday) Text("Nutrisi dicek ${clock(day.measurement!!.at)} WIB", style = BotanicalType.note, color = botanical.muted)
                else BotanicalTag("Nutrisi belum dicek", botanical.honey, botanical.onHoney)
                val ppm = when (day.ppm) {
                    PpmPosition.BELOW -> "PPM hasil ukur terakhir di bawah acuan"
                    PpmPosition.ABOVE -> "PPM hasil ukur terakhir di atas acuan"
                    else -> null
                }
                ppm?.let { BotanicalBanner(it, BannerTone.Warn) }
                if (day.tasks.isNotEmpty()) {
                    HorizontalDivider(color = colors.outline)
                    val next = day.tasks.firstOrNull { !it.done }
                    val progress = "${day.tasks.size - day.tasksLeft} dari ${day.tasks.size} tugas selesai"
                    Text(if (next == null) "Semua tugas hari ini selesai" else "$progress · Berikutnya: ${next.title} · ${daySession(runCatching {
                        OffsetDateTime.parse(next.plannedAt).atZoneSameInstant(ActivityDraft.WIB).hour }.getOrDefault(0))}",
                        style = BotanicalType.body, color = colors.muted)
                } else if (showEmptySchedule) Text("Belum ada jadwal hari ini", style = BotanicalType.note, color = botanical.muted)
            }
            if (day.unsent > 0) Text("${day.unsent} belum terkirim", style = BotanicalType.action, color = botanical.ink)
        }
    }
}

/** Own records the manager sent back, across every greenhouse and group, read from the device cache. */
@Composable
internal fun rememberWorkerCorrections(runtime: FinanceRuntime, session: FinanceSession, changed: Any?, syncUpdate: Long): List<WorkerCorrection> {
    var rows by remember(session.scope.key) { mutableStateOf(emptyList<WorkerCorrection>()) }
    LaunchedEffect(session.scope.key, changed, syncUpdate) {
        val generation = runtime.vault.generation
        try {
            val next = withContext(Dispatchers.IO) { workerCorrectionItems(runtime.store, session) }
            if (runtime.vault.matches(generation, session.scope)) rows = next
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Keep the last list: a failed read must not hide records that still need fixing.
        }
    }
    return rows
}

@Composable
internal fun WorkerCorrectionsCard(count: Int, onOpen: () -> Unit) {
    if (count == 0) return
    val colors = botanical
    BotanicalPanel(Modifier.testTag("worker-corrections-card"), onClick = onOpen) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            BotanicalMedal(BotanicalIcon.Alert, colors.terra, colors.onTerra)
            Column(Modifier.weight(1f)) {
                Text("$count catatan perlu diperbaiki", style = BotanicalType.cardTitle, color = colors.ink)
                Text("Ada alasan dari pengelola", style = BotanicalType.note, color = colors.muted)
            }
            BotanicalIcon.Next.Draw(18)
        }
    }
}

private fun correctionSummary(row: LocalRecord): String {
    val body = row.serverBody ?: row.body
    if (row.kind == "harvest") return "Panen"
    val type = body.optString("activity_type")
    val name = ActivityType.entries.find { it.wire == type }?.label ?: "Kegiatan"
    if (type != ActivityType.MEASUREMENT.wire) return name
    fun value(key: String) = body.takeUnless { it.isNull(key) }?.optString(key)?.takeIf(String::isNotBlank)?.replace('.', ',')
    return listOfNotNull(name, value("manual_ec")?.let { "EC $it" }, value("manual_ppm")?.let { "PPM $it" }).joinToString(" · ")
}

@Composable
internal fun WorkerCorrectionsScreen(rows: List<WorkerCorrection>, data: CultivationUiState, onOpen: (LocalRecord) -> Unit) {
    val colors = botanical
    FarmMenuList(Modifier.testTag("worker-corrections-list")) {
        item("corrections-intro") {
            Text("Pengelola menandai catatan ini. Baca alasannya, lalu koreksi. Koreksi akan dicek ulang.",
                style = BotanicalType.body, color = colors.muted)
        }
        if (rows.isEmpty()) item("corrections-empty") {
            BotanicalPanel {
                BotanicalEmpty(BotanicalIcon.Check, "Tidak ada catatan yang perlu diperbaiki.",
                    "Catatan yang dikembalikan pengelola akan muncul di sini.")
            }
        }
        items(rows, key = { it.row.id }) { item ->
            // Rows fade and slide into place when the list changes, instead of jumping.
            Column(Modifier.animateItem()) {
                val row = item.row
                val body = row.serverBody ?: row.body
                val greenhouse = data.greenhouses.find { it.optString("id") == row.greenhouseId }?.optString("name")
                val group = data.groups.find { it.optString("id") == body.optString("planting_group_id") }?.optString("name")
                val day = dateWib(body.optString("occurred_at"))?.format(DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("id-ID")))
                BotanicalPanel {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        HeadWithNote(correctionSummary(row), day, BotanicalType.cardTitle, BotanicalType.note, botanical.ink, botanical.muted)
                        Text(listOfNotNull(greenhouse, group).joinToString(" · "), style = BotanicalType.note, color = colors.muted)
                        if (item.reason.isNotBlank()) BotanicalBanner(item.reason, BannerTone.Warn, title = "Alasan pengelola")
                        BotanicalButton("Buka dan koreksi", "worker-correction-open-${row.id}", modifier = Modifier.fillMaxWidth()) { onOpen(row) }
                    }
                }
            }
        }
    }
}
