# Bukti hapus data pengelola, 2–4 Desember 2026

Branch `hapus-data-pengelola` di atas `main` `ec3a357`. Rujukan: [spec](../superpowers/specs/2026-11-29-hapus-data-pengelola-design.md), [rencana](../superpowers/plans/2026-11-29-hapus-data-pengelola.md), [master prompt](MASTER_PROMPT_HAPUS_DATA_PENGELOLA_20261202.md). Tanpa migration baru (tetap 62 tabel, 31 migration).

## Yang dibangun

| Bagian | Isi | Commit |
|---|---|---|
| Server | `POST {resource}/{id}/delete` untuk kelompok tanam, varietas, bahan, satuan, grade, kategori biaya, penugasan, jadwal, target; ditolak 409 `in_use` dengan `reasons: [{kind, count}]`, termasuk rujukan oleh catatan yang dibatalkan | `99a2140` |
| Server | `POST greenhouses/{id}/delete` hanya untuk GH nonaktif tanpa catatan; kelompok kosong, keanggotaan musim, master bawaan, penugasan dan feed GH ikut terhapus; musim kebun terdampak naik versi dan terbit ulang di feed tingkat kebun; anggota terakhir (`last_member_of_farm_season`) dan anggota musim yang sudah ditutup (`member_of_closed_farm_season`, juga musim kebun berstatus closed tanpa salinan beku) ditolak | `f98ce77`, `18a1b90` |
| Server | `POST farm-seasons/{id}/delete` untuk musim kebun yang belum pernah ditutup dan belum dipakai | `21d0b78` |
| Server | `PATCH customers/{id}` dan `POST customers/{id}/delete`; `GET customers?include_inactive=1`; `POST users/{id}/delete` dan `deletable` di daftar akun | `d3aa286` |
| Server | `unit_name` (mL/L/gram) juga untuk dosis semprot | `a602d39` |
| Server | `php artisan inofarm:purge-greenhouse {id*} [--execute] [--include-finance]` | `b84862b`, `18a1b90` |
| Kontrak | OpenAPI 150 path/200 operasi, `DeleteReceipt`, `CustomerReceipt`, alasan `{kind, count}`, `Error.current_data` | `84d00fe` |
| Android | `DeleteOutcome`, panggilan hapus, pembersihan cache GH yang keluar dari scope | `4ab05b3` |
| Android | `FarmDangerDialog`, Hapus di sheet master, Hapus permanen GH nonaktif, catatan uang di halaman Nonaktifkan, pilih-banyak bahan | `3854e57` |
| Android | GH nonaktif tidak tampil di kartu musim Beranda, Hapus musim di Halaman musim, label "(nonaktif)" di filter Riwayat | `e0287c9` |
| Android | Ubah/nonaktifkan/hapus pembeli, Hapus akun bila `deletable` | `3851a9c` |
| Android | Ikon mata Keuangan dihapus (biaya nyata selalu tampil, Catat selalu menawarkan Biaya), chip semprot mL/L/gram | `16b4aec` |
| Android | Halaman GH yang dihapus tertutup sendiri; saran penolakan sesuai alasan | `848be6f` |

Aturan uang tidak diubah: `SeasonOverview`, `SeasonExport`, `SeasonCostSheetService`, `SaleShares` dan kas Beranda tidak ada di diff. Musim kebun berjalan tetap menghitung GH aktif saja, musim selesai menghitung semua anggotanya.

## Hasil pemeriksaan (3–4 Desember 2026)

| Pemeriksaan | Baseline 3 Desember | Sesudah |
|---|---|---|
| Backend PHPUnit (`inofarm_test`) | 386 tes / 11.281 assertion | 430 tes / 12.050 assertion, lulus |
| JVM | 332 | 342, lulus |
| Lint | 0 error / 20 warning | 0 error / 19 warning |
| `FinanceLocalStoreTest` | 36/36 | 37/37 |
| `FarmSeasonUiTest` | 45/45 | 48/48 |
| `FinanceOverviewUiTest` | 13/13 | 13/13 |
| `FinanceAdminUiTest` + `FinanceAdminTest` | – | 27/27 |
| Kontrak, `OpenApiParityTest`, context check | lulus | lulus |

Instrumentasi di emulator `Inofarm_Botanical_API30` dengan fixture.

## Emulator terhadap Laravel nyata

`artisan serve --env=testing` di port 8000 (`inofarm_test`), APK branch ini dipasang dengan `adb install -r`, akun pengelola sintetis. Diperiksa: hapus bahan tak terpakai ("Salah ketik dihapus.", aktif 12 → 11), tolak bahan terpakai ("1 catatan semprot/nutrisi", Nonaktifkan saja), halaman Nonaktifkan dengan catatan uang, hapus GH nonaktif anggota musim, tolak anggota terakhir musim, hapus musim kosong, Keuangan tanpa ikon mata, sheet Catat selalu dengan Biaya, chip semprot mL/L/gram, dialog di font 2,0 dan mode gelap (keduanya dikembalikan). Tangkapan layar di `outputs/hapus-data-pengelola/` (tidak di-commit).

