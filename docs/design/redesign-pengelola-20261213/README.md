# Redesign pengelola Inofarm · Konsep A Botanical Premium

13 Desember 2026. Hasil master prompt [Claude Design](../../context/MASTER_PROMPT_CLAUDE_DESIGN_INOFARM_20261213.md) berdasarkan [audit UX Astra](../../context/UX_NAVIGASI_PENGELOLA_ASTRA_20261213.md). Pemilik memilih Konsep A dari tiga alternatif Tahap 1. Source aplikasi, backend dan database tidak diubah.

Kanvas Claude Design: https://claude.ai/artifact/Jocw6eAHknACaG7U38em1P

| Halaman kanvas | Isi |
|---|---|
| Tahap 1 · Eksplorasi | Tiga konsep Beranda dan Catat (A dipilih) |
| Tahap 2 · Arsitektur informasi | Sitemap, alur pencatatan dengan hitungan ketukan, hierarki Beranda, peta temuan audit |
| Tahap 3 · Layar | 136 layar hi-fi, dikelompokkan per alur, termasuk revisi 14 Des, pelengkap 15 Des dan revisi terakhir 15 Des |
| Tahap 4 · Prototipe | Satu artboard interaktif dengan panel 23 skenario, tema gelap, simulasi luring, sesi berakhir |
| Tahap 5 · Review UX | Penilaian perancang, bukan uji pengguna |
| Tahap 6 · Serah terima | Warna, tipe, ruang, ikon, pemetaan komponen Compose, gerak |

## Mulai dari sini (ChatGPT atau developer)

1. Baca README ini sampai selesai, terutama Keputusan desain dan Perlu diperiksa terhadap backend.
2. Buka `prototipe/` secara lokal (perintah di bawah). Prototipe adalah acuan perilaku, `tangkapan/` acuan visual. Kanvas di claude.ai hanya bisa dibuka pemilik akun.
3. Ambil warna, tipe, jarak dan sudut dari `tokens.json`, ikon dari `icons.svg`.
4. Ikuti `BATAS_ISIAN.md` untuk validasi semua form.
5. Kerjakan bertahap menurut Urutan implementasi. Terapkan ke Jetpack Compose, jangan menyalin HTML prototipe ke aplikasi.

Bila isi dokumen ini berbeda antarbagian, revisi dengan tanggal paling baru yang berlaku. Data di prototipe adalah contoh, jangan dijadikan data bawaan aplikasi. Layar pekerja belum dirancang, jadi jangan diubah berdasarkan paket ini.

## Isi folder

| Berkas | Untuk apa |
|---|---|
| `tokens.json` | Token warna terang dan gelap, tipe, jarak, sudut, ukuran, gerak. Sumber untuk `InofarmTheme.kt` |
| `inofarm-a.css` | Token dan komponen yang dipakai prototipe |
| `icons.svg` | 53 simbol ikon 24 × 24. Ubah ke Vector Drawable (Android Studio → Vector Asset) |
| `prototipe/project/` | Sumber semua artboard `.dc.html` dan `canvas.json` |
| `prototipe/dcmock.js`, `prototipe/test.html` | Runtime tiruan untuk uji lokal, bukan runtime asli Claude Design |
| `BATAS_ISIAN.md` | Aturan dan batas setiap isian form, dengan asalnya (server, revisi pemilik atau usulan) |
| `ikon-aplikasi/` | SVG ikon aplikasi: rilis, uji dan satu warna. Ubah tulisan UJI menjadi path sebelum diimpor |
| `tangkapan/` | Lembar kontak semua keadaan, perbandingan Tahap 1, IA, review, spesifikasi |

Menjalankan prototipe secara lokal:

```powershell
cd "docs/design/redesign-pengelola-20261213/prototipe"; python -m http.server 8765 --bind 127.0.0.1
```

Lalu buka `http://127.0.0.1:8765/test.html?f=Prototipe.dc.html`. Tambah `&bare=1&start=keuangan&theme=dark` untuk satu layar. Kunci `start` ada di `startPatch` dalam `Prototipe.dc.html`.

## Keputusan desain

