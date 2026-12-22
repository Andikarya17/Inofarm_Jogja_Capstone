# Spesifikasi visual

Acuan utama adalah screenshot dan `ukuran/`. Dokumen ini menjelaskan aturannya. Sumber nilai: `token/inofarm-a.css` dan `token/tokens.json`.

## Warna

| Token | Terang | Gelap | Dipakai untuk |
|---|---|---|---|
| background | `#F6F1E4` | `#121A15` | Latar layar |
| surface | `#FFFCF3` | `#1B261F` | Kartu, lembar, navigasi, isian |
| surfaceVariant | `#F1EBD9` | `#233029` | Segmen, tag biasa, baris saat disentuh |
| onSurface | `#1E3B2C` | `#E9EFE0` | Teks utama, ikon, tepi terpilih |
| onSurfaceVariant | `#4E5F53` | `#B2BFAE` | Teks sekunder, label navigasi |
| primary | `#1E3B2C` | `#B9D38A` | Tombol utama, Catat, kartu konteks |
| onPrimary | `#FFFCF3` | `#12210F` | Teks di atas primary |
| secondaryContainer | `#D7E4B4` | `#2E4A33` | Pil navigasi aktif |
| sage | `#E3EAD2` | `#26372B` | Medali biasa, chip terpilih |
| duo | `#C9D9B0` | `#3F5E43` | Isian ikon dua warna di luar medali |
| leaf | `#9CBF6B` | `#8DB35A` | Porsi layak di grafik, ilustrasi |
| honey | `#F4E6C4` | `#3A3020` | Medali panen, peringatan |
| onHoney | `#6B4A12` | `#F1D48E` | Teks dan ikon di atas honey |
| terra | `#F6E2D6` | `#3B2419` | Medali uang keluar dan perhatian |
| onTerra | `#8E3F1F` | `#F0A882` | Teks dan ikon di atas terra |
| sky | `#DCE7EA` | `#1F3036` | Medali pengukuran, banner info |
| onSky | `#365B66` | `#9CC3CF` | Teks dan ikon di atas sky |
| error | `#B3261E` | `#F2B8B5` | Galat, tombol hapus |
| errorContainer | `#FBE4E0` | `#3A1D1A` | Latar banner galat |
| success | `#2F6A35` | `#A8D59A` | Teks berhasil |
| successContainer | `#E1EDD5` | `#22352A` | Latar banner berhasil |
| outline | `#E4DDC8` | `#33433A` | Garis pemisah |
| fieldEdge | `#8F8770` | `#6B7D71` | Tepi isian, minimal 3:1 terhadap kartu (22 Des 2026) |
| focus | `#C98A1C` | `#F1D48E` | Cincin fokus |
| kasCard | `#1E3B2C` | `#22352A` | Kartu kas dan ringkasan |

Warna tetap yang tidak berubah menurut tema, kecuali disebut lain:

| Nilai | Dipakai untuk |
|---|---|
| `#E0A23A` | Porsi cacat di batang panen |
| `#9DA89A` | Porsi belum dinilai di batang panen |
| `#8A5A12`, `#D9962B`, `#F0CF8A` | Grafik penjualan: Mitra, Retail, Perorangan |
| `#F6F1E4` | Teks di kartu kas dan ringkasan |
| `#DCE6CB`, `#C9D9B0` | Teks sekunder di kartu kas dan ringkasan |
| `#1A2A20`, teks `#F6F1E4` | Snackbar tema terang. Tema gelap: latar `#E9EFE0`, teks `#12210F` |
| `rgba(20,33,25,.5)` | Latar di belakang lembar dan dialog. Tema gelap: hitam 60% |

Jangan memakai warna dinamis Android (Material You).

## Tipografi

Dua huruf saja: **Fraunces** untuk judul dan beberapa angka besar, **Plus Jakarta Sans** untuk sisanya. Berkasnya ada di `aset/font/`.

| Peran | Huruf | Tebal | Ukuran / tinggi baris | Jarak huruf |
|---|---|---|---|---|
| Sapaan Beranda dan Masuk | Fraunces | 500 | 30 / 33 | -0,45 px |
| Judul lembar bawah | Fraunces | 600 | 24 / 33,6 | -0,48 px |
| Judul halaman | Fraunces | 600 | 22 / 30,8 | -0,33 px |
| Judul dialog | Fraunces | 600 | 22 / 30,8 | 0 |
| Judul bagian | Fraunces | 600 | 20 / 28 | -0,3 px |
| Angka besar | Jakarta | 700 | 21 / 29,4 | 0 |
| Judul kartu | Jakarta | 700 | 16 / 22,4 | 0 |
| Isi | Jakarta | 400 | 15 / 21 | 0 |
| Isian form | Jakarta | 400 | 16 / 22,4 | 0 |
| Tombol | Jakarta | 700 | 15 / 21 | 0 |
| Chip dan segmen | Jakarta | 600, terpilih 700 | 14 / 19,6 | 0 |
| Label isian | Jakarta | 700 | 13,5 / 18,9 | 0 |
| Keterangan | Jakarta | 400 | 13 / 18,2 | 0 |
| Teks bantu, label navigasi | Jakarta | 400, navigasi 500, aktif 700 | 12,5 / 17,5 | 0 |
| Tag | Jakarta | 700 | 12 / 16,8 | 0 |
| Tab detail GH | Jakarta | 600 | 11 / 15,4 | -0,11 px |

