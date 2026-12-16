package com.inofarm.jogja.feature.harvest

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.network.FinanceApiFailure
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.admin.AdminForm
import com.inofarm.jogja.feature.admin.AdminRepository
import com.inofarm.jogja.feature.admin.AdminResource
import com.inofarm.jogja.feature.auth.userMessage
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.harvest.domain.*
import com.inofarm.jogja.feature.history.RecordText
import com.inofarm.jogja.feature.managerhome.HouseGroup
import com.inofarm.jogja.feature.rememberEntryCancel
import com.inofarm.jogja.feature.rememberShellBar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

private fun JSONObject.word(key: String) = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
private fun JSONObject.amount(key: String) = word(key)?.toBigDecimalOrNull()
private fun percent(part: BigDecimal, whole: BigDecimal): Int = if (whole.signum() <= 0) 0 else part.multiply(BigDecimal(100)).divide(whole, 0, RoundingMode.HALF_UP).toInt()
private fun fruitText(value: Long) = "${FarmFormat.number(BigDecimal(value))} buah"

/** Wording shared by the list and a group's own page. */
internal object RecapText {
    fun seasonName(context: CultivationUiState, seasonId: String?): String? = context.seasons.find { it.optString("id") == seasonId }?.let { it.word("farm_season_name") ?: it.word("name") }

    /** "Target 170 kg layak · capaian 96%", or null without a target. */
    fun target(row: RecapRow): String? = if (!row.hasTarget) null else "Target " + listOfNotNull(row.targetKg?.let { "${it.kg2()} layak" }, row.targetFruit?.let(::fruitText)).joinToString(" · ") +
        (row.targetKg?.let { " · capaian ${percent(row.saleableKg, it)}%" } ?: row.targetFruit?.let { t -> row.saleableFruit?.let { " · capaian ${percent(BigDecimal(it), BigDecimal(t))}%" } }.orEmpty())

    fun group(row: RecapRow, season: String?, closed: Boolean) = HouseGroup(row.groupId, row.title, listOfNotNull(row.greenhouse, season).joinToString(" · "), row.completed || closed, row.saleableKg, row.defectiveKg, row.unknownKg, target(row))

    private fun progress(label: String, have: BigDecimal, want: BigDecimal, unit: (BigDecimal) -> String): TargetProgress {
        val gap = want - have
        return TargetProgress(label, percent(have, want), "${unit(have)} dari target ${unit(want)}" + if (gap.signum() > 0) ", kurang ${unit(gap)}" else if (gap.signum() < 0) ", melampaui ${unit(gap.negate())}" else ", target tercapai")
    }

    /** The server compares layak fruit with the target, so that is what the second bar counts. */
    fun progress(target: JSONObject?, saleable: BigDecimal, fruit: Long?): List<TargetProgress> = if (target == null) emptyList() else listOfNotNull(
        target.amount("weight_kg")?.takeIf { it.signum() > 0 }?.let { progress("Berat layak", saleable, it, BigDecimal::kg2) },
        target.word("fruit_count")?.toLongOrNull()?.let { want -> if (fruit == null) TargetProgress("Buah layak", null, "Target ${fruitText(want)}. Jumlah buah belum diisi di catatan panen, jadi capaian belum bisa dihitung.")
            else progress("Buah layak", BigDecimal(fruit), BigDecimal(want)) { fruitText(it.toLong()) } })

    fun days(context: CultivationUiState, groups: Set<String>): List<HarvestDay> = HarvestPattern.build(context.harvests, groups.toList()).flatMap { it.days }.groupBy { it.date }.toSortedMap()
        .map { (date, rows) -> HarvestDay(date, rows.fold(BigDecimal.ZERO) { a, d -> a + d.saleableKg }, rows.fold(BigDecimal.ZERO) { a, d -> a + d.defectiveKg }) }
}

