# Upgrade Visual Pengelola dan Pekerja — Rencana Implementasi

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Layar Android pengelola tampil sama dengan artboard kanvas "Inofarm UI upgrade mockup", dan layar pekerja memakai komponen bersama yang sama, tanpa mengubah palet, alur, data atau backend.

**Architecture:** Fondasi dulu: token dan komponen bersama di `core/design/` dan `feature/FormCanopy.kt` diubah dan dicek, lalu layar digarap per halaman kanvas (F1–F5), lalu pekerja (F6). Setiap fase ditutup dengan tangkapan emulator berdampingan dengan artboard, tes JVM + lint, dan satu commit.

**Tech Stack:** Kotlin, Jetpack Compose Material3 (BOM 2025.08.01), AGP 9.1.1, JDK 25 (`C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot`), emulator `Inofarm_Botanical_API30`.

**Spec:** `docs/superpowers/specs/2026-11-29-manager-visual-upgrade-design.md`

**Sumber kebenaran visual:** kanvas https://claude.ai/artifact/Vm4xT2ysVQw1ck8PxkeTn4 (versi 1795916257-c1a2). Salinan lokal setiap artboard dan `ino.css` dibaca dengan Artifact `read` + `path` (`project/<Nama>.dc.html`, `project/ino.css`). Nilai px CSS → dp 1:1, px font → sp 1:1.

## Global Constraints

- Tidak ada warna baru: hanya `FarmColors`, `ForestScheme` dan `FinanceChart` yang sudah ada (`#8A5414`, `#F6EEDD`, `#6B4A1C`, `#F2EADB`, `#B87424`, `#E8C48A`, `#C9D1C2`, `#9DB58A`).
- Pemetaan warna: Kegiatan/pengukuran/cek = Info (`#365B66` di `#E7F0F2`); Panen/greenhouse/budidaya = Good (`#2B503D` di `#D4E4B7`), Cacat = Amber (`#805016` di `#FFF0D9`); Penjualan/harga/pembeli = Sales (`#8A5414` di `#F6EEDD`; gelap `#DCC28C` di `FarmColors.WarningSurfaceDark`); Biaya/aset/laporan = Neutral (`#142B23` di `#E6EBD9`); merah hanya galat dan Batalkan.
- Backend, API, kontrak, database, sinkronisasi, validasi, alur Batal/Simpan → Ringkasan, alur pekerja Simpan sebagai draf/Periksa/Kirim, dock dan jumlah tab tidak berubah.
- Angka contoh mockup tidak masuk aplikasi. Bila artboard butuh data yang tidak ada di aplikasi, atau aplikasi punya elemen yang tidak ada di artboard: berhenti dan tanya pengguna.
- Teks label dan judul mengikuti artboard; semua `testTag` yang ada dipertahankan, atau tes yang memakainya diperbarui di tugas yang sama.
- Mode gelap, font 1,3 dan 2,0, lebar 360 dp tetap berfungsi seperti bukti U8 (`docs/context/MANAGER_UI_U8_EVIDENCE_20261129.md`).
- Sebelum mengedit UI: baca `C:\Users\ACER\.claude\skills\impeccable\reference\craft-floor.md`; setiap fase ditutup dengan checklist antislop-ui (tanpa garis kiri dekoratif, tanpa emoji, bayangan hanya penanda elevasi).
- Hanya emulator `Inofarm_Botanical_API30`, mode terang bawaan. Database pengguna tidak ditulis; backend nyata hanya dibaca.
- Branch `upgrade-visual-pengelola` dari `ui-pengelola-u1-u3`. Jangan stage berkas tak terlacak milik pengguna (`docs/context/FINANCE_*`, `HANDOFF_*`, `MASTER_PROMPT_*`, `SHORT_PROMPT_*`, `WORKER_VISION_*`, `scripts/check-makalah-formulas.php`, `scripts/start-backend-for-studio.ps1`, `README.md`). Commit diakhiri `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- Pemeriksaan wajib: `./scripts/build-android.ps1 -JavaHome "C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot"` → BUILD SUCCESSFUL, semua tes JVM lulus, lint 0 error.

## Review Focus

1. **Mode gelap:** kartu tanpa garis bisa hilang di latar forest. Kartu gelap tetap `ForestSurface` dengan garis `outlineVariant`, tanpa bayangan; tone Sales gelap terbaca. Diuji di Tugas 2, 3 dan setiap fase.
2. **Font 2,0:** status di kepala bagian form ("Belum diisi", "Lengkap") dan label langkah tidak boleh memotong judul. Judul bagian membungkus, status pindah ke baris sendiri bila sempit. Diuji di Tugas 4 dan 5.
3. **360 dp:** tiga kartu tipe pembeli dan bar bawah tiga kolom (Total / Batal / Simpan) di form panen dan penjualan tidak boleh terpotong. Diuji di Tugas 8.
4. **Nama panjang:** nama GH, varietas dan pembeli panjang di strip konteks, hero dan baris daftar tetap elipsis, tidak mendorong tombol keluar layar. Diuji di Tugas 3 dan setiap fase dengan data `inofarm_finance_local` ("UJI Pemulihan WR 09 Nov").
5. **TalkBack:** status bagian form dibacakan bersama judulnya ("Pengukuran, lengkap"), langkah tetap "Langkah 1 dari 2, isi data". Diuji di Tugas 4 dan 5 lewat `onNodeWithContentDescription`/semantics di tes JVM bila memungkinkan, atau pindai semantik emulator.

## Cara membandingkan (dipakai setiap fase)

1. Artboard: buka `https://claude.ai/artifact/Vm4xT2ysVQw1ck8PxkeTn4#artboard-<Nama>` di browser bawaan, tangkap layar (pengguna meminta kesamaan persis, jadi render untuk perbandingan diizinkan).
2. Aplikasi: `& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" -s emulator-5554 shell screencap -p /sdcard/s.png` lalu `adb pull /sdcard/s.png outputs/manager-visual-upgrade-20261129/<fase>/<Nama>-app.png` (jangan pakai `>` di PowerShell, PNG rusak).
3. Catat selisih per layar di `outputs/manager-visual-upgrade-20261129/<fase>/selisih.md`: warna, ukuran, jarak, urutan, teks. Layar lulus bila tidak ada selisih selain yang diterima di spec (huruf, bayangan, data nyata).
4. Ulang dengan mode gelap (Kelola → Akun saya → Gelap), `adb shell settings put system font_scale 1.3` lalu `2.0`, dan `adb shell wm size 1080x2400` + `wm density` setara 360 dp; kembalikan semua sesudahnya.

