package com.inofarm.jogja

import com.inofarm.jogja.feature.sales.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

class SaleFormModelTest {
    private val gh = "10000000-0000-4000-8000-000000000001"
    private val season = "20000000-0000-4000-8000-000000000001"
    private val golden = "30000000-0000-4000-8000-000000000001"
    private val inthanon = "30000000-0000-4000-8000-000000000002"
    private val layak = "70000000-0000-4000-8000-000000000001"
    private val cacat = "70000000-0000-4000-8000-000000000002"

    private fun item(id: String, grade: String, kg: String) = JSONObject().put("id", id).put("grade_id", grade).put("grade_name", if (grade == layak) "Layak" else "Cacat")
        .put("weight_kg", kg).put("quality", if (grade == layak) "saleable" else "defective")
    private fun harvest(id: String, group: String, at: String, vararg items: JSONObject) = JSONObject().put("id", id).put("planting_group_id", group)
        .put("occurred_at", at).put("version", 1).put("record_state", "active").put("items", JSONArray(items.toList()))
    private val stock = SaleStock(
        listOf(harvest("h1", golden, "2026-11-17T08:00:00+07:00", item("g1", layak, "32"), item("g1c", cacat, "40")),
            harvest("h2", golden, "2026-11-20T08:00:00+07:00", item("g2", layak, "308")),
            harvest("h3", inthanon, "2026-11-18T08:00:00+07:00", item("i1", layak, "210"), item("i1c", cacat, "25"))),
        emptyList(),
        listOf(JSONObject().put("id", golden).put("season_id", season).put("variety_id", "v1"), JSONObject().put("id", inthanon).put("season_id", season).put("variety_id", "v2")),
        listOf(JSONObject().put("id", "v1").put("name", "Golden"), JSONObject().put("id", "v2").put("name", "Inthanon")),
        listOf(JSONObject().put("id", layak).put("name", "Layak"), JSONObject().put("id", cacat).put("name", "Cacat")))
    private val prices = listOf(JSONObject().put("variety_name", "golden").put("quality", "saleable").put("price_per_kg", "34000.00"))
    private fun option(group: String, grade: String) = stock.options(season).single { it.groupId == group && it.gradeId == grade }
    private fun draft(type: String) = SaleDraft(greenhouseId = gh, seasonId = season, buyerType = type, items = emptyList())

    @Test fun retailTwoVarietiesTotalAndStockAfter() {
        var d = SaleFormModel.addLine(draft("retail"), option(golden, layak), null)
        d = d.copy(items = d.items.map { it.copy(quantity = "50", fruitCount = "38", price = "28000") })
        d = SaleFormModel.addLine(d, option(inthanon, layak), null)
        d = d.copy(items = d.items.mapIndexed { i, l -> if (i == 1) l.copy(quantity = "20", fruitCount = "16", price = "26000") else l })
        val totals = SaleFormModel.totals(d, stock)
        assertEquals("Rp1.920.000", SaleFormModel.money(totals.total!!));assertEquals("70 kg · 54 buah · 2 varietas", totals.meta())
        assertEquals("Rp27.429", SaleFormModel.money(totals.average!!))
        val cards = SaleFormModel.cards(d, stock)
        assertEquals(listOf(golden, inthanon), cards.map { it.groupId })
        assertEquals(0, BigDecimal("340").compareTo(cards[0].availableKg));assertEquals(0, BigDecimal("290").compareTo(cards[0].afterKg))
        assertEquals("Diambil dari panen 17 Nov (32 kg) dan 20 Nov (18 kg), yang paling lama lebih dulu", cards[0].fifoText())
        assertEquals("Diambil dari panen 18 Nov (20 kg)", cards[1].fifoText())
        assertEquals("50 kg · 38 buah", cards[0].sum())
        assertEquals(listOf("Golden Cacat", "Inthanon Cacat"), SaleFormModel.more(d, stock).map { SaleFormModel.optionName(it) })
    }

