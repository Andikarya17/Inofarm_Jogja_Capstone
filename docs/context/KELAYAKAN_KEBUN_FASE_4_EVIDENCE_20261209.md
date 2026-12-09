# Bukti Fase 4: Kelayakan kebun (KF-11), 9 Desember 2026

Branch `kelayakan-investasi-fase-4` dari `main` `ada4253`. [Spec](../superpowers/specs/2026-12-09-kelayakan-kebun-fase-4-design.md), [rencana](../superpowers/plans/2026-12-09-kelayakan-kebun-fase-4.md). Tanpa migration. `inofarm_finance_local` tidak dibaca untuk uji layar dan tidak ditulis.

## Yang dibuat

- `GET /api/v2/reports/farm-feasibility` (pengelola saja, hanya baca): dihitung dari aset, penjualan, lembar biaya dan musim kebun yang tercatat; tidak disimpan. Aturan hitung ada di [INVESTMENT.md](../../contracts/v2/INVESTMENT.md), bagian "Kelayakan kebun (Fase 4)".
- Layar **Kelayakan kebun** di Keuangan → Buka riwayat biaya nyata → Alat keuangan: Isian, Hasil (NPV, IRR, PP, DPP, kalimat kesimpulan), Modal awal, Arus kas per tahun. Bunga dan proyeksi tanpa nilai bawaan.
- Kartu `investment-open` kini membuka layar ini. Layar investasi lama tetap ada di source.

## Hasil pemeriksaan

| Pemeriksaan | Hasil |
|---|---|
| `scripts/test-backend.ps1` penuh | 532 tes, 14.421 assertion lulus; guard 4 tes / 12 assertion |
| `scripts/check-finance-contracts.py` | lulus |
| Tes JVM Android | 392 tes, 0 gagal (10 baru) |
| Lint | 0 error, 19 warning, 2 hint |
| APK debug dan androidTest | terkompilasi; instrumentasi tidak dijalankan |

## Emulator terhadap Laravel nyata

`Inofarm_Botanical_API30`, mode terang, Laravel `php -S` dengan `DB_DATABASE=inofarm_test`. Fixture [`scripts/feasibility-device-fixture.php`](../../scripts/feasibility-device-fixture.php) memakai contoh spec yang digeser satu tahun ke belakang (2024 dan 2025), supaya kedua tahun data sudah lewat menurut jam nyata. Data ditulis lewat rute API.

Sumber di database: aset Pompa Rp10.000.000 (10 Jan 2024) dan Selang Rp2.000.000 (1 Mar 2025); penjualan Rp9.000.000 dan Rp12.000.000; TC per GH Rp4.000.000 termasuk penyusutan Rp500.000; 2 GH.

Isian 3 tahun, bunga 6, perkiraan 5.000.000:

| Di layar | Nilai |
|---|---|
| NPV | −Rp1.245.121,81 |
| IRR | 0% |
| Waktu balik modal (PP) | 3 tahun |
| Waktu balik modal terdiskonto (DPP) | Belum bisa dihitung |
| Modal awal | Rp10.000.000 (Pompa · GH1) |
| Tahun 1, Data | Rp2.000.000 = 9.000.000 − 7.000.000 − 0, Musim 1 |
| Tahun 2, Data | Rp3.000.000 = 12.000.000 − 7.000.000 − 2.000.000, Musim 2 |
| Tahun 3, Perkiraan | Rp5.000.000 |

Angka layar sama dengan hitungan dari sumber di atas.

Juga diperiksa di layar:

- Dibuka tanpa bunga: tanggal otomatis 1 Feb 2024 (musim pertama), NPV "Belum bisa dihitung" dengan alasan diskonto belum dipilih.
- Papan ketik Gboard punya tombol minus; perkiraan −1.500.000 diterima.
- Tanpa jaringan: hasil lama hilang, muncul "Butuh koneksi internet untuk menghitung kelayakan." dan Coba lagi; berhasil sesudah jaringan kembali.
- Huruf 2,0 pada 360 dp: angka turun baris, tidak terpotong; isian tetap. Judul di top bar terpotong menjadi "Kelayakan k…" (komponen top bar bersama).
- Kembali menuju Biaya nyata dengan dock.

Sesudah uji, fixture dihapus (`cleanup`), server dihentikan dan emulator dimatikan.

## Batas dan hal yang perlu dilihat

- Belum: ponsel fisik, TalkBack, mode gelap, instrumentasi. Tes lama `FinanceEntryUiTest` yang mengetuk `investment-open` lalu menunggu `investment-list` akan gagal, karena kartu itu kini membuka layar baru.
- Alasan dari mesin hitung investasi ditampilkan apa adanya (sesuai spec) dan sebagian masih bahasa teknis, misalnya "Solver awal hanya mendukung CF setelah investasi>=0" dan "faktor1+r positif". Kalimat kesimpulan memakai kata "diskonto" dan "Skenario", sedangkan isiannya bernama Bunga.
- PHPUnit tidak menguji penjualan belum lunas: constraint `sale_paid_state` hanya mengizinkan `paid`.

## Perbaikan sesudah review (9 Desember 2026)

- Tautan ke daftar Keuangan (misalnya dari kartu Beranda) kini menutup Kelayakan kebun, sehingga daftar yang diminta terlihat. Membuka satu catatan dari lembar "belum terkirim" memang sudah tampil di atas halaman ini lewat detail riwayat.
- Hasil tidak lagi tampil untuk isian yang sudah diubah: begitu isian berbeda dari yang dihitung, kartu hasil diganti "Isian berubah. Tekan Hitung untuk melihat hasilnya." Mengembalikan isian ke nilai semula menampilkan hasil itu lagi.
- Build, 392 tes JVM dan lint (0 error) lulus. Belum dilihat di emulator.