---

### Tugas 0: Branch dan foto awal

**Files:**
- Create: `outputs/manager-visual-upgrade-20261129/sebelum/` (tangkapan, tidak di-commit)

- [ ] **Step 1:** `git switch -c upgrade-visual-pengelola` dari `ui-pengelola-u1-u3`; `git status` menunjukkan hanya berkas tak terlacak milik pengguna.
- [ ] **Step 2:** Jalankan pemeriksaan wajib. Expected: BUILD SUCCESSFUL, catat jumlah tes JVM (baseline 242).
- [ ] **Step 3:** Tangkap semua layar pengelola (daftar artboard di Tugas 7–11) dan pekerja (Tugas 12) di emulator ke `sebelum/`. Ini acuan "tidak lebih jelek".

### Tugas 1: Tone dan token

**Files:**
- Modify: `android/app/src/main/java/com/inofarm/jogja/core/design/CanopyKit.kt:60-78`
- Modify: `android/app/src/main/java/com/inofarm/jogja/core/design/InofarmTheme.kt:18-40`
- Test: `android/app/src/test/java/com/inofarm/jogja/core/design/FarmToneTest.kt`

**Interfaces:**
- Produces: `FarmTone.Sales`; fungsi murni `internal fun farmTonePair(tone: FarmTone, dark: Boolean): Pair<Color, Color>` (container ke content) untuk tone yang tidak bergantung pada `colorScheme` (Neutral, Good, Amber, Sales, Error, Info); `farmToneColors` memanggilnya. `FarmColors.SalesInk = Color(0xFF8A5414)`, `FarmColors.SalesSurface = Color(0xFFF6EEDD)` (dipindah dari `FinanceChart`, yang kini merujuk ke sini).

