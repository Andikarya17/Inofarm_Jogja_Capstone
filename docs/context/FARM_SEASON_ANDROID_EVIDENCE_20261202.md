# Bukti musim kebun Fase 3 Android: Beranda, buat musim, halaman musim, tutup/buka, salinan beku (2 Desember 2026)

Branch `musim-kebun-android-musim`, dibuat dari branch Fase 2 `musim-kebun-backend-keuangan` (`26393ea`, Fase 1 dan 2 belum di-merge ke main). Commit `26393ea..6c835fd` (Task 1 sampai Task 8 dan gelombang perbaikan 2 Desember; satu commit backend `521362c` ikut di branch ini). Belum di-push, belum ada PR. Rencana: [Fase 3](../superpowers/plans/2026-11-30-musim-kebun-fase-3-android-musim.md). Spec: [musim kebun](../superpowers/specs/2026-11-30-musim-kebun-design.md). Mockup: [20 layar](../design/musim-kebun-mockup/README.md). Bukti backend: [Fase 2](MUSIM_KEBUN_FASE_2_EVIDENCE_20261201.md).

## Yang dikerjakan

- **Model, aturan dan repository** (`feature/farmseason/`): `FarmSeason`, `FarmSeasonRules` (nama, tanggal, pilihan GH, bagian Beranda, HSS), `FarmSeasonRepository` dengan cache perangkat. Kirim ulang isian yang sama memakai `operation_id` dan envelope yang sama; `entity_exists` pada buat musim dipulihkan dengan membaca musim yang tersimpan. Satu repository dipakai bersama dari `FinanceRuntime`.
- **Sinkronisasi**: baris feed tingkat kebun (tanpa GH) disimpan untuk pengelola saja dengan penanda `__farm__`; hanya pengelola yang mengirim `farm_rows=1`.
- **Beranda** (mockup Main, BerandaKosong): "Musim berjalan · n" dengan kartu per musim, baris per GH (varietas, "Semai 20 Okt · HSS n", kg, Mulai semai), "Belum ikut musim" dengan Masukkan, keadaan kosong dengan Buat musim, dan "Terakhir diperbarui" saat memakai salinan perangkat.
- **Buat musim dua langkah** (BuatMusim1, BuatMusim2) dan **Tambah greenhouse** (sheet).
- **Halaman musim** (DetailMusim, MusimTertutup): hero panen, pintasan, daftar GH, Ubah, Keluarkan GH lewat menu pilihan di baris GH, Tutup musim dengan peringatan close-check, Buka kembali, daftar salinan.
- **Salinan beku** (SalinanBeku) dan **Unduh Excel salinan ini** lewat pemilih lokasi Android.
- **Mulai semai di dalam musim** (MulaiSemai, WizardGH) dan pesan pekerja "Greenhouse ini belum masuk musim. Hubungi pengelola."
- **Navigasi (Task 8)**, `FinanceRoot.kt` dan `farmseason/FarmSeasonNav.kt`:
  - `FarmSeasonNav` menyimpan halaman musim, salinan, Buat musim (dengan GH terpilih) dan musim asal saat membuka halaman GH; tersimpan lewat `rememberSaveable` per sesi.
  - Halaman musim dan salinan tampil di tab Beranda di dalam shell (bar atas dengan panah kembali dan ikon ubah, tanpa dock). Destinasi `Page("farm-season")` dan `Page("farm-season-archive")` ikut transisi dan back prediktif seperti halaman GH.
  - Buat musim dibuka sebagai dialog layar penuh seperti wizard GH, dari Beranda maupun dari tombol "Buat musim baru" di wizard Mulai semai (GH itu sudah tercentang). Tombol itu kini tampil. Sesudah disimpan, halaman musim baru terbuka.
  - Masukkan di baris "Belum ikut musim": dengan satu musim berjalan langsung membuka sheet Tambah greenhouse dengan GH itu tercentang; dengan beberapa musim, pengelola memilih musimnya dulu.
  - Mulai semai di Beranda dan halaman musim membuka wizard. Membuka GH dari halaman musim lalu Kembali kembali ke halaman musim.
  - "Ringkasan panen" membuka Rekap panen yang ada, "Keuangan musim" membuka tab Keuangan (sampai Fase 4).
  - Setiap tulis musim (buat, ubah, keluarkan, tambah, tutup, buka, Masukkan, wizard) memuat ulang daftar musim Beranda dan manager-home, lalu sinkron.
  - Kembali sistem: salinan ke halaman musim, halaman musim ke Beranda, halaman GH ke Beranda (atau ke halaman musim bila dibuka dari sana). Ketuk ulang tab Beranda kembali ke akarnya.

