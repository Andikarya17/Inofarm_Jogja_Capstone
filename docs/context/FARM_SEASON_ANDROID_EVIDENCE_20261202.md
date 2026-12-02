# Bukti musim kebun Fase 3 Android: Beranda, buat musim, halaman musim, tutup/buka, salinan beku (2 Desember 2026)

Branch `musim-kebun-android-musim`, dibuat dari branch Fase 2 `musim-kebun-backend-keuangan` (`26393ea`, Fase 1 dan 2 belum di-merge ke main). Commit `4b51118..` sampai commit navigasi Task 8 (lihat `git log`). Belum di-push, belum ada PR. Rencana: [Fase 3](../superpowers/plans/2026-11-30-musim-kebun-fase-3-android-musim.md). Spec: [musim kebun](../superpowers/specs/2026-11-30-musim-kebun-design.md). Mockup: [20 layar](../design/musim-kebun-mockup/README.md). Bukti backend: [Fase 2](MUSIM_KEBUN_FASE_2_EVIDENCE_20261201.md).

## Yang dikerjakan

- **Model, aturan dan repository** (`feature/farmseason/`): `FarmSeason`, `FarmSeasonRules` (nama, tanggal, pilihan GH, bagian Beranda, HSS), `FarmSeasonRepository` dengan cache perangkat. Kirim ulang isian yang sama memakai `operation_id` dan envelope yang sama; `entity_exists` pada buat musim dipulihkan dengan membaca musim yang tersimpan. Satu repository dipakai bersama dari `FinanceRuntime`.
- **Sinkronisasi**: baris feed tingkat kebun (tanpa GH) disimpan untuk pengelola saja dengan penanda `__farm__`; hanya pengelola yang mengirim `farm_rows=1`.
- **Beranda** (mockup Main, BerandaKosong): "Musim berjalan · n" dengan kartu per musim, baris per GH (varietas, "Semai 20 Okt · HSS n", kg, Mulai semai), "Belum ikut musim" dengan Masukkan, keadaan kosong dengan Buat musim, dan "Terakhir diperbarui" saat memakai salinan perangkat.
- **Buat musim dua langkah** (BuatMusim1, BuatMusim2) dan **Tambah greenhouse** (sheet).
- **Halaman musim** (DetailMusim, MusimTertutup): hero panen, pintasan, daftar GH, Ubah, Keluarkan GH yang belum semai, Tutup musim dengan peringatan close-check, Buka kembali, daftar salinan.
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
  - Kembali sistem: salinan ke halaman musim, halaman musim ke Beranda. Ketuk ulang tab Beranda kembali ke akarnya.

## Hasil tes

| Pemeriksaan | Baseline (1 Desember, `26393ea`) | Sesudah Task 8 |
|---|---|---|
| `build-android.ps1` (assemble, JVM, lint) | JVM 276, lint 0 error / 20 peringatan | JVM 300/300, lint 0 error / 20 peringatan / 3 hint |
| `ManagerNavigationTest` (JVM) | 6 | 11 (5 baru untuk navigasi musim) |
| `FarmSeasonUiTest` (emulator, fixture) | 0 (kelas baru), 36 di Task 7 | 36/36 |
| `FinanceLocalStoreTest` (emulator) | 30/30 | 33/33 (3 tes baru Task 3) |
| `FinanceAdminUiTest` (emulator) | 11/11 | 11/11 |
| `FinanceOverviewUiTest` (emulator) | 7/7 | 7/7 |
| `FarmSeasonBackendDeviceTest` (emulator, backend nyata) | tidak ada | 1/1, 8 langkah lulus |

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

`verify` di `inofarm_test` sesudah tes: musim kebun `open` versi 4; 3 anggota `open` versi 3; 1 kelompok tanam; 1 arsip `closed_version` 3; `running_group_id` GH fixture kosong (periode diakhiri saat ditutup); audit `create`, `add_members`, `close`, `reopen`. Sesudah `cleanup`, hitungan baca-saja: 0 pengguna fixture, 0 musim "Musim perangkat", 0 GH fixture. Server uji dihentikan.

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
- Kembali sistem dari halaman musim membawa ke Beranda (dicek dengan `adb shell input keyevent 4`).

