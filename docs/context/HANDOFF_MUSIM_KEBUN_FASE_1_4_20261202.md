# Serah terima musim kebun Fase 1 sampai 4 (2 Desember 2026)

Dokumen ini untuk orang (dan agent) yang melanjutkan ke **Fase 5**. Isinya: apa yang sudah dibangun, apa yang berbeda dari rencana, temuan selama pengerjaan, apa yang sengaja ditunda, dan hal yang wajib diperhatikan sebelum menyentuh database asli. Rinciannya ada di dokumen bukti per fase (tautan di bawah); dokumen ini ringkasan yang cukup untuk mulai.

## Urutan baca

1. Dokumen ini.
2. [Spec musim kebun](../superpowers/specs/2026-11-30-musim-kebun-design.md) dan [mockup 20 layar](../design/musim-kebun-mockup/README.md).
3. [Rencana Fase 5](../superpowers/plans/2026-11-30-musim-kebun-fase-5-penerapan.md), termasuk bagian "Pemeriksaan tambahan sesudah migrate" dan "Catatan runbook dari Fase 3 Android" yang ditambahkan selama Fase 2 dan 3.
4. Bukti per fase bila butuh rincian: [Fase 1](MUSIM_KEBUN_FASE_1_EVIDENCE_20261201.md), [Fase 2](MUSIM_KEBUN_FASE_2_EVIDENCE_20261201.md), [Fase 3](FARM_SEASON_ANDROID_EVIDENCE_20261202.md), [Fase 4](FARM_SEASON_RECORDING_FINANCE_EVIDENCE_20261202.md).

## Posisi kode

- Semua pekerjaan Fase 1 sampai 4 ada di branch `musim-kebun-android-catat` (dibuat bertumpuk: `musim-kebun-backend` → `musim-kebun-backend-keuangan` → `musim-kebun-android-musim` → `musim-kebun-android-catat`), 64 commit di atas `main` `b181416`. Satu PR ke `main` memuat keempat fase.
- Rencana Fase 5 mensyaratkan PR itu sudah di-merge dan branch Fase 5 dibuat dari `main` terbaru.
- **Migration 25 dan 26 belum pernah dijalankan ke `inofarm_finance_local`.** Hanya `inofarm_test` yang sudah. Itulah pekerjaan Fase 5.

## Yang dibangun per fase

### Fase 1, backend fondasi (migration 25)

- Tabel `farm_seasons` dan kolom `seasons.farm_season_id`. "Musim" yang dilihat pengelola sekarang adalah musim kebun; baris `seasons` lama menjadi **keanggotaan** satu GH di musim kebun itu.
- Backfill: semua `seasons` lama digabung per nomor menjadi "Musim n". Bentrok nama menjadi "Musim n (lama)", lalu " (2)". Musim tanpa nomor memakai namanya sendiri.
- Route `farm-seasons`: daftar, detail, buat, ubah, tambah GH, keluarkan GH, tutup, buka.
- Aturan: satu GH hanya satu musim terbuka, nama unik, minimal satu GH, GH yang punya catatan tidak bisa dikeluarkan.
- Jalur lama `POST seasons`, `seasons/{id}/close|reopen` dan `PATCH seasons` tetap jalan untuk APK lama (diteruskan ke musim kebun bila anggotanya satu).

### Fase 2, backend keuangan (migration 26)

- Penjualan lintas GH: satu penjualan per musim kebun (`sales.farm_season_id`), baris membawa GH (`sale_lines.greenhouse_id`). Penjualan satu GH dan payload lama `season_id` tetap diterima.
- Bagian per GH dibulatkan HALF_UP **per penjualan per GH**, lalu dijumlahkan (`SaleShares`). Dipakai sama di kas Beranda, cash flow, grafik dan laporan.
- Lembar biaya standar per musim kebun (`season_cost_sheets.farm_season_id`).
- Laporan dan Excel per musim kebun: `reports/season-overview?farm_season_id=` atau `view=farm`, `reports/season-export?farm_season_id=<id|all>`, `farm-seasons/{id}/harvest-summary`.
- Tutup musim membuat **salinan beku** (`farm_season_archives`) dengan hash; `close-check` membaca peringatan sebelum tutup.
- Feed tingkat kebun (baris tanpa GH) hanya untuk pengelola dan hanya bila klien mengirim `farm_rows=1`.

