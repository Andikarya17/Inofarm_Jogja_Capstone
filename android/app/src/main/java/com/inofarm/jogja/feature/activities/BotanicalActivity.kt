package com.inofarm.jogja.feature.activities

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import com.inofarm.jogja.feature.activities.domain.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun BotanicalEntryFrame(title: String, step: Int, busy: Boolean, back: () -> Unit, save: () -> Unit,
    hint: String, tag: String, showErrors: Boolean = false, body: @Composable ColumnScope.() -> Unit) {
    val c = botanical
    val reviewing = step == 2
    val scroll = rememberScrollState()
    LaunchedEffect(showErrors) { if (showErrors) scroll.scrollTo(0) }
    Column(Modifier.fillMaxSize().background(c.background).testTag(tag)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 61.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(back, Modifier.testTag("finance-close").semantics { contentDescription = if (reviewing) "Ubah" else "Batal" },
                enabled = !busy) { Glyph.Close.Draw() }
            Spacer(Modifier.width(8.dp))
            Text(title, style = Type.page, color = c.ink, modifier = Modifier.semantics { heading() })
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 30.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("1 · Isi data", "2 · Ringkasan").forEachIndexed { index, label ->
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.fillMaxWidth().height(4.dp).background(if (index + 1 == step) c.ink else c.outline,
                        RoundedCornerShape(4.dp)))
                    Text(label, style = Type.hint, color = c.ink)
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 20.dp)
            .padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = body)
        Text(hint, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), style = Type.hint, color = c.muted)
        BotanicalBottom {
            BotanicalButton(if (reviewing) "Ubah" else "Batal", if (reviewing) "finance-back" else "finance-cancel",
                !busy, Modifier.weight(1f), outline = true, click = back)
            BotanicalButton(if (busy) "Menyimpan…" else "Simpan", if (reviewing) "finance-queue" else "finance-review",
                !busy, Modifier.weight(1.33f), icon = if (reviewing && !busy) Glyph.Check else null, click = save)
        }
    }
}

@Composable
internal fun BotanicalEntryScope(title: String, detail: String?, icon: Glyph = Glyph.Gh) {
    val c = botanical
    Row(Modifier.fillMaxWidth().background(c.primary, RoundedCornerShape(18.dp)).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        BotanicalMedal(icon, c.onPrimary.copy(alpha = .16f), c.onPrimary)
        Column {
            Text(title, style = Type.cardTitle, color = c.onPrimary)
            if (detail != null) Text(detail, style = Type.saleDetail, color = c.onPrimary)
        }
    }
}

@Composable
internal fun BotanicalTimeDate(date: String, time: String, errors: String?, dateChanged: (String) -> Unit,
    timeChanged: (String) -> Unit) {
    val c = botanical
    val context = LocalContext.current
    val theme = if (LocalFarmTheme.current.dark) android.R.style.Theme_Material_Dialog_Alert else android.R.style.Theme_Material_Light_Dialog_Alert
    val day = runCatching { LocalDate.parse(date.trim()) }.getOrNull()
    val hour = runCatching { LocalTime.parse(time.trim()) }.getOrNull()
    ActivityPanel(errors != null) {
        ActivityHeading("Waktu (WIB)", Glyph.Clock, c.variant, c.ink)
        FieldPair({
            PickerCell("Tanggal", day?.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) ?: date, "entry-date", Glyph.Cal, errors != null) {
                val initial = day ?: LocalDate.now(ActivityDraft.WIB)
                DatePickerDialog(context, theme, { _, year, month, dayOfMonth -> dateChanged(LocalDate.of(year, month + 1, dayOfMonth).toString()) },
                    initial.year, initial.monthValue - 1, initial.dayOfMonth).show()
            }
        }, {
            PickerCell("Jam", time.take(5), "entry-time", Glyph.Clock, errors != null) {
                val initial = hour ?: LocalTime.now(ActivityDraft.WIB)
                TimePickerDialog(context, theme, { _, h, m ->
                    timeChanged(LocalTime.of(h, m, hour?.second ?: 0).format(DateTimeFormatter.ofPattern(if ((hour?.second ?: 0) == 0) "HH:mm" else "HH:mm:ss")))
                }, initial.hour, initial.minute, true).show()
            }
        })
        errors?.let { ActivityError(it) }
    }
}

