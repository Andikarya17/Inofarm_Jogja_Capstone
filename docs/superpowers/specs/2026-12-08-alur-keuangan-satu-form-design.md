# Alur keuangan satu form per kejadian (KF-07 sampai KF-11)

Tanggal: 8 Desember 2026. Status: alur disetujui pengguna; Fase 1 siap direncanakan (langkah berikutnya: superpowers:writing-plans).

## Maksud

Pengguna dan Inofarm hanya membutuhkan dua angka resmi: biaya standar FC/VC/TC per musim kebun yang berlaku utuh untuk setiap GH (FC+VC Rp6 jt → tiap GH Rp6 jt), dan penjualan hasil panen. Keduanya sudah berjalan dan **tidak diubah**. Proposal tetap memuat KF-07 (pengeluaran, bukti, kategori, alokasi), KF-09 (aset dan penyusutan teralokasi), KF-10 (evaluasi musim) dan KF-11 (investasi tahunan), jadi fitur itu dipertahankan. Masalahnya ada pada cara pakai: satu kejadian butuh 2–3 langkah terpisah (kategori di Kelola → pembayaran → alokasi; pembayaran aset → aset → alokasi penyusutan), menu tersebar di sheet "Alat keuangan", dan dropdown kategori biaya per GH hampir kosong (hanya "Audit 18 Nov").

Prinsip yang disetujui pengguna ("Ya, pakai ini", 8 Desember 2026):

1. **Dua lapis yang tidak dicampur.** Angka resmi (lembar biaya standar + penjualan) menentukan semua angka keuangan di layar. Catatan nyata (uang keluar, aset) adalah bukti dan pembanding, tidak pernah mengubah TC. Ini sama dengan aturan sekarang (`reference_only` di `SeasonReportSources`).
2. **Satu kejadian, satu form.** Sisanya (kategori, musim, alokasi, penyusutan) dikerjakan aplikasi.

## Alur akhir

```
Catat ─┬─ Kegiatan
       ├─ Panen
       ├─ Penjualan                         (KF-08, tidak berubah)
       └─ Uang keluar ─┬─ Belanja/biaya     (KF-07)  ← Fase 1
                       └─ Beli aset         (KF-09)  ← Fase 2

Keuangan ─┬─ per musim kebun: Biaya musim (FC/VC/TC) · Penjualan · Uang keluar · Laporan musim (KF-10, Fase 3)
          └─ Kebun: Kelayakan investasi per tahun (KF-11, Fase 4)
```

Urutan disetujui: Fase 1 Belanja/biaya → Fase 2 Beli aset → Fase 3 Laporan musim → Fase 4 Kelayakan investasi → Fase 5 rapikan tab Keuangan. **Spec ini merinci Fase 1 sampai siap direncanakan.** Fase 2–5 dicatat sebagai arah yang disetujui dan diberi spec sendiri sebelum dikerjakan.

## Tujuan, bukan tujuan, anti-tujuan

Tujuan:
- Pengelola mencatat satu belanja dalam satu form tanpa membuka Kelola dan tanpa langkah alokasi.
- Kategori, FC/VC dan musim berasal dari lembar biaya musim, sama di semua GH.
- KF-07 tetap terpenuhi: ada bukti (bila lampiran dikonfigurasi), kategori, dan alokasi yang tidak melebihi sumber.

Bukan tujuan:
- Mengubah lembar biaya standar, rumus TC, penjualan, aturan uang musim kebun, atau Keuangan per musim kebun.
- Menghitung TC dari pengeluaran nyata.
- Membuat daftar aset ala Excel, NPV/IRR/PP RILL per GH-musim, atau penyusutan otomatis ke baris "Biaya penyusutan" (ditolak pengguna 8 Desember 2026).
- Menampilkan laba, R/C, B/C atau BEP (tetap dihapus, keputusan pengguna 8 Desember 2026).

Anti-tujuan (gagal walau jalan):
- Angka TC, penjualan atau Keuangan musim kebun berubah karena belanja dicatat.
- Pengelola harus mengerti "alokasi" atau "kategori" untuk mencatat belanja.
- Data lama (kategori, pembayaran, alokasi manual) tidak terbaca atau hilang.

## Batasan

- Migration additive saja (berikutnya **27**); backup `inofarm_finance_local` sebelum migrate; tes hanya di `inofarm_test`.
- Kontrak lama tetap diterima: pembayaran dengan `category_id` dan API `cost-allocations` tetap jalan (klien lama, histori, tes). Hanya UI yang berhenti memakainya.
- Form pengelola menunggu server saat Simpan (`ManagerDelivery`), alur Batal / Simpan → Ringkasan, tanggal sesudah hari ini ditolak.
- UI mengikuti skill `impeccable` + `antislop`; bagian layar yang tidak disebut berubah tidak boleh berubah; emulator `Inofarm_Botanical_API30`.
- Lampiran (`record_attachments`) sudah mendukung pemilik `expense` dengan audiens pengelola, tetapi kebijakan lampiran belum dikonfigurasi di laptop (`FINANCE_ATTACHMENT_*` tidak ada di `.env`), sehingga foto nota hanya tampil bila `attachments/policy` menyatakan `configured`.