    @Test fun partnerLinesGetGradesAndAddGradeTakesNextFree() {
        var d = SaleFormModel.addLine(draft("partner"), option(golden, layak), null)
        assertEquals("A", d.items.single().buyerGrade)
        d = SaleFormModel.addGrade(d, golden, layak);d = SaleFormModel.addGrade(d, golden, layak)
        assertEquals(listOf("A", "B", "C"), d.items.map { it.buyerGrade })
        assertFalse(SaleFormModel.cards(d, stock).single().canAddGrade)
        assertSame(d, SaleFormModel.addGrade(d, golden, layak))
        // Cacat fruit is not graded by the mitra.
        val defective = SaleFormModel.addLine(draft("partner"), option(golden, cacat), null)
        assertEquals("", defective.items.single().buyerGrade);assertFalse(SaleFormModel.cards(defective, stock).single().canAddGrade)
    }

    @Test fun switchingTypeKeepsOneLinePerFruitAndFillsConsumerPrice() {
        var d = SaleFormModel.addLine(draft("partner"), option(golden, layak), null)
        d = SaleFormModel.addGrade(d, golden, layak).let { it.copy(items = it.items.map { l -> l.copy(quantity = "5") }) }
        val retail = SaleFormModel.switchType(d, "retail", stock, prices)
        assertEquals(1, retail.items.size);assertEquals("", retail.items.single().buyerGrade);assertEquals("", retail.items.single().price)
        val consumer = SaleFormModel.switchType(retail, "consumer", stock, prices)
        assertEquals("34000", consumer.items.single().price)
        val back = SaleFormModel.switchType(consumer, "partner", stock, prices)
        assertEquals("A", back.items.single().buyerGrade)
        assertNull(SaleFormModel.fillConsumerPrices(consumer, stock, prices))
    }

    @Test fun leavingMitraNamesTheGradeLinesThatAreRemoved() {
        var d = SaleFormModel.addLine(draft("partner"), option(golden, layak), null)
        assertNull(SaleFormModel.switchLoss(d, "retail"))
        d = SaleFormModel.addGrade(SaleFormModel.addGrade(d, golden, layak), golden, layak).let { it.copy(items = it.items.map { l -> l.copy(quantity = "5") }) }
        assertEquals("Grade B dan C hanya untuk mitra. Baris grade B dan C dihapus beserta 10 kg.", SaleFormModel.switchLoss(d, "consumer"))
        assertNull(SaleFormModel.switchLoss(d, "partner"))
        val single = SaleFormModel.addGrade(SaleFormModel.addLine(draft("partner"), option(golden, layak), null), golden, layak)
        assertEquals("Grade B hanya untuk mitra. Baris grade B dihapus.", SaleFormModel.switchLoss(single, "retail"))
    }

    @Test fun consumerAddPrefillsAndHintsSayWhereThePriceComesFrom() {
        val d = SaleFormModel.addLine(draft("consumer"), option(golden, layak), SaleFormModel.consumerPrice(prices, option(golden, layak)))
        assertEquals("34000", d.items.single().price)
        assertEquals("Harga perorangan Golden Layak, diisi dari Kelola. Masih bisa diubah.", SaleFormModel.priceHint(d, option(golden, layak), prices, emptyList()))
        assertEquals("Grade dinilai mitra, harga ditawar.", SaleFormModel.priceHint(d.copy(buyerType = "partner"), option(golden, layak), prices, emptyList()))
        assertEquals("Harga ditawar. Belum ada penjualan sebelumnya ke pembeli ini.",
            SaleFormModel.priceHint(d.copy(buyerType = "retail", buyerId = "c1", customer = "Toko"), option(golden, layak), prices, emptyList()))
        val past = JSONObject().put("id", "s0").put("customer_id", "c1").put("paid_at", "2026-11-12T03:00:00Z").put("record_state", "active")
            .put("lines", JSONArray().put(JSONObject().put("variety_name", "Golden").put("price_per_kg", "28000.000000").put("quantity_kg", "60.000000")))
        assertEquals("Harga ditawar. Terakhir ke Toko Buah Segar: Rp28.000/kg untuk 60 kg, 12 Nov.",
            SaleFormModel.priceHint(d.copy(buyerType = "retail", buyerId = "c1", customer = "Toko Buah Segar"), option(golden, layak), prices, listOf(past)))
        // The sale being corrected is not its own last price.
        assertEquals("Harga ditawar. Belum ada penjualan sebelumnya ke pembeli ini.",
            SaleFormModel.priceHint(d.copy(id = "s0", buyerType = "retail", buyerId = "c1", customer = "Toko"), option(golden, layak), prices, listOf(past)))
    }

