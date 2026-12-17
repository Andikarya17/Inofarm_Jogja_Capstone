package com.inofarm.jogja.core.network

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ExportFile(val bytes: ByteArray, val fileName: String)

/** Bounded authenticated download of the season finance workbook (GET reports/season-export). */
class SeasonExportTransport(client: OkHttpClient) {
    private val downloadClient = client.newBuilder().readTimeout(60, TimeUnit.SECONDS).callTimeout(90, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()

    /** [target]: a farm season id or "all"; sent as farm_season_id, so sales across greenhouses are in the file. */
    suspend fun fetch(base: String, token: String, target: String, parts: Set<String>): ExportFile {
        require(target == "all" || UUID_ID.matches(target)) { "Musim tidak dikenal." }
        require(parts.isNotEmpty() && parts.all { it in PARTS }) { "Pilih minimal satu isi file." }
        val ordered = PARTS.filter { it in parts }.joinToString(",")
        val url = base.toHttpUrl().resolve("reports/season-export")!!.newBuilder()
            .addQueryParameter("farm_season_id", target).addQueryParameter("parts", ordered).build()
        return download(url, token)
    }

    /** GET farm-season-archives/{id}/{xlsx|pdf}: the workbook or the Laporan musim PDF of a frozen copy. */
    suspend fun fetchArchive(base: String, token: String, archiveId: String, format: String = "xlsx"): ExportFile {
        require(UUID_ID.matches(archiveId)) { "Salinan musim tidak dikenal." }
        require(format == "xlsx" || format == "pdf") { "Jenis berkas tidak dikenal." }
        val url = base.toHttpUrl().resolve("farm-season-archives/$archiveId/$format")!!
        return if (format == "pdf") download(url, token, PDF_MIME, PDF_FALLBACK_NAME) else download(url, token)
    }

    internal suspend fun fetchActivities(base: String, token: String, query: Map<String, String>): ExportFile {
        val url = base.toHttpUrl().resolve("reports/activity-export")!!.newBuilder()
        query.forEach { (key, value) -> url.addQueryParameter(key, value) }
        return download(url.build(), token, fallback = "Riwayat Kegiatan.xlsx")
    }

    private suspend fun download(url: HttpUrl, token: String, mime: String = MIME, fallback: String = FALLBACK_NAME): ExportFile = suspendCancellableCoroutine { continuation ->
        val request = Request.Builder().url(url).header("Authorization", "Bearer $token").header("Accept", mime).build()
        val call = downloadClient.newCall(request); continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (continuation.isActive) continuation.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) {
                try { response.use {
                    val body = response.body ?: throw IOException("Unduhan belum tersedia.")
                    if (!response.isSuccessful) {
                        val detail = runCatching { JSONObject(body.byteStream().use { input ->
                            val buffer = ByteArray(65536); var count = 0
                            while (count < buffer.size) { val read = input.read(buffer, count, buffer.size - count); if (read < 0) break; count += read }
                            String(buffer, 0, count, Charsets.UTF_8) }) }.getOrElse { JSONObject().put("message", "Excel belum bisa disiapkan. Coba lagi nanti.") }
                        throw FinanceApiFailure(response.code, detail)
                    }
                    require(response.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase() == mime) { "Jenis berkas tidak sesuai. Coba unduh lagi." }
                    val expected = response.header("X-Content-SHA256").orEmpty()
                    require(Regex("[0-9a-f]{64}").matches(expected)) { "Berkas tidak bisa dipastikan utuh. Coba unduh lagi." }
                    val length = body.contentLength()
                    require(length == -1L || length in 1..MAX_BYTES.toLong()) { "Berkas terlalu besar untuk diunduh." }
                    val digest = MessageDigest.getInstance("SHA-256"); val output = ByteArrayOutputStream(); var count = 0
                    body.byteStream().use { input ->
                        val buffer = ByteArray(32768)
                        while (true) {
                            val read = input.read(buffer); if (read < 0) break
                            count += read; if (count > MAX_BYTES) throw IOException("Berkas terlalu besar untuk diunduh (maksimal 8 MB).")
                            digest.update(buffer, 0, read); output.write(buffer, 0, read)
                        }
                    }
                    require(count > 0 && (length < 0 || count.toLong() == length)) { "Unduhan terputus. Coba lagi." }
                    require(digest.digest().joinToString("") { "%02x".format(it) } == expected) { "Berkas rusak saat diunduh dan tidak disimpan. Coba lagi." }
                    if (continuation.isActive) continuation.resume(ExportFile(output.toByteArray(), fileName(response.header("Content-Disposition"), fallback)))
                } } catch (error: Exception) { if (continuation.isActive) continuation.resumeWithException(error) }
            }
        })
    }

    companion object {
        const val MAX_BYTES = 8 * 1024 * 1024
        const val MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        const val FALLBACK_NAME = "inofarm-keuangan.xlsx"
        const val PDF_MIME = "application/pdf"
        const val PDF_FALLBACK_NAME = "inofarm-laporan.pdf"
        /** Display order of the workbook sheets; the query always lists parts in this order. */
        val PARTS = listOf("summary", "costs", "sales")
        private val UUID_ID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        private val SAFE_NAME = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,99}\\.(xlsx|pdf)")
        private val DISPOSITION = Regex("filename=\"([^\"]*)\"")

        /** The server's name when it is a plain file name; anything with a path or odd characters falls back. */
        /** The server's name when it is a plain file name of the [fallback]'s kind; anything else falls back. */
        internal fun fileName(disposition: String?, fallback: String = FALLBACK_NAME): String =
            disposition?.let { DISPOSITION.find(it)?.groupValues?.get(1) }
                ?.takeIf { SAFE_NAME.matches(it) && it.substringAfterLast('.') == fallback.substringAfterLast('.') } ?: fallback
    }
}