## Pendekatan (Fase 1)

| | Cara | Untung | Rugi |
|---|---|---|---|
| **A (dipilih)** | Pembayaran menyimpan salinan baris biaya (nama + FC/VC); server membuat alokasinya sendiri ke musim GH itu dalam transaksi yang sama | KF-07 utuh; satu form; kontrak lama tetap | Migration 27; batal/koreksi pembayaran harus ikut mengubah alokasinya; menggantikan keputusan Q02 (lihat Pertanyaan terbuka) |
| B | Pembayaran menyimpan baris biaya dan musim, tanpa alokasi | Paling sederhana | Bagian "alokasi" KF-07 kosong untuk data baru, perlu persetujuan dosen |
| C | Master kategori tetap, 7 baris diisi ke tiap GH + tombol Tambah | Backend hampir tidak berubah | Daftar per GH tetap bisa berbeda, tidak terhubung ke lembar biaya; masalah lama tetap |

Pengguna menyetujui alur yang memuat alokasi otomatis, yaitu cara A.

## Desain Fase 1: Belanja/biaya

### Yang dilihat pengelola

Catat → **Uang keluar** → pilih **Belanja/biaya** (pilihan kedua, **Beli aset**, baru muncul di Fase 2; sampai saat itu Uang keluar langsung membuka form belanja).

```
┌ Catat belanja ────────────────────────────┐
│ Greenhouse   [GH1] [GH2] [Semua GH]        │
│ Musim        Musim 1 (otomatis, dari GH)   │
│ Untuk apa    [Sewa tanah] [Tenaga kerja]   │
│              [AB Mix] [Benih] … [Lainnya]  │
│   (Lainnya)  Nama: ________                │
│              [Biaya tetap] [Biaya variabel]│
│ Nominal      Rp ________                   │
│ Tanggal      08/12/2026   Jam 10.00        │
│ Catatan      ________ (opsional)           │
│                         [Batal] [Simpan]   │
└────────────────────────────────────────────┘
→ Ringkasan (Ubah / Simpan) → sukses
→ bila lampiran dikonfigurasi: "Tambah foto nota" (opsional) pada detail catatan
```

- **Greenhouse:** hanya GH aktif yang menjadi anggota musim kebun **berjalan**. GH tanpa musim berjalan tidak ditawarkan; bila tidak ada sama sekali, form menampilkan keadaan kosong "Mulai musim dulu" yang membuka halaman musim.
- **Semua GH:** muncul bila ada ≥2 GH yang memenuhi syarat dan semuanya anggota musim kebun berjalan yang **sama**. Bila ada dua musim kebun berjalan, pengelola memilih musim dulu (chip musim muncul di atas GH), lalu Semua GH berarti semua anggota aktif musim itu.
- **Untuk apa:** baris aktif lembar biaya standar musim kebun itu (7 baris wajib + baris tambahan), urut seperti di lembar, ditambah **Lainnya**. Lainnya membuka isian nama (wajib, ≤150 karakter) dan pilihan Biaya tetap/Biaya variabel (bawaan variabel). Baris "Biaya penyusutan" tidak ditawarkan (penyusutan bukan belanja; asetnya lewat Beli aset di Fase 2).
- **Nominal:** Rp positif, aturan desimal dan pemisah ribuan seperti form lain; untuk Semua GH, Ringkasan menampilkan pembagian per GH.
- Teks "sebagai rujukan" pada jenis pembayaran sekarang diganti satu kalimat di bawah judul: belanja ini tercatat sebagai bukti dan pembanding, tidak mengubah biaya musim.

### Yang dilakukan server

