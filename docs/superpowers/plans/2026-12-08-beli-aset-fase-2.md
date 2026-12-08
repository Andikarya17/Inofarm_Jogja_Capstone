# Beli aset (Fase 2) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (pengguna memilih dikerjakan langsung di sesi ini, tanpa subagent). Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Pengelola mencatat satu aset (satu GH atau Semua GH) dalam satu form "Beli aset"; server membuat pembayaran aset tanpa kategori + aset per GH dalam satu operasi, dan membuat alokasi penyusutan otomatis saat musim ditutup, tanpa mengubah TC/Keuangan.

**Architecture:** Bentuk payload baru pada `POST/PATCH assets` dan `POST assets/{id}/cancel` (tanpa `expense_id`) ditangani `AssetPurchaseService` baru; bentuk lama tetap lewat `AssetService`. Penyusutan otomatis dihitung oleh `DepreciationPerSeason` (murni) dan ditulis oleh `SeasonDepreciation` yang dipanggil dari tutup/buka musim kebun (`FarmSeasonService`) dan tutup/buka musim lama satu GH (`MasterService`); baris baru masuk audit dan feed operasi itu. Android mendapat form "Catat aset" sendiri dan Catat → Uang keluar menawarkan Belanja/biaya atau Beli aset.

**Tech Stack:** Laravel 13 + Query Builder + BCMath, PHPUnit di MySQL `inofarm_test`; Kotlin/Compose, JUnit JVM; JSON Schema + OpenAPI di `contracts/v2`.

**Spec:** `docs/superpowers/specs/2026-12-08-beli-aset-fase-2-design.md` (disetujui). Induk: `docs/superpowers/specs/2026-12-08-alur-keuangan-satu-form-design.md`. Pola acuan Fase 1: `docs/superpowers/plans/2026-12-08-belanja-biaya-fase-1.md`, `backend/app/Domain/Finance/SpendService.php`.

## Global Constraints

- Folder kerja `D:/Semester 7/Capstone 2/inofarm-keuangan`, branch `beli-aset-fase-2`. Jangan menyentuh folder utama (kerja pengguna belum di-commit).
- PHP `.tools/php/php.exe`; PHPUnit dari `backend/`, hanya `inofarm_test`. MySQL `127.0.0.1:3307` harus hidup dulu (bila mati: jalankan bagian MySQL dari `scripts/start-backend-for-studio.ps1` di folder utama). Jangan reset/migrate:fresh/seed/restore database pengguna; jangan PHPUnit bersamaan dengan runner lain.
- Migration additive, nomor **28**. Penerapan ke `inofarm_finance_local` bukan bagian rencana ini (butuh backup + izin pengguna).
- Kontrak lama tetap diterima: pembayaran `asset_acquisition` berkategori, `assets` dengan `expense_id`, `depreciation-allocations` manual. Tes lama tetap lulus tanpa diubah kecuali yang menguji perilaku yang spec ubah.
- Uang string desimal 2 angka, BCMath, tanpa float. Tanggal beli tidak sesudah hari ini (WIB). Nama aset wajib, ≤150, ada karakter non-spasi. Harga > 0; 0 ≤ nilai sisa ≤ harga per GH sesudah dibagi; usia **1–100** tahun (form baru), API lama tetap 1–1000.
- Semua GH = persis semua GH **aktif** (tidak harus ikut musim). Sisa sen harga dan nilai sisa ke GH terakhir menurut nama lalu id (`SpendSplit::shares`). Gagal satu GH = tidak ada yang tersimpan.
- Penyusutan per musim = anggaran tahun aset (`DepreciationMath::year`) ÷ **4**, HALF_UP ke sen, dibatasi sisa anggaran tahun itu dan sisa nilai; tidak dibuat bila hasil 0 atau tanggal tutup sesudah umur aset. Konstanta bernama `DepreciationPerSeason::SEASONS_PER_YEAR = 4`.
- `allocation_basis` otomatis tepat `"Otomatis: tutup <nama musim anggota>"`; `usage_basis` aset baru tepat `"Otomatis: dibeli lewat Catat aset"`; `usage_reference` = id musim anggota; `origin = 'auto'`.
- Angka resmi (lembar biaya, TC, laporan, salinan beku, Keuangan) tidak berubah.
- Android: form pengelola menunggu server (`ManagerDelivery`), Batal / Simpan → Ringkasan (Ubah / Simpan). UI pakai skill `impeccable` + `antislop` (baca `.claude/skills/antislop/SKILL.md`). Bagian layar yang tidak disebut berubah tidak boleh berubah. Emulator hanya `Inofarm_Botanical_API30`, mode terang.
- Commit per task sesudah tesnya lulus; jangan stage `.env`, `local.properties`, `vendor`, `.tools`, log, build. Tidak push tanpa diminta.

