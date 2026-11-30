# Musim kebun Fase 2: penjualan lintas GH, laporan per musim kebun, salinan beku — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Satu penjualan bisa berisi baris dari beberapa GH dalam satu musim kebun. Keuangan, Excel, ringkasan panen dan biaya standar dihitung per musim kebun. Menutup musim menyimpan salinan beku yang tidak berubah.

**Architecture:** Migration 26 membuat `sales.greenhouse_id`/`season_id` nullable dan menambah `sales.farm_season_id`, `sale_lines.greenhouse_id`, `season_cost_sheets.farm_season_id`, `change_feed.greenhouse_id` nullable, serta tabel `farm_season_archives`. Penjualan satu GH tetap mengisi `greenhouse_id`/`season_id` seperti sekarang (Android lama dan feed per GH tetap jalan). Penjualan lintas GH mengosongkan keduanya dan masuk feed tingkat kebun (`greenhouse_id` null, audience `manager`). Semua angka "per GH" dan "per keanggotaan" dibaca dari `sale_lines` lewat satu helper `SaleShares`.

**Tech Stack:** PHP 8 / Laravel 13, BCMath, PHPUnit dengan MySQL `inofarm_test`, `SeasonWorkbook` (xlsx buatan sendiri), OpenAPI.

**Spec:** [docs/superpowers/specs/2026-11-30-musim-kebun-design.md](../specs/2026-11-30-musim-kebun-design.md)

**Prasyarat:** Fase 1 sudah di-merge ([rencana Fase 1](2026-11-30-musim-kebun-fase-1-backend.md)). Rencana ini memakai `FarmSeasonService` (`publicRow`, `mutate`, aksi `close`/`reopen`), `FarmSeasonMigration::nameKey`, entri `feed` di `MutationLedger::run`, dan `seasons.farm_season_id`. Kalau nama di Fase 1 ternyata berbeda, ikuti nama yang ada di kode, bukan nama di sini, lalu catat bedanya di pesan commit.

## Global Constraints

- Semua aturan Global Constraints Fase 1 tetap berlaku (migration additive kecuali kolom dijadikan nullable, tes hanya `inofarm_test`, pengelola saja, envelope v2, pesan Indonesia tanpa em dash).
- Tidak ada laba, R/C, B/C, BEP atau "Penerimaan (TR)" di respons baru (keputusan 25 November 2026).
- Uang: total transaksi HALF_UP sekali sesudah penjumlahan presisi penuh. Pembagian per GH: jumlahkan `sale_lines.exact_amount` per GH, lalu HALF_UP sekali per GH. Total musim tetap dari `sales.total_amount`. Selisih pembulatan antar-GH (paling banyak Rp 0,01 per GH) dibiarkan dan dijelaskan di tes.
- Penjualan lintas GH disimpan **atomik**: satu baris gagal (stok kurang, GH bukan anggota, keanggotaan tertutup) membatalkan seluruh penjualan.
- Musim kebun tertutup: penjualan baru, koreksi dan batal ditolak (`season_closed`), sama seperti musim GH tertutup sekarang.
- Payload penjualan lama (`season_id` + `lines`/`items`) tetap diterima dan hasilnya sama persis dengan sebelum fase ini.
- Parameter laporan lama (`reports/season-overview?sequence=`, `reports/season-export?sequence=`, `season-cost-sheets?sequence=`) tetap bekerja sampai Fase 4 selesai. Parameter baru: `farm_season_id`.
- Salinan beku (`farm_season_archives`) tidak pernah diubah atau dihapus oleh kode mana pun.

## Review Focus

1. **Stok GH2 kurang, padahal stok GH1 cukup.** Seluruh penjualan ditolak 422 `harvest_exceeded` dengan `reasons` yang menyebut baris GH2. Tidak ada `sold_weight_kg` yang berubah di GH1. Tes di Task 3.
2. **Koreksi yang memindahkan baris dari GH1 ke GH2.** Stok GH1 kembali, stok GH2 berkurang, dan `harvest_balance` terbit di feed kedua GH. Tes di Task 3.
3. **Kas Beranda dan cash flow per GH sesudah ada penjualan lintas GH.** Kas "semua GH" sama dengan jumlah `sales.total_amount`. Kas GH1 hanya memuat bagian GH1 dari baris. Penjualan itu tidak hilang hanya karena `sales.greenhouse_id` null. Tes di Task 4.
4. **Musim dibuka lagi, lalu penjualan dikoreksi.** Salinan beku penutupan pertama tidak berubah (hash sama). Penutupan kedua membuat salinan baru dengan angka baru. Tes di Task 7.
5. **HP pekerja tidak pernah menerima penjualan lintas GH**, karena baris feed tingkat kebun hanya untuk pengelola. Tes di Task 5.

