# Bukti musim kebun Fase 4: catat, penjualan lintas GH, Keuangan, Ringkasan panen dan Riwayat per musim (2 Desember 2026)

Branch `musim-kebun-android-catat`, dibuat dari `musim-kebun-android-musim` (`021c119`, Fase 1 sampai 3 belum di-merge). Rencana: [Fase 4](../superpowers/plans/2026-11-30-musim-kebun-fase-4-android-catat-ringkasan.md). Dikerjakan langsung (tanpa subagent per task) atas pilihan pemilik, dengan satu tinjauan seluruh branch di akhir.

## Yang berubah

| Task | Commit | Isi |
|---|---|---|
| 1 | `7d48bd0` | Sheet Catat pengelola memilih musim dulu, lalu GH anggota musim itu. Tanpa musim berjalan: "Belum ada musim berjalan" dan tombol Buat musim. Strip form pengelola menyebut "Musim · GH". |
| 2 | `1588d3e` | Draf penjualan memakai `farm_season_id`, baris membawa GH. Stok dan pratinjau FIFO per GH. Penjualan lama tetap memakai `season_id`. Helper store `canAccess` untuk catatan tingkat kebun (`__farm__`). |
| 3 | `8dc33ed` | Form penjualan lintas GH: chip GH di kartu buah (bisa dipindah ke GH lain), "Sisa GHn", "Tambah buah lain" per GH, kartu "Dari GHn", Ringkasan per GH, "Ganti musim". Detail penjualan menyebut GH per baris. |
| 4 | `ee6ba48` | Keuangan per musim kebun (`season-overview?farm_season_id=` atau `view=farm`): chip nama musim, kartu TC, penjualan per GH dari baris, biaya standar per musim, daftar penjualan per musim, Excel per musim. Offline: musim yang belum pernah dibuka meminta koneksi. |
| 5 | `6705b93` | Layar baru Ringkasan panen per musim, dibuka dari Halaman musim. "Keuangan musim" membuka Keuangan pada musim itu. |
| 6 | `c550b90` | Riwayat pengelola: chip "Semua musim" dan per musim di atas chip jenis catatan. |
| 7 | (commit ini) | Batas lebar chip GH di kartu buah, tes perangkat backend nyata, fixture `scripts/farm-season-finance-device-fixture.php`, dokumen ini. |

## Hasil pemeriksaan

| Pemeriksaan | Hasil |
|---|---|
| `build-android.ps1` penuh | BUILD SUCCESSFUL, JVM 327/327 (dasar 305), lint 0 error / 20 warning / 2 hint |
| `FarmSeasonUiTest` | 44/44 |
| `FinanceOverviewUiTest` | 11/11 (7 lama disesuaikan ke bentuk musim kebun, 4 baru) |
| `FinanceAdminUiTest` | 13/13 |
| `FinanceLocalStoreTest` | 35/35 |
| `FinanceEntryUiTest` penuh | 47 gagal dari 78. Dibandingkan per tes dengan commit dasar `021c119` (46 gagal dari 76): 46 kegagalan sama persis. Satu tambahan, `workerHomeCardShowsLastMeasurementAndSaveMessageAfterRecording`, gagal karena batas waktu 10 detik lalu lulus dua kali saat diulang (tidak stabil, bukan regresi). Dua tes baru penjualan lulus. |
| `check-finance-context.py` | lulus (errors kosong) |

Semua tes emulator memakai `-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true`; aplikasi tidak pernah dihapus.

## Backend nyata (`inofarm_test`, emulator `Inofarm_Botanical_API30`)

`FarmSeasonFinanceDeviceTest` dengan fixture sintetis (1 pengelola, GH A dan GH B dalam satu musim kebun, panen Golden: GH A Layak 10 kg + Cacat 1 kg, GH B Layak 14,2 kg), dibuat lewat route API asli. `.env.testing` diperiksa mengarah ke `inofarm_test`. Semua 9 langkah lulus:

1. Masuk sebagai pengelola fixture.
2. Catat → sheet menanyakan musim lalu GH → Penjualan: Golden Layak GH A 8 kg dan GH B 10 kg, masing-masing Rp25.000/kg. Total di layar Rp450.000. Server menyimpan satu penjualan dengan `farm_season_id`, `greenhouse_id` kosong, total Rp450.000.
3. Form berikutnya menunjukkan sisa GH A 2 kg dan GH B 4,2 kg.
4. Keuangan musim itu: GH A Rp200.000, GH B Rp250.000. SQL `SUM(sale_lines.exact_amount)` per GH: GH A 200000, GH B 250000.
5. Unduh Excel lewat pemilih berkas: tersimpan `inofarm-keuangan-musim-uang-…-20261202.xlsx`. Isi berkas: sheet "Ringkasan per GH" GH A Rp200.000 (8 kg), GH B Rp250.000 (10 kg), total 450.000; sheet "Daftar penjualan" satu baris per baris buah dengan GH-nya.
6. Halaman musim → Ringkasan panen: total 25,2 kg.
7. Riwayat dengan chip musim itu: dua catatan panen tampil.
8. Koreksi: baris GH B dipindah ke GH A (Golden Layak juga ada di sana) dan bobotnya diubah ke 2 kg. Server: versi 2, `greenhouse_id` GH A, total Rp250.000, kedua baris di GH A.
9. Pembatalan: `record_state` cancelled. Audit penjualan: create, update, cancel.

