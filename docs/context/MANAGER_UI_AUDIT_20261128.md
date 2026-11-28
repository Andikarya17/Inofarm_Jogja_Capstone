# Audit UI pengelola: tampilan, form, wizard, validasi dan motion (28 November 2026)

Peran: senior QC + senior frontend. Dokumen ini hanya temuan, saran dan rencana. **Tidak ada kode yang diubah.**

## Cara audit

| Hal | Nilai |
|---|---|
| APK | debug yang sudah terpasang di emulator (branch `qa-pengelola-tahap-1-3`, `8fe9b12`) |
| Perangkat | emulator `Inofarm_Botanical_API30`, 1080x2340, 440 dpi, font 1,0, mode terang; mode gelap dicek lewat Kelola → Tampilan lalu dikembalikan ke Terang |
| Backend | Laravel lokal + `inofarm_finance_local`, akun Pengelola 1 yang sudah login |
| Data | **Tidak ada yang disimpan.** Form diisi lalu dibuang (Batal → Buang), wizard ditutup sebelum langkah tersimpan |
| Skill | `impeccable` (audit native Android + animate), `antislop-ui` |
| Bukti | 45 screenshot dan 1 rekaman layar di folder scratchpad sesi (bukan repo) |
| Batas | Rekaman emulator hanya ~3 fps saat animasi, jadi kualitas gerak dinilai dari kode (`DestinationMotion.kt`, `FarmMotion`, `GreenhouseOpening.kt`) ditambah frame awal/akhir. Bukan ponsel fisik, bukan TalkBack, bukan font 200% |

Layar yang dilihat: Beranda (semua GH dan satu GH: Ringkasan, Kegiatan, Pengaturan), sheet Catat, form Catat kegiatan (isi, galat kosong, keyboard, dialog Buang, Ringkasan, Ubah), form Catat penjualan (isi, galat kosong), form Catat pengeluaran (mode gelap), Riwayat, Keuangan (ringkasan musim, daftar pengeluaran, detail pengeluaran), Kelola, wizard Tambah greenhouse (langkah 1, galat kosong), Cek catatan, Evaluasi musim.

## Skor

| # | Dimensi | Skor | Temuan kunci |
|---|---|---|---|
| 1 | Aksesibilitas | 3 | Label dan live region ada; tautan teks "Kembali ke …" dan "Lihat …" setinggi baris teks, bukan 48 dp |
| 2 | Performa | 2 | Ringkasan GH di DB asli lewat 150 ms, sehingga momen container transform batal dan layar kosong tampil |
| 3 | Tampilan dan tema | 3 | Token rapi; mode gelap menghapus strip konteks form dan batas hero |
| 4 | Kesesuaian platform | 2 | Navigasi balik campur aduk (panah, X kiri, X kanan, ±25 tautan teks), tab ulang tidak kembali ke akar |
| 5 | Adaptivitas | 3 | Font dan lebar sempit sudah dipikirkan di kode; belum diuji ulang di sini |
| **Total** | | **13/20** | **Cukup: fondasi kuat, permukaan belum merata** |

Penilaian kualitas visual (di luar skor teknis): **Beranda, Keuangan dan Kelola sudah "berkarakter"** (hero forest, dock, angka besar, grafik). **Detail, daftar turunan, Evaluasi musim, Cek catatan, wizard dan form panjang masih "polos"**: tumpukan teks sama tebal, tombol bergaris berderet, banyak kata "belum ada". Rasanya seperti dua aplikasi: lapisan depan Canopy, lapisan dalam versi lama.

## Verdict kesesuaian platform

Lulus sebagai aplikasi native (Compose M3, picker Android, Back prediktif di beberapa layar, haptik). Pelanggaran yang terlihat:

1. Tiga pola tutup/kembali berbeda: panah di top bar (detail GH, Cek catatan), X di kiri (form), X di kanan (wizard, sheet), ditambah tautan teks "Kembali", "Kembali ke ringkasan keuangan", "Kembali ke riwayat" di dalam isi halaman.
2. Mengetuk tab Keuangan yang aktif tidak kembali ke akar tab (daftar pengeluaran tetap terbuka).
3. Halaman turunan Keuangan dan Evaluasi musim tidak punya top bar sendiri; judul bar tetap "Keuangan" atau bahkan "Selamat malam".

## Temuan per prioritas

Ringkas: **P0 0 · P1 9 · P2 14 · P3 5**.

### P1: mayor (perbaiki sebelum dinilai dosen)

