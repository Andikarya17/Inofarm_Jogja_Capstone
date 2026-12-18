# Audit navigasi pengelola Inofarm | Astra | 13 Desember 2026

## Latar dan cara uji

Staf Inofarm menyampaikan tiga kesulitan. Mereka bingung mengikuti alur, sulit mengenali fungsi ikon dan sulit menemukan fitur. Saya mencoba tugas dari nama yang biasa dipakai di kebun, lalu memeriksa kode setelah penjelajahan. Ini penilaian satu pemeriksa dengan Impeccable untuk Android native dan antislop AFTER. Tidak ada wawancara atau pengukuran waktu staf. Audit sebelumnya tidak dibuka.

| Aspek | Yang diperiksa |
|---|---|
| APK dan commit | com.inofarm.jogja.finance 0.3.0. main lokal dan GitHub sama, 40e0042 pada 12 Des 12.18.47 WIB. APK diperbarui 12.21.53 WIB hari itu. Sesuai pemeriksaan waktu, tidak dipasang ulang. Waktu tidak membuktikan isi biner identik. |
| Perangkat | Inofarm_Botanical_API30, Android API 30, 1080 × 2340, 440 dpi, potret, tema terang. Interaksi ADB, tangkapan layar dan batas teks UI Automator. |
| Backend | Laravel lokal 127.0.0.1 port 8000, /up mengembalikan 200. MySQL proyek awalnya mati, dinyalakan pada port 3307 dengan direktori data yang sudah ada. |
| Data | inofarm_finance_local dari .env. Sesi Pengelola 1. Nama dan angka menggambarkan isi saat uji, termasuk entri bernama UJI. Tidak menyimpulkan semua baris adalah kegiatan produksi. |
| Bukti | 25 gambar pilihan (`evidence/ux-navigasi-pengelola-astra-20261213/`; artefak lokal belum tersedia di repo), masing-masing 540 × 1170. Gambar asli di folder sementara. Layar Masuk memuat alamat email sehingga tidak disertakan dalam pilihan. Angka koordinat memakai ukuran asli. |
| Batas | Tanpa perubahan kode, konfigurasi proyek, migrasi, seed, commit atau push. Tidak mengirim formulir akhir. Keluar dan login manual oleh pemilik untuk menguji akses kembali. |

## Ringkasan

**23/40** menurut Nielsen. **0 P0, 5 P1, 6 P2, 2 P3.** P0 berarti antarmuka menutup seluruh jalan, P1 sangat membingungkan, P2 mengganggu dengan jalan lain, P3 polesan. Stok kosong adalah batas data dan tidak otomatis dihitung sebagai P0.

1. **Identitas dan umur tanaman perlu jelas sebelum mencatat.** GH1 dan GH 1 muncul bersama. Sweet Hami terlihat berumur 3 hari dan 7 hari. GH3 bahkan menunjukkan HSS -6.
2. **Jalur keluar uang tidak lengkap bagi pengguna awam.** Benih mudah dikenali dari contoh. Untuk gaji atau sewa, pengguna harus meninggalkan Catat dan mencari Pembayaran di bagian terbawah Keuangan.
3. **Sasaran ketukan berubah setelah memilih jenis riwayat.** Ketukan yang ditujukan ke Panen membuka grafik EC. Ikon keranjang pada grafik ikut mengaburkan salah arah itu.

Tiga keluhan punya bukti, dengan satu nuansa. Tanda tambah di tengah cukup menonjol. Masalah ikon yang lebih besar ialah lambang yang sama dipakai untuk tugas berbeda dan label penjelas yang terpotong.

## Penilaian

Skala 0 sampai 4. Nilai 0 berarti tidak terpenuhi, 2 terpenuhi sebagian, 4 sangat baik. Skor ini penilaian antarmuka, bukan persentase staf yang berhasil.

| Heuristik Nielsen | Nilai | Alasan |
|---|---:|---|
| Status sistem terlihat | 3 | Memperbarui, waktu pembaruan, Terkirim dan langkah form terlihat. Asal umur tanaman tidak dijelaskan. |
| Sesuai dunia pengguna | 2 | Benih dan Sewa tanah mudah dipahami. TC, FC, VC dan alokasi harus diterjemahkan sendiri. |
| Kendali dan kebebasan | 3 | Ubah, Batal dan Buang dapat dipakai. Kembali dari detail memberikan jalan keluar. |
| Konsistensi | 1 | Umur berbeda, nama aksi pembayaran berubah dan chip berpindah. |
| Pencegahan kesalahan | 2 | Ringkasan membantu memeriksa nominal. Nama GH hampir sama tanpa pembeda di pemilih. |
| Mengenali tanpa mengingat | 2 | Contoh bahan membantu. Jalur gaji dan lokasi Varietas harus diingat. |
| Efisiensi dan fleksibilitas | 2 | Ada pintasan Beranda dan filter rinci, tetapi pembayaran membutuhkan guliran panjang. |
| Tata visual sederhana | 3 | Angka utama, judul dan tombol bawah jelas. Panel Keuangan memuat beberapa tujuan sekaligus. |
| Mengenali dan memperbaiki kesalahan | 3 | Simpan kosong membawa ke pilihan HSS/HST dan menghitung masalah lain. Saran ganti musim buntu. |
| Bantuan dan penjelasan | 2 | Contoh dan alasan stok kosong membantu. Aturan minimal satu isian kegiatan baru muncul saat gagal. |
| **Total** | **23** | **Dari 40** |

