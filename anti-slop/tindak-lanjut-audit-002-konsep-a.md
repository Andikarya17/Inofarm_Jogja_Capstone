# Tindak lanjut audit 002 · Konsep A pekerja

20 Desember 2026 · Android native · Impeccable Operate · Antislop DURING  
ENERGY 1 / RHYTHM 2 / MOTION 1

Branch `selaraskan-pekerja-konsep-a` berangkat dari `sol-6-2-ui-pekerja` pada `2ece3bac`. Paket Claude Inofarm menentukan susunan, warna dan ukuran. Pekerja memakai komponen Botanical pada Beranda, Catat, Riwayat dan form. Isian pekerja tetap melewati Simpan sebagai draf, Periksa, dan Kirim. Jejak audit dan antrean tetap mengikuti data perangkat.

## T1 sampai T9

| Temuan | Implementasi | Bukti dan batas |
| --- | --- | --- |
| T1 | Kegiatan dan panen memakai `BotanicalForm`, isian Botanical dan aksi khusus pekerja. Koreksi aktivitas lama memakai kartu Botanical dengan field yang sesuai jenis record dan alasan wajib. `WorkerEventReference` menampilkan hasil pemilihan acuan yang sama berdasarkan waktu kejadian. Cek nutrisi tetap punya langkah greenhouse dan Lewati. | 014, 016, 017, 020, 074, 132 dan instrumentasi alur. |
| T2 | Riwayat memakai `RecordCard` per tanggal, ikon jenis dan tag Botanical. Keterangan memuat kegiatan dilewati. Detail memakai strip konteks, rincian dan metadata pencatatan. Penyelesaian konflik memakai komponen perbandingan Botanical dengan alasan wajib untuk mempertahankan isian pekerja. | 033, 034, filter, koreksi dan konflik pada paket QA. Detail historis mempertahankan metadata umur, acuan dan target yang tersedia pada revisi. |
| T3 | Lembar pekerja memakai `ManagerRecordSheet`. Kartu greenhouse menampilkan varietas, kartu belum siap nonaktif, dan dua ubin kebun memakai tata letak lembar pengelola. Cek nutrisi tersedia di bawah pemisah dan memberi status nonaktif jika belum ada greenhouse siap. | 011 dan uji lembar; mode gelap juga padanan 013. |
| T4 | Kepala dan tiga kotak kartu memakai renderer yang dipakai pengelola. Umur, fase dan EC dibaca dari cache. Waktu pembaruan, alasan kesiapan kelompok, tugas, nutrisi dan jumlah antrean tetap tersedia. Pil Beranda membuka antrean ketika ada kiriman tertahan. | 005, 008, 009 dan kartu saat daftar digulir. |
| T5 | Bilah pekerja menyisakan tema dan akun sebagai kontrol umum. Beranda dan Riwayat memakai tautan Perbarui dan aksi semantik Perbarui data di daftar. Tarik untuk memperbarui masih memakai callback yang sama. | Asersi tinggi 48 dp, aksi semantik, serta pemuatan fixture setelah refresh. |
| T6 | Tipografi dan warna Botanical dipakai pada kartu lahan, agenda, rekap nutrisi, progres panen, dan cabang pekerja dalam antrean serta detail. Ikon pada medali memakai garis. | Review source dan render. Komponen bersama mencadangkan gaya lama bagi jalur pengelola yang masih memakainya. |
| T7 | Satu kartu Periksa memakai baris label dan nilai Botanical. Greenhouse dan varietas berada di strip konteks. Baris kosong dihilangkan. | 016 dan pengiriman dari Periksa. |
| T8 | Status draf ikut gulir pada tinggi di bawah 700 dp atau skala huruf di atas 1,3. Judul tetap menempel dan bisa membungkus. Aksi pekerja berasio 1 : 1,4 dengan tinggi mengikuti label terpanjang. | Matriks font dan uji header melekat. |
| T9 | Navigasi, pemilih greenhouse, tanda cek dan jalur pembaruan diperbarui di dokumen konteks aktif. | [CLAUDE.md](../CLAUDE.md), [status implementasi](../docs/context/IMPLEMENTATION_STATUS.md), [indeks konteks](../docs/context/README.md). |

Field jumlah buah cacat tetap ada pada form pekerja, termasuk ketika belum diisi. Pengaturan tanggal dan waktu semprot juga tetap dapat diedit. Keduanya dipertahankan untuk draf dan koreksi yang memerlukan data itu.

## Perbandingan visual

Render berasal dari fixture sintetis di paket QA Android pada `Inofarm_Botanical_API30`. Gambar tumpuk memakai lebar 786 piksel dengan opasitas 50 persen antarlapisan. Baris status dan navigasi Android dibiarkan di luar area tumpuk. Nama, waktu, isi catatan, dan jumlah greenhouse mengikuti fixture. Bidang isian dan tombol sistem mengikuti inset Android.

## Pemeriksaan pengelola

