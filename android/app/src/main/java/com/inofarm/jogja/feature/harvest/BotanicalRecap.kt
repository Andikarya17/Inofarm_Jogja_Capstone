package com.inofarm.jogja.feature.harvest

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.ShellBleed
import com.inofarm.jogja.feature.activities.BotanicalReviewBody
import com.inofarm.jogja.feature.harvest.domain.HarvestDay
import com.inofarm.jogja.feature.harvest.domain.RecapTab
import com.inofarm.jogja.feature.history.BotanicalLinkRow
import com.inofarm.jogja.feature.history.BotanicalOverline
import com.inofarm.jogja.feature.managerhome.HouseGroup
import com.inofarm.jogja.feature.managerhome.HouseGroupCard
import java.math.BigDecimal
import java.math.RoundingMode

/** Two decimals at most: "24,5 kg". */
internal fun BigDecimal.kg2(): String = setScale(2, RoundingMode.HALF_UP).kgText()

internal class RecapView(val tab: RecapTab, val houses: List<Pair<String, String>>, val house: String?, val groups: List<HouseGroup>, val patternTitle: String, val days: List<HarvestDay>,
    val loading: Boolean = false, val failed: Int = 0, val emptyNote: String = "Pilih GH atau status lain untuk melihat kelompok tanam.")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecapPage(view: RecapView, pickTab: (RecapTab) -> Unit, pickHouse: (String?) -> Unit, open: (String) -> Unit, retry: () -> Unit) {
    val c = botanical
    LazyColumn(with(ShellBleed) { Modifier.bleed(LocalShellInset.current) }.fillMaxSize().testTag("harvest-recap"), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
        item("tabs") { BotanicalSegments(listOf("Berjalan", "Selesai", "Semua"), view.tab.ordinal, tags = RecapTab.entries.map { "harvest-recap-tab-${it.name}" }) { pickTab(RecapTab.entries[it]) } }
        item("houses") { FlowRow(Modifier.padding(top = 10.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BotanicalChip("Semua GH", "harvest-recap-gh-option-all", view.house == null) { pickHouse(null) }
            view.houses.forEach { (id, name) -> BotanicalChip(name, "harvest-recap-gh-option-$id", view.house == id) { pickHouse(id) } }
        } }
        item("total") {
            val good = view.groups.fold(BigDecimal.ZERO) { a, g -> a + g.good }; val bad = view.groups.fold(BigDecimal.ZERO) { a, g -> a + g.bad }; val unknown = view.groups.fold(BigDecimal.ZERO) { a, g -> a + g.unknown }
            BotanicalMoney(when (view.tab) { RecapTab.RUNNING -> "Dipanen dari kelompok berjalan"; RecapTab.DONE -> "Dipanen dari kelompok selesai"; RecapTab.ALL -> "Dipanen dari semua kelompok" },
                if (view.loading && view.groups.isEmpty()) "Memuat…" else (good + bad + unknown).kg2(),
                listOfNotNull("Layak ${good.kg2()}", "cacat ${bad.kg2()}", unknown.takeIf { it.signum() > 0 }?.let { "belum dinilai ${it.kg2()}" }, "${view.groups.size} kelompok tanam").joinToString(" · "),
                Modifier.padding(top = 12.dp).testTag("harvest-recap-hero"))
        }
        if (view.failed > 0) item("failed") { Column(Modifier.padding(top = 12.dp)) {
            BotanicalBanner("${view.failed} kelompok belum bisa dimuat. Periksa koneksi lalu coba lagi.", BannerTone.Warn)
            BotanicalLink("Coba lagi", "harvest-recap-retry", click = retry)
        } }
        if (view.loading && view.groups.isEmpty()) item("loading") { FarmSkeleton("Memuat rekap panen…", Modifier.padding(top = 12.dp), tag = "harvest-recap-loading") { SkeletonRows(3, 200.dp) } }
        view.groups.forEach { group -> item(group.id) { Box(Modifier.padding(top = 12.dp)) { HouseGroupCard(group, "harvest-recap-${group.id}") { open(group.id) } } } }
        if (view.groups.isEmpty() && !view.loading && view.failed == 0) item("empty") { BotanicalPanel(Modifier.padding(top = 12.dp)) {
            BotanicalEmpty(Glyph.Harvest, if (view.tab == RecapTab.DONE) "Belum ada kelompok selesai" else if (view.tab == RecapTab.ALL) "Belum ada kelompok tanam" else "Tidak ada kelompok berjalan", view.emptyNote, bg = c.honey, ink = c.onHoney) } }
        item("pattern") { BotanicalPanel(Modifier.padding(top = 12.dp).testTag("harvest-pattern")) { Column(Modifier.padding(16.dp)) {
            Text(view.patternTitle, Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
            BotanicalHint("Berat per hari panen. Hijau layak, kuning cacat.", Modifier.padding(top = 2.dp, bottom = 8.dp))
            if (view.days.isEmpty()) Text("Grafik muncul setelah ada panen.", style = Type.note, color = c.muted) else RecapPattern(view.days)
        } } }
        item("hint") { BotanicalHint("Ketuk kelompok untuk mengatur target atau menandai panen selesai.", Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp)) }
    }
}

/** The dark total card (`.money`) with one figure. */
@Composable
internal fun BotanicalMoney(label: String, value: String, note: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(botanical.cash, RoundedCornerShape(26.dp)).semantics(mergeDescendants = true) {}.padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text(label, style = Type.note, color = Color(0xFFDCE6CB))
        Text(value, Modifier.padding(top = 2.dp), style = Type.total, color = Color(0xFFF6F1E4))
        Text(note, Modifier.padding(top = 4.dp), style = Type.caption, color = Color(0xFFC9D9B0))
    }
}

