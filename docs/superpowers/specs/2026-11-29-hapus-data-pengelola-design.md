# Hapus data oleh pengelola, purge greenhouse uji coba, dan dua perubahan Keuangan/Catat

Tanggal: 29 November 2026, **direvisi 2 Desember 2026** untuk musim kebun (Fase 1–5 sudah di `main` dan di `inofarm_finance_local`). Branch: `hapus-data-pengelola` (dibangun ulang dari `github/main`, sekarang di atas `ec3a357` sesudah PR #99; rancangan asli tersimpan di branch lokal `hapus-data-pengelola-rancangan-20261129`).

## Apa yang berubah di revisi ini

Rancangan 29 November ditulis sebelum ada musim kebun. Pemilik memutuskan pada 2 Desember 2026:

1. **Aturan uang musim kebun menang** (1 Desember, dipertajam 3 Desember "musim selesai utuh", sudah di `main` lewat PR #99, `d370bcb`): Keuangan musim kebun yang **berjalan** hanya menghitung **GH aktif**; musim kebun yang **selesai** menghitung semua GH anggotanya, aktif atau tidak. Bagian lama "uang GH nonaktif tetap dihitung" dan pengali "semua GH bermusim" **dibuang**.
2. "Hapus musim" sekarang berarti **hapus musim kebun** yang belum pernah dipakai. Keanggotaan satu GH (`seasons`) tidak lagi dihapus lewat resource master; mengeluarkan GH yang belum punya kelompok sudah ada ("Keluarkan GH" di Halaman musim).
3. Hapus GH dan purge ikut menangani tabel musim kebun.
4. GH3 dan Gh4 **tetap uji coba dan dihapus** walaupun sudah mulai semai 17 November di Musim 1.
5. Rencana pembersihan data asli: hanya **UJI Pemulihan WR 09 Nov** yang memakai perintah purge (punya kegiatan dan panen). **GH UJI AUDIT, GH3, Gh4 dan GH5** dihapus lewat fitur Hapus di aplikasi (nonaktifkan dulu), sekaligus menguji fiturnya.

## Maksud

Pengelola perlu **menghapus** data, bukan hanya menonaktifkan. Kebutuhan nyatanya ada tiga: data yang salah ketik, data uji coba sebelum aplikasi dipakai sungguhan, dan daftar yang kebanyakan, misalnya bahan semprot. Setiap penghapusan lewat dialog konfirmasi yang jelas, setara "sweet alert" versi Android.

Aturan proyek sampai hari ini adalah **tidak ada hard delete**. Desain ini membuat pengecualian yang sempit: di aplikasi, hanya data yang **belum pernah dipakai** yang boleh dihapus. Pembersihan data uji coba yang sudah berisi catatan hanya lewat perintah di laptop (purge), dengan backup dulu. Keputusan ini dicatat di `docs/migration/finance-20261029/DECISIONS.md`.

Dalam pekerjaan yang sama ada dua permintaan kecil: ikon mata di Keuangan dihapus, dan satuan penyemprotan dibuat mL/L/gram.

## Tujuan

1. Pengelola bisa menghapus permanen data master yang belum dirujuk catatan apa pun. Kalau masih dirujuk, server menolak dengan alasan yang jelas, dan aplikasi menawarkan **Nonaktifkan**.
2. Greenhouse dihapus dalam **dua tahap**: Nonaktifkan dulu, baru Hapus permanen, yang hanya muncul untuk GH nonaktif.
3. Musim kebun yang belum pernah dipakai bisa dihapus.
4. GH nonaktif **disembunyikan** dari Beranda dan dari pemilih greenhouse untuk mencatat. Uangnya **tidak** dihitung di Keuangan musim kebun yang masih berjalan, tetapi **tetap** dihitung di musim yang sudah selesai (3 Desember); dialog Nonaktifkan memberitahukan keduanya.
5. Ada perintah `php artisan inofarm:purge-greenhouse` untuk menghapus GH beserta seluruh isinya, khusus data uji coba.
6. Lima GH uji coba hilang dari `inofarm_finance_local`: UJI Pemulihan WR 09 Nov (purge), GH UJI AUDIT, GH3, Gh4 dan GH5 (Hapus di aplikasi). **GH1 dan GH2 tetap ada**, dan Musim 1 tetap ada dengan dua anggota itu.
7. Ikon mata Keuangan dihapus. Biaya nyata (pembayaran, alokasi, aset) dan "Catat pengeluaran" **selalu tampil**.
8. Satuan dosis penyemprotan di Catat kegiatan menjadi pilihan **mL / L / gram**, sama seperti nutrisi.

## Bukan tujuan

- Menghapus catatan transaksi dari aplikasi. Kegiatan, panen, biaya, alokasi, penjualan, aset, penyusutan, lampiran dan skenario investasi tetap memakai **Batalkan**.
- Menghapus atau mengubah laporan terbit dan salinan beku musim (`farm_season_archives`) dari aplikasi.
- Menghapus jejak audit (`audit_logs`). Audit penghapusan ditambahkan, jejak lama tidak dibuang.
- Purge dari HP atau lewat HTTP.
- Mengubah aturan Keuangan musim kebun (berjalan: GH aktif saja; selesai: semua anggota) atau angka-angka Fase 1–5.

## Anti-tujuan (gagal walaupun "jalan")

- Satu ketukan pengelola bisa menghilangkan data keuangan atau catatan lapangan yang asli.
- HP pekerja atau pengelola masih menyimpan greenhouse, bahan, keanggotaan musim atau musim kebun "hantu" setelah dihapus di server.
- Musim kebun yang masih punya GH lain ikut terhapus, atau musim kebun kehilangan anggota terakhir tanpa dihapus secara sengaja.
- Laporan terbit atau salinan beku GH lain menjadi rusak atau tidak bisa dibuka.
- GH1, GH2 atau Musim 1 tersentuh oleh pembersihan data uji coba, selain berkurangnya anggota Musim 1.

## Batasan

- Tes hanya di MySQL `inofarm_test` (guard yang sudah ada). Tidak boleh `migrate:fresh`, `reset` atau `seed` pada database pengguna.
- Tanpa migration baru. Database aplikasi sudah di migration 26 (62 tabel).
- Purge dan Hapus di `inofarm_finance_local` hanya setelah perintah/fitur lulus tes di `inofarm_test`, backup dibuat (`scripts/backup-mysql.ps1`), dan pengguna mengonfirmasi rincian terakhir.
- Sinkronisasi memakai `change_feed` dengan `tombstone`. Sejak migration 26 `change_feed.greenhouse_id` boleh null: baris tingkat kebun (`greenhouse_id` null, `audience` `manager`) hanya terkirim ke pengelola yang mengirim `farm_rows=1`, dan Android menyimpannya di cakupan `__farm__`.
- Kontrak OpenAPI (`contracts/v2/openapi.json`) dan checker parity harus ikut diperbarui untuk route baru.
- Bahasa UI: Indonesia, gaya Canopy yang ada (`FormCanopy.kt`, `CanopyKit.kt`). Skill UI: `impeccable` + `antislop`.

## Pendekatan yang dipertimbangkan

| | Pendekatan | Keuntungan | Kerugian |
|---|---|---|---|
| A | Hapus hanya untuk data yang belum pernah dipakai | Aman, riwayat dan laporan tidak bisa rusak | GH uji coba yang sudah berisi catatan tidak bisa dihapus dari aplikasi |
| B | Hapus apa saja dengan konfirmasi ketik nama | Paling bebas | Bisa merusak laporan terbit, salinan beku dan saldo stok |
| **C (dipilih)** | **A di aplikasi, ditambah perintah purge di laptop** | Aman di HP, data uji coba tetap bisa dibersihkan total dengan backup | Pembersihan total butuh laptop |

Untuk pembersihan data asli (revisi 2 Desember), pengguna memilih **purge hanya untuk GH yang benar-benar berisi catatan** (UJI Pemulihan) dan **Hapus di aplikasi untuk empat GH yang kosong**, daripada purge kelimanya, supaya fitur Hapus ikut teruji pada data asli.

## Yang sudah diputuskan pengguna

1. Pendekatan C.
2. Greenhouse: Nonaktifkan dulu, lalu Hapus permanen hanya dari GH yang sudah nonaktif.
3. GH nonaktif disembunyikan dari Beranda dan pemilih Catat. **Uangnya tidak dihitung di Keuangan musim kebun yang berjalan** (keputusan 1 Desember, dikonfirmasi 2 Desember), **tetapi tetap dihitung di musim yang sudah selesai** (keputusan 3 Desember, "musim selesai utuh").
4. Hapus lima GH uji coba (UJI Pemulihan WR 09 Nov, GH3, Gh4, GH5, GH UJI AUDIT); GH1 dan GH2 tetap. GH3 dan Gh4 dihapus walaupun sudah mulai semai (2 Desember).
5. UJI Pemulihan lewat purge; empat lainnya lewat Hapus di aplikasi.
6. Ikon mata dihapus, biaya nyata selalu tampil.
7. Satuan semprot mL / L / gram.
8. Setiap hapus memakai dialog peringatan.

## Rancangan

### 1. Hapus master di server (khusus pengelola)

Route `POST {resource}/{id}/delete` dengan envelope mutasi biasa (`action: "delete"`, `base_version`). Hanya online, tidak lewat antrean offline.

| Resource | Boleh dihapus bila | Ikut terhapus |
|---|---|---|
| Kelompok tanam | tidak ada kegiatan, panen, baris penjualan, dan bukan `running_group_id` GH | jadwal dan targetnya |
| Varietas | tidak dipakai kelompok tanam | — |
| Bahan (termasuk semprot) | tidak ada di `activity_materials` (termasuk milik kegiatan yang dibatalkan) | — |
| Satuan | tidak ada di `activity_materials` | — |
| Grade | tidak ada di `harvest_items` atau `sale_lines` | — |
| Kategori biaya | tidak ada biaya | — |
| Jadwal | tidak dirujuk kegiatan | — |
| Target | selalu boleh | — |
| Penugasan | selalu boleh | — |
| Pembeli | tidak ada penjualan | — (`consumer_prices` tidak terikat ke pembeli) |
| Akun | bukan diri sendiri, bukan pengelola aktif terakhir, dan tidak ada jejak sebagai pelaku (`audit_logs.actor_id`, `sync_operations.actor_id`, `recorded_by`, review, dsb.) | penugasannya dan token Sanctum-nya |

`seasons` (keanggotaan) **tidak** punya route hapus sendiri: keanggotaan kosong dikeluarkan lewat `POST farm-seasons/{id}/members/{greenhouseId}/remove` yang sudah ada, atau ikut terhapus bersama GH (bagian 2) atau musim kebun (bagian 3).

Pembeli juga mendapat **ubah** (nama, WhatsApp, tipe) dan **nonaktifkan** (`record_state = cancelled` yang sudah ada). Pembeli nonaktif tidak muncul di pemilih penjualan baru, tetapi tetap tampil di penjualan lama dan koreksinya.

Akun hampir selalu punya jejak sebagai pelaku, jadi hapus akun praktis hanya untuk akun yang salah dibuat. Halaman akun menampilkan baris Hapus hanya bila server menyatakan `deletable`; selain itu tampil "Akun sudah punya riwayat, nonaktifkan saja."

Kalau ditolak, server menjawab **409** `{"code":"in_use","reasons":[{"kind":"activity_materials","count":4}]}`, supaya aplikasi bisa menulis "Dithane dipakai di 4 catatan semprot".

Dalam satu transaksi: hapus baris, tulis `audit_logs` dengan `action = delete` dan salinan baris di `changes`, tulis tombstone `change_feed` untuk setiap entity yang terhapus (termasuk yang ikut terhapus), lalu receipt seperti mutasi lain. `entity_identities` tidak dihapus, supaya UUID tidak dipakai ulang.

### 2. Hapus greenhouse (dua tahap)

- GH harus **nonaktif**. Bila masih aktif: 422 "Nonaktifkan greenhouse dulu sebelum menghapus."
- GH tidak boleh punya kegiatan, panen, penjualan (termasuk baris `sale_lines.greenhouse_id` di penjualan lintas GH), biaya, alokasi, aset, penyusutan, laporan, skenario investasi atau lampiran. Kelompok tanam kosong dan keanggotaan musim kosong **bukan** rujukan; keduanya ikut terhapus.
- **Musim kebun**: setiap keanggotaan GH ikut terhapus. Bila GH itu **anggota terakhir** sebuah musim kebun, penghapusan ditolak (409 `in_use`, kind `last_member_of_farm_season`) dengan pesan "Greenhouse ini satu-satunya anggota <musim>. Hapus musimnya dulu." Bila GH itu anggota sebuah musim kebun yang **sudah punya salinan beku** (pernah ditutup), penghapusan juga ditolak (409 `in_use`, kind `member_of_closed_farm_season`) dengan pesan "Greenhouse ini anggota <musim> yang sudah ditutup. Angka musim itu harus tetap utuh.", karena musim selesai menghitung semua anggotanya (keputusan 3 Desember) dan menghapus keanggotaan akan mengubah TC-nya. Untuk musim kebun lain yang kehilangan anggota, versi musim kebun dinaikkan dan baris feed tingkat kebun (`greenhouse_id` null, `audience` manager) ditulis, sama seperti `FarmSeasonService::removeMember`, supaya cache musim di HP pengelola berubah.
- Urutan hapus dalam satu transaksi: kosongkan `greenhouses.running_group_id` → jadwal/target → kelompok tanam → keanggotaan `seasons` (dan perbarui musim kebunnya) → bahan, satuan, varietas, grade, kategori biaya → penugasan → baris `change_feed` milik GH → greenhouse.
- Feed: baris `change_feed` milik GH dihapus (FK). Klien tahu dari perubahan scope (`ChangeFeedController` memutar ulang bila scopeKey berubah), dan Android membuang cache GH yang tidak ada lagi di scope. Baris feed tidak dikosongkan `greenhouse_id`-nya, karena baris null punya arti "tingkat kebun".
- `audit_logs`: satu baris `delete` untuk GH dengan `changes.before` berisi GH beserta jumlah anak yang terhapus per tabel dan musim kebun yang terdampak.

### 3. Hapus musim kebun

`POST farm-seasons/{id}/delete` (envelope biasa, `entity_type` `farm_season`, `base_version`). Boleh bila:

- musim kebun belum pernah ditutup (tidak ada `farm_season_archives`),
- tidak ada keanggotaan yang punya kelompok tanam berisi catatan, kegiatan, penjualan (`sales.farm_season_id` atau lewat keanggotaan), alokasi, penyusutan atau laporan,
- lembar biaya standar musim itu belum diisi (semua `season_cost_lines.amount` null) atau belum ada.

Ikut terhapus: semua keanggotaan (dengan kelompok tanam kosongnya), lembar biaya kosongnya. Feed: tombstone tingkat kebun untuk `farm_season` dan tombstone per GH untuk keanggotaan. Musim yang sudah dipakai tetap memakai **Tutup musim**.

### 4. GH nonaktif disembunyikan (aturan uang musim kebun tetap)

- Beranda: kartu musim berjalan (`FarmSeasonHome.kt`) tidak menampilkan baris GH nonaktif, dan bagian "Belum ikut musim" tidak menampilkan GH nonaktif. Jumlah "n greenhouse" di kartu musim menghitung GH aktif saja.
- Pemilih greenhouse di sheet Catat dan form tidak menampilkan GH nonaktif (sheet Catat musim kebun sudah begitu; pastikan juga pemilih lain).
- Halaman musim, Ringkasan panen dan close-check **tetap** menampilkan GH nonaktif dengan label "Greenhouse tidak aktif" (keputusan musim kebun 1 Desember).
- Kelola → Greenhouse punya bagian **Nonaktif**. Halaman GH nonaktif menampilkan **Aktifkan lagi** dan **Hapus permanen**.
- Riwayat tetap bisa memfilter GH nonaktif; chip atau pilihan GH itu diberi label "(nonaktif)".
- Dialog **Nonaktifkan** menyebut akibatnya pada uang: "Biaya standar dan penjualan <GH> tidak lagi dihitung di Keuangan <musim>. Musim yang sudah selesai tetap menghitungnya." Kas Beranda, Keuangan per musim dan Excel tidak diubah (server sudah mengatur: musim berjalan GH aktif saja, musim selesai semua anggota).

### 5. Dialog konfirmasi

Satu komponen Compose bersama, `FarmDangerDialog`, berisi ikon peringatan, judul "Hapus <nama>?", daftar apa yang ikut terhapus (untuk GH: kelompok tanam, keanggotaan musim dan jumlah bahan bawaan), kalimat "Tidak bisa dibatalkan.", tombol merah **Hapus** dan tombol **Batal**. Saat server menolak (409), dialog menampilkan alasannya dan tombol **Nonaktifkan saja** bila relevan. Hapus butuh koneksi.

### 6. Hapus banyak bahan sekaligus

Di daftar Bahan (Kelola), pengelola bisa memilih beberapa bahan lalu menekan **Hapus**. Bahan yang masih dipakai dilewati, dan ringkasan akhirnya menyebut berapa yang terhapus dan berapa yang dilewati beserta alasannya.

### 7. Perintah purge

`php artisan inofarm:purge-greenhouse {greenhouse_id*} [--execute] [--include-finance]`

- Tanpa `--execute`: hanya mencetak rincian per GH dan per tabel (dry run), termasuk musim kebun yang terdampak dan apakah GH itu anggota terakhirnya.
- Dengan `--execute`: pengguna mengetik nama tiap GH, lalu semua isinya dihapus dalam satu transaksi per GH, mengikuti urutan FK.
- Menolak GH yang punya penjualan, biaya, aset atau laporan terbit **kecuali** `--include-finance`. Penjualan lintas GH yang barisnya dari GH lain **selalu** ditolak, juga dengan `--include-finance` (tidak boleh menghapus sebagian satu transaksi).
- Musim kebun: keanggotaan GH dihapus dan musim kebunnya diperbarui seperti bagian 2. Bila GH adalah anggota terakhir, perintah menolak kecuali GH lain yang dipurge dalam perintah yang sama juga anggota musim itu dan musim kebun itu tidak punya salinan beku; dalam kasus itu musim kebun ikut terhapus. Salinan beku (`farm_season_archives`) tidak pernah diubah atau dihapus. GH yang menjadi anggota musim kebun bersalinan beku **selalu** ditolak, juga dengan `--include-finance`, supaya angka musim yang sudah selesai tetap sama dengan salinan bekunya.
- Menulis audit `purge` per GH dan tombstone feed, sehingga HP yang sinkron ikut membuang datanya. Lampiran: berkas privat dihapus lewat `PrivateEvidenceStore` sesudah commit.
- Tidak tersedia lewat HTTP.

### 8. Pembersihan data asli

Urutan (Task terakhir rencana, semua langkah tulis menunggu "ya" pemilik):

1. Perintah dan fitur lulus tes di `inofarm_test`.
2. Backup `inofarm_finance_local`.
3. `inofarm:farm-season-preflight --out=...` untuk angka sebelum.
4. Dry run purge untuk UJI Pemulihan WR 09 Nov, tunjukkan ke pemilik, lalu `--execute` sesudah "ya".
5. Pemilik login di emulator; GH UJI AUDIT (sudah nonaktif), GH3, Gh4 dan GH5 dinonaktifkan lalu dihapus lewat Kelola.
6. Cek ulang: hanya GH1 dan GH2 tersisa; Musim 1 berjalan dengan anggota GH1 dan GH2; orphan FK nol; angka Musim 1 sesuai harapan di bawah.

| GH | id | Cara | Isi saat ini (2 Desember) |
|---|---|---|---|
| UJI Pemulihan WR 09 Nov | `81c1a78d-63c1-4d97-9eda-ee3a574dcecc` | purge | aktif, 1 keanggotaan Musim 1, 1 kelompok, 2 kegiatan, 1 panen (9,05 kg belum dinilai) |
| GH UJI AUDIT | `1b961a34-f2ba-46d5-b687-54bced9ab5c4` | Hapus di aplikasi | nonaktif, 1 keanggotaan, 1 kelompok kosong |
| GH3 | `cf10859e-524f-48d6-9040-98fa8f049bd6` | Hapus di aplikasi | aktif, 1 keanggotaan, 1 kelompok kosong |
| Gh4 | `deee894f-0557-488e-b941-15d84835bfc7` | Hapus di aplikasi | aktif, 1 keanggotaan, 1 kelompok kosong |
| GH5 | `00a36016-2a63-42ce-b979-8b3cc447d8ac` | Hapus di aplikasi | aktif, tanpa musim |

Harapan Musim 1 sesudahnya: anggota GH1 dan GH2; biaya total Rp9.000.000 (Rp4.500.000 × 2 GH aktif, sebelumnya Rp22.500.000); penjualan tetap Rp350.000 (1 transaksi, GH2); panen 13,7 kg (sebelumnya 22,75 kg, berkurang 9,05 kg milik UJI Pemulihan). GH1 dan GH2 tidak kehilangan satu baris pun.

### 9. Ikon mata dihapus

Hapus `FinanceVisibilityPreference` beserta tombol `finance-eye` di `FinanceOverviewScreen.kt`. Bagian biaya nyata selalu dirender, dan `managerRecordChoices` selalu menyertakan Catat pengeluaran. Kunci preferensi lama di `inofarm_display` boleh dibiarkan.

### 10. Satuan penyemprotan mL / L / gram

- Android (`EntryForm.kt`): pilihan satuan master untuk semprot diganti chip `NutritionUnits` dan mengisi `unitName` seperti nutrisi. Validasi `ActivityDraft` menerima `unitName in NutritionUnits` untuk SPRAY.
- Server (`ActivityService`): `unit_name` diterima untuk spray juga, lewat `NutritionCatalog::unit` (mencari satuan GH bernama sama dulu, baru membuat), sehingga yang tersimpan tetap `unit_id`.
- Catatan semprot lama yang memakai satuan master tetap tampil apa adanya; saat dikoreksi, satuan lama tampil sebagai teks sampai pengguna memilih chip.

## Diserahkan ke builder

- Bentuk respons hapus (receipt dengan `deleted: true`), asal konsisten dengan envelope, `FinanceHttpApi` dan OpenAPI.
- Cara menulis feed tingkat kebun saat GH atau musim kebun dihapus, mengikuti pola `FarmSeasonService::touched`/`removeMember` dan `MutationLedger` (`farm_feed`).
- Detail tampilan dialog dan pilih-banyak, selama mengikuti gaya Canopy.
- Perilaku koreksi catatan semprot lama yang satuannya bukan mL/L/gram.
- Tes: backend (PHPUnit, termasuk 409, tombstone, musim kebun), JVM, UI terfokus di emulator `Inofarm_Botanical_API30`, context check dan contract check.