Temuan yang diperbaiki di branch ini: halaman GH yang sudah dihapus tetap terbuka (navigasi membaca `busy` dari state Compose yang tertinggal; tes fixture tidak mereproduksi, bukti dari emulator sebelum/sesudah); kalimat penolakan anggota musim keliru.

Temuan lama yang tidak diubah: halaman Nonaktifkan tidak kembali sendiri sesudah sukses (efek `state.message` mereset tanda kirim sebelum baris dimuat ulang); tombol "Nonaktifkan" terpotong di font 2,0.

## Tinjauan akhir

Peninjau terpisah atas seluruh branch: Critical 0, Important 2, Minor 5. Important 1 (musim kebun berstatus closed tanpa salinan beku tidak dilindungi) diperbaiki di `18a1b90` dengan dua tes. Important 2 (tombstone penjualan tingkat kebun di purge bukan baris lengkap) diturunkan ke minor karena `sales.greenhouse_id` null hanya untuk penjualan lintas GH yang selalu ditolak purge. Minor yang ditunda: salinan `local_records` GH yang dihapus tetap di HP sebagai `SCOPE_REVOKED` (tidak tampil); hapus kelompok kosong lewat master belum menerbitkan ulang musim kebunnya; purge berhenti di GH pertama yang gagal tanpa menyebut GH yang sudah terhapus.

Tinjauan kedua (4 Desember 2026), diperbaiki sebelum Task 14 karena audit purge dan Hapus di data asli bersifat permanen:

- Audit `farm_delete`/`farm_purge` musim kebun: `changes.before` kini dibaca sebelum keanggotaan dihapus, sehingga masih memuat GH yang dihapus (`test_farm_season_audit_before_still_names_the_deleted_greenhouse`).
- `POST farm-seasons/{id}/delete` menolak musim kebun berstatus closed tanpa salinan beku (dari sebelum migration 25) dengan kind `closed_farm_season`, sejalan dengan perlindungan Hapus GH di `18a1b90` (`test_closed_farm_season_without_archive_is_in_use`).
- Android: penolakan `running_group` menyarankan "Kosongkan dulu tanam saat ini di halaman greenhouse, lalu hapus lagi." alih-alih kalimat riwayat; 404 saat hapus (sudah dihapus dari HP lain) dianggap terhapus dan daftar dimuat ulang (`DeleteOutcomeTest`).

Kedua tes backend baru terbukti gagal dengan kode sebelumnya. Sesudah perbaikan: backend 432 tes / 12.064 assertion lulus, JVM 343 lulus, lint 0 error / 19 warning, kontrak dan context check lulus. Instrumentasi tidak dijalankan ulang (perubahan Android hanya di `DeleteOutcome`, tercakup tes JVM).

## Pembersihan data asli (Task 14): belum dijalankan

Langkah yang sudah dilakukan, semuanya tanpa menulis ke `inofarm_finance_local`:

- `backend/.env` menunjuk `inofarm_finance_local` (127.0.0.1:3307), `migrate:status --pending=1` kosong.
- Musim 1 berjalan, tanpa salinan beku, anggota GH1, GH2, GH3, Gh4, GH UJI AUDIT dan UJI Pemulihan WR 09 Nov; GH5 belum ikut musim; tidak ada musim kebun berstatus closed.
- Backup 4 Desember 2026: `outputs/hapus-data-pengelola-20261204/inofarm_finance_local-20261204-003228.sql`, 837.001 byte, 62 `CREATE TABLE`, SHA-256 `cf90d5bf98527074ecaf6157159a513489118b2d10daaf2aaee1586de4d04228`.
- Angka acuan sebelum: `sebelum.json` (preflight) dan `acuan-sebelum.json` di folder yang sama. Musim 1: FC Rp17.500.000, VC Rp5.000.000, TC Rp22.500.000, penjualan Rp350.000 (1 transaksi). Kas Beranda Desember Rp0 masuk, Rp0 keluar.
- Dry run purge UJI Pemulihan WR 09 Nov: 1 keanggotaan, 1 kelompok, 2 kegiatan (+2 snapshot), 1 panen dengan 2 rincian (+2 snapshot), 10 bahan, 1 varietas, 2 grade, 2 penugasan, 28 baris feed; tanpa keuangan; Musim 1 tetap dengan anggota lain.

Pemilik menahan `--execute` pada 4 Desember 2026. Sisa langkahnya (purge, Hapus GH UJI AUDIT, GH3, Gh4, GH5 di aplikasi oleh pemilik, lalu verifikasi orphan FK dan angka Musim 1: TC Rp9.000.000, penjualan Rp350.000, panen Layak 12,5 kg dan Cacat 1,2 kg) mengikuti rencana Task 14, masing-masing dengan "ya" pemilik. Bila data asli berubah sebelum itu, backup dan angka acuan dibuat ulang.

## Belum diuji

Ponsel fisik, TalkBack, lebar 360 dp di emulator nyata (tes UI memakai `requiredWidth(360.dp)`), alur pembeli manual dengan backend nyata (dicakup tes UI), menyimpan catatan semprot dari form secara manual (payload diuji JVM, server diuji PHPUnit).
