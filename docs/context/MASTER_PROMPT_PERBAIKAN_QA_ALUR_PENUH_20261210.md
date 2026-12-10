# Master prompt: perbaikan temuan QA alur penuh (10 Desember 2026)

Salin seluruh isi dokumen ini sebagai pesan pertama ke sesi Claude Code baru di laptop ini. Folder kerja: `D:/Semester 7/Capstone 2/inofarm-jogja---hydroponic-iot-&-nutrition-manager`.

---

Kamu akan memperbaiki temuan dari QA satu alur penuh aplikasi Inofarm yang dijalankan 10 Desember 2026. Laporan QA-nya ada di `docs/context/QA_ALUR_PENUH_20261210.md` (belum di-commit), buktinya di `outputs/qa-alur-penuh-20261210/`. Semua keputusan produk untuk perbaikan ini **sudah diambil pemilik** dan tertulis di bagian 3. Jangan membuka ulang keputusan itu; bila menurutmu ada yang salah, tanyakan dulu.

Pemilik berbicara bahasa Indonesia santai. Jawab dalam bahasa Indonesia yang sederhana dan ringkas, tanpa tanda pisah panjang (em dash).

## 1. Kenali proyeknya dulu

Baca, berurutan:

1. `CLAUDE.md` di root (paragraf musim kebun, alur keuangan satu form, Fase 2 sampai 5, aturan keuangan, kontrak API, aturan kerja), `AGENTS.md` di root dan `backend/AGENTS.md`.
2. `README.md` bagian "Cara kerjanya", "Peran dan fitur" dan "Setelah pull dari main".
3. `docs/context/QA_ALUR_PENUH_20261210.md` seluruhnya, terutama bagian 5 (temuan) dan 10 (dokumentasi).
4. `docs/context/MASTER_PROMPT_QA_ALUR_PENUH_20261209.md`: rencana QA yang menghasilkan laporan itu.
5. Spec terkait di `docs/superpowers/specs/`: `2026-11-30-musim-kebun-design.md`, `2026-12-08-alur-keuangan-satu-form-design.md`, `2026-12-08-beli-aset-fase-2-design.md`, `2026-12-09-laporan-musim-fase-3-design.md`.

Ringkasnya: aplikasi Android (Kotlin, Compose) + backend Laravel 13 / MySQL 8 untuk pencatatan operasional dan keuangan kebun melon hidroponik. Musim adalah wadah tingkat kebun (`farm_seasons`); GH masuk sebagai anggota. Angka resmi keuangan = lembar biaya standar FC/VC per musim kebun, utuh per GH, plus penjualan; uang nyata (belanja, aset, penyusutan) hanya pembanding. Tutup musim membuat salinan beku (Laporan musim) dan penyusutan otomatis; buka kembali membatalkan penyusutan otomatis itu; tutup lagi membuat "Salinan ke-2".

## 2. Aturan kerja

1. **Branch baru** `perbaikan-qa-alur-penuh` dari `github/main` terbaru (`git fetch github` dulu). Bila PR #112 (`docs-qa-alur-penuh`) belum di-merge, buat dari `github/docs-qa-alur-penuh` dan sebutkan itu ke pemilik. Folder ini punya file untracked milik pemilik (dokumen dan skrip di `docs/context/` dan `scripts/`): jangan dihapus, di-stage atau di-stash, kecuali `docs/context/QA_ALUR_PENUH_20261210.md` yang ikut di-commit di branch ini.
2. **Rencana dulu.** Sesudah membaca, tulis rencana singkat per temuan (file yang diubah, tes yang ditambah, bentuk UI bila ada), lalu **tunggu persetujuan pemilik** sebelum mengubah kode. Boleh memakai skill `superpowers:writing-plans` lalu `superpowers:executing-plans` (kerjakan sendiri, tanpa subagent, untuk hemat token).
3. **Tes dulu (TDD)** untuk setiap bug: tes yang gagal, perbaikan, tes lulus.
4. **UI memakai skill `impeccable` + `antislop`, bukan `ponytail`.** Backend boleh `ponytail`. Bagian layar yang tidak disebut di bagian 3 tidak boleh berubah tampilannya.
5. **Database:**
   - Tes backend dan uji emulator hanya di MySQL `inofarm_test` (`./scripts/test-backend.ps1` sudah menjaganya). Jangan jalankan PHPUnit bersamaan dengan tes perangkat.
   - **Jangan menulis apa pun ke `inofarm_finance_local`** kecuali di langkah uji ulang akhir (bagian 5), dan itu hanya sesudah backup dan izin pemilik.
   - Jangan `migrate:fresh`, `migrate:reset`, `migrate:rollback`, `db:seed`, restore, atau `scripts/local-database.ps1`. Perbaikan ini sebaiknya **tanpa migration**. Bila menurutmu migration tidak bisa dihindari, berhenti dan tanya pemilik.
   - Untuk uji emulator terhadap `inofarm_test`: jalankan Laravel dengan `php -S 127.0.0.1:8000` dari `backend/public` dengan `DB_DATABASE=inofarm_test` (jangan `artisan serve` dengan override `DB_DATABASE`, variabelnya dibuang). Buktikan databasenya dengan login akun fixture yang hanya ada di `inofarm_test`. Fixture yang ada di `scripts/*-device-fixture.php` (mis. `report-device-fixture.php`) boleh dipakai atau ditiru; fixture wajib dibersihkan sesudahnya.
