# Revisi tahap 3: biaya variabel per GH, 11 Desember 2026

Branch `revisi-vc-per-gh`, ditumpuk di atas `revisi-riwayat-ubah-isian` (tahap 2) dan `revisi-tampilan-pengguna-awam` (tahap 1). Sumber permintaan: PDF revisi pengguna, halaman 1, 4 dan 9.

## Keputusan pengguna

- VC per GH masuk ke TC: TC per GH = FC dari Biaya standar + total belanja VC GH itu. TC kebun = jumlah TC semua GH yang dihitung.
- VC dicatat sebagai pengeluaran per GH (bukan lembar VC per GH), banyak baris sekaligus. Tanpa migration.

## Yang berubah

- Backend, Keuangan musim kebun (`SeasonOverview`): `cost_sheet` berisi `vc_basis = spend_per_greenhouse`, baris FC saja, `per_greenhouse` dengan `vc`/`tc` null, `greenhouses` (FC, VC, TC per GH) dan `farm` = FC × GH + VC belanja. Belanja VC = alokasi otomatis aktif dari pembayaran aktif berkelas VC, baris lembar atau Lainnya (`SeasonCostSheetService::variableByGreenhouse`). Belanja FC tidak ikut.
- Lembar biaya sendiri tidak berubah: `totals` lembar, audit lembar dan hash sumber laporan evaluasi lama tetap. Tampilan per nomor musim (`?sequence=`) tetap memakai VC lembar.
- Salinan beku baru, PDF laporan musim dan Excel memuat TC per GH. Kelayakan kebun memakai TC baru (dikurangi penyusutan).
- OpenAPI: `vc_basis` dan `greenhouses` opsional di ringkasan biaya.
- Android: Catat → Uang keluar → **Biaya variabel per GH** (`VcBatchForm`): pilih GH, satu isian per baris VC lembar plus baris lain, satu tanggal, Simpan → Ringkasan → Simpan; tiap baris terisi menjadi satu belanja VC di GH itu dan dikirim bersama. Biaya standar musim kebun hanya FC. Rincian biaya per GH tanpa Biaya variabel; kartu TC menampilkan TC per GH. Halaman salinan menampilkan VC dan TC per GH bila ada.

## Bukti

- Backend 535 tes / 14.526 assertion lulus pada `inofarm_test` (database uji dibuat 11 Desember dengan izin pemilik). Tes yang memeriksa aturan lama disesuaikan: FarmSeasonReport, FarmFeasibility (fixture mencatat VC 1.000.000 per GH sebagai belanja sehingga hitungan tangan tetap), FarmSeasonClosingReport, FarmSeasonFinanceBackfill (VC/TC per nomor dan per musim kebun kini sengaja berbeda; FC tetap sama), FinanceMasterDelete, FinanceSpend; tes baru `test_tc_is_sheet_fc_times_members_plus_each_greenhouse_vc_spend`.
- JVM 412 tes lulus (4 baru di `VcBatchTest`), lint 0 error, compile androidTest lulus.
- Emulator terhadap Laravel `php -S` + `inofarm_local`: Keuangan menampilkan Rincian biaya per GH tanpa VC dan "TC GREEN HOUSE 1 Rp21.000.000" (FC 21.000.000, belum ada belanja VC); form Biaya variabel per GH terbuka dengan empat baris VC lembar. Tidak ada data yang disimpan.

## Batas

- Simpan form Biaya variabel per GH belum diuji sampai server di emulator.
- Musim kebun yang sudah ditutup sebelum perubahan ini kini dihitung dengan aturan baru di Keuangan; salinan bekunya tetap memakai angka lama.
- `scripts/check-finance-contracts.py` tidak dijalankan (modul `jsonschema` tidak terpasang); paritas OpenAPI diuji lewat `OpenApiParityTest`. `scripts/check-finance-context.py` gagal pada empat tautan dokumen lama yang juga gagal di `main`.
- Belum: instrumentasi, ponsel fisik, TalkBack, mode gelap.
