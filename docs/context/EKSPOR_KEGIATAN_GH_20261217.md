# Ekspor kegiatan harian GH — 17 Desember 2026

Melanjutkan [checkpoint audit](CHECKPOINT_EKSPOR_KEGIATAN_GH_20261217.md) dari d2c24c8b. Implementasi di fitur-ekspor-riwayat-kegiatan-gh, basis a6c66066. Tidak ada migrasi atau dependensi produksi baru.

## Penggunaan

Di Riwayat → Kegiatan → Ekspor Excel, pengelola memilih satu GH, musim, lalu periode. Seluruh musim menjadi pilihan awal tanpa filter tanggal. Hari ini, 7 hari terakhir, bulan ini dan rentang kustom memakai kalender WIB. Filter kelompok dan status Riwayat tidak membatasi ekspor. Pratinjau menghitung kegiatan yang sudah diterima server dan memberi tahu jumlah versi yang perlu diperbaiki. File disimpan melalui pemilih dokumen Android. Buka memerlukan pembaca XLSX dan Bagikan membuka pilihan aplikasi.

## Kontrak dan keputusan

- GET /api/v2/reports/activity-export/preview dan GET /api/v2/reports/activity-export memerlukan sesi pengelola, greenhouse_id dan season_id anggota GH. Android menerjemahkan musim kebun ke ID musim GH. Server memeriksa relasi dan peran kembali dalam ScopedRead. from dan to opsional serta inklusif. Rentang memakai tanggal mulai hingga hari ini atau penutupan, diperluas bila ada catatan aktif di luar batas hingga hari ini.
- Pratinjau mengembalikan data.count, excluded, filename, window_start, window_end, from dan to. Rentang kosong dengan nol kegiatan memiliki count 0. Unduhan tanpa kegiatan menghasilkan 422 activity_export_empty. Server membaca ulang versi terkini saat unduh sehingga jumlah bisa berubah setelah pratinjau. Aplikasi memverifikasi SHA-256 dan membatasi file hingga 8 MiB mengikuti transport ekspor musim.
- ActivityExport mengambil hanya versi aktif. Keputusan invalid hanya mengecualikan versi terkait. Koreksi sah masuk kembali. Catatan umum identik dari satu formulir yang juga memiliki bagian lain disaring jika waktu dan isi sama tanpa observasi tambahan. Catatan berbeda tetap dipertahankan. Identitas pencatat tidak dijadikan kolom atau metadata. Keterangan bebas tetap sesuai isian.
- ActivityExportRows mengurutkan berdasarkan tanggal tampil dan jam kejadian WIB. Tanggal semprot berbeda memakai tanggal semprot tanpa jam palsu. Umur memakai data catatan atau snapshot umur versi terkait. Dua pengukuran sebelum dan sesudah injeksi pada jam sama tetap terpisah. Aturan input satu formulir per GH per hari tetap berlaku.
- ActivityWorkbook menulis XLSX baru tanpa mengambil data pribadi atau nilai bawaan template. Sheet Pemupukan dan Stadia Tumbuh memakai tabel B–J dan L–Q, warna acuan, sel gabungan untuk tanggal serta umur berurutan, stadia terakhir diteruskan hingga perubahan berikutnya. Volume L dan mL dijumlahkan per kegiatan dalam liter. Gram dan dosis asli tetap terbaca. Sheet Riwayat Kegiatan memakai tabel A–F panjang dengan header beku dan filter. Kegiatan dilewati hanya muncul di sana beserta alasan. Panen dan keuangan tidak diambil.
- Implementasi Android berada di ManagerHistory, ActivityExportSheet, ActivityExport, HistoryRepository dan SeasonExportTransport. API didokumentasikan di contracts/v2/openapi.json.

## Bukti verifikasi

