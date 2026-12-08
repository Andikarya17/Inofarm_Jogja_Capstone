# Fase 3 Laporan Musim Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Laporan musim dibaca dari salinan saat ditutup: salinan memuat `spending` (uang keluar nyata), ada PDF dari salinan, Android punya pintu "Laporan musim", dan PDF laporan lama tidak lagi mencetak rasio.

**Architecture:** Backend menambah satu method baca `FarmSeasonArchive::spending` yang dipanggil saat tutup (setelah penyusutan, sebelum `write`), satu kelas render `FarmSeasonReportPdf` yang hanya membaca hasil `show`, dan satu route GET PDF. Renderer lama menyaring metrik rasio untuk `season_report`. Android menambah format `pdf` di transport, kartu Uang keluar nyata di `ArchiveView`, dan halaman daftar Laporan musim yang dibuka lewat `FarmSeasonNav`.

**Tech Stack:** Laravel 13 / PHP BCMath / Dompdf 3.1.6 / PHPUnit (MySQL `inofarm_test`); Kotlin + Jetpack Compose, JUnit, MockWebServer.

**Spec:** `docs/superpowers/specs/2026-12-09-laporan-musim-fase-3-design.md` (disetujui 9 Desember 2026).

## Global Constraints

- Tanpa migration, tanpa tabel baru. Salinan lama tidak diisi ulang.
- Jangan menyentuh `inofarm_finance_local`; tes hanya `inofarm_test`. Jangan menyentuh folder `inofarm-jogja---hydroponic-iot-&-nutrition-manager`. Kerja di worktree `D:\Semester 7\Capstone 2\inofarm-keuangan`.
- Commit per task setelah tesnya lulus. Jangan push, jangan merge.
- Uang: string 2 desimal, `bcadd`/DECIMAL, nol ditulis `"0.00"`.
- Kata "Laba", "R/C", "B/C", "BEP", "TR" tidak boleh muncul di PDF laporan musim baru.
- Rupiah di PDF: "Rp 1.234.567" (sen hanya bila bukan nol). Bulan: `FieldReports::MONTHS`.
- Kalimat pembanding tetap: "Pembanding saja. Angka resmi musim memakai biaya standar di atas."
- Pesan arsip kosong: "Laporan untuk musim ini belum ada. Buka lalu tutup lagi musimnya untuk membuatnya."
- Keadaan kosong daftar: `FarmEmptyState(FarmIcon.Report, "Belum ada musim yang ditutup", "Laporan musim dibuat otomatis saat musim kebun ditutup di halaman musim.")`.
- Android: bagian layar tanpa tanda Baru/Berubah di spec tidak berubah. UI memakai impeccable + antislop; backend ponytail.
- `ReportDocumentRenderer::VERSION = 'finance-snapshot-export-v2'`.

## Review Focus

1. Musim tanpa belanja/aset sama sekali: `spending` tetap ada dengan `lines: []`, tiap GH `"0.00"`, totals `"0.00"` (Task 1).
2. Batas tanggal aset dibeli dihitung dalam WIB: aset dibayar 06:00 WIB pada `start_date` (UTC masih hari sebelumnya) ikut terhitung (Task 1).
3. Nama musim/catatan berisi HTML (`<b>`, `&`, kutip) di-escape di PDF (Task 2).
4. Lembar biaya kosong (TC null) tidak membuat PDF gagal; tertulis "Belum diisi" (Task 2).
5. Header `Content-Disposition` PDF yang aneh tidak membuat Android menyimpan dengan nama `.xlsx`; cadangannya `inofarm-laporan.pdf` (Task 4).

---

### Task 1: `spending` di salinan saat ditutup

**Files:**
- Modify: `backend/app/Domain/Cultivation/FarmSeasonArchive.php` (method baru)
- Modify: `backend/app/Domain/Cultivation/FarmSeasonService.php` (`close` setelah `onClose`; `mirrorLegacyStatus` sebelum `write`)
- Create: `backend/tests/Feature/FarmSeasonClosingReportTest.php` (nama `FarmSeasonReportTest.php` sudah dipakai tes Keuangan musim kebun; file baru supaya fixture tidak tercampur)
- Modify: `contracts/v2/openapi.json` (`FarmSeasonArchiveSnapshot.properties.spending`, opsional)

