# Perbaikan 10 temuan kecil Fase 4 musim kebun (2 Desember 2026)

Branch `musim-kebun-perbaikan-fase-4`, dibuat dari `main` `a812f93` (sesudah PR #96 di-merge). Sepuluh temuan kecil dari tinjauan akhir Fase 4 ([serah terima](HANDOFF_MUSIM_KEBUN_FASE_1_4_20261202.md), bagian "Yang sengaja ditunda") dikerjakan atas permintaan pemilik sebelum Fase 5. Hanya Android; backend, kontrak dan schema SQLite tidak berubah.

## Perubahan per temuan

| No | Temuan | Perbaikan | Bukti |
|---|---|---|---|
| 1 | Musim tanpa GH aktif: Kegiatan/Panen di sheet Catat jatuh ke GH terakhir dari musim lain | Sheet hanya menawarkan Biaya, dengan keterangan "<musim> belum punya greenhouse aktif…" (`RecordSeasonPick.choices`) | JVM `seasonWithoutActiveGreenhouseOffersOnlyCosts`; UI `recordSheetSeasonWithoutActiveGreenhouseOffersOnlyCosts` (gagal di kode lama, lulus sesudahnya) |
| 2 | Biaya dari sheet Catat hanya untuk GH di musim terpilih | Sesudah daftar musim terbaca, Biaya membuka "Pilih greenhouse" berisi semua GH aktif, dengan GH dari sheet ditandai | Layar, backend nyata: Catat → Biaya membuka "Pilih greenhouse" dengan GH dari sheet ditandai |
| 3 | "Catat penjualan" di Keuangan memakai musim terakhir | Memakai musim pada chip yang terlihat; musim tertutup tidak lagi menawarkan tombol ini | UI `recordSaleUsesTheSeasonOnScreen`, `blankCostLinesShowBelumDiisiNotZero` (keduanya gagal di kode lama) |
| 4 | Warna legenda dan batang Ringkasan panen tidak sama | Cacat memakai `#DCC28C` di hero, batang dan legenda, sesuai mockup | Tangkapan `farm-harvest-summary.png` |
| 5 | Warna batang penjualan per GH di Keuangan berubah | Kembali ke amber lama (`FinanceChart.Partner`) | Tangkapan `finance-running-4.png` |
| 6 | Memindah kartu ke GH yang sudah punya kartu varietas + kualitas sama memunculkan galat "berulang" | Pindah ditolak dengan pesan "GH2 sudah punya kartu Golden Layak. Tambah beratnya di kartu itu, atau hapus kartu ini." (`SaleFormModel.moveConflict`) | JVM `movingCardOntoAnExistingCardOfThatGreenhouseIsRefused`; layar, backend nyata: kartu GH A tetap terpisah dan pesan tampil di bawah daftar buah |
| 7 | Kartu "Butuh koneksi" musim lama tampil sebentar saat chip lain dipilih | Kartu langsung hilang begitu chip lain diketuk | UI `pickingAnotherSeasonDropsTheConnectionCardAtOnce` (gagal di kode lama) |
| 8 | Kelompok baru baru muncul di chip musim Riwayat sesudah chip diketuk lagi | Saringan dihitung ulang tiap kali musim/kelompok tersinkron (`HistorySeason.refreshed`, `HistoryViewModel.refreshSeason`) | JVM `pickedSeasonPicksUpGroupsSyncedAfterTheTap`; layar, backend nyata: chip musim dipilih dulu, lalu GH baru dimasukkan ke musim, mulai semai dan dicatat; catatannya langsung tampil tanpa mengetuk chip lagi |
| 9 | `local_records.greenhouse_id` tidak ikut berubah bila penjualan dipindah GH dari perangkat lain | Salinan yang sudah diterima mengikuti GH baris feed, termasuk `__farm__` | Instrumentasi `acceptedRecordFollowsItsNewGreenhouseFromAnotherDevice` (gagal lalu lulus) |
| 10 | Label GH di Ringkasan panen 56 dp terpotong pada font 2,0 | Pada skala font di atas 1,3 nama GH ditaruh di atas batangnya | Layar, backend nyata, font 2,0: nama GH utuh; font 1,0 tidak berubah |

## Temuan tambahan saat cek layar

Pada font 2,0, kartu per GH di Ringkasan panen (label GH di kiri, angka di kanan) memeras teks sampai "panen berjalan" terpotong per huruf. Diperbaiki dengan aturan yang sama: pada skala font di atas 1,3 label GH ditaruh di atas angkanya. Dilihat ulang di layar pada font 2,0 dan 1,0.

## Cek layar terhadap backend nyata

Emulator `Inofarm_Botanical_API30`, APK debug branch ini (`adb install -r`), Laravel `artisan serve --env=testing` (`backend/.env.testing` dibaca dulu: `DB_DATABASE=inofarm_test`) di port 8000 karena alamat server bawaan debug tidak bisa diubah dari layar, fixture `scripts/farm-season-finance-device-fixture.php create` (2 GH, 1 musim, 2 panen). Login akun fixture; akun sebelumnya di emulator adalah akun sintetis tes UI ("Pengelola sintetis"). Form penjualan dibatalkan tanpa menyimpan. Untuk temuan 8 dibuat satu GH uji (`GH_uji_perbaikan`) lewat wizard dan satu kegiatan pengukuran, hanya di `inofarm_test`. Font emulator dinaikkan ke 2,0 lalu dikembalikan ke 1,0. Sesudahnya server uji dimatikan; cleanup fixture menolak karena GH uji ikut musimnya, jadi `inofarm_test` dibangun ulang oleh `test-backend.ps1` dan manifest fixture dihapus. `inofarm_finance_local` tidak disentuh. Tangkapan layar di `outputs/perbaikan-fase-4/` (tidak di-commit).

## Hasil pemeriksaan

- JVM 331/331 (328 + 3 baru), lint 0 error / 20 warning (sama dengan sebelumnya).
- Emulator `Inofarm_Botanical_API30`, fixture, `leaveApksInstalledAfterRun=true`: `FinanceLocalStoreTest` 36/36, `FarmSeasonUiTest` 45/45, `FinanceOverviewUiTest` 13/13.
- Tes UI baru untuk temuan 1, 3 dan 7 dijalankan dulu terhadap kode lama (perubahan `src/main` di-stash): keempatnya gagal dengan alasan yang diharapkan, lalu lulus di kode baru.

## Batas

- Belum: ponsel fisik, TalkBack, mode gelap. Temuan 1, 3 dan 7 diuji dengan fixture UI, bukan backend nyata. Temuan 2 hanya dilihat dengan GH yang semuanya ikut musim terpilih (database uji tidak punya GH aktif di luar musim).
- Keputusan: Cacat `#DCC28C` di atas kartu terang kontrasnya rendah; mengikuti mockup, dan angka Layak/Cacat tetap tertulis di setiap kartu GH dan dibacakan TalkBack.
- Keputusan: Biaya tetap bisa dicatat saat musim terpilih tidak punya GH aktif, karena biaya tidak terikat musim.
