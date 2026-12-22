# Revisi lanjutan 11 Desember 2026: bukti dan batas

Sumber: `D:\JOKITUGAS_USS\revisi lagi nih.pdf`. Branch `revisi-lanjutan`, ditumpuk di atas `revisi-vc-per-gh`. Belum di-push.

> **Digantikan 22 Desember 2026:** isian kedua pada hari yang sama tidak lagi ditolak (`entry_exists_today` dihapus); server menggabungkannya ke isian hari itu. [Bukti](ISIAN_HARIAN_GABUNG_EVIDENCE_20261222.md).

## Yang dikerjakan

| Revisi | Perubahan |
|---|---|
| Satu isian kegiatan per GH per hari | Server menolak isian baru kedua untuk musim GH dan tanggal WIB yang sama (`422 entry_exists_today`). Isian hari itu tetap bisa ditambah (sesudah inject, semprot sore) karena memakai `entry_batch_id` yang sama; sesudah isian hari itu dibatalkan, isian baru boleh. Catat → Kegiatan pengelola membuka isian hari itu dalam mode Ubah; pekerja mendapat form kosong yang menambah bagian ke isian hari itu. |
| Uang keluar | Pilihan Belanja/biaya dihapus; tersisa Biaya variabel per GH dan Beli aset. |
| Riwayat biaya variabel | Segmen baru **Biaya GH** di Riwayat: pembayaran VC aktif musim berjalan, dikelompokkan per GH dengan total. Baris membuka Detail pengeluaran (Koreksi, Batalkan); "+ Tambah biaya" membuka form Biaya variabel untuk GH itu. |
| Riwayat hanya musim berjalan | Kegiatan, Pengukuran, Panen dan Biaya GH hanya memuat musim kebun yang sedang berjalan. Pilihan musim hanya muncul bila ada dua musim berjalan atau lebih ("Semua musim berjalan"). Musim yang ditutup tetap di database dan di Laporan musim. Musim terpilih yang kemudian ditutup kembali ke semua musim berjalan. |
| Perlu perhatian | Baris "belum ada pengukuran" merah, satu baris per GH, membuka Catat untuk GH itu. |
| Penjualan | Pembeli baru punya tombol Simpan pembeli; daftar pembeli tampil lagi dengan pembeli baru di atas (tanda "Baru"). Stok Layak hijau, Cacat kuning. |
| Riwayat dari menu bawah | Selalu mulai tanpa filter (pilihan musim tetap). |
| Beranda | "Catatan terbaru" dihapus. |

## Pemeriksaan (12 Desember 2026)

- JVM 415 tes, 0 gagal (baru: `VcHistoryTest`, `HistorySeasonTest.everyRunningSeasonMeansTheirMembersTogether`). Lint 0 error.
- Backend penuh di `inofarm_test`: 536 tes / 14.547 assertion lulus.
- Emulator API 29 terhadap Laravel lokal dan `inofarm_local`, tanpa menyimpan data: pilihan musim tersembunyi (satu musim berjalan), Biaya GH menampilkan GREEN HOUSE 1 Rp1.530.000 dan GREEN HOUSE 2 Rp1.140.000 (sama dengan SQL belanja VC aktif MUSIM 1 2026), baris membuka Detail pengeluaran, kembali ke daftar, "+ Tambah biaya" GH2 membuka form dengan GREEN HOUSE 2, Batal kembali ke Riwayat.

## Batas

- Pekerja tidak mendapat mode Ubah untuk isian hari itu; bagian barunya bergabung ke isian yang sama.
- Isian yang masih antre (belum terkirim) digabung, tidak dibuka ulang.
- Pembeli baru disimpan lewat endpoint impor pembeli, sehingga sumbernya tercatat `import`.
- Pilihan dua musim berjalan, penolakan isian kedua dari layar, dan tombol Simpan pembeli belum dicoba di emulator. Instrumentasi, ponsel fisik, TalkBack belum.