### Fase 3, Android musim

- `feature/farmseason/`: model, aturan, repository dengan cache perangkat.
- Beranda per musim berjalan, Buat musim dua langkah, Tambah greenhouse, Halaman musim, Tutup/Buka kembali, Salinan beku dan unduh Excel-nya, Mulai semai di dalam musim.
- Sinkron: baris tingkat kebun disimpan dengan penanda `__farm__` (`FARM_SCOPE_GREENHOUSE`); hanya pengelola yang mengirim `farm_rows=1`.

### Fase 4, Android catat dan ringkasan

- Sheet Catat pengelola memilih musim dulu, lalu GH anggota musim itu.
- Form penjualan lintas GH: chip GH di setiap kartu buah, sisa stok per GH, ringkasan "Dari GHn", ganti GH sebuah baris, "Ganti musim". Penjualan lama tetap dikoreksi dengan cara lama.
- Keuangan per musim kebun (chip nama musim, TC, penjualan per GH, biaya standar, daftar penjualan, Excel). Offline: musim yang belum pernah dibuka meminta koneksi, tidak menampilkan nol.
- Layar baru Ringkasan panen per musim, dibuka dari Halaman musim.
- Riwayat pengelola: chip per musim.

## Beda dengan rencana (yang perlu diketahui)

**Keputusan pemilik:**
- `POST seasons` lama memberi akhiran " (2)", " (3)" pada nama musim kebun yang kembar, tidak menolak (1 Desember).
- Keuangan musim kebun **hanya menghitung GH aktif**. GH nonaktif tetap anggota dan tetap tampil di halaman musim, ringkasan panen dan close-check (1 Desember). Rencana menulis semua anggota.
- Keluarkan GH ada di menu tiga titik baris GH di Halaman musim, bukan di halaman GH (2 Desember).
- "Lewati langkah ini" di wizard dihapus, hanya "Nanti saja" (2 Desember).
- **Buka kembali musim memulihkan periode berjalan** yang diakhiri penutupan musim kebun itu sendiri (backend `521362c`, 2 Desember). Tidak dipulihkan untuk GH nonaktif, kelompok yang sudah nonaktif, GH yang sudah punya periode lain atau sudah masuk musim lain, dan penutupan lama lewat `seasons/{id}/close`.
- Mulai semai tidak ditawarkan untuk GH yang sudah punya kelompok aktif di musim terbukanya.

**Keputusan teknis selama pengerjaan:**
- Pembulatan per penjualan per GH (rencana: per GH), supaya angka lama per GH tidak bergeser.
- Penanda `farm_rows=1` untuk feed tingkat kebun tidak ada di rencana; ditambahkan supaya APK lama tetap sinkron.
- `season_closed` tetap HTTP 409 (rencana menulis 422).
- Kode galat tambahan `last_member`, `already_member`. Aksi audit memakai `farm_<aksi>` karena kolom `action` maksimal 20 karakter.
- Schema envelope bernama `contracts/v2/farm-season-operation.schema.json` dan `sale-operation.schema.json`; tidak ada folder `contracts/v2/schemas/`.
- `farm-seasons` `members[].groups` hanya memuat kelompok tanam aktif.
- Buat musim di Android tampil sebagai dialog layar penuh (seperti wizard GH), bukan destinasi form di shell.
- Fase 4: tautan "Ganti" di strip form panen tidak dibuat; tanpa musim berjalan, sheet Catat hanya menawarkan Biaya; sebelum daftar musim terbaca, sheet memakai pilihan GH lama dan penjualan tersimpan sebagai penjualan satu GH (server menerima); Keuangan tidak lagi membuka lembar biaya bernomor lama.

## Temuan penting selama pengerjaan (sudah diperbaiki)

Ini yang paling relevan untuk Fase 5, karena menyangkut data hasil migrasi:

1. **Musim hasil backfill tidak membawa `farm_season_id` ke HP.** Migration 25 mengisi `seasons.farm_season_id` lewat UPDATE biasa, tanpa versi baru dan tanpa baris feed. Akibatnya cache musim di HP tidak pernah tahu musim itu milik musim kebun mana. Pada database asli ini akan membuat form penjualan bilang tidak ada stok, chip Riwayat kosong, dan penjualan lama hilang dari daftar. Perbaikan Fase 4 (`4fce006`): `FarmMembership.enrich` di `android/.../feature/farmseason/RecordSeasonPick.kt` melengkapi baris musim dari `GET farm-seasons`. **Diuji hanya dengan fixture**, belum dengan data hasil migrasi sungguhan. Uji ini wajib di Fase 5 Task 4.
2. **Snapshot penjualan lama tidak membawa `farm_season_id` dan GH per baris** (`GET sales`, feed mengirim snapshot audit). Android memakai cadangan: musim kebun dari cache musim, GH baris dari `greenhouse_id` penjualan.
3. **Tampilan `?sequence=` tidak memuat penjualan lintas GH.** Klien baru wajib memakai `farm_season_id`.
4. **Pemulihan data server**: penjualan lintas GH tidak bisa ditinjau karena `RecoveryRepository.canReview` memeriksa GH yang terlihat. Kini memakai `canAccess` (helper store untuk catatan `__farm__`).
5. Fase 1: anggota ganda pada musim backfill berstatus campuran; audit per baris diperlukan supaya laporan musim tidak gagal `record_snapshot_missing`; nama musim backfill sempat tertimpa form Kelola lama.
6. Fase 3: insiden 2 Desember, tes UI tanpa `leaveApksInstalledAfterRun` meng-uninstall aplikasi di emulator dan data lokalnya hilang. Sejak itu semua jalan tes memakai penanda itu.
7. Uji backend nyata Fase 4: nama GH panjang menutupi nama varietas di kartu buah; chip kini maksimal 132 dp.

## Yang sengaja ditunda (belum dikerjakan)

Dari tinjauan akhir Fase 4, sepuluh temuan kecil (**sudah diperbaiki 2 Desember 2026** di branch `musim-kebun-perbaikan-fase-4`, lihat [bukti](FARM_SEASON_FASE_4_FIXES_EVIDENCE_20261202.md)):
1. Bila musim terpilih tidak punya GH aktif, Kegiatan/Panen di sheet Catat bisa jatuh ke GH terakhir dari musim lain (`ManagerSheets.kt`, `FinanceRoot.kt` `startRecord`).
2. Biaya dari sheet Catat hanya untuk GH di musim terpilih; GH di luar musim tidak bisa dicatat biayanya dari Catat.
3. "Catat penjualan" di Keuangan memakai musim terakhir, bukan chip yang sedang terlihat.
4. Warna legenda dan batang di Ringkasan panen tidak sama.
5. Warna batang penjualan per GH di Keuangan berubah dari warna lama (mockup hanya menandai angkanya).
6. Memindah kartu ke GH yang sudah punya kartu varietas dan kualitas sama menggabungkan keduanya lalu memunculkan galat umum "berulang".
7. Kartu "Butuh koneksi" musim lama tetap tampil sebentar saat chip lain dipilih.
8. Keanggotaan chip musim di Riwayat dihitung saat chip diketuk; kelompok baru baru muncul sesudah chip diketuk lagi.
9. `local_records.greenhouse_id` tidak ikut berubah bila penjualan dipindah GH dari perangkat lain.
10. Label GH di Ringkasan panen 56 dp, akan terpotong pada font 2,0.

Dari Fase 1 sampai 3: jalur lama (`mirrorLegacyStatus` dan kawan-kawan) tidak menulis audit `farm_season`; `publicRow` N+1 query; peta kirim ulang musim di Android hanya di memori (sesudah proses mati, kirim ulang memakai `operation_id` baru).

## Belum diuji

- Ponsel fisik dan TalkBack nyata (semua fase).
- Fase 4: mode gelap, font 2,0 dan lebar 360 dp untuk form penjualan dan Keuangan. Fase 3 sudah dicek di ketiganya.
- Data hasil migrasi sungguhan di Android (lihat temuan 1). Uji backend nyata Fase 4 dijalankan sebelum perbaikan itu, dan fixture-nya membuat musim lewat API, bukan lewat backfill.
- Migration 25/26 yang diulang sesudah gagal di tengah DDL.
- `FinanceEntryUiTest` penuh: 47 dari 78 gagal, 46 di antaranya sama persis dengan commit dasar Fase 3 (kegagalan lama, layar berubah sejak fase sebelumnya). Satu sisanya tidak stabil (batas waktu) dan lulus saat diulang. Jangan anggap ini regresi musim kebun tanpa membandingkan per tes.

