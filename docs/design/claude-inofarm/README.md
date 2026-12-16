# Desain pengelola Inofarm, versi jadi

Salinan lengkap artifact Claude Design versi `1797344458-ebdf`, 15 Desember 2026. Ini desain yang sudah jadi. Tugas implementasi adalah menirunya, bukan merancang ulang.

## Yang disetujui

| Konsep | Status |
|---|---|
| **A, Botanical Premium** | **Dipilih pemilik 13 Desember 2026.** Semua layar di paket ini memakai konsep A |
| B dan C | Tidak dipilih. Berkas `B-*.dc.html` dan `C-*.dc.html` hanya arsip eksplorasi, jangan diikuti |

Revisi pemilik 14 dan 15 Desember sudah masuk ke semua layar. Dua hal masih usulan dan menunggu keputusan pemilik: ikon aplikasi versi uji, dan batas atas EC, PPM, suhu air serta populasi di [BATAS_ISIAN.md](BATAS_ISIAN.md).

## Urutan membaca

1. README ini.
2. [LAYAR.md](LAYAR.md): semua layar dengan screenshot terang, gelap dan ukurannya.
3. [SPESIFIKASI.md](SPESIFIKASI.md): warna, huruf, jarak, ikon, animasi.
4. [KOMPONEN.md](KOMPONEN.md): ukuran setiap komponen.
5. [ALUR.md](ALUR.md): Catat, Ringkasan, Ubah, Batal dan alur lain, langkah demi langkah.
6. [BATAS_ISIAN.md](BATAS_ISIAN.md): validasi semua form.
7. [KEPUTUSAN.md](KEPUTUSAN.md): alasan desain, riwayat revisi, dan hal yang perlu diperiksa ke backend.

Bila ada yang berbeda, urutan yang berlaku: screenshot dan `ukuran/`, lalu KOMPONEN.md, lalu SPESIFIKASI.md, lalu dokumen lain. Untuk perilaku, yang berlaku adalah prototipe di `source/`.

## Membuka preview

Butuh Python 3 dan browser. Tidak perlu internet atau memasang paket lain. Dari folder ini:

```powershell
python -m http.server 8799 --bind 127.0.0.1
```

Lalu buka `http://127.0.0.1:8799/preview.html` untuk galeri semua layar, atau `http://127.0.0.1:8799/source/layar.html?f=Prototipe.dc.html` untuk prototipe yang bisa diklik. Membuka berkas langsung tanpa server tidak akan jalan.

## Isi folder

| Lokasi | Isi |
|---|---|
| `preview.html` | Galeri semua layar, tiap gambar membuka layar hidup |
| `source/project/` | Source artifact. Semua layar dan logika ada di `Prototipe.dc.html`. Berkas `L-*.dc.html` hanya membuka satu keadaan. `canvas.json` adalah tata letak kanvas |
| `source/dcmock.js`, `source/layar.html` | Penjalan lokal untuk format `.dc.html` |
| `source/assets/` | CSS dan font yang dipakai preview |
| `screenshot/layar/` | 136 layar, terang, utuh sampai bawah |
| `screenshot/ponsel-852/` | Layar panjang pada ukuran ponsel 393 x 852 |
| `screenshot/gelap-852/` | Tema gelap, 393 x 852 |
| `screenshot/alur/` | Langkah demi langkah tiap alur |
| `ukuran/` | Letak, ukuran, huruf dan warna setiap elemen per layar |
| `aset/ikon/` | 53 ikon SVG, versi garis dan dua warna |
| `aset/ilustrasi/` | Ilustrasi, versi terang dan gelap |
| `aset/font/` | Font TTF untuk Android dan lisensinya (SIL OFL 1.1) |
| `aset/ikon-aplikasi/` | Ikon peluncur |
| `token/` | Token warna, huruf, jarak, gerak dan CSS lengkap |
| `arsip/` | Lembar kontak lama. Sebagian sudah usang, jangan dipakai sebagai acuan |

Ada 356 screenshot. Semuanya direkam dengan Chrome pada viewport lebar 393, skala 2x, font asli, animasi dimatikan.

## Cara mencocokkan hasil di Android

1. Pakai emulator `Inofarm_Botanical_API30` dengan lebar 393 dp dan ukuran huruf 1,0. Bila lebar emulator berbeda, ubah dulu dengan `adb shell wm size` dan `adb shell wm density`, lalu kembalikan sesudah selesai.
2. Buka layar dengan isi data yang sama seperti di screenshot.
3. Ambil screenshot, ubah lebarnya menjadi 786 piksel, lalu tumpuk dengan PNG di sini.
4. Periksa letak, ukuran, warna, huruf dan teks. Ulangi untuk tema gelap.

Yang wajar berbeda dan tidak perlu dikejar:

- **Baris status dan navigasi sistem** tidak digambar. Tambahkan jarak sistem di atas bilah atas dan di bawah bilah bawah, dengan latar layar diteruskan ke belakangnya.
- **Pemilih tanggal dan jam** di prototipe memakai bawaan browser. Kotak isiannya ditiru, jendela pemilihnya memakai pemilih Android yang sudah ada di aplikasi.
- **Penghalusan tepi huruf** sedikit berbeda antara Chrome dan Android.

## Jangan dibawa ke aplikasi

- Data contoh: nama GH, pembeli, pekerja, nomor, harga, jumlah dan tanggal 13 Desember 2026.
- Teks bantuan prototipe di halaman Masuk yang diawali "Prototipe:" dan penyebutan "(uji)" pada Golden Aroma.
- Panel skenario di samping prototipe, serta tombol simulasi luring dan sesi berakhir.
- HTML dan CSS. Tulis ulang dengan Jetpack Compose.

## Batas cakupan

- Konsep A berlaku sebagai acuan visual layar pengelola dan pekerja. Untuk layar pekerja, gunakan komponen Botanical bersama serta pertahankan alur, tombol, dan hak akses pekerja. Lihat [padanan layar pekerja](../../context/REDESIGN_PEKERJA_EVIDENCE_20261216.md#padanan-layar).
- Ukuran huruf sistem 200%, TalkBack dan lebar 360 dp belum dirancang khusus. Aplikasi tetap harus aman dipakai di keadaan itu.
- Preview memakai penjalan tiruan, bukan mesin asli Claude Design. CSS, font dan logikanya sama. Tampilannya belum dibandingkan piksel demi piksel dengan kanvas.
- Tidak ada laba, R/C, B/C atau BEP. HSS dan HST selalu diketik, tidak pernah dihitung otomatis.
