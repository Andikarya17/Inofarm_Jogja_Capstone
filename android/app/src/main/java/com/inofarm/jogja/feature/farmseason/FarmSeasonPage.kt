package com.inofarm.jogja.feature.farmseason

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.network.FinanceApiFailure
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.DISCARD_TEXT
import com.inofarm.jogja.feature.DISCARD_TITLE
import com.inofarm.jogja.feature.ShellBleed
import com.inofarm.jogja.feature.admin.DeleteOutcome
import com.inofarm.jogja.feature.financehome.FarmSeasonTotals
import com.inofarm.jogja.feature.financehome.FinanceHomeRepository
import com.inofarm.jogja.feature.financehome.SeasonExportFlow
import com.inofarm.jogja.feature.financehome.SeasonExportRepository
import com.inofarm.jogja.feature.financehome.SeasonOverview
import com.inofarm.jogja.feature.rememberShellBar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

internal const val FARM_SEASON_OFFLINE = "Butuh koneksi internet untuk menyimpan musim."
private val WIB = ZoneId.of("Asia/Jakarta")

internal fun farmSeasonFailure(failure: Throwable): String =
    if (failure is IOException) FARM_SEASON_OFFLINE else FarmSeasonErrors.message(failure)

private fun isVersionConflict(failure: Throwable) = (failure as? FinanceApiFailure)?.code == "version_conflict"

/** "43,1" and "2,0": the Layak/Cacat pair always with one decimal, so the two read as a pair. */
internal fun oneDecimal(value: BigDecimal): String =
    java.text.NumberFormat.getNumberInstance(java.util.Locale.forLanguageTag("id-ID")).apply { minimumFractionDigits = 1; maximumFractionDigits = 1; roundingMode = java.math.RoundingMode.HALF_UP }.format(value)

/** "4 Jan 2027, 09.12 WIB"; the plain date when the moment cannot be read. */
internal fun closedAtLabel(value: String?): String = runCatching {
    val at = OffsetDateTime.parse(value).atZoneSameInstant(WIB)
    "${FarmFormat.date(at.toLocalDate().toString())}, %02d.%02d WIB".format(at.hour, at.minute)
}.getOrDefault(FarmFormat.date(value))

/** Which dialog, sheet or page is open over the season. */
private sealed interface Over {
    data object None : Over
    data class Edit(val reviewing: Boolean = false) : Over
    data object Join : Over
    data class Remove(val house: SeasonHouse) : Over
    data class Close(val check: CloseCheck, val confirming: Boolean = false, val serverBlocked: Boolean = false) : Over
    data object Reopen : Over
    data object Delete : Over
    /** A question the server or the season's state already answered with no. */
    data class Refused(val title: String, val text: String) : Over
    data object Excel : Over
}

