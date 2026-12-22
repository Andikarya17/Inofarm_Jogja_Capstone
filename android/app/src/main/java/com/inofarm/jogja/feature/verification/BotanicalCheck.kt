package com.inofarm.jogja.feature.verification

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.contracts.OperationalKind
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.activities.domain.ActivityType
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.harvest.plantingLabel
import com.inofarm.jogja.feature.history.*
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the Filter cek catatan sheet holds; the server filters harvests by greenhouse only. */
internal data class CheckPick(val house: String = "", val worker: String = "", val from: String = "", val until: String = "") {
    val count: Int get() = listOf(house, worker, from + until).count { it.isNotEmpty() }
    val dateError: String? get() {
        val start = runCatching { LocalDate.parse(from) }.getOrNull(); val end = runCatching { LocalDate.parse(until) }.getOrNull()
        return if (start != null && end != null && end.isBefore(start)) "Tanggal akhir tidak boleh sebelum tanggal awal." else null
    }
    fun query(kind: ReviewKind) = (mapOf("greenhouse_id" to house) + if (kind == ReviewKind.ACTIVITY) mapOf("worker_id" to worker, "from" to from, "until" to until) else emptyMap()).filterValues { it.isNotBlank() }

    companion object { val Saver = listSaver<CheckPick, String>({ listOf(it.house, it.worker, it.from, it.until) }, { CheckPick(it[0], it[1], it[2], it[3]) }) }
}

/** One entry waiting for, or with, a decision; the parts of one Catat kegiatan share a line. */
internal class CheckLine(val id: String, val title: String, val detail: String, val status: String, val tone: RowTone)

internal object CheckText {
    private fun JSONObject.word(key: String) = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
    private val day = DateTimeFormatter.ofPattern("EEEE, d MMM", Locale.forLanguageTag("id-ID"))
    private val clock = DateTimeFormatter.ofPattern("HH.mm")
    /** "Sabtu, 12 Des · 08.10". A harvest has no clock time, so it shows its day only. */
    fun time(kind: ReviewKind, at: ZonedDateTime?) = at?.let { it.format(day) + if (kind == ReviewKind.HARVEST) "" else " · ${it.format(clock)}" } ?: "Waktu belum tersedia"

    fun title(kind: ReviewKind, rows: List<JSONObject>): String {
        if (kind == ReviewKind.HARVEST) return "Panen"
        val names = rows.map { row -> ActivityType.entries.firstOrNull { it.wire == row.word("activity_type") }?.label ?: "Kegiatan" }.distinct()
        return if (names.size <= 2) names.joinToString(" dan ") else "${names.first()} dan ${names.size - 1} lainnya"
    }

    fun tone(status: String) = when (status) { "pending" -> RowTone.Info; "valid" -> RowTone.Good; "invalid" -> RowTone.Warn; else -> RowTone.Plain }

    fun line(kind: ReviewKind, batch: List<JSONObject>): CheckLine {
        val rows = batch.map { it.getJSONObject(kind.wire) }
        val one = rows.first()
        val cancelled = one.optString("record_state") == "cancelled"
        val status = batch.map { it.optString("status") }.let { all -> all.firstOrNull { it == "pending" } ?: all.firstOrNull { it == "invalid" } ?: all.first() }
        return CheckLine(one.getString("id"), listOfNotNull(title(kind, rows), batch.first().getJSONObject("context").word("greenhouse")).joinToString(" · "),
            "${one.word("recorded_by_name") ?: "Pekerja"} · ${time(kind, RecordText.happened(one))}", if (cancelled) "Dibatalkan" else verificationLabel(status), if (cancelled) RowTone.Plain else tone(status))
    }

    /** Readings of an old record compared with the target that applied then; null when none is outside. */
    fun outside(activity: JSONObject): String? {
        val checks = activity.optJSONObject("reference_snapshot")?.optJSONObject("checks") ?: return null
        val bad = listOf("manual_ec" to "EC", "manual_ppm" to "PPM", "manual_ph" to "pH").filter { checks.optJSONObject(it.first)?.word("status") == "outside_range" }.map { it.second }
        return if (bad.isEmpty()) null else "${bad.joinToString(" dan ")} di luar target yang berlaku saat dicatat."
    }
}

