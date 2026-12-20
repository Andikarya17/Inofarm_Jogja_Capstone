package com.inofarm.jogja.feature.admin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeleteCopyTest {
    @Test fun deactivationMoneyNoteNamesTheRunningSeason() {
        assertEquals("Biaya Tetap (Fix Cost) dan penjualan GH3 tidak lagi dihitung di Keuangan Musim 1. Musim yang sudah selesai tetap menghitungnya.",
            deactivationMoneyNote("GH3", "Musim 1"))
        // A greenhouse outside any running season has nothing to warn about.
        assertNull(deactivationMoneyNote("GH5", null))
    }

    @Test fun greenhouseDeleteNamesWhatGoesWithIt() {
        assertEquals("Kelompok tanam, keanggotaan di Musim 1 dan 10 bahan bawaannya ikut terhapus.", greenhouseDeleteConsequence(listOf("Musim 1"), 10))
        assertEquals("Kelompok tanam, keanggotaan di Musim 1 dan Musim 2 dan 3 bahan bawaannya ikut terhapus.", greenhouseDeleteConsequence(listOf("Musim 1", "Musim 2"), 3))
        assertEquals("Kelompok tanam dan 10 bahan bawaannya ikut terhapus.", greenhouseDeleteConsequence(emptyList(), 10))
    }

    @Test fun bulkSummaryCountsDeletedAndSkippedWithReasons() {
        val results = listOf("Salah ketik" to DeleteOutcome.Deleted, "Dithane" to DeleteOutcome.InUse(listOf(InUseReason("activity_materials", 4))),
            "Daconil" to DeleteOutcome.Deleted, "Bion M" to DeleteOutcome.InUse(listOf(InUseReason("activity_materials", 1))))
        assertEquals("2 dihapus, 2 dilewati: Dithane dipakai di 4 catatan semprot/nutrisi, Bion M dipakai di 1 catatan semprot/nutrisi.", bulkDeleteSummary(results))
        assertEquals("1 dihapus.", bulkDeleteSummary(listOf("Salah ketik" to DeleteOutcome.Deleted)))
        assertEquals("0 dihapus, 1 gagal: Butuh koneksi internet untuk menghapus.",
            bulkDeleteSummary(listOf("Salah ketik" to DeleteOutcome.Failed("Butuh koneksi internet untuk menghapus."))))
    }
}