## Review Focus

1. **Musim ditutup, dibuka, ditutup lagi** → satu baris penyusutan per aset per musim (diaktifkan ulang, versi naik), tidak dobel. (Task 5 `test_reopen_cancels_and_reclose_reactivates_same_row`.)
2. **Aset lama yang sudah punya alokasi manual** → musim yang sudah dialokasikan manual dilewati; musim lain tetap dibatasi anggaran tahun. (Task 5 `test_manual_allocation_for_same_season_is_skipped`.)
3. **Koreksi harga sesudah ada penyusutan** → ditolak dengan pesan yang menyebut musimnya; nama dan catatan tetap bisa diubah. (Task 4 `test_price_locked_after_depreciation_but_name_editable`.)
4. **Semua GH dengan harga yang tidak habis dibagi** (Rp1.000.000 ke 3 GH, nilai sisa Rp100.000) → 333.333,33/333.333,33/333.333,34 dan 33.333,33/33.333,33/33.333,34. (Task 3 `test_batch_splits_cost_and_residual_with_leftover_to_last`.)
5. **GH dinonaktifkan sesudah aset dicatat lalu musimnya ditutup** → tetap mendapat penyusutan. (Task 5 `test_inactive_member_still_depreciates_on_close`.)

---

## Peta file

Backend baru: `database/migrations/2026_12_09_000028_asset_purchase.php`; `app/Domain/Finance/AssetPurchaseService.php`; `app/Domain/Finance/DepreciationPerSeason.php` (murni); `app/Domain/Finance/SeasonDepreciation.php`; tes `tests/Feature/FinanceAssetPurchaseTest.php`, `tests/Feature/FinanceSeasonDepreciationTest.php`, `tests/Unit/DepreciationPerSeasonTest.php`.

Backend ubah: `app/Http/Controllers/V2/AssetController.php` (`perform`), `app/Domain/Finance/AssetService.php` (tolak ubah/batal baris `origin='auto'`), `app/Domain/Cultivation/FarmSeasonService.php` (`close`, `reopen`), `app/Domain/Cultivation/MasterService.php` (tutup/buka musim lama), `app/Domain/Finance/SeasonCostSheetService.php` (`recorded`).

Kontrak: `contracts/v2/asset-operation.schema.json`, `contracts/v2/fixtures/asset-purchase-operation.json`, `contracts/v2/fixtures/asset-purchase-batch-operation.json`, `contracts/v2/openapi.json`, `contracts/v2/ASSETS.md`, `contracts/v2/STANDARD_COSTS.md`, `scripts/check-finance-contracts.py`.

Android baru (`feature/assets/`): `AssetBuyDraft.kt`, `AssetBuyOptions.kt`, `AssetBuyViewModel.kt`, `AssetBuyScreen.kt`; tes `android/app/src/test/java/com/inofarm/jogja/AssetBuyDraftTest.kt`.

Android ubah: `feature/assets/AssetRepository.kt`, `feature/FinanceRoot.kt`, `FinanceRuntime.kt`, `feature/expenses/FinancialEntryScreen.kt` (Alat keuangan), `feature/admin/Kelola.kt` (baris Kategori biaya), `feature/history/HistoryScreen.kt` + `HistoryRepository.kt` (detail aset, Batalkan semua GH), instrumentasi `androidTest/.../FinanceEntryUiTest.kt`, `FinanceBackendDeviceTest.kt`.

Dokumen: `docs/context/ASSET_FASE_2_EVIDENCE_20261209.md` (baru), `docs/migration/finance-20261029/DECISIONS.md` (Q02 bagian penyusutan), `CLAUDE.md`.

---

### Task 1: Migration 28

**Files:** Create `backend/database/migrations/2026_12_09_000028_asset_purchase.php`; Test `backend/tests/Feature/FinanceAssetPurchaseTest.php`

