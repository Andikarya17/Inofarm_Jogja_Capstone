package com.inofarm.jogja.feature.farmseason

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.BarAction
import com.inofarm.jogja.feature.FarmFormSection
import com.inofarm.jogja.feature.Notice
import com.inofarm.jogja.feature.rememberShellBar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

private val WIB: ZoneId = ZoneId.of("Asia/Jakarta")
internal const val FARM_SEASON_OFFLINE = "Butuh koneksi internet untuk menyimpan musim."

/** The failure of a season write in words: no connection, or the server's reason from [FarmSeasonErrors]. */
internal fun farmSeasonFailure(failure: Throwable): String =
    if (failure is IOException) FARM_SEASON_OFFLINE else FarmSeasonErrors.message(failure)

private fun isVersionConflict(failure: Throwable) =
    (failure as? com.inofarm.jogja.core.network.FinanceApiFailure)?.code == "version_conflict"

/** "43,1" and "2,0": the Layak/Cacat pair always with one decimal, so the two read as a pair. */
internal fun oneDecimal(value: BigDecimal): String =
    java.text.NumberFormat.getNumberInstance(java.util.Locale.forLanguageTag("id-ID")).apply { minimumFractionDigits = 1; maximumFractionDigits = 1 }
        .format(value.setScale(1, java.math.RoundingMode.HALF_UP))

/** "15 Okt 2026, 16.05 WIB" from a server timestamp. */
internal fun closedAtLabel(value: String?): String = runCatching {
    val at = OffsetDateTime.parse(value).atZoneSameInstant(WIB)
    "${FarmFormat.date(at.toLocalDate().toString())}, %02d.%02d WIB".format(at.hour, at.minute)
}.getOrDefault(FarmFormat.date(value))

/** Which sheet or dialog is open over the page. */
private sealed interface PageDialog {
    data object None : PageDialog
    data object Edit : PageDialog
    data object Add : PageDialog
    data class Close(val check: CloseCheck) : PageDialog
    data object Reopen : PageDialog
}

/**
 * Halaman musim (mockup DetailMusim, MusimTertutup): the harvest hero, two shortcuts, the greenhouses with Mulai semai,
 * Tambah greenhouse, Ubah, Tutup musim with the close-check warnings, and for a closed season Buka kembali and the frozen
 * copies. Every write waits for the server; on success the page reads the season again. The page is drawn without page
 * padding of its own beyond the 16 dp gutter, under the shell bar when there is one, else under its own header.
 */
