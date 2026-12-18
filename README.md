# Inofarm: pencatatan operasional dan keuangan greenhouse melon

Aplikasi Android untuk kebun melon hidroponik Inofarm Jogja. Pekerja mencatat kegiatan harian dan panen di setiap greenhouse (GH). Pengelola memeriksa catatan itu, mengatur kebun, dan melihat biaya serta penjualan per musim tanam.

Semua data diketik manual di HP. Tidak ada sensor, IoT, ESP32 atau dosing otomatis; nama repo masih memakai nama lama proyek.

| Bagian | Teknologi |
|---|---|
| Aplikasi | Android (Kotlin, Jetpack Compose), minSdk 29 / Android 10 |
| Server | Laravel 13 + Sanctum, API di `/api/v2/` |
| Database | MySQL 8 |
| Penyimpanan di HP | SQLite terenkripsi untuk draf dan antrean offline |

## Cara kerjanya

Satu kebun punya beberapa **greenhouse**. **Musim** dibuat untuk seluruh kebun (nama bebas, tanggal mulai), lalu GH dimasukkan ke musim itu. Boleh ada dua musim berjalan, tetapi satu GH hanya ikut satu musim berjalan. Di setiap GH anggota ada satu atau dua **kelompok tanam** (varietas melon), dimulai dengan **Mulai semai**.

Urutannya di aplikasi pengelola:

1. **Tambah greenhouse** (wizard). GH baru bisa langsung masuk musim yang sedang berjalan, atau "Nanti saja".
2. **Buat musim** di Beranda dan pilih GH yang ikut (minimal satu GH yang belum ikut musim berjalan).
3. GH lain bisa ditambahkan dari **Halaman musim → Tambah greenhouse**.
4. **Mulai semai** di tiap GH, lalu catat kegiatan, panen dan penjualan. Saat mencatat, pengelola memilih musim dulu, lalu GH.
5. **Tutup musim** kapan saja. Hasilnya salinan yang tidak berubah lagi (Laporan musim). Musim yang sudah selesai dibuka lagi dari **Laporan musim → salinan musim itu → Buka halaman musim → Buka kembali**. Bila ditutup lagi, terbentuk salinan baru dan yang lama tetap ada.

Catatan bisa dibuat tanpa sinyal. Aplikasi menyimpannya di HP lalu mengirimnya ke server begitu ada koneksi; jumlah yang belum terkirim tampil di bagian atas layar.

## Peran dan fitur

Ada dua peran: **pekerja** dan **pengelola**. Akun dibuat oleh pengelola; tidak ada pendaftaran sendiri.

### Pekerja

Pekerja bisa mencatat di semua greenhouse yang aktif, tetapi tidak bisa melihat keuangan.

- **Beranda**: kartu per greenhouse berisi jadwal hari ini dan pengukuran terakhir, plus kartu "N catatan perlu diperbaiki".
- **Catat kegiatan** (pilih greenhouse, lalu satu form):
  - umur tanaman HSS/HST
  - pengukuran EC (wajib) dan PPM (opsional), sebelum dan sesudah inject sekaligus
  - nutrisi AB Mix dan nutrisi tambahan
  - penyemprotan per varietas
  - stadia/fase dan catatan bebas
- **Catat panen**: per varietas, dengan baris Layak dan Cacat (kg, jumlah buah opsional).
- **Simpan sebagai draf, Periksa, Kirim.** Catatan yang belum terkirim bisa dikirim ulang lewat "Kirim sekarang".
- **Riwayat**: kegiatan, pengukuran dan panen, dengan status Draf, Belum dicek, Sesuai atau Perlu diperbaiki.
- **Koreksi** catatan milik sendiri, dengan alasan wajib. Koreksi menjadi revisi baru yang dicek ulang.
- Progres panen dan "Cek nutrisi semua greenhouse".

### Pengelola

Pengelola adalah super admin: bisa mengakses semua greenhouse dan semua akun. Aplikasinya punya empat tab, **Beranda, Riwayat, Keuangan, Kelola**, ditambah tombol **Catat**.

- **Beranda**
  - semua greenhouse dan kas bulan ini
  - kartu "N catatan pekerja perlu dicek"
  - Rekap panen semua kelompok
  - Tambah greenhouse (wizard)
  - halaman detail per GH: Ringkasan, Kegiatan, Panen, Keuangan, Pengaturan
- **Cek catatan**: menilai setiap catatan pekerja sebagai Sesuai, atau Perlu diperbaiki dengan alasan.
- **Catat** (pilih musim, lalu GH): kegiatan, panen, penjualan, dan **Uang keluar** (Belanja/biaya atau Beli aset). Setiap form berakhir di Ringkasan, dan Simpan menunggu jawaban server.
- **Riwayat**
  - kegiatan, pengukuran dan panen dari semua GH, dengan chip per musim
  - Tren pengukuran: grafik EC/PPM sebelum dan sesudah inject untuk 7 atau 14 hari
