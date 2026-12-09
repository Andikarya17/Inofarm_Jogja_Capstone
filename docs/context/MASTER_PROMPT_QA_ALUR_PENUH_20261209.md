# Master prompt: QA satu alur penuh pengelola di database asli (9 Desember 2026)

Salin seluruh isi dokumen ini sebagai pesan pertama ke sesi Claude Code baru di laptop ini. Folder kerja: `D:/Semester 7/Capstone 2/inofarm-jogja---hydroponic-iot-&-nutrition-manager`.

---

Kamu akan menguji aplikasi Inofarm dari awal sampai akhir, seperti pengelola kebun sungguhan memakainya: membuat musim baru, memasukkan greenhouse, mencatat kegiatan dan panen, menjual hasil panen, lalu memeriksa semua fitur keuangan. Ujinya dilakukan di emulator Android terhadap **database asli**. Hasil akhirnya adalah **laporan temuan**: apakah setiap fitur berjalan sesuai alur dan fungsinya, dan apakah angka di layar sama dengan isi database dan berkas unduhan.

Kamu **hanya menguji dan melaporkan**. Jangan mengubah kode, jangan commit, jangan push, jangan pindah branch.

Pemilik proyek berbicara bahasa Indonesia santai. Jawab dalam bahasa Indonesia yang sederhana dan ringkas, tanpa jargon yang tidak perlu, dan tanpa tanda pisah panjang (em dash).

## 0. Aturan yang tidak boleh dilanggar

1. **Data uji tidak boleh dihapus.** Semua yang kamu buat harus tetap ada sesudah QA, supaya pemilik bisa memeriksanya. Jangan memakai tombol Hapus, Nonaktifkan, `inofarm:purge-greenhouse`, atau SQL yang menulis. Satu-satunya pembatalan yang boleh adalah langkah uji pembatalan yang tertulis di rencana data (bagian 5), dan itu hanya untuk catatan yang kamu buat sendiri.
2. **Data asli tidak boleh disentuh.** Musim 1, GH1, GH2, data milik mereka, harga perorangan yang sudah ada, dan pembeli lama tidak boleh diubah, ditutup, dibatalkan atau dipindah. Jangan pernah memilih "Semua GH" saat yang terpilih Musim 1. Jangan menutup Musim 1.
3. **SQL hanya SELECT**, di dalam transaksi read-only. Data dibuat lewat layar aplikasi, bukan lewat SQL, API langsung, atau skrip fixture.
4. **Backup dulu** sebelum data pertama disimpan (bagian 3).
5. **Berhenti dan minta persetujuan pemilik** di dua titik: sesudah ringkasan pemahamanmu (bagian 2), dan sebelum menyimpan data pertama. Persetujuan di satu titik tidak berlaku untuk titik lain.
6. Jangan menjalankan `migrate`, `migrate:fresh`, `migrate:reset`, `migrate:rollback`, `db:seed`, restore, `scripts/local-database.ps1`, PHPUnit, atau skrip `*-fixture.php`. Jangan mengubah `backend/.env`, `JAVA_HOME`, SDK atau konfigurasi git.
7. Jangan uninstall aplikasi dan jangan Clear data di emulator. Pasang APK selalu dengan `adb install -r`.
8. **Kamu tidak mengetik password.** Pemilik yang login sebagai pengelola di emulator. Bila sesi keluar atau aplikasi meminta login, berhenti dan minta pemilik login lagi.
9. Emulator hanya `Inofarm_Botanical_API30`, mode terang. Matikan emulator sesudah selesai.
10. Bila ragu, atau aplikasi berperilaku tidak sesuai rencana data, **tanya pemilik**. Jangan berimprovisasi dengan data asli.
11. Bila ada bug penghenti, catat lengkap lalu lanjutkan langkah lain yang tidak bergantung padanya. Jangan menyimpan ulang berkali-kali (bisa menggandakan catatan). Jangan memperbaiki kode.

## 1. Kenali aplikasinya dulu

### Apa ini

Aplikasi Android **Inofarm** untuk kebun melon hidroponik Inofarm Jogja: pencatatan operasional dan evaluasi keuangan per greenhouse (GH). Semua data diketik manual; tidak ada sensor atau IoT. Backend Laravel 13 + MySQL 8, API di `/api/v2/`. Ada dua peran: **pekerja** (mencatat kegiatan dan panen, tidak melihat keuangan) dan **pengelola** (super admin: semua GH, semua akun, semua keuangan). QA ini hanya memakai **pengelola**.

