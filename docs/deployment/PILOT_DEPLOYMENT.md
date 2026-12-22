# Runbook deployment pilot Inofarm

Diperbarui 18 Desember 2026 untuk penggunaan internal Inofarm. Pemilik menjalankan deployment setelah PR siap deploy VPS disetujui. Semua langkah ditulis untuk satu server Linux (Ubuntu 24.04 LTS atau setara) dengan Nginx, PHP-FPM dan MySQL 8 di mesin yang sama.

Tanda di setiap langkah:

- **Diuji** = dijalankan di laptop pengembang (Windows, MySQL 8.0.30, database `inofarm_test`) dengan hasil tercatat di dokumen bukti terkait.
- **Belum diuji** = belum pernah dijalankan di server Linux. Jalankan sekali di server staging sebelum mengundang Inofarm, lalu ubah tandanya di dokumen ini.

Rahasia (password database, `APP_KEY`, keystore, token) tidak pernah ditulis ke dokumen ini, chat, commit, atau tiket. Pemilik server mengetikkannya langsung di server.

## 1. Spesifikasi server

| Komponen | Kebutuhan | Dasar |
|---|---|---|
| PHP | **8.4.1 atau lebih baru** (8.4 atau 8.5), CLI dan FPM | Laravel 13.x, Symfony 8.x dalam `composer.lock` |
| Extension PHP | `bcmath`, `pdo_mysql`, `zip`, `mbstring`, `fileinfo`, `xml`/`dom`, `openssl`, `gd`, `curl`, serta `ctype`, `filter`, `hash`, `iconv`, `json`, `libxml`, `pcre`, `session`, `tokenizer` | Jalankan `composer check-platform-reqs --lock --no-dev`; ekstensi langsung sudah dideklarasikan di `composer.json`. GD diperlukan untuk gambar PDF. |
| Database | MySQL 8.0 (laptop memakai 8.0.30), `utf8mb4` | 37 migration / 62 tabel setelah finance 32 |
| Web | Nginx + PHP-FPM, document root `backend/public` | |
| TLS | Sertifikat Let's Encrypt (certbot) untuk domain pilot | APK rilis hanya menerima `https://` (`ApiBaseUrl.kt`) |
| Composer | 2.x | |
| Cron | Ada | Jadwal Laravel dan backup harian |
| Disk | Ruang untuk database, lampiran privat, dan 14 cadangan harian | Retensi pilot 14 hari (G5) |

Tidak dibutuhkan: Node.js, frontend web, Redis, worker antrean (`QUEUE_CONNECTION=sync`), firmware atau IoT.

## 2. Akun dan database

Belum diuji di server. Jalankan sebagai root MySQL oleh pemilik:

```sql
CREATE DATABASE inofarm_pilot CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER 'inofarm_app'@'127.0.0.1' IDENTIFIED BY '<diketik pemilik>';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, DROP, REFERENCES, LOCK TABLES, TRIGGER, SHOW VIEW ON inofarm_pilot.* TO 'inofarm_app'@'127.0.0.1';
FLUSH PRIVILEGES;
```

- Akun aplikasi hanya punya hak pada **satu** database. Ia tidak bisa membuat database lain; uji restore (bagian 8) memakai database kosong yang dibuat root.
- `DROP` dan `ALTER` dibutuhkan oleh migration Laravel; `TRIGGER`, `SHOW VIEW` dan `LOCK TABLES` dibutuhkan `mysqldump` pada skrip backup. Bila ingin lebih ketat, beri hak itu hanya saat migrate lalu cabut.
- Jangan memakai akun root untuk aplikasi.

## 3. Instalasi

Belum diuji di server.

```bash
sudo adduser --system --group --home /var/www/inofarm inofarm
sudo -u inofarm git clone https://github.com/Andikarya17/Inofarm_Jogja_Capstone.git /var/www/inofarm/app
cd /var/www/inofarm/app
sudo -u inofarm git switch <branch atau tag rilis pilot>
cd backend
sudo -u inofarm composer install --no-dev --prefer-dist --optimize-autoloader --no-interaction
sudo -u inofarm composer check-platform-reqs --lock --no-dev
php -m                    # periksa ekstensi pada bagian 1
sudo -u inofarm composer audit --locked --no-dev
```

