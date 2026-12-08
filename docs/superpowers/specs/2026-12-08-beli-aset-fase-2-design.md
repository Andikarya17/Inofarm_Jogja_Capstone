# Fase 2: Beli aset dalam satu form, penyusutan otomatis (KF-09)

Tanggal: 8 Desember 2026. Status: disetujui pengguna 8 Desember 2026; langkah berikutnya superpowers:writing-plans. Induk: [alur keuangan satu form](2026-12-08-alur-keuangan-satu-form-design.md) (alur disetujui pengguna 8 Desember 2026; Fase 1 di-merge lewat PR #105, main `7b1da7d`).

## Maksud

KF-09 di proposal: "Aset dan penyusutan teralokasi". Syaratnya: umur > 0, 0 ≤ nilai sisa ≤ harga, dan pembelian tidak dihitung dua kali dengan penyusutannya. Fiturnya sudah ada, tetapi satu aset butuh tiga alat terpisah di "Alat keuangan":
1. "Catat pembayaran aset" (form pembayaran lama, wajib kategori biaya);
2. "Catat perolehan aset" (memilih pembayaran tadi, mengisi nilai sisa dan umur);
3. "Alokasi penyusutan" (setiap musim, mengetik tahun pemakaian, periode, referensi unik, nominal dan dasar).

Fase 2 menggantinya dengan **satu form "Beli aset"**. Penyusutan dibagikan ke musim **otomatis saat musim ditutup**. Sesudah Fase 2 tidak ada lagi bagian layar pengelola yang memakai kategori biaya.

Prinsip induk tetap: angka resmi (lembar biaya standar FC/VC/TC + penjualan) tidak berubah. Aset dan penyusutannya adalah catatan nyata, bukti dan pembanding saja. Baris "Biaya penyusutan" di lembar biaya **tetap diketik** (keputusan pengguna 8 Desember 2026); hitungan aset hanya tampil sebagai pembanding "tercatat".

## Tujuan, bukan tujuan, anti-tujuan

Tujuan:
- Satu aset dicatat sekali: nama, harga, usia pakai, nilai sisa, tanggal beli, greenhouse.
- Penyusutan teralokasi ke musim tanpa diketik pengelola.
- Kategori biaya, "Catat pembayaran aset", "Catat perolehan aset" dan "Alokasi penyusutan" hilang dari layar pengelola.

Bukan tujuan:
- Mengisi baris "Biaya penyusutan" lembar biaya dari aset, atau mengubah TC, laporan, Keuangan musim kebun, salinan beku (ditolak pengguna 8 Desember 2026).
- Daftar aset ala Excel Inofarm (jumlah unit × harga satuan), penggantian aset, kelayakan investasi (Fase 4).
- Mengubah rumus penyusutan tahunan `anniversary-cumulative-half-up-v1` (`DepreciationMath`).

Anti-tujuan:
- Penyusutan dihitung dua kali, atau melebihi harga − nilai sisa.
- Menutup musim gagal atau menjadi lambat karena aset.
- Aset, pembayaran aset atau alokasi penyusutan lama tidak terbaca.

## Batasan

- Migration additive (**28**); backup `inofarm_finance_local` dan izin pengguna sebelum diterapkan; tes hanya `inofarm_test`.
- Kontrak lama tetap diterima: pembayaran `asset_acquisition` berkategori, `assets` dengan `expense_id`, `depreciation-allocations` manual. Hanya UI yang berhenti memakainya.
- Pola Fase 1 dipakai ulang: satu operasi untuk Semua GH (semua atau tidak sama sekali, `entry_batch_id`, `split`, sisa sen ke GH terakhir menurut nama lalu id), pendamping lewat `audits`/`feed` di `MutationLedger`, form pengelola menunggu server (Batal / Simpan → Ringkasan), tanggal sesudah hari ini ditolak.
- UI: `impeccable` + `antislop`; bagian layar yang tidak disebut berubah tidak boleh berubah; emulator `Inofarm_Botanical_API30`.

## Pendekatan

| | Cara | Untung | Rugi |
|---|---|---|---|
| **A (dipilih)** | Satu operasi baru membuat pembayaran aset (tanpa kategori) + aset per GH sekaligus; penyusutan dibuat server saat musim ditutup | Satu form, tidak ada langkah penyusutan; memakai tabel dan rumus yang ada | Migration 28 (bentuk pembayaran aset tanpa kategori, penanda otomatis); kait ke tutup/buka musim |
| B | Seperti A, tetapi penyusutan dihitung saat dibaca, tanpa baris `depreciation_allocations` | Tanpa kait ke tutup musim | KF-09 "teralokasi" tidak punya catatan; angka bisa bergeser bila aset dikoreksi sesudah musim selesai |
| C | Form gabungan di Android yang mengirim tiga operasi lama berurutan | Backend hampir tidak berubah | Bisa setengah tersimpan; tetap butuh kategori; penyusutan tetap manual |

A sesuai alur yang disetujui ("penyusutan otomatis per musim saat musim ditutup") dan menjaga KF-09 punya catatan alokasi yang beku per musim.

## Desain

### Yang dilihat pengelola

Catat → **Uang keluar** sekarang menawarkan dua pilihan (sheet kecil, gaya sama dengan sheet Catat): **Belanja/biaya** (form Fase 1, tidak berubah) dan **Beli aset**.

```
┌ Catat aset ────────────────────────────────┐
│ Greenhouse   [GH1] [GH2] [Semua GH]        │
│ Nama aset    ________  (mis. Mesin diesel)  │
│ Harga        Rp ________                    │
│ Usia pakai   __ tahun                       │
│ Nilai sisa   Rp ________  (boleh 0)         │
│   Penyusutan kira-kira Rp…/musim per GH     │
│ Tanggal beli 08/12/2026   Jam 10.00         │
│ Catatan      ________ (opsional)            │
│                         [Batal] [Simpan]    │
└─────────────────────────────────────────────┘
→ Ringkasan (Ubah / Simpan) → sukses
→ bila lampiran dikonfigurasi: "Tambah foto nota" pada detail catatan, seperti belanja
```

- **Greenhouse:** semua GH **aktif** (tidak harus ikut musim berjalan; aset sering dibeli sebelum musim). **Semua GH** muncul bila ada ≥2 GH aktif.
- **Semua GH:** harga dan nilai sisa dibagi rata per GH (sisa sen ke GH terakhir), satu aset per GH dengan nama yang sama. Ringkasan menampilkan pembagiannya.
- **Nilai sisa:** wajib diisi, boleh 0; tidak ada nilai bawaan (aturan lama: tanpa default produksi). Teks bantu: "Nilai jual perkiraan saat usia pakai habis."
- **Penyusutan kira-kira per musim:** dihitung di form = (harga − nilai sisa) ÷ usia ÷ 4, per GH, hanya sebagai keterangan.
- Tanggal beli = tanggal mulai pakai (`in_service_date`); jam hanya untuk `paid_at`.

Detail catatan aset menampilkan: nama, harga, nilai sisa, usia, tanggal beli, greenhouse, dan daftar **"Penyusutan per musim"** (nama musim, nominal, status). Koreksi dan batal dari detail.

### Yang dilakukan server: catat aset

Operasi baru `asset_purchase` (nama endpoint dan entity wire diserahkan ke pembuat; disarankan `POST assets` dengan payload bentuk baru, seperti belanja memakai `POST expenses`). Satu operasi, satu transaksi ledger, per GH:
- satu pembayaran `payment_kind = 'asset_acquisition'`, `amount` = bagian harga GH itu, **tanpa kategori**, `allocated_amount = 0`, `entry_batch_id` bila Semua GH;
- satu aset: `expense_id` = pembayaran itu, `cost` = bagian harga, `residual` = bagian nilai sisa, `life_years`, `in_service_date`, `usage_basis` = "Otomatis: dibeli lewat Catat aset", `formula_version` yang ada, `entry_batch_id`, `origin = 'auto'`.

Validasi: GH aktif dan dalam akses; nama tidak kosong ≤150; harga > 0; 0 ≤ nilai sisa ≤ harga (per GH sesudah dibagi); usia 1–100 tahun; tanggal beli tidak sesudah hari ini; Semua GH = persis semua GH aktif (bila berubah: `members_changed`, "Daftar greenhouse berubah. Muat ulang form."); bagian harga per GH > 0.

### Yang dilakukan server: penyusutan otomatis

Saat **musim anggota sebuah GH berubah menjadi tertutup** (lewat tutup musim kebun, `FarmSeasonService::setMemberStatus`, maupun tutup musim lama per GH di `MasterService`), dalam transaksi yang sama dan **sebelum** status musim diubah, server membuat satu alokasi penyusutan untuk setiap aset **aktif** GH itu yang:
- `in_service_date` ≤ tanggal tutup (WIB), dan
- masih punya sisa nilai: jumlah alokasi aktif < harga − nilai sisa.

Ini berlaku untuk aset baru **dan** aset lama yang dicatat manual, karena menu alokasi manual dihapus.

Berlaku untuk semua anggota yang ditutup, termasuk GH yang sudah nonaktif (sama dengan aturan "musim selesai utuh"). Aset yang sudah punya alokasi **manual** aktif untuk musim anggota yang sama dilewati, supaya satu musim tidak disusutkan dua kali.

Rumus per aset per musim:
- **Tahun pemakaian** = tahun aset (hitungan ulang tahun dari `in_service_date`, `DepreciationMath::year`) yang memuat tanggal tutup. Bila tanggal tutup sudah melewati umur aset, tidak dibuat baris.
- **Nominal** = anggaran tahun itu ÷ 4 musim, HALF_UP ke sen, lalu dibatasi sisa anggaran tahun itu dan sisa nilai aset (aturan `depreciation_exceeds_budget` dan CHECK `amount <= year_budget` yang ada). Bila hasilnya 0, tidak dibuat baris. Akibatnya: bila dalam satu tahun aset kurang dari 4 musim ditutup, sisa anggaran tahun itu tidak dialokasikan, sehingga total penyusutan bisa di bawah harga − nilai sisa. Ini disengaja (pembanding saja, aturan anggaran tahunan yang ada tetap utuh).
- **Periode** = [lebih akhir dari: tanggal mulai musim anggota, awal tahun pemakaian, `in_service_date`; lebih awal dari: tanggal tutup, akhir tahun pemakaian). Bila panjangnya 0 hari, akhir periode = awal + 1 hari. Satu GH hanya punya satu musim berjalan, jadi periode antar-musim tidak bertumpuk dan kunci unik `asset_id + period_start + period_end` aman.
- `usage_reference` = id musim anggota; `allocation_basis` = "Otomatis: tutup <nama musim>"; `origin = 'auto'`.
- Baris baru dan perubahannya ikut dicatat di audit dan feed (audiens pengelola) milik operasi tutup/buka musim, lewat `audits`/`feed` di `MutationLedger`.

**Dibuka kembali:** saat musim anggota dibuka lagi, alokasi otomatis untuk musim itu dibatalkan (`record_state = 'cancelled'`) dalam transaksi buka. **Ditutup lagi:** baris yang sama (kunci unik `asset_id + usage_reference`) diaktifkan kembali dengan nominal dan periode yang dihitung ulang, versi naik; tidak membuat baris baru.

Alokasi otomatis tidak bisa diubah atau dibatalkan lewat API alokasi manual (pola Fase 1: "ikut musimnya").

Angka 4 musim per tahun adalah konstanta dari Excel Inofarm (sewa Rp22 jt ÷ 5 tahun ÷ 80 = 4 GH × 4 musim × 5 tahun), disimpan sebagai satu konstanta bernama di backend, bukan pengaturan di layar.

### Koreksi dan batal aset

- **Selalu boleh:** nama dan catatan.
- **Hanya sebelum ada penyusutan aktif:** harga, nilai sisa, usia, tanggal beli (aturan `asset_in_use` yang ada). Pembayaran ikut berubah dalam operasi yang sama. Bila sudah ada penyusutan, form menguncinya dengan keterangan "Sudah disusutkan di <musim>. Untuk mengubah harga, buka kembali musim itu."
- **GH tidak bisa dipindah.**
- **Batal:** hanya bila tidak ada penyusutan aktif; membatalkan aset lalu pembayarannya dalam satu operasi. Untuk Semua GH: "Batalkan semua GH" (semua atau tidak sama sekali) atau hanya GH ini.

### Pembanding di lembar biaya

Baris "Biaya penyusutan" di Biaya standar mendapat teks "tercatat rata-rata per GH Rp…" seperti baris lain di Fase 1: jumlah alokasi penyusutan aktif (otomatis dan manual) ke musim anggota musim kebun itu ÷ jumlah GH yang dihitung (aturan Keuangan: berjalan = GH aktif, selesai = semua anggota). Pembelian aset tidak dijumlahkan di baris mana pun. Angka standar, TC dan Keuangan tidak berubah.

### Yang dihapus dari layar pengelola

- Di Alat keuangan: "Catat pembayaran aset", "Catat perolehan aset", "Alokasi penyusutan".
- Di Kelola (pengaturan GH): baris "Kategori biaya"; pintasan "Tambah kategori biaya".
- Form pembayaran lama tidak lagi bisa membuat catatan baru; tetap membuka koreksi pembayaran berkategori lama.
- Riwayat biaya nyata tetap menampilkan aset dan alokasi penyusutan (lama dan otomatis) sebagai riwayat.

API, tabel dan data lama tetap.

### Migration 28 (bentuk diserahkan ke pembuat)

- `expenses`: CHECK `expense_source_shape` diperluas agar pembayaran `asset_acquisition` boleh tanpa kategori dan tanpa baris lembar, hanya bila dibuat lewat Catat aset (penanda dipilih pembuat).
- `assets`: `entry_batch_id` (nullable, indeks), `origin` (`manual`/`auto`, bawaan `manual`).
- `depreciation_allocations`: `origin` (`manual`/`auto`, bawaan `manual`).
- Additive; baris lama tidak berubah; `down()` menolak bila sudah ada data bentuk baru.

## Bukti yang dibutuhkan

- Backend: catat aset satu GH dan Semua GH (pembagian, sisa sen, gagal satu = tidak ada yang tersimpan, replay), validasi nilai sisa/usia/tanggal; tutup musim kebun membuat penyusutan untuk aset aktif per GH dengan nominal = anggaran tahun ÷ 4 dan batas sisa; aset dibeli sesudah tanggal tutup dilewati; tutup musim lama per GH sama; buka kembali membatalkan, tutup lagi mengaktifkan baris yang sama; total penyusutan tidak pernah melebihi harga − nilai sisa (uji beberapa musim sampai umur habis, termasuk tahun dengan 3 dan 5 musim); tutup sesudah umur habis tidak membuat baris; aset dengan alokasi manual untuk musim yang sama dilewati; aset lama manual ikut disusutkan tanpa melebihi anggaran; koreksi/batal terkunci sesudah ada penyusutan; alokasi otomatis ditolak lewat API manual; TC, laporan, salinan beku dan Keuangan tidak berubah; kontrak lama tetap lulus.
- Kontrak: `ASSETS.md`, schema, fixture, OpenAPI; checker kontrak lulus.
- Android: JVM untuk draf, pembagian, kira-kira per musim; emulator terhadap Laravel nyata + `inofarm_test` (catat aset, tutup musim, lihat penyusutan di detail aset dan "tercatat" di lembar biaya, buka kembali); angka layar = SQL.
- Perbarui instrumentasi yang memakai alat lama (`FinanceEntryUiTest`, `FinanceBackendDeviceTest`) termasuk sisa dari Fase 1.
- Migration 28 ke `inofarm_finance_local` hanya dengan backup dan izin pengguna.

## Diputuskan oleh saya (bisa dikoreksi)

- Semua GH untuk aset = semua GH aktif, tidak harus ikut musim berjalan.
- Nilai sisa wajib diketik, tanpa bawaan 20%.
- Penyusutan dibuat saat **tutup musim**, juga untuk aset lama yang dicatat manual.
- Satu musim = seperempat anggaran tahun aset, apa pun panjang musimnya, sama dengan Excel Inofarm (penyusutan per tahun ÷ 4).
- Sisa anggaran tahun yang kurang dari 4 musim tidak dikejar di tahun berikutnya, dan tidak ada penyusutan sesudah umur aset habis.
- Aset dengan alokasi manual untuk musim yang sama dilewati.
- GH nonaktif yang ikut ditutup tetap mendapat penyusutan.
- Usia pakai maksimal 100 tahun di form baru (API lama tetap 1–1000).

## Diserahkan ke pembuat

- Nama operasi/entity wire dan bentuk tepat migration 28.
- Letak kait penyusutan di `FarmSeasonService` dan `MasterService` (satu service bersama disarankan).
- Cara menampilkan daftar "Penyusutan per musim" di detail aset dengan komponen yang ada.
