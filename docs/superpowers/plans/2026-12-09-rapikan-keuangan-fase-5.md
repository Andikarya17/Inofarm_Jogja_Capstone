# Fase 5 Rapikan tab Keuangan Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking. Pengguna memilih **executing-plans, tanpa subagent**.

**Goal:** Pintu Laporan musim dan Kelayakan kebun pindah ke halaman utama Keuangan, lembar Alat keuangan hilang, Cadangan data pindah ke Kelola, dan bahasa Kelayakan kebun memakai bahasa pengelola.

**Architecture:** Android saja. Dua kartu `ResultCard` (dipindah apa adanya ke `feature/financehome/`) dirender di `Overview` di atas kartu Biaya nyata; lambda-nya dipindah dari `FinancialHub` ke `FinanceOverviewScreen` di `FinanceRoot`. Teks alasan dan kesimpulan Kelayakan dipetakan di `FarmFeasibilityData.kt` tanpa menyentuh `investmentConclusion` lama.

**Tech Stack:** Kotlin, Jetpack Compose Material3, JUnit (JVM), Compose UI test di emulator `Inofarm_Botanical_API30`.

**Spec:** `docs/superpowers/specs/2026-12-09-rapikan-keuangan-fase-5-design.md`

## Global Constraints

- Worktree `D:/Semester 7/Capstone 2/inofarm-keuangan`, branch `rapikan-keuangan-fase-5` (dasar `main` `1ea4956`). Folder utama tidak disentuh.
- Backend, `contracts/v2/*`, OpenAPI, migration, database: tidak berubah.
- Tidak disentuh: `InvestmentScreen.kt` (termasuk `investmentConclusion`), `SeasonReportScreen.kt`, ViewModel/repository/draf keduanya, cabang `investments.state.active`/`reports.state.active`, antrean, `LocalFinanceStore`, `OperationRoute`, `RecoveryBackupButton`.
- Bagian layar yang tidak disebut Berubah/Baru di spec tidak berubah. Teks baru hanya yang ada di spec.
- UI: `impeccable` + `antislop`; bukan `ponytail`.
- Build: `./scripts/build-android.ps1 -JavaHome "C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot"` (JVM 392 + tes baru, lint 0 error).
- Tes DB hanya `inofarm_test`. Commit per task sesudah build lulus.

## Review Focus

1. `rate_percent` dengan nol di belakang (pengelola mengetik "6,00" → server mengembalikan "6.00"): kalimat harus "6%", bukan "6,00%". → `BigDecimal(r).stripTrailingZeros().toPlainString().replace('.', ',')`; tes di Task 1.
2. Alasan server di luar tabel (mis. `Faktor1+r harus positif.`) tidak boleh bocor ke layar → kalimat umum; tes di Task 1.
3. `LocalRecoveryActions` null (akun tanpa RecoveryHost) → judul "Pemeliharaan" tidak tampil sendirian; diperiksa di Task 4 dengan membaca kode (KelolaHome di uji JVM tidak ada).
4. Huruf 2,0 / 360 dp: kartu bertumpuk, teks tidak terpotong → Task 2 memakai logika `stack` yang sama; dibuktikan di emulator (Task 6).
5. Keuangan saat memuat/galat/belum ada musim tetap menampilkan dua kartu → bagian dirender di luar `when`; dibuktikan di emulator (Task 6).

---

### Task 1: Bahasa Kelayakan kebun

**Files:**
- Modify: `android/app/src/main/java/com/inofarm/jogja/feature/investments/FarmFeasibilityData.kt:68-83`
- Test: `android/app/src/test/java/com/inofarm/jogja/FarmFeasibilityViewTest.kt`

**Interfaces:**
- Produces: `internal fun feasibilityReason(serverText: String): String`, `internal fun feasibilityConclusion(metrics: JSONObject, ratePercent: String): String?` (top-level, berkas yang sama). `ratePercent` = `rate_percent` mentah dari respons.