    @Test fun shortfallShowsAvailable() {
        val d = SaleFormModel.addLine(draft("retail"), option(inthanon, cacat), null).let { it.copy(items = it.items.map { l -> l.copy(quantity = "30", price = "1") }) }
        val card = SaleFormModel.cards(d, stock).single()
        assertTrue(card.short);assertEquals("Sisa hanya 25 kg", card.after())
    }

    @Test fun openSeasonPicksLatestOpenSeasonOfGreenhouse() {
        val seasons = listOf(JSONObject().put("id", "a").put("greenhouse_id", gh).put("status", "open").put("start_date", "2026-01-01"),
            JSONObject().put("id", "b").put("greenhouse_id", gh).put("status", "open").put("start_date", "2026-08-01"),
            JSONObject().put("id", "c").put("greenhouse_id", gh).put("status", "closed").put("start_date", "2026-10-01"),
            JSONObject().put("id", "d").put("greenhouse_id", "other").put("status", "open").put("start_date", "2026-11-01"))
        assertEquals("b", SaleFormModel.openSeason(seasons, gh));assertNull(SaleFormModel.openSeason(seasons, "none"))
    }

    @Test fun serverErrorsMapToLineIndexes() {
        val lines = listOf(SaleLine(id = "l0"), SaleLine(id = "l1"))
        val error = JSONObject().put("code", "validation_failed").put("field_errors", JSONObject().put("operation.payload.lines.1.price_per_kg", JSONArray().put("Harga tidak sah.")))
        assertEquals(mapOf("items.1.price" to "Harga tidak sah."), SaleErrors.fromServer(error, lines))
        val exceeded = JSONObject().put("code", "harvest_exceeded").put("reasons", JSONArray().put(JSONObject().put("line_id", "l0").put("available_kg", "25.000000")))
        assertEquals(mapOf("items.0.quantity" to "Sisa hanya 25 kg"), SaleErrors.fromServer(exceeded, lines))
        assertTrue(SaleErrors.fromServer(null, lines).isEmpty())
    }

    @Test fun creditOfOwnServerLines() {
        val body = JSONObject().put("lines", JSONArray().put(JSONObject().put("allocations", JSONArray().put(JSONObject().put("harvest_item_id", "g1").put("quantity_kg", "10.000000")))))
        val credit = SaleStock.creditOf(body)
        assertEquals(0, BigDecimal("10").compareTo(credit.getValue("g1")))
        val credited = SaleStock(listOf(harvest("h1", golden, "2026-11-17T08:00:00+07:00", item("g1", layak, "32"))),
            listOf(JSONObject().put("id", "g1").put("harvest_id", "h1").put("harvest_version", 1).put("available_weight_kg", "0").put("active", true)),
            listOf(JSONObject().put("id", golden).put("season_id", season).put("variety_id", "v1")), emptyList(), emptyList(), credit)
        assertEquals(0, BigDecimal("10").compareTo(credited.options(season).single().availableKg))
    }

    @Test fun paymentMethodRoundTripsAndIsSentOnlyWhenChosen() {
        val ready = SaleDraft(greenhouseId = gh, seasonId = season, date = "2026-11-25", time = "10:15", paid = true, buyerType = "consumer",
            items = listOf(SaleLine(groupId = golden, gradeId = layak, quantity = "3", price = "34000")))
        assertFalse(ready.payload().has("payment_method"))
        val transfer = ready.copy(paymentMethod = "transfer")
        assertEquals("transfer", transfer.payload().getString("payment_method"))
        assertEquals(transfer, SaleDraft.from(transfer.id, gh, transfer.localJson(), null))
        assertTrue(ready.copy(paymentMethod = "cek").validation().containsKey("payment_method"))
        assertEquals("Pilih buah yang dijual.", ready.copy(items = emptyList()).validation()["items"])
    }

