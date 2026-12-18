# Siap Deploy VPS Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task (pengguna melarang subagent-driven demi hemat token). Steps use checkbox (`- [ ]`) syntax for tracking. Backend dikerjakan dengan `$ponytail`; layar Android dengan `$impeccable` + `$antislop`.

**Goal:** Menutup temuan audit yang berlaku untuk VPS internal: advisori dependensi, kas DP per tanggal uang diterima, tutup musim ditolak bila ada penjualan belum lunas, health yang mengecek database, backup lampiran, dan runbook VPS.

**Architecture:** Satu kolom baru `sales.settled_at` (migration 31). Satu helper `SaleCash` menghasilkan potongan kas per penjualan (DP di `paid_at`, sisa di `COALESCE(settled_at, paid_at)`) dan dipakai Beranda, cash flow, dan Kelayakan kebun. Penjualan musim, Excel, salinan beku dan laporan terbit tidak disentuh. Android menyimpan DP dan tanggal transaksi saat pelunasan, dan halaman tutup musim memblokir Tutup bila ada penjualan belum lunas.

**Tech Stack:** Laravel 13 / PHP 8.5 lokal (`.tools/php/php.exe`, `.tools/composer.phar`), MySQL 8 `inofarm_test`, PHPUnit; Kotlin + Compose (kit Botanical), JUnit; bash untuk skrip server.

**Spec:** [docs/superpowers/specs/2026-12-18-siap-deploy-vps-design.md](../specs/2026-12-18-siap-deploy-vps-design.md). Baca spec dulu; plan ini hanya keputusan yang tidak bisa diambil pelaksana sendiri.

## Global Constraints

- Kerja di worktree `D:/Semester 7/Capstone 2/inofarm-siap-deploy`, branch `siap-deploy-vps` dari `github/main` (`0c51cc73` atau lebih baru). Checkout utama dan file pengguna yang belum di-commit tidak disentuh.
- Tes backend hanya effective MySQL `inofarm_test` lewat `./scripts/test-backend.ps1` (guard aktif). Tidak ada `migrate`/`reset`/`seed`/restore ke `inofarm_finance_local` atau database lain.
- Dependensi hanya naik patch/minor (Laravel tetap 13.x, Symfony tetap 8.x). Tidak memasang Laravel Boost.
- Uang DECIMAL(20,2) string, BCMath, HALF_UP; waktu disimpan UTC, kalender WIB (Asia/Jakarta, UTC+7 tetap).
- Teks UI Bahasa Indonesia mengikuti gaya Botanical; kalimat penolakan tutup musim persis: `Masih ada N penjualan belum lunas di musim ini. Catat pelunasan, koreksi, atau batalkan dulu.`
- Tidak berubah: `SeasonOverview`, `SeasonExport`, `FarmSeasonArchive::snapshot`, `FarmSeasonService` total penjualan, `SeasonReportSources`, salinan dan laporan terbit lama.
- Emulator hanya `Inofarm_Botanical_API30`, dimatikan sesudah selesai; backend uji pakai `php -S`, bukan `artisan serve` dengan override DB.
- Commit per task, pesan Bahasa Indonesia, diakhiri `Co-Authored-By` sesuai kebijakan alat; tidak stage `.env`, dump, `outputs/`, build. Sesudah Task 10 selesai: commit, push branch ke `github`, dan buka PR ke `main` (`gh pr create`); tidak merge, tidak force-push.
- `main` lokal harus sama dengan `github/main` sebelum worktree dibuat (fast-forward saja).

## Review Focus

1. Android lama (belum diperbarui) mengirim pelunasan dengan `paid_at` = hari ini dan tanpa `down_payment`/`settled_at`: server harus menyimpan `settled_at` = tanggal itu, mempertahankan `paid_at` dan DP lama. Tes di Task 3.
2. Pelunasan yang dibatalkan (lunas → belum lunas) lalu dilunasi lagi: kas bulan DP tidak berubah, sisa pindah ke tanggal pelunasan terakhir. Tes di Task 4.
3. Penjualan lintas GH dengan DP: jumlah kas per GH = angka kebun (selisih ≤ pembulatan sen per GH). Tes di Task 4.
4. Penjualan yang dibatalkan (`record_state = cancelled`) dengan DP: tidak menyumbang kas sama sekali, termasuk DP-nya. Tes di Task 4.
5. `settled_at` sebelum `paid_at` atau sesudah hari ini (WIB) ditolak 422 di server dan di form. Tes di Task 3 dan Task 7.