- [ ] **Step 1: Tes gagal.** Di `FarmFeasibilityViewTest`:
  - `everyServerReasonHasItsSentence`: untuk 12 baris tabel spec, `assertEquals(<kalimat>, feasibilityReason(<teks server>))`; `feasibilityReason("Faktor1+r harus positif.")` dan `feasibilityReason("x")` → `"Belum bisa dihitung dari data yang ada."`.
  - Perbarui `showsTheFourIndicatorsWithTheSharedFormat`: alasan DPP → `"Modal belum kembali dalam jumlah tahun ini. Coba tambah jumlah tahun."`; kesimpulan → `"Dengan bunga 6% per tahun, kas kebun belum menutup modal awal (NPV ${FarmFormat.money(BigDecimal("-1245121.81"))}). Belum layak dilihat dari NPV."`; `rate = "6.5"` → diawali `"Dengan bunga 6,5% per tahun,"`.
  - Perbarui `missingNpvHasNoConclusionAndNoAssetsExplainsWhy`: alasan NPV → `"Isi bunga per tahun dulu."` (sisanya tetap).
  - `positiveNpvIsLayak`: `example(npv = "250000.00", rate = "5.5").conclusion == "Dengan bunga 5,5% per tahun, kas kebun menutup modal awal (NPV ${FarmFormat.money(BigDecimal("250000.00"))}). Layak dilihat dari NPV."`
  - `trailingZerosInRateAreDropped`: `rate = "6.00"` → diawali `"Dengan bunga 6% per tahun,"`.
  - `provisionalNpvSaysSo`: metrik NPV dengan `"status":"provisional"` → kesimpulan diakhiri `" Hasil sementara karena ada data yang belum lengkap."` (tambah parameter `npvStatus` ke helper `metric`/`example`).
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests com.inofarm.jogja.FarmFeasibilityViewTest` (lewat JDK di atas) → FAIL (fungsi belum ada / teks lama).
- [ ] **Step 3:** Tulis kedua fungsi. `feasibilityReason` = `mapOf` berisi string persis tabel, `getOrElse` → kalimat umum (tanpa `contains`/regex). `feasibilityConclusion` sesuai spec bagian "Kalimat kesimpulan"; `{r}` lihat Review Focus 1. Di `from`: alasan metrik lewat `feasibilityReason`; `investmentConclusion(...)` diganti `feasibilityConclusion(metrics, data.getString("rate_percent"))`; urutan K2 tetap. Hapus import `investmentConclusion` bila ada.
- [ ] **Step 4:** Tes kelas itu → PASS.
- [ ] **Step 5:** Build penuh lulus, commit `fix(android): bahasa pengelola di Kelayakan kebun`.

### Task 2: Bagian "Laporan dan kelayakan" di halaman utama Keuangan

**Files:**
- Create: `android/app/src/main/java/com/inofarm/jogja/feature/financehome/FinanceShortcuts.kt` (`ResultCard` internal + `ReportShortcuts`)
- Modify: `feature/financehome/FinanceOverviewScreen.kt` (parameter + render), `feature/FinanceRoot.kt:1365-1389`, `feature/expenses/FinancialEntryScreen.kt:195-203` (hapus `ResultCard` private, sheet memakai yang internal sampai Task 3)

**Interfaces:**
- Produces: `@Composable internal fun ResultCard(label: String, detail: String, icon: FarmIcon, tag: String, modifier: Modifier, onClick: () -> Unit)` (isi identik), `@Composable internal fun ReportShortcuts(onSeasonReports: () -> Unit, onFarmFeasibility: () -> Unit)`.
- `FinanceOverviewScreen(..., onSeasonReports: () -> Unit, onFarmFeasibility: () -> Unit, ledger)` — tanpa nilai bawaan, diteruskan ke `Overview` sebagai parameter.

- [ ] **Step 1:** Pindah `ResultCard` apa adanya. `ReportShortcuts`: `Column(spacedBy(FarmSpace.Small))` berisi judul `"Laporan dan kelayakan"` (`titleMedium`, Bold, `heading()`, seperti "Antar musim · seluruh kebun") lalu dua kartu dengan logika `stack` dari lembar (`fontScale > 1.3f` → Column `fillMaxWidth`, selain itu Row `IntrinsicSize.Max` + `weight(1f).fillMaxHeight()`), label/detail/ikon/tag persis lembar.
- [ ] **Step 2:** Di `Overview`, panggil `ReportShortcuts(...)` setelah blok `when` dan sebelum `Surface` Biaya nyata (jarak dari `spacedBy(FarmSpace.Medium)` halaman).
- [ ] **Step 3:** `FinanceRoot`: berikan `onSeasonReports = { onFarmSeasonNav(FarmSeasonNav().openReports()); gh = null; tab = 0 }` dan `onFarmFeasibility = { feasibilityOpen = true }` ke `FinanceOverviewScreen`. Panggilan `FinancialHub` belum diubah.
- [ ] **Step 4:** Build penuh lulus; commit `feat(android): Laporan musim dan Kelayakan kebun di halaman utama Keuangan`.

### Task 3: Hapus lembar Alat keuangan dari Biaya nyata

**Files:**
- Modify: `feature/expenses/FinancialEntryScreen.kt:65-77,92,132-143,149-218`, `feature/FinanceRoot.kt:1386-1389`

**Interfaces:**
- `FinancialHub(...)` kehilangan `reports`, `investments`, `onSeasonReports`, `onFarmFeasibility`; `sales` tetap.

- [ ] **Step 1:** Hapus `showTools`, `OutlinedButton` `finance-tools`, seluruh `ModalBottomSheet`, `FinanceTool`. `Notice` tetap (dipakai baris lain). `expense-new`: `Modifier.fillMaxWidth().heightIn(...)` ganti `weight(1.25f)`; `Row` pembungkus boleh tetap. Bersihkan import yang tak terpakai (`ModalBottomSheet`, `rememberModalBottomSheetState`, `FarmSheetHeading`, `verticalScroll`, dll. hanya bila grep menunjukkan tidak dipakai lagi).
- [ ] **Step 2:** `FinanceRoot`: hapus `reports,investments` posisional dan dua lambda named dari panggilan `FinancialHub`.
- [ ] **Step 3:** Build penuh lulus (instrumentasi baru dikompilasi di Task 5; `assembleDebugAndroidTest` boleh merah di antara Task 3–5 hanya bila helper lama masih memanggil tag; helper tidak memanggil simbol Kotlin yang dihapus, jadi harus tetap hijau). Commit `refactor(android): lembar Alat keuangan dihapus dari Biaya nyata`.

### Task 4: Cadangan data di Kelola

**Files:**
- Modify: `feature/admin/Kelola.kt:174-182`

- [ ] **Step 1:** Di `KelolaHome` baca `val recovery = com.inofarm.jogja.feature.recovery.LocalRecoveryActions.current`; antara blok `master` dan `me-head`: `if (recovery != null) { item("maintenance-head") { KelolaSectionTitle("Pemeliharaan") }; item("maintenance") { KelolaCard { RecoveryBackupButton() } } }`.
- [ ] **Step 2:** Pastikan (grep `RecoveryHost(` di `FinanceRoot`) bahwa tab Kelola ada di dalam `RecoveryHost`. Bila tidak, berhenti dan tanya.
- [ ] **Step 3:** Build lulus; commit `feat(android): Cadangan data pindah ke Kelola`.

### Task 5: Tes instrumentasi ke tempat baru

**Files:**
- Modify: `androidTest/.../FinanceNavigationActions.kt:140-149`, `FinanceEntryUiTest.kt` (±1000, ±1511, ±1812, ±2548, ±2600/2616), `FinanceRecoveryUiBackendDeviceTest.kt:30-34`. `FinanceRecoveryTest.kt` merender `RecoveryBackupButton` langsung → dibiarkan.

**Interfaces:**
- Produces: `FinanceTestRule.openFinanceShortcut(tag: String)` (selectFinanceTab(2), tunggu `finance-overview`, `performScrollToNode(hasTestTag(tag))`, klik); `FinanceTestRule.openRecoveryFromKelola()` (selectFinanceTab(3), tunggu `manage-list`, scroll ke `recovery-open`, klik). `openFinanceTools`/`clickFinanceTool` dihapus.

- [ ] **Step 1:** Helper di atas.
- [ ] **Step 2:** ±1000: ganti `openFinanceTools` s/d `finance-tools-close` dengan `rule.onNodeWithTag("finance-tools").assertDoesNotExist()` dan `readyNode("expense-new")` tampil + `assertIsEnabled()`; tangkapan `manager-finance-tools` dihapus; loop `gone` ikut dipertahankan sebagai `assertDoesNotExist` di halaman Biaya nyata.
- [ ] **Step 3:** ±1511 (responsif): sebelum `openFinanceLedger`, `rule.selectFinanceTab(2)` lalu scroll `finance-overview` ke `investment-open` dan `assertIsDisplayed()`; sesudah `historyList` di ledger: `finance-tools`, `expense-asset-new`, `asset-new`, `depreciation-new` tidak ada. Baris `captureSecondary("tools-responsive")`, `Espresso.pressBack()`, `historyList.assertIsDisplayed()` terakhir dihapus karena tidak ada lembar yang ditutup.
- [ ] **Step 4:** ±1812 walkthrough: hapus `openFinanceTools`, `allocation-new`, tangkapan `manager-walk-tools-no-scope` dan `pressBack`-nya. Loop: `report-open → season-report-list` dan `investment-open → farm-feasibility` lewat `openFinanceShortcut`; `recovery-open` lewat `openRecoveryFromKelola()`; sesudah Back dari Laporan musim pastikan `finance-home-list` (Beranda) lalu `selectFinanceTab(2)`.
- [ ] **Step 5:** ±2548: hapus `openFinanceTools` dan `finance-tools-close`; sesudah `choose("expense-gh",gh)` periksa `finance-tools`, `asset-new`, `depreciation-new` tidak ada.
- [ ] **Step 6:** ±2600/±2616: ganti `rule.clickFinanceTool("investment-open")` dengan `rule.runOnUiThread { ViewModelProvider(rule.activity)[InvestmentViewModel::class.java].show(gh) }`. Bila `investment-list` tidak muncul di emulator: berhenti dan tanya.
- [ ] **Step 7:** `FinanceRecoveryUiBackendDeviceTest`: `rule.openRecoveryFromKelola()`; akhir `rule.onNodeWithTag("recovery-open").assertExists()`.
- [ ] **Step 8:** `assembleDebugAndroidTest` lulus; commit `test(android): tes instrumentasi memakai pintu baru Keuangan dan Kelola`.

### Task 6: Verifikasi akhir, bukti, PR

- [ ] Baseline `FinanceEntryUiTest` penuh di emulator: dijalankan **sebelum Task 1** pada `e3306c2` (belum ada baseline tercatat per nama tes), lalu sekali lagi sesudah Task 5. Catat baru-gagal (harus 0) dan baru-lulus. Juga `FinanceRecoveryTest`, `FinanceOverviewUiTest`.
- [ ] Build penuh; `./scripts/test-backend.ps1` (532); `check-finance-contracts.py`; `git diff 1ea4956 --stat -- backend contracts` kosong.
- [ ] Emulator terang + Laravel `php -S` + `inofarm_test` (+ `scripts/feasibility-device-fixture.php`): langkah 4 spec, huruf 2,0 dan 360 dp. Matikan emulator.
- [ ] `docs/context/RAPIKAN_KEUANGAN_FASE_5_EVIDENCE_20261209.md` + paragraf `CLAUDE.md`. Commit, fetch, push, PR ke `main` (tanpa merge) berisi hasil, keputusan sendiri, yang ditunda.
