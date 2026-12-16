# Redesign pengelola, langkah 3: uji layar dan tes (16 Desember 2026)

Branch `pengelola-lembar-catat`, `3d1e9d0..da36c316` ditambah commit dokumen ini. Belum di-push. Android saja: tidak ada perubahan backend, skema atau layar pekerja. Semua uji server memakai MySQL `inofarm_test`; `inofarm_local` dan `inofarm_finance_local` tidak disentuh.

Lingkungan: emulator `Inofarm_Botanical_API30` (API 30, 1080 x 2340), Laravel lewat `php -S` dengan `DB_DATABASE=inofarm_test`, paket terpisah `com.inofarm.jogja.finance.performance`. Database dibuktikan dengan login akun fixture yang hanya ada di `inofarm_test`.

## 1. Angka tes

| Pemeriksaan | Hasil |
|---|---|
| Semua tes perangkat sekali jalan (445) | 410 lulus, 0 gagal, 35 dilewati |
| JVM | 431 lulus |
| Lint | 0 error, 30 peringatan |
| Backend | 540 tes, 14.833 assertion, lulus; penjaga database 4 tes lulus |
| `check-finance-contracts.py` | lulus |
| `check-finance-context.py` | **gagal** karena tautan usang di dua dokumen yang belum di-commit: `MANAGER_QA_DEMO_REAL_DB_20261204.md` dan `UX_NAVIGASI_PENGELOLA_20261212.md` |

35 tes yang dilewati adalah kelas `*BackendDeviceTest`, `FarmSeasonFinanceDeviceTest` dan `FinanceProcessSurvivalTest`. Kelas itu butuh runner dan fixture sendiri, dan belum dijalankan terhadap layar baru.

## 2. Alur pengelola terhadap Laravel nyata

Sesi sebelumnya (dilaporkan, tidak diulang di sini): masuk dan password salah, buat/tutup/buka musim, mulai semai, varietas, kegiatan, panen, harga perorangan, jual lunas, DP dan pelunasan, pembeli, belanja Semua GH, beli aset, biaya standar, Excel musim berjalan, PDF laporan musim, buat akun dan reset password, cek catatan, jadwal, target, bandingkan musim, nonaktif dan hapus GH, antrean luring.

Sesi ini:

| Alur | Hasil di layar dan SQL |
|---|---|
| Koreksi panen 40,5 kg menjadi 3 kg, sudah terjual 5 kg | Ditolak, versi tetap 1 dan 40,5 kg. Pesannya dulu tersembunyi di atas layar; sudah diperbaiki |
| Koreksi yang ditolak saat aplikasi dimatikan | Muncul di Beranda dan Belum terkirim, dengan Perbaiki isian dan Buang isian |
| Koreksi panen sah ke 38 kg | Versi 2, 38 kg |
| Batalkan penjualan Rp280.000 | `cancelled`, kas masuk Rp240.000, stok kembali (72 kg siap jual) |
| Batalkan belanja satu GH, lalu Semua GH | Pembayaran dan alokasinya `cancelled`, saldo alokasi 0, kas keluar Rp1.550.001,50 |
| Ubah nama dan nonaktifkan akun | Versi 3 lalu 4, semua token akun itu dicabut |
| Kelayakan kebun, bunga 6%, proyeksi Rp800.000 | Modal Rp2.500.001, NPV Rp869.890,03, IRR 18,03%, PP 3,1 dan DPP 3,6 tahun; sama dengan hitungan terpisah, tidak ada yang disimpan |
| Excel dari Laporan musim | Berkas tersimpan; FC, penjualan dan panen sama dengan halaman salinan |
| Cadangan data | Tanpa hak operator ditolak dengan jelas. Sebagai operator: 62 tabel, 723 baris, Cek cadangan cocok |
| Keluar lalu masuk lagi | Satu token hilang, email diingat |

## 3. Cacat yang diperbaiki di sesi ini

