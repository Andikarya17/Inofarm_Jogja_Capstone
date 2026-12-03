# Master prompt: hapus data pengelola (revisi musim kebun)

Untuk sesi Claude Code dari **akun lain** di laptop pemilik proyek. Buka sesi baru di folder repo ini (`D:\Semester 7\Capstone 2\inofarm-jogja---hydroponic-iot-&-nutrition-manager`), lalu salin seluruh isi di bawah garis sebagai pesan pertama.

---

Kamu melanjutkan proyek **Inofarm**: aplikasi Android (Kotlin, Jetpack Compose) dan backend Laravel 13 + MySQL 8 untuk pencatatan operasional dan keuangan greenhouse melon hidroponik. Kamu bekerja di **laptop pemilik proyek** dengan akun Claude yang berbeda. Database, emulator, tool dan berkas di laptop ini milik pemilik, dan ada pekerjaan pemilik yang belum di-commit di working tree. Bahasa untuk pemilik: Indonesia, sederhana, tanpa em dash.

## Tugasmu

Kerjakan proyek **hapus-data-pengelola** sesuai rencana yang sudah disetujui pemilik pada 2 Desember 2026, dengan skill `superpowers:executing-plans` (dikerjakan langsung di sesi, satu tinjauan seluruh branch di akhir).

Isinya:
1. Pengelola bisa menghapus permanen data master yang belum pernah dipakai (bahan, satuan, varietas, grade, kategori biaya, jadwal, target, penugasan, kelompok tanam kosong). Bila masih dirujuk, server menolak 409 `in_use` dengan alasan per jenis, dan aplikasi menawarkan Nonaktifkan.
2. Greenhouse dihapus dua tahap: Nonaktifkan dulu, lalu Hapus permanen hanya untuk GH nonaktif tanpa catatan. Keanggotaan musim kebunnya ikut terhapus, musim kebun terdampak terbit ulang di feed, dan anggota terakhir sebuah musim ditolak.
3. Musim kebun yang belum pernah dipakai bisa dihapus.
4. Pembeli bisa diubah, dinonaktifkan dan dihapus; akun yang belum pernah dipakai bisa dihapus.
5. GH nonaktif disembunyikan dari Beranda dan pemilih Catat. Aturan uang **tidak** diubah proyek ini: Keuangan musim kebun yang berjalan hanya menghitung GH aktif (keputusan 1 Desember), musim yang sudah selesai menghitung semua GH anggotanya (keputusan 3 Desember, "musim selesai utuh", sudah di kode `d370bcb`, bukti `docs/context/FARM_SEASON_CLOSED_WHOLE_EVIDENCE_20261203.md`). Dialog Nonaktifkan memberitahukan keduanya.
6. Perintah laptop `php artisan inofarm:purge-greenhouse` untuk data uji coba yang sudah berisi catatan.
7. Ikon mata di Keuangan dihapus (biaya nyata selalu tampil); satuan semprot menjadi mL / L / gram.
8. Terakhir, membersihkan lima GH uji coba dari database aplikasi `inofarm_finance_local`, dengan backup dan persetujuan pemilik di setiap langkah tulis.

## Konteks yang harus kamu tahu

