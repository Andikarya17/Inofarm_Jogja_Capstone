# Fase 4: Kelayakan kebun (KF-11)

Status: disetujui pengguna 9 Desember 2026; langkah berikutnya superpowers:writing-plans.

- Induk: [alur keuangan satu form](2026-12-08-alur-keuangan-satu-form-design.md).
- Dasar di `main` `ada4253`: Fase 1 belanja, Fase 2 beli aset dan penyusutan, Fase 3 laporan musim.
- Ditulis cukup rinci supaya bisa dikerjakan model menengah (Sonnet) tanpa keputusan desain baru. Bila pelaksana menemukan hal yang tidak dijawab spec ini, **berhenti dan tanya pengguna**, jangan menebak.

## Maksud

Inofarm ingin tahu apakah kebun ini balik modal dan seberapa menguntungkan, dengan cara mereka sendiri di Excel "NPV, IRR, PP RILL": modal awal, arus kas tiap periode, bunga, lalu NPV, IRR, PP dan DPP. Masalahnya, Excel itu sulit dibaca dan diisi tangan.

Fase 4 membuat satu halaman **Kelayakan kebun**:
- angka-angkanya terisi sendiri dari data yang sudah dicatat (aset, penjualan, biaya standar);
- pengelola cukup mengetik dua hal, yaitu **bunga per tahun** dan **perkiraan kas per tahun untuk tahun yang belum lewat**;
- server menghitung NPV, IRR, PP, DPP dengan `InvestmentEvaluation` yang sudah ada dan sudah teruji.

## Keputusan yang sudah ada (jangan diubah)

- **Per tahun, untuk seluruh kebun.** Bukan per GH dan bukan per musim (arah disetujui 8 Desember 2026).
- **Modal awal dari data aset.** Arus kas tahun yang sudah lewat = penjualan − biaya standar tanpa baris "Biaya penyusutan" − pembelian aset baru. Bunga dan proyeksi diketik.
- **Tidak ada nilai bawaan untuk bunga dan proyeksi.** Aturan proyek: diskonto, harga dan target tidak boleh jadi default produksi. Kosong berarti indikator yang membutuhkannya "Belum bisa dihitung".
- **Tanpa laba, R/C, B/C, BEP** (keputusan 8 Desember).

Empat keputusan berikut dijawab pengguna pada 9 Desember 2026, sebelum plan ditulis. Bila bertentangan dengan bagian lain spec ini, keputusan ini yang berlaku.

- **K1. Penjualan sama dengan Keuangan** (mempersempit "Seluruh kebun" di aturan hitung 5). Penjualan musim kebun yang masih **berjalan** hanya dihitung dari GH aktif, memakai `SaleShares::counted`: penjualan satu GH dihitung bila GH-nya aktif; penjualan lintas GH dihitung utuh bila ada baris di GH aktif anggota. Penjualan musim kebun yang **selesai** dihitung semua. Berlaku untuk `sales` di tahun `actual` maupun angka info di tahun `projection`.
- **K2. Modal awal Rp0** (belum ada aset): angka NPV tetap tampil, tetapi kalimat dari `investmentConclusion` tidak ditampilkan; gantinya "Kesimpulan muncul setelah ada aset tercatat." Bila NPV belum bisa dihitung, tidak ada kalimat kesimpulan maupun pengganti. Teks kecil "Bahan pertimbangan, …" tetap.
- **K3. PP dan DPP diformat dengan `investmentValue` apa adanya:** "3 tahun", "2,5 tahun". Menggantikan tulisan "3,0 tahun" di bagian Verifikasi akhir.
- **K4. Lembar biaya belum lengkap** pada tahun `actual`: baris rincian tetap tampil sebagai "Penjualan Rp… − biaya musim belum diketahui − aset Rp…", dengan alasan bernada amber di bawahnya.

## Pendekatan

