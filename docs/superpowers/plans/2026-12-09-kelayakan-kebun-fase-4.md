# Kelayakan Kebun (Fase 4, KF-11) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans, dikerjakan sendiri tanpa subagent (instruksi pengguna 9 Desember 2026). Langkah memakai checkbox.

**Goal:** Satu halaman Kelayakan kebun yang menghitung modal awal, arus kas per tahun, NPV, IRR, PP dan DPP seluruh kebun dari data yang sudah dicatat, ditambah isian bunga dan proyeksi.

**Architecture:** Kalkulator baca-saja. `FarmFeasibility` mengumpulkan aset, penjualan dan lembar biaya lalu memanggil `InvestmentEvaluation` yang sudah ada; satu GET; satu layar Compose yang membaca endpoint itu. Tidak ada yang disimpan, tanpa migration.

**Tech Stack:** Laravel 13 + Query Builder + BCMath, PHPUnit di MySQL `inofarm_test`; Kotlin + Compose Material3, JUnit.

**Spec:** [docs/superpowers/specs/2026-12-09-kelayakan-kebun-fase-4-design.md](../specs/2026-12-09-kelayakan-kebun-fase-4-design.md), termasuk keputusan K1–K4 di bagian "Keputusan yang sudah ada".

## Global Constraints

- Tanggal memakai kalender WIB (Asia/Jakarta). Uang string 2 desimal lewat `bcadd`/`bcsub`/`bcmul`, tanpa float.
- Tanpa migration, tanpa dependency baru. Jangan menulis ke `inofarm_finance_local`. Tes hanya `inofarm_test`.
- Bunga dan proyeksi tanpa nilai bawaan. Tanpa laba, R/C, B/C, BEP.
- `InvestmentScreen`, `investment-scenarios` dan `investment-reports` tidak diubah.
- UI: hanya yang ditandai Baru/Berubah di spec yang boleh berubah; teks dan tag persis spec.
- Worktree `D:\Semester 7\Capstone 2\inofarm-keuangan`, branch `kelayakan-investasi-fase-4`. Commit per task sesudah tesnya lulus. Tidak push, tidak merge.
- Backend dengan skill `ponytail`; Android dengan `impeccable` + `antislop`.

## Review Focus

1. Musim berjalan dengan GH nonaktif dan penjualan lintas GH: penjualan harus sama dengan Keuangan (K1). Tes di Task 1.
2. `rate_percent=100.5` lolos regex spec tetapi di atas 100: harus 422. Tes di Task 2 dan Task 3.
3. `base_date` 29 Februari: batas tahun tidak meluber ke Maret. Tes di Task 1.
4. Belum ada aset (modal Rp0): tidak ada kalimat "layak" (K2). Tes di Task 3.
5. Hitung ulang gagal (offline/422) sesudah ada hasil: hasil lama tidak boleh tetap tampil seolah milik isian baru. Perilaku di Task 4, diperiksa di emulator Task 5.

---

### Task 1: `FarmFeasibility` (aturan hitung 1–7)

**Files:**
- Create: `backend/app/Domain/Finance/FarmFeasibility.php`
- Test: `backend/tests/Feature/FarmFeasibilityTest.php`

**Interfaces:**
- Consumes: `SeasonOverview::farmSeasons(User): array` (`id`, `name`, `start_date`, `greenhouse_count`, `tc`), `SaleShares::counted(Builder): Builder` (K1), `StandardCostCatalog::REQUIRED[0]['name']`, `InvestmentEvaluation::calculate()`, `GreenhouseAccess::manager()`.
- Produces: `FarmFeasibility::build(User $actor, ?string $baseDate, int $horizonYears, ?string $ratePercent, ?string $projection, ?CarbonImmutable $today = null): array` dengan bentuk `data` persis spec.

- [ ] **Step 1: Tulis tes gagal** di `FarmFeasibilityTest extends FinanceTestCase`.

