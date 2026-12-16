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

## Verifikasi lanjutan di laptop pemilik

Dasar pembanding `github/main` adalah `0aadaeb3`. Cabang awal `redesign-pekerja-botanical` diambil dari `c206208`, dengan `7960b6a` dan `8e4cf0e` di riwayat. `migrate:status --pending=1` melaporkan bahwa semua migration database aplikasi sudah diterapkan. PHPUnit dijalankan sebelum instrumentasi. Untuk Laravel di port 8001, kontrak penjaga database dipasang sebelum bootstrap dan permintaan baca HTTP membuktikan `APP_ENV=testing`, `SELECT DATABASE()` = `inofarm_test`, dan port MySQL 3307 sebelum fixture dibuat.

### Pemeriksaan kode bersama

Diff terhadap `0aadaeb3` tidak memuat backend, kontrak, migration, schema SQLite, dependensi, atau kode halaman Masuk. Perubahan di berkas bersama diperiksa sebagai berikut.

| Berkas | Jalur pengelola yang diperiksa |
|---|---|
| `BotanicalHome.kt` | Navigasi tetap empat tujuan dengan Catat di tengah, dan menggunakan ilustrasi Beranda yang sama. |
| `BotanicalForm.kt`, `BotanicalSheet.kt` | `WorkerBotanicalTheme` hanya menyediakan penanda pekerja ketika diaktifkan. Baku lembar Botanical tetap menahan dismiss lewat geser. |
| `FarmChrome.kt`, `FarmMenu.kt`, `FarmSkeleton.kt` | Cabang banner, kartu, dan warna skeleton baru mensyaratkan `LocalBotanicalWorker`. |
| `FormCanopy.kt`, `FarmDateFields.kt` | Header, langkah, bagian, dan bilah form mengambil variasi baru di lingkup pekerja. Pemilih tanggal dan jam Botanical tetap dipakai pengelola. |
| `ManagerSheets.kt` | Catat pengelola tetap membuka `ManagerRecordSheet`. Pilihan greenhouse berupa chip Botanical ada di cabang `botanicalWorker`. |
| `EntryForm.kt`, `HarvestScreen.kt` | Perubahan judul langkah, urutan bahan semprot, dan kartu total mengikuti cabang form pekerja. `EntryRules` tetap dipasang pada form pengelola. |
| `HistoryScreen.kt` | Riwayat dan detail pengelola memakai `ManagerHistory` dan `RecordDetailScreen`. Perbandingan konflik pengelola memakai `RecordConflictScreen`. |
| `AttachmentScreen.kt` | Medali lampiran Botanical yang baru dipilih untuk `UserRole.WORKER`. |
| `FinanceRoot.kt` | Beranda, Catat, Riwayat, detail, antrean dan Akun pengelola tetap diarahkan ke komponen pengelola. Cabang pekerja tidak mengubah daftar tujuan pengelola. |

### Ulangan awal

- PHPUnit di `inofarm_test`: 540 lulus, 14.833 asersi. Penjaga database lulus 4 tes dan 12 asersi pada pemeriksaan terpisah sebelum suite.
- Build aplikasi dan instrumentasi dalam paket uji berhasil. JVM 431 lulus dan pemeriksa kontrak lulus. Lint sempat berhenti di `AsyncExecutionService.getService`. Ulangan dengan JBR Android Studio dan satu worker berhasil.
- Build `main` di AVD yang sama: 4 lulus pada ulangan terfokus. `workerHomeShowsPlaceholdersOnlyWhenTheCacheIsSlow` dan `workerHomeCardShowsLastMeasurementAndSaveMessageAfterRecording` sama-sama lulus kali ini. Dua tes lainnya mengambil bukti layar pengelola dan Masuk.
- Uji Laravel awal membuktikan dua fase luring lulus. Proses aplikasi berganti sebelum pengiriman ulang. SQL menemukan dua catatan versi 1, masing-masing tepat satu audit, satu receipt, dan satu baris change feed setelah replay otomatis dan manual.
- Empat kegagalan putaran awal terjadi pada asersi pesan password lama, langkah Simpan keputusan yang belum dipanggil, pemilihan kartu Riwayat pengelola, serta penyiapan fase periode berjalan setelah greenhouse yang sama sudah punya isian. Ulangan login, draf setelah activity dibuat ulang, dan panen satu varietas lulus setelah asersi pesan diperbarui. Penghitungan panen dua varietas sekarang menyeleksi catatan dari isian tersebut agar tidak mencampurnya dengan satu panen dari fase draf.

### Checkpoint pengajuan PR draft