Perbandingan mencakup Beranda, Catat, form kegiatan, form panen, Riwayat dan detail. Acuan pembanding berasal dari [bukti enam layar SOL 6.2](../docs/context/evidence/sol-6-2-ui-pekerja/pengelola.png). Uji komponen bersama memakai pengaturan default pengelola termasuk alur Batal, Simpan, dan Ringkasan.

## Pemeriksaan Android

Baseline JVM 442 tes. Pada APK QA baseline yang sudah terpasang, empat skenario Beranda, Catat, formulir dan Riwayat lulus setelah layar emulator dibuka. Putaran QA implementasi pertama lulus 35 dari 37. Dua perbedaan ditemukan pada pembukaan akordeon varietas kedua dan jumlah buah pada baris Riwayat panen.

Pemeriksaan sebelum digabung ke `main`, 21 Desember 2026: putaran QA terakhir di `qa-focused.txt` lulus 42 dari 45. Pada hasil gabungan dengan `main`, 45 tes yang sama lulus 44. Satu sisanya, status Belum dicek setelah kirim, memeriksa daftar sebelum ponsel menyimpan jawaban server. Tes itu kini menunggu dan lulus tiga kali berturut-turut. JVM 442 lulus dan lint 0 error. Gambar render dan tumpuk disimpan di laptop, tidak di repo; repo hanya memuat dua matriks dan catatan uji.

## Audit ulang Impeccable

| Dimensi | Skor | Pemeriksaan dan batas |
| --- | --- | --- |
| Aksesibilitas | 3/4 | Judul, label tutup, pilihan, aksi Perbarui data dan target sentuh tombol utama diperiksa di Compose. Pembacaan TalkBack dan urutan fokus dengan keyboard fisik belum diperiksa. |
| Performa | 3/4 | Riwayat mempertahankan daftar lazy. Penyiapan data kartu berlangsung pada pembacaan cache lokal di dispatcher I/O. Waktu bingkai dan latensi startup belum diukur. |
| Tema | 4/4 | Token warna yang sama dipakai pada terangnya layar kebun dan tema gelap. Render menggunakan font lokal Fraunces dan Plus Jakarta Sans. |
| Pola Android | 3/4 | Picker tanggal dan jam Android, Back, IME, lembar bawah dan aksi semantik berfungsi pada jalur yang diuji. Interaksi TalkBack di perangkat fisik masih terbuka. |
| Adaptasi | 3/4 | Judul membungkus, status draf ikut gulir di layar ringkas, dan pilihan beralih ke kolom pada huruf besar. Tablet, split screen, dan foldable belum diuji. |
| **Total** | **16/20** | Penilaian atas sampel dan pemeriksaan source. |

## Antislop Delivery Gate

### Hard Gate

| Butir | Hasil | Bukti |
| --- | --- | --- |
| R-02 | PASS pada copy baru | Kalimat baru memakai tanda titik atau pemisah tengah. Nilai kosong di kartu memakai token tampilan dari paket. |
| R-03 | Diperiksa pada matriks | Lihat hasil tiap kombinasi lebar, font dan tema. |
| R-17 | PASS | Umur, fase, EC, PPM, tugas dan antrean berasal dari cache atau operasi perangkat. |
| R-18 | PASS | Seluruh isi pengujian berasal dari fixture dan ditandai sintetis. |
| R-23 | PASS | Komponen, ikon dan ilustrasi berasal dari desain Botanical yang dipilih pemilik. |
| R-24 | PASS pada cakupan | Beranda, Catat, Riwayat, sheet pengiriman, filter dan koreksi memakai navigasi yang diuji. |
| R-25 | Diperiksa pada token | Peran warna teks, permukaan, informasi, peringatan, status cek dan galat memakai pasangan token Botanical. Audit kontras tiap piksel belum dilakukan. |
| R-26 | PASS pada cakupan | Aksi isi, draf, Periksa, Kirim, Lewati dan Perbarui terhubung dengan callback produksi. Tombol nonaktif menampilkan keadaan kesiapan. |
| R-27 | PASS pada source | Daftar menyediakan keadaan kosong, memuat, gagal dan memuat ulang. |
| R-28 | Tidak berlaku | Layar operasional tidak memuat FAQ. |
| R-32 | Terverifikasi sebagian | Navigasi Back, IME, aksi semantik dan target sentuh diuji. Traversal Tab dan fokus perangkat fisik belum tercakup. |
| R-33 | PASS | Implementasi ada di source Compose dan dikompilasi ke APK. |
| R-34 | Diperiksa pada matriks | Tema terang dan gelap dirender oleh aplikasi. |
| R-35 | Terverifikasi sebagian | Jalur utama diuji dengan fixture. Cakupan semua kontrol pada seluruh keadaan masih terbuka. |
| R-36 | PASS | Tidak ada klaim keamanan, performa atau kepatuhan baru. |
| R-37 | PASS | K1 sampai K4 menentukan arah sebelum pengeditan. |
| R-38 | PASS | Data prototipe tidak dimasukkan ke runtime. |
| R-39 | Terverifikasi sebagian | Semantik kontrol utama diperiksa. TalkBack nyata dan semua keadaan fokus belum tercakup. |
| R-40 | PASS pada cakupan | Ilustrasi lokal tetap memakai ukuran desain. Bukti performa hanya menyebut mekanisme yang diperiksa. |

