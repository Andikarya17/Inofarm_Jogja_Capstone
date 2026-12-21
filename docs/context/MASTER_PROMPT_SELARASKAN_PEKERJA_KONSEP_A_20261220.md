# MASTER PROMPT: Selaraskan halaman pekerja dengan Konsep A (audit 002, 20 Desember 2026)

Bertindak sebagai Senior Android Engineer (Kotlin, Jetpack Compose) dan Design System Engineer.

Tugasmu: **mengimplementasikan sembilan temuan audit di bawah sampai selesai**, menguji, melihat hasil render, lalu memperbaikinya sendiri. Jangan berhenti di analisis atau rencana. Pemilik sudah menyetujui semua temuan dan empat keputusan di bagian 4.

Inti tugas ini satu kalimat: **layar pekerja harus memakai komponen Botanical yang sama dengan layar pengelola, bukan kerangka Canopy lama yang diberi warna Botanical.** Acuan kebenarannya adalah paket desain `docs/design/claude-inofarm/`, bukan screenshot aplikasi pengelola.

---

## 1. Skill dan cara kerja

- `$impeccable`: mode **Operate**, platform Android native. Baca reference native Android dan `reference/craft-floor.md` sebelum mengubah UI.
- `$antislop`: mode **DURING**. Jalankan Delivery Gate sebelum menyatakan selesai.
- Jangan pakai `$ponytail` untuk pekerjaan UI ini.
- Eksekusi inline (gaya superpowers:executing-plans). **Jangan memakai subagent.**
- Dial: **ENERGY 1 / RHYTHM 2 / MOTION 1**.

## 2. Baca dulu (urut)

1. `AGENTS.md`, `CLAUDE.md`, `backend/AGENTS.md` (hanya untuk tahu batas; backend tidak disentuh).
2. Paket desain, ikuti urutan di `docs/design/claude-inofarm/README.md`:
   `README.md` → `LAYAR.md` → `SPESIFIKASI.md` → `KOMPONEN.md` → `ALUR.md` → `BATAS_ISIAN.md` → `KEPUTUSAN.md`.
   Bila ada beda, urutan yang berlaku: **screenshot dan `ukuran/*.json`**, lalu KOMPONEN.md, lalu SPESIFIKASI.md, lalu dokumen lain.
3. `docs/context/REDESIGN_PEKERJA_EVIDENCE_20261216.md` bagian **Padanan layar** (peta layar pekerja ke nomor layar pengelola).
4. Laporan sebelumnya: `anti-slop/audit-001-2026-12-20.md` dan `anti-slop/tindak-lanjut-audit-001-sol-6-2.md`. Hasil commit `2ece3bac` adalah titik awal. **Jangan membatalkan perbaikan 01 sampai 07 di sana** kecuali bertentangan langsung dengan keputusan di bagian 4.
5. Source yang disebut di setiap temuan.

## 3. Titik awal git

- Branch sekarang `sol-6-2-ui-pekerja` (commit `2ece3bac`, belum di-push, belum di-merge).
- Buat branch baru dari situ: **`selaraskan-pekerja-konsep-a`**.
- Working tree punya perubahan milik pengguna yang **tidak boleh di-stage atau diubah**: `contracts/v2/openapi.json`, `scripts/*.php`, `scripts/check-finance-contracts.py`, berkas `docs/context/*` dan `anti-slop/audit-001-*` yang belum dilacak, `docs/design/pameran-capstone/`, dan lainnya. Stage hanya berkas yang kamu ubah untuk tugas ini.
- Commit per temuan atau per kelompok layar. Pesan commit bahasa Indonesia. Jangan push, jangan force-push, jangan merge ke main.

## 4. Keputusan pemilik (20 Desember 2026, final)

| # | Keputusan |
|---|---|
| K1 | Status catatan di Riwayat pekerja memakai **tag Botanical di kanan baris** seperti mockup 033. Ini menggantikan pilihan "status sebagai teks" dari tindak lanjut audit 001. |
| K2 | **Tombol Perbarui (ikon panah putar) dihapus** dari bilah atas pekerja. Pembaruan lewat tarik layar yang sudah ada. Beranda pekerja mendapat **pil status** seperti pengelola: "Semua catatan terkirim" atau "N belum terkirim". |
| K3 | Lembar Catat pekerja **mengikuti mockup 011**: judul "Mau mencatat apa?", tombol tutup lingkaran, pemilih greenhouse berupa kartu nama + keterangan, ubin "Kegiatan dan pengukuran" dan "Panen". Bagian "Soal uang" tidak ada. Baris "Cek nutrisi semua greenhouse" tetap ada di bawah garis pemisah. |
| K4 | Kartu greenhouse Beranda pekerja **mengikuti kartu pengelola (005)**: judul serif, medali tunas, tiga kotak **Umur terakhir / Fase / EC terakhir** dari cache perangkat. Baris khusus pekerja (nutrisi dicek, tugas hari ini, belum terkirim) tetap ada di bawahnya. |