- [ ] **Step 1: Tes gagal** `FarmToneTest`:
  - `farmTonePair(Sales, false) == Color(0xFFF6EEDD) to Color(0xFF8A5414)`
  - `farmTonePair(Sales, true) == FarmColors.WarningSurfaceDark to Color(0xFFDCC28C)`
  - `farmTonePair(Neutral, false) == Color(0xFFE6EBD9) to Color(0xFF142B23)`
  - `farmTonePair(Good, false) == Color(0xFFD4E4B7) to Color(0xFF2B503D)`
  - `farmTonePair(Info, false) == Color(0xFFE7F0F2) to Color(0xFF365B66)`
  - `farmTonePair(Amber, false) == Color(0xFFFFF0D9) to Color(0xFF805016)`
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*FarmToneTest*"` (dari `android/`, JAVA_HOME JDK 25). Expected: FAIL, `Sales` tidak dikenal.
- [ ] **Step 3:** Tambah `Sales`, `farmTonePair`, pindahkan dua warna. Nilai gelap tone lain sama dengan `farmToneColors` sekarang.
- [ ] **Step 4:** Tes ulang. Expected: PASS. Lalu pemeriksaan wajib.
- [ ] **Step 5:** Commit `feat(desain): tone Penjualan dan pemetaan warna bersama`.

### Tugas 2: Latar dan kartu

**Files:**
- Modify: `core/design/InofarmTheme.kt:150-167` (light `background`)
- Create: `core/design/FarmSurface.kt`
- Modify: `core/design/FarmChrome.kt:335-347` (`FarmPanel`), `core/design/FarmMenu.kt` (`FarmRecordCard`), `feature/FormCanopy.kt:252-261`, `:404-423`
- Test: `android/app/src/test/java/com/inofarm/jogja/core/design/FarmSurfaceTest.kt`

**Interfaces:**
- Produces: `internal fun Modifier.farmCard(shape: Shape = FarmShape.Card): Modifier` (terang: bayangan dua lapis setara `0 1px 2px rgba(20,43,35,.06), 0 6px 18px rgba(20,43,35,.07)`, latar `#FFFDF4`, tanpa garis; gelap: `ForestSurface` + garis 1 dp `outlineVariant`, tanpa bayangan) dan `internal fun farmCardBorder(dark: Boolean): Boolean` (true hanya saat gelap).

- [ ] **Step 1: Tes gagal** `FarmSurfaceTest`: `farmCardBorder(false) == false`, `farmCardBorder(true) == true`.
- [ ] **Step 2:** Jalankan; FAIL.
- [ ] **Step 3:** Light `background = FarmColors.Navigation` (`#E9EEDF`). Bayangan dibuat dengan `drawBehind` + `Paint.asFrameworkPaint().setShadowLayer` dua kali (blur 2/offset 1 alpha .06, blur 18/offset 6 alpha .07, warna `#142B23`), bukan `shadow(elevation)`, agar mendekati `box-shadow`. Pakai `farmCard()` di `FarmPanel`, `FarmFormSection`, `FarmRecordCard`, `FarmDetailCard` (radius 14 tetap), dan permukaan kartu lain yang memakai `BorderStroke(1.dp, outlineVariant)` di `core/design`.
- [ ] **Step 4:** Periksa layar login: latarnya harus tetap seperti `sebelum/`; bila berubah, beri login warna eksplisit `#F4F3E8`.
- [ ] **Step 5:** Tes PASS, pemeriksaan wajib, tangkap Beranda terang dan gelap, bandingkan dengan artboard `Main` (latar dan kartu saja).
- [ ] **Step 6:** Commit `feat(desain): latar #E9EEDF dan kartu berbayang tanpa garis`.

### Tugas 3: Hero dan strip konteks

**Files:**
- Modify: `core/design/CanopyKit.kt:191-209` (`FarmHeroCard`), `feature/FormCanopy.kt:222-248` (`FarmContextStrip`)

**Interfaces:**
- Produces: `internal val FarmHeroBrush: Brush` = linear 150° `#2B503D` 0 / `#1F3D30` .48 / `#132820` 1; `internal val FarmStripBrush: Brush` = sama dengan stop tengah .55. Dipakai fase berikut untuk hero layar.

