# Master prompt Claude Design | Redesign aplikasi Android Inofarm Jogja

**Peran pengelola · Brief 13 Desember 2026 · Berdasarkan audit UX Astra**

Baca seluruh dokumen ini dan bahan acuan sebelum mulai. Kerjakan **Tahap 1 saja pada respons pertama**. Tampilkan tiga alternatif visual Beranda dan menu Catat, lalu tunggu saya memilih. Tahap 2 sampai 6 adalah arahan lanjutan setelah konsep disetujui.

## Bahan acuan yang harus dibaca

Buka [laporan audit UX Astra](UX_NAVIGASI_PENGELOLA_ASTRA_20261213.md) dan tinjau 25 tangkapan layar aplikasi asli (`evidence/ux-navigasi-pengelola-astra-20261213/`; artefak lokal belum tersedia di repo) langsung dari folder proyek. Tautan relatif dihitung dari folder master prompt ini.

**Path absolut Windows untuk laporan audit UX Astra**

```text
D:/Semester 7/Capstone 2/inofarm-jogja---hydroponic-iot-&-nutrition-manager/docs/context/UX_NAVIGASI_PENGELOLA_ASTRA_20261213.md
```

**Path absolut Windows untuk folder 25 screenshot**

```text
D:/Semester 7/Capstone 2/inofarm-jogja---hydroponic-iot-&-nutrition-manager/docs/context/evidence/ux-navigasi-pengelola-astra-20261213/
```

Gunakan akses langsung ke proyek. Jika path absolut tidak terbaca, gunakan tautan relatif dari folder `docs/context/`. Bila ada berkas yang tetap tidak dapat dibuka, sebutkan nama berkas tersebut. Jangan mengaku telah membaca berkas yang tidak dapat diakses.

### Indeks gambar asli

| No. | Gambar | Yang perlu diperhatikan |
|---|---|---|
| 1 | top.png (`evidence/ux-navigasi-pengelola-astra-20261213/top.png`; artefak lokal belum tersedia di repo) | Beranda dan pintasan utama |
| 2 | musim.png (`evidence/ux-navigasi-pengelola-astra-20261213/musim.png`; artefak lokal belum tersedia di repo) | Musim berjalan, umur dan GH yang belum ikut musim |
| 3 | gh.png (`evidence/ux-navigasi-pengelola-astra-20261213/gh.png`; artefak lokal belum tersedia di repo) | Detail GH1 dan umur terakhir |
| 4 | catat.png (`evidence/ux-navigasi-pengelola-astra-20261213/catat.png`; artefak lokal belum tersedia di repo) | Lembar Catat |
| 5 | kegiatan.png (`evidence/ux-navigasi-pengelola-astra-20261213/kegiatan.png`; artefak lokal belum tersedia di repo) | Form kegiatan dan input umur |
| 6 | valid2.png (`evidence/ux-navigasi-pengelola-astra-20261213/valid2.png`; artefak lokal belum tersedia di repo) | Petunjuk pengukuran dan validasi |
| 7 | uang.png (`evidence/ux-navigasi-pengelola-astra-20261213/uang.png`; artefak lokal belum tersedia di repo) | Pilihan Uang keluar |
| 8 | payment.png (`evidence/ux-navigasi-pengelola-astra-20261213/payment.png`; artefak lokal belum tersedia di repo) | Form pembayaran upah dan sewa |
| 9 | pilih.png (`evidence/ux-navigasi-pengelola-astra-20261213/pilih.png`; artefak lokal belum tersedia di repo) | Pemilih greenhouse untuk pembayaran |
| 10 | ringkas.png (`evidence/ux-navigasi-pengelola-astra-20261213/ringkas.png`; artefak lokal belum tersedia di repo) | Ringkasan belanja benih |
| 11 | buang.png (`evidence/ux-navigasi-pengelola-astra-20261213/buang.png`; artefak lokal belum tersedia di repo) | Dialog membuang isian |
| 12 | jual.png (`evidence/ux-navigasi-pengelola-astra-20261213/jual.png`; artefak lokal belum tersedia di repo) | Form penjualan saat stok kosong |
| 13 | ganti.png (`evidence/ux-navigasi-pengelola-astra-20261213/ganti.png`; artefak lokal belum tersedia di repo) | Pemilih musim penjualan |
| 14 | riwayat.png (`evidence/ux-navigasi-pengelola-astra-20261213/riwayat.png`; artefak lokal belum tersedia di repo) | Riwayat kegiatan |
| 15 | ru.png (`evidence/ux-navigasi-pengelola-astra-20261213/ru.png`; artefak lokal belum tersedia di repo) | Posisi chip saat memilih Pengukuran |
| 16 | rpanen.png (`evidence/ux-navigasi-pengelola-astra-20261213/rpanen.png`; artefak lokal belum tersedia di repo) | Riwayat panen dan rekap |
| 17 | rbiaya.png (`evidence/ux-navigasi-pengelola-astra-20261213/rbiaya.png`; artefak lokal belum tersedia di repo) | Riwayat biaya per GH |
| 18 | rekap.png (`evidence/ux-navigasi-pengelola-astra-20261213/rekap.png`; artefak lokal belum tersedia di repo) | Rekap panen tanpa target |
| 19 | uang1.png (`evidence/ux-navigasi-pengelola-astra-20261213/uang1.png`; artefak lokal belum tersedia di repo) | Keuangan dan biaya standar |
| 20 | uang5.png (`evidence/ux-navigasi-pengelola-astra-20261213/uang5.png`; artefak lokal belum tersedia di repo) | Pembayaran di bagian bawah Keuangan |
| 21 | kelola.png (`evidence/ux-navigasi-pengelola-astra-20261213/kelola.png`; artefak lokal belum tersedia di repo) | Daftar greenhouse dan Mulai semai |
| 22 | setting2.png (`evidence/ux-navigasi-pengelola-astra-20261213/setting2.png`; artefak lokal belum tersedia di repo) | Pengaturan greenhouse dan tindakan sensitif |
| 23 | cek1.png (`evidence/ux-navigasi-pengelola-astra-20261213/cek1.png`; artefak lokal belum tersedia di repo) | Pemeriksaan catatan pekerja |
| 24 | lapdet2.png (`evidence/ux-navigasi-pengelola-astra-20261213/lapdet2.png`; artefak lokal belum tersedia di repo) | Detail laporan dan tombol unduh |
| 25 | drawer.png (`evidence/ux-navigasi-pengelola-astra-20261213/drawer.png`; artefak lokal belum tersedia di repo) | Ikon aplikasi di laci Android |