- **Keuangan** per musim kebun:
  - biaya standar FC/VC yang sama untuk setiap GH, dan TC kebun (angka resmi)
  - grafik penjualan per tipe pembeli, daftar penjualan dan unduh Excel
  - **Biaya nyata**: belanja dan aset yang benar-benar dibayar. Hanya pembanding ("tercatat rata-rata per GH" di lembar biaya), tidak mengubah TC. Belanja untuk Semua GH dibagi rata; penyusutan aset dibuat otomatis saat musim ditutup
  - **Laporan dan kelayakan**: Laporan musim (salinan saat ditutup, unduh PDF dan Excel) dan Kelayakan kebun (NPV, IRR, PP, DPP per tahun untuk seluruh kebun)
  - tidak menampilkan laba, R/C, B/C atau BEP
- **Penjualan**
  - satu transaksi bisa berisi beberapa varietas dengan baris Layak/Cacat
  - stok panen dikurangi otomatis dari panen paling lama
  - tiga tipe pembeli: **Perorangan** (harga tetap), **Retail** (harga ditawar per transaksi) dan **Mitra** (grade A/B/C)
- **Kelola**
  - Greenhouse: pengaturan, tanam saat ini, tutup/buka musim, selesai panen, nonaktifkan, lalu **Hapus permanen** untuk GH nonaktif yang belum punya catatan
  - Orang: akun pekerja/pengelola dan reset password, **Hapus akun** yang belum pernah dipakai, daftar pembeli (bisa impor .xlsx/.csv; ubah, nonaktifkan, hapus), harga perorangan
  - data master (varietas, bahan, satuan), jadwal dan target; data yang belum dipakai bisa **dihapus**, bahan bisa dipilih beberapa sekaligus
  - Halaman musim: **Hapus musim** untuk musim kebun yang belum dipakai
  - Pemeliharaan: cadangan data
  - Akun saya: tema Terang/Gelap

Server tetap menolak tindakan yang merusak riwayat: hanya data yang belum pernah dipakai yang boleh dihapus permanen (selain itu Nonaktifkan), catatan transaksi dan laporan terbit tidak pernah dihapus atau diubah, dan musim yang sudah ditutup harus dibuka dulu sebelum diubah. Data uji coba yang sudah berisi catatan hanya dibersihkan lewat `php artisan inofarm:purge-greenhouse` di laptop, dengan backup.

## Setelah pull dari main

Bagian ini untuk anggota tim **dan untuk Claude Code**. Kalau kamu menyuruh Claude Code "pull main" atau "update dari main", ia diarahkan ke sini lewat `CLAUDE.md`. Semua perintah dijalankan di PowerShell dari folder root repo.

### 1. Cek dulu, lalu pull

```powershell
git status
```

Kalau ada perubahan lokal yang belum di-commit, **berhenti dan tanyakan pemiliknya** (commit, stash, atau biarkan). Jangan pernah membuangnya dengan `git checkout -- .`, `git reset --hard` atau `git clean`.

```powershell
$old = git rev-parse HEAD
git switch main
git pull github main
git diff --name-only $old HEAD
```

Nama remote bisa `origin`; cek dengan `git remote -v`. Daftar file dari perintah terakhir menentukan langkah selanjutnya.

### 2. Kerjakan sesuai file yang berubah

| Kalau yang berubah | Lakukan |
|---|---|
| `backend/composer.lock` | `composer install --working-dir=backend` |
| `backend/database/migrations/` | Langkah 3 (database) |
| `backend/.env.example` | Bandingkan dengan `backend/.env` milikmu, lalu tambahkan key yang baru. Jangan menimpa nilai yang sudah ada. |
| `android/` | Langkah 4 (APK) |
| `backend/app/`, `backend/routes/`, `backend/config/` | Restart backend (langkah 5) |
| Hanya `docs/`, `contracts/` atau file `.md` | Tidak perlu apa-apa |

### 3. Database: backup, lalu migrate

Cek dulu database mana yang akan disentuh (`DB_DATABASE` di `backend/.env`), lalu lihat migration yang belum diterapkan:

```powershell
php backend/artisan migrate:status --pending=1
```

Migration 31 (`settled_at` untuk pelunasan penjualan) perlu diterapkan pemilik setelah PR siap deploy VPS disetujui. Backup database dan lampiran, jalankan migration, kemudian pasang APK baru.

Kalau ada yang tertunda, **backup dulu** ke folder di luar repo, baru migrate:

```powershell
./scripts/backup-mysql.ps1 -OutDir D:/inofarm-backup -EnvFile backend/.env -RetentionDays 3650
```

`-RetentionDays 3650` menjaga backup lama: tanpa opsi itu skrip menghapus backup yang lebih tua dari 14 hari di folder tujuan.

```powershell
php backend/artisan migrate
```

