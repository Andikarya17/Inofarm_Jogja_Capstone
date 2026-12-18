package com.inofarm.jogja.feature.history

import com.inofarm.jogja.core.contracts.OperationalKind
import com.inofarm.jogja.core.contracts.SyncState
import com.inofarm.jogja.core.database.LocalRecord
import com.inofarm.jogja.core.design.BannerTone
import com.inofarm.jogja.core.design.BotanicalIcon
import com.inofarm.jogja.core.design.FarmFormat
import com.inofarm.jogja.core.design.KvRow
import com.inofarm.jogja.core.design.dateLabel
import com.inofarm.jogja.core.design.dayMonthLabel
import com.inofarm.jogja.core.design.measureText
import com.inofarm.jogja.feature.activities.domain.ActivityDraft
import com.inofarm.jogja.feature.activities.domain.ActivityType
import com.inofarm.jogja.feature.activities.domain.NutrientText
import com.inofarm.jogja.feature.activities.materialName
import com.inofarm.jogja.feature.activities.unitName
import com.inofarm.jogja.feature.context.CultivationUiState
import com.inofarm.jogja.feature.harvest.kgText
import com.inofarm.jogja.feature.harvest.plantingLabel
import com.inofarm.jogja.feature.sales.BuyerTypes
import com.inofarm.jogja.feature.sales.SaleDraft
import com.inofarm.jogja.feature.sales.SaleStock
import org.json.JSONObject
import java.math.BigDecimal
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Everything the detail page of one record shows, already worded. */
internal class RecordPage(
    val heading: String, val icon: BotanicalIcon, val name: String, val scope: String,
    val banner: Triple<BannerTone, BotanicalIcon, String>, val facts: List<KvRow>, val recorder: String, val at: String,
    val status: String, val tone: RowTone, val house: String, val editable: Boolean, val editLabel: String = "Koreksi catatan",
    /** "Belum lunas. Sisa … dari total …" with Catat pelunasan. */
    val due: String? = null, val review: Boolean = false,
    /** What else was saved with this record, when it can be cancelled together. */
    val batch: String? = null, val cancelLabel: String? = "Batalkan catatan", val batchLabel: String = "Batalkan seluruh isian",
    /** Why this record cannot be cancelled, in place of the button. */
    val cancelNote: String? = null,
    val trail: List<Pair<String, String>> = emptyList(),
    val conflict: Boolean = false, val rejected: Rejected? = null,
    /** Never sent: the action goes on filling it in, and it can be thrown away. */
    val draft: Boolean = false,
)

/** What can be done about a record the server refused. */
internal enum class Rejected { Fix, Discard, Resend }

private fun JSONObject.word(key: String) = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
private fun JSONObject.objects(key: String) = optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()

internal object RecordText {
    private val clock = DateTimeFormatter.ofPattern("HH.mm")
    fun moment(value: String?): ZonedDateTime? = value?.let { runCatching { OffsetDateTime.parse(it).atZoneSameInstant(ActivityDraft.WIB) }.getOrNull() }
    /** "Sabtu, 12 Des 2026, 08.10 WIB". */
    fun full(at: ZonedDateTime?): String = at?.let { "${dateLabel(it.toLocalDate())}, ${it.format(clock)} WIB" } ?: "Waktu belum tersedia"
    /** "12 Des 08.10". */
    fun short(at: ZonedDateTime?): String = at?.let { "${dayMonthLabel(it.toLocalDate())} ${it.format(clock)}" }.orEmpty()
    fun happened(body: JSONObject): ZonedDateTime? = listOf("occurred_at", "paid_at", "created_at").firstNotNullOfOrNull { moment(body.word(it)) }
}

/** Label and value rows of a record's content; the conflict page compares two of these lists. */
internal object RecordFactsRows {
    private fun draft(record: LocalRecord) = runCatching { ActivityDraft.from(record.id, record.greenhouseId, record.body, record.serverVersion) }.getOrNull()

    fun of(records: List<LocalRecord>, kind: OperationalKind, context: CultivationUiState, stock: SaleStock = SaleStock.EMPTY): List<KvRow> = when (kind) {
        OperationalKind.ACTIVITY -> activity(records, context)
        OperationalKind.HARVEST -> harvest(records.first(), context)
        OperationalKind.SALE -> sale(records.first(), stock)
        OperationalKind.EXPENSE, OperationalKind.COST_ALLOCATION -> cost(records.first(), context)
        OperationalKind.ASSET -> asset(records.first(), context)
        OperationalKind.DEPRECIATION -> depreciation(records.first(), context)
    }.ifEmpty { listOf(KvRow("Isi", records.first().body.word("notes") ?: "Belum dapat dibaca lengkap. Data tetap tersimpan.")) }