- **Semua atau tidak sama sekali.** Belanja satu GH = satu pembayaran. Semua GH = satu operasi yang membuat satu pembayaran per GH dengan `entry_batch_id` yang sama, dalam satu transaksi ledger: bila satu GH ditolak (musim tertutup, GH nonaktif, konflik), tidak ada yang tersimpan dan pengelola melihat alasannya. Pengelola mengetik satu angka, jadi tidak boleh ada batch setengah tersimpan. Nominal dibagi rata dalam sen oleh server; sisa sen masuk ke GH terakhir menurut urutan nama GH, sehingga jumlah baris = nominal yang diketik. Ringkasan di klien menampilkan pembagian yang sama.
- **Tanggal:** `paid_at` tidak boleh di masa depan dan tidak dibatasi tanggal mulai musim (benih sering dibeli sebelum semai). Belanja selalu masuk ke musim berjalan GH itu; Ringkasan menyebutnya ("Masuk ke Musim 2"). Belanja untuk musim yang sudah ditutup memerlukan buka kembali musim, seperti aturan yang ada.
- **Payload baru pembayaran operasi** (bentuk lama tetap diterima): `greenhouse_id`, `cost_line_id` (UUID baris lembar) **atau** `cost_line_name` + `cost_class` (untuk Lainnya), `paid_at`, `amount`, `notes`, `entry_batch_id` (opsional). `category_id` tidak dikirim.
- **Validasi:** GH aktif dan anggota musim kebun berjalan; baris lembar milik lembar musim kebun itu dan aktif; Lainnya: nama tidak kosong ≤150, `cost_class` FC/VC; `paid_at` tidak di masa depan. Musim anggota harus terbuka (aturan `openSeason` yang ada).
- **Penyimpanan:** pembayaran menyimpan salinan `cost_line_name`, `cost_class`, `cost_line_id` (nullable, null untuk Lainnya), `farm_season_id`, `entry_batch_id`. Dalam transaksi dan entri ledger yang sama, server membuat **satu alokasi** penuh (`amount` = nominal) ke musim anggota GH itu, `cost_class` dari baris, `allocation_basis` = "Otomatis: <nama baris>", dan menandai alokasi itu otomatis (kolom `origin = 'auto'`, lama = `'manual'`). `allocated_amount` pembayaran = nominal. Audit, receipt dan feed untuk pembayaran dan alokasi ditulis seperti biasa.
- **Koreksi pembayaran baru:** nominal, tanggal, catatan dan "Untuk apa" boleh diubah selama musim terbuka; alokasi otomatisnya ikut diperbarui (versi naik). GH tidak bisa dipindah (batalkan lalu catat ulang). Koreksi satu baris batch hanya mengubah baris itu.
- **Batal pembayaran baru:** membatalkan alokasi otomatisnya dalam transaksi yang sama, lalu pembayaran. Aturan "tidak bisa batal selama ada alokasi aktif" tetap berlaku untuk alokasi **manual**. Membatalkan dari detail catatan batch menawarkan "Batalkan semua GH" sebagai satu operasi (semua atau tidak sama sekali) atau hanya GH ini.
- **Data lama:** pembayaran berkategori dan alokasi manual tetap terbaca dan tetap bisa dibatalkan seperti sekarang. Detail lama menampilkan nama kategori.

### Pembanding di lembar biaya

Di layar Biaya standar (`StandardCostScreen`), angka standar berlaku per GH, jadi pembandingnya juga per GH: setiap baris menampilkan teks kecil **"tercatat rata-rata per GH Rp…"** = jumlah alokasi otomatis aktif untuk baris itu di musim kebun tersebut ÷ jumlah GH yang dihitung. GH yang dihitung mengikuti aturan Keuangan: musim berjalan hanya GH aktif, musim selesai semua anggota. Baris dicocokkan lewat `cost_line_id`; Lainnya dikumpulkan di satu baris "Belanja lain". Angka standar, total FC/VC/TC dan Keuangan tidak berubah. Bila belum ada belanja, teks tidak tampil.

### Yang dihapus dari layar pengelola (Fase 1)

- Form "Catat pembayaran" lama untuk belanja operasi (dari Catat → Uang keluar).
- "Alokasikan biaya ke musim" di Alat keuangan.

Sampai Fase 2, **pembelian aset tetap memakai form lama** di Alat keuangan ("Catat perolehan aset"), dan server masih mewajibkan kategori untuk pembayaran aset. Karena itu baris "Kategori biaya" di Kelola dan pintasan "Tambah kategori biaya" **tetap ada** sampai Fase 2, dan dropdown kategori hanya tampil di form pembelian aset. Keduanya dihapus di Fase 2 bersama form lama.

API, tabel dan riwayat tetap ada.

### Data uji

Kategori "Audit 18 Nov"/"audit 18 nov" tidak dihapus. Pembayaran uji Rp10.000 (GH2, "Uji audit 18 Nov") hanya dibatalkan bila pengguna mengizinkan, setelah backup, sebagai langkah terpisah.

### Bukti yang dibutuhkan

- Backend: tes create/koreksi/batal satu GH dan batch, Lainnya, penolakan GH tanpa musim berjalan, baris lembar dari musim lain, tanggal masa depan, musim tertutup, replay operasi yang sama tidak menggandakan alokasi, kontrak lama `category_id` + `cost-allocations` tetap lulus, TC/Keuangan musim kebun tidak berubah setelah belanja dicatat.
- Kontrak: OpenAPI dan `contracts/v2/EXPENSES.md` memuat payload baru; checker kontrak lulus.
- Android: JVM untuk validasi draf, pembagian sen, pilihan Untuk apa; UI di emulator terhadap Laravel nyata + `inofarm_test`; angka di layar = SQL.
- Migration 27 diterapkan ke `inofarm_finance_local` hanya setelah backup dan persetujuan pengguna.