Gunakan gambar untuk memahami fungsi, istilah, alur dan kesulitan pengguna. Anda bebas menentukan komposisi baru. Jangan menyalin kekurangan aplikasi lama atau mengikuti mockup Astra sebelumnya. Jika tersedia, gunakan proposal aplikasi untuk memahami kebutuhan bisnis. Bedakan temuan dari emulator, pembacaan kode, dugaan dan ide baru. Gunakan data simulasi di prototipe. Jangan membawa identitas akun, alamat email, atau data pribadi dari bahan acuan ke desain.

## 1. Peran dan tujuan

Bertindaklah sebagai Senior UI/UX Designer, Mobile Product Designer, Interaction Designer dan Design System Specialist yang berpengalaman merancang aplikasi Android untuk pengguna nonteknis.

Redesign seluruh frontend pengelola Inofarm berdasarkan hasil audit dan keluhan langsung pengguna lapangan. Buat pengalaman yang intuitif, modern, matang seperti produk komersial, memiliki identitas kuat dan mudah digunakan orang awam. Hasil akhir berupa **high-fidelity interactive mobile prototype** yang dapat dijelajahi seperti aplikasi Android. Wujudkan tampilan dan interaksinya secara langsung. Rekomendasi tertulis, satu dashboard atau wireframe sederhana saja belum cukup.

## 2. Konteks produk

**Inofarm Jogja** adalah Aplikasi Mobile Pencatatan Operasional dan Evaluasi Keuangan Greenhouse Melon Hidroponik. Pekerja dan pengelola mencatat kegiatan budidaya, pengukuran manual dan panen. Pengelola juga mengelola penjualan, pengeluaran, evaluasi keuangan, data kebun dan pemeriksaan catatan pekerja.

Target implementasi akhir adalah Android native, Kotlin, Jetpack Compose, Material Design 3, Laravel REST API dan MySQL. Prototipe boleh memakai HTML, CSS, React atau teknologi lain yang mendukung eksplorasi desain. Pastikan komponen dan interaksi realistis untuk diterapkan di Compose.

Seluruh pencatatan dilakukan manusia. Jangan menambahkan IoT, pemantauan sensor otomatis, ESP32, dosing otomatis atau otomatisasi perangkat. Jangan mengubah aplikasi, backend, konfigurasi atau database asli.

## 3. Latar belakang masalah

Pengguna Inofarm sudah mencoba aplikasi dan menyampaikan tiga keluhan.