    private fun activity(records: List<LocalRecord>, context: CultivationUiState): List<KvRow> = buildList {
        val parts = records.mapNotNull(::draft)
        if (parts.isEmpty()) return@buildList
        parts.firstOrNull { it.ageBasis.isNotBlank() }?.let { add(KvRow("Umur tanaman", "${it.ageBasis.uppercase()} ${it.ageDay}")) }
        val readings = parts.filter { it.type == ActivityType.MEASUREMENT || it.ec.isNotBlank() }
        val ordered = readings.sortedBy { when (it.measurementMoment) { "before_injection" -> 0; "after_injection" -> 1; else -> 2 } }
        ordered.forEach { r -> add(KvRow(when (r.measurementMoment) { "before_injection" -> "EC sebelum inject"; "after_injection" -> "EC sesudah inject"; else -> "EC" }, "${measureText(r.ec)} mS/cm")) }
        if (ordered.isNotEmpty()) add(KvRow("PPM", ordered.filter { it.ppm.isNotBlank() }.map { measureText(it.ppm) }.joinToString(" lalu ").ifBlank { "Tidak diisi" }))
        ordered.filter { it.ph.isNotBlank() }.takeIf { it.isNotEmpty() }?.let { add(KvRow("pH", it.joinToString(" lalu ") { r -> measureText(r.ph) })) }
        ordered.flatMap { it.observations.entries }.filter { it.value.isNotBlank() }.groupBy { it.key }.forEach { (field, values) ->
            add(KvRow(field.label, "${values.joinToString(" lalu ") { measureText(it.value) }} ${field.unit}".trim())) }
        parts.filter { it.skipped }.forEach { add(KvRow("Dilewati", it.skippedReason.ifBlank { "Tanpa alasan tercatat" })) }
        fun doses(type: ActivityType) = parts.filter { it.type == type }.flatMap { it.materials }.map { row ->
            NutrientText.write(context.materialName(row.materialId) ?: row.name.trim().ifBlank { "Bahan" }, row.quantity, row.unitName.ifBlank { context.unitName(row.unitId).orEmpty() }) }.distinct().joinToString(", ")
        doses(ActivityType.NUTRITION).takeIf { it.isNotBlank() }?.let { add(KvRow("Nutrisi", it)) }
        doses(ActivityType.SPRAY).takeIf { it.isNotBlank() }?.let { add(KvRow("Penyemprotan", it)) }
        val spray = parts.filter { it.type == ActivityType.SPRAY }
        spray.mapNotNull { plantingLabel(context, it.groupId) }.distinct().takeIf { it.isNotEmpty() }?.let { add(KvRow("Varietas", it.joinToString(" dan "))) }
        spray.firstOrNull()?.sprayPeriod?.let { when (it) { "morning" -> "Pagi"; "afternoon" -> "Sore"; else -> null } }?.let { add(KvRow("Waktu semprot", it)) }
        parts.firstOrNull { it.stage.isNotBlank() }?.let { add(KvRow("Stadia", it.stage)) }
        parts.map { it.notes.trim() }.filter { it.isNotEmpty() }.distinct().takeIf { it.isNotEmpty() }?.let { add(KvRow("Catatan", it.joinToString(". "))) }
    }

    private fun harvest(record: LocalRecord, context: CultivationUiState): List<KvRow> {
        val facts = record.body.optJSONObject("_local_form") ?: record.body
        val items = facts.objects("items")
        fun weight(row: JSONObject) = row.optString("weight_kg").replace(',', '.').toBigDecimalOrNull() ?: BigDecimal.ZERO
        fun sum(quality: String?) = items.filter { it.word("quality") == quality }.fold(BigDecimal.ZERO) { t, row -> t + weight(row) }
        val fruit = items.mapNotNull { it.word("fruit_count")?.toLongOrNull() }
        return buildList {
            add(KvRow("Tanggal", RecordText.full(RecordText.happened(record.body))))
            plantingLabel(context, record.body.word("planting_group_id") ?: facts.optString("group_id"))?.let { add(KvRow("Varietas", it)) }
            add(KvRow("Layak", sum("saleable").kgText())); add(KvRow("Cacat", sum("defective").kgText()))
            sum(null).takeIf { it.signum() > 0 }?.let { add(KvRow("Belum dinilai", it.kgText())) }
            add(KvRow("Total", items.fold(BigDecimal.ZERO) { t, row -> t + weight(row) }.kgText()))
            add(KvRow("Jumlah buah", if (fruit.isEmpty()) "Tidak diisi" else "${FarmFormat.number(BigDecimal(fruit.sum()))} buah"))
            (record.body.word("notes") ?: facts.word("notes"))?.let { add(KvRow("Catatan", it)) }
        }
    }