**[P1-1] Momen fokus "kartu membuka jadi hero" tidak terjadi di data asli**
- Lokasi: Beranda → ketuk kartu GH; `feature/managerhome/ManagerHomeScreen.kt:131`, `GreenhouseOpening.kt`.
- Bukti: frame 120 ms sesudah ketuk menampilkan top bar "Greenhouse", layar krem kosong dan satu kartu teks "Memuat ringkasan greenhouse…", lalu meloncat ke hero "GH3".
- Dampak: animasi unggulan (360 ms, container transform) hanya hidup di fixture. Pengguna nyata melihat kedipan kosong, persis "kaku".
- Saran: jalankan transform memakai data yang **sudah ada di kartu** (nama GH, varietas, HSS) sebagai hero kerangka, lalu isi angka lain saat cache menjawab. Ganti kartu "Memuat…" dengan kerangka bentuk hero dan dua kartu EC/PPM (diam, tanpa shimmer, sesuai DESIGN.md). Judul bar langsung nama GH, bukan "Greenhouse".

**[P1-2] Evaluasi musim masih tampilan lama**
- Lokasi: Beranda → Evaluasi musim; `feature/reports/SeasonReportScreen.kt`.
- Bukti: top bar tetap "Selamat malam / Sabtu, 28 Nov 2026", tautan teks "Kembali", dock hilang, tombol nonaktif abu-abu pil, kartu laporan hanya "tes / Laporan terbit" tanpa tanggal, GH atau angka.
- Dampak: halaman yang paling akademis (evaluasi) terlihat paling mentah.
- Saran: top bar dengan panah dan judul "Evaluasi musim"; pemilih GH/musim sebagai chip atau satu baris pemilih; tombol utama tetap berwarna dengan teks penjelas bila belum bisa; kartu laporan memuat musim, GH, tanggal terbit dan TC/penjualan ringkas, berikon dokumen dan chevron.

**[P1-3] Detail pengeluaran = dinding teks dan dinding tombol**
- Lokasi: Keuangan → daftar → detail; `feature/expenses/FinancialEntryScreen.kt:296`.
- Bukti: 9 baris teks berukuran sama ("Audit 18 Nov", "Pembayaran operasi", "Dibayar …", "Kategori saat diterima …", "Dicatat oleh …"), lalu "Saldo terakhir tersimpan · versi 2", dua kotak merah ("Catatan telah dibatalkan." dan "Catatan dibatalkan."), lalu tiga tombol bergaris penuh lebar + satu tombol teks. Status atas tetap "Terkirim" padahal batal.
- Saran: hero kecil (nominal besar, chip status bernada benar, GH dan tanggal); daftar fakta dua kolom label kiri nilai kanan; satu banner status saja; aksi sekunder dikumpulkan ke menu ⋮ atau satu baris ikon. Kata teknis "versi 2" pindah ke Riwayat perubahan.

**[P1-4] Validasi: bar galat menyebut galat yang salah dan tidak bisa diketuk**
- Lokasi: `feature/FormCanopy.kt:86` `FarmFormProblems`.
- Bukti: Penjualan kosong menampilkan tiga galat dari atas ke bawah (tipe pembeli, buah, konfirmasi lunas), tetapi bar menulis "Konfirmasikan pembayaran…" (galat terakhir), karena `errors.values.firstOrNull()` mengikuti urutan map, bukan urutan layar. Pada kegiatan, pesan "Pilih HSS atau HST." ditaruh di bawah isian "Hari ke", sedangkan chip HSS/HST di atasnya tidak ditandai.
- Saran: urutkan galat sesuai urutan isian; bar berikon peringatan, bisa diketuk untuk melompat ke galat pertama dan "Galat berikutnya"; grup chip/kartu pilihan mendapat garis error dan pesan di bawah grupnya sendiri; bar masuk dengan expand + fade 200 ms (sekarang muncul tiba-tiba).

**[P1-5] Form mengizinkan isi penuh padahal tidak mungkin disimpan**
- Lokasi: `feature/sales/SaleEntryScreen.kt`.
- Bukti: GH3 tanpa panen: "Belum ada panen yang bisa dijual di musim ini." tetapi seluruh form tetap terbuka; setelah Simpan muncul "Pilih buah yang dijual." (tindakan mustahil).
- Saran: kondisi kosong yang menghentikan form lebih awal: ikon keranjang, kalimat sebab, tombol "Catat panen GH3" dan "Ganti GH". Pola sama untuk alokasi tanpa sisa pembayaran.

