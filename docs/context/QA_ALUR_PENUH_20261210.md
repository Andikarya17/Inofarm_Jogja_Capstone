# QA alur penuh pengelola di database asli (10 Desember 2026)

QA satu alur penuh sebagai pengelola di emulator, terhadap database asli `inofarm_finance_local`, mengikuti [master prompt 9 Desember](MASTER_PROMPT_QA_ALUR_PENUH_20261209.md). Dikerjakan 10 Desember 2026 pukul 16.40 sampai 18.25 WIB.

Batas tugas: hanya menguji dan melaporkan. Tidak ada perubahan kode, commit, push atau pindah branch. SQL hanya SELECT di dalam transaksi read-only. Semua data uji dibuat lewat layar aplikasi dan sengaja **dibiarkan** di database.

Label sumber angka:
- **harapan**: dihitung dari rencana data sebelum diketik;
- **layar**: dilihat di emulator;
- **SQL**: hasil SELECT;
- **berkas**: isi Excel/PDF yang diunduh aplikasi lalu ditarik dengan `adb pull`.

Bukti ada di `outputs/qa-alur-penuh-20261210/`: screenshot bernomor per langkah, `log.md`, potret SQL dan `berkas/`. Folder ini di-ignore git, jadi tautannya hanya berlaku di laptop ini.

## Ringkasan

- **Kesimpulan:** alur dari Tambah greenhouse sampai Tutup musim, Laporan musim dan Kelayakan kebun berjalan sesuai alur. Semua angka kunci sama di harapan, layar, SQL dan berkas (TC, penjualan per GH dan per tipe, panen, stok, FIFO, "tercatat", uang keluar nyata, penyusutan, NPV/IRR).
- **Data asli aman:** 299 baris data asli identik sebelum dan sesudah QA, 0 berubah atau hilang. Angka Keuangan Musim 1 di layar sama dengan potret awal.
- **Bug semprot dua varietas (QA 4 Des) tidak muncul lagi:** satu isian menjadi 6 bagian dengan `entry_batch_id` sama, tanpa catatan ganda.
- **Temuan: P0 1, P1 2, P2 10, P3 9.**
- **P0:** musim yang sudah ditutup tidak bisa dibuka kembali dari aplikasi begitu halaman musim ditinggalkan. Halaman musim hanya bisa dibuka dari kartu musim *berjalan* di Beranda. Jalur lama di Kelola ditolak server untuk musim dengan 2 GH atau lebih. Akibatnya langkah **I5 dan I6 tidak bisa dijalankan**, dan musim uji tetap tertutup dengan Salinan ke-1.
- **P1:** (1) tombol Kembali di form Biaya standar membuang isian tanpa bertanya; (2) lembar biaya musim baru otomatis tersalin dari lembar Musim 1, sehingga musim yang belum diisi langsung tampil ber-TC Rp9.000.000.

## 1. Lingkungan

| Hal | Isi |
|---|---|
| Kode | Branch `docs-qa-alur-penuh`, HEAD `1255c8d` ("docs: master prompt QA alur penuh, PRD dan README ikut alur musim kebun"). Beda dengan `github/main` `d6be566` hanya 3 berkas dokumen (README, PRD, master prompt), kode aplikasi sama |
| Database | MySQL `127.0.0.1:3307`, `inofarm_finance_local` (dari `backend/.env`) |
| Migration | `migrate:status --pending=1`: "No pending migrations". Terakhir `2026_12_09_000028_asset_purchase`. 62 tabel |
| Backup | `D:/inofarm-backup/inofarm_finance_local-20261210-164406.sql`, 1.160.195 byte, SHA-256 `2ab9f5318cba2c3819497a299ffd8f11a56ac79323c1e00a6d01491582c722e3`, diakhiri "Dump completed". Dijalankan dengan `-RetentionDays 3650` (lihat bagian 8) |
| Backend | `scripts/start-backend-for-studio.ps1` (MySQL 3307 + `artisan serve` 8000, tanpa migrate/seed). `laravel.log` tanpa ERROR selama QA |
| Emulator | `Inofarm_Botanical_API30`, `-gpu swiftshader_indirect`, mode terang. Dimatikan sesudah QA (`adb emu kill`) |
| APK | Debug `com.inofarm.jogja.finance` 0.3.0, `:app:assembleDebug` UP-TO-DATE (build 9 Des 21.05, kode sama dengan HEAD), dipasang `adb install -r` 16.45 |
| Akun | **Pengelola 1**. Sesi di emulator sudah berakhir, lalu pemilik login sendiri. Tidak ada password yang diketik oleh Claude |