- **Navigasi**: lima posisi tetap. Catat bulat 62 px di tengah membuka lembar bawah, bukan tab. Menu aktif ditandai pil, teks tebal dan garis ikon lebih tebal, tidak hanya warna.
- **Beranda** menjawab "apa yang perlu saya lakukan hari ini": empat akses cepat di atas, lalu Perlu perhatian dengan satu tindakan per baris, Musim, Greenhouse saya, kas bulan ini. Tidak ada laba atau rasio.
- **Umur tanaman** selalu "Umur terakhir HSS 7, dicatat 11 Des". Tidak dihitung dari kalender. Tanggal semai yang belum tiba ditulis "tanggal semai 20 Des, belum tiba".
- **Catat**: pilih GH (selalu dengan varietas, GH kosong dinonaktifkan), lalu Di kebun (Kegiatan dan pengukuran, Panen) dan Soal uang (Belanja bahan (Variabel Cost), Beli aset, Penjualan). Panen nonaktif untuk GH yang belum ditanam. Penjualan menyebut stok musim sebelum dibuka.
- **Form**: tetap dua langkah Isi data → Ringkasan dengan Batal/Simpan lalu Ubah/Simpan. Teks di atas bilah bawah menjelaskan bahwa Simpan pertama hanya membuka Ringkasan. Batal sesudah mengisi membuka "Buang isian ini?".
- **Kegiatan**: "Isi minimal satu bagian" di awal, lima bagian dapat dibuka, "Pengukuran bila dilakukan" dan "EC wajib bila mengukur". Validasi memberi banner jumlah galat dan menggulir ke isian pertama.
- **Riwayat**: empat jenis di baris tetap lebar sama. Tren pengukuran (grafik garis) dan Rekap panen (keranjang) di bawahnya. Filter memakai corong.
- **Detail catatan** (13 Des 2026): setiap kartu di Riwayat dan di tab Kegiatan detail GH membuka halaman detail berisi konteks GH, status (terkirim, belum dicek, sesuai, perlu diperbaiki, belum terkirim, dibatalkan, dikoreksi), rincian isian, pencatat dan waktu, lalu Tindakan: Koreksi catatan (revisi baru lewat form yang sama dengan Ringkasan), Buka GH, dan Batalkan catatan di bawah, terpisah. Catatan pekerja yang belum dicek punya tombol Periksa catatan ini. Riwayat perubahan menutup halaman. Pembatalan panen ditolak bila buahnya sudah terjual; pembatalan biaya mengurangi biaya variabel dan uang keluar.
- **Detail GH**: lima tab berikon tanpa geser. Varietas di baris pertama Pengaturan. Tindakan berisiko di kartu merah terpisah.
- **Keuangan**: Total biaya musim, Biaya tetap, Biaya variabel, per GH, dan banner yang menjelaskan biaya standar. Uang yang sudah dibayar dan aset dipisah dari biaya musim.

- **Fitur tambahan 13 Des 2026** (dulu ada di aplikasi tapi belum di prototipe):
  - **Musim kebun**: kartu Musim di Beranda, halaman musim (anggota GH, Masukkan dan semai, isi musim), Buat musim (satu GH hanya satu musim berjalan), Tutup musim dengan daftar periksa dan catatan penutupan, Buka kembali. Saat musim ditutup, Catat menolak pencatatan untuk GH di musim itu.
  - **Biaya standar**: lembar biaya tetap per GH (sewa tanah, upah tenaga kerja, penyusutan, baris tambahan), tanda "Disalin dari musim sebelumnya", biaya variabel dari belanja tercatat, ubah lewat Ringkasan.
  - **Penjualan musim dan pembeli**: daftar penjualan yang bisa dibuka, dikoreksi dan dibatalkan (stok dan kas kembali), daftar pembeli per jenis, tambah pembeli, impor .xlsx/.csv dengan baris duplikat dilewati, saran nama pembeli di form jual.
  - **Kelayakan kebun**: modal awal, bunga, proyeksi kas bersih; NPV, IRR, PP, DPP tanpa nilai bawaan; kesimpulan hanya bila modal diisi; simpan skenario.
  - **Penyusutan aset** per musim. (Bagi biaya ke GH dihapus pada revisi 14 Des.)
  - **Ganti tanam saat ini** di detail GH, **antrean belum terkirim** sebagai lembar dengan Kirim sekarang, **lampiran** pada detail catatan dengan pembatalan wajib alasan.