6. **Emulator** hanya `Inofarm_Botanical_API30`, mode terang, `-gpu swiftshader_indirect`. Pasang APK dengan `adb install -r`. Jangan uninstall aplikasi atau Clear data. Setiap `connectedDebugAndroidTest` wajib `-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true`. Matikan emulator sesudah selesai.
7. Jangan mengubah `backend/.env`, `JAVA_HOME`, SDK atau konfigurasi git. JDK: `C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot`. Jangan menambah dependency.
8. **Commit** per temuan sesudah tesnya lulus, hanya file tugas. Pesan commit bahasa Indonesia gaya proyek (`fix(android): ...`, `fix(backend): ...`, `docs: ...`). **Push dan PR hanya sesudah pemilik mengizinkan.** Jangan force-push, jangan merge ke `main`.
9. Kamu tidak mengetik password. Bila aplikasi meminta login dengan akun asli, minta pemilik yang login.

## 3. Yang diperbaiki (keputusan pemilik 10 Desember 2026)

### P0-1. Musim yang sudah ditutup bisa dibuka kembali dari aplikasi

Masalah: `FarmSeasonPage` hanya dibuka dari kartu musim **berjalan** di Beranda (`farmSeasonNav.openSeason`, satu-satunya pemanggil di `FinanceRoot.kt`). Sesudah musim ditutup dan halamannya ditinggalkan, tidak ada jalan kembali. Tombol "Buka kembali" di Kelola memakai jalur lama `seasons/{id}/reopen`, yang ditolak server (`use_farm_season`, `MasterService.php`) untuk musim dengan lebih dari satu GH.

**Keputusan:** jalan masuknya **dari Laporan musim**. Halaman salinan (`FarmSeasonArchiveScreen`) mendapat tautan/tombol **"Buka halaman musim"** yang membuka `FarmSeasonPage` musim itu; di sana sudah ada **Buka kembali**. Beranda tidak berubah.

Periksa juga:
- `FarmSeasonPage` memuat musim yang sudah selesai dengan benar (data, tombol Buka kembali, Kembali kembali ke halaman salinan, bukan ke Beranda).
- Sesudah Buka kembali: penyusutan otomatis musim itu batal; tutup lagi mengaktifkan lagi penyusutan yang sama (tidak dobel) dan membuat "Salinan ke-2"; Salinan ke-1 tetap ada. Backend untuk ini sudah ada dan teruji di Fase 2/3; yang perlu dibuktikan adalah alurnya dari layar.
- Pesan galat jalur lama di Kelola ("Tutup atau buka musim ini dari halaman musim kebun.") sekarang ada jalannya. Bila mudah, tombol Buka kembali di Kelola untuk musim kebun berisi lebih dari satu GH mengarahkan ke halaman musim, bukan memanggil jalur lama. Tanyakan pemilik bila ini mengubah tampilan Kelola lebih dari sekadar aksi tombol.

### P1-1. Kembali dari form Biaya standar tanpa konfirmasi

Masalah: `financehome/StandardCostScreen.kt` tidak punya `BackHandler`. Kembali (tombol sistem atau panah) membuang isian yang sudah diubah tanpa bertanya.