## 2. Kondisi awal dan akhir

### Data yang ada sebelum QA (SQL)

Berbeda dengan master prompt, GH3 dan Musim 2 **belum** dibersihkan. Ada juga GH dan musim lain:

| Musim kebun | Mulai | GH anggota | Status |
|---|---|---|---|
| Musim 1 | 1 Okt 2026 | GH1, GH2 | berjalan |
| Musim 2 | 1 Sep 2026 | GH3 | berjalan |
| musim 4 th 2026 | 4 Des 2026 | GH 1 Musim 4 | berjalan |

Semua data ini diperlakukan sebagai data asli dan tidak disentuh (keputusan pemilik di titik henti 2).

### Layar awal (pembanding akhir)

- Beranda, Kas Desember semua GH: Penerimaan Rp15.170.000, Pengeluaran Rp850.000.
- Keuangan Musim 1: TC Rp9.000.000 (2 GH, Rp4.500.000 per GH), penjualan Rp6.350.000, 210 kg, 2 transaksi. GH1 Rp6.000.000 (200 kg), GH2 Rp350.000 (10 kg).

### Bukti data asli tidak berubah

- `real-before.txt` (SHA-256 `b0d076f2…`) memuat **semua** baris 32 tabel domain sebelum QA: greenhouses, farm_seasons, seasons, planting_groups, varieties, materials, units, grades, users, assignments, harvests, harvest_items, sales, sale_lines, sale_items, season_cost_sheets/lines, expenses, cost_allocations, assets, depreciation_allocations, customers, consumer_prices, activities, activity_materials, schedules, investment, report_snapshots, farm_season_archives.
- Setiap baris itu dicari utuh di `real-after.txt`. Hasilnya **0 dari 299 baris berubah atau hilang** (`real-diff.txt`).
- Layar Musim 1 sesudah QA sama persis dengan layar awal (H-07).
- Harga perorangan lama (Inthanon Layak Rp35.000, Cacat Rp15.000, Golden Aroma Rp32.000/Rp14.000) dan 4 pembeli lama tidak berubah.

### Selisih jumlah baris (`counts-diff.txt`)

| Tabel | Awal → akhir | Penjelasan |
|---|---|---|
| greenhouses | 4 → 6 | UJI ALUR A, B |
| farm_seasons / seasons | 3 → 4 / 4 → 6 | Musim Uji + 2 keanggotaan |
| planting_groups / varieties | 7 → 10 / 8 → 11 | 3 kelompok, 3 varietas per GH uji |
| materials / units / grades | 46 → 68 / 7 → 10 / 6 → 10 | 10 bahan semprot per GH uji dibuat otomatis saat GH dibuat; AB Mix, MKP dan satuan gram/mL/L untuk A dari form kegiatan; Layak/Cacat per GH uji |
| greenhouse_assignments | 5 → 7 | Wizard menugaskan Pengelola 1 ke tiap GH uji (lihat P3-8) |
| activities / activity_materials | 34 → 43 / 18 → 22 | E1 6 bagian, E2 3 bagian |
| harvests / harvest_items | 6 → 9 / 12 → 18 | F |
| sales / sale_lines / sale_items | 8 → 11 / 15 → 22 / 16 → 23 | G1–G3 |
| customers | 4 → 6 | UJI Mitra Sentosa, UJI Toko Buah |
| season_cost_sheets / lines | 3 → 4 / 22 → 29 | lembar musim uji |
| expenses | 9 → 18 | 6 belanja (2 batal) + 3 pembayaran aset |
| cost_allocations | 3 → 9 | 6 alokasi otomatis (2 batal) |
| assets / depreciation_allocations | 2 → 5 / 2 → 5 | D1, D2 per GH; penyusutan saat tutup |
| farm_season_archives | 0 → 1 | Salinan ke-1 |
| audit_logs, change_feed, entity_identities, sync_operations, activity/harvest_reference_snapshots | bertambah | tabel bersama, mengikuti setiap operasi |
| personal_access_tokens | 21 → 22 | login pemilik |

## 3. Hasil per langkah