---

## File Structure

| Berkas | Tanggung jawab |
|---|---|
| `backend/database/migrations/2026_12_01_000026_farm_season_finance.php` (baru) | Schema keuangan musim kebun + panggil backfill |
| `backend/app/Domain/Finance/FarmSeasonFinanceMigration.php` (baru) | Backfill lembar biaya, `sales.farm_season_id`, `sale_lines.greenhouse_id` |
| `backend/app/Domain/Finance/SaleShares.php` (baru) | Bagian penjualan per GH dan per keanggotaan dari `sale_lines` |
| `backend/app/Domain/Finance/SaleService.php`, `SaleAllocator.php`, `backend/app/Http/Controllers/V2/SaleController.php` | Penjualan per musim kebun |
| `backend/app/Domain/Sync/MutationLedger.php`, `backend/app/Http/Controllers/V2/ChangeFeedController.php` | Feed tingkat kebun |
| `backend/app/Domain/Finance/SeasonCostSheetService.php`, `SeasonReportSources.php` | Lembar biaya per musim kebun |
| `backend/app/Domain/Finance/SeasonOverview.php`, `SeasonExport.php`, `backend/app/Http/Controllers/V2/FieldReportController.php` | Keuangan dan Excel per musim kebun |
| `backend/app/Domain/Cultivation/ManagerHome.php`, `backend/app/Domain/Finance/FieldReports.php` | Kas dan cash flow memakai `SaleShares` |
| `backend/app/Domain/Cultivation/FarmSeasonHarvestSummary.php` (baru) | Ringkasan panen per musim kebun |
| `backend/app/Domain/Cultivation/FarmSeasonArchive.php` (baru) | Close-check, salinan beku, Excel arsip |
| `backend/app/Http/Controllers/V2/FarmSeasonController.php`, `backend/routes/api_v2.php` | Route baru |
| `backend/tests/Feature/FarmSeasonFinanceBackfillTest.php`, `FarmSeasonSaleTest.php`, `FarmSeasonReportTest.php`, `FarmSeasonArchiveTest.php` (baru) | Tes |
| `contracts/v2/openapi.json`, `contracts/v2/schemas/` | Kontrak |

---

### Task 1: Migration 26 dan backfill keuangan

**Files:**
- Create: `backend/database/migrations/2026_12_01_000026_farm_season_finance.php`
- Create: `backend/app/Domain/Finance/FarmSeasonFinanceMigration.php`
- Test: `backend/tests/Feature/FarmSeasonFinanceBackfillTest.php`

**Interfaces:**
- Produces (schema):
  - `season_cost_sheets.farm_season_id` uuid null unique FK `farm_seasons`; `season_cost_sheets.sequence` menjadi nullable (unique tetap).
  - `sales.farm_season_id` uuid null FK + index `(farm_season_id, paid_at)`; `sales.greenhouse_id` dan `sales.season_id` menjadi nullable.
  - `sale_lines.greenhouse_id` uuid null FK `greenhouses` + index `(greenhouse_id, active)`.
  - `change_feed.greenhouse_id` menjadi nullable.
  - `farm_season_archives`: `id` uuid PK, `farm_season_id` FK, `closed_version` unsigned int, `snapshot` json, `snapshot_hash` char(64), `closed_by` FK `users.id`, `closed_at` timestamp(6), unique `(farm_season_id, closed_version)`.
- Produces: `FarmSeasonFinanceMigration::backfill(): void`.

- [ ] **Step 1: Tulis tes yang gagal**

