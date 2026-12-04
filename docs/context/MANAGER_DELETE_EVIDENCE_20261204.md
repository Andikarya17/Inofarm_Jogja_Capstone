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

## Pembersihan data asli (Task 14): selesai 4 Desember 2026

Persiapan (4 Desember, sebelum `--execute` ditahan pemilik):

- `backend/.env` menunjuk `inofarm_finance_local` (127.0.0.1:3307), `migrate:status --pending=1` kosong.
- Musim 1 berjalan, tanpa salinan beku, anggota GH1, GH2, GH3, Gh4, GH UJI AUDIT dan UJI Pemulihan WR 09 Nov; GH5 belum ikut musim; tidak ada musim kebun berstatus closed.
- Backup pertama: `outputs/hapus-data-pengelola-20261204/inofarm_finance_local-20261204-003228.sql`, 837.001 byte, 62 `CREATE TABLE`, SHA-256 `cf90d5bf98527074ecaf6157159a513489118b2d10daaf2aaee1586de4d04228`. Angka acuan: `sebelum.json` dan `acuan-sebelum.json` (Musim 1: FC Rp17.500.000, VC Rp5.000.000, TC Rp22.500.000, penjualan Rp350.000, 1 transaksi; kas Beranda Desember Rp0 masuk dan keluar).

Pelaksanaan atas perintah pemilik, 4 Desember 2026 (folder `outputs/hapus-data-pengelola-20261204-task14/`, tidak di-commit):

1. Backup baru tepat sebelum menulis: `inofarm_finance_local-20261204-005431.sql`, 837.001 byte, 62 `CREATE TABLE`, SHA-256 `4b4336b6877af0deac19a0809add285fb40c94a15cc6ff802d987d6c3b9987cb`. Isinya sama dengan backup pertama (hanya baris "Dump completed" yang berbeda) dan `sebelum.json` preflight identik, jadi angka acuan lama tetap berlaku.
2. `verifikasi-sebelum.json`: hash isi baris per tabel milik GH1 dan GH2 (27 tabel per GH), daftar musim kebun dan pemeriksaan 91 FK (orphan nol), dalam transaksi hanya-baca.
3. Dry run purge UJI Pemulihan WR 09 Nov sama dengan dry run 4 Desember. `--execute` (nama diketik) berhasil. Sesudahnya GH1/GH2 identik, orphan nol, Musim 1 tetap ada (`verifikasi-sesudah-purge.json`). Catatan: nama yang tidak cocok membuat GH dilewati tetapi perintah tetap keluar dengan kode 0 (diperbaiki kemudian, kini kode 1); input lewat pipe PowerShell tidak terbaca sebagai nama (tidak ada yang terhapus), lewat bash terbaca.
4. Pemilik login sebagai pengelola di `Inofarm_Botanical_API30` (APK branch ini, `artisan serve` di port 8000 terhadap `inofarm_finance_local`). Lewat Kelola: GH UJI AUDIT (sudah nonaktif) Hapus permanen; GH3 dan Gh4: Kosongkan tanam saat ini, Nonaktifkan (catatan uang "Biaya standar dan penjualan … tidak lagi dihitung di Keuangan Musim 1. Musim yang sudah selesai tetap menghitungnya." tampil), Hapus permanen; GH5 (tanpa musim, tanpa catatan uang): Nonaktifkan, Hapus permanen. Dialog menyebut "Kelompok tanam, keanggotaan di Musim 1 dan N bahan bawaannya ikut terhapus." Setiap hapus menutup halaman GH dan daftar Kelola berkurang satu.
5. Verifikasi hanya baca (`verifikasi-sesudah.json`, `sesudah.json`): greenhouse tersisa GH1 dan GH2; Musim 1 berjalan (versi 5, tanpa salinan beku) dengan anggota GH1 dan GH2; hash baris GH1 dan GH2 identik dengan sebelum; orphan FK nol dari 91 FK; 62 tabel; preflight Musim 1 penjualan Rp350.000 (1 transaksi), Layak 12,5 kg, Cacat 1,2 kg (13,7 kg, tanpa belum dinilai), biaya standar Rp4.500.000 per GH; `inofarm:finance-identities` sehat (200 identitas, 0 tabrakan). Aplikasi: Keuangan TC Rp9.000.000 untuk 2 GH (FC Rp7.000.000, VC Rp2.000.000), Beranda Musim 1 "2 greenhouse, 13,7 kg dipanen, Rp350.000 terjual", sheet Catat hanya GH1 dan GH2, Kelola "2 aktif" tanpa bagian nonaktif. Tangkapan layar `keuangan-sesudah.png` dan `beranda-sesudah.png`.

Temuan saat pelaksanaan (diperbaiki kemudian, lihat bagian berikut): halaman Nonaktifkan tidak memperbarui daftar periksa sesudah "Kosongkan tanam saat ini" (server sudah kosong; membuka ulang halaman menampilkan "Syarat sudah beres"), dan membuka/menutup halaman pengaturan GH berturut-turut sempat memicu 429 "Too Many Attempts" (Coba lagi berhasil sesudah jeda). Masalah lama halaman Nonaktifkan yang tidak kembali sendiri juga terlihat.