### Beban kognitif

Penilaian menyeluruh untuk jalur yang diuji. Gagal berarti ada hambatan nyata pada jalur penting.

| Pemeriksaan | Hasil | Bukti |
|---|---|---|
| Satu fokus per layar | Gagal | Keuangan memadukan biaya standar, penjualan, perbandingan, laporan, kelayakan dan pembayaran. |
| Maksimal empat informasi per kelompok | Gagal | Kelola memuat tujuh GH aktif dalam satu daftar, termasuk dua nama hampir sama. |
| Pengelompokan | Lulus | Catat (`evidence/ux-navigasi-pengelola-astra-20261213/catat.png`; artefak lokal belum tersedia di repo) membagi Budidaya dan Uang masing-masing dua pilihan. |
| Hierarki visual | Lulus | Tombol Catat terangkat di tengah dan total biaya (`evidence/ux-navigasi-pengelola-astra-20261213/uang1.png`; artefak lokal belum tersedia di repo) paling menonjol. |
| Satu keputusan setiap kali | Gagal | Di Penjualan, pilihan pembeli sudah aktif sebelum pengguna mengetahui stok kosong. |
| Maksimal empat pilihan | Gagal | Untuk apa (`evidence/ux-navigasi-pengelola-astra-20261213/payment.png`; artefak lokal belum tersedia di repo) memberi tujuh pilihan sekaligus. |
| Tanpa mengingat dari layar lain | Gagal | Pengguna harus mengingat varietas atau tanggal untuk membedakan GH dan umur. |
| Kerumitan dibuka bertahap | Lulus | Penyemprotan dibuka bila perlu. Rincian transaksi ditinjau terpisah di Ringkasan. |

### Uji tugas

Hasil menunjukkan apakah pintu tugas ditemukan. Kolom terakhir membatasi apa yang benar-benar dijalankan.