## Gelombang perbaikan 2 Desember 2026 (review Task 8 dan keputusan pemilik)

- **Buka kembali memulihkan periode berjalan (backend, `521362c`)**: penutupan musim mengakhiri periode berjalan GH anggotanya. Kini membuka kembali mengembalikan kelompok yang sama, dibaca dari baris audit GH milik penutupan terakhir (`farm_close`, `before.running_group_id`), bila kelompok itu masih aktif di musim itu dan GH belum punya periode lain. Versi GH naik, satu feed `greenhouses` dan satu audit `farm_reopen` per GH. Penutupan lama satu anggota (`POST seasons/{id}/close`) tidak pernah mengakhiri periode, karena `RunningPeriod::guardMasterChange` menolaknya, jadi jalur buka lama tidak memulihkan apa pun. GH yang sudah masuk musim lain tetap ditolak `greenhouse_in_open_season` (tes lama tidak berubah). Ringkasan OpenAPI reopen diperbarui. Tes baru: `test_reopen_restores_the_running_period_the_close_ended`, `test_reopen_does_not_restore_a_group_that_was_deactivated_meanwhile`.
- **Mulai semai tidak ditawarkan untuk GH yang sudah semai (`172bda5`)**: `FarmSeasonRules.sownInOpenSeason` (kelompok aktif di musim terbuka GH, apa pun periode berjalannya). Kelola (daftar dan halaman pengaturan GH) memakai aturan itu; Beranda dan halaman musim sudah menyembunyikan Mulai semai untuk GH yang punya kelompok, kini dikunci dengan tes UI.
- **Keluarkan greenhouse pindah ke baris GH halaman musim (`172bda5`)**: tombol tiga titik "Pilihan untuk <GH>" dengan menu "Keluarkan dari musim", hanya untuk musim terbuka yang punya lebih dari satu GH. Dialog konfirmasi dan alasan penolakan server tetap. Bagian itu dihapus dari sheet Ubah musim. Halaman GH tidak diubah.
- **Halaman musim dimuat ulang sesudah wizard (`fac95c1`)**: halaman membaca ulang musimnya saat revisi musim kebun naik, jadi GH yang baru disemai lewat wizard langsung menampilkan varietasnya.
- **Kembali dari halaman GH yang dibuka dari Beranda (`fac95c1`)**: sebelumnya menutup aplikasi (bawaan sejak sebelum Fase 3), kini kembali ke Beranda (`BerandaPlace`). GH yang dibuka dari luar halaman musim melupakan halaman musim lama, sehingga Kembali tidak melompat ke halaman musim usang. Dicek juga di emulator dengan data nyata: GH A dibuka dari Beranda, `keyevent 4`, aplikasi tetap di Beranda.
- **Sisa temuan kecil (`64e0a94`)**: galat bentrok GH di Buat musim tampil di bar galat dan di bawah daftar GH (kunci `greenhouses`, ketuk bar menggulir ke daftar); bila daftar gagal dibaca ulang muncul "Daftar musim belum terbaca. Coba lagi."; checkbox ikut terkunci saat menyimpan; galat sheet Tambah greenhouse di atas tombol, di luar gulungan; label tombol bar bawah form ("Simpan dan selesai") boleh tiga baris di font besar dan berelipsis, tidak lagi terpotong.
- **Fixture uji nyata (`6c835fd`)**: cleanup juga menghapus baris feed tingkat kebun (musim, salinan, lembar dan baris biaya standar) dan gagal bila masih ada baris feed fixture.
- **Rencana Fase 4**: catatan helper `canAccess` untuk record tingkat kebun di jalur store dan repository, plus tes draf penjualan tingkat kebun.