```php
public function test_sheet_of_number_n_moves_to_the_farm_season_made_from_number_n(): void
// dua GH dengan seasons sequence 1 (farm season "Musim 1" hasil backfill Fase 1), lembar biaya sequence 1 diisi
// set season_cost_sheets.farm_season_id = null, sales.farm_season_id = null, sale_lines.greenhouse_id = null, lalu backfill()
$this->assertSame($musim1Id, DB::table('season_cost_sheets')->where('sequence', 1)->value('farm_season_id'));

public function test_sales_and_lines_get_farm_season_and_greenhouse(): void
// satu penjualan lama di GH A
$this->assertSame($musim1Id, DB::table('sales')->where('id', $saleId)->value('farm_season_id'));
$this->assertSame($ghA, DB::table('sale_lines')->where('sale_id', $saleId)->value('greenhouse_id'));

public function test_totals_per_number_equal_totals_per_farm_season(): void
// SUM(sales.total_amount) per seasons.sequence sebelum backfill == SUM per farm_season_id sesudah backfill

public function test_backfill_runs_twice_without_changes(): void
```

Aturan lembar: lembar dengan `sequence` n dipasang ke musim kebun yang memuat keanggotaan bernomor n dengan `seasons.created_at` paling awal (urutan kedua: `seasons.id`). Musim kebun lain tidak mendapat lembar di backfill; lembarnya dibuat saat pertama dibaca (Task 2).

- [ ] **Step 2: Jalankan tes, pastikan gagal**

Run (dari `backend/`): `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonFinanceBackfillTest.php`
Expected: FAIL, kolom `farm_season_id` belum ada di `season_cost_sheets`.

- [ ] **Step 3: Tulis migration dan backfill**

Kolom dijadikan nullable dengan `->nullable()->change()` (Laravel 13 mendukung tanpa doctrine/dbal). FK yang ada dipertahankan. `down()` melempar `LogicException` seperti migration lain.

- [ ] **Step 4: Jalankan tes backfill dan tes Fase 1**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonFinanceBackfillTest.php`
Expected: 4 PASS.
Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonTest.php`
Expected: semua PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/database/migrations/2026_12_01_000026_farm_season_finance.php backend/app/Domain/Finance/FarmSeasonFinanceMigration.php backend/tests/Feature/FarmSeasonFinanceBackfillTest.php
git commit -m "feat(musim): schema keuangan musim kebun dan backfill"
```

---

### Task 2: Lembar biaya standar per musim kebun

**Files:**
- Modify: `backend/app/Domain/Finance/SeasonCostSheetService.php`
- Modify: `backend/app/Http/Controllers/V2/SeasonCostSheetController.php`
- Modify: `backend/app/Domain/Finance/SeasonReportSources.php:121-139`
- Test: `backend/tests/Feature/FinanceStandardCostTest.php` (tes baru ditambahkan, tes lama tetap)

**Interfaces:**
- Consumes: `season_cost_sheets.farm_season_id` (Task 1).
- Produces:
  - `SeasonCostSheetService::ensureForFarmSeason(string $farmSeasonId, User $actor): object`. Bila belum ada, buat lembar dengan menyalin baris lembar musim kebun sebelumnya (urut `start_date`, lalu `name`), atau 7 baris wajib kosong dari `StandardCostCatalog` bila tidak ada sebelumnya. `sequence` lembar baru null.
  - `publicSheet` menambah `farm_season_id` dan `farm_season_name`. Untuk lembar musim kebun: `greenhouse_count` = jumlah keanggotaan (GH aktif ataupun nonaktif), `locked` = musim kebun `closed`, `open_greenhouse_names`/`closed_greenhouse_names` dari keanggotaan.
  - `GET season-cost-sheets?farm_season_id=` mengembalikan satu lembar dalam `data` (array satu elemen, bentuk sama dengan `?sequence=`).
  - `SeasonReportSources`: musim GH dengan `farm_season_id` memakai lembar `ensureForFarmSeason`; `ref` menambah `farm_season_id`.

- [ ] **Step 1: Tulis tes yang gagal**

```php
public function test_farm_season_sheet_counts_every_member_greenhouse(): void
// musim kebun dengan 3 GH (satu dinonaktifkan sesudah ikut) -> greenhouse_count 3

public function test_new_farm_season_copies_previous_sheet_lines(): void
// lembar musim kebun A diisi INOFARM; buat musim kebun B dengan start_date lebih baru -> lembar B berisi nama dan amount yang sama

public function test_closed_farm_season_sheet_is_locked(): void
// tutup musim kebun lewat API -> PATCH lembar -> 422 seperti aturan locked yang ada

public function test_season_report_uses_farm_season_sheet(): void
// preview laporan musim GH anggota memakai totals lembar musim kebunnya
```

- [ ] **Step 2: Jalankan, pastikan gagal**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FinanceStandardCostTest.php`
Expected: 4 tes baru FAIL.

