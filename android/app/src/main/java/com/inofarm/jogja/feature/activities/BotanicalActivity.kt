package com.inofarm.jogja.feature.activities

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.activities.domain.*
import com.inofarm.jogja.feature.dayText
import com.inofarm.jogja.feature.farmErrorAnchor
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** "Waktu (WIB)": date and time side by side, each opening the Android picker. Without [timeChanged] only the date shows. */
@Composable
internal fun BotanicalTimeDate(date: String, time: String, error: String?, dateChanged: (String) -> Unit,
    timeChanged: ((String) -> Unit)?, tag: String = "entry", title: String = "Waktu (WIB)", dateLabel: String = "Tanggal") {
    BotanicalFormCard(invalid = error != null) {
        BotanicalCardHead(title, Glyph.Clock, botanical.variant)
        if (timeChanged == null) BotanicalDate(dateLabel, date, "$tag-date", error != null, dateChanged)
        else BotanicalPair({ BotanicalDate(dateLabel, date, "$tag-date", error != null, dateChanged) },
            { BotanicalTime("Jam", time, "$tag-time", error != null, timeChanged) })
        error?.let { Box(Modifier.farmErrorAnchor(it)) { BotanicalError(it) } }
    }
}

@Composable
private fun pickerTheme() = if (LocalFarmTheme.current.dark) android.R.style.Theme_Material_Dialog_Alert else android.R.style.Theme_Material_Light_Dialog_Alert

@Composable
internal fun BotanicalDate(label: String, date: String, tag: String, invalid: Boolean = false, changed: (String) -> Unit) = BotanicalNamedDate(label, label, date, tag, invalid, changed)

/** [spoken] names the field for a screen reader where its [label] is drawn apart from the picker. */
@Composable
internal fun BotanicalNamedDate(label: String, spoken: String, date: String, tag: String, invalid: Boolean, changed: (String) -> Unit) {
    val context = LocalContext.current
    val theme = pickerTheme()
    val day = runCatching { LocalDate.parse(date.trim()) }.getOrNull()
    PickerCell(label, day?.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) ?: date, tag, Glyph.Cal, invalid, spoken) {
        val initial = day ?: LocalDate.now(ActivityDraft.WIB)
        DatePickerDialog(context, theme, { _, year, month, dayOfMonth -> changed(LocalDate.of(year, month + 1, dayOfMonth).toString()) },
            initial.year, initial.monthValue - 1, initial.dayOfMonth).show()
    }
}

@Composable
internal fun BotanicalTime(label: String, time: String, tag: String, invalid: Boolean = false, changed: (String) -> Unit) {
    val context = LocalContext.current
    val theme = pickerTheme()
    val hour = runCatching { LocalTime.parse(time.trim()) }.getOrNull()
    PickerCell(label, time.take(5), tag, Glyph.Clock, invalid) {
        val initial = hour ?: LocalTime.now(ActivityDraft.WIB)
        val seconds = hour?.second ?: 0
        TimePickerDialog(context, theme, { _, h, m ->
            changed(LocalTime.of(h, m, seconds).format(DateTimeFormatter.ofPattern(if (seconds == 0) "HH:mm" else "HH:mm:ss")))
        }, initial.hour, initial.minute, true).show()
    }
}

@Composable
internal fun PickerCell(label: String, value: String, tag: String, icon: Glyph, invalid: Boolean, spoken: String = label, click: () -> Unit) {
    val c = botanical
    val shape = RoundedCornerShape(14.dp)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label.isNotEmpty()) BotanicalLabel(label)
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape).background(c.surface).border(1.5.dp, if (invalid) c.error else c.fieldEdge, shape)
            .testTag("$tag-picker").clickable(role = Role.Button, onClick = click)
            .semantics { contentDescription = "$spoken ${value.ifBlank { "belum dipilih" }}. Ubah $spoken" }.padding(horizontal = 15.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            // Digits differ in width: 22/12/2026 broke in two where 21/12/2026 fitted.
            FitText(value.ifBlank { "Pilih" }, Type.field, if (value.isBlank()) c.muted else c.ink, Modifier.weight(1f).testTag(tag))
            icon.Draw(18, c.ink, line = true)
        }
    }
}

