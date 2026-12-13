# Revisi pengujian pengelola, 13 Desember 2026

Acuan lima halaman Revisi uni testing 13-11-2026.pdf. Contoh halaman 1 dan 5 memakai tanggal 16 dan 17 Desember dari sesi tanggal 13 Desember.

| Alur | Hasil yang diharapkan | Bukti |
| --- | --- | --- |
| Biaya variabel | Tanggal lampau dan mendatang lolos sampai payload dan API. Kelas diambil dari lembar atau baris manual. Tanggal biaya tetap dibatasi sampai hari ini WIB. | VcBatchTest, FinanceSpendTest |
| Penjualan | Tanpa centang lunas, tanggal jual tersimpan dan cara bayar disembunyikan. Stok berkurang satu kali. Ubah transaksi yang sama untuk mencatat tanggal pelunasan. | SaleDraftTest, FinanceSaleTest, FinanceEntryUiTest |
| Buat musim | Tambah greenhouse pada langkah kedua menyimpan GH dan langsung mencentangnya bersama pilihan lama. GH tetap ada bila pembuatan musim dibatalkan. | FarmSeasonUiTest |
| Beli aset | ID musim tersimpan pada draf. Pilihan dan pembagian Semua GH hanya mencakup anggota aktif musim berjalan yang dipilih. API memeriksa ulang keanggotaan. | AssetBuyDraftTest, FinanceAssetPurchaseTest, FinanceEntryUiTest |
| Tanggal beli | Tanggal lampau atau mendatang juga menentukan tanggal awal pemakaian. | AssetBuyDraftTest, FinanceAssetPurchaseTest |

## Batas dan penerapan

- Migration 29 memperluas CHECK status pembayaran. Terapkan sebelum menerima penjualan belum lunas. Pembayaran sebagian belum dimodelkan. Pelunasan memakai koreksi dengan aturan musim terbuka dan jejak audit. Hanya transaksi lunas dihitung sebagai penerimaan.
- Tanggal mendatang tetap membuat transaksi saat disimpan. Biaya variabel langsung masuk biaya musim. Pembelian aset langsung membuat aset dan pembayaran bertanggal sesuai isian. Tidak ada penjadwal atau buku anggaran terpisah.
- Operasi aset dari klien lama tanpa farm_season_id masih mengikuti aturan lama. Koreksi aset tidak memindahkan greenhouse.
- Uji API pada MySQL inofarm_test sesudah guard, 539 tes dan 14.578 assertion. Android 418 tes JVM. Empat uji Compose lulus dengan respons sintetis di paket emulator terpisah, mencakup langkah kedua pada skala huruf 2, tambah GH, penjualan belum lunas dan pemilih aset. Database aplikasi pengguna tidak diubah.
