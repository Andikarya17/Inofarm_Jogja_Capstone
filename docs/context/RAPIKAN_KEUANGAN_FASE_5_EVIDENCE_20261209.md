# Bukti Fase 5: rapikan tab Keuangan, 9 Desember 2026

Branch `rapikan-keuangan-fase-5` dari `main` `1ea4956`. [Spec](../superpowers/specs/2026-12-09-rapikan-keuangan-fase-5-design.md), [rencana](../superpowers/plans/2026-12-09-rapikan-keuangan-fase-5.md). Android saja: backend, kontrak, OpenAPI, migration dan database tidak berubah (`git diff 1ea4956 -- backend contracts` kosong). `inofarm_finance_local` tidak dibaca dan tidak ditulis.

## Yang berubah

- **Halaman utama Keuangan:** bagian baru "Laporan dan kelayakan" tepat di atas kartu Biaya nyata, dengan kartu Laporan musim dan Kelayakan kebun. `ResultCard` dipindah apa adanya ke `feature/financehome/FinanceShortcuts.kt` (label, detail, ikon, tag `report-open`/`investment-open` sama). Berdampingan sama tinggi; bertumpuk penuh lebar bila huruf > 1,3. Selalu tampil, juga saat belum ada musim, memuat atau offline.
- **Biaya nyata:** tombol Alat keuangan, lembar Alat keuangan (termasuk "Catat penjualan lunas", "Hitung hasil", "Pemeliharaan") dan `FinanceTool` dihapus. Catat pembayaran mengisi penuh baris. Catat penjualan tetap ada di kartu Penjualan dan tombol Catat.
- **Kelola:** bagian Pemeliharaan → Cadangan data di antara Data master dan Akun saya, hanya bila `LocalRecoveryActions` ada (judul tidak tampil sendirian). `RecoveryBackupButton` tidak diubah.
- **Kelayakan kebun:** alasan server dipetakan persis ke kalimat pengelola (`feasibilityReason`, tabel spec; teks tak dikenal → "Belum bisa dihitung dari data yang ada."). Kesimpulan baru `feasibilityConclusion`: "Dengan bunga {r}% per tahun, kas kebun (belum) menutup modal awal (NPV …). (Belum) layak dilihat dari NPV." `investmentConclusion` lama dan layar investasi lama tidak diubah.

## Hasil pemeriksaan

| Pemeriksaan | Hasil |
|---|---|
| `scripts/build-android.ps1` (assembleDebug, JVM, lint, assembleDebugAndroidTest) | lulus; JVM 396 tes, 0 gagal (392 + 4 baru); lint 0 error, 19 warning (2 di `FinanceRoot.kt`, baris lama) |
| `scripts/test-backend.ps1` | 532 tes, 14.421 assertion lulus |
| `scripts/check-finance-contracts.py` | lulus |

Tes JVM di `FarmFeasibilityViewTest`: baru `everyServerReasonHasItsSentence` (12 baris tabel + 2 teks tak dikenal), `positiveNpvIsLayak` (5,5%), `trailingZerosInRateAreDropped` ("6.00" → "6%"), `provisionalNpvSaysSo`. Tes Fase 4 yang memeriksa teks lama diperbarui: `showsTheFourIndicatorsWithTheSharedFormat` (alasan DPP dan kesimpulan baru, angka dari `FarmFormat.money`) dan `missingNpvHasNoConclusionAndNoAssetsExplainsWhy` ("Isi bunga per tahun dulu."). Tes K2 (modal Rp0) tetap lulus. Tes baru dilihat gagal lebih dulu (kompilasi: `feasibilityReason` belum ada).

## Instrumentasi (emulator `Inofarm_Botanical_API30`, mode terang, fixture)

Baseline `FinanceEntryUiTest` penuh dijalankan pada `e3306c2` (sebelum perubahan): 79 tes, **39 lulus, 37 gagal, 3 dilewati**. Sesudah perubahan, satu run penuh `FinanceEntryUiTest` + `FinanceRecoveryTest` + `FinanceOverviewUiTest`, lalu tiga tes yang baru gagal dijalankan ulang sesudah perbaikan helper:

| | Hasil |
|---|---|
| `FinanceEntryUiTest` | 40 lulus, 36 gagal, 3 dilewati (run penuh 37/39/3, lalu 3 tes di bawah lulus ulang) |
| Baru gagal dibanding baseline | **0** sesudah perbaikan helper |
| Baru lulus | `assetConflictReviewPreservesRawLocalNameAndOldOperation` |
| `FinanceOverviewUiTest` | 13/13 lulus |
| `FinanceRecoveryTest` | 7/8; `operatorBackupRequiresReasonAndConfirmationAndShowsBackupNotRestoreSuccess` juga gagal pada sumber `e3306c2` (dijalankan), tidak berkaitan dengan Fase 5 |
| `FinanceRecoveryUiBackendDeviceTest` | tidak dijalankan (butuh fixture recovery Laravel tersendiri); hanya terkompilasi |