    private fun sale(record: LocalRecord, stock: SaleStock): List<KvRow> {
        val draft = runCatching { SaleDraft.from(record.id, record.greenhouseId, record.body, record.serverVersion, stock) }.getOrNull() ?: return emptyList()
        val total = record.body.word("total_amount")?.toBigDecimalOrNull() ?: runCatching { draft.preview().total }.getOrNull()
        val method = draft.methodLabel?.takeIf { it.isNotBlank() }
        return buildList {
            add(KvRow("Pembeli", listOfNotNull(draft.buyerType.takeIf { it.isNotBlank() }?.let(BuyerTypes::label), draft.customer.trim().ifBlank { null }).joinToString(" · ").ifBlank { "Tidak diisi" }))
            val lines = stock.withLines(record.body).objects("lines")
            if (lines.isNotEmpty()) lines.forEachIndexed { i, line ->
                val what = listOfNotNull(line.word("variety_name"), line.word("grade_name"), line.word("buyer_grade")?.let { "grade $it" }).joinToString(" ").ifBlank { "Melon" }
                add(KvRow("Baris ${i + 1}", "$what, ${FarmFormat.kg(line.optString("quantity_kg"))} × ${FarmFormat.money(line.optString("price_per_kg"))}"))
            } else draft.items.forEachIndexed { i, line -> add(KvRow("Baris ${i + 1}", "${FarmFormat.number(line.quantity.replace(',', '.'))} kg × ${FarmFormat.money(line.price.replace(',', '.'))}")) }
            total?.let { add(KvRow("Total", FarmFormat.money(it))) }
            if (draft.hasSettlement) {
                draft.deposit()?.let { add(KvRow("DP", "${FarmFormat.money(it)} · ${FarmFormat.date(draft.date)}")) }
                total?.let { add(KvRow("Pelunasan", "${FarmFormat.money(it - (draft.deposit() ?: BigDecimal.ZERO))} · ${FarmFormat.date(draft.settledDate)}")) }
                method?.let { add(KvRow("Pembayaran", it)) }
            } else if (draft.paid) method?.let { add(KvRow("Pembayaran", it)) }
            else {
                draft.deposit()?.let { add(KvRow("DP", listOfNotNull(FarmFormat.money(it), method).joinToString(" · "))) }
                total?.let { add(KvRow("Sisa pembayaran", FarmFormat.money(draft.balance(it) ?: it))) }
            }
            draft.paymentReference.trim().takeIf { it.isNotEmpty() }?.let { add(KvRow("Nomor referensi", it)) }
            add(KvRow("Tanggal jual", RecordText.happened(record.body)?.let { dateLabel(it.toLocalDate()) } ?: draft.date))
            if (draft.notes.isNotBlank()) add(KvRow("Catatan", draft.notes))
            add(KvRow("Status", if (draft.paid) "Lunas" else "Belum lunas"))
        }
    }

    private fun houseOf(record: LocalRecord, context: CultivationUiState) = record.body.word("greenhouse_name")
        ?: context.greenhouses.find { it.optString("id") == record.greenhouseId }?.optString("name") ?: "Greenhouse"

    private fun amountOf(record: LocalRecord, key: String = "amount") = (record.body.word(key) ?: record.body.optJSONObject("_local_form")?.word(key))?.replace(',', '.')?.toBigDecimalOrNull()

