# Checkpoint: ekspor riwayat kegiatan harian per GH (17 Desember 2026)

Pekerjaan dihentikan oleh pemilik pada tahap **audit dan perancangan**. Belum ada satu baris source (backend, Android, tes, kontrak) yang diubah. Dokumen ini hanya mencatat posisi terakhir supaya sesi berikutnya bisa lanjut tanpa mengulang audit.

## Posisi Git

| Hal | Nilai |
|---|---|
| Branch | `fitur-ekspor-riwayat-kegiatan-gh` (baru, dari `github/main`) |
| Worktree | `D:/Semester 7/Capstone 2/inofarm-ekspor-kegiatan` |
| HEAD awal | `a6c66066` = `github/main` (PR #116), status bersih saat dibuat |
| Checkout asli | `D:/Semester 7/Capstone 2/inofarm-jogja---hydroponic-iot-&-nutrition-manager`, branch `perbaikan-temuan-uji-k12`, berisi perubahan lokal pemilik. Tidak disentuh. |
| Push | Belum. Belum ada izin untuk push pada sesi ini. |

Worktree dipakai karena checkout asli kotor (sembilan file modified dan banyak untracked). Di worktree hanya disalin file ignored agar bisa menjalankan tes: `backend/vendor`, `backend/.env`, `backend/.env.testing`, `android/local.properties`. Tidak ada yang di-stage.

Catatan lingkungan: sandbox tidak bisa menulis ke `.git` maupun ke folder worktree lewat shell, jadi perintah Git dan perintah yang memakai worktree dijalankan di luar sandbox. Penulisan file memakai `write_file`. PHP ada di `.tools/php/php.exe` checkout asli (PHP 8.5.11), tidak ada di PATH. `openpyxl` belum terpasang. Keterjangkauan MySQL `127.0.0.1:3307` belum terverifikasi.

## Yang sudah selesai

1. Membaca `AGENTS.md`, `CLAUDE.md`, `HANDOFF_20261117.md` dan master prompt `MASTER_PROMPT_EKSPOR_KEGIATAN_GH.md`. Master prompt itu **untracked** di checkout asli dan tidak ikut branch ini; salin atau baca dari path asli.
2. Branch dan worktree dibuat dan diverifikasi (`rev-parse --show-toplevel`, `branch --show-current`, HEAD sama dengan `github/main`).
3. Excel referensi `Jadwal  MT 3 pemupukan dan stadia tumbuh Melon GH Krebet_093055.xlsx` dibaca dari XML. Berkas asli tidak diubah. Salinan kerja dan skrip bantu ada di folder scratch percakapan (di luar repositori).
4. Audit source backend yang relevan (daftar di bawah).

## Temuan dari Excel referensi

Dua sheet: `Sheet1` (jadwal pemupukan dan stadia) dan `Jadwal general` (daftar kegiatan). Isinya jadwal rencana, bukan kegiatan aktual.

- **Sheet1:** judul digabung `B3:H3`, rata tengah. Tabel kiri `B5:H5`: Tanggal, HSS / HST, PPM, PH, Stadia, penambahan pupuk (L), spray pupuk tambahan. Tabel kanan `J4:M5` (header digabung vertikal): HST, Tanggal, Bahan Spraying, Waktu. Tabel kanan punya urutan baris sendiri. Data mulai baris 6. Dimensi `B3:M90`.
- **Lebar kolom:** A 8, B 13,78, C 6, D 6,22, H 19,11, J 6,89, K 13,55, L 18,22, M 10,55. Tinggi header 43,2 dengan wrap.
- **Font:** isi tabel kiri Aptos Narrow 11. Tabel kanan dan header kanan Times New Roman 12. Semua sel tabel bergaris tipis penuh.
- **Format tanggal:** `[$-409]d\-mmm\-yyyy;@`, rata tengah.
- **Warna** (tema Office 2023, tint sudah dihitung):
  - PPM dan pupuk hijau muda `D9F2D0`.
  - pH biru muda `CAEEFB`.
  - Baris semprot sore oranye: `F6C6AD` untuk HST dan tanggal, `FBE3D6` untuk bahan dan waktu.
  - Baris semprot pagi hijau: `B4E5A2` untuk HST dan tanggal, `D9F2D0` untuk bahan dan waktu.
- **Stadia:** sel digabung vertikal per fase, teks diputar 90°.
- **Cetak:** hanya `pageMargins` bawaan, tanpa `pageSetup`.
- **Sheet2:** kolom `No, HSS/HST, Nama Kegiatan` ditulis dua blok berdampingan, bergaris tipis.
- **Properti pribadi yang tidak boleh terbawa:** `docProps/core.xml` (pembuat dan penyunting terakhir), `workbook.xml` (`absPath` folder pribadi), nama pada `app.xml`.

## Temuan dari source

- `SeasonWorkbook.php` adalah penulis XLSX minimal tanpa dependensi (ZipArchive + XMLWriter): tanpa warna, garis, sel gabungan, lebar kolom, freeze, filter atau pengaturan cetak. **Tidak cukup**; perlu penulis workbook baru yang berstyle, tetap tanpa dependensi baru (composer hanya punya Laravel, Sanctum, Dompdf).
- Pola unduhan backend: `FieldReportController::seasonExport` (header `Content-Type` xlsx, `Cache-Control: private, no-store`, `X-Content-SHA256`) dengan rute di `routes/api_v2.php` memakai middleware `finance-manager`. Akses lewat `ScopedRead::run` dan `GreenhouseAccess::require`.
- Rute `reports/{id}` memakai `whereUuid`, jadi `reports/activity-export` tidak bentrok.
- Tabel `activities`: `season_id` adalah **musim GH** (`seasons.id`), `planting_group_id` boleh null (catatan tingkat GH), `occurred_at` UTC, `activity_type` (`measurement|nutrition|spray|stage|general`), `work_state` (`completed|skipped`), `skipped_reason`, `manual_ec|ppm|ph`, `actual_stage`, `notes`, `entry_batch_id`, `age_basis` (`hss|hst`) dan `age_day`, `spray_date` dan `spray_period` (`morning|afternoon`), `observations` JSON (`measurement_moment`, `water_temperature_c`, `dissolved_oxygen_mg_l`, `plant_height_cm`, `leaf_count`, `leaf_width_cm`, `sample_basis`), `record_state` (`active|cancelled`), `version`. Baris `activities` selalu memuat versi terbaru; bahannya di `activity_materials` (diganti saat koreksi).
- Satuan nutrisi hanya `mL`, `L`, `gram` (`NutritionCatalog::UNITS`). Satuan dosis semprot bebas (misalnya `ml/L`), tidak boleh dikonversi ke liter.
- `EntryDraft` (Android): semua catatan satu isian berbagi `entry_batch_id`, waktu dan umur. **Catatan isian disalin ke setiap bagian**, dan baris `general` hanya dibuat bila isian hanya berisi catatan. Dua pengukuran sebelum dan sesudah inject memakai jam sama, dibedakan oleh `measurement_moment`.
- Musim kebun (`farm_seasons`) tidak punya `end_date`; tutupnya `closed_at` (UTC). Anggota GH (`seasons`) memuat `start_date` yang disamakan dengan musim kebun.
- `ActivityReviewService::current('invalid')` menandai versi yang diputuskan "Perlu diperbaiki".
- Android sudah punya pola unduh: `SeasonExportTransport`, `SeasonExportSheet`, `ReportExportHost`, `FarmSeasonArchiveScreen` (`CreateDocument`) dan `AttachmentViewer` (`FileProvider`, `ACTION_VIEW`). Belum dibaca: `ManagerHistory.kt`, `HistoryScreen.kt`, `BotanicalSheetBody`.

## Keputusan rancangan (usulan, belum diimplementasi, belum ditinjau pemilik)

1. **Parameter:** `greenhouse_id` dan `season_id` = id **musim GH** (`seasons.id`, sama dengan konvensi `GET activities`). Server memastikan musim itu milik GH tersebut (tidak cocok → 404). Opsional `from` dan `to` (`Y-m-d`, WIB).
2. **Endpoint:** `GET /api/v2/reports/activity-export` (XLSX) dan `GET /api/v2/reports/activity-export/preview` (JSON: nama berkas, jendela musim, rentang efektif, jumlah per jenis, jumlah yang dikecualikan). Preview dipakai Android untuk pesan "tidak ada kegiatan" sebelum pemilih lokasi berkas dibuka. Keduanya `finance-manager`.
3. **Jendela musim:** awal = `seasons.start_date`, atau tanggal kegiatan tertua bila lebih awal. Akhir = tanggal WIB `closed_at` bila selesai, selain itu hari ini WIB, atau tanggal kegiatan terakhir bila lebih akhir. `from`/`to` di luar jendela atau terbalik → 422. `from` inklusif, akhir eksklusif pada awal hari sesudah `to` (WIB).
4. **Respons kosong:** 422 dengan kode `activity_export_empty`, bukan berkas kosong.
5. **Filter data:** `record_state = active`; hanya versi sekarang; versi yang keputusan reviewnya "Perlu diperbaiki" dikecualikan dan dihitung di preview; baris `general` dilewati bila satu `entry_batch_id` punya bagian lain (catatannya sudah menempel); data pencatat tidak dibaca sama sekali.
6. **Sheet 1:**
   - Tabel kiri: satu baris per pengukuran, nutrisi atau stadia yang `completed`; hari tanpa kegiatan kiri tampil sebagai baris tanggal kosong; umur tidak dikarang.
   - Kolom pupuk: jumlahkan hanya bahan satuan `L` dan `mL` (ke liter) dalam satu catatan nutrisi; `gram` tidak dikonversi; semua bahan dengan jumlah dan satuan asli ditulis di Keterangan.
   - Stadia hanya pada baris catatan stadia (tanpa mengisi ke bawah).
   - Tabel kanan: satu baris per semprot; tanggal = `spray_date`; Jam hanya bila `spray_date` sama dengan tanggal WIB `occurred_at`; HST hanya bila `age_basis = hst`, umur HSS ditulis di Keterangan; Waktu Pagi/Sore; warna sore oranye dan pagi hijau seperti contoh.
   - Kolom HSS/HST berupa teks (`HSS 5`, `HST 12`); nilai EC/PPM/pH/liter berupa angka Excel; tanggal dan jam serial Excel; teks pengguna selalu string literal (aman dari awalan `=`, `+`, `-`, `@`).
   - Sel gabungan Tanggal dan HSS/HST hanya untuk blok berurutan yang identik.
7. **Sheet 2:** satu baris header, tanpa sel gabungan di badan tabel, filter otomatis, header dibekukan. Kegiatan yang dilewati hanya muncul di sini dengan status **Dilewati** dan alasannya.
8. **Pengurutan:** tanggal tampil, lalu jam (baris tanpa jam sesudah yang berjam), lalu sebelum-inject sebelum sesudah-inject, `created_at`, `id`.
9. **Berkas:** nama `Riwayat Kegiatan - [GH] - [musim] - [awal] sd [akhir].xlsx` dengan karakter terlarang dibuang dan `Content-Disposition` ber-`filename*`; `Cache-Control: private, no-store`; tidak membawa properti dokumen pribadi.
10. **Format tanggal sel:** `[$-421]d\-mmm\-yyyy;@` (Indonesia), selisih kecil dari contoh `[$-409]`.

## Belum dikerjakan

- Semua kode: `ActivityExportQuery`, pemeta kegiatan, penulis workbook berstyle, controller, rute, OpenAPI dan pemeriksaan kontrak, PHPUnit di `inofarm_test` (pekerja ditolak, GH tanpa akses, musim salah, rentang WIB, musim selesai, data kosong, koreksi, batal, dilewati, lebih dari satu halaman, tidak ada kebocoran data GH lain atau nama pencatat).
- Android: aksi **Ekspor Excel** di Riwayat → Kegiatan pengelola, lembar bawah (GH, musim, periode), unduh lewat `CreateDocument`, Buka dan Bagikan, penanganan galat, tes JVM.
- Verifikasi XLSX dengan pembaca independen dan perbandingan dengan referensi (termasuk cetak).
- Dokumentasi konteks fitur dan bukti.
- Terapkan ke AVD `Inofarm_Botanical_API30` tanpa menghapus data.

## Langkah lanjut

1. Pindah ke worktree di atas, `git status` untuk memastikan bersih.
2. Konfirmasi pemilik untuk keputusan rancangan yang paling berisiko: kecualikan versi "Perlu diperbaiki", Stadia tanpa isi-ke-bawah, endpoint preview tambahan, dan `season_id` sebagai id musim GH.
3. Mulai dari backend: query dan pemeta dengan tes, lalu penulis workbook, controller, kontrak.
4. Pastikan MySQL `127.0.0.1:3307` aktif dan jalankan `scripts/test-backend.ps1` hanya terhadap `inofarm_test`.
