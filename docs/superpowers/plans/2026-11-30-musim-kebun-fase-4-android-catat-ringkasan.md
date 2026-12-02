# Musim kebun Fase 4: Android — Catat per musim, penjualan A+, Keuangan dan Ringkasan per musim — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Semua Catat pengelola dimulai dengan memilih musim, lalu greenhouse. Satu penjualan bisa berisi baris dari beberapa GH. Keuangan, Excel, Ringkasan panen dan Riwayat bisa dilihat per musim kebun.

**Architecture:** Pemilih musim ditambahkan di sheet Catat pengelola (`ManagerSheets.RecordSheet`). Form kegiatan, pengukuran dan panen tetap menerima GH; musimnya adalah keanggotaan GH itu di musim yang dipilih (`RecordingTarget` sudah membaca `seasons` open). Penjualan berpindah dari `greenhouseId + seasonId` ke `farmSeasonId`, dan setiap `SaleLine` membawa `greenhouseId`. Keuangan memakai `reports/season-overview?farm_season_id=` dan `season-cost-sheets?farm_season_id=`. Ringkasan panen adalah layar baru yang membaca `farm-seasons/{id}/harvest-summary`.

**Tech Stack:** Kotlin, Compose Material3, komponen Canopy, JUnit, Compose UI test dengan fixture `object : FinanceApi`, emulator `Inofarm_Botanical_API30`, backend nyata `inofarm_test`.