- [ ] **Step 3: Implementasi** sesuai Interfaces. Aturan kunci lembar per nomor yang lama tetap berlaku untuk lembar yang masih dibaca lewat `?sequence=`.

- [ ] **Step 4: Jalankan, pastikan lulus**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FinanceStandardCostTest.php tests/Feature/FinanceSeasonReportTest.php`
Expected: semua PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/app/Domain/Finance/SeasonCostSheetService.php backend/app/Http/Controllers/V2/SeasonCostSheetController.php backend/app/Domain/Finance/SeasonReportSources.php backend/tests/Feature/FinanceStandardCostTest.php
git commit -m "feat(musim): biaya standar per musim kebun"
```

---

### Task 3: Penjualan per musim kebun dengan baris per GH

**Files:**
- Create: `backend/app/Domain/Finance/SaleShares.php`
- Modify: `backend/app/Domain/Finance/SaleService.php`, `SaleAllocator.php`
- Modify: `backend/app/Http/Controllers/V2/SaleController.php:36-53` (validasi) dan `index` (filter)
- Test: `backend/tests/Feature/FarmSeasonSaleTest.php`

**Interfaces:**
- Consumes: `seasons.farm_season_id`, `sales.farm_season_id`, `sale_lines.greenhouse_id` (Task 1).
- Produces:
  - Payload create/update penjualan: tepat satu dari `farm_season_id` atau `season_id` (`required_without`/`prohibits`). Baris `lines[]` tidak berubah bentuknya; `planting_group_id` boleh dari GH mana pun yang menjadi anggota musim kebun itu.
  - `SaleAllocator::allocate(array $seasonIds, array $lines, Collection $oldAllocations): array`. Parameter pertama menjadi daftar id keanggotaan yang diizinkan (pemanggil lama mengirim `[$seasonId]`). Pesan untuk baris di luar daftar: `Baris berasal dari greenhouse yang bukan anggota musim ini.`
  - Kolom `sales` hasil simpan: `farm_season_id` selalu terisi. Bila semua baris berasal dari satu keanggotaan, `greenhouse_id` dan `season_id` diisi keanggotaan itu. Bila lebih dari satu, keduanya null dan `season_name` diisi nama musim kebun.
  - `sale_lines.greenhouse_id` selalu diisi server.
  - `SaleService::publicRow` menambah `farm_season_id`, `farm_season_name`, dan setiap baris menambah `greenhouse_id` serta `greenhouse_name`.
  - Hasil `execute` untuk penjualan lintas GH: `greenhouse_id => null`, `farm_feed => true` (dipakai Task 5).
  - `HarvestBalance::publish` dipanggil dengan GH milik `harvest_items` yang tersentuh (bukan GH penjualan).
  - `SaleShares::bySeason(array $saleIds): array<string seasonId, array{amount: string, kg: string}>` dan `SaleShares::byGreenhouse(Builder $sales): array<string ghId, array{amount, kg, count}>`. `amount` = HALF_UP sekali dari jumlah `exact_amount` baris aktif; `kg` jumlah `quantity_kg`; `count` = jumlah penjualan berbeda.
  - `GET sales?farm_season_id=` menyaring per musim kebun.

- [ ] **Step 1: Tulis tes yang gagal**

Fixture: musim kebun dengan GH1 dan GH2, masing-masing kelompok "Golden" dan panen Layak (GH1 9,5 kg; GH2 14,2 kg). Helper `sale(array $lines)` membuat envelope `sale` dengan `farm_season_id`, `paid_at` hari ini WIB, `payment_status` paid, pembeli retail.