@Composable
internal fun FarmSeasonPage(
    session: FinanceSession,
    ticket: Long,
    repository: FarmSeasonRepository,
    seasonId: String,
    greenhouses: List<JSONObject>,
    onBack: () -> Unit,
    onOpenHarvestSummary: (String) -> Unit,
    onOpenFinance: (String) -> Unit,
    onStartPlanting: (greenhouseId: String) -> Unit,
    onOpenGreenhouse: (String) -> Unit,
    onOpenArchive: (archiveId: String) -> Unit,
    /** Called after every write the server accepted, so the Beranda reads its season list again. */
    onChanged: () -> Unit = {},
    /** Raised by writes made elsewhere (Mulai semai in the wizard over this page), so the rows are read again. */
    revision: Int = 0,
    /** "Kembali ke Laporan musim" when the page was opened from a frozen copy (QA 10 Dec 2026, P0-1). */
    backLabel: String = "Kembali ke Beranda",
) {
    val scope = rememberCoroutineScope()
    var season by remember(seasonId) { mutableStateOf<FarmSeason?>(null) }
    var loadFailure by remember(seasonId) { mutableStateOf<String?>(null) }
    var split by remember(seasonId) { mutableStateOf<HarvestSplit?>(null) }
    var preview by remember(seasonId) { mutableStateOf<CloseCheck?>(null) }
    var archives by remember(seasonId) { mutableStateOf<List<ArchiveRow>?>(null) }
    var archivesFailed by remember(seasonId) { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf<PageDialog>(PageDialog.None) }
    var removing by remember { mutableStateOf<FarmSeasonMember?>(null) }
    var busy by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var dialogError by remember { mutableStateOf<String?>(null) }
    var known by remember { mutableStateOf<List<FarmSeason>>(emptyList()) }
    var deleting by remember { mutableStateOf(false) }
    var deleteRefusal by remember { mutableStateOf<com.inofarm.jogja.feature.admin.DeleteOutcome.InUse?>(null) }
    var deleteFailure by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(seasonId, refresh, revision) {
        try {
            val shown = repository.show(session, ticket, seasonId)
            season = shown; loadFailure = null
            // Extras are read after the season and never hold it up; each one only adds detail.
            launch { split = runCatching { repository.harvestSummary(session, ticket, seasonId) }.getOrNull() }
            if (shown.open) launch { preview = runCatching { repository.closeCheck(session, ticket, seasonId) }.getOrNull() }
            else launch {
                val read = runCatching { repository.archives(session, ticket, seasonId) }
                archives = read.getOrNull(); archivesFailed = read.isFailure
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val text = if (failure is IOException) "Belum bisa memuat musim. Periksa internet lalu coba lagi." else FarmSeasonErrors.message(failure)
            if (season == null) loadFailure = text else notice = text
        }
    }

    fun reloadKnown() = scope.launch { known = runCatching { repository.list(session, ticket).seasons }.getOrDefault(known) }

    /** One write from an open sheet: the same values on a retry, so the repository can resend the same operation. */
    fun write(block: suspend () -> FarmSeason) {
        if (busy) return
        busy = true; dialogError = null
        scope.launch {
            try {
                season = block()
                dialog = PageDialog.None; removing = null; notice = null
                refresh++
                onChanged()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (isVersionConflict(failure)) {
                    dialog = PageDialog.None; removing = null
                    notice = FarmSeasonErrors.message(failure); refresh++
                } else {
                    dialogError = farmSeasonFailure(failure)
                    if (FarmSeasonErrors.greenhouseConflict(failure)) reloadKnown()
                }
            } finally {
                busy = false
            }
        }
    }

    fun open(next: PageDialog) { dialogError = null; dialog = next; if (next == PageDialog.Edit || next == PageDialog.Add) reloadKnown() }

    fun startClose() {
        if (busy) return
        busy = true; checking = true; notice = null
        scope.launch {
            try {
                val check = repository.closeCheck(session, ticket, seasonId)
                preview = check; open(PageDialog.Close(check))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                notice = farmSeasonFailure(failure)
            } finally {
                busy = false; checking = false
            }
        }
    }

    val current = season
    val editAction = if (current?.open == true) BarAction(FarmIcon.Edit, "Ubah nama atau tanggal musim", "farm-season-edit-open") { open(PageDialog.Edit) } else null
    val subtitle = current?.let {
        if (it.open) "Berjalan · mulai ${FarmFormat.date(it.startDate.toString())}" else "Selesai · ${FarmFormat.date(it.closedAt)}"
    }
    val inBar = rememberShellBar(current?.name ?: "Musim", subtitle, backLabel, "farm-season-page-back", editAction, onBack = onBack)

    Column(Modifier.fillMaxWidth().testTag("farm-season-page")) {
        if (!inBar) PageHeader(current?.name ?: "Musim", subtitle, editAction, onBack, backLabel)
        // Inside the shell the content area already has the page gutter.
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = if (inBar) 0.dp else FarmSpace.Page)
            .padding(top = FarmSpace.Tiny, bottom = FarmSpace.Section),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            notice?.let { Box(Modifier.testTag("farm-season-notice")) { Notice(it, true) } }
            when {
                current != null -> SeasonBody(current, split, preview, archives, archivesFailed, busy, checking,
                    onOpenHarvestSummary = { onOpenHarvestSummary(current.id) }, onOpenFinance = { onOpenFinance(current.id) },
                    onAdd = { open(PageDialog.Add) }, onStartPlanting = onStartPlanting, onOpenGreenhouse = onOpenGreenhouse,
                    onRemove = { dialogError = null; removing = it },
                    onClose = ::startClose, onReopen = { open(PageDialog.Reopen) }, onOpenArchive = onOpenArchive,
                    onDelete = { deleteRefusal = null; deleteFailure = null; deleting = true })
                loadFailure != null -> FarmEmptyState(FarmIcon.Calendar, "Musim belum bisa dibuka", loadFailure.orEmpty(), tone = FarmTone.Amber,
                    action = "Coba lagi" to { loadFailure = null; refresh++ }, actionTag = "farm-season-retry")
                else -> PagePlaceholder()
            }
        }
    }

    if (current == null) return
    when (val shown = dialog) {
        PageDialog.Edit -> EditFarmSeasonSheet(current, known,
            busy = busy, error = dialogError.takeIf { removing == null },
            onDismiss = { if (!busy) dialog = PageDialog.None },
            onSave = { name, start, notes -> write { repository.update(session, ticket, current, name, start, notes) } })
        PageDialog.Add -> AddGreenhouseSheet(current, remember(greenhouses, known, current) { FarmSeasonRules.choices(greenhouses, known, current) },
            busy, dialogError, onDismiss = { if (!busy) dialog = PageDialog.None }, onSave = { ids ->
            write { repository.addMembers(session, ticket, current, ids.toList()) }
        })
        is PageDialog.Close -> CloseFarmSeasonDialog(current.name, shown.check, busy, dialogError, onDismiss = { if (!busy) dialog = PageDialog.None }) { notes ->
            write { repository.close(session, ticket, current, notes) }
        }
        PageDialog.Reopen -> ReopenFarmSeasonDialog(current.name, busy, dialogError, onDismiss = { if (!busy) dialog = PageDialog.None }) { reason ->
            write { repository.reopen(session, ticket, current, reason) }
        }
        PageDialog.None -> Unit
    }
    if (deleting) com.inofarm.jogja.core.design.FarmDangerDialog("Hapus ${current.name}?",
        listOf("Musim, keanggotaan ${current.members.size} greenhouse dan kelompok tanam kosongnya ikut terhapus."), busy, deleteRefusal,
        onConfirm = {
            if (!busy) {
                busy = true; deleteFailure = null
                scope.launch {
                    try {
                        when (val outcome = repository.delete(session, ticket, current.id, current.version)) {
                            com.inofarm.jogja.feature.admin.DeleteOutcome.Deleted -> { deleting = false; onChanged(); onBack() }
                            is com.inofarm.jogja.feature.admin.DeleteOutcome.InUse -> deleteRefusal = outcome
                            is com.inofarm.jogja.feature.admin.DeleteOutcome.Failed -> deleteFailure = outcome.message
                        }
                    } finally {
                        busy = false
                    }
                }
            }
        },
        onDismiss = { if (!busy) deleting = false }, onDeactivateInstead = null, failure = deleteFailure)
    removing?.let { member ->
        RemoveMemberDialog(current.name, member.greenhouseName, busy, dialogError, onDismiss = { if (!busy) { removing = null; dialogError = null } }) {
            // Back to the Ubah sheet once the greenhouse is out, with the season's new version for a later Simpan.
            if (busy) return@RemoveMemberDialog
            busy = true; dialogError = null
            scope.launch {
                try {
                    season = repository.removeMember(session, ticket, current, member.greenhouseId)
                    removing = null; refresh++
                    onChanged()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    if (isVersionConflict(failure)) { removing = null; dialog = PageDialog.None; notice = FarmSeasonErrors.message(failure); refresh++ }
                    else dialogError = farmSeasonFailure(failure)
                } finally {
                    busy = false
                }
            }
        }
    }
}