    private fun cost(record: LocalRecord, context: CultivationUiState): List<KvRow> = buildList {
        val body = record.body; val form = body.optJSONObject("_local_form")
        val what = body.word("cost_line_name") ?: form?.word("name") ?: body.word("category_name")
            ?: context.expenseCategories.find { it.optString("id") == (body.word("category_id") ?: form?.word("category_id")) }?.word("name") ?: "Pembayaran"
        add(KvRow("Untuk", what))
        amountOf(record)?.let { add(KvRow("Nominal", FarmFormat.money(it))) }
        add(KvRow("Greenhouse", houseOf(record, context) + if (batchSiblings(record, context).isNotEmpty()) " (dibagi rata)" else ""))
        body.word("season_name")?.let { add(KvRow("Musim", it)) }
        (body.word("allocation_basis") ?: form?.word("basis"))?.let { add(KvRow("Dasar alokasi", it)) }
        (body.word("notes") ?: form?.word("notes"))?.let { add(KvRow("Catatan", it)) }
    }

    private fun asset(record: LocalRecord, context: CultivationUiState): List<KvRow> = buildList {
        val body = record.body; val form = body.optJSONObject("_local_form")
        fun word(key: String) = body.word(key) ?: form?.word(key)
        add(KvRow("Nama aset", word("name") ?: "Belum diisi"))
        amountOf(record, "cost")?.let { add(KvRow("Harga", FarmFormat.money(it))) }
        word("life_years")?.let { add(KvRow("Masa manfaat", "$it tahun")) }
        amountOf(record, "residual")?.takeIf { it.signum() > 0 }?.let { add(KvRow("Nilai sisa", FarmFormat.money(it))) }
        add(KvRow("Greenhouse", houseOf(record, context) + if (assetBatchSiblings(record, context).isNotEmpty()) " (dibagi rata)" else ""))
        word("in_service_date")?.let { add(KvRow("Mulai dipakai", runCatching { dateLabel(java.time.LocalDate.parse(it)) }.getOrDefault(it))) }
    }

    private fun depreciation(record: LocalRecord, context: CultivationUiState): List<KvRow> = buildList {
        val body = record.body
        context.assets.find { it.optString("id") == body.word("asset_id") }?.word("name")?.let { add(KvRow("Aset", it)) }
        context.seasons.find { it.optString("id") == body.word("season_id") }?.word("name")?.let { add(KvRow("Musim", it)) }
        amountOf(record)?.let { add(KvRow("Nominal", FarmFormat.money(it))) }
        add(KvRow("Greenhouse", houseOf(record, context)))
        body.word("allocation_basis")?.let { add(KvRow("Dasar alokasi", it)) }
    }
}

/** Wording of one record's page. [parts] are the records shown as one (an entry's sections), [others] its siblings in the same entry. */
internal object RecordPages {
    fun heading(kind: OperationalKind, measurement: Boolean) = when (kind) {
        OperationalKind.ACTIVITY -> if (measurement) "Detail pengukuran" else "Detail kegiatan"
        OperationalKind.HARVEST -> "Detail panen"; OperationalKind.SALE -> "Detail penjualan"; OperationalKind.ASSET -> "Detail aset"
        OperationalKind.EXPENSE -> "Detail biaya GH"; OperationalKind.COST_ALLOCATION -> "Detail alokasi biaya"; OperationalKind.DEPRECIATION -> "Detail penyusutan"
    }

    /** "Musim 4" of a record, through its greenhouse membership, planting group or the farm season it names. */
    fun season(record: LocalRecord, context: CultivationUiState): JSONObject? {
        val body = record.body; val form = body.optJSONObject("_local_form")
        val group = body.word("planting_group_id") ?: form?.word("group_id")
        val id = body.word("season_id") ?: form?.word("season_id") ?: context.groups.find { it.optString("id") == group }?.word("season_id")
        val farm = body.word("farm_season_id") ?: form?.word("farm_season_id")
        return context.seasons.find { it.optString("id") == id } ?: farm?.let { f -> context.seasons.find { it.word("farm_season_id") == f && it.optString("greenhouse_id") == record.greenhouseId } ?: context.seasons.find { it.word("farm_season_id") == f } }
            ?: context.seasons.filter { it.optString("greenhouse_id") == record.greenhouseId }.maxByOrNull { it.optString("start_date") }.takeIf { farm == null && id == null }
    }
    private fun JSONObject.seasonName() = word("farm_season_name") ?: word("name")

