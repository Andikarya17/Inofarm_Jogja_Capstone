package com.inofarm.jogja.feature.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.cultivation.ManualTime
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.core.network.FinanceApiFailure
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.feature.DISCARD_TEXT
import com.inofarm.jogja.feature.DISCARD_TITLE
import com.inofarm.jogja.feature.activities.BotanicalDate
import com.inofarm.jogja.feature.activities.BotanicalTime
import com.inofarm.jogja.feature.auth.userMessage
import com.inofarm.jogja.feature.financehome.ButtonPair
import com.inofarm.jogja.feature.history.BotanicalLinkRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.util.UUID

private fun JSONObject.word(key: String) = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
internal val ScheduleKinds = listOf("measurement" to "Pengukuran", "nutrition" to "Nutrisi", "spray" to "Penyemprotan", "stage" to "Stadia", "general" to "Umum")

/** One plan of a greenhouse: a single moment for one planting group, as the server keeps it. */
internal class ScheduleLine(val id: String, val title: String, val detail: String, val past: Boolean) {
    companion object {
        fun of(row: JSONObject, now: OffsetDateTime): ScheduleLine {
            val kind = ScheduleKinds.find { it.first == row.optString("activity_type") }?.second ?: "Kegiatan"
            val at = runCatching { OffsetDateTime.parse(row.getString("planned_at")).atZoneSameInstant(ManualTime.WIB) }.getOrNull()
            val notes = row.word("notes")
            return ScheduleLine(row.getString("id"), notes ?: kind, listOfNotNull(kind.takeIf { notes != null }, at?.let { "${dayMonthLabel(it.toLocalDate())} · %02d.%02d WIB".format(it.hour, it.minute) }).joinToString(" · "), at != null && at.toInstant() < now.toInstant())
        }
    }
}

/** Jadwal kegiatan GH (092): plans still to come first. */
@Composable
internal fun SchedulePage(name: String, rows: List<ScheduleLine>?, message: String?, busy: Boolean, canAdd: Boolean, back: () -> Unit, open: (String) -> Unit, add: () -> Unit, retry: () -> Unit, resume: @Composable () -> Unit = {}) {
    val c = botanical
    Column(Modifier.fillMaxSize().background(c.background).testTag("schedule-page")) {
        BotanicalTop("Jadwal kegiatan $name".trim(), back, "kelola-back")
        Column(Modifier.weight(1f).testTag("admin-list").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            resume()
            Text("Jadwal tampil di Beranda pekerja sebagai pengingat. Tidak mengisi catatan otomatis. Ketuk jadwal untuk mengubah atau menghapus.", Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp), style = Type.note, color = c.muted)
            message?.let { BotanicalBanner(it, if (rows == null) BannerTone.Bad else BannerTone.Info, Modifier.padding(bottom = 12.dp)); if (rows == null) BotanicalLink("Coba lagi", "schedule-retry", enabled = !busy, click = retry) }
            if (rows == null) { if (message == null) FarmSkeleton("Memuat jadwal…", tag = "schedule-loading") { SkeletonRows(3, 76.dp) }; return@Column }
            BotanicalPanel {
                if (rows.isEmpty()) BotanicalEmpty(Glyph.Cal, "Belum ada jadwal", if (canAdd) "Contoh: ukur EC dan PPM besok pagi pukul 07.00." else "Jadwal dibuat untuk tanaman yang sedang berjalan. Mulai semai dulu di $name.", bg = c.variant)
                rows.forEachIndexed { i, row -> if (i > 0) HorizontalDivider(color = c.outline); BotanicalLinkRow(row.title, if (row.past) "${row.detail} · sudah lewat" else row.detail, Glyph.Cal, c.variant, c.ink, "admin-row-${row.id}", !busy) { open(row.id) } }
            }
        }
        BotanicalBottom { BotanicalButton("Tambah jadwal", "admin-new", !busy && canAdd, Modifier.fillMaxWidth(), Glyph.Plus, click = add) }
    }
}