## Beda dengan rencana dan brief

- Buat musim tampil sebagai dialog layar penuh, bukan destinasi `Form("farm-season")` di shell. `CreateFarmSeasonScreen` menggambar insets dan tepi halamannya sendiri, sama seperti wizard GH. `FarmSeasonNav.destination` tetap bernilai `Form("farm-season")` (diuji), tetapi shell memakai `pageDestination` untuk transisinya.
- Masukkan di Beranda membuka sheet Tambah greenhouse dengan GH tercentang. Dengan beberapa musim berjalan, pemilih musim muncul dulu. `AddGreenhouseSheet` mendapat parameter `initial`.
- `FarmSeasonPage` mendapat parameter `onChanged`, dan halaman musim serta salinan tidak menambah tepi 16 dp lagi saat berada di shell (sebelumnya terhitung dua kali).
- Pilihan "mockup di atas brief" dari Task 4–7 (tercatat di ledger): kartu "belum masuk musim" di wizard dengan dua tombol; "Masukkan ke musim berjalan" memilih musim di dalam wizard; baris GH di luar musim mengikuti mockup, bukan kartu GH lama; "Ikut musim sejak" diganti "Musim mulai <tanggal>" karena tanggal ikut tidak ada di model; Keluarkan GH di sheet Ubah musim; "Lewati langkah ini" dihapus dan diganti "Nanti saja".

## Batas

- Belum diuji di ponsel fisik, belum dengan TalkBack nyata.
- Emulator memakai GPU perangkat lunak (swiftshader): frame pertama halaman musim bisa 3–4 detik, tes menunggu lebih lama dari biasa.
- Peta kirim ulang di repository ada di memori: sesudah proses aplikasi mati, kirim ulang memakai `operation_id` baru (buat musim dipulihkan lewat `entity_exists`; tulis lain bisa mendapat `version_conflict`).
- Insiden 2 Desember: jalan tes UI sebelum penanda `leaveApksInstalledAfterRun` ditambahkan meng-uninstall aplikasi di emulator, sehingga data lokal aplikasi di emulator hilang. Sejak itu semua jalan memakai penanda tersebut.
- Berkas `inofarm-arsip-musim-perangkat-c8651e-v3.xlsx` dari uji nyata tersimpan di folder Download emulator.
- Form Catat dan Keuangan masih memakai alur lama (pilih GH; Keuangan per nomor) sampai Fase 4.
- `inofarm_finance_local` belum dimigrasi (Fase 5).

## Pertanyaan untuk pemilik

1. **Keluarkan GH**: kini ada di sheet "Ubah musim" (ikon pensil). Catatan mockup menyebut "lewat halaman greenhouse itu", tetapi halaman GH tidak ada di daftar perubahan mockup. Tetap di sheet Ubah, atau dipindah ke halaman GH?
2. **"Lewati langkah ini"** di wizard Tambah greenhouse dihapus karena "Nanti saja" melakukan hal yang sama (catatan Berubah di mockup WizardGH). Setuju?
3. **Temuan baru dari uji nyata**: sesudah musim ditutup lalu dibuka kembali, periode berjalan GH tidak dipulihkan (server mengosongkan `running_group_id` saat menutup). Akibatnya Kelola menampilkan GH A "Belum mulai semai" dengan tombol Mulai semai, sedangkan Beranda dan halaman musim menampilkan "Golden · Semai 2 Des". Mulai semai dari Kelola di sini akan membuat kelompok tanam kedua. Perlu keputusan: pulihkan periode saat dibuka kembali (backend), atau Kelola membaca kelompok dari musim (Android, Fase 4)?