| Pilihan | Isi | Untung/rugi |
|---|---|---|
| **A. Kalkulator baca-saja (dipilih)** | Satu endpoint GET yang menghitung dari data + dua isian, dan satu layar Android. Tidak ada yang disimpan di server. | Tanpa migration, tanpa sinkronisasi, outbox atau draf. Angka selalu mengikuti data terbaru. Risiko kecil untuk model menengah. Kekurangannya, hasil tidak tersimpan sebagai laporan terbit. |
| B. Skenario investasi tingkat kebun | `investment_scenarios.greenhouse_id` jadi nullable, pakai alur skenario + pratinjau + laporan terbit yang ada | Menyentuh akses GH, feed, recovery, purge, ekspor dan penyimpanan lokal Android per GH. Banyak tempat bisa rusak diam-diam. |
| C. Isi otomatis skenario per GH lama | Tombol "Isi dari data" di form skenario lama | Tetap per GH, padahal yang diminta per kebun. Form lama panjang dan membingungkan. |

Dipilih A. Bila nanti hasilnya perlu disimpan atau dicetak, itu fase terpisah.

## Tujuan, non-tujuan, anti-tujuan

**Tujuan**
- `GET reports/farm-feasibility` menghitung modal awal, arus kas per tahun, NPV, IRR, PP dan DPP untuk seluruh kebun.
- Layar Android **Kelayakan kebun** dibuka dari Alat keuangan.

**Non-tujuan**
- Menyimpan atau menerbitkan hasil.
- PDF.
- Mengubah atau menghapus skenario dan laporan investasi lama (`investment-scenarios`, `investment-reports`, `InvestmentScreen`). Itu urusan Fase 5.
- Menghitung per GH-musim seperti Excel (80 periode).
- Nilai sisa aset di tahun terakhir.
- Migration.

**Anti-tujuan**
- Angka berbeda dari sumbernya. Penjualan harus sama dengan Keuangan, dan biaya harus sama dengan lembar biaya standar × jumlah GH yang dihitung.
- Aset terhitung dua kali (sebagai modal awal dan sebagai penyusutan).
- Bunga yang diisi diam-diam.
- Kesimpulan "layak" bila NPV belum bisa dihitung.

## Aturan hitung (inti, wajib persis)

Semua tanggal pakai kalender **WIB** (Asia/Jakarta). Semua uang berupa string 2 desimal dan dihitung dengan `bcadd`/`bcsub`/`bcmul`, tanpa float.

1. **Tanggal dasar `base_date`.** Diambil dari isian. Bila kosong, pakai `start_date` musim kebun **paling awal**. Bila belum ada musim kebun sama sekali, respons `has_data: false` (lihat bentuk respons).
2. **Tahun ke-t** (t = 1..`horizon_years`) adalah rentang tanggal `[base_date + (t−1) tahun, base_date + t tahun)`, termasuk awal dan tidak termasuk akhir. Pakai `addYearsNoOverflow`. `period_end` yang dikirim adalah hari terakhir yang termasuk, yaitu akhir − 1 hari.
3. **Jenis tahun.** Tahun ke-t berjenis `actual` bila akhir rentangnya (eksklusif) ≤ hari ini (WIB). Selain itu berjenis `projection`.
4. **Modal awal (I0).** Jumlah `assets.cost` untuk aset dengan `record_state = 'active'` dan `in_service_date` < `base_date + 1 tahun`. Aset yang dibeli sebelum `base_date` ikut masuk. Semua GH dihitung, aktif atau tidak. Setiap aset juga dikirim dalam daftar.
5. **Kas tahun `actual`** = `sales` − `standard_cost` − `asset_purchases`:
   - **`sales`**: jumlah `sales.total_amount` dengan `record_state = 'active'`, `payment_status = 'paid'`, dan tanggal WIB `paid_at` di dalam rentang. Seluruh kebun, termasuk penjualan lintas GH.
   - **`standard_cost`**: untuk setiap musim kebun dengan `start_date` di dalam rentang, (TC per GH − nilai baris "Biaya penyusutan" per GH) × jumlah GH yang dihitung.
     - Jumlah GH ikut aturan Keuangan: musim selesai menghitung semua anggota, musim berjalan hanya GH aktif. Pakai `greenhouse_count` dari `SeasonOverview::farmSeasons()`.
     - Nama baris penyusutan adalah `StandardCostCatalog::REQUIRED[0]['name']` ("Biaya penyusutan"). Ambil nilainya dari `season_cost_lines` lembar musim itu (`season_cost_sheets.farm_season_id`) yang `active = true`. Bila barisnya kosong (null), anggap TC belum lengkap.
     - Penyusutan dikeluarkan karena asetnya sudah dihitung sebagai uang keluar di modal awal atau di `asset_purchases`.
   - **`asset_purchases`**: hanya untuk t ≥ 2. Jumlah `assets.cost` aktif dengan `in_service_date` di dalam rentang. Untuk t = 1 nilainya `"0.00"`, karena aset tahun pertama sudah masuk I0.
   - **Bila ada musim kebun di rentang itu yang TC-nya null** (lembar belum ada atau ada baris kosong), `amount` tahun itu `null` dan `reasons` berisi `"Lembar biaya <nama musim> belum lengkap."`. `sales` dan `asset_purchases` tetap diisi; `standard_cost` null.