**Interfaces:**
- Produces: `FarmSeasonArchive::spending(string $farmSeasonId, CarbonImmutable $closedAt): array` dengan bentuk `{lines: [{name, cost_class, amount}], greenhouses: [{greenhouse_id, name, spend, depreciation, assets_bought}], totals: {spend, depreciation, assets_bought}}`. `greenhouses` berisi semua anggota, urut nama lalu id (sama dengan `snapshot`).
- Snapshot key `spending` dipakai Task 2 dan Task 5.

Fixture tes (pakai pola `FinanceSeasonDepreciationTest`: `at()` time travel, `greenhouses()`, `farm()`, `close()`, `reopen()`, beli aset lewat POST `assets` dengan cost 1000000/residual 200000/life_years 2): GH1 dan GH2, musim mulai `2026-01-10`, aset dibeli di tiap GH tanggal `2026-01-10` 08:00 WIB, waktu tutup `2026-04-01 10:00` WIB. Belanja (paid_at `2026-03-01`): batch Semua GH baris lembar "Nutrisi AB Mix" amount 450000 (split → 225000/GH), dan GH1 `cost_line_name` "Lainnya" `cost_class` FC amount 50000.

- [ ] **Step 1: Tulis tes yang gagal**
  - `test_closing_writes_spending_with_this_close_depreciation`: `spending.lines` == `[['name'=>'Lainnya','cost_class'=>'FC','amount'=>'50000.00'],['name'=>'Nutrisi AB Mix','cost_class'=>'VC','amount'=>'450000.00']]`; `totals.spend`='500000.00'; `totals.depreciation` == jumlah `depreciation_allocations` aktif pada musim anggota dan == '200000.00' (bila Fase 2 memberi angka lain untuk tanggal ini, pakai angka DB dan catat); `totals.assets_bought`='2000000.00'; GH1 `spend`='275000.00', GH2 '225000.00'; `finance.cost_sheet.farm.tc` sama dengan nilai `reports/season-overview` sebelum belanja dicatat.
  - `test_spending_counts_inactive_member_and_ignores_cancelled_and_other_season`: GH2 dinonaktifkan sebelum tutup tetapi tetap ada di `spending.greenhouses` dengan belanjanya; satu belanja dibatalkan (POST `expenses/{id}/cancel`) tidak dihitung; belanja di musim kebun lain (GH3, musim kebun kedua) tidak dihitung.
  - `test_reopen_and_close_again_writes_second_copy_without_double_depreciation`: salinan v2 `totals.depreciation` == salinan v1; baris arsip v1 `snapshot_hash` tidak berubah dan `CanonicalJson::hash(snapshot)` == `snapshot_hash`.
  - `test_legacy_close_copy_has_spending`: `context()` + aset + POST `seasons/{id}/close`; arsip punya `spending.totals.depreciation` > 0 dan == baris auto.
  - `test_spending_without_any_money_is_zero_not_missing` (Review Focus 1) dan `test_asset_paid_early_on_start_day_wib_counts` (Review Focus 2: paid_at `2026-01-10T06:00:00+07:00`).
- [ ] **Step 2:** `./scripts/test-backend.ps1 -Filter FarmSeasonClosingReportTest` (atau `php artisan test --filter` sesuai runner) → FAIL (`spending` tidak ada).
- [ ] **Step 3: Implementasi.** Query Builder: belanja = `cost_allocations` aktif `origin='auto'` join `expenses` aktif, `expenses.farm_season_id = $id`, `expenses.greenhouse_id` dalam anggota; kelompokkan per `COALESCE(cost_line_name,'Lainnya')`, `cost_class`, dan per GH. Urut lines: FC dulu, lalu nama, baris bernama "Lainnya" paling akhir di dalam kelasnya. Penyusutan per GH = `depreciation_allocations` aktif dengan `season_id` anggota. Aset dibeli = `expenses` aktif `asset_purchase=1` di GH anggota, `paid_at` UTC di antara awal hari `start_date` WIB dan akhir hari tanggal `$closedAt` WIB. Di `close`: `$snapshot['spending'] = $archive->spending($farm->id, $closedAt);` tepat setelah `onClose`. Di `mirrorLegacyStatus`: sisipkan sebelum `write` (penyusutan jalur lama sudah dibuat di `MasterService` baris ~141 sebelum `mirrorLegacyStatus` baris ~216; tes legacy mengunci ini).
- [ ] **Step 4:** Tes Task 1 PASS; juga jalankan `FarmSeasonArchiveTest`, `FinanceSeasonDepreciationTest`, `FinanceSpendTest`.
- [ ] **Step 5:** Tambah `spending` opsional ke skema OpenAPI; `./.tools/finance-contracts-venv/Scripts/python.exe scripts/check-finance-contracts.py` lulus.
- [ ] **Step 6: Commit** `feat(backend): salinan saat ditutup memuat uang keluar nyata`.

