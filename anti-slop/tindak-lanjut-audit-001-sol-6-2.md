# Tindak lanjut audit UI pekerja SOL 6.2

20 Desember 2026 · Impeccable Operate untuk Android · Antislop DURING  
Acuan temuan 01–07 tercatat di laporan audit lokal `audit-001-2026-12-20.md`.

Pekerja greenhouse perlu membaca lokasi dan periode kerja dengan cepat, mengisi catatan dengan satu tangan, lalu memeriksanya sebelum kirim. Botanical Premium tetap memakai hijau, krem, judul Fraunces, teks Plus Jakarta Sans dan ilustrasi greenhouse. ENERGY 1 / RHYTHM 2 / MOTION 1. Judul tugas, pilihan aktif, dan tindakan berikutnya memimpin setiap layar. Ringkasan, baris, dan pemisah menggantikan penekanan yang berulang.

## Temuan dan perubahan

| Temuan | Perubahan |
| --- | --- |
| 01 · Lingkup greenhouse | Judul mengikuti kelompok yang sedang dilihat. Pemilih mendahului ringkasan dan status penetapan dilabeli terpisah. Musim kosong, kelompok kosong atau belum siap, serta pilihan kosong diberi keterangan sesuai data. Umur terakhir menyebut sumber greenhouse dan tanggal catat. |
| 02 · Formulir | Tutup dan judul menetap. Langkah Isi data dan Periksa mengikuti pola Botanical. Konteks menyebut greenhouse dan musim yang tersedia. Simpan sebagai draf, Periksa, Ubah isian, Kirim, serta Lewati pada cek nutrisi memakai tindakan semula. |
| 03 · Catat | Pilihan greenhouse menjelaskan cakupan Kegiatan dan Panen. Centang serta garis menandai pilihan. Aksi kebun berjajar saat ruang cukup, lalu menumpuk. Pemisah memberi ruang bagi Cek nutrisi semua greenhouse. |
| 04 · Riwayat | Kegiatan, Pengukuran dan Panen memakai ubin jenis pengelola. Hanya catatan saya memakai kotak centang. Greenhouse tetap bisa dipilih langsung. Ringkasan filter dan waktu pembaruan tampil dekat tombol Filter. Pemuatan awal menggunakan kerangka, sementara pembaruan mempertahankan riwayat yang sudah terlihat. |
| 05 · Beranda | Kalimat jadwal kosong tampil singkat dan ringkasan progres muncul saat ada tugas. Keterangan urutan muncul saat ada beberapa greenhouse. Waktu pembaruan dekat daftar greenhouse. |
| 06 · Status | Nutrisi belum dicek dan PPM di luar acuan ditandai perhatian. Progres, waktu, dan menunggu kirim mudah dipindai sebagai teks. Antrean memakai jenis, lokasi, serta pembacaan atau catatan yang tersedia. Detail, konflik dan progres memakai judul dan pesan sesuai tugas. |
| 07 · Adaptasi | Judul pekerja mengikuti skala sistem. Nama bisa membungkus dan kontrol sekunder berpindah baris saat perlu. Target sentuh yang diubah memakai minimum 48 dp atau lebih. Tema, semantik pilihan dan insets memakai pola Android yang sudah ada. |

## Cakupan

Layar yang direvisi mencakup Beranda, daftar dan detail greenhouse, kelompok, agenda pekerjaan, Catat, formulir kegiatan beserta pengukuran, nutrisi, semprot dan stadia, panen, draf, koreksi, Periksa, cek nutrisi berurutan dan rekapnya, Riwayat, Filter, detail, konflik, antrean, catatan ditolak, serta progres panen. Keadaan kosong, memuat, galat, dan luring diperiksa pada jalur tersebut. Akun, navigasi bawah, lampiran, pemilih tanggal dan jam, dialog konfirmasi dan snackbar memakai jalur yang sudah ada.

## Berkas sumber

