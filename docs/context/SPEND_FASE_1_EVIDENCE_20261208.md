# Bukti Fase 1 belanja/biaya, 8 Desember 2026

Branch `alur-keuangan-satu-form` (dari `main` `8f91493`), worktree `D:/Semester 7/Capstone 2/inofarm-keuangan`. Spec: [alur keuangan satu form](../superpowers/specs/2026-12-08-alur-keuangan-satu-form-design.md). Rencana: [Fase 1 belanja/biaya](../superpowers/plans/2026-12-08-belanja-biaya-fase-1.md), 13 task.

## Yang berubah

- Pengelola mencatat belanja dari baris lembar biaya standar musim kebun (atau "Lainnya" dengan nama dan Biaya tetap/variabel). Satu belanja langsung menjadi satu pembayaran dan satu alokasi otomatis ke musim berjalan GH itu (`origin = 'auto'`, basis `Otomatis: <nama>`), dalam satu transaksi.
- "Semua GH" membuat satu pembayaran per GH aktif anggota musim, dibagi rata; sisa sen masuk ke GH terakhir menurut nama lalu id.
- Koreksi dan batal belanja ikut mengubah alokasinya. "Batalkan semua GH" membatalkan seluruh baris satu `entry_batch_id`.
- Lembar biaya menampilkan belanja tercatat rata-rata per GH (`recorded`) sebagai pembanding. Angka resmi FC/VC/TC, laporan, hash sumber, salinan beku dan Keuangan musim kebun tidak berubah.
- Android: Catat → Uang keluar membuka form Belanja (Batal / Simpan → Ringkasan). Alat keuangan tidak lagi punya "Alokasikan biaya ke musim"; ada "Catat pembayaran aset". Detail belanja menampilkan Untuk apa, Jenis dan Musim.
- Migration 27 (additive): `expenses.cost_line_id`, `cost_line_name`, `cost_class`, `farm_season_id`, `entry_batch_id`; `category_*` nullable dengan CHECK bentuk sumber; `cost_allocations.origin`.
- Kontrak lama tetap diterima: pembayaran dengan `category_id` + `payment_kind` dan alokasi manual lewat `cost-allocations`.

## Pemeriksaan otomatis (baru, 8 Desember 2026)

| Pemeriksaan | Hasil |
|---|---|
| `./scripts/test-backend.ps1` | guard 4 tes / 12 assertion, backend **478 tes / 13.131 assertion** lulus (sebelumnya 433) |
| `./scripts/build-android.ps1` pada `56304f0` | APK debug, **368 tes JVM** lulus (sebelumnya 346), lint 0 error, 19 warning |
| `check-finance-contracts.py` | lulus, termasuk "Expense spend envelope, cost line xor typed line, batch split and whole_batch cancel" |
| `check-finance-context.py` | **gagal, bukan dari branch ini**: `docs/context/README.md` dan `RECORDING_REWORK_DESIGN_20261117.md` merujuk empat dokumen yang di folder utama hanya ada sebagai file untracked |

## Emulator terhadap Laravel nyata dan `inofarm_test`

Emulator `Inofarm_Botanical_API30`, mode terang, APK `56304f0`. Laravel dari `backend/` worktree dengan `DB_DATABASE=inofarm_test`. Data sintetis dari [`scripts/spend-device-fixture.php`](../../scripts/spend-device-fixture.php): satu pengelola, GH A dan B dalam "Musim belanja", GH C tanpa musim, lembar biaya terisi (FC 3.500.000, VC 1.500.000 per GH). Fixture dihapus sesudah uji (`change_feed` sisa 0).

| Skenario | Layar | SQL (`expenses`, `cost_allocations`) |
|---|---|---|
| Belanja satu GH, baris Benih Rp750.000, GH A | Ringkasan: Benih · Biaya variabel, masuk ke Musim belanja | 1 expense VC 750000.00, `category_id` null; 1 alokasi 750000.00 `Otomatis: Benih`, `auto` |
| Lainnya "Perbaikan pompa", Biaya tetap, Rp425.000, GH B | Ringkasan: Perbaikan pompa · Biaya tetap | expense FC 425000.00, `cost_line_id` null; alokasi `Otomatis: Perbaikan pompa` |
| Semua GH, Nutrisi AB Mix Rp100.000,01 | Pembagian: GH A Rp50.000, GH B Rp50.000,01 | 2 expense satu `entry_batch_id`: A 50000.00, B 50000.01; jumlah = nominal |
| Tanggal 9 Des 2026 (besok) | "Tanggal belanja tidak boleh sesudah hari ini." dan bar galat; tidak terkirim | tidak ada baris baru |
| GH tanpa musim berjalan (GH C) | GH C tidak ditawarkan; pilihan hanya GH A, GH B, Semua GH | penolakan server teruji PHPUnit (`no_running_season`) |
| Koreksi Benih menjadi Rp800.000 | Ringkasan Rp800.000 | expense versi 2 800000.00, alokasi versi 2 800000.00 |
| Batalkan semua GH (dari baris GH A) | Dialog "Batalkan semua GH" / "Hanya GH ini"; kedua baris "Dibatalkan" | kedua expense `cancelled` versi 2, `allocated_amount` 0; kedua alokasi `cancelled` |
| Biaya standar | "tercatat rata-rata per GH Rp50.000,01" (AB Mix, sebelum batal), "Rp375.000" (Benih), "Belanja lain tercatat rata-rata per GH Rp212.500" | (100000.01 ÷ 2 HALF_UP, 750000 ÷ 2, 425000 ÷ 2) |
| Keuangan musim kebun | TC Rp10.000.000, FC Rp7.000.000, VC Rp3.000.000 sebelum dan sesudah semua belanja | `season_cost_lines` tidak berubah; versi lembar 3 berasal dari pembuatan fixture |
| Detail belanja | Untuk apa, Jenis, Musim; tanpa kartu saldo dan "Kategori saat diterima"; "Tambah foto nota" tidak tampil (policy lampiran belum `configured`) | — |
| Alat keuangan | "Catat pembayaran aset" ada, "Alokasikan biaya ke musim" tidak ada | — |