## Gelombang akhir 2 Desember 2026 (review seluruh branch)

- **Anggota musim hanya memuat kelompok aktif (backend, `967774f`)**: `members[].groups` di `farm-seasons` kini hanya kelompok tanam aktif. Beranda dan halaman musim tidak lagi menganggap GH yang hanya punya kelompok nonaktif sebagai sudah semai; panen kelompok nonaktif tetap dihitung di `harvested_kg`. Android tidak berubah (membaca `groups[]`). Deskripsi OpenAPI `FarmSeasonMember.groups` diperbarui.
- **Buka kembali melewati GH nonaktif (backend, `967774f`)**: periode berjalan GH yang sekarang nonaktif tidak dipulihkan. Ringkasan OpenAPI reopen menyebutnya. Tes baru `test_reopen_does_not_restore_the_period_of_a_greenhouse_that_is_inactive_now`, dan tes jumlah penjualan kini juga memeriksa kelompok yang dinonaktifkan keluar dari `groups`. RED dengan baris service dikembalikan: 2 tes ini gagal.
- **Tes salinan beku tidak lagi bergantung pada urutan acak (`967774f`)**: `test_inactive_greenhouses_leave_farm_season_finance` gagal sekali-sekali karena dua baris satu penjualan punya `paid_at` dan `created_at` sama sehingga urutannya jatuh ke id acak. Pernyataannya kini tanpa urutan (`assertEqualsCanonicalizing`); kode tidak diubah.
- **Kelola menamai GH yang sudah semai (`e8ff2ad`)**: GH dengan kelompok aktif di musim terbukanya tetapi tanpa periode berjalan kini menampilkan varietas seperti Beranda: baris daftar "Yellow hami · 1 pekerja", pahlawan pengaturan GH "Yellow hami" dengan "semai <tanggal>", bukan "Belum mulai semai". Nama varietas dibaca dari daftar `varieties` (Kelola membaca satu daftar lagi secara paralel). Tata letak lain tidak berubah. Tangkapan di `outputs/musim-kebun-fase-3/final-wave/` (tidak di-commit).
- **Ingatan kirim ulang (`e8ff2ad`)**: KDoc `FarmSeasonRepository` diperbaiki (kirim ulang isi yang sama memakai `operation_id` dan amplop yang sama, isi berubah mendapat yang baru, amplop dibuang saat sukses atau 4xx). Amplop yang disimpan dibuang saat keluar (`clear()` di alur logout) dan saat generasi sesi berganti, sehingga sesi berikutnya tidak mengirim ulang amplop lama. Tes `newSessionDoesNotResendTheEnvelopeOfTheOldOne` (RED tanpa perbaikan: `operation_id` sama).
- **Batas tunggu `FarmSeasonUiTest` 15 detik** di semua `waitUntil` yang sebelumnya 5 detik.
- **Rencana Fase 5**: catatan runbook pemutaran ulang feed satu kali di HP pengelola, aturan pemulihan periode saat buka kembali, dan pemeriksaan `.env.testing` serta penanda `leaveApksInstalledAfterRun` sebelum uji perangkat.

## Hasil tes