- Guard database lulus sebelum pengujian MySQL inofarm_test di port 3307. ActivityExportTest mencakup akses, periode, koreksi, pembatalan, isolasi GH, panen dan biaya, penanda injeksi, stadia, duplikasi formulir, penyemprotan, formula literal, unit dan 106 kegiatan.
- AVD Inofarm_Botanical_API30, API 30. Pembaruan di tempat com.inofarm.jogja.finance berhasil. Tampilan Riwayat dan lembar ekspor terbuka. Sesi yang tersimpan sudah kedaluwarsa sehingga alur lengkap memakai paket terisolasi com.inofarm.jogja.finance.ghcheck dan Laravel testing pada port 8001, akun sintetis pekerja dan pengelola. Fixture dibersihkan melalui skrip proyek.
- Uji perangkat menunjukkan pesan kosong untuk Hari ini dan dua kegiatan untuk 7 hari terakhir. Simpan ke Downloads berhasil. Menu berbagi terbuka tanpa mengirim file. AVD tidak memiliki pembaca XLSX. File hasil simpan dibuka di Microsoft Excel desktop. Riwayat berisi dua baris tanggal 16 Desember 2026, HSS 77, jam 08.00 dan 16.00 dengan PPM 1080 dan 1160. SHA-256 sampel perangkat b5261f3303af4a4f8b57bba193c3f08f34864cb37d8036285f872c925dcd6250.
- Sampel uji tata letak terpisah dengan 160 semprotan dibuka di Excel dan dicetak ke PDF 15 halaman. Verifikasi filter, sel gabungan, header berulang dan catatan 1.000 karakter. Teks yang sangat panjang dapat terpotong di cetakan karena batas tinggi baris. Tidak ada uji ponsel fisik, TalkBack atau seluruh skenario rotasi dan proses mati.
- Pemeriksaan check-finance-context.py masih gagal pada tautan dokumen lama ke berkas yang tidak ada di checkout, sebagaimana tercatat pada checkpoint.
- Hasil akhir PHPUnit 548 tes dan 15.210 asersi lulus, termasuk delapan tes ekspor. Tes JVM 435 lulus. assembleDebug, pemeriksaan kontrak, Pint dan git diff --check lulus. Lint Android mencatat 0 error, 21 peringatan dan 1 petunjuk. Pemisah teks musim diverifikasi ulang di aplikasi utama setelah build akhir.

## Revisi stadia berkelanjutan

- Ekspor membaca stadia selesai dan aktif dari musim GH yang dipilih, termasuk sebelum awal periode. Keputusan perlu diperbaiki untuk versi tersebut mengecualikannya. Kolom H sebelum pengamatan pertama tetap kosong. Saat jamnya sama, stadia berlaku sejak baris pertama pada jam tersebut. Perubahan sore tidak mengisi mundur pengukuran pagi.
- Kalender harian meneruskan fase pada tanggal tanpa kegiatan di dalam rentang ekspor. Rentang yang sama sekali tidak memuat kegiatan tetap mengikuti aturan ekspor kosong. Kolom H menggabungkan baris berturut-turut yang fasenya sama, termasuk lintas tanggal. Tulisan diputar 90 derajat bila muat, selebihnya dibungkus horizontal. Fase sebelumnya tidak menambah jumlah kegiatan atau baris riwayat.
- Untuk musim dengan banyak kelompok, stadia lama khusus kelompok hanya diteruskan pada kelompok itu. Stadia seluruh GH berikutnya mengganti fase kelompok. Baris tanpa kelompok hanya mengambil fase seluruh GH bila terdapat beberapa kelompok.
- ExportStage merapikan spasi, kapitalisasi dan ejaan yang dikenali di kedua sheet, termasuk Vegetatif, Generatif dan Pembungaan dan polinasi. Label khusus tidak ditebak. Tidak ada penulisan ulang ke database.
- Verifikasi melalui ActivityExportTest, ExportStageTest dan Microsoft Excel desktop dengan unduhan API pada inofarm_test. Sampel 3–17 November mengambil fase dari 1 November dan menggabungkan H6:H11, H12:H16, H17:H20 serta H21:H24. Hari kosong 6 November tetap berada dalam blok Vegetatif.