1. Alur penggunaan masih membingungkan.
2. Ikon kurang menonjol dan kurang menggambarkan fungsi.
3. Fitur yang dibutuhkan sulit ditemukan.

Pemilik menginginkan aplikasi yang bisa dipakai tanpa membaca panduan panjang atau sering bertanya kepada developer. Audit Astra dilakukan pada emulator dengan data asli. Hasilnya adalah penilaian pemeriksa, bukan hasil tes keberhasilan staf.

| Heuristik Nielsen | Skor awal |
|---|---:|
| Status sistem terlihat | 3/4 |
| Kesesuaian dengan dunia pengguna | 2/4 |
| Kendali dan kebebasan pengguna | 3/4 |
| Konsistensi dan standar | 1/4 |
| Pencegahan kesalahan | 2/4 |
| Mengenali tanpa mengingat | 2/4 |
| Fleksibilitas dan efisiensi | 2/4 |
| Estetika dan kesederhanaan | 3/4 |
| Pemulihan kesalahan | 3/4 |
| Bantuan dan dokumentasi | 2/4 |
| **Total** | **23/40** |

Ada 5 temuan P1, 6 P2 dan 2 P3. Target setelah pengujian ulang minimal **34/40**. Jangan mengklaim target sudah tercapai sebelum diuji.

## 4. Target pengguna

- **Pemula.** Terbiasa dengan WhatsApp dan aplikasi sehari-hari, belum pernah memakai aplikasi manajemen pertanian. Perlu instruksi singkat, tombol yang dikenali dan alur yang tidak mengandalkan hafalan.
- **Pengguna lapangan.** Memakai HP dengan satu tangan di greenhouse yang terang dan sering terburu-buru. Perlu teks jelas, area sentuh besar dan tindakan utama dekat ibu jari.
- **Pengelola greenhouse.** Memahami melon, EC, PPM, HSS, HST dan nutrisi. Belum tentu memahami akuntansi. Ingin melihat kondisi kebun, mencatat biaya dan memahami keuangan dengan cepat.

Pertimbangkan ketiganya dalam setiap keputusan.

## 5. Arah visual dan kebebasan kreatif

Ciptakan aplikasi pertanian premium dengan karakter khas Inofarm. Eksplorasi gaya botanical modern yang hangat, segar, ramah dan profesional. Buat tampilan yang kaya secara visual dengan hierarki yang mudah dibaca. Hindari desain terlalu polos, kaku, generik atau menyerupai template dashboard admin.

Referensi kualitas umum meliputi Planta atau Plant Parent untuk nuansa natural, Google Home untuk pengelompokan, Google Keep untuk pencatatan sederhana, Gojek atau Grab untuk kemudahan menemukan fitur, Money Manager untuk transaksi dan Material Design 3 untuk interaksi Android. Jangan menyalin desain aplikasi tersebut.

Eksplorasi ilustrasi greenhouse, melon, tanaman, daun dan aktivitas kebun. Pertimbangkan ikon ilustratif atau duotone, komposisi asimetris yang teratur, bentuk organik, kedalaman halus, transisi natural dan interaksi kecil dengan fungsi jelas. Ilustrasi perlu memperkuat identitas atau membantu pengguna mengenali tujuan.

Hindari deretan kartu seragam, halaman putih kosong dengan ikon kecil, seluruh elemen hijau dengan kontras serupa, efek kaca dan gradasi berlebihan, dekorasi yang mengganggu, terlalu banyak badge atau chip, ikon abstrak, emoji sebagai ikon final dan tampilan desktop yang diperkecil.

Eksplorasi forest green, botanical green, sage green, melon green, warm ivory, soft cream, honey yellow, terracotta dan sky blue. Pilih kombinasi seperlunya serta tentukan HEX final. Jaga makna warna konsisten.

## 6. Prinsip UX

Gunakan navigasi berdasarkan tugas. Setiap layar harus menjawab satu pertanyaan utama.

| Layar | Pertanyaan pengguna |
|---|---|
| Beranda | Apa yang perlu saya lakukan hari ini? |
| Riwayat | Apa yang sudah saya kerjakan? |
| Catat | Apa yang ingin saya catat? |
| Keuangan | Berapa uang yang masuk dan keluar? |
| Kelola | Apa yang perlu saya atur? |
| Detail greenhouse | Bagaimana kondisi tanaman saya? |

Utamakan pengenalan tanpa menghafal, pengungkapan bertahap, beban kognitif rendah, posisi navigasi stabil, hierarki jelas, pencegahan kesalahan, penggunaan satu tangan, bantuan sesuai konteks, istilah sehari-hari dan sasaran sentuh yang mudah dijangkau.