### Purpose-Gate

| Butir | Hasil dan alasan |
| --- | --- |
| R-01 | PASS. Gradien bergerak menandakan pemuatan yang lambat. Tampilan diam digunakan saat animasi sistem dimatikan. |
| R-04 | PASS. Medali tunas, pengukuran dan panen menandai isi kartu. |
| R-06 | PASS. Fraunces memberi hierarki judul dan Jakarta Sans menjaga keterbacaan isi. |
| R-07 | PASS. Bidang warna mengikuti kanvas dan kartu Botanical. |
| R-08 | PASS. Chevron menandakan baris atau akordeon yang dapat dibuka. |
| R-09 | PASS. Pil dan tag mengodekan jumlah kiriman tertahan, kesiapan, dan status pemeriksaan. |
| R-10 | PASS. Lembar menutup sebagian layar dengan scrim yang diatur oleh tema. |
| R-12 | PASS. Elevasi kartu dan lembar mengikuti komponen bersama. |
| R-13 | PASS. Penekanan memakai permukaan dan teks sesuai status. |
| R-14 | PASS. Kartu berulang mengikat satu greenhouse atau satu hari. Lebar aksi utama dan sekunder membedakan tahap kerja. |
| R-19 | PASS. Gerak menandakan pemuatan, perubahan isi, atau masuknya lembar. |
| R-22 | PASS. Lanskap greenhouse di Beranda memakai ilustrasi dari paket yang disetujui. |

### Liveliness dan Quality Locks

**Liveliness.** Dial menempatkan judul tugas, status dan aksi kerja sebagai fokus. Jarak mengelompokkan isi satu kartu, sementara ilustrasi greenhouse, medali dan judul serif mengikat antarlayar.

**Quality Locks.** C-1, C-3, C-5 serta R-05, R-11, R-15, R-16, R-20, R-21 dan R-29 sampai R-31 diperiksa pada source dan sampel visual. C-2 dan C-4 mengikuti cakupan pengujian fungsi dan matriks. Gate seluruh keadaan tetap terbuka pada cakupan keyboard fisik dan TalkBack.

## Berkas dan alasan

| Berkas | Alasan |
| --- | --- |
| `BotanicalComponents.kt`, `BotanicalForm.kt`, `FormCanopy.kt` | Bilah aksi, kerangka form, status draf, langkah dan cabang pekerja yang sudah berpindah. |
| `EntryForm.kt`, `BotanicalActivity.kt`, `WorkerEventTime.kt`, `NutritionRun.kt` | Isian kegiatan, penyemprotan dan alur cek berurutan dengan komponen Botanical. |
| `HarvestScreen.kt`, `BotanicalHarvest.kt`, `WorkerHarvestProgress.kt` | Satu dan dua varietas, catatan, alasan dan ringkasan panen. |
| `ManagerRecordSheet.kt`, `ManagerSheets.kt`, `FinanceRoot.kt`, `WorkerRefresh.kt` | Lembar dan jalur pembaruan serta pengikat halaman pekerja. |
| `HistoryScreen.kt`, `BotanicalRecords.kt`, `BotanicalDetail.kt`, `QueueScreen.kt` | Status, baris, detail, perbandingan revisi, dan antrean. |
| `WorkerGreenhouseCards.kt`, `WorkerGreenhousePage.kt`, `WorkerDayAgenda.kt`, `BotanicalHome.kt`, `BotanicalOverview.kt` | Pil Beranda, cache fase dan umur, kartu bersama dan kerangka memuat. |
| `StandardCostScreen.kt` | Argumen slot ringkasan dinamai agar pemanggilan pengelola mempertahankan tampilan asal. |
| `FinanceEntryUiTest.kt`, `FinanceNavigationActions.kt`, `InteractionHardeningUiTest.kt` | Render sintetis, pembukaan akordeon dan aksi refresh, serta penyesuaian pemanggilan komponen. |
| `RecordingReworkBackendDeviceTest.kt`, `FinanceBackendDeviceTest.kt`, `FinanceSeasonReportBackendDeviceTest.kt` | Langkah tes lama mengikuti kontrol Botanical dan aksi sinkronisasi yang sekarang tersedia. |
| `CLAUDE.md`, `IMPLEMENTATION_STATUS.md`, `README.md` konteks | Navigasi dan status tugas aktif. |

Ponsel fisik, TalkBack nyata, input keyboard fisik menyeluruh, dan Laravel dengan database nyata berada di luar bukti sesi ini. Fixture dipasang di paket QA terisolasi. 