**Interfaces — Produces:** `expenses.asset_purchase` TINYINT(1) NOT NULL default 0; CHECK `expense_source_shape` diganti menjadi tiga bentuk: (a) berkategori: `category_id NOT NULL AND cost_line_name IS NULL AND asset_purchase = 0`; (b) belanja Fase 1 seperti migration 27 `AND asset_purchase = 0`; (c) `category_id IS NULL AND cost_line_name IS NULL AND payment_kind = 'asset_acquisition' AND asset_purchase = 1`. `assets.entry_batch_id` UUID null + indeks `asset_batch`; `assets.origin` VARCHAR(10) default `'manual'` CHECK `asset_origin` in (`manual`,`auto`); `depreciation_allocations.origin` sama, CHECK `depreciation_origin`. Idempoten (`hasColumn`/`hasCheck` seperti migration 27); `down()` melempar bila ada `asset_purchase = 1` atau `origin = 'auto'`.

- [ ] **Step 1: Tes gagal** `test_migration_28_shapes_and_defaults`: kolom ada; baris lama `asset_purchase = 0`, `origin = 'manual'`; insert pembayaran aset tanpa kategori dengan `asset_purchase = 0` → `QueryException` (CHECK); dengan `asset_purchase = 1` dan `payment_kind = 'operating'` → `QueryException`; `assets.origin = 'x'` → `QueryException`.
- [ ] **Step 2:** `--filter test_migration_28` → FAIL (kolom tidak ada).
- [ ] **Step 3:** Tulis migration.
- [ ] **Step 4:** Tes itu + `FinanceSpendTest` + `FinanceAssetTest` → PASS.
- [ ] **Step 5: Commit** `feat(keuangan): migration 28 untuk beli aset dan penyusutan otomatis`

### Task 2: Hitungan penyusutan per musim (murni)

**Files:** Create `backend/app/Domain/Finance/DepreciationPerSeason.php`; Test `backend/tests/Unit/DepreciationPerSeasonTest.php`

**Interfaces — Produces:** `DepreciationPerSeason::SEASONS_PER_YEAR = 4`; `DepreciationPerSeason::compute(string $cost, string $residual, int $life, string $inService, string $seasonStart, string $closeDate, array $usedByYear, string $usedTotal): ?array` → `null` atau `['usage_year' => int, 'period_start' => 'Y-m-d', 'period_end' => 'Y-m-d', 'amount' => '0.00', 'year_budget' => '0.00', 'formula_version' => string]`. `$closeDate` tanggal WIB; `$usedByYear` = int tahun ⇒ jumlah alokasi aktif lain; `$usedTotal` = jumlah semua alokasi aktif lain.

Aturan (spec): tahun = k pertama dengan `start ≤ closeDate < end` dari `DepreciationMath::year(base, life, k, inService)`; tidak ada (sebelum mulai pakai atau sesudah umur) → null. `amount = min(HALF_UP(budget/4), budget − usedByYear[k], base − usedTotal)`; ≤ 0 → null. `period_start = max(seasonStart, year.start, inService)`, `period_end = min(closeDate, year.end)`; bila `period_end ≤ period_start` → `period_start + 1 hari`.

- [ ] **Step 1: Tes gagal** (aset harga 1.000.000, sisa 200.000, umur 2, mulai pakai 2026-01-01; anggaran tahun 400.000):
  - `test_quarter_of_year_budget`: musim mulai 2026-01-10, tutup 2026-04-01 → usage_year 1, period 2026-01-10..2026-04-01, amount `100000.00`, year_budget `400000.00`.
  - `test_capped_by_year_budget`: usedByYear [1 => '350000.00'] → amount `50000.00`; [1 => '400000.00'] → null.
  - `test_capped_by_remaining_value`: usedTotal `750000.00` di tahun 2 → amount `50000.00`.
  - `test_null_before_in_service_and_after_life`: tutup 2025-12-31 → null; tutup 2028-01-01 → null.
  - `test_half_up_cents`: harga 133.36, sisa 0, umur 1 → budget 133.36, amount `33.34`.
  - `test_zero_length_period_gets_one_day`: musim mulai = tutup = 2026-05-05 → period 2026-05-05..2026-05-06.
  - `test_season_starting_before_year_uses_year_start`: mulai pakai 2026-03-01, musim mulai 2026-02-01, tutup 2026-05-01 → period_start 2026-03-01.
