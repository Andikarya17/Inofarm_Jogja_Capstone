package com.inofarm.jogja.feature.financehome

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.ShellBleed
import com.inofarm.jogja.feature.activities.BotanicalReviewBody
import com.inofarm.jogja.feature.auth.userMessage
import com.inofarm.jogja.feature.history.FactsCard
import com.inofarm.jogja.feature.rememberEntryCancel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.UUID

/** One fixed cost as typed; [required] lines keep the name Inofarm gave them. */
internal data class CostEntry(val id: String, val name: String, val amount: String, val required: Boolean)

/** The fixed costs of one season while they are filled in. A blank amount means "not filled yet", never zero. */
internal data class CostDraft(val entries: List<CostEntry>) {
    private fun value(entry: CostEntry): BigDecimal? = runCatching { FinanceHomeRepository.amount(entry.amount) }.getOrNull()

    /** Sum of the filled lines; null while one is blank or not a number. */
    val total: BigDecimal? get() = entries.map(::value).let { all -> if (all.any { it == null }) null else all.fold(BigDecimal.ZERO.setScale(2)) { a, v -> a + v!! } }

    fun errors(): Map<String, String> = buildMap {
        val all = this@CostDraft.entries
        all.forEachIndexed { i, entry ->
            if (runCatching { FinanceHomeRepository.amount(entry.amount) }.isFailure) put("amount.${entry.id}", "Isi nominal rupiah, maksimal 2 angka di belakang koma.")
            if (!entry.required) when {
                entry.name.isBlank() -> put("name.${entry.id}", "Isi nama biaya.")
                entry.name.none(Char::isLetter) -> put("name.${entry.id}", "Nama biaya harus memuat huruf.")
                all.take(i).any { it.name.trim().equals(entry.name.trim(), ignoreCase = true) } -> put("name.${entry.id}", "Nama biaya ini sudah ada.")
            }
        }
    }

    /** [sheet] with these fixed costs; its variable lines, if an old sheet still has any, stay as they are. */
    fun applyTo(sheet: CostSheet): CostSheet {
        val known = sheet.lines.associateBy { it.id }
        val fixed = entries.mapIndexed { i, e -> (known[e.id] ?: CostLine(e.id, e.name.trim(), "FC", null, false, sheet.lines.size + i)).copy(name = if (e.required) known.getValue(e.id).name else e.name.trim(), amount = value(e)?.setScale(2)) }
        return sheet.copy(lines = fixed + sheet.lines.filter { it.costClass != "FC" })
    }

    companion object {
        fun of(sheet: CostSheet) = CostDraft(sheet.lines.filter { it.costClass == "FC" }.map { CostEntry(it.id, it.name, CostSheet.typed(it.amount), it.required) })
        val Saver = listSaver<CostDraft?, String>(save = { d -> d?.entries.orEmpty().flatMap { listOf(it.id, it.name, it.amount, it.required.toString()) } },
            restore = { flat -> if (flat.isEmpty()) null else CostDraft(flat.chunked(4).map { CostEntry(it[0], it[1], it[2], it[3].toBoolean()) }) })
    }
}

/** "Sewa tanah (3 bulan)" from the sheet stays whole; only the class suffix of older names goes. */
private fun costName(name: String) = name.removeSuffix(" (FC)").trim()

