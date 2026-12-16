package com.inofarm.jogja.feature.farmseason

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.DISCARD_TEXT
import com.inofarm.jogja.feature.DISCARD_TITLE
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

internal val SeasonDraftSaver = listSaver<SeasonDraft, String>({ listOf(it.name, it.start) + it.houses }, { SeasonDraft(it[0], it[1], it.drop(2)) })

private val spaces = Regex("\\s+")
private fun collapse(text: String) = text.trim().replace(spaces, " ")

/** Problems of the typed season by field; [selfId] is the season being changed. */
internal fun seasonProblems(draft: SeasonDraft, known: List<FarmSeason>, selfId: String?): Map<String, String> = buildMap {
    FarmSeasonRules.nameError(draft.name, known, selfId)?.let { put("name", it) }
    FarmSeasonRules.startError(draft.start)?.let { put("start", it) }
    if (selfId == null) FarmSeasonRules.selectionError(draft.houses.toSet())?.let { put("greenhouses", it) }
}

/** "Musim 5" after Musim 4; the manager may type any other name. */
internal fun nextSeasonName(known: List<FarmSeason>): String = "Musim ${(known.mapNotNull { Regex("""^Musim (\d{1,4})\b""", RegexOption.IGNORE_CASE).find(it.name.trim())?.groupValues?.get(1)?.toIntOrNull() }.maxOrNull() ?: 0) + 1}"

/**
 * Buat musim in two steps: the fields, then Ringkasan. Saving waits for the server. The season id is made once per form,
 * so a retry with the same values sends the same operation (see [FarmSeasonRepository]). Host it full screen.
 */
@Composable
internal fun CreateFarmSeasonScreen(
    session: FinanceSession, ticket: Long, repository: FarmSeasonRepository, greenhouses: List<JSONObject>, seasons: List<FarmSeason>, preselected: Set<String>, onClose: () -> Unit, onSaved: (FarmSeason) -> Unit,
    admin: com.inofarm.jogja.feature.admin.AdminRepository? = null, onGreenhousesChanged: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val id = rememberSaveable { UUID.randomUUID().toString() }
    // A conflict reloads the list, so the form keeps its own copy of the seasons it checks against.
    var known by remember(seasons) { mutableStateOf(seasons) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var created by rememberSaveable { mutableStateOf(listOf<String>()) }
    // Keep confirmed rows selectable while the context refresh is still in flight.
    val available = remember(greenhouses, created) { (greenhouses + created.map { JSONObject(it) }).distinctBy { it.getString("id") } }
    val choices = remember(available, known) { FarmSeasonRules.choices(available, known).filter { it.enabled }.map { it.id to it.name } }
    val start = remember { SeasonDraft(nextSeasonName(seasons), LocalDate.now(ActivityDraft.WIB).toString(), preselected.filter { gh -> choices.any { it.first == gh } }) }
    var draft by rememberSaveable(stateSaver = SeasonDraftSaver) { mutableStateOf(start) }
    var step by rememberSaveable { mutableIntStateOf(1) }
    var problems by remember { mutableStateOf(emptyMap<String, String>()) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    // Set when the server already held this season with other values: the manager is told before it opens.
    var kept by remember { mutableStateOf<FarmSeason?>(null) }

    if (adding && admin != null) com.inofarm.jogja.feature.admin.GreenhouseWizardHost(session, admin, onGreenhousesChanged, onOpenGreenhouse = {}, onRecord = {}, onClose = { adding = false }, houseNames = available.map { it.optString("name") },
        onGreenhouseSaved = { gh, label ->
            created = created + JSONObject().put("id", gh).put("name", label).toString()
            draft = draft.copy(houses = draft.houses + gh); problems = problems - "greenhouses"; adding = false
        })

    fun save() {
        if (busy) return
        busy = true; message = null
        // Screen order, not tap order, so a retry with the same picks sends the same list.
        val ids = choices.map { it.first }.filter { it in draft.houses }
        scope.launch {
            try {
                val saved = repository.create(session, ticket, id, draft.name, LocalDate.parse(draft.start), null, ids)
                val same = collapse(saved.name) == collapse(draft.name) && saved.startDate.toString() == draft.start && saved.members.map { it.greenhouseId }.toSet() == ids.toSet()
                if (same) onSaved(saved) else kept = saved
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                val taken = FarmSeasonErrors.nameTaken(failure); val conflict = FarmSeasonErrors.greenhouseConflict(failure)
                if (taken || conflict) {
                    runCatching { repository.list(session, ticket) }.onSuccess { fresh ->
                        known = fresh.seasons
                        val free = FarmSeasonRules.choices(available, fresh.seasons).filter { it.enabled }.map { it.id }
                        draft = draft.copy(houses = draft.houses.filter { it in free })
                    }
                    step = 1; problems = mapOf((if (taken) "name" else "greenhouses") to FarmSeasonErrors.message(failure))
                } else message = farmSeasonFailure(failure)
            } finally { busy = false }
        }
    }

    fun back() { if (busy) return; message = null; if (step == 2) step = 1 else if (draft != start) asking = true else onClose() }
    BackHandler { back() }
    Box(Modifier.fillMaxSize().background(botanical.background).safeDrawingPadding().imePadding()) {
        SeasonForm(null, draft, choices, step, problems, message, busy, ::back, {
            if (step == 2) save() else { problems = seasonProblems(draft, known, null); if (problems.isEmpty()) step = 2 }
        }, if (admin == null) null else ({ adding = true })) { draft = it; problems = emptyMap() }
    }
    if (asking) BotanicalDialog(DISCARD_TITLE, DISCARD_TEXT, "Buang", "Lanjut mengisi", { asking = false; onClose() }, { asking = false })
    kept?.let { stored -> BotanicalDialog("Musim ini sudah tersimpan", "Penyimpanan sebelumnya sudah masuk sebagai ${stored.name}, mulai ${dateLabel(stored.startDate)}, dengan ${stored.members.size} greenhouse. Isian terakhir tidak disimpan. Ubah dari halaman musim bila perlu.",
        "Lihat musim", "Tutup", { kept = null; onSaved(stored) }, { kept = null; onSaved(stored) }, "farm-season-kept", "farm-season-kept-open", bg = botanical.sky, ink = botanical.onSky, danger = false) }
}