- [ ] **Step 2:** `--filter DepreciationPerSeasonTest` → FAIL.
- [ ] **Step 3:** Implementasi.
- [ ] **Step 4:** → PASS.
- [ ] **Step 5: Commit** `feat(keuangan): hitungan penyusutan per musim`

### Task 3: Catat aset (create satu GH dan Semua GH)

**Files:** Create `backend/app/Domain/Finance/AssetPurchaseService.php`; Modify `backend/app/Http/Controllers/V2/AssetController.php:89-110`; Test `backend/tests/Feature/FinanceAssetPurchaseTest.php`

**Interfaces:**
- Consumes: Task 1; `SpendSplit::shares(string, array): array`; `MutationLedger` `audits`/`feed`; `ExpenseService::writableGreenhouse/publicRow`; `ExpenseBalance::publish`; `AssetService::publicRow`; `EntityIdentity::claim`.
- Produces: `AssetPurchaseService::isPurchasePayload(array $p): bool` (tidak ada `expense_id` dan ada `greenhouse_id`); `AssetPurchaseService::isPurchaseRow(string $assetId): bool` (`origin = 'auto'`); `AssetPurchaseService::mutate(User $actor, array $op): array`.
- Payload create: `greenhouse_id`, `name`, `cost` (total), `residual` (total), `life_years` (int 1–100), `paid_at` (RFC3339 detik+offset, tidak sesudah hari ini), `notes` (present), opsional `entry_batch_id` + `split` = list `{greenhouse_id, asset_id}` (2–20, distinct, memuat entity utama). `in_service_date` = tanggal WIB dari `paid_at`.
- Per GH: pembayaran `payment_kind='asset_acquisition'`, kategori null, `asset_purchase=1`, `amount` = bagian harga, `allocated_amount='0.00'`, `entry_batch_id`; id pembayaran dibuat server (klaim `expense` + `expense_balance`); aset `origin='auto'`, `cost`/`residual` = bagian, `usage_basis` tepat seperti Global Constraints, `entry_batch_id`. Audit+feed pendamping (`expense`, `expense_balance`, aset saudara) audiens `manager`.

- [ ] **Step 1: Tes gagal** (helper: 2–3 GH aktif lewat `context()`/`createMaster`):
  - `test_buy_asset_one_greenhouse_creates_payment_and_asset`: 201; `data.origin` `auto`, `data.expense_id` menunjuk pembayaran `asset_acquisition`, kategori null, `asset_purchase` 1, `amount` = cost; `in_service_date` = tanggal WIB `paid_at` (uji `2026-12-01T23:30:00+07:00` → `2026-12-01`); audit `asset` dan `expense` satu `operation_id`.
  - `test_batch_splits_cost_and_residual_with_leftover_to_last` (Review Focus 4; GH bernama "A","B","C").
  - `test_batch_must_name_all_active_greenhouses`: split tanpa satu GH aktif → 422 code `members_changed` "Daftar greenhouse berubah. Muat ulang form."; tidak ada baris tersimpan.
  - `test_batch_all_or_nothing_when_one_greenhouse_inactive`: satu GH dinonaktifkan langsung di DB → ditolak, nol baris `assets`/`expenses` baru.
  - `test_validation`: residual > cost per GH → 422 `residual`; cost "0" → 422; life_years 0 dan 101 → 422; nama "   " → 422; paid_at besok → 422; `expense_id` + `greenhouse_id` sekaligus → bentuk lama (422 aturan lama).
  - `test_replay_creates_nothing_twice`: POST sama dua kali → JSON identik, satu aset, satu pembayaran.
  - `test_old_shape_still_works`: alur `FinanceAssetTest::prepared` tetap 201.
- [ ] **Step 2:** `--filter FinanceAssetPurchaseTest` → FAIL.
- [ ] **Step 3:** `AssetController::perform`: bila `assets` + create + `isPurchasePayload` atau update/cancel + `isPurchaseRow(id)` → aturan baru (`greenhouse_id` required UUID, `name` `required|string|max:150|regex:/\S/u`, `cost`/`residual` `required|string|max:30`, `life_years` `required|integer|min:1|max:100`, `paid_at` `required|date_format:Y-m-d\TH:i:sP` + `OperationInput::notFuture('Tanggal beli')`, `notes` `present|string|max:2000`, `entry_batch_id`/`split` hanya create, cancel `whole_batch` boolean) dan `AssetPurchaseService`; lainnya tetap.
- [ ] **Step 4:** Implementasi create (urutan seperti `SpendService::create`: validasi → klaim identitas → insert). GH aktif diurutkan seperti `RunningMembership::activeMembers` (nama lalu id, `strcmp`) tetapi dari tabel `greenhouses` aktif dalam akses.
- [ ] **Step 5:** `FinanceAssetPurchaseTest`, `FinanceAssetTest`, `FinanceSpendTest` → PASS.
- [ ] **Step 6: Commit** `feat(keuangan): catat aset satu form, Semua GH dibagi rata`