6. **Kas tahun `projection`** = isian `projection`, nilai yang sama untuk setiap tahun proyeksi. Bila kosong, `amount` null dan `reasons` berisi `"Perkiraan kas per tahun belum diisi."`. `sales`, `standard_cost` dan `asset_purchases` tetap dihitung dari data yang sudah ada di rentang itu (sebagai info, tidak dipakai).
7. **Indikator.** Panggil `InvestmentEvaluation::calculate($i0, $amounts, $rate, 'interpolation', true)`:
   - `$rate` = bunga persen ÷ 100 sebagai string 8 desimal (`"6"` → `"0.06000000"`), atau null bila bunga kosong;
   - konvensi PP tetap `interpolation` dan tidak dipilih pengguna.
   Hasilnya dikirim apa adanya sebagai `metrics` (kunci `NPV`, `IRR`, `PP`, `DPP`).

## Backend

Kerjakan dengan skill `ponytail`: perubahan kecil, Query Builder biasa, ikuti pola `FieldReportController`/`SeasonOverview`.

### File

- **Baru: `backend/app/Domain/Finance/FarmFeasibility.php`.**
  - `final class FarmFeasibility`, dengan konstruktor `(GreenhouseAccess $access, SeasonOverview $overview)`.
  - `public function build(User $actor, ?string $baseDate, int $horizonYears, ?string $ratePercent, ?string $projection, ?CarbonImmutable $today = null): array`.
  - Memanggil `$this->access->manager($actor)` lebih dulu. `$today` default `CarbonImmutable::now('Asia/Jakarta')->startOfDay()`; parameter ini ada supaya tes bisa menetapkan hari ini.
- **Ubah: `backend/app/Http/Controllers/V2/FieldReportController.php`.** Tambah method `farmFeasibility(Request $request)` dengan `ScopedRead` seperti `seasonOverview`. Validasi:
  - `base_date` `nullable|date_format:Y-m-d`;
  - `horizon_years` `sometimes|integer|min:1|max:30` (default 5);
  - `rate_percent` `nullable|string|regex:/^(?:0|[1-9][0-9]?|100)(?:\.[0-9]{1,4})?$/D`, artinya 0–100 dengan maksimal 4 desimal. Nilai di atas 100 ditolak dengan 422;
  - `projection` `nullable|string|regex:/^-?(?:0|[1-9][0-9]{0,17})(?:\.[0-9]{1,2})?$/D`. Boleh negatif.
  - Respons `['data' => ...]`.