### Task 2: PDF laporan musim dari salinan

**Files:**
- Create: `backend/app/Domain/Cultivation/FarmSeasonReportPdf.php`
- Modify: `backend/app/Domain/Cultivation/FarmSeasonArchive.php` (`pdf(User $actor, string $id): array{bytes, name}`)
- Modify: `backend/app/Http/Controllers/V2/FarmSeasonController.php` (`archivePdf`), `backend/routes/api_v2.php` (setelah route `xlsx`)
- Modify: `contracts/v2/openapi.json` (path `/farm-season-archives/{id}/pdf`, operationId `get_farm_season_archive_pdf`, 200 `application/pdf` + `X-Content-SHA256`, 401/403/404), `contracts/v2/README.md`
- Test: `backend/tests/Feature/FarmSeasonClosingReportTest.php`

**Interfaces:**
- Consumes: hasil `FarmSeasonArchive::show` (`snapshot.farm_season`, `finance.cost_sheet.{lines,per_greenhouse,farm}`, `finance.by_greenhouse`, `finance.sales.{amount,kg,count,by_type}`, `harvest.{greenhouses,totals}`, `warnings`, `close_notes`, `spending?`).
- Produces: `FarmSeasonReportPdf::html(array $archive): string`, `FarmSeasonReportPdf::pdf(array $archive): string`. Nama berkas `inofarm-laporan-<SeasonExport::slug(name)>-v<closed_version>.pdf`.

- [ ] **Step 1: Tes gagal**
  - `test_archive_pdf_downloads_from_snapshot`: 200, `Content-Type` `application/pdf`, body diawali `%PDF`, `X-Content-SHA256` == sha256 body, `Content-Disposition` memuat `inofarm-laporan-musim-aset-v1.pdf` (nama musim fixture), `Cache-Control` private/no-store; pekerja 403; uuid asing 404.
  - `test_report_html_has_costs_sales_and_no_ratio_words`: html memuat "Biaya musim", "TC kebun", angka TC kebun dalam format "Rp 1.234.567" dari snapshot, "Penjualan", "Uang keluar nyata", kalimat pembanding; tidak memuat "Laba", "R/C", "B/C", "BEP", "Penerimaan", ">TR<"; untuk snapshot yang `spending`-nya di-`unset` tidak memuat "Uang keluar nyata".
  - `test_report_html_escapes_text_and_survives_empty_sheet` (Review Focus 3–4): nama musim `<b>Musim & "1"</b>` muncul ter-escape; snapshot dengan `cost_sheet.farm.tc = null` memuat "Belum diisi".
- [ ] **Step 2:** jalankan filter → FAIL.
- [ ] **Step 3: Implementasi.** Urutan bagian dan teks persis spec §2 (Judul; Biaya musim (biaya standar) dengan baris lembar Nama/Jenis/Rp per GH lalu FC/VC/TC per GH dan "TC kebun = TC per GH × n GH" dengan n = jumlah `by_greenhouse`; Penjualan per GH (Rp, kg, transaksi), per tipe (Perorangan/Retail/Mitra/Tanpa tipe dari `by_type` consumer/retail/partner/unspecified), total; Panen per GH Layak/Cacat + "Kualitas tidak tercatat" bila `unknown_kg` > 0, total; Uang keluar nyata bila ada; Catatan penutupan dan peringatan dengan teks seperti `ArchiveView` Android; kaki "Dari salinan saat ditutup · hash <8 char>" + nomor halaman lewat `page_text`). Opsi Dompdf disalin dari `ReportDocumentRenderer::pdf`, A4 portrait. Semua teks lewat `e()`. Controller meniru `archiveXlsx`.
- [ ] **Step 4:** tes Task 2 PASS; `check-finance-contracts.py` lulus (parity route).
- [ ] **Step 5: Commit** `feat(backend): PDF laporan musim dari salinan saat ditutup`.

