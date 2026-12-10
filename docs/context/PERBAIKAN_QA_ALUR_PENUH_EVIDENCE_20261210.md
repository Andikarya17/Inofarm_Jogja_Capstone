# Perbaikan temuan QA alur penuh (10 Desember 2026)

Perbaikan temuan dari [QA alur penuh 10 Desember](QA_ALUR_PENUH_20261210.md), mengikuti [master prompt perbaikan](MASTER_PROMPT_PERBAIKAN_QA_ALUR_PENUH_20261210.md). Branch `perbaikan-qa-alur-penuh` dari `github/main` `040c48b` (PR #112 sudah di-merge). Di-push dan dibuat PR sesudah izin pemilik.

Tanpa migration. Semua tes dan uji emulator hanya di MySQL `inofarm_test`; `inofarm_finance_local` tidak disentuh (uji ulang I5/I6 di database asli menunggu izin pemilik, bagian 6).

## 1. Per temuan

| Temuan | Yang diubah | Commit | Tes baru |
|---|---|---|---|
| P1-2 lembar biaya musim baru | `SeasonCostSheetService` (musim kebun yang dibuat lewat aplikasi menyalin musim kebun sebelumnya menurut tanggal mulai, atau 7 baris kosong; sumber dicatat di audit pembuatan lembar), `SeasonOverview`, `SeasonReportSources`, `SeasonCostSheetController`; OpenAPI + `STANDARD_COSTS.md`; Android `StandardCostModel`, `StandardCostScreen`, `SeasonOverviewModel`, `FinanceOverviewScreen` | `6f61eff` | PHPUnit `test_new_farm_season_sheet_copies_the_previous_farm_season_by_start_date`; JVM `copied_sheet_names_its_source_until_saved`, `copiedSheetNoteComesFromServer` |
| P1-1 Kembali dari Biaya standar | `StandardCostScreen` memakai `rememberEntryCancel` (dialog `FarmDiscardDialog` yang sudah ada) untuk tombol sistem, panah dan Batal; `CostSheet.changedBy` | `8f239f3` | JVM `changed_only_when_an_amount_or_line_differs`; UI `StandardCostBackUiTest` (3 tes) |
| P2-3 sisa Cacat | `FarmSeasonHarvestSummary` (`unsold_defective_kg`), `FarmSeasonArchive` (close-check dan peringatan salinan baru memuat `defective_kg`), `FarmSeasonReportPdf`; OpenAPI + `contracts/v2/README.md`; Android `UnsoldStock`/`unsoldText` di dialog tutup, halaman musim, Ringkasan panen, halaman salinan | `f00a70e`, `60dd992` | PHPUnit `test_unsold_counts_cacat_in_close_check_archive_and_pdf`; JVM `unsoldCountsCacatWithItsParts` |
| P2-2 halaman GH sesudah musim ditutup | `ManagerHome::lastSeasonHarvest` (tanpa periode berjalan: panen musim terakhir yang ada panennya + `season_name`); OpenAPI + `MANAGER_HOME.md`; Android `harvestHeadline` | `b53df72` | PHPUnit `test_greenhouse_page_keeps_harvest_of_closed_season`; JVM `ManagerHomeHarvestTest` (3 tes) |
| P0-1 buka kembali musim selesai | Halaman salinan: baris "Buka halaman musim"; `FarmSeasonNav.fromArchive`/`openSeasonFromArchive`; Kembali dari halaman musim kembali ke salinan ("Kembali ke Laporan musim"); Kelola: Buka kembali musim kebun > 1 GH membuka halaman musim (tampilan tetap) | `ff3998d` | JVM `closedSeasonPageOpensFromItsCopyAndBackReturnsToTheCopy`; UI `archiveOpensItsSeasonPageAndNamesUnsoldCacat`, `archiveWithoutSeasonCallbackHasNoSeasonRow` |
| P2-8 tanggal semprot | `EntryDraft.sprayDate` bawaan = tanggal kegiatan; `withDate` menggeser tanggal semprot selama masih sama dengan tanggal kegiatan | `0e5a74d` | JVM `spray_date_follows_activity_date_until_picked` |
| Beli aset Semua GH | `AssetBuyOptions.splitNote`: "Dibagi rata ke N GH aktif: … Harga dan nilai sisa ikut dibagi." (urut nama); pilihan dan pembagian tidak berubah | `b4170e0` | JVM `semua_gh_note_names_every_greenhouse_by_name` |
| Dokumentasi | `CLAUDE.md`, `README.md`, `MASTER_PROMPT_QA_ALUR_PENUH_20261209.md`, bukti ini, fixture `scripts/qa-fix-device-fixture.php` | commit dokumen | - |

### Keputusan teknis P1-2 (pembeda musim baru dan hasil backfill)

- **Musim kebun dari aplikasi** = punya baris `audit_logs` `entity_type = farm_season`, `action = create` (ditulis `POST farm-seasons`). Backfill migration 25 dan jalur `POST seasons` lama (`createForLegacySeason`) tidak menulis baris itu, jadi tetap memakai aturan transisi lama (tautkan lembar nomor n, atau salin lembar n bila sudah dipegang musim kebun lain).
- Musim dari aplikasi masih boleh memakai lembar nomor 1 hanya bila lembar itu belum ada dan tidak ada musim kebun sebelumnya: hasilnya sama-sama 7 baris kosong. Pengecualian ini menjaga dua tes lama `FinanceStandardCostTest` tetap lulus tanpa diubah.
- Sumber salinan dicatat di `changes.source` audit pembuatan lembar (`farm_season_id`, `sheet_id`, `sheet_version`), tanpa kolom baru. `copied_from {farm_season_id, name}` dikirim di `season-cost-sheets` dan `selected.cost_sheet` season-overview hanya selama lembar masih versi 1 dan sumbernya berisi angka; selain itu kuncinya tidak ada. Salinan beku tidak memuatnya (hash dan isi laporan lama tidak berubah).
- Lembar yang sudah ada tidak disentuh (dibaca lebih dulu). Laporan per GH lama untuk musim dari aplikasi membaca lembar musim kebun yang sama dengan Keuangan.

### Keputusan teknis P2-3

Salinan beku lama tetap seperti tersimpan. Baris PDF dan layar salinan menulis rincian Layak/Cacat hanya bila `defective_kg` ada; salinan tanpa kunci itu tetap "GH · 45 kg buah belum terjual". Respons `harvest-summary` tanpa `unsold_defective_kg` (server lama) dibaca sebagai "tidak diketahui", bukan "Cacat 0 kg" (ditemukan oleh `FarmSeasonUiTest.summaryOpensFromSeasonPage`, diperbaiki di `60dd992`).

### Tes lama yang ikut berubah

- `FarmSeasonArchiveTest::test_close_check_lists_unfinished_and_unsold`: harapan `unsold` kini memuat `defective_kg` (perubahan kontrak yang diminta P2-3); helper `harvest` menerima kualitas.
- `FarmSeasonReportTest::test_harvest_summary_splits_quality_per_greenhouse_and_variety`: ditambah dua assertion `unsold_defective_kg`.
- Tes lain tidak diubah.

## 2. Angka tes

| Pemeriksaan | Sebelum (CLAUDE.md Fase 4/5) | Sesudah |
|---|---|---|
| Backend `./scripts/test-backend.ps1` | 532 tes | **535 tes / 14.508 assertion, OK**; guard 4/12 |
| JVM `:app:testDebugUnitTest` | 396 | **406, 0 gagal** |
| Lint `:app:lintDebug` | 0 error | **0 error**, 19 warning |
| `check-finance-contracts.py` | lulus | **lulus** |
| `check-finance-context.py` | lulus | **lulus** (errors kosong) |

Tes backend baru terbukti gagal tanpa perbaikan: `backend/app` di-stash, tiga tes baru dijalankan (3 gagal), stash dikembalikan. Tes JVM Android ditulis bersamaan dengan kodenya (gagal kompilasi tanpa fungsi baru), tidak dijalankan terpisah sebelum perbaikan.

Catatan lingkungan: MySQL proyek di 3307 mati di tengah run baseline pertama (log tanpa shutdown); dinyalakan ulang dengan argumen yang sama seperti `scripts/start-backend-for-studio.ps1` (tanpa Laravel, tanpa migrate). Run baseline pertama tidak dipakai.

## 3. Instrumentasi (emulator `Inofarm_Botanical_API30`, mode terang, fixture tiruan)

| Kelas | Hasil |
|---|---|
| `StandardCostBackUiTest` (baru) | 3/3 |
| `FarmSeasonUiTest` | 50 tes; run penuh: 49 lulus + `busyWriteLocksSheetsUntilServerAnswers` gagal karena `removeObserver must be called on the main thread` saat bottom sheet dibuang di teardown; tes itu lulus saat diulang sendiri |
| `FinanceOverviewUiTest` | lulus (run gabungan pertama, 66 tes, satu-satunya kegagalan adalah `summaryOpensFromSeasonPage` yang lalu diperbaiki di `60dd992` dan lulus) |
| `FinanceEntryUiTest` + `FinanceAdminUiTest` + `FinanceAdminTest` | 106 tes: 65 lulus, 38 gagal, 3 dilewati. 37 kegagalan ada di daftar baseline Fase 5; satu lagi `attachmentReasonFailedFlushRetainsSessionAndTextThroughRecreation` (time-out `readyNode` di alur lampiran) lulus saat diulang sendiri. **0 kegagalan baru yang konsisten.** |

Semua run memakai `-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true`.

## 4. Uji emulator terhadap Laravel nyata + `inofarm_test`

Laravel `php -S 127.0.0.1:8000` dari `backend/public` dengan `DB_DATABASE=inofarm_test`; database terbukti dengan login akun fixture yang hanya ada di `inofarm_test` (200). Fixture [`scripts/qa-fix-device-fixture.php`](../../scripts/qa-fix-device-fixture.php): satu pengelola sintetis, GH A dan B dalam "Musim QA" mulai 30 hari lalu (GH C tanpa musim), lembar biaya FC 3.500.000 + VC 1.500.000 per GH, aset Rp1.000.000 (sisa 200.000, 2 tahun) di A, panen A Layak 20 + Cacat 5 kg, B Layak 10 + Cacat 3 kg, penjualan Perorangan 2 kg Cacat A × Rp15.000, lalu musim ditutup lewat API.

| Langkah | Layar | SQL | Cocok |
|---|---|---|---|
| Beranda | Kas Desember Rp30.000 | penjualan 30.000 | ✅ |
| Laporan musim → salinan | baris "Buka halaman musim"; peringatan "GH A · 23 kg (Layak 20 kg, Cacat 3 kg) buah belum terjual", "GH B · 13 kg (Layak 10 kg, Cacat 3 kg)" | sisa A 20/3, B 10/3 | ✅ |
| Buka halaman musim | "Selesai", Buka kembali musim; Kembali → salinan (bukan Beranda) | - | ✅ |
| Buka kembali | "Berjalan", "36 kg belum terjual" | status open v3; penyusutan otomatis 1 baris Rp100.000 `cancelled` | ✅ |
| Tutup musim | close-check menyebut Layak/Cacat per GH | status closed v4; penyusutan otomatis **1 baris** Rp100.000 `active` (tidak dobel); Salinan ke-1 tetap (hash `1b4e8ede`), Salinan ke-2 baru (`ea2b79e9`) | ✅ |
| Salinan ke-2 → Kembali → Kembali | "Salinan ke-2" → halaman musim → "Salinan ke-1" → daftar Laporan musim | - | ✅ |
| Halaman GH A sesudah ditutup | "Riwayat panen 25 kg · 1 catatan panen · Musim QA …" | panen A 25 kg | ✅ |
| Buat musim baru (GH C, mulai hari ini) → Keuangan | "Disalin dari Musim QA …. Periksa angkanya sebelum dipakai." di Rincian biaya per GH; TC Rp5.000.000 | lembar baru `sequence` null, versi 1, `source.farm_season_id` = Musim QA | ✅ |
| Biaya standar: ubah Sewa tanah 1.200.000, Kembali | dialog "Buang isian ini?"; Lanjut mengisi menjaga 1.200.000; Kembali lagi → Buang → Keuangan Sewa tanah Rp1.000.000 | versi lembar tetap 1 | ✅ |
| Simpan lembar | "Biaya standar Musim Baru QA tersimpan untuk 1 GH."; keterangan salinan hilang | versi 2 | ✅ |
| Catat kegiatan GH C | tanggal kegiatan 08 → tanggal semprot 2026-12-08; semprot diubah ke 07, kegiatan ke 09 → semprot tetap 07; form dibuang tanpa simpan | tidak ada kegiatan | ✅ |
| Beli aset Semua GH | "Dibagi rata ke 3 GH aktif: GH A …, GH B …, GH C …. Harga dan nilai sisa ikut dibagi." | dibuang tanpa simpan | ✅ |
| Huruf 2,0 dan 360 dp (`font_scale 2.0`, `wm density 480`) | keterangan Semua GH dan baris "Buka halaman musim" membungkus tanpa terpotong | - | ✅ |

Fixture dibersihkan sesudahnya (`change_feed` sisa 0, manifest dihapus). Setelan font/density emulator dikembalikan, server dan emulator dimatikan.

## 5. Temuan baru

1. **Tombol "Lanjut mengisi" di `FarmDiscardDialog` terpotong ("Lanjut me…") pada huruf 2,0.** Komponen bersama yang sudah ada sebelumnya (`maxLines = 1`, dua tombol berdampingan); tidak diubah karena di luar cakupan dan mengubah tampilan semua form. Usul: tombol bertumpuk bila tidak muat.
2. Halaman GH punya tab Pengaturan di kode (`ManagerHomeScreen.kt`), tetapi di layar 411 dp tab itu berada di luar layar dan perlu digeser; laporan QA menyebut halaman GH "tidak punya bagian Pengaturan". CLAUDE.md kini menulis keduanya.

## 6. Uji ulang di database asli (bagian 5 master prompt)

**Dilewati atas keputusan pemilik (10 Desember 2026).** I5 dan I6 pada Musim Uji Alur Des 2026 di `inofarm_finance_local` tidak dijalankan; `inofarm_finance_local` tidak disentuh sama sekali dalam pekerjaan ini. Alur yang sama terbukti di emulator terhadap `inofarm_test` (bagian 4). Musim uji itu tetap selesai dengan Salinan ke-1.

## 7. Belum dikerjakan

- P2 di luar cakupan: P2-1 (daftar Biaya nyata tanpa "Untuk apa"), P2-4 (GH dua varietas tampil satu), P2-5 ("Terakhir: HST" mengikuti ketikan), P2-6 (nama varietas terpotong di kartu penjualan), P2-7 (PP/DPP dibulatkan 1 desimal), P2-9 (panah "Kembali ke Beranda" di Laporan musim dari Keuangan), P2-10 ("tercatat" hanya di layar Ubah).
- Semua P3: nama berkas `-v3`, label "Isian lama yang disimpan 1", urutan GH di Buat musim/Tambah greenhouse, kalimat wizard "Nanti saja", `sales.paid_at` WIB, uang keluar per GH di layar salinan, lembar musim tertutup masih menampilkan isian dan Simpan, wizard menugaskan pengelola, kalender Kelayakan tidak menerima ketikan.
- Ponsel fisik, TalkBack, mode gelap.
- Keterangan salinan di huruf 2,0 tidak dipotret (lembar uji sudah disimpan sebelum font diubah); komponennya `Notice` dan `Text` biasa yang membungkus.