Gunakan tag atau commit dari `main` yang sudah memuat PR siap deploy VPS, termasuk migration 31 `sale_settled_at` dan 32 `index_activities_by_time`.

## 4. `.env` produksi

Belum diuji di server. Contoh tanpa nilai rahasia ada di `backend/.env.production.example`.

```bash
sudo -u inofarm cp .env.production.example .env
sudo -u inofarm chmod 600 .env
sudo -u inofarm nano .env          # isi APP_URL https, DB_*, FINANCE_RECOVERY_OPERATORS bila perlu
sudo -u inofarm php artisan key:generate
sudo -u inofarm php artisan optimize
```

Nilai pilot yang sudah diputuskan pemilik (G4, G5) dan sudah tertulis di contoh:

| Kunci | Nilai pilot |
|---|---|
| `APP_ENV` / `APP_DEBUG` / `LOG_LEVEL` | `production` / `false` / `warning` |
| `FINANCE_SESSION_SECONDS` | `604800` (7 hari) |
| `FINANCE_ATTACHMENT_MAX_BYTES` / `_MAX_FILES` / `_MIME_TYPES` | `5242880` / `5` / `image/jpeg,image/png,application/pdf` |

**`APP_KEY` jangan pernah diganti** setelah ada data. Sesi dan data terenkripsi menjadi tidak terbaca. Simpan salinan `APP_KEY` di pengelola rahasia milik pemilik, terpisah dari cadangan database.

**TrustProxies:** Nginx dan PHP-FPM di mesin yang sama tidak butuh pengaturan. Bila ada proxy atau CDN di depan (misalnya Cloudflare), daftarkan alamat proxy itu lewat `$middleware->trustProxies(at: [...])` di `bootstrap/app.php`. Jangan memakai `'*'` kecuali server hanya bisa dijangkau lewat proxy itu. Patch Symfony D2 menutup advisory trusted proxy, tetapi pengaturan yang salah tetap membuat alamat dan skema klien bisa dipalsukan.

## 5. Migration

Database baru yang kosong (belum diuji di server):

```bash
cd /var/www/inofarm/app/backend
sudo -u inofarm php artisan migrate:status
sudo -u inofarm php artisan migrate --pretend      # baca SQL-nya
sudo -u inofarm php artisan migrate --force
sudo -u inofarm php artisan migrate:status --pending=1 && echo "schema bersih"
```

Database yang sudah berisi data: **backup database dan lampiran dulu** (bagian 7), simpan hash-nya, baru jalankan urutan di atas. Migration 31 menambah tanggal pelunasan secara additive, tanpa backfill. Migration 32 menambah satu indeks pada `activities`, tanpa mengubah data. Setelah migrate, harapkan 37 migration dan 62 tabel.

Untuk pemasangan awal, pilih database kosong dan masukkan data nyata lewat aplikasi, atau bawa data lama yang sudah dibersihkan pada **salinan** database beserta lampiran terkait. Rekonsiliasi akun, stok, kas, audit dan lampiran sebelum mengalihkan aplikasi. Pertahankan `APP_KEY` dari instalasi yang datanya dibawa. Simpan database sumber asli dan cadangannya.

`php artisan migrate:status --pending=1` keluar dengan kode 1 selama masih ada migration pending dan kode 0 bila bersih. **Diuji** di D1 dan dikunci tes. Nilai `=1` wajib ditulis: tanpa nilai, kode keluarnya tidak berubah. Jalankan perintah ini setelah setiap `migrate --force` dan sebelum membuka akses ke Inofarm. Kejadian P0-1 (sinkronisasi pekerja gagal karena migration 20 belum dijalankan) adalah alasan langkah ini.

Jangan menjalankan `migrate:fresh`, `migrate:reset`, `db:seed`, atau `scripts/local-database.ps1` di server. Tidak ada seed produksi: data awal diisi pengelola lewat aplikasi (bagian 11).

## 6. Web server, izin berkas dan TLS

Belum diuji di server. Siapkan SSH key pemilik, buka sesi SSH kedua dengan key untuk membuktikan akses, lalu atur firewall dan autentikasi.

