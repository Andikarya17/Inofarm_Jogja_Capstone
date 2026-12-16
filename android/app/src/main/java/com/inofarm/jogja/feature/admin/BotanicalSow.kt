package com.inofarm.jogja.feature.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.activities.BotanicalDate
import com.inofarm.jogja.feature.activities.BotanicalNamedDate
import com.inofarm.jogja.feature.activities.BotanicalReviewBody
import com.inofarm.jogja.feature.dayText
import com.inofarm.jogja.feature.farmErrorAnchor

/** Varieties sown together: at most two, because a harvest form records two. */
internal const val MAX_SOWN = 2

/** A running season to choose: "Musim 4 · berjalan sejak 11 Des". */
internal class SeasonPick(val id: String, val name: String, val since: String)

/** What Mulai semai holds while it is filled in. [picked] keeps the order of tapping; [plants] is the count per variety name. */
internal data class SowDraft(val house: String, val season: String? = null, val picked: List<String> = emptyList(), val plants: Map<String, String> = emptyMap(),
    val sowing: String, val transplant: String = "") {
    val total: Int get() = picked.sumOf { plants[it]?.toIntOrNull() ?: 0 }

    fun errors(seasons: List<SeasonPick>?): Map<String, String> = buildMap {
        if (seasons != null && seasons.none { it.id == season }) put("season", "Pilih musim untuk greenhouse ini.")
        if (picked.isEmpty()) put("variety", "Pilih minimal satu varietas.")
        WizardRules.plantingErrors(picked.map { it to plants[it].orEmpty() }, sowing, transplant).forEach { (key, message) ->
            if (key.startsWith("population")) put("plants.${picked[key.removePrefix("population").toInt()]}", message) else put(key, message)
        }
    }
}

@Composable
private fun VarietyChip(label: String, on: Boolean, enabled: Boolean, invalid: Boolean, toggle: () -> Unit) {
    val c = botanical
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.heightIn(min = 44.dp).clip(shape).background(if (on) c.sage else c.surface)
        .border(if (on) 2.dp else 1.5.dp, if (on) c.ink else if (invalid) c.error else c.outline, shape)
        .testTag("wizard-variety-$label").toggleable(on, enabled = enabled, role = Role.Checkbox) { toggle() }.padding(horizontal = if (on) 16.dp else 15.5.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (on) Glyph.Check.Draw(18, c.ink, line = true)
        Text(label, style = Type.chip, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, color = c.ink)
    }
}

