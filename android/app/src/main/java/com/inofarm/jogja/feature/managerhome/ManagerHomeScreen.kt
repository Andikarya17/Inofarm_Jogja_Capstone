package com.inofarm.jogja.feature.managerhome

import com.inofarm.jogja.feature.harvest.fruitText
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.OperationalKind
import com.inofarm.jogja.core.database.LocalHistoryFilter
import com.inofarm.jogja.core.database.QueuedOperation
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.Notice
import com.inofarm.jogja.feature.admin.AdminResource
import com.inofarm.jogja.feature.activities.MeasurementCards
import com.inofarm.jogja.feature.activities.MeasurementSource
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.activities.domain.ActivityType
import com.inofarm.jogja.feature.expenses.moneyLabel
import com.inofarm.jogja.feature.farmseason.FarmSeasonHomeSection
import com.inofarm.jogja.feature.farmseason.FarmSeasonHomePlaceholder
import com.inofarm.jogja.feature.farmseason.FarmSeasonHomeState
import com.inofarm.jogja.feature.farmseason.FarmSeasonRules
import com.inofarm.jogja.feature.timeLabel
import com.inofarm.jogja.feature.verification.verificationLabel
import org.json.JSONObject
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class HomeDestination(
    val kind: OperationalKind,
    val filter: LocalHistoryFilter,
    val recordId: String? = null,
    val seasonLabelId: String? = filter.seasonId,
)

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ManagerHomeScreen(
    selection: String?,
    state: ManagerHomeState,
    queue: List<QueuedOperation>,
    padding: PaddingValues,
    periodReview: Boolean,
    onPeriodReview: (Boolean) -> Unit,
    onSelect: (String?) -> Unit,
    onRefresh: () -> Unit,
    onOpen: (HomeDestination) -> Unit,
    onQueue: (QueuedOperation) -> Unit,
    onRecord: (ActivityType, String?) -> Unit,
    onHarvest: () -> Unit,
    onAdmin: () -> Unit,
    seasonActions: @Composable (JSONObject) -> Unit,
    onDesignate: suspend (String?, String) -> Unit,
    reviewCount: Int? = null,
    overviewHeader: @Composable () -> Unit = {},
    onExpense: () -> Unit = {},
    onReviewInbox: () -> Unit = {},
    onAddGreenhouse: () -> Unit = {},
    onAdminFor: (AdminResource, Boolean) -> Unit = { _, _ -> },
    onHarvestProgress: () -> Unit = {},
    onSeasonReport: () -> Unit = {},
    /** Dasbor pengukuran of the selected greenhouse (29 Nov 2026). */
    onMeasurementTrend: () -> Unit = {},
    /** Opens the Catat sheet for one greenhouse (revisi 11 Des 2026: "Belum ada pengukuran" rows). */
    onRecordFor: (String) -> Unit = {},
    opening: GreenhouseOpening? = null,
    /** The harvest pattern of the selected greenhouse's open season (Inofarm, 20 Nov 2026). */
    harvestPattern: @Composable (String) -> Unit = {},
    /** Farm seasons for the overview; no list after loading keeps the plain greenhouse list (musim kebun, 30 Nov 2026). */
    farmSeasons: FarmSeasonHomeState? = null,
    onOpenFarmSeason: (String) -> Unit = {},
    onCreateFarmSeason: () -> Unit = {},
    onStartPlanting: (String) -> Unit = {},
    onAddToFarmSeason: (String) -> Unit = {},
) {
    val snapshot = state.snapshot
    // Until this greenhouse's summary answers, the tapped card stands in for it (UI audit 28 Nov 2026, U4).
    val selected = snapshot?.selected ?: opening?.card(selection)
    val period = snapshot?.period
    val today = LocalDate.now(ActivityDraft.WIB)
    val validToday = snapshot?.day == today && snapshot.complete && !state.cached && !state.loading
    var section by rememberSaveable(selection) { mutableStateOf("summary") }
    val list = rememberLazyListState()
    val placeholderList = rememberLazyListState()
    // A card tap opens the detail with the container transform instead of this fade.
    val appearance = remember { Animatable(if (selection == null || opening?.pending(selection) == true) 1f else .78f) }
    LaunchedEffect(Unit) { appearance.animateTo(1f, tween(FarmMotion.State)) }
    if (opening != null) {
        LaunchedEffect(Unit) { kotlinx.coroutines.delay(FarmMotion.PlaceholderReveal); opening.abandonIfWaiting(selection) }
        DisposableEffect(Unit) { onDispose { opening.abandonIfWaiting(selection) } }
    }
    val trailing = { if (opening?.pending(selection) == true) opening.trailingAlpha() else 1f }
    val names = snapshot?.choices.orEmpty().associate { it.getString("id") to it.getString("name") }
    val activities = LocalHistoryFilter(greenhouseId = selection,
        groupId = period?.text("group_id"), recordState = "active")
    val periodId = period?.text("season_id")
    val queued = queue.firstOrNull { it.state in setOf("CONFLICT", "REJECTED", "AUTH_REQUIRED", "SCOPE_REVOKED", "EPOCH_REVIEW") }

    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(state.loading) { if (!state.loading) pulled = false }
    val findings = snapshot?.json?.rows("attention").orEmpty().filter {
        !state.cached && (it.text("type") == "period_review" || validToday)
    }
    val reviewsWaiting = selection == null && (reviewCount ?: 0) > 0
    val hasAttention = findings.isNotEmpty() || queued != null || reviewsWaiting
    // "Perlu perhatian" as card rows (mockup Beranda): at the top of the overview, under the summary of one greenhouse.
    fun androidx.compose.foundation.lazy.LazyListScope.attention() {
        if (!hasAttention) return
        item("attention") { HomeItem(trailing) { SectionTitle("Perlu perhatian") }}
        if (reviewsWaiting) item("attention-review") { HomeItem(trailing) {
            AttentionRow("${reviewCount} catatan pekerja perlu dicek", "Kegiatan dan panen dari pekerja", FarmIcon.CheckList, FarmTone.Info,
                Modifier.testTag("manager-attention-review"), onClick = onReviewInbox)
        }}
        if (queued != null) item("local-queue") { HomeItem(trailing) {
            AttentionRow("Belum terkirim", queued.error?.text("message") ?: "Ada catatan yang perlu dicek.", FarmIcon.AlertTriangle, FarmTone.Amber,
                onClick = { onQueue(queued) })
        }}
        items(findings, key = { it.getString("id") }) { finding -> HomeItem(trailing) {
            val periodFinding = finding.text("type") == "period_review"
            val outside = finding.text("type") == "measurement_outside_range"
            val gh = finding.getString("greenhouse_id")
            val detail = when {
                periodFinding -> "Tanam saat ini perlu ditetapkan"
                outside -> {
                    val target = finding.getJSONObject("target")
                    val basis = target.text("target_value")?.let { "$it ± ${target.getString("tolerance")}" }
                        ?: "${target.getString("minimum")}–${target.getString("maximum")}"
                    "PPM di luar acuan · ${finding.getString("actual")} ppm (acuan $basis)"
                }
                else -> "Belum ada pengukuran tercatat hari ini"
            }
            val open = {
                if (!periodFinding && !outside) onRecordFor(gh)
                else if (periodFinding) {
                    if (selection != gh) onSelect(gh)
                    onPeriodReview(true)
                } else {
                    onOpen(HomeDestination(OperationalKind.ACTIVITY, LocalHistoryFilter(
                        greenhouseId = gh, groupId = finding.text("group_id"),
                        type = ActivityType.MEASUREMENT.wire.takeUnless { outside },
                        from = today.toString(), until = today.toString(), recordState = "active"), finding.text("source_record_id")))
                }
            }
            AttentionRow(finding.getString("greenhouse_name"), detail,
                if (periodFinding) FarmIcon.Greenhouse else FarmIcon.Droplet, // Revisi 11 Des 2026: a greenhouse not measured today reads red and opens Catat for it.
                when { periodFinding || outside -> FarmTone.Amber; else -> FarmTone.Error },
                action = if (periodFinding) "Tetapkan" else null, onClick = open)
        } }
    }
    PullToRefreshBox(isRefreshing = pulled && state.loading, onRefresh = { pulled = true; onRefresh() }, modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        Modifier.fillMaxSize().graphicsLayer { alpha = appearance.value }.testTag("finance-home-list"),
        state = if (snapshot == null) placeholderList else list,
        contentPadding = if (selection == null) PaddingValues(bottom = 32.dp) else padding, verticalArrangement = Arrangement.spacedBy(if (selection == null) 0.dp else FarmSpace.Medium),
    ) {
        if (selection == null) {
            item("greeting") { overviewHeader() }
            if (snapshot == null && state.loading) {
                item("loading") { HomeLoading() }
                return@LazyColumn
            }
        }
        if (selection != null && selected != null) item("hero") {
            if (opening != null) LaunchedEffect(Unit) { opening.play(selection) }
            val surface = MaterialTheme.colorScheme.surface
            // The hero fades and settles back as it scrolls away; the compact line in the pinned header takes over.
            Box((if (opening != null) with(opening) { Modifier.openingHero(surface) } else Modifier).graphicsLayer {
                val info = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "hero" }
                val gone = if (info == null || info.size == 0) 0f else (-info.offset.toFloat() / info.size).coerceIn(0f, 1f)
                alpha = 1f - gone * 0.7f
                val s = 1f - gone * 0.05f
                scaleX = s; scaleY = s
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
            }) { GreenhouseHero(selected, when {
                snapshot == null -> ""
                state.cached -> "Data tersimpan · ${timeLabel(snapshot.asOf.toString())}"
                else -> "Diperbarui ${snapshot.asOf.atZone(ActivityDraft.WIB).format(DateTimeFormatter.ofPattern("HH.mm 'WIB'"))}"
            }) { onPeriodReview(true) } }
        }
        if (selection != null && (state.message != null || state.cached)) item("coverage") { HomeItem(trailing) {
            FarmPanel {
                Text(if (state.cached) "Belum bisa memperbarui. Data yang tampil adalah data tersimpan." else state.message.orEmpty())
                TextButton(onClick = onRefresh, modifier = Modifier.heightIn(min = FarmSpace.Touch)) { Text("Perbarui") }
            } }
        }
        if (selection == null) {
            if (state.message != null || state.cached) item("coverage") {
                val saved = snapshot?.asOf?.atZone(ActivityDraft.WIB)?.format(DateTimeFormatter.ofPattern("d MMM, HH.mm", Locale.forLanguageTag("id-ID")))
                HomeFailure(if (state.cached && saved != null) "Gagal memuat data terbaru. Yang tampil adalah data tersimpan $saved."
                    else state.message ?: "Gagal memuat data terbaru.", onRefresh)
            }
            item("shortcuts") { BotanicalShortcuts(onReviewInbox, onHarvestProgress, onExpense, onSeasonReport) }
            item("home-tasks") {
                val tasks = buildList {
                    findings.forEach { finding ->
                        val id = finding.getString("greenhouse_id")
                        val name = finding.getString("greenhouse_name")
                        val period = snapshot?.cards?.find { it.text("id") == id }?.optJSONObject("period")
                        when (finding.text("type")) {
                            "measurement_missing_today" -> add(HomeTask("$name belum diukur hari ini",
                                listOfNotNull(period?.text("variety"), period?.text("season_name")).joinToString(" · "),
                                "Catat pengukuran", BotanicalIcon.Drop) { onRecordFor(id) })
                            "period_review" -> add(HomeTask("$name perlu dipilih", "Tetapkan tanam saat ini", "Tetapkan",
                                BotanicalIcon.Gh) { onSelect(id); onPeriodReview(true) })
                            else -> add(HomeTask("$name di luar acuan", "PPM ${finding.text("actual").orEmpty()}",
                                "Lihat", BotanicalIcon.Alert) { onSelect(id) })
                        }
                    }
                    if (reviewsWaiting) add(HomeTask("$reviewCount catatan pekerja menunggu", "Kegiatan dan panen dari pekerja",
                        "Cek", BotanicalIcon.Cek, onReviewInbox))
                    if (queued != null) add(HomeTask("Belum terkirim", queued.error?.text("message") ?: "Ada catatan yang perlu dicek.",
                        "Cek", BotanicalIcon.Warn) { onQueue(queued) })
                }
                HomeTasks(tasks)
            }
            if (snapshot != null) item("cash-hero") { HomeItem(trailing) {
                CashHero(snapshot, when {
                    state.cached -> "Data tersimpan · ${timeLabel(snapshot.asOf.toString())}"
                    else -> "Diperbarui ${snapshot.asOf.atZone(ActivityDraft.WIB).format(DateTimeFormatter.ofPattern("HH.mm 'WIB'"))}"
                }, state.loading, onOpen, compact = true)
            }}
        }
        if (snapshot == null) {
            // Quiet outlines of what is coming, never a sentence on an empty page (UI audit 28 Nov 2026, U4).
            if (state.loading) item("loading") { HomeItem(trailing) { HomeSkeleton(detail = selection != null) }}
        } else if (selection == null && farmSeasons?.list == null && farmSeasons?.loading == true) {
            // First read with no copy on the device: an outline, not the old list that would be swapped out a moment later.
            item("farm-seasons-loading") { HomeItem(trailing) { FarmSeasonHomePlaceholder() } }
        } else if (selection == null && farmSeasons?.list != null) {
            // Greenhouses in a running season are rows of its card; the old card stays for the rest (inactive ones).
            val seasons = farmSeasons.list
            val cards = snapshot.cards
            val sections = FarmSeasonRules.homeSections(seasons.seasons, cards.map { card ->
                JSONObject().put("id", card.getString("id")).put("name", card.getString("name"))
                    .put("active", card.getJSONObject("period").text("state") != "inactive")
            })
            val openGreenhouse: (String, androidx.compose.ui.geometry.Rect?) -> Unit = { id, bounds ->
                cards.firstOrNull { it.getString("id") == id }?.let { opening?.start(id, bounds, it) }
                onSelect(id)
            }
            item("farm-seasons") { HomeItem(trailing) {
                FarmSeasonHomeSection(sections, today, seasons.savedAt.takeIf { seasons.fromCache }, onOpenFarmSeason,
                    onCreateFarmSeason, onStartPlanting, onAddToFarmSeason, openGreenhouse, showOutside = false)
            }}
            val shown = sections.running.flatMap { s -> s.members.map { it.greenhouseId } }.toSet() + sections.outside.map { it.optString("id") }
            val rest = cards.filter { it.getString("id") !in shown }
            if (rest.isNotEmpty()) item("greenhouse-title") { HomeItem(trailing) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { SectionTitle("Greenhouse") }
                    Text("${rest.size} greenhouse", style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }}
            itemsIndexed(rest, key = { _, card -> card.getString("id") }) { index, card ->
                HomeItem(trailing) {
                    GreenhouseCard(card, index, false) { bounds ->
                        opening?.start(card.getString("id"), bounds, card)
                        onSelect(card.getString("id"))
                    }
                }
            }
            if (sections.outside.isNotEmpty()) item("farm-seasons-outside") { HomeItem(trailing) {
                FarmSeasonHomeSection(sections, today, null, onOpenFarmSeason,
                    onCreateFarmSeason, onStartPlanting, onAddToFarmSeason, openGreenhouse, showRunning = false)
            }}
        } else if (selection == null) {
            item("greenhouse-title") { HomeItem(trailing) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { SectionTitle("Greenhouse") }
                    Text("${snapshot.cards.size} greenhouse", style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }}
            if (snapshot.cards.isEmpty()) item("empty") { HomeItem(trailing) { FarmPanel { Text("Belum ada greenhouse. Tambah greenhouse pertama.") } }}
            val outsideFor = snapshot.json.rows("attention").filter {
                !state.cached && validToday && it.text("type") == "measurement_outside_range"
            }.map { it.getString("greenhouse_id") }.toSet()
            itemsIndexed(snapshot.cards, key = { _, card -> card.getString("id") }) { index, card ->
                // Cards slide into place when a greenhouse is added or leaves the list.
                HomeItem(trailing) {
                    GreenhouseCard(card, index, card.getString("id") in outsideFor) { bounds ->
                        opening?.start(card.getString("id"), bounds, card)
                        onSelect(card.getString("id"))
                    }
                }
            }
        } else if (selected != null) {
            // The section tabs pin under the bar; once the hero has scrolled away a one-line summary joins them.
            stickyHeader("hub-sections") { HomeItem(trailing) {
                val collapsed by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
                Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(vertical = FarmSpace.Tiny),
                    verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                    androidx.compose.animation.AnimatedVisibility(collapsed,
                        enter = androidx.compose.animation.expandVertically(tween(FarmMotion.State, easing = FarmMotion.EmphasizedDecelerate)) +
                            androidx.compose.animation.fadeIn(tween(FarmMotion.State)),
                        exit = androidx.compose.animation.shrinkVertically(tween(FarmMotion.Press)) + androidx.compose.animation.fadeOut(tween(FarmMotion.Press))) {
                        CompactGreenhouseHero(selected)
                    }
                    FarmSegmentedTabs(listOf("summary" to "Ringkasan", "activity" to "Kegiatan", "harvest" to "Panen",
                        "finance" to "Keuangan", "settings" to "Pengaturan"), section, { section = it }, separate = true)
                }
            }}
            if (section == "summary") item("measurement") { HomeItem(trailing) {
                // Mockup "Pengukuran terakhir": one card with a teal tile, the time on the right and the two readings.
                Surface(Modifier.farmCardShadow().fillMaxWidth(), shape = FarmShape.Card, color = MaterialTheme.colorScheme.surface, border = farmCardEdge()) {
                Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                    val server = snapshot.detail?.optJSONObject("measurement")
                    val dayState = snapshot.detail?.text("measurement_day_state")
                    val checked = validToday && period != null && snapshot.detail?.optBoolean("measurement_available", true) != false
                    val serverToday = server?.text("occurred_at")?.let { Instant.parse(it).atZone(ActivityDraft.WIB).toLocalDate() == today } == true
                    val status = when {
                        period == null -> "Pilih tanam saat ini untuk melihat pengukuran."
                        !checked -> "Pencatatan hari ini belum bisa dimuat"
                        dayState == "invalid_only" -> "Pengukuran hari ini perlu diperbaiki. Lihat riwayat kegiatan."
                        dayState == "unavailable" -> "Pencatatan hari ini belum bisa dimuat"
                        dayState == "missing" || !serverToday -> "Belum ada pencatatan hari ini"
                        else -> "Sudah ada pencatatan hari ini"
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        // The cards fall back to the last reading, so the heading only says "hari ini" when it is today's.
                        FarmIconTile(FarmIcon.Droplet, tone = FarmTone.Info, size = 36.dp, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(if (serverToday) "Pengukuran hari ini" else "Pengukuran terakhir", Modifier.weight(1f).semantics { heading() },
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (serverToday) server?.text("occurred_at")?.let { at ->
                            Text(Instant.parse(at).atZone(ActivityDraft.WIB).format(DateTimeFormatter.ofPattern("HH.mm 'WIB'")),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    MeasurementCards(state.measurement, loading = state.loading && state.measurement == null, unavailable = !checked, showTitle = false)
                    Text(status, Modifier.testTag("manager-measurement-day-status"), style = MaterialTheme.typography.titleSmall)
                    if (state.measurement?.queued == true) {
                        Caption("Angka ini belum terkirim.")
                    } else if (state.measurement != null) {
                        if (!serverToday) Caption("Kartu menampilkan pengukuran terakhir.")
                        server?.text("verification_status")?.let { code ->
                            val label = verificationLabel(code)
                            FarmStatusChip(label, tone = when {
                                "perbaiki" in label -> FarmTone.Error
                                "Belum" in label -> FarmTone.Info
                                else -> FarmTone.Good
                            })
                        }
                    }
                    MeasurementSource(state.measurement, today, state.cached, snapshot.asOf.toEpochMilli(), null, snapshotSource = true)
                    val check = server?.optJSONObject("reference_snapshot")?.optJSONObject("checks")?.optJSONObject("manual_ppm")
                    if (state.measurement?.queued == false && check?.text("status") !in setOf("within_range", "outside_range")) {
                        Caption("PPM belum dapat dibandingkan dengan acuan saat pengukuran.")
                    }
                    androidx.compose.material3.FilledTonalButton(onMeasurementTrend, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("manager-measurement-trend"),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                        colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurface)) {
                        Box(Modifier.size(18.dp)) { FarmControlIcon(FarmIcon.BarChart, null) }
                        Spacer(Modifier.width(8.dp)); Text("Lihat tren EC", fontWeight = FontWeight.SemiBold)
                    }
                }
                }
            }}
            if (section == "activity") item("work") { HomeItem(trailing) {
                FarmPanel(title = "Kegiatan dan jadwal") {
                    val schedules = snapshot.detail?.rows("schedules").orEmpty()
                    if (period != null && schedules.isEmpty()) Caption("Belum ada jadwal aktif.")
                    schedules.forEachIndexed { index, schedule ->
                        if (index > 0) HorizontalDivider()
                        val type = ActivityType.entries.find { it.wire == schedule.text("activity_type") }
                        FarmFact(timeLabel(schedule.getString("planned_at")), type?.label ?: "Kegiatan")
                        schedule.text("notes")?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        if (type != null) TextButton(onClick = { onRecord(type, schedule.getString("id")) },
                            modifier = Modifier.heightIn(min = FarmSpace.Touch)) { Text("Catat hasil") }
                    }
                    TextButton(onClick = { onOpen(HomeDestination(OperationalKind.ACTIVITY, activities, seasonLabelId = periodId)) },
                        modifier = Modifier.heightIn(min = FarmSpace.Touch)) { Text("Lihat kegiatan") }
                }
            }}
            // Mockup GH Ringkasan: the two latest activities of this greenhouse, with "Semua" to its activity history.
            if (section == "summary") snapshot.json.rows("recent").filter { it.text("kind") != "harvest" }.take(2).takeIf { it.isNotEmpty() }?.let { latest ->
                item("recent-activities") { HomeItem(trailing) {
                    RecentRecords(latest, false, names, false, onOpen = { record ->
                        val date = Instant.parse(record.getString("occurred_at")).atZone(ActivityDraft.WIB).toLocalDate().toString()
                        onOpen(HomeDestination(OperationalKind.ACTIVITY, LocalHistoryFilter(greenhouseId = record.getString("greenhouse_id"),
                            groupId = record.text("group_id"), type = record.text("activity_type"), from = date, until = date, recordState = "active"),
                            record.getString("id"), record.text("season_id")))
                    }, onAllActivities = {}, onAllHarvests = {}, title = "Kegiatan terakhir",
                        onAll = { onOpen(HomeDestination(OperationalKind.ACTIVITY, activities, seasonLabelId = periodId)) },
                        modifier = Modifier.testTag("hub-recent-activities"))
                }}
            }
            if (section == "harvest") item("harvest-pattern") { HomeItem(trailing) {
                Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) { harvestPattern(selected.optString("id")) }
            }}
            if (section in setOf("summary", "harvest")) item("harvest") { HomeItem(trailing) {
                val harvest = snapshot.detail?.optJSONObject("harvest")
                val title = if (period == null) "Riwayat panen" else "Panen tanam saat ini"
                val (headline, note) = harvestHeadline(harvest)
                // On the Panen tab the card is the way into the recap (mockup "Rekap panen · Target dan hasil kelompok tanam").
                if (section == "harvest") HarvestRow("Rekap panen", headline, listOfNotNull(note, "target dan hasil kelompok tanam").joinToString(" · ")) {
                    onOpen(HomeDestination(OperationalKind.HARVEST, activities, seasonLabelId = periodId))
                } else HarvestRow(title, headline, note) { onOpen(HomeDestination(OperationalKind.HARVEST, activities, seasonLabelId = periodId)) }
            }}
            if (section == "settings") item("settings") { HomeItem(trailing) {
                val active = selected.optBoolean("active", true)
                FarmRecordCard {
                    if (!active) Text("Greenhouse nonaktif. Buka pengaturannya untuk mengaktifkannya lagi.", style = MaterialTheme.typography.bodyMedium)
                    if (active) {
                        FarmActionRow("Musim dan kelompok tanam", "Tambah musim dan kelompok tanam", FarmIcon.Schedule,
                            Modifier.testTag("hub-seasons")) { onAdminFor(AdminResource.SEASON, false) }
                        FarmRowDivider()
                        FarmActionRow("Pekerja di greenhouse ini", "Tugaskan atau lepas pekerja", FarmIcon.Account,
                            Modifier.testTag("hub-workers")) { onAdminFor(AdminResource.ASSIGNMENT, false) }
                        FarmRowDivider()
                    }
                    // Kelola (21 Nov 2026): the settings page of this greenhouse, with every list, its name and the checked turn-off.
                    FarmActionRow("Pengaturan greenhouse", if (active) "Data, pekerja, nama dan status" else "Nama, data dan aktifkan lagi", FarmIcon.Greenhouse,
                        Modifier.testTag("hub-edit")) { onAdminFor(AdminResource.GREENHOUSE, false) }
                }
            }}
        }
        if (selection != null && section == "summary") attention()
        if (snapshot != null) {
            if (selection != null && section in setOf("activity", "harvest")) item("recent") { HomeItem(trailing) {
                val recent = snapshot.json.rows("recent").filter {
                    selection == null || (section == "harvest") == (it.text("kind") == "harvest")
                }
                RecentRecords(recent, snapshot.json.isNull("recent"), names, selection == null, onOpen = { record ->
                    val type = record.text("activity_type")
                    val kind = if (record.text("kind") == "harvest") OperationalKind.HARVEST else OperationalKind.ACTIVITY
                    val date = Instant.parse(record.getString("occurred_at")).atZone(ActivityDraft.WIB).toLocalDate().toString()
                    onOpen(HomeDestination(kind, LocalHistoryFilter(greenhouseId = record.getString("greenhouse_id"),
                        groupId = record.text("group_id"), type = type, from = date, until = date, recordState = "active"),
                        record.getString("id"), record.text("season_id")))
                }, onAllActivities = { onOpen(HomeDestination(OperationalKind.ACTIVITY, activities, seasonLabelId = periodId)) },
                    onAllHarvests = { onOpen(HomeDestination(OperationalKind.HARVEST, activities, seasonLabelId = periodId)) },
                    title = when { selection == null -> "Catatan terbaru"; section == "harvest" -> "Catatan panen"; else -> "Catatan kegiatan" })
            }}
            if (selection != null && section in setOf("summary", "finance")) item("cash") { HomeItem(trailing) {
                val cash = snapshot.cash
                val filter = LocalHistoryFilter(greenhouseId = snapshot.selection, from = cash.getString("from"),
                    until = cash.getString("until"), recordState = "active")
                CashCard(snapshot, { onOpen(HomeDestination(OperationalKind.EXPENSE, filter)) },
                    { onOpen(HomeDestination(OperationalKind.SALE, filter)) })
            }}
        }
    }

    }
    if (periodReview && snapshot?.selected != null) RunningPeriodSheet(snapshot, state, onPeriodReview, onAdmin, onOpen, seasonActions, onDesignate)
}

