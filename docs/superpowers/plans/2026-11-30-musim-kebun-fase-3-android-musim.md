# Musim kebun Fase 3: Android pengelola — Beranda musim, Buat musim, Halaman musim — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Pengelola bisa membuat musim, memasukkan greenhouse, melihat musim berjalan di Beranda, membuka Halaman musim (Mulai semai, Tambah/Keluarkan GH, Ubah, Tutup dengan konfirmasi, Buka kembali, salinan beku), dan HP siap menyimpan data tingkat kebun dari feed.

**Architecture:** Fitur baru di `feature/farmseason/`. Musim kebun dibaca dan ditulis online lewat `FarmSeasonRepository` (pola `FinanceHomeRepository.save`: ambil `sync_epoch`, kirim envelope, tunggu respons). Daftar musim terakhir disimpan di tabel `manager_home_cache` yang sudah ada dengan `selection` = `__farm_seasons__`, sehingga Beranda tetap tampil saat offline tanpa mengubah schema SQLite. Baris feed tingkat kebun (`greenhouse_id` null) disimpan dengan GH sentinel `__farm__` yang selalu terlihat oleh peran pengelola.

**Tech Stack:** Kotlin, Jetpack Compose Material3, komponen Canopy yang ada (`FormCanopy.kt`, `CanopyKit.kt`, `FarmFormFrame`, `FarmFullScreenDialog`, `FarmEmptyState`, `FarmSegmentedTabs`), JUnit (JVM), Compose UI test dengan fixture `object : FinanceApi`.