### Task 3: PDF laporan musim lama tanpa rasio

**Files:**
- Modify: `backend/app/Domain/Finance/ReportDocumentRenderer.php` (`VERSION` → `finance-snapshot-export-v2`; di awal `html()` untuk `kind === 'season_report'` buang `L`, `RC`, `BC`, `BEP_Q`, `BEP_PRICE` dari `metrics` yang dirender, termasuk lampiran)
- Modify: `contracts/v2/REPORT_EXPORT.md`, `contracts/v2/SEASON_EVALUATION.md` (sejak v2 PDF musim tanpa rasio; CSV tetap)
- Test: `backend/tests/Unit/ReportDocumentRendererTest.php`

- [ ] **Step 1: Tes gagal** `test_season_report_pdf_drops_ratio_rows`: dokumen dari `contracts/v2/fixtures/season-report-public.json` (`full` + `snapshot_hash` + `export_schema_version`) → html tidak memuat "R/C", "B/C sederhana", "BEP kuantitas", "BEP harga", "Surplus"; masih memuat "Biaya total (TC)"; dokumen investasi tetap memuat "Nilai kini bersih"; `ReportDocumentRenderer::VERSION === 'finance-snapshot-export-v2'`.
- [ ] **Step 2:** FAIL. **Step 3:** implementasi. **Step 4:** PASS + `FinanceReportExportTest` + `FinanceSeasonReportTest` (sesuaikan tes lama yang mengharapkan rasio di PDF, jangan skip).
- [ ] **Step 5: Commit** `fix(backend): PDF evaluasi musim lama tanpa rasio`.

### Task 4: Android transport PDF dan kartu Uang keluar nyata

**Files:**
- Modify: `android/.../core/network/SeasonExportTransport.kt`, `core/network/FinanceHttpApi.kt` (`exportFarmArchive(..., format)`), `feature/farmseason/FarmSeasonRepository.kt` (`exportArchive(session, ticket, archiveId, format = "xlsx")`)
- Modify: `android/.../feature/farmseason/FarmSeasonArchiveScreen.kt`
- Test: `android/app/src/test/java/com/inofarm/jogja/SeasonExportTransportTest.kt`, Create `android/app/src/test/java/com/inofarm/jogja/FarmSeasonArchiveViewTest.kt`

**Interfaces:**
- Produces: `SeasonExportTransport.fetchArchive(base, token, archiveId, format: String = "xlsx")` (format `xlsx|pdf`, path `farm-season-archives/{id}/{format}`, cek MIME sesuai format); `const PDF_MIME = "application/pdf"`, `PDF_FALLBACK_NAME = "inofarm-laporan.pdf"`; `fileName(disposition, fallback = FALLBACK_NAME)` dengan `SAFE_NAME` `\.(xlsx|pdf)`.
- `ArchiveView.spending: ArchiveSpending?` dengan `lines: List<ArchiveLine>` (baris belanja lalu "Penyusutan" dan "Aset dibeli") dan `total: ArchiveLine` ("Total belanja").

- [ ] **Step 1: Tes gagal:** transport pdf meminta `/api/v2/farm-season-archives/<id>/pdf`, menerima `inofarm-laporan-musim-1-v2.pdf`, menolak `../x.pdf` → `inofarm-laporan.pdf` (Review Focus 5), menolak MIME xlsx untuk format pdf; `ArchiveView.from` dengan `spending` → `spending.total.value == FarmFormat.money("500000.00")` dan baris "Penyusutan"; tanpa `spending` → `null`.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*SeasonExportTransportTest" --tests "*FarmSeasonArchiveViewTest"` → FAIL.
- [ ] **Step 3: Implementasi UI** (impeccable + antislop): judul/top bar "Laporan musim", subjudul tanggal tutup + "Salinan ke-n" (`closed_version`); kartu `FrozenCard("Uang keluar nyata", …, tag "farm-season-archive-spending")` setelah kartu biaya dengan kalimat pembanding; tombol "Unduh PDF laporan" (tag `farm-season-archive-download-pdf`) di atas tombol Excel yang berganti nama "Unduh Excel"; launcher `CreateDocument` kedua untuk `application/pdf`; dialog hasil berjudul "Unduh PDF" atau "Unduh Excel" sesuai berkas.
- [ ] **Step 4:** tes PASS; `./scripts/build-android.ps1 -JavaHome "C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot"` (atau JVM tes + lint) tanpa error.
- [ ] **Step 5: Commit** `feat(android): PDF dan uang keluar nyata di laporan musim`.

