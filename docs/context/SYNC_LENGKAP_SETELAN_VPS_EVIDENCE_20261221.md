# Sync lengkap, kueri lebih sedikit dan setelan VPS

21 Desember 2026, branch `sync-lengkap-dan-setelan-vps` dari `main` `acb64f78`. Tindak lanjut penilaian audit backend 21 Desember.

## Yang berubah

- **Sync Android** (`FinanceSyncCoordinator.pull`): 100 baris per halaman (batas server) dan berjalan sampai data habis. Sebelumnya 50 baris × 100 halaman, jadi ponsel baru berhenti di 5.000 perubahan dan catatan di antrean belum terkirim. Kursor yang tidak bergerak menghentikan tarikan dengan pesan yang sama seperti dulu.
- **Migration 32** `index_activities_by_time`: indeks `activities_recent (occurred_at, id)`. Tidak mengubah data.
- **BE-05:** daftar musim, lembar biaya, ringkasan Keuangan dan Kelayakan kebun membaca semua musim sekaligus, bukan satu per satu.
- **BE-06:** daftar kegiatan, panen, pengeluaran, alokasi, penjualan dan aset membaca riwayat satu halaman sekaligus.
- **BE-08:** daftar pengguna memeriksa jejak semua akun dalam satu kueri. Pemeriksaan saat benar-benar menghapus akun tidak berubah.
- **Panduan VPS** (`docs/deployment/PILOT_DEPLOYMENT.md`): `memory_limit` 256 MB di pool PHP-FPM, gzip untuk JSON, dan jumlah migration 37.

## Bukti

| Pemeriksaan | Hasil |
|---|---|
| Tes sync baru pada kode lama | 2 gagal: berhenti di halaman 100 dengan "Data belum selesai dimuat" |
| Tes sync, penyimpanan, pengukuran, jadwal dan lampiran pada kode baru | 58 lulus, AVD `Inofarm_Botanical_API30`, paket uji terpisah |
| PHPUnit di MySQL sementara (port 3399), sebelum BE-05/06/08 | 571 tes. Dua error awal karena folder `tmp/` belum ada di worktree; kedua kelasnya lulus setelah folder dibuat |
| Migration 32 maju, mundur, maju | 37 → 36 → 37, indeks ikut hilang dan kembali |
| Kueri terbaru Beranda, 27.000 kegiatan sintetis | 236 ms → 0,2 ms |
| Daftar semua greenhouse | 297 ms → 0,2 ms |
| Daftar satu musim lama dan kotak cek pekerja | Tetap memakai indeks masing-masing, waktu sama |
| Blok Nginx di panduan, dijalankan dengan Nginx 1.22 dan Laravel | JSON dibalas `Content-Encoding: gzip`; contoh 100 perubahan 87 KB → 22 KB |
| JVM dan lint | 442 tes JVM lulus, lint 0 error (25 peringatan) |
| Kontrak | Lulus |

Waktu di atas adalah waktu kueri dari `EXPLAIN ANALYZE`, bukan waktu respons API.

Gzip hanya untuk JSON. Unduhan PDF, Excel dan CSV dibiarkan karena aplikasi memeriksa ukuran berkasnya.

### Jumlah kueri BE-05, BE-06 dan BE-08

Data uji: 9 musim, 4 greenhouse (1 nonaktif), 12 akun. Isi jawaban 67 permintaan GET sebelum dan sesudah perubahan **sama persis**, termasuk isi berkas Excel (di luar waktu unduh).

| Permintaan | Sebelum | Sesudah |
|---|---|---|
| Daftar kegiatan / panen / pengeluaran / penjualan (50 baris) | 56–57 | 7 |
| Daftar pengguna | 250 | 7 |
| Daftar musim | 50 | 11 |
| Lembar biaya | 44 | 11 |
| Ringkasan Keuangan per musim kebun | 82 | 23 |
| Kelayakan kebun | 91 | 24 |
| Excel semua musim kebun | 156 | 96 |

`ListQueryCountTest` menjaga agar jumlah kueri daftar tidak bertambah saat datanya bertambah; tes ini gagal pada kode lama. Excel semua musim masih membaca rincian tiap musim satu per satu, sekitar 8 kueri per musim.

PHPUnit akhir: 572 tes dalam tiga bagian paralel. Dua tes lampiran dan pemulihan bertabrakan karena memakai folder uji yang sama, lalu lulus saat dijalankan sendiri.

## Lanjutan: BE-07, migration 32 dan emulator

- **BE-07:** riwayat lembar biaya punya skema sendiri, `SeasonCostSheetAuditEntry`, termasuk `changes.source` saat lembar disalin dari musim sebelumnya. Server tidak berubah. Tes baru di `OpenApiParityTest` membandingkan jawaban nyata untuk create, update dan salinan dengan skema itu, dan gagal pada kontrak lama.
- **Migration 32** diterapkan ke `inofarm_finance_local` pada 21 Desember 2026 dengan backup (62 tabel, 37 migration). Jumlah baris dan checksum semua tabel lain sama sebelum dan sesudahnya.
- **Emulator:** aplikasi utama `com.inofarm.jogja.finance` di `Inofarm_Botanical_API30` diperbarui di tempat dengan gabungan `main` dan pekerjaan Konsep A yang belum di-commit. Aplikasi terbuka tanpa crash dan data lokal tetap ada. JVM gabungan 442 lulus. Server lokal mati saat pemeriksaan, sehingga sinkronisasi tidak dicoba.

## Belum

- Sync lebih dari 5.000 perubahan belum dicoba dari emulator ke Laravel nyata; tesnya memakai server tiruan.
- `memory_limit` dan gzip belum diuji di VPS karena VPS belum ada.
- Memakai banyak ponsel dengan akun yang sama untuk sync pertama bisa menyentuh batas 600 permintaan per menit. Sync berikutnya melanjutkan dari kursor terakhir.

Temuan audit BE-01 dan BE-02 tidak diperbaiki: laporan evaluasi dan investasi lama sudah tidak punya pintu masuk biasa sejak 9 Desember. Keduanya wajib dibereskan dulu bila fitur itu dihidupkan lagi.