| Langkah | Hasil | Lama simpan | Bukti | Catatan |
|---|---|---|---|---|
| A1 Tambah GH UJI ALUR A, Nanti saja | ✅ | 4,0 s + 3,8 s | A1-01…05 | GH tersimpan di langkah 1; tanpa musim |
| A2 Tambah GH UJI ALUR B | ✅ | 4,0 s | A2-01…02 | |
| A3 Buat musim tanpa GH | ✅ | - | A3-05, A3-07 | "Pilih sedikitnya satu greenhouse." + bar galat; Buang isian berhasil |
| A4 Buat musim, UJI ALUR A saja | ✅ | 4,8 s | A4-01…02 | GH1/GH2/GH3/GH 1 Musim 4 tampil tapi tidak bisa dipilih, dengan alasan. Beranda: 4 musim berjalan |
| A5 Tambah UJI ALUR B ke musim | ✅ | 4,7 s | A5-01…03 | |
| A6 Mulai semai A (Inthanon 200, Golden Aroma 200) | ✅ | 6–11 s | A6-01…06 | Kartu musim "Semai 3 Sep · HSS 99" (benar untuk 10 Des) |
| A7 Mulai semai B (Inthanon 300) | ✅ | 3,8 s | A7-01…02 | |
| B Lembar biaya standar | ⚠️ | 3,8 s | B-01…10 | Angka akhir benar. Lembar terisi otomatis dari Musim 1 (P1-2); Kembali membuang isian (P1-1) |
| C1–C4 Belanja | ✅ | 4,3–4,7 s | C1-…, C2-…, C3-…, C4-… | Semua GH hanya A dan B; Biaya penyusutan tidak ditawarkan; Ringkasan menampilkan pembagian per GH |
| C5 Batalkan semua GH | ✅ | 4,5 s | C5-04…07 | Satu operasi `7d50714c` membatalkan 2 pembayaran + 2 alokasi |
| Cek "tercatat" | ✅ | - | C-10 | Hanya tampil di layar Ubah (P2-10) |
| D1 Beli aset A | ✅ | 4,6 s | D1-01…04 | "Penyusutan kira-kira Rp55.000 per musim"; tanpa kategori |
| D2 Beli aset | ⚠️ | 4,2 s / 4,4 s | D2-01…02 | Semua GH = 6 GH termasuk data asli, jadi hanya dilihat lalu dibuang; dicatat per GH A dan B (penyimpangan disetujui) |
| E1 Kegiatan A | ✅ | 8,6 s | E1-01…14 | 6 bagian, satu batch, semprot dua varietas diterima, tanpa ganda |
| E2 Kegiatan B, PPM kosong | ✅ | 7,1 s | E2-01…03 | PPM sebelum inject NULL di SQL |
| Riwayat, halaman GH, Tren | ⚠️ | - | E-01…06 | Riwayat dan halaman GH benar (EC 2,8 / PPM 1960 = sesudah inject). Tren tidak bisa menampilkan data uji karena 25 Nov di luar jendela 14 hari |
| F Panen A dan B | ✅ | 7,2 s / 4,6 s | F-01…08 | 358 kg; Ringkasan panen dan Rekap panen benar |
| G1 Mitra | ✅ | 7,4 s | G1-01…12 | Pembeli baru dari form; Ringkasan memuat per GH dan stok sesudah simpan |
| G2 Retail | ✅ | 7,3 s | G2-01…05 | |
| G3 Perorangan tanpa nama | ✅ | 7,6 s | G3-01…05 | Harga terisi otomatis "diisi dari Kelola. Masih bisa diubah." |
| G4 Melebihi stok | ✅ | - | G4-02…04 | Ditolak di form: "Sisa UJI ALUR A hanya 10 kg, kurangi bobotnya." Penjualan tetap 11 |
| G5 Petunjuk harga | ✅ | - | G5-01 | "Terakhir ke UJI Toko Buah: Rp27.000/kg untuk 20 kg, 4 Des." |
| H Keuangan musim berjalan | ✅ | - | H-01…07 | Tanpa laba/R/C/B/C/BEP/TR; Excel = layar = SQL; Musim 1 tetap |
| I1 Tutup musim | ✅ | 3,5 s | I1-01…04 | Close-check terbaca (P2-3); salinan beku + penyusutan Rp280.000 |
| I2 Tercatat penyusutan | ✅ | - | I2-02 | Rp140.000 per GH, TC tetap |
| I3 Laporan musim | ✅ | - | I3-01…03 | Salinan ke-1. Per GH uang keluar hanya di PDF (sesuai spec) |
| I4 Unduh PDF + Excel | ✅ | - | I4-01…04, I4-pdf-hal1/2 | Angka PDF = layar = SQL, tanpa kata terlarang |
| I5 Buka kembali | ❌ | - | I5-01…06 | Tidak bisa dari aplikasi (P0-1) |
| I6 Tutup lagi | ❌ | - | - | Tidak bisa, bergantung I5 |
| J Kelayakan kebun | ✅ | - | J-01…08 | NPV/IRR cocok; PP/DPP dibulatkan ke 1 desimal (P2-7) |
| K Penutup | ✅ | - | K-01 | Tanpa antrean belum terkirim; Kas Desember Penerimaan Rp22.885.000 |