### Task 4: Koreksi dan batal aset; jaga jalur manual

**Files:** Modify `AssetPurchaseService.php`, `backend/app/Domain/Finance/AssetService.php`; Test `FinanceAssetPurchaseTest.php`

**Interfaces — Produces:** update payload = create tanpa `split`/`entry_batch_id` + `reason` opsional; GH tidak bisa dipindah (422 "Greenhouse tidak dapat dipindah; batalkan lalu catat ulang."). Cancel payload `{reason?, whole_batch?}`.

- [ ] **Step 1: Tes gagal**:
  - `test_correction_updates_asset_and_payment_together`: ubah cost → aset dan pembayaran sama-sama berubah, versi naik, audit keduanya.
  - `test_price_locked_after_depreciation_but_name_editable` (Review Focus 3): buat alokasi aktif (lewat API manual) → ubah cost → `asset_in_use` dengan pesan "Sudah disusutkan di <nama musim>. Untuk mengubah harga, buka kembali musim itu."; ubah nama + notes saja → 200.
  - `test_cancel_blocked_while_depreciated_then_cancels_both`: dengan alokasi aktif → `asset_in_use`; tanpa → aset dan pembayaran `cancelled`, `allocated_amount` tetap 0.
  - `test_whole_batch_cancel_all_or_nothing`: batch 2 GH, satu punya alokasi → seluruh batal ditolak, nol baris berubah; tanpa alokasi → semua dibatalkan dalam satu operasi.
  - `test_manual_api_refuses_auto_rows`: PATCH/cancel `depreciation-allocations` baris `origin='auto'` → 422 "Penyusutan ini ikut musimnya. Buka kembali musimnya untuk membatalkan."; PATCH aset `origin='auto'` dengan bentuk lama (`expense_id`) → 422 "Aset ini diubah lewat Catat aset."
- [ ] **Step 2:** → FAIL.
- [ ] **Step 3:** Implementasi update/cancel; penjaga di `AssetService::allocation` dan `asset` untuk `origin='auto'`.
- [ ] **Step 4:** → PASS (+ `FinanceAssetTest`).
- [ ] **Step 5: Commit** `feat(keuangan): koreksi dan batal aset ikut pembayarannya`

### Task 5: Penyusutan otomatis saat tutup/buka musim

**Files:** Create `backend/app/Domain/Finance/SeasonDepreciation.php`; Modify `backend/app/Domain/Cultivation/FarmSeasonService.php` (`close` ±368, `reopen` ±386), `backend/app/Domain/Cultivation/MasterService.php` (cabang `close`/`reopen` ±131 dan return ±224); Test `backend/tests/Feature/FinanceSeasonDepreciationTest.php`

**Interfaces:**
- Consumes: `DepreciationPerSeason::compute` (Task 2); `AssetService::publicRow`; `EntityIdentity::claim('depreciation_allocation', id)`.
- Produces: `SeasonDepreciation::onClose(User $actor, array $memberSeasons, CarbonImmutable $closedAt): array{audits: list<array>, feed: list<array>}` dan `SeasonDepreciation::onReopen(User $actor, array $memberSeasons): array{audits, feed}`. `$memberSeasons` = baris `seasons` (id, greenhouse_id, name, start_date) yang **masih terbuka** saat `onClose` dipanggil. Bentuk `audits`/`feed` sama dengan `SpendService::companion` (audience `manager`).
- `onClose`: per musim anggota, per aset `record_state='active'` milik GH itu (aktif atau tidak GH-nya), lewati bila ada alokasi `origin='manual'` aktif dengan `season_id` itu; hitung dengan used = alokasi aktif lain aset itu; bila ada baris `origin='auto'` dengan `usage_reference` = id musim → update (aktifkan, angka baru, versi+1) else insert. `recorded_by` = actor, `asset_version` = versi aset.
- `onReopen`: baris `origin='auto'` aktif dengan `season_id` di daftar → `cancelled`, versi+1.
- Panggil `onClose` di `FarmSeasonService::close` **sebelum** `setMemberStatus` dengan semua anggota, dan di `MasterService` sebelum update status untuk cabang `close`; `onReopen` di `FarmSeasonService::reopen` dan cabang `reopen` `MasterService`. Gabungkan hasilnya ke `audits`/`feed` yang dikembalikan ke `MutationLedger`.