---

### Task 1: Worktree, baseline, dan dokumen

**Files:**
- Create (salin dari checkout utama): `docs/superpowers/specs/2026-12-18-siap-deploy-vps-design.md`, `docs/superpowers/plans/2026-12-18-siap-deploy-vps.md`

- [x] **Step 1:** `git fetch github main:main` (fast-forward `main` lokal; bila ditolak karena bukan fast-forward, berhenti dan laporkan), pastikan `git rev-parse main` = `git rev-parse github/main`, lalu `git worktree add "D:/Semester 7/Capstone 2/inofarm-siap-deploy" -b siap-deploy-vps main`. Salin `.tools` tidak perlu: pakai path absolut checkout utama untuk `php.exe`/`composer.phar`/venv; salin `backend/.env` dari checkout utama ke worktree hanya bila tes memerlukannya (jangan di-stage).
- [x] **Step 2:** Salin spec dan plan ini ke worktree pada path yang sama.
- [x] **Step 3:** Baseline: `./scripts/test-backend.ps1` (catat jumlah tes, harapan ±548), `./scripts/build-android.ps1 -JavaHome "C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot"` dengan `testDebugUnitTest lintDebug` (harapan JVM ±435, lint 0 error), `scripts/check-finance-contracts.py`, `python scripts/check-finance-context.py`. Catat hasil apa adanya; kegagalan baseline bukan tugas plan ini kecuali menghalangi.
- [x] **Step 4:** Commit: `git add -- docs/superpowers/specs/2026-12-18-siap-deploy-vps-design.md docs/superpowers/plans/2026-12-18-siap-deploy-vps.md && git commit -m "Tambah spec dan plan siap deploy VPS"`

### Task 2: Patch dependensi backend

**Files:**
- Modify: `backend/composer.json`, `backend/composer.lock`

- [x] **Step 1:** Audit awal: `php composer.phar audit --locked --no-dev --format=summary` (harapan 69 advisori, 10 high).
- [x] **Step 2:** `php composer.phar update laravel/framework guzzlehttp/guzzle "symfony/*" league/commonmark nesbot/carbon vlucas/phpdotenv --with-all-dependencies --no-interaction` di `backend/`. Bila constraint `composer.json` menahan patch, longgarkan hanya sampai minor yang sama.
- [x] **Step 3:** Tambah ke `require` di `composer.json`: `"ext-bcmath": "*"`, `"ext-zip": "*"`, `"ext-pdo_mysql": "*"`, `"ext-mbstring": "*"`, `"ext-fileinfo": "*"`; ubah `"php"` menjadi `"^8.4"` (lock sudah butuh ≥ 8.4.1). Jalankan `composer update --lock` lalu `composer validate --no-check-publish` dan `composer check-platform-reqs --lock --no-dev` → exit 0.
- [x] **Step 4:** `composer audit --locked --no-dev` → 0 high. Bila high tersisa dan hanya tertutup versi mayor: **berhenti, laporkan** ke pengguna dengan nama advisori dan alasannya.
- [x] **Step 5:** `./scripts/test-backend.ps1` → semua lulus, jumlah tes sama dengan baseline.
- [x] **Step 6:** Commit `backend/composer.json backend/composer.lock`: "Patch dependensi backend dan deklarasikan ekstensi PHP".

### Task 3: Kolom `settled_at` dan aturan pelunasan di server

**Files:**
- Create: `backend/database/migrations/2026_12_18_000031_sale_settled_at.php`
- Modify: `backend/app/Domain/Finance/SaleService.php`, `backend/app/Http/Controllers/V2/SaleController.php`, `contracts/v2/openapi.json` (+ schema/fixture sale di `contracts/v2/` bila ada)
- Test: `backend/tests/Feature/FinanceSaleTest.php`

**Interfaces:**
- Produces: kolom `sales.settled_at DATETIME(6) NULL` (UTC); field respons/feed `settled_at` (ISO-8601 UTC atau `null`); payload opsional `settled_at` format `Y-m-d\TH:i:sP`.