## Arah Fase 2–5 (disetujui, spec menyusul)

- **Fase 2 Beli aset (KF-09):** satu form: nama, harga, usia pakai (tahun), nilai sisa, tanggal beli, GH satu/semua (Semua GH = satu aset per GH dengan harga dan nilai sisa dibagi rata). Server membuat pembayaran pembelian aset + aset dalam satu operasi. Saat musim kebun ditutup, server membuat alokasi penyusutan untuk setiap aset aktif per GH anggota: penyusutan tahunan (rumus `DepreciationMath` yang ada) ÷ 4 musim per tahun, dibatasi sisa anggaran tahun dan sisa nilai. Dibuka kembali → alokasi otomatis musim itu dibatalkan, ditutup lagi → dibuat ulang (perlu menangani unik `asset_id + usage_reference`). Penyusutan harus masuk sebelum salinan beku ditulis. Baris "Biaya penyusutan" tetap diketik; hasil aset hanya pembanding "tercatat". Menu "Alokasi penyusutan" dihapus dari layar.
- **Fase 3 Laporan musim (KF-10):** tombol "Terbitkan laporan" di halaman musim kebun setelah ditutup; isi FC, VC, TC dan penjualan per GH dan kebun plus ringkasan uang keluar nyata; PDF. Lampiran PDF tidak lagi mencetak L, R/C, B/C, BEP. **Perlu keputusan pengguna + dosen:** acceptance KF-10 di PRD menyebut "TC/TR/L/rasio/BEP".
- **Fase 4 Kelayakan investasi (KF-11):** satu skenario untuk kebun, per tahun; modal awal terisi dari total aset aktif; arus kas tahun lewat terisi dari data (penjualan − biaya standar tanpa baris penyusutan, per tahun); bunga dan proyeksi diketik; NPV, IRR, PP, DPP dari `InvestmentEvaluation` yang ada.
- **Fase 5:** sheet "Alat keuangan" dihapus; tab Keuangan memuat Biaya musim, Penjualan, Uang keluar, Laporan musim, dan Kelayakan kebun.

## Q02 digantikan (keputusan pengguna 8 Desember 2026)

`DECISIONS.md` mencatat Q02 (30 Oktober 2026) sebagai pertanyaan untuk mitra ("dasar alokasi biaya dan penyusutan per waktu/proporsi/musim?") dengan keputusan sementara "alokasi eksplisit + basis" dan "otomasi alokasi produksi" ditahan; `contracts/v2/EXPENSES.md` menulis "tidak ada persentase … default atau pemilihan FC/VC otomatis". Pengguna memutuskan 8 Desember 2026 bahwa persetujuannya cukup, tanpa konfirmasi Inofarm: untuk belanja baru, FC/VC diambil dari baris lembar, alokasi penuh ke musim berjalan GH, dan Semua GH dibagi rata. Rujukan pendukung: Excel Inofarm membagi tenaga kerja Rp6 jt per musim rata ke 4 GH. Bagian dari Fase 1: perbarui `DECISIONS.md` (Q02 digantikan untuk belanja baru; alokasi manual lama tetap sah) dan `EXPENSES.md`. Penyusutan (bagian Q02 yang lain) diputuskan di spec Fase 2.

## Diputuskan oleh saya (bisa dikoreksi)

- Semua GH dipecah menjadi satu pembayaran per GH dengan `entry_batch_id`, bukan satu pembayaran tanpa GH: tidak perlu membuat `expenses.greenhouse_id` nullable, cakupan per GH dan Kas Beranda tetap benar.
- Batch Semua GH semua atau tidak sama sekali, dalam satu operasi.
- Sisa sen ke GH terakhir menurut nama.
- Tanggal belanja tidak dibatasi tanggal mulai musim; selalu masuk ke musim berjalan GH.
- Pembanding "tercatat" dihitung rata-rata per GH dengan aturan GH yang sama seperti Keuangan.
- Kategori biaya tetap ada untuk pembelian aset sampai Fase 2.
- Baris "Biaya penyusutan" tidak ditawarkan di Untuk apa.
- Lainnya bawaan Biaya variabel.
- GH tanpa musim berjalan tidak bisa dicatati belanja.

## Diserahkan ke pembuat

- Nama kolom dan bentuk tepat migration 27, termasuk penanda `origin` alokasi.
- Apakah server memverifikasi pembagian batch atau cukup per baris.
- Letak teks "tercatat" pada baris lembar biaya, mengikuti komponen yang ada.
