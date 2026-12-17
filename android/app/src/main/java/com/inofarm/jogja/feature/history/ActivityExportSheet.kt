package com.inofarm.jogja.feature.history

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.inofarm.jogja.core.database.QueuedOperation
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.network.SeasonExportTransport
import com.inofarm.jogja.feature.activities.BotanicalDate
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.farmseason.FarmSeason
import kotlinx.coroutines.CancellationException
import java.time.LocalDate

@Composable
internal fun ActivityExportSheet(vm: HistoryViewModel, options: HistoryOptions, seasons: List<FarmSeason>?,
    pick: HistoryPick, queue: List<QueuedOperation>, close: () -> Unit) {
    val export = vm.export
    val context = LocalContext.current
    var launched by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(SeasonExportTransport.MIME)) {
        launched = false
        export.finish(context.contentResolver, it)
    }
    val name = export.pendingName
    LaunchedEffect(name) {
        if (name != null && !launched) {
            launched = true
            try {
                launcher.launch(name)
            } catch (e: Exception) {
                launched = false
                export.pickerUnavailable()
            }
        }
    }
    val optionsState = rememberSaveableStateHolder()
    val saving = export.writing
    BotanicalSheet(saving, close) {
        BotanicalSheetBody("Ekspor Excel", "activity-export", "activity-export-close", !saving, close) {
            val saved = export.saved
            val progress = export.progress
            when {
                saved != null -> SavedWorkbook(saved)
                progress != null -> BotanicalHint(progress)
                name != null || launched -> BotanicalHint("Pilih lokasi penyimpanan.")
                else -> {
                    export.message?.let { BotanicalBanner(it, BannerTone.Warn) }
                    optionsState.SaveableStateProvider("options") { ExportOptions(options, seasons, pick, queue, export) }
                }
            }
        }
    }
}

@Composable
private fun ExportOptions(options: HistoryOptions, seasons: List<FarmSeason>?, pick: HistoryPick,
    queue: List<QueuedOperation>, export: ActivityExport) {
    BotanicalHint("Excel memuat kegiatan semua kelompok di GH ini yang sudah diterima server.")
    if (seasons == null) {
        BotanicalHint("Daftar musim belum tersedia. Periksa koneksi dan perbarui Riwayat.")
        return
    }
    val houses = options.houses.filter { (id, _) -> seasons.any { s -> s.members.any { it.greenhouseId == id } } }
    if (houses.isEmpty()) {
        BotanicalHint("Belum ada GH dengan musim yang dapat diekspor.")
        return
    }
    var house by rememberSaveable { mutableStateOf(pick.house?.takeIf { id -> houses.any { it.first == id } } ?: houses.singleOrNull()?.first) }
    BotanicalChoices("Greenhouse", house, houses, "activity-export-gh") { house = it }
    val members = seasons.mapNotNull { season ->
        season.members.find { it.greenhouseId == house }?.let { it.seasonId to season }
    }
    if (members.isEmpty()) return
    var selected by rememberSaveable(house) {
        mutableStateOf(members.find { it.second.id == pick.season }?.first
            ?: members.singleOrNull { it.second.open }?.first ?: members.singleOrNull()?.first)
    }
    BotanicalChoices("Musim", selected, members.map { (id, season) ->
        id to (season.name + if (season.open) " · Aktif" else " · Selesai")
    }, "activity-export-season") { selected = it }
    val season = members.find { it.first == selected }?.first ?: return
    val query = mapOf("greenhouse_id" to requireNotNull(house), "season_id" to season)
    if (queue.any { op ->
        val payload = op.envelope.optJSONObject("payload")
        op.state !in setOf("ACCEPTED", "SUPERSEDED") && op.envelope.optString("entity_type") == "activity" &&
            (payload?.optString("season_id") == season || payload?.optString("greenhouse_id") == house)
    }) BotanicalBanner("Masih ada kegiatan GH ini di antrean perangkat. Sinkronkan dulu agar perubahan ikut diekspor.", BannerTone.Warn)
    key(season) { ExportPeriod(query, pick, export) }
}

