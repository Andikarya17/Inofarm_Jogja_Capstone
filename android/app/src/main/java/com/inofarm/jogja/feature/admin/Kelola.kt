package com.inofarm.jogja.feature.admin

import com.inofarm.jogja.core.design.botanical
import com.inofarm.jogja.core.design.BotanicalBanner
import com.inofarm.jogja.core.design.BannerTone
import com.inofarm.jogja.core.design.BotanicalDialog
import com.inofarm.jogja.core.design.farmShadow
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.FarmBusyReveal
import com.inofarm.jogja.core.design.farmCardEdge
import com.inofarm.jogja.core.design.farmCardShadow
import com.inofarm.jogja.core.design.FarmColors
import com.inofarm.jogja.core.design.FarmControlIcon
import com.inofarm.jogja.core.design.FarmFact
import com.inofarm.jogja.core.design.FarmFullScreenDialog
import com.inofarm.jogja.core.design.FarmHeroCard
import com.inofarm.jogja.core.design.FarmIcon
import com.inofarm.jogja.core.design.FarmIconTile
import com.inofarm.jogja.core.design.FarmRowDivider
import com.inofarm.jogja.core.design.FarmSegmentedTabs
import com.inofarm.jogja.core.design.FarmShape
import com.inofarm.jogja.core.design.FarmSpace
import com.inofarm.jogja.core.design.FarmStatusChip
import com.inofarm.jogja.core.design.FarmTone
import com.inofarm.jogja.core.design.LocalFarmListBottomInset
import com.inofarm.jogja.core.design.LocalFarmTheme
import com.inofarm.jogja.core.design.farmRowFocus
import com.inofarm.jogja.core.design.farmToneColors
import com.inofarm.jogja.core.design.initialsOf
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.FarmEntrySteps
import com.inofarm.jogja.feature.FinanceField
import com.inofarm.jogja.feature.LocalCanopyForm
import com.inofarm.jogja.feature.Notice
import com.inofarm.jogja.feature.auth.userMessage
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

private typealias Edit = (JSONObject?, Set<String>?, Map<String, String>) -> Unit

// ---------------------------------------------------------------------------------------------------------------------
// Kelola home (the tab)
// ---------------------------------------------------------------------------------------------------------------------

/**
 * The Kelola tab: greenhouses first (each opens its settings page), then the people, then the manager's own account with
 * the light/dark choice and Keluar. [refresh] changes whenever the data may have changed (a sync, the host closing).
 */
@Composable
internal fun KelolaHome(
    session: FinanceSession, repository: AdminRepository, refresh: Any?, enabled: Boolean,
    onOpenGreenhouse: (String) -> Unit, onAddGreenhouse: () -> Unit, onStartPlanting: (String) -> Unit,
    onPeople: () -> Unit, onLogout: () -> Unit,
    /** Per-kg prices for the final consumer; the row is hidden when the host has no repository for them. */
    consumerPrices: ConsumerPriceRepository? = null,
    farms: List<com.inofarm.jogja.feature.farmseason.FarmSeason>? = null,
    counts: Map<AdminResource, Int> = emptyMap(),
    onSeason: (String) -> Unit = {}, onCreate: () -> Unit = {},
    onMaster: (AdminResource, String) -> Unit = { _, _ -> },
    onInactive: (String, InactiveAction) -> Unit = { id, _ -> onOpenGreenhouse(id) },
    onBuyers: () -> Unit = {}, onAccount: (() -> Unit)? = null,
) {
    var pricesOpen by rememberSaveable { mutableStateOf(false) }
    var priceCount by remember(session.token) { mutableStateOf<Int?>(null) }
    LaunchedEffect(session.token, refresh, pricesOpen, consumerPrices) {
        if (consumerPrices != null && !pricesOpen) priceCount = runCatching { consumerPrices.list(session, repository.vault.generation).size }.getOrNull()
    }
    var overview by remember(session.token) { mutableStateOf<KelolaOverview?>(null) }
    var error by remember(session.token) { mutableStateOf<String?>(null) }
    var loading by remember(session.token) { mutableStateOf(true) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(session.token, refresh, retry) {
        loading = true
        try {
            overview = repository.overview(session, repository.vault.generation); error = null
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = userMessage(failure) }
        finally { loading = false }
    }
    var master by rememberSaveable { mutableStateOf<AdminResource?>(null) }
    var account by rememberSaveable { mutableStateOf(false) }
    if (account) com.inofarm.jogja.feature.ManagerAccount(session.name, !enabled, { account = false }, onLogout)
    val active = overview?.greenhouses.orEmpty().filter { it.active }
    master?.let { resource ->
        com.inofarm.jogja.core.design.FarmPicker("Pilih greenhouse", active.map {
            com.inofarm.jogja.core.design.FarmOption(it.id, it.name)
        }, null, { "manage-master-$it" }, { master = null }, { id ->
            master = null
            onMaster(resource, id)
        }, sheet = true, emptyMessage = "Belum ada greenhouse aktif.")
    }
    val colors = MaterialTheme.colorScheme
    val recovery = com.inofarm.jogja.feature.recovery.LocalRecoveryActions.current
    if (pricesOpen && consumerPrices != null) FarmFullScreenDialog(onDismissRequest = { pricesOpen = false }) {
        androidx.activity.compose.BackHandler { pricesOpen = false }
        val statusStrip = colors.background
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Column(Modifier.fillMaxSize().drawBehind { drawRect(statusStrip, size = androidx.compose.ui.geometry.Size(size.width, statusTop.toPx())) }
                .safeDrawingPadding().imePadding()) {
                ConsumerPriceScreen(session, repository.vault.generation, consumerPrices) { pricesOpen = false }
            }
        }
    }
    val actions = ManageActions(onAddGreenhouse, onOpenGreenhouse, onStartPlanting, onCreate, onSeason, onPeople,
        onBuyers, { resource -> active.singleOrNull()?.let { onMaster(resource, it.id) } ?: run { master = resource } },
        { pricesOpen = true }, recovery?.backups, onAccount ?: { account = true }, onInactive)
    ManageContent(overview, farms, enabled, counts, priceCount, session.name, actions) {
        error?.let { message ->
            Notice(if (overview == null) message else "$message Daftar di bawah dari pembacaan terakhir.", error = overview == null)
            TextButton(onClick = { retry++ }, enabled = !loading, modifier = Modifier.testTag("manage-retry")) { Text("Coba lagi") }
        }
        if (overview == null && loading) com.inofarm.jogja.core.design.FarmSkeleton("Memuat greenhouse dan akun…", tag = "manage-loading") {
            com.inofarm.jogja.core.design.SkeletonBlock(196.dp)
        }
    }
}

@Composable internal fun KelolaCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.farmCardShadow().fillMaxWidth(), shape = FarmShape.Card, color = colors.surface, border = farmCardEdge()) {
        Column(content = content)
    }
}

