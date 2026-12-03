# Musim selesai utuh: Keuangan musim kebun yang ditutup menghitung semua GH (3 Desember 2026)

Branch `keuangan-musim-selesai-utuh` dari `main` `ee097bb`.

## Keputusan pemilik

Keputusan 1 Desember ("Keuangan musim kebun hanya menghitung GH aktif") menghitung ulang musim lama dari status GH hari ini. Akibatnya, menonaktifkan GH di kemudian hari menghapus penjualan dan biaya standarnya dari musim-musim yang sudah selesai, sehingga statistik musim lama ikut berubah. Pemilik memilih **musim selesai utuh**:

- **Musim kebun berjalan:** tetap hanya GH aktif (keputusan 1 Desember). Menonaktifkan GH di tengah musim berarti GH itu keluar dari hitungan musim yang sedang jalan.
- **Musim kebun selesai:** semua GH anggotanya dihitung, aktif atau tidak. Angkanya tidak berubah sesudah ditutup dan sama dengan salinan beku.
- **Dibuka kembali:** musim kembali berjalan, jadi aturan GH aktif berlaku lagi.

## Perubahan

Server:
- `SaleShares::counted(sales, closing)` menggantikan `inActiveGreenhouses`. Penjualan musim kebun berstatus `closed` selalu dihitung. `closing: true` dipakai salinan beku, karena salinan dibuat sesaat sebelum status berubah.
- `SeasonOverview::selectedFarm(..., closing)`, untuk musim selesai atau `closing`:
  - TC = lembar biaya × semua anggota;
  - `by_greenhouse` memuat semua anggota;
  - `active` tetap menunjukkan status GH hari ini (label saja).
- `SeasonOverview::farmSeasons`: jumlah GH pada chip musim selesai = semua anggota.
- `SeasonCostSheetService::publicSheet`: `greenhouse_count` lembar musim kebun selesai = semua anggota.
- `FarmSeasonArchive::snapshot`: keuangan dan daftar penjualan salinan beku dihitung seperti musim selesai.
- `FarmSeasonService::publicRow`, yaitu `sales_amount` di Halaman musim, dan daftar penjualan di Excel (`SeasonExport::farmSales`) mengikuti `SaleShares::counted`.
- Jalur lama per nomor musim (`?sequence=`) tidak diubah. Android tidak lagi memakainya.

Android:
- Kartu "Penjualan … per GH" di Keuangan, serta daftar penjualan musim beserta filter GH-nya, tidak lagi menyaring `active` sendiri. Server sudah mengirim hanya GH yang dihitung.

## Tes

- Backend `test_closed_farm_season_keeps_every_member_in_finance`. Tes ini gagal dulu: salinan beku Rp625.000 / 2 penjualan, seharusnya Rp655.000 / 3. Skenario:
  - 3 GH, GH3 nonaktif lalu musim ditutup;
  - salinan beku dan Keuangan: Rp655.000, 3 penjualan, TC Rp24.000.000, per GH GH 1/2/3;
  - GH2 dinonaktifkan sesudah tutup: semua angka tetap (chip, Halaman musim, lembar biaya 3 GH, Excel total 655000 dan "3 GH");
  - dibuka kembali: hanya GH 1 aktif, sehingga Rp450.000, 1 penjualan, TC Rp8.000.000.
- Bagian tutup musim dari `test_inactive_greenhouses_leave_farm_season_finance` dipindah ke tes baru. Bagian musim berjalan tidak berubah.
- Android `FinanceOverviewUiTest.perGreenhouseUsesLineShares`: baris GH nonaktif yang dikirim server kini tampil (Rp90.000). Tes ini gagal dulu, lalu lulus.

| Pemeriksaan | Hasil |
|---|---|
| Backend PHPUnit (`inofarm_test`) | 386 tes / 11.281 assertion, lulus |
| JVM | 332, lulus |
| Lint | 0 error, 20 warning |
| `FinanceOverviewUiTest` (emulator `Inofarm_Botanical_API30`, fixture) | 13/13 |
| Kontrak (`check-finance-contracts.py`) | lulus |

## Batas

- `inofarm_finance_local` tidak berubah: tanpa migration dan tanpa data baru. Musim 1 di sana masih berjalan, jadi angkanya di layar sama seperti sebelumnya. Belum dilihat di layar terhadap musim selesai dengan data asli.
- Salinan beku yang sudah ada sebelum perubahan ini tidak ditulis ulang. Di `inofarm_finance_local` belum ada musim yang ditutup.
- Rencana `hapus-data-pengelola` (branch lokal) disesuaikan terpisah. Dialog Nonaktifkan perlu menyebut bahwa musim selesai tetap menghitung GH ini.
