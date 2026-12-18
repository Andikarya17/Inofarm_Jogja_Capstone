# Siap deploy VPS: dependensi, kas DP, tutup musim, backup lampiran

Tanggal 18 Desember 2026. Disusun bersama pengguna dari audit Sol 6.2 ([laporan](../../../outputs/audit-deploy-internal-20261218/LAPORAN_AUDIT_DEPLOYMENT_INTERNAL_INOFARM_20261218.md)) dan pemeriksaan ulang Claude. Dieksekusi oleh Sol 6.2.

## Maksud

Inofarm akan dipakai internal saja, di satu VPS (Nginx, PHP-FPM, Laravel, MySQL) dan APK release yang ditandatangani. Sebelum data asli masuk, kode harus menutup temuan yang benar-benar berlaku untuk VPS internal: advisori keamanan dependensi, angka kas DP yang salah, celah tutup musim dengan penjualan belum lunas, lampiran yang tidak ikut backup, dan runbook yang usang.

## Sasaran

1. `composer audit --locked --no-dev` tanpa advisori **high** (atau setiap sisa high punya alasan tertulis kenapa tidak terjangkau).
2. Kas mengikuti uang nyata: DP masuk kas di tanggal transaksi, sisa (total − DP) masuk di tanggal pelunasan, penjualan langsung lunas masuk utuh di tanggal transaksi.
3. Musim kebun tidak bisa ditutup selama masih ada penjualan belum lunas di musim itu.
4. Isi lampiran (`finance_private`) punya backup harian dengan checksum dan retensi yang sama dengan dump MySQL.
5. Runbook pilot sesuai kode sekarang dan VPS: 36 migration, PHP ≥ 8.4 dan ekstensinya, firewall, SSH key, batas upload FPM, backup file, uji restore DB + file, signing APK.

## Bukan sasaran

- Naik versi mayor Laravel/Symfony, VPN, load test, pentest formal, CI/CD, monitoring berbayar, izin jaringan lokal Android 17.
- Mengubah angka **penjualan musim**, Excel musim, salinan beku, laporan terbit lama, atau PDF/CSV yang sudah terbit.
- Memperbaiki DP pada penjualan lama yang sudah lunas (DP-nya sudah terhapus; dibiarkan, total masuk di tanggal lunasnya).
- Menjalankan migration ke `inofarm_finance_local` atau menyiapkan VPS. Itu dikerjakan pemilik sesudah branch disetujui.
- Laravel Boost (instruksi `backend/CLAUDE.md`) tidak dipasang.

## Anti-sasaran (gagal walau "jalan")

- Kas bulan yang sudah lewat berubah sendiri ketika pelunasan dicatat.
- Total kas kebun berbeda dari jumlah kas per GH lebih dari pembulatan sen yang sudah berlaku.
- Penjualan lama, salinan beku, atau laporan terbit ikut berubah angkanya.
- Android lama yang belum diperbarui merusak data (mis. menghapus DP) saat mengirim pelunasan.

## Keputusan pengguna (18 Desember 2026)

- **Kas DP Cara 2:** DP dan pelunasan disimpan terpisah, masing-masing dengan tanggalnya.
- **Penjualan tetap di musim saat transaksi dibuat.** Angka penjualan musim tetap baru bertambah saat lunas (KEPUTUSAN.md), tetapi tanggalnya tanggal transaksi.
- **Tutup musim pilihan A:** ditolak selama ada penjualan belum lunas; pengelola melunasi, mengoreksi, atau membatalkan dulu.
- Backend dikerjakan dengan `$ponytail`; layar Android dengan `$impeccable` + `$antislop`. Eksekusi langsung tanpa subagent.

## Pendekatan yang dipertimbangkan (kas DP)

| | Cara | Untung | Rugi | Dipilih |
|---|---|---|---|---|
| 1 | DP dihitung selama belum lunas, lalu seluruh total pindah ke tanggal pelunasan | Tanpa kolom baru | Kas bulan lalu berubah sendiri | Tidak |
| 2 | Kolom `settled_at`; DP di `paid_at`, sisa di `settled_at` | Kas per bulan benar dan tetap | Migration 31, ubah Android | **Ya** |
| 3 | Tabel pembayaran terpisah (cicilan banyak) | Paling umum | Melebihi kebutuhan (satu DP saja) | Tidak |

## Desain

### Data (migration 31, additive)

- `sales.settled_at DATETIME(6) NULL`: waktu pelunasan (UTC). Terisi hanya untuk penjualan yang dilunasi sesudah dicatat belum lunas.
- CHECK `sale_down_payment` dilonggarkan: `down_payment` boleh ada pada penjualan `paid` **bila** `settled_at` terisi. Syarat lain tetap (> 0, < total, metode terisi).
- CHECK baru: `settled_at IS NULL OR payment_status = 'paid'`.
- `down()` menolak bila ada `settled_at` terisi atau penjualan lunas dengan DP.
- Tidak ada backfill: penjualan lama `settled_at` NULL.

### Arti kolom

- `paid_at` = **tanggal transaksi** (tanggal DP bila ada DP). Tidak lagi diganti saat pelunasan.
- `settled_at` = tanggal pelunasan. Tidak boleh sebelum `paid_at`, tidak boleh sesudah hari ini (WIB).
- `payment_method`/`payment_reference` = metode pembayaran terakhir (pelunasan). Metode DP lama tetap terbaca dari audit. (Keputusan Claude: satu metode cukup untuk kas.)

### Aturan server (SaleService)

