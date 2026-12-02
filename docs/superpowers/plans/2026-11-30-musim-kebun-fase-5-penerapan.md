# Musim kebun Fase 5: penerapan ke database aplikasi lokal — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans (Native). Fase ini menyentuh database milik pengguna. Setiap langkah bertanda **BERHENTI** menunggu jawaban pengguna di chat; jangan dilanjutkan oleh subagent atau tanpa jawaban itu.

**Goal:** `inofarm_finance_local` dimigrasi ke migration 25 dan 26 dengan backup, tanpa ada angka keuangan atau panen yang berubah, lalu aplikasi dicoba terhadap database itu.

**Architecture:** Perintah artisan hanya-baca `inofarm:farm-season-preflight` membaca database efektif di dalam transaksi yang selalu di-rollback, lalu menulis ringkasan ke `outputs/farm-season-rollout-<tanggal>/preflight.json`. Sesudah backup dan migrate, perintah yang sama dijalankan dengan `--compare <preflight.json>` untuk membuktikan total per Musim n sama dengan total per musim kebun.

**Tech Stack:** Laravel artisan, MySQL 8.0.30 (`127.0.0.1:3307`), `scripts/backup-mysql.ps1`, emulator `Inofarm_Botanical_API30`.

**Spec:** [docs/superpowers/specs/2026-11-30-musim-kebun-design.md](../specs/2026-11-30-musim-kebun-design.md)

**Prasyarat:** Fase 1–4 sudah di-merge ke main, dan branch kerja fase ini dibuat dari main terbaru.

**Mulai dari:** [serah terima Fase 1 sampai 4](../../context/HANDOFF_MUSIM_KEBUN_FASE_1_4_20261202.md): hasil, beda dengan rencana, temuan, yang ditunda dan yang wajib diuji di Task 4.

## Global Constraints

- Database pengguna (`inofarm_finance_local`, `inofarm_local`) **tidak pernah** dikenai `migrate:fresh`, `migrate:reset`, `db:seed`, `local-database.ps1`, restore atau purge dalam fase ini.
- Perintah preflight dan compare **tidak boleh menulis** ke database (transaksi di-rollback; tes membuktikannya).
- Backup disimpan di `outputs/farm-season-rollout-<YYYYMMDD>/` (folder `outputs/` tidak di-commit). Kredensial tidak dicetak.
- `migrate --force` hanya dijalankan sesudah pengguna menjawab "ya" di chat untuk langkah itu secara khusus. Persetujuan di fase lain tidak berlaku.
- Koneksi efektif diperiksa lebih dulu: `php artisan about --only=environment` dan `DB_DATABASE` di `backend/.env` harus `inofarm_finance_local`. Bila bukan, berhenti dan tanyakan.
- Bahasa ringkasan untuk pengguna: Indonesia, sederhana, tanpa em dash.

## Review Focus

1. **Ada GH dengan dua musim terbuka.** Backfill Fase 1 akan berhenti. Preflight harus menemukannya lebih dulu dan menyebut nama GH serta nama musimnya. Tes di Task 1.
2. **GH uji coba (UJI Pemulihan WR 09 Nov, GH3, Gh4, GH5, GH UJI AUDIT) punya musim bernomor sama dengan GH1/GH2.** Sesudah migration, GH itu menjadi anggota "Musim n" dan ikut pengali TC. Preflight menampilkan daftar GH per nomor beserta status aktif, dan pengguna memutuskan sebelum migrate (Task 2).
3. **Penjualan lama tanpa baris (`sale_lines`)** pada database lama. Compare harus tetap menghitungnya lewat `sales.total_amount`, dan `sale_lines.greenhouse_id` kosong tidak boleh menghilangkan penjualan dari total. Tes di Task 1.
4. **Database ternyata sudah berada di migration 25** (misalnya dijalankan sebagian sebelumnya). Preflight melaporkan migration yang tertunda dan tidak mengasumsikan keduanya tertunda. Tes di Task 1.
5. **Aplikasi di HP masih memegang antrean penjualan lama** sesudah migration. Penjualan itu tetap diterima (payload `season_id`). Diperiksa di Task 4.

---

### Task 1: Perintah preflight dan compare (hanya baca)