@Composable
internal fun BotanicalAge(entry: EntryDraft, lastAge: String?, error: String?, dayError: String? = null,
    worker: Boolean = false, edit: ((EntryDraft) -> EntryDraft) -> Unit) {
    val c = botanical
    val selected = listOf("hss", "hst").indexOf(entry.ageBasis)
    BotanicalFormCard(invalid = error != null || dayError != null, gap = 12.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BotanicalCardHead("Umur tanaman", Glyph.Tunas, tag = "Wajib")
            lastAge?.let {
                Text(buildAnnotatedString {
                    append("Terakhir dicatat: ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(it.replace("diisi", "dicatat")) }
                }, Modifier.testTag("entry-age-last"), style = Type.note, color = c.muted)
            }
        }
        Column(Modifier.farmErrorAnchor(error?.takeIf { selected == -1 }).then(
            if (worker) Modifier.testTag("entry-age-basis") else Modifier), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BotanicalLabel("Dihitung dari")
            BotanicalSegments(listOf("HSS · sejak semai", "HST · sejak tanam"), selected,
                tags = listOf("entry-age-basis-option-hss", "entry-age-basis-option-hst")) { i ->
                edit { it.copy(ageBasis = listOf("hss", "hst")[i]) }
            }
            if (error != null && selected == -1) BotanicalError(error)
        }
        BotanicalField("Hari ke", entry.ageDay, { value -> edit { it.copy(ageDay = value.filter(Char::isDigit).take(4)) } },
            "entry-age-day", placeholder = "Contoh: 9", error = dayError ?: error?.takeIf { selected != -1 },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            suffix = if (worker) "hari" else entry.ageBasis.uppercase(Locale.ROOT).ifBlank { "hari" },
            hint = "Ketik sesuai catatan lapangan. Aplikasi tidak menghitungnya otomatis.")
    }
}

@Composable
internal fun BotanicalMeasurements(entry: EntryDraft, errors: Map<String, String>, edit: ((EntryDraft) -> EntryDraft) -> Unit) {
    val moments = EntryDraft.MomentOrder
    val chosen = entry.measurements.map { it.moment }.filter { it in moments }.toSet()
    var dropping by remember { mutableStateOf<Set<String>?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BotanicalLabel("Kapan diukur")
            BotanicalSegments(listOf("Sebelum inject", "Sesudah inject", "Keduanya"),
                if (chosen.size == 2) 2 else moments.indexOf(chosen.singleOrNull()),
                tags = listOf("entry-moment-option-before_injection", "entry-moment-option-after_injection", "entry-moment-both")) { i ->
                val next = if (i == 2) moments.toSet() else setOf(moments[i])
                if (entry.measurements.any { it.filled && it.moment.isNotBlank() && it.moment !in next }) dropping = next
                else edit { it.withMoments(next) }
            }
        }
        dropping?.let { next ->
            BotanicalDialog("Hapus pengukuran ini?", "Angka yang sudah diisi untuk waktu ini ikut terhapus.", "Hapus", "Kembali",
                { dropping = null; edit { it.withMoments(next) } }, { dropping = null }, confirmTag = "entry-moment-drop-confirm")
        }
        entry.measurements.forEachIndexed { index, reading ->
            val tag = if (index == 0) "entry-" else "entry-$index-"
            fun replace(update: MeasurementDraft) = edit { draft ->
                draft.copy(measurements = draft.measurements.mapIndexed { i, row -> if (i == index) update else row })
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MeasureMoments[reading.moment]?.let {
                    Text(it, Modifier.testTag("${tag}moment-title"), style = Type.error, color = botanical.ink)
                }
                val ec = errors["measurements.$index.manual_ec"]; val ppm = errors["measurements.$index.manual_ppm"]
                val ph = errors["measurements.$index.manual_ph"]; val water = errors["measurements.$index.observations.water_temperature_c"]
                BotanicalPair({
                    DecimalField("EC", reading.ec, "${tag}ec", ec != null, "mS/cm", placeholder = "1,8") { replace(reading.copy(ec = it)) }
                }, {
                    DecimalField("PPM", reading.ppm, "${tag}ppm", ppm != null, "ppm", optional = true) { replace(reading.copy(ppm = it)) }
                })
                PairErrors(ec, ppm)
                Spacer(Modifier.height(2.dp))
                BotanicalPair({
                    DecimalField("pH", reading.ph, "${tag}ph", ph != null, optional = true) { replace(reading.copy(ph = it)) }
                }, {
                    DecimalField("Suhu air", reading.waterTemperature, "${tag}water-temperature", water != null, "°C", optional = true) { replace(reading.copy(waterTemperature = it)) }
                })
                PairErrors(ph, water)
            }
        }
        (errors["measurements"] ?: errors["ec"])?.let { BotanicalError(it) }
    }
}