    fun of(parts: List<LocalRecord>, others: List<LocalRecord>, kind: OperationalKind, context: CultivationUiState, checks: Map<String, String>, reason: String? = null,
        audit: List<AuditEntry> = emptyList(), stock: SaleStock = SaleStock.EMPTY, pending: List<com.inofarm.jogja.core.database.QueuedOperation> = emptyList(), recorder: String? = null, depreciated: Boolean = false): RecordPage {
        val record = parts.first(); val body = record.body
        val measurement = kind == OperationalKind.ACTIVITY && parts.all { it.body.optString("activity_type") == "measurement" }
        val line = when (kind) {
            OperationalKind.ACTIVITY -> activityLine(parts, context, checks, measurement); OperationalKind.HARVEST -> harvestLine(record, context, checks)
            OperationalKind.SALE -> saleLine(record, context); OperationalKind.EXPENSE -> costLine(record, context)
            else -> RecordLine(record.id, RecordFactsRows.of(parts, kind, context).first().value, "", null, body.word("recorded_by_name"), RecordText.happened(body),
                recordStatus(parts, checks).first, recordStatus(parts, checks).second, if (kind == OperationalKind.COST_ALLOCATION) RowMark.Expense else RowMark.Asset)
        }
        val (status, tone) = recordStatus(parts, checks)
        val house = line.house ?: context.greenhouses.find { it.optString("id") == record.greenhouseId }?.optString("name") ?: "Greenhouse"
        val season = season(record, context)
        val seasonName = season?.seasonName()
        val closed = season?.word("status") == "closed"
        val who = body.word("recorded_by_name") ?: record.serverBody?.word("recorded_by_name") ?: recorder ?: "Pengelola"
        val cancelled = status == "Dibatalkan"
        val stuck = pending.isNotEmpty() && pending.all { it.state == "REJECTED" }
        val conflict = pending.any { it.state == "CONFLICT" } || parts.any { it.syncState == SyncState.CONFLICT }
        val code = pending.firstOrNull()?.error?.word("code")
        val rejected = when {
            !stuck -> null
            code == "season_closed" -> Rejected.Resend
            pending.all { com.inofarm.jogja.core.contracts.ReviewableRejections.mayReplace(kind.wire, it.error?.optString("code"), it.envelope.optString("action")) } -> Rejected.Fix
            else -> Rejected.Discard
        }
        val banner = when {
            cancelled -> Triple(BannerTone.Bad, BotanicalIcon.Close, "Catatan ini dibatalkan. Tetap tampil sebagai jejak, tidak dihitung lagi.")
            conflict -> Triple(BannerTone.Bad, BotanicalIcon.Warn, "Belum masuk server: catatan ini baru diubah di HP lain.")
            stuck -> Triple(BannerTone.Bad, BotanicalIcon.Warn, "Ditolak server: " + (pending.first().error?.word("message") ?: "periksa isiannya lagi."))
            closed && status in setOf("Terkirim", "Sesuai", "Belum dicek") -> Triple(BannerTone.Info, BotanicalIcon.Musim, "${seasonName ?: "Musim ini"} sudah ditutup. Buka kembali musimnya untuk mengoreksi.")
            status == "Belum dicek" -> Triple(BannerTone.Info, BotanicalIcon.Cek, "Catatan dari $who. Belum dicek pengelola.")
            status == "Sesuai" -> Triple(BannerTone.Ok, BotanicalIcon.Check, "Sudah dicek: sesuai.")
            status == "Perlu diperbaiki" -> Triple(BannerTone.Bad, BotanicalIcon.Alert, "Perlu diperbaiki: ${reason ?: "menunggu revisi pekerja."}")
            status == "Terkirim" -> Triple(BannerTone.Ok, BotanicalIcon.Check, if (seasonName == null) "Terkirim ke server." else "Terkirim ke server dan masuk $seasonName.")
            status == "Draf" -> Triple(BannerTone.Warn, BotanicalIcon.Pencil, "Draf. Lengkapi lalu simpan supaya terkirim.")
            else -> Triple(BannerTone.Warn, BotanicalIcon.Cloudoff, "Tersimpan di perangkat. Terkirim otomatis saat online.")
        }
        val sale = if (kind == OperationalKind.SALE && !cancelled) runCatching { SaleDraft.from(record.id, record.greenhouseId, body, record.serverVersion, stock) }.getOrNull() else null
        val total = body.word("total_amount")?.toBigDecimalOrNull() ?: sale?.let { runCatching { it.preview().total }.getOrNull() }
        val sent = parts.all { it.syncState == SyncState.ACCEPTED }
        val draft = status == "Draf" && record.serverVersion == null
        val houses = when (kind) { OperationalKind.EXPENSE -> batchSiblings(record, context); OperationalKind.ASSET -> assetBatchSiblings(record, context); else -> emptyList() }
        val live = others.filter { it.body.optString("record_state") != "cancelled" }
        val cancellable = !cancelled && !closed && sent && !depreciated
        val scopeVariety = when (kind) {
            OperationalKind.HARVEST -> plantingLabel(context, body.word("planting_group_id").orEmpty())
            else -> season?.optString("id")?.let { id -> context.groups.filter { it.optString("season_id") == id }.mapNotNull { com.inofarm.jogja.feature.harvest.varietyName(context, it) }.distinct().joinToString(" dan ").ifBlank { null } }
        }
        return RecordPage(heading(kind, measurement), when {
                measurement -> BotanicalIcon.Drop; kind == OperationalKind.ACTIVITY -> BotanicalIcon.Activity; kind == OperationalKind.HARVEST -> BotanicalIcon.Harvest
                kind == OperationalKind.SALE -> BotanicalIcon.Receipt; kind == OperationalKind.ASSET || kind == OperationalKind.DEPRECIATION -> BotanicalIcon.Asset; else -> BotanicalIcon.Expense
            }, line.title, listOfNotNull(house, scopeVariety, seasonName).joinToString(" · "), banner, RecordFactsRows.of(parts, kind, context, stock), who, RecordText.full(line.at),
            status, tone, house, editable = !cancelled && !closed && !conflict && rejected != Rejected.Discard && rejected != Rejected.Resend,
            editLabel = if (draft) "Lanjutkan draf" else if (kind == OperationalKind.SALE) "Ubah penjualan dan pembayaran" else "Koreksi catatan",
            due = if (sale != null && !sale.paid && total != null && !closed) "Belum lunas. Sisa ${FarmFormat.money(sale.balance(total) ?: total)} dari total ${FarmFormat.money(total)}." else null,
            review = status == "Belum dicek" && !closed,
            batch = if (!cancellable) null else if (houses.isNotEmpty()) "${if (kind == OperationalKind.ASSET) "Pembelian" else "Belanja"} ini dibagi ke beberapa GH. Batalkan untuk $house saja, atau untuk semua GH."
                else if (live.isNotEmpty()) "Disimpan bersama ${siblingTitles(live, context).size} catatan lain dalam satu isian: ${siblingTitles(live, context).joinToString(", ")}." else null,
            cancelLabel = if (!cancellable) null else if (houses.isNotEmpty()) "Batalkan $house saja" else if (live.isNotEmpty()) "Batalkan catatan ini saja" else "Batalkan catatan",
            batchLabel = if (houses.isNotEmpty()) "Batalkan semua GH" else "Batalkan seluruh isian",
            cancelNote = if (depreciated && !cancelled) "Aset ini sudah disusutkan. Buka kembali musimnya dulu untuk membatalkannya." else null,
            trail = trail(who, line.at, record, audit, status, reason), conflict = conflict, rejected = rejected, draft = draft)
    }