**Perbaikan:** bila ada isian yang berubah, Kembali menampilkan dialog **"Buang isian ini?"** yang sama dengan form pengelola lain (Buat musim, Belanja, Penjualan). Tanpa perubahan, langsung kembali. Pakai komponen dialog yang sudah ada, jangan membuat yang baru.

### P1-2. Lembar biaya musim baru tersalin diam-diam dari musim lain

Masalah: `backend/app/Domain/Finance/SeasonCostSheetService.php` `ensureForFarmSeason`. Keanggotaan GH baru mendapat `seasons.sequence = 1`, lalu `linkNumberedSheet`/cabang `$sequence !== null` menyalin "lembar nomor 1" (milik Musim 1). Akibatnya musim baru yang belum diisi langsung tampil dengan TC Rp9.000.000 dari musim lain. Cabang cadangan "musim kebun sebelumnya menurut tanggal" tidak pernah dipakai untuk musim baru.

**Keputusan:** lembar musim kebun **baru** disalin dari **musim kebun sebelumnya menurut tanggal mulai** (aturan yang sudah ada di cabang cadangan: `start_date` lebih awal, seri dipecah nama), atau 7 baris wajib kosong bila tidak ada musim sebelumnya. Layar Biaya standar dan ringkasan Keuangan menampilkan keterangan yang jelas, misalnya **"Disalin dari Musim 1. Periksa angkanya sebelum dipakai."**, sampai pengelola menyimpan lembar itu sendiri.

Batasan:
- **Lembar yang sudah ada tidak boleh berubah** (termasuk lembar musim hasil backfill dan lembar `dd0d4cd2…` milik musim uji di database asli). Perbaikan hanya berlaku untuk lembar yang dibuat sesudahnya. Jalur transisi untuk musim kebun hasil backfill (yang memang memakai lembar bernomor) harus tetap jalan; tes lama harus tetap lulus. Bedakan musim kebun baru dari hasil backfill dengan cara yang paling sederhana dan bisa diuji, lalu jelaskan pilihanmu di rencana.
- Sumber salinan perlu diketahui klien untuk keterangan itu. Utamakan tanpa migration (mis. dari audit pembuatan lembar, atau field yang dihitung server di respons lembar). Bila perlu kolom baru, berhenti dan tanya pemilik.
- Bila respons API berubah, perbarui `contracts/v2/` (OpenAPI dan schema) dan pastikan `check-finance-contracts.py` lulus.

### P2-8. Tanggal semprot bawaan = hari ini

Masalah: di form Catat kegiatan, tanggal semprot terisi hari ini, bukan tanggal kegiatan yang sudah diisi di atasnya. Mudah tersimpan dengan tanggal berbeda (bukti E1-08).

**Perbaikan:** tanggal semprot mengikuti tanggal kegiatan selama pengguna belum mengubahnya sendiri. Bila pengguna sudah memilih tanggal semprot sendiri, jangan ditimpa. Cari kodenya di `feature/activities/`.

### P2-3. Sisa Cacat tidak dihitung sebagai buah belum terjual

Masalah: close-check dan Ringkasan panen hanya menghitung Layak sebagai stok belum terjual ("A 45 kg, B 20 kg", "stok belum terjual 330 kg"), padahal Cacat juga dijual (penjualan Perorangan G3). Sisa Cacat 18 kg tidak disebut. Kemungkinan di `backend/app/Domain/Cultivation/FarmSeasonService.php` (close-check), `FarmSeasonHarvestSummary.php`, dan layar `feature/farmseason/FarmHarvestSummaryScreen.kt` / `FarmSeasonDialogs.kt`.

**Perbaikan:** sisa belum terjual menghitung Layak dan Cacat, dengan rincian Layak/Cacat bila tempatnya ada. Periksa apakah angka yang sama dipakai di salinan beku dan PDF (`FarmSeasonArchive.php`, `FarmSeasonReportPdf.php`); **salinan lama tidak boleh berubah**, hanya salinan baru. Bila mengubah salinan baru berisiko mengubah hash atau isi laporan lama, tanya pemilik dulu.

### P2-2. Halaman GH sesudah musim ditutup menulis "Belum ada panen"

