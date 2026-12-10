package com.inofarm.jogja

import com.inofarm.jogja.feature.FinanceDestination
import com.inofarm.jogja.feature.ManagerDestinations
import com.inofarm.jogja.feature.ManagerScreenIds
import com.inofarm.jogja.feature.RecordChoice
import com.inofarm.jogja.feature.WorkerDestinations
import com.inofarm.jogja.feature.WorkerRecordChoices
import com.inofarm.jogja.feature.WorkerScreenIds
import com.inofarm.jogja.feature.farmseason.BerandaPlace
import com.inofarm.jogja.feature.farmseason.FarmSeasonNav
import com.inofarm.jogja.feature.navIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ManagerNavigationTest {
    @Test fun managerHasFourLabelledTabsWithoutAnAntreanTab() {
        assertEquals(listOf("Beranda", "Riwayat", "Keuangan", "Kelola"), ManagerDestinations.map { it.label })
        assertTrue("Antrean" !in ManagerDestinations.map { it.label })
    }

    @Test fun workerHasBerandaAndRiwayatOnly() {
        assertEquals(listOf("Beranda", "Riwayat"), WorkerDestinations.map { it.label })
        assertEquals(WorkerDestinations.size, WorkerScreenIds.size)
    }

    @Test fun everyBarPositionMapsToItsScreenAndBack() {
        ManagerScreenIds.forEachIndexed { index, screen -> assertEquals(index, navIndex(screen)) }
        WorkerScreenIds.forEachIndexed { index, screen -> assertEquals(index, navIndex(screen)) }
    }

    @Test fun screensOpenedFromTheHomeCardsKeepTheirParentTabSelected() {
        assertEquals(0, navIndex(1))
        assertEquals(1, navIndex(2))
        assertEquals(1, navIndex(3))
    }

    @Test fun recordButtonOffersFiveEntriesAndSaleAndExpenseAreAmongThem() {
        assertEquals(listOf("Kegiatan", "Pengukuran", "Panen", "Biaya", "Penjualan"), RecordChoice.entries.map { it.label })
    }

    @Test fun workerRecordButtonOffersNoMoneyEntries() {
        // One "Kegiatan" form holds readings too (17 Nov 2026), so Pengukuran is no longer its own tile.
        assertEquals(listOf("Kegiatan", "Panen"), WorkerRecordChoices.map { it.label })
        assertEquals(listOf("Kegiatan", "Panen", "Biaya", "Penjualan"), com.inofarm.jogja.feature.ManagerRecordChoices.map { it.label })
    }

    @Test fun farmSeasonPageOpensFromBerandaAndBackReturnsToTheTab() {
        val home = FarmSeasonNav()
        assertNull(home.destination)
        val page = home.openSeason("s1")
        assertEquals(FinanceDestination.Page("farm-season"), page.destination)
        assertEquals(FinanceDestination.Page("farm-season"), page.pageDestination)
        assertTrue(page.pageOpen)
        // Back leaves the page, and the shell is on the Beranda tab again.
        val back = page.back()
        assertNull(back.destination)
        assertEquals(FinanceDestination.Tab(0), back.destination ?: FinanceDestination.Tab(0))
    }

    @Test fun frozenCopyOpensOverTheSeasonPageAndBackReturnsToIt() {
        val page = FarmSeasonNav().openSeason("s1")
        val archive = page.openArchive("a1")
        assertEquals(FinanceDestination.Page("farm-season-archive"), archive.destination)
        assertEquals(page, archive.back())
    }

    @Test fun closedSeasonPageOpensFromItsCopyAndBackReturnsToTheCopy() {
        // QA 10 Dec 2026 (P0-1): Laporan musim → salinan → Buka halaman musim → Kembali shows the copy, then the list.
        val copy = FarmSeasonNav().openReports().openArchive("a1")
        val page = copy.openSeasonFromArchive("s1")
        assertEquals(FinanceDestination.Page("farm-season"), page.destination)
        assertEquals("a1", page.fromArchive)
        // A copy opened from this page (Salinan ke-2 after closing again) goes back to the page, then to the first copy.
        val second = page.openArchive("a2")
        assertEquals(page, second.back())
        assertEquals(copy, page.back())
        assertEquals(FarmSeasonNav().openReports(), copy.back())
        val scope = androidx.compose.runtime.saveable.SaverScope { true }
        val saved = with(FarmSeasonNav.Saver) { scope.save(page) }!!
        assertEquals(page, FarmSeasonNav.Saver.restore(saved))
    }

    @Test fun buatMusimOpensTheFormAndBackClosesOnlyTheForm() {
        val create = FarmSeasonNav().startCreate()
        assertEquals(FinanceDestination.Form("farm-season"), create.destination)
        // The form is a full-screen dialog over the shell: the page underneath keeps its own place.
        assertNull(create.pageDestination)
        assertEquals(FarmSeasonNav(), create.back())
        val fromWizard = FarmSeasonNav().startCreate("gh5")
        assertEquals("gh5", fromWizard.createFor)
        val overPage = FarmSeasonNav().openSeason("s1").startCreate()
        assertEquals(FarmSeasonNav().openSeason("s1"), overPage.back())
    }

    @Test fun savedSeasonOpensItsPage() {
        val saved = FarmSeasonNav().startCreate("gh5").saved("s9")
        assertEquals(FarmSeasonNav().openSeason("s9"), saved)
        assertFalse(saved.create)
    }

    @Test fun greenhouseOpenedFromTheSeasonPageReturnsToIt() {
        val page = FarmSeasonNav().openSeason("s1")
        val greenhouse = page.openGreenhouse()
        assertFalse(greenhouse.pageOpen)
        assertEquals("s1", greenhouse.from)
        assertEquals(page, greenhouse.backFromGreenhouse())
        // A greenhouse opened from the Beranda has no season to return to.
        assertEquals(FarmSeasonNav(), FarmSeasonNav().openGreenhouse().backFromGreenhouse())
    }

    @Test fun backFromAGreenhouseOpenedOnBerandaReturnsToBerandaNotOutOfTheApp() {
        // Review 2 Dec 2026: Back on a manager greenhouse page used to close the app.
        assertEquals(BerandaPlace(null, FarmSeasonNav()), BerandaPlace("gh1", FarmSeasonNav()).back())
        assertNull(BerandaPlace(null, FarmSeasonNav()).back())
    }

    @Test fun backWalksSeasonScreensBeforeLeavingTheBeranda() {
        val page = FarmSeasonNav().openSeason("s1")
        assertEquals(BerandaPlace(null, page), BerandaPlace(null, page.openArchive("a1")).back())
        assertEquals(BerandaPlace(null, FarmSeasonNav()), BerandaPlace(null, page).back())
        assertEquals(BerandaPlace(null, page), BerandaPlace("gh1", page.openGreenhouse()).back())
    }

    @Test fun greenhouseOpenedFromElsewhereForgetsAnOldSeasonPage() {
        val stale = FarmSeasonNav().openSeason("s1").openGreenhouse()
        assertEquals(FarmSeasonNav(), stale.openedElsewhere())
        assertEquals(BerandaPlace(null, FarmSeasonNav()), BerandaPlace("gh2", stale.openedElsewhere()).back())
    }

    @Test fun harvestSummaryOpensOverTheSeasonPageAndBackReturnsToIt() {
        val page = FarmSeasonNav().openSeason("s1")
        val summary = page.openHarvest("s1")
        assertEquals(FinanceDestination.Page("farm-harvest-summary"), summary.pageDestination)
        assertEquals(page, summary.back())
        assertEquals(FinanceDestination.Page("farm-season"), summary.back().pageDestination)
    }
}