    /** Readings count as one record beside the rest of the entry: "EC 1,8 mS/cm", "Kegiatan GH1". */
    fun siblingTitles(others: List<LocalRecord>, context: CultivationUiState): List<String> =
        others.groupBy { it.body.optString("activity_type") == "measurement" }.values.map { activityLine(it, context, emptyMap(), it.first().body.optString("activity_type") == "measurement").title }

    private fun trail(who: String, at: ZonedDateTime?, record: LocalRecord, audit: List<AuditEntry>, status: String, reason: String?): List<Pair<String, String>> = buildList {
        add("Dicatat oleh $who" to RecordText.full(at))
        val rows = audit.sortedBy { it.version }
        val created = rows.firstOrNull { it.action == "create" }
        if (record.serverVersion != null) add("Diterima server" to RecordText.short(RecordText.moment(created?.at) ?: RecordText.moment(record.body.word("created_at")) ?: at))
        rows.filter { it.action != "create" }.forEach { entry ->
            val what = if (entry.action == "cancel") "Dibatalkan oleh ${entry.actor}" else "Dikoreksi oleh ${entry.actor}"
            add(what to listOfNotNull(RecordText.short(RecordText.moment(entry.at)), entry.reason.trim().ifBlank { null }).joinToString(" · "))
        }
        if (status == "Sesuai") add("Dicek pengelola: sesuai" to "")
        if (status == "Perlu diperbaiki") add("Dicek pengelola: perlu diperbaiki" to reason.orEmpty())
    }
}