| Pemeriksaan | Baseline (1 Desember, `26393ea`) | Sesudah Task 8 | Gelombang akhir |
|---|---|---|---|
| Backend `test-backend.ps1` (MySQL `inofarm_test`) | 374 tes, 11.039 assertion (Fase 2) | guard 4/4; 376 tes, 11.067 assertion, lulus | guard 4/4; 377 tes, 11.079 assertion, lulus |
| `check-finance-contracts.py` | lulus | lulus | lulus |
| `build-android.ps1` (assemble, JVM, lint) | JVM 276, lint 0 error / 20 peringatan | JVM 305/305, lint 0 error / 20 peringatan / 3 hint | JVM 305/305, lint 0 error / 20 peringatan / 3 hint |
| `ManagerNavigationTest` (JVM) | 6 | 14 (8 baru untuk navigasi musim dan Kembali) | 14 (bagian dari JVM 305) |
| `FarmSeasonUiTest` (emulator, fixture) | 0 (kelas baru), 36 di Task 7 | 39/39 | 40/40, tiga kali berturut-turut |
| `FinanceLocalStoreTest` (emulator) | 30/30 | 33/33 (3 tes baru Task 3) | tidak dijalankan ulang |
| `FinanceAdminUiTest` (emulator) | 11/11 | 11/11 | 13/13 (2 tes GH sudah semai) |
| `FinanceOverviewUiTest` (emulator) | 7/7 | 7/7 | tidak dijalankan ulang |
| `FarmSeasonBackendDeviceTest` (emulator, backend nyata) | tidak ada | 1/1, 9 langkah lulus | tidak dijalankan ulang (alur data tidak berubah) |

Semua jalankan `connectedDebugAndroidTest` memakai `-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true`; aplikasi tetap terpasang sesudahnya. Tes UI di atas memakai fixture `FinanceApi` di dalam tes, bukan database.

## Uji backend nyata

Emulator `Inofarm_Botanical_API30` terhadap Laravel nyata (`scripts/start-test-backend.ps1`, `artisan serve --env=testing` di 127.0.0.1:8001, aplikasi lewat `http://10.0.2.2:8001/api/v2/`) dan MySQL `inofarm_test`. `backend/.env.testing` diperiksa baca-saja lebih dulu (`DB_DATABASE=inofarm_test`). `inofarm_finance_local` tidak disentuh. PHPUnit tidak dijalankan selama uji perangkat.

Fixture sintetis `scripts/farm-season-device-fixture.php`:
- `create`: satu pengelola dan tiga GH aktif tanpa musim, email `...@example.invalid`, manifest privat di `tmp/` (diabaikan git).
- `verify`: baca-saja.
- `cleanup`: menghapus hanya baris milik pengelola dan GH fixture itu, dicari dari UUID manifest; menolak bila ada kegiatan atau panen tak terduga.

Tes `FarmSeasonBackendDeviceTest` (`-e devicePhase farm-season -e farmSeasonFixture <base64>`) menjalankan alur lewat layar aplikasi dan mencatat tiap langkah ke `files/evidence/farm-season-proof.json`:

| Langkah | Hasil | Bukti |
|---|---|---|
| 1. Masuk sebagai pengelola fixture | lulus | |
| 2. Buat musim "Musim perangkat c8651e" dengan GH A dan GH B; halaman musim terbuka | lulus (8,1 detik) | API: 2 anggota |
| 3. Kembali ke Beranda: kartu musim berisi GH A dan GH B, GH C di "Belum ikut musim" | lulus | `fs-real-beranda-card.png` |
| 4. Mulai semai GH A dari baris kartu (wizard di dalam musim, Golden 250 tanaman), Beranda menampilkan "Semai 2 Des · HSS 1" | lulus | `fs-real-mulai-semai.png`, `fs-real-beranda-after-semai.png` |
| 5. Masukkan GH C dari Beranda: sheet terbuka dengan GH C tercentang, Tambahkan | lulus | API: 3 anggota; hanya ada satu musim berjalan di `inofarm_test`, jadi pemilih musim tidak muncul |
| 6. Tutup musim: dialog menyebut "Panen belum ditandai selesai · GH A · 1 kelompok" dan "Periode berjalan GH A … akan diakhiri", lalu tetap bisa ditutup | lulus | `fs-real-close-dialog.png`, API: status `closed` |
| 7. Buka salinan beku dari halaman musim tertutup, unduh Excel lewat pemilih DocumentsUI | lulus | Dialog "Excel tersimpan: inofarm-arsip-musim-perangkat-c8651e-v3.xlsx"; isi unduhan diawali `PK` (3.397 byte) |
| 8. Buka kembali musim, halaman kembali "Berjalan" dengan Tutup musim, Kembali ke Beranda | lulus | `fs-real-page-reopened.png`, API: status `open` |
| 9. Sesudah dibuka kembali, periode berjalan GH A `ready` lagi (Golden) dan Kelola tidak menawarkan Mulai semai untuk GH A (GH B tetap ditawari) | lulus (jalan gelombang perbaikan) | `fs-real-kelola-after-reopen.png`, `manager-home?greenhouse_id=` |

