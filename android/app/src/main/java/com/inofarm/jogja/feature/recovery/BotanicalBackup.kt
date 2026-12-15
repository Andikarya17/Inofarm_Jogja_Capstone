package com.inofarm.jogja.feature.recovery

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.cultivation.ManualTime
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.history.BotanicalOverline
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.ZonedDateTime

internal enum class BackupState(val label: String) { Ready("Siap"), Asked("Diproses"), Stopped("Terhenti"), Failed("Gagal") }
internal class BackupLine(val id: String, val made: String, val reason: String, val state: BackupState, val hash: String?, val checked: String? = null, val result: String? = null)
internal class RestoreLine(val id: String, val good: Boolean, val detail: String)

/** [allowed] is null until the server has said whether this account may make backups. */
internal class BackupView(val allowed: Boolean?, val rows: List<BackupLine>, val restores: List<RestoreLine>) {
    companion object {
        private fun JSONObject.word(key: String) = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
        /** The server sends UTC, with or without an offset. */
        private fun wib(raw: String?): ZonedDateTime? = raw?.let { text ->
            (runCatching { Instant.parse(text) }.getOrNull() ?: runCatching { LocalDateTime.parse(text.take(19).replace(' ', 'T')).toInstant(ZoneOffset.UTC) }.getOrNull())?.atZone(ManualTime.WIB) }
        private fun ZonedDateTime.text() = "${FarmFormat.date(toLocalDate().toString())}, %02d.%02d".format(hour, minute)

        fun of(state: RecoveryState) = BackupView(state.policy?.optBoolean("available"), state.rows.map { row ->
            val check = state.checks[row.getString("id")]
            BackupLine(row.getString("id"), wib(row.word("created_at"))?.let { "${it.text()} WIB" } ?: "Waktu belum tersedia", row.optString("reason"), when (row.optString("state")) { "completed" -> BackupState.Ready; "requested" -> BackupState.Asked; "interrupted_by_restore" -> BackupState.Stopped; else -> BackupState.Failed },
                row.word("manifest_hash"), check?.second?.atZone(ManualTime.WIB)?.text(), check?.first)
        }, state.restores.map { row -> RestoreLine(row.getString("id"), row.optString("state") == "verified_isolated", listOfNotNull(wib(row.word("created_at"))?.let { FarmFormat.date(it.toLocalDate().toString()) }, "uji di tempat terpisah, bukan pemulihan data asli").joinToString(" · ")) })
    }
}

