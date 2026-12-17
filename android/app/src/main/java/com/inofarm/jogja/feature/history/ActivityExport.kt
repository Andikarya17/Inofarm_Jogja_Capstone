package com.inofarm.jogja.feature.history

import android.content.ContentResolver
import android.net.Uri
import androidx.compose.runtime.*
import com.inofarm.jogja.core.network.FinanceApiFailure
import com.inofarm.jogja.feature.auth.userMessage
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.IOException
import java.time.LocalDate

internal data class ActivityPreview(
    val name: String, val start: LocalDate, val end: LocalDate,
    val from: LocalDate, val to: LocalDate, val count: Int, val excluded: Int
) {
    companion object {
        fun from(row: JSONObject): ActivityPreview {
            fun date(key: String) = LocalDate.parse(row.getString(key))
            val name = row.getString("filename").replace(Regex("""[\\/:*?"<>|\p{Cc}]"""), "_")
            return ActivityPreview(name.takeIf { it.endsWith(".xlsx") } ?: "Riwayat Kegiatan.xlsx",
                date("window_start"), date("window_end"), date("from"), date("to"), row.getInt("count"), row.getInt("excluded"))
        }
    }

    fun range(pick: HistoryPick, today: LocalDate): Pair<LocalDate, LocalDate>? {
        val last = minOf(today, end)
        val dates = when (pick.range) {
            "today" -> today to today
            HistoryPick.WEEK -> maxOf(start, today.minusDays(6)) to last
            "month" -> maxOf(start, today.withDayOfMonth(1)) to last
            HistoryPick.CUSTOM -> {
                if (pick.from.isBlank() && pick.until.isBlank()) return null
                val first = if (pick.from.isBlank()) start else pick.from.toDate() ?: return null
                val final = if (pick.until.isBlank()) end else pick.until.toDate() ?: return null
                first to final
            }
            else -> start to end
        }
        return dates.takeIf { (a, b) -> a >= start && b <= end && a <= b }
    }

    private fun String.toDate() = runCatching { LocalDate.parse(this) }.getOrNull()
}

internal fun exportError(error: Exception): String = when {
    error is FinanceApiFailure && error.status == 401 -> "Sesi berakhir. Masuk lagi untuk mengekspor kegiatan."
    error is FinanceApiFailure && error.status == 403 -> "Anda tidak punya akses untuk mengekspor kegiatan GH ini."
    error is FinanceApiFailure && error.status == 404 -> "GH atau musim tidak tersedia. Perbarui Riwayat lalu pilih lagi."
    error is FinanceApiFailure && error.code == "activity_export_empty" -> "Tidak ada kegiatan dalam periode ini."
    error is IOException -> "Ekspor memerlukan koneksi internet. Periksa koneksi lalu coba lagi."
    else -> userMessage(error)
}

/** Keep the workbook in memory across rotation. Never put its bytes in the saved instance state. */
internal class ActivityExport(private val repository: HistoryRepository, private val scope: CoroutineScope) {
    private var job: Job? = null
    private var bytes: ByteArray? = null
    var writing by mutableStateOf(false)
        private set
    var progress by mutableStateOf<String?>(null)
        private set
    var pendingName by mutableStateOf<String?>(null)
        private set
    var saved by mutableStateOf<Uri?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    suspend fun preview(query: Map<String, String>) = repository.previewExport(query)

    fun reset() {
        job?.cancel()
        writing = false
        bytes = null
        progress = null
        pendingName = null
        saved = null
        message = null
    }

    fun prepare(query: Map<String, String>, name: String) {
        if (progress != null || pendingName != null) return
        progress = "Mengunduh kegiatan…"
        message = null
        job = scope.launch {
            try {
                bytes = repository.downloadExport(query)
                pendingName = name
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = exportError(e)
            } finally {
                if (isActive) progress = null
            }
        }
    }

    fun pickerUnavailable() {
        reset()
        message = "Pemilih lokasi berkas tidak dapat dibuka."
    }

    fun finish(resolver: ContentResolver, uri: Uri?) {
        val data = bytes
        bytes = null
        pendingName = null
        if (uri == null || data == null) {
            message = if (uri == null) "Penyimpanan dibatalkan." else "Unduhan terputus. Unduh lagi untuk menyimpan."
            return
        }
        writing = true
        progress = "Menyimpan berkas…"
        job = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(data) }
                }
                saved = uri
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "Berkas gagal disimpan. Periksa ruang penyimpanan atau pilih lokasi lain."
            } finally {
                if (isActive) {
                    writing = false
                    progress = null
                }
            }
        }
    }
}
