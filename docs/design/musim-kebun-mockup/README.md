# Mockup musim kebun

Salinan lokal kanvas "Inofarm alur musim kebun" (30 November 2026), acuan tampilan untuk rencana musim kebun. Kanvas aslinya ada di akun claude.ai pemilik proyek dan bersifat privat, jadi salinan ini yang dipakai sesi lain.

- **Lihat:** buka `index.html` di browser. Semua 20 layar ada di satu halaman, berurutan, dengan daftar isi di atas.
- **Sumber:** `source/*.dc.html` (satu berkas per layar, format kanvas Design), `source/canvas.json` (judul dan urutan) dan `source/ino.css`.
- **Spec:** [`docs/superpowers/specs/2026-11-30-musim-kebun-design.md`](../../superpowers/specs/2026-11-30-musim-kebun-design.md)
- **Rencana:** `docs/superpowers/plans/2026-11-30-musim-kebun-fase-1` sampai `fase-5`.

## Aturan membaca mockup

1. Bagian layar yang tidak diberi keterangan "Berubah" atau "Baru" **harus tetap sama dengan aplikasi sekarang** (kode di `android/`, gaya Canopy). Mockup ini menggambar ulang bagian itu hanya supaya konteksnya terlihat.
2. Layar yang tidak ada di daftar di bawah **tidak berubah**: halaman GH, Kelola, Cek catatan, form kegiatan dan pengukuran, Investasi, Evaluasi musim, aset, biaya nyata, akun, dan lain-lain.
3. Kalimat abu-abu kecil yang dimulai "Berubah", "Baru" atau berbunyi "… tidak berubah" adalah catatan mockup, bukan teks aplikasi.
4. Semua angka, tanggal dan nama pembeli adalah contoh, bukan data Inofarm.
5. Ukuran, warna dan komponen mengikuti `DESIGN.md` dan komponen yang ada (`FormCanopy.kt`, `CanopyKit.kt`). Bila mockup dan komponen yang ada sedikit berbeda (jarak, bayangan), ikuti komponen yang ada.

## Daftar layar

| No | Berkas | Layar | Yang berubah dibanding aplikasi sekarang | Rencana |
|---|---|---|---|---|
| 1 | `Main` | Beranda dengan musim berjalan | Sapaan, kartu kas dan 4 pintasan tetap. Di bawahnya: "Musim berjalan · n" berisi kartu per musim dengan baris GH, lalu "Belum ikut musim". | Fase 3 Task 4 |
| 1b | `BerandaKosong` | Beranda tanpa musim | Keadaan kosong "Belum ada musim berjalan" + Buat musim; daftar GH "Belum ikut musim". | Fase 3 Task 4 |
| 2 | `BuatMusim1` | Buat musim, langkah 1 | Baru: nama bebas, tanggal mulai, catatan. | Fase 3 Task 5 |
| 3 | `BuatMusim2` | Buat musim, langkah 2 | Baru: centang GH; GH yang ikut musim berjalan lain nonaktif dengan alasan. | Fase 3 Task 5 |
| 4 | `DetailMusim` | Halaman musim | Baru: ringkasan, pintasan, daftar GH, Tambah greenhouse, Tutup musim (aktif, kapan saja). | Fase 3 Task 6 |
| 5 | `CatatSheet` | Sheet Catat pengelola | Baru hanya chip "Musim" di atas chip "Greenhouse". Budidaya/Uang tetap. | Fase 4 Task 1 |
| 6 | `CatatPanen` | Catat panen | Strip konteks menyebut "Musim · GH" dan "Ganti" membuka sheet Catat. Isi form tetap. | Fase 4 Task 1 |
| 7 | `CatatPenjualan` | Catat penjualan | Strip konteks berisi musim ("Ganti musim"); kartu buah menyebut GH dan sisa per GH; "Tambah buah lain" per GH; ringkasan "Dari GHn". Pembeli dan Pembayaran tetap. | Fase 4 Task 2–3 |
| 8 | `KeuanganMusim` | Keuangan | Chip musim memakai nama; jumlah GH = anggota musim; penjualan per GH dari baris. Hero TC, rincian biaya, grafik mingguan, Antar musim, ikon mata dan Excel tetap. | Fase 4 Task 4 |
| 9 | `RingkasanPanen` | Ringkasan panen per musim | Baru. | Fase 4 Task 5 |
| 10 | `RiwayatMusim` | Riwayat | Baru hanya chip musim di atas segmen jenis. Sisanya tetap. | Fase 4 Task 6 |
| 11 | `TutupMusim` | Konfirmasi tutup musim | Baru: peringatan close-check, catatan opsional. | Fase 3 Task 6 |
| 12 | `MusimTertutup` | Musim yang sudah ditutup | Baru: baca saja, salinan saat ditutup, Buka kembali. | Fase 3 Task 6 |
| 13 | `SalinanBeku` | Salinan saat ditutup | Baru: ringkasan beku + unduh Excel salinan. | Fase 3 Task 6 |
| 14 | `WizardGH` | Tambah greenhouse | Langkah 1 tetap. Langkah 2: "Masukkan ke musim" (chip musim berjalan atau "Nanti saja") menggantikan pembuatan "GH6 Musim 1". | Fase 3 Task 7 |
| 15 | `MulaiSemai` | Mulai semai | Isian nama/tanggal musim hilang; strip musim. GH tanpa musim: pesan + "Masukkan ke musim berjalan"/"Buat musim baru". | Fase 3 Task 7 |
| 16 | `BiayaStandar` | Biaya standar | Judul per musim; hero "n GH ikut musim ini". Baris biaya tetap. | Fase 4 Task 4 |
| 17 | `PenjualanMusim` | Daftar penjualan musim | Judul per musim; transaksi lintas GH menyebut semua GH-nya. | Fase 4 Task 4 |
| 18 | `UnduhExcel` | Unduh Excel | Pilihan musim memakai nama; nama berkas memakai nama musim. | Fase 4 Task 4 |
| 19 | `PekerjaCatat` | Sheet Catat pekerja | Hanya kalimat "Greenhouse ini belum masuk musim. Hubungi pengelola." | Fase 3 Task 7 |

## Memperbarui salinan ini

Bila kanvas di claude.ai diubah, salin ulang berkas `project/*.dc.html`, `project/canvas.json` dan `project/ino.css` ke `source/`, lalu bangun ulang `index.html` (isi `<x-dc>` tiap berkas, tanpa `<helmet>`, tautan `X.dc.html` diganti `#X`, `ino.css` disisipkan di `<style>`).
