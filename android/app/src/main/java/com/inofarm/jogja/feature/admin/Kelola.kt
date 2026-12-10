package com.inofarm.jogja.feature.admin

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
import com.inofarm.jogja.core.design.ThemeMode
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
    var showInactive by rememberSaveable { mutableStateOf(false) }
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
    LazyColumn(Modifier.fillMaxSize().testTag("manage-list"), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium),
        contentPadding = PaddingValues(top = FarmSpace.Medium, bottom = FarmSpace.Large + LocalFarmListBottomInset.current)) {
        val data = overview
        item("gh-head") {
            Row(Modifier.fillMaxWidth().padding(top = FarmSpace.Small), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Greenhouse", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp), fontWeight = FontWeight.Bold)
                    data?.let { d ->
                        val active = d.greenhouses.count { it.active }
                        val off = d.greenhouses.size - active
                        Text(if (off > 0) "$active aktif · $off nonaktif" else "$active aktif", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
                    }
                }
                // Mockup Kelola: a filled brand "Tambah".
                Button(onClick = onAddGreenhouse, enabled = enabled, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("manage-add-greenhouse")) {
                    FarmControlIcon(FarmIcon.Add, null); Spacer(Modifier.width(6.dp)); Text("Tambah")
                }
            }
        }
        error?.let { message -> item("error") {
            Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                Notice(if (data == null) message else "$message Daftar di bawah dari pembacaan terakhir.", error = data == null)
                TextButton(onClick = { retry++ }, enabled = !loading, modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("manage-retry")) { Text("Coba lagi") }
            }
        } }
        if (data == null && loading) item("loading") {
            com.inofarm.jogja.core.design.FarmSkeleton("Memuat greenhouse dan akun…", tag = "manage-loading") {
                com.inofarm.jogja.core.design.SkeletonBlock(196.dp); com.inofarm.jogja.core.design.SkeletonBlock(132.dp)
            }
        }
        if (data != null) {
            val active = data.greenhouses.filter { it.active }
            val inactive = data.greenhouses.filterNot { it.active }
            item("gh-list") {
                KelolaCard {
                    if (active.isEmpty()) Text("Belum ada greenhouse aktif. Tambah greenhouse untuk mulai mencatat.",
                        Modifier.padding(FarmSpace.Large), style = MaterialTheme.typography.bodyMedium)
                    active.forEachIndexed { index, gh ->
                        if (index > 0) FarmRowDivider(FarmSpace.Large)
                        KelolaGreenhouseRow(gh, enabled, { onOpenGreenhouse(gh.id) }, { onStartPlanting(gh.id) })
                    }
                    if (inactive.isNotEmpty()) {
                        if (active.isNotEmpty()) FarmRowDivider(0.dp)
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).farmRowFocus().clickable(role = Role.Button) { showInactive = !showInactive }
                            .semantics { stateDescription = if (showInactive) "Terbuka" else "Tertutup" }
                            .padding(horizontal = FarmSpace.Large).testTag("manage-inactive-toggle"), verticalAlignment = Alignment.CenterVertically) {
                            Text("${inactive.size} greenhouse nonaktif", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium, color = colors.onSurfaceVariant)
                            Box(Modifier.graphicsLayer { rotationZ = if (showInactive) 180f else 0f }) { FarmControlIcon(FarmIcon.ChevronDown, null) }
                        }
                        if (showInactive) inactive.forEach { gh ->
                            FarmRowDivider(FarmSpace.Large)
                            KelolaGreenhouseRow(gh, enabled, { onOpenGreenhouse(gh.id) }, {})
                        }
                    }
                }
            }
        }
        item("people-head") { KelolaSectionTitle("Orang") }
        item("people") {
            KelolaCard {
                KelolaRow("Pekerja dan akun", data?.let { "${it.managers} pengelola · ${it.workers} pekerja" + if (it.inactiveAccounts > 0) " · ${it.inactiveAccounts} nonaktif" else "" },
                    Modifier.testTag("manage-users"), enabled = enabled, icon = FarmIcon.Account, tone = FarmTone.Info, onClick = onPeople)
            }
        }
        if (consumerPrices != null) {
            item("master-head") { KelolaSectionTitle("Data master") }
            item("master") {
                KelolaCard {
                    KelolaRow("Harga perorangan", priceCount?.let { "$it harga" }, Modifier.testTag("kelola-consumer-prices"), enabled = enabled, icon = FarmIcon.TrendUp, tone = FarmTone.Sales) { pricesOpen = true }
                }
            }
        }
        // Fase 5: Cadangan data moved here from the Alat keuangan sheet. Without recovery actions the button draws
        // nothing, so its heading is skipped too.
        if (recovery != null) {
            item("maintenance-head") { KelolaSectionTitle("Pemeliharaan") }
            item("maintenance") { KelolaCard { com.inofarm.jogja.feature.recovery.RecoveryBackupButton() } }
        }
        item("me-head") { KelolaSectionTitle("Akun saya") }
        item("me") {
            KelolaCard {
                Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                        // Mockup Akun saya: initials on a brand circle.
                        Box(Modifier.size(48.dp).background(colors.primary, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                            Text(com.inofarm.jogja.core.design.initialsOf(session.name), color = colors.onPrimary, fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(session.name, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold)
                            Text("Pengelola · semua greenhouse dan akun", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
                        }
                    }
                    val theme = LocalFarmTheme.current
                    Text("Tampilan", Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                    FarmSegmentedTabs(listOf("light" to "Terang", "dark" to "Gelap"), if (theme.dark) "dark" else "light",
                        { theme.select(if (it == "dark") ThemeMode.DARK else ThemeMode.LIGHT) }, tagPrefix = "theme-", equalWidth = true)
                    // Red stays for errors (mockup 29 Nov 2026): Keluar is a neutral outline.
                    OutlinedButton(onClick = onLogout, enabled = enabled, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outline),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                        modifier = Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).testTag("manage-logout")) {
                        FarmControlIcon(FarmIcon.Logout, null); Spacer(Modifier.width(FarmSpace.Small)); Text("Keluar")
                    }
                    Text("Draf yang belum terkirim tetap tersimpan di perangkat.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun KelolaGreenhouseRow(gh: KelolaGreenhouse, enabled: Boolean, onOpen: () -> Unit, onStart: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val amber = farmToneColors(FarmTone.Amber).second
    val notPlanted = gh.offersStartPlanting
    val (detail, warn) = when {
        !gh.active -> "Nonaktif · riwayat tetap ada" to false
        gh.periodState == "ready" -> listOfNotNull(gh.variety ?: gh.groupName, "${gh.workers} pekerja").joinToString(" · ") to false
        gh.periodState == "needs_review" -> "Tanam saat ini perlu ditetapkan" to true
        notPlanted -> "Belum mulai semai" to true
        // Sown in the open season without a running period: name it as Beranda does (2 Dec 2026).
        gh.periodState == "no_active_period" && gh.sownAs != null -> "${gh.sownAs.title} · ${gh.workers} pekerja" to false
        else -> "${gh.workers} pekerja" to false
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).farmRowFocus().clickable(enabled = enabled, role = Role.Button, onClick = onOpen)
        .padding(horizontal = FarmSpace.Large, vertical = FarmSpace.Small).testTag("manage-gh-${gh.id}"),
        horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium), verticalAlignment = Alignment.CenterVertically) {
        FarmIconTile(FarmIcon.Greenhouse, tone = if (warn) FarmTone.Amber else if (gh.active) FarmTone.Good else FarmTone.Neutral)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(gh.name, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = if (warn) amber else colors.onSurfaceVariant, maxLines = 2)
        }
        when {
            notPlanted -> FilledTonalButton(onClick = onStart, enabled = enabled, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = colors.surfaceVariant, contentColor = colors.onSurface),
                contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.heightIn(min = 40.dp).testTag("manage-start-${gh.id}")) { Text("Mulai semai") }
            gh.hasTargets == false -> FarmStatusChip("Target belum ada", tone = FarmTone.Amber)
            else -> FarmControlIcon(FarmIcon.ChevronRight, null)
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------------------------------------------------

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
    val rows = if (loaded) state.rows else emptyList()
    var filter by rememberSaveable(resource, greenhouse) { mutableStateOf("on") }
    var search by rememberSaveable(resource, greenhouse) { mutableStateOf("") }
    var copyOpen by rememberSaveable { mutableStateOf(false) }
    // Materials pile up (spray lists): pick several and delete them at once; used ones are skipped by the server.
    val canPick = resource == AdminResource.MATERIAL
    var picking by rememberSaveable(resource, greenhouse) { mutableStateOf(false) }
    var picked by rememberSaveable(resource, greenhouse) { mutableStateOf(listOf<String>()) }
    LaunchedEffect(rows) { picked = picked.filter { id -> rows.any { it.optString("id") == id } } }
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
            if (canPick && rows.isNotEmpty()) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (picking) "${picked.size} dipilih" else "", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (picking) {
                    TextButton(onClick = { picking = false; picked = emptyList() }, enabled = !state.busy,
                        modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("admin-select-cancel")) { Text("Batal") }
                    Button(onClick = { vm.askDelete(resource, rows.filter { it.optString("id") in picked }, "Hapus ${picked.size} bahan?",
                        listOf("Bahan yang masih dipakai di catatan dilewati.")) }, enabled = !state.busy && picked.isNotEmpty(), shape = FarmShape.Control,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                        modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("admin-delete-selected")) { Text("Hapus (${picked.size})", fontWeight = FontWeight.Bold) }
                } else TextButton(onClick = { picking = true }, enabled = !state.busy,
                    modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("admin-select")) { Text("Pilih untuk dihapus") }
            }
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
                    if (picking) PickRow(masterRowTitle(resource, row), masterRowDetail(resource, row), id in picked, !state.busy,
                        Modifier.testTag("admin-row-$id")) { picked = if (id in picked) picked - id else picked + id }
                    else KelolaRow(masterRowTitle(resource, row), masterRowDetail(resource, row), Modifier.testTag("admin-row-$id"), !state.busy,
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

@Composable
internal fun ColumnScope.PeoplePage(session: FinanceSession, state: AdminState, back: () -> Unit, push: (String) -> Unit, edit: Edit, resume: @Composable () -> Unit) {
    val rows = if (state.resource == AdminResource.USER) state.rows else emptyList()
    var filter by rememberSaveable { mutableStateOf("all") }
    var search by rememberSaveable { mutableStateOf("") }
    val workers = rows.count { it.optString("role") == "worker" }
    val visible = remember(rows, filter, search) {
        rows.filter { filter == "all" || it.optString("role") == filter }
            .filter { search.isBlank() || it.optString("name").contains(search.trim(), true) || it.optString("email").contains(search.trim(), true) }
            .sortedWith(compareBy({ !it.optBoolean("active", true) }, { it.optString("name").lowercase() }))
    }
    KelolaTopBar("Pekerja dan akun", "Pekerja bisa mencatat di semua greenhouse aktif", back, "Kembali")
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxWidth().padding(horizontal = FarmSpace.Page).padding(top = FarmSpace.Tiny), verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
            FarmSegmentedTabs(listOf("all" to "Semua · ${rows.size}", "worker" to "Pekerja · $workers", "manager" to "Pengelola · ${rows.size - workers}"),
                filter, { filter = it }, tagPrefix = "people-filter-", equalWidth = true, lifted = true)
            if (rows.size > 8) FinanceField("Cari nama atau email", search, { search = it }, "admin-search")
        }
    }
    KelolaPageList("people-list") {
        item("resume") { resume() }
        state.message?.let { item("message") { Notice(it) } }
        item("loading") { Loading(state, "Memuat akun…", listOnly = true, rows = 4) }
        if (state.resource == AdminResource.USER && state.greenhouse == null && state.listChecked) item("no-gh") {
            Text("Tambah greenhouse dulu sebelum membuat akun.")
        }
        // Mockup Pekerja dan akun: every account as a row in one card.
        if (visible.isNotEmpty()) item("people") {
            KelolaCard {
                visible.forEachIndexed { index, row ->
                    if (index > 0) FarmRowDivider(FarmSpace.Large)
                    PersonCard(row, row.optString("id") == session.scope.accountId) { push("account:${row.optString("id")}") }
                }
            }
        }
        item("note") {
            Text("Tidak ada pendaftaran sendiri. Akun baru dibuat di sini, lalu passwordnya diberikan langsung ke orangnya.",
                Modifier.padding(top = FarmSpace.Small, start = FarmSpace.Tiny, end = FarmSpace.Tiny),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    KelolaBottomBar {
        KelolaMainButton("Tambah akun", "admin-new", !state.busy && state.greenhouse != null, Modifier.fillMaxWidth(), FarmIcon.Add) { edit(null, null, emptyMap()) }
    }
}

@Composable private fun Avatar(name: String, manager: Boolean, size: androidx.compose.ui.unit.Dp) {
    // Mockup: a worker's initials on the teal of people, a manager's on brand.
    Box(Modifier.size(size).background(if (manager) FarmColors.Brand else FarmColors.InfoSurface, CircleShape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Text(initialsOf(name), style = if (size > 48.dp) MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp) else MaterialTheme.typography.labelLarge,
            fontWeight = if (size > 48.dp) FontWeight.ExtraBold else FontWeight.Bold, color = if (manager) FarmColors.Surface else FarmColors.Info)
    }
}

private fun roleLabel(row: JSONObject) = if (row.optString("role") == "manager") "Pengelola" else "Pekerja"

@Composable private fun PersonCard(row: JSONObject, self: Boolean, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onOpen).testTag("person-${row.optString("id")}")
        .padding(horizontal = FarmSpace.Large, vertical = 13.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(row.optString("name"), row.optString("role") == "manager", 44.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(row.optString("name"), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (self) Text(" (Anda)", style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.SemiBold, color = colors.onSurfaceVariant)
            }
            Text("${roleLabel(row)} · ${row.optString("email")}", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        ActiveChip(row.optBoolean("active", true))
    }
}

@Composable
internal fun ColumnScope.AccountPage(session: FinanceSession, id: String, state: AdminState, back: () -> Unit, edit: Edit,
                                     onDelete: (JSONObject) -> Unit = {}) {
    val row = state.rows.find { it.optString("id") == id }.takeIf { state.resource == AdminResource.USER }
    val self = id == session.scope.accountId
    val colors = MaterialTheme.colorScheme
    KelolaTopBar("Akun", null, back, "Kembali ke pekerja dan akun")
    KelolaPageList("account-page") {
        state.message?.let { item("message") { Notice(it) } }
        if (row == null) {
            item("loading") {
                Loading(state, "Memuat akun…")
                if (!state.busy) Text("Akun ini tidak ada di daftar yang dimuat.")
            }
            return@KelolaPageList
        }
        val active = row.optBoolean("active", true)
        val manager = row.optString("role") == "manager"
        item("hero") {
            FarmHeroCard(motif = false) {
                Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Large), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(row.optString("name"), manager, 64.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FarmSpace.Tiny)) {
                        Text(row.optString("name") + if (self) " (Anda)" else "", style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp), fontWeight = FontWeight.ExtraBold)
                        Text("${row.optString("email")} · ${roleLabel(row)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        // Mockup: the status on a sage wash inside the forest hero.
                        Text(if (active) "Aktif" else "Nonaktif", Modifier.background((if (active) FarmColors.Sage else MaterialTheme.colorScheme.secondary).copy(alpha = 0.16f),
                            androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = if (active) FarmColors.Sage else MaterialTheme.colorScheme.secondary)
                    }
                }
            }
        }
        // Mockup DetailAkun: what the account reaches as two tiled rows, then the actions in one card with its title inside.
        item("work") {
            KelolaCard {
                FactRow(FarmIcon.Greenhouse, FarmTone.Good, "Greenhouse", if (manager) "Semua greenhouse, termasuk yang nonaktif" else "Semua greenhouse yang aktif")
                FarmRowDivider(FarmSpace.Large)
                FactRow(FarmIcon.CheckList, FarmTone.Info, "Yang bisa dilakukan", if (manager) "Mencatat, mengecek catatan pekerja, keuangan dan Kelola" else "Mencatat kegiatan, pengukuran dan panen")
            }
        }
        item("actions") {
            val enabled = !state.busy
            KelolaCard {
                Text("Tindakan", Modifier.padding(start = FarmSpace.Large, end = FarmSpace.Large, top = FarmSpace.Large, bottom = 4.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp), fontWeight = FontWeight.Bold)
                KelolaRow("Ubah nama dan email", null, Modifier.testTag("account-edit"), enabled, tile = FarmIcon.Edit to FarmTone.Neutral) { edit(row, setOf("name", "email", "reason"), emptyMap()) }
                if (!self) {
                    FarmRowDivider(FarmSpace.Large)
                    KelolaRow(if (manager) "Jadikan pekerja" else "Jadikan pengelola", null, Modifier.testTag("account-role"), enabled, hint = "Akun perlu masuk ulang",
                        tile = FarmIcon.Account to FarmTone.Neutral) {
                        edit(row, setOf("role", "reason"), mapOf("role" to if (manager) "worker" else "manager"))
                    }
                }
                FarmRowDivider(FarmSpace.Large)
                KelolaRow("Atur ulang password", null, Modifier.testTag("account-password"), enabled, hint = "Akun keluar dari semua perangkat",
                    tile = FarmIcon.Lock to FarmTone.Neutral) { edit(row, setOf("password"), emptyMap()) }
                if (!self) {
                    FarmRowDivider(FarmSpace.Large)
                    if (active) KelolaRow("Nonaktifkan akun", null, Modifier.testTag("account-deactivate"), enabled, danger = true, tile = FarmIcon.Logout to FarmTone.Error) {
                        edit(row, setOf("active", "reason"), mapOf("active" to "false"))
                    } else KelolaRow("Aktifkan lagi", null, Modifier.testTag("account-activate"), enabled, hint = "Akun bisa masuk lagi", tile = FarmIcon.Check to FarmTone.Good) {
                        edit(row, setOf("active", "reason"), mapOf("active" to "true"))
                    }
                    // Only an account that never acted (made by mistake) can go; the server says so in "deletable".
                    if (row.optBoolean("deletable", false)) {
                        FarmRowDivider(FarmSpace.Large)
                        KelolaRow("Hapus akun", null, Modifier.testTag("account-delete"), enabled, danger = true,
                            hint = "Hanya untuk akun yang belum pernah dipakai", tile = FarmIcon.Trash to FarmTone.Error) { onDelete(row) }
                    }
                }
            }
        }
        item("note") {
            Text(if (self) "Anda tidak bisa menonaktifkan atau mengubah peran akun sendiri."
                else if (row.optBoolean("deletable", false)) "Catatan yang sudah dibuat akun ini tetap ada setelah dinonaktifkan."
                else "Akun sudah punya riwayat, nonaktifkan saja.",
                Modifier.padding(horizontal = FarmSpace.Tiny), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Turning a greenhouse off
// ---------------------------------------------------------------------------------------------------------------------

@Composable
internal fun ColumnScope.DeactivatePage(id: String, state: AdminState, vm: AdminViewModel, back: () -> Unit, unsentFor: (String) -> Int, onAccepted: () -> Unit) {
    val row = state.rows.find { it.optString("id") == id }.takeIf { state.settingsFor == id }
    val name = row?.optString("name") ?: "greenhouse"
    val unsent = unsentFor(id)
    val period = state.settings?.period.takeIf { state.settingsFor == id }
    // The greenhouse list does not carry running_group_id, so the manager-home period decides. The server refuses to
    // deactivate while any group is designated; needs_review may hide a stale designation, so it blocks as well.
    val periodState = period?.optString("state")
    val running = periodState == "ready" || periodState == "needs_review"
    var sent by rememberSaveable { mutableStateOf(false) }
    // The view model says when the server accepted this turn-off; the settings page then shows the new status. Watching
    // the row and the message here instead lost the race between the reload and the success message (4 Dec 2026).
    LaunchedEffect(state.deactivated) { if (state.deactivated == id) { vm.consumeDeactivated(); back() } }
    LaunchedEffect(state.busy) { if (!state.busy) sent = false }
    val ready = row != null && period != null && row.optBoolean("active", true) && !running && unsent == 0
    KelolaTopBar("Nonaktifkan $name?", if (ready) "Syarat sudah beres" else "Selesaikan dulu yang ditandai", back, "Batal, kembali ke pengaturan", FarmIcon.Close)
    KelolaPageList("deactivate-page") {
        state.message?.let { item("message") { Notice(it) } }
        if (row == null || period == null) {
            item("loading") {
                Loading(state, "Memeriksa greenhouse…")
                if (!state.busy && state.message != null) TextButton(onClick = { vm.openGreenhouse(id) }, modifier = Modifier.heightIn(min = FarmSpace.Touch)
                    .testTag("deactivate-retry")) { Text("Coba lagi") }
            }
            return@KelolaPageList
        }
        item("period") {
            fun text(key: String) = period?.optString(key)?.takeIf { !period.isNull(key) && it.isNotBlank() }
            Condition(!running, when (periodState) { "ready" -> "Masih ada tanam saat ini"; "needs_review" -> "Tanam saat ini perlu ditinjau"; else -> "Tidak ada tanam saat ini" },
                if (running) listOfNotNull(text("group_name") ?: text("variety"), text("season_name")).joinToString(" · ")
                    .let { if (it.isBlank()) "" else "$it. " } + "Kosongkan dulu. Catatan baru tidak bisa masuk ke greenhouse nonaktif."
                else "Catatan baru tidak lagi ditujukan ke greenhouse ini.") {
                if (running) Button(onClick = { vm.clearPeriod(onAccepted) }, enabled = !state.busy, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).testTag("deactivate-clear-period")) { Text("Kosongkan tanam saat ini", fontWeight = FontWeight.Bold) }
            }
        }
        item("unsent") {
            Condition(unsent == 0, if (unsent == 0) "Semua catatan sudah terkirim" else "$unsent catatan belum terkirim",
                if (unsent == 0) "Tidak ada catatan $name yang tertahan di perangkat ini."
                else "Kirim dulu dari Beranda: ketuk \"belum terkirim\" di atas, lalu Kirim sekarang. Setelah itu buka halaman ini lagi.") {}
        }
        deactivationMoneyNote(name, state.settings?.farmSeason.takeIf { state.settingsFor == id })?.let { note -> item("money") {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp).testTag("deactivate-money"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Keuangan", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), fontWeight = FontWeight.Bold)
                Text(note, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp))
            }
        } }
        item("kept") {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Yang tetap tersimpan", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), fontWeight = FontWeight.Bold)
                Text("Riwayat kegiatan, panen, penjualan dan laporan $name. Greenhouse bisa diaktifkan lagi dari halaman pengaturannya di Kelola.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp))
            }
        }
    }
    // At font 2.0 two buttons side by side broke "Nonaktifkan" mid-word; above 1.3 they stack, each full width.
    val stacked = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    val cancel: @Composable (Modifier) -> Unit = { m ->
        OutlinedButton(onClick = back, enabled = !state.busy, shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = m.heightIn(min = 52.dp).testTag("deactivate-cancel")) { Text("Batal", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface) }
    }
    val confirm: @Composable (Modifier) -> Unit = { m ->
        Button(onClick = { if (row != null) { sent = true; vm.setActive(row, false, onAccepted, leave = true) } }, enabled = ready && !state.busy,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError, disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = m.heightIn(min = 52.dp).testTag("admin-toggle-confirm")) {
            com.inofarm.jogja.core.design.FarmButtonLabel("Nonaktifkan", state.busy && sent)
        }
    }
    KelolaBottomBar {
        if (stacked) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
            cancel(Modifier.fillMaxWidth()); confirm(Modifier.fillMaxWidth())
        } else { cancel(Modifier.weight(1f)); confirm(Modifier.weight(1f)) }
    }
}

/** A list row in pick mode: the whole row toggles its checkbox. */
@Composable private fun PickRow(label: String, detail: String?, checked: Boolean, enabled: Boolean, modifier: Modifier, onToggle: () -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).farmRowFocus().toggleable(checked, enabled = enabled, role = Role.Checkbox) { onToggle() }
        .padding(horizontal = FarmSpace.Large, vertical = FarmSpace.Small),
        horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange = null, enabled = enabled)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp), fontWeight = FontWeight.Bold)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** Mockup Nonaktifkan: each condition a section edged in brand when met and in red when not, its tile in the same mood. */
