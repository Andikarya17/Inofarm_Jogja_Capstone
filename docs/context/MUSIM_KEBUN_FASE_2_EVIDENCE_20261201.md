# Bukti musim kebun Fase 2: penjualan lintas GH, laporan per musim kebun, salinan beku (1 Desember 2026)

Branch `musim-kebun-backend-keuangan`, dibuat dari branch Fase 1 `musim-kebun-backend` (`dfe6735`, belum di-merge ke main). 18 commit `3d22dab..6515e76`. Belum di-push, belum ada PR. Rencana: [Fase 2](../superpowers/plans/2026-11-30-musim-kebun-fase-2-backend-keuangan.md). Spec: [musim kebun](../superpowers/specs/2026-11-30-musim-kebun-design.md). Bukti Fase 1: [MUSIM_KEBUN_FASE_1_EVIDENCE_20261201.md](MUSIM_KEBUN_FASE_1_EVIDENCE_20261201.md).

## Yang dikerjakan

- **Migration 26** (`2026_12_01_000026_farm_season_finance.php`): `season_cost_sheets.farm_season_id` (unik) dan `sequence` nullable; `sales.farm_season_id`, `sales.greenhouse_id`/`season_id` nullable; `sale_lines.greenhouse_id`; `change_feed.greenhouse_id` nullable; tabel `farm_season_archives`. Prapemeriksaan baca-saja sebelum DDL, setiap langkah DDL dijaga supaya bisa diulang, backfill satu transaksi dan idempoten, `down()` menolak. FK dan index lama terbukti tetap ada sesudah kolom dijadikan nullable. Total penjualan per nomor musim sama dengan total per musim kebun sesudah backfill.
- **Biaya standar per musim kebun**: lembar ditautkan ke musim kebun. Selama Android masih memakai `?sequence=` (sampai Fase 4), laporan musim dan Keuangan membaca lembar yang sama: laporan memakai lembar musim kebun bila sudah tertaut, selain itu lembar bernomor seperti dulu. Membuka satu musim kebun membuat atau menautkan lembar bernomor dari anggota paling awal. Musim kebun kedua yang berbagi nomor mendapat salinan lembar bernomor itu, sehingga angkanya tidak berubah. Daftar tanpa filter tidak memuat lembar tanpa nomor (Android lama membaca `sequence` sebagai angka). Lembar terkunci bila musim kebun ditutup atau aturan per nomor lama berlaku. `sequence` bersama `farm_season_id` ditolak 422.
- **Penjualan lintas GH**: satu penjualan per musim kebun dengan baris dari beberapa GH, disimpan atomik (satu baris gagal membatalkan semuanya, alasan menyebut barisnya). Stok dipotong per GH (FIFO), koreksi yang memindahkan baris mengembalikan stok GH lama dan menerbitkan saldo panen di kedua GH. Penjualan satu GH tetap mengisi `greenhouse_id`/`season_id` seperti sebelumnya; payload lama `season_id` tetap diterima dengan hasil yang sama.
- **Bagian per GH** (`SaleShares`): dibulatkan HALF_UP sekali per penjualan per GH, lalu dijumlahkan, sehingga bagian penjualan satu GH sama dengan `total_amount`-nya. Dipakai sama di kas Beranda, cash flow, grafik pemasukan dan laporan musim.
- **Feed tingkat kebun**: revisi penjualan lintas GH terbit sebagai satu baris feed tanpa GH untuk pengelola saja. Baris itu hanya dikirim bila aplikasi meminta dengan `farm_rows=1`, jadi APK lama tetap sinkron. `sync/reconcile` menerima penjualan lintas GH milik pengelola.
- **Keuangan, Excel dan ringkasan panen per musim kebun**: `reports/season-overview?farm_season_id=|view=farm`, `reports/season-export?farm_season_id=<id>|all`, `farm-seasons/{id}/harvest-summary`. Daftar musim di overview hanya membaca (tidak membuat lembar); hanya musim yang dipilih yang memastikan lembarnya.
- **Hanya GH aktif (keputusan pemilik 1 Desember)**: TC kebun, penjualan, daftar GH dan jumlah GH lembar biaya per musim kebun hanya menghitung GH aktif, sama dengan Keuangan sekarang. GH nonaktif tetap anggota dan tetap tampil di halaman musim, ringkasan panen dan close-check. Tes membandingkan langsung `?sequence=1` dengan `?farm_season_id=` dengan satu GH nonaktif, dengan dan tanpa penjualan di GH itu.
- **Close-check dan salinan beku**: `farm-seasons/{id}/close-check` (baca saja), arsip ditulis di transaksi penutupan (lewat halaman musim kebun maupun route lama), `farm-seasons/{id}/archives`, `farm-season-archives/{id}` dan `/xlsx` yang dibangun hanya dari snapshot. Hash = CanonicalJson (kunci diurutkan), tetap cocok sesudah dibaca ulang dari kolom JSON MySQL. Tutup, buka lagi, koreksi penjualan, tutup lagi: arsip pertama tidak berubah, arsip kedua berisi angka baru.
- **Kontrak**: OpenAPI untuk semua route baru dan varian respons, schema envelope penjualan, uji bentuk respons nyata di `OpenApiParityTest`.