**Files:**
- Create: `backend/app/Console/Commands/FarmSeasonPreflight.php`
- Test: `backend/tests/Feature/FarmSeasonPreflightTest.php`

**Interfaces:**
- Produces: `php artisan inofarm:farm-season-preflight [--out=<path>] [--compare=<path>]`.
  - Tanpa `--compare`: menulis JSON dan mencetak tabel ringkas. Isi JSON: `database`, `generated_at`, `pending_migrations[]`, `greenhouses[] {id, name, active}`, `sequences[] {sequence, greenhouses[] {id, name, active, season_id, season_name, status, start_date}, sales_amount, sales_kg, harvest_saleable_kg, harvest_defective_kg, cost_sheet_tc}`, `open_conflicts[] {greenhouse_id, name, seasons[]}`, `counts {seasons, sales, sale_lines, harvest_items, activities}`.
  - Dengan `--compare`: membaca JSON sebelum migration, menghitung angka yang sama per musim kebun (lewat `seasons.farm_season_id`), lalu mencetak `SAMA`/`BEDA` per Musim n. Keluar dengan kode 1 bila ada `BEDA`.
  - Semua query di dalam `DB::beginTransaction()` … `DB::rollBack()`.

- [ ] **Step 1: Tulis tes yang gagal**

```php
public function test_preflight_reports_sequences_and_writes_nothing(): void
// fixture: 2 GH, musim bernomor 1, satu penjualan; hitung checksum semua tabel (COUNT dan SUM kolom uang) sebelum dan sesudah -> sama
public function test_preflight_lists_open_conflicts(): void
// satu GH dengan dua seasons open (insert langsung) -> open_conflicts berisi nama GH
public function test_compare_detects_equal_totals_after_backfill(): void
// preflight -> jalankan backfill Fase 1/2 -> compare -> exit 0, semua SAMA
public function test_compare_fails_on_changed_total(): void
// ubah total_amount satu penjualan sesudah preflight -> exit 1
public function test_preflight_counts_sales_without_lines(): void
```

- [ ] **Step 2: Jalankan, pastikan gagal.** Run (dari `backend/`): `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonPreflightTest.php`. Expected: FAIL, perintah belum ada.
- [ ] **Step 3: Implementasi** sesuai Interfaces. Perintah menolak berjalan bila `app()->environment('testing')` dan database bukan `inofarm_test` (guard yang sama dengan tes).
- [ ] **Step 4: Jalankan, pastikan lulus.** Expected: 5 PASS. Lalu `./scripts/test-backend.ps1` (semua PASS).
- [ ] **Step 5: Commit**

```bash
git add backend/app/Console/Commands/FarmSeasonPreflight.php backend/tests/Feature/FarmSeasonPreflightTest.php
git commit -m "feat(musim): perintah preflight dan compare musim kebun (hanya baca)"
```

---

### Task 2: Preflight pada database asli — BERHENTI untuk keputusan pengguna

- [ ] **Step 1: Periksa koneksi efektif**

Run (dari `backend/`): `../.tools/php/php.exe artisan migrate:status --pending=1`
Expected: daftar migration tertunda hanya `2026_11_30_000025_farm_seasons` dan `2026_12_01_000026_farm_season_finance` (nama sesuai berkas sebenarnya). Bila ada migration lain yang tertunda, atau database bukan `inofarm_finance_local`, **BERHENTI** dan laporkan.

- [ ] **Step 2: Jalankan preflight**

Run: `../.tools/php/php.exe artisan inofarm:farm-season-preflight --out=../outputs/farm-season-rollout-<YYYYMMDD>/preflight.json`
Expected: berkas JSON tertulis, `open_conflicts` kosong.

- [ ] **Step 3: BERHENTI. Tunjukkan ke pengguna dalam bahasa sederhana:**
  - setiap "Musim n" yang akan dibuat, dengan daftar GH anggotanya (tandai GH nonaktif dan GH yang namanya mengandung "UJI" atau yang termasuk lima GH uji coba di desain hapus-data-pengelola);
  - total penjualan dan panen per Musim n;
  - `open_conflicts` bila ada.
  - Tanyakan: (a) lanjut apa adanya, (b) tunda sampai GH uji coba dibersihkan lewat proyek hapus-data-pengelola, atau (c) tutup musim GH tertentu dulu lewat aplikasi. **Jangan memilih sendiri.**

