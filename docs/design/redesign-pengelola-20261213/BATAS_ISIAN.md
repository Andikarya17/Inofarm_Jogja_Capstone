# Batas isian form pengelola

15 Desember 2026. Dipakai di prototipe dan menjadi acuan saat form Android dirombak. Kolom Asal membedakan aturan yang sudah dijaga server dengan usulan yang baru ada di prototipe. Usulan jangan dianggap aturan server.

Perilaku umum:

- Isian angka hanya menerima angka. Titik yang diketik menjadi koma. Uang tampil dengan titik pemisah ribuan.
- Galat format (nama memakai angka, pH lebih dari 14) muncul saat mengetik. Galat isian kosong baru muncul sesudah Simpan ditekan.
- Simpan pertama hanya membuka Ringkasan. Bila ada galat, muncul banner jumlah galat dan layar menggulir ke isian pertama yang salah.

| Isian | Aturan | Batas | Asal |
|---|---|---|---|
| Nama orang: akun, pembeli | Wajib (pembeli di penjualan boleh kosong). Huruf, spasi, titik, koma, &, kurung, apostrof, tanda hubung. Tanpa angka, minimal 2 huruf | Akun 100, pembeli 200 karakter | Panjang: server. Tanpa angka: revisi pemilik, belum ada di server |
| Nama satuan dan kualitas panen | Wajib, huruf saja, tidak boleh sama dengan yang sudah ada | 150 karakter | Panjang: server. Huruf saja: revisi pemilik |
| Nama GH, musim, varietas, bahan, aset, barang belanja, biaya, jadwal | Wajib, harus memuat huruf. Angka boleh sebagai pelengkap, misalnya GH4, Musim 5, NPK 16, Pompa 1 HP | 150 karakter | Panjang: server. Harus memuat huruf: usulan |
| Email akun | Wajib, format nama@domain, belum dipakai akun lain | 254 karakter | Server |
| Password sementara | Wajib, tanpa spasi | 12 sampai 256 karakter | Panjang: server. Tanpa spasi: usulan |
| WhatsApp | Opsional. Angka, +, spasi, tanda hubung. 0812, +62 812 dan 62812 dianggap sama. Tidak boleh ganda dalam satu jenis pembeli | 10 sampai 14 digit dihitung dengan 62 | Server menerima sampai 15 digit |
| Tanggal kegiatan, panen, bayar, jual, beli aset | Wajib, tidak boleh sesudah hari ini (WIB) | - | Server atau form aplikasi |
| Tanggal semai, mulai musim | Wajib, boleh tanggal mendatang | - | Aplikasi |
| Tanggal pindah tanam | Opsional, tidak boleh sebelum tanggal semai | - | Server |
| Umur HSS atau HST | Wajib, bilangan bulat, diketik sendiri | 1 sampai 1.000 | Server |
| EC | Wajib bila mengukur, maksimal 2 angka di belakang koma | 0,01 sampai 10 mS/cm | Batas atas: usulan. Server hanya menolak nilai negatif |
| PPM | Opsional, bilangan bulat | 1 sampai 10.000 | Usulan |
| pH | Opsional, maksimal 2 angka di belakang koma | 0 sampai 14 | Server |
| Suhu air | Opsional, 1 angka di belakang koma | 0 sampai 60 °C | Usulan |
| AB Mix dan dosis semprot | Wajib bila bagiannya dibuka, lebih dari nol. Satuan bawaan Liter | 2 angka di belakang koma | Satuan server: mL, L, gram |
| Stadia | Harus memuat huruf | 100 karakter | Panjang: server |
| Catatan kegiatan | Teks bebas | 2.000 karakter | Server |
| Populasi | Wajib untuk setiap varietas yang dipilih, bilangan bulat | 1 sampai 100.000 | Batas atas: usulan |
| Berat panen dan jual | Lebih dari nol. Berat jual tidak melebihi stok varietas dan kualitas itu | 2 angka di belakang koma | Stok: server. Server menerima 6 desimal |
| Jumlah buah | Opsional, bilangan bulat. Ditolak bila berat kosong | - | Aturan berat: usulan |
| Uang | Rupiah bulat, lebih dari nol. DP kurang dari total | 12 digit | Nol dan DP: server. Server menerima 2 desimal |
| Masa manfaat aset | Wajib, bilangan bulat | 1 sampai 100 tahun | Server |
| Dasar target panen | Wajib, harus memuat huruf | 500 karakter | Panjang: server |
| Alasan dan catatan pembatalan | Wajib untuk Perlu diperbaiki, pembatalan lampiran dan cadangan | 1.000 karakter | Server |
