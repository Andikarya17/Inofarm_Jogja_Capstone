# Fase 5: Rapikan tab Keuangan

Status: draf, menunggu persetujuan pengguna (9 Desember 2026). Langkah berikutnya sesudah disetujui: superpowers:writing-plans.

- Induk: [alur keuangan satu form](2026-12-08-alur-keuangan-satu-form-design.md), bagian "Arah Fase 2–5".
- Dasar di `main` `1ea4956`: Fase 1 belanja, Fase 2 beli aset, Fase 3 laporan musim, Fase 4 kelayakan kebun (PR #108).
- Ditulis cukup rinci untuk model menengah (Sonnet). Bila pelaksana menemukan hal yang tidak dijawab spec ini, **berhenti dan tanya pengguna**, jangan menebak.
- **Android saja.** Backend, API, kontrak, migration dan database tidak berubah.

## Maksud

Arah yang disetujui 8 Desember 2026: "sheet Alat keuangan dihapus; tab Keuangan memuat Biaya musim, Penjualan, Uang keluar, Laporan musim, dan Kelayakan kebun."

Kondisi di `1ea4956`:
- **Laporan musim dan Kelayakan kebun tersembunyi.** Dari tab Keuangan keduanya hanya bisa dicapai lewat Biaya nyata → tombol **Alat keuangan** → lembar bawah → kartu. Halaman utama Keuangan tidak menyebut keduanya.
- **Lembar Alat keuangan memuat tiga hal:**
  - "Catat penjualan lunas", yang dobel karena sudah ada di kartu Penjualan dan tombol Catat;
  - kartu Laporan musim dan Kelayakan kebun;
  - **Cadangan data** (backup).
- **Layar Kelayakan kebun masih memakai bahasa mesin hitung.** Contohnya "Diskonto belum dipilih." dan "Solver awal hanya mendukung CF setelah investasi>=0…". Kalimat kesimpulannya juga menyebut "diskonto" dan "Skenario", padahal isiannya bernama Bunga dan halaman ini bukan skenario.
- **Dua tes instrumentasi lama gagal** sejak Fase 4, karena masih mengetuk kartu lama.

Fase 5 menyelesaikan keempatnya.

## Keputusan yang sudah ada (jangan diubah)

- **Pendekatan A, "rapikan tampilan saja"** (dipilih pengguna 9 Desember 2026). `InvestmentScreen`, `SeasonReportScreen`, ViewModel, repository, penyimpanan lokal, sinkronisasi dan rute server untuk skenario investasi dan laporan musim lama **tetap ada**. Satu-satunya jalan ke layar lama yang tersisa adalah daftar "belum terkirim", untuk catatan lama yang mungkin masih antre. Jalan itu tidak disentuh.
- Tanpa laba, R/C, B/C, BEP (keputusan 8 Desember).
- Keputusan Fase 4 K1–K4 tetap berlaku. K2: modal awal Rp0 menampilkan "Kesimpulan muncul setelah ada aset tercatat." sebagai pengganti kalimat kesimpulan.
- Aturan UI proyek:
  - bagian layar yang tidak disebut **Berubah** atau **Baru** di spec ini tidak boleh berubah;
  - UI mengikuti skill `impeccable` + `antislop`, bukan `ponytail`;
  - emulator hanya `Inofarm_Botanical_API30`, mode terang, dimatikan sesudah dipakai.

## Pendekatan

| Pilihan | Isi | Untung/rugi |
|---|---|---|
| **A. Rapikan tampilan (dipilih)** | Lembar dihapus, dua kartu di halaman utama Keuangan, Cadangan data ke Kelola, bahasa Kelayakan dirapikan, tes diperbaiki. Layar lama tetap ada di kode. | Risiko kecil, perubahan hanya di beberapa berkas UI. Kode lama tetap ada tanpa pintu masuk biasa. |
| B. A + hapus layar lama | Seperti A, ditambah hapus `InvestmentScreen`, `SeasonReportScreen`, form dan tesnya (±1.100 baris). | Kode lebih bersih, tapi menyentuh antrean dan tes instrumentasi lama, dan catatan antre lama tidak bisa dibuka lagi. |
| C. Hapus sampai server | Rute `investment-*` dan `season-reports` ikut dihapus. | Melanggar aturan "kontrak lama tetap diterima" dan bisa memutus histori. Ditolak. |

## Tujuan, non-tujuan, anti-tujuan

**Tujuan**
- Halaman utama Keuangan punya pintu ke **Laporan musim** dan **Kelayakan kebun**.
- Lembar "Alat keuangan" dan tombolnya hilang.
- **Cadangan data** tetap bisa dibuka, sekarang dari Kelola.
- Semua teks di layar Kelayakan kebun memakai bahasa pengelola. Tidak ada lagi "diskonto", "skenario", "solver", "CF" atau "faktor1+r".
- Tes instrumentasi yang memakai lembar lama diarahkan ke tempat baru. `managerWalkthroughVisitsPickersScheduleToolsAndAdminWithoutSubmitting` dan `investmentWorkspaceRecreationAndLogoutKeepLatestIncompleteRawInput` tidak lagi gagal karena kartu atau lembar yang hilang.

**Non-tujuan**
- Menghapus layar, data lokal, sinkronisasi atau rute server lama (pendekatan B/C).
- Mengganti nama "Biaya nyata" menjadi "Uang keluar". Nama ini sudah dipakai di kartu, bar atas dan bukti Fase 1–4. Mengganti nama berarti mengubah bagian yang tidak diminta.
- Mengubah teks dari server. `InvestmentEvaluation` tetap mengirim alasan apa adanya, karena laporan investasi lama yang sudah terbit memakainya. Penerjemahan dilakukan di Android, hanya untuk layar Kelayakan kebun.
- Memperbaiki judul bar atas yang terpotong pada huruf 2,0. Itu komponen bersama dan butuh keputusan tersendiri.
- Memindahkan halaman Laporan musim. Ia tetap tinggal di tab Beranda seperti di Fase 3: kartu di Keuangan berpindah ke tab Beranda, dan Kembali dari daftarnya mendarat di Beranda.
- Menyentuh tes `FinanceEntryUiTest` yang sudah gagal sebelum Fase 5 (baseline ±47) di luar langkah yang memakai lembar lama.

**Anti-tujuan (gagal walau jalan)**
- Ada angka keuangan yang berubah. Fase ini hanya memindahkan pintu dan teks.
- Pengelola kehilangan jalan ke Cadangan data, Laporan musim, Kelayakan kebun, atau ke "Catat penjualan".
- Catatan lama di daftar "belum terkirim" tidak bisa dibuka lagi.
- Kalimat baru di Kelayakan kebun menyatakan sesuatu yang tidak sesuai hitungan server, misalnya menyuruh mengisi bunga padahal yang kurang adalah kas.

## Android

### Berubah: halaman utama Keuangan (`feature/financehome/FinanceOverviewScreen.kt`)

Tambah satu bagian **Baru** tepat **di atas** kartu "Biaya nyata" (kartu bergaris putus-putus). Bagian ini selalu tampil, juga saat belum ada musim, saat memuat, dan saat offline: halaman tujuannya sudah menangani keadaan kosong dan offline sendiri.

```
Laporan dan kelayakan                       ← judul bagian, heading
┌──────────────────────┐ ┌──────────────────────┐
│ [ikon Report]        │ │ [ikon Investment]    │
│ Laporan musim        │ │ Kelayakan kebun      │
│ Biaya musim dan      │ │ Modal, arus kas per  │
│ penjualan per        │ │ tahun, NPV, IRR dan  │
│ greenhouse, dari     │ │ waktu balik modal    │
│ salinan saat ditutup │ │                      │
└──────────────────────┘ └──────────────────────┘
┌ Biaya nyata ─ ─ ─ ─ ─ ─ ─ ─ ─ ─ ─ ─ (tetap) ┐
```

Aturannya:
- **Dua kartu** memakai composable `ResultCard` yang sekarang `private` di `expenses/FinancialEntryScreen.kt`.
  - Pindahkan `ResultCard` ke `feature/financehome/` dan jadikan `internal`. Isinya tidak boleh berubah: label, teks detail, ikon `FarmIcon.Report`/`FarmIcon.Investment`, dan tag `report-open`/`investment-open`.
  - Tata letaknya sama dengan di lembar lama: berdampingan sama tinggi (`IntrinsicSize.Max`), bertumpuk penuh lebar bila `fontScale > 1.3f`. Salin logika `stack` yang ada.
- **Judul bagian:** "Laporan dan kelayakan", gaya sama dengan judul "Antar musim · seluruh kebun" (`titleMedium`, Bold, `semantics { heading() }`). Jarak antarbagian mengikuti `Column` halaman yang ada.
- **Parameter baru `FinanceOverviewScreen`:**
  - `onSeasonReports: () -> Unit` dan `onFarmFeasibility: () -> Unit`, tanpa nilai bawaan. Teruskan ke `Overview` lewat parameter, sama seperti `openLedger`.
  - Bagian ini dirender di `Overview`, di luar blok musim terpilih, langsung sebelum `Surface` Biaya nyata.

### Berubah: `feature/FinanceRoot.kt`

- `FinanceOverviewScreen(...)` menerima kedua lambda. Isinya dipindah dari panggilan `FinancialHub`:
  - `onSeasonReports = { onFarmSeasonNav(FarmSeasonNav().openReports()); gh = null; tab = 0 }`
  - `onFarmFeasibility = { feasibilityOpen = true }`
- Panggilan `FinancialHub(...)` tidak lagi mengirim `reports`, `investments`, `onSeasonReports`, `onFarmFeasibility` (lihat bagian berikut).
- Tidak ada perubahan lain. Penanganan `feasibilityOpen` (Kembali, dock, `openHomeDestination`) sudah ada sejak Fase 4.

### Berubah: halaman Biaya nyata (`feature/expenses/FinancialEntryScreen.kt`, `FinancialHub`)

- **Hapus:**
  - state `showTools`, tombol `OutlinedButton` "Alat keuangan" (tag `finance-tools`), dan seluruh `ModalBottomSheet` "Alat keuangan", termasuk "Catat penjualan lunas" (`sale-new`), bagian "Hitung hasil" dan "Pemeliharaan";
  - `FinanceTool` dan `Notice`, bila sesudah itu tidak dipakai lagi di berkas ini. Cek dengan grep sebelum menghapus.
- **Tombol "Catat pembayaran"** (`expense-new`) mengisi penuh lebar baris (`Modifier.fillMaxWidth()` sebagai ganti `weight(1.25f)`). Teks, warna, bentuk, tinggi dan perilaku `enabled` tetap.
- **Parameter yang hilang dari `FinancialHub`:** `reports`, `investments`, `onSeasonReports`, `onFarmFeasibility`, karena hanya dipakai lembar. `sales` tetap, karena dipakai `onEdit` penjualan.
- Sisanya tetap: kartu pembayaran bulan ini, pilihan greenhouse, chip riwayat, daftar.

### Berubah: Kelola (`feature/admin/Kelola.kt`)

Tambah satu bagian **Baru** di antara "Data master" dan "Akun saya":

```
Pemeliharaan                         ← KelolaSectionTitle
┌─────────────────────────────────┐
│ [ikon Backup] Cadangan data   > │  ← RecoveryBackupButton()
│               Buat dan cek cadangan
└─────────────────────────────────┘
```

- Dibungkus `item("maintenance-head") { KelolaSectionTitle("Pemeliharaan") }` dan `item("maintenance") { KelolaCard { RecoveryBackupButton() } }`.
- `RecoveryBackupButton` tidak diubah: tag `recovery-open`, teks, ikon, dan `return` bila `LocalRecoveryActions` tidak ada. `KelolaHome` sudah berada di dalam `RecoveryHost`, jadi tombolnya muncul untuk pengelola seperti di lembar lama.
- Bila `LocalRecoveryActions` null, judul "Pemeliharaan" jangan tampil sendirian. Baca `LocalRecoveryActions.current` di `KelolaHome` dan lewati kedua `item` bila null.
- Tombol tidak diberi status nonaktif baru (di lembar lama pun selalu aktif). Jangan menambah parameter ke `RecoveryBackupButton`.

### Berubah: bahasa layar Kelayakan kebun (`feature/investments/FarmFeasibilityData.kt`)

**1. Alasan per indikator.** `FarmFeasibilityView.from` sekarang memakai alasan pertama dari server apa adanya. Ganti dengan `feasibilityReason(serverText: String): String` (internal, di berkas yang sama), yang memetakan teks server persis (sama sampai titik) ke kalimat berikut:

| Teks server | Kalimat di layar |
|---|---|
| `Diskonto belum dipilih.` | Isi bunga per tahun dulu. |
| `DPP memerlukan diskonto yang diketahui dan faktor1+r positif.` | Isi bunga per tahun dulu. |
| `Ada arus kas tahunan yang belum diketahui.` | Ada tahun yang kasnya belum diketahui. Lihat Arus kas per tahun. |
| `IRR memerlukan seluruh arus kas tahunan diketahui.` | Ada tahun yang kasnya belum diketahui. Lihat Arus kas per tahun. |
| `Arus kas sebelum pemulihan belum diketahui; pemulihan pertama belum dapat ditentukan.` | Ada tahun yang kasnya belum diketahui. Lihat Arus kas per tahun. |
| `Arus kas setelah pemulihan pertama belum seluruhnya diketahui.` | Ada tahun yang kasnya belum diketahui. Lihat Arus kas per tahun. |
| `Investasi awal belum diketahui.` | Belum ada modal awal. Catat aset lewat Catat → Uang keluar → Beli aset. |
| `IRR memerlukan investasi awal positif yang diketahui.` | Belum ada modal awal. Catat aset lewat Catat → Uang keluar → Beli aset. |
| `Waktu pengembalian memerlukan investasi awal positif yang diketahui.` | Belum ada modal awal. Catat aset lewat Catat → Uang keluar → Beli aset. |
| `Solver awal hanya mendukung CF setelah investasi>=0 dengan setidaknya satu positif; seri ini di luar cakupan.` | IRR hanya bisa dihitung bila kas setiap tahun tidak minus dan ada yang plus. |
| `Solver tidak memperoleh akar dalam batas bracket/iterasi; indikator lain tetap independen.` | IRR tidak ditemukan untuk arus kas ini. Indikator lain tetap berlaku. |
| `Modal belum kembali dalam jumlah tahun skenario.` | Modal belum kembali dalam jumlah tahun ini. Coba tambah jumlah tahun. |
| teks lain yang tidak dikenal | Belum bisa dihitung dari data yang ada. |

- Pemetaan dibuat dengan `when` atau `mapOf` berisi string persis dari tabel. Jangan memakai `contains` atau regex, supaya perubahan teks di server langsung terlihat di tes JVM.
- Alasan tetap hanya tampil saat nilainya `null`, seperti di Fase 4.

**2. Kalimat kesimpulan.** Ganti panggilan `investmentConclusion(metrics, "<r>%")` di `FarmFeasibilityView.from` dengan fungsi baru `feasibilityConclusion(metrics: JSONObject, ratePercent: String): String?` di berkas yang sama. `investmentConclusion` di `InvestmentScreen.kt` **tidak diubah**, karena layar lama masih memakainya.

- NPV `null`: kembalikan `null`.
- NPV ≥ 0: `Dengan bunga {r}% per tahun, kas kebun menutup modal awal (NPV {Rp…}). Layak dilihat dari NPV.`
- NPV < 0: `Dengan bunga {r}% per tahun, kas kebun belum menutup modal awal (NPV {Rp…}). Belum layak dilihat dari NPV.`
- Bila `metrics.NPV.status == "provisional"`, tambahkan ` Hasil sementara karena ada data yang belum lengkap.`
- `{r}` adalah `rate_percent` dari respons dengan titik diganti koma, tanpa nol tambahan. Contoh: "6" → "6", "5.5" → "5,5". `{Rp…}` memakai `FarmFormat.money`, sama seperti fungsi lama.
- Urutan aturan K2 tetap: NPV null → tidak ada kalimat; modal awal Rp0 → "Kesimpulan muncul setelah ada aset tercatat."; selain itu `feasibilityConclusion`.

**3. Teks lain** di `FarmFeasibilityScreen.kt` tidak berubah. Contohnya label isian, petunjuk, "Isian berubah. Tekan Hitung untuk melihat hasilnya." dan "Bahan pertimbangan, bukan keputusan otomatis…".

### Tidak berubah (jangan disentuh)

- `InvestmentScreen.kt`, `SeasonReportScreen.kt`, ViewModel, repository dan draf keduanya. Begitu juga cabang `investments.state.active` / `reports.state.active` di `FinanceRoot`, penanganan antrean `investmentQueueKinds` dan `season_report`, `LocalFinanceStore`, `OperationRoute`.
- Backend, `contracts/v2/*`, OpenAPI.
- Kartu dan isi lain di halaman utama Keuangan: chip musim, TC, rincian biaya, penjualan, per GH, Antar musim, kartu Biaya nyata beserta empat tombolnya, dan Excel.
- Bagian lain di Kelola.

## Tes

### JVM (wajib, `android/app/src/test/`)

Tambahkan ke `FarmFeasibilityViewTest.kt`, atau berkas baru `FarmFeasibilityTextTest.kt`:
1. `feasibilityReason` untuk **setiap** baris tabel di atas memberi kalimat yang persis, dan teks tak dikenal memberi "Belum bisa dihitung dari data yang ada."
2. `FarmFeasibilityView.from` dengan NPV null dan alasan "Diskonto belum dipilih." menampilkan "Isi bunga per tahun dulu." di metrik NPV.
3. **Kesimpulan:**
   - NPV −1245121.81, bunga "6", modal Rp10.000.000 → `Dengan bunga 6% per tahun, kas kebun belum menutup modal awal (NPV −Rp1.245.121,81). Belum layak dilihat dari NPV.` Tanda minus dan format Rupiah ikuti keluaran `FarmFormat.money` yang ada; ambil string pastinya dari fungsi itu, jangan diketik ulang.
   - NPV positif, bunga "5.5" → kalimat "Layak" dengan "5,5%".
   - Status `provisional` → kalimat diakhiri "Hasil sementara karena ada data yang belum lengkap."
   - Modal awal 0 → "Kesimpulan muncul setelah ada aset tercatat." (tes K2 yang ada tetap lulus).
4. Tes Fase 4 yang ada tetap lulus. Bila ada tes yang memeriksa teks alasan lama, perbarui ke teks baru dan sebutkan di bukti.

### Instrumentasi (`android/app/src/androidTest/`)

Arahkan ulang helper dan tes yang memakai lembar lama. Jangan mengubah tes lain.

- `FinanceNavigationActions.kt`:
  - Ganti `openFinanceTools()` dengan `openFinanceShortcut(tag: String)`. Helper ini membuka tab Keuangan, menunggu `finance-overview`, `performScrollToNode(hasTestTag(tag))`, lalu klik.
  - `clickFinanceTool(tag)` diganti dengan dua jalan. `report-open`/`investment-open` lewat `openFinanceShortcut`. `recovery-open` lewat helper baru `openRecoveryFromKelola()`: `selectFinanceTab(3)` (tab Kelola pengelola), tunggu `manage-list`, `performScrollToNode(hasTestTag("recovery-open"))`, lalu klik.
  - Hapus helper yang tidak dipakai lagi.
- `FinanceEntryUiTest.kt`:
  - **Baris ±1000–1005:** pemeriksaan `sale-new` di lembar dan `finance-tools-close` diganti pemeriksaan bahwa `finance-tools` **tidak ada** di halaman Biaya nyata, dan bahwa `expense-new` tampil dan bisa diketuk. Tangkapan `manager-finance-tools` dihapus.
  - **Baris ±1511–1514:** `investment-open` diperiksa di halaman utama Keuangan.
  - **Baris ±1812–1825** (`managerWalkthroughVisitsPickersScheduleToolsAndAdminWithoutSubmitting`):
    - `allocation-new` sudah tidak ada sejak Fase 1. Hapus pemeriksaan itu.
    - Tujuan `investment-open` sekarang `farm-feasibility`, bukan `investment-list`.
    - `recovery-open` dibuka dari Kelola.
    - Kembali dari Laporan musim tetap mendarat di Beranda.
  - **Baris ±2548–2550** (`assetHubRemainsScrollableWithFont200Percent`): `openFinanceTools()` dan `finance-tools-close` dihapus. Gantinya, sesudah `choose("expense-gh",gh)`, periksa bahwa `finance-tools`, `asset-new` dan `depreciation-new` tidak ada. Sisa tes tetap.
  - **Baris ±2600 dan ±2616** (`investmentWorkspaceRecreationAndLogoutKeepLatestIncompleteRawInput`): tes ini menguji `InvestmentScreen` lama, yang sekarang tidak punya pintu biasa. Tes ini sudah mengambil `ViewModelProvider(rule.activity)[InvestmentViewModel::class.java]`. Ganti kedua `rule.clickFinanceTool("investment-open")` dengan `rule.runOnUiThread { ViewModelProvider(rule.activity)[InvestmentViewModel::class.java].show(gh) }`, sesudah `choose("expense-gh",gh)`. `InvestmentViewModel.show(gh: String)` sudah ada. Langkah lain dan semua pemeriksaan tetap. Bila cara ini tidak memunculkan `investment-list`, **berhenti dan tanya pengguna**. Jangan membuat pintu baru di UI.
- `FinanceRecoveryUiBackendDeviceTest.kt` baris ±30–34: buka `recovery-open` dari Kelola. Ganti `assertExists` pada `finance-tools` dengan pemeriksaan bahwa `recovery-open` masih ada sesudah dialog ditutup.
- `FinanceRecoveryTest.kt`: periksa cara tes ini memasang `recovery-open`. Bila langsung merender `RecoveryBackupButton`, biarkan.

Jalankan di emulator `Inofarm_Botanical_API30` dengan fixture (tanpa backend nyata):
- `FinanceEntryUiTest`, penuh. Bandingkan dengan baseline dan catat tes yang **baru** gagal (harus nol) dan yang **baru** lulus.
- `FinanceRecoveryTest` dan `FinanceOverviewUiTest`.
- `FinanceRecoveryUiBackendDeviceTest` hanya bila Laravel nyata + `inofarm_test` disiapkan. Bila tidak, tulis "tidak dijalankan" di bukti.

## Verifikasi akhir

1. `./scripts/build-android.ps1 -JavaHome "C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot"`: build, JVM (392 + tes baru) dan lint 0 error.
2. `./scripts/test-backend.ps1` tetap 532 lulus. Backend tidak berubah, jadi ini hanya pemeriksaan bahwa tidak ada berkas backend yang ikut tersentuh.
3. `scripts/check-finance-contracts.py` lulus.
4. **Emulator, mode terang, dengan Laravel nyata + `inofarm_test`.** Pakai `scripts/feasibility-device-fixture.php` dari Fase 4 bila cocok.
   - Keuangan → gulir ke bawah: bagian "Laporan dan kelayakan" tampil di atas Biaya nyata. Ketuk Laporan musim → daftar laporan di Beranda. Ketuk Kelayakan kebun → halaman Kelayakan; Kembali → Keuangan.
   - Biaya nyata: tidak ada tombol Alat keuangan; Catat pembayaran penuh lebar.
   - Kelola: bagian Pemeliharaan → Cadangan data membuka dialog cadangan.
   - Kelayakan tanpa bunga: NPV "Belum bisa dihitung" dengan "Isi bunga per tahun dulu." Dengan bunga 6: kalimat "Dengan bunga 6% per tahun…".
   - Huruf 2,0 dan 360 dp: kedua kartu bertumpuk dan teks tidak terpotong.
5. Bukti di `docs/context/RAPIKAN_KEUANGAN_FASE_5_EVIDENCE_<tanggal>.md`, berisi:
   - hasil tiap langkah di atas;
   - daftar tes instrumentasi yang diubah;
   - perbandingan `FinanceEntryUiTest` dengan baseline;
   - yang belum diuji (ponsel fisik, TalkBack, mode gelap).
   Tambahkan satu paragraf ringkas ke `CLAUDE.md` mengikuti pola paragraf fase lain.

## Aturan kerja

- Branch `rapikan-keuangan-fase-5` dari `main` `1ea4956`. Spec ini sudah di branch itu.
- Commit per langkah setelah build lulus. Fetch sebelum push; jangan force-push; jangan merge ke main tanpa permintaan pengguna.
- Jangan menjalankan `migrate`, `migrate:fresh`, seed, restore atau `scripts/local-database.ps1` terhadap `inofarm_finance_local` atau database pengguna lain. Tes hanya di `inofarm_test`.
- Jangan stage `.env`, dump, log, build, `outputs`, `vendor`, `.tools`.
- Folder utama `D:/Semester 7/Capstone 2/inofarm-jogja---hydroponic-iot-&-nutrition-manager` (branch `riwayat-lembar-isian`) jangan disentuh.

## Diserahkan ke pelaksana

- Nama dan letak helper tes baru, selama tes yang dipakai pengguna (daftar di atas) mengikuti aturannya.
- Berkas tujuan `ResultCard` di `feature/financehome/`: berkas sendiri atau di `FinanceOverviewScreen.kt`.
- Jarak vertikal persis bagian baru, selama memakai token `FarmSpace` yang ada dan sama dengan jarak antarbagian di sekitarnya.

Yang **bukan** keputusan pelaksana dan harus ditanyakan: urutan atau letak bagian lain di Keuangan atau Kelola, teks apa pun di luar tabel dan kalimat di spec ini, dan menghapus berkas atau kode di luar daftar "Hapus".