| Berkas | Alasan |
| --- | --- |
| `FinanceRoot.kt`, `FormCanopy.kt` | Bilah tugas, konteks, pemisahan cakupan formulir dan tata letak aksi. |
| `BotanicalComponents.kt`, `BotanicalForm.kt` | Judul membungkus, langkah Periksa, pilihan dengan centang dan target sentuh di lingkup pekerja. |
| `WorkerGreenhousePage.kt`, `WorkerGreenhouseCards.kt`, `WorkerDayAgenda.kt` | Konteks kelompok, umur greenhouse, ringkasan dan status pekerjaan. |
| `ManagerSheets.kt`, `NutritionRun.kt` | Catat pekerja, pilihan lokasi, cakupan satu dan semua greenhouse. |
| `EntryForm.kt`, `HarvestScreen.kt` | Bilah dan konteks musim pada isi dan Periksa. |
| `HistoryScreen.kt`, `BotanicalHistory.kt`, `HistoryCanopy.kt` | Pemisahan filter, kondisi muat, detail dan konflik. |
| `QueueScreen.kt`, `WorkerHarvestProgress.kt` | Pembeda antrean dan sumber panen, prioritas status serta pesan saat gagal. |
| `FinanceEntryUiTest.kt`, `BotanicalEvidence.kt` | Asersi bilah, pilihan, area sentuh, Back dan pengambilan bukti di paket QA. |

Tidak ada perubahan pada kontrak API, backend, migrasi, penyimpanan, akun, peran atau logika pengiriman. Data tiruan berada di MockWebServer paket instrumentasi.


## Audit ulang Impeccable Operate

| Dimensi | Nilai | Bukti dan batas |
| --- | ---: | --- |
| Aksesibilitas | 3/4 | Bilah tugas mengikuti ukuran sistem. Peran tab, pilihan greenhouse dan pemilik, serta ukuran kontrol utama diperiksa lewat semantik Compose. APK TalkBack tidak tersedia pada AVD. |
| Performa | 3/4 | Riwayat dan antrean memakai daftar lazy. Layar membaca umur pada I/O. Belum ada pengukuran frame time dengan daftar produksi. |
| Tema | 4/4 | Render terang dan gelap serta pasangan token diperiksa. Header, formulir, peringatan dan tombol menggunakan peran Botanical. |
| Pola Android | 4/4 | Pemilih tanggal dan jam Android, IME, Back, lembar, kotak centang dan aksi tab diuji. Peran layar pengelola diverifikasi melalui enam layar pembanding. |
| Adaptasi | 3/4 | Lebar 360 dp, 393 dp dan setelan native serta orientasi landscape diperiksa. Tablet, split screen dan perangkat fisik masih terbuka. |
| **Total** | **17/20** | Penilaian heuristik pada sampel yang tercatat. |

Pasangan warna diuji dari nilai token menggunakan luminans relatif. Nilai terang/gelap untuk teks utama di atas kanvas adalah 10,84/15,10, teks sekunder di atas kartu 6,63/8,15, teks tombol utama 11,92/10,20, perhatian 6,49/8,96, dan galat 5,38/8,97. Delapan pasangan yang diukur memenuhi 4,5:1. Ini pengukuran token yang dipakai, belum audit piksel semua keadaan.

## Antislop Delivery Gate

| Pemeriksaan | Status | Bukti |
| --- | --- | --- |
| R-02 | PASS | Copy baru memakai kalimat dan label tugas tanpa em dash. |
| R-03 | PASS pada sampel | Lebar, dengan nama greenhouse panjang, diuji di matriks perangkat. |
| R-17, R-18, R-36, R-38 | PASS | Progres, umur, PPM dan status berasal dari data. Fixture hanya dipakai pada paket QA. |
| R-23, R-24 | PASS | Aset Botanical dan navigasi pekerja yang ada dipakai kembali. |
| R-25 | PASS pada delapan pasangan | Luminans relatif terendah pada pasangan yang diuji 5,38:1. |
| R-26, R-27 | PASS pada skenario uji | Jalur pilih lokasi, form, filter, akun, antrean dan keadaan gagal memakai callback nyata. |
| R-28 | Tidak berlaku | Layar operasional tidak punya FAQ. |
| R-32 | Terverifikasi sebagian | IME dan Back diuji, navigasi Tab fisik menyeluruh masih terbuka. |
| R-33 | PASS | Implementasi berada di source Compose yang dibangun dan berjalan. |
| R-34 | PASS pada sampel | Kedua tema dirender di AVD. |
| R-35 | Terverifikasi sebagian | Alur utama, koreksi, konflik dan antrean diuji. Belum ada rekaman klik semua kontrol pada semua keadaan. |
| R-37 | PASS | Mode Operate dan ENERGY 1 / RHYTHM 2 / MOTION 1 mengikuti prompt dan acuan pengelola. |
| R-39 | Terverifikasi sebagian | Peran, pilihan dan ukuran kontrol utama diukur. TalkBack dan penelusuran fokus menyeluruh belum tersedia. |
| R-40 | PASS pada scope | Ilustrasi lokal tetap memakai dimensi desain. Tidak ada klaim performa baru. |