## Angka tes terakhir (pembanding untuk Fase 5)

| Pemeriksaan | Hasil |
|---|---|
| Backend `./scripts/test-backend.ps1` (MySQL `inofarm_test`) | 377 tes, 11.079 assertion, lulus (akhir Fase 3; Fase 4 tidak mengubah backend) |
| `check-finance-contracts.py`, `check-finance-context.py` | lulus |
| Android `build-android.ps1` | JVM 328/328, lint 0 error / 20 warning |
| Tes UI emulator | `FarmSeasonUiTest` 44, `FinanceOverviewUiTest` 11, `FinanceAdminUiTest` 13, `FinanceLocalStoreTest` 35, semua lulus |
| Uji backend nyata | `FarmSeasonBackendDeviceTest` 9/9 (Fase 3), `FarmSeasonFinanceDeviceTest` 9/9 (Fase 4) |

Fixture uji nyata: `scripts/farm-season-device-fixture.php` dan `scripts/farm-season-finance-device-fixture.php` (`create`, `verify`, `cleanup`; menolak jalan bila bukan `inofarm_test`).

## Wajib diperhatikan di Fase 5

- **Berhenti dan minta persetujuan pemilik** sebelum backup dan sebelum `migrate` ke `inofarm_finance_local`. Persetujuan di fase lain tidak berlaku.
- Jangan pernah `migrate:fresh`, `migrate:reset`, `db:seed`, restore atau `local-database.ps1` pada `inofarm_finance_local` atau `inofarm_local`. Tes hanya di MySQL `inofarm_test`. Jangan jalankan PHPUnit bersamaan dengan tes perangkat.
- Sebelum uji perangkat terhadap backend nyata, baca `backend/.env.testing` dan pastikan `DB_DATABASE=inofarm_test`.
- Setiap `connectedDebugAndroidTest` wajib `-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true`. Jangan uninstall aplikasi; pasang dengan `adb install -r`. Emulator hanya `Inofarm_Botanical_API30`.
- Data asli yang diketahui: "GH UJI AUDIT" nonaktif memegang musim nomor 1 tanpa penjualan, dan dikecualikan oleh aturan GH aktif. GH uji coba lain punya nomor musim yang sama dengan GH1/GH2 dan akan masuk "Musim n" yang sama; pemilik memutuskan sesudah preflight (Fase 5 Task 2).
- Sesudah APK baru terpasang, HP pengelola memutar ulang feed dari awal satu kali (karena `farm_rows=1` mengubah kunci cakupan). Tunggu sinkron pertama selesai sebelum memeriksa layar musim.
- Efek sekali yang wajar sesudah migrate: hash sumber pratinjau laporan untuk lembar yang tertaut berubah; APK lama yang menyimpan lembar biaya dengan versi lama bisa mendapat 409 sekali; Excel "Semua musim" bisa membuat salinan lembar untuk musim lama yang berbagi nomor.
- Di Fase 5 Task 4, periksa khusus: musim berjalan hasil backfill muncul di sheet Catat, form penjualan menemukan stok, chip Riwayat musim itu berisi catatan, dan penjualan lama tampil di daftar penjualan musimnya.

## Aturan kerja pemilik yang berlaku

- Bahasa untuk pemilik: Indonesia, sederhana, tanpa em dash. UI: skill `impeccable` + `antislop`, bukan `ponytail`. Tidak ada laba, R/C, B/C, BEP atau TR di layar.
- Bagian layar yang tidak diberi keterangan "Berubah"/"Baru" di mockup tetap sama dengan aplikasi sekarang.
- Jangan push, force-push, merge ke `main` atau tambah dependency tanpa izin. Jangan ubah `JAVA_HOME`, SDK, `backend/.env` atau konfigurasi git global.
- Tanyakan bila ragu, jangan berasumsi.
