package com.inofarm.jogja.feature.expenses

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.activities.BotanicalDate
import com.inofarm.jogja.feature.activities.BotanicalPair
import com.inofarm.jogja.feature.activities.BotanicalReviewBody
import com.inofarm.jogja.feature.activities.BotanicalTime
import com.inofarm.jogja.feature.activities.whenText
import com.inofarm.jogja.feature.farmErrorAnchor

/** The variety growing in a greenhouse now, for the second line of its choice. Provided by the manager shell. */
internal val LocalHouseVariety = staticCompositionLocalOf<(String) -> String?> { { null } }

internal const val ALL_HOUSES = "all"
internal class HouseChoice(val id: String, val name: String, val detail: String?)

/** Greenhouses three to a row, each with its variety; the rows share one height. */
@Composable
internal fun BotanicalHouses(options: List<HouseChoice>, selected: String?, tag: String, error: String? = null, pick: (String) -> Unit) {
    val c = botanical
    val columns = if (LocalDensity.current.fontScale > 1.3f) 2 else 3
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.testTag(tag).selectableGroup().farmErrorAnchor(error), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { house ->
                    val on = house.id == selected
                    Column(Modifier.weight(1f).fillMaxHeight().heightIn(min = if (row.any { it.id == ALL_HOUSES }) 75.dp else 52.dp).clip(shape).background(if (on) c.sage else c.surface)
                        .border(if (on) 2.dp else 1.5.dp, if (on) c.ink else if (error != null) c.error else c.outline, shape)
                        .testTag("$tag-option-${house.id}").selectable(on, role = Role.RadioButton) { pick(house.id) }
                        .padding(horizontal = 14.5.dp, vertical = 9.5.dp), verticalArrangement = Arrangement.Center) {
                        Text(house.name, style = Type.chip, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, color = c.ink)
                        if (house.detail != null) Text(house.detail, style = Type.chipDetail, color = c.muted)
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (error != null) BotanicalError(error)
    }
}

/** Whole rupiah with thousand dots, at most twelve digits. A saved amount with cents stays as it is until it is retyped. */
@Composable
internal fun BotanicalMoney(label: String, value: String, tag: String, error: String? = null, hint: String? = null, enabled: Boolean = true,
    optional: Boolean = false, edit: (String) -> Unit) {
    BotanicalField(label, value, { edit(it.filter(Char::isDigit).take(12)) }, tag, optional = optional, placeholder = "0", enabled = enabled, error = error,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), prefix = "Rp", visual = IdrGrouping, hint = hint)
}

/** "Total belanja" left, the amount right. */
@Composable
internal fun BotanicalTotal(label: String, amount: String, tag: String) {
    Row(Modifier.fillMaxWidth().testTag(tag).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = Type.note, color = botanical.ink)
        Text(amount, style = Type.note, fontWeight = FontWeight.Bold, color = botanical.ink)
    }
}

internal class SpendActions(val house: (String) -> Unit, val rows: (List<VcRow>) -> Unit, val date: (String) -> Unit, val time: (String) -> Unit,
    val cancel: () -> Unit, val review: () -> Unit, val retry: () -> Unit = {})

