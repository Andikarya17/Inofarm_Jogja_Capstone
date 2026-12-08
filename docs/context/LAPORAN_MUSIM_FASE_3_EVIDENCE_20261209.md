# Bukti Fase 3: laporan musim dari salinan saat ditutup (KF-10)

Tanggal: 9 Desember 2026. Branch `laporan-musim-fase-3` dari `beli-aset-fase-2` (PR #106 belum di-merge; `github/main` tidak punya commit yang belum ada di branch ini). Worktree `D:/Semester 7/Capstone 2/inofarm-keuangan`. Spec [laporan musim Fase 3](../superpowers/specs/2026-12-09-laporan-musim-fase-3-design.md), [rencana 6 task](../superpowers/plans/2026-12-09-laporan-musim-fase-3.md), dikerjakan langsung tanpa subagent (superpowers:executing-plans). Tanpa migration. `inofarm_finance_local` tidak disentuh.

## Yang berubah

- **Backend.** `FarmSeasonArchive::spending` (hanya membaca) menulis `snapshot.spending` di setiap salinan baru: belanja per baris (`cost_allocations` otomatis aktif dari belanja aktif musim kebun itu, FC dulu, "Lainnya" paling akhir per kelas), per GH `spend`/`depreciation`/`assets_bought`, dan totalnya. Dibaca **sesudah** `SeasonDepreciation::onClose` dan sebelum `write`, di tutup musim kebun dan di tutup musim lama satu GH (`mirrorLegacyStatus`; `MasterService` sudah membuat penyusutan sebelum memanggilnya). Semua anggota dihitung, GH nonaktif juga. Aset dibeli dihitung per hari WIB dari `start_date` sampai hari tutup. Tidak masuk TC; `finance` salinan tidak berubah. Salinan lama tidak diisi ulang.
- **PDF laporan musim.** `GET farm-season-archives/{id}/pdf` (`FarmSeasonReportPdf`, Dompdf dengan opsi yang sama seperti ekspor lama, A4): judul, Biaya musim (biaya standar) dengan TC kebun = TC per GH × n GH, Penjualan per GH dan per tipe pembeli, Panen, Uang keluar nyata (bila ada), catatan/peringatan penutupan, kaki "Dari salinan saat ditutup · hash" + nomor halaman. Tanpa Laba, R/C, B/C, BEP, Penerimaan/TR. Nama `inofarm-laporan-<slug>-v<closed_version>.pdf`.
- **`copy_number`** di `GET farm-season-archives/{id}`: urutan salinan (1, 2, …) untuk teks "Salinan ke-n", karena `closed_version` adalah versi musim kebun (penutupan pertama = 2).
- **PDF evaluasi musim lama** (`report-exports/{id}/pdf`, `season_report`) tidak lagi mencetak L, R/C, B/C, BEP kuantitas, BEP harga, termasuk di lampiran. CSV dan snapshot tetap utuh. `ReportDocumentRenderer::VERSION = finance-snapshot-export-v2`.
- **Kontrak.** OpenAPI: path PDF, `spending` opsional di `FarmSeasonArchiveSnapshot`, `copy_number` di `FarmSeasonArchive`. `README.md`, `REPORT_EXPORT.md`, `SEASON_EVALUATION.md`.
- **Android.** Pintasan Beranda dan kartu Alat keuangan bernama **Laporan musim** dan membuka daftar baru (musim kebun berstatus selesai, terbaru dulu, TC kebun dari salinan terbaru, penjualan). Ketuk baris membuka salinan terbaru; tanpa salinan muncul pesan "Laporan untuk musim ini belum ada…". Halaman salinan berjudul Laporan musim dengan "Salinan ke-n", kartu **Uang keluar nyata** (bila salinan memuatnya), **Unduh PDF laporan** di atas **Unduh Excel**. Bagian salinan di Halaman musim berjudul Laporan musim. `SeasonReportScreen` lama tetap ada tanpa pintu masuk (Fase 5).

## Tes

| Pemeriksaan | Hasil |
|---|---|
| `scripts/test-backend.ps1` penuh | Guard 4/4; **522 tes / 13.740 assertion lulus** sesudah perbaikan tinjauan akhir (sebelumnya 521 / 13.728, dua kali). |
| `FarmSeasonClosingReportTest` (baru, 10 tes) | spending dengan penyusutan penutupan ini (Lainnya FC 50.000 lalu Nutrisi AB Mix VC 450.000; penyusutan 200.000; aset dibeli 2.000.000; GH1 275.000, GH2 225.000; TC tidak berubah), GH nonaktif tetap dihitung, belanja dibatalkan dan musim lain tidak, buka-tutup lagi tidak menggandakan penyusutan dan salinan 1 tetap (hash sama), jalur tutup lama punya spending, nol ditulis `"0.00"`, aset dibayar 06.00 WIB di hari mulai ikut, unduh PDF (200, `%PDF`, SHA-256, nama, pekerja 403, id asing 404), isi HTML tanpa kata rasio, escape teks dan lembar kosong "Belum diisi", `copy_number` 2 di salinan kedua, kg tanpa kualitas di kolom sendiri, bukan di bawah Cacat |
| `ReportDocumentRendererTest::test_season_report_pdf_drops_ratio_rows` | Fixture `season-report-public.json` tanpa R/C, B/C sederhana, BEP kuantitas, BEP harga, Surplus; TC tetap; investasi tetap NPV; CSV tetap memuat `/metrics/RC` |
| Tes lama disesuaikan | `FarmSeasonArchiveTest` (kunci `spending`, `copy_number`), `FinanceSeasonDepreciationTest::test_finance_numbers_unchanged` (membandingkan salinan tanpa `spending`, yang memang menampilkan penyusutan) |
| JVM Android | **382 lulus**, lint 0 error, `assembleDebug` dan kompilasi androidTest lulus. Baru: `FarmSeasonArchiveViewTest` (2), `SeasonReportListTest` (2), `SeasonExportTransportTest` +2 (path/MIME/nama PDF, nama aneh jatuh ke `inofarm-laporan.pdf`) |
| `check-finance-contracts.py` | Lulus (parity route dan OpenAPI) |
| `check-finance-context.py` | **Gagal, sama seperti sebelum branch ini**: empat tautan ke dokumen yang belum pernah di-commit (`WORKER_VISION_AUDIT_20261110.md`, `HANDOFF_RECORDING_REWORK_20261117.md`, `MASTER_PROMPT_WORKER_ALIGNMENT.md`, `RUN_WORKER_ALIGNMENT.md`; berkasnya hanya ada untracked di folder utama). Tidak diperbaiki di sini. |

## Emulator terhadap Laravel nyata dan `inofarm_test`

Emulator `Inofarm_Botanical_API30` (`-gpu swiftshader_indirect`), mode terang, APK debug branch ini. Laravel `php -S` dari `backend/public` di port 8000 dengan `DB_DATABASE=inofarm_test` (penjaga `TestDatabaseGuard` menolak skrip fixture tanpa env itu, karena `.env` menunjuk `inofarm_finance_local`). Fixture sintetis [`scripts/report-device-fixture.php`](../../scripts/report-device-fixture.php): satu pengelola, GH A dan B dalam musim kebun yang mulai seminggu lalu (GH C tanpa musim), lembar biaya terisi (FC 3.500.000, VC 1.500.000 per GH), belanja Nutrisi AB Mix 450.000 Semua GH dan Plastik mulsa FC 50.000 di A, satu aset Rp1.000.000 di A, lalu musim ditutup lewat API. Fixture dihapus sesudah uji (`change_feed` sisa 0).

| Skenario | Layar | SQL / berkas |
|---|---|---|
| Beranda → Laporan musim | Daftar satu musim: "Ditutup 9 Des 2026, 01.10 WIB", "TC kebun Rp10.000.000 · Penjualan Rp0" | `snapshot.finance.cost_sheet.farm.tc` 10000000.00 |
| Buka laporan | "Laporan musim", subjudul nama · Salinan ke-1 · tanggal; Biaya standar TC musim Rp10.000.000; Uang keluar nyata: Plastik mulsa · FC Rp50.000, Nutrisi AB Mix · VC Rp450.000, Total belanja Rp500.000, lalu Penyusutan Rp100.000, Aset dibeli Rp1.000.000 | `sum(cost_allocations)` 500000.00, `sum(depreciation_allocations)` 100000.00, `spending.totals` sama |
| Unduh PDF laporan | Pemilih simpan Android dengan `inofarm-laporan-musim-laporan-…-v2.pdf`, lalu "Unduh PDF · PDF tersimpan" | Berkas 26 KB, `%PDF`, 2 halaman; isi = layar = SQL, kaki hash = 8 karakter `snapshot_hash` |
| Unduh Excel | "Unduh Excel · Excel tersimpan: inofarm-arsip-…-v2.xlsx" | berkas 3,4 KB di Download |
| Font 2,0 dan 360 dp | Baris daftar dan kartu Uang keluar nyata membungkus tanpa terpotong; angka utuh | — |

Temuan uji layar yang langsung diperbaiki (commit `90a382c`): Penyusutan dan Aset dibeli semula di atas Total belanja sehingga Rp500.000 terlihat tidak cocok dengan baris di atasnya (kini di bawah garis total); "Salinan ke-n" terpotong di bar atas (kini sebelum tanggal); dua tabel berturutan di PDF menempel (kini berjarak). Tinjauan akhir menemukan kg panen tanpa kualitas tercetak di kolom Cacat pada PDF; kini kolom sendiri "Kualitas tidak tercatat" bila ada.

## Batas

- Halaman musim → bagian "Laporan musim" hanya terkompilasi dan tidak dilihat di emulator. Beranda tanpa musim berjalan tidak menampilkan musim yang sudah selesai, jadi halaman itu tidak tercapai dengan fixture ini.
- Instrumentasi tidak dijalankan. `FinanceEntryUiTest` (walk Alat keuangan) dan `FinanceSeasonReportBackendDeviceTest` (membuka evaluasi lama lewat ViewModel) disesuaikan dan terkompilasi, tetapi belum dijalankan di perangkat.
- Belum diuji di ponsel fisik, TalkBack, atau mode gelap.
- Salinan lama di `inofarm_finance_local` tidak memiliki `spending`, sehingga kartu dan bagian PDF Uang keluar nyata tidak muncul untuk salinan itu sampai musimnya ditutup lagi.
- Di tengah uji emulator, PHPUnit (`RefreshDatabase`) sempat dijalankan dan mengosongkan `inofarm_test` sehingga fixture hilang. Fixture dibuat ulang, lalu uji diulang. Hanya database uji yang terdampak.
- Kembali dari daftar Laporan musim yang dibuka dari Alat keuangan mendarat di Beranda, bukan di Keuangan.
- `SeasonReportScreen`, route `season-reports` dan PDF evaluasi lama tetap ada sampai Fase 5.
