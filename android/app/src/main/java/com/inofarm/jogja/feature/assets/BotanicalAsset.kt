package com.inofarm.jogja.feature.assets

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.activities.BotanicalDate
import com.inofarm.jogja.feature.activities.BotanicalPair
import com.inofarm.jogja.feature.activities.BotanicalReviewBody
import com.inofarm.jogja.feature.activities.PairErrors
import com.inofarm.jogja.feature.expenses.ALL_HOUSES
import com.inofarm.jogja.feature.expenses.BotanicalHouses
import com.inofarm.jogja.feature.expenses.BotanicalMoney
import com.inofarm.jogja.feature.expenses.BotanicalTotal
import com.inofarm.jogja.feature.expenses.HouseChoice
import java.math.BigDecimal
import java.math.RoundingMode

internal const val MAX_ASSETS = 5

/** "13 Des" this year, "13 Des 2025" otherwise; the typed text when it is not a date. */
internal fun shortDay(date: String): String = runCatching {
    val day = java.time.LocalDate.parse(date.trim())
    val year = java.time.LocalDate.now(com.inofarm.jogja.core.cultivation.ManualTime.WIB).year
    day.format(java.time.format.DateTimeFormatter.ofPattern(if (day.year == year) "d MMM" else "d MMM yyyy", java.util.Locale.forLanguageTag("id-ID")))
}.getOrDefault(date)

private fun rupiahRound(value: BigDecimal) = FarmFormat.money(value.setScale(0, RoundingMode.HALF_UP))

/** One asset. [tag] prefixes its fields; [fixedHouse] names the greenhouse of a correction, which cannot move. */
@Composable
internal fun BotanicalAssetCard(draft: AssetBuyDraft, title: String, houses: List<HouseChoice>, errors: Map<String, String>, tag: String,
    remove: (() -> Unit)?, pickHouse: (String) -> Unit, fixedHouse: String? = null, depreciatedIn: String? = null, edit: ((AssetBuyDraft) -> AssetBuyDraft) -> Unit) {
    val c = botanical
    val locked = draft.lockedValues
    BotanicalFormCard(invalid = errors.isNotEmpty()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = Type.cardTitle, color = c.ink)
            if (remove != null) BotanicalLink("Hapus", "${tag}remove", color = c.error, click = remove)
        }
        BotanicalField("Nama aset", draft.name, { value -> edit { it.copy(name = value.take(150)) } }, "${tag}name",
            placeholder = "Contoh: Pompa air 1 HP", error = errors["name"])
        if (fixedHouse != null) BotanicalKv(listOf(KvRow("Dipakai di", fixedHouse, "${tag}gh-fixed")))
        else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BotanicalLabel("Dipakai di")
            BotanicalHouses(houses, if (draft.allGreenhouses) ALL_HOUSES else draft.greenhouseId, "${tag}gh", errors["greenhouse"], pickHouse)
        }
        if (locked && depreciatedIn != null) BotanicalBanner(
            "Sudah disusutkan di $depreciatedIn. Untuk mengubah harga, masa manfaat atau tanggal beli, buka kembali musim itu.", BannerTone.Info)
        BotanicalMoney("Harga beli", draft.cost, "${tag}cost", errors["cost"], enabled = !locked) { value -> edit { it.copy(cost = value) } }
        // Assets recorded before December 2026 may keep a residual value; new ones have none.
        if (draft.baseVersion != null && draft.residual.trim().trimStart('0').isNotEmpty())
            BotanicalMoney("Nilai sisa", draft.residual, "${tag}residual", errors["residual"], enabled = !locked) { value -> edit { it.copy(residual = value.ifBlank { "0" }) } }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BotanicalPair({
                BotanicalField("Masa manfaat", draft.lifeYears, { value -> edit { it.copy(lifeYears = value.filter(Char::isDigit).take(3)) } }, "${tag}life",
                    placeholder = "5", enabled = !locked, invalid = errors["life"] != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), suffix = "tahun")
            }, {
                BotanicalDate("Tanggal beli", draft.date, "${tag}date", errors["paid_at"] != null) { value -> if (!locked) edit { it.copy(date = value) } }
            })
            PairErrors(errors["life"], errors["paid_at"])
            // Semua GH shows the season's total over every greenhouse, the same figure the asset costs the farm.
            val season = AssetBuyOptions.perSeason(draft.cost, draft.residual.ifBlank { "0" }, draft.lifeYears, 1)
            BotanicalHint(if (season == null) "Isi harga dan masa manfaat untuk melihat penyusutannya." else "Penyusutan ${rupiahRound(season)} per musim.",
                Modifier.testTag("${tag}estimate"))
        }
        if (draft.baseVersion != null) {
            BotanicalField("Catatan", draft.notes, { value -> edit { it.copy(notes = value) } }, "${tag}notes", optional = true, error = errors["notes"], singleLine = false)
            BotanicalField("Alasan koreksi", draft.reason, { value -> edit { it.copy(reason = value) } }, "${tag}reason", optional = true, error = errors["reason"], singleLine = false)
        }
    }
}