private val RecapDefective = Color(0xFFE0A23A)

/** The prototype's 320 by 160 bars: layak below, cacat on top, the day's total above. Many days share the width. */
@Composable
internal fun RecapPattern(days: List<HarvestDay>) {
    val c = botanical
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    fun total(day: HarvestDay) = day.saleableKg + day.defectiveKg
    val top = days.maxOf { total(it).toFloat() }.coerceAtLeast(1f)
    Canvas(Modifier.fillMaxWidth().aspectRatio(2f).semantics { contentDescription = "Pola panen: " + days.joinToString(", ") { "${dayMonthLabel(it.date)} ${total(it).kg2()}" } }) {
        val u = size.width / 320f
        val slot = 290f / days.size
        val bar = minOf(40f, slot * .6f)
        val small = Type.caption.copy(fontSize = with(density) { (11f * u).toSp() }, lineHeight = with(density) { (14f * u).toSp() }, color = c.muted)
        drawLine(c.outline, Offset(20f * u, 130f * u), Offset(310f * u, 130f * u), 1f * u)
        // With many harvest days only some carry words, so labels never overlap.
        val every = maxOf(1, kotlin.math.ceil(34f / slot).toInt())
        days.forEachIndexed { i, day ->
            val x = 20f + i * slot + (slot - bar) / 2
            val good = day.saleableKg.toFloat() / top * 100f; val bad = day.defectiveKg.toFloat() / top * 100f
            drawRect(c.leaf, Offset(x * u, (130f - good) * u), Size(bar * u, good * u))
            drawRect(RecapDefective, Offset(x * u, (130f - good - bad) * u), Size(bar * u, bad * u))
            if ((days.size - 1 - i) % every == 0) {
                fun word(text: String, y: Float, strong: Boolean) {
                    val m = measurer.measure(text, if (strong) small.copy(fontWeight = FontWeight.Bold, color = c.ink) else small)
                    drawText(m, topLeft = Offset((x + bar / 2) * u - m.size.width / 2f, y * u - m.size.height / 2f))
                }
                word(dayMonthLabel(day.date), 144f, false)
                word(total(day).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('.', ','), 122f - good - bad, true)
            }
        }
    }
}

/** A target's progress: "Berat layak", "35%", "21 kg dari target 60 kg, kurang 39 kg". */
internal class TargetProgress(val label: String, val percent: Int?, val note: String)