- [x] **Step 1: Tes gagal.** Di `FinanceSaleTest`:
  - Ubah `test_deposit_must_leave_a_balance_and_have_a_method` yang sekarang mengharapkan `data.down_payment` null sesudah pelunasan (baris ±41–43): kini `assertJsonPath('data.down_payment', '12000.00')`, `data.paid_at` tetap `2026-10-30T02:00:00.000000Z` (sesuaikan format respons yang ada), `data.settled_at` = waktu yang dikirim.
  - `test_settlement_keeps_transaction_date_and_deposit`: buat penjualan unpaid DP `12000` metode `qris` `paid_at 2026-10-30T09:00:00+07:00`; PATCH paid dengan `settled_at 2026-11-05T10:00:00+07:00`, `payment_method transfer` → 200, DB `paid_at` tetap 30 Okt, `down_payment 12000.00`, `settled_at 2026-11-05 03:00:00`.
  - `test_old_client_settlement_moves_sent_date_to_settled_at` (Review Focus 1): PATCH paid tanpa `settled_at` dan tanpa `down_payment`, `paid_at 2026-11-05T10:00:00+07:00` → DB `paid_at` 30 Okt, `settled_at` 5 Nov, DP 12000.
  - `test_settled_at_bounds`: `settled_at` sebelum `paid_at` → 422 `field_errors.settled_at`; sesudah hari ini WIB → 422 (pakai `travelTo`).
  - `test_unsettle_clears_settled_at_keeps_deposit`: lunas → belum lunas → `settled_at` null, DP tetap.
  - `test_new_paid_sale_has_no_settled_at`: penjualan langsung lunas → `settled_at` null; kirim `settled_at` pada create → 422.
- [x] **Step 2:** `./scripts/test-backend.ps1 --filter FinanceSaleTest` → gagal karena kolom/field belum ada.
- [x] **Step 3: Migration 31.** `up()`: `ALTER TABLE sales ADD settled_at DATETIME(6) NULL`, `DROP CHECK sale_down_payment`, tambah `sale_down_payment` baru: `down_payment IS NULL OR (down_payment > 0 AND down_payment < total_amount AND payment_method IS NOT NULL AND (payment_status = 'unpaid' OR settled_at IS NOT NULL))`, tambah `sale_settled_at CHECK (settled_at IS NULL OR payment_status = 'paid')`. `down()` menolak (`RuntimeException('Masih ada riwayat pelunasan.')`) bila ada `settled_at` terisi, lalu kembalikan CHECK lama dan drop kolom.
- [x] **Step 4: SaleService.** Pada update dengan baris tersimpan `unpaid` → payload `paid`: `paid_at` = baris tersimpan, `down_payment` = baris tersimpan, `settled_at` = payload `settled_at` ?? payload `paid_at`. Pada update baris `paid` dengan `settled_at`: pertahankan `settled_at`/DP bila tidak dikirim. Pada `paid` → `unpaid`: `settled_at` null, DP dipertahankan. Validasi DP yang sekarang (`invalid_down_payment`) mengikuti CHECK baru. Respons/feed menyertakan `settled_at`. Controller: `'settled_at' => 'sometimes|nullable|date_format:Y-m-d\TH:i:sP'`; batas tanggal (≥ `paid_at`, ≤ hari ini WIB) sebagai `ValidationException` 422 di service seperti `SpendService::validateDate`.
- [x] **Step 5:** OpenAPI: `settled_at` (string date-time, nullable, tidak wajib) di schema sale request dan response. `check-finance-contracts.py` → exit 0.
- [x] **Step 6:** Jalankan migration hanya di `inofarm_test` lewat runner tes; `./scripts/test-backend.ps1` → semua lulus.
- [x] **Step 7:** Commit: "Simpan tanggal pelunasan dan pertahankan DP penjualan".

### Task 4: Aturan kas `SaleCash` di Beranda, cash flow, dan Kelayakan kebun

