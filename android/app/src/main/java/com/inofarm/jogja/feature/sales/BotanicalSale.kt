package com.inofarm.jogja.feature.sales

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.inofarm.jogja.core.design.*
import com.inofarm.jogja.core.design.BotanicalIcon as Glyph
import com.inofarm.jogja.core.design.BotanicalType as Type
import com.inofarm.jogja.feature.activities.BotanicalDate
import com.inofarm.jogja.feature.activities.BotanicalPair
import com.inofarm.jogja.feature.activities.BotanicalTime
import com.inofarm.jogja.feature.activities.BotanicalReviewBody
import com.inofarm.jogja.feature.activities.PairErrors
import com.inofarm.jogja.feature.customers.Customer
import com.inofarm.jogja.feature.dayText
import com.inofarm.jogja.feature.expenses.BotanicalMoney
import com.inofarm.jogja.feature.expenses.BotanicalTotal
import com.inofarm.jogja.feature.farmErrorAnchor
import org.json.JSONObject
import java.math.BigDecimal

internal fun buyerGlyph(type: String) = when (type) { "partner" -> Glyph.Orang; "retail" -> Glyph.Receipt; else -> Glyph.User }

/** What the form reads besides the draft: stock per planting and quality, prices, past sales and the season's name. */
internal class SaleSource(val season: String, val options: List<StockOption>, val houses: Map<String, String>, val prices: List<JSONObject> = emptyList(),
    val sales: List<JSONObject> = emptyList()) {
    fun option(line: SaleLine) = options.find { it.groupId == line.groupId && it.gradeId == line.gradeId }

    /** Plantings to choose from; the greenhouse is added only when two of them grow the same variety. */
    val varieties: List<Pair<String, String>> = options.distinctBy { it.groupId }.let { rows ->
        rows.map { row ->
            val twin = rows.count { SalePricing.key(it.varietyName) == SalePricing.key(row.varietyName) } > 1
            row.groupId to if (twin) "${row.varietyName} · ${houses[row.greenhouseId] ?: "GH"}" else row.varietyName
        }
    }
    fun name(groupId: String) = varieties.firstOrNull { it.first == groupId }?.second ?: "Buah"
    fun kg(quality: String?) = options.filter { (it.quality == "defective") == (quality == "defective") }.fold(BigDecimal.ZERO) { sum, o -> sum + o.availableKg }
    val total: BigDecimal get() = options.fold(BigDecimal.ZERO) { sum, o -> sum + o.availableKg }

    /** "Sweet Hami 23 kg · Golden Aroma 7 kg (layak 26 kg, cacat 4 kg)". */
    fun stockText() = varieties.joinToString(" · ") { (id, label) ->
        "$label ${SaleFormModel.kg(options.filter { it.groupId == id }.fold(BigDecimal.ZERO) { s, o -> s + o.availableKg })} kg" } +
        " (layak ${SaleFormModel.kg(kg("saleable"))} kg, cacat ${SaleFormModel.kg(kg("defective"))} kg)"
    fun scope() = "Stok dari ${options.map { houses[it.greenhouseId] ?: "GH" }.distinct().sorted().let { if (it.size < 2) it.joinToString() else it.dropLast(1).joinToString(", ") + " dan " + it.last() }.ifBlank { houses.values.sorted().joinToString(", ") }} · ${SaleFormModel.kg(total)} kg"
}

/** Under the price of a Retail line: the last price this buyer paid for the variety. */
internal fun lastPriceText(draft: SaleDraft, variety: String, sales: List<JSONObject>): String {
    if (draft.buyerId.isBlank()) return "Pilih pembeli untuk melihat harga terakhirnya."
    if (!draft.buyerExisting) return "Pembeli baru, belum ada harga sebelumnya."
    val hint = SalePricing.lastRetailPrice(sales.filter { it.optString("id") != draft.id }, draft.buyerId, variety)
        ?: return "Belum ada penjualan $variety ke ${draft.customer}."
    return "Terakhir ke ${draft.customer}: ${FarmFormat.money(BigDecimal(hint.pricePerKg))} per kg untuk ${SaleFormModel.kg(BigDecimal(hint.kg))} kg, ${SaleFormModel.dayMonth(hint.paidAt)}."
}