- [ ] **Step 1:** Hero terang: latar `FarmHeroBrush`, radius 24, padding 20, bayangan `0 10px 24px rgba(19,40,32,.22)`, label `#C4CEC3` 13 sp, angka utama 30 sp/800 letter-spacing −0,6. Gelap: tetap seperti sekarang (forest + garis).
- [ ] **Step 2:** Strip konteks terang: `FarmStripBrush`, radius 18, padding 12/14, kotak ikon 36/12 latar `rgba(212,228,183,.16)` ikon `#D4E4B7`, judul 15 sp bold, sub 12,5 sp `#C4CEC3`, tombol aksi ("Ganti GH") latar `rgba(212,228,183,.14)` teks `#D4E4B7` 12,5 sp/600 radius 11 padding 8/10. Gelap: seperti U8.
- [ ] **Step 3:** Nama GH panjang ("UJI Pemulihan WR 09 Nov") elipsis satu baris; font 1,3 aksi turun ke bawah tetap berfungsi.
- [ ] **Step 4:** Pemeriksaan wajib; bandingkan strip di `FormPanen` dan hero di `Main`.
- [ ] **Step 5:** Commit `feat(desain): hero dan strip konteks bergradasi`.

### Tugas 4: Bagian form berstatus

**Files:**
- Modify: `feature/FormCanopy.kt:250-261`
- Create: `feature/FormSectionStatus.kt`
- Test: `android/app/src/test/java/com/inofarm/jogja/feature/FormSectionStatusTest.kt`

**Interfaces:**
- Produces:
  - `internal enum class FormSectionStatus { Idle, Complete, Problem }`
  - `internal fun sectionStatus(keys: List<String>, errors: Map<String, String>, complete: Boolean): FormSectionStatus` — Problem bila ada kunci error yang sama atau diawali salah satu `keys`; selain itu Complete bila `complete`; selain itu Idle.
  - `internal fun sectionStatusLabel(status: FormSectionStatus, idle: String): String` — Complete → "Lengkap", Problem → "Perlu diperbaiki", Idle → `idle` ("Wajib", "Opsional", "Belum diisi" sesuai artboard).
  - `FarmFormSection(title: String, status: FormSectionStatus = Idle, icon: FarmIcon? = null, tone: FarmTone = FarmTone.Neutral, idleLabel: String? = null, trailing: (@Composable () -> Unit)? = null, content)` — tanda tangan lama tetap kompatibel.

- [ ] **Step 1: Tes gagal** `FormSectionStatusTest`:
  - `sectionStatus(listOf("ec"), mapOf("ec_before" to "x"), true) == Problem`
  - `sectionStatus(listOf("ec"), emptyMap(), true) == Complete`
  - `sectionStatus(listOf("ec"), emptyMap(), false) == Idle`
  - `sectionStatusLabel(Complete, "Wajib") == "Lengkap"`, `sectionStatusLabel(Idle, "Opsional") == "Opsional"`
- [ ] **Step 2:** Jalankan; FAIL.
- [ ] **Step 3:** Implementasi. Kepala bagian (`.sh`): kotak ikon 36/12 tone, judul 15,5 sp/700 `weight(1f)`, status 12 sp/700 (`#2B503D` + ikon centang 15 untuk Complete, `#9A3029` untuk Problem, `#52665B` untuk Idle). Kartu: padding 14/16/16, radius 20, jarak 12, `farmCard()`; garis 1,5 dp `#2B503D` untuk Complete, `#9A3029` untuk Problem, tanpa garis untuk Idle (gelap: `ForestScheme.primary` / `ForestScheme.error`). Semantik kepala: `"$title, ${label.lowercase()}"`. Font ≥1,3: status pindah ke baris di bawah judul.
- [ ] **Step 4:** Tes PASS, pemeriksaan wajib.
- [ ] **Step 5:** Commit `feat(form): bagian form dengan tepi dan teks status`.

### Tugas 5: Isian, langkah, tombol dan bar bawah

**Files:**
- Modify: `feature/FormCanopy.kt:173-196` (`FarmFormHeader`, `FarmEntrySteps`), `:268-312` (`FarmFormBar`), `:425-447` (`FarmStepIndicator`)
- Modify: tempat `FinanceField` menggambar gaya Canopy (cari `LocalCanopyForm.current` di `feature/`)