## 5. Batas mutlak

Tidak boleh berubah:

- Tampilan dan perilaku **pengelola** (termasuk Batal / Simpan → Ringkasan). Semua perubahan komponen bersama harus **role-scoped**; default pengelola tetap sama. Periksa regresi pengelola.
- Halaman Masuk.
- Alur pekerja: **Simpan sebagai draf → Periksa → Kirim**, autosave draf, Ubah isian, koreksi dengan **alasan wajib**, acuan koreksi otomatis (`CorrectionReference`, `WorkerEventTime`), cek nutrisi berurutan dengan **Lewati**, antrean luring, konflik, catatan ditolak.
- Navigasi pekerja: Beranda, Catat di tengah, Riwayat. Tidak ada tab Panen, tidak ada menu keuangan.
- Kontrak API, backend, database, migration, schema SQLite, sync, outbox, hak akses.
- Logika HSS/HST (selalu diketik, tidak dihitung), stadia, EC/PPM, panen Layak/Cacat, pemilihan greenhouse/musim/kelompok.
- Data contoh dari mockup (nama GH, angka, tanggal 13 Desember 2026, teks "Prototipe:") **tidak dibawa** ke aplikasi.

## 6. Temuan dan yang harus dikerjakan

Lokasi baris mengacu commit `2ece3bac`; cek ulang sebelum mengedit.

### T1 [P1] Form Kegiatan dan Panen pekerja pakai komponen form pengelola

**Masalah.** Pekerja masih memakai `FarmFormFrame` + `FarmFormSection` + `EntryFields` (Canopy) yang dipetakan ke warna Botanical lewat `LocalBotanicalWorker`. Pengelola memakai `BotanicalActivityContent` / `BotanicalActivityReview` (`feature/activities/BotanicalActivity.kt`) dan `BotanicalHarvestContent` (`feature/harvest/BotanicalHarvest.kt`) di atas `BotanicalForm` (`core/design/BotanicalForm.kt:313`). Akibatnya pekerja melihat label dan susunan yang berbeda dari mockup:

| Bagian | Pekerja sekarang | Mockup / pengelola |
|---|---|---|
| Kartu waktu | "Waktu", isian "Jam WIB" | "Waktu (WIB)", "Tanggal" dan "Jam" (014) |
| Umur | chip "Satuan" HSS/HST, isian "Hari ke" berakhiran "HST" | segmen "HSS · sejak semai / HST · sejak tanam" di bawah label "Dihitung dari", isian "Hari ke" placeholder "Contoh: 9" berakhiran "hari", petunjuk "Ketik sesuai catatan lapangan. Aplikasi tidak menghitungnya otomatis." |
| Umur terakhir | "Terakhir: …" | "Terakhir dicatat: HSS 7 · dicatat 11 Des" |
| Kepala kartu | kotak ikon 36 dp sudut 12, judul Material 15,5 sp, kata "Opsional/Lengkap" | `BotanicalCardHead`: medali sudut 14, `BotanicalType.cardTitle` 16/22,4, tag "Wajib" hanya untuk yang wajib |
| Bagian opsional | kartu terpisah per bagian, kata "opsional" ganda (kepala kartu dan label isian) | satu kartu "Isi kegiatan" berisi akordeon Pengukuran, Nutrisi, Penyemprotan, Stadia atau fase, Catatan (014, 017, 132) |
| Panen | kartu "Waktu" | "Tanggal panen" dan keterangan "Jam panen dicatat 12.00 WIB." (020, 074, 131) |
| Periksa | kartu "Umur tanaman dan waktu" yang juga memuat Greenhouse dan Catatan | `BotanicalReviewBody`: satu kartu berisi baris label/nilai lengkap (016). Judul kartu pengelola "Periksa sebelum disimpan"; untuk pekerja pakai "Periksa sebelum dikirim" lewat parameter |

