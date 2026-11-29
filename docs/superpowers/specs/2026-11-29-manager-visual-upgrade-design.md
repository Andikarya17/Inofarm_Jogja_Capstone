# Upgrade visual pengelola mengikuti mockup Claude Design

Tanggal: 29 November 2026. Status: draf, menunggu persetujuan pengguna.

## Maksud

Pengguna ingin tampilan aplikasi Android **pengelola** naik kelas seperti inspirasi aplikasi fintech yang mereka temukan, **tanpa mengganti palet dan tanpa mengubah total tampilan Canopy**. Mockup semua layar pengelola sudah dibuat dan dinilai pengguna di kanvas Claude Design "Inofarm UI upgrade mockup" (https://claude.ai/artifact/Vm4xT2ysVQw1ck8PxkeTn4, versi 1795916257-c1a2, sudah termasuk suntingan jarak penanda langkah dari pengguna). Pengguna menyatakan mockup "udah oke".

Kata pengguna: hasil implementasi harus **sama persis dengan mockup**, tujuannya upgrade visual, dan **tidak boleh lebih jelek dari UI sekarang**.

## Tujuan

- Setiap layar pengelola yang ada artboard-nya tampil seperti artboard itu: warna, ukuran, jarak, sudut, bayangan, urutan blok, ikon dan teks label.
- Warna menandai jenis catatan secara konsisten di semua layar (tabel Token).
- Mode gelap, font 1,3/2,0 dan lebar 360 dp tetap bekerja seperti sesudah U8.
- Semua tes JVM dan lint tetap lulus; tes instrumentasi yang terdampak diperbarui.

## Bukan tujuan

- Tidak mengubah backend, API, kontrak, database, sinkronisasi atau aturan validasi.
- Tidak menambah fitur atau data baru. Angka contoh di mockup (EC/PPM, pola panen, investasi, email akun, nama pembeli sintetis) tidak masuk aplikasi; aplikasi tetap menampilkan data server.
- Tidak mengubah alur: Batal / Simpan → Ringkasan, antrean offline, Cek catatan, navigasi empat tab tetap.
- Tidak menambah warna di luar token `FarmColors` dan warna grafik Keuangan yang sudah ada.

## Anti-tujuan (gagal walau "jalan")

- Layar terlihat lebih ramai, kontras turun, atau teks terpotong dibanding sekarang.
- Mode gelap rusak (kartu putih di latar gelap, teks tak terbaca).
- Warna menjadi satu-satunya penanda status (status form tetap tertulis).
- Tag tes atau label TalkBack hilang.

## Arti "sama persis"

Diukur per layar dengan membandingkan tangkapan emulator `Inofarm_Botanical_API30` (mode terang, font 1,0) di samping artboard pada lebar 390 dp:

1. Token sama persis: hex warna, radius, tinggi kontrol, padding, ukuran dan ketebalan huruf diambil dari `project/ino.css` dan gaya inline artboard, dikonversi px CSS → dp 1:1 dan px font → sp 1:1.
2. Struktur sama: urutan blok, isi tiap kartu, posisi tombol dan ikon.
3. Teks label dan judul sama dengan artboard. Data (angka, nama GH, tanggal) berasal dari server.

Yang tidak bisa identik dan diterima: anti-aliasing dan metrik huruf Compose vs browser, bayangan Compose (`shadow` elevation) yang meniru `box-shadow` CSS, dan panjang konten nyata. Bila artboard menampilkan sesuatu yang aplikasi tidak punya datanya, atau aplikasi punya elemen yang tidak ada di artboard, pembangun **berhenti dan bertanya** ke pengguna, tidak menebak.

## Pendekatan

Tiga cara ditimbang (29 November 2026):

1. **Fondasi dulu, lalu layar per kelompok.** Komponen bersama di `core/design` dan `feature/FormCanopy.kt` diubah lebih dulu, lalu layar digarap mengikuti halaman kanvas, dicek emulator per kelompok. Seragam; awalnya semua layar berubah sekaligus sehingga tes UI perlu dicek.
2. Layar demi layar tanpa fondasi. Cepat terlihat, tetapi gaya ditulis berulang dan lama-lama berbeda.
3. Semua sekaligus. Cepat di atas kertas, sulit diperiksa dan dilacak.

**Dipilih pengguna: nomor 1.**

## Token visual (dari mockup)

| Peran | Nilai | Catatan Compose |
|---|---|---|
| Latar halaman pengelola | `#E9EEDF` (`FarmColors.Navigation`) | Sekarang `#F4F3E8`. Dark: tetap `ForestScheme.background`. |
| Kartu | `#FFFDF4`, radius 20, tanpa garis, bayangan `0 1px 2px rgba(20,43,35,.06), 0 6px 18px rgba(20,43,35,.07)` | Sekarang kartu bergaris `outlineVariant`. Dark: kartu forest dengan garis tipis seperti U8, tanpa bayangan. |
| Hero (satu per layar) | Gradasi 150° `#2B503D` 0% → `#1F3D30` 48% → `#132820` 100%, radius 24, padding 20, bayangan `0 10px 24px rgba(19,40,32,.22)`; label `#C4CEC3` 13, angka 30/800 | Strip konteks form memakai gradasi sama, berakhir 55%, radius 18. |
| Kegiatan, pengukuran, cek | `#365B66` di `#E7F0F2` | `FarmTone.Info` |
| Panen, greenhouse, budidaya | `#2B503D` di `#D4E4B7`; Cacat `#805016` di `#FFF0D9` | `FarmTone.Good` / `FarmTone.Amber` |
| Penjualan, harga, pembeli | `#8A5414` di `#F6EEDD` | Tone baru, warna dari grafik Keuangan yang sudah ada (`SalesInk`, `SalesPanel`) |
| Biaya, aset, laporan | `#142B23` di `#E6EBD9` | `FarmTone.Neutral` dengan tinta Ink (sekarang Brand) |
| Galat dan Batalkan saja | `#9A3029` di `#FCEBE7` | `FarmTone.Error` |
| Kotak ikon | 44/14, kecil 36/12, besar 56/18 | `FarmIconTile` |
| Bagian form | padding 14/16/16, radius 20, jarak 12; **Lengkap** garis 1,5 `#2B503D`, **Perlu diisi/salah** garis 1,5 `#9A3029`, belum disentuh tanpa garis; status tertulis di kepala bagian | `FarmFormSection` mendapat status |
| Isian | tinggi 50, radius 13, garis `#D3DBCB`, fokus 1,5 `#2B503D`, nominal besar 22/700 | |
| Penanda langkah | dua kolom, bar 5 dp radius 3 (`#2B503D` aktif, `#D3DBCB` belum), label 12,5 rata tengah di bawah bar, jarak ke kartu berikut seperti artboard sesudah suntingan pengguna | `FarmStepIndicator` |
| Tombol | utama 52/16 `#2B503D`; garis `#687970`; sekunder `#E6EBD9`; kecil 44/14 | |
| Bar bawah form | `#FFFDF4`, bayangan atas, grid 1fr / 1,4fr | `FarmFormBar` |
| Dock | tetap forest dengan Catat di tengah | sudah ada |

Nilai mode gelap: setiap peran dipetakan ke padanan `ForestScheme` yang sudah ada, tanpa hex baru. Tone Penjualan di mode gelap memakai pasangan yang sudah dipakai panel penjualan Keuangan: permukaan `FarmColors.WarningSurfaceDark`, tinta `ForestScheme.secondary` (`#DCC28C`). (Keputusan Claude dari kode `FinanceOverviewScreen.kt`.)

## Urutan kerja

Satu branch baru dari `ui-pengelola-u1-u3` (U1–U8 belum di-merge). Satu commit per fase, masing-masing setelah tes lulus.

- **F0 Fondasi:** token, tone Penjualan, kartu, hero, kotak ikon, bagian form berstatus, isian, penanda langkah, tombol, bar bawah, latar pengelola.
- **F1 Ringkasan usulan + Beranda dan greenhouse:** Beranda, Riwayat, Detail panen, sheet Catat (artboard halaman Ringkasan), Beranda perlu perhatian, Detail GH Ringkasan dan Panen, Tanam saat ini, Rekap panen, Dasbor pengukuran, Wizard.
- **F2 Catat dan form:** form kegiatan (dua artboard), panen, penjualan, pembayaran, penyusutan, Ringkasan, Detail kegiatan.
- **F3 Keuangan:** grafik dan penjualan, biaya standar, penjualan musim, unduh Excel, biaya nyata, riwayat keuangan, evaluasi, investasi.
- **F4 Kelola:** Kelola, pengaturan GH, nonaktifkan, pekerja dan akun, detail akun, data master, ubah bahan, harga perorangan, daftar pembeli.
- **F5 Cek catatan dan status:** inbox cek, cek satu isian, belum terkirim, lampiran, kosong/galat/memuat, snackbar dan dialog buang perubahan.

Setiap fase: baca artboard → catat selisih dengan layar sekarang → ubah → tangkap emulator → bandingkan berdampingan → perbaiki → tes JVM + lint → periksa mode gelap, font 1,3 dan 360 dp → commit. Sebelum F1–F5 dimulai, pembangun mendaftar elemen artboard yang butuh data yang tidak ada dan menanyakannya sekaligus.

## Pemeriksaan

- `./scripts/build-android.ps1 -JavaHome $env:JAVA_HOME` (JVM + lint, 0 error).
- Tangkapan emulator per layar disimpan di `outputs/manager-visual-upgrade-20261129/`, berdampingan dengan artboard.
- Instrumentasi terfokus untuk layar yang berubah (`FinanceAdminUiTest`, `FinanceOverviewUiTest`, tes form pengelola) di emulator dengan fixture.
- Database pengguna tidak ditulis; kalau perlu backend nyata, hanya baca terhadap `inofarm_finance_local` tanpa menyimpan, atau `inofarm_test`.
- Bukti dan batas ditulis di `docs/context/MANAGER_VISUAL_UPGRADE_EVIDENCE_20261129.md` dan ringkasannya di `CLAUDE.md`.

## Diserahkan ke pembangun

Nama fungsi dan pemecahan file Compose, cara meniru `box-shadow` di Compose, urutan layar di dalam satu fase, dan pembaruan tag tes, selama hasil layar sama dengan artboard dan tag yang dipakai tes tetap ada atau tesnya diperbarui.

## Keputusan yang dibuat Claude (bisa dikoreksi)

- Mode gelap dipetakan ke `ForestScheme` yang ada, karena mockup hanya mode terang.
- Branch baru dari `ui-pengelola-u1-u3`.
- Angka contoh mockup tidak dibawa ke aplikasi.

## Layar pekerja (keputusan pengguna, 29 November 2026)

Pekerja **ikut berubah**. Karena tidak ada artboard pekerja, "sama persis" untuk pekerja berarti: komponen bersama (latar, kartu, kotak ikon dan tone, bagian form berstatus, isian, penanda langkah, tombol, bar bawah, strip konteks) tampil sama dengan versi pengelola di mockup. Struktur layar pekerja, alur Simpan sebagai draf / Periksa / Kirim, dan dock dua tab tidak diubah. Fase **F6 Pekerja** ditambahkan sesudah F5: tangkap Beranda, satu greenhouse, sheet Catat, form kegiatan/pengukuran/panen, Periksa dan Riwayat pekerja di emulator, bandingkan dengan sebelum, periksa mode gelap/font 1,3/360 dp, dan jalankan tes pekerja yang terdampak (`FinanceEntryUiTest` bagian pekerja). Bila sebuah komponen bersama membuat layar pekerja tampak salah, pembangun bertanya sebelum membuat varian khusus.