/** Tambah jadwal and Ubah jadwal (093, 094). [groups] are the plantings to choose from; one is picked by itself. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScheduleBody(editing: Boolean, values: Map<String, String>, groups: List<Pair<String, String>>, reviewing: Boolean, pending: Boolean, busy: Boolean, errors: Map<String, String>, message: String?, saveEnabled: Boolean, edit: (String, String) -> Unit,
    close: () -> Unit, review: () -> Unit, back: () -> Unit, save: () -> Unit, delete: () -> Unit, conflict: (@Composable () -> Unit)? = null) {
    val enabled = !busy && !pending
    val (day, time) = remember(values["planned_at"]) { runCatching { ManualTime.decode(values["planned_at"].orEmpty()) }.getOrDefault("" to "") }
    val kind = ScheduleKinds.find { it.first == values["activity_type"] }?.second
    BotanicalSheetBody(if (reviewing) "Ringkasan jadwal" else if (editing) "Ubah jadwal" else "Tambah jadwal", "admin-sheet", "admin-close", !busy, close) {
        message?.let { BotanicalBanner(it, BannerTone.Bad) }
        conflict?.invoke()
        if (reviewing) {
            BotanicalKv(listOfNotNull(KvRow("Kegiatan", values["notes"]?.trim().orEmpty().ifBlank { kind.orEmpty() }), KvRow("Jenis", kind.orEmpty()), groups.find { it.first == values["planting_group_id"] }?.let { KvRow("Varietas", it.second) },
                KvRow("Waktu", "${runCatching { dateLabel(LocalDate.parse(day)) }.getOrDefault(day)}, ${time.take(5).replace(':', '.')} WIB")))
            ButtonPair({ BotanicalButton("Ubah", "admin-summary-back", !busy, it, outline = true, compact = true, click = back) }, { BotanicalButton(if (busy) "Menyimpan…" else "Simpan", "admin-save", !busy, it, Glyph.Check, compact = true, click = save) })
            return@BotanicalSheetBody
        }
        fun moment(d: String, t: String) = edit("planned_at", if (d.isBlank()) "" else runCatching { ManualTime.encode(d, t.ifBlank { "07:00" }) }.getOrDefault(""))
        BotanicalField("Kegiatan", values["notes"].orEmpty(), { edit("notes", it.take(200)) }, "admin-notes", placeholder = "Contoh: Ukur EC dan PPM", enabled = enabled, error = errors["notes"])
        if (LocalDensity.current.fontScale > 1.4f) { BotanicalDate("Tanggal", day, "admin-planned_at", "planned_at" in errors) { moment(it, time) }; BotanicalTime("Jam (WIB)", time.take(5), "admin-planned_at-time", "planned_at" in errors) { moment(day, it) } }
        else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Box(Modifier.weight(1f)) { BotanicalDate("Tanggal", day, "admin-planned_at", "planned_at" in errors) { moment(it, time) } }; Box(Modifier.weight(1f)) { BotanicalTime("Jam (WIB)", time.take(5), "admin-planned_at-time", "planned_at" in errors) { moment(day, it) } } }
        errors["planned_at"]?.let { BotanicalError(it) }
        BotanicalChoices("Jenis", values["activity_type"], ScheduleKinds, "admin-activity_type", error = errors["activity_type"], enabled = { enabled }) { edit("activity_type", it) }
        if (!editing && groups.size > 1) BotanicalChoices("Varietas", values["planting_group_id"], groups, "admin-planting_group_id", error = errors["planting_group_id"], enabled = { enabled }) { edit("planting_group_id", it) }
        Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BotanicalButton(if (pending) "Kirim ulang" else "Simpan jadwal", "admin-submit", !busy && saveEnabled, Modifier.fillMaxWidth(), compact = true, click = review)
            if (editing && !pending) BotanicalButton("Hapus jadwal", "admin-delete", !busy, Modifier.fillMaxWidth(), outline = true, danger = true, compact = true, click = delete)
        }
    }
}

internal fun scheduleErrors(values: Map<String, String>): Map<String, String> = buildMap {
    if (values["notes"].isNullOrBlank()) put("notes", "Isi nama kegiatannya.")
    if (values["activity_type"].isNullOrBlank()) put("activity_type", "Pilih jenis kegiatan.")
    if (values["planned_at"].isNullOrBlank()) put("planned_at", "Pilih tanggal dan jam.")
    if (values["planting_group_id"].isNullOrBlank()) put("planting_group_id", "Pilih varietasnya.")
}

/** Lowest and highest wanted value of one reading, as typed. */
internal class TargetKind(val parameter: String, val label: String, val unit: String, val wire: String, val most: BigDecimal)
internal val TargetKinds = listOf(TargetKind("manual_ec", "EC", "mS/cm", "mS/cm", BigDecimal("10")), TargetKind("manual_ppm", "PPM", "ppm", "ppm", BigDecimal("5000")), TargetKind("manual_ph", "pH", "", "pH", BigDecimal("14")))