```php
public function test_one_sale_takes_stock_from_two_greenhouses(): void
$data = $this->postJson('/api/v2/sales', $this->sale([[gh1Group, layak, '8'], [gh2Group, layak, '10']]))->assertCreated()->json('data');
$this->assertNull($data['greenhouse_id']);
$this->assertSame($farmId, $data['farm_season_id']);
$this->assertSame(['8.000000', '10.000000'], [sold weight GH1 item, sold weight GH2 item]);
$this->assertEqualsCanonicalizing([$gh1, $gh2], array_column($data['lines'], 'greenhouse_id'));

public function test_short_stock_in_one_greenhouse_rejects_the_whole_sale(): void
// GH1 8 kg (cukup), GH2 20 kg (stok 14,2)
->assertStatus(422)->assertJsonPath('code', 'harvest_exceeded');
// sold_weight_kg GH1 tetap 0, tidak ada baris sales

public function test_single_greenhouse_sale_keeps_greenhouse_and_season(): void
// semua baris dari GH1 -> greenhouse_id GH1, season_id keanggotaan GH1, feed baris 'sale' greenhouse GH1

public function test_line_from_a_greenhouse_outside_the_season_is_rejected(): void
// kelompok dari GH3 yang ikut musim kebun lain -> 422

public function test_correction_moves_a_line_to_another_greenhouse(): void
// update: baris GH1 8 kg diganti GH2 8 kg -> GH1 sold 0, GH2 sold 8; harvest_balance terbit untuk GH1 dan GH2

public function test_cancel_releases_stock_in_both_greenhouses(): void

public function test_closed_member_rejects_new_sale(): void
// tutup musim kebun -> 422 season_closed

public function test_legacy_season_payload_behaves_as_before(): void
// payload season_id + lines -> 201, greenhouse_id terisi, farm_season_id = musim kebun keanggotaan itu
```

- [ ] **Step 2: Jalankan, pastikan gagal**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonSaleTest.php`
Expected: FAIL (validasi menolak `farm_season_id`).

- [ ] **Step 3: Implementasi** sesuai Interfaces. Kunci baris `seasons` anggota yang dipakai (`orderBy('id')->lockForUpdate()`) sebelum alokasi. Setiap keanggotaan yang dipakai harus `open` dan GH-nya aktif. Pada update, `farm_season_id` tidak boleh berubah (`Musim penjualan tidak dapat dipindah.`).

- [ ] **Step 4: Jalankan tes penjualan baru dan lama**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonSaleTest.php tests/Feature/FinanceSaleTest.php tests/Feature/FinanceSaleLinesTest.php tests/Feature/FinanceBuyerGradeTest.php`
Expected: semua PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/app/Domain/Finance/SaleShares.php backend/app/Domain/Finance/SaleService.php backend/app/Domain/Finance/SaleAllocator.php backend/app/Http/Controllers/V2/SaleController.php backend/tests/Feature/FarmSeasonSaleTest.php
git commit -m "feat(musim): penjualan per musim kebun dengan baris per greenhouse"
```

---

### Task 4: Kas Beranda dan cash flow memakai bagian per GH

**Files:**
- Modify: `backend/app/Domain/Cultivation/ManagerHome.php:253-267`
- Modify: `backend/app/Domain/Finance/FieldReports.php:94` (dan tempat lain di berkas itu yang memfilter `sales.greenhouse_id`)
- Modify: `backend/app/Domain/Finance/SeasonReportSources.php` (pendapatan per musim GH)
- Test: `backend/tests/Feature/FarmSeasonSaleTest.php`

**Interfaces:**
- Consumes: `SaleShares` (Task 3).
- Produces: aturan baca yang sama di tiga tempat. Tanpa filter GH (semua GH yang terlihat): jumlahkan `sales.total_amount` untuk penjualan aktif lunas yang punya **setidaknya satu baris** di GH yang terlihat. Dengan filter satu GH: pakai `SaleShares::byGreenhouse`. Pendapatan laporan musim GH memakai `SaleShares::bySeason` untuk keanggotaan itu.

- [ ] **Step 1: Tulis tes yang gagal**

```php
public function test_home_cash_counts_cross_greenhouse_sale_once(): void
// penjualan lintas GH Rp 450.000 (GH1 Rp 200.000, GH2 Rp 250.000)
// GET manager-home (semua) -> receipts.amount '450000.00', receipts.records 1
// GET manager-home?greenhouse_id=GH1 -> receipts.amount '200000.00'

public function test_cash_flow_by_greenhouse_uses_line_shares(): void
// GET reports/cash-flow?greenhouse_id=GH2 -> pemasukan bulan ini '250000.00'

public function test_season_report_of_member_includes_its_share(): void
// preview laporan musim keanggotaan GH2 -> sales amount '250000.00'
```

- [ ] **Step 2: Jalankan, pastikan gagal**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonSaleTest.php`
Expected: 3 tes baru FAIL (penjualan lintas GH tidak terbaca).

- [ ] **Step 3: Implementasi** sesuai Interfaces. Nama parameter query di `ManagerHome` dan `FieldReports` tidak berubah.