Lokasi: `feature/activities/EntryForm.kt:129-201` (cabang `worker`), `feature/harvest/HarvestScreen.kt:63-127`, `feature/FormCanopy.kt:323-395` (cabang `LocalBotanicalWorker`), `FinanceRoot.kt` sekitar 1236-1260 dan 1940 (host form pekerja).

**Kerjakan.**
- Render form pekerja dengan `BotanicalActivityContent` / `BotanicalActivityReview` / `BotanicalHarvestContent` / `BotanicalReviewBody`. Tambahkan parameter atau slot **khusus pekerja** di komponen itu, jangan menyalin komponen:
  - bilah bawah langkah 1: "Simpan sebagai draf" (sekunder) dan "Periksa" (utama); langkah 2: "Ubah isian" dan "Kirim" dengan ikon centang; perbandingan lebar 1 : 1,4 (SPESIFIKASI).
  - status draf "Perubahan belum selesai disimpan." / tersimpan di bawah judul, dan tombol X tetap "Simpan draf dan kembali".
  - langkah "1 · Isi data / 2 · Periksa" (pengelola memakai "Ringkasan"; pekerja tetap "Periksa").
  - kartu **Alasan koreksi** paling atas saat koreksi (wajib, galat per isian).
  - keterangan acuan koreksi otomatis dari `WorkerEventTime` / `CorrectionReference`.
  - mode cek nutrisi berurutan: teks "Greenhouse n dari N", tombol "Lewati" dan tombol utama dari `EntryRun`.
  - banner "Dari jadwal: …" bila catatan berasal dari jadwal (sudah ada di pengelola).
  - teks petunjuk di atas bilah: pekerja memakai kalimat yang benar untuk alurnya, misalnya "Periksa membuka ringkasan dulu. Catatan dikirim saat ada koneksi." Jangan memakai kalimat pengelola "Simpan membuka Ringkasan dulu…".
- Pengukuran sebelum dan sesudah inject, PPM opsional, nutrisi AB Mix + tambahan, semprot per varietas, satuan mL/L/gram: pakai versi Botanical (`BotanicalMeasurements`, `BotanicalNutrition`, `BotanicalSpray`) yang sudah dipakai pengelola.
- Setelah semua jalur pekerja pindah, hapus cabang `LocalBotanicalWorker` di `FormCanopy.kt` yang tidak lagi dipakai. Jangan hapus jalur Canopy yang masih dipakai layar lain.
- **Test tag**: pertahankan tag yang dipakai tes (`entry-age-basis`, `entry-age-day`, `entry-date`, `entry-time`, `finance-save-draft`, `finance-review`, `finance-close`, `finance-draft-status`, `harvest-*`, `nutrition-run-*`, dan lainnya). Bila komponen Botanical memakai tag lain untuk elemen yang sama, berikan tag lama di jalur pekerja atau perbarui tes secara konsisten. Jangan menghapus asersi.

**Selesai bila:** form kegiatan, koreksi, cek nutrisi, panen satu dan dua varietas, serta Periksa pekerja ditumpuk dengan screenshot 014, 016, 017, 020, 074, 132 (terang dan gelap) dan hanya berbeda pada tombol, label langkah, status draf, alasan koreksi, dan teks petunjuk yang memang khusus pekerja.

### T2 [P1] Baris Riwayat pekerja pakai baris Botanical dengan tag

**Masalah.** `feature/history/HistoryScreen.kt:260-316` menggambar baris lama: judul, catatan, "GH · kelompok · jam", "Kegiatan dilewati", lalu status teks `labelLarge` ("Terkirim · Belum dicek", "Perlu diperbaiki" merah). Satu baris sampai 5 baris teks. Ikon kegiatan berupa papan centang biru (`Cek`), sedangkan ubin jenis di atasnya dan mockup 033 memakai `Glyph.Activity` di medali sage. Pengelola memakai `BotanicalRecordRow` + `RecordCard` (`feature/history/BotanicalRecords.kt:190-225`).

**Kerjakan (K1).**
- Pakai `BotanicalRecordRow` / `RecordCard` untuk Riwayat pekerja (Kegiatan, Pengukuran, Panen), dikelompokkan per tanggal seperti 033 dan 034.
- Tag status pekerja dengan `RowTone`:
  - "Draf" → `Plain`
  - "Belum terkirim" → `Warn`
  - "Belum dicek" → `Info`
  - "Sesuai" → `Good`
  - "Perlu diperbaiki" → `Bad`
  - "Ditolak" / "Konflik" → `Bad`
  - "Dibatalkan" → `Plain` dengan judul dicoret (sudah didukung `cancelled`).