/** [low] and [high] by parameter. */
internal data class TargetDraft(val low: Map<String, String> = emptyMap(), val high: Map<String, String> = emptyMap()) {
    val blank get() = low.values.all { it.isBlank() } && high.values.all { it.isBlank() }
    fun text(kind: TargetKind): String? = if (low[kind.parameter].isNullOrBlank()) null else "${low[kind.parameter]} sampai ${high[kind.parameter]} ${kind.unit}".trim()

    fun errors(): Map<String, String> = buildMap {
        TargetKinds.forEach { kind ->
            val a = low[kind.parameter].orEmpty().trim(); val b = high[kind.parameter].orEmpty().trim()
            val x = number(a); val y = number(b)
            when {
                a.isEmpty() && b.isEmpty() -> Unit
                a.isEmpty() || b.isEmpty() -> put(kind.parameter, "Isi batas terendah dan tertinggi ${kind.label}.")
                x == null || y == null -> put(kind.parameter, "${kind.label} harus angka, misalnya 1,8.")
                y > kind.most -> put(kind.parameter, "${kind.label} paling tinggi ${FarmFormat.number(kind.most, 0)}.")
                x >= y -> put(kind.parameter, "Batas terendah ${kind.label} harus lebih kecil dari yang tertinggi.")
            }
        }
    }

    companion object {
        fun number(text: String): BigDecimal? = text.trim().takeIf { Regex("""\d{1,5}([.,]\d{1,3})?""").matches(it) }?.replace(',', '.')?.toBigDecimal()

        /** The targets in force for measurements; the first planting speaks for the greenhouse. */
        fun of(rows: List<JSONObject>, groups: List<String>): TargetDraft {
            fun bound(key: String) = TargetKinds.associate { kind -> kind.parameter to (current(rows, groups.firstOrNull(), kind)?.word(key)?.let { FarmFormat.input(it) } ?: "") }
            return TargetDraft(bound("minimum"), bound("maximum"))
        }
        fun current(rows: List<JSONObject>, group: String?, kind: TargetKind): JSONObject? = rows.firstOrNull { it.optBoolean("active", true) && it.optString("planting_group_id") == group && it.optString("activity_type") == "measurement" && it.optString("parameter") == kind.parameter }

        /**
         * What has to be written so every planting in [groups] has this draft's limits: a new target, a changed one, or
         * one turned off when its limits were cleared. A target that already matches is left alone.
         */
        fun changes(draft: TargetDraft, rows: List<JSONObject>, groups: List<String>, now: String, newId: (String) -> String): List<AdminForm> = groups.flatMap { group -> TargetKinds.mapNotNull { kind ->
            val old = current(rows, group, kind)
            val low = number(draft.low[kind.parameter].orEmpty()); val high = number(draft.high[kind.parameter].orEmpty())
            fun same(key: String, value: BigDecimal?) = old?.word(key)?.toBigDecimalOrNull()?.let { value != null && it.compareTo(value) == 0 } ?: (value == null)
            when {
                old == null && low == null -> null
                old == null -> AdminForm(AdminResource.TARGET, newId("$group|${kind.parameter}"), values = mapOf("planting_group_id" to group, "activity_type" to "measurement", "parameter" to kind.parameter, "unit" to kind.wire,
                    "effective_from" to now, "minimum" to low!!.toPlainString(), "maximum" to high!!.toPlainString()))
                low == null -> AdminForm.edit(AdminResource.TARGET, old).let { it.copy(values = it.values + ("active" to "false")) }
                same("minimum", low) && same("maximum", high) -> null
                // A single wanted value from the old form may fall outside the new limits, so it goes.
                else -> AdminForm.edit(AdminResource.TARGET, old).let { it.copy(values = it.values + mapOf("minimum" to low.toPlainString(), "maximum" to high!!.toPlainString(), "target_value" to "")) }
            }
        } }
    }
}