@Composable
private fun ExportPeriod(query: Map<String, String>, pick: HistoryPick, export: ActivityExport) {
    var retry by remember { mutableIntStateOf(0) }
    var failure by remember(retry) { mutableStateOf<String?>(null) }
    var window by remember(retry) { mutableStateOf<ActivityPreview?>(null) }
    LaunchedEffect(retry) {
        try {
            window = export.preview(query)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = exportError(e)
        }
    }
    val today = LocalDate.now(ActivityDraft.WIB)
    val full = window
    if (full == null) {
        PreviewStatus(failure) { retry++ }
        return
    }
    var period by rememberSaveable(stateSaver = HistoryPick.Saver) {
        val initial = pick.takeIf { full.range(it, today) != null } ?: HistoryPick()
        mutableStateOf(initial.copy(from = initial.from.ifBlank { full.start.toString() }, until = initial.until.ifBlank { full.end.toString() }))
    }
    BotanicalChoices("Periode", period.range, listOf("" to "Seluruh musim", "today" to "Hari ini",
        HistoryPick.WEEK to "7 hari terakhir", "month" to "Bulan ini", HistoryPick.CUSTOM to "Kustom"),
        "activity-export-period", enabled = { it == HistoryPick.CUSTOM || full.range(period.copy(range = it), today) != null }) {
        period = period.copy(range = it)
    }
    if (period.range == HistoryPick.CUSTOM) {
        Row {
            Box(Modifier.weight(1f)) { BotanicalDate("Awal", period.from, "activity-export-from") { period = period.copy(from = it) } }
            Box(Modifier.weight(1f)) { BotanicalDate("Akhir", period.until, "activity-export-to") { period = period.copy(until = it) } }
        }
    }
    val span = full.range(period, today)
    if (span == null) {
        BotanicalError("Urutkan tanggal dalam musim ${dateLabel(full.start)} – ${dateLabel(full.end)}.")
        return
    }
    BotanicalHint("${dateLabel(span.first)} – ${dateLabel(span.second)} WIB")
    val effective = query + mapOf("from" to span.first.toString(), "to" to span.second.toString())
    var preview by remember(effective, full) { mutableStateOf(full.takeIf { span == (it.from to it.to) }) }
    var error by remember(effective, full) { mutableStateOf<String?>(null) }
    LaunchedEffect(effective, full) {
        if (preview == null) try {
            preview = export.preview(effective)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = exportError(e)
        }
    }
    val result = preview
    if (result == null) {
        PreviewStatus(error) { retry++ }
        return
    }
    if (result.excluded > 0) BotanicalHint("${result.excluded} kegiatan perlu diperbaiki dan tidak disertakan.")
    if (result.count == 0) BotanicalBanner("Tidak ada kegiatan untuk diekspor dalam periode ini.", BannerTone.Info)
    else BotanicalButton("Simpan Excel · ${result.count} kegiatan", "activity-export-save", modifier = Modifier.fillMaxWidth()) {
        export.prepare(effective, result.name)
    }
}

@Composable
private fun PreviewStatus(error: String?, retry: () -> Unit) {
    if (error == null) BotanicalHint("Memeriksa kegiatan…")
    else {
        BotanicalBanner(error, BannerTone.Bad)
        BotanicalButton("Coba lagi", "activity-export-retry", outline = true, click = retry)
    }
}

@Composable
private fun SavedWorkbook(uri: Uri) {
    val context = LocalContext.current
    var failure by remember { mutableStateOf<String?>(null) }
    fun choose(share: Boolean) {
        val intent = Intent(if (share) Intent.ACTION_SEND else Intent.ACTION_VIEW).apply {
            if (share) {
                type = SeasonExportTransport.MIME
                putExtra(Intent.EXTRA_STREAM, uri)
            } else setDataAndType(uri, SeasonExportTransport.MIME)
            clipData = ClipData.newRawUri("Riwayat Kegiatan", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        failure = try {
            context.startActivity(if (share) Intent.createChooser(intent, "Bagikan") else intent)
            null
        } catch (e: android.content.ActivityNotFoundException) {
            if (share) "Tidak ada aplikasi untuk berbagi berkas." else "Belum ada aplikasi untuk membuka Excel. Berkas tetap tersimpan."
        } catch (e: SecurityException) {
            "Akses ke berkas ditolak. Pilih lokasi penyimpanan lain."
        }
    }
    BotanicalBanner("Berkas Excel tersimpan.", BannerTone.Ok)
    failure?.let { BotanicalError(it) }
    BotanicalButton("Buka", "activity-export-view", modifier = Modifier.fillMaxWidth()) { choose(false) }
    BotanicalButton("Bagikan", "activity-export-share", modifier = Modifier.fillMaxWidth(), outline = true) { choose(true) }
}