@Composable
internal fun CheckListPage(kind: ReviewKind, pending: Boolean, waiting: String, pick: CheckPick, rows: List<CheckLine>?, more: Boolean, failure: String?, setKind: (ReviewKind) -> Unit, setPending: (Boolean) -> Unit,
    filter: () -> Unit, clear: () -> Unit, open: (String) -> Unit, next: () -> Unit, retry: () -> Unit) {
    val c = botanical
    Column(Modifier.fillMaxSize().testTag("${kind.wire}-verification-list").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        BotanicalSegments(listOf("Kegiatan", "Panen"), kind.ordinal, tags = ReviewKind.entries.map { "verification-kind-option-${it.wire}" }) { setKind(ReviewKind.entries[it]) }
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(Modifier.padding(top = 12.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BotanicalChip("Belum dicek$waiting", "verification-status-option-pending", pending) { setPending(true) }
            BotanicalChip("Sudah dicek", "verification-status-option-decided", !pending) { setPending(false) }
            FilterButton(pick.count, "verification-filter", "Filter cek catatan", filter)
        }
        failure?.let { BotanicalBanner(it, BannerTone.Bad, Modifier.padding(top = 14.dp)); BotanicalLink("Coba lagi", "verification-retry", click = retry) }
        if (rows == null) { if (failure == null) FarmSkeleton("Memuat ${kind.label}…", Modifier.padding(top = 14.dp), tag = "verification-loading") { SkeletonRows(4, 88.dp) }; return@Column }
        if (rows.isEmpty()) {
            if (failure != null) return@Column
            val filtered = pick.count > 0
            BotanicalPanel(Modifier.padding(top = 14.dp)) { BotanicalEmpty(Glyph.Check, if (filtered) "Tidak ada ${kind.label} yang cocok" else if (pending) "Semua ${kind.label} sudah dicek" else "Belum ada ${kind.label} yang dicek",
                if (filtered) "Ubah atau hapus filter untuk melihat catatan lain." else if (pending) "Catatan pekerja yang baru masuk akan muncul di sini." else "Catatan yang sudah ditandai muncul di sini.",
                action = if (filtered) ({ BotanicalButton("Hapus filter", "verification-filter-reset", outline = true, compact = true, click = clear) }) else null) }
            return@Column
        }
        Text(if (pending) "Paling lama dulu. Ketuk untuk memeriksa." else "Paling baru dulu. Ketuk untuk melihat.", Modifier.padding(start = 4.dp, end = 4.dp, top = 14.dp, bottom = 8.dp), style = Type.note, color = c.muted)
        BotanicalPanel { rows.forEachIndexed { i, row ->
            if (i > 0) HorizontalDivider(color = c.outline)
            val (bg, ink) = row.tone.colors()
            val icon = if (kind == ReviewKind.HARVEST) Glyph.Harvest else Glyph.Activity
            val words: @Composable (Modifier) -> Unit = { m -> Column(m) { Text(row.title, style = Type.action, color = c.ink); Text(row.detail, style = Type.note, color = c.muted) } }
            val box = Modifier.fillMaxWidth().testTag("verification-${kind.wire}-${row.id}").clickable(role = Role.Button) { open(row.id) }.padding(horizontal = 16.dp, vertical = 14.dp)
            if (LocalDensity.current.fontScale > 1.3f) Column(box, verticalArrangement = Arrangement.spacedBy(8.dp)) { words(Modifier); BotanicalTag(row.status, bg, ink) }
            else Row(box, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) { BotanicalMedal(icon); words(Modifier.weight(1f)); BotanicalTag(row.status, bg, ink) }
        } }
        if (more) BotanicalLink("Muat lebih banyak", "verification-more", click = next)
    }
}

/** Filter cek catatan (107); nothing applies before Terapkan filter. */
@Composable
internal fun CheckFilterBody(kind: ReviewKind, start: CheckPick, houses: List<Pair<String, String>>, workers: List<Pair<String, String>>?, close: () -> Unit, apply: (CheckPick) -> Unit) {
    var pick by rememberSaveable(stateSaver = CheckPick.Saver) { mutableStateOf(start) }
    var checked by remember { mutableStateOf(false) }
    BotanicalSheetBody("Filter cek catatan", "verification-filter-sheet", "verification-filter-close", true, close) {
        Column(Modifier.padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            FilterChips("Greenhouse", listOf("" to "Semua GH") + houses, pick.house, "verification-greenhouse") { pick = pick.copy(house = it) }
            if (kind == ReviewKind.ACTIVITY) {
                FilterChips("Pencatat", listOf("" to "Semua pekerja") + workers.orEmpty(), pick.worker, "verification-worker") { pick = pick.copy(worker = it) }
                if (workers == null) BotanicalHint("Daftar pekerja belum bisa dimuat. Butuh koneksi internet.")
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DateRange(pick.from, pick.until, "verification", checked && pick.dateError != null, { pick = pick.copy(from = it) }) { pick = pick.copy(until = it) }
                    if (checked) pick.dateError?.let { BotanicalError(it) }
                }
            }
            com.inofarm.jogja.feature.financehome.ButtonPair({ BotanicalButton("Hapus filter", "verification-filter-clear", modifier = it, outline = true, compact = true) { apply(CheckPick()) } },
                { BotanicalButton("Terapkan filter", "verification-filter-done", modifier = it, compact = true) { checked = true; if (pick.dateError == null) apply(pick) } })
        }
    }
}