### Task 5: Android daftar Laporan musim dan pintu masuk

**Files:**
- Create: `android/.../feature/farmseason/SeasonReportListScreen.kt`
- Modify: `FarmSeasonNav.kt` (field `reports: Boolean`, `openReports()`, `pageDestination` `Page("season-report-list")`, `back()` archive → list, Saver), `FinanceRoot.kt` (render daftar, shell bar baris ~661, `onSeasonReport` → `onFarmSeasonNav(FarmSeasonNav().openReports())`), `ManagerHomeCanopy.kt:144` (label "Laporan musim"), `FinancialEntryScreen.kt:170` (label + keterangan spec, callback baru `onSeasonReports` yang pindah ke tab Beranda dan membuka daftar), `FarmSeasonPage.kt:347` (judul "Laporan musim")
- Test: Create `android/app/src/test/java/com/inofarm/jogja/SeasonReportListTest.kt`

**Interfaces:**
- Produces: `SeasonReportList.closed(seasons: List<FarmSeason>): List<FarmSeason>` (hanya `!open`, urut `closedAt` terbaru dulu, lalu `startDate`); `data class SeasonReportRow(season: FarmSeason, archiveId: String?, tc: String?)` dimuat lewat `repository.archives` + `repository.archive` (TC kebun dari `finance.cost_sheet.farm.tc` salinan terbaru).
- Consumes: `FarmSeasonArchiveScreen` (Task 4), dengan `backLabel` "Kembali ke Laporan musim" saat dibuka dari daftar.

- [ ] **Step 1: Tes gagal** `closedOnlyNewestFirst`: tiga musim (satu berjalan, dua selesai dengan `closedAt` berbeda) → dua yang selesai, terbaru dulu; `FarmSeasonNav().openReports().openArchive(x).back()` == `FarmSeasonNav(reports = true)` dan `pageDestination` daftar.
- [ ] **Step 2:** FAIL. **Step 3:** implementasi daftar (`rememberShellBar("Laporan musim", …)`, baris: nama, "Ditutup <tgl>", TC kebun, penjualan; kosong → `FarmEmptyState` spec; gagal → `FarmEmptyState` amber "Coba lagi" seperti arsip; ketuk baris tanpa arsip → `Notice` dengan pesan spec). `SeasonReportScreen` tidak dihapus.
- [ ] **Step 4:** JVM PASS, lint 0 error.
- [ ] **Step 5: Commit** `feat(android): daftar Laporan musim di Beranda dan Alat keuangan`.

### Task 6: Verifikasi penuh, emulator dan dokumen

- [ ] `./scripts/test-backend.ps1` penuh lulus (catat jumlah tes/assertion).
- [ ] JVM penuh + lint 0 error; `check-finance-contracts.py` dan `python scripts/check-finance-context.py` lulus.
- [ ] Emulator `Inofarm_Botanical_API30` (terang) terhadap Laravel `php -S` + `inofarm_test`: Beranda → Laporan musim → daftar → laporan → Unduh PDF dan Unduh Excel; Halaman musim → Laporan musim; font 2,0 dan 360 dp untuk kartu Uang keluar nyata. Matikan emulator sesudahnya. Bila emulator/backend tidak bisa dijalankan tanpa pengguna, catat sebagai batas.
- [ ] Tulis `docs/context/LAPORAN_MUSIM_FASE_3_EVIDENCE_20261209.md`, satu paragraf `CLAUDE.md`, keputusan KF-10 di `docs/migration/finance-20261029/DECISIONS.md` (dan acceptance KF-10 di PRD bila tercantum).
- [ ] **Commit** `docs: bukti Fase 3 laporan musim`.