private fun listed(draft: SaleDraft, source: SaleSource, line: SaleLine) =
    if (draft.buyerType == "consumer") SaleFormModel.consumerPrice(source.prices, source.option(line)) else null

/** Moves [line] to the planting or quality that was tapped; its price starts over where the old one came from the price list. */
internal fun moveLine(draft: SaleDraft, source: SaleSource, line: SaleLine, groupId: String, quality: String?): SaleLine {
    val rows = source.options.filter { it.groupId == groupId }
    val target = rows.firstOrNull { it.quality == quality } ?: rows.firstOrNull() ?: return line
    val old = listed(draft, source, line)
    val moved = line.copy(groupId = target.groupId, gradeId = target.gradeId, greenhouseId = if (draft.farmSeasonId.isNotBlank()) target.greenhouseId else line.greenhouseId,
        buyerGrade = if (!SaleFormModel.graded(draft.buyerType, target.quality)) "" else line.buyerGrade.ifBlank { "A" })
    return if (draft.buyerType == "consumer" && (line.price.isBlank() || line.price == old)) moved.copy(price = listed(draft, source, moved).orEmpty()) else moved
}

/** The first fruit that has no line yet, so a new line opens already pointing at something sellable. */
internal fun nextLine(draft: SaleDraft, source: SaleSource): SaleDraft {
    val used = draft.items.map { it.groupId to it.gradeId }.toSet()
    val order = source.options.sortedBy { it.quality == "defective" }
    val option = order.firstOrNull { (it.groupId to it.gradeId) !in used } ?: order.firstOrNull() ?: return draft
    val added = SaleFormModel.addLine(draft, option, if (draft.buyerType == "consumer") SaleFormModel.consumerPrice(source.prices, option) else null)
    val grades = draft.items.filter { it.groupId == option.groupId && it.gradeId == option.gradeId }.map { it.buyerGrade }
    return if (draft.buyerType != "partner" || added.items.last().buyerGrade.isBlank()) added
        else added.copy(items = added.items.dropLast(1) + added.items.last().copy(buyerGrade = SaleFormModel.PARTNER_GRADES.firstOrNull { it !in grades } ?: "A"))
}

@Composable
internal fun BuyerTypeTiles(selected: String, error: String?, pick: (String) -> Unit) {
    val c = botanical
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.farmErrorAnchor(error), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("consumer" to "Perorangan", "retail" to "Retail", "partner" to "Mitra").forEach { (id, label) ->
                val on = id == selected
                Column(Modifier.weight(1f).fillMaxHeight().heightIn(min = 72.dp).clip(shape).background(if (on) c.sage else c.surface)
                    .border(if (on) 2.dp else 1.5.dp, if (on) c.ink else if (error != null) c.error else c.outline, shape)
                    .testTag("sale-buyer-type-option-$id").selectable(on, role = Role.RadioButton) { pick(id) }.padding(horizontal = 4.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
                    buyerGlyph(id).Draw(24, c.ink)
                    FontCap { FitText(label, Type.chip.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold), c.ink) }
                }
            }
        }
        if (error != null) BotanicalError(error)
    }
}

/** [hits]: null while the list is being read; [offline] when it could not be. */
internal class BuyerFinder(val query: String, val hits: List<Customer>?, val offline: Boolean, val onQuery: (String) -> Unit)