**Files:**
- Create: `backend/app/Domain/Finance/SaleCash.php`
- Modify: `backend/app/Domain/Cultivation/ManagerHome.php` (`cash()`), `backend/app/Domain/Finance/FieldReports.php` (`cashFlow()`), `backend/app/Domain/Finance/FarmFeasibility.php` (`sales()`)
- Test: `backend/tests/Feature/SaleCashTest.php` (baru); jalankan juga `ManagerHomeTest`, `FieldAlignmentTest`, `FarmFeasibilityTest`

**Interfaces:**
- Consumes: `sales.settled_at` (Task 3), `SaleShares::round(string): string`, `SaleShares::counted(Builder, bool)`.
- Produces:
  - `SaleCash::parts(Builder $sales, CarbonImmutable $from, CarbonImmutable $until): Collection` — `$sales` sudah disempitkan pemanggil pada cakupan (GH/musim, `counted`) **tanpa** filter `payment_status`/tanggal; mengembalikan baris `{sale_id: string, at: CarbonImmutable (UTC), amount: string(2dp)}` untuk potongan aktif yang `at` ∈ [from, until): DP di `paid_at` (bila `down_payment` tidak null), dan untuk `paid`: `total_amount − COALESCE(down_payment,0)` di `COALESCE(settled_at, paid_at)`. Hanya `record_state = 'active'`.
  - `SaleCash::byGreenhouse(Collection $parts): array<string greenhouse_id, string amount>` — tiap potongan dibagi menurut `SUM(sale_lines.exact_amount)` aktif per GH ÷ `total_amount`, dibulatkan per GH per potongan dengan `SaleShares::round`; penjualan satu GH mendapat potongan utuh.

- [x] **Step 1: Tes gagal** di `SaleCashTest` (pakai helper `prepared()`/`sale()` seperti `FinanceSaleTest`; total 30000, DP 12000, `paid_at` 2026-10-30, pelunasan 2026-11-05):
  - `test_cash_flow_splits_deposit_and_settlement_by_month`: `GET reports/cash-flow?from=2026-10&until=2026-11` → Okt `receipts 12000.00`, Nov `18000.00`; sebelum pelunasan: Okt 12000.00, Nov 0.00.
  - `test_manager_home_cash_month_counts_deposit` (`travelTo 2026-10-31`): `manager-home` → `cash.receipts.amount 12000.00`, `records 1`; `travelTo 2026-11-20` sesudah pelunasan → `18000.00`.
  - `test_paid_sale_without_deposit_counts_on_transaction_date`: penjualan lunas langsung → utuh di bulannya; penjualan unpaid tanpa DP lalu lunas 5 Nov → utuh di Nov.
  - `test_unsettle_and_resettle_keeps_deposit_month` (Review Focus 2): lunas 5 Nov → batal lunas → lunas lagi 2 Des → Okt 12000, Nov 0, Des 18000.
  - `test_cancelled_sale_with_deposit_has_no_cash` (Review Focus 4).
  - `test_cross_greenhouse_deposit_shares_sum_to_farm` (Review Focus 3): penjualan lintas dua GH (pola `FarmSeasonSaleTest`), DP 10000.01 → jumlah per GH − angka kebun ≤ 0.01 per GH.
  - `test_feasibility_year_uses_cash_dates`: DP Des 2026, pelunasan Jan 2027 → tahun 2026 menerima DP, 2027 sisanya (mengikuti fixture `FarmFeasibilityTest`).
- [x] **Step 2:** Jalankan `--filter SaleCashTest` → gagal.
- [x] **Step 3:** Implementasi `SaleCash` (satu query `UNION ALL` dua potongan atau dua query lalu digabung; pilih yang paling sederhana dan benar).
- [x] **Step 4:** Ganti hitungan penjualan di tiga pemanggil dengan `SaleCash`. `ManagerHome::cash`: `records` = jumlah `sale_id` unik dalam potongan; satu GH memakai `byGreenhouse`. `FieldReports::cashFlow`: kelompokkan potongan per bulan WIB (`at` + 7 jam) dan per GH lewat `byGreenhouse`; CSV mengikuti otomatis. `FarmFeasibility::sales`: jumlah potongan dari `SaleShares::counted(...)` dalam tahun itu.
- [x] **Step 5:** `./scripts/test-backend.ps1` → semua lulus, termasuk tes lama `ManagerHomeTest`, `FieldAlignmentTest`, `FarmFeasibilityTest`, `FarmSeason*` (angka penjualan musim tidak berubah).
- [x] **Step 6:** Commit: "Hitung kas DP di tanggal diterima dan sisa di tanggal pelunasan".

