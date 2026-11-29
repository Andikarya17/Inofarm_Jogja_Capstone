# Bukti upgrade visual pengelola dan dua fitur baru (29 November 2026)

Branch `upgrade-visual-pengelola` (dari `ui-pengelola-u1-u3`), rentang `e6e336e..50b2681`, belum di-push atau di-merge. Rencana: [docs/superpowers/plans/2026-11-29-manager-visual-upgrade.md](../superpowers/plans/2026-11-29-manager-visual-upgrade.md). Acuan tampilan: kanvas Claude Design "Inofarm UI upgrade mockup" (artboard per layar). Fitur baru mengikuti mockup terpisah "Inofarm fitur baru: Rekap panen dan Pengukuran".

## Yang berubah

| Fase | Isi | Commit |
|---|---|---|
| F0 fondasi | Tone Penjualan, latar `#E9EEDF`, kartu berbayang tanpa garis, hero dan strip konteks bergradasi, bagian form berstatus, isian/langkah/bar bawah | `aed46a7`..`0734a25` |
| F1 Beranda dan greenhouse | Beranda, detail GH, sheet Catat, Riwayat, detail catatan, Tanam saat ini, Rekap panen per kelompok, pola panen, wizard | `9a6bef0`..`6977fe6`, `9d21a5e` |
| F2 form | Kegiatan, panen, penjualan, pembayaran (kartu radio), aset/penyusutan, ringkasan langkah 2 | `131e43c`, `42f9bac`, `4d579af` |
| F3 Keuangan | Grafik penjualan per minggu, Biaya standar, Unduh Excel, Biaya nyata, Evaluasi musim, Analisis investasi | `045c817`, `8fa8c6d`, `de41849`, `839e225` |
| F4 Kelola | Pengaturan GH, orang dan akun, data master, harga perorangan, pembeli, penjualan musim | `963adea`, `260695b`, `d26c685` |
| F5 Cek catatan dan keadaan | Kotak masuk dan detail cek, Belum terkirim, lampiran, keadaan kosong, dialog Buang, snackbar | `ae6700c`, `eb5745e`, `a2afdb9` |
| Fitur baru | **Rekap panen semua kelompok** (Berjalan/Selesai/Semua, filter GH, total Layak/Cacat/Belum diklasifikasi) dari pintasan Beranda; **Dasbor pengukuran** EC/PPM sebelum dan sesudah inject per hari (7/14 hari) dari Riwayat → Pengukuran → Tren pengukuran dan tombol "Lihat tren EC" di halaman GH | `f69f8aa`, `50b2681` |

Palet tidak berubah; backend, API, kontrak dan schema SQLite tidak berubah. Rekap memanggil `planting-groups/{id}/harvest-progress` per kelompok (endpoint lama, N permintaan); dasbor hanya membaca cache perangkat.

## Aturan data fitur baru

- Dasbor: per hari WIB diambil bacaan terakhir tiap momen; bacaan tanpa momen (sebelum 20 Nov) masuk garis utama. Revisi bertanda Perlu diperbaiki tidak masuk grafik dan dihitung di catatan; pembatalan yang belum terkirim disembunyikan; koreksi yang belum terkirim tampil "Belum terkirim" (sama dengan kartu Beranda). Pita target hanya bila target EC/PPM kelompok berlaku. Status: N hari tanpa ukur (≥ 2 hari), dalam/di atas/di bawah target, atau target belum diatur.
- Rekap: kelompok aktif dari musim terbuka; capaian dari jumlah buah layak bila server bisa membandingkan, jika tidak dari kg; total BigDecimal tanpa pembulatan sebelum tampil.

## Pemeriksaan

| Hal | Hasil |
|---|---|
| Tes JVM (`build.sh`) | **276 lulus** (260 sebelum fitur; +7 `HarvestRecapTest`, +9 `MeasurementTrendTest`) |
| Lint | 0 error, 20 warning lama, tidak ada di berkas baru |
| `FinanceAdminUiTest`, `FinanceAdminTest`, `FinanceOverviewUiTest` (fixture, emulator API 30) | lulus semua setelah tiga assertion teks disesuaikan ke salinan mockup (`2 transaksi`, `Angka biaya dan penjualan apa adanya`) dan harga perorangan dijadikan satu teks `Rp34.000/kg` |
| `FinanceEntryUiTest` penuh | 49/76 gagal; 47 sama persis dengan baseline `e6e336e`; 2 sisanya (`attachmentReasonFailedFlush…`, `nutritionRunSaves…`) lulus saat dijalankan ulang (flaky: timeout dan galat internal Compose test) |
| Emulator + `inofarm_finance_local` (login pengelola1) | Rekap panen (7 kelompok, 22,75 kg = 12,5 layak + 1,2 cacat + 9,05 belum diklasifikasi), filter GH2 tetap sesudah kembali dari rincian, tab Selesai kosong; dasbor semua GH dan GH1/GH2 (14 hari, pengukuran 28 Nov yang dibatalkan tidak tampil); tanpa menyimpan data |
| Mode gelap, font 2,0, 360 dp | kedua layar baru terbaca; perbaikan: angka tab rekap disembunyikan di font besar, chip status turun ke bawah judul, segmen dasbor bertumpuk |
| Review akhir seluruh branch | reviewer terpisah: 0 kritis, 4 penting (semua diperbaiki di `50b2681`), 9 kecil (3 diperbaiki, sisanya di bawah) |

Foto: `outputs/manager-visual-upgrade-20261129/` (tidak di-commit), fitur baru di subfolder `j/`.

## Belum

- Layar pekerja tidak dipotret dengan data asli (tidak ada akun pekerja yang boleh dipakai); pekerja diverifikasi lewat komponen bersama dan tes fixture.
- Ponsel fisik, TalkBack nyata, rekaman motion.
- Data asli tidak punya pengukuran dalam 7 hari terakhir, jadi grafik garis bersambung hanya teruji lewat tes JVM, bukan di layar.
- Temuan kecil review yang belum dikerjakan: pita target memakai kelompok dari kalender (`workerDefault`), bukan Tanam saat ini dari manager-home; daftar rekap memuat ulang tiap kembali dari rincian; galat sesi dilaporkan sebagai galat koneksi; pasangan ukur dikelompokkan per jam yang sama, bukan per `entry_batch_id`; avatar Kelola memakai warna terang di mode gelap.
- Keadaan galat dan kerangka memuat per layar belum dirombak per artboard Keadaan.
