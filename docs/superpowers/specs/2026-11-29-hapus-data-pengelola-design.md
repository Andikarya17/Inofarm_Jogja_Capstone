# Hapus data oleh pengelola, purge greenhouse uji coba, dan dua perubahan Keuangan/Catat

Tanggal: 29 November 2026. Branch: `hapus-data-pengelola` (dari `github/main` `30c5cd3`).

## Maksud

Pengelola perlu **menghapus** data, bukan hanya menonaktifkan. Kebutuhan nyatanya ada tiga: data yang salah ketik, data uji coba sebelum aplikasi dipakai sungguhan, dan daftar yang kebanyakan, misalnya bahan semprot. Setiap penghapusan harus lewat dialog konfirmasi yang jelas, setara "sweet alert" versi Android.

Aturan proyek sampai hari ini adalah **tidak ada hard delete**. Desain ini membuat pengecualian yang sempit: di aplikasi, hanya data yang **belum pernah dipakai** yang boleh dihapus. Pembersihan data uji coba yang sudah berisi catatan hanya bisa dilakukan lewat perintah di laptop (purge), dengan backup dulu. Keputusan ini dicatat di `docs/migration/finance-20261029/DECISIONS.md`.

Dalam pekerjaan yang sama ada dua permintaan kecil lain: ikon mata di Keuangan dihapus, dan satuan penyemprotan dibuat mL/L/gram.

## Tujuan

1. Di aplikasi, pengelola bisa menghapus permanen data master yang belum dirujuk catatan apa pun. Kalau masih dirujuk, server menolak dengan alasan yang jelas, dan aplikasi menawarkan **Nonaktifkan**.
2. Greenhouse dihapus dalam **dua tahap**: Nonaktifkan dulu, baru Hapus permanen, yang hanya muncul untuk GH nonaktif.
3. GH nonaktif **disembunyikan** dari Beranda dan pemilih greenhouse untuk mencatat, tetapi **uangnya tetap dihitung** di kas Beranda, Keuangan per musim dan unduhan Excel (bagian 2a).
4. Ada perintah `php artisan inofarm:purge-greenhouse` untuk menghapus GH beserta seluruh isinya, khusus data uji coba.
5. Lima GH uji coba di `inofarm_finance_local` dihapus memakai perintah itu: UJI Pemulihan WR 09 Nov, GH3, Gh4, GH5 dan GH UJI AUDIT. **GH1 dan GH2 tetap ada.**
6. Ikon mata Keuangan dihapus. Biaya nyata (pembayaran, alokasi, aset) dan "Catat pengeluaran" **selalu tampil**.
7. Satuan dosis penyemprotan di Catat kegiatan menjadi pilihan **mL / L / gram**, sama seperti nutrisi.

## Bukan tujuan

- Menghapus catatan transaksi dari aplikasi. Kegiatan, panen, biaya, alokasi, penjualan, aset, penyusutan, lampiran dan skenario investasi tetap memakai **Batalkan**.
- Menghapus atau mengubah laporan terbit dari aplikasi.
- Menghapus jejak audit (`audit_logs`). Audit penghapusan ditambahkan, dan jejak lama tidak dibuang.
- Purge dari HP atau lewat HTTP.

## Anti-tujuan (gagal walaupun "jalan")

- Satu ketukan pengelola bisa menghilangkan data keuangan atau catatan lapangan yang asli.
- HP pekerja atau pengelola masih menyimpan greenhouse, bahan atau musim "hantu" setelah dihapus di server.
- Total kas atau angka Keuangan berubah hanya karena sebuah GH dinonaktifkan.
- Laporan terbit GH lain menjadi rusak atau tidak bisa dibuka.

## Batasan

- Tes hanya di MySQL `inofarm_test` (guard yang sudah ada). Tidak boleh `migrate:fresh`, `reset` atau `seed` pada database pengguna.
- Purge di `inofarm_finance_local` hanya setelah perintahnya lulus tes di `inofarm_test`, backup dibuat (`scripts/backup-mysql.ps1`), dan pengguna mengonfirmasi rincian terakhir.
- Sinkronisasi memakai `change_feed` yang sudah punya kolom `tombstone`. Android sudah membaca tombstone di `LocalFinanceStore`.
- `change_feed.greenhouse_id` adalah FK ke `greenhouses`, sehingga baris feed milik GH yang dihapus tidak bisa tetap menunjuk ke GH itu (lihat "Diserahkan ke builder").
- Kontrak OpenAPI (`contracts/v2/openapi.json`) dan checker parity harus ikut diperbarui untuk route baru.
- Bahasa UI: Indonesia, gaya Canopy yang ada (`FormCanopy.kt`, `CanopyKit.kt`).