### Task 5: Tutup musim ditolak bila ada penjualan belum lunas

**Files:**
- Modify: `backend/app/Domain/Cultivation/FarmSeasonArchive.php` (`closeCheck()` dan helper `unpaidSales()`, keputusan pengguna), `backend/app/Domain/Cultivation/FarmSeasonService.php` (`close()`), `contracts/v2/openapi.json`
- Test: `backend/tests/Feature/FarmSeasonArchiveTest.php`

**Interfaces:**
- Produces: `close-check` `data.unpaid_sales: list<{sale_id: string, customer_name: string, paid_at: string ISO UTC, total_amount: string, down_payment: string|null}>` (penjualan `record_state active`, `payment_status unpaid`, `farm_season_id` musim itu, urut `paid_at`); `close` menolak 422 `code: unpaid_sales` dengan pesan persis Global Constraints dan `reasons: [{kind: 'unpaid_sales', count: N}]` (bentuk `reasons` mengikuti `DomainFailure` yang ada).

- [x] **Step 1: Tes gagal:** `test_close_check_lists_unpaid_sales` (satu unpaid DP + satu lunas → `unpaid_sales` berisi 1, nominal benar); `test_close_refused_while_sale_unpaid` (close → 422 `unpaid_sales`, pesan dengan `N = 1`, musim tetap `open`, tidak ada `farm_season_archives` baru); `test_close_succeeds_after_settlement` (lunasi → close 200, salinan memuat penjualan itu). Tes close lama tetap lulus.
- [x] **Step 2:** Jalankan `--filter FarmSeasonArchiveTest` → gagal.
- [x] **Step 3:** Tambah `unpaid_sales` hanya di `closeCheck()` (helper bersama `unpaidSales()`, struktur `warnings()` tetap); di `close()` dan `mirrorLegacyStatus()` hitung yang sama sebelum `snapshot()` dan lempar `DomainFailure`. OpenAPI close-check dan galat close diperbarui; kontrak exit 0.
- [x] **Step 4:** `./scripts/test-backend.ps1` → semua lulus.
- [x] **Step 5:** Commit: "Tolak tutup musim selama ada penjualan belum lunas".

### Task 6: `/up` mengecek database

**Files:**
- Modify: `backend/app/Providers/AppServiceProvider.php` (atau tempat listener terdaftar di proyek)
- Test: `backend/tests/Feature/HealthTest.php` (baru)

- [ ] **Step 1: Tes gagal:** `test_up_reports_database_failure`: ganti koneksi default ke host tak terjangkau di config tes (tanpa menyentuh `inofarm_test`), `GET /up` → 500; dengan koneksi normal → 200.
- [ ] **Step 2:** Daftarkan listener `Illuminate\Foundation\Events\DiagnosingHealth` yang menjalankan `DB::select('select 1')` (biarkan exception naik).
- [ ] **Step 3:** Tes lulus; suite penuh lulus. Commit: "Health /up ikut mengecek database".

### Task 7: Android — pelunasan menyimpan DP dan tanggal transaksi

**Files:**
- Modify: `android/app/src/main/java/com/inofarm/jogja/feature/sales/SaleDraft.kt`, `SaleEntryViewModel.kt` (`settle`), `BotanicalSale.kt` (form + Ringkasan), `android/app/src/main/java/com/inofarm/jogja/feature/history/BotanicalDetail.kt` / `RecordPage.kt` (detail penjualan)
- Test: `android/app/src/test/java/com/inofarm/jogja/feature/sales/SaleSettlementDraftTest.kt` (baru)

**Interfaces:**
- Consumes: field `settled_at` (Task 3).
- Produces: `SaleDraft.settledDate: String` (`yyyy-MM-dd` WIB, kosong bila bukan pelunasan) dan `settledTime: String` (`HH:mm`); `SaleDraft.settling: Boolean` (form dibuka lewat Catat pelunasan).

