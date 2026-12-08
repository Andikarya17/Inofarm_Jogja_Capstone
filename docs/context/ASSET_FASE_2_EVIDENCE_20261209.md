# Bukti Fase 2: beli aset satu form, penyusutan otomatis

Tanggal: 8–9 Desember 2026. Branch `beli-aset-fase-2` (worktree `D:/Semester 7/Capstone 2/inofarm-keuangan`). Spec [beli aset Fase 2](../superpowers/specs/2026-12-08-beli-aset-fase-2-design.md), [rencana 12 task](../superpowers/plans/2026-12-08-beli-aset-fase-2.md). Migration 28 **belum** diterapkan ke `inofarm_finance_local` (butuh backup dan izin pengguna).

## Yang berubah

- **Backend.** Migration 28: `expenses.asset_purchase`, CHECK `expense_source_shape` tiga bentuk (berkategori, belanja Fase 1, pembayaran aset tanpa kategori), `assets.entry_batch_id` + `origin`, `depreciation_allocations.origin`. `POST assets` dengan `greenhouse_id` (tanpa `expense_id`) membuat pembayaran aset tanpa kategori dan aset `origin = 'auto'` per GH dalam satu operasi (`AssetPurchaseService`); Semua GH = persis semua GH aktif, harga dan nilai sisa dibagi rata sen. Koreksi dan batal ikut pembayarannya; harga/nilai sisa/usia/tanggal terkunci bila ada penyusutan aktif. Tutup musim kebun dan tutup musim lama satu GH membuat penyusutan otomatis (`SeasonDepreciation`, anggaran tahun ÷ 4, `DepreciationPerSeason::SEASONS_PER_YEAR`); buka kembali membatalkannya, tutup lagi mengaktifkan baris yang sama. "Tercatat" baris Biaya penyusutan di lembar biaya. Angka resmi (lembar biaya, TC, laporan, salinan beku) tidak berubah.
- **Kontrak.** `asset-operation.schema.json` (`purchaseCreate`/`purchaseUpdate`, `whole_batch`), dua fixture, OpenAPI (`asset_purchase`, `origin`, `entry_batch_id`), `ASSETS.md`, `STANDARD_COSTS.md`, cek baru di `check-finance-contracts.py`.
- **Android.** Catat → Uang keluar menawarkan Belanja/biaya atau Beli aset; form Catat aset (Batal / Simpan → Ringkasan, menunggu server) dengan keterangan penyusutan kira-kira per musim dan pembagian per GH; detail aset menampilkan "Penyusutan per musim"; Batalkan semua GH untuk aset batch; pembayaran aset dari Biaya nyata membuka asetnya. Dihapus dari layar: "Catat pembayaran aset", "Catat perolehan aset", "Alokasi penyusutan" (Alat keuangan) dan baris "Kategori biaya" (Kelola). API dan data lama tetap.

## Tes

| Pemeriksaan | Hasil |
|---|---|
| `scripts/test-backend.ps1` | 511 tes / 13.518 assertion lulus |
| `check-finance-contracts.py` | lulus, termasuk "Asset purchase envelope, split and whole_batch cancel" |
| `build-android.ps1` (assembleDebug, testDebugUnitTest, lintDebug) | JVM 376 lulus, 0 gagal; lint 0 error, 19 warning |
| `compileDebugAndroidTestKotlin` | lulus |
| Instrumentasi diubah, emulator `Inofarm_Botanical_API30` dengan fixture | 12 dijalankan: `assetImmediateLogoutFlushesLatestIncompleteRawInput` lulus (Catat → Uang keluar → Beli aset, simpan saat logout); 11 lain gagal di langkah navigasi lama yang tidak disentuh branch ini (`finance-tab-2` → `expense-gh`/`expense-history-kind`, Biaya nyata pindah ke dalam Keuangan sejak 21 November). Disimpulkan baseline dari kode, **tidak** dijalankan ulang di commit dasar. |
| `check-finance-context.py` | gagal sebelum dan sesudah branch ini pada tautan ke dokumen yang belum di-commit di folder utama |