| Tugas | Jalan yang ditempuh | Hasil | Hambatan dan titik berhenti |
|---|---|---|---|
| Masuk lagi setelah sesi berakhir | Avatar P1 → Keluar → Masuk → pemilik login → Beranda | Langsung ketemu untuk masuk ulang | Email terisi, Bukan saya tersedia. Sesi awal aktif. Kedaluwarsa otomatis belum diuji. |
| Catat kegiatan dan ukur GH1 | Catat → Musim 4 → GH1 → Kegiatan → HSS → Sebelum inject | Ketemu setelah menebak | Uji Simpan kosong, pilih HSS dan waktu ukur, Batal → Lanjut mengisi, isi umur uji, batalkan pilihan ukur untuk menguji syarat minimal, lalu Buang. Tidak menguji angka EC sampai Ringkasan. |
| Belanja benih | Catat → Biaya → Biaya variabel per GH (`evidence/ux-navigasi-pengelola-astra-20261213/uang.png`; artefak lokal belum tersedia di repo) → Benih → Simpan | Langsung ketemu | Nominal uji Rp10.000 terlihat di Ringkasan (`evidence/ux-navigasi-pengelola-astra-20261213/ringkas.png`; artefak lokal belum tersedia di repo). Ubah → Batal → Buang (`evidence/ux-navigasi-pengelola-astra-20261213/buang.png`; artefak lokal belum tersedia di repo). Tidak menekan Simpan akhir. |
| Catat penjualan | Catat → Penjualan → Ganti musim | Gagal melanjutkan | Form langsung ditemukan. Stok kosong (`evidence/ux-navigasi-pengelola-astra-20261213/jual.png`; artefak lokal belum tersedia di repo) dan hanya Musim 4 (`evidence/ux-navigasi-pengelola-astra-20261213/ganti.png`; artefak lokal belum tersedia di repo). Tidak ada transaksi uji. |
| Mulai tanam di GH kosong | Beranda → Belum ikut musim → Kelola → GH2 | Ketemu setelah menebak | Menemukan Mulai semai. Berhenti sebelum menekan Masukkan atau Mulai semai. |
| Lihat panen | Riwayat → Pengukuran → salah masuk Tren → kembali → Panen (`evidence/ux-navigasi-pengelola-astra-20261213/rpanen.png`; artefak lokal belum tersedia di repo) → Rekap panen (`evidence/ux-navigasi-pengelola-astra-20261213/rekap.png`; artefak lokal belum tersedia di repo) | Ketemu setelah menebak | GH1 menunjukkan 0 kg dan target belum ada. Untuk hasil lama, detail laporan Musim 2 menunjukkan 361 kg. |
| Tambah varietas | Beranda → GH1 → geser pilihan tab lewat Kegiatan dan Panen → Pengaturan → Pengaturan greenhouse → Varietas | Ketemu setelah menebak | Daftar empat varietas aktif dengan tombol + kanan atas. Berhenti sebelum menambah. |
| Gaji atau sewa | Catat → Biaya → kembali → Keuangan → Biaya nyata → Pembayaran → GH1 → Catat pembayaran | Ketemu setelah menebak | Catat belanja (`evidence/ux-navigasi-pengelola-astra-20261213/payment.png`; artefak lokal belum tersedia di repo) memuat Tenaga kerja dan Sewa tanah. Tidak mengisi nominal. |
| Unduh laporan | Beranda → Laporan musim → Musim 2 → gulir ke Unduh PDF laporan dan Unduh Excel (`evidence/ux-navigasi-pengelola-astra-20261213/lapdet2.png`; artefak lokal belum tersedia di repo) | Langsung ketemu | Menemukan kedua tombol. Tidak mengunduh atau membuka berkas karena batas tanpa penyimpanan. |
| Periksa catatan pekerja | Beranda → Cek catatan (`evidence/ux-navigasi-pengelola-astra-20261213/cek1.png`; artefak lokal belum tersedia di repo) → Belum dicek → Kegiatan lalu Panen | Langsung ketemu | Keduanya sudah dicek. Tidak ada catatan tertunda untuk dicoba. |

## Temuan prioritas

Tidak ada P0 yang terbukti. Rujukan kode relatif terhadap [folder feature Android](../../android/app/src/main/java/com/inofarm/jogja/feature/). Bukti layar dan kode dipisahkan dari perkiraan dampak. Nomor R merujuk pada aturan antislop, sedangkan tingkat P mengikuti dampak pada tugas.

### 01 · P1 · Umur tanaman tampak saling membantah (R-39)

**Layar.** Pada 13 Desember, Beranda (`evidence/ux-navigasi-pengelola-astra-20261213/musim.png`; artefak lokal belum tersedia di repo) menulis Sweet Hami semai 11 Des, HSS 3. Detail GH1 (`evidence/ux-navigasi-pengelola-astra-20261213/gh.png`; artefak lokal belum tersedia di repo) menulis HSS 7. Catat kegiatan (`evidence/ux-navigasi-pengelola-astra-20261213/kegiatan.png`; artefak lokal belum tersedia di repo) baru memberi konteks bahwa HSS 7 diisi 11 Des. Di Beranda, Yellow hami semai 20 Des tampil HSS -6. Musim 4 berstatus Berjalan mulai 20 Des. Keuangan (`evidence/ux-navigasi-pengelola-astra-20261213/uang1.png`; artefak lokal belum tersedia di repo) juga menulis “20 Des 2026 sampai sekarang”.

**Kode.** farmseason/FarmSeasonHome.kt:241 dan farmseason/FarmSeasonRules.kt:99–100 memakai selisih hari + 1. managerhome/ManagerDetailCanopy.kt:55–56 dan 145–146 membaca manual_age. Jadi kedua angka memiliki dasar berbeda. Penyebab tanggal masa depan dalam data tidak diperiksa.

**Dampak yang mungkin.** Pengelola dapat menyalin angka kalender ke catatan manual atau menganggap umur terakhir sebagai umur hari ini. **Saran.** Tampilkan “Terakhir dicatat HSS 7, 11 Des” dengan label yang sama di dua tempat. Bila umur kalender tetap diperlukan, beri label “3 hari sejak semai”. Untuk tanggal mendatang tampilkan “Tanggal semai 20 Des, belum tiba”. Pertahankan input manual.

### 02 · P1 · Nama GH hampir sama dan tahap mulai tanam tidak jelas (R-15, R-39)