| Purpose-Gate | Status | Alasan desain |
| --- | --- | --- |
| R-01, R-07, R-10, R-13 | PASS | Bidang solid di form menjaga kontras. Ilustrasi lanskap yang ada memberi konteks greenhouse di Beranda. |
| R-04, R-06, R-08 | PASS | Ikon mengidentifikasi pekerjaan dan tujuan. Fraunces menandai judul, Jakarta Sans membawa label dan isi. |
| R-09 | PASS | Penekanan warna untuk nutrisi dan pembacaan di luar acuan. Progres dan status antrean memakai teks. |
| R-12, R-14 | PASS | Kartu menghimpun isian atau satu greenhouse. Jenis dalam Catat punya bobot berbeda dari aksi semua greenhouse. |
| R-19, R-22 | PASS | Transisi dan ilustrasi reuse. Tidak ada rangkaian animasi atau ilustrasi baru. |

**Liveliness.** Dials mengikuti arah di atas. Panel konteks, judul tugas, dan tombol utama memberi fokus. Ruang memisahkan jenis, pemilik dan greenhouse. Motif hijau, judul serif, serta ilustrasi kebun mengikat antarlayar.

**Craftsmanship dan Quality Locks.** C-1, C-3, C-5 dan R-05, R-11, R-15, R-16, R-20, R-21, R-29, R-30, R-31 lulus review source dan visual pada sampel. Bukti fungsional dan adaptasi untuk C-2 dan C-4 mengikuti hasil instrumen dan batas di atas. Gate penuh masih terbuka untuk cakupan aksesibilitas dan klik seluruh kontrol.

## Perbandingan visual

[Perbandingan sebelum dan sesudah](../docs/context/evidence/sol-6-2-ui-pekerja/sebelum-sesudah-pekerja.png) memakai arsip sebelum revisi dan render baru dari AVD. Nama serta tanggal fixture berbeda. Kartu kosong Beranda menjadi satu baris, detail menampilkan nama kelompok di atas status penetapan, Catat memisahkan cakupan, dan formulir tetap menampilkan judul ketika digulir. Riwayat memakai ubin jenis seperti pengelola, sedangkan filter pemilik memakai kontrol terpisah.

- [Catat pekerja](../docs/context/evidence/sol-6-2-ui-pekerja/catat-pekerja.png) · [Periksa kegiatan](../docs/context/evidence/sol-6-2-ui-pekerja/periksa-pekerja.png)
- [Riwayat](../docs/context/evidence/sol-6-2-ui-pekerja/riwayat-pekerja.png) · [Antrean luring](../docs/context/evidence/sol-6-2-ui-pekerja/antrean-luring.png)
- [Form gelap pada 360 dp dan huruf 200%](../docs/context/evidence/sol-6-2-ui-pekerja/form-pekerja-gelap-360-font200.png) · [Nama greenhouse panjang pada ukuran yang sama](../docs/context/evidence/sol-6-2-ui-pekerja/greenhouse-gelap-360-font200.png)

[Enam layar pengelola pada build revisi](../docs/context/evidence/sol-6-2-ui-pekerja/pengelola.png) diperiksa terhadap [arsip pengelola bagian pertama](../docs/context/evidence/redesign-pekerja-20261216/verifikasi-lokal/pembanding-pengelola-1.png) dan [bagian kedua](../docs/context/evidence/redesign-pekerja-20261216/verifikasi-lokal/pembanding-pengelola-2.png). Komposisi Beranda, Catat, Kegiatan, Panen, Riwayat, dan Detail mengikuti jalur pengelola. Riwayat build sekarang juga menampilkan aksi Ekspor Excel dari baseline `149f63ca` setelah arsip 16 Desember. Pengelola tetap memakai Batal, Simpan dan Ringkasan. Perbandingan ini bersifat visual dengan fixture dan jam yang berbeda, tanpa perbandingan piksel seluruh halaman pengelola.

