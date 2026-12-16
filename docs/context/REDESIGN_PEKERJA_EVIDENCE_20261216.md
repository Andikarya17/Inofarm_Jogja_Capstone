# Redesign pekerja Botanical, 16 Desember 2026

Cabang `redesign-pekerja-botanical` berangkat dari `main` `0aadaeb3` (merge PR #115). Pemilik menyetujui Beranda setelah Tahap 2. Tahap 3 menerapkan Konsep A pada sembilan bagian di bawah. Tema Botanical diterapkan di layar pekerja sesuai alur yang sudah ada. Form pekerja memakai kontrol tanggal dan jam Android, simpan draf, Periksa dan Kirim.

## Padanan layar

Nomor mengikuti [daftar layar Konsep A](../design/claude-inofarm/LAYAR.md). Padanan menentukan tampilan. Perilaku pekerja mengikuti aplikasi.

| Layar pekerja | Acuan pengelola | Pemakaian |
|---|---|---|
| Navigasi bawah, header, dan Beranda | 005, 010 | Ilustrasi kebun, sapaan, kartu, serta navigasi dengan Catat di tengah. Pekerja punya ringkasan pekerjaan dan kartu greenhouse. |
| Greenhouse dan jadwal hari ini | 028, 030, 092 | Kepala greenhouse, kartu kosong, dan baris jadwal. |
| Lembar Catat dan pilihan greenhouse | 011, 013, 060 | Tata letak lembar dan pemilih greenhouse. 060 menjadi acuan peringatan saat musim ditutup. |
| Form kegiatan, pengukuran sebelum dan sesudah inject, nutrisi, semprot, stadia, dan Periksa | 014–019, 132 | Kartu isian, ringkasan, dan pesan galat. Tombol pekerja tetap Simpan sebagai draf, Periksa, dan Kirim. |
| Panen satu atau dua varietas dan Periksa | 020, 074, 131 | Isian Layak dan Cacat per varietas. Susunan Periksa memakai 016. |
| Cek nutrisi semua greenhouse dan Lewati | 011, 014, 016 | Pemilihan greenhouse, isian pengukuran, dan langkah Periksa. Paket desain tidak memuat alur cek berurutan. |
| Riwayat, filter, detail, koreksi, dan lampiran | 033–035, 040–042, 073, 105 | Status, daftar, detail catatan dan lampiran. Koreksi memakai kartu form 014 dan urutan 016, dengan alasan wajib. |
| Catatan perlu diperbaiki dan progres panen | 051–053, 097, 100–101 | Daftar dan alasan dari pengelola. Kartu target dan progres memakai data pekerja. |
| Belum terkirim, catatan ditolak, konflik, dan akun | 050, 072, 115–116 | Akun, antrean, serta kartu perbandingan dan alasan penolakan. |
| Kosong, memuat, galat, luring, dan sesi berakhir | 004, 006–009, 030, 053 | Pesan sesuai keadaan perangkat dan sesi. Halaman Masuk memakai implementasi dari main. |

## Pemeriksaan

- Main. APK debug terpasang dengan `adb install -r` di `Inofarm_Botanical_API30`. JVM 431 lulus. Lint awal berhenti di pengecualian internal `AsyncExecutionService.getService`.
- Tahap 2. Build APK aplikasi dan APK instrumentasi berhasil. JVM 431 lulus. Lint yang diulang dengan satu worker lulus dengan 0 galat, 30 peringatan dan 1 petunjuk sebelum penyelarasan jarak tepi, ikon buka greenhouse, dan skala label navigasi.
- Kontrak. `check-finance-contracts.py` lulus.
- Baseline backend. `test-backend.ps1` berjalan dengan PHP 8.6.0 dan instance MySQL terpisah yang diverifikasi memakai `inofarm_test`. Guard lulus 4 tes dan 12 asersi. Putaran penuh mencatat 540 tes, 14.818 asersi dan 2 galat saat menulis bukti ke folder `tmp` yang belum tersedia. Kedua tes lulus pada ulangan terfokus dengan folder `tmp` tersedia, dengan 51 asersi. SQL mengonfirmasi migration 29 dan 30 terpasang di `inofarm_test`. Tes backend dan perangkat dijalankan bergantian.
- Regresi perangkat terfokus. 16 dari 18 tes lulus, termasuk `WorkerContextUiTest`, `BotanicalRecordTest` pengelola, dan tes navigasi serta antrean pekerja. `workerHomeShowsPlaceholdersOnlyWhenTheCacheIsSlow` kehabisan waktu saat merekam screenshot Compose. `workerHomeCardShowsLastMeasurementAndSaveMessageAfterRecording` tidak menemukan kontrol umur HST pada waktunya. Keduanya juga gagal pada titik yang sama saat dijalankan satu per satu pada build redesign dan build pembanding `main` `0aadaeb3`. Asersi kedua tes tetap utuh.
- Database aplikasi. Checkout baru belum memiliki `backend/.env`. Migration 29 dan 30 serta restart backend aplikasi belum diverifikasi.
- APK aplikasi utama hasil redesign terpasang dengan `adb install -r` dan `MainActivity` terlihat aktif. Alur perangkat terhadap Laravel nyata, seluruh suite instrumentasi, TalkBack dan ponsel fisik belum diuji pada tahap ini.

## Tangkapan layar

Emulator `Inofarm_Botanical_API30` menjalankan APK `-PperformanceTest`. Nama pengguna dan greenhouse berasal dari fixture MockWebServer. Tes Beranda memeriksa navigasi pekerja, tombol Catat, Perbarui, Akun, dan kartu greenhouse dalam kedua tema.

| Lebar dan skala huruf | Terang | Gelap |
|---|---|---|
| 393 dp, 1,0 | [Beranda](evidence/redesign-pekerja-20261216/beranda-pekerja-terang.png) | [Beranda](evidence/redesign-pekerja-20261216/beranda-pekerja-gelap.png) |
| 360 dp, 2,0 | [Beranda](evidence/redesign-pekerja-20261216/beranda-pekerja-terang-360dp-font200.png) · [kartu greenhouse](evidence/redesign-pekerja-20261216/beranda-pekerja-greenhouse-terang-360dp-font200.png) | [Beranda](evidence/redesign-pekerja-20261216/beranda-pekerja-gelap-360dp-font200.png) · [kartu greenhouse](evidence/redesign-pekerja-20261216/beranda-pekerja-greenhouse-gelap-360dp-font200.png) |

Tes tampilan juga berjalan pada 360 dp dengan huruf 1,0 dan 393 dp dengan huruf 2,0. Ukuran dan density asli emulator 1080 × 1920 pada 420 dpi dipulihkan, dengan skala huruf 1,0.
