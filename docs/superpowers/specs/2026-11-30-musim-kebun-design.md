# Musim kebun: musim dibuat dulu, greenhouse dimasukkan ke musim

Tanggal: 30 November 2026. Mockup: salinan lokal [docs/design/musim-kebun-mockup/](../../design/musim-kebun-mockup/README.md) (20 layar, angka contoh; buka `index.html`). Kanvas aslinya privat di akun pemilik: [Inofarm alur musim kebun](https://claude.ai/artifact/J9hwveuhPaxc6DYnXJDbzD). Bagian layar tanpa keterangan "Berubah"/"Baru" harus tetap sama dengan aplikasi sekarang.

## Maksud

Pengelola ingin ringkasan panen, ringkasan keuangan dan grafik bisa **dikelompokkan per musim**. Sekarang musim adalah milik satu greenhouse (`GH1 Musim 3`). Musim tingkat kebun hanya muncul secara tidak langsung, lewat nomor musim (`seasons.sequence`) di Keuangan dan biaya standar.

Desain ini menjadikan musim sebagai **wadah tingkat kebun** yang dibuat lebih dulu. Pengelola membuat musim (nama bebas dan tanggal mulai), lalu memasukkan greenhouse yang ikut. Semua catatan lalu menempel ke musim itu lewat greenhouse-nya. Saat musim ditutup, riwayatnya disimpan.

Polanya sama dengan aplikasi manajemen pertanian lain (Figured: lahan, lalu musim tanam, lalu area musim, lalu catatan panen dan biaya di dalam musim; Farmbrite: tanggal mulai musim tingkat kebun, penanaman dikaitkan ke lokasi). Bedanya di sini, setiap greenhouse boleh mulai semai pada tanggal yang berbeda.

## Tujuan

1. Pengelola membuat **musim kebun** dengan nama bebas, tanggal mulai dan catatan opsional, lalu memilih greenhouse yang ikut: satu atau semua.
2. **Boleh ada lebih dari satu musim berjalan bersamaan.** Satu greenhouse hanya bisa ikut **satu** musim yang berjalan.
3. Greenhouse bisa ditambahkan ke musim yang sedang berjalan. Greenhouse bisa dikeluarkan dari musim selama belum ada catatan di dalamnya.
4. Tanggal semai tetap per greenhouse, lewat **Mulai semai** di dalam musim. HSS/HST dihitung dari tanggal itu seperti sekarang.
5. Form catat pengelola (panen dan penjualan, juga kegiatan dan pengukuran agar konsisten) dimulai dengan **pilih musim** (bawaan: musim berjalan), lalu **pilih greenhouse** di musim itu.
6. **Penjualan per musim, setiap baris menyebut greenhouse asal (A+).** Satu transaksi disimpan sebagai **satu catatan lintas GH**. Stok dipotong dari panen GH di baris itu (FIFO).
7. **Keuangan per musim kebun**: biaya standar FC/VC per musim (berlaku utuh untuk setiap GH yang ikut), TC musim = TC per GH × jumlah GH, penjualan musim, grafik penjualan per minggu, penjualan per GH, dan unduhan Excel.
8. **Ringkasan panen per musim**: total Layak/Cacat, rincian per GH dan per varietas.
9. **Riwayat** pengelola bisa disaring per musim (kegiatan, pengukuran, panen).
10. **Tutup musim kapan saja dengan konfirmasi.** Dialog menyebut GH yang panennya belum selesai dan stok yang belum terjual. Saat ditutup, server menyimpan **salinan beku** ringkasan musim, dan halaman musim tertutup tetap bisa dibuka (baca saja) beserta Riwayat dan unduhan Excel-nya.
11. Musim tertutup bisa **dibuka kembali** untuk koreksi. Salinan beku yang lama tidak berubah. Penutupan berikutnya membuat salinan baru.
12. **Data lama digabung otomatis per nomor**: semua musim GH bernomor n menjadi satu musim kebun "Musim n" dengan tanggal mulai paling awal. Lembar biaya standar Musim n ikut pindah.

## Bukan tujuan

- Mengubah alur pekerja. Pekerja tetap memilih greenhouse, dan musimnya terisi otomatis dari musim berjalan GH itu.
- Menampilkan kembali laba, R/C, B/C atau BEP (dihapus 25 November 2026).
- Mengubah laporan musim terbit lama (`report_snapshots` jenis `season_report`) dan laporan investasi.
- Alokasi biaya nyata lintas musim kebun. Biaya nyata tetap per musim GH seperti sekarang. Hanya labelnya yang menyebut nama musim kebun.

## Anti-tujuan (gagal walaupun "jalan")

- Satu greenhouse tercatat di dua musim berjalan sekaligus, sehingga catatan pekerja masuk ke musim yang salah.
- Penjualan satu transaksi tersimpan sebagian: baris GH1 masuk, tetapi baris GH2 ditolak.
- Angka Keuangan atau grafik untuk data lama berubah sesudah migration. Total per Musim n sebelum dan sesudah harus sama.
- Salinan beku berubah karena koreksi sesudah musim dibuka lagi.
- Pekerja tidak bisa mencatat karena greenhouse-nya ikut musim yang baru dibuat tetapi belum dimulai semai, tanpa pesan yang menjelaskan.

## Batasan

- Migration **hanya menambah** (aturan proyek). Pengecualian yang sudah punya preseden (migration 22): kolom lama boleh dibuat nullable bila perlu.
- Tes hanya di MySQL `inofarm_test`. Penerapan ke `inofarm_finance_local` hanya dengan backup dan izin pengguna.
- `change_feed` sekarang hanya mengirim baris yang `greenhouse_id`-nya ada di cakupan pengguna (`ChangeFeedController`). Baris tingkat kebun (`greenhouse_id` null) belum pernah sampai ke HP. Android menyimpan cache dengan `greenhouse_id NOT NULL`.
- Kontrak OpenAPI dan checker parity ikut diperbarui untuk setiap route baru.
- Proyek `hapus-data-pengelola` (desain dan rencana sudah ada, belum dikerjakan) menyentuh berkas yang sama: Kelola, Keuangan per musim, tombstone feed. **Proyek ini dimulai sesudah `hapus-data-pengelola` di-merge ke main** (usulan, lihat "Diserahkan ke builder").

## Pendekatan yang dipertimbangkan

**Model data**

| | Pendekatan | Keuntungan | Kerugian |
|---|---|---|---|
| **A (dipilih)** | **Tabel baru `farm_seasons`; setiap baris `seasons` menjadi keanggotaan "GH ini ikut musim itu" lewat `seasons.farm_season_id`** | Kelompok tanam, kegiatan, panen, alokasi biaya, aset tetap menempel ke `seasons`, sehingga aturan server yang ada tetap berlaku. Migration hanya menambah. | Ada dua lapis musim di skema (kebun dan keanggotaan GH) yang perlu dijelaskan di kode |
| B | `seasons` diubah menjadi tingkat kebun dengan tabel penghubung GH | Satu konsep musim | Setiap service yang memakai `seasons.greenhouse_id` berubah. Melanggar aturan migration additive. |

**Penyimpanan penjualan A+**

| | Pendekatan | Keuntungan | Kerugian |
|---|---|---|---|
| **S1 (dipilih pengguna)** | **Satu penjualan milik musim kebun; setiap baris membawa kelompok tanam (dan dengan itu GH)** | Satu transaksi satu catatan; simpan, koreksi dan batal atomik | Alokasi stok, laporan dan sinkronisasi perlu mendukung catatan tanpa satu GH |
| S2 | Satu penjualan per GH dengan nomor transaksi bersama | Logika stok tetap | Koreksi menyentuh beberapa catatan; perlu endpoint batch agar tidak tersimpan sebagian |

**Riwayat saat ditutup**: pengguna memilih **arsip baca-saja ditambah salinan beku** daripada arsip yang selalu membaca data asli.

## Keputusan pengguna (29–30 November 2026)

1. Musim dibuat dulu oleh pengelola, lalu GH dimasukkan. Boleh 1 GH atau semuanya.
2. Boleh dua musim berjalan bersamaan.
3. Nama musim diketik bebas.
4. Penjualan A+: baris per GH, disimpan sebagai satu catatan lintas GH.
5. Tutup musim kapan saja dengan konfirmasi.
6. Saat ditutup: arsip baca-saja + salinan beku.
7. Data lama digabung otomatis per nomor menjadi "Musim n".
8. Layar mengikuti mockup (awalnya 9 layar, direvisi 30 November menjadi 20 layar yang bagian tak tersentuhnya disamakan dengan aplikasi sekarang). Bagian layar yang tidak disentuh rencana tidak boleh ikut berubah.

## Desain

### Data

**`farm_seasons`** (baru): `id` uuid, `name` varchar(150), `start_date` date, `notes` text null, `status` `open|closed`, `closed_at` timestamp null, `closed_by` bigint null, `version`, timestamps. Nama unik tanpa membedakan huruf besar kecil (kolom `name_key` lowercase + unique). Urutan musim di mana pun: `start_date`, lalu `name`.

**`seasons`** (ada): tambah `farm_season_id` uuid null FK. Satu baris = satu GH di satu musim kebun. `seasons.name` diisi nama musim kebun saat dibuat. `seasons.status` mengikuti musim kebun (tutup/buka musim kebun mengubah semua keanggotaannya). `sequence` tetap ada untuk data lama, tidak dipakai untuk pengelompokan baru.

**Aturan satu musim berjalan per GH**: membuat keanggotaan ditolak (422, kode `greenhouse_in_open_season`) bila GH sudah punya `seasons` yang `open`. Dicek di dalam transaksi dengan kunci baris `greenhouses`.

**`season_cost_sheets`**: tambah `farm_season_id` uuid null unique. Lembar baru dibuat per musim kebun (salinan lembar musim kebun sebelumnya menurut `start_date`, seperti perilaku per nomor sekarang). `sequence` dibiarkan untuk data lama.

**`sales`**: tambah `farm_season_id` uuid null FK. `greenhouse_id` dan `season_id` menjadi **nullable**. Penjualan baru (S1) mengisi `farm_season_id` dan membiarkan keduanya null. Penjualan lama mendapat `farm_season_id` dari backfill. GH setiap baris berasal dari `sale_lines.planting_group_id`, lalu `planting_groups.season_id`, lalu `seasons.greenhouse_id`. Tambah `sale_lines.greenhouse_id` (denormalisasi, diisi server) agar laporan per GH tidak perlu join tiga tabel.

**`farm_season_archives`** (baru): `id`, `farm_season_id`, `closed_version` (versi musim saat ditutup), `snapshot` json, `snapshot_hash` char(64), `closed_by`, `closed_at`. Satu baris per penutupan; tidak pernah diubah. Isi snapshot: musim (nama, tanggal mulai, tanggal tutup), daftar GH (tanggal semai per kelompok, varietas), panen per GH per varietas (Layak/Cacat kg dan buah), penjualan (per tipe pembeli, per GH, per minggu), biaya standar (baris FC/VC, TC per GH, TC musim), jumlah kegiatan per jenis per GH, stok belum terjual per GH, dan peringatan yang ditampilkan saat ditutup. Excel arsip dibuat dari snapshot ini, bukan dari data hidup.

**Migration**: fase 1 memakai migration 25 (`farm_seasons`, `seasons.farm_season_id`). Fase 2 memakai migration 26 (`season_cost_sheets.farm_season_id`, perubahan `sales`, `sale_lines.greenhouse_id`, `farm_season_archives`).

**Backfill (migration 25 untuk musim, migration 26 untuk biaya dan penjualan)**: kelompokkan `seasons` per `sequence`. Untuk setiap n buat `farm_seasons` "Musim n" (bila nama itu sudah dipakai, "Musim n (lama)"), `start_date` = minimum `start_date` anggota, `status` = `open` bila ada anggota yang open. Isi `seasons.farm_season_id`, `season_cost_sheets.farm_season_id` (sequence n), `sales.farm_season_id` (dari `sales.season_id`), `sale_lines.greenhouse_id`. Musim tanpa `sequence` mendapat musim kebun sendiri bernama `seasons.name`. Bila backfill menghasilkan satu GH dengan dua keanggotaan open, migration **berhenti dengan pesan** (data perlu ditinjau manusia), bukan memilih sendiri.

### API (semua pengelola saja kecuali disebut lain)

- `GET farm-seasons`: daftar musim kebun dengan anggota GH, status dan ringkasan pendek (kg dipanen, penjualan).
- `GET farm-seasons/{id}`: detail untuk Halaman musim.
- `POST farm-seasons`: envelope biasa, payload `name`, `start_date`, `notes`, `greenhouse_ids[]` (minimal 1). Membuat musim kebun dan satu `seasons` per GH dalam satu transaksi.
- `PATCH farm-seasons/{id}`: ubah nama, tanggal mulai, catatan (musim open saja).
- `POST farm-seasons/{id}/members`: tambah GH (`greenhouse_ids[]`).
- `POST farm-seasons/{id}/members/{greenhouseId}/remove`: keluarkan GH; ditolak (`member_has_records`) bila keanggotaannya sudah punya kelompok tanam, kegiatan, panen, penjualan atau alokasi.
- `GET farm-seasons/{id}/close-check`: peringatan sebelum tutup (GH yang panennya belum selesai, stok belum terjual per GH).
- `POST farm-seasons/{id}/close`: `notes` opsional. Menutup semua keanggotaan, menulis `farm_season_archives`. Aturan "sisa buah wajib catatan" (`assertSoldOut`, 17 November) **tidak** menolak penutupan kebun; sisa stok tercatat di snapshot dan di audit sebagai peringatan yang dikonfirmasi (lihat "Keputusan yang dibuat builder").
- `POST farm-seasons/{id}/reopen`: membuka musim dan semua keanggotaannya.
- `GET farm-seasons/{id}/archives` dan `GET farm-season-archives/{id}`: salinan beku; `GET farm-season-archives/{id}/xlsx`.
- `GET reports/season-overview?farm_season_id=` dan `GET reports/season-export?farm_season_id=|all`: menggantikan parameter `sequence` (parameter lama tetap diterima sampai Android pindah).
- `GET farm-seasons/{id}/harvest-summary`: untuk Ringkasan panen.
- `season-cost-sheets`: dikunci per `farm_season_id`.
- `POST seasons` lama tetap ada untuk kompatibilitas: tanpa `farm_season_id`, server membuat musim kebun baru bernama sama. Android baru tidak memakainya.
- `POST seasons/{id}/close|reopen` untuk baris yang punya `farm_season_id`: bila musim kebunnya hanya beranggotakan GH itu, diteruskan menjadi tutup/buka musim kebun (Android lama tetap jalan). Bila anggotanya lebih dari satu, ditolak (`use_farm_season`), agar status keanggotaan selalu sama dengan musim kebunnya.
- Penjualan: payload baru `farm_season_id` + `lines[]` (setiap baris punya `planting_group_id` dari GH mana pun di musim itu). Payload lama (`season_id`) tetap diterima.
- `seasons` publicRow menambah `farm_season_id` dan `farm_season_name`, sehingga HP bisa menyaring per musim tanpa entitas baru.

### Sinkronisasi

- `farm_season` **tidak** masuk `change_feed`. HP pengelola membacanya online (`GET farm-seasons`) dan menyimpannya di cache sendiri, seperti biaya standar. Keanggotaan (`seasons`) tetap masuk feed per GH, dengan `farm_season_id` dan `farm_season_name`, sehingga pekerja dan filter Riwayat tetap bekerja offline.
- Satu operasi musim kebun bisa mengubah beberapa baris `seasons` (dan `greenhouses` saat periode berjalan diakhiri). `MutationLedger` menerima daftar baris feed tambahan dari service, satu per GH yang tersentuh.
- Penjualan lintas GH (fase 2) dipublikasikan ke `change_feed` dengan `greenhouse_id` null dan `audience` `manager`. `ChangeFeedController` mengirim baris `greenhouse_id IS NULL AND audience = 'manager'` kepada pengelola.
- **Tutup musim kebun mengakhiri periode berjalan** GH anggotanya (`greenhouses.running_group_id` menjadi null). Aturan lama "akhiri periode berjalan dulu" hanya berlaku untuk tutup musim GH lewat route lama.
- Android menyimpan baris tingkat kebun di `cached_records` dengan `greenhouse_id` sentinel `__farm__` yang selalu terlihat untuk peran pengelola. Tidak ada perubahan schema SQLite selain itu (tetap 11, kecuali builder menemukan PK yang menghalangi).

### Android (pengelola)

- **Beranda**: kas bulan tetap di atas; lalu "Musim berjalan · n" berisi kartu per musim (nama, tanggal mulai, jumlah GH, kg dipanen, penjualan) dengan baris GH (varietas, tanggal semai, HSS, kg); bagian "Belum ikut musim". Beranda kosong: ajakan Buat musim.
- **Buat musim**: langkah 1 nama + tanggal mulai + catatan; langkah 2 centang GH (GH yang sedang ikut musim lain tampil nonaktif dengan alasan). Batal / Lanjut, lalu Kembali / Simpan musim.
- **Halaman musim**: hero panen + penjualan, pintasan Ringkasan panen dan Keuangan musim, daftar GH (Mulai semai bila belum), Tambah greenhouse, Keluarkan (bila boleh), Ubah nama/tanggal, Tutup musim (dialog konfirmasi berisi peringatan close-check), Buka kembali untuk musim tertutup, dan daftar salinan beku.
- **Mulai semai** (`GreenhouseWizard` mode PlantIn): tidak lagi membuat musim. Memakai keanggotaan GH di musim berjalan. Bila GH belum ikut musim mana pun: pesan "Masukkan greenhouse ke musim dulu" dengan tombol ke Halaman musim.
- **Catat (pengelola)**: pemilih musim (chip, bawaan musim berjalan; bila ada dua, yang terakhir dipakai) lalu pemilih GH yang hanya berisi anggota musim itu. Berlaku untuk kegiatan, pengukuran, panen dan penjualan.
- **Penjualan A+**: baris berisi GH, varietas, kualitas (Layak/Cacat atau grade mitra), berat, harga; menampilkan stok GH itu; total dan rincian per GH. Koreksi dan batal satu catatan.
- **Keuangan**: chip musim kebun (urut `start_date` terbaru dulu, musim tertutup diberi tanda "selesai"); hero penjualan; biaya standar per GH dan TC musim; grafik per minggu; penjualan per GH; unduh Excel.
- **Ringkasan panen**: chip musim, hero total, batang per GH, rincian per varietas.
- **Riwayat**: chip musim di atas chip jenis yang ada.
- **Musim tertutup**: Halaman musim baca saja, dengan "Salinan saat ditutup <tanggal>" yang membuka ringkasan beku dan unduhan Excel-nya.

Pekerja: tidak berubah, kecuali pesan saat GH belum ikut musim berjalan ("Greenhouse ini belum masuk musim. Hubungi pengelola.").

## Fase

| Fase | Isi | Hasil yang bisa diuji sendiri |
|---|---|---|
| 1 | Backend fondasi: migration 25 + backfill, `FarmSeasonService`, route `farm-seasons` (buat, ubah, anggota, tutup tanpa arsip, buka), aturan satu musim berjalan per GH, `seasons` publicRow, baris feed tambahan per GH | PHPUnit; Android lama tetap jalan (POST seasons lama tetap diterima) |
| 2 | Backend penjualan lintas GH, laporan per musim kebun (overview, export, harvest-summary, cost sheet per musim), close-check, salinan beku + Excel arsip | PHPUnit, kontrak, perbandingan angka sebelum/sesudah per Musim n |
| 3 | Android musim: cache tingkat kebun, Beranda, Buat musim, Halaman musim, Mulai semai di dalam musim, tutup/buka + arsip | JVM + UI test dengan fixture, emulator terhadap `inofarm_test` |
| 4 | Android catat dan ringkasan: pemilih musim di form pengelola, penjualan A+, Keuangan per musim kebun, Ringkasan panen, filter Riwayat | JVM + UI test, emulator terhadap backend nyata |
| 5 | Penerapan: backup, migration 25 ke `inofarm_finance_local`, cek total per Musim n sama, bukti dan context | Bukti di `docs/context/` |

Setiap fase punya rencana sendiri di `docs/superpowers/plans/2026-11-30-musim-kebun-fase-<n>-*.md`. Rencana Fase 2–5 ditulis 30 November 2026 dengan anggapan Fase 1 berjalan sesuai rencananya. Bila nama atau bentuk data di kode berbeda dari rencana, kode dan kontrak OpenAPI yang menang, dan bedanya dicatat di pesan commit.

## Keputusan yang dibuat builder (perlu dicek pengguna)

- **Sisa stok saat tutup**: karena tutup musim "kapan saja dengan konfirmasi", aturan 17 November (tutup musim GH menolak sisa buah tanpa catatan) dilonggarkan untuk tutup musim kebun. Sisa stok tampil di dialog dan tercatat di salinan beku. Catatan penutupan tetap opsional.
- GH bisa dikeluarkan dari musim hanya bila belum ada catatan apa pun di keanggotaannya.
- Form kegiatan dan pengukuran pengelola ikut memakai pemilih musim agar semua form Catat pengelola sama.
- Tanggal mulai musim boleh sesudah hari ini (perencanaan). Aturan "tanggal sesudah hari ini ditolak" tetap berlaku untuk tanggal kejadian catatan.
- Urutan musim: `start_date` terbaru dulu di chip; `start_date` terlama dulu di Excel "semua musim".

## Diserahkan ke builder

- Bentuk JSON persis untuk `farm-seasons`, `close-check`, `harvest-summary` dan snapshot arsip, asal memuat isi yang disebut di atas.
- Nama kunci feed untuk entitas baru (`farm_season`), mengikuti pola `EntityIdentity`.
- Cara `ManagerHome` mengirim musim kebun (menambah ke payload `manager-home` atau panggilan terpisah), asal Beranda tetap terbaca dari cache saat offline.