/** One entry as the check page shows it. [decidable] is false for a decided, cancelled or own record; [note] says why or what happened before. */
internal class CheckPage(val title: String, val place: String, val who: String, val facts: List<KvRow>, val decidable: Boolean, val decided: String?, val good: Boolean, val notes: List<String>, val revision: Long) {
    companion object {
        private fun JSONObject.word(key: String) = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

        /** [entry] is the opened record with its review; [others] are the undecided parts of the same entry. */
        fun of(kind: ReviewKind, entry: JSONObject, others: List<JSONObject>, history: List<JSONObject>, context: CultivationUiState): CheckPage {
            val body = entry.getJSONObject(kind.wire)
            val bodies = listOf(body) + others.map { it.getJSONObject(kind.wire) }
            val names = entry.getJSONObject("context")
            val version = body.getLong("version")
            val status = entry.getString("status")
            val records = bodies.map { LocalRecord(it.getString("id"), kind.wire, names.getString("greenhouse_id"), 0, it.getLong("version"), it.getLong("version"), it, it, null, SyncState.ACCEPTED, null) }
            val title = CheckText.title(kind, bodies)
            val season = context.seasons.firstOrNull { it.optString("id") == (body.word("season_id") ?: context.groups.firstOrNull { g -> g.optString("id") == body.word("planting_group_id") }?.word("season_id")) }
            val variety = names.word("variety") ?: bodies.firstNotNullOfOrNull { b -> b.word("planting_group_id")?.let { plantingLabel(context, it) } } ?: sownNow(context, names.getString("greenhouse_id")).ifBlank { null }
            val active = body.optString("record_state") == "active"
            val current = entry.optLong("current_version", version) == version
            val decision = entry.optJSONObject("decision")
            val decided = when (status) {
                "valid" -> "Ditandai sesuai" + (decision?.word("reason")?.let { ". $it" } ?: ".")
                "invalid" -> "Perlu diperbaiki: ${decision?.word("reason").orEmpty()}"
                "manager" -> "Dicatat pengelola, tidak perlu dicek."
                "legacy" -> "Catatan lama, tidak perlu dicek."
                else -> null
            }
            val before = history.firstOrNull { it.optLong(kind.versionKey) < version }
            return CheckPage(title, listOfNotNull(names.word("greenhouse"), variety, season?.word("farm_season_name") ?: names.word("season")).joinToString(" · "), "${body.word("recorded_by_name") ?: "Pekerja"} · ${CheckText.time(kind, RecordText.happened(body))}",
                RecordFactsRows.of(records, if (kind == ReviewKind.HARVEST) OperationalKind.HARVEST else OperationalKind.ACTIVITY, context).map { if (it.label == title) KvRow("Bahan", it.value) else it },
                status == "pending" && active && current && (kind == ReviewKind.ACTIVITY || entry.optBoolean("can_review")), decided, status == "valid", listOfNotNull(
                    "Catatan ini sudah dibatalkan.".takeIf { !active }, "Ada revisi yang lebih baru dari catatan ini.".takeIf { !current },
                    "Panen yang Anda catat sendiri perlu diperiksa pengelola lain.".takeIf { active && status == "pending" && kind == ReviewKind.HARVEST && !entry.optBoolean("can_review") },
                    before?.let { "Revisi $version. Sebelumnya ${verificationLabel(it.optString("decision")).lowercase()}" + (it.word("reason")?.let { why -> ": $why" } ?: ".") },
                    if (kind == ReviewKind.ACTIVITY) bodies.firstNotNullOfOrNull { CheckText.outside(it) } else null,
                    "Sebagian panen ini sudah terjual. Periksa penjualannya bila perlu koreksi.".takeIf { kind == ReviewKind.HARVEST && entry.optBoolean("used_in_sales") }), version)
        }
    }
}