- Belum lunas → lunas (pelunasan): `paid_at` dan `down_payment` dipertahankan dari baris tersimpan; `settled_at` = payload `settled_at`, atau payload `paid_at` bila klien lama tidak mengirim `settled_at` (kompatibilitas Android lama).
- Penjualan lunas yang dikoreksi: `settled_at` dan DP dipertahankan bila tidak dikirim; `settled_at` boleh dikoreksi dengan batas di atas.
- Lunas → belum lunas (batal pelunasan): `settled_at` dikosongkan, DP dipertahankan.
- Penjualan baru lunas: `settled_at` NULL, DP NULL (seperti sekarang).
- Feed sync, respons detail dan OpenAPI memuat `settled_at` (opsional di schema agar klien lama tidak pecah).

### Aturan kas (satu helper, dipakai semua tempat kas)

Per penjualan aktif:

- `down_payment` (bila ada) jatuh di `paid_at`, baik belum lunas maupun sudah lunas.
- Bila lunas: `total_amount − down_payment` (DP kosong = 0) jatuh di `COALESCE(settled_at, paid_at)`.

Per GH: setiap bagian dibagi menurut porsi baris GH terhadap total penjualan, dengan pembulatan yang sudah dipakai cash flow sekarang (`SaleShares::round` per GH per penjualan, HALF_UP). Penjualan satu GH tidak dibagi, sehingga angkanya persis.

Dipakai di: kas bulan Beranda (`ManagerHome::cash`), cash flow bulanan dan CSV-nya (`FieldReports::cashFlow`), dan arus kas tahunan Kelayakan kebun (`FarmFeasibility`). (Keputusan Claude: Kelayakan ikut, karena itu juga kas.)

Tidak berubah: penjualan musim, grafik pemasukan, Excel musim, salinan beku, laporan musim/investasi terbit (`SeasonOverview`, `SeasonExport`, `FarmSeasonArchive`, `FarmSeasonService`, `SeasonReportSources`). Semuanya tetap hanya menghitung `payment_status = 'paid'` pada `paid_at`.

### Tutup musim (pilihan A)

- `closeCheck` menambah `unpaid_sales`: daftar penjualan aktif belum lunas di musim kebun itu (id, pembeli, tanggal, total, DP).
- `close` menolak dengan `DomainFailure('unpaid_sales', 'Masih ada N penjualan belum lunas di musim ini. Catat pelunasan, koreksi, atau batalkan dulu.', 422)` beserta jumlahnya. Peringatan lain tetap peringatan, tidak memblokir.
- OpenAPI dan kontrak ikut.

### Android

- `SaleEntryViewModel.settle`: tidak lagi mengosongkan DP dan tidak mengganti tanggal transaksi; mengisi tanggal pelunasan = hari ini (WIB) yang bisa diubah, dan meminta metode pelunasan.
- Form mode pelunasan: DP, total dan sisa terbaca (tidak diubah di sini); isian **Tanggal pelunasan** (picker, tidak sebelum tanggal transaksi, tidak sesudah hari ini) dan metode.
- Ringkasan dan detail penjualan: baris "DP Rp… · tgl" dan "Pelunasan Rp… · tgl" bila ada; penjualan lunas tanpa DP tampil seperti sekarang.
- Halaman tutup musim: bagian "Penjualan belum lunas" dan tombol Tutup nonaktif dengan alasan yang terbaca selama daftar itu tidak kosong; penolakan server `unpaid_sales` dipetakan ke kalimat yang sama.
- Cache/feed mem-parse `settled_at`. Komponen Botanical yang ada dipakai; tidak ada komponen baru kecuali terpaksa.

### Backup lampiran dan runbook

- `scripts/backup-files.sh`: arsip `tar.gz` folder lampiran privat (dari `FINANCE_PRIVATE_ROOT` di `.env`, bawaan `storage/app/private/finance-v2`) + `.sha256`, retensi `RETENTION_DAYS` (14) seperti `backup-mysql.sh`; tidak mencetak rahasia.
- Health: listener `DiagnosingHealth` yang menjalankan `select 1` ke database, sehingga `/up` 500 bila MySQL mati (dipakai uptime monitor gratis).
- `composer.json`: deklarasikan `ext-bcmath`, `ext-zip` dan ekstensi lain yang dipakai langsung, plus `php` sesuai lock.
- `docs/deployment/PILOT_DEPLOYMENT.md`: tanpa catatan usang (guest 500, 55 tabel), 36 migration, PHP 8.4+ dan daftar ekstensi, `ufw` (22/80/443), SSH key-only, `upload_max_filesize`/`post_max_size` FPM, cron backup file, salinan luar VPS terenkripsi, uji restore DB + file, cara memberi properti signing ke `build-android.ps1`, pindah HP dari APK debug ke release, pilihan database baru vs membawa data lama.

## Batasan

- Kerja di worktree baru dari `github/main` terbaru; checkout utama dan file pengguna yang belum di-commit tidak disentuh.
- Tes hanya di effective MySQL `inofarm_test` dengan guard. Emulator hanya `Inofarm_Botanical_API30`, dimatikan sesudah selesai. `artisan serve` dengan override DB dilarang; pakai `php -S`.
- Tidak ada `migrate`/`reset`/`seed`/restore pada `inofarm_finance_local`. Tidak ada force-push, merge ke main, atau stage secrets/dump/outputs.
- Hanya naik versi patch/minor dependensi; bila high hanya tertutup lewat versi mayor, berhenti dan laporkan.

## Diserahkan ke pelaksana

Nama method/helper, letak tes, bentuk persis payload `unpaid_sales`, teks UI selain kalimat penolakan di atas (mengikuti gaya Botanical), dan urutan commit dalam satu fase.