**Spec:** [docs/superpowers/specs/2026-11-30-musim-kebun-design.md](../specs/2026-11-30-musim-kebun-design.md)
**Mockup (acuan tampilan, angka contoh):** salinan lokal [docs/design/musim-kebun-mockup/](../../design/musim-kebun-mockup/README.md) (buka `index.html` di browser; sumber artboard di `source/`). Layar fase ini: 1 Beranda, 1b Beranda kosong, 2–3 Buat musim, 4 Halaman musim, 11 Tutup musim, 12 Musim tertutup, 13 Salinan beku, 14 Wizard Tambah GH, 15 Mulai semai, 19 Pekerja belum masuk musim. Kanvas aslinya (privat di akun pemilik): [Inofarm alur musim kebun](https://claude.ai/artifact/J9hwveuhPaxc6DYnXJDbzD).
**Aturan mockup:** bagian layar yang tidak diberi keterangan "Berubah" atau "Baru" harus tetap sama dengan aplikasi sekarang, dan layar yang tidak ada di mockup tidak diubah. Kalimat abu-abu kecil "Berubah …"/"Baru …"/"… tidak berubah" adalah catatan mockup, bukan teks aplikasi.

**Prasyarat:** Fase 1 dan Fase 2 sudah di-merge. Respons yang dipakai: `GET/POST farm-seasons`, `PATCH farm-seasons/{id}`, `POST farm-seasons/{id}/members`, `POST farm-seasons/{id}/members/{gh}/remove`, `GET farm-seasons/{id}/close-check`, `POST farm-seasons/{id}/close|reopen`, `GET farm-seasons/{id}/archives`, `GET farm-season-archives/{id}`, `GET farm-season-archives/{id}/xlsx`; `seasons` di feed membawa `farm_season_id` dan `farm_season_name`. Kalau bentuk JSON yang sebenarnya berbeda dari rencana Fase 1/2, ikuti kode backend dan kontrak `contracts/v2/openapi.json`.

## Global Constraints

- Bahasa UI Indonesia, tanpa em dash. Gaya Canopy yang ada; jangan menambah warna di luar token `DESIGN.md`/`InofarmTheme.kt`. Untuk pekerjaan UI pakai skill `impeccable` dan `antislop` (mode antislop `during`, preferensi global pengguna). **Jangan pakai skill `ponytail` untuk UI** (preferensi pengguna).
- Form pengelola: tombol **Batal** dan **Simpan** (atau **Lanjut** di langkah 1), Simpan menunggu server (keputusan 28 November 2026). Isian 56 dp, sentuhan minimal 48 dp.
- Tanggal ditampilkan "Selasa, 20 Okt 2026" dengan `FarmFormat`; tanggal dipilih dari picker Android.
- Semua tulisan musim kebun butuh koneksi (seperti tulis admin). Saat offline: tombol tetap terlihat, menekannya menampilkan bar galat "Butuh koneksi internet untuk menyimpan musim."
- Pekerja tidak melihat layar baru apa pun. Perubahan untuk pekerja hanya pesan "belum masuk musim" (Task 7).
- Emulator yang dipakai **hanya** `Inofarm_Botanical_API30`, mode terang bawaan (preferensi pengguna).
- JDK runner: `C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot`. Jangan menimpa env/SDK pengguna.
- Schema SQLite tetap 11.

## Review Focus

1. **HP offline saat Beranda dibuka.** Beranda menampilkan daftar musim dari cache terakhir dengan tanda "Terakhir diperbarui …", bukan layar kosong "Belum ada musim". Tes di Task 2.
2. **Server menolak karena GH baru saja dimasukkan ke musim lain oleh pengelola kedua** (`greenhouse_in_open_season`). Langkah 2 Buat musim menandai GH itu dengan alasan dari server dan tidak menutup form. Tes di Task 5.
3. **Tutup musim saat masih ada GH yang panen dan stok belum terjual.** Dialog menyebut setiap GH dan kg-nya. Penutupan tetap bisa dilanjutkan (keputusan pengguna: kapan saja dengan konfirmasi). Tes di Task 6.
4. **Font 2,0 dan lebar 360 dp di kartu musim Beranda** yang berisi nama musim panjang (150 karakter) dan 5 GH. Tidak ada teks terpotong tanpa elipsis atau tumpang tindih. Tes tangkapan di Task 4.
5. **Pekerja di GH yang belum masuk musim** melihat pesan "Greenhouse ini belum masuk musim. Hubungi pengelola.", bukan "Minta pengelola memulai semai". Tes di Task 7.

---

## File Structure

| Berkas | Tanggung jawab |
|---|---|
| `android/app/src/main/java/com/inofarm/jogja/feature/farmseason/FarmSeason.kt` (baru) | Model dan parsing JSON |
| `.../feature/farmseason/FarmSeasonRules.kt` (baru) | Validasi form, GH yang bisa dipilih, pengelompokan Beranda |
| `.../feature/farmseason/FarmSeasonRepository.kt` (baru) | Baca/tulis online, cache, pemetaan galat server |
| `.../feature/farmseason/FarmSeasonHome.kt` (baru) | Bagian Beranda: kartu musim, "Belum ikut musim", keadaan kosong |
| `.../feature/farmseason/CreateFarmSeasonScreen.kt` (baru) | Buat musim 2 langkah dan pemilih GH (dipakai juga Tambah GH) |
| `.../feature/farmseason/FarmSeasonPage.kt` (baru) | Halaman musim |
| `.../feature/farmseason/FarmSeasonDialogs.kt` (baru) | Ubah, Keluarkan, Tutup (close-check), Buka kembali |
| `.../feature/farmseason/FarmSeasonArchiveScreen.kt` (baru) | Salinan beku baca saja + unduh Excel |
| `.../core/network/FinanceApi.kt`, `.../core/network/SeasonExportTransport.kt` | Unduh xlsx arsip |
| `.../core/database/LocalFinanceStore.kt:693-698` | Sentinel `__farm__` |
| `.../feature/managerhome/ManagerHomeScreen.kt` | Menyisipkan bagian musim |
| `.../feature/admin/GreenhouseWizard.kt`, `.../feature/admin/Kelola.kt` | Mulai semai di dalam musim |
| `.../feature/context/RecordingTarget.kt` | Pesan GH belum masuk musim |
| `.../feature/FinanceRoot.kt`, `.../feature/DestinationMotion.kt` | Navigasi |
| `android/app/src/test/java/com/inofarm/jogja/FarmSeasonRulesTest.kt`, `FarmSeasonModelTest.kt` (baru); `RecordingTargetTest.kt`, `GreenhouseWizardRulesTest.kt` | Tes JVM |
| `android/app/src/androidTest/java/com/inofarm/jogja/FarmSeasonUiTest.kt` (baru); `FinanceLocalStoreTest.kt` | Tes perangkat |

**Perintah yang dipakai di semua task** (dari root repo, PowerShell):
- JVM satu kelas: `./scripts/build-android.ps1 -JavaHome "C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot" -Tasks @(':app:testDebugUnitTest','--tests','com.inofarm.jogja.<Kelas>')`
- UI satu kelas di emulator `Inofarm_Botanical_API30` yang sudah menyala: `./scripts/build-android.ps1 -JavaHome "C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot" -Tasks @(':app:connectedDebugAndroidTest','-Pandroid.testInstrumentationRunnerArguments.class=com.inofarm.jogja.<Kelas>')`

---

### Task 1: Model dan aturan musim kebun

**Files:**
- Create: `.../feature/farmseason/FarmSeason.kt`, `.../feature/farmseason/FarmSeasonRules.kt`
- Test: `android/app/src/test/java/com/inofarm/jogja/FarmSeasonModelTest.kt`, `FarmSeasonRulesTest.kt`

**Interfaces:**
- Produces:
  - `data class FarmSeasonMember(val seasonId: String, val greenhouseId: String, val greenhouseName: String, val greenhouseActive: Boolean, val open: Boolean, val groups: List<MemberGroup>, val harvestedKg: BigDecimal)`; `data class MemberGroup(val id: String, val varietyName: String, val sowingDate: LocalDate?)`.
  - `data class FarmSeason(val id: String, val name: String, val startDate: LocalDate, val notes: String?, val open: Boolean, val closedAt: String?, val closedByName: String?, val version: Long, val members: List<FarmSeasonMember>, val salesAmount: BigDecimal) { companion object { fun from(json: JSONObject): FarmSeason; fun list(data: JSONArray): List<FarmSeason> } }`. `list` mengurutkan `startDate` terbaru dulu, lalu `name`.
  - `data class GreenhouseChoice(val id: String, val name: String, val enabled: Boolean, val reason: String?)`.
  - `object FarmSeasonRules`:
    - `fun nameError(name: String, existing: List<FarmSeason>, selfId: String? = null): String?` → `"Isi nama musim."`, `"Nama maksimal 150 karakter."`, `"Nama ini sudah dipakai musim lain."` (pembanding: trim, spasi ganda dijadikan satu, huruf kecil).
    - `fun startError(date: String): String?` → `"Pilih tanggal mulai dari kalender."`.
    - `fun choices(greenhouses: List<JSONObject>, seasons: List<FarmSeason>, current: FarmSeason? = null): List<GreenhouseChoice>`: hanya GH aktif; GH yang anggota musim berjalan lain `enabled = false`, `reason = "Masih ikut <nama musim>. Tutup musim itu dulu atau pilih nanti."`; GH yang sudah anggota `current` tidak ditampilkan.
    - `fun selectionError(selected: Set<String>): String?` → `"Pilih sedikitnya satu greenhouse."`.
    - `fun homeSections(seasons: List<FarmSeason>, greenhouses: List<JSONObject>): HomeSections` dengan `data class HomeSections(val running: List<FarmSeason>, val outside: List<JSONObject>)`; `outside` = GH aktif yang tidak menjadi anggota musim berjalan mana pun, urut nama.
    - `fun hss(sowing: LocalDate?, today: LocalDate): Long?` (hari pertama = 1; null bila belum semai).

- [ ] **Step 1: Tulis tes yang gagal**

```kotlin
@Test fun listSortsNewestStartFirst()      // dua musim 2026-06-01 dan 2026-10-20 -> index 0 start 2026-10-20
@Test fun nameIgnoresCaseAndSpaces()       // existing "Musim Akhir 2026" -> nameError("musim  akhir 2026 ", ...) == "Nama ini sudah dipakai musim lain."
@Test fun renameKeepsOwnName()             // nameError("Musim Akhir 2026", existing, selfId = id itu) == null
@Test fun greenhouseInAnotherRunningSeasonIsDisabled()  // reason == "Masih ikut Uji varietas GH4. Tutup musim itu dulu atau pilih nanti."
@Test fun closedSeasonDoesNotBlockGreenhouse()
@Test fun outsideListsGreenhousesWithoutRunningSeason() // GH5 saja
@Test fun hssCountsFromDayOne()            // sowing 2026-10-20, today 2027-01-04 -> 77
@Test fun emptySelectionIsRejected()
```

- [ ] **Step 2: Jalankan, pastikan gagal.** Perintah JVM untuk `FarmSeasonModelTest` dan `FarmSeasonRulesTest`. Expected: compile error, kelas belum ada.
- [ ] **Step 3: Implementasi** sesuai Interfaces. Desimal dibaca dari string dengan `BigDecimal`.
- [ ] **Step 4: Jalankan, pastikan lulus.** Expected: 8 tes PASS.
- [ ] **Step 5: Commit**

```bash
git add android/app/src/main/java/com/inofarm/jogja/feature/farmseason android/app/src/test/java/com/inofarm/jogja/FarmSeasonModelTest.kt android/app/src/test/java/com/inofarm/jogja/FarmSeasonRulesTest.kt
git commit -m "feat(android-musim): model dan aturan musim kebun"
```

---

### Task 2: Repository, cache offline dan galat server

**Files:**
- Create: `.../feature/farmseason/FarmSeasonRepository.kt`
- Modify: `.../core/network/FinanceApi.kt` (method `exportFarmArchive`), `.../core/network/SeasonExportTransport.kt` (path arsip)
- Test: `android/app/src/androidTest/java/com/inofarm/jogja/FarmSeasonUiTest.kt` (bagian repository memakai fixture `object : FinanceApi`, pola `FinanceOverviewUiTest.kt:83`)

**Interfaces:**
- Consumes: `FarmSeason`, `FarmSeasonRules` (Task 1).
- Produces: `class FarmSeasonRepository(private val vault: FinanceSessionVault, private val api: FinanceApi, private val store: LocalFinanceStore)` dengan:
  - `suspend fun list(session: FinanceSession, ticket: Long): FarmSeasonList` dengan `data class FarmSeasonList(val seasons: List<FarmSeason>, val fromCache: Boolean, val savedAt: Long?)`. Online: simpan `data` ke `store.cacheManagerHome(scope, "__farm_seasons__", "-", body, epoch, emptySet())`. Gagal jaringan: baca `store.managerHomeCache(scope, "__farm_seasons__", "-")`; bila tidak ada, lempar galat asli.
  - `suspend fun show(session, ticket, id: String): FarmSeason`
  - `suspend fun create(session, ticket, id: String, name: String, start: LocalDate, notes: String?, greenhouseIds: List<String>): FarmSeason` (id dibuat pemanggil sekali per form, supaya Simpan ulang memakai entity yang sama; `operation_id` baru per percobaan)
  - `suspend fun update(session, ticket, season: FarmSeason, name: String, start: LocalDate, notes: String?): FarmSeason`
  - `suspend fun addMembers(session, ticket, season: FarmSeason, greenhouseIds: List<String>): FarmSeason`
  - `suspend fun removeMember(session, ticket, season: FarmSeason, greenhouseId: String): FarmSeason`
  - `suspend fun closeCheck(session, ticket, id: String): CloseCheck` dengan `data class CloseCheck(val unfinished: List<Pair<String, Int>>, val unsold: List<Pair<String, BigDecimal>>, val runningPeriods: List<String>)` (nama GH dan angka)
  - `suspend fun close(session, ticket, season: FarmSeason, notes: String?): FarmSeason`; `suspend fun reopen(session, ticket, season: FarmSeason, reason: String?): FarmSeason`
  - `suspend fun archives(session, ticket, id: String): List<ArchiveRow>`; `suspend fun archive(session, ticket, archiveId: String): JSONObject`
  - `object FarmSeasonErrors { fun message(failure: Throwable): String; fun greenhouseConflict(failure: Throwable): Boolean; fun nameTaken(failure: Throwable): Boolean }` membaca `code` dari `FinanceApiFailure`: `greenhouse_in_open_season`, `farm_season_name_taken`, `member_has_records` ("Greenhouse ini sudah punya catatan di musim ini, jadi tidak bisa dikeluarkan."), `farm_season_closed`, `version_conflict` ("Musim ini baru diubah dari HP lain. Muat ulang lalu coba lagi.").
  - `FinanceApi.exportFarmArchive(base: String, token: String, archiveId: String): ExportFile` (tipe kembalian sama dengan `exportSeason`).

- [ ] **Step 1: Tulis tes yang gagal** (di `FarmSeasonUiTest`, tanpa UI):

```kotlin
@Test fun listFallsBackToCacheWhenOffline()
// fixture pertama menjawab farm-seasons; fixture kedua melempar IOException -> list(...).fromCache == true, seasons.size sama
@Test fun createSendsEnvelopeWithGreenhouses()
// fixture menangkap body: entity_type == "farm_season", action == "create", payload.greenhouse_ids == [GH1, GH2], base_version == null
@Test fun conflictMapsToReadableMessage()
// fixture melempar FinanceApiFailure code greenhouse_in_open_season -> greenhouseConflict == true
```

- [ ] **Step 2: Jalankan, pastikan gagal.** Perintah UI satu kelas `FarmSeasonUiTest`. Expected: compile error.
- [ ] **Step 3: Implementasi** sesuai Interfaces, mengikuti `FinanceHomeRepository.save` untuk envelope dan `vault.matches(ticket, scope)`.
- [ ] **Step 4: Jalankan, pastikan lulus.** Expected: 3 tes PASS.
- [ ] **Step 5: Commit**

```bash
git add android/app/src/main/java/com/inofarm/jogja/feature/farmseason/FarmSeasonRepository.kt android/app/src/main/java/com/inofarm/jogja/core/network android/app/src/androidTest/java/com/inofarm/jogja/FarmSeasonUiTest.kt
git commit -m "feat(android-musim): repository musim kebun dengan cache offline"
```

---

### Task 3: Data tingkat kebun dari feed

**Files:**
- Modify: `.../core/database/LocalFinanceStore.kt:693-698`
- Test: `android/app/src/androidTest/java/com/inofarm/jogja/FinanceLocalStoreTest.kt`

**Interfaces:**
- Produces: `const val FARM_SCOPE_GREENHOUSE = "__farm__"` di `LocalFinanceStore` (companion atau top-level di berkas itu). Saat menulis `scope_access` untuk peran `MANAGER`, sentinel ini ikut disisipkan. Saat menerapkan baris feed, `greenhouse_id` JSON null disimpan sebagai `__farm__` (sekarang `getString` mengubahnya menjadi teks `"null"`). Peran `WORKER` tidak pernah mendapat sentinel.
- Catatan server (Fase 2 Task 5): baris tingkat kebun hanya dikirim bila klien meminta. Begitu sentinel ini terpasang, Android pengelola wajib mengirim `farm_rows=1` pada `sync/changes` (seperti `activity_reviews=1`); pekerja tidak mengirimnya.

- [ ] **Step 1: Tulis tes yang gagal**

```kotlin
@Test fun managerKeepsFarmLevelRecordFromFeed()
// terapkan halaman feed berisi entity 'sale' greenhouse_id null -> cachedOne(scope, "sale", id) != null untuk pengelola
@Test fun workerNeverSeesFarmLevelRecord()
// scope pekerja dengan baris yang sama -> cachedOne == null
```

- [ ] **Step 2–4:** Jalankan `FinanceLocalStoreTest` (gagal), implementasi, jalankan lagi (semua PASS, termasuk tes lama di kelas itu).
- [ ] **Step 5: Commit**

```bash
git add android/app/src/main/java/com/inofarm/jogja/core/database/LocalFinanceStore.kt android/app/src/androidTest/java/com/inofarm/jogja/FinanceLocalStoreTest.kt
git commit -m "feat(android-sync): simpan data tingkat kebun untuk pengelola"
```

---

### Task 4: Beranda dengan musim berjalan

**Files:**
- Create: `.../feature/farmseason/FarmSeasonHome.kt`
- Modify: `.../feature/managerhome/ManagerHomeScreen.kt` (sapaan, `CashHero` dan `HomeShortcuts` tetap; bagian musim disisipkan sesudah pintasan, menggantikan daftar `GreenhouseCard` untuk GH yang anggota musim berjalan)
- Test: `FarmSeasonUiTest.kt`

**Interfaces:**
- Consumes: `FarmSeasonRepository.list`, `FarmSeasonRules.homeSections`, `hss`.
- Produces: `@Composable internal fun FarmSeasonHomeSection(sections: HomeSections, today: LocalDate, cachedAt: Long?, onOpenSeason: (String) -> Unit, onCreate: () -> Unit, onStartPlanting: (greenhouseId: String) -> Unit, onAddToSeason: (greenhouseId: String) -> Unit)`. Isi mengikuti mockup Main:
  - Judul "Musim berjalan · n" dan tautan "Buat musim".
  - Satu kartu per musim: nama (17 sp, tebal, maksimal 2 baris dengan elipsis), "Mulai <tanggal> · n greenhouse", chip "Berjalan", baris ringkas "<kg> dipanen · Rp <penjualan> terjual". Lalu satu baris per GH berisi tile kode GH, varietas, "Semai <tanggal> · HSS n" dan kg dipanen; bila belum semai, tombol "Mulai semai".
  - Bagian "Belum ikut musim" dengan tombol "Masukkan" per GH.
  - Keadaan kosong (tidak ada musim berjalan): `FarmEmptyState` "Belum ada musim berjalan" + "Buat musim dulu, pilih greenhouse yang ikut, lalu mulai semai di tiap greenhouse. Panen, penjualan dan biaya akan dikelompokkan per musim." + tombol "Buat musim".
  - Saat dari cache: keterangan "Terakhir diperbarui <jam> WIB".
  - Tag tes: `farm-season-card-<id>`, `farm-season-create`, `farm-season-outside-<ghId>`, `farm-season-empty`.
  - Kartu GH lama (`GreenhouseCard`) tetap dipakai untuk GH yang tidak ikut musim mana pun.

- [ ] **Step 1: Tulis tes UI yang gagal**

```kotlin
@Test fun homeGroupsGreenhousesByRunningSeason()
// fixture: 2 musim berjalan (GH1–GH3, GH4), GH5 di luar -> node farm-season-card-<A> dan <B> ada, farm-season-outside-<GH5> ada
@Test fun homeShowsEmptyStateWithoutRunningSeason()
@Test fun homeLongNameAtFontScaleTwo()
// nama 150 karakter, fontScale 2.0, lebar 360 dp -> simpan tangkapan ke external files "farm-season-home-font2.png"; assert tombol Buat musim terlihat
```

- [ ] **Step 2–4:** Jalankan `FarmSeasonUiTest` (gagal), implementasi, jalankan (PASS). Lihat tangkapan layar dan bandingkan dengan artboard Main di mockup.
- [ ] **Step 5: Commit**

```bash
git add android/app/src/main/java/com/inofarm/jogja/feature/farmseason/FarmSeasonHome.kt android/app/src/main/java/com/inofarm/jogja/feature/managerhome/ManagerHomeScreen.kt android/app/src/androidTest/java/com/inofarm/jogja/FarmSeasonUiTest.kt
git commit -m "feat(android-musim): Beranda dikelompokkan per musim berjalan"
```

---

### Task 5: Buat musim (2 langkah) dan Tambah greenhouse

**Files:**
- Create: `.../feature/farmseason/CreateFarmSeasonScreen.kt`
- Test: `FarmSeasonUiTest.kt`

**Interfaces:**
- Consumes: `FarmSeasonRules.nameError/startError/choices/selectionError`, `FarmSeasonRepository.create/addMembers`, `FarmSeasonErrors`.
- Produces:
  - `@Composable internal fun CreateFarmSeasonScreen(session: FinanceSession, ticket: Long, repository: FarmSeasonRepository, greenhouses: List<JSONObject>, seasons: List<FarmSeason>, preselected: Set<String>, onClose: () -> Unit, onSaved: (FarmSeason) -> Unit)`. Langkah 1 (mockup BuatMusim1): isian "Nama musim" (bantuan "Bebas diketik dan bisa diubah nanti. Nama tidak boleh sama dengan musim lain."), "Tanggal mulai" (bantuan "Musim diurutkan menurut tanggal ini di Keuangan, grafik dan Excel."), "Catatan musim" opsional, catatan info semai. Tombol Batal / Lanjut. Langkah 2 (BuatMusim2): strip konteks nama + tanggal dengan "Ubah", daftar centang GH dari `choices`, "Pilih semua yang tersedia", catatan "Greenhouse lain bisa ditambahkan ke musim ini nanti…". Tombol Kembali / "Simpan musim".
  - `@Composable internal fun AddGreenhouseSheet(season: FarmSeason, choices: List<GreenhouseChoice>, busy: Boolean, error: String?, onDismiss: () -> Unit, onSave: (Set<String>) -> Unit)`: daftar centang yang sama dengan tombol "Tambahkan".
  - Bila server menjawab `greenhouse_in_open_season`, layar memuat ulang daftar musim, menandai GH itu nonaktif dengan alasannya, tetap di langkah 2, dan menampilkan bar galat. `farm_season_name_taken` kembali ke langkah 1 dengan galat di isian nama.
  - Batal dengan isian terisi memakai dialog "Buang isian ini?" yang sudah ada.
  - Tag tes: `farm-season-name`, `farm-season-start`, `farm-season-next`, `farm-season-gh-<id>`, `farm-season-save`.

- [ ] **Step 1: Tulis tes UI yang gagal**

```kotlin
@Test fun createFlowSendsSelectedGreenhouses()   // isi nama, pilih tanggal (isi state langsung lewat tag picker yang ada), Lanjut, centang GH1+GH2, Simpan -> fixture menerima 2 id, onSaved dipanggil
@Test fun disabledGreenhouseShowsReason()       // GH4 anggota musim lain -> node farm-season-gh-<GH4> tidak bisa dicentang, teks alasan tampil
@Test fun serverConflictKeepsStepTwo()          // fixture menjawab greenhouse_in_open_season -> masih di langkah 2, bar galat tampil
@Test fun duplicateNameStopsAtStepOne()         // nama sama dengan musim yang ada -> galat isian, tidak pindah langkah
```

- [ ] **Step 2–4:** gagal → implementasi → lulus.
- [ ] **Step 5: Commit**

```bash
git add android/app/src/main/java/com/inofarm/jogja/feature/farmseason/CreateFarmSeasonScreen.kt android/app/src/androidTest/java/com/inofarm/jogja/FarmSeasonUiTest.kt
git commit -m "feat(android-musim): buat musim dua langkah dan tambah greenhouse"
```

---

### Task 6: Halaman musim, tutup/buka, salinan beku

**Files:**
- Create: `.../feature/farmseason/FarmSeasonPage.kt`, `.../feature/farmseason/FarmSeasonDialogs.kt`, `.../feature/farmseason/FarmSeasonArchiveScreen.kt`
- Test: `FarmSeasonUiTest.kt`

**Interfaces:**
- Consumes: repository Task 2, `AddGreenhouseSheet` Task 5, `exportFarmArchive`.
- Produces:
  - `@Composable internal fun FarmSeasonPage(session, ticket, repository: FarmSeasonRepository, seasonId: String, greenhouses: List<JSONObject>, onBack: () -> Unit, onOpenHarvestSummary: (String) -> Unit, onOpenFinance: (String) -> Unit, onStartPlanting: (greenhouseId: String) -> Unit, onOpenGreenhouse: (String) -> Unit, onOpenArchive: (archiveId: String) -> Unit)`. Isi mengikuti mockup DetailMusim: top bar dengan panah kembali dan ikon ubah; hero "Panen musim ini" (kg, Layak/Cacat bila tersedia dari `harvest-summary`, "Terjual Rp …"); dua pintasan "Ringkasan panen" dan "Keuangan musim" (callback; layar tujuannya Fase 4 — sampai Fase 4 selesai, `onOpenHarvestSummary` membuka Rekap panen yang ada dan `onOpenFinance` membuka tab Keuangan); "Greenhouse · n" dengan "Tambah greenhouse"; baris GH (Mulai semai bila belum semai; ketuk membuka halaman GH); bagian "Tutup musim" (tombol aktif, dengan keterangan dari close-check); untuk musim tertutup: label "Selesai <tanggal>", tombol "Buka kembali", dan daftar "Salinan saat ditutup".
  - `FarmSeasonDialogs.kt`: `EditFarmSeasonSheet` (nama, tanggal, catatan), `RemoveMemberDialog` ("Keluarkan <GH> dari <musim>?"; galat `member_has_records` ditampilkan di dialog), `CloseFarmSeasonDialog(check: CloseCheck, busy, onConfirm: (notes: String?) -> Unit)` — judul "Tutup <musim>?", daftar "Panen belum selesai: GH1 (2 kelompok)", "Belum terjual: GH2 · 12,4 kg", "Periode berjalan GH1 dan GH2 akan diakhiri.", isian catatan opsional, tombol "Tutup musim" dan "Batal"; `ReopenFarmSeasonDialog` (catatan opsional).
  - `FarmSeasonArchiveScreen(session, ticket, repository, archiveId, onBack)`: ringkasan beku (panen per GH, penjualan, biaya standar, jumlah kegiatan, peringatan saat ditutup) dan tombol "Unduh Excel salinan ini" memakai alur simpan berkas yang sama dengan `SeasonExportSheet`.
  - Tag tes: `farm-season-page`, `farm-season-close`, `farm-season-close-confirm`, `farm-season-reopen`, `farm-season-archive-<id>`.

- [ ] **Step 1: Tulis tes UI yang gagal**

```kotlin
@Test fun closeDialogListsWarningsAndStillCloses()
// close-check: GH1 2 kelompok belum selesai, GH2 12,4 kg -> teks keduanya tampil; konfirmasi -> fixture menerima action close
@Test fun closedSeasonShowsReopenAndArchive()
@Test fun removeMemberWithRecordsShowsServerReason()
@Test fun archiveScreenReadsSnapshotOnly()
// fixture arsip berisi angka snapshot; layar menampilkan angka itu
```

- [ ] **Step 2–4:** gagal → implementasi → lulus. Bandingkan tangkapan dengan artboard DetailMusim.
- [ ] **Step 5: Commit**

```bash
git add android/app/src/main/java/com/inofarm/jogja/feature/farmseason android/app/src/androidTest/java/com/inofarm/jogja/FarmSeasonUiTest.kt
git commit -m "feat(android-musim): halaman musim, tutup dan buka, salinan beku"
```

---

### Task 7: Mulai semai di dalam musim dan pesan "belum masuk musim"

**Files:**
- Modify: `.../feature/admin/GreenhouseWizard.kt` (`PlantIn`, `savePlanting`, langkah semai wizard GH baru)
- Modify: `.../feature/admin/Kelola.kt:237,456` (tombol Mulai semai)
- Modify: `.../feature/context/RecordingTarget.kt:45-55` (`caption`)
- Test: `android/app/src/test/java/com/inofarm/jogja/RecordingTargetTest.kt`, `GreenhouseWizardRulesTest.kt`

**Interfaces:**
- Consumes: `seasons` feed dengan `farm_season_id`/`farm_season_name`.
- Produces:
  - `PlantIn` kehilangan `seasonNames`; `seasonId` wajib berasal dari keanggotaan open GH itu. `savePlanting` **tidak lagi** mengirim `AdminForm(AdminResource.SEASON …)`. Bila GH tidak punya keanggotaan open: layar semai menampilkan "Greenhouse ini belum masuk musim. Masukkan ke musim berjalan atau buat musim baru." dengan tombol "Pilih musim" (membuka `AddGreenhouseSheet` dari daftar musim berjalan, atau `CreateFarmSeasonScreen` dengan GH ini terpilih).
  - Wizard "Tambah greenhouse" langkah semai: pilihan chip musim berjalan ("Masukkan ke musim") sebelum isian varietas; boleh dilewati ("Nanti saja").
  - `WizardRules.seasonName` dihapus beserta tesnya.
  - `RecordingTarget.NotPlanted` dengan `season == null`: caption pengelola "Greenhouse ini belum masuk musim. Masukkan ke musim dulu.", pekerja "Greenhouse ini belum masuk musim. Hubungi pengelola." `Ready.caption` memakai `season.farm_season_name` bila ada, selain itu `name`.

- [ ] **Step 1: Tulis tes yang gagal**

```kotlin
@Test fun workerSeesNotInSeasonMessage()      // RecordingTargetTest: GH tanpa season open -> caption(false) == "Greenhouse ini belum masuk musim. Hubungi pengelola."
@Test fun managerSeesNotInSeasonMessage()
@Test fun readyCaptionUsesFarmSeasonName()    // season farm_season_name "Musim Akhir 2026" -> caption dimulai "Musim Akhir 2026 · "
```

- [ ] **Step 2–4:** gagal → implementasi → lulus (`RecordingTargetTest`, `GreenhouseWizardRulesTest`).
- [ ] **Step 5: Commit**

```bash
git add android/app/src/main/java/com/inofarm/jogja/feature/admin android/app/src/main/java/com/inofarm/jogja/feature/context/RecordingTarget.kt android/app/src/test/java/com/inofarm/jogja
git commit -m "feat(android-musim): mulai semai di dalam musim kebun"
```

---

### Task 8: Navigasi, pemeriksaan penuh dan uji di backend nyata

**Files:**
- Modify: `.../feature/FinanceRoot.kt` (state `farmSeasonOpen: String?`, `farmSeasonCreate: Boolean`, `farmSeasonArchive: String?`; destinasi `FinanceDestination.Page("farm-season")`, `Form("farm-season")`, `Page("farm-season-archive")`; tombol Kembali sistem)
- Test: `android/app/src/test/java/com/inofarm/jogja/ManagerNavigationTest.kt`
- Create: `docs/context/FARM_SEASON_ANDROID_EVIDENCE_<YYYYMMDD>.md`

- [ ] **Step 1: Tes navigasi yang gagal**: `ManagerNavigationTest` — dari Beranda membuka halaman musim menghasilkan `Page("farm-season")`, Kembali kembali ke `Tab(0)`; Buat musim menghasilkan `Form("farm-season")`.
- [ ] **Step 2–3:** gagal → sambungkan semua callback Task 4–7 di `FinanceRoot`.
- [ ] **Step 4: Pemeriksaan penuh**
  - `./scripts/build-android.ps1 -JavaHome "C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot"` → assemble, semua tes JVM dan lint lulus (0 error).
  - `FarmSeasonUiTest`, `FinanceLocalStoreTest`, `FinanceAdminUiTest`, `FinanceOverviewUiTest` lulus di emulator `Inofarm_Botanical_API30`.
  - Backend nyata: `./scripts/start-test-backend.ps1` (database `inofarm_test` saja), lalu `adb install -r` APK debug dan lakukan alur manual: Buat musim dengan 2 GH → Beranda menampilkan kartu → Mulai semai GH1 → Tambah GH → Tutup dengan konfirmasi → Buka kembali → buka salinan beku → unduh Excel. Catat langkah dan hasilnya (lulus/gagal per langkah) di berkas bukti. Ulangi Beranda dan Halaman musim di mode gelap, font 2,0 dan 360 dp; simpan tangkapan di `outputs/` (tidak di-commit).
- [ ] **Step 5: Commit**

```bash
git add android/app/src/main/java/com/inofarm/jogja/feature/FinanceRoot.kt android/app/src/test/java/com/inofarm/jogja/ManagerNavigationTest.kt docs/context/FARM_SEASON_ANDROID_EVIDENCE_*.md
git commit -m "feat(android-musim): navigasi musim kebun dan bukti emulator"
```

## Sesudah fase ini

- Form Catat dan Keuangan masih memakai alur lama (pilih GH; Keuangan per nomor). Fase 4 memindahkannya ke musim kebun.
- Belum diuji di ponsel fisik atau TalkBack nyata; tulis itu sebagai batas di berkas bukti.