- **Fitur lanjutan 13 Des 2026** (dulu disederhanakan):
  - **Panen dua varietas** dalam satu GH (Sweet Hami dan kelompok uji Golden Aroma), stok dipisah per varietas. **Penyemprotan** memilih varietas.
  - **Penjualan banyak baris**: tiap baris varietas, Layak/Cacat, berat, harga (otomatis untuk perorangan dan grade A/B/C mitra, diketik untuk retail), validasi stok per varietas dan kualitas, nomor referensi untuk QRIS dan transfer. Koreksi dan pembatalan mengembalikan stok per baris.
  - **Tambah greenhouse**, nama mirip ditolak. (Sejak revisi 14 Des: satu langkah.)
  - **Pekerja dan akun**: daftar, detail, buat akun (email unik, password sementara minimal 12 karakter), ubah peran dan status lewat Ringkasan, reset password dengan password sementara, akun sendiri tidak bisa diturunkan atau dinonaktifkan.
  - **Data master** bahan, satuan, kualitas: tambah, ubah, nonaktifkan, hapus permanen hanya bila belum dipakai, salin daftar bahan dari GH lain (yang sudah ada dilewati).
  - **Jadwal kegiatan** dan **target EC, PPM, pH** per GH; target tampil sebagai area hijau di tren pengukuran.
  - **Nonaktifkan GH** dengan daftar periksa (ditolak bila masih ikut musim berjalan), **Aktifkan lagi**, **Hapus permanen** dengan mengetik nama GH, ditolak bila GH pernah dipakai catatan.
  - **Rekap panen**: ringkasan musim per varietas dan grafik pola panen per hari.
  - **Unduh Excel** dengan pilihan musim, **Bandingkan musim** (panen, panen layak, penjualan, total biaya, uang keluar nyata) tanpa laba atau rasio.

- **Revisi pemilik 14 Des 2026** (dokumen Word "Revisi Mockup Claude", 8 poin):
  1. **Tambah greenhouse** satu langkah: nama, lokasi, dan pilihan "Masuk Musim 4" atau "Nanti saja". Varietas dipilih saat mulai semai.
  2. **Bagi biaya ke GH dihapus** dari Keuangan dan prototipe. Beli aset tetap punya pilihan Semua GH.
  3. **Bayar gaji atau sewa dihapus** dari Catat dan Pengeluaran, karena sudah masuk biaya tetap di Biaya standar. Label menjadi **"Belanja bahan (Variabel Cost)"** sesuai pilihan pemilik.
  4. **Beli aset beberapa sekaligus**: tiap aset punya nama, GH, harga, masa manfaat dan tanggal beli sendiri, "Tambah aset" sampai 5, Ringkasan menampilkan semua dan total.
  5. **Riwayat penjualan dan pembayaran** mengikuti aplikasi 13 Des: empat pilihan berikon dan baris penuh "Penjualan dan pembayaran", nominal di kanan, status Lunas atau Belum lunas, kartu "Catatan lain di Keuangan" (Pembayaran biaya, Aset). Form jual punya **Lunas atau DP** dengan jumlah DP, total, sisa dan metode QRIS/Transfer/Tunai. Detail penjualan belum lunas punya **Catat pelunasan**. Angka penjualan musim bertambah saat lunas; kas masuk mencatat DP saat diterima; stok berkurang sekali.
  6. **Penyemprotan** seperti nutrisi: nama bahan diketik, jumlah dosis terpisah, satuan Liter (bawaan), mL atau gram, "Tambah bahan" sampai 4.
  7. **Akses cepat Beranda** dipindah ke atas Perlu perhatian hari ini.
  8. **Kelola** punya bagian Musim dengan **Tambah musim**. Semua menu Kelola bisa tambah, lihat, ubah, nonaktifkan dan hapus: GH (ubah nama dan lokasi, nonaktifkan dulu baru hapus), musim (ubah nama dan tanggal, hapus hanya bila belum dipakai), pekerja dan akun (hapus hanya bila belum pernah mencatat, akun sendiri tidak), pembeli, varietas, harga perorangan, bahan, satuan, kualitas, jadwal dan target. Data yang sudah dipakai ditolak dihapus dengan tawaran Nonaktifkan.