Run penuh pertama memunculkan tiga tes baru gagal (`allocationOverSourceStopsInFormAndCorrectedAmountIsAccepted`, `financialOfflineDraftRecreationReceiptAllocationAndAuditKeepExactMoney`, `assetFormReviewRecreationAndAcceptedHistoryUseDedicatedFlow`), semuanya di `openFinanceLedger`. Sebabnya: kartu baru mendorong tombol "Buka riwayat biaya nyata" ke bawah; sesudah `performScrollToNode` tombol itu pas di tepi bawah, tertutup dock pengelola, sehingga ketukan sentuh mengenai dock. Gagal sama pada run ulang terpisah; lulus sesudah `openFinanceLedger` dan `openFinanceShortcut` mengklik lewat `SemanticsActions.OnClick`. Pengguna nyata tidak terkena: halaman punya padding bawah 112 dp sehingga tombol bisa digulir di atas dock (dilihat di emulator).

Dua tes yang disebut spec:
- `investmentWorkspaceRecreationAndLogoutKeepLatestIncompleteRawInput`: baseline gagal saat menunggu `investment-list` (kartu hilang). Kini `InvestmentViewModel.show(gh)` membuka layar lama, isian dan recreate lulus; tes berhenti di `logoutFromAccount` tengah tes, saat layar investasi lama terbuka. Tidak lagi gagal karena kartu atau lembar; langkah itu tidak diubah sesuai spec.
- `managerWalkthroughVisitsPickersScheduleToolsAndAdminWithoutSubmitting`: gagal di titik yang sama dengan baseline ("Akhiri periode berjalan" di daftar periode), sebelum bagian Keuangan/Kelola. Langkah baru belum tercapai di tes ini; jalur yang sama diperiksa manual di emulator (bagian berikut).

Tes instrumentasi yang diubah:
- `FinanceNavigationActions.kt`: `openFinanceTools`/`clickFinanceTool` diganti `openFinanceShortcut(tag)` dan `openRecoveryFromKelola()`; `openFinanceLedger` mengklik lewat aksi semantik.
- `FinanceEntryUiTest.kt`: langkah ±1000 (tidak ada `finance-tools`, `expense-new` tampil dan aktif, tangkapan `manager-finance-tools` dihapus); responsif ±1511 (`investment-open` di halaman Keuangan, tangkapan `tools-responsive` dan Back penutup lembar dihapus); walkthrough (tanpa `allocation-new`, `investment-open` → `farm-feasibility`, Cadangan dari Kelola, Back Laporan musim → `finance-home-list`); `assetHubRemainsScrollableWithFont200Percent`; dua panggilan `investment-open` → `InvestmentViewModel.show(gh)`.
- `FinanceRecoveryUiBackendDeviceTest.kt`: buka dari Kelola, sesudah Tutup memeriksa `recovery-open`.
- `FinanceOverviewUiTest.kt`: tujuh panggilan diberi `onSeasonReports={}`, `onFarmFeasibility={}` (parameter baru tanpa nilai bawaan).
- `FinanceRecoveryTest.kt`: tidak diubah (merender `RecoveryBackupButton` langsung).

## Emulator terhadap Laravel nyata

`Inofarm_Botanical_API30`, mode terang, APK debug branch ini. Laravel `php -S` dari `backend/public` dengan `DB_DATABASE=inofarm_test`; database dibuktikan dengan login JSON akun fixture (hanya ada di `inofarm_test`) lalu logout 204. Percobaan pertama dijalankan dari `backend/` dan router PHP membalas halaman galat dengan status 200; itu tidak dihitung sebagai bukti, server diulang dari folder yang benar. Fixture [`scripts/feasibility-device-fixture.php`](../../scripts/feasibility-device-fixture.php) dari Fase 4.

| Diperiksa | Hasil |
|---|---|
| Keuangan → gulir ke bawah | "Laporan dan kelayakan" dengan dua kartu berdampingan di atas Biaya nyata |
| Ketuk Laporan musim | daftar Musim 2 (TC kebun Rp8.000.000, penjualan Rp12.000.000) dan Musim 1 (Rp8.000.000, Rp9.000.000); Kembali → Beranda |
| Ketuk Kelayakan kebun | halaman Kelayakan; Kembali → Keuangan |
| Kelayakan tanpa bunga (5 tahun) | NPV "Belum bisa dihitung", "Isi bunga per tahun dulu."; IRR/PP "Ada tahun yang kasnya belum diketahui. Lihat Arus kas per tahun."; DPP "Isi bunga per tahun dulu." |
| Kelayakan 3 tahun, bunga 6, perkiraan 5.000.000 | NPV −Rp1.245.121,81, IRR 0%, PP 3 tahun, DPP "Modal belum kembali dalam jumlah tahun ini. Coba tambah jumlah tahun."; kesimpulan "Dengan bunga 6% per tahun, kas kebun belum menutup modal awal (NPV −Rp1.245.121,81). Belum layak dilihat dari NPV." Angka sama dengan bukti Fase 4 |
| Biaya nyata | tanpa Alat keuangan; Catat pembayaran penuh lebar |
| Kelola | Pemeliharaan → Cadangan data membuka dialog "Cadangan sistem" (akun fixture belum dikonfigurasi operator) |
| Huruf 2,0 dan 360 dp (`wm density 480`) | dua kartu bertumpuk penuh lebar, teks utuh; Catat pembayaran satu baris; Kelola rapi |