## Perbaikan tiga temuan pelaksanaan (4 Desember 2026, branch `perbaikan-temuan-pembersihan`)

| Temuan | Penyebab | Perbaikan | Bukti |
|---|---|---|---|
| Daftar periksa Nonaktifkan masih "Masih ada tanam saat ini" sesudah "Kosongkan" berhasil | Sesudah kosongkan, halaman dimuat ulang; bila muat ulang gagal (di emulator saat itu kena 429), galatnya ditimpa pesan "Tanam saat ini dikosongkan." dan data tanam lama tetap tampil | `AdminViewModel.clearPeriod` membuang data tanam lama sebelum muat ulang. Bila muat ulang gagal, pesan menjadi "Tanam saat ini sudah dikosongkan, tetapi halaman belum termuat ulang. …" dan halaman Nonaktifkan menampilkan "Coba lagi" (`deactivate-retry`) alih-alih daftar periksa basi | JVM dan lint; belum diulang di emulator karena butuh menulis data (GH yang tersisa di `inofarm_finance_local` hanya GH1 dan GH2 yang dipakai) |
| 429 "Too Many Attempts" saat membuka/menutup pengaturan GH berturut-turut | Satu halaman pengaturan membaca sekitar 15 daftar sekaligus; batas server 120 permintaan per menit per akun | Batas rute terautentikasi menjadi 600 per menit (`routes/api_v2.php`; login tetap 20). Android menulis 429 dalam bahasa aplikasi: "Terlalu banyak permintaan dalam waktu singkat. Tunggu N detik, lalu coba lagi." | `test_reading_several_settings_pages_in_a_minute_is_not_throttled` (135 baca), `UserMessageTest`. Emulator terhadap `inofarm_finance_local`, hanya baca: pengaturan GH1/GH2 dibuka-tutup 12 kali, semua termuat, tanpa 429; log server 238 permintaan di menit tersibuk |
| `inofarm:purge-greenhouse --execute` keluar dengan kode 0 walau GH dilewati karena nama tidak cocok | Nama yang tidak cocok hanya memberi peringatan | Perintah kini menulis "N greenhouse dilewati dan tidak dihapus." dan keluar dengan kode 1 | `test_execute_requires_typed_name` kini mengharapkan kode 1 |

Backend 433 tes / 12.199 assertion, JVM 346, lint 0 error / 19 warning. Masalah lama halaman Nonaktifkan yang tidak kembali sendiri sesudah sukses dan tombol terpotong di font 2,0 diperbaiki di bagian berikut.

## Halaman Nonaktifkan: kembali sendiri dan huruf besar (4 Desember 2026, branch `nonaktifkan-halaman-kembali`)

| Hal | Sebelum | Sesudah | Bukti |
|---|---|---|---|
| Kembali sesudah sukses | Server menonaktifkan GH ("Greenhouse dinonaktifkan."), halaman tetap di Nonaktifkan dengan "Selesaikan dulu yang ditandai". Tanda kirim di layar di-reset oleh efek yang mengamati pesan sebelum baris yang dimuat ulang terbaca | ViewModel menandai `deactivated` sesudah server menerima penonaktifan dari halaman itu; halaman membaca tanda itu sekali lalu kembali ke pengaturan GH. Nonaktifkan dari dialog hapus tidak memakai tanda ini | Emulator: terulang di GH A dengan APK main; dengan APK branch ini GH B dan GH C kembali ke pengaturan berstatus "Nonaktif". `FinanceAdminUiTest.turningAGreenhouseOffWaitsForTheRunningPeriodAndUsesTheFreshVersion` kini juga menunggu halaman pengaturan kembali |
| Tombol di font 2,0 | "Nonaktifkan" terpotong menjadi "Nonaktifk / an" | Di atas skala 1,3 Batal dan Nonaktifkan bertumpuk, masing-masing selebar layar; di skala normal tetap berdampingan | Emulator font 1,0 dan 2,0 pada GH C |
| Daftar periksa sesudah "Kosongkan tanam saat ini" | (Perbaikan PR #101) | Jalur normal: langsung "Syarat sudah beres" dan "Tidak ada tanam saat ini" | Emulator pada GH A dan GH B. Jalur muat ulang gagal ("Coba lagi") belum bisa dipicu di emulator |

Uji emulator `Inofarm_Botanical_API30` terhadap `artisan serve --env=testing` (`inofarm_test`) dengan fixture `farm-season-device-fixture.php` (akun pengelola sintetis, GH A–C) ditambah tanam berjalan di GH A dan GH B lewat `MasterService`. Sesudahnya SQL: ketiga GH `active=0`, `running_group_id` null; fixture dibersihkan (sisa change_feed 0). JVM 346, lint 0 error / 19 warning, `FinanceAdminUiTest` + `FinanceAdminTest` 27/27 lewat `am instrument` (aplikasi tidak di-uninstall). Backend tidak berubah.

## Belum diuji

Ponsel fisik, TalkBack, lebar 360 dp di emulator nyata (tes UI memakai `requiredWidth(360.dp)`), alur pembeli manual dengan backend nyata (dicakup tes UI), menyimpan catatan semprot dari form secara manual (payload diuji JVM, server diuji PHPUnit).