Jalankan `migrate:status --pending=1` sekali lagi; perintah itu baru berhasil kalau tidak ada lagi migration yang tertunda. Migration di proyek ini hanya menambah tabel/kolom dan memindahkan data lama, jadi data yang sudah ada tetap aman. `backup-mysql.ps1` memakai `mysqldump` dari Laragon secara bawaan; kalau lokasinya berbeda, tambahkan `-MysqlDump <path ke mysqldump.exe>`.

### 4. Build dan pasang APK

```powershell
./scripts/build-android.ps1 -JavaHome $env:JAVA_HOME -SdkPath "$env:LOCALAPPDATA/Android/Sdk" -Tasks ':app:assembleDebug'
```

```powershell
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```

Hapus `-Tasks ...` kalau ingin sekaligus menjalankan tes unit dan lint. `JavaHome` boleh JDK 25 atau JBR bawaan Android Studio (`C:/Program Files/Android/Android Studio/jbr`). Selalu pakai `install -r`. **Jangan uninstall aplikasi atau Clear data**, karena draf dan antrean yang belum terkirim tersimpan di HP.

Cara lain: klik ganda `Run-Inofarm.cmd`. Launcher ini menyalakan backend dan emulator, mem-build APK debug, lalu memasangnya dengan `install -r`.

### 5. Jalankan backend

```powershell
./scripts/start-backend.ps1
```

Server berjalan di `http://127.0.0.1:8000`, dan emulator memakai `http://10.0.2.2:8000/api/v2/` secara bawaan. Untuk HP fisik di Wi-Fi yang sama, jalankan `./scripts/start-backend.ps1 -BindAddress 0.0.0.0` lalu isi alamat IP laptop di layar login. Kalau backend sudah berjalan sebelum pull, hentikan (Ctrl+C) lalu jalankan lagi.

### 6. Laporkan hasilnya

Setelah selesai, sampaikan: commit lama dan baru, migration yang diterapkan, lokasi file backup, dan apakah APK dipasang ulang.

### Larangan

- `migrate:fresh`, `migrate:reset`, `migrate:rollback` atau `db:seed` pada database yang berisi data, karena semuanya menghapus data.
- `./scripts/local-database.ps1` pada laptop yang sudah punya `backend/.env`. Skrip itu hanya untuk setup pertama.
- Menjalankan tes pada database selain `inofarm_test`. `./scripts/test-backend.ps1` sudah menolak database lain lewat `backend/.env.testing`.
- Menjalankan PHPUnit dan tes perangkat Android bersamaan pada `inofarm_test`.
- Uninstall aplikasi atau Clear data di HP.
- Commit `backend/.env`, `backend/.env.testing`, `android/local.properties`, file backup atau dump database.

## Setup pertama kali (laptop baru)

Prasyarat: PHP sesuai `backend/composer.lock` (PHP 8.5 sudah diuji), Composer, MySQL 8, JDK 25 atau JBR Android Studio, Android SDK 37, dan emulator atau HP Android 10 ke atas. Tidak perlu npm.

1. Clone repo, lalu `composer install --working-dir=backend`.
2. Siapkan database:
   - **Cara cepat** (MySQL Laragon 8.0.30, belum ada `backend/.env`): `./scripts/local-database.ps1`. Skrip ini menyalakan MySQL di port 3307, membuat database `inofarm_local` dan `inofarm_test` dengan user acak, lalu menulis `backend/.env` dan `backend/.env.testing`.
   - **Manual**: salin `backend/.env.example` menjadi `backend/.env`, isi `DB_*`, lalu `php backend/artisan key:generate`.
3. `php backend/artisan migrate`
4. Buat akun pengelola pertama (password diminta interaktif):

   ```powershell
   php backend/artisan inofarm:finance-user email@contoh.com --name="Pengelola" --role=manager
   ```

5. Opsional, isi daftar bahan semprot awal untuk setiap greenhouse: `php backend/artisan inofarm:spray-materials email@contoh.com`.
6. Jalankan backend dan pasang APK (langkah 4 dan 5 di atas). Masuk sebagai pengelola, lalu buat greenhouse, varietas dan akun pekerja dari aplikasi.

Android Studio membuat `android/local.properties` (`sdk.dir=...`) saat folder `android/` pertama kali dibuka.

## Pemeriksaan

```powershell
./scripts/test-backend.ps1
./scripts/build-android.ps1 -JavaHome $env:JAVA_HOME
python scripts/check-finance-context.py
```

Build debug (`com.inofarm.jogja.finance`) bukan rilis. Rilis (`com.inofarm.jogja`) membutuhkan signing dan URL HTTPS tersendiri.

## Dokumen lain

- [CLAUDE.md](CLAUDE.md): konteks lengkap untuk Claude Code, berisi keputusan, kontrak API, database dan riwayat perubahan
- [Status implementasi](docs/context/IMPLEMENTATION_STATUS.md)
- [Kontrak API v2](contracts/v2/README.md)
- [Panduan instalasi lengkap](docs/migration/finance-20261029/FIN17_INSTALL_RUN.md)
- [Arsip versi IoT lama](docs/archive/pre-finance-20261029/INDEX.md)