## Emulator terhadap Laravel nyata dan `inofarm_test`

Emulator `Inofarm_Botanical_API30`, mode terang, APK debug branch ini. Laravel dijalankan `php -S` dari `backend/` dengan `DB_DATABASE=inofarm_test`; koneksi dibuktikan dengan login akun fixture (hanya ada di `inofarm_test`). Data sintetis dari [`scripts/asset-device-fixture.php`](../../scripts/asset-device-fixture.php): satu pengelola, GH A dan B dalam satu musim kebun mulai 1 Nov 2026, GH C tanpa musim, lembar biaya terisi (FC 3.500.000, VC 1.500.000 per GH). Fixture dihapus sesudah uji (`change_feed` sisa 0).

| Skenario | Layar | SQL / API |
|---|---|---|
| Catat aset satu GH: Mesin diesel Rp1.000.000, sisa Rp200.000, 2 tahun | Form menawarkan GH A, B, **C (tanpa musim)** dan Semua GH; "Penyusutan kira-kira Rp100.000 per musim"; Ringkasan lalu "Tersimpan." | aset `origin auto`, `in_service_date` 2026-12-08; pembayaran `asset_acquisition`, kategori null, `asset_purchase` 1, `allocated_amount` 0, `paid_at` 22.16 WIB = 15.16 UTC |
| Semua GH: Tandon Rp1.000.000, sisa Rp100.000, 5 tahun | Ringkasan "Pembagian per greenhouse" Rp333.333,33 / 333.333,33 / 333.333,34, sisa 33.333,33 / 33.333,33 / 33.333,34; "kira-kira Rp15.000" per musim per GH | tiga aset dan tiga pembayaran dengan angka sama, satu `entry_batch_id` |
| Tanggal beli besok | "Tanggal beli tidak boleh sesudah hari ini." | tidak ada baris baru |
| Tutup musim kebun | — | penyusutan auto Mesin diesel A 100.000 (anggaran tahun 400.000), Tandon A dan B 15.000 (anggaran 60.000), periode 2026-12-08..2026-12-09, basis "Otomatis: tutup <musim>"; GH C (tidak ikut musim) tidak mendapat baris |
| "Tercatat" Biaya penyusutan | Biaya standar: "tercatat rata-rata per GH Rp65.000"; standar tetap Rp500.000 | API `recorded.lines[<baris penyusutan>] = 65000.00` |
| TC Keuangan | Rp10.000.000 (FC 7 jt, VC 3 jt) sebelum dan sesudah tutup | `reports/season-overview` tc 10000000.00 |
| Detail aset | "Penyusutan per musim: Musim … Rp15.000" | sama |
| Koreksi sesudah disusutkan | harga, nilai sisa, usia, tanggal nonaktif; "Sudah disusutkan di Musim …. Untuk mengubah harga, nilai sisa, usia atau tanggal beli, buka kembali musim itu." | — |
| Buka kembali musim (API, operasi yang sama dengan tombol) | — | ketiga penyusutan `cancelled`, versi 2; `recorded` kosong |
| Alat keuangan | hanya "Catat penjualan lunas" di bagian Catat | — |
| Kelola → pengaturan GH | "Bahan dan panen" tanpa Kategori biaya | — |

## Batas

- Belum ponsel fisik, TalkBack, mode gelap, font 200 % untuk form Catat aset.
- 11 tes instrumentasi Keuangan masih gagal di navigasi lama (utang sejak 21 November, di luar Fase 2).
- Teks lama yang masih menyebut aset di Biaya nyata ("… aset dan penyusutan tetap bisa dicatat") dan catatan Alat keuangan ("… transaksi atau aset") belum diganti; detail aset masih menawarkan Batalkan walau sudah disusutkan (server menolak `asset_in_use`).
- Migration 28 belum diterapkan ke `inofarm_finance_local`.