@Composable
private fun PickerCell(label: String, value: String, tag: String, icon: Glyph, invalid: Boolean, click: () -> Unit) {
    val c = botanical
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, style = Type.fieldLabel, color = c.ink)
        val shape = RoundedCornerShape(14.dp)
        Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(shape).border(1.5.dp, if (invalid) c.error else c.outline, shape)
            .testTag("$tag-picker").clickable(role = Role.Button, onClick = click)
            .semantics { contentDescription = "$label $value. Ubah $label" }.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(value, Modifier.weight(1f).testTag(tag), style = Type.field, color = c.ink)
            icon.Draw(18, c.ink, line = true)
        }
    }
}

@Composable
internal fun BotanicalAge(entry: EntryDraft, lastAge: String?, error: String?, edit: ((EntryDraft) -> EntryDraft) -> Unit) {
    val c = botanical
    val selected = listOf("hss", "hst").indexOf(entry.ageBasis)
    ActivityPanel(error != null) {
        ActivityHeading("Umur tanaman", Glyph.Tunas, c.sage, c.ink, "Wajib")
        lastAge?.let { Text("Terakhir dicatat: $it", Modifier.testTag("entry-age-last"), style = Type.hint, color = c.muted) }
        Text("Dihitung dari", style = Type.fieldLabel, color = c.ink)
        BotanicalSegments(listOf("HSS · sejak semai", "HST · sejak tanam"), selected,
            tags = listOf("entry-age-basis-option-hss", "entry-age-basis-option-hst")) { i ->
            edit { it.copy(ageBasis = listOf("hss", "hst")[i]) }
        }
        if (error != null && selected == -1) ActivityError(error)
        BotanicalField("Hari ke", entry.ageDay, { value -> edit { it.copy(ageDay = value.filter(Char::isDigit).take(4)) } },
            "entry-age-day", placeholder = "Contoh: 9", error = error?.takeIf { selected != -1 }, invalid = error != null && (selected != -1 || entry.ageDay.isBlank()),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), suffix = entry.ageBasis.uppercase(Locale.ROOT).ifBlank { "hari" })
        Text("Ketik sesuai catatan lapangan. Aplikasi tidak menghitungnya otomatis.", style = Type.hint, color = c.muted)
    }
}

@Composable
internal fun BotanicalMeasurements(entry: EntryDraft, errors: Map<String, String>, edit: ((EntryDraft) -> EntryDraft) -> Unit) {
    val c = botanical
    val moments = EntryDraft.MomentOrder
    val chosen = entry.measurements.map { it.moment }.filter { it in moments }.toSet()
    var dropping by remember { mutableStateOf<Set<String>?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Kapan diukur", style = Type.fieldLabel, color = c.ink)
        BotanicalSegments(listOf("Sebelum inject", "Sesudah inject", "Keduanya"),
            if (chosen.size == 2) 2 else moments.indexOf(chosen.singleOrNull()),
            tags = listOf("entry-moment-option-before_injection", "entry-moment-option-after_injection", "entry-moment-both")) { i ->
            val next = if (i == 2) moments.toSet() else setOf(moments[i])
            if (entry.measurements.any { it.filled && it.moment.isNotBlank() && it.moment !in next }) dropping = next
            else edit { it.withMoments(next) }
        }
        dropping?.let { next ->
            FarmDangerDialog("Hapus pengukuran ini?", listOf("Angka yang sudah diisi untuk waktu ini ikut terhapus."), false, null,
                { dropping = null; edit { it.withMoments(next) } }, { dropping = null }, null)
        }
        entry.measurements.forEachIndexed { index, reading ->
            val tag = if (index == 0) "entry-" else "entry-$index-"
            fun replace(update: MeasurementDraft) = edit { draft ->
                draft.copy(measurements = draft.measurements.mapIndexed { i, row -> if (i == index) update else row })
            }
            MeasureMoments[reading.moment]?.let {
                Text(it, Modifier.testTag("${tag}moment-title"), style = Type.label, color = c.ink)
            }
            FieldPair({
                DecimalField("EC", reading.ec, "${tag}ec", errors["measurements.$index.manual_ec"], "mS/cm", placeholder = "1,8") { replace(reading.copy(ec = it)) }
            }, {
                DecimalField("PPM", reading.ppm, "${tag}ppm", errors["measurements.$index.manual_ppm"], "ppm", optional = true) { replace(reading.copy(ppm = it)) }
            })
            FieldPair({
                DecimalField("pH", reading.ph, "${tag}ph", errors["measurements.$index.manual_ph"], optional = true) { replace(reading.copy(ph = it)) }
            }, {
                DecimalField("Suhu air", reading.waterTemperature, "${tag}water-temperature", errors["measurements.$index.observations.water_temperature_c"],
                    "°C", optional = true) { replace(reading.copy(waterTemperature = it)) }
            })
        }
        (errors["measurements"] ?: errors["ec"])?.let { ActivityError(it) }
    }
}