- [ ] **Step 4: Jalankan tes terkait**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonSaleTest.php tests/Feature/ManagerHomeTest.php tests/Feature/FinanceIncomeReportTest.php tests/Feature/FinanceSeasonReportTest.php`
Expected: semua PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/app/Domain/Cultivation/ManagerHome.php backend/app/Domain/Finance/FieldReports.php backend/app/Domain/Finance/SeasonReportSources.php backend/tests/Feature/FarmSeasonSaleTest.php
git commit -m "fix(musim): kas dan laporan membaca bagian penjualan per greenhouse"
```

---

### Task 5: Feed tingkat kebun untuk pengelola

**Files:**
- Modify: `backend/app/Domain/Sync/MutationLedger.php`
- Modify: `backend/app/Http/Controllers/V2/ChangeFeedController.php:46`
- Test: `backend/tests/Feature/FarmSeasonSaleTest.php`

**Interfaces:**
- Consumes: `change_feed.greenhouse_id` nullable (Task 1), `farm_feed => true` dari `SaleService` (Task 3).
- Produces: bila `$change['greenhouse_id'] === null` dan `$change['farm_feed'] ?? false`, ledger menyisipkan baris feed dengan `greenhouse_id` null dan `audience` `manager`. `ChangeFeedController` untuk peran `manager` mengambil `whereIn('greenhouse_id', $ids)->orWhere(fn ($q) => $q->whereNull('greenhouse_id')->where('audience', 'manager'))` dalam rentang sequence yang sama. Respons feed memuat `greenhouse_id: null` untuk baris itu. Lembar biaya dan pembeli tetap tidak masuk feed (perilaku lama).

- [ ] **Step 1: Tulis tes yang gagal**

```php
public function test_manager_pulls_cross_greenhouse_sale_and_worker_does_not(): void
// manager: GET sync/changes -> ada entity_type 'sale' dengan greenhouse_id null dan data.farm_season_id
// worker: GET sync/changes?activity_reviews=1 -> tidak ada entity_type 'sale'
```

- [ ] **Step 2: Jalankan, pastikan gagal.** Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit --filter test_manager_pulls_cross_greenhouse_sale tests/Feature/FarmSeasonSaleTest.php`. Expected: FAIL.

- [ ] **Step 3: Implementasi** sesuai Interfaces. Kunci cakupan (`scopeKey`) untuk pengelola ditambah penanda `|farm` supaya cursor lama diputar ulang sekali dan baris tingkat kebun yang lebih tua ikut terkirim.

- [ ] **Step 4: Jalankan tes feed dan sinkronisasi**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonSaleTest.php tests/Feature/FinanceActivitySyncTest.php tests/Feature/FinanceSyncProfileTest.php tests/Feature/WorkerSyncClientFlagsTest.php`
Expected: semua PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/app/Domain/Sync/MutationLedger.php backend/app/Http/Controllers/V2/ChangeFeedController.php backend/tests/Feature/FarmSeasonSaleTest.php
git commit -m "feat(sync): feed tingkat kebun untuk penjualan lintas greenhouse"
```

---

### Task 6: Keuangan, Excel dan ringkasan panen per musim kebun

**Files:**
- Modify: `backend/app/Domain/Finance/SeasonOverview.php`, `SeasonExport.php`
- Modify: `backend/app/Http/Controllers/V2/FieldReportController.php:39-58`
- Create: `backend/app/Domain/Cultivation/FarmSeasonHarvestSummary.php`
- Modify: `backend/app/Http/Controllers/V2/FarmSeasonController.php`, `backend/routes/api_v2.php`
- Test: `backend/tests/Feature/FarmSeasonReportTest.php`

**Interfaces:**
- Consumes: `SaleShares`, `ensureForFarmSeason`.
- Produces:
  - `GET reports/season-overview?farm_season_id=<uuid>` atau `?view=farm` (pilih otomatis: musim berjalan dengan `start_date` terbaru, lalu musim tertutup terbaru). Respons: `farm_seasons[]` (`id, name, start_date, status` `running|closed`, `greenhouse_count, fc, vc, tc, sales_amount, sales_kg`) dan `selected` (`farm_season_id, name, date_range, cost_sheet, sales{amount,kg,count,by_type}, by_greenhouse[] {greenhouse_id, name, active, amount, kg, count}, weekly[]`). Bentuk `cost_sheet`, `sales` dan `weekly` sama dengan respons per nomor sekarang. `by_greenhouse` memakai `SaleShares::byGreenhouse`. TC musim = TC per GH × jumlah keanggotaan.
  - `SeasonOverview::buildFarm(User $actor, ?string $farmSeasonId): array`. Fungsi lama `build(User, ?int)` tidak diubah.
  - `GET reports/season-export?farm_season_id=<uuid>|all&parts=`. Kolom pertama lembar Excel berisi nama musim kebun, bukan nomor. Urutan "semua": `start_date` terlama dulu. Nama berkas `inofarm-keuangan-<slug nama musim>-<YYYYMMDD>.xlsx` (slug: huruf kecil, spasi menjadi `-`, karakter selain `a-z0-9-` dibuang), atau `semua-musim` untuk all.
  - `GET farm-seasons/{id}/harvest-summary`: `totals {saleable_kg, defective_kg, unknown_kg, fruit_count}`, `greenhouses[] {greenhouse_id, name, sowing_dates[], status, saleable_kg, defective_kg, unsold_saleable_kg, varieties[] {name, saleable_kg, defective_kg, fruit_count}}`. Kualitas memakai `QualityGradeCatalog`; panen batal tidak dihitung; `fruit_count` null bila semua baris kosong.

- [ ] **Step 1: Tulis tes yang gagal**

```php
public function test_overview_by_farm_season_matches_line_shares(): void
// penjualan lintas GH Rp 450.000 + penjualan GH1 Rp 100.000
// selected.sales.amount '550000.00'; by_greenhouse GH1 '300000.00', GH2 '250000.00'

