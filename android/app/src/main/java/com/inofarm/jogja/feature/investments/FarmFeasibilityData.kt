package com.inofarm.jogja.feature.investments

import com.inofarm.jogja.core.contracts.UserRole
import com.inofarm.jogja.core.design.FarmFormat
import com.inofarm.jogja.core.network.FinanceApi
import com.inofarm.jogja.core.session.FinanceSession
import com.inofarm.jogja.core.session.FinanceSessionVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDate

/** What the manager typed on Kelayakan kebun. Rate and projection have no default: blank is not sent. */
data class FeasibilityInput(
    val baseDate: String = "",
    val years: String = "5",
    val ratePercent: String = "",
    val projection: String = ""
) {
    fun validation(): Map<String, String> = buildMap {
        if (baseDate.isNotBlank() && runCatching { LocalDate.parse(baseDate.trim()) }.isFailure) put("base_date", "Pilih tanggal mulai dari kalender.")
        if (horizon() == null) put("years", "Jumlah tahun 1 sampai 30.")
        if (ratePercent.isNotBlank() && rate() == null) put("rate_percent", "Bunga 0 sampai 100 persen.")
        if (projection.isNotBlank() && cash() == null) put("projection", "Isi angka rupiah.")
    }

    /** The request parameters of a valid input. */
    fun query(): Map<String, String> = buildMap {
        if (baseDate.isNotBlank()) put("base_date", baseDate.trim())
        horizon()?.let { put("horizon_years", it.toString()) }
        rate()?.let { put("rate_percent", it.toPlainString()) }
        cash()?.let { put("projection", it.toPlainString()) }
    }

    private fun horizon(): Int? = years.trim().takeIf { Regex("""\d{1,2}""").matches(it) }?.toInt()?.takeIf { it in 1..30 }

    private fun rate(): BigDecimal? = ratePercent.trim().takeIf { Regex("""\d{1,3}([.,]\d{1,4})?""").matches(it) }
        ?.replace(',', '.')?.toBigDecimal()?.takeIf { it <= BigDecimal(100) }

    /** Rupiah as the finance fields write it: dots group thousands, a comma is the decimal mark. */
    private fun cash(): BigDecimal? = projection.trim().takeIf { Regex("""-?(\d{1,3}(\.\d{3})+|\d+)(,\d{1,2})?""").matches(it) }
        ?.replace(".", "")?.replace(',', '.')?.toBigDecimal()?.takeIf { it.precision() - it.scale() <= 18 }
}

data class FeasibilityMetric(val label: String, val value: String, val reason: String?)
data class FeasibilityAsset(val title: String, val date: String, val cost: String)
data class FeasibilityYear(
    val title: String, val label: String, val amount: String, val breakdown: String?, val seasons: String?, val reasons: List<String>,
    /** "2026 · aktual" and the line under it. */
    val heading: String = title, val detail: String = ""
)