@Composable private fun Condition(done: Boolean, title: String, detail: String, action: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().farmCardShadow(), shape = FarmShape.Card, color = colors.surface,
        border = androidx.compose.foundation.BorderStroke(1.5.dp, if (done) colors.primary else colors.error)) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FarmIconTile(if (done) FarmIcon.Check else FarmIcon.AlertTriangle, size = 36.dp, tone = if (done) FarmTone.Good else FarmTone.Amber,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp), description = if (done) "Beres" else "Perlu diselesaikan")
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.5.sp), fontWeight = FontWeight.Bold)
            }
            if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, lineHeight = 20.sp), color = colors.onSurfaceVariant)
            action()
        }
    }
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
    val noun = form.resource.label.lowercase()
    val action = when { form.version == null -> "Tambah"; form.action == "close" -> "Tutup"; form.action == "reopen" -> "Buka kembali"; else -> "Ubah" }
    val context = listOf(greenhouseName.takeIf { form.resource != AdminResource.USER && form.resource != AdminResource.GREENHOUSE }.orEmpty(),
        form.values["name"].orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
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
                    Text(if (showSummary) "Ringkasan $noun" else "$action $noun", Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp), fontWeight = FontWeight.Bold)
                    if (context.isNotBlank()) Text(context, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(vm::requestCancel, Modifier.size(44.dp).testTag("admin-close"), enabled = !state.busy, shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant) { Box(contentAlignment = Alignment.Center) { FarmControlIcon(FarmIcon.Close, "Batal") } }
            }
            if (!state.pending) FarmEntrySteps(if (showSummary) 2 else 1)
            if (showSummary) {
                Text("Periksa sekali lagi. Menyimpan perlu internet.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                state.message?.let { Notice(it, true) }
                confirmation?.let { Notice(it.second) }
                KelolaCard {
                    Column(Modifier.padding(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                        fields.filter { it.key != "reason" || form.values["reason"].orEmpty().isNotBlank() }.forEach { FarmFact(it.label, adminDisplay(it, form, state)) }
                        if (hasSwitch) FarmFact(switchText(form.resource).first, if (form.values["active"] == "true") "Ya" else "Tidak")
                        if (password.isNotEmpty()) FarmFact("Password baru", "Sudah diisi")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                    OutlinedButton(onClick = { summary = false }, enabled = !state.busy, shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("admin-summary-back")) { Text("Ubah", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface) }
                    Button(onClick = { vm.submit(password, onAccepted) }, enabled = !state.busy, shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1.4f).heightIn(min = 52.dp).testTag("admin-save")) {
                        com.inofarm.jogja.core.design.FarmButtonLabel(confirmation?.third ?: "Simpan", state.busy)
                    }
                }
            } else {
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

/** A label / value row with a small tile (mockup DetailAkun facts). */
@Composable private fun FactRow(icon: FarmIcon, tone: FarmTone, label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = FarmSpace.Large, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FarmIconTile(icon, tone = tone, size = 36.dp, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp), fontWeight = FontWeight.Bold)
        }
    }
}
