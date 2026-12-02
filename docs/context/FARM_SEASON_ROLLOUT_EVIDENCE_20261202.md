# Musim kebun Fase 5: penerapan ke `inofarm_finance_local` (2 Desember 2026)

Branch `musim-kebun-penerapan` dari `main` `508ebd8` (Fase 1–4 lewat PR #96, perbaikan sepuluh temuan Fase 4 lewat PR #97). Rencana: [Fase 5](../superpowers/plans/2026-11-30-musim-kebun-fase-5-penerapan.md). Setiap langkah yang menyentuh database aplikasi dijalankan sesudah pemilik menjawab di chat.

## Task 1: perintah preflight dan compare

`php artisan inofarm:farm-season-preflight [--out=] [--compare=]` (`backend/app/Console/Commands/FarmSeasonPreflight.php`). Semua query di dalam transaksi yang selalu di-rollback. Isi laporan: database, migration tertunda, GH, per nomor musim (GH anggota, status, penjualan aktif Rp/kg/jumlah, panen Layak/Cacat/belum dinilai, total lembar biaya standar per GH dan baris kosong), musim tanpa nomor, GH dengan dua musim terbuka (keluar kode 1), jumlah baris tabel utama. `--compare` menghitung angka yang sama per musim kebun dari anggota yang sama dan mencetak `SAMA`/`BEDA` per Musim n.

Tes `FarmSeasonPreflightTest` 6 (gagal dulu karena perintah belum ada): tidak menulis apa pun (jumlah baris semua tabel, uang dan tautan sama), GH dengan dua musim terbuka, compare SAMA sesudah backfill, compare BEDA bila total berubah, penjualan tanpa `sale_lines` tetap terhitung, migration tertunda terbaca. Backend 383 tes lulus. Commit `f8d3837`.

## Task 2: preflight pada database asli

Koneksi efektif `backend/.env`: MySQL `127.0.0.1:3307`, `inofarm_finance_local`, environment `local`. `migrate:status --pending=1`: tertunda hanya `2026_11_30_000025_farm_seasons` dan `2026_12_01_000026_farm_season_finance`.

| Musim | GH anggota (semua musim berstatus berjalan) | Penjualan aktif | Panen | Biaya standar per GH |
|---|---|---|---|---|
| Musim 1 | GH UJI AUDIT (nonaktif), GH1, GH2, GH3, Gh4, UJI Pemulihan WR 09 Nov | Rp350.000, 1 transaksi, 10 kg | Layak 12,5 kg, Cacat 1,2 kg, belum dinilai 9,05 kg | Rp4.500.000, tanpa baris kosong |

Tidak ada GH dengan dua musim terbuka, tidak ada musim tanpa nomor. GH5 tidak punya musim. Jumlah baris: 6 musim, 4 penjualan, 6 baris penjualan, 7 rincian penjualan, 6 rincian panen, 21 kegiatan, 1 lembar biaya, 7 baris biaya. Keputusan pemilik: **lanjut apa adanya** (GH uji coba ikut Musim 1). Proyek `hapus-data-pengelola` ternyata baru rancangan dan rencana (branch lokal, belum di-push), tanpa kode, jadi tidak ada yang bisa dites lebih dulu.

## Task 3: backup dan migrate

| Berkas di `outputs/farm-season-rollout-20261202/` (tidak di-commit) | Isi | SHA-256 |
|---|---|---|
| `inofarm_finance_local-20261202-222750.sql` (831.803 byte) | sebelum migrate, 60 `CREATE TABLE`, "Dump completed" | `29c32cbe2ed302982fe0000f2bda0f7d2cd12475e5453aa5b96df16cdf7aaf6a` |
| `inofarm_finance_local-20261202-223126.sql` | sesudah migrate pertama gagal, 61 `CREATE TABLE` | `f3507402bf7c508bff52510b2ca3b056b97a621d79bd4e0e6603572ec0c826d4` |

**Migrate pertama gagal di migration 25.** Klaim identitas "Musim 1" (`EntityIdentity::claim`) membaca semua tabel sumber identitas, termasuk `farm_season_archives` yang baru dibuat migration 26 (`SQLSTATE[42S02]`). Di `inofarm_test` semua migration selalu sudah jalan, jadi tidak pernah terlihat. Keadaan sesudah gagal (dibaca hanya-baca): DDL awal migration 25 terpasang (`farm_seasons` kosong, CHECK `farm_season_values`, `seasons.farm_season_id` kosong), transaksi backfill dibatalkan sehingga data lama tidak berubah, migration terakhir tercatat tetap 24 (61 tabel).

Perbaikan (`dd54a7a`): sumber identitas yang tabelnya belum ada dilewati (tabel itu pasti tanpa baris); tabel yang sudah terlihat ada disimpan supaya tidak diperiksa ulang. Tes `test_identity_lookup_skips_a_source_table_that_does_not_exist_yet` gagal dengan galat yang sama lalu lulus; backend 384 tes lulus.

**Gladi:** backup kedua dipulihkan ke `inofarm_test` (user aplikasi MySQL tidak punya hak membuat database baru; `farm_season_archives` milik skema uji dibuang agar sama dengan keadaan asli), lalu `migrate --env=testing`: 25 dan 26 DONE, compare "Musim 1: SAMA", pemeriksaan di bawah sama. `inofarm_test` lalu dibangun ulang oleh `test-backend.ps1`.

**Migrate ulang ke `inofarm_finance_local`** sesudah persetujuan kedua: `2026_11_30_000025_farm_seasons` 74 ms DONE, `2026_12_01_000026_farm_season_finance` 822 ms DONE, tidak ada yang tertunda.

## Sesudah migrate (hanya baca)

- `inofarm:farm-season-preflight --compare`: **Musim 1: SAMA** (musim kebun "Musim 1"), jumlah baris tabel utama sama, exit 0.
- 62 tabel, 31 migration. Satu musim kebun "Musim 1", berjalan, mulai 1 Oktober 2026.
- Musim, penjualan, baris penjualan dan lembar biaya yang belum tertaut: 0. Orphan `seasons.farm_season_id`, `sales.farm_season_id`, `sale_lines.greenhouse_id`, `season_cost_sheets.farm_season_id`: 0.
- CHECK `farm_season_values`; FK `seasons`, `season_cost_sheets`, `sales` ke `farm_seasons`, `sale_lines.greenhouse_id` dan `change_feed.greenhouse_id` ke `greenhouses`; index `seasons.farm_season_id`, `sales (farm_season_id, paid_at)`, `sale_lines (greenhouse_id, active)`, unique `season_cost_sheets.farm_season_id`; `change_feed.greenhouse_id` nullable.
- `inofarm:finance-identities`: 206 identitas, 0 bentrok, 0 tidak terdaftar.
- `SeasonOverview::build(sequence=1)` lawan `buildFarm(Musim 1)` dengan akun pengelola, dalam transaksi yang di-rollback: sama. TC kebun Rp22.500.000 (FC Rp17.500.000, VC Rp5.000.000, 5 GH aktif), penjualan Rp350.000 / 10 kg / 1 (Mitra), per GH: GH2 Rp350.000, GH1, GH3, Gh4, UJI Pemulihan Rp0. GH UJI AUDIT tidak dihitung (nonaktif, keputusan 1 Desember).

## Task 4: aplikasi terhadap database asli

Backend aplikasi `scripts/start-backend.ps1` (port 8000, `inofarm_finance_local`), emulator `Inofarm_Botanical_API30` dengan APK debug `main` + perbaikan PR #97. Pemilik login sendiri sebagai pengelola; tidak ada yang disimpan.

| Layar | Hasil |
|---|---|
| Beranda | "Musim berjalan · 1": Musim 1, mulai 1 Okt 2026, 6 greenhouse, 22,75 kg dipanen, Rp350.000 terjual; baris tiap GH (GH UJI AUDIT "Greenhouse tidak aktif"); GH5 di "Belum ikut musim" dengan Masukkan |
| Halaman musim | Panen 22,75 kg (Layak 12,5, Cacat 1,2), terjual Rp350.000, Greenhouse · 6 |
| Ringkasan panen | Total 22,75 kg, belum dinilai 9,05 kg; sesudah perbaikan di bawah: "2 sudah panen", UJI Pemulihan 9,05 kg dengan batang abu-abu "Belum dinilai" |
| Keuangan | TC Rp22.500.000 · Musim 1 · 5 GH, FC/VC dan per GH sama dengan SQL; penjualan Rp350.000, Mitra 10 kg; per GH: GH2 Rp350.000 |
| Daftar penjualan Musim 1 | Penjualan lama 21 Nov 2026 Rp350.000 tampil (kekhawatiran serah terima tidak terjadi) |
| Riwayat, chip Musim 1 | Berisi catatan GH2 (kegiatan dan pengukuran), tidak kosong |
| Sheet Catat | Musim 1, lalu GH1, GH2, GH3, Gh4, UJI Pemulihan (GH nonaktif dan GH5 tidak ditawarkan) |
| Form penjualan | Stok hasil migrasi terbaca (GH2 tes1 Layak 2,5 kg, Cacat 1,2 kg; stok lama UJI Pemulihan grade UJI A/B); sampai Ringkasan (Musim 1 · GH2), lalu Batal → Buang. Sesudahnya tetap 4 penjualan dan 6 baris |

Antrean lama di HP (Task 4 Step 3): tidak berlaku, akun pengelola baru masuk di emulator ini tanpa antrean.

## Temuan saat uji layar dan perbaikannya

**Ringkasan panen tidak menghitung panen "belum dinilai" per GH.** Server (`FarmSeasonHarvestSummary`) memasukkan panen tanpa Layak/Cacat ke total musim, tetapi tidak ke baris GH. Pada data asli, UJI Pemulihan WR 09 Nov (9,05 kg, panen lama tanpa kualitas) tampil "Belum ada panen" dan ringkasan menulis "1 sudah panen", padahal Beranda menulis 9,05 kg. Angka tersimpan benar.

Perbaikan: server menambah `unknown_kg` pada setiap GH dan varietas di `harvest-summary` (OpenAPI: properti opsional, karena salinan beku sebelum 2 Desember tidak memuatnya). Android menghitungnya ke total GH dan varietas, batang GH mendapat bagian abu-abu "Belum dinilai" dengan warna yang sama di hero, batang dan legenda, dan baris varietas menyebut "Belum dinilai" bila ada. Tes: backend `test_harvest_summary_keeps_unclassified_kg_on_its_greenhouse_and_variety` (gagal lalu lulus), JVM `unclassifiedHarvestCountsOnItsGreenhouse` (gagal lalu lulus). Backend 385 tes, JVM 332, lint 0 error, `FarmSeasonUiTest` 45/45, kontrak dan parity lulus. Dilihat ulang di layar terhadap `inofarm_finance_local`: "2 sudah panen", UJI Pemulihan 9,05 kg, "Layak 0 kg · Cacat 0 kg · Belum dinilai 9,05 kg".

## Batas

- Restore backup ke `inofarm_finance_local` belum diuji (gladi memulihkan ke `inofarm_test`).
- Belum: ponsel fisik, TalkBack, HP pekerja terhadap database asli.
- Efek sekali yang wajar (rencana Fase 5): hash sumber pratinjau laporan untuk lembar yang tertaut berubah; APK lama yang menyimpan lembar biaya dengan versi lama bisa mendapat 409 sekali; HP pengelola memutar ulang feed satu kali sesudah APK baru.
- GH uji coba (GH UJI AUDIT, UJI Pemulihan WR 09 Nov, dan GH lain yang nanti diputuskan) ikut Musim 1 sampai dibersihkan lewat `hapus-data-pengelola`. Rencana proyek itu ditulis sebelum musim kebun dan perlu diperbarui: purge harus menangani keanggotaan musim kebun, salinan beku dan `sale_lines.greenhouse_id`; aturan "uang GH nonaktif tetap dihitung" di rancangannya bertentangan dengan keputusan musim kebun 1 Desember (hanya GH aktif).
