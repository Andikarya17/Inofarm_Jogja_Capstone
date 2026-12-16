package com.inofarm.jogja.feature.farmseason

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.inofarm.jogja.core.design.FarmOption
import com.inofarm.jogja.core.design.FarmPicker
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.FinanceDestination
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Where the manager is among the farm season screens on the Beranda tab: the season page, a frozen copy over it, and
 * Buat musim. [from] is the season to return to after a greenhouse page opened from it.
 */
internal data class FarmSeasonNav(
    val open: String? = null,
    val archive: String? = null,
    val create: Boolean = false,
    val createFor: String? = null,
    val from: String? = null,
    /** Ringkasan panen of this farm season, over the season page (Fase 4). */
    val harvest: String? = null,
    /** Laporan musim: the list of closed farm seasons (Fase 3); a frozen copy opened from it returns here. */
    val reports: Boolean = false,
    /** The frozen copy the season page was opened from (Buka halaman musim, QA 10 Dec 2026); Back returns to it. */
    val fromArchive: String? = null,
) {
    /** The season page or a frozen copy; these replace the Beranda inside the shell. */
    val pageDestination: FinanceDestination?
        get() = when {
            archive != null -> FinanceDestination.Page("farm-season-archive")
            harvest != null -> FinanceDestination.Page("farm-harvest-summary")
            open != null -> FinanceDestination.Page("farm-season")
            reports -> FinanceDestination.Page("season-report-list")
            else -> null
        }

    /** The top-most farm season screen. Buat musim is a full-screen dialog over the shell, so it is not a [pageDestination]. */
    val destination: FinanceDestination? get() = if (create) FinanceDestination.Form("farm-season") else pageDestination

    val pageOpen: Boolean get() = pageDestination != null

    fun openSeason(id: String) = FarmSeasonNav(open = id)
    fun openArchive(id: String) = copy(archive = id)
    /** From a frozen copy to its farm season's page; Back from the page shows the copy again. */
    fun openSeasonFromArchive(id: String) = copy(open = id, archive = null, harvest = null, fromArchive = archive)
    fun openHarvest(id: String) = copy(harvest = id)
    fun openReports() = FarmSeasonNav(reports = true)
    fun startCreate(greenhouseId: String? = null) = copy(create = true, createFor = greenhouseId)
    fun saved(seasonId: String) = FarmSeasonNav(open = seasonId)

    /** Leaving for a greenhouse page: the season page closes and is remembered for the way back. */
    fun openGreenhouse() = FarmSeasonNav(from = open)
    fun backFromGreenhouse() = FarmSeasonNav(open = from)
    /** A greenhouse page opened from anywhere but the season page has no season page to return to. */
    fun openedElsewhere() = if (from != null) FarmSeasonNav() else this

    fun back(): FarmSeasonNav = when {
        create -> copy(create = false, createFor = null)
        archive != null -> copy(archive = null)
        harvest != null -> copy(harvest = null)
        open != null && fromArchive != null -> copy(open = null, archive = fromArchive, fromArchive = null)
        else -> FarmSeasonNav()
    }

    companion object {
        val Saver = listSaver<FarmSeasonNav, String?>(
            save = { listOf(it.open, it.archive, it.create.toString(), it.createFor, it.from, it.harvest, it.reports.toString(), it.fromArchive) },
            restore = { FarmSeasonNav(it[0], it[1], it[2] == "true", it[3], it[4], it.getOrNull(5), it.getOrNull(6) == "true", it.getOrNull(7)) },
        )
    }
}

/** Where the manager is on the Beranda tab: a greenhouse page ([greenhouse]) and the season screens. */
internal data class BerandaPlace(val greenhouse: String?, val nav: FarmSeasonNav) {
    /** System Back: a frozen copy, then the season page, then a greenhouse page; null when Back leaves the Beranda tab. */
    fun back(): BerandaPlace? = when {
        nav.pageOpen -> copy(nav = nav.back())
        greenhouse != null -> BerandaPlace(null, nav.backFromGreenhouse())
        else -> null
    }
}

/**
 * "Masukkan" on a Beranda row of a greenhouse outside every running season: with one running season the Tambah
 * greenhouse sheet opens for it with this greenhouse ticked; with more, the manager picks the season first.
 */
@Composable
internal fun AddToSeasonFlow(
    session: FinanceSession,
    ticket: Long,
    repository: FarmSeasonRepository,
    greenhouseId: String,
    seasons: List<FarmSeason>,
    greenhouses: List<JSONObject>,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    val running = seasons.filter { it.open }
    var picked by rememberSaveable(greenhouseId) { mutableStateOf(running.singleOrNull()?.id) }
    // Kept while the request runs, so a retry sends the same season version and values.
    val season = running.firstOrNull { it.id == picked }
    if (season == null) {
        FarmPicker(
            title = "Masukkan ke musim mana?",
            options = running.map { FarmOption(it.id, it.name) },
            selected = "",
            optionTag = { "farm-season-pick-$it" },
            onDismiss = onDismiss,
            onSelect = { picked = it },
            sheet = true,
            emptyMessage = "Belum ada musim berjalan. Buat musim dulu.",
        )
        return
    }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun addTo(ids: Set<String>) {
        if (busy) return
        busy = true; error = null
        scope.launch {
            try {
                repository.addMembers(session, ticket, season, ids.toList())
                onChanged()
                onDismiss()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = farmSeasonFailure(failure)
                // The list behind the sheet is stale after a conflict; reading it again updates the choices.
                if (FarmSeasonErrors.greenhouseConflict(failure) ||
                    (failure as? com.inofarm.jogja.core.network.FinanceApiFailure)?.code == "version_conflict") onChanged()
            } finally {
                busy = false
            }
        }
    }
    JoinSheet(season.name, remember(greenhouses, seasons, season) { FarmSeasonRules.choices(greenhouses, seasons, season).filter { it.enabled }.map { it.id to it.name } }, setOf(greenhouseId), busy, error, { if (!busy) onDismiss() }) { ids -> addTo(ids.toSet()) }
}