- "Kegiatan dilewati" masuk ke baris keterangan (`detail`), bukan baris tersendiri.
- Ikon: `RowMark.Activity`, `RowMark.Measurement`, `RowMark.Harvest`.
- Baris meta: "GH · jam" seperti pengelola. Nama pencatat tidak perlu bila filter "Hanya catatan saya" aktif.
- Pertahankan: ubin jenis, kotak centang "Hanya catatan saya", pemilih greenhouse, ringkasan filter + waktu pembaruan, tombol Filter, kerangka memuat, detail, koreksi.
- Sesuaikan detail catatan pekerja dengan 040, 041, 042 bila masih memakai susunan lama.

**Selesai bila:** Riwayat pekerja ditumpuk dengan 033 dan 034 hanya berbeda pada data, tidak adanya ubin "Biaya GH" dan baris "Penjualan dan pembayaran", serta bilah atas (lihat T5).

### T3 [P2] Lembar Catat pekerja ikut mockup 011

**Masalah.** `feature/ManagerSheets.kt:100-181` dan `:304` memakai `RecordSheet` dengan cabang `botanicalWorker`: judul "Catat", X polos, `BotanicalChoices` (chip satu baris) dengan caption terpisah, "Di kebun" teks kecil, ubin dengan ikon kecil di medali putih kiri atas. Ikon di dalam medali tampak dua warna, padahal SPESIFIKASI mewajibkan ikon garis di dalam medali. Pengelola memakai `ManagerRecordSheet` (`feature/ManagerRecordSheet.kt:81`) dengan `HouseChip`, `Section`, `ActionPair`, `FieldCard`.

**Kerjakan (K3).**
- Pakai struktur `ManagerRecordSheet` untuk pekerja: jadikan `HouseChip`, `Section`, `ActionPair`, `FieldCard` `internal` dan pakai ulang, atau beri `ManagerRecordSheet` mode pekerja. Jangan menyalin kode.
- Isi untuk pekerja: judul "Mau mencatat apa?", tutup lingkaran 48 dp, label "Greenhouse untuk kegiatan dan panen", kartu greenhouse (nama + varietas atau "Belum semai"; greenhouse belum semai tampil putus-putus dan nonaktif seperti 011), judul bagian "Di kebun", ubin **"Kegiatan dan pengukuran"** (keterangan "EC, PPM, nutrisi, semprot, fase") dan **"Panen"** ("Layak dan cacat per varietas"), garis pemisah, lalu baris **"Cek nutrisi semua greenhouse"** (medali sky, garis).
- Peringatan musim ditutup / belum semai mengikuti 060. Pekerja **tidak** punya tombol "Buat musim" atau "Mulai semai"; tampilkan kalimat bahwa pengelola perlu memulainya.
- Pertahankan logika pilihan awal (`gh ?: lastGreenhouse ?: satu-satunya GH aktif`), `WorkerRecordTarget`, `onNutritionRun`, dan tag `finance-record-fab`, `record-greenhouse`, `record-nutrition-run`, `worker-record-sheet`, `worker-record-close` (tambahkan tag lama di komponen baru bila perlu).
- Layar sempit dan huruf besar: kartu greenhouse menjadi satu kolom, ubin menumpuk (perilaku `large` di `ManagerRecordSheet`).

**Selesai bila:** lembar Catat pekerja ditumpuk dengan 011 dan 013 sama kecuali bagian "Soal uang" diganti baris Cek nutrisi.

### T4 [P2] Kartu greenhouse dan kepala Beranda pekerja ikut 005

**Masalah.** `feature/context/WorkerGreenhouseCards.kt:282-339`: judul `MaterialTheme.typography.titleMedium` (sans), medali rumah `Gh`, umur memakai `FarmType.HeroNumber`, peringatan PPM berupa kotak honey buatan sendiri, tidak ada Umur terakhir / Fase / EC terakhir. Padahal kartu pekerja seharusnya juga menampilkan pengukuran terakhir dari cache. Kerangka memuat (`:258-278`) memakai `Surface` Canopy. Judul daftar "Greenhouse", sedangkan pengelola "Greenhouse saya" dengan jumlah. Pengelola: `BotanicalOverview.kt:120-184`, `:188`.