Usahakan fungsi pencatatan utama ditemukan dalam dua sampai tiga ketukan dari Beranda. Kelompokkan pilihan menjadi maksimal empat pilihan utama bila memungkinkan. Jangan sembunyikan fungsi penting terlalu dalam di pengaturan.

## 7. Navigasi utama

Pertahankan lima posisi di bagian bawah.

| Posisi | Menu | Fungsi |
|---|---|---|
| 1 | Beranda | Kondisi kebun dan pekerjaan hari ini |
| 2 | Riwayat | Mencari dan melihat catatan |
| 3 | Catat | Pusat pencatatan operasional dan transaksi |
| 4 | Keuangan | Informasi keuangan dan laporan |
| 5 | Kelola | Greenhouse, pekerja dan pengaturan |

Catat menjadi tindakan utama yang paling mudah ditemukan. Eksplorasi tombol mengambang, tombol tengah terintegrasi, navigasi dengan elevasi atau Material 3. Pastikan nyaman untuk ibu jari. Semua menu memakai ikon dan label. Bedakan menu aktif dengan bentuk atau penanda tambahan selain warna.

## 8. Redesign setiap halaman

### A. Masuk

Tampilkan logo atau wordmark, ilustrasi greenhouse melon, Email, Password, kontrol lihat atau sembunyikan password, Masuk, bantuan lupa password, informasi sesi berakhir dan pilihan menggunakan akun lain saat email sebelumnya tersedia. Desain keadaan awal, proses masuk, kredensial salah, tanpa koneksi dan sesi berakhir. Gunakan akun simulasi tanpa meminta kredensial asli.

### B. Beranda pengelola

Prioritaskan kondisi kebun dan tindakan harian.

1. **Header.** Sapaan, tanggal, identitas Inofarm, avatar, akses tema terang dan gelap serta status sinkronisasi bila relevan. Eksplorasi ilustrasi khas greenhouse melon.
2. **Perlu perhatian.** Contoh GH1 belum diukur hari ini, catatan pekerja menunggu pemeriksaan, catatan belum terkirim atau GH belum memiliki tanaman aktif. Tawarkan tindakan langsung sesuai masalah. Contoh “GH1 belum diukur hari ini”, “Sweet Hami · Musim 4”, tombol “Catat pengukuran”. Saat semua selesai tampilkan kondisi selesai tanpa peringatan palsu.
3. **Akses cepat.** Maksimal empat pintasan, yaitu Cek catatan, Rekap panen, Pengeluaran dan Laporan musim. Gunakan ikon besar dan mudah dikenali. Tambah greenhouse dapat dipindah ke Kelola.
4. **Greenhouse saya.** Nama, varietas, musim, umur terakhir yang dicatat, fase, EC dan PPM terakhir serta status ukur hari ini. Bedakan ringkasan dari rincian supaya tidak sesak.
5. **Ringkasan keuangan.** Pemasukan, pengeluaran bulan ini, periode dan akses detail. Hindari laba bersih dan rasio yang sudah dikeluarkan pemilik.

### C. Catat

Buka lembar bawah atau halaman “Mau mencatat apa?” yang mudah dipahami dari ikon, judul dan penjelasan singkat. Semua pencatatan operasional dan transaksi harus dapat ditemukan di sini.

| Kelompok | Pilihan | Isi |
|---|---|---|
| Budidaya | Kegiatan dan pengukuran | EC, PPM, nutrisi, penyemprotan, stadia atau fase dan catatan |
| Budidaya | Panen | Hasil layak dan cacat per varietas |
| Keuangan | Pengeluaran | Belanja bahan, gaji, sewa dan pembelian aset |
| Keuangan | Penjualan | Penjualan melon yang sudah dibayar lunas |

Beri karakter visual yang kuat dan hindari empat kotak generik. Tunjukkan cakupan pilihan GH, varietas dan musim sesuai transaksi.

### D. Submenu Pengeluaran

| Pilihan | Contoh |
|---|---|
| Belanja bahan | Benih, nutrisi, media tanam dan pestisida |
| Bayar gaji atau sewa | Upah pekerja dan sewa tanah |
| Beli aset | Peralatan dan bangunan |

Pengguna tidak perlu mengerti biaya tetap dan variabel sebelum memilih. Pertahankan pemisahan aturan keuangan tiap kategori.

### E. Catat kegiatan

