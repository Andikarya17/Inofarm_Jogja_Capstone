package com.inofarm.jogja.feature.admin

import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.alpha
import com.inofarm.jogja.feature.FarmFormBar
import com.inofarm.jogja.feature.FarmFormSection
import com.inofarm.jogja.feature.FarmInfoCard
import com.inofarm.jogja.feature.FarmStepIndicator
import com.inofarm.jogja.feature.LocalCanopyForm
import com.inofarm.jogja.feature.FinanceDateField
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.design.*
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import com.inofarm.jogja.core.network.FinanceApiFailure
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.FinanceField
import com.inofarm.jogja.feature.Notice
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.auth.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID
import com.inofarm.jogja.feature.farmseason.FarmSeason
import com.inofarm.jogja.feature.farmseason.FarmSeasonErrors
import com.inofarm.jogja.feature.farmseason.FarmSeasonRepository
import com.inofarm.jogja.core.design.FarmFormat
import com.inofarm.jogja.feature.FarmContextStrip

/** A join failure already worded for the manager. */
private class JoinFailure(val text: String) : Exception(text)

/**
 * Start planting in an existing greenhouse. [seasonId] is the greenhouse's open membership in a running farm season
 * (its open `seasons` row); null when the greenhouse is in no running season, and then the screen asks to put it in one
 * first. Mulai semai never creates a season (musim kebun, 30 Nov 2026). [seasonName] is the farm season's name.
 */
data class PlantIn(val greenhouseId: String, val name: String, val seasonId: String? = null, val seasonName: String = "", val seasonStart: String = "")

/** Field checks for the "Tambah greenhouse" wizard. Kept free of Compose so they can be unit-tested. */
internal object WizardRules {
    /** Mulai semai for [greenhouse], filed under its open membership from the `seasons` feed rows, if it has one. */
    fun plantIn(greenhouse: JSONObject, seasons: List<JSONObject>): PlantIn {
        val id = greenhouse.optString("id")
        val open = seasons.firstOrNull { it.optString("greenhouse_id") == id && it.optString("status") == "open" }
        val farm = open?.takeUnless { it.isNull("farm_season_name") }?.optString("farm_season_name")?.takeIf { it.isNotBlank() }
        return PlantIn(id, greenhouse.optString("name"), open?.optString("id"), farm ?: open?.optString("name").orEmpty(),
            open?.optString("start_date").orEmpty())
    }

    /** [taken] are the other greenhouses: "GH 1" next to "GH1" is refused because the two read the same. */
    fun greenhouseNameError(name: String, taken: List<String> = emptyList()): String? = when {
        name.isBlank() -> "Isi nama greenhouse."
        name.none(Char::isLetter) -> "Nama greenhouse harus memuat huruf, tidak boleh hanya angka atau simbol."
        taken.any { key(it) == key(name) } -> "Nama ini mirip dengan ${taken.first { key(it) == key(name) }} yang sudah ada. Pakai nama lain."
        name.trim().length > 150 -> "Nama maksimal 150 karakter."
        else -> null
    }

    private fun key(name: String) = name.filterNot(Char::isWhitespace).lowercase()

    /** One planting per variety, 1 or 2 varieties (Inofarm 2.4). [varieties] holds name to plant count. */
    fun plantingErrors(varieties: List<Pair<String, String>>, sowing: String, transplant: String): Map<String, String> = buildMap {
        varieties.forEachIndexed { index, (name, population) ->
            when {
                name.isBlank() -> put("variety$index", "Isi nama varietas.")
                name.trim().length > 150 -> put("variety$index", "Nama maksimal 150 karakter.")
                varieties.take(index).any { it.first.trim().equals(name.trim(), ignoreCase = true) } ->
                    put("variety$index", "Nama varietas kedua harus berbeda dari yang pertama.")
            }
            val plants = population.trim().toIntOrNull()
            if (plants == null || plants < 1) put("population$index", "Isi jumlah tanaman ${name.trim()}.".replace(" .", "."))
            else if (plants > 100_000) put("population$index", "Populasi paling banyak 100.000 tanaman.")
        }
        val sown = runCatching { LocalDate.parse(sowing) }.getOrNull()
        if (sown == null) put("sowing", "Pilih tanggal semai dari kalender.")
        if (transplant.isNotBlank()) {
            val moved = runCatching { LocalDate.parse(transplant) }.getOrNull()
            if (moved == null) put("transplant", "Tanggal pindah tanam tidak sah.")
            else if (sown != null && moved.isBefore(sown)) put("transplant", "Tanggal pindah tidak boleh sebelum semai.")
        }
    }

}