/** Every home item except the hero: slides and fades with list changes, and waits while a greenhouse card opens. */
@Composable
private fun androidx.compose.foundation.lazy.LazyItemScope.HomeItem(alpha: () -> Float, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.farmListItem(this).graphicsLayer { this.alpha = alpha() }, content = content)
}

@Composable
private fun PeriodFacts(period: JSONObject, expanded: Boolean) {
    when (period.text("state")) {
        "ready" -> {
            Text(period.getString("variety"), style = MaterialTheme.typography.titleMedium)
            period.text("group_name")?.let { Caption("Kelompok $it") }
            val age = period.getJSONObject("age")
            val days = listOfNotNull(age.text("hss")?.let { "$it hari sejak semai (HSS)" },
                age.text("hst")?.let { "$it hari sejak pindah tanam (HST)" })
            Caption(days.joinToString(" · ").ifBlank { "Umur tanam belum tersedia" })
            val phase = period.optJSONObject("phase")?.text("value")
            Caption(phase?.let { "Fase aktual · $it" } ?: "Fase aktual belum tercatat")
            if (expanded) {
                Caption(period.getString("season_name"))
                Caption("Semai ${dateLabel(period.getString("sowing_date"))}")
                Caption(period.text("transplant_date")?.let { "Pindah tanam ${dateLabel(it)}" } ?: "Tanggal pindah tanam belum tercatat")
            }
        }
        "needs_review" -> Text("Tanam saat ini belum dipilih")
        "inactive" -> Text("Greenhouse tidak aktif")
        else -> Text("Belum ada tanam saat ini")
    }
}