- [ ] **Step 1:** Isian Canopy: tinggi minimum 50, radius 13, garis 1 dp `#D3DBCB`, fokus 1,5 dp `#2B503D`, teks 15 sp/500, label di atas 12,5 sp/600, petunjuk 12 sp `#52665B`, nominal besar 22 sp/700 dengan awalan "Rp" 15 sp/500 `#52665B`.
- [ ] **Step 2:** `FarmStepIndicator` untuk dua langkah: grid dua kolom jarak 8, padding samping 20, bar 5 dp radius 3 (`#2B503D` aktif/terlewati, `#D3DBCB` belum), label 12,5 sp rata tengah di bawah bar dengan jarak 6, aktif `#142B23`/700, lain `#52665B`; jarak dari label ke kartu berikut = 18 + 10 + 10 dp (nilai `ino.css` + suntingan pengguna di artboard form). Wizard tiga langkah memakai gaya yang sama. Semantik tetap "Langkah N dari 2, …".
- [ ] **Step 3:** Kepala form (`.top`): ikon tutup 48, judul 20 sp/700 letter-spacing −0,2, subjudul 13 sp `#52665B`, padding 20/16/8/8.
- [ ] **Step 4:** `FarmFormBar`: latar `#FFFDF4`, tanpa garis pemisah, bayangan atas `0 -6px 18px rgba(20,43,35,.08)`, padding 12/16/18, kolom 1fr / 1,4fr jarak 10; tombol utama 52 radius 16 `#2B503D` teks 15/700; tombol garis `#687970` teks 600; parameter baru `total: (@Composable () -> Unit)? = null` untuk kolom Total di kiri (kolom 1fr/1fr/1,4fr; penjualan 1,1/1/1,3).
- [ ] **Step 5:** Pemeriksaan wajib; tangkap `FormBiaya` terang/gelap/font 2,0, bandingkan.
- [ ] **Step 6:** Commit `feat(form): isian, penanda langkah dan bar bawah sesuai mockup`.

### Tugas 6: Gerbang fondasi (F0)

- [ ] **Step 1:** Tangkap semua layar `sebelum/` lagi ke `f0/`. Tidak ada layar yang lebih buruk (teks terpotong, kontras turun, elemen tumpang tindih). Catat di `f0/selisih.md`.
- [ ] **Step 2:** Jalankan instrumentasi terfokus dengan fixture: `FinanceAdminUiTest`, `FinanceAdminTest`, `FinanceOverviewUiTest`. Expected: lulus seperti baseline; perbaiki tag yang berubah.
- [ ] **Step 3:** Checklist antislop-ui untuk fondasi. Commit bila ada perbaikan: `fix(desain): gerbang fondasi F0`.

### Tugas 7: F1 Beranda dan greenhouse

Artboard → berkas (pembangun memverifikasi berkasnya dengan Grep sebelum mengubah):

| Artboard | Berkas |
|---|---|
| `Main`, `BerandaPerhatian` | `feature/managerhome/ManagerHomeCanopy.kt`, `ManagerHomeScreen.kt` |
| `Riwayat` | `feature/history/HistoryCanopy.kt`, `HistoryScreen.kt` |
| `GHDetail`, `GHPanen` | `feature/managerhome/ManagerDetailCanopy.kt`, `feature/harvest/HarvestPatternChart.kt` |
| `DetailPanen` | `feature/harvest/HarvestDetailCanopy.kt` |
| `TanamSaatIni` | `feature/managerhome/RunningPeriodSheet.kt` |
| `RekapPanen` | `feature/harvest/HarvestProgressScreen.kt` |
| `Pengukuran` | `feature/activities/MeasurementDashboard.kt` |
| `Wizard` | `feature/admin/GreenhouseWizard.kt` |
| `Catat` (sheet) | `feature/ManagerSheets.kt` |