/**
 * Tambah greenhouse (no [plantIn]) and Mulai semai ([plantIn]): one filled page and its Ringkasan each. Nothing is sent
 * before Simpan on the Ringkasan; the operations then run in order and keep their ids, so a retry after a lost
 * connection never makes a second greenhouse or planting.
 *
 * A greenhouse outside every running season picks one here before sowing; "Buat musim" calls [onCreateSeason].
 * [onGreenhouseSaved] is set by Buat musim, which adds the new greenhouse to its own list, so no season is asked.
 */
@Composable
fun GreenhouseWizardHost(
    session: FinanceSession,
    repository: AdminRepository,
    onChanged: () -> Unit,
    onOpenGreenhouse: (String) -> Unit,
    onRecord: (String) -> Unit,
    onClose: () -> Unit,
    plantIn: PlantIn? = null,
    farmSeasons: FarmSeasonRepository? = null,
    onCreateSeason: ((greenhouseId: String) -> Unit)? = null,
    onGreenhouseSaved: ((String, String) -> Unit)? = null,
    /** Variety rows of every greenhouse on the device; the chips list their names once. */
    varieties: List<JSONObject> = emptyList(),
    /** Names already taken, for the "GH 1" and "GH1" check. */
    houseNames: List<String> = emptyList(),
) {
    if (session.role != UserRole.MANAGER) { LaunchedEffect(Unit) { onClose() }; return }
    val ticket = repository.vault.generation
    val scope = rememberCoroutineScope()
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var checked by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val today = remember { LocalDate.now(ActivityDraft.WIB).toString() }
    // Ids by purpose ("house", "variety:Inthanon", "group:Inthanon"), and the steps the server has already accepted.
    val ids = rememberSaveable { HashMap<String, String>() }
    val done = rememberSaveable { HashSet<String>() }
    fun idOf(key: String) = ids.getOrPut(key) { UUID.randomUUID().toString() }
    val house = plantIn?.greenhouseId ?: idOf("house")
    var name by rememberSaveable { mutableStateOf(plantIn?.name.orEmpty()) }
    var season by rememberSaveable { mutableStateOf<String?>(null) }
    var seasonTouched by rememberSaveable { mutableStateOf(false) }
    var seasonRow by rememberSaveable { mutableStateOf(plantIn?.seasonId) }
    var picked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val plants = rememberSaveable(saver = androidx.compose.runtime.saveable.listSaver<androidx.compose.runtime.snapshots.SnapshotStateMap<String, String>, String>(
        save = { map -> map.flatMap { listOf(it.key, it.value) } },
        restore = { flat -> mutableStateMapOf<String, String>().also { map -> flat.chunked(2).forEach { map[it[0]] = it[1] } } })) { mutableStateMapOf() }
    var sowing by rememberSaveable { mutableStateOf(today) }
    var transplant by rememberSaveable { mutableStateOf("") }
    var running by remember { mutableStateOf<List<FarmSeason>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val operations = remember { mutableMapOf<String, JSONObject>() }

    // The state writes stay on the main thread: a test's effect dispatcher can resume on the IO thread, and a write from
    // there may not schedule a recomposition.
    LaunchedEffect(reload) { withContext(Dispatchers.Main.immediate) {
        val source = farmSeasons ?: run { running = emptyList(); return@withContext }
        val list = try { source.list(session, ticket).seasons.filter { it.open } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                error = "Daftar musim belum terbaca. Periksa internet, lalu buka lagi."
                source.runCatching { cached(session, ticket)?.seasons?.filter { it.open } }.getOrNull()
            }
        running = list.orEmpty()
        if (!seasonTouched || running.orEmpty().none { it.id == season }) season = running.orEmpty().firstOrNull()?.id
    } }

    // An operation is reused only while its payload is identical (a lost-response retry); edited fields get a fresh one.
    suspend fun send(step: String, form: AdminForm) {
        if (step in done) return
        val operation = operations.getOrPut(form.id + "|" + form.payload("").toString()) { repository.buildOperation(session, ticket, form, "") }
        try { repository.sendOperation(session, ticket, form, operation) }
        catch (failure: FinanceApiFailure) { if (failure.code != "entity_exists") throw failure }
        done += step
    }

    /** Joins the chosen running season. "already_member" after a lost response means the earlier attempt went through. */
    suspend fun join(target: FarmSeason) {
        val source = farmSeasons ?: throw JoinFailure("Daftar musim belum terbaca. Tutup lalu buka lagi.")
        val joined = try { source.addMembers(session, ticket, target, listOf(house)) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                if ((failure as? FinanceApiFailure)?.code == "already_member") source.show(session, ticket, target.id)
                else {
                    if ((failure as? FinanceApiFailure)?.code in setOf("version_conflict", "greenhouse_in_open_season", "farm_season_closed")) reload++
                    throw JoinFailure(if (failure is java.io.IOException) "Butuh koneksi internet untuk menyimpan musim." else FarmSeasonErrors.message(failure))
                }
            }
        seasonRow = joined.members.firstOrNull { it.greenhouseId == house && it.open }?.seasonId
            ?: throw JoinFailure("Greenhouse belum tercatat di ${joined.name}. Muat ulang lalu coba lagi.")
    }

    fun run(work: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null
        scope.launch(Dispatchers.Main.immediate) {
            try { work() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: JoinFailure) { error = failure.text }
            catch (failure: Exception) { error = if (failure is java.io.IOException) "Tidak ada koneksi. Isian tetap di layar; coba lagi." else userMessage(failure) }
            finally { onChanged(); busy = false }
        }
    }

    fun saveHouse() = run {
        send("house", AdminForm(AdminResource.GREENHOUSE, id = house, values = mapOf("name" to name.trim())))
        val target = if (onGreenhouseSaved == null) running.orEmpty().firstOrNull { it.id == season } else null
        if (target != null && seasonRow == null) join(target)
        if (onGreenhouseSaved != null) onGreenhouseSaved(house, name.trim()) else onOpenGreenhouse(house)
    }

    fun saveSowing() = run {
        if (seasonRow == null) join(running.orEmpty().firstOrNull { it.id == season } ?: throw JoinFailure("Pilih musim untuk greenhouse ini."))
        picked.forEach { raw ->
            val variety = raw.trim()
            val known = varieties.firstOrNull { it.optString("greenhouse_id") == house && it.optBoolean("active", true) && it.optString("name").trim().equals(variety, ignoreCase = true) }
            val varietyId = known?.optString("id") ?: idOf("variety:$variety").also {
                send("variety:$variety", AdminForm(AdminResource.VARIETY, id = it, values = mapOf("greenhouse_id" to house, "name" to variety))) }
            // The planting group carries the variety's name; recording screens show varieties, not groups.
            send("group:$variety", AdminForm(AdminResource.GROUP, id = idOf("group:$variety"), values = mapOf("season_id" to seasonRow!!, "variety_id" to varietyId, "name" to variety,
                "population" to plants[raw].orEmpty().trim(), "sowing_date" to sowing, "transplant_date" to transplant)))
        }
        if ("period" !in done) {
            val first = idOf("group:${picked.first().trim()}")
            val version = repository.options(session, ticket, "greenhouses", null).firstOrNull { it.getString("id") == house }?.getLong("version")
                ?: error("Greenhouse belum muncul di daftar. Perbarui lalu coba lagi.")
            repository.sendDesignation(session, ticket, house, operations.getOrPut("period|$version|$first") { repository.designateOperation(session, ticket, house, version, first) })
            done += "period"
        }
        onOpenGreenhouse(house)
    }

    val changed = if (plantIn == null) name.isNotBlank() else picked.isNotEmpty() || transplant.isNotBlank() || sowing != today
    val picks = running?.map { SeasonPick(it.id, it.name, com.inofarm.jogja.core.design.dayMonthLabel(it.startDate)) }
    FarmFullScreenDialog(onDismissRequest = {}) {
        val cancel = com.inofarm.jogja.feature.rememberEntryCancel(busy, { changed && !reviewing }, onClose)
        BackHandler(reviewing) { if (!busy) reviewing = false }
        Box(Modifier.fillMaxSize().background(com.inofarm.jogja.core.design.botanical.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).imePadding()) {
            if (plantIn != null) {
                val draft = SowDraft(name, season, picked, plants.toMap(), sowing, transplant)
                val needsSeason = seasonRow == null
                val heading = if (needsSeason) "$name · kosong" to "Mulai tanam baru" else "$name · ${plantIn.seasonName.ifBlank { "musim berjalan" }}" to
                    (runCatching { "Musim berjalan sejak ${com.inofarm.jogja.core.design.dayMonthLabel(LocalDate.parse(plantIn.seasonStart))}" }.getOrDefault("Mulai tanam baru"))
                val known = varieties.filter { it.optBoolean("active", true) }.map { it.optString("name").trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }
                val problems = if (checked) draft.errors(if (needsSeason) picks.orEmpty() else null) else emptyMap()
                if (reviewing) BotanicalSowReview(draft, heading, if (needsSeason) picks.orEmpty().firstOrNull { it.id == season }?.name.orEmpty() else plantIn.seasonName, busy, error, { reviewing = false }, ::saveSowing)
                else if (needsSeason && picks == null) com.inofarm.jogja.core.design.FarmSkeleton("Memuat musim berjalan…", Modifier.padding(20.dp), tag = "wizard-seasons-loading") {
                    com.inofarm.jogja.core.design.SkeletonRows(4, 96.dp) }
                else BotanicalSowForm(draft, heading, if (needsSeason) picks else null, known, problems, error, busy, cancel, {
                    checked = true
                    if (draft.errors(if (needsSeason) picks.orEmpty() else null).isEmpty()) { error = null; reviewing = true }
                }, onCreateSeason?.let { create -> { create(house) } }) { change ->
                    val next = change(draft)
                    if (next.season != season) seasonTouched = true
                    season = next.season; picked = next.picked; sowing = next.sowing; transplant = next.transplant
                    next.plants.forEach { (key, value) -> plants[key] = value }
                }
            } else {
                val problem = WizardRules.greenhouseNameError(name, houseNames)
                val heading = "Greenhouse baru" to if (onGreenhouseSaved == null) "Nama dan musim" else "Langsung dipilih untuk musim ini"
                val target = picks.orEmpty().firstOrNull { it.id == season }
                if (reviewing) BotanicalHouseReview("Tambah greenhouse", heading, buildList {
                    add(com.inofarm.jogja.core.design.KvRow("Nama", name.trim()))
                    if (onGreenhouseSaved == null) add(com.inofarm.jogja.core.design.KvRow("Musim", target?.let { "Masuk ${it.name}, belum semai" } ?: "Belum ikut musim"))
                    add(com.inofarm.jogja.core.design.KvRow("Varietas", "Dipilih saat mulai semai"))
                }, busy, error, { reviewing = false }, ::saveHouse)
                else BotanicalHouseForm("Tambah greenhouse", heading, name, problem.takeIf { checked }, error, busy, if (onGreenhouseSaved != null) null else picks.orEmpty(), season, cancel, {
                    checked = true
                    if (problem == null) { error = null; reviewing = true }
                }, { name = it }, { season = it; seasonTouched = true })
            }
        }
    }
}