@Composable internal fun KelolaSectionTitle(title: String) {
    Text(title, Modifier.padding(top = FarmSpace.Medium, start = FarmSpace.Tiny).semantics { heading() }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp), fontWeight = FontWeight.Bold)
}

/** A small heading above a group of rows on a settings page. */
@Composable internal fun KelolaGroupTitle(title: String) {
    Text(title, Modifier.padding(start = FarmSpace.Tiny, top = FarmSpace.Small).semantics { heading() },
        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** One tappable row: a label, an optional value or status chip on the right, and a chevron. */
@Composable internal fun KelolaRow(
    label: String, value: String?, modifier: Modifier = Modifier, enabled: Boolean = true, chip: String? = null,
    danger: Boolean = false, icon: FarmIcon? = null, chevron: Boolean = true, hint: String? = null,
    /** The icon tile's colour: what kind of thing the row opens (mockup Kelola: people teal, prices amber). */
    tone: FarmTone = FarmTone.Neutral,
    /** A 36 px tile at the start of a settings row (mockup Pengaturan greenhouse), in the kind's colour. */
    tile: Pair<FarmIcon, FarmTone>? = null, onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val text = if (danger) colors.error else colors.onSurface
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).farmRowFocus().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = FarmSpace.Large, vertical = FarmSpace.Small),
        horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium), verticalAlignment = Alignment.CenterVertically) {
        icon?.let { FarmIconTile(it, tone = tone) }
        if (icon != null) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold, color = text)
            value?.let { Text(it, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant) }
        } else {
            tile?.let { (glyph, kind) -> FarmIconTile(glyph, tone = kind, size = 36.dp, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)) }
            // A hint explains what the action does to the account, so it sits under the label instead of in the value slot.
            Column(Modifier.weight(1f)) {
                Text(label, style = if (tile != null) MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp) else MaterialTheme.typography.titleSmall,
                    fontWeight = if (tile != null) FontWeight.Bold else FontWeight.SemiBold, color = text)
                hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
            }
            value?.let { Text(it, Modifier.widthIn(max = 160.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        chip?.let { FarmStatusChip(it, tone = FarmTone.Amber) }
        if (chevron && enabled) CompositionLocalProvider(LocalContentColor provides if (danger) colors.error else colors.outline) {
            FarmControlIcon(FarmIcon.ChevronRight, null)
        }
    }
}

/** Title bar of a page inside the Kelola host: back, title with a second line, and an optional status on the right. */
@Composable internal fun KelolaTopBar(title: String, subtitle: String?, onBack: () -> Unit, backLabel: String,
                                     backIcon: FarmIcon = FarmIcon.ChevronRight, trailing: (@Composable () -> Unit)? = null) {
    // On the page tint like the shell bar (mockup inner pages), not a cream band.
    Surface(color = MaterialTheme.colorScheme.background) {
        Row(Modifier.fillMaxWidth().padding(start = FarmSpace.Tiny, end = FarmSpace.Page, top = FarmSpace.Small, bottom = FarmSpace.Small),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Tiny)) {
            IconButton(onClick = onBack, modifier = Modifier.size(FarmSpace.Touch).testTag("kelola-back").semantics { contentDescription = backLabel }) {
                Box(if (backIcon == FarmIcon.ChevronRight) Modifier.graphicsLayer { rotationZ = 180f } else Modifier) { FarmControlIcon(backIcon, null) }
            }
            Column(Modifier.weight(1f)) {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(letterSpacing = (-0.2).sp), fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                subtitle?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            trailing?.invoke()
        }
    }
}

/** A sticky bar at the bottom of a page with its one main action. */
@Composable private fun KelolaBottomBar(content: @Composable RowScope.() -> Unit) {
    // Mockup `.bar`: a soft upward shadow in light; dark keeps the rule, where a shadow does not read.
    val dark = com.inofarm.jogja.core.design.LocalFarmTheme.current.dark
    Surface(if (dark) Modifier else Modifier.farmShadow(androidx.compose.ui.graphics.RectangleShape,
        listOf(com.inofarm.jogja.core.design.FarmShadowLayer((-6).dp, 18.dp, 0.08f)), MaterialTheme.colorScheme.surface), color = MaterialTheme.colorScheme.surface) {
        Column {
            if (dark) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(start = FarmSpace.Page, end = FarmSpace.Page, top = 12.dp, bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium), content = content)
        }
    }
}

@Composable private fun KelolaMainButton(label: String, tag: String, enabled: Boolean, modifier: Modifier, icon: FarmIcon? = null, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, shape = FarmShape.Control, modifier = modifier.heightIn(min = 52.dp).testTag(tag)) {
        icon?.let { FarmControlIcon(it, null); Spacer(Modifier.width(FarmSpace.Small)) }
        Text(label, fontWeight = FontWeight.Bold)
    }
}

@Composable private fun ActiveChip(active: Boolean) =
    FarmStatusChip(if (active) "Aktif" else "Nonaktif", tone = if (active) FarmTone.Good else FarmTone.Amber)

/** The page list with the shared padding; [footer] stays below it. */
@Composable private fun ColumnScope.KelolaPageList(tag: String, content: LazyListScope.() -> Unit) {
    LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag(tag), verticalArrangement = Arrangement.spacedBy(FarmSpace.Small),
        contentPadding = PaddingValues(horizontal = FarmSpace.Page, vertical = FarmSpace.Large), content = content)
}

/**
 * Outlines while a page's data is still missing. On a list page [listOnly] limits them to the list load itself: busy also
 * covers a save, and a save shows only on its button, with the rows left in place.
 */