**[P1-6] Navigasi balik tidak konsisten**
- Bukti: ±25 label "Kembali ke …" di kode; tiga posisi tombol tutup; halaman Keuangan turunan tanpa panah; tab aktif tidak kembali ke akar.
- Saran: satu aturan. Halaman turunan dalam tab: top bar `surface` dengan panah kiri + judul halaman. Form dan wizard (layar penuh modal): X di kiri. Sheet: pegangan + X kanan. Ketuk ulang tab aktif = gulir ke atas lalu kembali ke akar. Hapus tautan teks "Kembali ke …" kecuali di layar kosong.

**[P1-7] Status di daftar tidak dibedakan nada**
- Lokasi: Riwayat, daftar pengeluaran; `FarmStatusChip` di `core/design/CanopyKit.kt:175`.
- Bukti: "Dibatalkan", "Terkirim" dan "Sesuai" memakai chip sage yang sama; nominal yang dibatalkan tetap tebal "−Rp15.000".
- Saran: Dibatalkan = netral redup + nominal dicoret dan diturunkan kontrasnya; Terkirim = netral; Sesuai = Good; Perlu diperbaiki = Error; Belum dicek = Amber. Teks tetap tertulis (aturan DESIGN.md).

**[P1-8] Hero detail GH memakan setengah layar di setiap bagian**
- Bukti: hero setinggi ~900 px dengan dua ubin "Belum diisi" / "belum tercatat" dan tombol "Ganti tanam saat ini" tampil di Ringkasan, Kegiatan, Panen, Keuangan dan Pengaturan; isi bagian mulai di bawah lipatan. Judul hero adalah nama varietas ("sh"), bukan GH.
- Saran: hero menciut saat bergulir (collapsing, 1 baris: GH · varietas · HSS) dan hanya tampil penuh di Ringkasan. Ubin kosong digabung jadi satu ajakan "Isi umur dan fase di Catat kegiatan". Segmen bagian dibuat lengket (sticky) di bawah top bar.