- [ ] **Step 1:** Baca setiap artboard dan `ino.css`; tulis daftar elemen yang butuh data yang tidak ada (contoh dugaan: garis tren EC di `Pengukuran`, isi "Perlu perhatian"). Tanyakan semuanya ke pengguna sekaligus sebelum Step 2.
- [ ] **Step 2:** Ubah layar satu per satu sampai sama dengan artboard: tone tile per jenis (Global Constraints), satu hero per layar, header lain terang, teks label sesuai artboard.
- [ ] **Step 3:** Bandingkan setiap layar (Cara membandingkan 1–4); semua selisih diperbaiki atau tercatat sebagai diterima.
- [ ] **Step 4:** Pemeriksaan wajib + `FinanceOverviewUiTest` dan tes Riwayat yang ada.
- [ ] **Step 5:** Commit `feat(pengelola): F1 Beranda dan greenhouse sesuai mockup`.

### Tugas 8: F2 Catat dan form

| Artboard | Berkas |
|---|---|
| `FormKegiatan`, `FormKegiatan2` | `feature/activities/EntryForm.kt` |
| `FormPanen` | `feature/harvest/HarvestScreen.kt` |
| `FormPenjualan` | `feature/sales/SaleEntryScreen.kt`, `feature/customers/BuyerSection.kt` |
| `FormBiaya` | `feature/expenses/FinancialEntryScreen.kt` |
| `FormAset` | `feature/assets/AssetEntryScreen.kt` |
| `RingkasanForm` | `feature/FormCanopy.kt` (`FarmReviewFrame`) dan pemanggilnya |
| `DetailKegiatan` | `feature/ActivityDetailCanopy.kt` |

- [ ] **Step 1:** Seperti Tugas 7 Step 1.
- [ ] **Step 2:** Setiap bagian form memakai `FarmFormSection(status = sectionStatus(...))` dengan kunci error form itu dan label Idle dari artboard ("Wajib", "Opsional", "Belum diisi"). Panen: baris Layak berlatar `#D4E4B7`, Cacat `#FFF0D9`, chip `#FFFDF4`. Penjualan: tiga kartu tipe pembeli (terpilih garis 1,5 `#8A5414` latar `#F6EEDD`), panel hitungan `#F6EEDD`/`#6B4A1C`, track `#F2EADB`, Total amber di bar. Pembayaran: dua kartu radio (terpilih garis 1,5 `#2B503D` latar `#E6EBD9`). Ringkasan: baris dengan kotak ikon 36 tone + "Ubah", catatan Info di bawah.
- [ ] **Step 3:** Uji 360 dp: tiga kartu pembeli dan bar tiga kolom tidak terpotong (Review Focus 3).
- [ ] **Step 4:** Bandingkan semua layar; pemeriksaan wajib; tes `FinanceEntryUiTest` bagian pengelola (penjualan 8 tes, form kegiatan) dengan fixture.
- [ ] **Step 5:** Commit `feat(pengelola): F2 form dan ringkasan sesuai mockup`.

### Tugas 9: F3 Keuangan

| Artboard | Berkas |
|---|---|
| `Keuangan`, `KeuGrafik`, `BiayaNyata`, `RiwayatKeu` | `feature/financehome/FinanceOverviewScreen.kt` (+ `FinanceRoot.kt` bila riwayat keuangan di sana) |
| `BiayaStandar` | `feature/financehome/StandardCostScreen.kt` |
| `PenjualanMusim` | `feature/financehome/SeasonSalesScreen.kt` |
| `UnduhExcel` | `feature/financehome/SeasonExportSheet.kt` |
| `Evaluasi` | `feature/reports/SeasonReportScreen.kt` |
| `Investasi` | `feature/investments/InvestmentScreen.kt` |

- [ ] **Step 1:** Seperti Tugas 7 Step 1 (dugaan: penjualan per GH di `KeuGrafik`).
- [ ] **Step 2:** Grafik pindah ke kartu terang (satu hero per layar), blok Musim menjadi pemilih, rasio tetap tidak tampil, ikon mata biaya nyata tetap.
- [ ] **Step 3:** Bandingkan; pemeriksaan wajib; `FinanceOverviewUiTest` 7/7.
- [ ] **Step 4:** Commit `feat(pengelola): F3 Keuangan sesuai mockup`.

### Tugas 10: F4 Kelola

| Artboard | Berkas |
|---|---|
| `Kelola`, `PengaturanGH`, `Nonaktifkan`, `Akun`, `DetailAkun`, `DataMaster`, `UbahBahan` | `feature/admin/Kelola.kt`, `KelolaData.kt`, `AdminScreen.kt`, `AdminForm.kt` |
| `HargaPerorangan` | `feature/admin/ConsumerPriceScreen.kt` |
| `Pembeli` | `feature/customers/CustomerScreens.kt` (dibuka dari Keuangan) |