@Composable
private fun DecimalField(label: String, value: String, tag: String, error: String?, suffix: String? = null, optional: Boolean = false,
    placeholder: String = "", change: (String) -> Unit) {
    BotanicalField(label, value, change, tag, optional = optional, placeholder = placeholder, error = error,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), suffix = suffix)
}

@Composable
private fun FieldPair(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    BoxWithConstraints {
        if (maxWidth < 280.dp || LocalDensity.current.fontScale > 1.3f) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { first(); second() }
        } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { first() }
            Box(Modifier.weight(1f)) { second() }
        }
    }
}

@Composable
internal fun ActivityHeading(label: String, icon: Glyph, fill: Color, color: Color, badge: String? = null, detail: String? = null,
    end: @Composable (() -> Unit)? = null) {
    val c = botanical
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BotanicalMedal(icon, fill, color)
        Column(Modifier.weight(1f)) {
            Text(label, style = Type.cardTitle, color = c.ink)
            if (detail != null) Text(detail, style = Type.hint, color = c.muted)
        }
        if (badge != null) Text(badge, Modifier.background(c.variant, RoundedCornerShape(100)).padding(horizontal = 8.dp, vertical = 3.dp),
            style = Type.caption, color = c.muted)
        end?.invoke()
    }
}

@Composable
private fun ActivityPanel(invalid: Boolean, body: @Composable ColumnScope.() -> Unit) {
    BotanicalPanel(if (invalid) Modifier.border(1.5.dp, botanical.error, RoundedCornerShape(22.dp)) else Modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(11.dp), content = body)
    }
}

@Composable
internal fun ActivityError(message: String) {
    Text(message, style = Type.fieldLabel, color = botanical.error)
}

@Composable
internal fun ActivityAccordion(title: String, detail: String, icon: Glyph, fill: Color, ink: Color,
    expanded: Boolean, tag: String, toggle: () -> Unit, body: @Composable () -> Unit) {
    val c = botanical
    Box(Modifier.fillMaxWidth().testTag(tag).clickable(role = Role.Button, onClick = toggle)
        .semantics { stateDescription = if (expanded) "Terbuka" else "Tertutup" }.padding(vertical = 5.dp)) {
        ActivityHeading(title, icon, fill, ink, detail = detail, end = {
            (if (expanded) Glyph.Cu else Glyph.Cd).Draw(19, c.ink, line = true)
        })
    }
    if (expanded) Box(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp)) { body() }
}