- **Ubah: `backend/routes/api_v2.php`.** `Route::get('reports/farm-feasibility', [FieldReportController::class, 'farmFeasibility'])->middleware('finance-manager');` di dekat `reports/season-overview`.

### Bentuk respons `data`

```json
{
  "has_data": true,
  "base_date": "2025-01-01",
  "horizon_years": 3,
  "rate_percent": "6",
  "projection": "5000000.00",
  "today": "2027-03-01",
  "formula_version": "annual-relative-rational-bisection-v1",
  "initial": {
    "amount": "10000000.00",
    "assets": [{"id": "…", "name": "Pompa", "greenhouse_name": "GH1", "in_service_date": "2025-01-10", "cost": "10000000.00"}]
  },
  "years": [
    {"year": 1, "period_start": "2025-01-01", "period_end": "2025-12-31", "kind": "actual", "amount": "2000000.00",
     "sales": "9000000.00", "standard_cost": "7000000.00", "asset_purchases": "0.00",
     "farm_seasons": [{"id": "…", "name": "Musim 1"}], "reasons": []}
  ],
  "metrics": {"NPV": {}, "IRR": {}, "PP": {}, "DPP": {}}
}
```

- **`has_data: false`** (belum ada musim kebun dan `base_date` kosong): kirim `base_date: null`, `initial: {amount: "0.00", assets: []}`, `years: []`, `metrics: null`.
- **`rate_percent` dan `projection`** dikembalikan seperti diterima (`projection` dinormalkan 2 desimal), atau null.
- **Urutan:** `assets` menurut `in_service_date`, lalu nama, lalu id. `farm_seasons` menurut `start_date`, lalu nama.

### Kontrak

- `contracts/v2/openapi.json`: path `/reports/farm-feasibility` (GET, parameter query di atas), 200 dengan skema `FarmFeasibilityReport` sesuai bentuk di atas (`metrics` memakai skema metrik investasi yang sudah ada bila ada, atau `object`), 401, 403, 422.
- `contracts/v2/INVESTMENT.md`: satu bagian "Kelayakan kebun (Fase 4)" yang merangkum aturan hitung 1–7.
- `contracts/v2/README.md`: satu kalimat route baru.
- `scripts/check-finance-contracts.py` harus lulus (parity route dan OpenAPI).

### Tes backend

File `backend/tests/Feature/FarmFeasibilityTest.php`, MySQL `inofarm_test` saja.

- **Persiapan.** Tiru helper di `FarmSeasonClosingReportTest` (buat musim kebun, isi lembar biaya lewat `season-cost-sheets`, catat aset lewat `assets`, tutup musim) dan helper penjualan di tes penjualan yang ada.
- **Hari ini dikunci** lewat parameter `$today` = `2027-03-01` untuk tes yang memanggil kelas langsung. Untuk tes HTTP, pakai `CarbonImmutable::setTestNow('2027-03-01 10:00:00 Asia/Jakarta')`.

**Data contoh** (dipakai beberapa tes):
- Dua GH. Lembar biaya per GH: semua baris wajib terisi dengan total TC per GH **4.000.000**, dan baris Biaya penyusutan **500.000**. Isi baris lain sembarang asal jumlahnya 3.500.000.
- Musim 1 mulai 2025-02-01, ditutup. Penjualan lunas 2025: total **9.000.000**.
- Musim 2 mulai 2026-02-01, lembar sama, ditutup. Penjualan lunas 2026: total **12.000.000**.
- Aset GH1 "Pompa" in service 2025-01-10, harga **10.000.000**. Aset GH2 "Selang" in service 2026-03-01, harga **2.000.000**.
- Isian: `base_date=2025-01-01`, `horizon_years=3`, `rate_percent=6`, `projection=5000000`.

**Tes:**