`verify` di `inofarm_test` sesudah jalan Task 8: musim kebun `open` versi 4; 3 anggota `open` versi 3; 1 kelompok tanam; 1 arsip `closed_version` 3; `running_group_id` GH fixture kosong (periode diakhiri saat ditutup dan belum dipulihkan); audit `create`, `add_members`, `close`, `reopen`.

`verify` sesudah jalan gelombang perbaikan (fixture baru "Musim perangkat 6d9eaf"): sama, kecuali `running_group_id` terisi lagi untuk GH A (`running_group_set` 1). Kedua kali `cleanup` lalu hitungan baca-saja: 0 pengguna fixture, 0 musim "Musim perangkat", 0 GH fixture; cleanup kedua juga mencetak "change_feed rows left for this fixture: 0". Server uji dihentikan sesudah tiap jalan (port 8001 bebas). Kedua berkas Excel fixture (`inofarm-arsip-musim-perangkat-*.xlsx`) dihapus dari folder Download emulator; berkas lain di sana tidak disentuh.

Urutan langkah 7 dan 8 ditukar dari brief (salinan dulu, baru buka kembali): daftar "Salinan saat ditutup" hanya tampil selama musim tertutup (Task 6).

Percobaan sebelumnya, dicatat apa adanya:
- Jalan 1 berhenti di langkah 4. Teks "Semai 2 Des · HSS 1" sudah tampil (tangkapan layar gagal), tetapi pencocok tes mencari di pohon semantik tergabung; tes diubah ke `useUnmergedTree`. Fixture dibersihkan dan dibuat ulang.
- Jalan 2 berhenti saat masuk: sesi akun fixture yang sudah dihapus masih tersimpan di aplikasi. Tes kini menangani layar "Periksa akses akun".

Tangkapan layar uji nyata ada di `outputs/musim-kebun-fase-3/real/` (tidak di-commit).

## Pemeriksaan tampilan

Di emulator dengan data nyata `inofarm_test` sesudah tes di atas, tangkapan layar di `outputs/musim-kebun-fase-3/visual/` (tidak di-commit):
- Mode gelap (Kelola, Akun saya, Tampilan Gelap): `dark-beranda.png`, `dark-halaman-musim.png`, `dark-halaman-musim-bawah.png`. Kartu, chip, tile, hero dan bagian Tutup musim terbaca; tepi halaman musim di shell 16 dp, sama dengan Beranda.
- Font 2,0 dan 360 dp (`font_scale 2.0`, `wm density 480`): `font2-360-beranda-1..3.png`, `font2-360-halaman-musim-1..4.png`. Judul kartu dan baris GH membungkus, Buat musim dan Tambah greenhouse turun ke bawah judul, pintasan bertumpuk, judul bar atas berelipsis. Tidak ada teks terpotong tanpa elipsis atau tumpang tindih.
- Sesudahnya tema kembali Terang, `font_scale` 1,0, density 440 (dibaca ulang), akun fixture keluar.
- Kembali sistem dari halaman musim membawa ke Beranda (dicek dengan `adb shell input keyevent 4`); sesudah gelombang perbaikan juga dari halaman GH yang dibuka dari Beranda (`back-gh-page.png`, `back-after.png` di `outputs/musim-kebun-fase-3/real/`).

## Beda dengan rencana dan brief