## 4. Tabel angka

| Angka | Harapan | Layar | SQL | Berkas | Cocok |
|---|---|---|---|---|---|
| TC per GH musim uji | 5.790.000 | 5.790.000 | 5.790.000 | Excel H, Excel arsip, PDF | ✅ |
| TC kebun (2 GH) | 11.580.000 | 11.580.000 | 11.580.000 | Excel H, PDF | ✅ |
| FC / VC per GH | 4.200.000 / 1.590.000 | sama | sama | sama | ✅ |
| Tercatat AB Mix / Benih / Belanja lain | 225.000 / 320.000 / 37.500 | sama | alokasi aktif 450.000 / 640.000 / 75.000 ÷ 2 | - | ✅ |
| Tenaga kerja tercatat (C4 batal) | tidak tampil | tidak tampil | 2 alokasi `cancelled` | - | ✅ |
| Uang keluar aktif total / A / B | 1.165.000 / 865.000 / 300.000 | total 1.165.000 (per GH tidak di layar) | sama | PDF 1.165.000 / 865.000 / 300.000 | ✅ |
| Panen total / Layak / Cacat | 358 / 330 / 28 | sama | sama | PDF, Excel arsip | ✅ |
| Panen A / B | 196 / 162 | sama | sama | PDF | ✅ |
| Rekap panen semua GH | 978,7 asli + 358 | 1.336,7 kg | 1.336,7 | - | ✅ |
| G1 Mitra | 5.450.000 / 190 kg | sama | sama | Excel | ✅ |
| G2 Retail | 1.940.000 / 70 kg | sama | sama | Excel | ✅ |
| G3 Perorangan | 10×15.000 + 5×35.000 = 325.000 | 325.000 | 325.000 | Excel | ✅ |
| Penjualan musim | 7.715.000 / 275 kg / 3 trx | sama | sama | Excel H, Excel arsip, PDF | ✅ |
| Penjualan per GH A / B | 3.915.000 (145 kg) / 3.800.000 (130 kg) | sama | sama | sama | ✅ |
| Sisa stok A Int L/C, A GA L/C, B Int L/C | 35/0, 10/6, 20/12 | sama (form penjualan) | `weight_kg − sold_weight_kg` sama | - | ✅ |
| FIFO `sale_items` | ke panen 1 Des | "Diambil dari panen 1 Des" | `harvest_item_id` panen 1 Des | - | ✅ |
| Penyusutan D1 A / D2 A / D2 B | 55.000 / 112.500 / 112.500 | total 280.000 | sama, `origin=auto` | PDF 167.500 / 112.500 | ✅ |
| Tercatat Biaya penyusutan | 140.000 | 140.000 | 280.000 ÷ 2 | - | ✅ |
| Aset dibeli total / A / B | 5.250.000 / 3.250.000 / 2.000.000 | total 5.250.000 | sama | PDF | ✅ |
| Kas Desember Penerimaan | 15.170.000 + 7.715.000 | 22.885.000 | - | - | ✅ |
| Kelayakan modal awal | 6.500.000 | 6.500.000 | 6.500.000 | - | ✅ |
| NPV (6%, 3 th, 10 jt) | 20.230.119,49 | 20.230.119,49 | - | - | ✅ |
| IRR | 143,14% | 143,14% | - | - | ✅ |
| PP / DPP | 0,65 / 0,689 tahun | 0,7 / 0,7 tahun | - | - | ⚠️ pembulatan (P2-7) |
| Musim 1 TC / penjualan | 9.000.000 / 6.350.000 | sama dengan awal | baris identik | - | ✅ |

## 5. Temuan

### P0 penghenti