@Composable
internal fun BotanicalBuyer(draft: SaleDraft, errors: Map<String, String>, finder: BuyerFinder, pickType: (String) -> Unit, edit: ((SaleDraft) -> SaleDraft) -> Unit) {
    val c = botanical
    val error = errors["customer"]
    BotanicalFormCard(invalid = errors.keys.any { it in setOf("buyer_type", "customer", "buyer_whatsapp") }) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Pembeli", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
            BuyerTypeTiles(draft.buyerType, errors["buyer_type"], pickType)
        }
        fun clear() = edit { it.copy(buyerId = "", buyerExisting = false, customer = "", buyerWhatsapp = "") }
        when {
            draft.buyerType.isBlank() -> if (draft.customer.isNotBlank()) BotanicalField("Nama pembeli", draft.customer, { value -> edit { it.copy(customer = value) } },
                "sale-customer", optional = true, error = error)
            draft.buyerExisting -> Row(Modifier.fillMaxWidth().padding(top = 0.dp).background(c.background, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val (bg, ink) = if (draft.buyerType == "partner") c.sage to c.ink else if (draft.buyerType == "retail") c.honey to c.onHoney else c.sky to c.onSky
                BotanicalMedal(buyerGlyph(draft.buyerType), bg, ink)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(draft.customer, style = Type.action, color = c.ink)
                    Text(draft.buyerWhatsapp.ifBlank { "Tanpa WhatsApp" }, style = Type.saleDetail, color = c.muted)
                }
                Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).border(1.5.dp, c.ink, RoundedCornerShape(14.dp)).testTag("sale-buyer-change")
                    .clickable(role = Role.Button) { clear() }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) { Text("Ganti", style = Type.action, color = c.ink) }
            }
            draft.buyerId.isNotBlank() -> {
                BotanicalField("Nama pembeli baru", draft.customer, { value -> edit { it.copy(customer = value.take(200)) } }, "sale-customer", error = error)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BotanicalField("Nomor WhatsApp", draft.buyerWhatsapp, { value -> edit { it.copy(buyerWhatsapp = value.take(40)) } }, "sale-buyer-whatsapp", optional = true,
                        placeholder = "0812-3456-7890", error = errors["buyer_whatsapp"], keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        hint = "Hanya terlihat oleh pengelola. Pembeli ini masuk daftar setelah penjualan disimpan.")
                    BotanicalLink("Cari di pembeli terdaftar", "sale-buyer-search-again", click = ::clear)
                }
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BotanicalField("Cari pembeli terdaftar", finder.query, finder.onQuery, "sale-buyer-search", optional = draft.buyerType == "consumer" || finder.query.isBlank(),
                    placeholder = "Nama atau nomor WhatsApp", error = error)
                val hits = finder.hits
                when {
                    finder.offline -> BotanicalHint("Daftar pembeli perlu internet. Isi sebagai pembeli baru; nomor WhatsApp yang sama tidak akan tercatat dua kali.")
                    hits == null -> BotanicalHint("Mencari…")
                    hits.isEmpty() -> BotanicalHint(if (finder.query.isBlank()) "Belum ada pembeli ${BuyerTypes.label(draft.buyerType).lowercase()} terdaftar."
                        else "Tidak ada pembeli bernama atau bernomor itu.")
                    else -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).border(1.dp, c.outline, RoundedCornerShape(22.dp))) {
                        hits.take(5).forEachIndexed { index, hit ->
                            if (index > 0) HorizontalDivider(color = c.outline)
                            Row(Modifier.fillMaxWidth().testTag("sale-buyer-hit-${hit.id}").clickable(role = Role.Button) {
                                edit { it.copy(buyerId = hit.id, buyerExisting = true, customer = hit.name, buyerWhatsapp = hit.whatsappDisplay.orEmpty()) }
                            }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(hit.name, style = Type.action, color = c.ink)
                                    Text("${hit.whatsappDisplay ?: "Tanpa WhatsApp"} · ${if (hit.purchases == 0) "belum ada transaksi" else "${hit.purchases} transaksi"}",
                                        style = Type.saleDetail, color = c.muted)
                                }
                                Glyph.Next.Draw(20, c.ink, line = true)
                            }
                        }
                    }
                }
                BotanicalButton("Isi pembeli baru", "sale-buyer-new", true, Modifier.fillMaxWidth().padding(top = 2.dp), Glyph.Plus, outline = true, compact = true) {
                    edit { it.copy(buyerId = java.util.UUID.randomUUID().toString(), buyerExisting = false, customer = finder.query.takeIf { q -> q.any(Char::isLetter) }.orEmpty(), buyerWhatsapp = "") }
                }
            }
        }
    }
}

