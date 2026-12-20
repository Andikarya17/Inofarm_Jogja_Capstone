package com.inofarm.jogja.feature.admin

import com.inofarm.jogja.core.network.FinanceApiFailure
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeleteOutcomeTest {
    private fun failure(status: Int, body: String) = FinanceApiFailure(status, JSONObject(body))

    @Test fun inUseConflictListsReasonsInPlainWords() {
        val outcome = DeleteOutcome.from(failure(409, """{"code":"in_use","message":"Data ini sudah dipakai catatan lain. Nonaktifkan saja.",
            "reasons":[{"kind":"activity_materials","count":4},{"kind":"last_member_of_farm_season","count":1}]}"""))

        assertTrue(outcome is DeleteOutcome.InUse)
        val reasons = (outcome as DeleteOutcome.InUse).reasons
        assertEquals(listOf(InUseReason("activity_materials", 4), InUseReason("last_member_of_farm_season", 1)), reasons)
        assertEquals("4 catatan semprot/nutrisi", reasons[0].label())
        assertEquals("satu-satunya anggota musim", reasons[1].label())
    }

    @Test fun everyServerKindHasAnIndonesianLabel() {
        assertEquals("2 kelompok tanam", InUseReason("planting_groups", 2).label())
        assertEquals("3 penjualan", InUseReason("sales", 3).label())
        assertEquals("3 penjualan", InUseReason("sale_lines", 3).label())
        assertEquals("1 kegiatan", InUseReason("activities", 1).label())
        assertEquals("anggota musim yang sudah ditutup", InUseReason("member_of_closed_farm_season", 1).label())
        assertEquals("salinan beku", InUseReason("farm_season_archives", 1).label())
        assertEquals("Biaya Tetap (Fix Cost) terisi", InUseReason("season_cost_lines", 7).label())
        assertEquals("periode berjalan", InUseReason("running_group", 1).label())
        assertEquals("musim sudah ditutup", InUseReason("closed_farm_season", 1).label())
        assertEquals("5 riwayat perubahan", InUseReason("audit_logs", 5).label())
        // A kind this app does not know yet still reads as something, never as an empty line.
        assertEquals("2 catatan lain", InUseReason("new_table", 2).label())
    }

    @Test fun otherFailuresKeepTheServerMessage() {
        val versionConflict = DeleteOutcome.from(failure(409, """{"code":"version_conflict","message":"Data telah berubah.","reasons":["Data telah berubah."]}"""))
        assertEquals(DeleteOutcome.Failed("Data ini baru diubah di HP lain. Muat ulang lalu coba lagi."), versionConflict)
        val inactiveFirst = DeleteOutcome.from(failure(422, """{"code":"validation_failed","message":"Nonaktifkan greenhouse dulu sebelum menghapus.","reasons":[]}"""))
        assertEquals(DeleteOutcome.Failed("Nonaktifkan greenhouse dulu sebelum menghapus."), inactiveFirst)
        assertEquals(DeleteOutcome.Failed("Butuh koneksi internet untuk menghapus."), DeleteOutcome.from(java.io.IOException("timeout")))
    }

    @Test fun refusalAdviceFollowsTheReason() {
        assertEquals("Hapus musimnya dulu, atau tambahkan greenhouse lain ke musim itu.",
            DeleteOutcome.InUse(listOf(InUseReason("last_member_of_farm_season", 1))).advice())
        assertEquals("Musim yang sudah ditutup harus tetap utuh, jadi anggotanya tidak bisa dihapus.",
            DeleteOutcome.InUse(listOf(InUseReason("member_of_closed_farm_season", 1))).advice())
        assertEquals("Riwayatnya tetap perlu data ini.", DeleteOutcome.InUse(listOf(InUseReason("activity_materials", 4))).advice())
        assertEquals("Kosongkan dulu tanam saat ini di halaman greenhouse, lalu hapus lagi.",
            DeleteOutcome.InUse(listOf(InUseReason("running_group", 1))).advice())
    }

    @Test fun alreadyGoneCountsAsDeleted() {
        // Deleted from another phone in the meantime: what the manager asked for is already true.
        assertEquals(DeleteOutcome.Deleted, DeleteOutcome.from(failure(404, """{"code":"not_found","message":"Data tidak ditemukan.","reasons":[]}""")))
    }
}