    @Test fun consumerHintNamesKelolaOnlyWhileTheLineHoldsTheListPrice() {
        val d = SaleFormModel.addLine(draft("consumer"), option(golden, layak), "34000")
        val line = d.items.single()
        assertEquals("Harga perorangan Golden Layak, diisi dari Kelola. Masih bisa diubah.", SaleFormModel.priceHint(d, option(golden, layak), prices, emptyList(), line))
        assertEquals("Harga perorangan Golden Layak, diisi dari Kelola. Masih bisa diubah.", SaleFormModel.priceHint(d, option(golden, layak), prices, emptyList(), line.copy(price = "34000,00")))
        assertEquals("Harga perorangan bisa diubah.", SaleFormModel.priceHint(d, option(golden, layak), prices, emptyList(), line.copy(price = "30000")))
        assertEquals("Harga perorangan bisa diubah.", SaleFormModel.priceHint(d, option(golden, layak), prices, emptyList(), line.copy(price = "")))
    }

    @Test fun buyerGradeServerErrorMapsToItsLine() {
        val lines = listOf(SaleLine(id = "l0"), SaleLine(id = "l1"))
        val error = JSONObject().put("field_errors", JSONObject().put("operation.payload.lines.1.buyer_grade", JSONArray().put("Grade mitra harus A, B, atau C.")))
        assertEquals(mapOf("items.1.buyer_grade" to "Grade mitra harus A, B, atau C."), SaleErrors.fromServer(error, lines))
    }

    // Fase 4: a farm-season sale with lines from two greenhouses.
    private val gh2 = "10000000-0000-4000-8000-000000000002"
    private val season2 = "20000000-0000-4000-8000-000000000002"
    private val farm = "40000000-0000-4000-8000-000000000001"
    private val golden2 = "30000000-0000-4000-8000-000000000003"
    private val inthanon2 = "30000000-0000-4000-8000-000000000004"
    private fun farmStock(withGolden2: Boolean) = SaleStock(
        listOf(harvest("h1", golden, "2026-11-17T08:00:00+07:00", item("g1", layak, "9.5")),
            harvest("h9", if (withGolden2) golden2 else inthanon2, "2026-11-18T08:00:00+07:00", item("x1", layak, "4"))),
        emptyList(),
        listOf(JSONObject().put("id", golden).put("season_id", season).put("variety_id", "v1"),
            JSONObject().put("id", golden2).put("season_id", season2).put("variety_id", "v1"),
            JSONObject().put("id", inthanon2).put("season_id", season2).put("variety_id", "v2")),
        listOf(JSONObject().put("id", "v1").put("name", "Golden"), JSONObject().put("id", "v2").put("name", "Inthanon")),
        listOf(JSONObject().put("id", layak).put("name", "Layak"), JSONObject().put("id", cacat).put("name", "Cacat")))
    private val scope = SaleScope(farm, "Musim Akhir 2026", mapOf(gh to season, gh2 to season2), mapOf(gh to "GH1", gh2 to "GH2"))
    private fun farmDraft(vararg lines: SaleLine) = SaleDraft(greenhouseId = gh, farmSeasonId = farm, buyerType = "retail", items = lines.toList())

    @Test fun changingLineGreenhouseClearsUnavailableFruit() {
        val line = SaleLine(groupId = golden, gradeId = layak, quantity = "8", price = "25000", greenhouseId = gh)
        // GH2 has no Golden Layak: the fruit is cleared and must be picked again from GH2.
        val cleared = SaleFormModel.changeCardGreenhouse(farmDraft(line), golden, layak, gh2, farmStock(false), scope).items.single()
        assertEquals(gh2, cleared.greenhouseId); assertEquals("", cleared.groupId); assertEquals("", cleared.gradeId); assertEquals("8", cleared.quantity)
        // GH2 has Golden Layak with 4 kg: the line moves there and the 8 kg is flagged before Simpan.
        val moved = SaleFormModel.changeCardGreenhouse(farmDraft(line), golden, layak, gh2, farmStock(true), scope)
        assertEquals(golden2, moved.items.single().groupId); assertEquals(gh2, moved.items.single().greenhouseId)
        val card = SaleFormModel.cards(moved, farmStock(true), scope).single()
        assertTrue(card.short); assertEquals("Sisa GH2 hanya 4 kg", card.after())
        assertEquals(1, SaleFormModel.stockErrors(moved, farmStock(true), scope).size)
    }