---

### Task 3: Backup dan migrate — BERHENTI sebelum migrate

- [ ] **Step 1: Backup**

Run (dari root repo): `./scripts/backup-mysql.ps1 -OutDir outputs/farm-season-rollout-<YYYYMMDD> -EnvFile backend/.env`
Expected: berkas `inofarm_finance_local-<waktu>.sql` dengan penanda "Dump completed" dan SHA-256 tercetak. Catat ukuran, jumlah `CREATE TABLE` dan SHA-256.

- [ ] **Step 2: BERHENTI.** Tunjukkan nama berkas backup dan SHA-256, lalu minta persetujuan eksplisit: "Jalankan migration 25 dan 26 ke inofarm_finance_local sekarang?"

- [ ] **Step 3: Migrate (hanya sesudah "ya")**

Run (dari `backend/`): `../.tools/php/php.exe artisan migrate --force`
Expected: kedua migration DONE. Bila backfill berhenti dengan pesan "Backfill musim kebun berhenti: …", migration itu tidak tercatat selesai; **BERHENTI** dan laporkan pesannya tanpa mencoba memperbaiki data sendiri.

- [ ] **Step 4: Sesudah migrate**

Run: `../.tools/php/php.exe artisan migrate:status --pending=1` → tidak ada yang tertunda.
Run: `../.tools/php/php.exe artisan inofarm:farm-season-preflight --compare=../outputs/farm-season-rollout-<YYYYMMDD>/preflight.json`
Expected: semua baris `SAMA`, exit 0. Bila ada `BEDA`, **BERHENTI** dan laporkan; restore dari backup hanya atas perintah pengguna.

Periksa juga lewat SQL hanya-baca: jumlah tabel (62 = 60 + `farm_seasons` + `farm_season_archives`), orphan FK nol untuk `seasons.farm_season_id`, `sales.farm_season_id`, `sale_lines.greenhouse_id`, `season_cost_sheets.farm_season_id`.

Pemeriksaan tambahan sesudah migrate (hasil review akhir Fase 2, semua hanya baca):

- Lembar biaya yang belum tertaut: `SELECT id, sequence FROM season_cost_sheets WHERE farm_season_id IS NULL`. Harapan: tidak ada baris. Bila ada, jelaskan setiap baris (misalnya nomor musim yang tidak punya anggota musim kebun) sebelum lanjut.
- FK dan index dari migration 25 dan 26 ada, dibaca dari `information_schema` (`TABLE_CONSTRAINTS`, `CHECK_CONSTRAINTS`, `KEY_COLUMN_USAGE`, `STATISTICS`, `COLUMNS`):
  - `farm_seasons`: CHECK `farm_season_values`;
  - `seasons.farm_season_id`: FK ke `farm_seasons` dan index;
  - `season_cost_sheets.farm_season_id`: unique dan FK ke `farm_seasons`;
  - `sales.farm_season_id`: FK ke `farm_seasons` dan index `(farm_season_id, paid_at)`;
  - `sale_lines.greenhouse_id`: FK ke `greenhouses` dan index `(greenhouse_id, active)`;
  - `change_feed.greenhouse_id`: nullable (`IS_NULLABLE = YES`) dan FK ke `greenhouses` tetap ada.
- Bandingkan per nomor lewat API dengan akun pengelola: `GET reports/season-overview?sequence=n` lawan `GET reports/season-overview?farm_season_id=<id Musim n>`. TC kebun (`selected.cost_sheet.farm.tc`), total penjualan (`selected.sales.amount`, `count`, `kg`) dan daftar GH (`selected.by_greenhouse[].name`) harus sama untuk setiap n. GH nonaktif (misalnya GH UJI AUDIT) memang tidak dihitung di kedua tampilan (keputusan pemilik 1 Desember 2026); GH itu tetap tampil sebagai anggota di `GET farm-seasons/{id}`.
- Catatan perilaku yang wajar sesudah migrate, bukan kesalahan:
  - hash sumber pratinjau laporan musim untuk lembar yang tertaut berubah satu kali, karena `farm_season_id` ikut masuk sumber;
  - APK lama yang menyimpan lembar biaya dengan `base_version` sebelum penautan bisa mendapat satu kali 409; muat ulang lembar lalu simpan lagi;
  - unduhan Excel "Semua musim" (`farm_season_id=all`) dapat membuat salinan lembar untuk musim kebun lama yang memakai nomor yang sama dengan musim kebun lain.