Pengelola punya empat tab, **Beranda, Riwayat, Keuangan, Kelola**, dan tombol **Catat** di tengah dock. Setiap form pengelola punya Batal dan Simpan; Simpan membuka **Ringkasan** (Ubah / Simpan), lalu menunggu jawaban server. Tanggal sesudah hari ini ditolak.

### Baca berkas ini, berurutan

1. `CLAUDE.md` di root. Panjang; fokus pada paragraf "Musim kebun", "Alur keuangan satu form", Fase 2 sampai Fase 5, bagian "Peran dan kewenangan", "Aturan keuangan dan integritas", dan "Database dan model data".
2. `AGENTS.md` di root dan `backend/AGENTS.md`.
3. `README.md` bagian "Peran dan fitur" dan "Setelah pull dari main" (larangan dan cara menjalankan).
4. `docs/context/HANDOFF_MUSIM_KEBUN_FASE_1_4_20261202.md` (musim kebun).
5. Spec keuangan di `docs/superpowers/specs/`: `2026-12-08-alur-keuangan-satu-form-design.md`, `2026-12-08-beli-aset-fase-2-design.md`, `2026-12-09-laporan-musim-fase-3-design.md`, `2026-12-09-kelayakan-kebun-fase-4-design.md`, `2026-12-09-rapikan-keuangan-fase-5-design.md`.
6. `docs/context/MANAGER_QA_DEMO_REAL_DB_20261204.md`: QA serupa 4 Desember. Pakai sebagai contoh cara kerja dan format laporan. Data GH3/Musim 2 dari QA itu sudah dibersihkan pemilik.

**Peringatan:** `docs/context/PRD.md` (baris "GH memiliki banyak musim" dan alur "Login → pilih GH/musim/kelompok") dan paragraf "Cara kerjanya" di `README.md` **belum diperbarui** untuk musim kebun. Untuk alur, yang berlaku adalah ringkasan di bawah ini dan `CLAUDE.md`. Ketidaksesuaian dokumen itu boleh kamu catat sebagai temuan dokumentasi.

### Alur yang berlaku sekarang (musim kebun, 30 November sampai 2 Desember 2026)

- **Musim adalah wadah tingkat kebun** (`farm_seasons`), dengan nama bebas dan tanggal mulai. GH masuk ke musim sebagai **anggota**; baris `seasons` lama sekarang berarti keanggotaan satu GH di satu musim kebun.
- Boleh ada dua musim berjalan sekaligus, tetapi **satu GH hanya boleh ikut satu musim berjalan**.
- Urutan di aplikasi:
  1. GH harus ada dulu. GH baru dibuat lewat **Tambah greenhouse** (wizard). Di langkah 2 wizard, "Nanti saja" menyimpan GH tanpa musim; "Masukkan ke musim" memasukkannya ke musim yang sedang berjalan.
  2. **Buat musim** (Beranda): nama, tanggal mulai, catatan, lalu pilih GH yang ikut (minimal satu GH aktif yang belum ikut musim berjalan).
  3. **Halaman musim → Tambah greenhouse** untuk memasukkan GH lain ke musim yang sudah berjalan.
  4. **Mulai semai** per GH di dalam musim: satu atau dua varietas, jumlah tanaman, tanggal semai dan pindah tanam.
  5. **Catat** (pengelola): pilih musim dulu, lalu GH anggota musim itu. Pilihannya Kegiatan, Panen, Penjualan, Uang keluar.
  6. **Catat kegiatan**: satu form per GH berisi HSS/HST (diketik), pengukuran EC (wajib) dan PPM (opsional) sebelum dan sesudah inject sekaligus, nutrisi AB Mix dan nutrisi tambahan, semprot per varietas, stadia, catatan. Tersimpan sebagai beberapa bagian dengan `entry_batch_id` yang sama.
  7. **Catat panen**: per varietas, baris **Layak** dan **Cacat** (kg, jumlah buah opsional), tanpa grade.
  8. **Penjualan**: satu penjualan per musim kebun, boleh lintas GH (chip GH di setiap kartu buah). Stok dikurangi dari panen paling lama (FIFO). Tiga tipe pembeli: **Perorangan** (harga tetap dari Kelola → Harga perorangan), **Retail** (harga ditawar per transaksi, ada petunjuk harga terakhir) dan **Mitra** (grade A/B/C per kg). Bagian per GH dibulatkan per penjualan per GH.
  9. **Tutup musim** kapan saja: membuat **salinan beku** (laporan musim) dan, sejak Fase 2, penyusutan aset otomatis. **Buka kembali** membatalkan penyusutan otomatis musim itu; menutup lagi membuat salinan baru ("Salinan ke-2"), salinan lama tetap ada.