**Layar.** Beranda (`evidence/ux-navigasi-pengelola-astra-20261213/musim.png`; artefak lokal belum tersedia di repo) memuat GH1 yang sudah ditanami dan GH 1 yang belum ikut musim. Kelola (`evidence/ux-navigasi-pengelola-astra-20261213/kelola.png`; artefak lokal belum tersedia di repo) memperlihatkan keduanya, ditambah GH 1 Musim 4. Pemilih pembayaran (`evidence/ux-navigasi-pengelola-astra-20261213/pilih.png`; artefak lokal belum tersedia di repo) hanya menampilkan nama. Untuk GH2, Beranda menawarkan Masukkan sedangkan Kelola menawarkan Mulai semai.

**Kode.** farmseason/FarmSeasonHome.kt:146–148 memanggil onAddToSeason. admin/Kelola.kt:245 dan FinanceRoot.kt:310 mengarah ke proses mulai tanam. Dua langkah itu berbeda. Tidak ada bukti bahwa GH1 dan GH 1 adalah satu entitas.

**Dampak yang mungkin.** Salah memilih tujuan biaya atau melewatkan tahap memasukkan GH ke musim. **Saran.** Sertakan varietas, musim atau status kosong di semua pemilih. Jelaskan urutan “Pilih musim untuk GH ini” lalu “Mulai semai” sesuai keadaan. Jangan menggabungkan data berdasarkan nama.

### 03 · P1 · Gaji dan sewa tersembunyi di jalur pembayaran (R-15, R-16)

**Layar.** Catat (`evidence/ux-navigasi-pengelola-astra-20261213/catat.png`; artefak lokal belum tersedia di repo) menjanjikan Biaya dengan keterangan Uang keluar. Lembar berikutnya (`evidence/ux-navigasi-pengelola-astra-20261213/uang.png`; artefak lokal belum tersedia di repo) hanya menyebut biaya variabel dan aset. Di bawah Keuangan, Biaya nyata (`evidence/ux-navigasi-pengelola-astra-20261213/uang5.png`; artefak lokal belum tersedia di repo) diberi tanda Rujukan. Pembayaran → pilih GH → Catat pembayaran membuka Catat belanja (`evidence/ux-navigasi-pengelola-astra-20261213/payment.png`; artefak lokal belum tersedia di repo). Benih juga muncul di sana. Teks Biaya nyata menyebut biaya variabel ikut masuk TC, sementara subjudul halaman berikutnya menyatakan “Rujukan, tidak dipakai angka musim”.

**Kode.** ManagerSheets.kt:179–181, financehome/FinanceOverviewScreen.kt:218–225, FinanceRoot.kt:1432, expenses/FinancialEntryScreen.kt:119 dan expenses/SpendEntryScreen.kt:63.

**Dampak yang mungkin.** Staf bisa memakai Tambah baris lain dalam biaya variabel untuk gaji atau mengira benih perlu dicatat dua kali. Tidak ada transaksi ganda yang diuji. **Saran.** Tambahkan akses “Bayar gaji atau sewa” ke form pembayaran yang ada. Bedakan biaya standar dengan uang yang dibayar memakai contoh. Jelaskan kapan pencatatan sekali sudah cukup.

### 04 · P1 · Tombol Panen berpindah saat jenis riwayat diganti (R-05, R-04)

**Layar.** UI Automator mencatat batas teks Panen pada Kegiatan (`evidence/ux-navigasi-pengelola-astra-20261213/riwayat.png`; artefak lokal belum tersedia di repo) di y 367–416 dan pada Pengukuran (`evidence/ux-navigasi-pengelola-astra-20261213/ru.png`; artefak lokal belum tersedia di repo) di y 638–687. Selisih 271 piksel. Ketukan di x 691, y 390 benar-benar membuka Tren pengukuran. Saat Panen (`evidence/ux-navigasi-pengelola-astra-20261213/rpanen.png`; artefak lokal belum tersedia di repo) dipilih, kartu Rekap panen muncul di atas deretan. Saat Biaya GH (`evidence/ux-navigasi-pengelola-astra-20261213/rbiaya.png`; artefak lokal belum tersedia di repo) dipilih, kartu dan Filter hilang.

**Kode.** FinanceRoot.kt:1484, 1492 dan 1513–1519 memasang kartu bersyarat. Tren memakai HarvestRow yang menggambar keranjang di managerhome/ManagerDetailCanopy.kt:89.

**Dampak.** Pengguna harus mencari kembali pilihan setelah mengetuk. **Saran.** Pertahankan deretan jenis di atas kartu dinamis. Tempatkan tren dan rekap di bawahnya, gunakan grafik garis untuk tren dan beri tempat cukup untuk kata Pengukuran.

### 05 · P1 · Pengukuran diberi tanda wajib meski bisa dilewati (R-16, R-39)