- **Konteks tanaman.** Greenhouse, musim dan varietas terlihat jelas.
- **Waktu.** Tanggal dan jam WIB.
- **Umur.** Pilih HSS atau HST, ketik hari keberapa secara manual dan tampilkan umur terakhir beserta tanggal catatan.
- **Isi kegiatan.** Jelaskan sejak awal bahwa pengguna perlu mengisi minimal satu bagian. Buka rincian setiap bagian saat diperlukan.
- **Pengukuran.** Sebelum inject, sesudah inject atau keduanya. EC wajib jika mengukur. PPM, pH dan suhu air opsional. Jangan menandai seluruh bagian wajib.
- **Nutrisi.** AB Mix, jumlah, satuan mL, L atau gram dan nutrisi tambahan.
- **Penyemprotan.** Varietas, informasi penyemprotan dan tanggal sesuai form yang tersedia.
- **Stadia atau fase.** Input manual.
- **Catatan.** Teks bebas.

Pertahankan alur dua langkah pilihan pemilik.

```text
1. Isi data       [Batal] [Simpan]
                        ↓
2. Ringkasan      [Ubah]  [Simpan]
```

Simpan pertama membuka Ringkasan. Simpan kedua mengonfirmasi penyimpanan. Jelaskan perbedaannya sebelum pengguna menekan tombol. Ubah mengembalikan isian. Jika Batal ditekan setelah mengisi, tampilkan “Buang isian ini?” dengan keterangan “Isian yang belum disimpan akan hilang” dan pilihan Lanjut mengisi atau Buang. Pertahankan isi saat pengguna melanjutkan. Arahkan validasi ke bagian yang bermasalah.

### F. Catat panen

Sediakan GH, musim, varietas, tanggal, berat layak dan cacat dalam kilogram, jumlah buah opsional, total dan Ringkasan. Tampilkan pembagian layak dan cacat dengan jelas. Panen tidak memerlukan grade penjualan. Pisahkan hasil panen dari transaksi penjualan.

### G. Form pengeluaran

- **Belanja bahan.** GH, musim relevan, benih, cocopeat atau rockwool, nutrisi AB Mix, nutrisi tambahan dan pestisida, tambah baris lain, tanggal dan waktu, total, Ringkasan.
- **Gaji dan sewa.** GH atau cakupan yang memang tersedia, upah pekerja atau sewa tanah, nominal, tanggal, catatan dan Ringkasan.
- **Pembelian aset.** Nama aset, informasi pembelian, nilai, masa manfaat sesuai sistem dan Ringkasan.

Gunakan format Rupiah, input angka yang nyaman dan satu jalur pencatatan yang konsisten agar transaksi tidak tercatat dua kali.

### H. Catat penjualan

Sediakan musim, stok, jenis pembeli (perorangan, retail atau mitra), rincian buah, berat, harga, total, tanggal pembayaran, cara pembayaran, konfirmasi lunas dan Ringkasan. Periksa stok sebelum meminta seluruh data pembeli. Saat stok kosong, tampilkan “Belum ada buah yang bisa dijual” dan “Musim ini belum memiliki stok hasil panen”. Tampilkan Ganti musim hanya jika ada alternatif yang dapat dipilih.

### I. Riwayat

Pertahankan posisi Kegiatan, Pengukuran, Panen dan Biaya GH ketika pilihan berganti. Pastikan label terbaca penuh, termasuk Pengukuran. Letakkan Tren pengukuran dan Rekap panen di bawah pemilih kategori. Gunakan ikon berbeda untuk tren dan panen. Tampilkan tanggal, waktu, status dan pencatat bila relevan. Sediakan akses jelas ke riwayat penjualan, pembayaran dan aset.

Filter mencakup greenhouse, musim, varietas, status catatan, rentang tanggal, Terapkan filter dan Hapus semua filter. Buat filter mudah ditemukan dan dipakai.

### J. Keuangan

Susun informasi untuk pengelola yang belum tentu memahami akuntansi.

- **Ringkasan kas.** Uang masuk, uang keluar dan periode.
- **Biaya musim.** Biaya tetap, biaya variabel, total, rincian per GH dan biaya standar.
- **Penjualan.** Total, berat terjual, jumlah transaksi, penjualan per GH, daftar pembeli dan riwayat.
- **Pengeluaran dan aset.** Pembayaran, pembagian biaya, aset dan penyusutan.
- **Laporan dan evaluasi.** Laporan musim, perbandingan antarmusim, kelayakan kebun dan ekspor Excel.