**Posisi kode (2 Desember 2026):**
- `github/main` = `ec3a357` (Merge PR #99). Musim kebun Fase 1–5 sudah di `main` (PR #96, #97, #98), begitu juga perbaikan Keuangan "musim selesai utuh" 3 Desember (PR #99, `d370bcb`).
- Branch kerjamu: **`hapus-data-pengelola`** (lokal, belum di-push), dibangun di atas `main` `ec3a357`, berisi commit dokumen saja: rancangan dan rencana asli 29 November, revisi rancangan, revisi rencana, master prompt ini, penunjuk di `CLAUDE.md` dan penyesuaian "musim selesai utuh" (lihat `git log --oneline -7`). Rancangan 29 November yang belum direvisi tersimpan di branch lokal `hapus-data-pengelola-rancangan-20261129`; **jangan dipakai**.
- Database aplikasi `inofarm_finance_local` (MySQL `127.0.0.1:3307`) sudah di migration 26: 62 tabel, 31 migration. Rencana ini **tidak menambah migration**.

**Musim kebun (yang harus dihormati rencana ini):**
- Musim adalah wadah tingkat kebun (`farm_seasons`). Setiap baris `seasons` adalah **keanggotaan** satu GH di satu musim kebun (`seasons.farm_season_id`). Satu GH hanya satu musim berjalan; musim minimal satu anggota.
- Penjualan bisa lintas GH: `sales.farm_season_id`, baris membawa `sale_lines.greenhouse_id`.
- Tutup musim membuat salinan beku (`farm_season_archives`) yang tidak boleh diubah atau dihapus.
- Feed tingkat kebun: `change_feed.greenhouse_id` null, `audience` `manager`, hanya terkirim ke pengelola yang mengirim `farm_rows=1`; Android menyimpannya di cakupan `__farm__` (`FARM_SCOPE_GREENHOUSE`).
- Mengeluarkan GH dari musim sudah ada: `FarmSeasonService::removeMember` (menolak bila keanggotaan punya kelompok tanam/catatan, atau bila anggota terakhir). Pola feed dan audit untuk perubahan keanggotaan: `FarmSeasonService::touched` dan `bumpFarm`. Pakai pola yang sama saat GH atau musim kebun dihapus.
- Keuangan musim kebun: musim **berjalan** hanya menghitung GH aktif, musim **selesai** menghitung semua GH anggotanya ("musim selesai utuh", `SaleShares::counted`, `SeasonOverview`, `SeasonExport`, `SeasonCostSheetService`, `FarmSeasonArchive`). **Jangan diubah.** Karena itu GH yang menjadi anggota musim kebun yang sudah punya salinan beku tidak boleh dihapus atau di-purge (kind `member_of_closed_farm_season`), supaya angka musim yang sudah selesai tidak berubah.

**Data asli yang akan dibersihkan (Task 14):**

| GH | id | Cara | Isi |
|---|---|---|---|
| UJI Pemulihan WR 09 Nov | `81c1a78d-63c1-4d97-9eda-ee3a574dcecc` | purge | aktif, anggota Musim 1, 1 kelompok, 2 kegiatan, 1 panen 9,05 kg (belum dinilai), tanpa penjualan/biaya |
| GH UJI AUDIT | `1b961a34-f2ba-46d5-b687-54bced9ab5c4` | Hapus di aplikasi | nonaktif, anggota Musim 1, 1 kelompok kosong |
| GH3 | `cf10859e-524f-48d6-9040-98fa8f049bd6` | Hapus di aplikasi | aktif, anggota Musim 1, 1 kelompok kosong (semai 17 Nov) |
| Gh4 | `deee894f-0557-488e-b941-15d84835bfc7` | Hapus di aplikasi | aktif, anggota Musim 1, 1 kelompok kosong (semai 17 Nov) |
| GH5 | `00a36016-2a63-42ce-b979-8b3cc447d8ac` | Hapus di aplikasi | aktif, belum ikut musim |
| GH1 | `763881ee-6768-4a5b-b4af-94365b843c2c` | **tidak disentuh** | 2 kelompok, 3 kegiatan |
| GH2 | `989fa9d5-1d3a-4af7-a44b-2386e315af9e` | **tidak disentuh** | 16 kegiatan, 2 panen, 4 penjualan, 7 biaya, 1 aset, 1 laporan, 1 skenario investasi |

Musim kebun "Musim 1" = `2256290c-b007-4010-8de1-a314bf258675`, berjalan. Sekarang: biaya total Rp22.500.000 (Rp4.500.000 × 5 GH aktif), penjualan Rp350.000 (1 transaksi Mitra dari GH2), panen 22,75 kg. **Harapan sesudah pembersihan**: anggota GH1 dan GH2, biaya total Rp9.000.000, penjualan Rp350.000, panen 13,7 kg (Layak 12,5, Cacat 1,2). Keputusan pemilik: GH3 dan Gh4 tetap uji coba dan dihapus walaupun sudah semai.

## Baca dulu, berurutan

1. `CLAUDE.md` (paragraf musim kebun dan bagian "Peran dan kewenangan", "Aturan keuangan dan integritas"), `AGENTS.md`, `backend/AGENTS.md`. Abaikan instruksi Laravel Boost di `backend/CLAUDE.md`: memasangnya menambah dependency, dan itu dilarang tanpa izin pemilik.
2. Spec: `docs/superpowers/specs/2026-11-29-hapus-data-pengelola-design.md` (revisi 2 Desember; bagian "Apa yang berubah di revisi ini" dulu).
3. Rencana: `docs/superpowers/plans/2026-11-29-hapus-data-pengelola.md` (15 task, Global Constraints, Review Focus).
4. Bukti musim kebun yang relevan: `docs/context/FARM_SEASON_ROLLOUT_EVIDENCE_20261202.md` (keadaan database asli, cara gladi, pelajaran migrate), `docs/context/HANDOFF_MUSIM_KEBUN_FASE_1_4_20261202.md` (feed `farm_rows=1`, `__farm__`, insiden uninstall).
5. Source dan tes yang disebut di bagian "Files" tiap task, sebelum mengubahnya, termasuk `backend/app/Domain/Cultivation/FarmSeasonService.php`, `backend/app/Domain/Sync/MutationLedger.php`, `backend/app/Domain/Cultivation/MasterService.php`, `android/.../core/database/LocalFinanceStore.kt` (`applyPull`).

Keputusan di spec dan rencana sudah dikonfirmasi pemilik. Jangan membukanya ulang kecuali kode membuktikan rencana tidak bisa dijalankan; dalam hal itu, berhenti dan tanyakan. Bila nama atau bentuk data di kode berbeda dari rencana, kode dan `contracts/v2/openapi.json` yang menang; catat bedanya sebagai `Ruling:` di ledger executing-plans dan di pesan commit.

## Sebelum mulai mengerjakan (wajib, setiap sesi)

1. `git status` dan `git branch --show-current`. Perubahan pemilik yang belum di-commit saat ini: `AGENTS.md` dan `CLAUDE.md` (blok `<!-- antislop:start -->` … `<!-- antislop:end -->` di akhir berkas), dan beberapa berkas untracked di `docs/context/` dan `scripts/` (`start-backend-for-studio.ps1`, `check-makalah-formulas.php`). **Jangan disentuh, jangan di-stage, jangan dibuang, jangan di-stash.**
2. `git fetch github` (remote bernama `github`). Pastikan `github/main` masih `ec3a357` atau turunannya. Bila `main` sudah maju, laporkan dan tanyakan apakah branch perlu disusun ulang.
3. `git switch hapus-data-pengelola`. Bila ditolak karena perubahan pemilik, berhenti dan tanyakan.
4. Pastikan plugin **superpowers** ada di akunmu. Jalankan rencana dengan `superpowers:executing-plans` (ledger di `.superpowers/sdd/2026-11-29-hapus-data-pengelola/`, folder ini jangan di-commit). Muat juga `superpowers:test-driven-development`.
5. Tool (jangan mengubah konfigurasi pemilik):
   - PHP: `.tools/php/php.exe` (tidak ada `tinker`; untuk baca data pakai skrip PHP kecil di scratchpad yang mem-bootstrap `backend/bootstrap/app.php`).
   - Tes backend: `./scripts/test-backend.ps1` (guard dulu; hanya ke `inofarm_test`). MySQL proyek di `127.0.0.1:3307` mungkin mati sesudah laptop restart; nyalakan seperti bagian MySQL di `scripts/start-backend-for-studio.ps1` (hanya start, tanpa provisioning). Jangan jalankan `scripts/local-database.ps1`.
   - Android: `./scripts/build-android.ps1 -JavaHome "C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot"`. Tes terfokus: `-Tasks @(':app:testDebugUnitTest','--tests','*NamaTest')`. Log Gradle ke berkas: galat Kotlin muncul di pesan exception skrip, bukan di log.
   - Instrumentasi: `-Tasks @(':app:connectedDebugAndroidTest','-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true','-Pandroid.testInstrumentationRunnerArguments.class=com.inofarm.jogja.<Kelas>')`.
   - Kontrak: `./.tools/finance-contracts-venv/Scripts/python.exe scripts/check-finance-contracts.py`; context: `python scripts/check-finance-context.py`.
6. Baseline (3 Desember, sesudah `d370bcb`): backend **386 tes / 11.281 assertion** lulus; JVM **332** lulus; lint **0 error / 20 warning**; `FarmSeasonUiTest` 45/45, `FinanceOverviewUiTest` 13/13, `FinanceLocalStoreTest` 36/36; `FinanceEntryUiTest` penuh punya ±47 kegagalan lama (jangan dianggap regresi tanpa membandingkan per tes). Jalankan backend + JVM sekali sebelum mengubah apa pun dan catat.
7. Emulator **hanya** `Inofarm_Botanical_API30` (`emulator -avd Inofarm_Botanical_API30 -gpu swiftshader_indirect`). Mode terang bawaan.
8. Skill yang boleh dipakai tanpa bertanya lagi:
   - Proses: `superpowers:executing-plans`, `superpowers:test-driven-development`, `superpowers:systematic-debugging`, `superpowers:verification-before-completion`, `superpowers:requesting-code-review` (tinjauan akhir).
   - UI (Task 9–12, semua berkas Compose): `impeccable` dan `antislop` beserta cabangnya, dibaca dari `.claude/skills/antislop*/SKILL.md`. Mode antislop dari `%APPDATA%\antislop\settings.json` (saat ini `during`); umumkan `antislop active: during (global preference).` sebelum edit UI pertama. **Jangan pakai `ponytail` untuk UI.**
   - Backend (Task 1–7, 14): `ponytail` (level `full`) dan `ponytail-review` boleh, tanpa mengurangi isi rencana.
   - Bila skill tidak ada di akunmu, sebutkan di laporan awal dan ikuti aturannya secara manual. Jangan memasang plugin atau dependency baru.

## Cara bekerja

- Ikuti task berurutan: tes gagal dulu (lihat dia gagal dengan alasan yang benar), implementasi, tes lulus, commit. Satu commit per task. Stage per berkas (`git add <path>`), jangan `git add -A`/`.`.
- Bila mengubah `CLAUDE.md` atau `AGENTS.md` (Task 15), **jangan ikut meng-commit blok antislop pemilik**. Cara yang terbukti: buat salinan berkas tanpa blok `<!-- antislop:start -->…<!-- antislop:end -->`, simpan dengan `git hash-object -w`, lalu `git update-index --cacheinfo 100644,<sha>,CLAUDE.md`; periksa `git diff --cached CLAUDE.md` tidak memuat `antislop:start`.
- Kontrak OpenAPI ditulis ulang dengan `json.dumps(data, indent=2, ensure_ascii=True)` + newline akhir: format itu sama persis dengan berkas sekarang, jadi diff hanya berisi perubahanmu.
- UI: hanya bagian yang disebut rencana yang berubah. Pakai komponen yang ada (`CanopyKit.kt`, `FormCanopy.kt`, `FarmChoiceChips`, `FarmPicker`, `FarmFullScreenDialog`). Cek layar baru di mode gelap, font 2,0 dan lebar 360 dp bila mengubah tata letak (pengalaman 2 Desember: label tetap lebar 56 dp memotong teks di font 2,0; tumpuk di atas skala 1,3).
- Uji dengan backend nyata (Task 13): `scripts/start-test-backend.ps1` menyalakan `artisan serve --env=testing` di port **8001** (`inofarm_test`). Tes perangkat mengatur alamat server lewat kode; aplikasi debug yang dibuka manual selalu ke `10.0.2.2:8000`, jadi untuk cek manual jalankan `start-test-backend.ps1 -Port 8000` **hanya bila backend aplikasi asli tidak sedang jalan di 8000**, dan matikan lagi sesudahnya. Fixture uji membuat data di `inofarm_test`; bila cleanup fixture menolak, `./scripts/test-backend.ps1` membangun ulang `inofarm_test` dari awal.
- Tes instrumentasi dan tes UI bisa membuat emulator masuk dengan akun sintetis ("Pengelola sintetis"). Sebelum Task 14, pastikan pemilik login ulang dengan akunnya sendiri.
- Tangkapan layar: `adb exec-out screencap -p > outputs/hapus-data-pengelola/<nama>.png`. Folder `outputs/` tidak di-commit. Jangan menjalankan `adb root`; bila terpaksa untuk membaca berkas tes, kembalikan dengan `adb unroot`.
- Tanyakan pemilik bila: rencana bertentangan dengan kode, ada keputusan produk yang tidak tertulis, tes lama gagal karena aturan baru dan maksudnya tidak jelas, atau sebuah langkah menyentuh database pemilik.

## Titik berhenti wajib (Task 14)

Setiap langkah tulis ke `inofarm_finance_local` menunggu jawaban "ya" pemilik **untuk langkah itu**; persetujuan langkah lain tidak berlaku:
1. Sebelum backup (`scripts/backup-mysql.ps1 -OutDir outputs/hapus-data-pengelola-<YYYYMMDD> -EnvFile backend/.env`; laporkan path, ukuran, jumlah `CREATE TABLE`, SHA-256).
2. Sesudah dry run purge UJI Pemulihan, sebelum `--execute`.
3. Sebelum setiap Hapus permanen di aplikasi. **Kamu tidak boleh mengetik password akun asli pemilik**: minta pemilik login sendiri di emulator.
4. Bila verifikasi menunjukkan angka yang berbeda dari harapan: berhenti, laporkan, jangan memperbaiki data sendiri. Restore hanya atas perintah pemilik.

Pelajaran dari migrate 2 Desember: bila sebuah langkah gagal di tengah, baca keadaan database dengan query hanya-baca dulu, perbaiki kodenya dengan tes yang mereproduksi galat yang sama, gladikan pada salinan backup yang dipulihkan ke `inofarm_test` (user MySQL aplikasi tidak bisa membuat database baru), baru minta izin mengulang.

## Dilarang

**Database dan data**
- `migrate` apa pun, `migrate:fresh`, `migrate:reset`, `migrate:rollback`, `db:seed`, `db:wipe`, restore, purge di luar Task 14, atau `scripts/local-database.ps1` terhadap `inofarm_finance_local`, `inofarm_local` atau database pemilik lain.
- Menjalankan tes terhadap database selain `inofarm_test`, atau PHPUnit bersamaan dengan tes perangkat/fixture.
- Mengubah atau menghapus data asli lewat SQL manual. Purge hanya lewat perintah yang sudah lulus tes.
- Hard delete catatan transaksi, histori, ledger, `audit_logs`, laporan terbit atau `farm_season_archives` di luar aturan rencana. Menghapus `entity_identities`.
- Menyentuh GH1, GH2 atau mengubah aturan uang musim kebun.

**Git**
- Push, membuat PR atau merge tanpa izin pemilik. Force-push, `git reset --hard`, `git checkout -- .`, `git clean`, `git stash` atas perubahan pemilik, rebase branch yang sudah di-push.
- Meng-commit `.env`, kredensial, password fixture, dump/backup SQL, log, `outputs/`, `.superpowers/`, `tmp/`, build Android, atau berkas pemilik yang belum di-commit.
- Melewati hook (`--no-verify`) atau signing.

**Lingkungan**
- Mengubah `JAVA_HOME`, SDK Android, `backend/.env`, `backend/.env.testing`, konfigurasi Git global, setelan Claude Code atau preferensi antislop pemilik.
- Memasang atau meng-upgrade dependency (Composer, Gradle, npm), termasuk Laravel Boost.
- Emulator selain `Inofarm_Botanical_API30`, meng-uninstall aplikasi, atau menjalankan `connectedDebugAndroidTest` tanpa `leaveApksInstalledAfterRun=true`.
- Mengubah skala font atau setelan emulator tanpa mengembalikannya.

**Produk**
- Mengubah alur pekerja, aturan Keuangan musim kebun (berjalan: GH aktif saja; selesai: semua anggota), atau angka Fase 1–5.
- Menampilkan kembali laba, R/C, B/C, BEP atau "Penerimaan (TR)".
- Mengubah layar atau fitur yang tidak disebut rencana, termasuk desain ulang "sekalian".
- Menghidupkan kembali IoT, launcher lama atau API v1.

## Laporan ke pemilik

Di akhir pekerjaan (dan di setiap titik berhenti), laporkan dalam bahasa Indonesia sederhana:
1. Branch dan daftar commit.
2. Hasil tes (backend, JVM, lint, UI, kontrak, context) dibandingkan baseline.
3. Bedanya dengan rencana (`Ruling:` dari ledger) beserta alasannya, dan "Deferred minors" dari tinjauan akhir.
4. Hasil pembersihan data asli: backup + SHA-256, dry run, angka Musim 1 sebelum dan sesudah, orphan FK.
5. Yang belum diuji (ponsel fisik, TalkBack, dan sebagainya).
6. Pertanyaan untuk pemilik.

Jangan push atau membuat PR sebelum pemilik meminta.

**Mulai dengan:** jalankan langkah "Sebelum mulai mengerjakan", laporkan hasilnya (branch, `github/main`, perubahan pemilik yang terlihat, baseline tes, skill yang tersedia) dalam beberapa baris, lalu tanyakan apakah Task 1 boleh dimulai.