- **Aturan uang musim kebun:** musim yang **berjalan** hanya menghitung GH aktif; musim yang **selesai** menghitung semua anggotanya.

### Alur keuangan yang berlaku (8 sampai 9 Desember 2026)

- **Angka resmi** = lembar **biaya standar** FC/VC per musim kebun, berlaku **utuh untuk setiap GH**: TC kebun = TC per GH × jumlah GH yang dihitung. Ditambah **penjualan**. Lembar punya 7 baris wajib (FC: Biaya penyusutan, Sewa tanah, Tenaga kerja; VC: Cocopeat/rockwool, Nutrisi AB Mix, Nutrisi tambahan dan pestisida, Benih) dan boleh baris tambahan. Baris "Biaya penyusutan" tetap diketik.
- **Tidak boleh tampil di layar dan PDF laporan musim:** laba, R/C, B/C, BEP, "Penerimaan (TR)". (CSV/ekspor lama tidak termasuk.)
- **Uang nyata hanya pembanding, tidak pernah mengubah TC:**
  - **Catat → Uang keluar → Belanja/biaya** (Fase 1): pilih GH (satu GH atau **Semua GH** anggota musim yang sama), "Untuk apa" dari baris lembar biaya atau **Lainnya** (nama + Biaya tetap/variabel), nominal, tanggal. Semua GH dibagi rata dalam sen; sisa sen ke GH terakhir menurut urutan nama. Server membuat pembayaran + alokasi otomatis dalam satu transaksi. Pembatalan menawarkan "Batalkan semua GH". Di layar Biaya standar, tiap baris menampilkan **"tercatat rata-rata per GH Rp…"** (jumlah alokasi aktif ÷ jumlah GH yang dihitung; Lainnya dikumpulkan di "Belanja lain").
  - **Catat → Uang keluar → Beli aset** (Fase 2): nama, harga, nilai sisa, usia pakai (tahun), tanggal beli, satu GH atau Semua GH (Semua GH = satu aset per GH, harga dan nilai sisa dibagi rata). Tanpa kategori biaya. Saat musim ditutup, server membuat penyusutan per aset aktif per GH = **anggaran tahun ÷ 4** (HALF_UP, dibatasi sisa anggaran tahun dan sisa nilai). Hasilnya tampil sebagai "tercatat" di baris Biaya penyusutan.
- **Laporan musim** (Fase 3): Keuangan → Laporan dan kelayakan → **Laporan musim** → daftar musim selesai → halaman salinan ("Salinan ke-n") dengan kartu **Uang keluar nyata** (belanja per baris dan per GH, penyusutan penutupan itu, aset dibeli), **Unduh PDF laporan** dan **Unduh Excel**. PDF memuat biaya standar, TC kebun, penjualan, panen, uang keluar nyata, catatan penutupan, tanpa laba/rasio.
- **Kelayakan kebun** (Fase 4): Keuangan → Laporan dan kelayakan → **Kelayakan kebun**. Menghitung NPV, IRR, PP, DPP untuk **seluruh kebun per tahun** dari aset, penjualan dan lembar biaya yang tercatat; tidak disimpan. Bunga dan proyeksi tidak punya nilai bawaan. Modal awal Rp0 tidak menampilkan kesimpulan. Rumus lengkap ada di spec Fase 4 bagian "Aturan hitung".
- **Tab Keuangan** (Fase 5): bagian "Laporan dan kelayakan" (kartu Laporan musim dan Kelayakan kebun) di atas **Biaya nyata**; Alat keuangan sudah tidak ada; Cadangan data pindah ke Kelola → Pemeliharaan.

## 2. Titik henti pertama: ringkas pemahamanmu

Sesudah membaca, tulis ke pemilik (maksimal satu layar):

- aplikasi ini apa, dan alur pengelola dari musim baru sampai penjualan dan laporan, dengan kata-katamu sendiri;
- rencana uji (bagian 5) yang sudah kamu sesuaikan dengan kondisi aplikasi, termasuk angka harapan;
- pertanyaanmu.

**Tunggu persetujuan pemilik** sebelum lanjut.

## 3. Persiapan