/** The plan per greenhouse beside what was really spent on materials (screen 061). */
@Composable
internal fun CostPage(sheet: CostSheet, costs: SeasonCosts?, message: Pair<String, BannerTone>?, edit: () -> Unit) {
    val c = botanical
    val draft = CostDraft.of(sheet)
    Column(Modifier.fillMaxSize().testTag("cost-page")) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("${sheet.title()} · berlaku utuh untuk setiap GH di musim ini.", Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp), style = Type.note, color = c.muted)
            message?.let { (text, tone) -> BotanicalBanner(text, tone); Spacer(Modifier.height(12.dp)) }
            sheet.copiedNote()?.let { BotanicalBanner(it, BannerTone.Warn, Modifier.testTag("cost-copied-from"), Glyph.Info); Spacer(Modifier.height(12.dp)) }
            if (sheet.locked) { BotanicalBanner(if (sheet.farmSeasonId != null) "${sheet.title()} sudah ditutup. Buka kembali musim itu dulu untuk mengubah Biaya Tetap (Fix Cost)."
                else "${sheet.title()} sudah ditutup di ${sheet.closedGreenhouses.joinToString(", ")}. Buka kembali musim itu dulu untuk mengubah Biaya Tetap (Fix Cost).", BannerTone.Info, icon = Glyph.Lock); Spacer(Modifier.height(12.dp)) }
            FactsCard("Biaya tetap per GH") {
                BotanicalHint("Angka rencana. Bukan uang yang sudah dibayar.", Modifier.padding(top = 2.dp, bottom = 4.dp))
                sheet.lines.filter { it.costClass == "FC" }.forEach { line -> NotedRow(costName(line.name), moneyOrBlank(line.amount), tag = "cost-line-${line.id}"); HorizontalDivider(color = c.outline) }
                NotedRow("Total biaya tetap per GH", moneyOrBlank(draft.total), strong = true, tag = "cost-tc")
            }
            val houses = costs?.greenhouses
            if (houses != null) {
                Spacer(Modifier.height(12.dp))
                FactsCard("Biaya variabel") {
                    BotanicalHint("Dari belanja bahan yang dicatat untuk masing-masing GH: benih, media tanam, AB Mix, nutrisi tambahan dan pestisida.", Modifier.padding(top = 2.dp, bottom = 4.dp))
                    houses.forEachIndexed { i, gh -> if (i > 0) HorizontalDivider(color = c.outline); NotedRow("${gh.name} · tercatat", moneyOrBlank(gh.cost.vc)) }
                }
                Spacer(Modifier.height(12.dp))
                FactsCard("Total biaya musim") {
                    houses.forEach { gh -> NotedRow("Total biaya ${gh.name}", moneyOrBlank(gh.cost.tc)); HorizontalDivider(color = c.outline) }
                    NotedRow("Total biaya musim kebun", moneyOrBlank(costs.farm.tc))
                }
            }
        }
        BotanicalBottom { BotanicalButton("Ubah biaya tetap", "cost-edit", !sheet.locked, Modifier.weight(1f), Glyph.Pencil, click = edit) }
    }
}

/** Ubah biaya standar (062): every fixed cost, extra lines, and the running total. */
@Composable
internal fun CostForm(title: String, draft: CostDraft, errors: Map<String, String>, message: String?, busy: Boolean, cancel: () -> Unit, review: () -> Unit, edit: (CostDraft) -> Unit) {
    val c = botanical
    BotanicalForm("Ubah Biaya Tetap (Fix Cost)", 1, busy, cancel, review, "cost-form", errors = errors, message = message, closeTag = "cost-close", backTag = "cost-cancel", saveTag = "cost-review") {
        BotanicalScope("Biaya Tetap (Fix Cost) $title", "Berlaku utuh untuk setiap GH", Glyph.Doc)
        BotanicalFormCard(invalid = errors.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Biaya tetap per GH", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
                Text("Angka rencana untuk satu musim, sama untuk setiap GH.", style = Type.note, color = c.muted)
            }
            fun change(id: String, with: (CostEntry) -> CostEntry) = edit(CostDraft(draft.entries.map { if (it.id == id) with(it) else it }))
            draft.entries.forEach { entry ->
                val money: @Composable (String) -> Unit = { label ->
                    BotanicalField(label, entry.amount, { v -> change(entry.id) { it.copy(amount = v.replace('.', ',').filter { ch -> ch.isDigit() || ch == ',' }.take(15)) } }, "cost-line-${entry.id}", placeholder = "Belum diisi",
                        error = errors["amount.${entry.id}"], keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), prefix = "Rp", visual = IdrGrouping) }
                if (entry.required) money(costName(entry.name)) else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotanicalField("Nama biaya", entry.name, { v -> change(entry.id) { it.copy(name = v.take(150)) } }, "cost-name-${entry.id}", placeholder = "Contoh: Listrik", error = errors["name.${entry.id}"])
                    money("Nominal")
                    BotanicalLink("Hapus baris ini", "cost-remove-${entry.id}", color = c.error) { edit(CostDraft(draft.entries - entry)) }
                }
            }
            Column {
                BotanicalLink("Tambah baris lain", "cost-add", icon = Glyph.Plus) { edit(CostDraft(draft.entries + CostEntry(UUID.randomUUID().toString(), "", "", false))) }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Total per GH", Modifier.weight(1f), style = Type.note, color = c.ink)
                    Text(draft.total?.let(::rupiah) ?: "Belum lengkap", Modifier.testTag("cost-total"), style = Type.noteStrong, color = c.ink)
                }
            }
        }
    }
}