/** A section heading on the Beranda (mockup: 18/700, "Perlu perhatian" a quieter 13/700). */
@Composable
internal fun SectionTitle(label: String) {
    val quiet = label == "Perlu perhatian"
    Text(label, Modifier.padding(top = FarmSpace.Small, start = FarmSpace.Tiny).semantics { heading() },
        style = if (quiet) MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp) else MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
        fontWeight = FontWeight.Bold, color = if (quiet) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
}

@Composable
internal fun Caption(label: String) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

internal fun dateLabel(date: String): String =
    LocalDate.parse(date).format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("id-ID")))

/**
 * The harvest card's figure and note. Without a running period the server sends the latest season's harvest with its
 * name, so a greenhouse whose season was closed shows what it harvested instead of "Belum ada panen" (QA 10 Dec 2026, P2-2).
 */
internal fun harvestHeadline(harvest: org.json.JSONObject?): Pair<String, String?> {
    if (harvest == null || harvest.optInt("records") == 0) return "Belum ada panen" to null
    val weight = BigDecimal(harvest.getString("weight_kg")).stripTrailingZeros().toPlainString().replace('.', ',')
    val season = harvest.optString("season_name").takeIf { harvest.has("season_name") && !harvest.isNull("season_name") && it.isNotBlank() }
    return listOfNotNull("$weight kg", harvest.fruitText()).joinToString(" · ") to
        listOfNotNull("${harvest.getInt("records")} catatan panen", season).joinToString(" · ")
}