/** [seasons] is null when the greenhouse is already in a running season, named by [scope]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BotanicalSowForm(draft: SowDraft, scope: Pair<String, String>, seasons: List<SeasonPick>?, varieties: List<String>, errors: Map<String, String>,
    message: String?, busy: Boolean, cancel: () -> Unit, review: () -> Unit, createSeason: (() -> Unit)?, edit: ((SowDraft) -> SowDraft) -> Unit) {
    val c = botanical
    val stuck = seasons != null && seasons.isEmpty()
    var full by remember { mutableStateOf(false) }
    BotanicalForm("Mulai semai ${draft.house}", 1, busy, cancel, review, "botanical-sow", errors = errors, message = message, scrollKey = "sow-${draft.house}",
        closeTag = "wizard-close", backTag = "wizard-back", saveTag = "wizard-next", saveEnabled = !stuck) {
        BotanicalScope(scope.first, scope.second)
        if (seasons != null) BotanicalFormCard(Modifier.testTag("wizard-outside-season"), errors["season"] != null, 10.dp) {
            Text("Masukkan ${draft.house} ke musim", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
            if (stuck) {
                BotanicalBanner("Belum ada musim yang berjalan. Buat musim dulu, lalu mulai semai.", BannerTone.Warn)
                if (createSeason != null) BotanicalButton("Buat musim", "wizard-create-season", !busy, Modifier.fillMaxWidth(), Glyph.Plus, outline = true, compact = true, click = createSeason)
            } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BotanicalChoices(null, draft.season, seasons.map { it.id to "${it.name} · berjalan sejak ${it.since}" }, "wizard-season", error = errors["season"]) { id -> edit { it.copy(season = id) } }
                BotanicalHint("Hanya musim yang berjalan yang bisa dipilih.")
            }
        }
        BotanicalFormCard(invalid = errors.keys.any { it.startsWith("variety") }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Varietas yang disemai", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
                    Text("Boleh lebih dari satu. Semuanya disemai pada tanggal yang sama.", style = Type.note, color = c.muted)
                }
                val choices = varieties + draft.picked.filter { name -> varieties.none { it.equals(name, ignoreCase = true) } }
                // Without a known variety the name is typed. The field must not give way to a chip of the first letter.
                if (varieties.isEmpty()) BotanicalField("Nama varietas", draft.picked.firstOrNull().orEmpty(), { typed -> edit { d ->
                    val name = typed.take(150)
                    val count = d.plants[d.picked.firstOrNull().orEmpty()].orEmpty()
                    d.copy(picked = listOf(name).filter { it.isNotBlank() }, plants = d.plants + (name to count))
                } }, "wizard-variety-name", placeholder = "Contoh: Sweet Hami", error = errors["variety"])
                else FlowRow(Modifier.farmErrorAnchor(errors["variety"]), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.forEach { name ->
                        val on = name in draft.picked
                        VarietyChip(name, on, !busy, errors["variety"] != null) {
                            full = !on && draft.picked.size >= MAX_SOWN
                            if (!full) edit { d -> d.copy(picked = if (on) d.picked - name else choices.filter { it in d.picked || it == name }) }
                        }
                    }
                }
                if (varieties.isNotEmpty()) (errors["variety"] ?: "Paling banyak dua varietas dalam satu greenhouse.".takeIf { full })?.let { BotanicalError(it) }
            }
            draft.picked.filter { it.isNotBlank() }.forEach { name ->
                BotanicalField("Populasi $name", draft.plants[name].orEmpty(), { value -> edit { it.copy(plants = it.plants + (name to value.filter(Char::isDigit).take(6))) } },
                    "wizard-population-$name", placeholder = "Contoh: 700", error = errors["plants.$name"], keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), suffix = "tanaman")
            }
            if (draft.picked.size > 1) Row(Modifier.fillMaxWidth().testTag("wizard-total"), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Total", style = Type.kv, color = c.muted)
                Text("${IdrGrouping.group(draft.total.toString())} tanaman", style = Type.kvValue, color = c.ink)
            }
        }
        BotanicalFormCard(invalid = errors["sowing"] != null || errors["transplant"] != null) {
            Text("Tanggal", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BotanicalDate("Tanggal semai", draft.sowing, "wizard-sowing", errors["sowing"] != null) { day -> edit { it.copy(sowing = day) } }
                errors["sowing"]?.let { Box(Modifier.farmErrorAnchor(it)) { BotanicalError(it) } }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BotanicalLabel("Tanggal pindah tanam", optional = true)
                BotanicalNamedDate("", "Tanggal pindah tanam", draft.transplant, "wizard-transplant", errors["transplant"] != null) { day -> edit { it.copy(transplant = day) } }
                errors["transplant"]?.let { Box(Modifier.farmErrorAnchor(it)) { BotanicalError(it) } }
                BotanicalHint("Hari bibit dipindah ke greenhouse. Kosongkan bila belum ditentukan.")
                if (draft.transplant.isNotBlank()) BotanicalLink("Kosongkan tanggal pindah", "wizard-transplant-clear") { edit { it.copy(transplant = "") } }
            }
        }
    }
}

@Composable
internal fun BotanicalSowReview(draft: SowDraft, scope: Pair<String, String>, season: String, busy: Boolean, message: String?, back: () -> Unit, save: () -> Unit) {
    BotanicalForm("Mulai semai ${draft.house}", 2, busy, back, save, "botanical-sow-review", message = message, closeTag = "wizard-close", backTag = "wizard-edit", saveTag = "wizard-save") {
        BotanicalReviewBody(scope.first, scope.second, buildList {
            add(KvRow("Musim", season)); add(KvRow("Greenhouse", draft.house))
            draft.picked.forEach { add(KvRow(it, "${IdrGrouping.group(draft.plants[it].orEmpty())} tanaman")) }
            if (draft.picked.size > 1) add(KvRow("Total", "${IdrGrouping.group(draft.total.toString())} tanaman"))
            add(KvRow("Tanggal semai", dayText(draft.sowing)))
            add(KvRow("Pindah tanam", if (draft.transplant.isBlank()) "Belum ditentukan" else dayText(draft.transplant)))
        })
    }
}

/** Tambah greenhouse: a name and whether it joins a running season now. [season] is an id, or null for "Nanti saja". */
@Composable
internal fun BotanicalHouseForm(title: String, scope: Pair<String, String>, name: String, error: String?, message: String?, busy: Boolean, seasons: List<SeasonPick>?, season: String?,
    cancel: () -> Unit, review: () -> Unit, rename: (String) -> Unit, pick: (String?) -> Unit, seasonNote: String? = null, conflict: (@Composable () -> Unit)? = null) {
    val c = botanical
    BotanicalForm(title, 1, busy, cancel, review, "botanical-house-form", errors = if (error == null) emptyMap() else mapOf("name" to error), message = message, scrollKey = null, liveErrors = true,
        closeTag = "wizard-close", backTag = "wizard-back", saveTag = "wizard-next") {
        BotanicalScope(scope.first, scope.second)
        conflict?.invoke()
        BotanicalFormCard(invalid = error != null) {
            BotanicalField("Nama greenhouse", name, { rename(it.take(150)) }, "wizard-name", placeholder = "Contoh: GH4", error = error,
                hint = "Pakai nama yang mudah dibedakan. \"GH 1\" dan \"GH1\" dianggap sama.")
        }
        if (seasons != null) BotanicalFormCard(gap = 10.dp) {
            Text("Musim", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
            val options = seasons.map { it.id to "Masuk ${it.name}" } + ("" to "Nanti saja")
            if (options.size <= 3) BotanicalSegments(options.map { it.second }, options.indexOfFirst { it.first == season.orEmpty() }, tags = options.map { "wizard-season-option-${it.first.ifEmpty { "later" }}" }) {
                pick(options[it].first.ifEmpty { null }) }
            else BotanicalChoices(null, season.orEmpty(), options, "wizard-season") { pick(it.ifEmpty { null }) }
            BotanicalHint(seasonNote ?: "Varietas dipilih saat mulai semai. Sesudah disimpan, GH berstatus kosong sampai Anda mulai semai.")
        }
    }
}

@Composable
internal fun BotanicalHouseReview(title: String, scope: Pair<String, String>, rows: List<KvRow>, busy: Boolean, message: String?, back: () -> Unit, save: () -> Unit) {
    BotanicalForm(title, 2, busy, back, save, "botanical-house-review", message = message, closeTag = "wizard-close", backTag = "wizard-edit", saveTag = "wizard-save") {
        BotanicalReviewBody(scope.first, scope.second, rows)
    }
}