internal class GroupView(val name: String, val done: Boolean, val scope: String, val planted: String, val good: BigDecimal, val bad: BigDecimal, val unknown: BigDecimal, val fruit: String,
    val progress: List<TargetProgress>, val targetNote: String?, val doneNote: String?, val hint: String?, val canTarget: Boolean, val canFinish: Boolean, val canReopen: Boolean,
    val harvests: List<Triple<String, String, String>>, val pending: String? = null, val message: String? = null)

internal class GroupActions(val target: () -> Unit, val finish: () -> Unit, val reopen: () -> Unit, val harvest: (String) -> Unit, val queue: () -> Unit)

@Composable
internal fun GroupPage(view: GroupView, busy: Boolean, actions: GroupActions) {
    val c = botanical
    Column(with(ShellBleed) { Modifier.bleed(LocalShellInset.current) }.fillMaxSize().testTag("harvest-progress").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        BotanicalScope(view.scope, view.planted, Glyph.Harvest)
        view.message?.let { Spacer(Modifier.height(12.dp)); BotanicalBanner(it, BannerTone.Warn) }
        Spacer(Modifier.height(12.dp))
        BotanicalPanel { Column(Modifier.padding(16.dp)) {
            Text("Hasil panen", style = Type.note, color = c.muted)
            Text((view.good + view.bad + view.unknown).kg2(), Modifier.padding(top = 2.dp), style = Type.result, color = c.ink)
            HarvestMeter(view.good, view.bad, view.unknown, Modifier.padding(top = 10.dp, bottom = 6.dp))
            BotanicalKv(listOfNotNull(KvRow("Layak", view.good.kg2()), KvRow("Cacat", view.bad.kg2()), view.unknown.takeIf { it.signum() > 0 }?.let { KvRow("Belum dinilai", it.kg2()) }, KvRow("Jumlah buah", view.fruit)), labelColor = c.ink)
        } }
        Spacer(Modifier.height(12.dp))
        BotanicalPanel(Modifier.testTag("harvest-target")) { Column(Modifier.padding(16.dp)) {
            Text("Target dan progres", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
            if (view.targetNote == null) BotanicalBanner("Target belum ditetapkan, jadi progres belum bisa dihitung. Ini berbeda dari hasil 0 kg.", BannerTone.Warn, Modifier.padding(top = 10.dp), Glyph.Info)
            view.progress.forEach { p -> Column(Modifier.padding(top = 12.dp).semantics(mergeDescendants = true) {}) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(p.label, Modifier.weight(1f), style = Type.body, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Text(p.percent?.let { "$it%" } ?: "-", style = Type.action, color = c.ink)
                }
                Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(c.variant)) {
                    Box(Modifier.fillMaxWidth((p.percent ?: 0).coerceIn(0, 100) / 100f).fillMaxHeight().background(c.leaf)) }
                Text(p.note, Modifier.padding(top = 6.dp), style = Type.note, color = c.muted)
            } }
            view.targetNote?.let { BotanicalHint(it, Modifier.padding(top = 10.dp)) }
            if (view.canTarget) BotanicalButton(if (view.targetNote == null) "Atur target" else "Ubah target", "harvest-target-edit", !busy, Modifier.padding(top = 12.dp).fillMaxWidth(), Glyph.Pencil, outline = true, compact = true, click = actions.target)
        } }
        view.doneNote?.let { Spacer(Modifier.height(12.dp)); BotanicalBanner(it, BannerTone.Info, icon = Glyph.Check) }
        if (view.pending != null) {
            Spacer(Modifier.height(12.dp)); BotanicalBanner(view.pending, BannerTone.Warn, icon = Glyph.Cloudoff)
            BotanicalLink("Lihat belum terkirim", "harvest-progress-queue", click = actions.queue)
        } else {
            if (view.canFinish) BotanicalButton("Tandai panen selesai", "harvest-progress-transition", !busy, Modifier.padding(top = 12.dp).fillMaxWidth(), Glyph.Check, compact = true, click = actions.finish)
            if (view.canReopen) BotanicalButton("Buka kembali panen", "harvest-progress-transition", !busy, Modifier.padding(top = 12.dp).fillMaxWidth(), outline = true, compact = true, click = actions.reopen)
        }
        view.hint?.let { BotanicalHint(it, Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp)) }
        if (view.harvests.isNotEmpty()) {
            BotanicalOverline("Catatan panen")
            BotanicalPanel { view.harvests.forEachIndexed { i, (id, title, note) ->
                if (i > 0) HorizontalDivider(color = c.outline)
                BotanicalLinkRow(title, note, Glyph.Harvest, c.honey, c.onHoney, "harvest-record-$id") { actions.harvest(id) }
            } }
        }
    }
}