/** GET reports/farm-feasibility as the screen writes it. */
data class FarmFeasibilityView(
    val hasData: Boolean,
    val baseDate: String?,
    val metrics: List<FeasibilityMetric>,
    val conclusion: String?,
    val initialTotal: String,
    val assets: List<FeasibilityAsset>,
    val years: List<FeasibilityYear>,
    /** The one sentence at the bottom; [covers] is null while there is no verdict. */
    val verdict: String = "", val covers: Boolean? = null
) {
    /** The outlay as a field shows it, without "Rp". */
    val outlay: String get() = initialTotal.removePrefix("Rp").takeIf { assets.isNotEmpty() }.orEmpty()

    companion object {
        private val LABELS = listOf(
            "NPV" to "NPV", "IRR" to "IRR", "PP" to "Waktu balik modal (PP)", "DPP" to "Waktu balik modal terdiskonto (DPP)"
        )

        fun from(data: JSONObject): FarmFeasibilityView {
            val metrics = data.optJSONObject("metrics")
            val initial = data.getJSONObject("initial")
            val shown = if (metrics == null) emptyList() else LABELS.map { (key, label) ->
                val metric = metrics.getJSONObject(key)
                val value = metric.text("value")
                FeasibilityMetric(
                    label,
                    value?.let { investmentValue(it, metric.getString("unit"), metric.getInt("display_scale")) } ?: "Belum bisa dihitung",
                    if (value == null) metric.getJSONArray("reasons").strings().firstOrNull()?.let(::feasibilityReason) else null
                )
            }
            // Without any asset the outlay is Rp0, and any positive cash would read as "layak": say why there is no verdict.
            val conclusion = if (metrics == null || metrics.getJSONObject("NPV").isNull("value")) null
                else if (BigDecimal(initial.getString("amount")).signum() == 0) "Kesimpulan muncul setelah ada aset tercatat."
                else feasibilityConclusion(metrics, data.getString("rate_percent"), data.getJSONArray("years").length())
            return FarmFeasibilityView(
                hasData = data.getBoolean("has_data"),
                baseDate = data.text("base_date"),
                metrics = shown,
                conclusion = conclusion,
                initialTotal = FarmFormat.money(initial.getString("amount")),
                assets = initial.getJSONArray("assets").objects().map {
                    FeasibilityAsset(
                        "${it.getString("name")} · ${it.getString("greenhouse_name")}",
                        FarmFormat.date(it.getString("in_service_date")),
                        FarmFormat.money(it.getString("cost"))
                    )
                },
                years = data.getJSONArray("years").objects().map(::year),
                verdict = conclusion ?: shown.firstOrNull { it.label == "NPV" }?.reason ?: "Belum bisa dihitung dari data yang ada.",
                covers = metrics?.getJSONObject("NPV")?.text("value")?.toBigDecimalOrNull()?.takeIf { BigDecimal(initial.getString("amount")).signum() != 0 }?.let { it.signum() >= 0 }
            )
        }

        private fun year(row: JSONObject): FeasibilityYear {
            val actual = row.getString("kind") == "actual"
            val breakdown = if (!actual) null else "Penjualan ${FarmFormat.money(row.getString("sales"))}" +
                " − biaya musim ${row.text("standard_cost")?.let { FarmFormat.money(it) } ?: "belum diketahui"}" +
                " − aset ${FarmFormat.money(row.getString("asset_purchases"))}"
            return FeasibilityYear(
                title = "Tahun ${row.getInt("year")} · ${FarmFormat.date(row.getString("period_start"))} – ${FarmFormat.date(row.getString("period_end"))}",
                label = if (actual) "Data" else "Perkiraan",
                amount = row.text("amount")?.let { FarmFormat.money(it) } ?: if (actual) "Belum diketahui" else "Belum diisi",
                breakdown = breakdown,
                seasons = if (!actual) null else row.getJSONArray("farm_seasons").objects().joinToString(", ") { it.getString("name") }.ifEmpty { null },
                reasons = row.getJSONArray("reasons").strings(),
                heading = listOf(row.getString("period_start"), row.getString("period_end")).map { it.take(4) }.distinct().joinToString("/") + if (actual) " · aktual" else " · proyeksi",
                detail = if (!actual) "Kas bersih yang diperkirakan" else "Masuk ${FarmFormat.money(row.getString("sales"))}, " +
                    (row.text("standard_cost")?.let { "keluar ${FarmFormat.money(BigDecimal(it) + BigDecimal(row.getString("asset_purchases")))}" } ?: row.getJSONArray("reasons").strings().firstOrNull() ?: "biaya musim belum diketahui")
            )
        }

        private fun JSONObject.text(key: String): String? = if (isNull(key)) null else getString(key)
        private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
        private fun JSONArray.strings() = (0 until length()).map { getString(it) }
    }
}

private const val CASH_UNKNOWN = "Ada tahun yang kasnya belum diketahui. Isi proyeksi atau lengkapi biaya musimnya."
private const val NO_OUTLAY = "Belum ada modal awal."