**P0-1. Musim yang sudah ditutup tidak bisa dibuka kembali dari aplikasi**
- Layar/langkah: I5. Halaman musim, Beranda, Laporan musim, Kelola.
- Reproduksi: tutup musim uji, keluar dari halaman musim, lalu cari jalan kembali ke halaman musim itu.
- Harapan: Halaman musim → Buka kembali (README "Cara kerjanya" langkah 5, master prompt I5–I6).
- Kenyataan:
  - Beranda hanya menampilkan musim berjalan (`FarmSeasonHome.kt:115`).
  - `FarmSeasonPage` hanya dibuka dari kartu musim berjalan (`FinanceRoot.kt:1253`) atau `openSeasonsForSpend` yang juga hanya untuk musim berjalan (`FinanceRoot.kt:917-922`).
  - Daftar dan halaman Laporan musim tidak punya tautan ke halaman musim.
  - Satu-satunya tombol "Buka kembali musim ini" ada di Kelola → GH → Musim dan kelompok tanam → Ditutup. Itu jalur lama per GH, dan server menolaknya untuk musim dengan lebih dari 1 anggota (`MasterService.php:136-137`, `use_farm_season`: "Tutup atau buka musim ini dari halaman musim kebun."). Tombol ini tidak dicoba, hanya dibuka lalu Batal.
  - Tombol Buka kembali hanya terlihat sesaat sesudah menutup, selama halaman belum ditinggalkan (I1-04).
- Akibat: koreksi musim yang sudah ditutup, penyusutan ulang, dan "Salinan ke-2" tidak bisa dibuat dari aplikasi. I5 dan I6 tidak diuji.
- Bukti: I1-04, I5-01, I5-03…06, `log.md`.

### P1 fungsi salah, ada jalan lain

**P1-1. Kembali dari form Biaya standar membuang isian tanpa bertanya**
- Langkah B. Keuangan → Rincian biaya per GH → Ubah, ubah 3 baris, lalu tekan Kembali (tanpa keyboard terbuka).
- Harapan: dialog "Buang isian ini?" seperti form pengelola lain (Buat musim, Belanja, Penjualan).
- Kenyataan: langsung kembali ke Keuangan. Saat Ubah dibuka lagi, isian kembali ke angka lama (SQL: lembar tetap versi 1).
- Bukti: B-06, B-07.

**P1-2. Lembar biaya musim baru tersalin dari Musim 1 tanpa pemberitahuan**
- Langkah B. Begitu Keuangan musim uji dibuka, server membuat lembar `dd0d4cd2…` (16.58.22) berisi angka Musim 1 (Rp4.500.000 per GH). Layar langsung menampilkan "TC Rp9.000.000" untuk musim yang belum pernah diisi.
- Penyebab (dugaan): `SeasonCostSheetService::ensureForFarmSeason` baris 60–62. Keanggotaan GH baru mendapat `seasons.sequence = 1`, lalu kode menyalin "lembar nomor 1" milik Musim 1. Aturan cadangan di baris 63–66 (musim sebelumnya menurut tanggal) tidak pernah dipakai untuk GH baru.
- Harapan: baris kosong ("Belum diisi"), atau tersalin dari musim sebelumnya dengan keterangan yang terlihat.
- Risiko: pengelola mengira biaya musim sudah diatur, padahal itu angka musim lain.
- Bukti: B-01, B-02, SQL `season_cost_sheets.created_at`.

### P2 tampilan atau kalimat membingungkan

1. **Daftar Biaya nyata tidak menyebut "Untuk apa"** untuk belanja baru. Baris hanya berisi "Pengeluaran · UJI ALUR A · Pengelola 1"; belanja lama menampilkan catatannya. (C5-03)
2. **Halaman GH sesudah musim ditutup menulis "Riwayat panen: Belum ada panen"**, padahal UJI ALUR A memanen 196 kg di musim itu. (I5-02)
3. **Close-check dan Ringkasan panen hanya menghitung Layak sebagai buah belum terjual** ("A 45 kg, B 20 kg", "stok belum terjual 330 kg"). Sisa Cacat 18 kg tidak disebut, padahal Cacat juga dijual (G3). (I1-02, F-07)
4. **GH dua varietas tampil seperti satu varietas** di halaman GH ("Tanam saat ini: Inthanon", subjudul "Inthanon") dan di strip form panen ("Inthanon · HST 72"). (A6-06, F-01)
5. **"Terakhir: HST 72 · diisi 25 Nov" mengikuti angka yang sedang diketik**, bukan catatan terakhir. Kata "Terakhir" menyesatkan. (E1)
6. **Nama varietas di kartu penjualan terpotong "Inth…"** pada ukuran huruf normal. (G1-05)
7. **PP dan DPP sama-sama "0,7 tahun"** walau nilainya 0,65 dan 0,689. Pembulatan 1 desimal menyamarkan bedanya. Nilai mentah dari server tidak diperiksa. (J-03)
8. **Tanggal semprot bawaan = hari ini**, bukan tanggal kegiatan yang sudah diisi di atasnya. Mudah tersimpan dengan tanggal berbeda. (E1-08)
9. **Daftar Laporan musim yang dibuka dari Keuangan memakai panah "Kembali ke Beranda".** (I3-01)
10. **Teks "tercatat rata-rata per GH" hanya ada di layar Ubah** Biaya standar, tidak di ringkasan Keuangan. Pengelola harus menekan Ubah untuk sekadar melihat pembanding. (C-10)