@Composable
private fun SaleLineFields(draft: SaleDraft, index: Int, source: SaleSource, errors: Map<String, String>, edit: ((SaleDraft) -> SaleDraft) -> Unit) {
    val c = botanical
    val line = draft.items[index]
    val option = source.option(line)
    val quality = option?.quality
    fun change(next: SaleLine) = edit { d -> d.copy(items = d.items.map { if (it.id == line.id) next else it }) }
    HorizontalDivider(color = c.outline)
    Column(Modifier.padding(top = 0.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Baris ${index + 1}", Modifier.weight(1f), style = Type.error, color = c.ink)
            if (draft.items.size > 1) BotanicalLink("Hapus baris", "sale-remove-${line.id}", Modifier.offset(y = 0.dp)) { edit { d -> d.copy(items = d.items.filterNot { it.id == line.id }) } }
        }
        val at = source.varieties.indexOfFirst { it.first == line.groupId }
        if (source.varieties.size in 1..3) BotanicalSegments(source.varieties.map { it.second }, at,
            tags = source.varieties.map { "sale-variety-$index-${it.first}" }) { i -> change(moveLine(draft, source, line, source.varieties[i].first, quality)) }
        else BotanicalChoices(null, line.groupId, source.varieties, "sale-variety-$index") { id -> change(moveLine(draft, source, line, id, quality)) }
        val kinds = listOf("saleable" to "Layak", "defective" to "Cacat")
        BotanicalSegments(kinds.map { it.second }, if (option == null) -1 else if (quality == "defective") 1 else 0, tags = kinds.map { "sale-quality-$index-${it.first}" },
            enabled = { i -> source.options.any { it.groupId == line.groupId && (it.quality == "defective") == (i == 1) } }) { i ->
            change(moveLine(draft, source, line, line.groupId, source.options.first { it.groupId == line.groupId && (it.quality == "defective") == (i == 1) }.quality))
        }
    }
    // The server has no price per mitra grade, so the grades stand without one; the price is typed below.
    if (draft.buyerType == "partner" && quality != "defective") BotanicalChoices("Grade mitra", line.buyerGrade, SaleFormModel.PARTNER_GRADES.map { it to "Grade $it" },
        "sale-grade-$index", error = errors["items.$index.buyer_grade"]) { grade -> change(line.copy(buyerGrade = grade)) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val stockError = errors["stock.${line.groupId}.${line.gradeId}"]
        BotanicalPair({
            BotanicalField("Berat", line.quantity, { change(line.copy(quantity = it.replace('.', ','))) }, "sale-kg-${line.id}", placeholder = "0",
                invalid = errors["items.$index.quantity"] != null || stockError != null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), suffix = "kg")
        }, {
            BotanicalField("Harga per kg", line.price, { value -> change(line.copy(price = value.filter(Char::isDigit).take(12))) }, "sale-price-${line.id}", placeholder = "0",
                invalid = errors["items.$index.price"] != null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), prefix = "Rp", visual = IdrGrouping)
        })
        PairErrors(errors["items.$index.quantity"], errors["items.$index.price"], stockError, errors["items.$index.source"], errors["items.$index.fruit_count"])
        if (draft.buyerType == "retail") Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Glyph.Clock.Draw(18, c.onHoney, line = true)
            Text(lastPriceText(draft, option?.varietyName.orEmpty(), source.sales), Modifier.testTag("sale-price-hint-${line.id}"), style = Type.note, color = c.ink)
        }
        val auto = listed(draft, source, line)?.let { it == line.price } == true
        BotanicalHint("Stok ${source.name(line.groupId)} ${if (quality == "defective") "cacat" else "layak"}: ${SaleFormModel.kg(option?.availableKg ?: BigDecimal.ZERO)} kg" +
            if (auto) " · harga otomatis" else "")
        val sub = runCatching { SaleDraft.decimal(line.quantity, true).multiply(SaleDraft.decimal(line.price, false)).setScale(2, java.math.RoundingMode.HALF_UP) }.getOrNull()
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Subtotal", style = Type.note, color = c.muted)
            Text(FarmFormat.money(sub ?: BigDecimal.ZERO), style = Type.note, fontWeight = FontWeight.Bold, color = c.ink)
        }
    }
}

private val PayMethods = listOf("qris" to "QRIS", "transfer" to "Transfer", "cash" to "Tunai")

internal class SaleActions(val cancel: () -> Unit, val review: () -> Unit, val harvest: () -> Unit, val selectPaid: ((Boolean) -> Unit)? = null, val pickType: (String) -> Unit)