@Composable
internal fun BotanicalActivityContent(entry: EntryDraft, errors: Map<String, String>, message: String?, busy: Boolean,
    scope: String, detail: String?, lastAge: String?, cancel: () -> Unit, review: () -> Unit, edit: ((EntryDraft) -> EntryDraft) -> Unit,
    nutrition: @Composable () -> Unit, spray: @Composable () -> Unit) {
    val c = botanical
    var openMeasure by rememberSaveable(entry.id) { mutableStateOf(true) }
    var openNutrition by rememberSaveable(entry.id) { mutableStateOf(entry.nutritionMaterials.isNotEmpty()) }
    var openSpray by rememberSaveable(entry.id) { mutableStateOf(entry.sprayOpen) }
    var openStage by rememberSaveable(entry.id) { mutableStateOf(entry.stage.isNotBlank()) }
    var openNotes by rememberSaveable(entry.id) { mutableStateOf(entry.notes.isNotBlank()) }
    BotanicalEntryFrame(if (entry.editing) "Ubah isian" else "Catat kegiatan", 1, busy, cancel, review,
        "Simpan membuka Ringkasan dulu. Data belum tersimpan sebelum Anda menekan Simpan di sana.", "botanical-activity", showErrors = errors.isNotEmpty()) {
        if (errors.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().background(c.errorContainer, RoundedCornerShape(16.dp)).padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph.Alert.Draw(20, c.error)
                Text("Belum bisa disimpan. Periksa ${errors.size} isian yang ditandai merah.", style = Type.label, color = c.error,
                    modifier = Modifier.testTag("entry-validation").semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
        message?.let { com.inofarm.jogja.feature.Notice(it, true) }
        BotanicalEntryScope(scope, detail)
        if (entry.scheduleId.isNotBlank()) {
            val type = ActivityType.entries.find { it.wire == entry.scheduleType }?.label ?: "Kegiatan"
            Text("Dari jadwal: $type. Isi bagian ${EntryDraft.scheduleSection(entry.scheduleType)} supaya jadwal tercatat selesai.",
                Modifier.testTag("entry-schedule"), style = Type.body, color = c.ink)
        }
        BotanicalTimeDate(entry.date, entry.time, errors["occurred_at"], { value -> edit { it.withDate(value) } },
            { value -> edit { it.copy(time = value) } })
        BotanicalAge(entry, lastAge, errors["age"], edit)
        ActivityPanel(false) {
            Column {
                Text("Isi kegiatan", style = Type.cardTitle, color = c.ink)
                Text("Isi minimal satu bagian. Bagian lain boleh dilewati.", style = Type.hint, color = c.muted)
            }
            Column {
                val measureError = errors.keys.any { it == "ec" || it.startsWith("measurements") }
                ActivityAccordion("Pengukuran bila dilakukan", "EC wajib bila mengukur. PPM, pH, suhu boleh kosong.", Glyph.Drop,
                    c.sky, c.onSky, openMeasure || measureError, "entry-section-measure", { openMeasure = !openMeasure }) {
                    BotanicalMeasurements(entry, errors, edit)
                }
                HorizontalDivider(color = c.outline)
                ActivityAccordion("Nutrisi", "AB Mix dan nutrisi tambahan", Glyph.Bag, c.sage, c.ink,
                    openNutrition || errors.keys.any { it.startsWith("nutrition") }, "entry-section-nutrition", { openNutrition = !openNutrition }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { nutrition() }
                }
                HorizontalDivider(color = c.outline)
                ActivityAccordion("Penyemprotan", "Bahan dan tanggal semprot", Glyph.Drop, c.terra, c.onTerra,
                    openSpray || errors.keys.any { it.startsWith("spray") }, "entry-section-spray", { openSpray = !openSpray }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { spray() }
                }
                HorizontalDivider(color = c.outline)
                ActivityAccordion("Stadia atau fase", "Ketik fase yang terlihat", Glyph.Tunas, c.honey, c.onHoney,
                    openStage || errors["actual_stage"] != null, "entry-section-stage", { openStage = !openStage }) {
                    BotanicalField("Fase yang diamati", entry.stage, { value -> edit { it.copy(stage = value.take(100)) } }, "entry-stage",
                        optional = true, placeholder = "Contoh: pembesaran buah", error = errors["actual_stage"])
                }
                HorizontalDivider(color = c.outline)
                ActivityAccordion("Catatan", "Teks bebas", Glyph.Pencil, c.variant, c.ink,
                    openNotes || errors["notes"] != null, "entry-section-notes", { openNotes = !openNotes }) {
                    BotanicalField("Catatan", entry.notes, { value -> edit { it.copy(notes = value) } }, "entry-notes",
                        optional = true, error = errors["notes"], singleLine = false)
                }
            }
            errors["entry"]?.let { ActivityError(it) }
        }
    }
}
