# Perbaikan 10 temuan kecil Fase 4 musim kebun (2 Desember 2026)

Branch `musim-kebun-perbaikan-fase-4`, dibuat dari `main` `a812f93` (sesudah PR #96 di-merge). Sepuluh temuan kecil dari tinjauan akhir Fase 4 ([serah terima](HANDOFF_MUSIM_KEBUN_FASE_1_4_20261202.md), bagian "Yang sengaja ditunda") dikerjakan atas permintaan pemilik sebelum Fase 5. Hanya Android; backend, kontrak dan schema SQLite tidak berubah.

## Perubahan per temuan

| No | Temuan | Perbaikan | Bukti |
|---|---|---|---|
| 1 | Musim tanpa GH aktif: Kegiatan/Panen di sheet Catat jatuh ke GH terakhir dari musim lain | Sheet hanya menawarkan Biaya, dengan keterangan "<musim> belum punya greenhouse aktif…" (`RecordSeasonPick.choices`) | JVM `seasonWithoutActiveGreenhouseOffersOnlyCosts`; UI `recordSheetSeasonWithoutActiveGreenhouseOffersOnlyCosts` (gagal di kode lama, lulus sesudahnya) |
| 2 | Biaya dari sheet Catat hanya untuk GH di musim terpilih | Sesudah daftar musim terbaca, Biaya membuka "Pilih greenhouse" berisi semua GH aktif, dengan GH dari sheet ditandai | Kode saja (`FinanceRoot.startRecord`); belum diuji di layar |
| 3 | "Catat penjualan" di Keuangan memakai musim terakhir | Memakai musim pada chip yang terlihat; musim tertutup tidak lagi menawarkan tombol ini | UI `recordSaleUsesTheSeasonOnScreen`, `blankCostLinesShowBelumDiisiNotZero` (keduanya gagal di kode lama) |
| 4 | Warna legenda dan batang Ringkasan panen tidak sama | Cacat memakai `#DCC28C` di hero, batang dan legenda, sesuai mockup | Tangkapan `farm-harvest-summary.png` |
| 5 | Warna batang penjualan per GH di Keuangan berubah | Kembali ke amber lama (`FinanceChart.Partner`) | Tangkapan `finance-running-4.png` |
| 6 | Memindah kartu ke GH yang sudah punya kartu varietas + kualitas sama memunculkan galat "berulang" | Pindah ditolak dengan pesan "GH2 sudah punya kartu Golden Layak. Tambah beratnya di kartu itu, atau hapus kartu ini." (`SaleFormModel.moveConflict`) | JVM `movingCardOntoAnExistingCardOfThatGreenhouseIsRefused`; pesan di layar belum dilihat |
| 7 | Kartu "Butuh koneksi" musim lama tampil sebentar saat chip lain dipilih | Kartu langsung hilang begitu chip lain diketuk | UI `pickingAnotherSeasonDropsTheConnectionCardAtOnce` (gagal di kode lama) |
| 8 | Kelompok baru baru muncul di chip musim Riwayat sesudah chip diketuk lagi | Saringan dihitung ulang tiap kali musim/kelompok tersinkron (`HistorySeason.refreshed`, `HistoryViewModel.refreshSeason`) | JVM `pickedSeasonPicksUpGroupsSyncedAfterTheTap`; sambungan di `FinanceRoot` belum diuji di layar |
| 9 | `local_records.greenhouse_id` tidak ikut berubah bila penjualan dipindah GH dari perangkat lain | Salinan yang sudah diterima mengikuti GH baris feed, termasuk `__farm__` | Instrumentasi `acceptedRecordFollowsItsNewGreenhouseFromAnotherDevice` (gagal lalu lulus) |
| 10 | Label GH di Ringkasan panen 56 dp terpotong pada font 2,0 | Pada skala font di atas 1,3 nama GH ditaruh di atas batangnya | Kode saja; font 2,0 belum dilihat di layar |

## Hasil pemeriksaan

- JVM 331/331 (328 + 3 baru), lint 0 error / 20 warning (sama dengan sebelumnya).
- Emulator `Inofarm_Botanical_API30`, fixture, `leaveApksInstalledAfterRun=true`: `FinanceLocalStoreTest` 36/36, `FarmSeasonUiTest` 45/45, `FinanceOverviewUiTest` 13/13.
- Tes UI baru untuk temuan 1, 3 dan 7 dijalankan dulu terhadap kode lama (perubahan `src/main` di-stash): keempatnya gagal dengan alasan yang diharapkan, lalu lulus di kode baru.

## Batas

- Belum: backend nyata, ponsel fisik, TalkBack, mode gelap, font 2,0 untuk temuan 10, dan layar untuk temuan 2, 6, 8.
- Keputusan: Cacat `#DCC28C` di atas kartu terang kontrasnya rendah; mengikuti mockup, dan angka Layak/Cacat tetap tertulis di setiap kartu GH dan dibacakan TalkBack.
- Keputusan: Biaya tetap bisa dicatat saat musim terpilih tidak punya GH aktif, karena biaya tidak terikat musim.