/** What Target panen holds while it is filled in: kg and fruit as typed, and where the numbers come from. */
internal data class HarvestTargetDraft(val kg: String = "", val fruit: String = "", val basis: String = "") {
    private fun kgValue() = kg.trim().replace(".", "").replace(',', '.').toBigDecimalOrNull()
    val weight: BigDecimal? get() = kgValue()?.takeIf { it.signum() > 0 }
    val count: Int? get() = fruit.trim().toIntOrNull()?.takeIf { it > 0 }
    fun errors(): Map<String, String> = buildMap {
        when {
            kg.isBlank() && fruit.isBlank() -> put("target", "Isi berat layak, jumlah buah, atau keduanya.")
            kg.isNotBlank() && weight == null -> put("target", "Berat target harus lebih dari nol.")
            fruit.isNotBlank() && count == null -> put("target", "Jumlah buah harus bilangan bulat lebih dari nol.")
        }
        if (basis.isBlank()) put("basis", "Isi dasar target, misalnya hasil musim sebelumnya.")
        else if (basis.none(Char::isLetter)) put("basis", "Dasar target harus memuat huruf.")
        else if (basis.trim().length > 500) put("basis", "Dasar target maksimal 500 karakter.")
    }
}

@Composable
internal fun TargetForm(draft: HarvestTargetDraft, scope: Pair<String, String>, errors: Map<String, String>, message: String?, busy: Boolean, cancel: () -> Unit, review: () -> Unit, edit: (HarvestTargetDraft) -> Unit) {
    val c = botanical
    BotanicalForm("Target panen", 1, busy, cancel, review, "harvest-target-form", errors = errors, message = message, scrollKey = null) {
        BotanicalScope(scope.first, scope.second, Glyph.Harvest)
        BotanicalFormCard(invalid = errors["target"] != null) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Target sampai panen selesai", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
                Text("Isi salah satu atau keduanya. Angka ini Anda tentukan sendiri, aplikasi tidak memberi nilai awal.", style = Type.note, color = c.muted)
            }
            val bad = errors["target"] != null
            BotanicalField("Berat layak", draft.kg, { v -> edit(draft.copy(kg = v.replace('.', ',').filter { it.isDigit() || it == ',' }.take(12))) }, "harvest-target-kg", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), suffix = "kg", invalid = bad)
            BotanicalField("Jumlah buah", draft.fruit, { v -> edit(draft.copy(fruit = v.filter(Char::isDigit).take(9))) }, "harvest-target-fruit", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), suffix = "buah", invalid = bad)
            errors["target"]?.let { BotanicalError(it) }
        }
        BotanicalFormCard(invalid = errors["basis"] != null, gap = 8.dp) {
            BotanicalField("Dasar target", draft.basis, { edit(draft.copy(basis = it.take(500))) }, "harvest-target-basis", placeholder = "Contoh: hasil Musim 2 di GH1", error = errors["basis"])
            BotanicalHint("Setiap perubahan disimpan sebagai versi baru.")
        }
    }
}

@Composable
internal fun TargetReview(draft: HarvestTargetDraft, scope: Pair<String, String>, message: String?, busy: Boolean, back: () -> Unit, save: () -> Unit) {
    BotanicalForm("Target panen", 2, busy, back, save, "harvest-target-review", message = message, hint = "Simpan untuk menyimpan target ini. Ubah untuk kembali mengisi.") {
        BotanicalReviewBody(scope.first, scope.second, listOfNotNull(KvRow("Kelompok", scope.first), draft.weight?.let { KvRow("Berat layak", it.kg2()) },
            draft.count?.let { KvRow("Jumlah buah", "${FarmFormat.number(BigDecimal(it))} buah") }, KvRow("Dasar", draft.basis.trim())), Glyph.Harvest)
    }
}