**Kerjakan (K4).**
- Ambil bagian tampilan kartu pengelola (medali tunas 56 dp, judul `Type.page`, varietas, "musim · semai tgl", tiga kotak stat) menjadi composable bersama yang menerima data biasa. Pengelola dan pekerja memanggilnya. Tampilan pengelola tidak boleh berubah.
- Data pekerja dari cache yang sudah dibaca (`GreenhouseDay`, `lastTypedAge`, pengukuran terakhir). **Jangan menambah endpoint atau query server.** Bila nilai tidak ada: "Belum" / "—" / "Belum tersedia" seperti pengelola.
- Di bawah kotak stat, baris khusus pekerja tetap: "Nutrisi dicek HH.MM WIB" atau tag honey "Nutrisi belum dicek", PPM di luar acuan memakai `BotanicalBanner` nada Warn, progres tugas sebagai teks, "N belum terkirim". "Pengelola belum menetapkan kelompok aktif." tetap.
- Judul daftar "Greenhouse saya" + jumlah (gaya `HeadWithNote`). "Diperbarui HH.MM WIB" tetap.
- Kerangka memuat pakai komponen kerangka Botanical (gradasi 1,2 detik, mati bila animasi sistem dimatikan) seperti 006.
- Kepala Beranda (`WorkerHomeGreeting`, `:164`): tambahkan **pil status** di bawah tanggal seperti `BotanicalGreeting` (`managerhome/BotanicalHome.kt:117-135`): "Semua catatan terkirim" (centang, nada success) atau "N belum terkirim" (honey, membuka antrean). Lihat 005, 008, 009.

**Selesai bila:** Beranda pekerja ditumpuk dengan 005, 006, 008, 009 (terang dan gelap) sama untuk sapaan, pil status, judul daftar dan kartu; perbedaannya hanya pintasan khusus pengelola yang memang tidak ada di pekerja, dan baris khusus pekerja di bawah kotak stat.

### T5 [P2] Bilah atas pekerja: hapus tombol Perbarui

**Masalah.** `FinanceRoot.kt:1830-1838` menampilkan `IconButton` `finance-sync` dengan `FarmControlIcon(FarmIcon.Sync)`. `FarmIcon.Sync` tidak punya padanan di `FarmIcon.botanical()` (`core/design/FarmChrome.kt:75-89`), jadi yang tergambar ikon Canopy lama. Paket desain tidak punya ikon panah putar, dan pengelola tidak punya tombol ini. Tarik layar sudah ada (`FarmPullRefresh`, `FinanceRoot.kt` sekitar 1511, 1613, 1667, 1680).

**Kerjakan (K2).**
- Hapus tombol Perbarui dari bilah atas pekerja di semua tab.
- Komentar di kode menyebut tombol itu ada "untuk TalkBack dan keyboard". **Jangan hilangkan jalur itu**:
  - tambahkan `customActions` semantics "Perbarui data" pada daftar Beranda dan Riwayat pekerja yang memanggil `onSync`, dan
  - jadikan teks "Diperbarui HH.MM WIB" di Beranda dan Riwayat diikuti tautan "Perbarui" (`BotanicalLink`, sasaran sentuh 48 dp) yang memanggil `onSync`. Saat sinkron berjalan, tautan nonaktif dan teks menjadi "Memperbarui…".
- Bilah atas pekerja: tema dan akun saja, sama dengan pengelola. Indikator "N belum terkirim" tetap.
- Perbarui tes yang memakai tag `finance-sync` (lihat `FinanceEntryUiTest.kt`, `RecordingReworkBackendDeviceTest.kt`, `FinanceBackendDeviceTest.kt`, `FinanceNavigationActions.kt`) agar memakai tautan baru atau aksi semantik. Jangan menghapus asersi.

**Selesai bila:** tidak ada ikon Canopy di layar pekerja, dan pembaruan bisa dilakukan lewat tarik layar, tautan "Perbarui", dan aksi TalkBack.

### T6 [P2] Tipografi dan warna Material lama di layar pekerja