### P3 saran kecil

1. Nama berkas unduhan salinan memakai `-v3` (versi musim, `closed_version`), padahal layar dan PDF menulis "Salinan ke-1". (I4-01)
2. Detail pembayaran yang dibatalkan menampilkan "Isian lama yang disimpan 1" untuk revisi lama. Label kurang jelas. (C5-09)
3. Daftar GH di Buat musim dan Tambah greenhouse tidak urut nama (UJI ALUR B di atas, UJI ALUR A paling bawah). (A3-04)
4. Layar akhir wizard "Nanti saja" menulis "Mulai semai dari halaman greenhouse sebelum mencatat", padahal GH itu belum ikut musim, jadi Mulai semai belum bisa. (A1-05)
5. `sales.paid_at` disimpan dalam jam WIB (10:00), sedangkan belanja, panen dan kegiatan disimpan UTC. Audit dan API tetap benar (`03:00Z`) dan penjualan lama juga begitu, tetapi rawan salah bila SQL dibandingkan langsung.
6. Kartu Uang keluar nyata di layar salinan tidak memuat per GH. Ini sesuai spec Fase 3 (per GH hanya di PDF), tetapi master prompt mengharapkannya di layar.
7. Lembar biaya musim yang sudah ditutup tetap menampilkan isian, "Tambah baris biaya" dan Simpan, walau ada pesan "sudah ditutup. Buka kembali musim itu dulu". (I2-02)
8. Wizard menugaskan Pengelola 1 ke setiap GH baru (`greenhouse_assignments` +2), sedangkan CLAUDE.md menyebut hanya akun pekerja yang bisa ditugaskan.
9. Tanggal mulai hitung di Kelayakan kebun hanya bisa lewat kalender; isian tidak menerima ketikan. (J-04)

## 6. Kesesuaian dengan alur dan fungsi

| Fitur | Penilaian | Alasan |
|---|---|---|
| Tambah GH (wizard, Nanti saja) | sesuai | GH tersimpan tanpa musim, dua langkah |
| Buat musim | sesuai | Validasi minimal satu GH, GH yang sudah ikut musim berjalan tidak bisa dipilih |
| Tambah GH ke musim | sesuai | Halaman musim → Tambah greenhouse |
| Mulai semai | sesuai | 1–2 varietas, HSS kartu benar; tampilan dua varietas kurang (P2-4) |
| Catat kegiatan | sesuai | Satu isian banyak bagian, PPM opsional, semprot dua varietas tanpa ganda |
| Pengukuran / tren | sebagian | Halaman GH dan Riwayat benar; tren tidak teruji karena tanggal data di luar 14 hari |
| Panen | sesuai | Layak/Cacat, buah opsional |
| Ringkasan / Rekap panen | sesuai | Angka benar; Cacat tidak dihitung sebagai stok belum terjual (P2-3) |
| Penjualan tiga tipe, lintas GH | sesuai | Mitra grade, Retail petunjuk harga, Perorangan harga dari Kelola |
| FIFO / stok | sesuai | `sale_items` ke panen 1 Des, sisa sesuai, melebihi stok ditolak |
| Biaya standar | sebagian | Angka benar; tersalin dari Musim 1 (P1-2) dan Kembali membuang isian (P1-1) |
| Belanja/biaya | sesuai | Satu GH, Semua GH, Lainnya, batal semua GH dalam satu operasi |
| Beli aset | sebagian | Satu GH benar; Semua GH berarti semua GH aktif kebun, tidak bisa dibatasi ke musim |
| Keuangan musim | sesuai | TC, penjualan per GH dan tipe, grafik, daftar; tanpa rasio |
| Excel | sesuai | Excel musim dan Excel arsip = layar = SQL |
| Tutup musim | sesuai | Close-check, salinan beku, periode berjalan diakhiri |
| Buka kembali / tutup lagi | tidak | Tidak bisa dicapai dari aplikasi (P0-1) |
| Penyusutan otomatis | sesuai | Anggaran tahun ÷ 4, total Rp280.000; penutupan ulang tidak teruji |
| Laporan musim + PDF | sesuai | Salinan ke-1, PDF tanpa rasio, per GH di PDF |
| Kelayakan kebun | sesuai | Modal awal, NPV, IRR benar; bunga kosong tanpa kesimpulan |
| Riwayat | sesuai | Chip musim, Kegiatan, Pengukuran |