@Composable
private fun DecimalField(label: String, value: String, tag: String, invalid: Boolean, suffix: String? = null, optional: Boolean = false,
    placeholder: String = "", change: (String) -> Unit) {
    BotanicalField(label, value, { change(it.replace('.', ',')) }, tag, optional = optional, placeholder = placeholder, invalid = invalid,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), suffix = suffix)
}

/** Messages of a field pair, under the pair so each has the full width. */
@Composable
internal fun PairErrors(vararg messages: String?) {
    messages.filterNotNull().distinct().forEach { Box(Modifier.farmErrorAnchor(it)) { BotanicalError(it) } }
}

/** Two fields side by side, stacked when the row is narrow or the font is large. */
@Composable
internal fun BotanicalPair(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    BoxWithConstraints {
        if (maxWidth < 280.dp || LocalDensity.current.fontScale > 1.3f) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { first(); second() }
        } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { first() }
            Box(Modifier.weight(1f)) { second() }
        }
    }
}

@Composable
internal fun ActivityAccordion(title: String, detail: String, icon: Glyph, fill: Color, ink: Color,
    expanded: Boolean, tag: String, toggle: () -> Unit, body: @Composable () -> Unit) {
    val c = botanical
    Row(Modifier.fillMaxWidth().testTag(tag).clickable(role = Role.Button, onClick = toggle)
        .semantics { stateDescription = if (expanded) "Terbuka" else "Tertutup" }.heightIn(min = 56.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BotanicalMedal(icon, fill, ink)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Type.action, color = c.ink)
            Text(detail, style = Type.saleDetail, color = c.muted)
        }
        (if (expanded) Glyph.Cu else Glyph.Cd).Draw(20, c.ink, line = true)
    }
    if (expanded) Box(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp)) { body() }
}

private val DoseUnits = listOf("L" to "Liter", "mL" to "mL", "gram" to "gram")

/** AB Mix with its unit (Liter unless changed), then the extras as one line each, "Kalsium 200 gram". */
@Composable
internal fun BotanicalNutrition(entry: EntryDraft, errors: Map<String, String>, materialName: (String) -> String?, unitName: (String) -> String?,
    edit: ((EntryDraft) -> EntryDraft) -> Unit) {
    val worker = LocalBotanicalWorker.current
    var unit by rememberSaveable(entry.id) { mutableStateOf(entry.abMixUnit.ifBlank { "L" }) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BotanicalField("AB Mix (dalam ${NutrientText.unitWord(unit)})", entry.abMixQuantity,
                { value -> edit { it.copy(abMixQuantity = value.replace('.', ','), abMixUnit = if (value.isBlank()) "" else unit) } },
                "entry-ab-mix-quantity", placeholder = "Contoh: 2", error = errors["nutrition.ab_mix"],
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            BotanicalChoices(null, unit, DoseUnits, "entry-ab-mix-unit") { value ->
                unit = value
                if (entry.abMixQuantity.isNotBlank()) edit { it.copy(abMixUnit = value) }
            }
        }
        val rows = entry.nutrition.ifEmpty { listOf(MaterialDraft()) }
        rows.forEachIndexed { index, row ->
            val saved = materialName(row.materialId)
            var text by rememberSaveable(entry.id, index, rows.size) {
                mutableStateOf(NutrientText.write(saved ?: row.name, row.quantity, row.unitName.ifBlank { unitName(row.unitId).orEmpty() }))
            }
            BotanicalField(if (index == 0) "Nutrisi tambahan" else "Nutrisi tambahan ${index + 1}", text, { value ->
                // Typing back exactly what was stored keeps the stored material and unit.
                val unchanged = saved != null && value.trim() == NutrientText.write(saved, row.quantity, unitName(row.unitId).orEmpty())
                text = value.take(180)
                val next = if (unchanged) row else NutrientText.parse(text, row, saved)
                edit { draft -> draft.copy(nutrition = if (value.isBlank() && rows.size == 1) emptyList()
                    else rows.mapIndexed { i, old -> if (i == index) next else old }) }
            }, "entry-nutrition-name-$index", optional = index == 0, placeholder = "Contoh: Kalsium 200 gram",
                error = errors["nutrition.$index"]?.let { "Tulis nama, jumlah dan satuan. Contoh: Kalsium 200 gram." })
        }
        if (entry.nutrition.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (rows.size < (if (worker) 29 else 4) && rows.last().let { it.name.isNotBlank() || it.materialId.isNotBlank() })
                BotanicalLink("Tambah nutrisi", "entry-nutrition-add", icon = Glyph.Plus) { edit { it.copy(nutrition = it.nutrition + MaterialDraft()) } }
            if (rows.size > 1) BotanicalLink("Hapus yang terakhir", "entry-nutrition-remove", color = botanical.error) {
                edit { it.copy(nutrition = it.nutrition.dropLast(1)) }
            }
        }
    }
}