**Layar.** Form (`evidence/ux-navigasi-pengelola-astra-20261213/valid2.png`; artefak lokal belum tersedia di repo) memuat “Pengukuran”, “Wajib” dan “Kosongkan semua bila tidak mengukur”. Simpan kosong mula-mula meminta HSS atau HST. Sesudah umur diisi tanpa kegiatan, pesan meminta sedikitnya satu dari lima bagian.

**Kode.** activities/EntryForm.kt:172 dan 207 menetapkan label serta petunjuk. activities/domain/EntryDraft.kt:75–80 mewajibkan umur dan minimal satu bagian. EC diperlukan saat blok pengukuran diisi.

**Dampak yang mungkin.** Pekerja yang hanya menyemprot bisa merasa harus mengisi angka EC. **Saran.** Tulis “Isi minimal satu bagian” sebelum pilihan kegiatan. Gunakan “Pengukuran bila dilakukan” dan “EC wajib bila mengukur”. Tampilkan satuan EC seperti pada kartu GH.

## Temuan lain

| ID | Tingkat | Bukti dan dampak | Perbaikan |
|---|---|---|---|
| 06 | P2 | Jual dari musim lain (`evidence/ux-navigasi-pengelola-astra-20261213/jual.png`; artefak lokal belum tersedia di repo) mengarah ke musim yang sama (`evidence/ux-navigasi-pengelola-astra-20261213/ganti.png`; artefak lokal belum tersedia di repo). sales/SaleEntryScreen.kt:366. | Tawarkan Ganti musim hanya bila ada alternatif. Jelaskan stok untuk musim aktif. |
| 07 | P2 | Pengaturan (`evidence/ux-navigasi-pengelola-astra-20261213/setting2.png`; artefak lokal belum tersedia di repo) menempatkan Nonaktifkan greenhouse di area bekas navigasi. Saat hendak ke Riwayat saya salah mengetuk baris itu. Pemeriksaan terbuka, langsung saya tutup lewat X. GH1 kembali tampil Aktif. admin/Kelola.kt:434 membuka langkah pemeriksaan. | Pisahkan aksi sensitif dari jalur kembali dan pertahankan pemeriksaan sebelum tindakan. |
| 08 | P2 | Detail (`evidence/ux-navigasi-pengelola-astra-20261213/gh.png`; artefak lokal belum tersedia di repo) awalnya menampilkan empat tab. Pengaturan baru terlihat setelah deretan bergeser. Di dalamnya ada lagi Pengaturan greenhouse, baru Varietas (`evidence/ux-navigasi-pengelola-astra-20261213/setting2.png`; artefak lokal belum tersedia di repo). | Beri akses langsung “Varietas dan pengaturan” dari GH. |
| 09 | P2 | Keuangan (`evidence/ux-navigasi-pengelola-astra-20261213/uang1.png`; artefak lokal belum tersedia di repo) memakai TC per GH dan singkatan FC/VC. Angka standar mudah disangka kas yang keluar. | Dahulukan “Total biaya musim”, “Biaya tetap” dan “Biaya variabel”. |
| 10 | P2 | Ikon laci (`evidence/ux-navigasi-pengelola-astra-20261213/drawer.png`; artefak lokal belum tersedia di repo) memperlihatkan dua daun dengan nama “Inofarm J…”. ADB menemukan paket finance dan finance.performance. Belum dipetakan ikon mana milik paket mana. | Bila dipasang bersamaan, bedakan nama awal dan beri tanda pada versi uji. |
| 11 | P2 | Penjualan (`evidence/ux-navigasi-pengelola-astra-20261213/jual.png`; artefak lokal belum tersedia di repo) menulis “Musim dipilih di sheet Catat” dan hanya memuat Musim 4 meski sebelumnya GH1 dipilih. Stok mencakup GH1 dan GH3. | Sebut “Penjualan Musim 4, stok GH1 dan GH3” sebelum memilih pembeli. |
| 12 | P3 | Ringkasan (`evidence/ux-navigasi-pengelola-astra-20261213/ringkas.png`; artefak lokal belum tersedia di repo) memakai Simpan lagi setelah Simpan pertama. Langkah 1 dan 2 sudah terlihat. | Pertahankan kedua tombol. Tambah “Periksa dulu di Ringkasan” pada langkah pertama. |
| 13 | P3 | Filter Cek catatan (`evidence/ux-navigasi-pengelola-astra-20261213/cek1.png`; artefak lokal belum tersedia di repo) memakai kaca pembesar, Filter Riwayat hanya teks. | Pakai corong dengan label Filter di keduanya. |

### Dampak menurut persona

Ini dugaan untuk diuji bersama staf, bukan kutipan pengguna.