- [ ] **Step 1: Tes gagal** (musim kebun 2 GH via `POST farm-seasons`, aset via Task 3, tutup via `POST farm-seasons/{id}/close`):
  - `test_close_creates_quarter_depreciation_per_asset_per_greenhouse`: aset 1.000.000/200.000/2 tahun per GH → tiap GH satu baris `origin='auto'`, amount `100000.00`, basis "Otomatis: tutup <nama musim anggota>", `usage_reference` = id musim; audit `depreciation_allocation` dengan `operation_id` operasi tutup; feed audiens manager.
  - `test_asset_bought_after_close_date_is_skipped`.
  - `test_reopen_cancels_and_reclose_reactivates_same_row` (Review Focus 1): jumlah baris tetap 1, versi 3, aktif.
  - `test_manual_allocation_for_same_season_is_skipped` (Review Focus 2).
  - `test_inactive_member_still_depreciates_on_close` (Review Focus 5).
  - `test_total_never_exceeds_depreciable_value`: tutup–buat musim baru berulang 9 kali melintasi 2 tahun (tanggal musim diatur lewat `start_date`, waktu tutup lewat `Carbon::setTestNow`) → jumlah ≤ 800.000; tahun dengan 3 musim menyisakan 100.000; tidak ada baris sesudah umur habis.
  - `test_legacy_single_greenhouse_close_also_depreciates`: musim lama satu anggota ditutup lewat `PATCH seasons/{id}` action close → satu baris auto.
  - `test_finance_numbers_unchanged`: overview musim kebun, lembar biaya dan isi `farm_season_archives` identik dengan dan tanpa aset (bandingkan dua musim kebun yang sama persis).
- [ ] **Step 2:** → FAIL.
- [ ] **Step 3:** Implementasi + kait.
- [ ] **Step 4:** Suite penuh `scripts/test-backend.ps1` → PASS.
- [ ] **Step 5: Commit** `feat(keuangan): penyusutan otomatis saat musim ditutup`

### Task 6: "Tercatat" untuk baris Biaya penyusutan

**Files:** Modify `backend/app/Domain/Finance/SeasonCostSheetService.php` (`recorded`); Test `backend/tests/Feature/FinanceStandardCostTest.php`

**Interfaces — Produces:** `recorded.lines[<id baris "Biaya penyusutan">]` = jumlah `depreciation_allocations` aktif (auto + manual) yang `season_id`-nya musim anggota musim kebun itu dan GH-nya termasuk GH yang dihitung, ÷ jumlah GH dihitung, HALF_UP 2 desimal (`halfUpDivide`). Tidak ada perubahan bentuk JSON.

- [ ] **Step 1: Tes gagal** `test_recorded_depreciation_on_depreciation_line`: 2 GH, satu aset per GH, tutup → nilai `100000.00`; pembayaran aset tidak muncul di baris mana pun.
- [ ] **Step 2–4:** FAIL → implementasi → PASS.
- [ ] **Step 5: Commit** `feat(keuangan): lembar biaya menampilkan penyusutan tercatat`

### Task 7: Kontrak dan dokumen API

**Files:** `contracts/v2/asset-operation.schema.json` (`oneOf` bentuk lama / bentuk beli / batch), fixture `asset-purchase-operation.json` + `asset-purchase-batch-operation.json`, `openapi.json` (request `assets` + kolom baru `origin`, `entry_batch_id`, `asset_purchase`), `ASSETS.md` (Catat aset, penyusutan otomatis, aturan ÷4, kunci koreksi, kode galat), `STANDARD_COSTS.md` (tercatat penyusutan), `scripts/check-finance-contracts.py` (cek "Asset purchase envelope, split and whole_batch cancel").

- [ ] **Step 1:** Tambah cek di checker → jalankan → FAIL.
- [ ] **Step 2:** Perbarui schema/fixture/OpenAPI/dokumen.
- [ ] **Step 3:** `check-finance-contracts.py` → PASS; PHPUnit kontrak OpenAPI parity → PASS.
- [ ] **Step 4: Commit** `docs(kontrak): payload catat aset dan penyusutan otomatis`