Gunakan grafik yang menjawab pertanyaan pengguna. Jelaskan perbedaan biaya standar, uang yang benar-benar dibayar, pembelian aset, penyusutan dan penjualan. Jangan menambahkan laba bersih, R/C, B/C, BEP atau rasio lain yang telah dikeluarkan dari laporan musim. Pertahankan kelayakan investasi yang sudah tersedia secara terpisah.

### K. Kelola

Susun berdasarkan objek yang dikelola.

- **Greenhouse.** Daftar, tambah GH, status, GH kosong dan aktif, Mulai semai dan pengaturan per GH.
- **Orang.** Pekerja, akun dan penugasan greenhouse.
- **Data master.** Varietas sesuai GH, harga pembeli perorangan, bahan, satuan dan kualitas panen.
- **Pemeliharaan.** Cadangan data.
- **Akun saya.** Profil, tema terang dan gelap, Keluar.

Pisahkan Nonaktifkan greenhouse dan tindakan sensitif lain dari tindakan rutin. Jangan letakkan aksi destruktif di area yang biasa dipakai untuk navigasi utama.

### L. Detail greenhouse

Contoh informasi untuk hierarki tampilan.

```text
GH1 · Sweet Hami
Musim 4 · Semai 11 Desember 2026
Umur terakhir dicatat
HSS 7 · 11 Desember
Fase vegetatif
```

Sediakan akses jelas ke Ringkasan, Kegiatan, Panen, Keuangan dan Pengaturan. Pengaturan sebelumnya tersembunyi di luar layar. Temukan pendekatan agar kelima tujuan diketahui tanpa menggeser tab untuk mencari fitur utama.

Ringkasan dapat memuat pengukuran terakhir, EC, PPM, kegiatan terakhir, status panen, hal yang perlu diperhatikan dan kas GH. Pertahankan konteks greenhouse saat berpindah halaman. Contoh umur di atas adalah catatan manual dari audit, bukan hasil perhitungan kalender.

### M. Pengaturan greenhouse

- **Budidaya.** Musim dan kelompok tanam, varietas, jadwal kegiatan, target EC, PPM dan pH.
- **Bahan dan panen.** Bahan, satuan, kualitas panen.
- **Orang dan status.** Pekerja yang ditugaskan, ubah nama dan status greenhouse.

Buat Tambah varietas mudah ditemukan tanpa menebak atau melewati beberapa halaman pengaturan.

### N. Cek catatan pekerja

Sediakan kegiatan dan panen, Belum dicek, Sudah dicek, Sesuai, Filter, detail dan tindakan pemeriksaan sesuai kewenangan pengelola. Tunjukkan prioritas pemeriksaan serta kondisi ketika semua catatan sudah diperiksa.

### O. Rekap panen dan laporan musim

**Rekap panen** memuat pilihan GH, periode, kelompok tanam, varietas, total hasil, target, hasil layak, hasil cacat dan progres. Bedakan nilai nol dari target yang belum ditetapkan.

**Laporan musim** memuat daftar musim selesai, detail, tanggal penutupan, panen, penjualan, biaya standar, pengeluaran aktual sebagai pembanding, kegiatan tercatat, peringatan saat penutupan dan akses Unduh PDF serta Unduh Excel. Pastikan tombol unduh dapat ditemukan tanpa harus selalu menggulir ke akhir.

## 9. Perbaikan wajib dari audit

| Masalah saat ini | Persyaratan redesign |
|---|---|
| Umur GH1 berbeda antara Beranda dan detail | Jelaskan sumber dan tanggal umur terakhir secara konsisten |
| HSS negatif | Tampilkan tanggal semai yang belum tiba |
| Nama GH1 dan GH 1 sulit dibedakan | Beri konteks varietas, musim dan status. Jangan gabungkan berdasarkan nama |
| Gaji dan sewa tersembunyi | Catat → Pengeluaran → Bayar gaji atau sewa |
| Posisi chip Riwayat berubah | Pertahankan posisi kategori |
| Pengukuran tampak selalu wajib | Jelaskan kondisi wajib dan opsional |
| Pengaturan tersembunyi | Sediakan akses yang mudah dikenali |
| Tren pengukuran memakai keranjang panen | Gunakan grafik pengukuran |
| Ganti musim tanpa alternatif | Tampilkan hanya jika tersedia |
| Tombol berisiko di area navigasi | Pisahkan dari tindakan rutin |
| TC, FC dan VC | Dahulukan istilah bahasa Indonesia |
| Nama tindakan berubah antarhalaman | Gunakan istilah konsisten |
| Dua ikon aplikasi sulit dibedakan | Identitas launcher kuat dan pembeda untuk versi uji |

## 10. Sistem ikon