/** Up to four materials, each with its own dose and unit; the spray date follows the activity. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BotanicalSpray(entry: EntryDraft, errors: Map<String, String>, sprayMaterials: List<Pair<String, String>>,
    varieties: List<Pair<String, String>>, unitName: (String) -> String?, edit: ((EntryDraft) -> EntryDraft) -> Unit) {
    val c = botanical
    val worker = LocalBotanicalWorker.current
    Column {
        if (worker) {
            BotanicalPair({
                BotanicalDate("Tanggal semprot", entry.sprayDate, "entry-spray-date", errors["spray_date"] != null) { date ->
                    edit { it.copy(sprayDate = date) }
                }
            }, {
                BotanicalChoices("Waktu semprot", entry.sprayPeriod, SprayPeriods.toList(),
                    "entry-spray-period", error = errors["spray_period"]) { period -> edit { it.copy(sprayPeriod = period) } }
            })
            Spacer(Modifier.height(12.dp))
        }
        entry.spray.forEachIndexed { index, row ->
            fun change(next: MaterialDraft) = edit { it.copy(spray = it.spray.mapIndexed { i, old -> if (i == index) next else old }) }
            val saved = sprayMaterials.firstOrNull { it.first == row.materialId }?.second
            var name by rememberSaveable(entry.id, index, entry.spray.size) { mutableStateOf(saved ?: row.name) }
            var unit by rememberSaveable(entry.id, index, entry.spray.size) { mutableStateOf(row.unitName.ifBlank { "L" }) }
            if (index > 0) HorizontalDivider(Modifier.padding(top = 14.dp, bottom = 10.dp), color = c.outline)
            Row(Modifier.fillMaxWidth().heightIn(min = if (entry.spray.size > 1) 44.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Bahan ${index + 1}", Modifier.weight(1f), style = Type.fieldLabel, color = c.ink)
                if (entry.spray.size > 1) BotanicalLink("Hapus", "entry-spray-remove-$index", color = c.error) {
                    edit { it.copy(spray = it.spray.filterIndexed { i, _ -> i != index }) }
                }
            }
            Spacer(Modifier.height(if (entry.spray.size > 1) 4.dp else 10.6.dp))
            BotanicalField("Nama bahan", name, { value ->
                name = value.take(150)
                val known = sprayMaterials.firstOrNull { it.second.equals(name.trim(), ignoreCase = true) }
                change(row.copy(materialId = known?.first.orEmpty(), name = if (known != null) "" else name))
            }, "entry-spray-name-$index", placeholder = "Contoh: Abamektin", error = errors["spray.$index.name"])
            // The master spray list stays one tap away while a name is being typed.
            val matches = if (row.materialId.isNotBlank() || name.isBlank()) emptyList()
                else sprayMaterials.filter { it.second.contains(name.trim(), ignoreCase = true) }.take(3)
            if (matches.isNotEmpty()) FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                matches.forEach { (id, label) ->
                    BotanicalChip(label, "entry-spray-match-$id", false) { name = label; change(row.copy(materialId = id, name = "")) }
                }
            }
            Spacer(Modifier.height(14.dp))
            val old = unitName(row.unitId)
            BotanicalField("Dosis (dalam ${old ?: NutrientText.unitWord(unit)})", row.quantity, { value ->
                change(row.copy(quantity = value.replace('.', ','), unitName = if (value.isBlank() || row.unitId.isNotBlank()) "" else unit))
            }, "entry-spray-quantity-$index", placeholder = "Contoh: 0,5", error = errors["spray.$index"],
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Spacer(Modifier.height(8.dp))
            BotanicalChoices(null, if (old == null) unit else null, DoseUnits, "entry-spray-unit-$index") { value ->
                unit = value
                change(row.copy(unitId = "", unitName = if (row.quantity.isBlank()) "" else value))
            }
        }
        if (entry.spray.size < (if (worker) 30 else 4)) BotanicalLink("Tambah bahan", "entry-spray-add", Modifier.padding(top = 10.dp), icon = Glyph.Plus) {
            edit { it.copy(spray = it.spray + MaterialDraft()) }
        }
        errors["spray"]?.let { BotanicalError(it) }
        if (varieties.size > 1) {
            val all = varieties.map { it.first }.toSet()
            val on = entry.sprayGroups.intersect(all)
            Text("Varietas yang disemprot", Modifier.padding(top = 12.dp, bottom = 6.dp), style = Type.fieldLabel, color = c.ink)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BotanicalChip("Semua varietas", "entry-spray-group-all", on == all) { edit { it.copy(sprayGroups = all) } }
                varieties.forEach { (id, label) ->
                    BotanicalChip(label, "entry-spray-group-$id", on != all && id in on) {
                        val next = if (on == all) setOf(id) else if (id in on) on - id else on + id
                        edit { it.copy(sprayGroups = next.ifEmpty { setOf(id) }) }
                    }
                }
            }
            errors["spray_groups"]?.let { BotanicalError(it) }
        }
        if (worker) BotanicalLink("Hapus penyemprotan", "entry-spray-close", color = c.error) {
            edit { it.copy(sprayOpen = false, spray = emptyList(), sprayGroups = emptySet(), sprayPeriod = "") }
        } else BotanicalHint(if (entry.sprayDate == entry.date) "Tanggal semprot mengikuti tanggal kegiatan." else "Disemprot ${dayText(entry.sprayDate)}.",
            Modifier.padding(top = 6.dp))
        errors["spray_date"]?.let { BotanicalError(it) }
    }
}

@Composable
internal fun BotanicalActivityContent(entry: EntryDraft, errors: Map<String, String>, message: String?, busy: Boolean,
    scope: String, detail: String?, lastAge: String?, cancel: () -> Unit, review: () -> Unit, edit: ((EntryDraft) -> EntryDraft) -> Unit,
    varieties: Set<String> = emptySet(), workerActions: WorkerFormActions? = null, run: EntryRun? = null,
    /** Title and text when the chosen day already has an entry these sections will join. */
    dayNotice: Pair<String, String>? = null,
    nutrition: @Composable () -> Unit, spray: @Composable () -> Unit) {
    val c = botanical
    var openMeasure by rememberSaveable(entry.id) { mutableStateOf(run != null || entry.hasMeasurement || entry.measurements.any { it.moment.isNotBlank() }) }
    var openNutrition by rememberSaveable(entry.id) { mutableStateOf(entry.nutritionMaterials.isNotEmpty()) }
    var openSpray by rememberSaveable(entry.id) { mutableStateOf(entry.sprayOpen) }
    var openStage by rememberSaveable(entry.id) { mutableStateOf(entry.stage.isNotBlank()) }
    var openNotes by rememberSaveable(entry.id) { mutableStateOf(entry.notes.isNotBlank()) }
    val worker = workerActions != null
    val title = if (run != null) "Cek nutrisi semua greenhouse" else if (entry.editing && !worker) "Ubah isian" else "Catat kegiatan"
    BotanicalForm(title, 1, busy, cancel, review, "botanical-activity",
        hint = if (run != null) "" else if (worker) "Periksa membuka ringkasan dulu. Catatan dikirim saat ada koneksi." else FORM_HINT,
        errors = errors, message = message, scrollKey = "activity-${entry.id}", errorTag = "entry-validation",
        liveErrors = true, steps = run == null, workerActions = workerActions) {
        if (run != null) Text("Greenhouse ${run.step} dari ${run.names.size}", Modifier.semantics { heading() },
            style = Type.cardTitle, color = c.ink)
        BotanicalScope(scope, detail)
        dayNotice?.let { (title, text) -> BotanicalBanner(text, BannerTone.Info, Modifier.testTag("entry-day-notice"), title = title) }
        if (entry.scheduleId.isNotBlank()) {
            val type = ActivityType.entries.find { it.wire == entry.scheduleType }?.label ?: "Kegiatan"
            BotanicalBanner("Dari jadwal: $type. Isi bagian ${EntryDraft.scheduleSection(entry.scheduleType)} supaya jadwal tercatat selesai.",
                BannerTone.Info, Modifier.testTag("entry-schedule"))
        }
        BotanicalTimeDate(entry.date, entry.time, errors["occurred_at"], { value -> edit { it.withDate(value) } },
            { value -> edit { it.copy(time = value, sprayPeriod = if (it.sprayOpen && !worker) EntryRules.sprayPeriod(value) else it.sprayPeriod) } })
        BotanicalAge(entry, lastAge, errors["age"], errors["age_day"], worker, edit)
        BotanicalFormCard(invalid = errors["entry"] != null, gap = 4.dp) {
            Column(Modifier.padding(bottom = 1.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Isi kegiatan", style = Type.cardTitle, color = c.ink)
                Text(buildAnnotatedString {
                    append("Isi ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("minimal satu bagian") }
                    append(". Bagian lain boleh dilewati.")
                }, style = Type.note, color = c.muted)
                errors["entry"]?.let { Box(Modifier.farmErrorAnchor(it)) { BotanicalError(it) } }
            }
            Column {
                val measureError = errors.keys.any { it == "ec" || it.startsWith("measurements") }
                ActivityAccordion("Pengukuran bila dilakukan", "EC wajib bila mengukur. PPM, pH, suhu boleh kosong.", Glyph.Drop,
                    c.sky, c.onSky, openMeasure || measureError, "entry-section-measure", {
                        openMeasure = !openMeasure
                        if (openMeasure && entry.measurements.none { it.moment.isNotBlank() }) edit { it.withMoments(setOf(EntryDraft.MomentOrder.first())) }
                    }) {
                    BotanicalMeasurements(entry, errors, edit)
                }
                HorizontalDivider(color = c.outline)
                ActivityAccordion("Nutrisi", "AB Mix dan nutrisi tambahan", Glyph.Bag, c.sage, c.ink,
                    openNutrition || errors.keys.any { it.startsWith("nutrition") }, "entry-section-nutrition", { openNutrition = !openNutrition }, nutrition)
                HorizontalDivider(color = c.outline)
                ActivityAccordion("Penyemprotan", "Bahan dan tanggal semprot", Glyph.Drop, c.terra, c.onTerra,
                    (openSpray && (!worker || entry.sprayOpen)) || errors.keys.any { it.startsWith("spray") }, "entry-section-spray", {
                        openSpray = if (worker && !entry.sprayOpen) true else !openSpray
                        if (openSpray && !entry.sprayOpen) edit { it.copy(sprayOpen = true,
                            sprayDate = if (worker) it.sprayDate.ifBlank { it.date } else it.date,
                            sprayPeriod = EntryRules.sprayPeriod(it.time),
                            sprayGroups = it.sprayGroups.ifEmpty { varieties }, spray = it.spray.ifEmpty { listOf(MaterialDraft()) }) }
                        // A section closed without anything typed in it is not a spray.
                        else if (!openSpray && entry.spray.all { it.materialId.isBlank() && it.name.isBlank() && it.quantity.isBlank() })
                            edit { it.copy(sprayOpen = false, spray = emptyList(), sprayGroups = emptySet(), sprayPeriod = "") }
                    }, spray)
                HorizontalDivider(color = c.outline)
                ActivityAccordion("Stadia atau fase", "Ketik fase yang terlihat", Glyph.Tunas, c.honey, c.onHoney,
                    openStage || errors["actual_stage"] != null, "entry-section-stage", { openStage = !openStage }) {
                    BotanicalField("Fase yang diamati", entry.stage, { value -> edit { it.copy(stage = value.take(100)) } }, "entry-stage",
                        optional = !worker, placeholder = "Contoh: pembesaran buah", error = errors["actual_stage"])
                }
                HorizontalDivider(color = c.outline)
                ActivityAccordion("Catatan", "Teks bebas", Glyph.Pencil, c.variant, c.ink,
                    openNotes || errors["notes"] != null, "entry-section-notes", { openNotes = !openNotes }) {
                    BotanicalField("Catatan", entry.notes, { value -> edit { it.copy(notes = value) } }, "entry-notes",
                        optional = !worker, error = errors["notes"], singleLine = false)
                }
            }
        }
    }
}

@Composable
internal fun BotanicalActivityReview(entry: EntryDraft, scope: String, detail: String?, busy: Boolean, message: String?,
    rows: List<KvRow>, edit: () -> Unit, save: () -> Unit, workerActions: WorkerFormActions? = null) {
    BotanicalForm(if (entry.editing && workerActions == null) "Ubah isian" else "Catat kegiatan", 2, busy, edit, save, "botanical-activity-review",
        hint = if (workerActions != null) "Catatan dikirim saat ada koneksi." else "Simpan untuk menyimpan catatan ini. Ubah untuk kembali mengisi.",
        message = message, closeTag = if (workerActions != null) "finance-back-close" else "finance-close",
        workerActions = workerActions) {
        BotanicalReviewBody(scope, detail, rows, worker = workerActions != null)
    }
}

/** Step 2 of every manager form: the scope strip and one card of label and value rows. */
@Composable
internal fun BotanicalReviewBody(scope: String, detail: String?, rows: List<KvRow>, icon: Glyph = Glyph.Gh,
    worker: Boolean = false, note: (@Composable () -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BotanicalScope(scope, detail, icon)
        BotanicalPanel {
            Column(Modifier.fillMaxWidth().padding(16.dp).testTag("review-summary")) {
                Text(if (worker) "Periksa sebelum dikirim" else "Periksa sebelum disimpan",
                    Modifier.semantics { heading() }, style = Type.cardTitle, color = botanical.ink)
                BotanicalKv(if (worker) rows.filter { it.value.isNotBlank() } else rows)
            }
        }
        note?.invoke()
    }
}

/** Every filled part of an entry as label and value; Ringkasan and the record's own page share it. */
internal fun activityRows(entry: EntryDraft, materialName: (String) -> String?, unitName: (String) -> String?, varieties: Map<String, String>): List<KvRow> = buildList {
    fun dose(row: MaterialDraft) = NutrientText.write(materialName(row.materialId) ?: row.name.trim().ifBlank { "Bahan" }, row.quantity, row.unitName.ifBlank { unitName(row.unitId).orEmpty() })
    add(KvRow("Waktu", whenText(entry.date, entry.time), "summary-time"))
    add(KvRow("Umur tanaman", "${entry.ageBasis.uppercase(Locale.ROOT)} ${entry.ageDay}".trim(), "summary-age"))
    val read = entry.measurements.filter { it.filled }
    read.forEachIndexed { i, block ->
        val moment = MeasureMoments[block.moment]?.lowercase(Locale.ROOT)
        val tag = if (i == 0) "summary-measurement" else "summary-measurement-$i"
        // With two readings each pH and temperature names its moment.
        val suffix = if (read.size > 1 && moment != null) " $moment" else ""
        add(KvRow(listOfNotNull("EC", moment).joinToString(" "), listOfNotNull("${measureText(block.ec)} mS/cm",
            block.ppm.takeIf { it.isNotBlank() }?.let { "PPM ${measureText(it)}" }).joinToString(" · "), tag))
        if (block.ph.isNotBlank()) add(KvRow("pH$suffix", measureText(block.ph), "$tag-ph"))
        if (block.waterTemperature.isNotBlank()) add(KvRow("Suhu air$suffix", "${measureText(block.waterTemperature)} °C", "$tag-water"))
    }
    if (entry.nutritionMaterials.isNotEmpty()) add(KvRow("Nutrisi", entry.nutritionMaterials.joinToString(", ", transform = ::dose), "summary-nutrition"))
    if (entry.hasSpray) {
        val all = varieties.isNotEmpty() && entry.sprayGroups.containsAll(varieties.keys)
        add(KvRow("Penyemprotan", entry.spray.joinToString(", ", transform = ::dose) + " · " +
            if (all && varieties.size > 1) "Semua varietas" else entry.sprayGroups.sorted().joinToString(", ") { varieties[it] ?: "Varietas" }, "summary-spray"))
        if (entry.sprayDate != entry.date) add(KvRow("Tanggal semprot", dayText(entry.sprayDate), "summary-spray-date"))
    }
    if (entry.stage.isNotBlank()) add(KvRow("Stadia", entry.stage, "summary-stage"))
    if (entry.notes.isNotBlank()) add(KvRow("Catatan", entry.notes, "summary-notes"))
}

/** "Minggu, 13 Des 2026, 09.15 WIB", the way Ringkasan writes a moment. */
internal fun whenText(date: String, time: String): String =
    if (time.isBlank()) dayText(date) else "${dayText(date)}, ${time.trim().take(5).replace(':', '.')} WIB"