**Masalah.** Layar pekerja masih memakai `MaterialTheme.typography.*`, `MaterialTheme.colorScheme.*`, `FarmType.*` dan `FarmColors.*`, sehingga ukuran huruf tidak mengikuti tabel SPESIFIKASI. Contoh: `WorkerGreenhouseCards.kt`, `WorkerCorrectionsScreen` (`:386`), `WorkerDayAgenda.kt`, `WorkerGreenhousePage.kt`, `HistoryScreen.kt`, `HistoryCanopy.kt`, `QueueScreen.kt`, `NutritionRun.kt`, `WorkerHarvestProgress.kt`, `ManagerSheets.kt` (cabang pekerja).

**Kerjakan.**
- Di semua jalur yang hanya dipakai pekerja: ganti dengan `BotanicalType.*` dan warna `botanical.*` sesuai peran di SPESIFIKASI (judul halaman, judul bagian, judul kartu, isi, keterangan, teks bantu, tag).
- Di komponen bersama: ubah hanya di cabang pekerja, atau buat cabang `LocalBotanicalUi` bila pengelola sudah memakai yang sama.
- Tidak boleh ada warna hex baru. Fraunces dengan `opsz` sesuai ukuran (sudah ada di `BotanicalType`).
- Semua ikon pekerja dari `BotanicalIcon`: garis di dalam medali, dua warna di luar medali, ikon navigasi aktif garis 2,4.

**Selesai bila:** `rg "MaterialTheme\.typography|FarmType\.|FarmColors\." ` pada berkas khusus pekerja tidak menemukan apa-apa, atau setiap sisa punya alasan tertulis di laporan.

### T7 [P3] Ringkasan Periksa salah kelompok

Selesai lewat T1 (`BotanicalReviewBody` dengan baris lengkap: waktu, umur, pengukuran, nutrisi, semprot, fase, catatan; varietas dan greenhouse di kartu konteks). Pastikan baris kosong tidak tampil dan nilai panjang membungkus.

### T8 [P3] "Opsional" ganda dan header lengket di huruf 200%

- Selesai sebagian lewat T1 (akordeon tidak mengulang "opsional").
- Di huruf 2,0 dan tinggi layar kecil, status draf di bawah judul form tidak boleh ikut menempel. Bila tinggi layar < 700 dp atau skala huruf > 1,3, status draf masuk ke konten gulir dan judul tetap menempel. Judul membungkus, tidak dipotong.

### T9 [P3] Dokumen konteks usang

Setelah implementasi, perbarui `CLAUDE.md` bagian navigasi pekerja: tombol Catat ada di tengah dock (bukan `ExtendedFloatingActionButton`), lembar Catat berisi "Kegiatan dan pengukuran", "Panen", dan "Cek nutrisi semua greenhouse"; Riwayat memakai ubin jenis + "Hanya catatan saya"; tidak ada tombol Perbarui. Tambahkan satu paragraf status di atas CLAUDE.md dengan tautan ke berkas bukti. Ikuti aturan konteks di `AGENTS.md`.

## 7. Urutan kerja

1. **Baseline.** Baca bagian 2. `git status`, buat branch. Jalankan AVD `Inofarm_Botanical_API30` (verifikasi nama AVD dan API 30 sebelum memilih serial). Ambil screenshot pekerja sekarang untuk Beranda, Catat, form kegiatan (atas dan bawah), Periksa, panen, Riwayat, terang dan gelap.
2. **T5 dan T6 dulu** (kecil, menyentuh banyak layar).
3. **T1 dan T7, T8** (form).
4. **T2** (Riwayat), **T3** (Catat), **T4** (Beranda).
5. **Visual QA** per layar: screenshot 393 dp skala 1,0, ubah lebar jadi 786 px, tumpuk dengan PNG di `docs/design/claude-inofarm/screenshot/` (cara di README paket "Cara mencocokkan hasil di Android"). Perbaiki selisih letak, ukuran, warna, huruf, teks. Ulangi di tema gelap.
6. **Regresi pengelola**: bandingkan Beranda, Catat, Kegiatan, Panen, Riwayat, Detail pengelola dengan bukti `docs/context/evidence/sol-6-2-ui-pekerja/pengelola.png`. Tidak boleh berubah.
7. **Uji** (bagian 8), lalu **T9**, laporan, commit.

## 8. Pengujian wajib