/** Halaman musim, wired to the server: every write waits for it, then the season is read again. */
@Composable
internal fun FarmSeasonPage(
    session: FinanceSession, ticket: Long, repository: FarmSeasonRepository, seasonId: String, greenhouses: List<JSONObject>, onBack: () -> Unit, onOpenHarvestSummary: (String) -> Unit,
    onStartPlanting: (greenhouseId: String) -> Unit, onOpenGreenhouse: (String) -> Unit, onOpenArchive: (archiveId: String) -> Unit,
    onOpenCosts: (String) -> Unit, onOpenSales: (String) -> Unit, onOpenRecap: () -> Unit,
    finance: FinanceHomeRepository? = null, exports: SeasonExportRepository? = null,
    /** Worker records waiting for a decision, null when not known. */
    pendingChecks: Int? = null,
    /** Called after every write the server accepted, so the Beranda reads its season list again. */
    onChanged: () -> Unit = {},
    /** Raised by writes made elsewhere (Mulai semai in the wizard over this page), so the rows are read again. */
    revision: Int = 0,
    backLabel: String = "Kembali ke Beranda",
) {
    val scope = rememberCoroutineScope()
    var season by remember(seasonId) { mutableStateOf<FarmSeason?>(null) }
    var loadFailure by remember(seasonId) { mutableStateOf<String?>(null) }
    var split by remember(seasonId) { mutableStateOf<HarvestSplit?>(null) }
    var archives by remember(seasonId) { mutableStateOf<List<ArchiveRow>>(emptyList()) }
    var overview by remember(seasonId) { mutableStateOf<SeasonOverview?>(null) }
    var copiedFrom by remember(seasonId) { mutableStateOf<String?>(null) }
    var known by remember { mutableStateOf<List<FarmSeason>?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }
    var over by remember { mutableStateOf<Over>(Over.None) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var closeNotes by rememberSaveable(seasonId) { mutableStateOf("") }
    val today = remember { LocalDate.now(WIB) }

    LaunchedEffect(seasonId, refresh, revision) {
        try {
            val shown = repository.show(session, ticket, seasonId)
            season = shown; loadFailure = null
            // Extras are read after the season and never hold it up; each one only adds detail.
            launch { split = runCatching { repository.harvestSummary(session, ticket, seasonId) }.getOrNull() }
            launch { known = runCatching { repository.list(session, ticket).seasons }.getOrNull() ?: known }
            if (finance != null) {
                launch { overview = runCatching { finance.seasonOverview(session, ticket, seasonId) }.getOrNull() ?: overview }
                launch { runCatching { finance.sheets(session, ticket, seasonId).firstOrNull()?.copiedFromName }.onSuccess { copiedFrom = it } }
            }
            if (!shown.open) launch { archives = runCatching { repository.archives(session, ticket, seasonId) }.getOrDefault(emptyList()) } else archives = emptyList()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            val text = if (failure is IOException) "Belum bisa memuat musim. Periksa internet lalu coba lagi." else FarmSeasonErrors.message(failure)
            if (season == null) loadFailure = text else notice = text
        }
    }

    /** Runs one request; on success the page reads the season again, on a version conflict it says so and reads it too. */
    fun act(block: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null
        scope.launch {
            try { block() } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                if (isVersionConflict(failure)) { over = Over.None; notice = FarmSeasonErrors.message(failure); refresh++ }
                else if (FarmSeasonErrors.unpaidSales(failure) && over is Over.Close) {
                    val previous = over as Over.Close
                    error = farmSeasonFailure(failure)
                    over = previous.copy(confirming = false, serverBlocked = true)
                    try {
                        val latest = repository.closeCheck(session, ticket, seasonId)
                        over = Over.Close(latest)
                        if (latest.canClose) error = null
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { /* Keep the server rejection visible until this check can be reopened. */ }
                }
                else { error = farmSeasonFailure(failure); if (over == Over.None) notice = error; if (FarmSeasonErrors.greenhouseConflict(failure)) refresh++ }
            } finally { busy = false }
        }
    }
    /** The same values on a retry, so the repository can resend the same operation. */
    fun write(then: () -> Unit = {}, block: suspend () -> FarmSeason) = act { season = block(); over = Over.None; notice = null; refresh++; onChanged(); then() }
    fun open(next: Over) { error = null; over = next }
    fun dismiss() { if (!busy) open(Over.None) }

    val current = season
    val closing = over as? Over.Close
    BackHandler(enabled = closing != null && !busy) { open(Over.None) }
    if (closing != null) rememberShellBar("Tutup ${current?.name ?: "musim"}", null, "Kembali ke halaman musim", "farm-season-close-back", onBack = ::dismiss)
    else rememberShellBar(current?.name ?: "Musim", null, backLabel, "farm-season-page-back", badge = current?.let { if (it.open) "Berjalan" to FarmTone.Good else "Selesai" to FarmTone.Neutral }, onBack = onBack)

    val others = remember(greenhouses, known, current) { if (current == null || known == null) emptyList() else FarmSeasonRules.choices(greenhouses, known.orEmpty(), current).filter { it.enabled }.map { it.id to it.name } }
    Box(with(ShellBleed) { Modifier.bleed(LocalShellInset.current) }.fillMaxSize()) {
        when {
            current == null -> Column(Modifier.padding(horizontal = 20.dp)) {
                if (loadFailure == null) FarmSkeleton("Memuat musim…", tag = "farm-season-page-loading") { SkeletonBlock(110.dp); SkeletonBlock(150.dp); SkeletonBlock(260.dp) }
                else BotanicalPanel { BotanicalEmpty(Glyph.Cloudoff, "Musim belum bisa dibuka", loadFailure.orEmpty(), bg = botanical.honey, ink = botanical.onHoney) { BotanicalButton("Coba lagi", "farm-season-retry", outline = true, compact = true) { loadFailure = null; refresh++ } } }
            }
            closing != null -> ClosePage(CloseText.lines(current, closing.check, pendingChecks, copiedFrom), listOf("Panen" to (split?.total?.let { FarmFormat.kg(it.toPlainString()) } ?: "Belum dimuat"),
                "Penjualan lunas" to FarmFormat.money(current.salesAmount.toPlainString()), "Total biaya musim" to (overview?.totals(seasonId)?.let { it.tc?.let { tc -> FarmFormat.money(tc) } ?: "Belum lengkap" } ?: "Belum dimuat")),
                closing.check.unfinished.isNotEmpty(), closeNotes, busy, error.takeIf { !closing.confirming }, { closeNotes = it }, onOpenRecap, ::dismiss,
                unpaidSales = closing.check.unpaidSales, closeBlocked = closing.serverBlocked) { if (closing.check.canClose && !closing.serverBlocked) open(closing.copy(confirming = true)) }
            else -> SeasonPage(SeasonPageView.of(current, split, others, copiedFrom?.let { "Salinan $it, perlu diperiksa" }, overview?.selected?.takeIf { it.farmSeasonId == seasonId }?.sales?.total?.count,
                // The newest copy is in Laporan musim; the list here is for a season closed more than once.
                archives.takeIf { it.size > 1 }.orEmpty().map { it.id to "Ditutup ${closedAtLabel(it.closedAt)}" }, runCatching { OffsetDateTime.parse(current.closedAt).atZoneSameInstant(WIB).toLocalDate() }.getOrNull(), today),
                SeasonPageActions(onOpenGreenhouse, { open(Over.Remove(it)) }, { id -> act { season = repository.addMembers(session, ticket, current, listOf(id)); notice = null; refresh++; onChanged(); onStartPlanting(id) } }, { open(Over.Join) },
                    { onOpenCosts(current.id) }, { onOpenSales(current.id) }, { onOpenHarvestSummary(current.id) }, exports?.let { { open(Over.Excel) } },
                    { open(if (current.open) Over.Edit() else Over.Refused("${current.name} sudah ditutup", "Nama dan tanggal bisa diubah sesudah musim dibuka kembali.")) },
                    { open(if (current.open) Over.Delete else Over.Refused("${current.name} tidak bisa dihapus", "${current.name} sudah ditutup dan punya salinan laporan. Musim yang pernah ditutup tetap disimpan.")) },
                    { act { open(Over.Close(repository.closeCheck(session, ticket, seasonId))) } }, { open(Over.Reopen) }, onOpenArchive), busy, notice)
        }
    }

    if (current == null) return
    val failed: (@Composable ColumnScope.() -> Unit)? = error?.let { text -> { BotanicalBanner(text, BannerTone.Bad) } }
    when (val shown = over) {
        Over.None -> Unit
        is Over.Edit -> FarmFullScreenDialog(onDismissRequest = {}) {
            var draft by rememberSaveable(current.id, stateSaver = SeasonDraftSaver) { mutableStateOf(SeasonDraft(current.name, current.startDate.toString())) }
            var problems by remember { mutableStateOf(emptyMap<String, String>()) }
            var asking by remember { mutableStateOf(false) }
            val changed = draft.name.trim() != current.name || draft.start != current.startDate.toString()
            fun back() { if (busy) return; if (shown.reviewing) open(Over.Edit()) else if (changed) asking = true else dismiss() }
            BackHandler { back() }
            SeasonForm(current, draft, null, if (shown.reviewing) 2 else 1, problems, error, busy, ::back, {
                if (shown.reviewing) write { repository.update(session, ticket, current, draft.name.trim(), LocalDate.parse(draft.start), current.notes) }
                else { problems = seasonProblems(draft, known.orEmpty(), current.id); if (problems.isEmpty()) if (changed) open(Over.Edit(true)) else dismiss() }
            }) { draft = it; problems = emptyMap() }
            if (asking) BotanicalDialog(DISCARD_TITLE, DISCARD_TEXT, "Buang", "Lanjut mengisi", { asking = false; dismiss() }, { asking = false })
        }
        Over.Join -> JoinSheet(current.name, others, emptySet(), busy, error, ::dismiss) { ids -> write { repository.addMembers(session, ticket, current, ids) } }
        is Over.Remove -> BotanicalDialog("Keluarkan ${shown.house.name} dari ${current.name}?", "Greenhouse ini tidak lagi ikut musim. Pekerja tidak bisa mencatat di sana sampai dimasukkan ke musim lagi.", "Keluarkan", "Kembali",
            { write { repository.removeMember(session, ticket, current, shown.house.id) } }, ::dismiss, "farm-season-remove-dialog", "farm-season-remove-confirm", bg = botanical.terra, ink = botanical.onTerra, busy = busy, content = failed)
        is Over.Close -> if (shown.confirming) BotanicalDialog("Tutup ${current.name}?", "Angka musim dibekukan menjadi laporan. Catatan baru untuk GH di musim ini ditolak sampai musim dibuka kembali.", "Tutup musim", "Kembali",
            { write({ closeNotes = "" }) { repository.close(session, ticket, current, closeNotes.trim().ifEmpty { null }) } }, { if (!busy) open(shown.copy(confirming = false)) }, "farm-season-close-dialog", "farm-season-close-confirm", icon = Glyph.Musim, bg = botanical.terra, ink = botanical.onTerra, busy = busy, content = failed)
        Over.Reopen -> BotanicalDialog("Buka kembali musim?", "Catatan bisa ditambah lagi. Salinan laporan yang sudah dibuat tetap tersimpan, dan salinan baru dibuat saat musim ditutup lagi.", "Buka kembali", "Kembali",
            { write { repository.reopen(session, ticket, current, null) } }, ::dismiss, "farm-season-reopen-dialog", "farm-season-reopen-confirm", icon = Glyph.Musim, bg = botanical.sky, ink = botanical.onSky, danger = false, busy = busy, content = failed)
        Over.Delete -> BotanicalDialog("Hapus ${current.name}?", "Belum ada GH yang semai atau catatan di musim ini. GH anggotanya kembali belum ikut musim. Tindakan ini tidak bisa dibatalkan.".takeIf { FarmSeasonRules.canDelete(current) && current.members.all { it.groups.isEmpty() } }
            ?: "Musim hanya terhapus bila belum ada catatan di dalamnya. Tindakan ini tidak bisa dibatalkan.", "Hapus musim", "Kembali", {
                act {
                    when (val outcome = repository.delete(session, ticket, current.id, current.version)) {
                        DeleteOutcome.Deleted -> { open(Over.None); onChanged(); onBack() }
                        is DeleteOutcome.InUse -> open(Over.Refused("${current.name} tidak bisa dihapus", "${current.name} sudah dipakai: ada GH yang semai atau catatan di musim ini. Tutup musim bila sudah selesai."))
                        is DeleteOutcome.Failed -> error = outcome.message
                    }
                }
            }, ::dismiss, "farm-season-delete-dialog", "farm-season-delete-confirm", bg = botanical.terra, ink = botanical.onTerra, busy = busy, content = failed)
        is Over.Refused -> BotanicalDialog(shown.title, shown.text, "Mengerti", "Kembali", ::dismiss, ::dismiss, "farm-season-refused", "farm-season-refused-ok", bg = botanical.terra, ink = botanical.onTerra, danger = false)
        Over.Excel -> if (exports != null) SeasonExportFlow(session, ticket, exports, listOf(FarmSeasonTotals(current.id, current.name, current.startDate, current.open, current.members.size, null, null, null, current.salesAmount, BigDecimal.ZERO)), current.id,
            { mapOf(current.id to current.closedAt) }) { open(Over.None) }
    }
}

/** Masukkan beberapa GH: the pick and its Ringkasan in one sheet. Also used from the Beranda for one greenhouse. */
@Composable
internal fun JoinSheet(season: String, choices: List<Pair<String, String>>, initial: Set<String>, busy: Boolean, error: String?, close: () -> Unit, save: (List<String>) -> Unit) {
    var picked by remember { mutableStateOf(initial.filter { id -> choices.any { it.first == id } }.toSet()) }
    var reviewing by remember { mutableStateOf(false) }
    BotanicalSheet(busy, close) {
        // Screen order, not tap order, so a retry with the same picks sends the same list.
        JoinBody(season, choices, picked, reviewing, busy, error, close, { picked = it }, { reviewing = true }, { reviewing = false }) { save(choices.map { it.first }.filter { it in picked }) }
    }
}
