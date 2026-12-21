package com.inofarm.jogja.feature.context

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.feature.FarmFormBar
import com.inofarm.jogja.feature.FarmFormFrame
import com.inofarm.jogja.feature.FarmFormSection
import org.json.JSONObject
import java.time.LocalDate

internal class NutritionRunItem(val greenhouse: String, val summary: String)

/** Label of the main button: it names the next greenhouse, or says the run goes to review after the last one. */
internal fun nutritionMainLabel(step: Int, names: List<String>): String =
    if (step < names.size) "Simpan dan lanjut ke ${names[step]}" else "Simpan dan periksa semua"

/**
 * Greenhouses a worker can record nutrition in right now (active, an open season, a current planting that has been sown),
 * ordered by name, and the active ones that cannot be recorded yet.
 */
internal fun nutritionRunTargets(data: CultivationUiState, today: LocalDate): Pair<List<JSONObject>, List<JSONObject>> {
    val active = data.greenhouses.filter { it.optBoolean("active", true) }.sortedBy { it.optString("name").lowercase() }
    val (ready, notReady) = active.partition { greenhouse ->
        val ctx = data.workerDefault(greenhouse, today)
        val group = data.groups.find { it.optString("id") == ctx.group }
        val season = data.seasons.find { it.optString("id") == ctx.season }
        group != null && season?.optString("status") == "open" &&
            runCatching { LocalDate.parse(group.getString("sowing_date")) <= today }.getOrDefault(false)
    }
    return ready to notReady
}

/** The review step: every greenhouse saved in this run, the ones skipped, and the ones that could not be recorded at all. */
@Composable
internal fun NutritionRunReview(
    saved: List<NutritionRunItem>, skipped: List<String>, notReady: List<String>, busy: Boolean, onExit: () -> Unit, onSend: () -> Unit,
) {
    BotanicalForm("Periksa semua greenhouse", 2, busy, onExit, onSend, "nutrition-run-review",
        hint = "Catatan dikirim saat ada koneksi.", closeTag = "nutrition-run-close",
        steps = false, saveEnabled = saved.isNotEmpty(),
        workerActions = WorkerFormActions(onExit, "Simpan sebagai draf", "nutrition-run-exit", "Kirim semua", "nutrition-run-send",
            closeLabel = "Simpan draf dan kembali")) {
        BotanicalFormCard {
            BotanicalCardHead("Pengukuran yang akan dikirim", BotanicalIcon.Drop, botanical.sky, botanical.onSky)
            if (saved.isEmpty()) Text("Belum ada pengukuran yang disimpan.", style = BotanicalType.body, color = botanical.ink)
            saved.forEach { item ->
                Column(Modifier.testTag("nutrition-run-item"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(item.greenhouse, style = BotanicalType.action, color = botanical.ink)
                    Text(item.summary, style = BotanicalType.note, color = botanical.muted)
                }
            }
        }
        (skipped.map { "$it dilewati." } + notReady.map { "$it belum siap untuk dicatat." }).forEach { message ->
            BotanicalBanner(message, BannerTone.Warn)
        }
    }
}