## Hasil tes

| Pemeriksaan | Baseline (Fase 1, `dfe6735`) | Sesudah (`6515e76`) |
|---|---|---|
| Backend `./scripts/test-backend.ps1` (MySQL `inofarm_test`) | 311 tes, 6.741 assertion | guard 4/4; 374 tes, 11.039 assertion, lulus |
| `check-finance-contracts.py` | lulus | lulus |
| `check-finance-context.py` | errors [] | errors [] |
| Android | JVM 276, lint 0 error | tidak diubah (tidak ada berkas Android di branch ini) |

## Beda dengan rencana

- Pembulatan bagian per GH: per penjualan per GH lalu dijumlahkan (rencana menulis "per GH"), supaya angka lama per GH tidak bergeser.
- `farm_rows=1` sebagai penanda opt-in feed tingkat kebun (tidak ada di rencana) dan rekonsiliasi penjualan lintas GH.
- Aturan pemilihan lembar biaya peralihan (lihat atas) dan daftar musim overview yang hanya membaca.
- GH nonaktif tidak dihitung di keuangan musim kebun (rencana: semua anggota).
- `season_closed` tetap HTTP 409 seperti sekarang (rencana menulis 422).
- Tes Excel memeriksa sel A3 (baris 1 judul, baris 2 header).
- Tidak ada folder `contracts/v2/schemas/`; schema di `openapi.json` dan `sale-operation.schema.json`.

## Belum diuji atau perlu diperhatikan

- `inofarm_finance_local` **belum** dimigrasi (Fase 5). Rencana Fase 5 kini memuat pemeriksaan sesudah migrate: lembar tanpa `farm_season_id`, FK/index/CHECK migration 25–26, dan perbandingan per nomor lama dengan musim kebun baru. Data sekarang: "GH UJI AUDIT" nonaktif memegang musim nomor 1 (tanpa penjualan), dikecualikan oleh aturan GH aktif.
- Efek sekali sesudah Fase 5: hash sumber pratinjau laporan untuk lembar yang tertaut berubah sekali; APK lama yang mengubah lembar dengan versi lama bisa mendapat 409 sekali; ekspor "semua" bisa membuat salinan lembar untuk musim lama yang berbagi nomor.
- Snapshot penjualan lama (`GET sales`, feed) tidak membawa `farm_season_id` dan GH per baris; Android Fase 4 wajib memakai cadangan yang tertulis di rencana Fase 4 dan OpenAPI.
- Tampilan `?sequence=` tidak memuat penjualan lintas GH; klien baru wajib memakai `farm_season_id` dan mengirim `farm_rows=1`.
- Total semua GH di cash flow dan Beranda bisa berbeda paling banyak Rp 0,01 per GH per penjualan lintas GH (pembulatan per GH).
- Belum ada Android (Fase 3–4), emulator atau ponsel.