## Pendekatan yang dipertimbangkan

| | Pendekatan | Keuntungan | Kerugian |
|---|---|---|---|
| A | Hapus hanya untuk data yang belum pernah dipakai | Aman, riwayat dan laporan tidak bisa rusak | GH uji coba yang sudah berisi catatan tidak bisa dihapus dari aplikasi |
| B | Hapus apa saja dengan konfirmasi ketik nama | Paling bebas | Bisa merusak laporan terbit dan saldo stok; satu kesalahan menghapus data asli |
| **C (dipilih)** | **A di aplikasi, ditambah perintah purge di laptop** | Aman di HP, dan data uji coba tetap bisa dibersihkan total dengan backup | Pembersihan total butuh laptop |

Pengguna memilih **C**, ditambah dua permintaan: hapus GH dua tahap, dan GH nonaktif disembunyikan.

## Yang sudah diputuskan pengguna

1. Pendekatan C.
2. Greenhouse: Nonaktifkan dulu, lalu Hapus permanen hanya dari GH yang sudah nonaktif.
3. GH nonaktif disembunyikan dari Beranda, tetapi uangnya **tetap dihitung**.
4. Purge lima GH uji coba; GH1 dan GH2 tetap ada.
5. Ikon mata dihapus, dan biaya nyata selalu tampil.
6. Satuan semprot mL / L / gram.
7. Setiap hapus memakai dialog peringatan.
8. Pengali TC kebun = jumlah GH yang punya musim ke-n itu, aktif ataupun nonaktif (bagian 2a).

## Rancangan

### 1. Hapus di server (khusus pengelola)

Route baru per resource master, misalnya `POST {resource}/{id}/delete`, atau `DELETE` bila konsisten dengan kontrak. Route ini memakai envelope mutasi biasa dengan `action: "delete"` dan `base_version`.

| Resource | Boleh dihapus bila | Ikut terhapus |
|---|---|---|
| Greenhouse | **nonaktif**, dan tidak ada kegiatan, panen, penjualan, biaya, alokasi, aset, penyusutan, laporan, skenario investasi atau lampiran | musim, kelompok tanam, varietas, bahan, satuan, grade, kategori biaya, jadwal, target dan penugasan milik GH itu |
| Musim | tidak ada kegiatan, alokasi, penyusutan, penjualan atau laporan | kelompok tanam kosongnya (beserta jadwal dan target) |
| Kelompok tanam | tidak ada kegiatan, panen, baris penjualan, dan bukan `running_group_id` GH | jadwal dan targetnya |
| Varietas | tidak dipakai kelompok tanam | — |
| Bahan (termasuk semprot) | tidak ada di `activity_materials` | — |
| Satuan | tidak ada di `activity_materials` | — |
| Grade | tidak ada di `harvest_items` atau `sale_lines` | — |
| Kategori biaya | tidak ada biaya | — |
| Jadwal | tidak dirujuk kegiatan | — |
| Target | selalu boleh (tidak ada FK masuk) | — |
| Pembeli | tidak ada penjualan | — (`consumer_prices` tidak terikat ke pembeli) |
| Akun | bukan diri sendiri, bukan pengelola aktif terakhir, dan tidak ada jejak sebagai pelaku (`audit_logs.actor_id`, `sync_operations.actor_id`, `recorded_by`, review, dsb.) | penugasannya |

Pembeli juga mendapat **ubah** (nama, WhatsApp, tipe) dan **nonaktifkan**. Nonaktifkan memakai `record_state = cancelled` yang sudah ada, sehingga tidak perlu migration. Pembeli nonaktif tidak muncul di pemilih penjualan baru, tetapi tetap tampil di penjualan lama dan koreksinya. *(keputusan builder-check)*