Masalah: sesudah musim ditutup, halaman GH UJI ALUR A menulis "Riwayat panen: Belum ada panen", padahal GH itu memanen 196 kg di musim tersebut (bukti I5-02). Cari sumbernya (kemungkinan layar halaman GH di `feature/managerhome/` atau `feature/context/` yang hanya membaca periode berjalan). **Perbaikan:** riwayat panen GH tetap menampilkan panen dari musim yang sudah selesai, atau minimal kalimatnya tidak menyatakan belum ada panen. Tentukan perilakunya di rencana.

### Penjelasan di Beli aset "Semua GH" (bukan bug)

"Semua GH" di Beli aset memang berarti **semua GH aktif di kebun**, sesuai spec Fase 2 (aset sering dibeli sebelum musim). **Keputusan:** perilakunya tetap, tetapi form menulis dengan jelas GH mana saja yang ikut sebelum Ringkasan, misalnya **"Dibagi ke 6 GH: GH1, GH2, GH3, …"** (urut nama). Kode: `feature/assets/AssetBuyScreen.kt`, `AssetBuyOptions.kt`. Hanya teks keterangan; jangan mengubah pilihan atau pembagian.

### Dokumentasi

1. **`CLAUDE.md`:**
   - paragraf "Hapus data pengelola" menulis "tersisa GH1 dan GH2"; database 10 Desember masih memuat GH3, Musim 2, "GH 1 Musim 4" dan "musim 4 th 2026". Ganti dengan kalimat yang tidak mengklaim isi database saat ini, atau tambahkan catatan kondisi 10 Desember dari laporan QA;
   - bagian "Struktur source dan navigasi": wizard sekarang **dua** langkah; Catat pengelola berisi Kegiatan, Panen, Penjualan, Uang keluar; halaman GH tidak punya bagian "Pengaturan" (periksa tab sebenarnya di kode); hapus "belum diverifikasi di emulator" untuk pengelola bila memang sudah (rujuk bukti yang ada);
   - tambahkan paragraf baru di atas berisi QA alur penuh 10 Desember dan perbaikan ini (branch, hasil tes, bukti, batas), gaya sama dengan paragraf lain.
2. **Perintah backup.** `scripts/backup-mysql.ps1` bawaannya menghapus backup lebih dari 14 hari di folder tujuan (`-RetentionDays 14`). **Jangan ubah skripnya.** Tambahkan `-RetentionDays 3650` dan satu kalimat penjelasan di setiap perintah backup yang ditujukan ke `D:/inofarm-backup` di `README.md` dan `docs/context/MASTER_PROMPT_QA_ALUR_PENUH_20261209.md`.
3. **`docs/context/MASTER_PROMPT_QA_ALUR_PENUH_20261209.md`:** hapus peringatan bahwa PRD/README belum diperbarui (sudah, commit `1255c8d`), dan perbaiki kalimat "Data GH3/Musim 2 dari QA itu sudah dibersihkan pemilik".
4. **`README.md` "Cara kerjanya" langkah 5:** sebutkan bahwa musim selesai dibuka lagi dari Laporan musim → Buka halaman musim → Buka kembali.
5. Bukti di `docs/context/PERBAIKAN_QA_ALUR_PENUH_EVIDENCE_20261210.md` (lihat bagian 6).

### Di luar cakupan (jangan dikerjakan)

P2 lain dan semua P3 dari laporan QA (nama varietas terpotong, PP/DPP "0,7 tahun", panah "Kembali ke Beranda" di Laporan musim, "tercatat" hanya di layar Ubah, "Terakhir: HST", tampilan dua varietas, nama berkas `-v3`, urutan GH, kalimat wizard, `paid_at` WIB, penugasan pengelola oleh wizard, kalender Kelayakan, dll.). Catat di bukti sebagai "belum dikerjakan" supaya tidak hilang. Juga jangan mengubah data uji QA di database asli selain yang tertulis di bagian 5.

## 4. Pemeriksaan wajib sebelum selesai

```powershell
./scripts/test-backend.ps1
./scripts/build-android.ps1 -JavaHome "C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot" -SdkPath "$env:LOCALAPPDATA/Android/Sdk"
./.tools/finance-contracts-venv/Scripts/python.exe scripts/check-finance-contracts.py
python scripts/check-finance-context.py
```

Pembanding terakhir (CLAUDE.md, Fase 4/5): backend 532 tes, JVM 396, lint 0 error, kontrak lulus. Angka baru harus naik karena tes baru, tanpa tes lama yang gagal.