    @Test fun movingCardOntoAnExistingCardOfThatGreenhouseIsRefused() {
        // GH2 already sells Golden Layak; moving the GH1 Golden Layak card there would merge two cards into one repeated pair.
        val d = farmDraft(SaleLine(groupId = golden, gradeId = layak, quantity = "8", price = "25000", greenhouseId = gh),
            SaleLine(groupId = golden2, gradeId = layak, quantity = "2", price = "25000", greenhouseId = gh2))
        assertEquals("GH2 sudah punya kartu Golden Layak. Tambah beratnya di kartu itu, atau hapus kartu ini.",
            SaleFormModel.moveConflict(d, golden, layak, gh2, farmStock(true), scope))
        assertEquals(d, SaleFormModel.changeCardGreenhouse(d, golden, layak, gh2, farmStock(true), scope))
        // Without such a card the move is allowed.
        val alone = farmDraft(SaleLine(groupId = golden, gradeId = layak, quantity = "8", price = "25000", greenhouseId = gh))
        assertNull(SaleFormModel.moveConflict(alone, golden, layak, gh2, farmStock(true), scope))
    }

    @Test fun totalsPerGreenhouse() {
        val d = farmDraft(SaleLine(groupId = golden, gradeId = layak, quantity = "8", price = "25000", greenhouseId = gh),
            SaleLine(groupId = golden2, gradeId = layak, quantity = "10", price = "25000", greenhouseId = gh2),
            SaleLine(groupId = inthanon2, gradeId = layak, quantity = "2", price = "12000", greenhouseId = gh2))
        assertEquals(listOf("GH1" to "8 kg · Rp200.000", "GH2" to "12 kg · Rp274.000"), SaleFormModel.greenhouseTotals(d, scope))
    }

    @Test fun farmOptionsNameTheirGreenhouseAndPreferTheSheetGreenhouse() {
        val more = SaleFormModel.more(farmDraft().copy(greenhouseId = gh2), farmStock(true), scope)
        assertEquals(listOf(gh2, gh), more.map { it.greenhouseId })
        assertEquals("GH2 · Golden Layak", SaleFormModel.optionName(more.first(), scope))
        val added = SaleFormModel.addLine(farmDraft(), more.first(), null)
        assertEquals(gh2, added.items.single().greenhouseId)
        assertEquals("Sesudah dijual sisa GH1 9,5 kg", SaleFormModel.cards(SaleFormModel.addLine(farmDraft(), more.last(), null), farmStock(true), scope).single().after())
    }

    @Test fun scopeListsOpenMembersOfTheFarmSeason() {
        val seasons = listOf(JSONObject().put("id", season).put("greenhouse_id", gh).put("status", "open").put("farm_season_id", farm).put("farm_season_name", "Musim Akhir 2026"),
            JSONObject().put("id", season2).put("greenhouse_id", gh2).put("status", "closed").put("farm_season_id", farm).put("farm_season_name", "Musim Akhir 2026"),
            JSONObject().put("id", "other").put("greenhouse_id", gh2).put("status", "open").put("farm_season_id", "x").put("farm_season_name", "Lain"))
        val greenhouses = listOf(JSONObject().put("id", gh).put("name", "GH1").put("active", true), JSONObject().put("id", gh2).put("name", "GH2").put("active", true))
        val built = SaleScope.of(farm, seasons, greenhouses)
        assertEquals(mapOf(gh to season), built.members); assertEquals("Musim Akhir 2026", built.name)
        assertEquals(listOf("Lain", "Musim Akhir 2026"), SaleScope.running(seasons).map { it.second }.sorted())
    }
}