## 7. Penyimpangan dari rencana data

| Rencana | Yang dilakukan | Alasan |
|---|---|---|
| Laporan `QA_ALUR_PENUH_20261209.md`, catatan musim "QA alur penuh 9 Des" | `..._20261210.md`, catatan "QA alur penuh 10 Des" | Dikerjakan 10 Desember |
| GH3/Musim 2 sudah dibersihkan | Masih ada, ditambah GH 1 Musim 4 / musim 4 th 2026; semuanya diperlakukan sebagai data asli | Kondisi database nyata; disetujui pemilik |
| D2 Semua GH | Dua aset per GH (A dan B, masing-masing Rp2.000.000, sisa Rp200.000). Semua GH hanya dibuka sampai Ringkasan lalu dibuang | Semua GH di Beli aset = 6 GH aktif termasuk GH1/GH2/GH3; disetujui pemilik |
| G3 = 10×Pc + 5×Pl | Pc Rp15.000, Pl Rp35.000 → Rp325.000; total Rp7.715.000 | Harga perorangan yang sudah ada |
| G4 dan G5 dua form | Satu form Retail untuk UJI Toko Buah: petunjuk harga (G5) dilihat, lalu 15 kg dicoba (G4), lalu dibuang | Hemat langkah, isi uji sama |
| Kelayakan "harapan dari SQL" | Tanggal dasar bawaan tetap 1 Sep 2026 (Musim 2 dan musim uji sama-sama mulai 1 Sep) | Data |
| I5, I6 | Tidak dijalankan | P0-1 |
| Backup tanpa opsi | `-RetentionDays 3650` | Bawaan skrip menghapus backup lebih dari 14 hari di folder tujuan, termasuk `inofarm_finance_local-20261121-125544.sql` |

## 8. Data uji yang ditinggalkan

Semua sengaja dibiarkan. Musim uji berakhir **selesai (ditutup)**.

| Jenis | Id |
|---|---|
| farm_season "Musim Uji Alur Des 2026" | `705c87b2-af20-4047-8c8b-3b77bb4eff01` |
| greenhouses UJI ALUR A / B | `df0d1940-6588-43d1-9761-a0cceaded255` / `4458a1f1-a3c4-4535-bbea-0430d037aff7` |
| seasons (keanggotaan) A / B | `4efc00b3-ad95-43ba-85c2-9f8995f237c4` / `58b611fe-ce6b-452d-b1d6-5ecb4fb37fc1` |
| planting_groups | A Inthanon `bbba3ea4-8bd8-4f6a-82a9-3c3d80f013cd`, A Golden Aroma `4c4159b7-baf6-46b3-a5ed-b4d907c1c787`, B Inthanon `b8ec6a49-130e-4f15-9aa5-c371a2758fa7` |
| varieties | A `ab5d71cb…` Inthanon, `8dd89fcd…` Golden Aroma; B `a4836ee4…` Inthanon |
| season_cost_sheet | `dd0d4cd2-30fc-4c14-895b-308ba5cf6d56` (7 baris) |
| expenses belanja | `0efcc092-dd3c-4ebd-8409-82b9e18e4ca1`, `25e66acb-f3d8-4dde-b8bc-80a8bd19600c` (C1), `5f89d220-3c9b-443e-a0c7-da55e6ab85a9` (C2), `04d0f977-9797-4870-8d77-9f752ccdc1ea` (C3), `66fe851a-e3ca-4733-b706-a4dffd48d090`, `0b77893b-0b5c-410b-8db1-841b0e1332dc` (C4, batal) |
| cost_allocations | `3e6a6c6a-38f4-4809-9fbe-936de8fb8e56`, `a954cb12-2f48-4171-8957-6a0839fb839f`, `19092bb0-69ce-4c0b-87b9-3b0313b1121b`, `4893d563-8ff1-40f5-8f60-b7268a8f7032`, `79b9c793-3777-4342-a1d8-d1c8352f3aa6` (batal), `a5e1ba07-6db7-4cb9-b99d-65eec18b46ff` (batal) |
| assets (+ pembayaran) | `c72e15df-ec92-49d4-902b-fca208795c71` (`2a3e4813…`), `6439a973-4fe4-4288-8a10-94eeaa9c0855` (`a37a9238…`), `50a21735-600c-4188-b175-5a18373aad18` (`d8a878cf…`) |
| depreciation_allocations | `c49aee4f-8672-411a-b478-f8f7baa90e78`, `9dde02c6-66e0-4c08-8771-4659fc4a9233`, `41b3a14e-55f7-4bae-9bb7-b22911d012ec` |
| activities E1 (batch `aff0c113…`) | `0f864c4a-aecd-4019-89c0-06b908d9a9d4`, `aaf55a76-9a43-4656-8cad-e76476eef742`, `60fb7cd8-2701-463e-8eeb-72a215515183`, `1dae4a82-bcec-4441-aa09-269f98ee90aa`, `c015d20b-2c00-4e65-b137-5bd7199c37c3`, `344a4f10-0082-4310-9161-f1234a747f6f` |
| activities E2 (batch `e9703a83…`) | `b9ba89aa-e014-4058-aebd-08106ea250e4`, `33e55aad-bc1b-4328-a190-6f1a4c331333`, `06d9d04a-3f7f-4e94-9272-81bf485cb043` |
| harvests | `5e69ad3c-a1cd-4718-a25b-11d23c43ee58` (A Inthanon), `e6b50485-3a33-456a-b66d-c9ae9eebbab2` (A Golden Aroma), `0c3428e5-bd96-449f-a41d-563b2c9fd2d6` (B) |
| sales | `1e6ac954-fe06-424f-b8b2-809b2bc2ef11` (G1), `f495b91a-f344-4779-9664-b3123af6b65f` (G2), `9094a044-d77f-4269-8cb4-d70bf0da6a4c` (G3) |
| customers | `3d24a4a8-a84d-43fb-800b-d746ff8993d4` UJI Mitra Sentosa, `9a67f3b2-02fc-4d68-874a-eb4b46eaa7fd` UJI Toko Buah |
| farm_season_archives | `e24272f6-1f2d-4c77-b609-664ad487c5d5` (hash `cac7b094…`) |
| Tambahan otomatis | 20 bahan semprot + AB Mix + MKP, grade Layak/Cacat dan satuan gram/mL/L untuk GH uji, 2 `greenhouse_assignments` (`2ad33669…`, `6610590c…`) |
| Berkas di emulator (`/sdcard/Download`) | `inofarm-keuangan-musim-uji-alur-des-2026-20261210.xlsx`, `inofarm-laporan-musim-uji-alur-des-2026-v3.pdf`, `inofarm-arsip-musim-uji-alur-des-2026-v3.xlsx` |