/** Cadangan data (120): make one, look into the stored ones, and what restore tests said. */
@Composable
internal fun BackupPage(view: BackupView, reason: String, reasonError: String?, busy: Boolean, message: String?, back: () -> Unit, edit: (String) -> Unit, create: () -> Unit, check: (String) -> Unit, refresh: () -> Unit, more: (() -> Unit)? = null, moreRestores: (() -> Unit)? = null, opened: String? = null) {
    val c = botanical
    var open by rememberSaveable { mutableStateOf(opened) }
    Column(Modifier.fillMaxSize()) {
        BotanicalTop("Cadangan data", back, "recovery-close")
        Column(Modifier.weight(1f).testTag("recovery-page").verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            BotanicalBanner("Cadangan berisi seluruh data dan lampiran. Catatan yang belum terkirim tidak ikut. Pemulihan dilakukan oleh operator sistem.", BannerTone.Info, icon = Glyph.Box)
            message?.let { BotanicalBanner(it, if (view.allowed == null) BannerTone.Bad else BannerTone.Info, Modifier.padding(top = 12.dp).testTag("recovery-message")) }
            when (view.allowed) {
                null -> { if (message == null) FarmSkeleton("Memeriksa cadangan…", Modifier.padding(top = 12.dp), tag = "recovery-loading") { SkeletonBlock(150.dp); SkeletonBlock(120.dp) } else BotanicalLink("Coba lagi", "recovery-retry", enabled = !busy, click = refresh); return@Column }
                false -> { BotanicalBanner("Akun ini belum bisa membuat cadangan. Hubungi operator sistem.", BannerTone.Warn, Modifier.padding(top = 12.dp)); return@Column }
                true -> Unit
            }
            BotanicalFormCard(Modifier.padding(top = 12.dp), invalid = reasonError != null, gap = 12.dp) {
                BotanicalField("Alasan cadangan", reason, { edit(it.take(1000)) }, "recovery-reason", placeholder = "Contoh: sebelum menutup Musim 4", enabled = !busy, error = reasonError)
                BotanicalButton(if (busy) "Memproses…" else "Buat cadangan", "recovery-create", !busy, Modifier.fillMaxWidth(), Glyph.Box, compact = true, click = create)
            }
            BotanicalOverline("Cadangan tersimpan")
            if (view.rows.isEmpty()) BotanicalPanel { BotanicalEmpty(Glyph.Box, "Belum ada cadangan", "Buat cadangan pertama sebelum perubahan besar, misalnya menutup musim.") }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { view.rows.forEach { row ->
                val (bg, ink) = when (row.state) { BackupState.Ready -> c.successContainer to c.success; BackupState.Failed -> c.errorContainer to c.error; else -> c.honey to c.onHoney }
                BotanicalFormCard(Modifier.testTag("recovery-row-${row.id}"), gap = 0.dp) {
                    Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (row.state == BackupState.Failed || row.state == BackupState.Stopped) BotanicalMedal(Glyph.Warn, c.terra, c.onTerra) else BotanicalMedal(Glyph.Box)
                        Column(Modifier.weight(1f)) { Text(row.made, style = Type.action, color = c.ink); Text(row.reason, style = Type.note, color = c.muted) }
                        BotanicalTag(row.state.label, bg, ink)
                    }
                    if (open == row.id) {
                        // Ids and hashes are one long word; a break may fall after any eight characters.
                        fun code(text: String) = text.chunked(8).joinToString("​")
                        BotanicalKv(listOfNotNull(KvRow("ID cadangan", code(row.id)), row.hash?.let { KvRow("Kode pemeriksa", code(it)) }, row.checked?.let { KvRow("Terakhir dicek", it) }, row.result?.let { KvRow("Hasil cek", it) }), Modifier.padding(top = 8.dp), labelMax = 96.dp)
                        if (row.state == BackupState.Ready) BotanicalButton("Cek cadangan", "recovery-check-${row.id}", !busy, Modifier.fillMaxWidth().padding(top = 8.dp), outline = true, compact = true) { check(row.id) }
                    }
                    BotanicalLink(if (open == row.id) "Tutup rincian" else "Rincian", "recovery-details-${row.id}", Modifier.padding(top = 6.dp)) { open = if (open == row.id) null else row.id }
                }
            } }
            more?.let { BotanicalLink("Tampilkan lagi", "recovery-more", enabled = !busy, click = it) }
            BotanicalOverline("Uji pemulihan")
            BotanicalPanel {
                if (view.restores.isEmpty()) Text("Belum ada uji pemulihan.", Modifier.padding(16.dp), style = Type.note, color = c.muted)
                view.restores.forEachIndexed { i, row ->
                    if (i > 0) HorizontalDivider(color = c.outline)
                    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (row.good) BotanicalMedal(Glyph.Check) else BotanicalMedal(Glyph.Warn, c.terra, c.onTerra)
                        Column(Modifier.weight(1f)) { Text(if (row.good) "Uji pemulihan berhasil" else "Uji pemulihan belum berhasil", style = Type.action, color = c.ink); Text(row.detail, style = Type.linkDetail, color = c.muted) }
                    }
                }
            }
            moreRestores?.let { BotanicalLink("Tampilkan lagi", "recovery-more-restores", enabled = !busy, click = it) }
            BotanicalHint("Jadwal cadangan otomatis belum diatur.", Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp))
        }
    }
}