1. `git status`, `git rev-parse --short HEAD`, `git log -1 --format=%s`. Jangan ubah apa pun. Kode di checkout ini sama dengan `github/main` `d6be566` (PR #111) per 9 Desember; periksa dengan `git fetch github` lalu `git diff --stat HEAD github/main`. Bila berbeda, laporkan ke pemilik dan tanya sebelum lanjut.
2. Nyalakan MySQL proyek (3307) dan Laravel (8000) dengan `./scripts/start-backend-for-studio.ps1`. Skrip ini hanya menyalakan, tanpa migrate atau seed, dan Laravel membaca `backend/.env` (database `inofarm_finance_local`). Log permintaan ada di `.runtime/studio-backend.stdout.log`.
3. Periksa database dan migration, hanya baca:
   - `DB_DATABASE` di `backend/.env` harus `inofarm_finance_local`, host `127.0.0.1:3307`;
   - `.tools/php/php.exe backend/artisan migrate:status --pending=1` harus "No pending migrations" (migration terakhir `2026_12_09_000028_asset_purchase`). **Bila ada yang tertunda, berhenti dan tanya pemilik. Jangan migrate.**
4. Backup ke luar repo:
   ```powershell
   ./scripts/backup-mysql.ps1 -OutDir D:/inofarm-backup -EnvFile backend/.env
   ```
   Catat nama berkas, ukuran, SHA-256, dan pastikan berakhir dengan "Dump completed".
5. Potret kondisi awal (SELECT di transaksi read-only), simpan ke `outputs/qa-alur-penuh-20261209/`:
   - `counts-before.txt`: jumlah baris semua tabel;
   - `real-before.txt`: baris milik GH1, GH2 dan Musim 1 (greenhouses, farm_seasons, seasons, planting_groups, harvests, harvest_items, sales, sale_lines, sale_items, season_cost_sheets dan barisnya, expenses, cost_allocations, assets, depreciation_allocations), customers dan consumer_prices. Dipakai untuk membuktikan data asli tidak berubah;
   - angka Beranda dan Keuangan Musim 1 di layar (TC, penjualan, panen), sebagai pembanding akhir.
   Cara SQL: `.tools/php/php.exe backend/artisan tinker` dengan `DB::statement('SET SESSION TRANSACTION READ ONLY'); DB::beginTransaction(); ... DB::rollBack();`, atau `mysql.exe` Laragon (`C:/laragon/bin/mysql/mysql-8.0.30-winx64/bin/mysql.exe`) dengan `START TRANSACTION READ ONLY`. Jangan menampilkan password database di chat atau laporan.
6. Emulator dan APK:
   ```powershell
   & "$env:LOCALAPPDATA/Android/Sdk/emulator/emulator.exe" -avd Inofarm_Botanical_API30 -gpu swiftshader_indirect
   ```
   Jalankan di latar belakang, tunggu `adb shell getprop sys.boot_completed` = 1. Build dan pasang:
   ```powershell
   ./scripts/build-android.ps1 -JavaHome "C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot" -SdkPath "$env:LOCALAPPDATA/Android/Sdk" -Tasks ':app:assembleDebug'
   ```
   ```powershell
   adb install -r android/app/build/outputs/apk/debug/app-debug.apk
   ```
   Paket debug `com.inofarm.jogja.finance`, alamat server bawaan emulator `http://10.0.2.2:8000/api/v2/`.
7. Minta pemilik login sebagai pengelola bila belum. Tunggu sinkron pertama selesai (indikator "belum terkirim" kosong) sebelum memeriksa layar.
8. Menggerakkan emulator: `adb exec-out screencap -p > <berkas>.png` untuk melihat layar (baca gambarnya), `adb shell uiautomator dump /sdcard/ui.xml` lalu `adb pull` untuk koordinat dan teks, `adb shell input tap x y`, `adb shell input swipe ...`, `adb shell input text` (spasi ditulis `%s`), `adb shell input keyevent 4` untuk Kembali. Simpan screenshot bernomor per langkah (A01, A02, ...) di `outputs/qa-alur-penuh-20261209/`. Folder `outputs/` di-ignore git.

## 4. Cara memeriksa setiap langkah

Untuk setiap langkah catat: apa yang diketuk, berapa lama Simpan menunggu server, pesan yang muncul, screenshot, dan hasil.

Setiap angka diperiksa di empat sumber bila ada: **harapan** (hitung sebelum mengetik, dari rencana data), **layar**, **SQL**, **berkas** (PDF/Excel yang diunduh aplikasi, ditarik dengan `adb pull` dari folder Download emulator). Tulis label sumbernya di laporan. Satu angka yang berbeda di salah satu sumber adalah temuan.

Selain fungsi, perhatikan juga:
- kalimat di layar yang teknis, membingungkan atau tidak konsisten (mis. kode galat mentah, istilah Inggris, "null");
- langkah yang tidak sesuai alur di bagian 1 (mis. aplikasi memaksa urutan lain);
- keadaan kosong, pesan galat, dan pesan penolakan: apakah menjelaskan apa yang harus dilakukan;
- catatan ganda, angka nol palsu, atau data yang hilang sesudah kembali ke layar.

## 5. Rencana data dan angka harapan

Semua nama diberi awalan **UJI** supaya mudah dicari. Sesuaikan bila aplikasi tidak memungkinkan, tetapi catat setiap penyimpangan beserta alasannya, dan tanya pemilik dulu bila penyimpangan itu menyentuh data asli. Tanggal semuanya sebelum hari ini (aplikasi menolak tanggal masa depan). Jam WIB.

### A. Greenhouse dan musim

| No | Langkah | Harapan |
|---|---|---|
| A1 | Beranda/Kelola → Tambah greenhouse: **UJI ALUR A**, langkah 2 pilih **Nanti saja** | GH tersimpan tanpa musim |
| A2 | Tambah greenhouse **UJI ALUR B**, juga Nanti saja | Sama |
| A3 | Coba Buat musim tanpa memilih GH | Ditolak "Pilih sedikitnya satu greenhouse." Lalu buang isiannya |
| A4 | Beranda → **Buat musim**: nama **Musim Uji Alur Des 2026**, mulai **1 Sep 2026**, catatan "QA alur penuh 9 Des", GH: **UJI ALUR A** saja. GH1/GH2 tidak boleh muncul sebagai pilihan (sudah di Musim 1) | Musim tersimpan, berjalan, 1 GH. Beranda menampilkan dua musim berjalan |
| A5 | Halaman musim → **Tambah greenhouse** → **UJI ALUR B** | Musim berisi 2 GH |
| A6 | Mulai semai **UJI ALUR A**: **Inthanon** 200 tanaman dan **Golden Aroma** 200 tanaman, semai **3 Sep 2026**, pindah tanam **15 Sep 2026** | Dua kelompok tanam. Kartu menampilkan HSS sesuai hari ini (3 Sep = HSS 1) |
| A7 | Mulai semai **UJI ALUR B**: **Inthanon** 300 tanaman, semai 3 Sep, pindah tanam 15 Sep | Satu kelompok |

### B. Biaya standar (lembar Musim Uji Alur Des 2026, per GH)

| Baris | Jenis | Per GH |
|---|---|---|
| Biaya penyusutan | FC | Rp600.000 |
| Sewa tanah | FC | Rp1.200.000 |
| Tenaga kerja | FC | Rp2.400.000 |
| Cocopeat/rockwool | VC | Rp450.000 |
| Nutrisi AB Mix | VC | Rp300.000 |
| Nutrisi tambahan dan pestisida | VC | Rp200.000 |
| Benih | VC | Rp640.000 |

Harapan: FC Rp4.200.000, VC Rp1.590.000, **TC per GH Rp5.790.000**, **TC kebun Rp11.580.000** (2 GH aktif). Musim 1 tetap dengan angkanya sendiri.

### C. Uang keluar: belanja (Catat → Uang keluar → Belanja/biaya, musim terpilih **Musim Uji Alur Des 2026**)

| No | GH | Untuk apa | Nominal | Tanggal | Harapan per GH |
|---|---|---|---|---|---|
| C1 | Semua GH | Nutrisi AB Mix | Rp450.000 | 10 Sep 2026 08.00 | A 225.000, B 225.000 |
| C2 | UJI ALUR A | Benih | Rp640.000 | 3 Sep 2026 08.00 | A 640.000 |
| C3 | UJI ALUR B | Lainnya: "UJI Plastik mulsa", Biaya tetap | Rp75.000 | 12 Sep 2026 08.00 | B 75.000 |
| C4 | Semua GH | Tenaga kerja | Rp200.000 | 30 Sep 2026 08.00 | A 100.000, B 100.000, lalu dibatalkan |
| C5 | Buka detail C4 → **Batalkan semua GH** | | | | Kedua pembayaran dan alokasinya batal dalam satu operasi |

Periksa juga: pilihan "Semua GH" hanya berarti UJI ALUR A dan B (bukan GH1/GH2); baris "Biaya penyusutan" tidak ditawarkan di "Untuk apa"; Ringkasan menampilkan pembagian per GH.

Harapan di layar Biaya standar musim uji (berjalan, 2 GH aktif): "tercatat rata-rata per GH" **Nutrisi AB Mix Rp225.000**, **Benih Rp320.000**, **Belanja lain Rp37.500**; Tenaga kerja tanpa teks tercatat (C4 batal). TC tetap Rp11.580.000. Uang keluar nyata total aktif Rp1.165.000 (A 865.000, B 300.000).

### D. Uang keluar: beli aset (Catat → Uang keluar → Beli aset)

| No | GH | Nama | Harga | Nilai sisa | Usia | Tanggal beli | Harapan |
|---|---|---|---|---|---|---|---|
| D1 | UJI ALUR A | UJI Pompa air 125 W | Rp1.250.000 | Rp150.000 | 5 tahun | 1 Sep 2026 | Penyusutan tahunan 220.000; "kira-kira per musim" 55.000 |
| D2 | Semua GH | UJI Instalasi NFT | Rp4.000.000 | Rp400.000 | 4 tahun | 1 Sep 2026 | Dua aset, per GH harga 2.000.000 dan sisa 200.000; tahunan 450.000 per GH; per musim 112.500 per GH |

Periksa: tidak ada pilihan kategori biaya; aset tidak mengubah TC; belum ada penyusutan sebelum musim ditutup.

### E. Kegiatan (Catat → musim uji → GH)

| No | GH | Isi | Harapan |
|---|---|---|---|
| E1 | UJI ALUR A | 25 Nov 2026 07.30, **HST 72**. Sebelum inject EC 2,4 PPM 1680; sesudah inject EC 2,8 PPM 1960. AB Mix 10 L, nutrisi tambahan MKP 300 gram. Semprot **untuk kedua varietas** (Inthanon dan Golden Aroma): Amistartop 100 mL. Stadia "Pembesaran buah". Catatan "UJI kegiatan A" | Satu isian, beberapa bagian dengan `entry_batch_id` sama, **tanpa catatan ganda**, semprot kedua varietas diterima |
| E2 | UJI ALUR B | 25 Nov 2026 08.00, HST 72. Sebelum EC 2,5 (PPM kosong), sesudah EC 2,9 PPM 2030. Stadia "Pembesaran buah" | PPM kosong diterima (opsional), EC wajib |

Uji ulang khusus: pada QA 4 Desember, semprot untuk varietas kedua di GH dua varietas ditolak server (`running_period_changed`) dan Simpan ulang menggandakan 5 catatan. Perbaikannya sudah di-merge (`1f6cb70`). Pastikan bug itu tidak muncul lagi; bila muncul, **jangan Simpan ulang**, catat dan lanjutkan.

Sesudahnya periksa: Riwayat (chip musim uji, Kegiatan, Pengukuran), halaman GH (EC/PPM terakhir = sesudah inject), Riwayat → Pengukuran → Tren pengukuran.

### F. Panen (Catat → musim uji → GH → Panen), 1 Des 2026

| GH | Varietas | Layak | Cacat |
|---|---|---|---|
| UJI ALUR A | Inthanon | 100 kg (60 buah) | 10 kg (8 buah) |
| UJI ALUR A | Golden Aroma | 80 kg (50 buah) | 6 kg (tanpa jumlah buah) |
| UJI ALUR B | Inthanon | 150 kg (90 buah) | 12 kg (10 buah) |

Harapan: A 196 kg, B 162 kg, **total 358 kg** (Layak 330, Cacat 28). Periksa Halaman musim → Ringkasan panen, dan Beranda → Rekap panen (total semua GH = 358 kg + panen Musim 1).

### G. Penjualan (Catat → musim uji → Penjualan)

Sebelum G3, buka Kelola → Harga perorangan dan **catat** harga Inthanon Layak (Pl) dan Inthanon Cacat (Pc) yang sudah ada. **Jangan diubah.** Bila belum ada, tanya pemilik sebelum menambah.

| No | Tipe, tanggal | Baris | Harapan |
|---|---|---|---|
| G1 | **Mitra**, pembeli baru **UJI Mitra Sentosa** (dibuat dari form penjualan), 3 Des 2026 10.00, transfer | Inthanon Layak grade A, dari **A**, 60 kg × Rp30.000. Inthanon Layak grade A, dari **B**, 80 kg × Rp30.000. Golden Aroma Layak grade B, dari **A**, 50 kg × Rp25.000 | **Rp5.450.000**, 190 kg. Per GH: A Rp3.050.000 (110 kg), B Rp2.400.000 (80 kg) |
| G2 | **Retail**, pembeli baru **UJI Toko Buah**, 4 Des 2026 09.00, tunai | Inthanon Layak dari **B** 50 kg × Rp28.000. Golden Aroma Layak dari **A** 20 kg × Rp27.000 | **Rp1.940.000**, 70 kg. A Rp540.000 (20 kg), B Rp1.400.000 (50 kg) |
| G3 | **Perorangan**, tanpa nama, 5 Des 2026 10.00, tunai | Inthanon Cacat dari **A** 10 kg. Inthanon Layak dari **A** 5 kg. Harga harus terisi otomatis dari Kelola; jangan diubah | 10 × Pc + 5 × Pl, 15 kg, semua bagian A |
| G4 | Coba Retail baru: Golden Aroma Layak dari **A** 15 kg | | Ditolak karena sisa A hanya **10 kg**, dengan pesan yang jelas. Lalu Batal → Buang. Jumlah penjualan tidak bertambah |
| G5 | Buka form Retail baru untuk **UJI Toko Buah** | | Muncul petunjuk harga terakhir ke pembeli itu. Lalu Batal → Buang |

Harapan sisa stok: A Inthanon Layak 35 kg, A Inthanon Cacat 0, A Golden Aroma Layak 10 kg, A Golden Aroma Cacat 6 kg, B Inthanon Layak 20 kg, B Inthanon Cacat 12 kg. Penjualan musim uji total **Rp7.390.000 + G3**, 275 kg terjual (A 145 kg, B 130 kg). Periksa FIFO di `sale_items` (merujuk `harvest_items` panen 1 Des).

### H. Keuangan musim berjalan

Keuangan → chip **Musim Uji Alur Des 2026**: TC Rp11.580.000; penjualan per GH dan per tipe pembeli (Mitra Rp5.450.000, Retail Rp1.940.000, Perorangan = G3); grafik batang bisa diketuk; daftar penjualan dan rinciannya; Biaya standar dengan teks "tercatat"; Biaya nyata. Pastikan **tidak ada** laba, R/C, B/C, BEP, "Penerimaan (TR)". **Unduh Excel** musim uji, tarik berkasnya, bandingkan isinya. Ganti chip ke **Musim 1**: angkanya harus sama dengan potret awal.

### I. Tutup, buka kembali, tutup lagi (hanya musim uji)

| No | Langkah | Harapan |
|---|---|---|
| I1 | Halaman musim uji → **Tutup musim**. Baca peringatan close-check dan catat isinya | Musim selesai, salinan beku dibuat. Penyusutan otomatis: D1 Rp55.000 (A), D2 Rp112.500 per GH. **Total Rp280.000** (A 167.500, B 112.500) |
| I2 | Biaya standar musim uji | Baris Biaya penyusutan "tercatat rata-rata per GH **Rp140.000**" (280.000 ÷ 2 anggota). TC tetap Rp11.580.000 |
| I3 | Keuangan → **Laporan musim** → musim uji | Halaman salinan "Salinan ke-1": TC kebun Rp11.580.000, penjualan sama dengan H, panen 358 kg, kartu **Uang keluar nyata**: belanja per baris (Nutrisi AB Mix 450.000, Benih 640.000, Belanja lain 75.000; total 1.165.000), per GH (A 865.000, B 300.000), penyusutan 280.000, aset dibeli Rp5.250.000 (A 3.250.000, B 2.000.000). C4 yang batal tidak ikut |
| I4 | **Unduh PDF laporan** dan **Unduh Excel** dari halaman salinan, tarik berkasnya | Angka PDF = layar = SQL. PDF tidak memuat laba/R/C/B/C/BEP |
| I5 | **Buka kembali** musim uji | Penyusutan otomatis musim itu batal (SQL `depreciation_allocations`), teks tercatat penyusutan hilang, GH kembali berjalan |
| I6 | **Tutup musim** lagi | Penyusutan aktif lagi **Rp280.000, bukan dua kali lipat**. Laporan musim menampilkan "Salinan ke-2"; Salinan ke-1 tetap ada |

Kondisi akhir musim uji: **selesai (ditutup)**. Jangan buka kembali lagi.

### J. Kelayakan kebun

Keuangan → Laporan dan kelayakan → Kelayakan kebun. Isi "Bunga per tahun (%)" **6**, "Jumlah tahun" **3**, "Perkiraan kas per tahun (Rp)" **10.000.000**, "Tanggal mulai hitung" dibiarkan kosong dulu (catat tanggal "Otomatis: musim pertama" yang tampil), lalu Hitung. Ulangi dengan tanggal mulai hitung **1 Sep 2026**.

- Hitung harapanmu sendiri dari spec Fase 4 bagian "Aturan hitung" dan SQL (modal awal = semua aset aktif seluruh kebun, termasuk aset asli; jenis tahun actual/projection; NPV/IRR/PP/DPP), lalu bandingkan dengan layar.
- Catat bahwa tanggal dasar bawaan = tanggal mulai musim kebun paling awal. Karena musim uji mulai 1 Sep 2026, tanggal dasar bawaan bisa bergeser. Ini akibat data uji, laporkan sebagai catatan, bukan bug, kecuali hitungannya salah.
- Coba juga bunga kosong: indikator yang butuh bunga harus "Belum bisa dihitung", tanpa kesimpulan.

### K. Penutup

1. Pastikan tidak ada antrean "belum terkirim" yang tertinggal.
2. Potret akhir: `counts-after.txt`, `real-after.txt`. Bandingkan dengan potret awal: **semua baris milik GH1, GH2, Musim 1, pembeli lama dan harga perorangan harus identik.** Tabel bersama (change_feed, audit_logs, sync_operations, dll.) boleh bertambah; jelaskan.
3. Daftar semua id yang kamu buat (farm_season, greenhouses, planting_groups, activities, harvests, sales, customers, expenses, cost_allocations, assets, depreciation_allocations, farm_season_archives).
4. Matikan emulator (`adb emu kill`). Biarkan backend dan database apa adanya kecuali pemilik minta dimatikan.

## 6. Laporan temuan (hasil akhir)

Tulis `docs/context/QA_ALUR_PENUH_20261209.md` (sesuaikan tanggal bila dikerjakan hari lain). **Jangan commit.** Format mengikuti `MANAGER_QA_DEMO_REAL_DB_20261204.md`, isinya:

1. **Ringkasan** (paling atas, maksimal 10 baris): kesimpulan apakah alur penuh dan fitur keuangan sudah sesuai alur dan fungsinya, jumlah temuan per tingkat, dan bug penghenti bila ada.
2. **Lingkungan**: commit, database, migration, backup (berkas, ukuran, SHA-256), emulator, APK, akun (nama saja, tanpa password).
3. **Kondisi awal dan akhir**: tabel potret, plus bukti data asli tidak berubah.
4. **Hasil per langkah** A1 sampai K: ✅ sesuai / ⚠️ jalan dengan catatan / ❌ gagal, lama simpan, nomor screenshot.
5. **Tabel angka**: setiap angka kunci (TC, penjualan per GH dan per tipe, panen, stok, tercatat per baris, uang keluar nyata, penyusutan, kelayakan) dengan kolom harapan, layar, SQL, berkas, dan cocok/tidak.
6. **Temuan**, diurutkan dari yang paling parah:
   - **P0** penghenti (data salah, hilang, ganda, atau alur tidak bisa diselesaikan),
   - **P1** fungsi salah tetapi ada jalan lain,
   - **P2** tampilan atau kalimat membingungkan,
   - **P3** saran kecil.

   Setiap temuan: judul, layar/langkah, langkah reproduksi, harapan, kenyataan, bukti (screenshot, SQL, baris log `.runtime/studio-backend.stdout.log`), dan dugaan lokasi kode bila kamu tahu (tanpa memperbaikinya).
7. **Kesesuaian dengan alur dan fungsi**: tabel per fitur (Buat musim, Tambah GH ke musim, Mulai semai, Catat kegiatan, Pengukuran/tren, Panen, Ringkasan/Rekap panen, Penjualan tiga tipe dan lintas GH, FIFO/stok, Biaya standar, Belanja/biaya, Beli aset, Keuangan musim, Excel, Tutup/Buka/Tutup lagi, Penyusutan otomatis, Laporan musim + PDF, Kelayakan kebun, Riwayat): sesuai / sebagian / tidak, dengan alasan satu kalimat.
8. **Penyimpangan dari rencana data** dan alasannya.
9. **Data uji yang ditinggalkan**: daftar lengkap dengan id, supaya pemilik bisa memeriksa dan nanti memutuskan pembersihannya.
10. **Yang tidak diuji** dan alasannya (mis. alur pekerja, Cek catatan, ponsel fisik, TalkBack, mode gelap).
11. **Dokumentasi yang tidak sesuai** dengan aplikasi (mis. PRD dan README bagian "Cara kerjanya").

Lalu tulis ringkasan pendek di chat untuk pemilik: kesimpulan, temuan P0/P1, lokasi laporan dan screenshot, dan pengingat bahwa data uji sengaja dibiarkan di database.