Instrumentasi: jalankan tes UI yang menyentuh layar yang diubah (mis. `FarmSeasonUiTest`, `FinanceOverviewUiTest`, tes Biaya standar dan form kegiatan yang relevan) dengan penanda `leaveApksInstalledAfterRun`. `FinanceEntryUiTest` punya kegagalan lama; bandingkan per tes dengan baseline, jangan anggap semuanya regresi.

Uji emulator terhadap `inofarm_test` (fixture: satu musim kebun dua GH, lembar biaya terisi, satu aset, panen Layak dan Cacat, satu penjualan Cacat, lalu musim ditutup):
- Laporan musim → salinan → Buka halaman musim → Buka kembali → penyusutan batal (SQL) → Tutup musim → Salinan ke-2, penyusutan tidak dobel, Salinan ke-1 tetap.
- Buat musim kebun baru sesudahnya: lembar biaya tersalin dari musim sebelumnya menurut tanggal, dengan keterangan; sesudah Simpan keterangannya hilang.
- Biaya standar: ubah satu baris, Kembali → "Buang isian ini?"; Batal tetap di form; Buang kembali tanpa menyimpan (SQL versi lembar tetap).
- Catat kegiatan: ubah tanggal kegiatan → tanggal semprot ikut; ubah tanggal semprot sendiri → tidak tertimpa.
- Close-check dan Ringkasan panen menyebut sisa Cacat.
- Halaman GH sesudah musim ditutup tidak menulis "Belum ada panen".
- Beli aset Semua GH menulis daftar GH yang ikut.
- Huruf 2,0 dan lebar 360 dp untuk tombol/teks baru.

## 5. Uji ulang akhir di database asli (hanya dengan izin)

Sesudah semua di atas lulus, **tanya pemilik** apakah boleh menguji ulang I5 dan I6 dari QA pada **Musim Uji Alur Des 2026** (id `705c87b2-af20-4047-8c8b-3b77bb4eff01`, data uji, sudah ditutup) di `inofarm_finance_local`. Bila diizinkan:

1. Backup: `./scripts/backup-mysql.ps1 -OutDir D:/inofarm-backup -EnvFile backend/.env -RetentionDays 3650`. Catat berkas dan SHA-256.
2. `php backend/artisan migrate:status --pending=1` harus kosong (bila perbaikan tanpa migration, tetap kosong). Bila ada yang tertunda, berhenti dan tanya.
3. Jalankan backend asli dengan `./scripts/start-backend-for-studio.ps1`, pasang APK baru (`adb install -r`), pemilik login sebagai pengelola.
4. Laporan musim → Musim Uji Alur Des 2026 → Buka halaman musim → **Buka kembali** → periksa penyusutan otomatis batal (SQL SELECT) → **Tutup musim** → penyusutan kembali Rp280.000 (A Rp167.500, B Rp112.500), "Salinan ke-2" tampil, Salinan ke-1 tetap.
5. Potret sebelum/sesudah baris milik data asli (GH1, GH2, GH3, Musim 1, Musim 2 dan musim lain yang bukan uji): harus identik. Jangan menyentuh musim lain. Jangan membuat musim baru di database asli. SQL hanya SELECT.
6. Kondisi akhir musim uji: **selesai**, dengan Salinan ke-1 dan ke-2. Data uji tetap tidak dihapus.

## 6. Hasil akhir

1. **Bukti** `docs/context/PERBAIKAN_QA_ALUR_PENUH_EVIDENCE_20261210.md`: per temuan apa yang diubah (file dan commit), tes yang ditambah, angka tes sebelum/sesudah, langkah emulator dengan hasil layar = SQL, uji ulang database asli bila dijalankan (backup, potret, hasil), temuan baru bila ada, dan daftar "belum dikerjakan" (P2/P3 di luar cakupan, ponsel fisik, TalkBack, mode gelap).
2. **`CLAUDE.md`** diperbarui (bagian 3, Dokumentasi).
3. Laporan QA `docs/context/QA_ALUR_PENUH_20261210.md` dan master prompt ini (`docs/context/MASTER_PROMPT_PERBAIKAN_QA_ALUR_PENUH_20261210.md`) ikut di-commit di branch ini, apa adanya.
4. Ringkasan pendek di chat untuk pemilik: apa yang diperbaiki, hasil tes, hasil uji ulang I5/I6, apa yang belum, dan pertanyaan apakah boleh push dan membuat PR.