- Build debug dan APK instrumentasi.
- JVM: `./scripts/build-android.ps1 -JavaHome "C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot"` (atau setara). Baseline 442 lulus.
- Lint: 0 galat.
- Instrumentasi terfokus di emulator dengan fixture: `BotanicalWorkerTest`, `WorkerContextUiTest`, `BotanicalRecordTest`, `BotanicalActivityTest`, `ManagerRecordSheetTest`, tes pekerja di `FinanceEntryUiTest` (navigasi, Catat, draf, Periksa/Kirim, koreksi, cek nutrisi, Riwayat, filter, antrean, konflik, panen dua varietas). Laporkan perbandingan dengan baseline; jangan menonaktifkan tes.
- Matriks: lebar 360 dan 393 dp × skala huruf 1,0 / 1,3 / 2,0 × terang / gelap untuk Beranda, Catat, form kegiatan, Periksa, panen, Riwayat.
- TalkBack tidak tersedia di AVD: periksa semantik lewat tes Compose (judul, peran tab, status terpilih, label tombol tutup, aksi "Perbarui data").
- Kontrak dan backend tidak berubah, jadi tidak perlu dijalankan kecuali kamu menyentuhnya (jangan).
- Kembalikan ukuran layar, density, skala huruf, tema, dan skala animasi emulator ke semula.

## 9. Emulator dan pemasangan

- Hanya AVD `Inofarm_Botanical_API30`. Matikan sesudah selesai.
- Pasang aplikasi utama `com.inofarm.jogja.finance` secara in-place (`adb install -r` atau `installDebug`). Buka dan pastikan tidak crash.
- **Dilarang:** uninstall, clear data, reset database, menghapus sesi atau draf pengguna, memasukkan fixture ke database pengguna, migrate/seed/reset pada `inofarm_finance_local`.
- Jangan pakai `artisan serve` dengan override `DB_DATABASE`.

## 10. Selesai bila

- [ ] T1 sampai T9 dikerjakan, dengan keputusan K1 sampai K4.
- [ ] Form, Catat, Riwayat, Beranda pekerja memakai komponen Botanical yang sama dengan pengelola (bukan cabang Canopy).
- [ ] Tidak ada ikon Canopy dan tidak ada tombol Perbarui di layar pekerja; pembaruan tetap bisa lewat tarik layar, tautan, dan aksi TalkBack.
- [ ] Perbandingan tumpuk dengan screenshot paket untuk 005, 008, 009, 011, 014, 016, 020, 033, 034, 074 terang dan gelap tersimpan.
- [ ] Alur pekerja utuh: draf, Periksa, Kirim, koreksi beralasan, cek nutrisi + Lewati, antrean, konflik.
- [ ] Pengelola tidak berubah (bukti visual + tes).
- [ ] Build, JVM, lint, instrumentasi terfokus, matriks lulus atau perbedaan dari baseline dijelaskan.
- [ ] Aplikasi utama terpasang in-place dan terbuka di AVD, data pengguna utuh.
- [ ] Audit ulang Impeccable dan Antislop Delivery Gate ditulis. Tidak ada PASS tanpa bukti.

## 11. Laporan akhir

Tulis `anti-slop/tindak-lanjut-audit-002-konsep-a.md` (bahasa Indonesia, tanpa em dash) berisi:

1. Ringkasan.
2. Tabel T1 sampai T9: perubahan, berkas, bukti.
3. Gambar tumpuk per layar (simpan di `docs/context/evidence/selaraskan-pekerja-konsep-a/`, data sintetis saja).
4. Regresi pengelola.
5. Hasil build, JVM, lint, instrumentasi, matriks.
6. Skor audit ulang Impeccable (5 dimensi) dan Antislop Delivery Gate.
7. Daftar berkas yang berubah dan alasannya.
8. Yang belum diverifikasi (ponsel fisik, TalkBack nyata, backend nyata bila tidak diuji).

Lalu perbarui `CLAUDE.md` (T9), `docs/context/IMPLEMENTATION_STATUS.md`, dan `docs/context/README.md` sesuai `AGENTS.md`.

## 12. Instruksi terakhir

Keputusan desain sudah diambil pemilik. Kalau paket desain dan perilaku pekerja bertabrakan di hal yang **tidak** disebut di bagian 4 atau 6, pertahankan perilaku pekerja, ikuti tampilan paket, dan catat keputusanmu di laporan. Kalau sebuah perubahan ternyata mengharuskan mengubah backend, kontrak, atau alur pekerja, **berhenti di bagian itu dan tulis di laporan**, lanjutkan bagian lain.

Prioritas: **sama dengan Konsep A pengelola → alur pekerja utuh → pengelola tidak berubah → bukti nyata.**

Mulai sekarang dan selesaikan.
