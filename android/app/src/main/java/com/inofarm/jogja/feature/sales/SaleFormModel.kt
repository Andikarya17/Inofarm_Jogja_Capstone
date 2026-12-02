package com.inofarm.jogja.feature.sales

import com.inofarm.jogja.core.cultivation.ManualTime
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.OffsetDateTime

/**
 * One card of the sale form: a planting group and a grade (variety and Layak/Cacat), its stock and the lines that sell
 * from it. A mitra buys Layak fruit as graded lines A, B and C, so such a card can hold up to three lines.
 */
data class SaleCard(
    val groupId: String, val gradeId: String, val varietyName: String, val quality: String?, val availableKg: BigDecimal,
    val lines: List<SaleLine>, val afterKg: BigDecimal, val short: Boolean, val takes: List<FifoTake>, val canAddGrade: Boolean,
    /** Farm-season sale only: the card's greenhouse, named in its stock lines ("sisa GH1 9,5 kg"). Blank for an older sale. */
    val greenhouseId: String = "", val greenhouseName: String = "",
) {
    val soldKg: BigDecimal get() = lines.fold(BigDecimal.ZERO) { sum, line -> sum.add(SaleFormModel.kgOf(line)) }

    /** "Sesudah dijual sisa 290 kg", or what is left when the lines ask for more than the stock. */
    fun after(): String {
        val where = if (greenhouseName.isBlank()) "" else " $greenhouseName"
        return if (short) "Sisa$where hanya ${SaleFormModel.kg(availableKg)} kg" else "Sesudah dijual sisa$where ${SaleFormModel.kg(afterKg)} kg"
    }

    /** "50 kg · 38 buah"; the fruit count only when every line has one. */
    fun sum() = SaleFormModel.amountLine(lines)

    /** Which harvests the server takes the kg from, oldest first, summed per harvest. */
    fun fifoText(): String? {
        val parts = takes.groupBy { it.harvestId }.map { (_, rows) -> rows.first().occurredAt to rows.fold(BigDecimal.ZERO) { s, t -> s.add(t.kg) } }
            .map { (at, kg) -> "${SaleFormModel.dayMonth(at)} (${SaleFormModel.kg(kg)} kg)" }
        if (parts.isEmpty()) return null
        val joined = if (parts.size == 1) parts.single() else parts.dropLast(1).joinToString(", ") + " dan " + parts.last()
        return "Diambil dari panen $joined" + if (parts.size > 1) ", yang paling lama lebih dulu" else ""
    }
}

data class SaleTotals(val total: BigDecimal?, val kg: BigDecimal, val fruit: Int?, val varieties: Int, val average: BigDecimal?) {
    /** "70 kg · 54 buah · 2 varietas". */
    fun meta() = listOfNotNull("${SaleFormModel.kg(kg)} kg", fruit?.let { "$it buah" }, "$varieties varietas").joinToString(" · ")
}

/**
 * Where a farm-season sale takes its fruit from (Fase 4): the open memberships of [farmSeasonId], greenhouse id to its
 * season id, and the greenhouse names. [NONE] is a sale recorded before musim kebun: one greenhouse, one season.
 */
data class SaleScope(val farmSeasonId: String, val name: String, val members: Map<String, String>, val names: Map<String, String>) {
    fun greenhouseName(id: String) = names[id]?.ifBlank { null } ?: "Greenhouse"

    companion object {
        val NONE = SaleScope("", "", emptyMap(), emptyMap())

        /** Open memberships of [farmSeasonId] in active greenhouses, read from the cached season rows. */
        fun of(farmSeasonId: String, seasons: List<JSONObject>, greenhouses: List<JSONObject>): SaleScope {
            if (farmSeasonId.isBlank()) return NONE
            val active = greenhouses.filter { it.optBoolean("active", true) }.associate { it.optString("id") to it.optString("name") }
            val rows = seasons.filter { it.optString("farm_season_id") == farmSeasonId && !it.isNull("farm_season_id") }
            val members = rows.filter { it.optString("status") == "open" && it.optString("greenhouse_id") in active }
                .associate { it.optString("greenhouse_id") to it.optString("id") }
            val name = rows.firstNotNullOfOrNull { row -> row.optString("farm_season_name").takeIf { !row.isNull("farm_season_name") && it.isNotBlank() } }.orEmpty()
            return SaleScope(farmSeasonId, name, members, active.filterKeys { it in members })
        }

        /** Running farm seasons (id to name) that have an open membership, for "Ganti musim". */
        fun running(seasons: List<JSONObject>): List<Pair<String, String>> = seasons
            .filter { it.optString("status") == "open" && !it.isNull("farm_season_id") && it.optString("farm_season_id").isNotBlank() }
            .map { it.optString("farm_season_id") to it.optString("farm_season_name").takeIf { name -> name.isNotBlank() && name != "null" }.orEmpty() }
            .distinctBy { it.first }
    }
}