Total alokasi aktif akhir: GH A 800000.00, GH B 425000.00.

## Migration 27 di `inofarm_finance_local` (8 Desember 2026, atas izin pengguna)

- Sebelum: 62 tabel, 31 migration, hanya `2026_12_08_000027_spend_from_cost_sheet` yang tertunda; `expenses` 9 baris, `cost_allocations` 3 baris. Jumlah baris dan `CHECKSUM TABLE` semua tabel direkam.
- Backup `scripts/backup-mysql.ps1` ke `D:/Semester 7/Capstone 2/inofarm-backup/migration-27-20261208/inofarm_finance_local-20261208-205108.sql` (di luar repo, penanda `-- Dump completed` ada), SHA-256 `4f60f8e01ce540e1dae1c6729a05783d73130fe9b9a97e04f5f0a8c7bc0f428f`.
- `php artisan migrate` dari `backend/` worktree: migration 27 DONE (623 ms); `migrate:status --pending=1` → tidak ada yang tertunda. Sesudah: 62 tabel, 32 migration.
- Jumlah baris semua tabel sama kecuali `migrations` (+1). Checksum hanya berubah di `expenses`, `cost_allocations` (kolom baru) dan `migrations`.
- Kolom lama `expenses` dan `cost_allocations` dibandingkan per baris dengan isi backup (dimuat sebagai tabel sementara `verify27_*` di `inofarm_test` dengan `TIME_ZONE='+00:00'` seperti dump, lalu dihapus): 9/9 dan 3/3 baris identik di semua kolom lama, tidak ada baris hilang. Kolom baru kosong; ketiga alokasi lama `origin = 'manual'`.
- Struktur: `category_id`/`category_name`/`category_version` nullable, `category_name` tetap 150 karakter; CHECK `expense_source_shape` dan `cost_allocation_origin` ada.
- Belum: belanja nyata dicatat dari aplikasi pada data asli, dan restore backup ini belum diuji.

## Perbaikan dari review akhir (`be62138`, sesudah uji emulator di atas)

- Tombol "Catat pembayaran" di layar Biaya nyata kini membuka form Belanja (sama dengan Catat → Uang keluar). Form lama hanya untuk pembelian aset pada catatan baru, termasuk draf baru yang dibuka ulang; koreksi pembayaran kategori lama tetap memakai form lama. Dicek di emulator: "Catat pembayaran" dengan GH A terpilih membuka "Catat belanja" dengan GH A terpilih; "Catat pembayaran aset" menampilkan "Jenis pembayaran: Pembelian aset" tanpa pilihan Operasi.
- `entry_batch_id` hanya diterima bersama `split` dan ditolak bila sudah dipakai (422), replay operasi yang sama tetap 201.
- Belanja pada baris yang kemudian dihapus dari lembar masuk ke `recorded.other`.
- Belanja baru yang ditolak server (`members_changed`, `season_closed`, `no_running_season`) dibuka kembali tanpa terkunci sehingga bisa diperbaiki.
- Sesudah perbaikan: backend **481 tes / 13.166 assertion**, JVM **369**, lint 0 error, checker kontrak lulus.
- Instrumentasi yang memakai `expense-new` untuk mengisi form operasi lama (`FinanceEntryUiTest` sekitar baris 998 dan helper `financialForm()`, `FinanceBackendDeviceTest.queueFinancialPaymentWithBackendOffline`) kini mendarat di form Belanja dan perlu diperbarui; belum dijalankan.

## Temuan selama uji

- `php artisan serve` membuang variabel lingkungan yang juga ada di `.env` (Laravel hanya meneruskan daftar tertentu ke proses anak), sehingga `DB_DATABASE=inofarm_test` di depan `artisan serve` **tidak** berlaku dan server membaca `.env` (`inofarm_finance_local`). Ini terjadi sekali selama uji ini. Permintaan yang masuk hanya baca dari sesi lama aplikasi (sudah kedaluwarsa), satu logout dan dua login gagal; token terakhir dipakai 7 Desember, tidak ada data yang ditulis (dicek baca-saja). Server kemudian dijalankan dengan `php -S ... server.php` langsung, dan login akun fixture (hanya ada di `inofarm_test`) membuktikan koneksinya. Untuk uji berikutnya: jangan memakai `artisan serve` dengan override env; pakai `--env=testing` dengan `.env.testing` atau `php -S` langsung, lalu buktikan database dengan login akun fixture.
- "Belanja lain tercatat" selalu tampil di kartu Biaya variabel, padahal belanja Lainnya bisa Biaya tetap (di uji ini Perbaikan pompa FC). Mengikuti rencana Task 12; server `recorded.other` tidak memisahkan kelas.
- Pesan "Catatan dibatalkan." sesudah batal tampil dengan warna bar galat (merah). Perilaku layar Riwayat keuangan yang sudah ada sebelumnya.
- Daftar Pembayaran menampilkan judul "Pengeluaran" untuk belanja, bukan nama barisnya.

## Batas

- Belum ponsel fisik, TalkBack, mode gelap, font besar.
- "Hanya GH ini", koreksi baris yang sudah dihapus dari lembar, dan antrean offline belanja hanya teruji JVM/PHPUnit, tidak di emulator.
- Migration 27 sudah di `inofarm_finance_local` (bagian di atas); restore backupnya belum diuji.
- Temuan kecil yang ditunda tercatat di bagian PR branch ini.