1. `test_example_farm_matches_hand_calculation`
   - `initial.amount` = `"10000000.00"` (hanya Pompa).
   - Tahun 1: actual, sales 9000000.00, standard_cost 7000000.00, asset_purchases 0.00, amount **2000000.00**.
   - Tahun 2: actual, sales 12000000.00, standard_cost 7000000.00, asset_purchases 2000000.00, amount **3000000.00**.
   - Tahun 3: projection, amount **5000000.00**.
   - `metrics.NPV.value` = **`"-1245121.81"`**.
   - `metrics.IRR.value` sama dengan nol (`bccomp($v, '0', 6) === 0`), karena jumlah kas = modal.
   - `metrics.PP.value` = **3,0** tahun (`bccomp($v, '3', 2) === 0`).
   - `metrics.DPP.value` null, karena belum balik modal dalam 3 tahun.
   - `metrics` sama persis dengan `InvestmentEvaluation::calculate('10000000.00', ['2000000.00','3000000.00','5000000.00'], '0.06000000', 'interpolation', true)`.
2. `test_empty_rate_and_projection_leave_indicators_unavailable`
   - Tanpa `rate_percent`: NPV dan DPP `value` null dengan alasan bunga; IRR dan PP tetap ada.
   - Tanpa `projection`: tahun 3 amount null dengan reason `"Perkiraan kas per tahun belum diisi."`; NPV null.
3. `test_incomplete_cost_sheet_makes_that_year_unknown`: kosongkan satu baris lembar Musim 2 → tahun 2 amount null dengan reason `"Lembar biaya Musim 2 belum lengkap."` (pakai nama musim sebenarnya). Tahun 1 tetap 2000000.00.
4. `test_sale_late_on_31_december_wib_counts_in_that_year`
   - Penjualan dengan `paid_at` 2025-12-31 23:30 WIB (16:30 UTC) masuk tahun 1.
   - Penjualan 2026-01-01 00:10 WIB masuk tahun 2.
5. `test_cancelled_and_unpaid_records_do_not_count`: penjualan dibatalkan dan aset dibatalkan tidak dihitung, baik di I0, sales, maupun asset_purchases.
6. `test_running_season_counts_active_greenhouses_only`: Musim 2 dibiarkan berjalan dan GH2 dinonaktifkan → standard_cost tahun 2 = 3.500.000 × 1 = 3500000.00.
7. `test_default_base_date_is_earliest_farm_season_and_no_data_is_has_data_false`
   - Tanpa `base_date`, `base_date` = 2025-02-01.
   - Database tanpa musim kebun → `has_data` false, `years` [], `metrics` null.
8. `test_http_validation_and_access`
   - `rate_percent=101`, `rate_percent=6,5`, `projection=abc` dan `horizon_years=31` masing-masing 422.
   - Pekerja 403, tanpa token 401.
9. Seluruh `scripts/test-backend.ps1` lulus.

## Android