## 9. Yang tidak diuji

- I5 Buka kembali dan I6 Tutup lagi (P0-1), sehingga pembatalan dan penghitungan ulang penyusutan serta "Salinan ke-2" tidak terbukti di layar.
- Grafik Tren pengukuran dengan data uji (tanggal kegiatan di luar 14 hari).
- Penolakan server untuk penjualan melebihi stok (form sudah menahannya).
- Ketukan batang grafik penjualan selain minggu yang otomatis terpilih.
- Alur pekerja, Cek catatan, Kelola master/akun, Cadangan data.
- Ponsel fisik, TalkBack, mode gelap, font 2,0, 360 dp.
- Koreksi (bukan batal) belanja, aset dan penjualan.

## 10. Dokumentasi yang tidak sesuai dengan aplikasi

- `README.md` "Cara kerjanya" langkah 5 dan bagian Keuangan: "Bila dibuka kembali lalu ditutup lagi, terbentuk salinan baru". Ini tidak bisa dilakukan setelah halaman musim ditinggalkan (P0-1).
- `CLAUDE.md` bagian "Struktur source dan navigasi":
  - menyebut wizard "tiga langkah", padahal sekarang dua;
  - Catat berisi "kegiatan, pengukuran, panen, biaya, penjualan", padahal sekarang Kegiatan, Panen, Uang keluar, Penjualan;
  - halaman GH punya bagian "Pengaturan", padahal tab-nya Ringkasan, Kegiatan, Panen, Keuangan;
  - masih tertulis "belum diverifikasi di emulator".
- `CLAUDE.md` paragraf "Hapus data pengelola" dan master prompt: "tersisa GH1 dan GH2", "GH3/Musim 2 sudah dibersihkan". Database 10 Desember masih memuat GH3, Musim 2, GH 1 Musim 4 dan musim 4 th 2026.
- Master prompt bagian 3 langkah 4: perintah backup tanpa `-RetentionDays` menghapus backup lama lebih dari 14 hari di `D:/inofarm-backup`.
- `docs/context/PRD.md` dan README "Cara kerjanya" sudah diperbarui untuk musim kebun lewat commit `1255c8d`. Peringatan di master prompt tentang keduanya sudah tidak berlaku.