## Hasil pengujian dan pemasangan

| Pemeriksaan | Hasil |
| --- | --- |
| Build debug utama dan paket instrumentasi | Lulus. |
| Android JVM | 442 lulus, 0 gagal, 0 dilewati. |
| Android lint | 0 galat, 32 peringatan, 1 petunjuk. Di antaranya lint desain Compose untuk pembacaan tinggi layar. |
| Instrumentasi terfokus | 11/11 pada ulangan terfokus. Mencakup navigasi, IME, pemilih waktu, draf, Periksa/Kirim, nutrisi lintas greenhouse, Riwayat, konflik, penolakan panen, pengelola, dan landscape pada form panen. |
| Regresi komponen | `BotanicalRecordTest`, `BotanicalWorkerTest`, `WorkerContextUiTest`, dan agenda pekerja lulus pada putaran awal. Dua kegagalan awal pada ukuran tombol dan akses akun dari detail diperbaiki lalu lulus di ulangan terfokus. |
| Matriks 360 dan 393 dp | 16/16 pada hasil terakhir per ukuran. Dua tes per kombinasi skala 1,0, 1,3, 1,5 dan 2,0. Beranda ditangkap dalam kedua tema. Satu pengambilan bukti pada 393 dp, skala 1,0 macet dan proses QA dihentikan. Ulangan di lebar native yang membulat ke 393 dp lulus 2/2. |
| Ulangan build terakhir | 5/5 di setelan native, termasuk enam layar pengelola, dan 2/2 di 360 dp dengan huruf 200% dan skala animasi sistem 0. Simpan sebagai draf dan Periksa tetap terlihat. Nama greenhouse panjang berada di konten gulir sehingga bilah atas tidak memenuhi layar. |
| Pemeriksa tautan konteks | Tautan tambahan SOL 6.2 valid. Pemeriksa seluruh konteks melaporkan 12 tautan lama pada dua dokumen lokal pengelola di luar scope. |
| Aplikasi utama | `com.inofarm.jogja.finance` berhasil dipasang ulang dengan `adb install -r` pada `Inofarm_Botanical_API30` API 30. `MainActivity` aktif sesudah cold start, tanpa crash teramati. UID paket dan waktu pemasangan pertama sama. Aplikasi memperlihatkan Beranda dan data pada sesi pekerja yang sama. |

Jalur kirim, luring dan pemulihan diuji melalui MockWebServer dalam paket QA terisolasi. Sesi aplikasi utama hanya diperiksa setelah pemasangan. AVD dikembalikan ke 1080 × 2340, 440 dpi, huruf 1,0, tema sistem terang, dan nilai skala animasi semula. Tidak ada uninstall, pembersihan data, pengeluaran akun, atau perubahan server dan database.

Log Gradle, instrumentasi, matriks, pemasangan, serta screenshot lokal paket utama sebelum dan sesudah tersedia di `outputs/sol-6-2-ui-pekerja/`. Tangkapan paket utama disimpan lokal karena menampilkan data sesi. Snapshot yang ikut di Git berisi fixture sintetis.

Batas verifikasi meliputi TalkBack yang tidak tersedia di AVD, fokus dengan keyboard fisik, percobaan setiap kombinasi filter dan keadaan masing-masing halaman, profil performa perangkat fisik, dan pengiriman ke Laravel/MySQL nyata dari build revisi. Hasil uji terfokus ini belum merupakan hasil UAT.

## Verifikasi ulang setelah melanjutkan sesi

AVD yang sama dinyalakan kembali dan terverifikasi memakai API 30. Laravel merespons HTTP 200 di `/up` pada port 8000. Koneksi baca Laravel ke MySQL `inofarm_finance_local` pada port 3307 lulus. Peluncuran paket utama kembali membawa `MainActivity` ke layar depan. UID, versi dan waktu pemasangan terakhir sama dengan pemasangan in-place sebelumnya. Bukti lokal tercatat dalam `outputs/sol-6-2-ui-pekerja/pembukaan-setelah-restart.txt`. Pemeriksaan ini tidak menjalankan migrasi, seed, atau uji mutasi terhadap database aplikasi.