/** Biaya standar of the season open in Keuangan: the page first, then its form and Ringkasan. */
@Composable internal fun StandardCostScreen(session: FinanceSession, ticket: Long, repository: FinanceHomeRepository, farmSeasonId: String?, onBack: () -> Unit, known: SeasonCosts? = null) {
    var sheet by remember { mutableStateOf<CostSheet?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<Pair<String, BannerTone>?>(null) }
    var draft by rememberSaveable(stateSaver = CostDraft.Saver) { mutableStateOf<CostDraft?>(null) }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var checked by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var costs by remember(known) { mutableStateOf(known) }
    var attempt by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(session.scope.key, farmSeasonId, attempt) {
        failure = null
        try { sheet = repository.sheets(session, ticket, farmSeasonId).maxByOrNull { it.sequence ?: Int.MAX_VALUE } ?: run { failure = "Belum ada musim. Buat musim dulu; Biaya Tetap (Fix Cost) dibuat otomatis."; null } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { failure = "Biaya Tetap (Fix Cost) belum bisa dimuat. ${userMessage(error)}" }
    }
    val loaded = sheet
    Box(with(ShellBleed) { Modifier.bleed(LocalShellInset.current) }.fillMaxSize().background(botanical.background)) {
        CompositionLocalProvider(LocalShellInset provides 0.dp) {
            val typed = draft
            if (typed != null && loaded != null) {
                val cancel = rememberEntryCancel(busy, { !reviewing && typed != CostDraft.of(loaded) }) { draft = null; message = null }
                BackHandler(reviewing) { if (!busy) reviewing = false }
                val errors = typed.errors()
                if (reviewing) BotanicalForm("Ubah Biaya Tetap (Fix Cost)", 2, busy, { reviewing = false }, {
                    busy = true; message = null
                    scope.launch {
                        try {
                            val saved = repository.save(session, ticket, typed.applyTo(loaded))
                            sheet = saved; draft = null; reviewing = false; message = "Biaya Tetap (Fix Cost) ${saved.title()} tersimpan untuk ${saved.greenhouseCount} GH." to BannerTone.Ok
                            // The season totals follow the new plan; without a connection the old ones stay until the next read.
                            runCatching { repository.seasonOverview(session, ticket, farmSeasonId) }.onSuccess { costs = it.selected?.costs }
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (error: Exception) { message = (if (error is java.io.IOException) "Tidak ada koneksi. Isian tetap di layar; coba lagi." else userMessage(error)) to BannerTone.Bad }
                        finally { busy = false }
                    }
                }, "cost-summary", message = message?.takeIf { it.second == BannerTone.Bad }?.first, closeTag = "cost-close", backTag = "cost-back", saveTag = "cost-save", hint = "Simpan untuk memakai angka ini di semua GH musim ini. Ubah untuk kembali mengisi.") {
                    BotanicalReviewBody("Biaya Tetap (Fix Cost) ${loaded.title()}", "Berlaku utuh untuk setiap GH", typed.entries.map { KvRow(costName(it.name), runCatching { FinanceHomeRepository.amount(it.amount) }.getOrNull()?.let(::rupiah) ?: "Belum diisi") } +
                        KvRow("Total per GH", typed.total?.let(::rupiah) ?: "Belum lengkap", strong = true), Glyph.Doc,
                        note = if (typed.total != null) null else ({ BotanicalBanner("Masih ada baris yang kosong. Total biaya musim tampil sebagai Belum diisi sampai semua terisi.", BannerTone.Warn) }))
                } else CostForm(loaded.title(), typed, if (checked) errors else emptyMap(), null, busy, cancel, { checked = true; if (errors.isEmpty()) reviewing = true }) { draft = it }
            } else Column(Modifier.fillMaxSize()) {
                BackHandler(onBack = onBack)
                BotanicalTop("Biaya Tetap (Fix Cost)", onBack, "cost-close")
                when {
                    loaded != null -> CostPage(loaded, costs, message) { message = null; checked = false; draft = CostDraft.of(loaded) }
                    failure != null -> Column(Modifier.padding(horizontal = 20.dp)) { BotanicalBanner(failure!!, BannerTone.Bad); BotanicalLink("Coba lagi", "cost-retry") { attempt++ } }
                    else -> FarmSkeleton("Memuat Biaya Tetap (Fix Cost)…", Modifier.padding(horizontal = 20.dp), tag = "standard-cost-loading") { SkeletonBlock(200.dp); SkeletonBlock(140.dp); SkeletonBlock(140.dp) }
                }
            }
        }
    }
}