@Composable
internal fun BotanicalSaleContent(draft: SaleDraft, errors: Map<String, String>, message: String?, busy: Boolean, source: SaleSource, finder: BuyerFinder,
    actions: SaleActions, edit: ((SaleDraft) -> SaleDraft) -> Unit) {
    val c = botanical
    val title = if (draft.settling) "Catat pelunasan" else if (draft.baseVersion == null) "Catat penjualan" else "Koreksi penjualan"
    val empty = source.total.signum() <= 0 && draft.baseVersion == null
    BotanicalForm(title, 1, busy, actions.cancel, if (empty) actions.harvest else actions.review, if (empty) "botanical-sale-empty" else "botanical-sale",
        hint = if (empty) "Penjualan bisa dicatat setelah ada stok panen di musim ini." else FORM_HINT, errors = errors, message = message,
        scrollKey = "sale-${draft.id}", closeTag = "sale-close", backTag = "sale-cancel", saveTag = if (empty) "sale-record-harvest" else "sale-review",
        saveLabel = if (empty) "Catat panen" else "Simpan") {
        if (draft.baseVersion != null && !draft.settling) BotanicalBanner("Mengoreksi penjualan${draft.customer.ifBlank { null }?.let { " ke $it" }.orEmpty()}. Catatan lama tetap tersimpan sebagai jejak.",
            BannerTone.Info, icon = Glyph.Pencil)
        BotanicalScope("Penjualan ${source.season}", if (draft.settling) listOf(draft.customer.ifBlank { "Pembeli tidak dicatat" }, dayText(draft.date)).joinToString(" · ") else source.scope(), Glyph.Receipt)
        if (empty) {
            BotanicalPanel {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(64.dp).background(c.honey, RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) { Glyph.Harvest.Draw(28, c.onHoney, line = true) }
                    Text("Belum ada buah yang bisa dijual", Modifier.padding(top = 12.dp).semantics { heading() }, style = Type.name, color = c.ink, textAlign = TextAlign.Center)
                    Text("Musim ini belum memiliki stok hasil panen. Catat panen dulu, lalu kembali ke sini.", Modifier.padding(top = 13.dp), style = Type.note,
                        color = c.muted, textAlign = TextAlign.Center)
                    BotanicalButton("Catat panen", "sale-empty-harvest", !busy, Modifier.padding(top = 13.dp), Glyph.Harvest, compact = true, click = actions.harvest)
                }
            }
            return@BotanicalForm
        }
        if (!draft.settling) {
            BotanicalBanner("Stok siap jual:", BannerTone.Ok, Modifier.testTag("sale-stock"), Glyph.Harvest, strong = source.stockText())
            errors["season"]?.let { BotanicalBanner(it, BannerTone.Bad) }
            BotanicalBuyer(draft, errors, finder, actions.pickType, edit)
            BotanicalFormCard(invalid = errors.keys.any { it.startsWith("items") || it.startsWith("stock.") || it == "total" }, gap = 12.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Buah yang dijual", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
                    Text("Satu baris untuk setiap varietas dan kualitas.", style = Type.note, color = c.muted)
                }
                draft.items.indices.forEach { index -> androidx.compose.runtime.key(draft.items[index].id) { SaleLineFields(draft, index, source, errors, edit) } }
                (errors["items"] ?: errors["total"])?.let { Box(Modifier.farmErrorAnchor(it)) { BotanicalError(it) } }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (draft.items.size < 30) BotanicalButton("Tambah baris", "sale-add-line", !busy, Modifier.fillMaxWidth().height(44.dp), Glyph.Plus, outline = true, compact = true) {
                        edit { nextLine(it, source) }
                    }
                    BotanicalHint(when (draft.buyerType) {
                        "consumer" -> "Harga perorangan otomatis dari Kelola → Harga perorangan. Bila belum diatur, ketik harganya."
                        "partner" -> "Harga mitra sesuai grade A, B atau C yang disepakati."
                        "retail" -> "Harga ditawar per transaksi. Harga terakhir ke pembeli ini tampil di tiap baris."
                        else -> "Pilih tipe pembeli untuk menentukan harganya."
                    })
                    BotanicalTotal("Total", FarmFormat.money(saleTotal(draft)), "sale-total")
                }
            }
        }
        val dp = !draft.paid
        BotanicalFormCard(invalid = errors.keys.any { it in setOf("paid_at", "settled_at", "down_payment", "payment_method", "notes", "reason") }) {
            Text(if (draft.settling) "Pelunasan" else "Pembayaran", Modifier.semantics { heading() }, style = Type.cardTitle, color = c.ink)
            if (draft.settling) {
                val total = saleTotal(draft)
                BotanicalKv(listOf(KvRow("Total", FarmFormat.money(total), "sale-settlement-total"),
                    KvRow("DP", FarmFormat.money(draft.deposit() ?: BigDecimal.ZERO), "sale-settlement-deposit"),
                    KvRow("Sisa pembayaran", FarmFormat.money(total - (draft.deposit() ?: BigDecimal.ZERO)), "sale-settlement-balance", strong = true)))
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BotanicalLabel("Tipe pembayaran")
                    BotanicalSegments(listOf("Lunas", "DP"), if (dp) 1 else 0, tags = listOf("sale-paid", "sale-dp")) { i ->
                        actions.selectPaid?.invoke(i == 0) ?: edit { it.copy(paid = i == 0) }
                    }
                }
            }
            if (dp) {
                BotanicalMoney("Jumlah DP", draft.downPayment, "sale-down-payment", errors["down_payment"]) { value -> edit { it.copy(downPayment = value) } }
                val total = saleTotal(draft)
                BotanicalPair({ Stat("Total penjualan", FarmFormat.money(total), false, "sale-dp-total") },
                    { Stat("Sisa pembayaran", FarmFormat.money((total - (draft.deposit() ?: BigDecimal.ZERO)).max(BigDecimal.ZERO)), true, "sale-balance") })
            }
            if (!draft.settling) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BotanicalDate("Tanggal jual", draft.date, "sale-date", errors["paid_at"] != null) { value -> edit { it.copy(date = value) } }
                errors["paid_at"]?.let { Box(Modifier.farmErrorAnchor(it)) { BotanicalError(it) } }
            }
            if (draft.hasSettlement) {
                BotanicalPair({ BotanicalDate("Tanggal pelunasan", draft.settledDate, "sale-settled-date", errors["settled_at"] != null) { value -> edit { it.copy(settledDate = value) } } },
                    { BotanicalTime("Jam (WIB)", draft.settledTime, "sale-settled-time", errors["settled_at"] != null) { value -> edit { it.copy(settledTime = value) } } })
                errors["settled_at"]?.let { Box(Modifier.farmErrorAnchor(it)) { BotanicalError(it) } }
            }
            BotanicalChoices(if (draft.settling) "Metode pelunasan" else if (dp) "Metode pembayaran DP" else "Metode pembayaran", draft.paymentMethod, PayMethods, "sale-payment", error = errors["payment_method"]) { id ->
                edit { it.copy(paymentMethod = id, paymentReference = if (id == "cash") "" else it.paymentReference) }
            }
            val method = PayMethods.firstOrNull { it.first == draft.paymentMethod && it.first != "cash" }?.second
            if (method != null) BotanicalField("Nomor referensi $method", draft.paymentReference, { value -> edit { it.copy(paymentReference = value.take(100)) } },
                "sale-payment-reference", optional = true, placeholder = "Contoh: 261213094512")
            // Notes are no longer asked for; a sale that has one keeps it editable.
            if (!draft.settling && draft.notes.isNotBlank()) BotanicalField("Keterangan", draft.notes, { value -> edit { it.copy(notes = value) } }, "sale-notes", optional = true, error = errors["notes"], singleLine = false)
            errors["reason"]?.let { BotanicalError(it) }
            if (!draft.settling) BotanicalHint(if (dp) "Sisa dilunasi nanti dari Riwayat, Penjualan dan pembayaran. Stok berkurang sekarang. Angka penjualan musim bertambah saat lunas."
                else "Dibayar penuh. Langsung masuk angka penjualan musim.")
        }
    }
}