| Commit | Perbaikan | Tes |
|---|---|---|
| `d4fc318` | Pesan penolakan server digulir ke layar di semua form pengelola | `BotanicalFormErrorTest.serverRefusalIsBroughtIntoView` |
| `c94be3c` | "0 transaksi" di Penjualan per minggu; server hanya mengirim jumlah per tipe pembeli | JVM `weekCountsItsSalesFromTheBuyerTypes` |
| `a299d68` | Tirai dialog menutup bilah status dan navigasi | Dilihat di layar |
| `9956773` | Kata dan nominal tidak terpotong di huruf 2,0 dan 360 dp; juga "Rp210.00/0" dan "pembesa/ran buah" di huruf normal | `BotanicalLargeTextTest` (3 tes) |
| `10add0a` | Lembar bawah tidak naik ke bawah jam dan bilahnya mengikuti tema aplikasi | Dilihat di layar |
| `da36c316` | Galat lint `UnusedBoxWithConstraintsScope` di halaman Masuk | Lint |

Pada huruf besar, judul halaman, nama tab dan segmen hanya membesar sampai batas tertentu (1,15 sampai 1,3 kali). Isi, label isian dan tombol form tetap mengikuti ukuran penuh. Keterangan "Simpan membuka Ringkasan dulu" ikut digulir supaya isian punya tempat.

## 4. Huruf 2,0 pada lebar 360 dp

Dilihat terang dan gelap: Beranda, Riwayat, Catat, Keuangan, Kelola, halaman GH dan Pengaturannya, Cek catatan (kosong), Rekap panen, Laporan musim, Detail panen, Kelayakan, halaman musim, akun, Akun saya, lembar Catat pengeluaran, serta form kegiatan, panen, belanja, jual dan ubah akun. Biaya standar hanya dilihat terang. Filter riwayat hanya dilihat gelap. Pada tiap layar gelap hanya sekitar tiga layar gulir pertama yang diperiksa.

![Terang](evidence/botanical-pengelola/huruf2-360dp-terang.jpg)

![Gelap](evidence/botanical-pengelola/huruf2-360dp-gelap.jpg)

## 5. Dilaporkan saja, tidak diubah

- DP belum dihitung sebagai kas masuk di Beranda sampai penjualan lunas, padahal `KEPUTUSAN.md` menyebut kas mencatat DP saat diterima.
- Sesudah pelunasan, server mengosongkan `down_payment`.
- `sales.paid_at` disimpan jam WIB, `expenses.paid_at` UTC.
- Pesan server berbunyi "Selesaikan transaksi terkait melalui pengelola" walau yang membaca adalah pengelola.
- Hasil Cek cadangan memakai istilah teknis dari server ("Restore belum dibuktikan; jalankan drill terisolasi").
- Lembar "Pilih greenhouse" punya ruang kosong di atas (komponen bersama pekerja).
- Riwayat pekerja menulis "Grade 15,25 kg", bukan "Layak", selama panen belum terkirim.
- Indikator "belum terkirim" pekerja kemungkinan tidak diperbarui saat antrean terkirim di latar.
- Cek catatan: pesan galat alasan kosong tertutup bilah tombol saat keyboard terbuka (layar pengelola, kecil).

## 6. Belum diuji

- **Alur pekerja**, atas keputusan pemilik.
- 35 tes perangkat yang dilewati (bagian 1).
- Ponsel fisik, TalkBack, dan layar selain di bagian 4 pada huruf 2,0.
- Aplikasi utama hanya dibuka tanpa server; belum dipakai terhadap `inofarm_finance_local`.

## 7. Keadaan akhir

- `inofarm_test` dimuat dari `tmp/qa-step3/inofarm_test-awal.sql`, lalu tes backend dijalankan; data uji layar sudah tidak ada. Fixture perlu dibuat lagi sebelum uji layar berikutnya.
- Build terbaru terpasang di `com.inofarm.jogja.finance` dengan `install -r`. `firstInstallTime`, ukuran database dan jumlah preferensi sama sebelum dan sesudah; aplikasi terbuka tanpa crash.
- Sesi di aplikasi utama **sudah** berupa akun uji "Pekerja Sintetis" sebelum pemasangan ini. Berkas uji di paket itu bertanggal 16 Desember 04.06 sampai 04.14, jadi tes perangkat pernah dijalankan di paket utama. Pemilik perlu keluar lalu masuk dengan akunnya sendiri.
- Emulator dan Laravel sudah dimatikan. MySQL proyek (port 3307) masih menyala: akun `inofarm` tidak punya hak shutdown dan server tidak dimatikan paksa.