- Pemeriksaan build terakhir lulus untuk APK debug, APK instrumentasi, JVM, dan lint. JVM mencatat 431 lulus, 0 gagal, dan 0 dilewati. Lint dengan daemon baru selesai dengan 0 galat, 30 peringatan, dan 1 petunjuk.
- **Laravel nyata dan MySQL `inofarm_test`.** Tiga dari tujuh fase lulus penuh pada hasil terakhir tiap fase, yaitu login dengan password salah lalu keluar dan masuk lagi, pemulihan draf setelah activity dibuat ulang dan panen satu varietas, serta dua fase antrean luring. Tidak ada fase dilewati. SQL untuk kegiatan lengkap, panen dua varietas, enam keputusan kegiatan serta dua keputusan panen lulus. Fase gabungan itu masih gagal pada langkah keluar dari halaman detail pengelola setelah pemeriksaan, sementara API keuangan sudah menjawab 403 untuk pekerja. Fase koreksi kegiatan sempat membuktikan versi pengukuran pekerja berubah menjadi 2, PPM 950, dan 422 saat alasan kosong. Ulangan terhenti ketika node Riwayat dibuat ulang saat digulir. Fase umpan balik panen membuktikan pekerja membaca alasan pengelola dan revisi panen diterima, lalu tes gagal memicu penolakan server karena form bergabung dengan isian hari ini. Fase pengelola yang menetapkan periode berjalan berhenti mencari kolom EC pada bagian yang tertutup. Perbaikan tes terakhir untuk keluar, memilih baris Riwayat, membuka bagian pengukuran, dan memakai tanggal lampau untuk penolakan belum diulang terhadap Laravel.
- **Data tiruan di AVD API 30.** Empat tes pembanding lulus pada redesign. Di `main` putaran pertama 4 lulus, lalu putaran kedua 3 lulus dan 1 gagal, tanpa dilewati. `workerHomeCardShowsLastMeasurementAndSaveMessageAfterRecording` gagal sesekali di `main`. `workerHomeShowsPlaceholdersOnlyWhenTheCacheIsSlow` lulus di kedua putaran lokal. Pemeriksaan visual enam layar pengelola pada 393 dp dan huruf 1,0 menemukan tata letak dan kontrol yang sama. Selisih yang tampak berasal dari jam perangkat, jam pencatatan, dan waktu sinkron fixture. [Beranda, lembar Catat, dan form kegiatan](evidence/redesign-pekerja-20261216/verifikasi-lokal/pembanding-pengelola-1.png) · [Form panen, Riwayat, dan detail catatan](evidence/redesign-pekerja-20261216/verifikasi-lokal/pembanding-pengelola-2.png)
- Putaran cepat dengan data tiruan lulus 6 tes, gagal 1, dan melewati 0. Beranda terang dan gelap, pemilih greenhouse, dan Cek nutrisi semua greenhouse termasuk Lewati lulus. `workerHistoryShowsCheckStatusFiltersToOwnRecordsAndPicksDates` kehabisan waktu saat menunggu status catatan di daftar. Penyebabnya belum dipastikan.
- **Tangkapan baru dari Laravel nyata di AVD.** [Beranda](evidence/redesign-pekerja-20261216/verifikasi-lokal/beranda.png) · [Greenhouse](evidence/redesign-pekerja-20261216/verifikasi-lokal/greenhouse.png) · [Kegiatan](evidence/redesign-pekerja-20261216/verifikasi-lokal/kegiatan.png) · [Panen](evidence/redesign-pekerja-20261216/verifikasi-lokal/panen.png) · [Riwayat](evidence/redesign-pekerja-20261216/verifikasi-lokal/riwayat.png) · [Antrean luring](evidence/redesign-pekerja-20261216/verifikasi-lokal/antrean.png). Nama varietas dan kelompok yang identik kini tampil sekali di kepala halaman greenhouse pekerja.
- Paket utama `com.inofarm.jogja.finance` dipasang dengan `adb install -r`. `MainActivity` terbuka dan tercatat aktif di `Inofarm_Botanical_API30`. Setelan emulator saat selesai 1080 × 2340, 440 dpi, huruf 1,0, dan mode sistem terang. Server uji dihentikan, fixture buatan sesi ini dibersihkan melalui penjaga database, dan emulator dimatikan.
- **Pemeriksaan yang masih terbuka.** Suite instrumentasi penuh, semua kelas `Botanical*Test`, kelengkapan matriks terang dan gelap di 393/360 dp dan skala huruf 1,0/2,0, pengukuran semua target sentuh, uji Laravel nyata untuk Cek nutrisi semua greenhouse dan kesiapan musim, ponsel fisik, serta TalkBack. Pemeriksa konteks juga masih gagal pada tautan lama di dokumen lokal di luar perubahan ini.