- **Pelengkap 15 Des 2026** (hasil membandingkan prompt, aplikasi dan prototipe):
  - **Panen**: Rekap Berjalan, Selesai dan Semua per GH; detail kelompok tanam dengan target (berat layak, jumlah buah, dasar, versi), progres, Tandai panen selesai dan Buka kembali. Panen kelompok yang selesai ditolak di form.
  - **Filter**: Riwayat menurut musim, varietas, status lengkap dan tanggal bebas; Cek catatan menurut GH, pencatat dan tanggal. Catatan musim yang sudah ditutup hanya bisa dibaca.
  - **Penjualan**: grafik per minggu per jenis pembeli, penjualan per GH, cari pembeli, filter jenis dan GH.
  - **Tren pengukuran**: sebelum dan sesudah inject, EC atau PPM, 7 atau 14 hari, posisi terhadap target, rata-rata dan pasangan ukur.
  - **Musim**: masukkan beberapa GH sekaligus, keluarkan GH yang belum punya tanaman atau catatan.
  - **Pengiriman**: catatan ditolak dipisah dari yang menunggu, Bandingkan isian untuk konflik, Perbaiki atau Buang isian.
  - **Pembatalan**: seluruh isian kegiatan sekaligus, atau belanja untuk semua GH.
  - **Cadangan data**: alasan wajib, rincian, cek cadangan, uji pemulihan.
  - **Ikon aplikasi** rilis dan uji.
  - **Ringkasan panen per musim** dari halaman musim: total, layak, cacat, belum dinilai, hasil per GH dan varietas, pilih musim lain. Berbeda dari Rekap panen yang dipakai untuk target dan menandai selesai.
  - **WhatsApp pembeli** (opsional): di daftar, form tambah dan ubah, impor, serta form penjualan. Pembeli dicari menurut nama atau nomor, nomor ganda ditolak.
  - **Harga terakhir Retail** per varietas di tiap baris penjualan.
  - **Hapus beberapa bahan** sekaligus; yang masih dipakai catatan dilewati.
  - **Tanggal pindah tanam** (opsional) di Mulai semai, karena varietas tidak lagi dipilih saat menambah GH.
  - Beda dengan aplikasi: pembeli baru di form penjualan masuk daftar saat penjualan disimpan, tanpa tombol Simpan pembeli tersendiri.
  - Beda dengan aplikasi: capaian jumlah buah di prototipe memakai semua buah tercatat, sedangkan aplikasi memakai buah layak. Pilihan acuan saat menyelesaikan konflik belum digambar.

- **Revisi terakhir pemilik 15 Des 2026** (dokumen Word "revisi last", 5 poin). Mengalahkan keputusan sebelumnya bila berbeda:
  1. **Mulai semai tidak menanyakan musim lagi** bila GH sudah ikut musim berjalan atau dibuka dari halaman musim. Musimnya tampil di kartu atas. Pilihan musim hanya untuk GH yang belum ikut musim.
  2. **Varietas semai boleh lebih dari satu**, dengan populasi per varietas dan satu tanggal semai bersama. Form panen, stok dan penjualan mengikuti varietas GH yang dipilih.
  3. **Label satuan**: "AB Mix (dalam Liter)" dan "Dosis (dalam Liter)". Liter menjadi bawaan. Pilihan mL dan gram dari revisi 14 Des tetap ada, dan label ikut berubah.
  4. **Batas isian semua form**, lihat `BATAS_ISIAN.md`. Nama orang dan pembeli tidak boleh memakai angka. Nama GH, musim, bahan, aset dan varietas boleh memuat angka tetapi harus memuat huruf.
  5. **"Biasa bekerja di" dihapus** dari akun, beserta baris pekerja di pengaturan GH.

