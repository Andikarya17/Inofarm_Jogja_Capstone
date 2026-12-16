# Ukuran komponen

Diukur dari hasil render, bukan dari rencana. Angka dalam px prototipe. Di Android: 1 px = 1 dp untuk ukuran dan jarak, 1 px = 1 sp untuk huruf.

- **Lebar** mengikuti lebar layar 393. Pakai sisa lebar atau bobot, jangan mengunci angkanya. Lebar chip dan tag mengikuti isi.
- **Isian** adalah padding: atas, kanan, bawah, kiri.
- **Tinggi** kartu, banner, lembar dan dialog mengikuti isi. Tinggi tombol, isian, chip, bilah dan medali tetap.
- Bila angka di sini berbeda dengan dokumen lain, yang berlaku angka di sini.

| Komponen | Lebar x tinggi | Isian | Celah | Sudut | Huruf | Tepi terang | Warna teks, latar terang | Warna teks, latar gelap |
|---|---|---|---|---|---|---|---|---|
| Tombol utama `.btn.wide` | 353 x 48 | 0 20 0 20 | 8 | 14 | Jakarta 15/21, 700 | - | #FFFCF3, #1E3B2C | #12210F, #B9D38A |
| Tombol utama di bilah bawah `.bar .btn` | 198,7 x 52 | 0 20 0 20 | 8 | 14 | Jakarta 15/21, 700 | - | #FFFCF3, #1E3B2C | #12210F, #B9D38A |
| Tombol sekunder di bilah bawah `.bar .btn2` | 152,3 x 52 | 0 18 0 18 | 8 | 14 | Jakarta 15/21, 700 | 1,5 #1E3B2C | #1E3B2C, - | #E9EFE0, - |
| Tombol bahaya `.btn.danger` | 198,7 x 52 | 0 20 0 20 | 8 | 14 | Jakarta 15/21, 700 | - | #FFFFFF, #B3261E | #3A1D1A, #F2B8B5 |
| Tombol ikon `.ibtn` | 48 x 48 | 1 6 1 6 | - | 24 | Jakarta 15/21, 400 | - | #1E3B2C, - | #E9EFE0, - |
| Chip biasa `.chip:not(.on)` | 58,1 x 44 | 8 14 8 14 | 6 | 14 | Jakarta 14/19,6, 600 | 1,5 #E4DDC8 | #1E3B2C, #FFFCF3 | #E9EFE0, #1B261F |
| Chip terpilih `.chip.on` | 103,1 x 44 | 8 14 8 14 | 6 | 14 | Jakarta 14/19,6, 700 | 2 #1E3B2C | #1E3B2C, #E3EAD2 | #E9EFE0, #26372B |
| Segmen wadah `.seg` | 353 x 52 | 4 4 4 4 | 4 | 16 | Jakarta 15/21, 400 | - | #1E3B2C, #F1EBD9 | #E9EFE0, #233029 |
| Segmen biasa `.seg button:not(.on)` | 112,3 x 44 | 1 6 1 6 | - | 12 | Jakarta 14/19,6, 600 | - | #4E5F53, - | #B2BFAE, - |
| Segmen terpilih `.seg button.on` | 112,3 x 44 | 1 6 1 6 | - | 12 | Jakarta 14/19,6, 700 | - | #1E3B2C, #FFFCF3 | #E9EFE0, #1B261F |
| Isian `.inp` | 318 x 52 | 0 14 0 14 | - | 14 | Jakarta 16/22,4, 400 | 1,5 #E4DDC8 | #1E3B2C, #FFFCF3 | #E9EFE0, #1B261F |
| Isian salah `.inp.bad` | 318 x 52 | 0 14 0 14 | - | 14 | Jakarta 16/22,4, 400 | 1,5 #B3261E | #1E3B2C, #FFFCF3 | #E9EFE0, #1B261F |
| Isian satu kata di kanan (satuan) `.affix .unit` | 16,8 x 19,6 | 0 0 0 0 | - | 0 | Jakarta 14/19,6, 400 | - | #4E5F53, - | #B2BFAE, - |
| Label isian `.fld>label` | 318 x 18,9 | 0 0 0 0 | - | 0 | Jakarta 13,5/18,9, 700 | - | #1E3B2C, - | #E9EFE0, - |
| Teks bantu `.hint` | 318 x 35 | 0 0 0 0 | - | 0 | Jakarta 12,5/17,5, 400 | - | #4E5F53, - | #B2BFAE, - |
| Teks galat `.errt` | 318 x 18,2 | 0 0 0 0 | 6 | 0 | Jakarta 13/18,2, 600 | - | #B3261E, - | #F2B8B5, - |
| Kartu `.card` | 353 x 218 | 0 0 0 0 | - | 22 | Jakarta 15/21, 400 | - | #1E3B2C, #FFFCF3 | #E9EFE0, #1B261F |
| Kartu form `.fcard` | 353 x 135,4 | 16 16 16 16 | - | 22 | Jakarta 15/21, 400 | 1,5 - | #1E3B2C, #FFFCF3 | #E9EFE0, #1B261F |
| Kartu form salah `.fcard.bad` | 353 x 227 | 16 16 16 16 | - | 22 | Jakarta 15/21, 400 | 1,5 #B3261E | #1E3B2C, #FFFCF3 | #E9EFE0, #1B261F |
| Baris daftar `.row` | 353 x 72 | 14 16 14 16 | 14 | 0 | Jakarta 15/21, 400 | - | #1E3B2C, - | #E9EFE0, - |
| Medali ikon `.medal` | 44 x 44 | 0 0 0 0 | - | 14 | Jakarta 15/21, 400 | - | #1E3B2C, #E3EAD2 | #E9EFE0, #26372B |
| Medali bulat akses cepat `.medal.round` | 62 x 62 | 0 0 0 0 | - | 31 | Jakarta 15/21, 400 | - | #1E3B2C, #E3EAD2 | #E9EFE0, #26372B |
| Kartu konteks `.ctx` | 353 x 87 | 12 14 12 14 | 12 | 18 | Jakarta 15/21, 400 | - | #FFFCF3, #1E3B2C | #12210F, #B9D38A |
| Kartu uang `.money` | 353 x 172 | 18 20 18 20 | - | 26 | Jakarta 15/21, 400 | - | #F6F1E4, #1E3B2C | #F6F1E4, #22352A |
| Banner salah `.banner.bad` | 353 x 63,2 | 12 14 12 14 | 10 | 16 | Jakarta 14/19,6, 400 | - | #B3261E, #FBE4E0 | #F2B8B5, #3A1D1A |
| Banner informasi `.banner.info` | 353 x 102,4 | 12 14 12 14 | 10 | 16 | Jakarta 14/19,6, 400 | - | #365B66, #DCE7EA | #9CC3CF, #1F3036 |
| Banner hasil `.banner.ok` | 353 x 44 | 12 14 12 14 | 10 | 16 | Jakarta 14/19,6, 400 | - | #2F6A35, #E1EDD5 | #A8D59A, #22352A |
| Tag `.tag` | 48,8 x 22,8 | 3 8 3 8 | - | 8 | Jakarta 12/16,8, 700 | - | #4E5F53, #F1EBD9 | #B2BFAE, #233029 |
| Tag berhasil `.tag.ok` | 44,3 x 22,8 | 3 8 3 8 | - | 8 | Jakarta 12/16,8, 700 | - | #2F6A35, #E1EDD5 | #A8D59A, #22352A |
| Langkah aktif `.steps div.on` | 172,5 x 29,5 | 8 0 0 0 | - | 0 | Jakarta 12,5/17,5, 600 | 4 #1E3B2C | #1E3B2C, - | #E9EFE0, - |
| Langkah belum `.steps div:not(.on)` | 172,5 x 29,5 | 8 0 0 0 | - | 0 | Jakarta 12,5/17,5, 600 | 4 #E4DDC8 | #4E5F53, - | #B2BFAE, - |
| Bilah atas `.top` | 393 x 64 | 8 12 8 8 | 8 | 0 | Jakarta 15/21, 400 | - | #1E3B2C, - | #E9EFE0, - |
| Judul bilah atas `.top h1` | 317 x 30,8 | 0 0 0 0 | - | 0 | Fraunces 22/30,8, 600, jarak -0,33px | - | #1E3B2C, - | #E9EFE0, - |
| Judul bagian `.h2` | 353 x 28 | 0 0 0 0 | - | 0 | Fraunces 20/28, 600, jarak -0,3px | - | #1E3B2C, - | #E9EFE0, - |
| Judul kartu `.h3` | 318 x 22,4 | 0 0 0 0 | - | 0 | Jakarta 16/22,4, 700 | - | #1E3B2C, - | #E9EFE0, - |
| Navigasi bawah `.nav` | 393 x 84 | 0 0 10 0 | - | 0 | Jakarta 15/21, 400 | 1 #E4DDC8 | #1E3B2C, #FFFCF3 | #E9EFE0, #1B261F |
| Item navigasi `.navi:not(.on)` | 78,6 x 56 | 1 6 1 6 | 4 | 0 | Jakarta 12,5/17,5, 500 | - | #4E5F53, - | #B2BFAE, - |
| Item navigasi aktif `.navi.on` | 78,6 x 56 | 1 6 1 6 | 4 | 0 | Jakarta 12,5/17,5, 700 | - | #1E3B2C, - | #E9EFE0, - |
| Pil navigasi aktif `.navi.on .pill` | 60 x 32 | 0 0 0 0 | - | 16 | Jakarta 12,5/17,5, 700 | - | #1E3B2C, #D7E4B4 | #E9EFE0, #2E4A33 |
| Tombol Catat `.fab` | 62 x 62 | 0 0 0 0 | - | 31 | Jakarta 12,5/17,5, 700 | 5 #F6F1E4 | #FFFCF3, #1E3B2C | #12210F, #B9D38A |
| Bilah bawah `.bar` | 393 x 81 | 12 16 16 16 | 10 | 0 | Jakarta 15/21, 400 | 1 #E4DDC8 | #1E3B2C, #FFFCF3 | #E9EFE0, #1B261F |
| Lembar bawah `.sheet` | 393 x 648,6 | 10 20 24 20 | - | 28 28 0 0 | Jakarta 15/21, 400 | - | #1E3B2C, #FFFCF3 | #E9EFE0, #1B261F |
| Pegangan lembar `.handle` | 40 x 4 | 0 0 0 0 | - | 2 | Jakarta 15/21, 400 | - | #1E3B2C, #E4DDC8 | #E9EFE0, #33433A |
| Judul lembar `.shead h2` | 185,6 x 33,6 | 0 0 0 0 | - | 0 | Fraunces 24/33,6, 600, jarak -0,48px | - | #1E3B2C, - | #E9EFE0, - |
| Dialog `.dialog` | 345 x 269,8 | 22 22 22 22 | - | 28 | Jakarta 15/21, 400 | - | #1E3B2C, #FFFCF3 | #E9EFE0, #1B261F |
| Judul dialog `.dialog h2` | 301 x 30,8 | 0 0 0 0 | - | 0 | Fraunces 22/30,8, 600 | - | #1E3B2C, - | #E9EFE0, - |
| Latar gelap `.scrim` | 393 x 852 | 0 0 0 0 | - | 0 | Jakarta 15/21, 400 | - | #1E3B2C, #142119 50% | #E9EFE0, #000000 60% |
| Meter panen `.meter` | 321 x 10 | 0 0 0 0 | - | 5 | Jakarta 15/21, 400 | - | #1E3B2C, #F1EBD9 | #E9EFE0, #233029 |
| Tab detail GH `.tab:not(.on)` | 71,4 x 56 | 0 2 0 2 | 2 | 14 | Jakarta 11/15,4, 600, jarak -0,11px | - | #4E5F53, - | #B2BFAE, - |
| Tab detail GH aktif `.tab.on` | 71,4 x 56 | 0 2 0 2 | 2 | 14 | Jakarta 11/15,4, 600, jarak -0,11px | - | #FFFCF3, #1E3B2C | #12210F, #B9D38A |
| Wadah tab detail GH `.tabs5` | 373 x 64 | 4 4 4 4 | 2 | 20 | Jakarta 15/21, 400 | - | #1E3B2C, #FFFCF3 | #E9EFE0, #1B261F |
| Baris rincian `.kv` | 321 x 38,3 | 9 0 9 0 | 12 | 0 | Jakarta 14,5/20,3, 400 | - | #1E3B2C, - | #E9EFE0, - |
| Kotak angka `.stat` | 100,3 x 95,6 | 10 12 10 12 | - | 14 | Jakarta 15/21, 400 | - | #1E3B2C, #F6F1E4 | #E9EFE0, #121A15 |
| Kerangka memuat `.skel` | 62 x 62 | 0 0 0 0 | - | 31 | Jakarta 15/21, 400 | - | #1E3B2C, - | #E9EFE0, - |
| Avatar `.avatar` | 44 x 44 | 1 6 1 6 | - | 22 | Jakarta 15/21, 700 | 1,5 #1E3B2C | #1E3B2C, #FFFCF3 | #E9EFE0, #1B261F |