- [ ] **Step 1: Tes gagal** (`SaleSettlementDraftTest`):
  - `settleKeepsDepositAndTransactionDate`: draf unpaid DP `12.000`, `date 2026-10-30`; setelah fungsi settle murni (ekstrak dari ViewModel bila perlu) → `paid true`, `downPayment` tetap, `date` tetap, `settledDate` = hari ini.
  - `payloadSendsSettledAtOnlyWhenSettling`: `payload()` memuat `settled_at` dengan offset `+07:00` dan `down_payment`; draf lunas biasa tidak memuat `settled_at`.
  - `settledBeforeTransactionOrAfterTodayIsInvalid` (Review Focus 5): `validation()` memberi galat `settled_at` dengan teks "Tanggal pelunasan tidak boleh sebelum tanggal penjualan." dan "Tanggal pelunasan tidak boleh sesudah hari ini."
  - `parsesSettledAtFromServer`: respons dengan `settled_at` → `settledDate`/`settledTime` WIB; tanpa field (server lama) → kosong.
- [ ] **Step 2:** `./scripts/build-android.ps1 ... testDebugUnitTest --tests "*SaleSettlementDraftTest*"` → gagal.
- [ ] **Step 3:** Implementasi di `SaleDraft` (field, `payload()`, `validation()`, parse, `_local_form`) dan `settle()` yang tidak lagi mengosongkan DP/mengganti `date`.
- [ ] **Step 4: Layar** (`$impeccable` + `$antislop`, komponen Botanical yang ada): mode pelunasan menampilkan Total, DP dan Sisa sebagai baris baca; isian **Tanggal pelunasan** (picker tanggal + jam seperti isian tanggal penjualan) dan metode pembayaran. Ringkasan dan detail: baris "DP" `Rp12.000 · 30 Okt 2026` dan "Pelunasan" `Rp18.000 · 5 Nov 2026` bila `settled_at` ada; penjualan lunas biasa tetap seperti sekarang.
- [ ] **Step 5:** JVM penuh + `lintDebug` → lulus, 0 error.
- [ ] **Step 6:** Commit: "Pelunasan penjualan menyimpan DP dan tanggal transaksi".

### Task 8: Android — tutup musim memblokir bila ada penjualan belum lunas

**Files:**
- Modify: `android/app/src/main/java/com/inofarm/jogja/feature/farmseason/FarmSeasonRepository.kt` (`CloseCheck`), `BotanicalSeason.kt` / `FarmSeasonPage.kt` (lembar tutup musim)
- Test: `android/app/src/test/java/com/inofarm/jogja/feature/farmseason/CloseCheckUnpaidTest.kt` (baru)

**Interfaces:**
- Consumes: `unpaid_sales` dan galat `unpaid_sales` (Task 5).
- Produces: `CloseCheck.unpaidSales: List<UnpaidSale>`; `data class UnpaidSale(val saleId: String, val customer: String, val date: String, val total: BigDecimal, val deposit: BigDecimal?)`; `CloseCheck.canClose: Boolean = unpaidSales.isEmpty()`.

- [ ] **Step 1: Tes gagal:** `parsesUnpaidSales` (JSON close-check → daftar dan `canClose false`); `missingFieldMeansNone` (server lama → kosong, `canClose true`).
- [ ] **Step 2:** Implementasi parse.
- [ ] **Step 3: Layar** (`$impeccable` + `$antislop`): bagian "Penjualan belum lunas" (pembeli, tanggal, total, DP) di atas tombol; tombol Tutup nonaktif dengan keterangan kalimat penolakan Global Constraints; galat server `unpaid_sales` dipetakan ke kalimat yang sama (bukan pesan generik).
- [ ] **Step 4:** JVM penuh + lint → lulus. Commit: "Tutup musim menampilkan penjualan belum lunas dan menahan Tutup".

### Task 9: Backup lampiran dan runbook VPS

**Files:**
- Create: `scripts/backup-files.sh`
- Modify: `docs/deployment/PILOT_DEPLOYMENT.md`, `backend/.env.production.example` (komentar `FINANCE_PRIVATE_ROOT` bila belum ada)