- **Pemula** dapat berhenti di Masukkan karena belum tahu hubungannya dengan Mulai semai. Tombol + untuk Varietas baru terlihat setelah dua halaman pengaturan.
- **Pengguna satu tangan di kebun** dapat salah ketuk saat chip Panen bergeser. Tombol kembali kiri atas di Pengaturan greenhouse jauh dari area navigasi bawah. Jangkauan ibu jari belum diukur pada ponsel fisik.
- **Staf budidaya tanpa latar akuntansi** mungkin memilih Biaya variabel untuk gaji karena Tenaga kerja tersembunyi di Pembayaran. Istilah Rujukan tidak menjelaskan pengaruh pembayaran terhadap angka musim.

## Yang perlu dipertahankan

- Beranda menyediakan Cek catatan dengan keterangan “Catatan dari pekerja” dan Laporan musim dengan “PDF dan Excel”. Tujuan jelas sebelum diketuk.
- Catat menampilkan musim, GH dan varietas serta empat pilihan. Ringkasan benih mengulang GH, musim, nominal dan waktu.
- Validasi mengarahkan pengguna ke kesalahan pertama. Batal memberi pilihan Lanjut mengisi dan Buang. Uji Lanjut mengisi mempertahankan HSS.
- Rekap membedakan hasil 0 kg dari target yang belum ada. Detail arsip menerangkan bahwa angka disimpan saat penutupan.
## Saran

### Peta menu usulan

Pertahankan lima posisi bawah supaya staf tidak perlu belajar ulang. Nama berikut adalah usulan.

| Menu | Isi utama |
|---|---|
| Beranda | Perlu perhatian, Cek catatan, Rekap panen, Laporan musim, lalu daftar GH per musim. Pindahkan Tambah greenhouse ke Kelola bila jarang dipakai. |
| Riwayat | Kegiatan, Pengukuran, Panen, Biaya GH pada posisi tetap. Filter dan kartu terkait berada di bawah jenis. |
| Catat | Kegiatan dan ukur, Panen, Uang keluar, Penjualan. Tampilkan cakupan GH untuk kegiatan dan cakupan musim untuk penjualan. |
| Keuangan | Biaya musim, Penjualan, Pembayaran dan aset, Laporan dan kelayakan. Beri pintasan pembayaran di bagian atas. |
| Kelola | Greenhouse, Orang, Data master, Akun dan pemeliharaan. Dalam satu GH, tampilkan Varietas tanpa perlu membuka pengaturan dua kali. |

### Alur yang disederhanakan

- **Kegiatan** → periksa GH dan varietas → isi umur manual → pilih bagian yang dikerjakan → Simpan → Ringkasan → Ubah atau Simpan.
- **Uang keluar** → Belanja bahan / Bayar gaji atau sewa / Beli aset → periksa GH → isi jumlah dan waktu → Ringkasan. Pakai formulir yang sudah ada dan pertahankan aturan perhitungan.
- **Tanam** → pilih GH kosong → jelaskan apakah sudah ikut musim → pilih musim bila perlu → Mulai semai. Jelaskan akibat tiap langkah sebelum konfirmasi.
- **Penjualan** → cek musim dan stok → pilih pembeli bila stok tersedia → isi penjualan. Saat kosong, arahkan ke informasi panen yang relevan.
- **Laporan musim** → pilih musim selesai → tampilkan pintasan PDF dan Excel dekat judul serta di akhir laporan.

### Perbaikan yang cukup lewat teks

| Sekarang | Usulan |
|---|---|
| Masukkan | Masukkan ke musim |
| Biaya variabel per GH | Belanja bahan untuk satu GH |
| Catat pembayaran → Catat belanja | Catat pembayaran di kedua tempat |
| Tenaga kerja | Upah pekerja |
| Biaya nyata | Uang yang sudah dibayar dan aset |
| Pengukuran · Wajib | Pengukuran bila dilakukan |
| Kosongkan semua bila tidak mengukur | Bila mengukur, isi EC. PPM, pH dan suhu boleh kosong. |
| Musim dipilih di sheet Catat | Musim dipilih di menu Catat |
| TC GH1 | Total biaya GH1 |
| Belum ada catatan yang cocok dengan filter ini | Belum ada catatan untuk pilihan ini |

Mengubah teks tidak mengatasi posisi chip, nama GH yang mirip, tanggal masa depan atau musim tanpa pilihan lain. Keempatnya perlu perubahan perilaku tampilan.

### Ikon menu dan tindakan