Tanda "-" berarti tidak ada. Kerangka memuat memakai gradasi bergerak, lihat Animasi di SPESIFIKASI.md.

## Bayangan

| Dipakai di | Nilai CSS terang | Nilai CSS gelap |
|---|---|---|
| Segmen terpilih | `rgba(0, 0, 0, 0.12) 0px 1px 3px 0px` | `rgba(0, 0, 0, 0.12) 0px 1px 3px 0px` |
| Isian salah | `rgb(251, 228, 224) 0px 0px 0px 2px` | `rgb(58, 29, 26) 0px 0px 0px 2px` |
| Kartu, Kartu form, Kartu form salah, Wadah tab detail GH | `rgba(30, 59, 44, 0.08) 0px 1px 2px 0px, rgba(30, 59, 44, 0.22) 0px 8px 22px -10px` | `rgba(0, 0, 0, 0.3) 0px 1px 2px 0px, rgba(0, 0, 0, 0.6) 0px 8px 22px -10px` |
| Tombol Catat | `rgba(30, 59, 44, 0.45) 0px 6px 14px -4px` | `rgba(30, 59, 44, 0.45) 0px 6px 14px -4px` |
| Lembar bawah | `rgba(20, 33, 25, 0.25) 0px -8px 30px 0px` | `rgba(20, 33, 25, 0.25) 0px -8px 30px 0px` |

Urutan nilai: warna, geser x, geser y, kabur, sebar. `Modifier.shadow(elevation)` bawaan Compose tidak menghasilkan bayangan yang sama. Gambar sendiri dengan `drawBehind` dan `BlurMaskFilter`, atau `Modifier.dropShadow` bila versi Compose proyek sudah mendukung, lalu cocokkan dengan screenshot.