```bash
sudo ufw allow 22/tcp
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw enable
sudo ufw status verbose
```

Pertahankan MySQL pada loopback. Atur `PasswordAuthentication no` dan `KbdInteractiveAuthentication no` di konfigurasi SSH efektif (`/etc/ssh/sshd_config` atau drop-in yang berlaku), uji `sudo sshd -t`, kemudian `sudo systemctl reload ssh`. Uji sesi key baru sebelum menutup sesi sebelumnya.

Gunakan pool PHP-FPM khusus Inofarm dengan `user = inofarm`, `group = inofarm`, `listen = /run/php/php8.4-fpm-inofarm.sock`, `listen.owner = www-data`, `listen.group = www-data`, dan `listen.mode = 0660`. Dengan demikian proses aplikasi dan cron sama-sama dapat membaca lampiran privat serta `.env` mode 600. Set `upload_max_filesize = 6M` dan `post_max_size = 8M` pada konfigurasi FPM/pool aktif, dan `php_admin_value[memory_limit] = 256M` di pool ini. Bawaan `php.ini-production` hanya 128 MB, sedangkan pembuatan PDF dan Excel menyusun seluruh berkas di memori. Reload FPM, lalu unduh satu PDF dan satu Excel Laporan musim untuk memastikan keduanya berhasil. Buat folder lampiran privat, meskipun belum ada file.

```bash
sudo install -d -o inofarm -g inofarm -m 0700 /var/www/inofarm/app/backend/storage/app/private/finance-v2
sudo chown -R inofarm:www-data /var/www/inofarm/app/backend/storage /var/www/inofarm/app/backend/bootstrap/cache
sudo chmod -R ug+rwX /var/www/inofarm/app/backend/storage /var/www/inofarm/app/backend/bootstrap/cache
```

Contoh blok Nginx (`/etc/nginx/sites-available/inofarm`):

```nginx
server {
    listen 80;
    server_name <domain-pilot>;
    root /var/www/inofarm/app/backend/public;
    index index.php;
    client_max_body_size 8m;   # sesuai post_max_size FPM; lampiran aplikasi tetap maksimum 5 MB
    gzip on;                         # sinkronisasi pertama di ponsel baru bisa puluhan MB JSON
    gzip_types application/json;     # hanya JSON: unduhan PDF, Excel dan CSV diperiksa ukurannya oleh aplikasi

    location / { try_files $uri $uri/ /index.php?$query_string; }
    location ~ \.php$ {
        include snippets/fastcgi-php.conf;
        fastcgi_pass unix:/run/php/php8.4-fpm-inofarm.sock;
        fastcgi_param SCRIPT_FILENAME $realpath_root$fastcgi_script_name;
    }
    location ~ /\.(?!well-known) { deny all; }
}
```

```bash
sudo ln -s /etc/nginx/sites-available/inofarm /etc/nginx/sites-enabled/
sudo nginx -t && sudo systemctl reload nginx
sudo certbot --nginx -d <domain-pilot>
curl -s -o /dev/null -w '%{http_code}\n' https://<domain-pilot>/api/v2/me    # harus 401 tanpa token
curl -s -o /dev/null -D - -H 'Accept: application/json' -H 'Accept-Encoding: gzip' https://<domain-pilot>/api/v2/tidak-ada | grep -i content-encoding    # harus gzip
```

Lampiran disimpan privat di `storage/app/private/finance-v2` (atau `FINANCE_PRIVATE_ROOT`), di luar `public`. Jangan menjalankan `php artisan storage:link` untuk folder itu.

## 7. Cron: jadwal Laravel dan backup harian

Belum diuji di server. `crontab -e` sebagai pengguna `inofarm`:

```cron
* * * * * cd /var/www/inofarm/app/backend && php artisan schedule:run >> /dev/null 2>&1
30 1 * * * /bin/bash /var/www/inofarm/app/scripts/backup-mysql.sh /var/backups/inofarm /var/www/inofarm/app/backend/.env >> /var/log/inofarm-backup.log 2>&1
45 1 * * * /bin/bash /var/www/inofarm/app/scripts/backup-files.sh /var/backups/inofarm /var/www/inofarm/app/backend/.env >> /var/log/inofarm-backup.log 2>&1
```