Sesudahnya fixture dihapus (`change_feed rows left for this fixture: 0`), berkas Excel uji di folder Download emulator dihapus, dan backend uji di port 8001 dimatikan. Tangkapan layar ada di `outputs/fase4/` (tidak di-commit).

Temuan dari uji ini yang sudah diperbaiki: nama GH yang panjang di chip kartu buah mendorong nama varietas hingga tidak terbaca; chip kini paling lebar 132 dp dengan elipsis.

## Batas

- Belum ponsel fisik dan belum TalkBack nyata.
- Mode gelap, font 2,0 dan lebar 360 dp untuk form penjualan dan Keuangan belum dilihat di layar pada fase ini (rencana meminta). Tes UI fixture memakai lebar dan font bawaan.
- Langkah backend nyata menjalankan layar lewat tes instrumentasi. Pembukaan penjualan untuk koreksi dan pembatalan dipanggil lewat ViewModel, bukan ketukan di Riwayat (dua tes lama yang lewat Riwayat sudah gagal di commit dasar).
- Tangkapan layar tes fixture tidak bisa ditarik dari folder eksternal aplikasi di API 30. Perbandingan visual memakai tangkapan dari uji backend nyata.
- Tautan "Ganti" di strip form panen (mockup CatatPanen) tidak dibangun; pengelola menutup form dan membuka Catat lagi.
- Sebelum daftar musim kebun terbaca, sheet Catat memakai pilihan GH lama dan penjualan dibuka sebagai penjualan satu GH (payload lama, server tetap menerima).
- Lembar biaya bernomor lama tidak lagi dibuka dari Keuangan; Keuangan selalu membuka lembar musim kebun.
- Keputusan lain yang diambil saat pengerjaan tercatat di laporan akhir fase.

## Tinjauan akhir seluruh branch dan perbaikannya (`4fce006`)

Satu subagent meninjau seluruh branch. Hasilnya belum siap, dengan 1 temuan kritis, 1 penting dan 10 kecil. Dua yang pertama sudah diperbaiki:

- **Kritis:** musim yang dimasukkan ke musim kebun oleh migration 25 mendapat `farm_season_id` lewat UPDATE biasa, tanpa versi baru dan tanpa baris feed. Akibatnya baris musim itu di ponsel tidak pernah membawa `farm_season_id`. Pada database asli, untuk musim yang sedang berjalan:
  - form penjualan tidak menemukan stok, dan simpan gagal;
  - chip Riwayat kosong;
  - penjualan lama tidak muncul di daftar penjualan musim.

  Perbaikan: `FarmMembership.enrich` melengkapi baris musim dari daftar musim kebun (`GET farm-seasons`, anggota dengan `season_id`), baik untuk layar maupun untuk pemeriksaan sebelum simpan. Tes `FinanceEntryUiTest#saleWorksForSeasonsBackfilledIntoAFarmSeason` dijalankan dengan pengayaan dimatikan dan gagal (form tidak mengenali musimnya); dengan perbaikan, tes itu lulus. Ditambah tes JVM `FarmMembershipTest`.
- **Penting:** sesudah data server dipulihkan, penjualan lintas GH tidak bisa ditinjau, karena `RecoveryRepository.canReview` masih memeriksa `visibleGreenhouses`. Sekarang memakai `canAccess`. Tes `FinanceRecoveryTest#farmLevelSaleCanBeReviewedAfterRestore` gagal sebelum perbaikan dan lulus sesudahnya. `operatorBackupRequires…` di kelas yang sama juga gagal di commit dasar.

Sesudah perbaikan:

| Pemeriksaan | Hasil |
|---|---|
| Tes JVM | 328/328 |
| Lint | 0 error / 20 warning |
| Tes UI `FarmSeasonUiTest`, `FinanceOverviewUiTest`, `FinanceLocalStoreTest`, `FinanceAdminUiTest` | 103/103 |
| Tiga tes penjualan musim kebun | lulus |

Sepuluh temuan kecil dicatat untuk dikerjakan nanti dan dilaporkan ke pemilik.

Catatan: uji backend nyata di atas dijalankan sebelum perbaikan ini, dan fixture-nya membuat musim lewat API, jadi tidak menyentuh kasus backfill. Kasus backfill baru diuji dengan fixture UI. Uji pada data hasil migrasi menyusul di Fase 5.