Ikon perlu mudah dikenali sekilas, cukup besar, berbobot jelas, bergaya konsisten, relevan dengan tindakan dan dilengkapi label teks. Gunakan panduan makna berikut atau kembangkan sistem ikon khusus Inofarm yang lebih baik.

| Fungsi | Konsep ikon |
|---|---|
| Beranda | Rumah |
| Riwayat | Jam dengan panah kembali |
| Catat | Tambah |
| Keuangan | Dompet dan uang |
| Kelola | Pengaturan greenhouse |
| Kegiatan | Papan kegiatan dan pensil |
| Pengukuran | Tetes air dan indikator |
| Panen | Keranjang berisi melon |
| Penjualan | Struk transaksi |
| Pengeluaran | Uang keluar |
| Belanja bahan | Benih atau kantong bahan |
| Gaji | Pekerja dan uang |
| Sewa | Tanah atau bangunan |
| Aset | Peralatan |
| Varietas | Bibit tanaman |
| Musim | Kalender dan tanaman |
| Cek catatan | Papan pemeriksaan |
| Laporan | Dokumen |
| Tren pengukuran | Grafik garis |
| Pekerja | Kelompok orang |
| Filter | Corong |
| Penyusutan | Grafik menurun |

Jangan menggunakan satu ikon untuk dua fungsi bermakna berbeda tanpa pembeda yang jelas.

## 11. Usability dan aksesibilitas

- Acuan Android 393 × 852 dp dengan rentang lebar 360–412 dp.
- Sasaran sentuh minimal 48 × 48 dp, ikon navigasi sekitar 24–28 dp dan ikon fitur utama sekitar 28–36 dp.
- Teks utama sekitar 14–16 sp, judul halaman sekitar 22–28 sp, kontras teks normal minimal 4,5:1.
- Hierarki tipografi jelas, label input tetap terlihat saat mengetik dan dukungan pembesaran font.
- Perhatikan ibu jari, keyboard Android, area aman dan navigasi Kembali.
- Jangan hanya mengandalkan warna. Hindari teks penting terpotong dan gulir horizontal untuk fungsi utama.
- Gunakan format Rupiah Indonesia dan bahasa Indonesia sederhana yang natural.

Siapkan keadaan memuat, skeleton bila sesuai, kosong, gagal, luring, belum terkirim, berhasil disimpan, konflik data, validasi, konfirmasi, tombol nonaktif, tema terang dan tema gelap.

## 12. Data simulasi

| Informasi | Contoh |
|---|---|
| Nama kebun | Inofarm Jogja |
| Pengguna | Pengelola |
| Periode | Desember 2026 |
| Musim aktif | Musim 4 |
| GH1 | Sweet Hami, umur terakhir dicatat HSS 7 |
| GH2 | Belum mulai semai |
| GH3 | Yellow Hami |
| EC | 1,8 mS/cm |
| Pemasukan bulan ini | Rp22.885.000 |
| Pengeluaran bulan ini | Rp4.050.000 |

Tambahkan data simulasi lain bila dibutuhkan untuk interaksi. Pastikan tanggal semai, umur, stok, panen, penjualan dan transaksi konsisten antarhalaman. Beri label pada sumber angka bila umur manual berbeda dari umur kalender. Jangan memakai lorem ipsum atau menghubungkan prototipe ke database asli.

## 13. Interaksi prototipe yang wajib tersedia

Pada Tahap 4, wujudkan seluruh skenario berikut dari awal sampai akhir dengan state lokal. Tombol yang tampak aktif harus berfungsi. Jangan mengganti layar interaktif dengan gambar statis.

1. Masuk sebagai pengelola.
2. Melihat Beranda.
3. Membuka detail greenhouse.
4. Mencatat pengukuran EC dan PPM.
5. Mencatat kegiatan budidaya.
6. Mencatat panen.
7. Mencatat belanja benih.
8. Mencatat gaji pekerja.
9. Mencatat sewa tanah.
10. Mencatat pembelian aset.
11. Mencatat penjualan.
12. Melihat riwayat.
13. Menggunakan filter riwayat.
14. Melihat rekap panen.
15. Memulai semai pada greenhouse kosong.
16. Menambahkan varietas.
17. Memeriksa catatan pekerja.
18. Membuka laporan musim.
19. Melihat simulasi unduh laporan.
20. Mengubah tema.
21. Membatalkan form yang telah diisi.
22. Memperbaiki data dari Ringkasan.
23. Keluar dan masuk kembali.

## 14. Design system dan serah terima ke developer

