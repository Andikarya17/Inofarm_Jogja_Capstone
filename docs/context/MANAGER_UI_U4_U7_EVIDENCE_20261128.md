# Bukti perbaikan UI pengelola U4–U7 (28 November 2026)

Lanjutan [audit](MANAGER_UI_AUDIT_20261128.md) dan [U1–U3](MANAGER_UI_U1_U3_EVIDENCE_20261128.md), branch `ui-pengelola-u1-u3` sesudah commit `cb5e697`. Keputusan pengguna: hero detail greenhouse **menciut saat digulir**; momen sukses Simpan = **snackbar dengan "Lihat"** + getar konfirmasi.

## Yang berubah

| Fase | Perubahan | File utama |
|---|---|---|
| U4 | Kartu yang diketuk membawa datanya (`GreenhouseOpening.start(…, card)`): hero dan judul bar langsung tampil dari data kartu, transform tidak lagi batal saat cache lambat | `GreenhouseOpening.kt`, `ManagerHomeScreen.kt`, `FinanceRoot.kt` |
| U4 | Kerangka diam `HomeSkeleton` menggantikan "Memuat ringkasan greenhouse…" | `ManagerDetailCanopy.kt`, `ManagerHomeScreen.kt` |
| U4 | Hero memudar dan mengecil saat digulir; tab bagian menempel (`stickyHeader`) dan `CompactGreenhouseHero` (varietas · kelompok · umur) muncul begitu hero lewat | `ManagerHomeScreen.kt`, `ManagerDetailCanopy.kt` |
| U4 | Motif daun dibatasi ke sepertiga kanan hero, tidak melintasi angka atau tombol | `CanopyKit.kt` |
| U5 | Form kegiatan pengelola memakai `FarmWhenCard` (satu baris waktu + Ubah); label tunggal ("Yang teramati (opsional)", "Tulis bila perlu (opsional)", "Jumlah") | `EntryForm.kt`, `FinancialEntryScreen.kt` |
| U5 | `FarmFormFrame(scrollKey)`: Ubah dari Ringkasan kembali ke posisi gulir terakhir (kegiatan, pengeluaran, penjualan) | `FormCanopy.kt` |
| U5 | Ringkasan pengelola memakai fakta dua kolom | `FormCanopy.kt` (`FarmReviewFrame`) |
| U6 | Simpan berhasil: getar `confirm()` bila diterima server, snackbar dengan aksi **Lihat** yang membuka Riwayat (kegiatan/panen) atau Keuangan | `FinanceRoot.kt` |
| U6 | Header detail catatan masuk dengan skala+fade 300 ms, fakta menyusul; kartu bagian form mengembang halus (`animateContentSize`); centang "beres" pada kondisi kosong menetap dengan spring | `FinanceRoot.kt`, `FormCanopy.kt`, `CanopyKit.kt` |
| U7 | Riwayat: cakupan dan waktu pembaruan satu baris di samping Filter; "Catatan baru · …" dan kartu "Data sudah diperbarui." dihapus; chip penyaring dan tautan "Di Keuangan: Biaya / Penjualan / Aset" dipisah dua baris | `HistoryScreen.kt`, `HistoryCanopy.kt` |
| U7 | Keuangan: grafik antarmusim diganti satu kalimat bila baru satu musim; GH tanpa penjualan diringkas satu baris; minggu terakhir yang ada penjualan terpilih; Retail berwarna teal (`#365B66`, info) | `FinanceOverviewScreen.kt` |

Motion mengikuti `FarmMotion` dan skala animasi sistem; tidak ada animasi tak berhingga, hitung naik angka atau shimmer.

## Pemeriksaan

| Pemeriksaan | Hasil |
|---|---|
| `:app:testDebugUnitTest` | 242 lulus |
| `:app:lintDebug` | 0 error, 19 warning (lama) |
| `:app:assembleDebug`, `:app:assembleDebugAndroidTest` | lulus |
| Emulator `Inofarm_Botanical_API30`, terang, DB asli, Pengelola 1 | Ketuk GH3: bar "GH3" dan hero dari kartu + kerangka sebelum data, lalu isi; gulir: baris ringkas menempel bersama tab; Riwayat padat dengan dua baris chip; Keuangan: ringkasan GH tanpa penjualan, kalimat satu musim, minggu 16 Nov terpilih, Retail teal; form kegiatan: kartu Waktu satu baris. **Tidak ada data disimpan** (form ditutup tanpa perubahan) |

## Belum

- Snackbar sukses dan getar konfirmasi belum dilihat di layar (butuh menyimpan data asli); logika hanya terkompilasi.
- Animasi dinilai dari kode dan frame awal/akhir; emulator merekam ±3 fps. Perlu rekaman ponsel fisik.
- Tes instrumentasi belum dijalankan ulang; `FinanceOverviewUiTest` memeriksa `finance-compare` dan "Antar musim · seluruh kebun" (keduanya dipertahankan; tag kini juga pada kalimat satu musim).
- U8: mode gelap, font 1,3/2,0, 360 dp, TalkBack, ponsel fisik.