@Composable private fun Loading(state: AdminState, label: String, listOnly: Boolean = false, rows: Int = 3) {
    if (state.busy && !(listOnly && state.listChecked)) com.inofarm.jogja.core.design.FarmSkeleton(label) {
        com.inofarm.jogja.core.design.SkeletonRows(rows, 64.dp)
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Greenhouse settings
// ---------------------------------------------------------------------------------------------------------------------

@Composable
internal fun ColumnScope.GreenhouseSettingsPage(
    id: String, state: AdminState, vm: AdminViewModel, back: () -> Unit, push: (String) -> Unit, edit: Edit,
    resume: @Composable () -> Unit, onReviewPeriod: ((String) -> Unit)?, onStartPlanting: ((String) -> Unit)?, onCopy: (String) -> Unit,
) {
    val row = state.rows.find { it.optString("id") == id }.takeIf { state.settingsFor == id }
    val settings = state.settings.takeIf { state.settingsFor == id }
    val active = row?.optBoolean("active", true) ?: true
    var copyOpen by rememberSaveable { mutableStateOf(false) }
    val enabled = !state.busy
    KelolaTopBar(row?.optString("name") ?: "Greenhouse", "Pengaturan greenhouse", back, "Kembali",
        trailing = row?.let { { ActiveChip(active) } })
    KelolaPageList("gh-settings") {
        item("resume") { resume() }
        state.message?.let { item("message") { Notice(it) } }
        if (settings == null) {
            item("loading") {
                Loading(state, "Memuat pengaturan…")
                if (!state.busy && state.message != null) TextButton(onClick = { vm.openGreenhouse(id) }, modifier = Modifier.heightIn(min = FarmSpace.Touch)) { Text("Coba lagi") }
            }
            return@KelolaPageList
        }
        val period = settings.period
        item("hero") { PeriodHero(id, period, active, enabled, onReviewPeriod, onStartPlanting, sown = settings.activeGroups > 0, sownAs = settings.sownAs) }
        item("grow-title") { KelolaGroupTitle("Budidaya") }
        item("grow") {
            KelolaCard {
                KelolaRow("Musim dan kelompok tanam", "${settings.openSeasons} musim berjalan", Modifier.testTag("gh-seasons"), enabled, tile = FarmIcon.Leaf to FarmTone.Good) { push(listRoute(AdminResource.SEASON, id)) }
                FarmRowDivider(FarmSpace.Large)
                KelolaRow("Varietas", "${settings.varieties}", Modifier.testTag("gh-varieties"), enabled, tile = FarmIcon.Leaf to FarmTone.Good) { push(listRoute(AdminResource.VARIETY, id)) }
                FarmRowDivider(FarmSpace.Large)
                KelolaRow("Jadwal kegiatan", "${settings.schedules}", Modifier.testTag("gh-schedules"), enabled, tile = FarmIcon.Schedule to FarmTone.Info) { push(listRoute(AdminResource.SCHEDULE, id)) }
                FarmRowDivider(FarmSpace.Large)
                KelolaRow("Target EC, PPM dan pH", if (settings.targets > 0) "${settings.targets}" else null, Modifier.testTag("gh-targets"), enabled, tile = FarmIcon.Droplet to FarmTone.Info,
                    chip = if (settings.targets == 0) "Belum diatur" else null) { push(listRoute(AdminResource.TARGET, id)) }
            }
        }
        // Fase 2: no screen uses expense categories any more, so their row is gone.
        item("supply-title") { KelolaGroupTitle("Bahan dan panen") }
        item("supply") {
            KelolaCard {
                KelolaRow("Bahan", "${settings.materials} aktif", Modifier.testTag("gh-materials"), enabled, tile = FarmIcon.Flask to FarmTone.Neutral) { push(listRoute(AdminResource.MATERIAL, id)) }
                FarmRowDivider(FarmSpace.Large)
                KelolaRow("Satuan", shortNames(settings.units), Modifier.testTag("gh-units"), enabled, tile = FarmIcon.BarChart to FarmTone.Neutral) { push(listRoute(AdminResource.UNIT, id)) }
                FarmRowDivider(FarmSpace.Large)
                KelolaRow("Kualitas panen", shortNames(settings.grades), Modifier.testTag("gh-grades"), enabled, tile = FarmIcon.Basket to FarmTone.Good) { push(listRoute(AdminResource.GRADE, id)) }
            }
        }
        if (state.options["greenhouses"].orEmpty().any { it.optString("id") != id }) item("copy") {
            OutlinedButton(onClick = { copyOpen = true }, enabled = enabled, shape = FarmShape.Control,
                modifier = Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).testTag("admin-copy-masters")) {
                FarmControlIcon(FarmIcon.CheckList, null); Spacer(Modifier.width(FarmSpace.Small)); Text("Salin daftar dari greenhouse lain")
            }
        }
        item("people-title") { KelolaGroupTitle("Orang dan status") }
        item("people") {
            KelolaCard {
                KelolaRow("Pekerja di greenhouse ini", "${settings.workers}", Modifier.testTag("gh-workers"), enabled, tile = FarmIcon.Account to FarmTone.Info) { push(listRoute(AdminResource.ASSIGNMENT, id)) }
                FarmRowDivider(FarmSpace.Large)
                KelolaRow("Ubah nama", null, Modifier.testTag("gh-rename"), enabled && row != null, tile = FarmIcon.Edit to FarmTone.Neutral) { edit(row, setOf("name", "reason"), emptyMap()) }
                FarmRowDivider(FarmSpace.Large)
                if (active) KelolaRow("Nonaktifkan greenhouse", null, Modifier.testTag("admin-toggle-active"), enabled, danger = true) { push("off:$id") }
                else KelolaRow("Aktifkan lagi", "Bisa dipakai mencatat lagi", Modifier.testTag("admin-toggle-active"), enabled && row != null) {
                    edit(row, setOf("active", "reason"), mapOf("active" to "true"))
                }
                // Second step of removing a greenhouse (2 Dec 2026): only once it is off; the server checks it has no records.
                if (!active && row != null) {
                    FarmRowDivider(FarmSpace.Large)
                    KelolaRow("Hapus permanen", null, Modifier.testTag("admin-delete-greenhouse"), enabled, danger = true,
                        hint = "Hanya untuk greenhouse tanpa catatan", tile = FarmIcon.Trash to FarmTone.Error) {
                        vm.askDelete(AdminResource.GREENHOUSE, listOf(row), "Hapus ${row.optString("name")}?",
                            listOf(greenhouseDeleteConsequence(settings.farmSeasons, settings.allMaterials)))
                    }
                }
            }
        }
    }
    CopyMastersFlow(state, copyOpen, { copyOpen = false }, onCopy)
}

@Composable
private fun PeriodHero(id: String, period: JSONObject?, active: Boolean, enabled: Boolean,
                       onReviewPeriod: ((String) -> Unit)?, onStartPlanting: ((String) -> Unit)?, sown: Boolean = false,
                       sownAs: com.inofarm.jogja.feature.farmseason.SownSummary? = null) {
    fun text(key: String) = period?.optString(key)?.takeIf { !period.isNull(key) && it.isNotBlank() }
    val stateName = period?.optString("state")
    FarmHeroCard(motif = false) {
        Text("Tanam saat ini", style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FarmSpace.Tiny)) {
                when {
                    !active || stateName == "inactive" -> Text("Greenhouse nonaktif", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    stateName == "ready" -> {
                        Text(text("variety") ?: text("group_name") ?: "Kelompok tanam", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(listOfNotNull(text("group_name"), text("season_name"), text("sowing_date")?.let { "semai ${com.inofarm.jogja.core.design.FarmFormat.date(it)}" }).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    stateName == "needs_review" -> Text("Perlu ditetapkan", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    // Sown in the open season without a running period: the varieties Beranda shows, not "Belum mulai semai".
                    sownAs != null -> {
                        Text(sownAs.title, Modifier.testTag("gh-sown-varieties"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        sownAs.sowingDate?.let {
                            Text("semai ${com.inofarm.jogja.core.design.FarmFormat.date(it)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    else -> Text("Belum mulai semai", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }
            if (active && stateName in setOf("ready", "needs_review") && onReviewPeriod != null)
                com.inofarm.jogja.feature.managerhome.HeroPill(if (stateName == "ready") "Ganti" else "Tetapkan", { if (enabled) onReviewPeriod(id) },
                    Modifier.testTag("admin-setup-period"))
            // Sown in the open season without a running period: Mulai semai would start a second group (2 Dec 2026).
            else if (active && stateName == "no_active_period" && !sown && onStartPlanting != null)
                Button(onClick = { onStartPlanting(id) }, enabled = enabled, shape = FarmShape.Control,
                    modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("gh-start-planting")) { Text("Mulai semai") }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// One master list
// ---------------------------------------------------------------------------------------------------------------------

@Composable
internal fun ColumnScope.MasterListPage(
    resource: AdminResource, greenhouse: String?, greenhouseName: String, state: AdminState, vm: AdminViewModel, back: () -> Unit,
    resume: @Composable () -> Unit, onSwitch: (AdminResource) -> Unit, onAdd: () -> Unit, onOpen: (JSONObject) -> Unit, onCopy: (String) -> Unit,
) {
    val loaded = state.resource == resource && state.greenhouse == greenhouse
    if (resource in setOf(AdminResource.VARIETY, AdminResource.UNIT, AdminResource.GRADE)) {
        BotanicalMasterList(resource, greenhouseName,
            if (loaded) state else AdminState(resource, greenhouse, busy = true), back, resume, onAdd, onOpen,
            more = { vm.reload(state.cursor != null && state.listChecked) })
        return
    }
    val rows = if (loaded) state.rows else emptyList()
    var filter by rememberSaveable(resource, greenhouse) { mutableStateOf("on") }
    var search by rememberSaveable(resource, greenhouse) { mutableStateOf("") }
    var copyOpen by rememberSaveable { mutableStateOf(false) }
    // Materials pile up (spray lists): pick several and delete them at once; used ones are skipped by the server.
    val canPick = resource == AdminResource.MATERIAL
    var picking by rememberSaveable(resource, greenhouse) { mutableStateOf(false) }
    var picked by rememberSaveable(resource, greenhouse) { mutableStateOf(listOf<String>()) }
    LaunchedEffect(rows) { picked = picked.filter { id -> rows.any { it.optString("id") == id } } }
    if (canPick) {
        val cancel = { picking = false; picked = emptyList<String>() }
        androidx.activity.compose.BackHandler(picking && state.deleting == null) { if (!state.busy) cancel() }
        BotanicalMasterList(resource, greenhouseName,
            if (loaded) state else AdminState(resource, greenhouse, busy = true), if (picking) cancel else back, resume, onAdd, onOpen,
            more = { vm.reload(state.cursor != null && state.listChecked) },
            controls = { MaterialControls(!state.busy, rows.isNotEmpty(),
                state.options["greenhouses"].orEmpty().any { it.optString("id") != greenhouse },
                { copyOpen = true }, { picking = true }) },
            picked = picked.takeIf { picking },
            toggle = { id -> picked = if (id in picked) picked - id else picked + id },
            delete = { vm.askDelete(resource, rows.filter { it.optString("id") in picked }, "Hapus ${picked.size} bahan?",
                listOf(rows.filter { it.optString("id") in picked }.joinToString(", ") { it.optString("name") } +
                    ". Hanya bahan yang belum dipakai di catatan yang akan dihapus permanen.")) })
        if (copyOpen) MaterialCopySheet(state.options["greenhouses"].orEmpty().filter { it.optString("id") != greenhouse },
            { copyOpen = false }, vm::previewMaterialCopy) { source ->
                copyOpen = false
                onCopy(source)
            }
        return
    }
    val title = masterListTitle(resource)
    val (onLabel, offLabel) = masterFilterLabels(resource)
    val on = rows.count { masterRowOn(resource, it) }
    val visible = remember(rows, filter, search) {
        rows.filter { masterRowOn(resource, it) == (filter == "on") }
            .filter { search.isBlank() || masterRowTitle(resource, it).contains(search.trim(), true) || (masterRowDetail(resource, it)?.contains(search.trim(), true) == true) }
    }
    // Mockup DataMaster: "Tambah" is a brand round button in the top bar, not a bottom bar.
    val canAdd = !state.busy && (resource == AdminResource.GREENHOUSE || greenhouse != null)
    KelolaTopBar(if (resource == AdminResource.GROUP) "Musim dan kelompok tanam" else if (resource == AdminResource.SEASON) "Musim dan kelompok tanam" else title,
        listOf(greenhouseName, masterListPurpose(resource)).filter { it.isNotBlank() }.joinToString(" · "), back, "Kembali", trailing = {
            Surface(onAdd, Modifier.size(FarmSpace.Touch).testTag("admin-new"), enabled = canAdd, shape = CircleShape,
                color = if (canAdd) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (canAdd) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant) {
                Box(contentAlignment = Alignment.Center) { FarmControlIcon(FarmIcon.Add, masterAddLabel(resource)) }
            }
        })
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxWidth().padding(horizontal = FarmSpace.Page).padding(top = FarmSpace.Tiny),
            verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
            if (resource == AdminResource.SEASON || resource == AdminResource.GROUP)
                FarmSegmentedTabs(listOf(AdminResource.SEASON.name to "Musim", AdminResource.GROUP.name to "Kelompok tanam"), resource.name,
                    { onSwitch(AdminResource.valueOf(it)) }, tagPrefix = "admin-list-", equalWidth = true, lifted = true)
            if (rows.size > 6) FinanceField("Cari ${title.lowercase()}", search, { search = it }, "admin-search",
                leadingIcon = null)
            if (rows.isNotEmpty()) FarmSegmentedTabs(listOf("on" to "$onLabel · $on", "off" to "$offLabel · ${rows.size - on}"), filter,
                { filter = it }, tagPrefix = "admin-filter-", separate = true)
        }
    }
    KelolaPageList("admin-list") {
        item("resume") { resume() }
        state.message?.let { item("message") { Notice(it) } }
        item("loading") { Loading(state, "Memuat…", listOnly = true, rows = 4) }
        if (resource != AdminResource.GREENHOUSE && greenhouse == null) item("no-gh") { Text("Pilih greenhouse untuk melihat dan menambah data.") }
        if (loaded && state.listChecked && rows.isEmpty()) item("empty") {
            Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                Text("Belum ada ${title.lowercase()}.", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(if (resource in MasterResources) "Tambah satu per satu dengan tombol di bawah, atau salin daftar dari greenhouse lain."
                    else "Tambah dengan tombol di bawah.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (resource in MasterResources && state.options["greenhouses"].orEmpty().any { it.optString("id") != greenhouse })
                    OutlinedButton(onClick = { copyOpen = true }, enabled = !state.busy, shape = FarmShape.Control,
                        modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("admin-copy-masters")) { Text("Salin dari greenhouse lain") }
            }
        }
        if (rows.isNotEmpty() && visible.isEmpty()) item("no-match") {
            Text(if (search.isNotBlank()) "Tidak ada yang cocok dengan \"${search.trim()}\"." else "Tidak ada ${title.lowercase()} yang ${(if (filter == "on") onLabel else offLabel).lowercase()}.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (visible.isNotEmpty()) item("rows") {
            KelolaCard {
                visible.forEachIndexed { index, row ->
                    if (index > 0) FarmRowDivider(FarmSpace.Large)
                    val id = row.optString("id")
                    KelolaRow(masterRowTitle(resource, row), masterRowDetail(resource, row), Modifier.testTag("admin-row-$id"), !state.busy,
                        tile = resourceTile(resource, row)) { onOpen(row) }
                }
            }
        }
        if (state.cursor != null && loaded) item("more") {
            TextButton(onClick = { vm.reload(true) }, enabled = !state.busy, modifier = Modifier.heightIn(min = FarmSpace.Touch)) { Text("Muat berikutnya") }
        }
        if (rows.isNotEmpty() && resource in MasterResources && state.options["greenhouses"].orEmpty().any { it.optString("id") != greenhouse }) item("copy") {
            FilledTonalButton(onClick = { copyOpen = true }, enabled = !state.busy, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface),
                modifier = Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).testTag("admin-copy-masters-list")) {
                FarmControlIcon(FarmIcon.CheckList, null); Spacer(Modifier.width(FarmSpace.Small)); Text("Salin daftar dari greenhouse lain", fontWeight = FontWeight.SemiBold)
            }
        }
    }
    CopyMastersFlow(state, copyOpen, { copyOpen = false }, onCopy)
}

// ---------------------------------------------------------------------------------------------------------------------
// People and one account
// ---------------------------------------------------------------------------------------------------------------------

/** The accounts (076); every row opens its own page. */
@Composable
internal fun PeoplePage(session: FinanceSession, state: AdminState, back: () -> Unit, push: (String) -> Unit, add: () -> Unit, retry: () -> Unit, resume: @Composable () -> Unit) {
    val rows = if (state.resource == AdminResource.USER && state.listChecked) state.rows.map { AccountView.of(it, session.scope.accountId) }
        .sortedWith(compareBy({ !it.self }, { !it.active }, { !it.manager }, { it.name.lowercase() })) else null
    AccountListPage(rows, state.message, state.busy, state.greenhouse != null, back, { push("account:$it") }, add, retry, resume)
}

/** One account (077, 078, 080). A password just set is kept in memory only and leaves with this page. */
@Composable
internal fun AccountPage(session: FinanceSession, id: String, state: AdminState, vm: AdminViewModel, back: () -> Unit, edit: (JSONObject) -> Unit, onAccepted: () -> Unit) {
    val row = state.rows.find { it.optString("id") == id }.takeIf { state.resource == AdminResource.USER }
    val view = row?.let { AccountView.of(it, session.scope.accountId) }
    var temporary by remember(id) { mutableStateOf<String?>(null) }
    var ask by remember { mutableStateOf("") }
    AccountDetailPage(view, temporary, state.message, state.busy, back, { if (row != null) edit(row) }, { ask = "reset" }) {
        // The server already says whether an account ever acted, so a used one is not offered for deletion first.
        if (row != null) { if (row.optBoolean("deletable", false)) vm.askDelete(AdminResource.USER, listOf(row), "Hapus akun ${row.optString("name")}?", listOf("Akun ini belum pernah mencatat apa pun. Akun dihapus permanen dan tidak bisa dibatalkan.")) else ask = "used" }
    }
    if (view == null || row == null) return
    if (ask == "reset") BotanicalDialog("Reset password ${view.name}?", "Password lama langsung tidak berlaku dan akun keluar dari semua perangkat. Anda akan melihat password sementara sekali.", "Reset password", "Kembali", {
        ask = ""
        val fresh = AccountRules.temporary()
        vm.resetPassword(row, fresh, onAccepted) { temporary = fresh }
    }, { ask = "" }, "account-reset-dialog", "account-reset-confirm", icon = com.inofarm.jogja.core.design.BotanicalIcon.Lock, danger = false)
    if (ask == "used") AccountUsedDialog(view, { ask = ""; vm.setActive(row, false, onAccepted) }) { ask = "" }
}

/** Hapus akun refused (080): the records stay under this name, so the account can only be turned off. */
@Composable
internal fun AccountUsedDialog(view: AccountView, deactivate: () -> Unit, close: () -> Unit) = BotanicalDialog("${view.name} tidak bisa dihapus", accountUsedText(view), if (view.active) "Nonaktifkan" else "Mengerti", "Kembali",
    if (view.active) deactivate else close, close, "account-used", "danger-deactivate", bg = botanical.terra, ink = botanical.onTerra, danger = false)

internal fun accountUsedText(view: AccountView) = "${view.name} sudah tercatat di riwayat kebun, jadi akunnya tidak bisa dihapus permanen. " +
    if (view.active) "Nonaktifkan supaya akun ini tidak bisa masuk lagi. Catatannya tetap utuh." else "Akun ini sudah nonaktif dan tidak bisa masuk."

/** Buat akun and Ubah akun, full screen: the fields, then Ringkasan; a refusal reopens the fields. */
@Composable
internal fun AccountEditor(session: FinanceSession, state: AdminState, vm: AdminViewModel, onAccepted: () -> Unit) {
    val form = state.form ?: return
    val stored = state.rows.find { it.optString("id") == form.id }?.let { AccountView.of(it, session.scope.accountId) }.takeIf { form.version != null }
    var password by remember(form.id) { mutableStateOf("") }
    var summary by rememberSaveable(form.id) { mutableStateOf(false) }
    var attempted by rememberSaveable(form.id) { mutableStateOf(false) }
    LaunchedEffect(state.message) { if (state.message != null) summary = false }
    val problems = AccountRules.errors(form, password, stored?.name)
    // Digits in a name show at once; the other problems wait for Simpan.
    val shown = if (state.pending) emptyMap() else if (attempted) problems else problems.filter { it.key == "name" && form.values["name"].orEmpty().any(Char::isDigit) }
    val step = if (summary && !state.pending && !state.rejected && state.server == null) 2 else 1
    AccountForm(form, stored, step, password, state.pending, state.busy, shown, state.message ?: "Belum terkirim. Kirim ulang dengan isi yang sama, atau Batal untuk membatalkan.".takeIf { state.pending && !state.busy }, !state.rejected, vm::edit, { password = it },
        { if (step == 2) summary = false else vm.requestCancel() }, {
            if (state.pending || step == 2) vm.submit(password, onAccepted) else { attempted = true; if (problems.isEmpty()) { if (!state.dirty && stored != null) vm.discard() else summary = true } }
        }, if (state.server == null && !state.rejected) null else ({ AdminConflict(state, vm) }))
}

/** Ubah greenhouse (081): the name, then Ringkasan. */
@Composable
internal fun HouseRenameEditor(state: AdminState, vm: AdminViewModel, onAccepted: () -> Unit) {
    val form = state.form ?: return
    val stored = state.options["greenhouses"].orEmpty().find { it.optString("id") == form.id }?.optString("name").orEmpty()
    var summary by rememberSaveable(form.id) { mutableStateOf(false) }
    var attempted by rememberSaveable(form.id) { mutableStateOf(false) }
    LaunchedEffect(state.message) { if (state.message != null) summary = false }
    val name = form.values["name"].orEmpty()
    val error = if (name.isBlank()) "Isi nama greenhouse." else if (state.options["greenhouses"].orEmpty().any { it.optString("id") != form.id && sameHouse(it.optString("name"), name) }) "Nama ini sudah dipakai greenhouse lain." else null
    val scope = stored.ifBlank { "Greenhouse" } to "Ubah nama"
    Column(Modifier.fillMaxSize()) {
        if (summary && !state.pending && !state.rejected && state.server == null)
            BotanicalHouseReview("Ubah greenhouse", scope, listOf(com.inofarm.jogja.core.design.KvRow("Nama lama", stored), com.inofarm.jogja.core.design.KvRow("Nama baru", name.trim())), state.busy, state.message, { summary = false }) { vm.submit("", onAccepted) }
        else BotanicalHouseForm("Ubah greenhouse", scope, name, error.takeIf { attempted }, state.message ?: "Belum terkirim. Tekan Simpan untuk mengirim ulang.".takeIf { state.pending }, state.busy, null, null, vm::requestCancel,
            { attempted = true; if (state.pending) vm.submit("", onAccepted) else if (error == null) { if (name.trim() == stored.trim()) vm.discard() else summary = true } }, { vm.edit("name", it) }, {}, conflict = if (state.server == null && !state.rejected) null else ({ AdminConflict(state, vm) }))
    }
}

/** Nonaktifkan GH (082, 083), read from the server's period and this phone's queue. */
@Composable
internal fun DeactivatePage(id: String, state: AdminState, vm: AdminViewModel, back: () -> Unit, unsentFor: (String) -> Int, onAccepted: () -> Unit) {
    val row = state.rows.find { it.optString("id") == id }.takeIf { state.settingsFor == id }
    val name = row?.optString("name") ?: "greenhouse"
    val unsent = unsentFor(id)
    val period = state.settings?.period.takeIf { state.settingsFor == id }
    // The greenhouse list does not carry running_group_id, so the manager-home period decides. The server refuses to
    // deactivate while any group is designated; needs_review may hide a stale designation, so it blocks as well.
    val running = period?.optString("state") in setOf("ready", "needs_review")
    val season = state.settings?.farmSeason.takeIf { state.settingsFor == id }
    var asking by remember { mutableStateOf(false) }
    // The view model says when the server accepted this turn-off. Watching the row and the message here instead lost the
    // race between the reload and the success message (4 Dec 2026).
    LaunchedEffect(state.deactivated) { if (state.deactivated == id) { vm.consumeDeactivated(); back() } }
    val checks = if (row == null || period == null) null else turnOffChecks(season, running, unsent)
    TurnOffPage(name, checks, if (checks == null) null else turnOffBlocked(name, season, running, unsent), if (running) null else deactivationMoneyNote(name, season), state.message, state.busy, back, { asking = true }, { vm.openGreenhouse(id) },
        if (checks != null && running) ({ vm.clearPeriod(onAccepted) }) else null)
    if (asking && row != null) BotanicalDialog("Nonaktifkan $name?", "GH hilang dari Beranda dan Catat. Catatan lama tetap ada, dan bisa diaktifkan lagi dari Kelola.", "Nonaktifkan", "Kembali",
        { asking = false; vm.setActive(row, false, onAccepted, leave = true) }, { asking = false }, "deactivate-dialog", "admin-toggle-confirm", bg = botanical.terra, ink = botanical.onTerra)
}

internal fun turnOffChecks(season: String?, running: Boolean, unsent: Int): List<OffCheck> {
    val glyph = com.inofarm.jogja.core.design.BotanicalIcon.Check
    return listOf(if (season != null) OffCheck("Masih ikut $season", if (running) "Masih ada tanaman yang dirawat." else "Sudah masuk musim, tetapi tidak ada tanam saat ini.", com.inofarm.jogja.core.design.BotanicalIcon.Musim, false, bad = running)
        else if (running) OffCheck("Masih ada tanam saat ini", "Masih ada tanaman yang dirawat.", com.inofarm.jogja.core.design.BotanicalIcon.Musim, false, bad = true) else OffCheck("Tidak ikut musim berjalan", "Aman dinonaktifkan.", glyph, true),
        if (unsent > 0) OffCheck("$unsent catatan belum terkirim", "Kirim dulu supaya tidak tertahan.", com.inofarm.jogja.core.design.BotanicalIcon.Send, false) else OffCheck("Semua catatan terkirim", "Tidak ada yang tertahan.", glyph, true))
}

internal fun turnOffBlocked(name: String, season: String?, running: Boolean, unsent: Int): String? = when {
    running && season != null -> "$name masih ikut musim yang berjalan. Tutup musim dulu, atau tunggu sampai panen selesai."
    running -> "$name masih punya tanam saat ini. Kosongkan dulu supaya bisa dinonaktifkan."
    unsent > 0 -> "Masih ada catatan $name di HP ini. Kirim dulu dari Belum terkirim."
    else -> null
}

/** Every permanent delete of the admin pages: the question, then the server's refusal with Nonaktifkan in its place. */
@Composable
internal fun AdminDeleteDialog(state: AdminState, vm: AdminViewModel, onAccepted: () -> Unit, onDeleted: (AdminResource) -> Unit) {
    val ask = state.deleting ?: return
    val single = ask.rows.singleOrNull()
    val name = single?.let { masterRowTitle(ask.resource, it) } ?: "Data ini"
    val confirm = { vm.confirmDelete(onAccepted) { onDeleted(ask.resource) } }
    if (ask.resource == AdminResource.GREENHOUSE) {
        var typed by remember(ask.title) { mutableStateOf("") }
        com.inofarm.jogja.core.design.BotanicalSheet(state.busy, vm::dismissDelete) {
            DeleteHouseBody(name, typed, ask.outcome?.let { "${inUseLine(name, it)}. ${it.advice()}" }, ask.failure, ask.consequences.joinToString(" "), state.busy, { typed = it }, vm::dismissDelete, confirm)
        }
        return
    }
    val refused = ask.outcome
    if (refused != null) {
        val off = single != null && single.optBoolean("active", true)
        BotanicalDialog("Masih dipakai", "${inUseLine(name, refused)}, jadi tidak bisa dihapus permanen." + if (off) " Nonaktifkan supaya tidak muncul di pilihan baru." else "", if (off) "Nonaktifkan" else "Mengerti", "Kembali",
            if (off) ({ vm.deactivateInstead(onAccepted) }) else vm::dismissDelete, vm::dismissDelete, "danger-in-use", "danger-deactivate", bg = botanical.terra, ink = botanical.onTerra, danger = false, busy = state.busy)
    } else BotanicalDialog(ask.title, ask.consequences.joinToString(" ").ifBlank { "Data dihapus permanen dan tidak bisa dibatalkan. Yang sudah dipakai di catatan tidak akan terhapus." }, "Hapus", "Kembali", confirm, vm::dismissDelete,
        "danger-dialog", "danger-confirm", bg = botanical.terra, ink = botanical.onTerra, busy = state.busy, content = ask.failure?.let { text -> { BotanicalBanner(text, BannerTone.Bad) } })
}

/** The tile of a master row (mockup DataMaster): nutrition sage, spray teal, the rest by what the list holds. */
internal fun resourceTile(resource: AdminResource, row: JSONObject? = null): Pair<FarmIcon, FarmTone> = when (resource) {
    AdminResource.MATERIAL -> if (row?.optString("purpose") == "spray") FarmIcon.Spray to FarmTone.Info else FarmIcon.Flask to FarmTone.Good
    AdminResource.VARIETY, AdminResource.SEASON, AdminResource.GROUP -> FarmIcon.Leaf to FarmTone.Good
    AdminResource.SCHEDULE -> FarmIcon.Schedule to FarmTone.Info
    AdminResource.TARGET -> FarmIcon.Droplet to FarmTone.Info
    AdminResource.UNIT -> FarmIcon.BarChart to FarmTone.Neutral
    AdminResource.GRADE -> FarmIcon.Basket to FarmTone.Good
    AdminResource.CATEGORY -> FarmIcon.Wallet to FarmTone.Neutral
    AdminResource.ASSIGNMENT, AdminResource.USER -> FarmIcon.Account to FarmTone.Info
    AdminResource.GREENHOUSE -> FarmIcon.Greenhouse to FarmTone.Good
    else -> FarmIcon.CheckList to FarmTone.Neutral
}

// ---------------------------------------------------------------------------------------------------------------------
// The sheet that edits one row
// ---------------------------------------------------------------------------------------------------------------------

private fun switchText(resource: AdminResource): Pair<String, String> = when (resource) {
    AdminResource.GREENHOUSE -> "Greenhouse aktif" to "Greenhouse nonaktif tidak menerima catatan baru. Riwayatnya tetap ada."
    AdminResource.USER -> "Akun aktif" to "Akun nonaktif tidak bisa masuk. Catatan yang sudah dibuat tetap ada."
    AdminResource.ASSIGNMENT -> "Masih bertugas" to "Matikan bila pekerja tidak lagi bekerja di greenhouse ini."
    else -> "Tampil di form" to "Matikan bila tidak dipakai lagi. Riwayat yang memakainya tetap ada."
}

/**
 * Edits one record in a bottom sheet, in the two manager steps: the fields with Batal / Simpan, then the summary with
 * Ubah / Simpan, which sends. [keys] limits the fields shown (null: every field the form has); [summaryFirst] opens a
 * change that was already made (a new role, active off) on its summary.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdminSheetEditor(state: AdminState, vm: AdminViewModel, onAccepted: () -> Unit, keys: Set<String>?, summaryFirst: Boolean, greenhouseName: String,
    /** Buka kembali of a farm season shared by several greenhouses: opens its page and returns true, else false for the old path. */
    reopenOnSeasonPage: ((String) -> Boolean)? = null) {
    val form = state.form ?: return
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { it != SheetValue.Hidden })
    var password by remember(form.id, state.pending) { mutableStateOf("") }
    var passwordConfirmation by remember(form.id, state.pending) { mutableStateOf("") }
    val passwordStep = keys?.contains("password") == true
    var summary by rememberSaveable(form.id) { mutableStateOf(summaryFirst) }
    LaunchedEffect(state.message) { if (state.message != null) summary = false }
    val showSummary = summary && !state.pending && !state.rejected && state.server == null
    val fields = form.fields.filter { it.key != "active" && (it.key != "greenhouse_id" || form.resource == AdminResource.USER && form.version == null) &&
        (keys == null || it.key in keys) && !(form.resource == AdminResource.USER && it.key == "greenhouse_id") }
    val hasSwitch = form.fields.any { it.key == "active" } && (keys == null || "active" in keys)
    val passwordOk = !passwordStep || state.pending || password.length >= 12 && password == passwordConfirmation
    val confirmation = adminConfirmation(form, state, password)
    val noun = masterEditorNoun(form.resource)
    val action = when { form.version == null -> "Tambah"; form.action == "close" -> "Tutup"; form.action == "reopen" -> "Buka kembali"; else -> "Ubah" }
    val context = listOf(greenhouseName.takeIf { form.resource != AdminResource.USER && form.resource != AdminResource.GREENHOUSE }.orEmpty(),
        form.values["name"].orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
    if (form.resource == AdminResource.SCHEDULE) {
        val groups = state.options["planting-groups"].orEmpty().filter { it.optBoolean("active", true) }.map { it.getString("id") to it.optString("name") }
        LaunchedEffect(form.id, groups) { if (form.version == null && form.values["planting_group_id"].isNullOrBlank() && groups.size == 1) vm.edit("planting_group_id", groups.single().first) }
        var attempted by rememberSaveable(form.id) { mutableStateOf(false) }
        val values = if (form.version != null) form.values + ("planting_group_id" to (state.rows.find { it.optString("id") == form.id }?.optString("planting_group_id") ?: "-")) else form.values
        val problems = scheduleErrors(values)
        val stored = state.rows.find { it.optString("id") == form.id }
        com.inofarm.jogja.core.design.BotanicalSheet(state.busy, vm::requestCancel) {
            ScheduleBody(form.version != null, values, groups, showSummary, state.pending, state.busy, if (attempted) problems else emptyMap(), state.message ?: "Belum ada tanaman berjalan di GH ini. Mulai semai dulu.".takeIf { form.version == null && !state.optionsLoading && groups.isEmpty() },
                !state.rejected, vm::edit, vm::requestCancel, { attempted = true; if (state.pending) vm.submit("", onAccepted) else if (problems.isEmpty()) { if (!state.dirty) vm.discard() else summary = true } }, { summary = false }, { vm.submit("", onAccepted) },
                { if (stored != null) vm.askDelete(AdminResource.SCHEDULE, listOf(stored), "Hapus jadwal ini?", listOf("Jadwal hilang dari Beranda pekerja. Catatan yang sudah dibuat tidak berubah.")) },
                if (state.server == null && !state.rejected) null else ({ AdminConflict(state, vm) }))
        }
        return
    }
    if (showSummary) {
        com.inofarm.jogja.core.design.BotanicalSheet(state.busy, vm::requestCancel) {
            com.inofarm.jogja.core.design.BotanicalSheetBody("Ringkasan $noun", "admin-sheet", "admin-close", !state.busy, vm::requestCancel) {
                state.message?.let { BotanicalBanner(it, BannerTone.Bad) }
                com.inofarm.jogja.core.design.BotanicalKv(fields.filter { it.key != "reason" || form.values["reason"].orEmpty().isNotBlank() }.map { com.inofarm.jogja.core.design.KvRow(it.label, adminDisplay(it, form, state)) } +
                    (if (hasSwitch) listOf(com.inofarm.jogja.core.design.KvRow("Status", if (form.values["active"] == "true") "Aktif" else "Nonaktif")) else emptyList()))
                confirmation?.let { com.inofarm.jogja.core.design.BotanicalHint(it.second) }
                com.inofarm.jogja.feature.financehome.ButtonPair({ com.inofarm.jogja.core.design.BotanicalButton("Ubah", "admin-summary-back", !state.busy, it, outline = true, compact = true) { summary = false } },
                    { com.inofarm.jogja.core.design.BotanicalButton(if (state.busy) "Menyimpan…" else confirmation?.third ?: "Simpan", "admin-save", !state.busy, it, com.inofarm.jogja.core.design.BotanicalIcon.Check, compact = true) { vm.submit(password, onAccepted) } })
            }
        }
        return
    }
    val botanicalEditor = form.resource in setOf(AdminResource.MATERIAL, AdminResource.VARIETY, AdminResource.UNIT, AdminResource.GRADE) && keys == null
    if (botanicalEditor) {
        val stored = state.rows.firstOrNull { it.optString("id") == form.id }
        com.inofarm.jogja.core.design.BotanicalSheet(state.busy, vm::requestCancel) {
            BotanicalMasterEditor(form.resource, form, stored, state.busy, state.pending, state.rejected,
                messages = {
                    state.message?.let { Notice(it) }
                    if (state.pending) Notice("Belum terkirim. Kirim ulang dengan isi yang sama, atau tutup untuk membatalkan.")
                    AdminConflict(state, vm)
                }, change = vm::edit, close = vm::requestCancel,
                review = { if (state.pending) vm.submit(password, onAccepted) else summary = true },
                delete = { if (stored != null) vm.askDelete(form.resource, listOf(stored), "Hapus ${masterRowTitle(form.resource, stored)}?", emptyList()) })
        }
        return
    }
    ModalBottomSheet(onDismissRequest = vm::requestCancel, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surface,
        shape = FarmShape.Sheet, contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal) }) {
        CompositionLocalProvider(LocalCanopyForm provides true) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = FarmSpace.Page).padding(bottom = FarmSpace.Large).testTag("admin-sheet"),
            verticalArrangement = Arrangement.spacedBy(18.dp)) {
            // Mockup UbahBahan: the kind's tile, the title 20/700 over the context, a soft round close.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val (tileIcon, tileTone) = resourceTile(form.resource, JSONObject().put("purpose", form.values["purpose"].orEmpty()))
                FarmIconTile(tileIcon, tone = tileTone, size = 36.dp, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("$action $noun", Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp), fontWeight = FontWeight.Bold)
                    if (context.isNotBlank()) Text(context, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(vm::requestCancel, Modifier.size(44.dp).testTag("admin-close"), enabled = !state.busy, shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant) { Box(contentAlignment = Alignment.Center) { FarmControlIcon(FarmIcon.Close, "Batal") } }
            }
            if (!state.pending) FarmEntrySteps(1)
            run {
                state.message?.let { Notice(it) }
                if (state.pending) Notice("Belum terkirim. Kirim ulang dengan isi yang sama, atau Batal untuk membatalkan.")
                fields.forEach { AdminFieldInput(it, state, vm) }
                if (hasSwitch) ActiveSwitch(form.resource, form.values["active"] == "true", !state.busy && !state.pending) { vm.edit("active", it.toString()) }
                val stored = state.rows.find { it.optString("id") == form.id }
                if (form.version != null && form.action == "update" && form.resource in DeletableResources && stored != null && !state.pending && keys == null)
                    TextButton(onClick = { vm.askDelete(form.resource, listOf(stored), "Hapus ${masterRowTitle(form.resource, stored)}?",
                        if (form.resource == AdminResource.GROUP) listOf("Jadwal dan target kelompok ini ikut terhapus.") else emptyList()) },
                        enabled = !state.busy, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).testTag("admin-delete")) {
                        FarmControlIcon(FarmIcon.Trash, null); Spacer(Modifier.width(FarmSpace.Small)); Text("Hapus $noun", fontWeight = FontWeight.SemiBold)
                    }
                if (passwordStep) {
                    Text("Akun ini akan keluar dari semua perangkat dan perlu masuk dengan password baru.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    AdminPasswordFields(state, password, { password = it }, passwordConfirmation, { passwordConfirmation = it }, required = true)
                }
                if (form.resource == AdminResource.SEASON && form.version != null && form.action == "update" && !state.pending) {
                    val original = state.rows.find { it.optString("id") == form.id }
                    val farmSeason = original?.optString("farm_season_id")?.takeIf { original.has("farm_season_id") && !original.isNull("farm_season_id") && it.isNotBlank() }
                    if (original != null) TextButton(onClick = {
                        val closed = original.optString("status") == "closed"
                        // The server refuses the old reopen for a season shared by several greenhouses; its page has Buka kembali.
                        if (!(closed && farmSeason != null && reopenOnSeasonPage?.invoke(farmSeason) == true)) {
                            vm.discard(); vm.open(original, if (closed) "reopen" else "close")
                        }
                    },
                        enabled = !state.busy, modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("admin-season-status")) {
                        Text(if (original.optString("status") == "closed") "Buka kembali musim ini" else "Tutup musim ini")
                    }
                }
                AdminConflict(state, vm)
                Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                    OutlinedButton(onClick = vm::requestCancel, enabled = !state.busy, shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("admin-cancel")) { Text("Batal", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface) }
                    Button(onClick = { if (state.pending) vm.submit(password, onAccepted) else summary = true },
                        enabled = !state.busy && !state.rejected && passwordOk, shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1.4f).heightIn(min = 52.dp).testTag("admin-submit")) {
                        com.inofarm.jogja.core.design.FarmButtonLabel(if (state.pending) "Kirim ulang" else "Simpan", state.busy, "Mengirim…")
                    }
                }
                if (passwordStep && !passwordOk && password.isNotEmpty()) Text("Isi password minimal 12 karakter dan ulangi dengan isian yang sama.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        }
    }
}

@Composable private fun ActiveSwitch(resource: AdminResource, on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val (label, note) = switchText(resource)
    // Mockup `.note.neu` with a switch: bold label, muted note.
    Row(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
        .toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange).padding(horizontal = 14.dp, vertical = 12.dp).testTag("admin-active"),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), fontWeight = FontWeight.Bold)
            Text(note, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(on, onCheckedChange = null, enabled = enabled)
    }
}