@Composable
internal fun BotanicalSpendContent(batch: VcBatch, errors: Map<String, String>, message: String?, busy: Boolean, houses: List<HouseChoice>,
    season: String?, loading: Boolean, sheetError: String?, noHouse: Boolean, actions: SpendActions) {
    val c = botanical
    BotanicalForm(SPEND_TITLE, 1, busy, actions.cancel, actions.review, "botanical-spend", errors = errors, message = message, scrollKey = "vc-${batch.id}",
        closeTag = "vc-close", backTag = "vc-cancel", saveTag = "vc-review", saveEnabled = !noHouse) {
        BotanicalScope("Belanja bahan", "Pilih GH penerima biaya di bawah", Glyph.Seed)
        BotanicalFormCard(invalid = errors["greenhouse"] != null, gap = 8.dp) {
            Text("Untuk greenhouse", Modifier.semantics { heading() }.padding(bottom = 2.dp), style = Type.cardTitle, color = c.ink)
            if (noHouse) BotanicalBanner("Belum ada greenhouse aktif yang ikut musim berjalan. Buat musim dulu.", BannerTone.Warn)
            else BotanicalHouses(houses, if (batch.allHouses) ALL_HOUSES else batch.greenhouseId, "vc-gh", errors["greenhouse"], actions.house)
            if (season != null) BotanicalHint("Masuk ke $season, otomatis dari greenhouse.", Modifier.testTag("vc-season"))
        }
        BotanicalFormCard(invalid = errors.keys.any { it == "rows" || it.startsWith("name:") || it.startsWith("amount:") }) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Yang dibeli", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
                Text("Isi nominal yang dibayar. Kosongkan yang tidak dibeli.", style = Type.note, color = c.muted)
            }
            if (loading && batch.rows.none { !it.typed }) FarmSkeleton("Memuat lembar biaya…", tag = "vc-sheet-loading") { SkeletonRows(4, 52.dp) }
            if (sheetError != null) {
                BotanicalBanner("Lembar biaya belum bisa dimuat. $sheetError", BannerTone.Bad)
                BotanicalLink("Coba lagi", "vc-sheet-retry", click = actions.retry)
            }
            fun replace(row: VcRow) = actions.rows(batch.rows.map { if (it.key == row.key) row else it })
            batch.rows.forEachIndexed { index, row ->
                if (row.typed) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Baris lain", Modifier.weight(1f), style = Type.fieldLabel, color = c.ink)
                        BotanicalLink("Hapus", "vc-remove-$index", color = c.error) { actions.rows(batch.rows.filterNot { it.key == row.key }) }
                    }
                    BotanicalField("Nama belanja", row.name, { replace(row.copy(name = it.take(150))) }, "vc-name-$index", placeholder = "Contoh: Tali ajir",
                        error = errors["name:${row.key}"])
                    BotanicalMoney("Nominal", row.amount, "vc-amount-$index", errors["amount:${row.key}"]) { replace(row.copy(amount = it)) }
                } else BotanicalMoney(row.name, row.amount, "vc-amount-$index", errors["amount:${row.key}"]) { replace(row.copy(amount = it)) }
            }
            Column {
                BotanicalLink("Tambah baris lain", "vc-add", Modifier.offset(y = (-6).dp), icon = Glyph.Plus) { actions.rows(batch.rows + VcRow()) }
                errors["rows"]?.let { Box(Modifier.farmErrorAnchor(it)) { BotanicalError(it) } }
                Spacer(Modifier.height(6.dp))
                BotanicalTotal("Total belanja", FarmFormat.money(batch.total()), "vc-total-form")
            }
        }
        BotanicalFormCard(invalid = errors["paid_at"] != null, gap = 6.dp) {
            BotanicalPair({ BotanicalDate("Tanggal bayar", batch.date, "vc-date", errors["paid_at"] != null, actions.date) },
                { BotanicalTime("Jam (WIB)", batch.time, "vc-time", errors["paid_at"] != null, actions.time) })
            errors["paid_at"]?.let { BotanicalError(it) }
            if (batch.futureDate()) BotanicalHint("Tanggal masih akan datang. Biaya langsung masuk ke total musim saat disimpan.")
        }
    }
}

internal const val SPEND_TITLE = "Belanja bahan (Variabel Cost)"

@Composable
internal fun BotanicalSpendReview(batch: VcBatch, house: String, busy: Boolean, message: String?, back: () -> Unit, save: () -> Unit) {
    BotanicalForm(SPEND_TITLE, 2, busy, back, save, "botanical-spend-review", message = message, closeTag = "vc-close", backTag = "vc-back", saveTag = "vc-queue") {
        BotanicalReviewBody("Belanja bahan", "Pilih GH penerima biaya di bawah", buildList {
            add(KvRow("Greenhouse", house))
            batch.filledRows().forEach { row -> add(KvRow(row.name.trim(), runCatching { FarmFormat.money(SpendDraft.money(row.amount)) }.getOrDefault(row.amount))) }
            add(KvRow("Total", FarmFormat.money(batch.total()), "vc-total"))
            add(KvRow("Dibayar", whenText(batch.date, batch.time)))
        }, Glyph.Seed, note = if (batch.futureDate()) ({
            BotanicalBanner("Tanggal masih akan datang. Biaya langsung masuk ke total musim saat disimpan.", BannerTone.Info)
        }) else null)
    }
}