### Task 8: Android — model Catat aset (murni, JVM)

**Files:** Create `feature/assets/AssetBuyDraft.kt`, `feature/assets/AssetBuyOptions.kt`; Test `android/app/src/test/java/com/inofarm/jogja/AssetBuyDraftTest.kt`

**Interfaces — Produces:**
- `data class AssetBuyDraft(id, greenhouseId, allGreenhouses, splitIds: Map<String,String> /* gh → asset id */, entryBatchId, name, cost, residual, lifeYears, notes, date, time, reason, baseVersion: Long?, lockedValues: Boolean)` dengan `validation(): Map<String,String>`, `payload(): JSONObject`, `localJson(): JSONObject` (`_local_form.form = "asset_buy"`), `companion from(id, gh, body, base)`.
- `AssetBuyOptions.eligible(greenhouses: List<JSONObject>): List<Pair<String,String>>` (aktif, urut nama lalu id); `canPickAll(...)` (≥2); `pickAll(draft, eligible)` (id stabil, mirip `SpendOptions.pickAll`); `shares(total: BigDecimal, ids: List<String>): Map<String, BigDecimal>` (pakai ulang `SpendOptions.shares`); `perSeason(cost, residual, life, count): BigDecimal?` = (harga − sisa) ÷ usia ÷ 4 ÷ jumlah GH, HALF_UP 2.
- Pesan galat: `name` "Isi nama aset, maksimal 150 karakter."; `cost` "Isi harga lebih dari nol."; `residual` "Isi nilai sisa, boleh 0, tidak lebih dari harga."; `life` "Isi usia pakai 1–100 tahun."; `paid_at` "Tanggal beli tidak boleh sesudah hari ini."

- [ ] **Step 1: Tes gagal**: validasi tiap galat; `payload` satu GH tanpa `split`; batch memuat `entry_batch_id` + `split` `{greenhouse_id, asset_id}` termasuk id draf; nilai sisa per GH sesudah dibagi > harga per GH → galat `residual`; `perSeason("1000000","200000",2,1)` = `100000.00`; `from` membaca local form dan baris server (null → "").
- [ ] **Step 2–4:** FAIL → implementasi → PASS (`:app:testDebugUnitTest --tests '*AssetBuyDraftTest*'`).
- [ ] **Step 5: Commit** `feat(android): model catat aset`

### Task 9: Android — form Catat aset dan pilihan Uang keluar

**Files:** Create `feature/assets/AssetBuyViewModel.kt`, `feature/assets/AssetBuyScreen.kt`; Modify `feature/assets/AssetRepository.kt` (`saveBuy`, `flushBuy`, `isBuy(record)`), `FinanceRuntime.kt`, `feature/FinanceRoot.kt` (`startRecord` cabang `RecordChoice.EXPENSE`, destinasi `Form("asset_buy")`/`Review("asset_buy")`, back, logout flush, `writing`/`saving`, snackbar)

**Interfaces — Produces:** `AssetBuyViewModel` dengan API sama dengan `SpendEntryViewModel` (`bind`, `new(gh)`, `open(record, replace)`, `edit`, `review`, `backToForm`, `queue`, `cancel`, `saveAndClose`, `pauseAutosave`, `clearMessage`, `state.changed`); simpan lewat `ManagerDelivery.deliver`. `AssetRepository.isBuy(record: LocalRecord): Boolean` = `kind == "asset"` dan (`_local_form.form == "asset_buy"` atau `origin == "auto"`).

- [ ] **Step 1:** Catat → Uang keluar membuka sheet kecil dua pilihan: **Belanja/biaya** ("Bahan, upah, sewa dan biaya musim lain") → form Fase 1; **Beli aset** ("Alat atau bangunan yang dipakai beberapa musim") → `AssetBuyScreen`. Tombol "Catat pembayaran" di Biaya nyata tetap membuka Belanja.
- [ ] **Step 2:** `AssetBuyScreen` sesuai sketsa spec (Greenhouse chip + Semua GH, Nama aset, Harga, Usia pakai, Nilai sisa + teks bantu "Nilai jual perkiraan saat usia pakai habis.", "Penyusutan kira-kira Rp…/musim per GH", Tanggal beli + Jam, Catatan; koreksi: alasan opsional, isian harga/nilai sisa/usia/tanggal terkunci dengan keterangan bila `lockedValues`). Ringkasan: rincian + "Pembagian per greenhouse" untuk Semua GH. Ikuti komponen `SpendEntryScreen` (`FarmFormFrame`, `FarmFormSection`, `FarmChoiceChips`, `FinanceField`, `FarmFormBar`).
- [ ] **Step 3:** JVM + `assembleDebug` + `lintDebug` → lulus, 0 error.
- [ ] **Step 4: Commit** `feat(android): Catat → Uang keluar menawarkan Beli aset`