- [ ] **Step 1:** `backup-files.sh <dir-tujuan> <path-.env>`: baca `FINANCE_PRIVATE_ROOT` dari `.env` (bawaan `<backend>/storage/app/private/finance-v2`), tulis `inofarm-files-<YYYYmmdd-HHMMSS>.tar.gz` + `.sha256`, hapus arsip lebih tua dari `RETENTION_DAYS` (bawaan 14), keluar kode ≠ 0 bila folder tidak ada atau tar gagal, tidak mencetak isi `.env`. Pola sama dengan `backup-mysql.sh`.
- [ ] **Step 2:** Uji di Git Bash terhadap folder lampiran `inofarm_test`/fixture sementara: arsip terbuat, `sha256sum -c` lulus, `tar -tzf` memuat file; retensi diuji dengan file bertanggal lama (`touch -d`).
- [ ] **Step 3:** Perbarui runbook: hapus catatan usang (guest 500, 55 tabel, branch lama); 36 migration / 62 tabel; PHP 8.4+ dan ekstensi (bcmath, pdo_mysql, zip, mbstring, fileinfo, xml/dom, openssl, gd, curl); `ufw allow 22,80,443` + `ufw enable`; SSH `PasswordAuthentication no`; FPM `upload_max_filesize = 6M`, `post_max_size = 8M`; `php artisan optimize`; cron `backup-files.sh`; salinan luar VPS terenkripsi (contoh `gpg --symmetric` lalu `rclone`/`scp`); uji restore DB **dan** lampiran (cocokkan hash `record_attachments`); `/up` kini cek DB untuk uptime monitor; signing APK lewat env `INOFARM_RELEASE_*` dan catatan `GRADLE_USER_HOME` di `build-android.ps1`; pindah HP dari APK debug (kirim semua draf dulu, ID paket berbeda); pilihan database baru vs membawa data lama yang dibersihkan di salinan.
- [ ] **Step 4:** `python scripts/check-finance-context.py` → exit 0 (perbaiki tautan rusak yang ada di worktree ini).
- [ ] **Step 5:** Commit: "Tambah backup lampiran dan perbarui runbook VPS".

### Task 10: Verifikasi penuh, bukti, commit, push, dan PR

**Files:**
- Create: `docs/context/SIAP_DEPLOY_VPS_EVIDENCE_20261218.md`
- Modify: `CLAUDE.md` (satu paragraf di atas), `README.md` bagian "Setelah pull dari main" bila perlu menyebut migration 31

- [ ] **Step 1:** Ulang semua: `composer audit --locked --no-dev` (0 high), `./scripts/test-backend.ps1`, JVM + lint, kontrak, context checker. Catat angka.
- [ ] **Step 2: Emulator** `Inofarm_Botanical_API30` terhadap `php -S` + `inofarm_test`: buat penjualan DP tanggal bulan lalu → Beranda kas bulan lalu = DP; Catat pelunasan hari ini → kas bulan ini = sisa, kas bulan lalu tetap; detail menampilkan DP dan Pelunasan; tutup musim dengan satu penjualan belum lunas → Tutup nonaktif dan alasan terbaca; sesudah lunas → tutup berhasil. Bandingkan layar dengan SQL (`sales.paid_at`, `settled_at`, `down_payment`) dan CSV cash flow. Huruf 2,0 dan 360 dp untuk dua layar yang berubah. Matikan emulator.
- [ ] **Step 3:** Tulis bukti (apa diuji, hasil, batas: belum VPS nyata, belum HP fisik, migration 31 belum diterapkan ke `inofarm_finance_local`) dan paragraf `CLAUDE.md`.
- [ ] **Step 4:** Commit sisa perubahan task ini (`git status` bersih kecuali file yang sengaja tidak di-stage).
- [ ] **Step 5:** `git fetch github`; bila `github/main` maju sejak Task 1, `git merge github/main` ke branch ini (tanpa rebase/force), selesaikan konflik, ulang tes backend + JVM.
- [ ] **Step 6:** `git push -u github siap-deploy-vps`.
- [ ] **Step 7:** `gh pr create --base main --head siap-deploy-vps` dengan judul "Siap deploy VPS: dependensi, kas DP, tutup musim, backup lampiran" dan isi: ringkasan per task, angka tes sebelum/sesudah, hasil emulator vs SQL, yang belum diuji, dan langkah pemilik sesudah merge (backup → `php artisan migrate` → pasang APK baru). Laporkan URL PR. **Jangan merge.**