- `schedule:run` menjalankan `sanctum:prune-expired --hours=24` setiap hari (D3; terdaftar di `schedule:list`, **diuji** di laptop tanpa cron).
- `scripts/backup-mysql.sh` (D3) membaca `DB_*` dari `.env` yang ditunjuk, menulis dump bertanggal dan berkas `.sha256`, menghapus dump tanpa penanda "Dump completed", dan menghapus cadangan yang lebih tua dari `RETENTION_DAYS` (bawaan 14). Password lewat `MYSQL_PWD`, tidak lewat argumen proses. **Diuji** dengan Git Bash dan `mysqldump.exe` terhadap `inofarm_test`; **belum diuji** di Linux. Retensi belum terbukti karena tidak ada berkas tua.
- `scripts/backup-files.sh` membaca `FINANCE_PRIVATE_ROOT` dari `.env` (bawaan `backend/storage/app/private/finance-v2`), menulis `inofarm-files-<tanggal>.tar.gz` dan `.sha256`, dan menggunakan retensi yang sama. Pastikan hasil keduanya sukses dan checksum dapat diperiksa. Uji Git Bash dengan fixture mengonfirmasi arsip, isi, checksum, retensi dan kegagalan bila folder tidak ada. Linux VPS belum diuji.
- Folder `/var/backups/inofarm` milik `inofarm`, mode 700, di luar webroot. Beri hak tulis pada `/var/log/inofarm-backup.log` untuk pengguna cron. Untuk rilis atau migrasi, hentikan penulisan aplikasi selama membuat pasangan backup DB dan berkas agar konsisten.
- Nilai pilot Q08 (G5): backup harian, retensi 14 hari, RPO 24 jam, RTO 1 hari kerja, operator pemilik. Untuk RPO 24 jam, salin juga cadangan ke lokasi kedua (penyimpanan lain milik pemilik) secara terenkripsi. Contoh jalankan setelah kedua backup selesai, dengan passphrase yang disimpan pemilik di luar skrip:

```bash
cd /var/backups/inofarm
gpg --symmetric --cipher-algo AES256 inofarm_pilot-<tanggal>.sql
gpg --symmetric --cipher-algo AES256 inofarm-files-<tanggal>.tar.gz
gpg --symmetric --cipher-algo AES256 inofarm_pilot-<tanggal>.sql.sha256
gpg --symmetric --cipher-algo AES256 inofarm-files-<tanggal>.tar.gz.sha256
scp -- *-<tanggal>.sql.gpg *-<tanggal>.tar.gz.gpg *.sha256.gpg <pemilik>@<host-cadangan>:<direktori-privat>/
```

Untuk cron luar VPS, gunakan pengelola rahasia yang terpisah dari repo dan pastikan hasil transfer serta retensi diperiksa. Uji dekripsi dan checksum salinan di lokasi kedua.

## 8. Uji restore (wajib sekali sebelum pilot)

Belum diuji di VPS. Pemilik menggunakan database dan direktori restore khusus uji yang terpisah dari produksi:

```bash
# 1. Root MySQL membuat database kosong khusus uji, lalu memberi hak pada akun aplikasi.
mysql -u root -p -e "CREATE DATABASE inofarm_restore_check CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci; GRANT ALL ON inofarm_restore_check.* TO 'inofarm_app'@'127.0.0.1';"
# 2. Pilih cadangan terbaru dan cocokkan hash-nya.
cd /var/backups/inofarm && sha256sum -c inofarm_pilot-<tanggal>.sql.sha256
# 3. Pulihkan ke database uji, bukan ke database pilot.
mysql -u inofarm_app -p inofarm_restore_check < inofarm_pilot-<tanggal>.sql
# 4. Bandingkan jumlah tabel dan baris kunci.
mysql -u inofarm_app -p -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='inofarm_restore_check';"
mysql -u inofarm_app -p -e "SELECT (SELECT COUNT(*) FROM inofarm_pilot.users), (SELECT COUNT(*) FROM inofarm_restore_check.users);"
# 5. Cocokkan checksum arsip lampiran, lalu ekstrak ke direktori restore terpisah.
sha256sum -c inofarm-files-<tanggal>.tar.gz.sha256
mkdir -m 700 /var/backups/inofarm-restore-files
tar -xzf inofarm-files-<tanggal>.tar.gz -C /var/backups/inofarm-restore-files
# 6. Verifikasi semua blob yang dirujuk oleh database hasil restore.
mysql -u inofarm_app -p -N -B inofarm_restore_check -e "SELECT DISTINCT sha256, bytes FROM record_attachments" > /var/backups/inofarm-restore-files/attachments.tsv
(
    set -e
    cd /var/backups/inofarm-restore-files
    while IFS=$'\t' read -r sha bytes; do
        printf '%s  %s\n' "$sha" "blobs/${sha:0:2}/$sha" | sha256sum -c -
        test "$(stat -c %s "blobs/${sha:0:2}/$sha")" = "$bytes"
    done < attachments.tsv
)
# 7. Setelah hasil dicatat, pemilik boleh menghapus database dan direktori restore khusus uji.
mysql -u root -p -e "DROP DATABASE inofarm_restore_check;"
```

Catat tanggal, hash, jumlah tabel (62 setelah migration 32), jumlah migration (37), hash/ukuran seluruh lampiran dan hasil perbandingan di dokumen bukti pilot.

## 9. Pemantauan log

Belum diuji di server.

- Laravel: `backend/storage/logs/laravel-<tanggal>.log` (`LOG_CHANNEL=daily`, `LOG_LEVEL=warning`). Periksa setiap hari selama pilot: `tail -n 100 storage/logs/laravel-$(date +%F).log`.
- Nginx: `/var/log/nginx/error.log`, dan `access.log` untuk lonjakan 5xx (`awk '$9 ~ /^5/' /var/log/nginx/access.log | tail`).
- Health `GET https://<domain-pilot>/up` menjawab 200 ketika aplikasi dan MySQL dapat dijangkau, 500 bila pemeriksaan `select 1` gagal. Pasang uptime monitor pada URL ini.
- Backup: `/var/log/inofarm-backup.log`. Per hari ada path serta hash untuk dump DB dan arsip lampiran; periksa kegagalan keduanya.
- Galat server (5xx) tampil di aplikasi sebagai "Kode galat: 1a2b3c4d", yaitu 8 karakter pertama `request_id`. Minta pengguna menyertakannya saat melapor, lalu cari dengan `grep 1a2b3c4d storage/logs/laravel-*.log`. Penolakan biasa (4xx) tidak masuk log; pesannya sudah menyebut alasannya.

## 10. Rilis berikutnya dan rollback

Belum diuji di server.

Rilis:

1. Backup database dan lampiran (bagian 7), catat hash.
2. `git fetch && git switch --detach <tag rilis baru>`
3. `composer install --no-dev --optimize-autoloader`
4. `php artisan migrate --pretend`, lalu `php artisan migrate --force`, lalu `php artisan migrate:status --pending=1`.
5. `php artisan optimize`, lalu `sudo systemctl reload php8.4-fpm`.

Rollback:

- **Kode tanpa migration baru:** kembali ke tag sebelumnya, ulangi langkah 3 dan 5.
- **Rilis dengan migration baru:** migration proyek bersifat additive dan tidak punya jalur turun yang diuji. Jangan menjalankan `migrate:rollback` di database pilot. Pulihkan pasangan cadangan database dan lampiran sebelum rilis ke lingkungan pilot hanya bila data pasca-rilis boleh hilang (sesuai RPO 24 jam), dengan persetujuan pemilik. Bila tidak boleh hilang, perbaiki maju.
- APK yang sudah terpasang tetap bekerja selama kontrak API v2 tidak berubah; outbox perangkat tersimpan sampai server kembali.

## 11. APK rilis

Belum dirakit dengan keystore asli pemilik; konfigurasi signing tersedia di `android/app/build.gradle.kts`.