### Task 10: Android — bersihkan alat lama, detail aset, batal semua GH

**Files:** Modify `feature/expenses/FinancialEntryScreen.kt` (hapus "Catat pembayaran aset", "Catat perolehan aset", "Alokasi penyusutan" dari Alat keuangan), `feature/admin/Kelola.kt:407` (hapus baris "Kategori biaya" dan pintasan "Tambah kategori biaya" dari form), `feature/FinanceRoot.kt` (koreksi aset `isBuy` → `AssetBuyViewModel.open`, lainnya → form lama), `feature/history/HistoryScreen.kt` + `HistoryRepository.kt` (detail aset: daftar "Penyusutan per musim" dari cache `depreciation_allocation` dengan `asset_id` sama — nama musim, nominal, status; Batalkan semua GH untuk aset batch seperti belanja)

- [ ] **Step 1:** Ubah; pastikan form lama masih terbuka untuk koreksi pembayaran/aset/alokasi lama dari riwayat, dan tidak ada jalan di layar untuk membuat pembayaran/aset/alokasi baru bentuk lama. Detail aset bentuk baru menawarkan "Tambah foto nota" pada pembayarannya bila `LocalAttachmentConfigured` true (pola Fase 1).
- [ ] **Step 2:** JVM + `assembleDebug` + `lintDebug` → lulus.
- [ ] **Step 3: Commit** `feat(android): alat aset lama dan kategori biaya dihapus dari layar`

### Task 11: Instrumentasi lama

**Files:** `android/app/src/androidTest/java/com/inofarm/jogja/FinanceEntryUiTest.kt` (bagian pembayaran ±998, helper `financialForm()`, tes aset/penyusutan yang memakai Alat keuangan), `FinanceBackendDeviceTest.kt` (`queueFinancialPaymentWithBackendOffline`)

- [ ] **Step 1:** Arahkan tes pembayaran operasi ke form Belanja dan tes aset ke Catat aset; hapus langkah alat yang sudah tidak ada.
- [ ] **Step 2:** `:app:compileDebugAndroidTestKotlin` lulus; jalankan tes yang diubah di `Inofarm_Botanical_API30` dengan fixture; catat hasilnya (lulus/gagal baseline) di bukti.
- [ ] **Step 3: Commit** `test(android): instrumentasi keuangan mengikuti Belanja dan Catat aset`

### Task 12: Verifikasi menyeluruh, emulator, dokumen

- [ ] **Step 1:** `scripts/test-backend.ps1`, `scripts/build-android.ps1 -JavaHome <JDK 25>` (set `JAVA_HOME` ke folder JDK), `check-finance-contracts.py` → semua lulus; catat angka.
- [ ] **Step 2:** Emulator `Inofarm_Botanical_API30` terhadap Laravel dari folder ini (`php -S` langsung, bukan `artisan serve`, agar `DB_DATABASE=inofarm_test` tidak dibuang; buktikan dengan login akun fixture) — skenario: catat aset satu GH; Semua GH dengan sisa sen; tanggal besok ditolak; tutup musim kebun → penyusutan muncul di detail aset dan "tercatat" baris Biaya penyusutan; buka kembali → hilang; koreksi harga terkunci; Alat keuangan tanpa alat aset; Kelola tanpa Kategori biaya; TC Keuangan sama sebelum/sesudah. Angka layar = SQL.
- [ ] **Step 3:** Tulis `docs/context/ASSET_FASE_2_EVIDENCE_20261209.md`; perbarui `DECISIONS.md` (Q02 bagian penyusutan digantikan: otomatis ÷4 saat tutup musim, keputusan pengguna 8 Desember 2026) dan paragraf Fase 2 di `CLAUDE.md`.
- [ ] **Step 4: Commit** `docs: bukti Fase 2 beli aset`
