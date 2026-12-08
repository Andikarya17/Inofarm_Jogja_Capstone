package com.inofarm.jogja

import com.inofarm.jogja.core.design.FarmFormat
import com.inofarm.jogja.feature.farmseason.ArchiveLine
import com.inofarm.jogja.feature.farmseason.ArchiveView
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FarmSeasonArchiveViewTest {
    private fun archive(spending: JSONObject?): JSONObject {
        val harvest = JSONObject().put("totals", JSONObject().put("saleable_kg", "10.000000").put("defective_kg", "1.000000").put("unknown_kg", "0.000000"))
            .put("greenhouses", JSONArray())
        val finance = JSONObject()
            .put("sales", JSONObject().put("amount", "200000.00").put("kg", "10.000000").put("count", 1))
            .put("by_greenhouse", JSONArray().put(JSONObject().put("name", "GH1").put("amount", "200000.00")))
            .put("cost_sheet", JSONObject().put("per_greenhouse", JSONObject().put("fc", "300000.00").put("vc", "400000.00").put("tc", "700000.00"))
                .put("farm", JSONObject().put("fc", "300000.00").put("vc", "400000.00").put("tc", "700000.00")))
        val snapshot = JSONObject().put("farm_season", JSONObject().put("name", "Musim 1").put("closed_at", "2026-04-01T03:00:00.000000Z"))
            .put("harvest", harvest).put("finance", finance).put("greenhouses", JSONArray()).put("activities", JSONArray())
            .put("warnings", JSONObject()).put("close_notes", JSONObject.NULL)
        spending?.let { snapshot.put("spending", it) }
        return JSONObject().put("id", "a1").put("closed_version", 2).put("copy_number", 1).put("snapshot", snapshot)
    }

    private val spending = JSONObject()
        .put("lines", JSONArray().put(JSONObject().put("name", "Lainnya").put("cost_class", "FC").put("amount", "50000.00"))
            .put(JSONObject().put("name", "Nutrisi AB Mix").put("cost_class", "VC").put("amount", "450000.00")))
        .put("greenhouses", JSONArray())
        .put("totals", JSONObject().put("spend", "500000.00").put("depreciation", "200000.00").put("assets_bought", "2000000.00"))

    @Test fun spendingCardListsLinesDepreciationAssetsAndTotal() {
        val card = ArchiveView.from(archive(spending)).spending!!

        // The rows above the line add up to Total belanja; depreciation and assets bought sit below it, outside the sum.
        assertEquals(listOf(
            ArchiveLine("Lainnya · FC", FarmFormat.money("50000.00")),
            ArchiveLine("Nutrisi AB Mix · VC", FarmFormat.money("450000.00")),
        ), card.lines)
        assertEquals(ArchiveLine("Total belanja", FarmFormat.money("500000.00")), card.total)
        assertEquals(listOf(
            ArchiveLine("Penyusutan", FarmFormat.money("200000.00")),
            ArchiveLine("Aset dibeli", FarmFormat.money("2000000.00")),
        ), card.besides)
    }

    @Test fun copyWithoutSpendingHasNoCardAndKeepsCopyNumber() {
        val view = ArchiveView.from(archive(null))

        assertNull(view.spending)
        assertEquals(1, view.copyNumber)
    }
}