/** Target EC, PPM dan pH (095) and its Ringkasan. */
@Composable
internal fun TargetForm(name: String, draft: TargetDraft, step: Int, has: Boolean, busy: Boolean, errors: Map<String, String>, message: String?, note: String?, change: (TargetDraft) -> Unit, back: () -> Unit, next: () -> Unit, delete: () -> Unit) {
    val c = botanical
    BotanicalForm("Target EC, PPM dan pH", step, busy, back, next, "target-form", errors = errors, message = message, closeTag = "target-close", backTag = if (step == 1) "target-cancel" else "target-back", saveTag = if (step == 1) "target-next" else "target-save",
        hint = if (step == 1) FORM_HINT else "Simpan untuk menyimpan target ini. Ubah untuk kembali mengisi.") {
        BotanicalScope("Target $name", "Pembanding di tren pengukuran", Glyph.Drop)
        if (step == 2) { BotanicalFormCard(gap = 0.dp) { BotanicalKv(TargetKinds.map { KvRow(it.label, draft.text(it) ?: "Tanpa target") }) }; return@BotanicalForm }
        BotanicalFormCard(invalid = errors.isNotEmpty(), gap = 0.dp) {
            Text("Batas yang diinginkan", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
            Text("Kosongkan yang tidak dipakai. Target hanya pembanding di tren, tidak mengubah dosis.", Modifier.padding(top = 2.dp), style = Type.note, color = c.muted)
            TargetKinds.forEach { kind ->
                Row(Modifier.padding(top = 14.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { Text(kind.label, style = Type.fieldLabel, color = c.ink); if (kind.unit.isNotEmpty()) Text(kind.unit, style = Type.optional, color = c.muted) }
                val cell: @Composable (String, Map<String, String>, String, (String) -> Unit) -> Unit = { label, from, tag, set -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(label, style = Type.hint, color = c.ink)
                    BotanicalField("", from[kind.parameter].orEmpty(), { set(it.take(9)) }, "target-${kind.parameter}-$tag", enabled = !busy, invalid = kind.parameter in errors, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)) } }
                val low: @Composable () -> Unit = { cell("Paling rendah", draft.low, "low") { change(draft.copy(low = draft.low + (kind.parameter to it))) } }
                val high: @Composable () -> Unit = { cell("Paling tinggi", draft.high, "high") { change(draft.copy(high = draft.high + (kind.parameter to it))) } }
                if (LocalDensity.current.fontScale > 1.4f) { low(); Spacer(Modifier.height(8.dp)); high() }
                else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Box(Modifier.weight(1f)) { low() }; Box(Modifier.weight(1f)) { high() } }
                errors[kind.parameter]?.let { Spacer(Modifier.height(6.dp)); BotanicalError(it) }
            }
            note?.let { BotanicalHint(it, Modifier.padding(top = 10.dp)) }
        }
        if (has) BotanicalButton("Hapus target $name", "target-delete", !busy, Modifier.fillMaxWidth(), Glyph.Close, outline = true, danger = true, compact = true, click = delete)
    }
}

