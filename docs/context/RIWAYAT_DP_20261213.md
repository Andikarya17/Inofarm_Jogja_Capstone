# Penjualan dan pembayaran pengelola, 13 Desember 2026

Di Riwayat, empat pilihan berikon mengikuti contoh. Baris Penjualan dan pembayaran memakai lebar penuh agar label terbaca di ponsel. Daftar per tanggal menampilkan pembeli, nilai penjualan, metode, DP dan sisa jika tersedia. Pengelola membuka detail lalu Ubah penjualan dan pembayaran. Versi lama tetap dapat dilihat dari audit. Navigasi utama dan tema mengikuti aplikasi. Desain operasional memakai hierarki nominal, ritme daftar seragam dan transisi singkat saat berganti kategori.

Formulir menyediakan Lunas atau DP. QRIS, Transfer dan Tunai selalu terlihat. Untuk DP, metode wajib dan nominal harus lebih dari nol serta kurang dari total seluruh buah setelah pembulatan dua desimal. Sisa dihitung kembali ketika baris berubah. Penjualan lama tanpa DP tetap terbaca. Laporan tetap mengakui nilai penuh setelah pelunasan. Satu DP per penjualan, koreksi mengubah nominal tersebut. Pelunasan memakai tanggal dan metode di formulir. Stok dikurangi sekali.

Migration 30 menambah sales.down_payment nullable sesudah migration 29. API mempertahankan status unpaid selama masih ada sisa. Pasang migration sebelum menjalankan backend baru. Database pengguna tidak diubah.

## Verifikasi

- MySQL inofarm_test sesudah guard. FinanceSaleTest 7 lulus. Rangkaian 540 tes menghasilkan satu kegagalan OpenAPI karena nilai null pada penjualan lunas. Sesudah perbaikan skema respons, seluruh OpenApiParityTest lulus pada uji ulang (6 tes, 5.680 assertion). Rangkaian penuh tidak diulang. Pemeriksaan contracts/v2 lulus.
- Android 418 tes JVM lulus. Dua uji Compose di paket emulator terpisah dengan server simulasi lulus. Formulir menghitung Rp50.000 dikurangi Rp20.000 menjadi Rp30.000. Dari Riwayat, pengelola mengubah DP Rp400.000 lewat QRIS menjadi Lunas lewat Transfer dan mengirim revisi. Belum diuji pada ponsel fisik atau Android terhubung langsung ke Laravel.
- [Formulir DP](evidence/riwayat-dp-20261213/revisi-penjualan.png) dan [Riwayat](evidence/riwayat-dp-20261213/riwayat-penjualan.png) menggunakan data sintetis.
- Build APK debug dan lintDebug lulus.

## Penerapan lokal setelah permintaan pengguna

Sesudah pengujian di atas, database lokal inofarm_finance_local dicadangkan dengan checksum dan migration 30 diterapkan, status Ran batch 12. Build debug yang sudah ada dipasang sebagai pembaruan tanpa menghapus data pada Inofarm_Botanical_API30. MainActivity paket utama terverifikasi aktif. Tidak ada transaksi uji yang dibuat di database pengguna.