- Buat musim tampil sebagai dialog layar penuh, bukan destinasi `Form("farm-season")` di shell. `CreateFarmSeasonScreen` menggambar insets dan tepi halamannya sendiri, sama seperti wizard GH. `FarmSeasonNav.destination` tetap bernilai `Form("farm-season")` (diuji), tetapi shell memakai `pageDestination` untuk transisinya.
- Masukkan di Beranda membuka sheet Tambah greenhouse dengan GH tercentang. Dengan beberapa musim berjalan, pemilih musim muncul dulu. `AddGreenhouseSheet` mendapat parameter `initial`.
- `FarmSeasonPage` mendapat parameter `onChanged` dan `revision`, dan halaman musim serta salinan tidak menambah tepi 16 dp lagi saat berada di shell (sebelumnya terhitung dua kali).
- Pilihan "mockup di atas brief" dari Task 4–7 (tercatat di ledger): kartu "belum masuk musim" di wizard dengan dua tombol; "Masukkan ke musim berjalan" memilih musim di dalam wizard; baris GH di luar musim mengikuti mockup, bukan kartu GH lama; "Ikut musim sejak" diganti "Musim mulai <tanggal>" karena tanggal ikut tidak ada di model; Keluarkan GH di sheet Ubah musim (kemudian dipindah ke baris GH atas keputusan pemilik); "Lewati langkah ini" dihapus dan diganti "Nanti saja" (disetujui pemilik).
- Kalimat petunjuk di bawah daftar GH halaman musim: kalimat pertama sama dengan mockup, kalimat kedua menyebut "tombol pilihan di barisnya", bukan "lewat halaman greenhouse itu", karena Keluarkan kini ada di baris GH dan halaman GH tidak diubah.
- Di Kelola, GH yang sudah semai tanpa periode berjalan tidak lagi berlabel "Belum mulai semai" di daftar, dan halaman pengaturannya tidak menampilkan tombol Mulai semai. Sejak gelombang akhir baris dan pahlawan pengaturan menampilkan varietasnya seperti Beranda.

## Batas

- Belum diuji di ponsel fisik, belum dengan TalkBack nyata.
- Emulator memakai GPU perangkat lunak (swiftshader): frame pertama halaman musim bisa 3–4 detik, tes menunggu lebih lama dari biasa.
- Peta kirim ulang di repository ada di memori: sesudah proses aplikasi mati, kirim ulang memakai `operation_id` baru (buat musim dipulihkan lewat `entity_exists`; tulis lain bisa mendapat `version_conflict`).
- Insiden 2 Desember: jalan tes UI sebelum penanda `leaveApksInstalledAfterRun` ditambahkan meng-uninstall aplikasi di emulator, sehingga data lokal aplikasi di emulator hilang. Sejak itu semua jalan memakai penanda tersebut.
- Jalur pemilih musim Masukkan (lebih dari satu musim berjalan) hanya diuji dengan fixture (`masukkanWithTwoRunningSeasonsAsksWhichSeasonFirst`); di `inofarm_test` hanya ada satu musim berjalan saat uji nyata.
- `FarmSeasonUiTest.closeDialogListsWarningsAndStillCloses` sekali gagal karena menunggu 5 detik halaman tertutup di swiftshader; batas tunggu dinaikkan ke 15 detik, lalu kelas lulus 39/39.
- Aturan "sudah semai" kini sama di Beranda, halaman musim dan Kelola: kelompok aktif di musim terbuka GH (server hanya mengirim kelompok aktif sejak gelombang akhir).
- Form Catat dan Keuangan masih memakai alur lama (pilih GH; Keuangan per nomor) sampai Fase 4.
- `inofarm_finance_local` belum dimigrasi (Fase 5).

## Keputusan pemilik (2 Desember 2026)

1. **Keluarkan GH** dipindah ke baris GH di halaman musim (menu pilihan), tidak di halaman GH. Selesai di `172bda5`.
2. **"Lewati langkah ini"** tetap dihapus; "Nanti saja" saja.
3. **Buka kembali memulihkan periode berjalan** yang diakhiri penutupan (backend `521362c`), dan Mulai semai tidak ditawarkan untuk GH yang sudah punya kelompok aktif di musim terbukanya (`172bda5`). Terbukti di uji nyata langkah 9.