Sesudah uji: huruf dan density dikembalikan, fixture dihapus (`cleanup`, `inofarm_test` dibangun ulang), server dihentikan, emulator dimatikan. Tangkapan layar ada di `outputs/fase5/` (tidak di-commit).

## Batas dan hal yang perlu diputuskan

- Belum: ponsel fisik, TalkBack, mode gelap.
- Label "Waktu balik modal terdiskonto (DPP)" masih memuat kata "terdiskonto". Tujuan spec menyebut tidak ada lagi "diskonto", tetapi spec juga melarang mengubah teks di luar tabel. Keputusan pengguna 9 Desember 2026: dibiarkan seperti ini.
- Huruf 2,0: label empat tombol di kartu Biaya nyata terpotong ("Pemba…"). Bagian lama, tidak diubah.
- Baris Cadangan data di Kelola memakai `FarmActionRow` tanpa ubin ikon, berbeda dari baris Kelola lain. Spec melarang mengubah `RecoveryBackupButton`.
- `FinanceEntryUiTest` masih 36 gagal lama. 37 tes yang gagal di baseline `e3306c2`: `assetConflictReviewPreservesRawLocalNameAndOldOperation`, `attachmentPreviewProviderChecksBytesWriteModeAndLogout`, `attachmentReviewRemainsReachableAtLargeFontNarrowAndLandscape`, `attachmentUnknownPolicyKeepsEncryptedDraftAndPreventsQueue`, `conflictKeepLocalRequiresReasonAndManagerCanAuditAndCancel`, `conflictUseServerPreservesLocalCopyAndWorkerHasNoCancel`, `glassFrontendCapturesWorkerManagerAndPreservesDraftNavigation`, `harvestBalanceRejectionCanBeCorrectedAfterExplicitReview`, `harvestOwnCorrectionConflictUsesNewVersionAndRetainsLocalArchive`, `historyFilterShowsEmptyThenRestoresMatchingRecord`, `invalidHarvestDraftKeepsSaveReachableAtNarrowAndLandscapeLargeFont`, `investmentWorkspaceRecreationAndLogoutKeepLatestIncompleteRawInput`, `logoutDoesNotCreateAnUnchangedActivityCorrection`, `logoutDoesNotCreateAnUnchangedHarvestCorrection`, `logoutFlushesLatestInvalidFinancialInputWithoutCreatingAnOperation`, `longContextAndExpiredSessionKeepNavigationReachable`, `managerHomeFallsBackWhenSelectedGreenhouseIsRevoked`, `managerHomeOneTapFiltersRotationAndCachedSnapshot`, `managerRecordsObservationsAndEditsMeasurementTarget`, `managerSeasonCloseAndReopenUseReasonedVersionedQueue`, `managerWalkthroughVisitsPickersScheduleToolsAndAdminWithoutSubmitting`, `manualMeasurementAutosaveBackRecreationQueueAndDashboardKeepOnePair`, `narrowAndLandscapeAtTwoHundredPercentKeepSaveReachableWithKeyboard`, `navigationBackdropScrollFrameSample`, `offlineMultigradeHarvestRecreationReconnectManagerAuditAndCancel`, `offlineQueueRecreationReconnectAndManagerHistoryKeepHonestStatus`, `queueReviewOpensConflictedRecordAndBackReturnsToSameQueue`, `saleOfflineDraftRecreationExactTotalAndAuditUseDedicatedFlow`, `saleRejectedSourceReviewRetainsOldOperationAndRequiresNewExplicitCorrection`, `secondaryMenusReflowAndKeepSheetActionsReachable`, `themeMenuSwitchesLightAndDarkForBothRoles`, `twoFieldLoginHasAccessiblePasswordToggleAndHandlesMissingConfiguration`, `twoManualCardsKeepLegacyEcUnavailableAtNarrowLargeFont`, `workerAgendaDistinguishesRealizationsAndSkippedRecords`, `workerCorrectionHasNoReferenceChoiceAndUsesPlainButtons`, `workerNavigationHasTwoTabsRecordButtonAndUnsentSheet`, `workerScheduleEntryHasNoTypeChoice`. Sesudah Fase 5 yang pertama lulus; sisanya tetap gagal.