/** Sum of the lines that have both a weight and a price; the server's total is final. */
internal fun saleTotal(draft: SaleDraft): BigDecimal = draft.items.fold(BigDecimal.ZERO) { sum, line ->
    sum + (runCatching { SaleDraft.decimal(line.quantity, true).multiply(SaleDraft.decimal(line.price, false)) }.getOrNull() ?: BigDecimal.ZERO)
}.setScale(2, java.math.RoundingMode.HALF_UP)

@Composable
private fun Stat(label: String, value: String, warm: Boolean, tag: String) {
    val c = botanical
    Column(Modifier.fillMaxWidth().testTag(tag).semantics(mergeDescendants = true) {}.background(if (warm) c.honey else c.background, RoundedCornerShape(14.dp))
        .padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, style = Type.caption, color = if (warm) c.onHoney else c.muted)
        Text(value, style = Type.cardTitle, color = c.ink)
    }
}

@Composable
internal fun BotanicalSaleReview(draft: SaleDraft, source: SaleSource, busy: Boolean, back: () -> Unit, save: () -> Unit) {
    val total = saleTotal(draft)
    val method = PayMethods.firstOrNull { it.first == draft.paymentMethod }?.second
    fun paid(prefix: String) = listOfNotNull(prefix, method, draft.paymentReference.trim().ifBlank { null }?.let { "ref $it" }).joinToString(" · ")
    BotanicalForm(if (draft.settling) "Catat pelunasan" else if (draft.baseVersion == null) "Catat penjualan" else "Koreksi penjualan", 2, busy, back, save, "botanical-sale-review",
        closeTag = "sale-close", backTag = "sale-back", saveTag = "sale-queue") {
        BotanicalReviewBody("Penjualan ${source.season}", if (draft.settling) dayText(draft.date) else source.scope(), buildList {
            add(KvRow("Pembeli", listOfNotNull(draft.buyerType.ifBlank { null }?.let(BuyerTypes::label), draft.customer.trim().ifBlank { null }).joinToString(" · ").ifBlank { "Tidak dicatat" }))
            if (draft.buyerId.isNotBlank() && !draft.buyerExisting) add(KvRow("Pembeli baru", draft.buyerWhatsapp.trim().ifBlank { "Tanpa WhatsApp" }))
            draft.items.forEachIndexed { index, line ->
                val quality = SaleFormModel.qualityLabel(source.option(line)?.quality)
                val grade = line.buyerGrade.ifBlank { null }?.let { " grade $it" }.orEmpty()
                add(KvRow("Baris ${index + 1}", "${source.name(line.groupId)} $quality$grade, ${SaleFormModel.kg(SaleFormModel.kgOf(line))} kg × ${FarmFormat.money(SaleDraft.decimal(line.price, false))}", "sale-review-line"))
            }
            add(KvRow("Total", FarmFormat.money(total), "sale-review-total"))
            if (draft.hasSettlement) {
                draft.deposit()?.let { add(KvRow("DP", "${FarmFormat.money(it)} · ${FarmFormat.date(draft.date)}")) }
                add(KvRow("Pelunasan", paid("${FarmFormat.money(total - (draft.deposit() ?: BigDecimal.ZERO))} · ${FarmFormat.date(draft.settledDate)}")))
                add(KvRow("Status", "Lunas"))
            } else if (draft.paid) { add(KvRow("Dibayar", paid(dayText(draft.date)))); add(KvRow("Status", "Lunas")) }
            else {
                add(KvRow("DP", paid(FarmFormat.money(draft.deposit() ?: BigDecimal.ZERO))))
                add(KvRow("Sisa pembayaran", FarmFormat.money(draft.balance(total) ?: BigDecimal.ZERO)))
                add(KvRow("Tanggal jual", dayText(draft.date))); add(KvRow("Status", "Belum lunas"))
            }
            if (draft.notes.isNotBlank()) add(KvRow("Keterangan", draft.notes))
        }, Glyph.Receipt, note = if (draft.replaceValidationRejected) ({
            BotanicalBanner("Penjualan yang ditolak diganti dengan catatan ini. Catatan lama tetap ada di riwayat.", BannerTone.Info)
        }) else null)
    }
}