Penilaian visual memakai bentuk yang terlihat dan keterkaitannya dengan tindakan (antislop R-04). Pertahankan label teks di bawah ikon. Uji garis dan ukuran ikon pada ponsel di kebun sebelum membesarkan semua ikon. Pada Beranda (`evidence/ux-navigasi-pengelola-astra-20261213/top.png`; artefak lokal belum tersedia di repo), lingkaran Catat paling mudah dikenali. Ikon lain berupa garis kecil dengan bobot mirip, terutama di bilah bawah.

| Menu dan ikon sekarang | Usulan | Alasan |
|---|---|---|
| Beranda, rumah | Pertahankan | Cocok untuk kembali ke awal. |
| Riwayat, jam | Jam dengan panah balik | Jam juga berarti Waktu dan Jadwal kegiatan. Panah membedakan masa lalu. |
| Catat, + besar | Pertahankan + dengan Catat | Menonjol dan mudah dijangkau. + sendiri juga dipakai untuk tambah GH dan varietas. |
| Keuangan, lembar bergaris | Dompet dan Rp | Lembar menyerupai Laporan musim. Rp menandai urusan uang. |
| Kelola, penggeser | Greenhouse dan roda gigi | Penggeser menyerupai filter. Kelola juga memuat orang dan GH. |
| Bulan, avatar P1, Keluar dengan panah pintu | Pertahankan, beri nama aksesibel untuk tema dan akun | Bulan cocok untuk tema gelap, inisial menandai akun, pintu menunjukkan keluar. |
| Cek catatan, papan centang | Pertahankan | Sesuai tugas pemeriksaan. Salin daftar juga memakai papan centang, ganti yang itu dengan dua lembar. |
| Tambah greenhouse, bangunan + | Pertahankan | Menunjukkan objek dan aksi. |
| Rekap panen, batang di Beranda dan keranjang di Riwayat | Keranjang dengan batang di kedua tempat | Satu tujuan lebih mudah dikenali dengan satu lambang. |
| Laporan musim, dokumen | Pertahankan | Cocok untuk laporan yang dapat diunduh. |
| Kegiatan, tetes | Papan kegiatan dan pensil | Tetes tidak mewakili penyemprotan, stadia atau catatan. Cadangkan tetes untuk pengukuran dan target EC. |
| Panen, keranjang | Pertahankan | Cocok untuk hasil petik dan kualitas panen. |
| Tren pengukuran, keranjang | Grafik garis dengan tetes | Keranjang memberi kesan hasil panen. |
| Biaya dan biaya variabel, dompet | Dompet dengan panah keluar | Menandai arah uang. |
| Penjualan dan Harga perorangan, panah naik | Struk penjualan dan label harga | Panah menyiratkan pertumbuhan. Kedua fungsi berbeda. |
| Beli aset dan Aset, kotak | Kotak + untuk beli, kotak untuk daftar | Benda yang sama, aksi berbeda. |
| Pembayaran, lembar uang | Pertahankan | Sesuai pembayaran. Teks perlu menyebut upah dan sewa. |
| Alokasi, panah bercabang | Pertahankan dengan “Bagi biaya” | Cabang cocok untuk pembagian. |
| Penyusutan, jam | Grafik menurun | Jam sudah berarti riwayat dan jadwal. |
| Kelayakan kebun, grafik naik | Grafik dengan kalkulator | Membedakan perhitungan dari penjualan. |
| Biaya nyata, dokumen | Buku kas | Lembar juga dipakai laporan. |
| Excel dan PDF, panah turun | Pertahankan bersama jenis berkas | Tindakan unduh sama dan format terbaca. |
| Greenhouse, rumah kebun | Pertahankan dengan nama GH | Cocok untuk bangunan. Bedakan dari rumah Beranda dengan bentuk atap. |
| Pekerja dan akun, orang | Pertahankan | Sesuai orang yang dikelola. |
| Cadangan data, kotak arsip | Pertahankan | Sesuai penyimpanan cadangan. |
| Musim dan kelompok tanam, jam atau tunas | Kalender bertunas | Tujuan serupa memakai ikon berbeda di detail dan pengaturan. |
| Varietas, tunas | Pertahankan | Sesuai tanaman bila musim memakai kalender. |
| Bahan, labu kimia | Pertahankan untuk nutrisi, gunakan kantong untuk bahan umum | Labu mengesankan cairan saja. |
| Satuan, grafik batang | Penggaris | Grafik juga berarti rekap hasil. |
| Ubah nama, pensil | Pertahankan | Cocok untuk menyunting. |
| Filter, kaca pembesar atau teks | Corong dan teks | Membedakan menyaring dari mencari. |
| Kembali, X, centang, kalender, jam dan mata di Password | Pertahankan sesuai fungsi | Arah kembali, tutup, pilihan, tanggal, waktu dan tampilkan kata sandi dapat dikenali. |
| Laci Android, dua daun | Pertahankan daun utama, bedakan versi uji | Identitas kebun cocok, dua versi sulit dibedakan. |