object SaleFormModel {
    val PARTNER_GRADES = listOf("A", "B", "C")

    /** A farm-season sale (lines may come from several greenhouses), as opposed to one recorded before musim kebun. */
    fun farm(draft: SaleDraft) = !draft.isLegacy() && draft.farmSeasonId.isNotBlank()

    /** The stock the form offers: every open member of the farm season, or the one season of an older sale. */
    fun options(draft: SaleDraft, stock: SaleStock, scope: SaleScope): List<StockOption> =
        if (farm(draft)) scope.members.keys.flatMap { stock.optionsFor(scope.members, it) }
        else stock.options(draft.seasonId).map { it.copy(greenhouseId = draft.greenhouseId) }

    private fun preview(draft: SaleDraft, stock: SaleStock, scope: SaleScope) =
        if (farm(draft)) stock.fifoPreview(draft.items, scope.members) else stock.fifoPreview(draft.seasonId, draft.items)

    fun kgOf(line: SaleLine): BigDecimal = runCatching { SaleDraft.decimal(line.quantity, true) }.getOrDefault(BigDecimal.ZERO)
    private fun priceOf(line: SaleLine): BigDecimal? = runCatching { SaleDraft.decimal(line.price, false) }.getOrNull()

    /** "290", "12,5". */
    fun kg(value: BigDecimal): String = value.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }.toPlainString().replace('.', ',')

    fun money(value: BigDecimal) = com.inofarm.jogja.feature.financehome.rupiah(value)

    /** "17 Nov" in WIB for a harvest time or a payment time. */
    fun dayMonth(at: String): String = runCatching {
        val day = OffsetDateTime.parse(at).atZoneSameInstant(ManualTime.WIB).toLocalDate()
        com.inofarm.jogja.core.design.dayMonthLabel(day)
    }.getOrDefault(at)

    fun qualityLabel(quality: String?) = when (quality) { "saleable" -> "Layak"; "defective" -> "Cacat"; else -> "" }
    /** "GH2 · Golden Layak" for a farm-season sale, "Golden Layak" otherwise. */
    fun optionName(option: StockOption, scope: SaleScope) =
        if (scope.members.isEmpty() || option.greenhouseId.isBlank()) optionName(option) else "${scope.greenhouseName(option.greenhouseId)} · ${optionName(option)}"

    fun optionName(option: StockOption) = listOf(option.varietyName.ifBlank { "Buah" }, qualityLabel(option.quality).ifBlank { option.gradeName }).filter { it.isNotBlank() }.joinToString(" ")

    /** The mitra grades only Layak fruit; Cacat goes as one ungraded line. */
    fun graded(type: String, quality: String?) = type == "partner" && quality != "defective"

    fun amountLine(lines: List<SaleLine>): String {
        val kg = lines.fold(BigDecimal.ZERO) { sum, line -> sum.add(kgOf(line)) }
        val fruits = lines.map { it.fruitCount.trim().toIntOrNull() }
        return listOfNotNull("${kg(kg)} kg", if (fruits.isNotEmpty() && fruits.all { it != null }) "${fruits.sumOf { it!! }} buah" else null).joinToString(" · ")
    }

    /** Open season of [greenhouseId] that started last: the sale form picks it on its own. */
    fun openSeason(seasons: List<JSONObject>, greenhouseId: String): String? = seasons
        .filter { it.optString("greenhouse_id") == greenhouseId && it.optString("status") == "open" }
        .maxByOrNull { it.optString("start_date") }?.optString("id")

    /** A card selling more than its stock blocks Simpan in the form itself, not after the Ringkasan (QA 28 Nov 2026). */
    fun stockErrors(draft: SaleDraft, stock: SaleStock, scope: SaleScope = SaleScope.NONE): Map<String, String> = cards(draft, stock, scope).filter { it.short }
        .associate { card -> "stock.${card.groupId}.${card.gradeId}" to "${listOf(card.varietyName, qualityLabel(card.quality)).filter { it.isNotBlank() }.joinToString(" ")}: ${card.after()}, kurangi bobotnya." }

    fun cards(draft: SaleDraft, stock: SaleStock, scope: SaleScope = SaleScope.NONE): List<SaleCard> {
        val options = options(draft, stock, scope).associateBy { it.groupId to it.gradeId }
        val after = preview(draft, stock, scope).associateBy { it.lineId }
        val farm = farm(draft)
        return draft.items.filter { it.groupId.isNotBlank() && it.gradeId.isNotBlank() }.groupBy { it.groupId to it.gradeId }.map { (key, lines) ->
            val option = options[key]
            val previews = lines.mapNotNull { after[it.id] }
            val available = option?.availableKg ?: BigDecimal.ZERO
            val short = previews.any { it.shortfallKg.signum() > 0 }
            SaleCard(key.first, key.second, option?.varietyName.orEmpty(), option?.quality, available, lines,
                previews.lastOrNull()?.remainingKg ?: available, short, previews.flatMap { it.takes },
                graded(draft.buyerType, option?.quality) && lines.size < PARTNER_GRADES.size,
                if (farm) lines.first().greenhouseId else "", if (farm) scope.greenhouseName(lines.first().greenhouseId) else "")
        }
    }

    /** Fruit of the season that has stock and no card yet: the "Tambah buah lain" chips. */
    fun more(draft: SaleDraft, stock: SaleStock, scope: SaleScope = SaleScope.NONE): List<StockOption> {
        val used = draft.items.map { it.groupId to it.gradeId }.toSet()
        // A farm-season sale lists the greenhouse picked in the Catat sheet first, then the others by name.
        return options(draft, stock, scope).filter { (it.groupId to it.gradeId) !in used }
            .sortedWith(compareBy<StockOption>({ it.greenhouseId != draft.greenhouseId }, { scope.greenhouseName(it.greenhouseId).lowercase() },
                { it.quality == "defective" }, { it.varietyName.lowercase() }))
    }

    /**
     * Moves a card to greenhouse [greenhouseId]: its lines take the same variety and quality there when that greenhouse has
     * it (kg kept, so a shortfall shows at once); otherwise the fruit is cleared and must be picked again from the new stock.
     */
    fun changeCardGreenhouse(draft: SaleDraft, groupId: String, gradeId: String, greenhouseId: String, stock: SaleStock, scope: SaleScope): SaleDraft {
        if (moveConflict(draft, groupId, gradeId, greenhouseId, stock, scope) != null) return draft
        val target = moveTarget(draft, groupId, gradeId, greenhouseId, stock, scope)
        return draft.copy(items = draft.items.map { line ->
            if (line.groupId != groupId || line.gradeId != gradeId) line
            else line.copy(greenhouseId = greenhouseId, groupId = target?.groupId.orEmpty(), gradeId = target?.gradeId.orEmpty())
        })
    }

    /** The same variety and quality in [greenhouseId], which a moved card takes over; null when that greenhouse has none. */
    private fun moveTarget(draft: SaleDraft, groupId: String, gradeId: String, greenhouseId: String, stock: SaleStock, scope: SaleScope): StockOption? {
        val from = options(draft, stock, scope).find { it.groupId == groupId && it.gradeId == gradeId } ?: return null
        return stock.optionsFor(scope.members, greenhouseId).find {
            SalePricing.key(it.varietyName) == SalePricing.key(from.varietyName) && it.quality == from.quality }
    }

    /**
     * Why a card cannot move to [greenhouseId]: that greenhouse already has a card of the same variety and quality, and
     * merging the two would repeat the pair. Null when the move is fine.
     */
    fun moveConflict(draft: SaleDraft, groupId: String, gradeId: String, greenhouseId: String, stock: SaleStock, scope: SaleScope): String? {
        val target = moveTarget(draft, groupId, gradeId, greenhouseId, stock, scope) ?: return null
        if (draft.items.none { it.groupId == target.groupId && it.gradeId == target.gradeId }) return null
        return "${scope.greenhouseName(greenhouseId)} sudah punya kartu ${optionName(target)}. Tambah beratnya di kartu itu, atau hapus kartu ini."
    }

    /** "Dari GHn" rows of a farm-season sale: kg and money per greenhouse, each greenhouse rounded once like the server. */
    fun greenhouseTotals(draft: SaleDraft, scope: SaleScope): List<Pair<String, String>> =
        SaleStock.perGreenhouse(draft.items.filter { it.greenhouseId.isNotBlank() }).map { (gh, quote) ->
            scope.greenhouseName(gh) to "${kg(quote.weightKg)} kg · ${money(quote.total)}"
        }

    /** Stored price "34000.00" as the form text "34000". */
    fun priceInput(wire: String): String = runCatching { kg(BigDecimal(wire)) }.getOrDefault("")

    fun consumerPrice(prices: List<JSONObject>, option: StockOption?): String? =
        option?.let { SalePricing.consumerPrice(prices, it.varietyName, it.quality) }?.let(::priceInput)?.takeIf { it.isNotBlank() }

    fun addLine(draft: SaleDraft, option: StockOption, price: String?): SaleDraft =
        draft.copy(items = draft.items + SaleLine(groupId = option.groupId, gradeId = option.gradeId,
            buyerGrade = if (graded(draft.buyerType, option.quality)) "A" else "", price = price.orEmpty(),
            greenhouseId = if (farm(draft)) option.greenhouseId else ""))

    /** Adds the next mitra grade not used yet on this card (A, then B, then C). */
    fun addGrade(draft: SaleDraft, groupId: String, gradeId: String): SaleDraft {
        val lines = draft.items.filter { it.groupId == groupId && it.gradeId == gradeId }
        val next = PARTNER_GRADES.firstOrNull { grade -> lines.none { it.buyerGrade == grade } } ?: return draft
        val at = draft.items.indexOfLast { it.groupId == groupId && it.gradeId == gradeId } + 1
        return draft.copy(items = draft.items.toMutableList().apply { add(at, SaleLine(groupId = groupId, gradeId = gradeId, buyerGrade = next, greenhouseId = lines.firstOrNull()?.greenhouseId.orEmpty())) })
    }

    fun removeCard(draft: SaleDraft, groupId: String, gradeId: String) = draft.copy(items = draft.items.filterNot { it.groupId == groupId && it.gradeId == gradeId })

    /**
     * New buyer type: other buyers get one ungraded line per fruit (the first of the mitra lines), a mitra gets grade A
     * on Layak lines, and Perorangan fills empty prices from the price list. The chosen buyer is cleared.
     */
    fun switchType(draft: SaleDraft, type: String, stock: SaleStock, prices: List<JSONObject>, scope: SaleScope = SaleScope.NONE): SaleDraft {
        val options = options(draft, stock, scope).associateBy { it.groupId to it.gradeId }
        val lines = if (type == "partner") draft.items.map { line ->
            if (line.buyerGrade.isBlank() && graded(type, options[line.groupId to line.gradeId]?.quality)) line.copy(buyerGrade = "A") else line
        } else draft.items.filterIndexed { index, line -> keptOnSwitch(draft, index, line) }.map { it.copy(buyerGrade = "") }
        val switched = draft.copy(buyerType = type, buyerId = "", buyerExisting = false, customer = "", buyerWhatsapp = "", items = lines)
        return fillConsumerPrices(switched, stock, prices, scope) ?: switched
    }

    private fun keptOnSwitch(draft: SaleDraft, index: Int, line: SaleLine) =
        line.groupId.isBlank() || draft.items.indexOfFirst { it.groupId == line.groupId && it.gradeId == line.gradeId } == index

    /** What leaving Mitra for [type] removes: the extra mitra grade lines and their kg, or null when nothing is lost. */
    fun switchLoss(draft: SaleDraft, type: String): String? {
        if (type == "partner") return null
        val dropped = draft.items.filterIndexed { index, line -> !keptOnSwitch(draft, index, line) }
        if (dropped.isEmpty()) return null
        val grades = dropped.map { it.buyerGrade }.filter { it.isNotBlank() }.distinct().sorted().joinToString(" dan ").ifBlank { "lain" }
        val weight = dropped.fold(BigDecimal.ZERO) { sum, line -> sum.add(kgOf(line)) }
        return "Grade $grades hanya untuk mitra. Baris grade $grades dihapus" + (if (weight.signum() > 0) " beserta ${kg(weight)} kg." else ".")
    }

    /** Perorangan lines with no price yet take the price list's price; null when nothing changes. */
    fun fillConsumerPrices(draft: SaleDraft, stock: SaleStock, prices: List<JSONObject>, scope: SaleScope = SaleScope.NONE): SaleDraft? {
        if (draft.buyerType != "consumer" || prices.isEmpty()) return null
        val options = options(draft, stock, scope).associateBy { it.groupId to it.gradeId }
        var changed = false
        val lines = draft.items.map { line ->
            val price = if (line.price.isBlank()) consumerPrice(prices, options[line.groupId to line.gradeId]) else null
            if (price != null) { changed = true; line.copy(price = price) } else line
        }
        return if (changed) draft.copy(items = lines) else null
    }

    /** The line under a price field: where the price came from, or the last price paid by this retail buyer. */
    fun priceHint(draft: SaleDraft, option: StockOption?, prices: List<JSONObject>, sales: List<JSONObject>, line: SaleLine? = null): String {
        val variety = option?.varietyName.orEmpty()
        return when (draft.buyerType) {
            "consumer" -> {
                val listed = consumerPrice(prices, option)
                val typed = line?.let { runCatching { SaleDraft.decimal(it.price, false) }.getOrNull() }
                // The Kelola sentence only while the line still holds that price; a typed price gets a neutral note.
                if (listed != null && (line == null || (typed != null && typed.compareTo(SaleDraft.decimal(listed, false)) == 0)))
                    "Harga perorangan $variety ${qualityLabel(option?.quality)}, diisi dari Kelola. Masih bisa diubah."
                else if (listed != null) "Harga perorangan bisa diubah."
                else "Belum ada harga perorangan $variety ${qualityLabel(option?.quality)} di Kelola. Ketik harganya.".replace("  ", " ")
            }
            "partner" -> "Grade dinilai mitra, harga ditawar."
            "retail" -> {
                if (draft.buyerId.isBlank()) return "Harga ditawar."
                val hint = SalePricing.lastRetailPrice(sales.filter { it.optString("id") != draft.id }, draft.buyerId, variety)
                    ?: return "Harga ditawar. Belum ada penjualan sebelumnya ke pembeli ini."
                val price = runCatching { money(BigDecimal(hint.pricePerKg)) }.getOrDefault(hint.pricePerKg)
                val amount = runCatching { kg(BigDecimal(hint.kg)) }.getOrDefault(hint.kg)
                "Harga ditawar. Terakhir ke ${draft.customer}: $price/kg untuk $amount kg, ${dayMonth(hint.paidAt)}."
            }
            else -> "Pilih tipe pembeli dulu."
        }
    }

    /** "50 kg × Rp28.000" and the line amount, when both numbers are filled in. */
    fun lineCalc(line: SaleLine): Pair<String, String>? {
        val kg = runCatching { SaleDraft.decimal(line.quantity, true) }.getOrNull() ?: return null
        val price = priceOf(line) ?: return null
        return "${kg(kg)} kg × ${money(price)}" to money(kg.multiply(price).setScale(2, RoundingMode.HALF_UP))
    }

    /** Running total over the lines whose kg and price are filled in; the server's total is final. */
    fun totals(draft: SaleDraft, stock: SaleStock, scope: SaleScope = SaleScope.NONE): SaleTotals {
        val ready = draft.items.filter { runCatching { SaleDraft.decimal(it.quantity, true) }.isSuccess && priceOf(it) != null }
        val total = ready.takeIf { it.isNotEmpty() }?.fold(BigDecimal.ZERO) { sum, line -> sum.add(kgOf(line).multiply(priceOf(line)!!)) }?.setScale(2, RoundingMode.HALF_UP)
        val kg = draft.items.fold(BigDecimal.ZERO) { sum, line -> sum.add(kgOf(line)) }
        val fruits = draft.items.map { it.fruitCount.trim().toIntOrNull() }
        val names = options(draft, stock, scope).associateBy { it.groupId to it.gradeId }
        val varieties = draft.items.filter { it.groupId.isNotBlank() }.map { names[it.groupId to it.gradeId]?.varietyName?.let(SalePricing::key) ?: it.groupId }.distinct().size
        val average = if (total != null && kg.signum() > 0 && ready.size == draft.items.size) total.divide(kg, 0, RoundingMode.HALF_UP) else null
        return SaleTotals(total, kg, if (fruits.isNotEmpty() && fruits.all { it != null }) fruits.sumOf { it!! } else null, varieties, average)
    }
}