/** Cek detail (052): the record, then Perlu diperbaiki (with a reason the worker reads) or Sesuai. */
@Composable
internal fun CheckDetailPage(kind: ReviewKind, page: CheckPage, asking: Boolean, reason: String, reasonError: Boolean, busy: Boolean, message: String?, waiting: String?, edit: (String) -> Unit, reject: () -> Unit, accept: () -> Unit,
    /** Once there is nothing left to decide here: the next waiting entry, or [back] to the list when none is left. */
    next: (() -> Unit)? = null, back: (() -> Unit)? = null, outbox: () -> Unit) {
    val c = botanical
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).testTag("${kind.wire}-verification-detail").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            BotanicalScope(page.place, page.who)
            BotanicalFormCard(Modifier.padding(top = 12.dp), gap = 0.dp) { BotanicalKv(page.facts) }
            page.notes.forEach { BotanicalBanner(it, BannerTone.Warn, Modifier.padding(top = 12.dp)) }
            page.decided?.let { BotanicalBanner(it, if (page.good) BannerTone.Ok else BannerTone.Info, Modifier.padding(top = 12.dp).testTag("verification-decided"), if (page.good) Glyph.Check else null) }
            waiting?.let { BotanicalBanner(it, BannerTone.Info, Modifier.padding(top = 12.dp).testTag("verification-waiting"), Glyph.Clock); BotanicalLink("Lihat belum terkirim", "verification-outbox", click = outbox) }
            message?.let { BotanicalBanner(it, BannerTone.Bad, Modifier.padding(top = 12.dp)) }
            if (asking && page.decidable && waiting == null) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                Box(Modifier.padding(top = 14.dp).focusRequester(focus)) {
                    BotanicalField("Alasan perlu diperbaiki", reason, { edit(it.take(1000)) }, "verification-reason", labelNote = "(wajib, dibaca pekerja)", placeholder = "Contoh: dosis Abamektin melebihi aturan, mohon periksa lagi", singleLine = false, enabled = !busy,
                        error = "Isi alasannya supaya pekerja tahu yang perlu diperbaiki.".takeIf { reasonError && reason.isBlank() })
                }
            }
        }
        if (page.decidable && waiting == null) BotanicalBottom {
            BotanicalButton(if (asking) "Kirim perbaikan" else "Perlu diperbaiki", "verification-decision-option-invalid", !busy, Modifier.weight(1f), outline = true, click = reject)
            BotanicalButton("Sesuai", "verification-decision-option-valid", !busy, Modifier.weight(1.305f), Glyph.Check, click = accept)
        } else (next ?: back)?.let { go -> BotanicalBottom {
            BotanicalButton(if (next != null) "Catatan berikutnya" else "Kembali ke daftar", if (next != null) "verification-next" else "verification-back", !busy, Modifier.weight(1f), click = go)
        } }
    }
}