**Spec:** [docs/superpowers/specs/2026-11-30-musim-kebun-design.md](../specs/2026-11-30-musim-kebun-design.md)
**Mockup:** salinan lokal [docs/design/musim-kebun-mockup/](../../design/musim-kebun-mockup/README.md) (buka `index.html` di browser). Layar fase ini: 5 Sheet Catat, 6 Catat panen, 7 Catat penjualan, 8 Keuangan, 9 Ringkasan panen, 10 Riwayat, 16 Biaya standar, 17 Daftar penjualan, 18 Unduh Excel. Kanvas aslinya (privat): [Inofarm alur musim kebun](https://claude.ai/artifact/J9hwveuhPaxc6DYnXJDbzD).
**Aturan mockup:** bagian layar yang tidak diberi keterangan "Berubah" atau "Baru" harus tetap sama dengan aplikasi sekarang, dan layar yang tidak ada di mockup tidak diubah. Kalimat abu-abu kecil "Berubah …"/"Baru …"/"… tidak berubah" adalah catatan mockup, bukan teks aplikasi.

**Prasyarat:** Fase 1–3 sudah di-merge. Dipakai dari Fase 3: `FarmSeason`, `FarmSeasonRepository.list/show`, `FARM_SCOPE_GREENHOUSE` (`__farm__`), `FarmSeasonPage` (callback `onOpenHarvestSummary`, `onOpenFinance`). Dari Fase 2: bentuk respons `season-overview?farm_season_id=`, `harvest-summary`, `season-export?farm_season_id=`, payload penjualan `farm_season_id`.

## Global Constraints

- Semua Global Constraints Fase 3 berlaku: bahasa Indonesia tanpa em dash, Canopy, `impeccable` + `antislop` (bukan `ponytail`), Simpan menunggu server untuk pengelola, emulator `Inofarm_Botanical_API30`, JDK `C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot`, schema SQLite 11.
- Pekerja tidak berubah: Catat pekerja tetap memilih GH saja.
- Bawaan pemilih musim: musim berjalan yang terakhir dipakai pengelola di sesi itu; bila belum ada, musim berjalan dengan `start_date` terbaru. Musim tertutup tidak muncul di sheet Catat.
- Penjualan lama (punya `season_id`, tanpa `farm_season_id` di draf) tetap dikoreksi dengan payload lama dan GH-nya dikunci.
- Tidak menampilkan laba, R/C, B/C, BEP atau TR.
- Satuan uang tampil "Rp 1.234.567" lewat `FarmFormat`; kg dua desimal dengan koma.

## Review Focus

1. **Dua musim berjalan, pengelola memilih musim kedua lalu GH yang hanya ada di musim pertama.** Tidak mungkin: pilihan GH hanya berisi anggota musim terpilih, dan GH yang dipilih sebelumnya dikosongkan saat musim diganti. Tes di Task 1.
2. **Baris penjualan GH diganti sesudah varietas dan kualitas dipilih.** Varietas dan stok ikut berganti ke GH baru, dan kg yang melebihi stok GH baru langsung ditandai sebelum Simpan. Tes di Task 3.
3. **Koreksi penjualan lama yang dibuat sebelum musim kebun.** Form membuka dengan GH terkunci dan mengirim payload `season_id` lama, bukan `farm_season_id`. Tes di Task 3.
4. **Keuangan dibuka offline.** Ringkasan musim terakhir dari cache memori tampil dengan keterangan, dan chip musim lain menampilkan pesan butuh koneksi, bukan angka nol. Tes di Task 4.
5. **Riwayat disaring per musim** mencakup catatan tingkat GH (pengukuran dan nutrisi tanpa kelompok) maupun catatan per kelompok (semprot, panen) dari musim itu. Tes di Task 6.

---

## File Structure

| Berkas | Tanggung jawab |
|---|---|
| `.../feature/ManagerSheets.kt` | Pemilih musim lalu GH di sheet Catat pengelola |
| `.../feature/farmseason/RecordSeasonPick.kt` (baru) | Logika bawaan musim dan GH yang boleh dipilih |
| `.../feature/FormCanopy.kt` (strip konteks) | Menampilkan "Musim · GH" |
| `.../feature/sales/SaleDraft.kt`, `SaleStock.kt`, `SaleFormModel.kt`, `SaleEntryScreen.kt`, `SaleEntryViewModel.kt`, `SaleRepository.kt` | Penjualan A+ |
| `.../feature/financehome/FinanceHomeRepository.kt`, `SeasonOverviewModel.kt`, `FinanceOverviewScreen.kt`, `SeasonSalesScreen.kt`, `StandardCostScreen.kt`, `SeasonExportSheet.kt`; `.../core/network/FinanceApi.kt`, `SeasonExportTransport.kt` | Keuangan per musim kebun |
| `.../feature/financehome/SeasonSequence.kt` | Dihapus bila tidak ada pemakai tersisa |
| `.../feature/farmseason/FarmHarvestSummary.kt`, `FarmHarvestSummaryScreen.kt` (baru) | Ringkasan panen per musim |
| `.../core/database/LocalFinanceStore.kt` (`LocalHistoryFilter`, `records`), `.../feature/history/HistoryScreen.kt`, `HistoryViewModel.kt` | Filter Riwayat per musim |
| Tes JVM: `RecordSeasonPickTest.kt`, `SaleDraftTest.kt`, `SaleStockTest.kt`, `SaleFormModelTest.kt`, `FarmHarvestSummaryTest.kt` (baru), `SeasonOverviewModel` di tes yang ada | |
| Tes UI: `FarmSeasonUiTest.kt`, `FinanceOverviewUiTest.kt`, `FinanceEntryUiTest.kt` (8 tes penjualan) | |

Perintah JVM dan UI sama dengan Fase 3.

---

### Task 1: Pilih musim lalu greenhouse di sheet Catat pengelola

**Files:**
- Create: `.../feature/farmseason/RecordSeasonPick.kt`
- Modify: `.../feature/ManagerSheets.kt:47-120` (`WorkerRecordTarget`, `RecordSheet`), `.../feature/FinanceRoot.kt:859-868`
- Modify: strip konteks form di `.../feature/FormCanopy.kt`
- Test: `android/app/src/test/java/com/inofarm/jogja/RecordSeasonPickTest.kt`, `FarmSeasonUiTest.kt`

**Interfaces:**
- Consumes: `FarmSeason` (Fase 3), `CultivationUiState.recordingTarget`.
- Produces:
  - `object RecordSeasonPick { fun default(running: List<FarmSeason>, lastUsed: String?): FarmSeason?; fun greenhouses(season: FarmSeason?, all: List<JSONObject>): List<JSONObject>; fun keepGreenhouse(season: FarmSeason?, greenhouseId: String?): String? }`. `greenhouses` = GH aktif yang anggota open musim itu, urut nama. `keepGreenhouse` mengembalikan null bila GH bukan anggota.
  - `WorkerRecordTarget` mendapat parameter opsional `seasons: List<FarmSeason>?` dan `onSeason: (String) -> Unit`. Bila tidak null (pengelola), sheet menampilkan chip "Musim" di atas chip greenhouse (mockup CatatSheet); tanpa musim berjalan, sheet menampilkan "Belum ada musim berjalan" dan tombol "Buat musim". Sisa sheet tidak berubah: judul "Catat" + tombol tutup, kelompok "Budidaya" (Kegiatan "Ukur, nutrisi, semprot"; Panen) dan "Uang" (Penjualan; Biaya hanya saat ikon mata Keuangan terbuka).
  - `startRecord(choice, ghId)` menerima juga `farmSeasonId: String?` dan meneruskannya ke form penjualan (Task 3). Form kegiatan, pengukuran dan panen menerima GH seperti sekarang.
  - Strip konteks form pengelola menampilkan `"<nama musim> · <GH>"` (dari `seasons.farm_season_name`).
  - `lastUsed` disimpan di memori per `session.scope.key` (tidak perlu persisten).

- [ ] **Step 1: Tulis tes yang gagal**

```kotlin
@Test fun defaultsToLastUsedRunningSeason()
@Test fun defaultsToNewestRunningSeasonWithoutHistory()
@Test fun greenhousesOnlyFromChosenSeason()     // musim A: GH1–GH3, musim B: GH4 -> greenhouses(B) == [GH4]
@Test fun switchingSeasonDropsForeignGreenhouse() // keepGreenhouse(B, GH1) == null
```
UI: `@Test fun recordSheetAsksSeasonThenGreenhouse()` — chip musim B dipilih, chip GH1 tidak ada, GH4 ada.

- [ ] **Step 2–4:** gagal → implementasi → lulus (`RecordSeasonPickTest`, `FarmSeasonUiTest`, `FinanceEntryUiTest` bagian sheet Catat).
- [ ] **Step 5: Commit**

```bash
git add android/app/src/main/java/com/inofarm/jogja/feature/farmseason/RecordSeasonPick.kt android/app/src/main/java/com/inofarm/jogja/feature/ManagerSheets.kt android/app/src/main/java/com/inofarm/jogja/feature/FinanceRoot.kt android/app/src/main/java/com/inofarm/jogja/feature/FormCanopy.kt android/app/src/test/java/com/inofarm/jogja/RecordSeasonPickTest.kt android/app/src/androidTest/java/com/inofarm/jogja/FarmSeasonUiTest.kt
git commit -m "feat(android-musim): Catat pengelola memilih musim lalu greenhouse"
```

---

### Task 2: Draf dan stok penjualan per musim kebun

**Files:**
- Modify: `.../feature/sales/SaleDraft.kt`, `SaleStock.kt`
- Test: `android/app/src/test/java/com/inofarm/jogja/SaleDraftTest.kt`, `SaleStockTest.kt`

**Interfaces:**
- Produces:
  - `SaleLine` menambah `val greenhouseId: String = ""`.
  - `SaleDraft` menambah `val farmSeasonId: String = ""`; `greenhouseId` dan `seasonId` tetap ada untuk penjualan lama. Aturan: draf baru memakai `farmSeasonId` (wajib, galat `"season"` = "Pilih musim penjualan."), setiap baris wajib `greenhouseId` (galat `"items.$i.greenhouse"` = "Pilih greenhouse."). Kunci "baris berulang" menjadi `(greenhouseId, groupId, gradeId, buyerGrade bila mitra)`.
  - Payload baru: `farm_season_id` + `lines[]` (bentuk baris tidak berubah; server mengisi GH dari kelompok). Payload lama (draf dengan `seasonId` dan `baseVersion` dari penjualan sebelum musim kebun): tidak berubah.
  - `SaleDraft.isLegacy(): Boolean` = `farmSeasonId.isBlank() && seasonId.isNotBlank()`.
  - `SaleDraft.recordGreenhouse(): String` = GH tunggal bila semua baris satu GH, selain itu `FARM_SCOPE_GREENHOUSE`. Dipakai sebagai `greenhouse_id` record lokal.
  - **Catatan dari review Fase 3 (2 Desember 2026):** jalur record yang sekarang dijaga dengan `greenhouseId in visibleGreenhouses()` akan menolak record tingkat kebun (`FARM_SCOPE_GREENHOUSE`). Tambahkan helper store `canAccess(scope, gh) = gh in visibleGreenhouses(scope) || (gh == FARM_SCOPE_GREENHOUSE && role pengelola)` dan pakai di semua jalur itu: `LocalFinanceStore` simpan draf, antrean dan pembatalan (sekitar baris 488, 516, 521, 573, 605, 622, 628), `blobsFor` (sekitar 283), kirim ulang lampiran (sekitar 344), `HistoryRepository` baris 55, `AttachmentRepository` baris 29 dan `RecoveryRepository` baris 36. Tambahkan tes yang menyimpan, mengantrekan dan mengirim draf penjualan tingkat kebun.
  - `SaleStock.options(seasonId: String)` tetap; tambah `fun optionsFor(memberSeasonIds: Map<String, String>, greenhouseId: String): List<StockOption>` (peta GH → id keanggotaan open) dan `fun fifoPreview(lines: List<SaleLine>, memberSeasonIds: Map<String, String>): List<StockAfter>` yang menghitung per GH baris.
  - `fun perGreenhouse(lines: List<SaleLine>): List<Pair<String, SaleAmounts>>` untuk total per GH (Rp dan kg), memakai `SaleAmounts` yang ada.

- [ ] **Step 1: Tulis tes yang gagal**

```kotlin
@Test fun newSaleNeedsFarmSeasonAndLineGreenhouse()
@Test fun sameFruitInTwoGreenhousesIsNotARepeat()  // GH1 Golden Layak dan GH2 Golden Layak -> tidak ada galat "items"
@Test fun payloadUsesFarmSeason()                  // payload().getString("farm_season_id") == id; has("season_id") == false
@Test fun legacyCorrectionKeepsSeasonPayload()      // draf lama -> payload season_id, tanpa farm_season_id
@Test fun recordGreenhouseIsFarmForTwoGreenhouses()
@Test fun stockPreviewIsPerGreenhouse()             // SaleStockTest: GH2 14,2 kg, baris GH2 20 kg -> shortfall 5,8 kg hanya pada baris itu
```

- [ ] **Step 2–4:** gagal → implementasi → lulus (`SaleDraftTest`, `SaleStockTest`, `SaleAmountsTest`).
- [ ] **Step 5: Commit**

```bash
git add android/app/src/main/java/com/inofarm/jogja/feature/sales/SaleDraft.kt android/app/src/main/java/com/inofarm/jogja/feature/sales/SaleStock.kt android/app/src/test/java/com/inofarm/jogja
git commit -m "feat(android-musim): draf penjualan per musim kebun dengan baris per greenhouse"
```

---

### Task 3: Form penjualan A+

**Files:**
- Modify: `.../feature/sales/SaleFormModel.kt`, `SaleEntryScreen.kt`, `SaleEntryViewModel.kt`, `SaleRepository.kt`
- Test: `android/app/src/test/java/com/inofarm/jogja/SaleFormModelTest.kt`; `android/app/src/androidTest/java/com/inofarm/jogja/FinanceEntryUiTest.kt` (8 tes penjualan yang ada) dan `FarmSeasonUiTest.kt`

**Interfaces:**
- Consumes: Task 2, `RecordSeasonPick` (Task 1).
- Produces (tampilan mengikuti artboard CatatPenjualan):
  - Strip konteks form (`FarmContextStrip`) berisi nama musim dan "Musim dipilih di sheet Catat · GH1, GH2, GH3", dengan aksi "Ganti musim" (menggantikan "Ganti GH" dan pemilih greenhouse di form). Saat koreksi: "Musim penjualan ini tetap", tanpa aksi.
  - Bagian "Pembeli" dan "Pembayaran" (tanggal lunas, jam WIB, cara bayar, centang lunas, keterangan) tidak berubah.
  - Bagian "Buah yang dijual" tetap memakai kartu buah yang ada (varietas + chip kualitas, "Sisa", Bobot, Buah opsional, Harga per kg, kotak subtotal dan "Sesudah dijual sisa …"). Yang baru: chip GH di judul kartu ("GH1 · Golden · Layak"), sisa stok per GH ("Sisa GH1 9,5 kg"), dan daftar "Tambah buah lain" yang menyebut GH ("GH2 · Inthanon Layak · sisa 11,9 kg"; hanya anggota open musim itu yang punya stok). Kartu pertama yang ditawarkan memakai GH yang dipilih di sheet Catat.
  - Kartu ringkas "Dari GHn · kg · Rp" per GH di atas bagian Pembayaran. Bar bawah tetap Total + Batal + Simpan.
  - Ringkasan (langkah 2 dari 2) mencantumkan baris per GH dan total per GH.
  - Simpan memakai `ManagerDelivery` seperti sekarang; record lokal memakai `recordGreenhouse()`.
  - Penjualan lama: GH dikunci per baris sesuai GH penjualan, pilihan musim tidak tampil, payload lama.
  - Detail penjualan (Riwayat → Penjualan) menampilkan GH per baris.

- [ ] **Step 1: Tulis tes yang gagal**

```kotlin
// SaleFormModelTest
@Test fun changingLineGreenhouseClearsUnavailableFruit()
@Test fun totalsPerGreenhouse()   // GH1 8 kg × 25.000, GH2 10 kg × 25.000 + 2 kg × 12.000 -> GH1 Rp 200.000, GH2 Rp 274.000
// FarmSeasonUiTest
@Test fun saleWithTwoGreenhousesIsSentOnce()  // fixture menerima satu POST sales dengan farm_season_id dan 3 baris
@Test fun legacySaleCorrectionLocksGreenhouse()
```

- [ ] **Step 2–4:** gagal → implementasi → lulus, termasuk 8 tes penjualan `FinanceEntryUiTest` yang lulus pada 26 November (sesuaikan selektornya bila perlu, tanpa mengubah maksud tes).
- [ ] **Step 5: Commit**

```bash
git add android/app/src/main/java/com/inofarm/jogja/feature/sales android/app/src/test/java/com/inofarm/jogja/SaleFormModelTest.kt android/app/src/androidTest/java/com/inofarm/jogja
git commit -m "feat(android-musim): form penjualan dengan baris per greenhouse"
```

---

### Task 4: Keuangan per musim kebun

**Catatan dari review akhir Fase 2:** tampilan `?sequence=` (ringkasan, Excel, lembar biaya) tidak memuat penjualan lintas GH, karena penjualan itu tidak punya `season_id`. Klien baru harus memakai tampilan `farm_season_id` (atau `view=farm`) di semua layar Keuangan. Klien pengelola juga harus mengirim `farm_rows=1` pada `sync/changes` (catatan Fase 3); tanpa itu penjualan lintas GH tidak pernah sampai ke perangkat.

**Files:**
- Modify: `.../feature/financehome/FinanceHomeRepository.kt`, `SeasonOverviewModel.kt`, `FinanceOverviewScreen.kt:239-264` (`SeasonChips`), `SeasonSalesScreen.kt`, `StandardCostScreen.kt`, `StandardCostModel.kt`, `SeasonExportSheet.kt`
- Modify: `.../core/network/FinanceApi.kt:33,39`, `SeasonExportTransport.kt`
- Delete (bila tidak dipakai lagi): `.../feature/financehome/SeasonSequence.kt`
- Test: `android/app/src/androidTest/java/com/inofarm/jogja/FinanceOverviewUiTest.kt` (fixture diganti ke bentuk musim kebun), tes JVM model

**Interfaces:**
- Consumes: respons Fase 2 Task 6.
- Produces:
  - `FinanceHomeRepository.seasonOverview(session, ticket, farmSeasonId: String?): SeasonOverview` memanggil `reports/season-overview` dengan `farm_season_id` atau `view=farm`. Cache memori per `farmSeasonId` (pola yang ada).
  - `SeasonOverview` menjadi `data class SeasonOverview(val seasons: List<FarmSeasonTotals>, val selected: SeasonDetail?)` dengan `data class FarmSeasonTotals(val id: String, val name: String, val start: LocalDate, val running: Boolean, val greenhouseCount: Int, val fc: BigDecimal?, val vc: BigDecimal?, val tc: BigDecimal?, val salesAmount: BigDecimal, val salesKg: BigDecimal)`. `SeasonDetail.sequence` diganti `farmSeasonId` dan `name`. `GreenhouseSales` menambah `active: Boolean`.
  - Chip musim: nama musim, urut `start` terbaru dulu, musim tertutup diberi akhiran " · selesai" (mockup KeuanganMusim).
  - Kartu TC: "TC musim · n greenhouse". Bagian "Per greenhouse" memakai `by_greenhouse` dengan batang horizontal satu warna (`colorScheme.primary`) seperti mockup.
  - `FinanceApi.exportSeason(base, token, target: String, parts)` dengan `target` = id musim kebun atau `all`; transport mengirim `farm_season_id`.
  - `StandardCostScreen` membuka lembar `season-cost-sheets?farm_season_id=`; judul "Biaya standar <nama musim>".
  - `SeasonSalesScreen` ("Penjualan <nama musim>") memfilter penjualan cache per `farm_season_id` dan menampilkan GH per penjualan ("GH1, GH2" untuk lintas GH).
  - Catatan (Fase 2 Task 3, review): `GET sales`, `sales/{id}` dan feed mengirim snapshot audit, jadi penjualan yang terakhir direvisi sebelum Fase 2 tidak punya `farm_season_id`, `farm_season_name`, serta `greenhouse_id`/`greenhouse_name` di baris. Penjualan lama selalu satu GH, jadi Android memakai cadangan: `farm_season_id` dari musim cache (`seasons[season_id].farm_season_id`), GH baris dari `greenhouse_id` penjualan. Tanpa cadangan ini semua penjualan hasil migrasi hilang dari layar. Wajib ada tes dengan fixture penjualan sebelum Fase 2 (tanpa `farm_season_id` dan tanpa `greenhouse_id` di baris) yang tetap tampil di musimnya.
  - Bila offline dan musim belum pernah dimuat: kartu "Butuh koneksi untuk memuat <nama musim>." dengan tombol "Coba lagi".

- [ ] **Step 1: Tulis tes yang gagal**: sesuaikan fixture `FinanceOverviewUiTest` ke bentuk `farm_seasons`/`selected.farm_season_id` dan tambahkan:

```kotlin
@Test fun chipsUseSeasonNamesNewestFirst()
@Test fun perGreenhouseUsesLineShares()      // by_greenhouse GH1 300.000, GH2 250.000 tampil
@Test fun offlineUnloadedSeasonAsksForConnection()
@Test fun exportRequestsFarmSeason()         // fixture exportSeason menerima target = id musim
```

- [ ] **Step 2–4:** gagal → implementasi → lulus (`FinanceOverviewUiTest` 7 tes lama + 4 baru; JVM model).
- [ ] **Step 5: Commit**

```bash
git add android/app/src/main/java/com/inofarm/jogja/feature/financehome android/app/src/main/java/com/inofarm/jogja/core/network android/app/src/androidTest/java/com/inofarm/jogja/FinanceOverviewUiTest.kt android/app/src/test/java/com/inofarm/jogja
git commit -m "feat(android-musim): Keuangan per musim kebun"
```

---

### Task 5: Ringkasan panen per musim

**Files:**
- Create: `.../feature/farmseason/FarmHarvestSummary.kt`, `.../feature/farmseason/FarmHarvestSummaryScreen.kt`
- Modify: `.../feature/FinanceRoot.kt` (destinasi `Page("farm-harvest-summary")`; `FarmSeasonPage.onOpenHarvestSummary` dan `onOpenFinance` diarahkan ke layar Fase 4)
- Test: `android/app/src/test/java/com/inofarm/jogja/FarmHarvestSummaryTest.kt`, `FarmSeasonUiTest.kt`

**Interfaces:**
- Produces:
  - `data class FarmHarvestSummary(val saleable: BigDecimal, val defective: BigDecimal, val unknown: BigDecimal, val greenhouses: List<GreenhouseHarvest>) { companion object { fun from(json: JSONObject): FarmHarvestSummary } }`; `GreenhouseHarvest(id, name, status, sowingDates: List<LocalDate>, saleable, defective, unsoldSaleable, varieties: List<VarietyHarvest>)`; `fun barShares(): List<Pair<Float, Float>>` (proporsi Layak/Cacat terhadap GH terbesar).
  - Layar sesuai artboard RingkasanPanen: chip musim (semua musim, tertutup diberi " · selesai"), hero total dengan legenda Layak/Cacat dan "stok belum terjual", kartu "Hasil per greenhouse" dengan batang bertumpuk, satu kartu per GH berisi baris per varietas; GH tanpa panen menampilkan "Belum ada panen". Bagian grafik punya `contentDescription` yang membacakan angka.
  - Dari Halaman musim, "Keuangan musim" membuka tab Keuangan dengan chip musim itu terpilih.

- [ ] **Step 1: Tulis tes yang gagal**

```kotlin
@Test fun parsesQualityPerGreenhouse()     // GH1 17,0 / 1,4; GH2 26,1 / 2,4 -> total 43,1 / 3,8
@Test fun barSharesRelativeToLargest()     // GH2 = 1.0 total, GH1 ≈ 0.646
```
UI: `@Test fun summaryOpensFromSeasonPage()`.

- [ ] **Step 2–4:** gagal → implementasi → lulus.
- [ ] **Step 5: Commit**

```bash
git add android/app/src/main/java/com/inofarm/jogja/feature/farmseason android/app/src/main/java/com/inofarm/jogja/feature/FinanceRoot.kt android/app/src/test/java/com/inofarm/jogja/FarmHarvestSummaryTest.kt android/app/src/androidTest/java/com/inofarm/jogja/FarmSeasonUiTest.kt
git commit -m "feat(android-musim): ringkasan panen per musim"
```

---

### Task 6: Riwayat disaring per musim

**Files:**
- Modify: `.../core/database/LocalFinanceStore.kt:24-25` (`LocalHistoryFilter`), `:206-232` (`records`)
- Modify: `.../feature/history/HistoryViewModel.kt`, `HistoryScreen.kt` (`HistoryFilters`)
- Test: `android/app/src/androidTest/java/com/inofarm/jogja/FinanceLocalStoreTest.kt`, `FarmSeasonUiTest.kt`

**Interfaces:**
- Produces:
  - `LocalHistoryFilter` menambah `val memberSeasons: Set<String>? = null, val memberGroups: Set<String>? = null`. Bila terisi, `records` menambah `AND (season_id IN (memberSeasons) OR group_id IN (memberGroups))`.
  - `HistoryViewModel.applySeason(farmSeasonId: String?)` menghitung `memberSeasons` dari `context.seasons` dengan `farm_season_id` itu dan `memberGroups` dari `context.groups` yang `season_id`-nya di set itu.
  - Riwayat pengelola menampilkan chip musim di atas chip jenis: "Semua musim" (bawaan) lalu musim kebun terbaru dulu. Riwayat pekerja tidak berubah.

- [ ] **Step 1: Tulis tes yang gagal**

```kotlin
@Test fun seasonFilterIncludesGreenhouseLevelAndGroupRecords()
// pengukuran tanpa group (season_id = keanggotaan) dan panen dengan group_id di musim itu -> keduanya muncul; catatan musim lain tidak
```

- [ ] **Step 2–4:** gagal → implementasi → lulus (`FinanceLocalStoreTest`, `FarmSeasonUiTest`).
- [ ] **Step 5: Commit**

```bash
git add android/app/src/main/java/com/inofarm/jogja/core/database/LocalFinanceStore.kt android/app/src/main/java/com/inofarm/jogja/feature/history android/app/src/androidTest/java/com/inofarm/jogja
git commit -m "feat(android-musim): Riwayat pengelola disaring per musim"
```

---

### Task 7: Pemeriksaan penuh dan uji di backend nyata

**Files:**
- Create: `docs/context/FARM_SEASON_RECORDING_FINANCE_EVIDENCE_<YYYYMMDD>.md`

- [ ] **Step 1:** `./scripts/build-android.ps1 -JavaHome "C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot"` → assemble, semua JVM, lint 0 error.
- [ ] **Step 2:** UI di emulator `Inofarm_Botanical_API30`: `FarmSeasonUiTest`, `FinanceOverviewUiTest`, `FinanceAdminUiTest`, `FinanceLocalStoreTest`, dan `FinanceEntryUiTest` penuh. Catat jumlah gagal `FinanceEntryUiTest` dan bandingkan dengan baseline 47 gagal (29 November); kegagalan baru harus diperbaiki atau dijelaskan per tes.
- [ ] **Step 3:** Backend nyata `inofarm_test` (`./scripts/start-test-backend.ps1`, `adb install -r`): alur manual Catat panen GH1 di musim A → penjualan GH1 + GH2 dalam satu transaksi → cek stok kedua GH di form berikutnya → Keuangan musim A (penjualan per GH) → unduh Excel musim A dan buka isinya → Ringkasan panen → Riwayat disaring musim A → koreksi penjualan memindahkan baris ke GH lain → batalkan penjualan. Cocokkan angka layar dengan SQL di `inofarm_test` (`SELECT greenhouse_id, SUM(exact_amount) FROM sale_lines ...`). Tulis hasil per langkah, mode gelap/font 2,0/360 dp untuk form penjualan dan Keuangan, dan batas (belum ponsel fisik, belum TalkBack).
- [ ] **Step 4:** `python scripts/check-finance-context.py` lulus.
- [ ] **Step 5: Commit**

```bash
git add docs/context/FARM_SEASON_RECORDING_FINANCE_EVIDENCE_*.md
git commit -m "docs(bukti): catat dan keuangan per musim kebun di emulator"
```

## Sesudah fase ini

- Parameter lama (`sequence`) di backend boleh dihapus pada pekerjaan terpisah sesudah semua HP memakai versi ini. Jangan dihapus di fase ini.
- Database aplikasi lokal belum dimigrasi; lanjut ke Fase 5.