/** The page's own top row when no shell bar holds the title (mockup `.top`). */
@Composable
private fun PageHeader(title: String, subtitle: String?, action: BarAction?, onBack: () -> Unit, backLabel: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).padding(horizontal = FarmSpace.Tiny), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack, Modifier.testTag("farm-season-page-back")) { FarmControlIcon(FarmIcon.ChevronLeft, backLabel) }
        Column(Modifier.weight(1f).padding(vertical = FarmSpace.Small)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(letterSpacing = (-0.2).sp),
                fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        action?.let { IconButton(it.onClick, Modifier.testTag(it.tag)) { FarmControlIcon(it.icon, it.label) } }
    }
}

@Composable
private fun SeasonBody(
    season: FarmSeason, split: HarvestSplit?, preview: CloseCheck?, archives: List<ArchiveRow>?, archivesFailed: Boolean, busy: Boolean, checking: Boolean,
    onOpenHarvestSummary: () -> Unit, onOpenFinance: () -> Unit, onAdd: () -> Unit, onStartPlanting: (String) -> Unit,
    onOpenGreenhouse: (String) -> Unit, onRemove: (FarmSeasonMember) -> Unit, onClose: () -> Unit, onReopen: () -> Unit, onOpenArchive: (String) -> Unit,
    onDelete: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    if (!season.open) LockNote()
    HarvestHero(season, split)
    // With a large font the two shortcuts and the Tambah link each take a full line instead of breaking words.
    val large = LocalDensity.current.fontScale > 1.3f
    if (large) Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        Shortcut(FarmIcon.Basket, FarmTone.Good, "Ringkasan panen", "farm-season-harvest-summary", Modifier.fillMaxWidth(), onOpenHarvestSummary)
        Shortcut(FarmIcon.Report, FarmTone.Info, "Keuangan musim", "farm-season-finance", Modifier.fillMaxWidth(), onOpenFinance)
    } else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        Shortcut(FarmIcon.Basket, FarmTone.Good, "Ringkasan panen", "farm-season-harvest-summary", Modifier.weight(1f).fillMaxHeight(), onOpenHarvestSummary)
        Shortcut(FarmIcon.Report, FarmTone.Info, "Keuangan musim", "farm-season-finance", Modifier.weight(1f).fillMaxHeight(), onOpenFinance)
    }
    val add: @Composable () -> Unit = {
        if (season.open) TextButton(onAdd, Modifier.heightIn(min = FarmSpace.Touch).testTag("farm-season-add"), enabled = !busy,
            contentPadding = PaddingValues(horizontal = FarmSpace.Small)) {
            Box(Modifier.size(18.dp)) { FarmControlIcon(FarmIcon.Add, null) }
            Spacer(Modifier.width(4.dp))
            Text("Tambah greenhouse", style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp), fontWeight = FontWeight.SemiBold)
        }
    }
    if (large) Column(Modifier.fillMaxWidth().padding(top = FarmSpace.Small, start = FarmSpace.Tiny)) {
        SectionTitle("Greenhouse · ${season.members.size}")
        add()
    } else Row(Modifier.fillMaxWidth().padding(top = FarmSpace.Small, start = FarmSpace.Tiny), verticalAlignment = Alignment.CenterVertically) {
        SectionTitle("Greenhouse · ${season.members.size}", Modifier.weight(1f))
        add()
    }
    Card {
        val today = LocalDate.now(WIB)
        season.members.forEachIndexed { index, member ->
            if (index > 0) HorizontalDivider(color = colors.surfaceVariant)
            // Keluarkan sits on the row (owner decision 2 Dec 2026); the last member cannot leave, so it gets no menu.
            PageMemberRow(season, member, today, onStartPlanting, onOpenGreenhouse,
                onRemove.takeIf { season.open && season.members.size > 1 && !busy })
        }
    }
    if (season.open) {
        val removable = season.members.size > 1
        Text("Ketuk greenhouse untuk Mulai semai, catatan kegiatan dan Tandai panen selesai." +
            if (removable) " Greenhouse yang belum punya catatan bisa dikeluarkan dari musim lewat tombol pilihan di barisnya." else "",
            Modifier.padding(horizontal = FarmSpace.Tiny), style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 18.sp),
            color = colors.onSurfaceVariant)
        Spacer(Modifier.height(FarmSpace.Tiny))
        FarmFormSection("Tutup musim") {
            Text("Bisa ditutup kapan saja. Sebelum ditutup, aplikasi menunjukkan greenhouse yang panennya belum selesai dan buah yang belum terjual. " +
                "Saat ditutup, salinan ringkasan musim disimpan.", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, lineHeight = 20.sp),
                color = colors.onSurfaceVariant)
            preview?.let { check -> closeSummary(check)?.let { line ->
                Text(line, Modifier.testTag("farm-season-close-preview"), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, lineHeight = 20.sp),
                    fontWeight = FontWeight.SemiBold, color = farmToneColors(FarmTone.Amber).second)
            } }
            WideButton(if (checking) "Memeriksa…" else "Tutup musim", "farm-season-close", !busy, onClose)
        }
        // A season made by mistake, before anything was planted, harvested or sold in it (2 Dec 2026); a used one keeps Tutup musim.
        if (FarmSeasonRules.canDelete(season)) TextButton(onClick = onDelete, enabled = !busy,
            colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
            modifier = Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).testTag("farm-season-delete")) {
            FarmControlIcon(FarmIcon.Trash, null); Spacer(Modifier.width(FarmSpace.Small)); Text("Hapus musim", fontWeight = FontWeight.SemiBold)
        }
    } else {
        SectionTitle("Laporan musim", Modifier.padding(top = FarmSpace.Small, start = FarmSpace.Tiny))
        when {
            archives == null && archivesFailed -> Text("Daftar salinan belum bisa dimuat. Buka halaman ini lagi saat ada koneksi.",
                Modifier.padding(horizontal = FarmSpace.Tiny), style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
            archives == null -> Box(Modifier.fillMaxWidth().height(64.dp).background(colors.surfaceVariant, FarmShape.Card))
            archives.isEmpty() -> Text("Belum ada salinan untuk musim ini.", Modifier.padding(horizontal = FarmSpace.Tiny),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
            else -> Card {
                archives.forEachIndexed { index, row ->
                    if (index > 0) HorizontalDivider(color = colors.surfaceVariant)
                    ArchiveRowItem(row) { onOpenArchive(row.id) }
                }
            }
        }
        Spacer(Modifier.height(FarmSpace.Tiny))
        FarmFormSection("Buka kembali") {
            Text("Untuk koreksi catatan musim ini. Salinan di atas tidak berubah, dan penutupan berikutnya membuat salinan baru.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, lineHeight = 20.sp), color = colors.onSurfaceVariant)
            WideButton("Buka kembali musim", "farm-season-reopen", !busy, onReopen)
        }
    }
}

/** "2 greenhouse panennya belum selesai · 8,4 kg belum terjual", or null when there is nothing to warn about. */
internal fun closeSummary(check: CloseCheck): String? {
    val parts = buildList {
        if (check.unfinished.isNotEmpty()) add("${check.unfinished.size} greenhouse panennya belum selesai")
        val unsold = check.unsold.fold(BigDecimal.ZERO) { sum, stock -> sum + stock.total }
        if (unsold.signum() > 0) add("${FarmFormat.kg(unsold.toPlainString())} belum terjual")
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ", prefix = "Saat ini: ")
}

/** Mockup MusimTertutup: a lock and one sentence on what a closed season still allows. */
@Composable
private fun LockNote() {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().background(colors.surfaceVariant, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp)
        .testTag("farm-season-closed-note"), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CompositionLocalProvider(LocalContentColor provides colors.onSurface) { Box(Modifier.size(18.dp)) { FarmControlIcon(FarmIcon.Lock, null) } }
        Text("Musim ini sudah ditutup. Data bisa dilihat, tapi catatan baru dan koreksi menunggu musim dibuka kembali.",
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp), color = colors.onSurface)
    }
}

/**
 * "Panen musim ini": the season's kg, Layak and Cacat when the harvest summary answered, and what was sold. Without the
 * summary the kg is the members' harvested sum, the same number the Beranda card shows.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HarvestHero(season: FarmSeason, split: HarvestSplit?) {
    // The same number as the season's Beranda card; the summary only adds the Layak/Cacat split.
    val total = season.members.filter { it.greenhouseActive }.fold(BigDecimal.ZERO) { sum, m -> sum + m.harvestedKg }
    FarmHeroCard(Modifier.testTag("farm-season-hero").semantics(mergeDescendants = true) {}) {
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Panen musim ini", style = MaterialTheme.typography.labelLarge, color = muted)
            Text(FarmFormat.kg(total.toPlainString()), Modifier.testTag("farm-season-hero-kg"),
                style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold)
        }
        if (season.open && split != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Large), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Swatch(FarmColors.Sage, "Layak ${oneDecimal(split.saleable)} kg")
            Swatch(MaterialTheme.colorScheme.secondary, "Cacat ${oneDecimal(split.defective)} kg")
        }
        val sold = "Terjual ${FarmFormat.money(season.salesAmount)}"
        Text(if (season.open) sold else "$sold · ${season.members.size} greenhouse · mulai ${FarmFormat.date(season.startDate.toString())}",
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = muted)
    }
}

@Composable
private fun Swatch(color: androidx.compose.ui.graphics.Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).background(color, RoundedCornerShape(4.dp)))
        Text(label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Mockup `.card.cp` shortcut: a small tone tile over a bold label. */
@Composable
private fun Shortcut(icon: FarmIcon, tone: FarmTone, label: String, tag: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(modifier.farmCardShadow().testTag(tag), shape = FarmShape.Card, color = MaterialTheme.colorScheme.surface, border = farmCardEdge()) {
        Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = FarmSpace.Touch).padding(FarmSpace.Large),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FarmIconTile(icon, tone = tone, size = 36.dp, shape = RoundedCornerShape(12.dp))
            Text(label, style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SectionTitle(label: String, modifier: Modifier = Modifier) {
    Text(label, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp), fontWeight = FontWeight.Bold)
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.farmCardShadow().fillMaxWidth(), shape = FarmShape.Card, color = MaterialTheme.colorScheme.surface, border = farmCardEdge()) {
        Column(content = content)
    }
}

@Composable
private fun WideButton(label: String, tag: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag(tag), enabled = enabled, shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
        Text(label, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun PageMemberRow(season: FarmSeason, member: FarmSeasonMember, today: LocalDate, onStartPlanting: (String) -> Unit, onOpenGreenhouse: (String) -> Unit,
                          onRemove: ((FarmSeasonMember) -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val name = member.greenhouseName
    val varieties = member.groups.map { it.varietyName }.filter { it.isNotBlank() }.distinct().joinToString(" · ")
    val sowing = member.groups.mapNotNull { it.sowingDate }.minOrNull()
    val planted = member.groups.isNotEmpty()
    val prefix = if (tileCode(name) == name) "" else "$name · "
    val title = prefix + if (planted) varieties.ifBlank { "Varietas belum tercatat" } else "Belum mulai semai"
    val harvesting = member.harvestedKg.signum() > 0
    val detail = when {
        !member.greenhouseActive -> "Greenhouse tidak aktif"
        sowing != null && season.open -> "Semai ${FarmFormat.dayMonth(sowing)} · HSS ${FarmSeasonRules.hss(sowing, today)}" + if (harvesting) " · panen berjalan" else ""
        sowing != null -> "Semai ${FarmFormat.dayMonth(sowing)}"
        planted -> "Tanggal semai belum tercatat"
        else -> "Musim mulai ${FarmFormat.date(season.startDate.toString())}"
    }
    GreenhouseRow(Modifier.testTag("farm-season-page-member-${member.greenhouseId}"), name, { CodeTile(name) }, title, detail,
        onClick = { onOpenGreenhouse(member.greenhouseId) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            when {
                season.open && !planted && member.greenhouseActive -> RowButton("Mulai semai") { onStartPlanting(member.greenhouseId) }
                harvesting -> Text(FarmFormat.kg(member.harvestedKg.toPlainString()),
                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                planted -> Text("Belum panen", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
            }
            if (onRemove != null) MemberMenu(member.greenhouseId, name) { onRemove(member) }
        }
    }
}

/** The row's own small menu, so the greenhouse page itself stays as it is. */
@Composable
private fun MemberMenu(id: String, name: String, onRemove: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }, Modifier.testTag("farm-season-member-menu-$id")) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) { FarmControlIcon(FarmIcon.More, "Pilihan untuk $name") }
        }
        DropdownMenu(open, { open = false }, containerColor = MaterialTheme.colorScheme.surface) {
            DropdownMenuItem({ Text("Keluarkan dari musim", color = MaterialTheme.colorScheme.error) }, { open = false; onRemove() },
                Modifier.heightIn(min = FarmSpace.Touch).testTag("farm-season-remove-$id"))
        }
    }
}

/** One frozen copy: when it was made and by whom; it opens the read-only copy. */
@Composable
private fun ArchiveRowItem(row: ArchiveRow, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Buka salinan") { onOpen() }.testTag("farm-season-archive-${row.id}")
        .heightIn(min = 56.dp).padding(horizontal = FarmSpace.Large, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
        FarmIconTile(FarmIcon.Report, tone = FarmTone.Good, size = 36.dp, shape = RoundedCornerShape(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(closedAtLabel(row.closedAt), style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), fontWeight = FontWeight.Bold)
            Text(if (row.closedByName.isBlank()) "Salinan penutupan" else "Ditutup oleh ${row.closedByName}",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = colors.onSurfaceVariant)
        }
        Box(Modifier.size(18.dp)) {
            CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) { FarmControlIcon(FarmIcon.ChevronRight, null) }
        }
    }
}

/** A still outline of the hero, the shortcuts and the list while the season is read. */
@Composable
private fun PagePlaceholder() {
    val shade = MaterialTheme.colorScheme.surfaceVariant
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "Memuat musim" }.testTag("farm-season-page-loading"),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.fillMaxWidth().height(132.dp).background(shade, FarmShape.Hero))
        Row(horizontalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
            repeat(2) { Box(Modifier.weight(1f).height(92.dp).background(shade, FarmShape.Card)) }
        }
        Box(Modifier.fillMaxWidth().height(200.dp).background(shade, FarmShape.Card).graphicsLayer { alpha = 0.8f })
    }
}