**[P1-9] Mode gelap menghilangkan strip konteks form**
- Bukti: form pengeluaran gelap: strip forest hilang, tinggal ikon dan "GH3" di atas latar; hero GH berubah jadi kartu bergaris.
- Saran: di gelap, strip dan hero memakai `forest-surface-variant` (#2E483C) atau sage tipis agar tetap terbaca sebagai "kanopi". Cek kontras ulang.

### P2: minor

| Kode | Temuan | Saran |
|---|---|---|
| P2-1 | Form kegiatan 4 layar penuh; label ganda ("Stadia/Fase" → "Stadia/Fase saat ini (opsional)", "Catatan" → "Catatan (opsional)", "Nominal pembayaran" → "Nominal IDR (Rp)" → sufiks "IDR") | Satu label per isian; bagian opsional (Nutrisi tambahan, Penyemprotan, Stadia, Catatan) jadi baris "+ Tambah …" yang mengembang |
| P2-2 | Tanggal tampil ISO `2026-11-28` + teks bantu di bawah | Tampilkan `Sab, 28 Nov 2026` di isian (picker tetap), `FarmWhenCard` untuk kegiatan dan penjualan seperti pengukuran/panen |
| P2-3 | Isian setinggi ~56 dp + label atas + jarak 12 dp; Tanggal dan Jam bertumpuk di kegiatan | Pasangkan Tanggal/Jam (sudah dilakukan di penjualan); padatkan jarak antarbagian |
| P2-4 | Ringkasan: label di atas nilai, satu kolom; tidak ada X di header (form punya) | Baris dua kolom; angka utama (EC, total Rp) dibesarkan; header sama dengan langkah 1 |
| P2-5 | Ubah dari Ringkasan kembali ke puncak form | Kembalikan posisi gulir terakhir |
| P2-6 | Kategori pengeluaran memakai dropdown label mengambang, isian lain label di atas | Satu gaya isian dalam `FarmFormFrame` |
| P2-7 | Kartu tipe pembeli: judul "Retail" lebih tinggi dari "Perorangan"/"Mitra" | Rata atas ikon dan judul, keterangan maksimal 2 baris |
| P2-8 | Sheet Catat: ruang kosong ±170 px di atas pegangan; kartu Kegiatan/Panen lebih sempit dari kartu Uang; chip GH terpilih tergulir keluar layar | Grid 2 kolom yang sama; gulir otomatis ke GH terpilih; rapikan padding atas |
| P2-9 | Riwayat: 4 baris meta sebelum isi ("Semua greenhouse", "Diperbarui", "Catatan baru · GH3", kotak "Data sudah diperbarui.") | Pindah ke subjudul top bar; hasil sinkron jadi snackbar |
| P2-10 | Chip "Biaya" bergaris putus-putus terpotong di tepi; baris berisi tautan "Lihat 2 bagian" di dalam baris yang juga bisa diketuk | Pemisah grup chip yang jelas + fade tepi; satu target ketuk per baris |
| P2-11 | Keuangan: grafik antar musim dengan satu batang; daftar per GH penuh baris Rp0 | Grafik muncul bila ≥2 musim, sebelumnya satu kalimat; GH tanpa penjualan diringkas "4 GH belum ada penjualan" |
| P2-12 | Tiga oranye Mitra/Retail/Perorangan sulit dibedakan; minggu kosong terpilih secara bawaan menampilkan "0 jt" besar | Bedakan dengan kecerahan + pola/urutan legenda; pilih minggu terakhir yang ada penjualan |
| P2-13 | Garis daun `FarmLeafMotif` melintasi teks dan tombol di hero (Rp10.000, "Lihat keuangan", ubin umur) | Batasi motif ke sudut kanan atas, di belakang area tanpa teks, alpha lebih rendah |
| P2-14 | Wizard: kata "greenhouse" 5 kali untuk satu isian; layar ±60% kosong; keyboard tidak langsung terbuka | Satu judul langkah + isian dengan fokus otomatis; panel kecil "Langkah berikutnya: Mulai semai (bisa dilewati)" |

### P3: polesan

- Ikon jam dipakai untuk "Isian kegiatan" dan "Nutrisi" di Riwayat (jam = riwayat). Pakai ikon tetes/daun/semprot sesuai jenis.
- "Target belum ada" amber di semua GH Kelola: alarm yang selalu menyala jadi noise; ringkas di judul bagian "4 GH belum punya target".
- Cek catatan kosong "Semua kegiatan sudah dicek" + tautan "Perbarui": momen "beres" yang pantas diberi ikon centang besar dan kalimat tenang.
- Tombol mata di Keuangan tanpa label; tambahkan teks "Biaya nyata".
- Dialog "Buang isian ini?" polos M3; tambahkan ikon dan ringkasan apa yang dibuang ("3 isian di Catat kegiatan").

## Pola sistemik

1. **Lapisan dalam tertinggal**: komponen Canopy (`FarmHeroCard`, `FarmStatusChip`, `FarmFormFrame`) tidak dipakai di detail, laporan dan halaman turunan Keuangan.
2. **Tombol bergaris sebagai default**: 101 `OutlinedButton` dan 108 `TextButton`. Hampir setiap aksi sekunder tampil sebagai pil bergaris penuh lebar, sehingga hierarki hilang.
3. **Empty state = kalimat "Belum ada …"**: di GH3 ada 6 kalimat "belum" di satu layar, tanpa ilustrasi kecil atau aksi pengisi.
4. **Validasi hanya teks merah**: tidak ada animasi masuk bar, tidak ada lompatan dari bar, grup pilihan tanpa tanda error. Haptik `reject()` ada untuk kegiatan, panen, penjualan, keuangan dan aset (`FinanceRoot.kt:599-601`), tetapi tidak untuk wizard dan form admin.
5. **Status tanpa nada**: semua chip sage.

## Yang sudah baik (pertahankan)

- Sistem motion di kode sudah matang: shared axis X sesuai kedalaman (`DestinationMotion.kt`), fade-through untuk dock, container transform, `farmListItem`, `FarmBusyReveal` 300 ms, Back prediktif, haptik `segmentTick`, durasi terpusat di `FarmMotion`, ikut skala animasi sistem.
- Beranda: hero kas forest, dock dengan Catat terangkat, angka besar tabular, kartu GH dengan HSS besar.
- Keuangan musim: hero TC dengan batang FC/VC, rincian biaya berbatang, grafik batang bertumpuk yang bisa diketuk.
- Kelola: diatur per objek, chip "Mulai semai", "1 greenhouse nonaktif" yang dilipat.
- Form: langkah Isi data → Ringkasan, dialog Buang hanya muncul bila ada perubahan, galat menggulir ke isian pertama, keyboard angka untuk isian angka.

## Saran arah visual: dari "polos" ke "berkarakter" tanpa AI slop

Tidak perlu warna baru. Masalahnya distribusi, bukan palet:

1. **Kanopi di setiap kedalaman.** Setiap halaman turunan dapat "kanopi kecil": hero forest 1–2 baris (judul, angka utama, status). Daftar dan form di bawahnya tetap solid. Ini meneruskan bahasa Canopy, bukan menambah dekorasi.
2. **Satu angka besar per layar.** Detail pengeluaran → nominal; detail GH → HSS; Ringkasan form → EC atau total Rp; Evaluasi musim → TC musim. Sisanya teks biasa.
3. **Empty state berwujud.** Ikon garis 40 dp di ubin sage + satu kalimat sebab + satu tombol. Tanpa ilustrasi stok, tanpa emoji.
4. **Nada status** seperti P1-7.
5. **Kurangi tombol bergaris.** Aksi utama terisi, sekunder sebagai baris daftar berikon + chevron atau menu ⋮, destruktif teks merah.
6. **Yang dihindari** (antislop): glow, gradien, glass di banyak tempat, hitung naik angka saat buka (DESIGN.md menolak ini), denyut tak berhingga, badge "Baru".

## Rencana motion

Tesis: **gerak menjelaskan asal dan akibat**. Asal: dari mana layar ini datang (kartu → hero, baris → detail). Akibat: apa yang terjadi setelah tombol ditekan (tersimpan, ditolak, terkirim). Sisanya tenang dan cepat. Semua durasi masuk `FarmMotion`, semua ikut "Hapus animasi" sistem.

| # | Momen | Sekarang | Usulan | Durasi |
|---|---|---|---|---|
| M1 | Kartu GH → detail | Batal di DB asli (P1-1) | Selalu jalan dengan data kartu, isi lain menyusul | 360 ms (tetap) |
| M2 | Baris Riwayat/Keuangan → detail | Shared axis X biasa | Container transform ringan: baris membesar jadi hero kecil detail (nominal/ikon tetap di tempat) | 300 ms |
| M3 | Hero detail GH saat gulir | Diam, makan setengah layar | Menciut ke 1 baris, segmen lengket | mengikuti gulir |
| M4 | Simpan berhasil (pengelola) | Tidak diamati (audit tidak menyimpan); kode hanya punya 4 pemakaian snackbar | Tombol Simpan berubah jadi centang (morph 200 ms) + haptik `confirm()`, form tertutup (cek dulu umpan balik yang sudah ada), snackbar "Kegiatan GH3 tersimpan · Lihat" dan baris baru di daftar masuk dengan `animateItem` + sorot sage singkat 600 ms | 200 + 600 ms |
| M5 | Simpan ditolak validasi | Bar muncul tiba-tiba | Bar expand+fade 200 ms, haptik `reject()` juga untuk wizard dan admin, isian pertama menggulir lalu garis error berdenyut sekali (bukan getar terus) | 200 ms |
| M6 | Pindah Isi data ↔ Ringkasan | Shared axis X | Pertahankan; tambah: batang langkah 2 mengisi + angka utama Ringkasan muncul 80 ms sesudah kartu | 300 ms |
| M7 | Bagian opsional form | Tombol bergaris statis | "+ Tambah penyemprotan" mengembang (`animateContentSize` + fade), ikon + berputar jadi − | 200 ms |
| M8 | Chip/segmen | Warna 200 ms | Pil terpilih bergeser antar chip (seperti dock), sudah ada polanya di `FarmSegmentedTabs` | spring 0,9 |
| M9 | Inbox Cek catatan habis | Kartu teks | Baris yang dicek keluar ke kanan, lalu centang besar muncul skala 0,9 → 1 | 250 ms, sekali |
| M10 | Ketuk tab aktif | Tidak ada | Gulir halus ke atas lalu kembali ke akar | 300 ms |
| M11 | Tutup form/sheet | Fade/shared axis | Tetap; pastikan keluar lebih cepat dari masuk (sekarang sudah 250 vs 300) | — |

Tidak diusulkan: animasi angka naik, parallax ilustrasi, shimmer, denyut tak berhingga, transisi halaman lebih dari 400 ms.

## Rencana implementasi

Urutan dipilih supaya yang paling terlihat dosen (halaman pengelola) beres dulu, dan setiap fase bisa di-merge sendiri. Setiap fase: requirement → acceptance → source/test → bukti emulator + DB asli → context, sesuai `CLAUDE.md`.

| Fase | Isi | File utama | Selesai bila | Perkiraan |
|---|---|---|---|---|
| U1 Fondasi | `FarmDetailScaffold` (top bar panah + judul + hero kecil opsional), aturan tutup/kembali, ketuk ulang tab, nada `FarmStatusChip`, `FarmEmptyState` (ikon, sebab, aksi) | `core/design/CanopyKit.kt`, `FarmChrome.kt`, `feature/FinanceRoot.kt`, `FinanceNavigation.kt` | Tidak ada lagi "Kembali ke …" di isi halaman kecuali layar kosong; tes tag lama tetap lulus | 1–2 hari |
| U2 Validasi | Urutan galat sesuai layar, bar bisa diketuk + animasi, grup chip/kartu bertanda error, haptik `reject()` juga di wizard dan admin, kondisi kosong penghenti (penjualan tanpa stok, alokasi tanpa sisa) | `feature/FormCanopy.kt`, `SaleEntryScreen.kt`, `EntryForm.kt`, `FinancialEntryScreen.kt` | Penjualan kosong: bar menyebut "Pilih tipe pembeli" dulu; GH tanpa panen menampilkan "Catat panen dulu" | 1–2 hari |
| U3 Halaman dalam | Detail pengeluaran/penjualan/aset dengan hero + fakta dua kolom + menu aksi, Evaluasi musim, Cek catatan kosong, wizard dirapikan | `FinancialEntryScreen.kt`, `feature/reports/SeasonReportScreen.kt`, `ActivityVerificationScreen.kt`, `GreenhouseWizard.kt` | Screenshot sebelum/sesudah tiap layar; tidak ada dua banner status yang sama | 2–3 hari |
| U4 Detail GH dan Beranda | Hero menciut + segmen lengket, M1 selalu jalan, kerangka diam pengganti "Memuat…", motif daun tidak menimpa teks | `ManagerHomeScreen.kt`, `GreenhouseOpening.kt`, `CanopyKit.kt` | Ketuk GH di DB asli: tidak ada frame kosong | 2 hari |
| U5 Form ringkas | Label tunggal, bagian opsional mengembang, tanggal terbaca, `FarmWhenCard` di kegiatan/penjualan, Ringkasan dua kolom, posisi gulir dijaga | `EntryForm.kt`, `FormCanopy.kt`, `SaleEntryScreen.kt` | Form kegiatan kosong ≤ 2,5 layar; Ubah kembali ke posisi semula | 2 hari |
| U6 Motion | M2, M4, M5, M7, M8, M9, M10 + konstanta baru di `FarmMotion` | `DestinationMotion.kt`, `FormCanopy.kt`, `HistoryCanopy.kt` | Rekaman ponsel fisik 60 fps sebelum/sesudah; "Hapus animasi" aktif = potong langsung | 2 hari |
| U7 Keuangan dan Riwayat | Meta Riwayat ke subjudul, chip pemisah, grafik antar musim bersyarat, daftar per GH diringkas, warna tipe pembeli | `HistoryScreen.kt`, `HistoryCanopy.kt`, `feature/financehome/*` | Riwayat: isi mulai di layar pertama | 1 hari |
| U8 Verifikasi | Mode gelap (P1-9), font 1,3 dan 2,0, 360 dp, TalkBack singkat, ponsel fisik; perbarui `DESIGN.md` (bagian Motion, Form, Nada status) | — | Bukti di `docs/context/` | 1–2 hari |

Total kira-kira 12–16 hari kerja satu orang. Bila waktu sempit sebelum bimbingan: **U1 + U2 + U3 + M1/M4** dulu; itu menutup semua P1 kecuali P1-8/P1-9.

Tes yang perlu ikut berubah: `FinanceEntryUiTest`, `FinanceAdminUiTest`, `FinanceOverviewUiTest` (tag tombol "Kembali ke …", `form-problems`). Pertahankan tag lama bila memungkinkan, seperti aturan chip di DESIGN.md.

## Keputusan yang perlu pengguna

1. Boleh menghapus tautan teks "Kembali ke …" dan menggantinya dengan panah di top bar? (mengubah banyak tes UI)
2. Detail catatan: aksi sekunder ke menu ⋮ (lebih rapi, sedikit tersembunyi) atau baris ikon berlabel (lebih terlihat)?
3. Hero detail GH menciut saat gulir, atau hanya tampil di bagian Ringkasan?
4. Momen sukses M4 memakai snackbar dengan "Lihat", atau cukup baris baru yang tersorot?
5. Urutan fase: mulai dari U1–U3 (konsistensi dan halaman dalam) atau U4 + U6 (motion yang paling terasa)?