---

### Catatan runbook dari Fase 3 Android (gelombang akhir 2 Desember 2026)

- **Pemutaran ulang feed satu kali di HP pengelola.** Sesudah aplikasi baru terpasang, HP pengelola mengirim `farm_rows=1` pada `sync/changes`. Penanda itu mengubah kunci cakupan di server, sehingga kursor lama tidak cocok dan feed diputar ulang dari awal satu kali. Baru sesudah itu baris tingkat kebun (musim kebun, salinan beku, lembar dan baris biaya standar tingkat kebun) masuk ke HP. Pemutaran ulang aman (baris disimpan dengan upsert per versi), tetapi bisa butuh waktu pada data besar. Tunggu sinkron pertama selesai di setiap HP pengelola sebelum memeriksa layar musim. HP pekerja tidak mengirim penanda itu dan tidak berubah.
- **Buka kembali musim kebun hanya memulihkan periode berjalan yang diakhiri oleh penutupan musim kebun itu sendiri** (baris audit `farm_close` milik penutupan terakhir). Tidak dipulihkan: penutupan lama satu GH lewat `seasons/{id}/close`, GH yang sekarang nonaktif, kelompok yang sudah dinonaktifkan, GH yang sudah punya periode berjalan lain, dan GH yang sudah masuk musim lain. Untuk GH seperti itu pengelola menetapkan tanam saat ini sendiri dari Kelola.
- **Sebelum uji perangkat terhadap backend nyata** (bukan database aplikasi): baca `backend/.env.testing` dan pastikan `DB_DATABASE=inofarm_test`; bila bukan, berhenti. Setiap jalan `connectedDebugAndroidTest` wajib memakai `-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true`. Tanpa penanda itu Gradle meng-uninstall aplikasi sesudah tes dan data lokal aplikasi di emulator hilang (insiden 2 Desember 2026). Jangan meng-uninstall aplikasi; pasang dengan `adb install -r`.

---

### Task 4: Coba aplikasi terhadap database asli (tanpa menyimpan data)

- [ ] **Step 1:** Jalankan backend aplikasi lokal seperti biasa (`./scripts/start-backend.ps1`), `adb reverse` port yang dipakai, `adb install -r` APK debug dari main terbaru ke `Inofarm_Botanical_API30`.
- [ ] **Step 2:** Masuk sebagai pengelola. Periksa tanpa menekan Simpan: Beranda (musim berjalan dan GH di luar musim), Halaman musim tiap musim, Keuangan per musim (angka sama dengan `compare`), Ringkasan panen, Riwayat disaring per musim, sheet Catat (pilih musim lalu GH), form penjualan sampai langkah Ringkasan lalu Batal.
- [ ] **Step 3:** Bila ada antrean lama di HP, pastikan "N belum terkirim" berkurang tanpa galat sesudah sinkron.
- [ ] **Step 4:** Tulis bukti di `docs/context/FARM_SEASON_ROLLOUT_EVIDENCE_<YYYYMMDD>.md`: koneksi efektif, migration sebelum/sesudah, berkas backup + SHA-256, hasil preflight dan compare, jumlah tabel dan baris, hasil pemeriksaan layar per langkah, dan batas (restore backup belum diuji, ponsel fisik belum, TalkBack belum).
- [ ] **Step 5:** Perbarui konteks proyek:
  - `CLAUDE.md`: ganti paragraf penunjuk musim kebun menjadi ringkasan status (migration 26 di source dan di `inofarm_finance_local`, jumlah tabel, hasil tes, batas) mengikuti gaya paragraf lain; perbarui baris "Database server" di tabel Stack.
  - `AGENTS.md` bila memuat jumlah migration/tabel yang sama.
  - Jalankan `python scripts/check-finance-context.py` sampai lulus.
- [ ] **Step 6: Commit**

```bash
git add docs/context/FARM_SEASON_ROLLOUT_EVIDENCE_*.md CLAUDE.md AGENTS.md
git commit -m "docs(bukti): musim kebun diterapkan ke database aplikasi lokal"
```

Jangan push atau merge tanpa izin pengguna.