Helper: `at(string $wib)` (travel + token baru, pola `FarmSeasonClosingReportTest`); `greenhouses()` (GH1, GH2 dengan varietas "Golden"); `season(name, start): array{id, groups}` (musim kebun kedua GH, lembar biaya diisi, kelompok + panen Layak 100 kg per GH); `sale(season, paidAt, amount, ghs=['GH1']): string` (1 kg per baris, harga = bagian amount); `buy(gh, name, cost, paidAt): string`; `close(farmId)`. Lembar per GH: penyusutan 500000, sewa 1000000, tenaga 1500000, cocopeat 300000, AB mix 400000, tambahan 100000, benih 200000 (TC 4000000). `example()` = data contoh spec; `build(...)` memanggil kelas dengan `$today = 2027-03-01`.

| Tes | Assertion inti |
|---|---|
| `test_example_farm_matches_hand_calculation` | `initial.amount` `10000000.00`; tahun 1 `actual` sales `9000000.00`, standard_cost `7000000.00`, asset_purchases `0.00`, amount `2000000.00`; tahun 2 `12000000.00`/`7000000.00`/`2000000.00`/`3000000.00`; tahun 3 `projection` `5000000.00`; NPV `-1245121.81`; IRR `bccomp(v,'0',6)===0`; PP `bccomp(v,'3',2)===0`; DPP null; `metrics` assertSame `InvestmentEvaluation::calculate('10000000.00', [...], '0.06000000', 'interpolation', true)`; `period_start`/`period_end`/`farm_seasons`/`assets[0]` |
| `test_empty_rate_and_projection_leave_indicators_unavailable` | tanpa bunga: NPV, DPP null, IRR, PP ada; tanpa proyeksi: tahun 3 amount null, reasons `['Perkiraan kas per tahun belum diisi.']`, NPV null |
| `test_incomplete_cost_sheet_makes_that_year_unknown` | satu baris Musim 2 null: tahun 2 standard_cost null, amount null, reasons `['Lembar biaya Musim 2 belum lengkap.']`, sales tetap; tahun 1 `2000000.00` |
| `test_sale_late_on_31_december_wib_counts_in_that_year` | `2025-12-31T23:30+07:00` di tahun 1; `2026-01-01T00:10+07:00` di tahun 2 |
| `test_cancelled_and_unpaid_records_do_not_count` | penjualan dibatalkan, penjualan `payment_status` bukan `paid`, aset dibatalkan di tahun 1 dan 2: angka sama dengan contoh |
| `test_running_season_counts_active_greenhouses_only` | Musim 2 berjalan, GH2 nonaktif: standard_cost tahun 2 `3500000.00`; penjualan GH2 saja tidak dihitung, lintas GH dihitung utuh (K1); sales = `reports/season-overview?farm_season_id=` `sales.amount`; sesudah musim ditutup, penjualan GH2 ikut |
| `test_default_base_date_is_earliest_farm_season_and_no_data_is_has_data_false` | tanpa musim: `has_data` false, `base_date` null, `years` [], `metrics` null, initial `0.00`; dengan contoh: `base_date` `2025-02-01` |
| `test_leap_day_base_date_does_not_overflow` | base `2024-02-29`, 2 tahun: `period_end` `2025-02-27`, `period_start` tahun 2 `2025-02-28`, `period_end` `2026-02-27` |

- [ ] **Step 2:** `php vendor/phpunit/phpunit/phpunit tests/Feature/FarmFeasibilityTest.php` gagal: class belum ada.
- [ ] **Step 3: Implementasi.** `standard_cost` per musim = `tc − penyusutan × greenhouse_count`; penyusutan dibaca dari `season_cost_lines` aktif lembar `season_cost_sheets.farm_season_id`. Batas penjualan: UTC dari 00:00 WIB, awal inklusif, akhir eksklusif. `rate = bcdiv(bunga, '100', 8)`; `projection = bcadd(x, '0', 2)`.
- [ ] **Step 4:** tes yang sama lulus.
- [ ] **Step 5: Commit** `feat(backend): hitung kelayakan kebun dari data tercatat`.