Akun hampir selalu punya jejak sebagai pelaku, sehingga hapus akun praktis hanya untuk akun yang salah dibuat dan belum pernah dipakai. Halaman akun menampilkan baris Hapus hanya bila server menyatakan akun itu bisa dihapus, misalnya lewat flag `deletable` di detail; selain itu tampil keterangan "Akun sudah punya riwayat, nonaktifkan saja." *(keputusan builder-check)*

Kalau ditolak, server menjawab **409** dengan `reasons` per jenis rujukan, misalnya `{"code":"in_use","reasons":[{"kind":"activity_materials","count":4}]}`, supaya aplikasi bisa menulis "Dithane dipakai di 4 catatan semprot".

Dalam satu transaksi: hapus baris, tulis `audit_logs` dengan `action = delete` dan salinan baris yang dihapus di `changes`, tulis tombstone di `change_feed` untuk setiap entity yang terhapus (termasuk yang ikut terhapus), lalu receipt seperti mutasi lain. Penjaga yang sudah ada tetap berlaku: musim tertutup, pengelola terakhir, dan lain-lain.

### 2. GH nonaktif disembunyikan

- Beranda pengelola tidak lagi menampilkan kartu GH nonaktif. Sekarang kartu itu tampil pudar di bawah (`ManagerHomeCanopy.kt:200`, `ManagerHomeRepository.kt:33`).
- Pemilih greenhouse di Catat dan di form tidak menampilkan GH nonaktif. Pekerja sudah hanya melihat GH aktif.
- Kelola → Greenhouse punya bagian **Nonaktif**. Halaman GH nonaktif menampilkan **Aktifkan lagi** dan **Hapus permanen**.
- Riwayat dan Keuangan **tetap** bisa memfilter GH nonaktif. Chip atau pilihan GH itu diberi label "(nonaktif)" supaya pengelola masih bisa membuka, mengoreksi atau membatalkan catatannya. *(keputusan builder-check: yang disembunyikan hanya Beranda dan pemilih untuk mencatat baru)*

### 2a. Uang GH nonaktif tetap dihitung (keputusan pengguna, 29 Nov)

Saat desain ini ditulis, Keuangan per musim **justru tidak** menghitung GH nonaktif. Kode di `SeasonOverview.php:25`, `SeasonExport.php:89` dan `SeasonCostSheetService.php:82` hanya mengambil `greenhouses.active = true`, dan TC kebun = lembar biaya × jumlah GH aktif. Perubahannya:

- Penjualan dan biaya nyata dari GH nonaktif tetap masuk Keuangan per musim, grafik, Excel dan kas Beranda.
- **Pengali TC kebun = jumlah GH yang punya musim dengan nomor itu**, aktif ataupun nonaktif. Menonaktifkan GH tidak mengubah angka musim mana pun. GH yang dihapus permanen pasti tidak punya catatan, jadi wajar bila ia keluar dari pengali.
- Kunci lembar biaya ("hanya dari GH aktif", hasil review 21 Nov) ikut ditinjau supaya konsisten dengan aturan ini. Tes `SeasonOverview`/`SeasonExport` yang ada diperbarui, dan ada tes baru "nonaktifkan GH tidak mengubah angka".

### 3. Dialog konfirmasi

Satu komponen Compose bersama, misalnya `FarmDangerDialog`, berisi:
- ikon peringatan
- judul "Hapus <nama>?"
- daftar apa yang ikut terhapus (untuk GH: musim, kelompok dan jumlah bahan bawaan)
- kalimat "Tidak bisa dibatalkan."
- tombol merah **Hapus** dan tombol **Batal**

Saat server menolak (409), dialog menampilkan alasannya dan tombol **Nonaktifkan saja**. Hapus butuh koneksi seperti tulis admin lain (tidak masuk antrean offline).

### 4. Hapus banyak bahan sekaligus

Di daftar Bahan (Kelola), pengelola bisa memilih beberapa bahan lalu menekan **Hapus**. Bahan yang masih dipakai dilewati, dan ringkasan akhirnya menyebut berapa yang terhapus dan berapa yang dilewati beserta alasannya.

### 5. Perintah purge

`php artisan inofarm:purge-greenhouse {greenhouse_id*} [--execute]`