/**
 * The server's reasons are shared with the old published investment reports, so they stay as they are there; this
 * page says them in the manager's words. Exact text only: a reworded server reason falls to the general sentence and
 * shows up in the JVM test instead of leaking through.
 */
private val FEASIBILITY_REASONS = mapOf(
    "Diskonto belum dipilih." to "Isi bunga per tahun dulu.",
    "DPP memerlukan diskonto yang diketahui dan faktor1+r positif." to "Isi bunga per tahun dulu.",
    "Ada arus kas tahunan yang belum diketahui." to CASH_UNKNOWN,
    "IRR memerlukan seluruh arus kas tahunan diketahui." to CASH_UNKNOWN,
    "Arus kas sebelum pemulihan belum diketahui; pemulihan pertama belum dapat ditentukan." to CASH_UNKNOWN,
    "Arus kas setelah pemulihan pertama belum seluruhnya diketahui." to CASH_UNKNOWN,
    "Investasi awal belum diketahui." to NO_OUTLAY,
    "IRR memerlukan investasi awal positif yang diketahui." to NO_OUTLAY,
    "Waktu pengembalian memerlukan investasi awal positif yang diketahui." to NO_OUTLAY,
    "Solver awal hanya mendukung CF setelah investasi>=0 dengan setidaknya satu positif; seri ini di luar cakupan." to
        "IRR hanya bisa dihitung bila kas setiap tahun tidak minus dan ada yang plus.",
    "Solver tidak memperoleh akar dalam batas bracket/iterasi; indikator lain tetap independen." to
        "IRR tidak ditemukan untuk arus kas ini. Indikator lain tetap berlaku.",
    "Modal belum kembali dalam jumlah tahun skenario." to "Modal belum kembali dalam tahun yang dihitung.",
)

internal fun feasibilityReason(serverText: String): String =
    FEASIBILITY_REASONS[serverText] ?: "Belum bisa dihitung dari data yang ada."

/** The NPV verdict in the manager's words; [ratePercent] is `rate_percent` as the server sent it. */
internal fun feasibilityConclusion(metrics: JSONObject, ratePercent: String, years: Int): String? {
    val npvMetric = metrics.optJSONObject("NPV") ?: return null
    val npv = npvMetric.takeUnless { it.isNull("value") }?.getString("value")?.toBigDecimalOrNull() ?: return null
    val rate = (ratePercent.toBigDecimalOrNull()?.stripTrailingZeros()?.toPlainString() ?: ratePercent).replace('.', ',')
    val text = "Dengan bunga $rate% per tahun, kas kebun ${if (npv.signum() >= 0) "menutup" else "belum menutup"} modal dan bunganya dalam $years tahun yang dihitung."
    return if (npvMetric.optString("status") == "provisional") "$text Hasil sementara karena ada data yang belum lengkap." else text
}

/** Kelayakan is computed by the server on every read, so this needs a connection and keeps nothing on the device. */
class FarmFeasibilityRepository(private val vault: FinanceSessionVault, private val api: FinanceApi) {
    suspend fun load(session: FinanceSession, ticket: Long, input: FeasibilityInput): JSONObject = withContext(Dispatchers.IO) {
        check(vault.matches(ticket, session.scope)) { "Akun yang masuk berubah. Buka lagi Kelayakan kebun." }
        require(session.role == UserRole.MANAGER) { "Kelayakan kebun hanya untuk pengelola." }
        api.request(session.scope.server, session.token, "reports/farm-feasibility", query = input.query()).getJSONObject("data")
    }
}

/** The inputs last calculated, per account, for the life of the app process. Never written to disk. */
internal object LastFeasibilityInput {
    private val typed = java.util.concurrent.ConcurrentHashMap<String, FeasibilityInput>()
    fun of(scope: String) = typed[scope] ?: FeasibilityInput()
    fun remember(scope: String, input: FeasibilityInput) { typed[scope] = input }
}
