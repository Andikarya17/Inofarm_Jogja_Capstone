package com.inofarm.jogja.feature.admin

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

/** The "Nanti saja" chip: the new greenhouse is saved without a season and without sowing. */
private const val LATER = "later"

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

    fun greenhouseNameError(name: String): String? = when {
        name.isBlank() -> "Isi nama greenhouse."
        name.trim().length > 150 -> "Nama maksimal 150 karakter."
        else -> null
    }

    /** One planting per variety, 1 or 2 varieties (Inofarm 2.4). [varieties] holds name to plant count. */
    fun plantingErrors(varieties: List<Pair<String, String>>, sowing: String, transplant: String): Map<String, String> = buildMap {
        varieties.forEachIndexed { index, (name, population) ->
            when {
                name.isBlank() -> put("variety$index", "Isi nama varietas.")
                name.trim().length > 150 -> put("variety$index", "Nama maksimal 150 karakter.")
                varieties.take(index).any { it.first.trim().equals(name.trim(), ignoreCase = true) } ->
                    put("variety$index", "Nama varietas kedua harus berbeda dari yang pertama.")
            }
            if (population.toIntOrNull()?.let { it >= 0 } != true) put("population$index", "Isi jumlah tanaman sebagai angka bulat.")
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
 * Two steps: greenhouse, then first planting (optional) with one or two varieties planted together. Each variety
 * becomes a planting group named after it, which the recording screens never show. Workers need no assignment
 * (17 Nov 2026), so there is no worker step. Each step saves as soon as the user continues, so a failure leaves
 * earlier steps intact. Operation ids are reused on retry.
 *
 * Musim kebun (30 Nov 2026): the planting goes into the season the greenhouse takes part in; this screen never creates
 * a season. A new greenhouse joins a running season chosen on step 2 ("Masukkan ke musim", or "Nanti saja" to skip
 * sowing) through [farmSeasons], the app's one shared repository. [plantIn] without a membership shows "belum masuk
 * musim": "Masukkan ke musim berjalan" offers the same season choice here, and "Buat musim baru" calls [onCreateSeason]
 * with the greenhouse id, for the host to open Buat musim with that greenhouse chosen (hidden while it is null).
 */
@Composable
fun GreenhouseWizardHost(
    session: FinanceSession,
    repository: AdminRepository,
    onChanged: () -> Unit,
    onOpenGreenhouse: (String) -> Unit,
    onRecord: (String) -> Unit,
    onClose: () -> Unit,
    /** Start planting in an existing greenhouse: only the planting step is shown. */
    plantIn: PlantIn? = null,
    farmSeasons: FarmSeasonRepository? = null,
    onCreateSeason: ((greenhouseId: String) -> Unit)? = null,
    onGreenhouseSaved: ((String, String) -> Unit)? = null,
) {
    if (session.role != UserRole.MANAGER) { LaunchedEffect(Unit) { onClose() }; return }
    val ticket = repository.vault.generation
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableIntStateOf(if (plantIn != null) 2 else 1) }
    var finished by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var fieldErrors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val today = remember { LocalDate.now(ActivityDraft.WIB).toString() }

    val ghId = rememberSaveable { plantIn?.greenhouseId ?: UUID.randomUUID().toString() }
    var ghDone by rememberSaveable { mutableStateOf(plantIn != null) }
    var name by rememberSaveable { mutableStateOf(plantIn?.name.orEmpty()) }

    // The greenhouse's own season row inside the farm season; set once the greenhouse is a member.
    var seasonId by rememberSaveable { mutableStateOf(plantIn?.seasonId) }
    var seasonName by rememberSaveable { mutableStateOf(plantIn?.seasonName.orEmpty()) }
    var seasonStart by rememberSaveable { mutableStateOf(plantIn?.seasonStart.orEmpty()) }
    // The running farm season picked on the chips, or [LATER]; null until the list has loaded.
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var joining by rememberSaveable { mutableStateOf(false) }
    var running by remember { mutableStateOf<List<FarmSeason>?>(null) }
    var seasonsFailed by remember { mutableStateOf(false) }
    var reloadSeasons by remember { mutableIntStateOf(0) }
    val varietyIds = rememberSaveable { listOf(UUID.randomUUID().toString(), UUID.randomUUID().toString()) }
    val groupIds = rememberSaveable { listOf(UUID.randomUUID().toString(), UUID.randomUUID().toString()) }
    var varietyDone by rememberSaveable { mutableStateOf(listOf(false, false)) }
    var groupDone by rememberSaveable { mutableStateOf(listOf(false, false)) }
    var periodDone by rememberSaveable { mutableStateOf(false) }
    var names by rememberSaveable { mutableStateOf(listOf("", "")) }
    var populations by rememberSaveable { mutableStateOf(listOf("", "")) }
    var twoVarieties by rememberSaveable { mutableStateOf(false) }
    var sowing by rememberSaveable { mutableStateOf(today) }
    var transplant by rememberSaveable { mutableStateOf("") }
    val scroll = rememberScrollState()
    LaunchedEffect(error) { if (error != null) scroll.animateScrollTo(0) }
    LaunchedEffect(step) { fieldErrors = emptyMap() }
    // A rejected step answers with the same short buzz as the other manager forms (UI audit 28 Nov 2026, U2).
    val haptics = com.inofarm.jogja.core.design.rememberFarmHaptics()
    LaunchedEffect(fieldErrors.isNotEmpty()) { if (fieldErrors.isNotEmpty()) haptics.reject() }

    val operations = remember { mutableMapOf<String, JSONObject>() }

    // Running farm seasons for the chips; only read while the greenhouse still needs a season.
    // The state writes stay on the main thread: a test's effect dispatcher can resume on the IO thread, and a write from
    // there may not schedule a recomposition.
    LaunchedEffect(reloadSeasons, seasonId == null) { withContext(Dispatchers.Main.immediate) {
        if (seasonId != null) return@withContext
        val repository = farmSeasons ?: run { running = emptyList(); return@withContext }
        seasonsFailed = false
        val list = try { repository.list(session, ticket).seasons.filter { it.open } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { seasonsFailed = true; repository.runCatching { cached(session, ticket)?.seasons?.filter { it.open } }.getOrNull() }
        running = list.orEmpty()
        if (chosen == null || (chosen != LATER && running.orEmpty().none { it.id == chosen }))
            chosen = running.orEmpty().firstOrNull()?.id ?: if (plantIn == null) LATER else null
    } }

    // An operation is reused only while its payload is identical (a lost-response retry); edited fields get a fresh one.
    suspend fun send(form: AdminForm, password: String = ""): JSONObject? {
        val key = form.id + "|" + form.payload(password).toString()
        val operation = operations.getOrPut(key) { repository.buildOperation(session, ticket, form, password) }
        return try {
            repository.sendOperation(session, ticket, form, operation)
        } catch (failure: FinanceApiFailure) {
            if (failure.code == "entity_exists") null else throw failure
        }
    }

    fun run(label: String, work: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null; progress = label
        scope.launch(Dispatchers.Main.immediate) {
            try { work() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: JoinFailure) { error = failure.text }
            catch (failure: Exception) {
                error = if (failure is java.io.IOException) "Tidak ada koneksi. Isian tetap di layar; coba lagi." else userMessage(failure)
            }
            finally { onChanged(); busy = false; progress = null }
        }
    }

    fun saveGreenhouse() {
        val problem = WizardRules.greenhouseNameError(name)
        fieldErrors = if (problem != null) mapOf("name" to problem) else emptyMap()
        if (problem != null) return
        if (ghDone) { step = 2; return }
        run("Menyimpan greenhouse…") {
            send(AdminForm(AdminResource.GREENHOUSE, id = ghId, values = mapOf("name" to name.trim())))
            ghDone = true
            if (onGreenhouseSaved != null) onGreenhouseSaved(ghId, name.trim()) else step = 2
        }
    }

    val count = if (twoVarieties) 2 else 1
    // Joins the chosen running season. A lost response is recovered by reading the season back: already_member then
    // means the earlier attempt went through.
    suspend fun join(repository: FarmSeasonRepository, season: FarmSeason) {
        progress = "Memasukkan ke ${season.name}…"
        val joined = try { repository.addMembers(session, ticket, season, listOf(ghId)) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                if ((failure as? FinanceApiFailure)?.code == "already_member") repository.show(session, ticket, season.id)
                else {
                    if ((failure as? FinanceApiFailure)?.code in setOf("version_conflict", "greenhouse_in_open_season", "farm_season_closed")) reloadSeasons++
                    throw JoinFailure(if (failure is java.io.IOException) "Butuh koneksi internet untuk menyimpan musim." else FarmSeasonErrors.message(failure))
                }
            }
        val member = joined.members.firstOrNull { it.greenhouseId == ghId && it.open }
            ?: throw JoinFailure("Greenhouse belum tercatat di ${joined.name}. Muat ulang lalu coba lagi.")
        seasonId = member.seasonId; seasonName = joined.name; seasonStart = joined.startDate.toString()
    }

    fun savePlanting() {
        // Only "Nanti saja" saves without sowing; anything typed is never dropped while the season list is still loading.
        if (seasonId == null && plantIn == null && chosen == LATER) { finished = true; return }
        val target = running.orEmpty().firstOrNull { it.id == chosen }
        val problems = WizardRules.plantingErrors((0 until count).map { names[it] to populations[it] }, sowing, transplant) +
            (if (seasonId == null && target == null) mapOf("season" to if (running == null) "Daftar musim masih dimuat. Tunggu sebentar lalu simpan lagi."
                else "Pilih musim untuk greenhouse ini.") else emptyMap())
        fieldErrors = problems
        if (problems.isNotEmpty()) return
        run("Menyimpan semai…") {
            if (seasonId == null) join(farmSeasons ?: throw JoinFailure("Daftar musim belum terbaca. Tutup lalu buka lagi."), target!!)
            val season = seasonId!!
            for (index in 0 until count) {
                val name = names[index].trim()
                if (!varietyDone[index]) {
                    progress = "Menyimpan varietas $name…"
                    send(AdminForm(AdminResource.VARIETY, id = varietyIds[index], values = mapOf("greenhouse_id" to ghId, "name" to name)))
                    varietyDone = varietyDone.toMutableList().also { it[index] = true }
                }
                if (!groupDone[index]) {
                    // The planting group carries the variety's name; recording screens show varieties, not groups.
                    send(AdminForm(AdminResource.GROUP, id = groupIds[index], values = mapOf("season_id" to season, "variety_id" to varietyIds[index],
                        "name" to name, "population" to populations[index].trim(), "sowing_date" to sowing, "transplant_date" to transplant)))
                    groupDone = groupDone.toMutableList().also { it[index] = true }
                }
            }
            if (!periodDone) {
                progress = "Menetapkan semai saat ini…"
                val version = repository.options(session, ticket, "greenhouses", null).firstOrNull { it.getString("id") == ghId }
                    ?.getLong("version") ?: error("Greenhouse belum muncul di daftar. Perbarui lalu coba lagi.")
                val operation = operations.getOrPut("period|$version|${groupIds[0]}") { repository.designateOperation(session, ticket, ghId, version, groupIds[0]) }
                repository.sendDesignation(session, ticket, ghId, operation)
                periodDone = true
            }
            finished = true
        }
    }

    // Once the greenhouse is saved, leaving goes to the finish screen so the manager sees it already exists.
    val close: () -> Unit = { if (!busy) { if (ghDone && !finished && plantIn == null) finished = true else onClose() } }
    FarmFullScreenDialog(onDismissRequest = close) {
        BackHandler { if (!busy) { if (finished) onClose() else if (step > 1 && plantIn == null) step-- else close() } }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            CompositionLocalProvider(LocalCanopyForm provides true) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = FarmSpace.Page)) {
                // Close sits at the start like every manager form (UI audit 28 Nov 2026, U3).
                Row(Modifier.fillMaxWidth().padding(top = FarmSpace.Small), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FarmSpace.Small)) {
                    val title = if (plantIn != null) "Mulai semai" else "Tambah greenhouse"
                    IconButton(onClick = close, enabled = !busy) { com.inofarm.jogja.core.design.FarmControlIcon(com.inofarm.jogja.core.design.FarmIcon.Close, "Tutup $title") }
                    Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                }
                Column(Modifier.weight(1f).verticalScroll(scroll).padding(vertical = FarmSpace.Medium),
                    verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                    androidx.compose.animation.AnimatedContent(finished, label = "Wizard selesai", transitionSpec = {
                        androidx.compose.animation.fadeIn(tween(FarmMotion.State, delayMillis = FarmMotion.TabExit)) togetherWith
                            androidx.compose.animation.fadeOut(tween(FarmMotion.TabExit))
                    }) { done ->
                    Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                    if (done) {
                        Text("Greenhouse siap dicatat", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                        Text(name.trim(), style = MaterialTheme.typography.titleMedium)
                        val planted = (0 until count).filter { groupDone[it] }.map { names[it].trim() }
                        Text(if (periodDone) "Mulai semai ${planted.joinToString(" dan ")}. Semua pekerja sudah bisa mencatat di sini."
                            else "Belum mulai semai. Mulai semai dari halaman greenhouse sebelum mencatat.", style = MaterialTheme.typography.bodyMedium)
                        if (periodDone) Button(onClick = { onRecord(ghId) }, shape = FarmShape.Control,
                            modifier = Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).testTag("wizard-record")) { Text("Catat kegiatan") }
                        OutlinedButton(onClick = { onOpenGreenhouse(ghId) }, shape = FarmShape.Control,
                            modifier = Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).testTag("wizard-open")) { Text("Ke greenhouse") }
                    } else {
                        if (plantIn == null && onGreenhouseSaved == null) FarmStepIndicator(step, listOf("1 · Greenhouse", "2 · Musim dan semai"))
                        // Mockup Wizard: the step bar alone says where the manager is; the step line stays for TalkBack as an announcement.
                        if (onGreenhouseSaved == null) Text(if (plantIn != null) name.trim() else if (step == 1) "Langkah 1 dari 2" else "Langkah 2 dari 2 · bisa dilewati",
                            Modifier.testTag("wizard-step").semantics { liveRegion = LiveRegionMode.Polite }
                                .then(if (plantIn == null) Modifier.size(1.dp).alpha(0f) else Modifier),
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        progress?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                        error?.let { Notice(it, true) }
                        // Forward slides in from the end, Kembali from the start: the same shared axis as the shell.
                        androidx.compose.animation.AnimatedContent(step, label = "Langkah wizard", transitionSpec = {
                            val direction = if (targetState > initialState) 1 else -1
                            val enter = tween<androidx.compose.ui.unit.IntOffset>(FarmMotion.Depth, easing = FarmMotion.EmphasizedDecelerate)
                            val exit = tween<androidx.compose.ui.unit.IntOffset>((FarmMotion.Depth * FarmMotion.DepthExitShare).toInt(), easing = FarmMotion.EmphasizedAccelerate)
                            (androidx.compose.animation.slideInHorizontally(enter) { (it * 0.08f).toInt() * direction } +
                                androidx.compose.animation.fadeIn(tween(FarmMotion.Depth, easing = FarmMotion.EmphasizedDecelerate))) togetherWith
                                (androidx.compose.animation.slideOutHorizontally(exit) { -(it * 0.08f).toInt() * direction } +
                                    androidx.compose.animation.fadeOut(tween((FarmMotion.Depth * FarmMotion.DepthExitShare).toInt(), easing = FarmMotion.EmphasizedAccelerate)))
                        }) { shown ->
                        Column(verticalArrangement = Arrangement.spacedBy(FarmSpace.Medium)) {
                        when (shown) {
                            1 -> {
                                // One name, said once: the step bar already reads "Greenhouse" (UI audit 28 Nov 2026, U3).
                                if (ghDone) FarmInfoCard { Text("Greenhouse ${name.trim()} sudah tersimpan.", style = MaterialTheme.typography.bodyMedium) }
                                FarmFormSection("Greenhouse baru", com.inofarm.jogja.feature.sectionStatus(listOf("name"), fieldErrors, name.isNotBlank()),
                                    FarmIcon.Greenhouse, FarmTone.Good, "Wajib") {
                                    FinanceField("Nama greenhouse", name, { name = it }, "wizard-name", fieldErrors["name"], enabled = !busy && !ghDone,
                                        hint = "Dipakai di semua daftar dan laporan, misalnya GH6.")
                                }
                                // Saved at "Simpan dan lanjut", so the note says when, not "saat selesai" (the mockup's wording).
                                if (plantIn == null && !ghDone) com.inofarm.jogja.feature.FarmInfoNote(
                                    if (onGreenhouseSaved != null) "Greenhouse langsung tersimpan dan dipilih untuk musim ini. Perlu internet."
                                    else "Perlu internet. Greenhouse disimpan saat Anda menekan Simpan dan lanjut. Langkah musim dan semai boleh dilewati.")
                            }
                            else -> {
                                val outside = plantIn != null && seasonId == null && !joining
                                val skipped = plantIn == null && seasonId == null && chosen == LATER
                                val saved = (0 until count).filter { groupDone[it] }.takeIf { it.isNotEmpty() }?.joinToString(" dan ") { names[it].trim() }
                                if (saved != null) FarmInfoCard { Text("$saved sudah tersimpan.", style = MaterialTheme.typography.bodyMedium) }
                                when {
                                    // Mockup MulaiSemai (GH5): the greenhouse is in no running season, so there is nothing to sow into yet.
                                    outside -> KelolaCard(Modifier.testTag("wizard-outside-season")) {
                                        Column(Modifier.padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                            FarmIconTile(FarmIcon.AlertTriangle, tone = FarmTone.Amber, size = 52.dp)
                                            Text("Greenhouse ini belum masuk musim", Modifier.semantics { heading() },
                                                style = MaterialTheme.typography.titleLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                            Text("Masukkan ke musim berjalan atau buat musim baru.", style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            if (running.orEmpty().isNotEmpty()) Button(onClick = { joining = true; if (chosen == null) chosen = running!!.first().id },
                                                shape = FarmShape.Control, modifier = Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).testTag("wizard-join-season")) {
                                                Text("Masukkan ke musim berjalan", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                            }
                                            if (onCreateSeason != null) OutlinedButton(onClick = { onCreateSeason(ghId) }, shape = FarmShape.Control,
                                                modifier = Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).testTag("wizard-create-season")) {
                                                Text("Buat musim baru", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                                            }
                                            // Holds the place of "Masukkan ke musim berjalan" until the season list answers.
                                            if (running == null && !seasonsFailed) com.inofarm.jogja.core.design.FarmSkeleton("Memuat musim berjalan…",
                                                tag = "wizard-seasons-loading") {
                                                com.inofarm.jogja.core.design.SkeletonBlock(FarmSpace.Touch, shape = FarmShape.Control)
                                            }
                                            if (seasonsFailed && running.orEmpty().isEmpty()) TextButton(onClick = { reloadSeasons++ },
                                                modifier = Modifier.heightIn(min = FarmSpace.Touch)) { Text("Daftar musim belum terbaca. Coba lagi") }
                                        }
                                    }
                                    // Mockup MulaiSemai (GH4): the season the greenhouse takes part in, instead of the old name and start fields.
                                    seasonId != null -> Box(Modifier.testTag("wizard-season")) {
                                        FarmContextStrip(seasonName.ifBlank { "Musim berjalan" },
                                            listOfNotNull(seasonStart.takeIf { it.isNotBlank() }?.let { "Mulai ${FarmFormat.date(it)}" }, "${name.trim()} ikut musim ini").joinToString(" · "),
                                            null, FarmIcon.Calendar)
                                    }
                                    // Mockup WizardGH step 2: the running seasons to join, and "Nanti saja" to save the greenhouse without sowing.
                                    // No "Lengkap" mark: a chip is always chosen, so only a missing choice is worth flagging (mockup WizardGH).
                                    else -> FarmFormSection("Masukkan ke musim", com.inofarm.jogja.feature.sectionStatus(listOf("season"), fieldErrors, false),
                                        FarmIcon.Calendar, FarmTone.Neutral, null) {
                                        val options = running.orEmpty().map { JSONObject().put("id", it.id).put("name", it.name) } +
                                            (if (plantIn == null) listOf(JSONObject().put("id", LATER).put("name", "Nanti saja")) else emptyList())
                                        com.inofarm.jogja.core.design.FarmChoiceChips("Musim", chosen, options, "wizard-season", loading = running == null,
                                            error = fieldErrors["season"], showLabel = false) { if (!busy) { chosen = it; fieldErrors = fieldErrors - "season" } }
                                        when {
                                            seasonsFailed && running.orEmpty().isEmpty() -> TextButton(onClick = { reloadSeasons++ }, enabled = !busy,
                                                modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("wizard-season-retry")) { Text("Daftar musim belum terbaca. Coba lagi") }
                                            running?.isEmpty() == true -> Text("Belum ada musim yang berjalan. Pilih Nanti saja, lalu buat musim dari Beranda.",
                                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            skipped -> Text("Greenhouse disimpan tanpa musim dan tanpa semai. Masukkan ke musim nanti dari Beranda.",
                                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                                if (!outside && !skipped) {
                                val planted = groupDone.any { it }
                                // Mockup Wizard step 2: dates side by side and the varieties in one "Semai dan varietas" section.
                                val keys = listOf("sowing", "transplant") + (0 until count).flatMap { listOf("variety$it", "population$it") }
                                FarmFormSection("Semai dan varietas", com.inofarm.jogja.feature.sectionStatus(keys, fieldErrors,
                                    sowing.isNotBlank() && (0 until count).all { names[it].isNotBlank() && populations[it].isNotBlank() }),
                                    FarmIcon.Leaf, FarmTone.Good, "$count dari 2 varietas") {
                                    Text("Semua varietas di greenhouse ini disemai serentak.", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Box(Modifier.weight(1f)) { FinanceDateField("Tanggal semai", sowing, { sowing = it }, "wizard-sowing", fieldErrors["sowing"], enabled = !busy && !planted) }
                                        Box(Modifier.weight(1f)) { FinanceDateField("Pindah tanam (opsional)", transplant, { transplant = it }, "wizard-transplant", fieldErrors["transplant"], enabled = !busy && !planted) }
                                    }
                                    for (index in 0 until count) {
                                        val locked = busy || varietyDone[index]
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("Varietas ${index + 1}", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                            if (index == 1 && !varietyDone[1]) TextButton(onClick = { twoVarieties = false; names = listOf(names[0], ""); populations = listOf(populations[0], "") },
                                                enabled = !busy, modifier = Modifier.heightIn(min = FarmSpace.Touch).testTag("wizard-remove-variety")) { Text("Hapus") }
                                        }
                                        FinanceField("Nama varietas", names[index], { value -> names = names.toMutableList().also { it[index] = value }; fieldErrors = fieldErrors - "variety$index" },
                                            "wizard-variety-$index", fieldErrors["variety$index"], enabled = !locked)
                                        FinanceField("Jumlah tanaman", populations[index], { value -> populations = populations.toMutableList().also { it[index] = value }; fieldErrors = fieldErrors - "population$index" },
                                            "wizard-population-$index", fieldErrors["population$index"], KeyboardType.Number, enabled = !busy && !groupDone[index], suffix = "tanaman")
                                    }
                                    if (!twoVarieties && !planted) FilledTonalButton(onClick = { twoVarieties = true }, enabled = !busy,
                                        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = FarmSpace.Touch).testTag("wizard-add-variety")) {
                                        Box(Modifier.size(18.dp)) { com.inofarm.jogja.core.design.FarmControlIcon(FarmIcon.Add, null) }
                                        Spacer(Modifier.width(8.dp)); Text("Tambah varietas kedua", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                                }
                            }
                        }
                        }
                        }
                    }
                    }
                    }
                }
                if (!finished && !(step == 2 && plantIn != null && seasonId == null && !joining)) FarmFormBar("wizard-back", { if (step > 1 && plantIn == null) step-- else close() }, "wizard-next", if (onGreenhouseSaved != null) "Simpan greenhouse" else if (step == 2) "Simpan dan selesai" else "Simpan dan lanjut",
                    { if (step == 1) saveGreenhouse() else savePlanting() },
                    enabled = !busy && !(step == 2 && seasonId == null && running == null), busy = busy, saveLabel = if (step == 1 || plantIn != null) "Batal" else "Kembali", showSave = true)
            }
            }
        }
    }
}