/** Rekap panen of the manager: every planting group with its result and target, by state and greenhouse. */
@Composable
internal fun HarvestRecapScreen(session: FinanceSession, ticket: Long, context: CultivationUiState, repository: HarvestRepository, syncRevision: Long, onBack: () -> Unit, onOpen: (greenhouse: String, group: String) -> Unit) {
    rememberShellBar("Rekap panen", null, "Kembali", onBack = onBack)
    var tab by rememberSaveable { mutableStateOf(RecapTab.RUNNING) }
    var house by rememberSaveable { mutableStateOf<String?>(null) }
    val loaded = remember(session.scope.key) { mutableStateMapOf<String, RecapRow>() }
    var failed by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var refresh by remember { mutableIntStateOf(0) }
    val closed = remember(context.seasons) { context.seasons.filter { it.optString("status") != "open" }.map { it.optString("id") }.toSet() }
    val houseOf = remember(context.seasons) { context.seasons.associate { it.optString("id") to it.optString("greenhouse_id") } }
    val seasonOf = remember(context.groups) { context.groups.associate { it.optString("id") to it.optString("season_id") } }
    // Groups of closed seasons are read only once Selesai or Semua asks for them.
    val toLoad = remember(context.groups, context.seasons, tab) { context.groups.filter { it.optBoolean("active", true) && (tab != RecapTab.RUNNING || it.optString("season_id") !in closed) }
        .mapNotNull { g -> houseOf[g.optString("season_id")]?.let { g.optString("id") to it } } }
    LaunchedEffect(toLoad, syncRevision, refresh, ticket) {
        loading = true
        val results = coroutineScope { toLoad.map { (group, gh) -> async {
            try { repository.progress(session, ticket, group).takeIf { it.optString("greenhouse_id") == gh }?.let(HarvestRecap::row) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { null }
        } }.awaitAll() }
        results.filterNotNull().forEach { loaded[it.groupId] = it }
        failed = toLoad.count { (group, _) -> group !in loaded }
        loading = false
    }
    val ids = toLoad.map { it.first }.toSet()
    val rows = loaded.values.filter { it.groupId in ids && (house == null || it.greenhouseId == house) }.sortedWith(compareBy({ seasonOf[it.groupId] in closed }, { it.greenhouse }, { it.title }))
        .map { RecapText.group(it, RecapText.seasonName(context, seasonOf[it.groupId]), seasonOf[it.groupId] in closed) }.filter { when (tab) { RecapTab.RUNNING -> !it.done; RecapTab.DONE -> it.done; RecapTab.ALL -> true } }
    val running = context.seasons.filter { it.optString("status") == "open" && (house == null || it.optString("greenhouse_id") == house) }
    val names = running.mapNotNull { it.word("farm_season_name") ?: it.word("name") }.distinct()
    val runningIds = running.map { it.optString("id") }.toSet()
    val days = remember(context.harvests, context.groups, runningIds) { RecapText.days(context, context.groups.filter { it.optString("season_id") in runningIds }.map { it.optString("id") }.toSet()) }
    val shown = context.greenhouses.filter { it.optBoolean("active", true) }.map { it.optString("id") to it.optString("name") }
    LaunchedEffect(shown) { if (house != null && shown.none { it.first == house }) house = null }
    val name = shown.find { it.first == house }?.second
    RecapPage(RecapView(tab, shown, house, rows, "Pola panen " + (names.singleOrNull() ?: "musim berjalan"), days, loading, failed,
        if (name != null && context.groups.none { houseOf[it.optString("season_id")] == house && it.optString("season_id") !in closed }) "$name masih kosong, belum ada kelompok tanam." else "Pilih GH atau status lain untuk melihat kelompok tanam."),
        { tab = it }, { house = it }, { id -> loaded[id]?.let { onOpen(it.greenhouseId, id) } }) { refresh++ }
}

private val TargetSaver = listSaver<HarvestTargetDraft?, String>(save = { if (it == null) emptyList() else listOf(it.kg, it.fruit, it.basis) }, restore = { if (it.isEmpty()) null else HarvestTargetDraft(it[0], it[1], it[2]) })

/** One planting group: its result, its target with progress, and marking the harvest done or open again. */
@Composable
internal fun HarvestProgressScreen(session: FinanceSession, ticket: Long, context: CultivationUiState, repository: HarvestRepository, admin: AdminRepository, group: String, syncRevision: Long,
    onBack: () -> Unit, onSync: () -> Unit, onOutbox: () -> Unit, onHarvest: (String) -> Unit, backLabel: String) {
    val row = context.groups.find { it.optString("id") == group }
    var data by remember(group) { mutableStateOf<JSONObject?>(null) }
    var transition by remember(group) { mutableStateOf<LocalRecord?>(null) }
    var loading by remember(group) { mutableStateOf(true) }
    var error by remember(group) { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var ask by rememberSaveable(group) { mutableStateOf<Boolean?>(null) }
    var note by rememberSaveable(group) { mutableStateOf("") }
    var draft by rememberSaveable(group, stateSaver = TargetSaver) { mutableStateOf<HarvestTargetDraft?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(group, syncRevision, refresh, ticket) {
        loading = true
        try { transition = repository.transitionState(session, ticket, group); data = repository.progress(session, ticket, group); error = null }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            if (failure is FinanceApiFailure && failure.status in setOf(401, 403, 404)) { data = null; transition = null }
            error = if (failure is java.io.IOException) "Tidak ada koneksi. Rekap belum bisa diperbarui." else userMessage(failure)
        } finally { loading = false }
    }
    val progress = data
    val name = progress?.optJSONObject("variety")?.word("name") ?: varietyName(context, row) ?: row?.optString("name") ?: "Kelompok tanam"
    val completion = progress?.optJSONObject("completion")
    val closed = progress != null && progress.optString("season_status") != "open"
    val done = completion != null || closed
    rememberShellBar(name, null, backLabel, badge = if (progress == null) null else if (done) "Selesai" to FarmTone.Muted else "Berjalan" to FarmTone.Good, onBack = onBack)
    if (progress == null) {
        Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (loading) FarmSkeleton("Memuat rekap kelompok…", tag = "harvest-progress-loading") { SkeletonRows(3, 168.dp) }
            else { BotanicalBanner(error ?: "Rekap belum tersedia.", BannerTone.Bad); BotanicalButton("Coba lagi", "harvest-progress-retry", modifier = Modifier.fillMaxWidth(), outline = true, compact = true) { refresh++ } }
        }
        return
    }
    val house = progress.optString("greenhouse")
    val season = RecapText.seasonName(context, progress.word("season_id")) ?: progress.optString("season")
    val totals = progress.optJSONObject("totals")
    fun kg(key: String) = totals?.optJSONObject(key)?.amount("weight_kg") ?: BigDecimal.ZERO
    fun fruit(key: String) = totals?.optJSONObject(key)?.word("fruit_count")?.toLongOrNull()
    val target = progress.optJSONObject("target")
    val records = progress.optInt("records")
    val local = transition?.takeUnless { it.syncState == SyncState.ACCEPTED }
    fun day(key: String) = progress.word(key)?.let { runCatching { dayMonthLabel(LocalDate.parse(it.take(10))) }.getOrNull() }
    val counted = listOfNotNull(fruit("saleable"), fruit("defective"), fruit("unknown")).takeIf { records > 0 && fruit("saleable") != null }?.sum()?.takeIf { it > 0 }
    fun act(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { work(); error = null }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { error = if (failure is java.io.IOException) "Tidak ada koneksi. Isian tetap di layar; coba lagi." else userMessage(failure) }
            finally { busy = false }
        }
    }
    GroupPage(GroupView(name, done, "$house · $season", "Populasi ${FarmFormat.number(BigDecimal(progress.optLong("population")))} tanaman" + day("sowing_date")?.let { " · semai $it" }.orEmpty() + day("transplant_date")?.let { " · pindah tanam $it" }.orEmpty(),
        kg("saleable"), kg("defective"), kg("unknown"), counted?.let(::fruitText) ?: "Tidak diisi", RecapText.progress(target, kg("saleable"), fruit("saleable").takeIf { records > 0 }),
        target?.let { "Versi ${it.optInt("version")} · ${it.optString("set_by_name")} · ${it.optString("basis")}" },
        completion?.let { "Panen ditandai selesai ${FarmFormat.date(it.word("at"))}${it.word("reason")?.let { r -> " · $r" }.orEmpty()}." },
        when { closed -> "$season sudah ditutup. Angkanya hanya bisa dibaca."; !done && records == 0 -> "Tandai selesai muncul setelah ada catatan panen."; else -> null },
        canTarget = !done && row != null, canFinish = !done && records > 0, canReopen = completion != null && !closed,
        harvests = context.harvests.filter { it.optString("planting_group_id") == group && it.optString("record_state", "active") == "active" }.sortedByDescending { it.optString("occurred_at") }.map { h ->
            val total = h.optJSONArray("items")?.let { a -> (0 until a.length()).fold(BigDecimal.ZERO) { sum, i -> sum + (a.getJSONObject(i).amount("weight_kg") ?: BigDecimal.ZERO) } } ?: BigDecimal.ZERO
            Triple(h.optString("id"), "Panen $house ${total.kg2()}", listOfNotNull(RecordText.short(RecordText.moment(h.word("occurred_at"))), h.word("recorded_by_name")).joinToString(" · ")) },
        pending = local?.let { if (it.syncState == SyncState.QUEUED) "Perubahan status panen belum terkirim. Terkirim otomatis saat online." else it.error?.word("message") ?: "Perubahan status panen perlu dicek." },
        message = error?.takeIf { draft == null }), busy || loading,
        GroupActions({ draft = HarvestTargetDraft(target?.amount("weight_kg")?.stripTrailingZeros()?.toPlainString()?.replace('.', ',').orEmpty(), target?.word("fruit_count").orEmpty(), target?.word("basis").orEmpty()) },
            { note = ""; ask = true }, { note = ""; ask = false }, onHarvest, onOutbox))
    ask?.let { finish ->
        BotanicalDialog(if (finish) "Tandai panen selesai?" else "Buka kembali panen?",
            if (finish) "Catatan panen baru untuk $house $name ditahan sampai panen dibuka lagi. Musim tetap berjalan." else "Panen $house $name bisa dicatat lagi oleh pekerja dan pengelola.",
            if (finish) "Tandai selesai" else "Buka panen", "Kembali", { ask = null; act { transition = repository.queueTransition(session, ticket, progress, finish, note); onSync() } }, { ask = null }, "harvest-transition-dialog", "history-action-confirm",
            icon = BotanicalIcon.Harvest, danger = false, busy = busy) { BotanicalField("Catatan", note, { note = it.take(1000) }, "history-action-reason", optional = true) }
    }
    draft?.let { typed ->
        val start = rememberSaveable(stateSaver = TargetSaver) { mutableStateOf(typed) }.value
        TargetDialog(typed, start, "$house · $name" to "$season · layak saat ini ${kg("saleable").kg2()}", busy, error, { draft = it }, { draft = null; error = null }) {
            act {
                val fresh = admin.options(session, ticket, "planting-groups", null).firstOrNull { it.optString("id") == group } ?: row ?: error("Kelompok tanam belum tersedia. Perbarui lalu coba lagi.")
                val form = AdminForm.edit(AdminResource.GROUP, fresh).let { f -> f.copy(values = f.values + mapOf("target_fruit_count" to typed.count?.toString().orEmpty(), "target_weight_kg" to typed.weight?.toPlainString().orEmpty(), "target_basis" to typed.basis.trim())) }
                admin.sendOperation(session, ticket, form, admin.buildOperation(session, ticket, form, ""))
                draft = null; refresh++; onSync()
            }
        }
    }
}

@Composable
private fun TargetDialog(draft: HarvestTargetDraft, start: HarvestTargetDraft?, scope: Pair<String, String>, busy: Boolean, message: String?, edit: (HarvestTargetDraft) -> Unit, close: () -> Unit, save: () -> Unit) {
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var checked by rememberSaveable { mutableStateOf(false) }
    FarmFullScreenDialog(onDismissRequest = {}) {
        val cancel = rememberEntryCancel(busy, { draft != start && !reviewing }, close)
        BackHandler(reviewing) { if (!busy) reviewing = false }
        Box(Modifier.fillMaxSize().background(botanical.background).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).imePadding()) {
            CompositionLocalProvider(LocalShellInset provides 0.dp) {
                if (reviewing) TargetReview(draft, scope, message, busy, { reviewing = false }, save)
                else TargetForm(draft, scope, if (checked) draft.errors() else emptyMap(), message, busy, cancel, { checked = true; if (draft.errors().isEmpty()) reviewing = true }, edit)
            }
        }
    }
}