Desain akan diterjemahkan oleh coding agent ke Kotlin dan Jetpack Compose. Dokumentasikan spesifikasi secara presisi.

| Kelompok | Isi |
|---|---|
| Warna | Primary, secondary, tertiary, background, surface, text, border, success, warning, error, information, tema terang dan gelap beserta seluruh HEX |
| Tipografi | Nama font, weight, ukuran, tinggi baris, jarak huruf dan hierarki |
| Layout | Skala jarak, margin, padding, radius, elevasi, bayangan, ukuran komponen dan ikon, grid dan area aman |
| Komponen | Navigasi bawah, app bar, tombol utama dan sekunder, tombol ikon, kartu GH, menu tindakan, form, pemilih, bottom sheet, dialog, snackbar, penanda status, grafik, keadaan kosong dan memuat |
| Gerak | Durasi, easing, transisi layar dan bottom sheet, umpan balik tombol, interaksi kecil dan reduced motion |
| Aset | SVG, PNG, WebP, logo, ilustrasi, ikon, font, lisensi dan sumber library eksternal |

Pastikan aset penting dapat diekspor dan dipakai kembali. Hindari ketergantungan pada aset eksternal yang tidak tersedia saat implementasi. Sebutkan jika ada batas lisensi atau ekspor.

## 15. Tahapan pengerjaan

### Tahap 1 · Eksplorasi visual

Buat tiga alternatif **high-fidelity** untuk Beranda dan menu Catat. Semua konsep harus memiliki kualitas visual setara, tetapi berbeda secara nyata dalam komposisi, struktur, ikonografi dan karakter. Gunakan ukuran layar dan data contoh yang sama agar mudah dibandingkan.

| Konsep | Arah |
|---|---|
| A · Botanical Premium | Alami, elegan, ilustrasi greenhouse dan detail visual khas |
| B · Field Friendly | Tombol besar, pengenalan fungsi yang cepat, kontras tinggi dan penggunaan lapangan |
| C · Creative Direction | Tentukan arah original yang menurut Anda paling tepat untuk Inofarm. Gunakan kreativitas terbaik Anda |

Tampilkan **enam tampilan** untuk dibandingkan langsung, satu Beranda dan satu keadaan Catat terbuka untuk setiap konsep. Jangan sekadar menukar warna pada struktur yang sama. Sajikan hasil visualnya terlebih dahulu.

**Berhenti setelah ketiga alternatif terlihat dan tunggu saya memilih. Jangan lanjut ke Tahap 2 sebelum saya memilih arah desain.**

### Tahap 2 · Arsitektur informasi

Setelah saya memilih, susun sitemap, user flow, struktur navigasi, hubungan antarhalaman, alur pencatatan dan hierarki informasi.

### Tahap 3 · Desain high-fidelity

Kembangkan seluruh layar pengelola dari arah terpilih. Pertahankan konsistensi design system, termasuk keadaan alternatif dan dialog.

### Tahap 4 · Prototipe interaktif

Hubungkan seluruh layar agar bisa dipakai sebagai simulasi Android. Pastikan 23 skenario di bagian 13 berjalan.

### Tahap 5 · Review UX

Evaluasi sepuluh heuristik Nielsen, beban kognitif, kemudahan menemukan fitur, konsistensi ikon, keterbacaan, penggunaan satu tangan, terminologi dan kemudahan penyelesaian tugas. Bedakan penilaian perancang dari hasil pengujian pengguna sungguhan.

### Tahap 6 · Serah terima developer

Siapkan source code prototipe lengkap, aset, design tokens dan dokumentasi implementasi. Jika lingkungan mendukung ekspor proyek, sediakan paket lengkap yang dapat diunduh.

## 16. Ketentuan akhir

- Pertahankan kebutuhan bisnis dan fungsi penting. Jelaskan fitur baru yang memerlukan perubahan backend sebelum mengusulkannya untuk implementasi.
- Jangan menambah IoT atau sensor otomatis, mengotomatisasi input HSS/HST, melewati Ringkasan atau mengembalikan laba dan rasio ke laporan musim.
- Hindari tampilan terlalu polos demi minimalisme. Berikan perhatian seimbang pada estetika dan kemudahan pemakaian.
- Semua tampilan menggunakan bahasa Indonesia dan mengutamakan pengalaman Android native.
- Gunakan kreativitas terbaik untuk menghasilkan desain berkarakter yang layak dipakai sebagai produk nyata.

**Mulai Tahap 1 sekarang. Tampilkan tiga alternatif Beranda dan Catat, lalu tunggu pilihan saya.**