- Tanpa `--execute`, perintah hanya mencetak rincian per GH dan per tabel (dry run).
- Dengan `--execute`, perintah meminta pengguna mengetik nama GH untuk setiap GH, lalu menghapus semua isinya dalam satu transaksi per GH, mengikuti urutan FK.
- Menolak berjalan pada GH yang punya penjualan, biaya, aset atau laporan terbit **kecuali** ada flag eksplisit `--include-finance`. Untuk lima GH uji coba saat ini flag itu tidak diperlukan, karena tidak ada data keuangan.
- Menulis audit `purge` untuk setiap entity dan tombstone feed, sehingga HP yang sinkron ikut membuang datanya.
- Tidak tersedia lewat HTTP.

### 6. Eksekusi purge pada data asli

Urutannya:
1. Tes perintah di `inofarm_test` dengan fixture.
2. Backup `inofarm_finance_local`.
3. Dry run untuk lima GH, dan hasilnya ditunjukkan ke pengguna.
4. Setelah pengguna bilang ya, jalankan `--execute`.
5. Cek ulang bahwa hanya GH1 dan GH2 yang tersisa, orphan FK nol, dan kas Beranda tidak berubah.

| GH | id |
|---|---|
| UJI Pemulihan WR 09 Nov | `81c1a78d-63c1-4d97-9eda-ee3a574dcecc` |
| GH3 | `cf10859e-524f-48d6-9040-98fa8f049bd6` |
| Gh4 | `deee894f-0557-488e-b941-15d84835bfc7` |
| GH5 | `00a36016-2a63-42ce-b979-8b3cc447d8ac` |
| GH UJI AUDIT | `1b961a34-f2ba-46d5-b687-54bced9ab5c4` |

### 7. Ikon mata dihapus

Hapus `FinanceVisibilityPreference` beserta tombol `finance-eye` di `FinanceOverviewScreen.kt`. Bagian biaya nyata selalu dirender, dan `managerRecordChoices` selalu menyertakan Catat pengeluaran (`FinanceRoot.kt:859`). Kunci preferensi lama di `inofarm_display` boleh dibiarkan.

### 8. Satuan penyemprotan mL / L / gram

- Android (`EntryForm.kt` sekitar baris 303): `Choice` satuan master diganti `FarmChoiceChips` dengan `NutritionUnits`, dan mengisi `unitName` seperti nutrisi.
- Validasi `ActivityDraft` menerima `unitName in NutritionUnits` untuk SPRAY.
- Server (`ActivityService.php:253`): `unit_name` diterima untuk spray juga, dengan memakai `NutritionCatalog::unit`.
- Server mengubah `unit_name` menjadi `unit_id` master GH lewat `NutritionCatalog::unit` (mencari dulu satuan bernama sama, baru membuat), sehingga yang tersimpan tetap `unit_id`. Pemakaian bahan per musim dan ekspor tetap mengelompokkan per `unit_id`, jadi tidak ada perubahan laporan. Satuan "mL" lama yang dibuat manual akan dipakai ulang karena dicocokkan per nama. *(dijawab dari kode)*
- Catatan semprot lama yang memakai satuan master tetap tampil apa adanya. Koreksi catatan lama menampilkan satuan lama bila bukan salah satu dari tiga satuan itu (lihat "Diserahkan ke builder").

## Diserahkan ke builder

- Bentuk route hapus (`DELETE` atau `POST .../delete`), asalkan konsisten dengan envelope, `FinanceHttpApi` dan OpenAPI.
- Cara menangani `change_feed.greenhouse_id` saat GH dihapus: mengosongkan kolom pada baris lama atau menghapus baris lama GH itu, lalu menulis tombstone GH dengan `greenhouse_id` null untuk audiens pengelola dan pekerja. Pilih yang tidak merusak cursor atau epoch, dan buktikan dengan tes.
- Apa yang terjadi dengan `entity_identities` untuk id yang dihapus (sebaiknya tetap tercatat supaya UUID tidak dipakai ulang).
- Detail tampilan dialog dan pilih-banyak, selama mengikuti gaya Canopy.
- Perilaku koreksi catatan semprot lama yang satuannya bukan mL/L/gram.
- Tes: backend (PHPUnit, termasuk 409 dan tombstone), JVM (validasi semprot, hilangnya ikon mata), UI terfokus di emulator `Inofarm_Botanical_API30`, serta context check dan contract check.