public function test_tc_multiplies_by_member_count(): void
// lembar FC 3.000.000 VC 5.000.000, 3 anggota -> selected.cost_sheet.farm.tc '24000000.00'

public function test_old_sequence_overview_unchanged(): void
// GET reports/season-overview?sequence=1 -> bentuk lama (sequences, selected.sequence)

public function test_export_by_farm_season_names_the_season(): void
// xlsx dibuka dengan ZipArchive; sel A2 lembar Daftar penjualan = 'Musim Akhir 2026'

public function test_harvest_summary_splits_quality_per_greenhouse_and_variety(): void
// GH1 Golden Layak 9,5 + Cacat 0,7; Inthanon Layak 7,5 + Cacat 0,7 -> GH1 saleable '17.000000', defective '1.400000'
// unsold_saleable_kg mengurangi penjualan
```

- [ ] **Step 2: Jalankan, pastikan gagal.** Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonReportTest.php`. Expected: FAIL.

- [ ] **Step 3: Implementasi** sesuai Interfaces.

- [ ] **Step 4: Jalankan tes laporan**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonReportTest.php tests/Feature/FinanceSeasonOverviewTest.php tests/Feature/FinanceSeasonExportTest.php`
Expected: semua PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/app/Domain/Finance/SeasonOverview.php backend/app/Domain/Finance/SeasonExport.php backend/app/Http/Controllers/V2/FieldReportController.php backend/app/Domain/Cultivation/FarmSeasonHarvestSummary.php backend/app/Http/Controllers/V2/FarmSeasonController.php backend/routes/api_v2.php backend/tests/Feature/FarmSeasonReportTest.php
git commit -m "feat(musim): keuangan, Excel dan ringkasan panen per musim kebun"
```

---

### Task 7: Close-check dan salinan beku saat tutup musim

**Files:**
- Create: `backend/app/Domain/Cultivation/FarmSeasonArchive.php`
- Modify: `backend/app/Domain/Cultivation/FarmSeasonService.php` (aksi `close`)
- Modify: `backend/app/Http/Controllers/V2/FarmSeasonController.php`, `backend/routes/api_v2.php`
- Test: `backend/tests/Feature/FarmSeasonArchiveTest.php`

