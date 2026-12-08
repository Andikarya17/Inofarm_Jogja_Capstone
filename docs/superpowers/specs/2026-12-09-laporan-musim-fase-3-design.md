# Fase 3: Laporan musim dari salinan saat ditutup (KF-10)

Status: disetujui pengguna 9 Desember 2026; langkah berikutnya superpowers:writing-plans. Bagian dari [alur keuangan satu form](2026-12-08-alur-keuangan-satu-form-design.md). Bergantung pada [Fase 2 beli aset](2026-12-08-beli-aset-fase-2-design.md) (PR #106, branch `beli-aset-fase-2`), karena laporan memuat penyusutan otomatis yang dibuat saat musim ditutup.

## Maksud

Inofarm perlu laporan musim yang bisa dibaca dan dibagikan: biaya musim (FC, VC, TC) dan penjualan per GH dan untuk seluruh kebun, ditambah ringkasan uang yang benar-benar keluar sebagai pembanding. Laporan ini tidak memuat laba, R/C, B/C, atau BEP.

Sebagian besar isinya sudah tersedia. Setiap kali musim kebun ditutup, server menulis **salinan saat ditutup** (`farm_season_archives`). Salinan itu tidak pernah diubah, punya hash, dan memuat lembar biaya, FC/VC/TC per GH dan kebun, penjualan per GH dan per tipe pembeli, panen, kegiatan, peringatan, dan catatan penutupan. Excel-nya juga sudah ada. Yang kurang ada tiga:

1. bagian **Uang keluar nyata**;
2. **PDF**;
3. pintu masuk yang jelas bernama **Laporan musim**. Sekarang "Evaluasi musim" di Beranda dan Alat keuangan masih membuka laporan lama per musim GH yang memuat rasio.

## Keputusan yang sudah diambil

- **Rasio dihapus.** Laba (L), R/C, B/C, BEP kuantitas, dan BEP harga tidak tampil di layar dan tidak tercetak di PDF baru. Ini keputusan pengguna 8 Desember 2026. Acceptance KF-10 di PRD ("TC/TR/L/rasio/BEP sesuai fixture") diganti dengan: **FC, VC, TC dan penjualan per GH dan kebun sesuai sumber; laporan dari salinan yang tidak berubah**. Catat di `docs/migration/finance-20261029/DECISIONS.md` sebagai keputusan pengguna. Persetujuan dosen diurus pengguna sendiri, di luar kode.
- **Angka resmi tetap biaya standar.** Uang keluar nyata hanya pembanding dan tidak mengubah TC (alur dua lapis yang disetujui 8 Desember).
- **Musim selesai dihitung utuh.** Semua anggota masuk hitungan, termasuk GH yang sudah nonaktif (keputusan 3 Desember).

## Pendekatan

| Pilihan | Isi | Untung/rugi |
|---|---|---|
| **A. Laporan = salinan saat ditutup + PDF (dipilih)** | Tambah `spending` ke snapshot saat tutup, endpoint PDF dari snapshot, ubah nama dan pintu masuk di Android | Tanpa migration, tanpa tabel baru, tanpa alur pratinjau/hash/terbit. "Terbitkan" terjadi otomatis saat Tutup musim. Buka lagi lalu tutup lagi menghasilkan salinan versi baru, dan versi lama tetap tersimpan. |
| B. Jenis `report_snapshots` baru `farm_season_report` dengan pratinjau dan tombol Terbitkan | Meniru `season_report` lama | Dua salinan untuk hal yang sama, alur pratinjau dan hash sumber yang rumit, dan pengguna sudah bilang jangan ribet |
| C. Laporan dihitung langsung dari data hidup | Tanpa snapshot | Angka bisa berubah setelah dibagikan, melanggar KF-12 |

Dipilih A. Tombol "Terbitkan laporan" di spec payung digantikan oleh penutupan musim itu sendiri, karena penutupan sudah merupakan tindakan sadar pengelola dengan pemeriksaan (close-check).

## Tujuan dan non-tujuan

**Tujuan**
- Salinan saat ditutup memuat `spending` (uang keluar nyata).
- Ada PDF laporan musim dari salinan.
- Ada "Laporan musim" di Beranda dan Alat keuangan.
- PDF laporan lama tidak lagi mencetak rasio.

**Non-tujuan**
- Mengubah salinan atau laporan yang sudah terbit.
- Mengubah CSV lama (tetap data audit).
- Menghapus kode atau route `season-reports` lama. Itu urusan Fase 5.
- Laba atau rasio dalam bentuk apa pun.
- Kelayakan investasi (Fase 4).
- Migration.

**Anti-tujuan**
- Angka di PDF berbeda dari layar salinan.
- Penyusutan musim yang baru ditutup tidak tercatat di laporannya sendiri.
- Uang keluar nyata ikut dijumlahkan ke TC.

## Rincian backend

Kerjakan dengan skill `ponytail`: perubahan terkecil, pola yang sudah ada, Query Builder biasa.

### 1. `spending` di salinan saat ditutup

Tambah method `FarmSeasonArchive::spending(string $farmSeasonId, CarbonImmutable $closedAt): array` yang hanya membaca data. Bentuk keluarannya:

```json
"spending": {
  "lines":       [{"name": "Nutrisi AB Mix", "cost_class": "VC", "amount": "450000.00"}],
  "greenhouses": [{"greenhouse_id": "…", "name": "GH1", "spend": "225000.00", "depreciation": "100000.00", "assets_bought": "1000000.00"}],
  "totals":      {"spend": "450000.00", "depreciation": "200000.00", "assets_bought": "2000000.00"}
}
```

Sumber angkanya, semuanya dari **semua anggota** musim kebun (aktif atau tidak):

- **`spend` dan `lines` (belanja).**
  - Ambil `cost_allocations` aktif dengan `origin='auto'`, join ke `expenses` aktif dengan `expenses.farm_season_id = $farmSeasonId` dan `expenses.greenhouse_id` termasuk GH anggota. Ini sama dengan `SeasonCostSheetService::recorded`, tetapi berupa jumlah, bukan rata-rata per GH.
  - `lines` dikelompokkan menurut `expenses.cost_line_name`, atau "Lainnya" bila null, dan `expenses.cost_class`. Urutkan FC dulu, lalu nama. Baris "Lainnya" paling akhir.
  - Alokasi manual lama (`origin` bukan `auto`) tidak dihitung, sama seperti `recorded`.
- **`depreciation`.** Jumlah `depreciation_allocations` aktif (otomatis dan manual) pada `seasons.id` anggota.
- **`assets_bought`.** Jumlah `expenses` aktif dengan `asset_purchase = 1` di GH anggota, dengan tanggal `paid_at` (WIB) antara `farm_seasons.start_date` dan tanggal `$closedAt` (WIB), inklusif. Ini hanya informasi dan tidak masuk penyusutan maupun TC.
- **Format angka.** Uang berupa string 2 desimal. Jumlah memakai DECIMAL atau `bcadd`, tanpa float. Nilai nol ditulis `"0.00"`, bukan dihilangkan.

**Urutan saat tutup.** `spending` harus dibaca **sesudah** `SeasonDepreciation::onClose` supaya penyusutan dari penutupan ini ikut tercatat, tetapi **sebelum** `$archive->write`:

- **`FarmSeasonService::close`.** Sekarang `snapshot()` dipanggil sebelum `onClose`. Biarkan begitu, lalu sisipkan `$snapshot['spending'] = $archive->spending($farm->id, $closedAt);` setelah `onClose`. Jangan pindahkan `snapshot()`, karena keuangan salinan sengaja dibaca sebelum anggota ditutup.
- **`FarmSeasonService::mirrorLegacyStatus`** (tutup musim GH lewat jalur lama). Tambahkan `spending` dengan cara yang sama. Periksa di `MasterService` bahwa penyusutan jalur lama sudah dibuat sebelum `mirrorLegacyStatus` dipanggil. Bila belum, ubah urutannya supaya sudah. Tes di bawah mengunci ini.

Salinan lama tanpa `spending` tetap sah dan tidak diisi ulang. Layar dan PDF menyembunyikan bagian Uang keluar nyata bila kuncinya tidak ada.

### 2. PDF laporan musim

- **Route.** `GET farm-season-archives/{id}/pdf` (`whereUuid`, `finance-manager`), ditaruh di samping route `xlsx`. Controller `FarmSeasonController::archivePdf` meniru `archiveXlsx`: `ScopedRead`, header `Content-Type: application/pdf`, `Content-Disposition` attachment, dan `X-Content-SHA256`.
- **Nama berkas.** `inofarm-laporan-<slug nama musim>-v<closed_version>.pdf`. Pakai `SeasonExport::slug` yang sudah ada.
- **Kelas baru `App\Domain\Cultivation\FarmSeasonReportPdf`.**
  - `html(array $archive): string` adalah bagian yang dites.
  - `pdf(array $archive): string` menjalankan Dompdf dengan opsi yang sama seperti `ReportDocumentRenderer::pdf`, kertas A4 portrait.
  - Hanya membaca `$archive` (hasil `FarmSeasonArchive::show`), tanpa query.
  - Semua teks pengguna di-escape (`e()`).
- **Isi, berurutan:**
  1. **Judul** "Laporan musim <nama>". Di bawahnya: "Mulai <tgl> · Ditutup <tgl jam> WIB oleh <nama> · Salinan ke-<closed_version>".
  2. **Biaya musim (biaya standar).** Tabel baris lembar: Nama, Jenis (FC/VC), Rp per GH. Baris kosong ditulis "Belum diisi". Lalu FC per GH, VC per GH, TC per GH, dan **TC kebun = TC per GH × <n> GH**.
  3. **Penjualan.**
     - Per GH: nama, Rp, kg, jumlah transaksi.
     - Per tipe pembeli: Perorangan, Retail, Mitra, Tanpa tipe.
     - Total: Rp, kg, transaksi.
     - Pakai kata "Penjualan", bukan "Penerimaan (TR)".
  4. **Panen** per GH: Layak kg, Cacat kg, ditambah baris "Kualitas tidak tercatat" bila `unknown_kg > 0`. Lalu total.
  5. **Uang keluar nyata**, hanya bila ada `spending`.
     - Kalimat tetap: "Pembanding saja. Angka resmi musim memakai biaya standar di atas."
     - Tabel belanja per baris.
     - Per GH: Belanja, Penyusutan, Aset dibeli.
     - Total.
  6. **Catatan penutupan dan peringatan**, dengan teks yang sama seperti layar salinan.
  7. **Kaki halaman:** "Dari salinan saat ditutup · hash <8 karakter pertama>" dan nomor halaman.
- **Yang tidak boleh muncul:** kata "Laba", "R/C", "B/C", "BEP", dan "TR".
- **Format.** Rupiah dalam format Indonesia ("Rp 1.234.567"; sen hanya bila bukan nol, sama seperti `FarmFormat.money`). Tanggal seperti `FieldReports::MONTHS`.

### 3. PDF laporan lama tanpa rasio

`ReportDocumentRenderer::pdf` untuk dokumen `kind = season_report` tidak lagi mencetak metrik `L`, `RC`, `BC`, `BEP_Q`, dan `BEP_PRICE`, termasuk barisnya di bagian rumus atau alasan bila ada. `P` boleh tetap dicetak.

Yang tidak berubah:
- CSV;
- `investment_report`;
- snapshot di database.

Naikkan `ReportDocumentRenderer::VERSION` menjadi `finance-snapshot-export-v2`, karena tampilan unduhan berubah.

### 4. Kontrak

- `contracts/v2/openapi.json`:
  - path `/farm-season-archives/{id}/pdf`: 200 `application/pdf` dengan header `X-Content-SHA256`; 401, 403, 404;
  - skema snapshot salinan mendapat `spending` **opsional** dengan bentuk di atas.
- `contracts/v2/README.md`: kalimat tentang route PDF dan `spending`.
- `contracts/v2/REPORT_EXPORT.md` dan `SEASON_EVALUATION.md`: PDF laporan lama tanpa rasio sejak v2.
- `scripts/check-finance-contracts.py` harus tetap lulus, termasuk parity route dan OpenAPI.

## Rincian Android

Kerjakan dengan skill `impeccable` + `antislop`, bukan ponytail. Bagian yang tidak ditandai **Baru** atau **Berubah** tidak boleh berubah.

1. **Berubah: pintasan Beranda.** "Evaluasi musim" (`ManagerHomeCanopy.kt:144`, tag `manager-home-season-report`) menjadi **"Laporan musim"**. Ikon dan tag tetap. Pintasan ini kini membuka daftar Laporan musim, bukan `SeasonReportScreen`.
2. **Berubah: Alat keuangan.** `ResultCard("Evaluasi musim", …)` di `FinancialEntryScreen.kt:170` menjadi "Laporan musim" dengan keterangan "Biaya musim dan penjualan per greenhouse, dari salinan saat ditutup". Kartu ini membuka daftar yang sama.
3. **Baru: daftar Laporan musim** (`feature/farmseason/SeasonReportListScreen.kt`).
   - Top bar memakai `rememberShellBar("Laporan musim", …)`.
   - Daftar diambil dari `FarmSeasonRepository.list`, hanya musim kebun berstatus `closed`, terbaru dulu.
   - Setiap baris: nama musim, "Ditutup <tgl>", TC kebun, dan penjualan.
   - Ketuk baris memanggil `archives(id)` lalu membuka yang `closed_version`-nya terbesar di `FarmSeasonArchiveScreen`. Bila daftarnya kosong (data lama sebelum migration 26), tampilkan pesan "Laporan untuk musim ini belum ada. Buka lalu tutup lagi musimnya untuk membuatnya."
   - Keadaan kosong: `FarmEmptyState(FarmIcon.Report, "Belum ada musim yang ditutup", "Laporan musim dibuat otomatis saat musim kebun ditutup di halaman musim.")`.
   - Gagal muat: pola bar galat yang sudah ada, bisa dicoba lagi.
4. **Berubah: `FarmSeasonArchiveScreen`.**
   - Judul halaman dan top bar menjadi **"Laporan musim"**. Subjudul tetap tanggal tutup ditambah "Salinan ke-n".
   - **Baru:** tombol **"Unduh PDF laporan"** di atas tombol Excel, dengan gaya yang sama. Tombol Excel diganti namanya menjadi "Unduh Excel". Alur simpannya sama dengan Excel: berkas diambil, lalu Android menanyakan tempat simpan. Dialog hasilnya berjudul "Unduh PDF".
   - **Baru:** kartu **"Uang keluar nyata"** setelah kartu biaya, hanya bila snapshot punya `spending`. Isinya:
     - kalimat pembanding yang sama dengan PDF;
     - baris belanja per baris biaya;
     - baris "Penyusutan" dan "Aset dibeli";
     - total belanja.
     Pakai `FrozenCard` yang sudah ada.
   - Kartu lain tidak berubah.
5. **Berubah: Halaman musim.** Judul bagian "Salinan saat ditutup" (`FarmSeasonPage.kt:347`) menjadi "Laporan musim". Baris di bawahnya tetap.
6. **Transport.** `SeasonExportTransport.fetchArchive` menerima format `xlsx|pdf`. `SAFE_NAME` menerima `.pdf`, dan ada nama cadangan `inofarm-laporan.pdf`. MIME untuk dialog simpan disesuaikan.
7. **`SeasonReportScreen` lama** tidak dihapus. Ia hanya tidak lagi dibuka dari dua pintasan di atas. Jalur antrean (`returnToQueue`) tetap. Penghapusan dicatat untuk Fase 5.

## Tes yang membuktikan

**Backend** (`backend/tests/Feature/FarmSeasonReportTest.php`, MySQL `inofarm_test` saja). Pakai helper persiapan Fase 1 dan 2 (`FinanceAssetTest::prepared`, belanja lewat `SpendService`). Contoh angka mengikuti Fase 2: aset Rp1.000.000, nilai sisa Rp200.000, umur 2 tahun, sehingga penyusutan **Rp100.000,00 per musim per GH**.

1. `closing_writes_spending_with_this_close_depreciation`: dua GH, belanja "Nutrisi AB Mix" VC Rp450.000 lewat Semua GH, satu belanja Lainnya FC Rp50.000 di GH1, dan satu aset per GH.
   - Setelah tutup, `spending.lines` berisi Nutrisi AB Mix 450000.00 (VC) dan Lainnya 50000.00 (FC), dengan FC lebih dulu.
   - `totals.depreciation` = 200000.00 dan `totals.assets_bought` = 2000000.00.
   - `finance.cost_sheet.farm.tc` sama dengan sebelum belanja dicatat.
2. `spending_counts_inactive_member_and_ignores_cancelled_and_other_season`:
   - GH2 dinonaktifkan sebelum tutup, tetapi tetap ada di `greenhouses`.
   - Belanja yang dibatalkan tidak dihitung.
   - Belanja milik musim kebun lain tidak dihitung.
3. `reopen_and_close_again_writes_second_copy_without_double_depreciation`: salinan ke-2 punya `totals.depreciation` sama dengan salinan ke-1, dan salinan ke-1 tidak berubah (hash sama).
4. `legacy_close_copy_has_spending`: jalur tutup musim GH lama menghasilkan salinan dengan `spending` dan penyusutannya.
5. `archive_pdf_downloads_from_snapshot`:
   - 200, `application/pdf`, body diawali `%PDF`, `X-Content-SHA256` = sha256 body, nama berkas `inofarm-laporan-…-v1.pdf`;
   - pekerja 403, id asing 404.
6. `report_html_has_costs_sales_and_no_ratio_words`:
   - `FarmSeasonReportPdf::html` memuat "Biaya musim", TC kebun yang benar, "Penjualan", dan "Uang keluar nyata";
   - tidak memuat "Laba", "R/C", "B/C", "BEP";
   - untuk salinan tanpa `spending`, tidak memuat "Uang keluar nyata".
7. `season_report_pdf_drops_ratio_rows`: dokumen `season_report` lama dirender tanpa label `R/C`, `B/C sederhana`, `BEP kuantitas`, `BEP harga`, dan `Surplus`. Dokumen investasi tetap memuat NPV.
8. Seluruh `scripts/test-backend.ps1` lulus. Tes lama yang mengharapkan rasio di PDF laporan lama disesuaikan, tidak di-skip.

**Android JVM**
- `ArchiveView.from` dengan dan tanpa `spending` (kartu muncul atau tidak; totalnya benar).
- `SeasonExportTransport.fileName` menerima `inofarm-laporan-musim-1-v2.pdf` dan menolak `../x.pdf`.
- Penyaring daftar laporan: hanya `closed`, terbaru dulu.

**Lainnya**
- `scripts/check-finance-contracts.py` dan `python scripts/check-finance-context.py` lulus.
- Lint 0 error.
- Emulator `Inofarm_Botanical_API30` (mode terang, matikan setelah selesai) terhadap Laravel dengan `php -S`, bukan `artisan serve`, dan `inofarm_test`:
  - Beranda → Laporan musim → daftar → laporan → Unduh PDF dan Unduh Excel;
  - Halaman musim → Laporan musim;
  - font 2,0 dan lebar 360 dp untuk kartu Uang keluar nyata.

## Batas dan aturan kerja

- Tanpa migration. Jangan menyentuh `inofarm_finance_local` kecuali membaca. Salinan lama di sana memang tidak punya `spending`.
- Branch `laporan-musim-fase-3`, dibuat dari `beli-aset-fase-2`. Bila PR #106 sudah di-merge, `git merge github/main` dulu. Commit per task setelah tesnya lulus. Push dan PR hanya dengan izin pengguna. Jangan merge ke main.
- Jangan menyentuh folder utama `inofarm-jogja---hydroponic-iot-&-nutrition-manager`, karena berisi kerja pengguna yang belum di-commit. Kerjakan di worktree `D:\Semester 7\Capstone 2\inofarm-keuangan`.
- Sesudah selesai: tulis `docs/context/LAPORAN_MUSIM_FASE_3_EVIDENCE_20261209.md` (hasil tes, emulator, dan batas), satu paragraf di `CLAUDE.md`, dan catatan keputusan KF-10 di `DECISIONS.md`.

## Diserahkan ke pelaksana

- Tata letak HTML/CSS PDF, selama urutan bagian dan teks di atas diikuti.
- Nama helper internal dan pembagian file di dalam satu task.
- Apakah daftar Laporan musim memakai ulang komponen baris dari `FarmSeasonHome`.