@Composable
internal fun BotanicalAssetsContent(items: List<AssetBuyDraft>, errors: Map<String, String>, message: String?, busy: Boolean, houses: List<HouseChoice>,
    noHouse: Boolean, cancel: () -> Unit, review: () -> Unit, pickHouse: (String, String) -> Unit, edit: ((List<AssetBuyDraft>) -> List<AssetBuyDraft>) -> Unit) {
    BotanicalForm("Beli aset", 1, busy, cancel, review, "botanical-asset", errors = errors, message = message, scrollKey = "assets-${items.firstOrNull()?.id}",
        closeTag = "asset-buy-close", backTag = "asset-buy-cancel", saveTag = "asset-buy-review", saveEnabled = !noHouse) {
        BotanicalScope("Aset kebun", "Satu atau beberapa aset sekaligus", Glyph.Asset)
        if (noHouse) BotanicalBanner("Belum ada greenhouse di musim berjalan. Masukkan greenhouse ke musim dulu.", BannerTone.Warn, Modifier.testTag("asset-buy-no-greenhouse"))
        else items.forEachIndexed { index, draft ->
            BotanicalAssetCard(draft, "Aset ${index + 1}", houses, errors.filterKeys { it.startsWith("${draft.id}.") }.mapKeys { it.key.substringAfter('.') },
                if (index == 0) "asset-buy-" else "asset-buy-$index-", if (items.size > 1) ({ edit { all -> all.filterNot { it.id == draft.id } } }) else null,
                { house -> pickHouse(draft.id, house) }) { change -> edit { all -> all.map { if (it.id == draft.id) change(it) else it } } }
        }
        if (!noHouse && items.size < MAX_ASSETS) BotanicalButton("Tambah aset", "asset-buy-add", !busy, Modifier.fillMaxWidth().height(44.dp), Glyph.Plus, outline = true, compact = true) {
            edit { all -> all + AssetBuyDraft(greenhouseId = all.last().greenhouseId, farmSeasonId = all.last().farmSeasonId, date = all.last().date, residual = "0") }
        }
        BotanicalFormCard(gap = 10.dp) {
            BotanicalTotal("Total ${items.size} aset", FarmFormat.money(assetTotal(items)), "asset-buy-total")
            BotanicalBanner("Penyusutan tiap aset dicatat otomatis saat musim ditutup, dari harga dan masa manfaatnya (anggaran tahun dibagi 4).",
                BannerTone.Info, icon = Glyph.Susut)
        }
    }
}

@Composable
internal fun BotanicalAssetsReview(items: List<AssetBuyDraft>, houseName: (AssetBuyDraft) -> String, busy: Boolean, message: String?, back: () -> Unit, save: () -> Unit) {
    BotanicalForm(if (items.any { it.baseVersion != null }) "Koreksi aset" else "Beli aset", 2, busy, back, save, "botanical-asset-review", message = message,
        closeTag = "asset-buy-close", backTag = "asset-buy-back", saveTag = "asset-buy-queue") {
        BotanicalReviewBody("Aset kebun", "Satu atau beberapa aset sekaligus", buildList {
            items.forEachIndexed { index, draft ->
                add(KvRow("Aset ${index + 1}", listOf(draft.name.trim(), FarmFormat.money(AssetBuyDraft.money(draft.cost)), "${draft.lifeYears.trim()} tahun",
                    houseName(draft), "dibeli ${shortDay(draft.date)}").joinToString(" · "), "asset-buy-share"))
            }
            add(KvRow("Total harga beli", FarmFormat.money(assetTotal(items)), "asset-buy-cost-fact"))
            val season = items.fold(BigDecimal.ZERO) { sum, draft ->
                sum + (AssetBuyOptions.perSeason(draft.cost, draft.residual.ifBlank { "0" }, draft.lifeYears, 1) ?: BigDecimal.ZERO) }
            add(KvRow("Penyusutan", "${rupiahRound(season)} per musim, dicatat saat musim ditutup", "asset-buy-estimate-fact"))
        }, Glyph.Asset)
    }
}
