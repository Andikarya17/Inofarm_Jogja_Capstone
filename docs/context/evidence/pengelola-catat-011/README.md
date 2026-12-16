# Catat pengelola · layar 011 · 15 Desember 2026

Branch pengelola-lembar-catat dari desain-pengelola (6a3c21a). Hanya lembar 011. Beranda, navigasi, form tujuan dan layar pekerja tetap memakai desain sebelumnya.

## Implementasi

FinanceRoot membuka ManagerRecordSheet untuk pengelola. Pemilihan GH menentukan musim dari keanggotaan dan varietas dari konteks lokal. GH belum semai tampil nonaktif. Musim ditutup mengunci tindakan. Belanja bahan dan Beli aset langsung membuka form masing-masing. BotanicalTokens, BotanicalIcon dan Fraunces tersedia untuk layar berikutnya.

## Pemeriksaan

- Inofarm_Botanical_API30, API 30. Pembaruan com.inofarm.jogja.finance di tempat. Sesi sudah berakhir saat pemeriksaan awal. Lembar dibuka dengan tujuh GH dari cache di kedua tema. Tidak ada pengiriman transaksi.
- assembleDebug, assembleDebugAndroidTest dan testDebugUnitTest lulus (418 tes JVM). ManagerRecordSheetTest lulus 4/4 di 393 dp huruf 1,0 dan 4/4 di 360 dp huruf 2,0. Pengaturan AVD dikembalikan.
- [Terang](light-pair.png) dan [gelap](dark-pair.png) menempatkan acuan di kiri dan hasil tes Compose emulator di kanan. Data contoh hanya di androidTest. Tangkapan lembar asli [terang](light.png) dan [gelap](dark.png) memakai 786 × 1297 px. Acuan dari screenshot/layar/011-catat.png dan screenshot/gelap-852/011-catat.png mulai y=407. Tinggi awal 1306 px. Setelah koreksi perataan chip, tinggi baris, padding dan inset, tinggi sama. [Tumpukan terang](light-overlay.png) dan [gelap](dark-overlay.png) memperlihatkan sisa perbedaan huruf dan ikon.
- Untuk merekam ulang, jalankan kelas ManagerRecordSheetTest dengan argumen instrumentasi capture=true. Ambil cache/catat-light.png dan cache/catat-dark.png dengan run-as pada paket debug.

## Batas dan lanjutan

Keterangan Beli aset memakai “Satu per transaksi” karena form sekarang hanya menerima satu aset. Status selesai panen seluruh kelompok belum tersedia di model lembar ini. Belum menguji TalkBack, perangkat fisik, seluruh rangkaian FinanceEntryUiTest atau simpan ke server. Pengujian langsung memakai cache, pengujian tombol memakai callback tes. Modal menggunakan gerak bawaan Material 3. Layar berikutnya menunggu tinjauan pengguna. Ikuti README paket desain dan lakukan commit terpisah per layar.