## Urutan pengerjaan

1. Jelaskan sumber umur, perlakukan tanggal mendatang secara eksplisit, perjelas tujuan GH dan selaraskan syarat Pengukuran.
2. Tetapkan posisi chip Riwayat, pisahkan aksi sensitif dari area navigasi dan perbaiki ikon Tren.
3. Tambahkan jalur gaji dan sewa, samakan judul pembayaran, jelaskan pengaruh biaya terhadap musim dan tangani stok kosong.
4. Permudah akses Varietas, rapikan istilah dan uji ikon bersama staf sebelum perubahan visual lanjutan.

## Keputusan yang perlu diambil pemilik

- Apakah umur kalender masih perlu ditampilkan berdampingan dengan umur terakhir yang diketik? Usulan utama memakai catatan manual sebagai acuan tampilan. HSS/HST tetap diketik.
- Apakah GH1 dan GH 1 benar dua lokasi berbeda? Tetapkan pembeda yang dipakai staf tanpa mengganti atau menggabungkan data otomatis.
- Apakah akses cepat Tambah greenhouse masih diperlukan di Beranda, atau lebih berguna diganti pintasan pembayaran?
- Istilah mana yang digunakan staf untuk Tenaga kerja, upah atau gaji? Cocokkan teks dengan cakupan kategori yang berlaku.

Tidak mengusulkan pengembalian laba atau rasio, perubahan rumus keuangan maupun penghapusan tahap Batal / Simpan → Ringkasan.

## Uji ulang bersama staf Inofarm

Gunakan ponsel fisik dan data uji terpisah dengan GH bernama mirip, satu GH kosong, musim berstok, musim kosong serta catatan pekerja menunggu pemeriksaan. Siapkan sesi kedaluwarsa di lingkungan uji. Minta pemula, pengguna satu tangan dan staf budidaya menjalankan sepuluh tugas di atas tanpa menyebut nama menu. Ulangi di kebun dengan tangan dominan dan pencahayaan nyata.

Catat ketukan pertama, waktu sampai menemukan tujuan, salah layar, bantuan yang diminta dan hasil akhir. Minta staf menjelaskan arti ikon sebelum mengetuk, alasan umur berbeda, GH penerima biaya, kapan data terkirim dan beda pembayaran dengan biaya standar. Bandingkan hasil sebelum dan sesudah. Sasaran uji adalah tidak ada salah GH atau salah nominal, chip tetap di tempat, dan staf menemukan jalur gaji serta varietas tanpa petunjuk. Uji unduhan dan isi berkas hanya di lingkungan yang mengizinkan penyimpanan.

## Batas uji dan pemeriksaan akhir

- Penjelajahan mencakup avatar, Beranda, Catat, kegiatan, biaya, penjualan, keempat chip Riwayat, Filter hingga Hapus semua filter, Rekap panen, Keuangan sampai Biaya nyata, Kelola sampai Akun saya, Pengaturan greenhouse, kelima tab GH1, Cek catatan, daftar dan detail Laporan musim serta laci Android. Tidak semua pilihan di dalam setiap subform dijalankan.
- Login ulang dilakukan pemilik setelah Keluar. Tidak mengetik password atau memaksa sesi kedaluwarsa. Tidak menguji mode gelap, TalkBack, luring, ponsel fisik atau pemakaian staf sesungguhnya.
- Ada satu penyimpangan dari instruksi. Ketukan ke posisi Riwayat mengenai baris Nonaktifkan greenhouse yang membuka pemeriksaan GH1. Saya menutupnya lewat X tanpa konfirmasi. Setelahnya layar menunjukkan Aktif. Tidak menekan Simpan akhir, mengubah status, menambah data atau menutup musim.
- Log Laravel sementara server.log mencatat jalur auth/logout dan auth/login serta jalur daftar, laporan, sync/status dan sync/changes. Tidak terlihat sync/push atau jalur khusus penonaktifan. Pencarian POST dan PATCH tidak menemukan baris. **Log tidak mencetak metode HTTP**, bahkan untuk login. laravel.log tidak diperbarui selama uji. Karena itu tidak dapat memastikan nihil POST/PATCH pada jalur data hanya dari log. Tidak ada penyimpanan formulir akhir yang dilakukan. Tidak ada pembandingan isi database sebelum dan sesudah atau pemeriksaan draf internal.
- ADB devices kosong setelah emu kill. Proses artisan serve 13412, perantara 13188 dan php -S 9912 tidak lagi berjalan. Port 8000 tidak mendengarkan. MySQL tetap aktif di 3307.