/** Reads the targets of one greenhouse and writes only what changed, one after the other; a retry goes on where it stopped. */
@Composable
internal fun TargetScreen(session: FinanceSession, repository: AdminRepository, greenhouse: String, onChanged: () -> Unit, back: () -> Unit) {
    val ticket = repository.vault.generation
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf<Triple<String, List<JSONObject>, List<Pair<String, String>>>?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var draft by remember { mutableStateOf(TargetDraft()) }
    var start by remember { mutableStateOf(TargetDraft()) }
    var step by remember { mutableIntStateOf(1) }
    var errors by remember { mutableStateOf(emptyMap<String, String>()) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf("") }
    val operations = remember { mutableMapOf<String, JSONObject>() }
    val ids = remember { mutableMapOf<String, String>() }
    suspend fun read(): Triple<String, List<JSONObject>, List<Pair<String, String>>> {
        val name = repository.options(session, ticket, "greenhouses", null).first { it.optString("id") == greenhouse }.optString("name")
        val open = repository.options(session, ticket, "seasons", greenhouse).filter { it.optString("status") == "open" }.map { it.getString("id") }
        val varieties = repository.options(session, ticket, "varieties", greenhouse).associate { it.getString("id") to it.optString("name") }
        val groups = repository.options(session, ticket, "planting-groups", greenhouse).filter { it.optBoolean("active", true) && it.optString("season_id") in open }.map { it.getString("id") to varieties[it.optString("variety_id")].orEmpty() }
        return Triple(name, repository.options(session, ticket, "targets", greenhouse), groups)
    }
    LaunchedEffect(attempt) {
        try { val data = read(); loaded = data; draft = TargetDraft.of(data.second, data.third.map { it.first }); start = draft; failure = null }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { failure = userMessage(error) }
    }
    fun write(next: TargetDraft) {
        if (busy) return
        busy = true; message = null
        scope.launch {
            try {
                // The server's rows are read again first, so a part that already went through is not sent twice.
                val (_, rows, groups) = read()
                for (form in TargetDraft.changes(next, rows, groups.map { it.first }, OffsetDateTime.now(ManualTime.WIB).withNano(0).toString()) { key -> ids.getOrPut(key) { UUID.randomUUID().toString() } }) {
                    val operation = operations.getOrPut("${form.id}|${form.version}|${form.values - "effective_from"}") { repository.buildOperation(session, ticket, form) }
                    try { repository.sendOperation(session, ticket, form, operation) } catch (known: FinanceApiFailure) { if (known.code != "entity_exists") throw known }
                }
                onChanged(); back()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { message = if (error is java.io.IOException) "Tidak ada koneksi. Tekan Simpan lagi saat online; yang sudah tersimpan tidak dikirim ulang." else userMessage(error); ask = "" }
            finally { busy = false }
        }
    }
    fun leave() { if (busy) return; if (step == 2) step = 1 else if (draft != start) ask = "discard" else back() }
    androidx.activity.compose.BackHandler { leave() }
    val data = loaded
    if (data == null || data.third.isEmpty()) { Column(Modifier.fillMaxSize().background(botanical.background)) {
        BotanicalTop("Target EC, PPM dan pH", back, "kelola-back")
        Column(Modifier.padding(horizontal = 20.dp)) {
            if (data != null) BotanicalPanel { BotanicalEmpty(Glyph.Drop, "${data.first} belum semai", "Target dibuat untuk tanaman yang sedang berjalan. Mulai semai dulu, lalu isi targetnya.", bg = botanical.sky, ink = botanical.onSky) }
            else if (failure != null) { BotanicalBanner(failure.orEmpty(), BannerTone.Bad); BotanicalLink("Coba lagi", "target-retry") { failure = null; attempt++ } }
            else FarmSkeleton("Memuat target…", tag = "target-loading") { SkeletonBlock(360.dp) }
        } }
        return
    }
    TargetForm(data.first, draft, step, !start.blank, busy, errors, message, data.third.takeIf { it.size > 1 }?.let { "Berlaku untuk ${it.joinToString(" dan ") { g -> g.second }}." }, { draft = it; errors = emptyMap() }, ::leave, {
        if (step == 2) write(draft) else { errors = draft.errors(); if (errors.isEmpty()) if (draft == start) back() else step = 2 }
    }) { ask = "delete" }
    if (ask == "discard") BotanicalDialog(DISCARD_TITLE, DISCARD_TEXT, "Buang", "Lanjut mengisi", { ask = ""; back() }, { ask = "" })
    if (ask == "delete") BotanicalDialog("Hapus target ${data.first}?", "Tren pengukuran tampil tanpa area target. Catatan pengukuran tidak berubah.", "Hapus target", "Kembali", { write(TargetDraft()) }, { ask = "" }, "target-delete-dialog", "target-delete-confirm", bg = botanical.terra, ink = botanical.onTerra, busy = busy)
}