**Interfaces:**
- Consumes: `buildFarm`, `FarmSeasonHarvestSummary`, `SeasonWorkbook::render`.
- Produces:
  - `GET farm-seasons/{id}/close-check`: `unfinished_greenhouses[] {greenhouse_id, name, open_groups}` (kelompok aktif tanpa `harvest_completion`), `unsold[] {greenhouse_id, name, saleable_kg}` (hanya yang > 0), `running_periods[] {greenhouse_id, name}`. Hanya baca.
  - `FarmSeasonArchive::snapshot(string $farmSeasonId, User $actor): array` berisi `farm_season {id, name, start_date, closed_at, closed_by_name, notes}`, `greenhouses[] {id, name, groups[] {variety_name, sowing_date, population}}`, `harvest` (= harvest-summary), `finance` (= `buildFarm(...)['selected']`), `activities[] {greenhouse_id, type, count}` (kegiatan aktif per jenis), `warnings` (= close-check saat itu), `close_notes`.
  - Penutupan lewat route lama (`mirrorLegacyStatus` dengan status `closed`, Fase 1) juga menulis arsip dengan cara yang sama.
  - Aksi `close` (Fase 1) menulis satu baris `farm_season_archives` di transaksi yang sama: `closed_version` = versi musim kebun sesudah ditutup, `snapshot_hash` = `CanonicalJson::hash($snapshot)`.
  - `GET farm-seasons/{id}/archives`: daftar `{id, closed_version, closed_at, closed_by_name, snapshot_hash}` terbaru dulu.
  - `GET farm-season-archives/{id}`: `{id, farm_season_id, closed_version, closed_at, snapshot_hash, snapshot}`.
  - `GET farm-season-archives/{id}/xlsx`: tiga lembar (Ringkasan per GH, Panen per varietas, Daftar penjualan) dibangun dari `snapshot` saja. Header `X-Content-SHA256` seperti `season-export`.

- [ ] **Step 1: Tulis tes yang gagal**

```php
public function test_close_check_lists_unfinished_and_unsold(): void
public function test_close_writes_one_archive_with_matching_hash(): void
// sesudah close: 1 baris; hash == CanonicalJson::hash(snapshot)
public function test_archive_is_unchanged_after_reopen_and_correction(): void
// close -> reopen -> koreksi penjualan -> close lagi: arsip pertama hash dan isi sama, arsip kedua punya sales amount baru
public function test_archive_xlsx_reads_only_the_snapshot(): void
// ubah langsung data hidup sesudah arsip dibuat (DB update), unduh xlsx -> angka masih angka snapshot
public function test_worker_cannot_read_archives(): void
// 403
```

- [ ] **Step 2: Jalankan, pastikan gagal.** Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonArchiveTest.php`. Expected: FAIL.

- [ ] **Step 3: Implementasi** sesuai Interfaces. Snapshot dibangun sebelum status anggota diubah menjadi closed, tetapi `closed_at` diisi waktu penutupan.

- [ ] **Step 4: Jalankan tes arsip dan Fase 1**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonArchiveTest.php tests/Feature/FarmSeasonTest.php`
Expected: semua PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/app/Domain/Cultivation/FarmSeasonArchive.php backend/app/Domain/Cultivation/FarmSeasonService.php backend/app/Http/Controllers/V2/FarmSeasonController.php backend/routes/api_v2.php backend/tests/Feature/FarmSeasonArchiveTest.php
git commit -m "feat(musim): close-check dan salinan beku saat musim ditutup"
```

---

### Task 8: Kontrak dan pemeriksaan akhir

**Files:**
- Modify: `contracts/v2/openapi.json`, `contracts/v2/schemas/` (schema `sale`, `farm-season-overview`, `farm-season-harvest-summary`, `farm-season-archive`, `farm-season-close-check`), `contracts/v2/README.md`

- [ ] **Step 1:** Run `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/OpenApiParityTest.php`. Expected: FAIL untuk route baru.
- [ ] **Step 2:** Tambah path dan schema. Schema `sale` menandai `greenhouse_id` dan `season_id` nullable, menambah `farm_season_id`, `farm_season_name`, dan `lines[].greenhouse_id`, `lines[].greenhouse_name`. Respons xlsx memakai media type yang sama dengan `season-export`.
- [ ] **Step 3:** Run parity lagi (PASS), lalu dari root repo `./.tools/finance-contracts-venv/Scripts/python.exe scripts/check-finance-contracts.py` (keluar 0).
- [ ] **Step 4:** Run `./scripts/test-backend.ps1`. Expected: semua PASS.
- [ ] **Step 5: Commit**

```bash
git add contracts/v2
git commit -m "docs(kontrak): penjualan dan laporan per musim kebun"
```

## Sesudah fase ini

- Android belum memakai route baru. Android lama tetap berjalan karena payload dan parameter lama dipertahankan.
- `inofarm_finance_local` belum dimigrasi (menunggu Fase 5).