### Task 2: Route, validasi dan kontrak

**Files:**
- Modify: `backend/app/Http/Controllers/V2/FieldReportController.php`, `backend/routes/api_v2.php`
- Modify: `contracts/v2/openapi.json` (path + `FarmFeasibilityReport`), `contracts/v2/INVESTMENT.md`, `contracts/v2/README.md`
- Test: `backend/tests/Feature/FarmFeasibilityTest.php`, `backend/tests/Feature/OpenApiParityTest.php`

**Interfaces:**
- Produces: `GET reports/farm-feasibility?base_date&horizon_years&rate_percent&projection` → `{data}`, `finance-manager`, `ScopedRead`.

- [ ] **Step 1: Tes gagal.** `test_http_validation_and_access` (`setTestNow` 2027-03-01): 200 dengan angka contoh; `rate_percent=101`, `100.5`, `6,5`, `projection=abc`, `horizon_years=31`, `base_date=01-01-2025` masing-masing 422; `projection=-1500000` 200; pekerja 403; tanpa token 401. `OpenApiParityTest::test_farm_feasibility_response_matches_published_shape`: `assertShape` untuk respons berisi data dan `has_data:false`.
- [ ] **Step 2:** gagal (404 dan skema belum ada).
- [ ] **Step 3: Implementasi** method `farmFeasibility(Request, FarmFeasibility)`, rule persis spec ditambah penolakan nilai di atas 100; route di sebelah `reports/season-overview`; kontrak (`metrics` memakai `InvestmentIndicator`, null bila `has_data:false`); INVESTMENT.md bagian "Kelayakan kebun (Fase 4)" merangkum aturan 1–7 dan K1.
- [ ] **Step 4:** `FarmFeasibilityTest` + `OpenApiParityTest` lulus; `.tools/finance-contracts-venv/Scripts/python.exe scripts/check-finance-contracts.py` PASS.
- [ ] **Step 5: Commit** `feat(backend): GET reports/farm-feasibility dan kontraknya`.

### Task 3: Android, isian dan pemetaan respons (fungsi murni)

**Files:**
- Create: `android/app/src/main/java/com/inofarm/jogja/feature/investments/FarmFeasibilityData.kt`
- Test: `android/app/src/test/java/com/inofarm/jogja/FarmFeasibilityInputTest.kt`, `FarmFeasibilityViewTest.kt`

**Interfaces:**
- Consumes: `investmentValue(value, unit, scale)`, `investmentConclusion(metrics, discount)`, `FarmFormat`.
- Produces:
  - `data class FeasibilityInput(baseDate: String = "", years: String = "5", ratePercent: String = "", projection: String = "")` dengan `validation(): Map<String,String>` (kunci `base_date`, `years`, `rate_percent`, `projection`) dan `query(): Map<String,String>` (kunci `base_date`, `horizon_years`, `rate_percent`, `projection`).
  - `FarmFeasibilityView.from(json: JSONObject)`: `hasData`, `baseDate: String?`, `metrics: List<FeasibilityMetric(label, value: String?, reason: String?)>`, `conclusion: String?`, `initialTotal: String`, `assets: List<FeasibilityAsset(title, date, cost)>`, `years: List<FeasibilityYear(title, label, amount, breakdown: String?, seasons: String?, reasons)>`.
  - `class FarmFeasibilityRepository(vault, api)` `suspend fun load(session, ticket, input): JSONObject`; `object LastFeasibilityInput` per `session.scope.key`.