## Urutan implementasi yang disarankan

1. Token: terjemahkan `tokens.json` ke `ColorScheme` terang dan gelap di `core/design/InofarmTheme.kt`. Tambah Fraunces 500/600 (OFL) ke font aplikasi.
2. Ikon: impor `icons.svg` sebagai Vector Drawable, ganti ikon navigasi dan Catat lebih dulu.
3. Perbaikan perilaku dari audit yang tidak butuh backend: label umur, tanggal semai mendatang, pemilih GH dengan varietas, posisi chip Riwayat, tab detail GH tanpa geser, pemisahan tindakan berisiko, Ganti musim hanya bila ada pilihan.
4. Lembar Catat baru: Di kebun, lalu Soal uang dengan Belanja bahan (Variabel Cost), Beli aset dan Penjualan.
5. Beranda: Perlu perhatian dan Greenhouse saya.
6. Penyesuaian visual layar lain mengikuti Tahap 3.

Uji setiap langkah dengan emulator `Inofarm_Botanical_API30` terhadap Laravel `php -S` + `inofarm_test`, lalu huruf 2,0, 360 dp, mode gelap dan TalkBack.

## Perlu diperiksa terhadap backend sebelum diimplementasi

- **Beli aset beberapa sekaligus**: prototipe menyimpan beberapa aset dalam satu form. API aset sekarang menerima satu aset per operasi; perlu keputusan apakah aplikasi mengirim beberapa operasi berurutan atau API menerima daftar.
- **Hapus musim dan hapus pembeli/akun dari aplikasi**: prototipe menolak bila data sudah dipakai, mengikuti aturan server `in_use` (4 Des). Pastikan pesan penolakan memakai alasan dari server.
- **Penolakan nama GH mirip** ("GH 1" saat "GH1" ada) di prototipe hanya di sisi aplikasi. Aturan server tidak berubah; bila diinginkan sebagai aturan tetap, perlu keputusan dan validasi backend.
- **Membuat akun tanpa penanda GH**: `POST users` masih mewajibkan `greenhouse_id`. Aplikasi perlu mengisinya otomatis dengan GH aktif pertama, atau kontraknya diubah.
- **Nama orang dan pembeli tanpa angka** belum dijaga server. Pembeli lama atau impor yang namanya memuat angka, misalnya "Toko 88", perlu keputusan sebelum aturan ini diterapkan.
- **"Semua beres hari ini"** membutuhkan status ukur hari ini per GH. Beranda sekarang sudah membaca pengukuran terakhir; pastikan tanggal WIB yang dipakai sama.

Tidak ada fitur yang mengembalikan laba, R/C, B/C atau BEP, mengotomatiskan HSS/HST, menambah IoT, atau melewati Ringkasan.

## Keputusan yang masih milik pemilik

- Apakah akses cepat Beranda tetap Cek catatan, Rekap panen, Pengeluaran, Laporan musim.
- Apakah GH1 dan GH 1 di database asli memang dua lokasi berbeda.
- Persetujuan ikon versi uji (pita UJI, nama "Inofarm Uji") di `ikon-aplikasi/`.

## Batas dan bukti

- Interaksi diuji otomatis dengan `dcmock.js` di Chrome: ke-23 skenario, alur revisi 14 Des, alur pelengkap dan revisi terakhir 15 Des, dan 137 keadaan awal lulus, nol galat template. Lembar kontak di `tangkapan/` dirender dengan Chrome headless pada 393 × 852.
- Runtime asli Claude Design tidak dapat dibuka oleh perancang (browser tidak masuk akun). Periksa artboard di kanvas dengan tombol Play; bila ada artboard kosong, laporkan nama berkasnya.
- Skor heuristik 33/40 adalah perkiraan perancang. Target 34/40 harus dibuktikan dengan uji staf di ponsel fisik.
- Belum diuji: TalkBack, huruf 200%, ponsel fisik, pengguna nyata. Bandingkan musim dan Kelayakan kebun tidak dirancang ulang.
- Semua angka dan nama di prototipe adalah data simulasi.