- [ ] **Step 1:** Seperti Tugas 7 Step 1.
- [ ] **Step 2:** Ubah layar; sakelar Terang/Gelap di Akun saya mengikuti `.tog` (52×30, `#2B503D`/`#D3DBCB`).
- [ ] **Step 3:** Bandingkan; pemeriksaan wajib; `FinanceAdminUiTest` + `FinanceAdminTest` 14/14.
- [ ] **Step 4:** Commit `feat(pengelola): F4 Kelola sesuai mockup`.

### Tugas 11: F5 Cek catatan dan status

| Artboard | Berkas |
|---|---|
| `CekInbox`, `CekDetail` | `feature/verification/ActivityVerificationScreen.kt` |
| `BelumTerkirim` | `feature/QueueScreen.kt` |
| `Lampiran` | `feature/attachments/AttachmentScreen.kt` |
| `Keadaan` | `core/design/CanopyKit.kt` (`FarmEmptyState`), `feature/FormCanopy.kt` (`FarmFormProblems`), kerangka memuat |
| `Umpan` | snackbar tersimpan di `feature/FinanceRoot.kt`, `FarmDiscardDialog` |

- [ ] **Step 1:** Seperti Tugas 7 Step 1. Catatan: teks dialog artboard `Umpan` ("Buang perubahan?") berbeda dari kode ("Buang isian ini?"); tanyakan mana yang dipakai.
- [ ] **Step 2:** Ubah layar; keputusan "Perlu diperbaiki" tetap merah (galat), "Sesuai" Good.
- [ ] **Step 3:** Bandingkan; pemeriksaan wajib; tes cek catatan yang ada dengan fixture.
- [ ] **Step 4:** Commit `feat(pengelola): F5 cek catatan dan status sesuai mockup`.

### Tugas 12: F6 Pekerja

**Files:** `feature/context/WorkerGreenhouseCards.kt`, `WorkerGreenhousePage.kt`, `WorkerDayAgenda.kt`, `HomeContextCard.kt`, `NutritionRun.kt`, `feature/activities/EntryForm.kt` (jalur pekerja), `feature/harvest/HarvestScreen.kt` (jalur pekerja), `feature/history/*` (Riwayat pekerja), sheet Catat pekerja di `FinanceRoot.kt`.

- [ ] **Step 1:** Tangkap Beranda, satu greenhouse, sheet Catat, form kegiatan/pengukuran/panen, Periksa dan Riwayat pekerja; bandingkan dengan `sebelum/`.
- [ ] **Step 2:** Pastikan komponen bersama tampil sama dengan versi pengelola; struktur, tombol "Simpan sebagai draf"/"Periksa"/"Kirim" dan dock dua tab tidak berubah. Bila ada yang tampak salah, tanya sebelum membuat varian pekerja.
- [ ] **Step 3:** Mode gelap, font 1,3/2,0, 360 dp; pemeriksaan wajib; `FinanceEntryUiTest` bagian pekerja dengan fixture (bandingkan dengan baseline 15 gagal lama).
- [ ] **Step 4:** Commit `feat(pekerja): F6 komponen bersama baru di layar pekerja`.

### Tugas 13: Bukti dan konteks

**Files:**
- Create: `docs/context/MANAGER_VISUAL_UPGRADE_EVIDENCE_20261129.md`
- Modify: `CLAUDE.md` (satu paragraf ringkasan di atas)

- [ ] **Step 1:** Tulis bukti: per fase, layar yang dibandingkan, selisih yang diterima, hasil tes (angka nyata), apa yang belum (ponsel fisik, TalkBack nyata).
- [ ] **Step 2:** Jalankan `python scripts/check-finance-context.py`. Expected: lulus.
- [ ] **Step 3:** Review seluruh branch (superpowers:requesting-code-review), perbaiki temuan nyata.
- [ ] **Step 4:** Commit `docs(konteks): bukti upgrade visual pengelola dan pekerja`. Tidak push dan tidak merge tanpa izin pengguna.