1. Pemilik membuat keystore sekali, menyimpannya di luar repo, dan mencadangkannya bersama password di pengelola rahasia. Kehilangan keystore berarti pembaruan APK tidak bisa dipasang di atas versi lama.
2. Isi empat variabel lingkungan untuk sesi build: `INOFARM_RELEASE_STORE_FILE`, `INOFARM_RELEASE_STORE_PASSWORD`, `INOFARM_RELEASE_KEY_ALIAS`, `INOFARM_RELEASE_KEY_PASSWORD`. Masukkan rahasia lewat pengelola rahasia. `build-android.ps1` mengatur `GRADLE_USER_HOME` ke `.tools/gradle-home`; berkas `gradle.properties` di `%USERPROFILE%\.gradle` tidak otomatis terbaca oleh runner ini. Jika memakai properti Gradle, letakkan berkas privat pada home Gradle efektif dan jangan commit.
3. Rakit: `./scripts/build-android.ps1 -Tasks ':app:assembleRelease','-PinofarmFinanceApiUrl=https://<domain-pilot>/api/v2/'`. Gradle menolak rilis bila URL bukan `https://…/api/v2/`, dan memperingatkan bila keystore belum diisi (APK keluar tanpa tanda tangan).
4. Naikkan `versionCode` setiap APK yang dibagikan. Pastikan hasil ditandatangani dengan kunci pemilik.
5. Pengguna APK debug `com.inofarm.jogja.finance` harus mengirim semua draf dan antrean terlebih dahulu. APK release `com.inofarm.jogja` memiliki ID paket berbeda, sehingga diinstal sebagai aplikasi terpisah dan perlu login ulang. Periksa data server serta sesi release sebelum menghapus APK debug.

## 12. Checklist sebelum mengundang Inofarm

- [ ] PR siap deploy VPS sudah digabung dan tag rilis mencakup migration 31 dan 32.
- [ ] `composer check-platform-reqs --lock --no-dev` lulus dan ekstensi bagian 1 tersedia. `composer audit --locked --no-dev` tidak memiliki advisori high.
- [ ] `.env` produksi terisi, `APP_DEBUG=false`, `APP_URL` https, `APP_KEY` dibuat dan disalin ke pengelola rahasia pemilik.
- [ ] `php artisan migrate:status --pending=1` keluar 0.
- [ ] HTTPS aktif; `curl https://<domain-pilot>/api/v2/me` tanpa token mendapat 401 (dengan atau tanpa header JSON), `/up` mendapat 200 ketika MySQL sehat. Firewall hanya membuka 22, 80, 443 dan akses SSH menggunakan key.
- [ ] Cron `schedule:run` dan backup harian terpasang; pasangan cadangan database dan lampiran pertama sudah ada beserta `.sha256`, serta salinan luar VPS terenkripsi.
- [ ] Uji restore (bagian 8) sudah dilakukan dan dicatat.
- [ ] APK rilis bertanda tangan dirakit dengan `-PinofarmFinanceApiUrl=https://<domain-pilot>/api/v2/`, dipasang di satu ponsel fisik, dan alur login, Beranda, catat, kirim berhasil.
- [ ] Akun pengelola Inofarm dibuat; tidak ada akun contoh atau data sintetis di database pilot.
- [ ] Data awal diisi pengelola lewat aplikasi: greenhouse, musim, varietas, kelompok tanam dan "tanam saat ini", satuan, bahan, grade, kategori biaya, jadwal dan target, akun pekerja dan penugasan. Tanpa "tanam saat ini", alur "Cek nutrisi semua greenhouse" melewati greenhouse itu.
- [ ] Dry run dua ponsel (Q2) sudah dilakukan terhadap server ini.
- [ ] Kontak pelaporan galat dan cara menyertakan "Kode galat" disampaikan ke Inofarm.

## Rujukan

- [Audit kesiapan deployment](../context/DEPLOYMENT_READINESS_AUDIT_20261114.md)
- [Dokumentasi deployment Laravel 13](https://laravel.com/php/docs/deployment)
- [Firewall Ubuntu](https://documentation.ubuntu.com/security/security-features/network/firewall/)
- [Panduan instalasi lama FIN17](../migration/finance-20261029/FIN17_INSTALL_RUN.md) (histori; runbook ini menggantikannya untuk server pilot)