Kerjakan dengan skill `impeccable` + `antislop`, bukan ponytail. Bagian yang tidak ditandai **Baru**/**Berubah** tidak boleh berubah.

### Berubah: pintu masuk

Di `FinancialEntryScreen.kt` (±baris 175), `ResultCard("Analisis investasi", …)` menjadi:
- judul "Kelayakan kebun";
- keterangan "Modal, arus kas per tahun, NPV, IRR dan waktu balik modal";
- ikon dan tag tetap (`investment-open`);
- membuka layar baru, bukan `InvestmentScreen`.

Navigasinya meniru cara Fase 3 membuka daftar Laporan musim dari Alat keuangan (`onSeasonReports`): tambah parameter `onFarmFeasibility: () -> Unit`, dengan default lama `{ investments.vm.show(gh) }` supaya tes lama tetap terkompilasi. `InvestmentScreen` lama dibiarkan, hanya tanpa pintu masuk.

### Baru: `feature/investments/FarmFeasibilityScreen.kt`

**Lapisan data**
- `FarmFeasibilityRepository(api)` dengan `suspend fun load(session, ticket, input: FeasibilityInput): JSONObject`.
  - Memanggil `GET reports/farm-feasibility` lewat `api.request` dengan query yang di-encode.
  - Hanya parameter yang terisi yang dikirim.
  - Wiring di `FinanceRuntime.kt` seperti repository lain.
- `data class FeasibilityInput(val baseDate: String = "", val years: String = "5", val ratePercent: String = "", val projection: String = "")` dengan:
  - `fun validation(): Map<String, String>`:
    - tahun harus bulat 1–30: "Jumlah tahun 1 sampai 30.";
    - bunga 0–100 dengan koma atau titik, maksimal 4 desimal: "Bunga 0 sampai 100 persen.";
    - proyeksi berupa uang, boleh negatif, pakai pengurai uang yang sudah ada di form keuangan (`IdrGrouping`/`FarmFormat`): "Isi angka rupiah.".
  - `fun query(): Map<String, String>`: koma diubah ke titik, pemisah ribuan dibuang, nilai kosong tidak dikirim.
- Input disimpan selama aplikasi berjalan per akun, dengan pola `LastFinanceGreenhouse` (objek dalam memori dengan kunci `session.scope.key`). Tidak disimpan ke disk.

**Tata letak** (`rememberShellBar("Kelayakan kebun", null, "Kembali ke Keuangan", "farm-feasibility-back", onBack)`), berurutan:

1. **Kartu "Isian"**
   - Tanggal mulai hitung: picker tanggal Android seperti form pengelola lain. Awalnya kosong dengan petunjuk "Otomatis: musim pertama". Sesudah dimuat, tampilkan `base_date` dari server sebagai teks bantu.
   - Jumlah tahun: isian angka, awal "5".
   - Bunga per tahun (%): isian desimal, **kosong** di awal. Teks bantu "Misalnya bunga deposito atau pinjaman yang jadi pembanding."
   - Perkiraan kas per tahun (Rp): isian uang dengan pemisah ribuan, **kosong** di awal. Teks bantu "Untuk tahun yang belum lewat: perkiraan penjualan dikurangi biaya musim tanpa penyusutan, setahun."
   - Tombol utama "Hitung" (tag `farm-feasibility-calculate`). Galat per isian tampil di bawah isiannya.
   - Layar juga langsung menghitung sekali saat dibuka dengan isian yang ada.
2. **Kartu "Hasil"** (tag `farm-feasibility-result`)
   - Empat baris: "NPV", "IRR", "Waktu balik modal (PP)", "Waktu balik modal terdiskonto (DPP)".
   - Nilai diformat dengan `investmentValue(value, unit, scale)` yang sudah ada.
   - Nilai null ditulis "Belum bisa dihitung", dan di bawahnya alasan pertama dari `reasons` dengan teks kecil abu.
   - Di bawah empat baris: kalimat dari `investmentConclusion(metrics, "<bunga>%")` yang sudah ada, hanya bila NPV ada. Lalu teks kecil tetap: "Bahan pertimbangan, bukan keputusan otomatis. Tahun yang belum lewat memakai perkiraan Anda."
3. **Kartu "Modal awal"**: total I0 tebal, lalu satu baris per aset: "Nama · GH" di kiri dan harga di kanan, dengan tanggal di bawah nama. Bila kosong: "Belum ada aset tercatat. Catat lewat Catat → Uang keluar → Beli aset."
4. **Kartu "Arus kas per tahun"**: satu baris per tahun.
   - Judul "Tahun n · 1 Jan 2025 – 31 Des 2025".
   - Label kecil "Data" (`actual`) atau "Perkiraan" (`projection`).
   - Nilai `amount`, atau "Belum diketahui".
   - Untuk `actual`, di bawahnya teks kecil "Penjualan Rp… − biaya musim Rp… − aset Rp…" dan nama musimnya.
   - Alasan (`reasons`) tampil dengan nada amber.

**Keadaan layar**
- Memuat: kerangka diam seperti `SeasonReportListScreen`.
- `has_data: false`: `FarmEmptyState(FarmIcon.Investment, "Belum ada musim kebun", "Kelayakan dihitung dari musim, penjualan dan aset yang sudah dicatat.")`.
- Galat jaringan: bar galat yang bisa diketuk "Butuh koneksi internet untuk menghitung kelayakan." dengan Coba lagi. Galat 422 menampilkan pesan server.
- Font 2,0 dan 360 dp: baris membungkus, angka tidak terpotong (`tnum`).

### Tes Android JVM

File `android/app/src/test/java/com/inofarm/jogja/FarmFeasibilityInputTest.kt`:
- `validation` menolak tahun 0 dan 31, bunga 101 dan "abc", serta proyeksi "1.2.3x".
- `validation` menerima bunga "6,5" dan proyeksi "-1.500.000".
- `query()`: bunga "6,5" → `rate_percent=6.5`; proyeksi "5.000.000" → `projection=5000000`; isian kosong tidak dikirim.

Tambah satu tes pemetaan respons (fungsi murni `FarmFeasibilityView.from(json)`) dengan fixture JSON contoh di atas:
- empat indikator;
- tiga tahun dengan label Data/Data/Perkiraan;
- NPV "Belum bisa dihitung" bila `value` null.

## Verifikasi akhir

1. `scripts/test-backend.ps1` penuh lulus. MySQL 3307 harus menyala dulu (`scripts/start-backend-for-studio.ps1` dari folder utama hanya untuk MySQL, atau perintah `mysqld` yang sama).
2. `scripts/build-android.ps1 -JavaHome "C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot"`: JVM lulus, lint 0 error.
3. `.tools/finance-contracts-venv/Scripts/python.exe scripts/check-finance-contracts.py` lulus.
4. Emulator `Inofarm_Botanical_API30` saja, mode terang, dan dimatikan setelah selesai. Laravel lewat `php -S` dari `backend/public` dengan `DB_DATABASE=inofarm_test`, bukan `artisan serve`. Fixture sintetis meniru `scripts/report-device-fixture.php` dengan data contoh di atas, lalu dihapus sesudah uji. Jangan jalankan PHPUnit selama uji emulator, karena PHPUnit mengosongkan `inofarm_test`. Periksa:
   - Keuangan → Alat keuangan → Kelayakan kebun;
   - isi bunga 6 dan perkiraan 5.000.000 → NPV −Rp1.245.121,81, PP 3,0 tahun, DPP Belum bisa dihitung;
   - kosongkan bunga → NPV Belum bisa dihitung;
   - font 2,0 dan 360 dp.
5. Tulis `docs/context/KELAYAKAN_KEBUN_FASE_4_EVIDENCE_20261209.md` (hasil, layar = SQL, batas), satu paragraf `CLAUDE.md`, dan catatan di `docs/migration/finance-20261029/DECISIONS.md`: "Kelayakan kebun dihitung langsung, tidak disimpan; bunga dan proyeksi tanpa nilai bawaan."

## Aturan kerja

- Worktree `D:\Semester 7\Capstone 2\inofarm-keuangan`, branch `kelayakan-investasi-fase-4` (dari `main` `ada4253`).
- Jangan sentuh folder utama `inofarm-jogja---hydroponic-iot-&-nutrition-manager`; ada kerja pengguna yang belum di-commit.
- Tanpa migration. Jangan menulis ke `inofarm_finance_local`.
- Commit per task setelah tesnya lulus. Push dan PR hanya dengan izin pengguna. Jangan merge.
- Tanpa subagent (hemat token).

## Diserahkan ke pelaksana

- Nama helper privat di `FarmFeasibility`.
- Susunan Compose di dalam kartu, selama urutan, teks dan tag di atas diikuti.
- Apakah fixture emulator digabung ke `scripts/report-device-fixture.php` atau dibuat file baru.