- [ ] **Step 1: Tes gagal.** Input: tahun `0`/`31` → "Jumlah tahun 1 sampai 30."; bunga `101`/`100,5`/`abc` → "Bunga 0 sampai 100 persen."; proyeksi `1.2.3x` → "Isi angka rupiah."; tanggal `kemarin` → "Pilih tanggal mulai dari kalender."; `6,5` + `-1.500.000` diterima; `query()` default hanya `horizon_years=5`; `6,5` → `6.5`, `5.000.000` → `5000000`. View (fixture JSON contoh spec): empat label; nilai `−Rp1.245.121,81`, `0%`, `3 tahun` (K3), DPP null + alasan; label tahun `Data, Data, Perkiraan`; judul `Tahun 1 · 1 Jan 2025 – 31 Des 2025`; rincian `Penjualan Rp9.000.000 − biaya musim Rp7.000.000 − aset Rp0`; tahun proyeksi tanpa rincian; NPV null → tanpa kesimpulan; I0 `0.00` → "Kesimpulan muncul setelah ada aset tercatat." (K2); standard_cost null → "… − biaya musim belum diketahui − …" (K4) dan "Belum diketahui"; `has_data:false` → `hasData` false.
- [ ] **Step 2:** `./scripts/build-android.ps1 -Tasks ':app:testDebugUnitTest'` gagal kompilasi.
- [ ] **Step 3: Implementasi.**
- [ ] **Step 4:** JVM lulus.
- [ ] **Step 5: Commit** `feat(android): isian dan pemetaan Kelayakan kebun`.

### Task 4: Android, layar dan pintu masuk

**Files:**
- Create: `android/app/src/main/java/com/inofarm/jogja/feature/investments/FarmFeasibilityScreen.kt`
- Modify: `FinanceRuntime.kt` (repository), `feature/expenses/FinancialEntryScreen.kt` (kartu `investment-open`, parameter `onFarmFeasibility: () -> Unit = { investments.vm.show(gh) }`), `feature/FinanceRoot.kt` (flag `feasibilityOpen`, tujuan, Kembali, dock)

**Interfaces:**
- Produces: `@Composable internal fun FarmFeasibilityScreen(session, ticket, repository, onBack: () -> Unit)`.

- [ ] **Step 1: Implementasi** layar persis urutan spec (Isian, Hasil, Modal awal, Arus kas per tahun) dan keadaannya. Hitung ulang mengosongkan hasil sebelum meminta (Review Focus 5). Layar dibuka di tab Keuangan; Kembali kembali ke Keuangan; dock disembunyikan seperti halaman Laporan musim.
- [ ] **Step 2:** `./scripts/build-android.ps1 -JavaHome "C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot"`: build debug + test APK terkompilasi, JVM lulus, lint 0 error.
- [ ] **Step 3: Commit** `feat(android): layar Kelayakan kebun dari Alat keuangan`.

### Task 5: Verifikasi nyata dan catatan

**Files:**
- Create: `scripts/feasibility-device-fixture.php`, `docs/context/KELAYAKAN_KEBUN_FASE_4_EVIDENCE_20261209.md`
- Modify: `CLAUDE.md` (satu paragraf), `docs/migration/finance-20261029/DECISIONS.md`

- [ ] **Step 1:** `scripts/test-backend.ps1` penuh lulus; checker kontrak lulus.
- [ ] **Step 2:** Emulator `Inofarm_Botanical_API30`, terang, Laravel `php -S` dari `backend/public` dengan `DB_DATABASE=inofarm_test`. Fixture = data contoh spec **digeser satu tahun ke belakang** (2024/2025), karena jam nyata (9 Des 2026) membuat tahun 2026 belum lewat; angkanya sama. Periksa: Keuangan → Alat keuangan → Kelayakan kebun; 3 tahun, bunga 6, perkiraan 5.000.000 → NPV −Rp1.245.121,81, PP 3 tahun, DPP Belum bisa dihitung; bunga kosong → NPV Belum bisa dihitung; font 2,0 dan 360 dp; mode pesawat → bar galat tanpa hasil lama. Cocokkan dengan SQL, `cleanup` fixture, matikan emulator.
- [ ] **Step 3:** Tulis bukti, paragraf CLAUDE.md, catatan DECISIONS ("Kelayakan kebun dihitung langsung, tidak disimpan; bunga dan proyeksi tanpa nilai bawaan." + K1–K4).
- [ ] **Step 4: Commit** `docs: bukti Fase 4 kelayakan kebun`.