Variasi lain, misalnya angka di kartu tertentu, tercatat per layar di `ukuran/`.

Hal yang sering membuat teks meleset:

- **Fraunces punya sumbu ukuran optik (`opsz`)**. Browser memilihnya otomatis sama dengan ukuran huruf: teks 22 px memakai `opsz` 22. Di Compose setel sendiri lewat `FontVariation.Settings(FontVariation.weight(600), FontVariation.Setting("opsz", 22f))` untuk setiap ukuran. Sumbu `SOFT` dan `WONK` tetap 0. Tanpa ini bentuk hurufnya berbeda.
- Tinggi baris bawaan 1,4 x ukuran huruf. Setel `lineHeight` dan `includeFontPadding = false`, dengan `LineHeightStyle` rata tengah tanpa pemangkasan.
- Angka uang, berat dan tanggal yang berjajar memakai angka selebar sama: `fontFeatureSettings = "tnum"`. Hanya elemen dengan kelas `num` di source yang memakainya.

## Jarak dan susunan

| Bagian | Nilai |
|---|---|
| Tepi kiri dan kanan halaman | 20 |
| Antar kartu | 12 |
| Antar bagian besar | 26 |
| Isi kartu | 16 |
| Judul bagian ke isinya | 12 |
| Antar chip | 8 |
| Antar kolom form | 10 |
| Label ke isian | 6 |
| Antar isian | 14 |
| Bilah atas | tinggi 64 |
| Navigasi bawah | tinggi 84, 5 kolom sama lebar |
| Bilah tombol bawah | tinggi 81, tombol 52, perbandingan lebar sekunder : utama = 1 : 1,4 |

Sudut: isian, chip, tombol dan medali 14. Banner dan segmen 16. Kartu konteks 18. Kartu 22. Kartu kas 26. Lembar dan dialog 28. Tag 8. Ukuran tiap komponen ada di [KOMPONEN.md](KOMPONEN.md).

## Ikon dan ilustrasi

- 53 ikon 24 x 24, garis 1,8, ujung dan sudut bulat. Ukuran pakai: 18, 20, 24, 28 dan 32.
- **Ikon di dalam medali (kotak atau lingkaran berwarna) hanya garis**, tanpa isian. Pakai `aset/ikon/garis/`, warnai sesuai medalinya.
- **Ikon di luar medali** memakai dua warna, dengan isian `duo`. Pakai `aset/ikon/duotone/`. Sebagian ikon memang tidak punya bagian berisi.
- Ikon navigasi yang aktif memakai garis 2,4.
- Ilustrasi ada di `aset/ilustrasi/`: lanskap Beranda, lanskap Masuk, dan daun besar samar di kartu (opasitas 16%). Masing-masing punya versi terang dan gelap.
- Logo di aplikasi adalah ikon `leaf` diikuti tulisan "inofarm" dengan Fraunces 600. Ikon peluncur ada di `aset/ikon-aplikasi/`.
- Grafik digambar dari data, jadi tidak ada berkas gambarnya. Bentuknya ada di source.

## Animasi

| Gerak | Dari | Ke | Durasi | Kurva |
|---|---|---|---|---|
| Lembar bawah muncul | turun 24 px, tembus penuh | posisi akhir | 280 ms | `cubic-bezier(.2,.8,.2,1)` |
| Latar gelap lembar | tembus penuh | terlihat | 200 ms | ease-out |
| Dialog muncul | skala 0,96, turun 4% dari tingginya, tembus penuh | posisi akhir | 220 ms | `cubic-bezier(.2,.8,.2,1)` |
| Snackbar muncul | turun 24 px, tembus penuh | posisi akhir | 250 ms, hilang setelah 5,2 detik | `cubic-bezier(.2,.8,.2,1)` |
| Tombol utama ditekan | skala 1 | skala 0,98 | langsung | - |
| Kerangka memuat | gradasi bergeser ke kiri | berulang | 1,2 detik | linear |
| Lingkaran proses | 0 derajat | 360 derajat | 0,8 detik | linear |

Di Compose kurvanya `CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)`. Lembar, dialog dan snackbar menutup tanpa animasi. Perpindahan halaman juga tanpa animasi di prototipe. Bila pengguna mematikan animasi di sistem, semua gerak ini mati.

## Keadaan komponen

- **Nonaktif**: opasitas 45%. Chip nonaktif: tepi putus-putus, latar kosong, teks sekunder.
- **Isian aktif**: tepi warna utama dan cincin 3 px warna `sage` (`#D7E4B4` terang, `#2E4A33` gelap).
- **Isian salah**: tepi `error`, cincin 2 px `errorContainer`, pesan di bawah isian. Kartunya ikut bertepi `error` pada form yang menandai kartu.
- **Fokus keyboard**: garis luar 3 px warna `focus`, jarak 2 px.
- **Area sentuh** minimal 44.
