# Hapus data pengelola Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Pengelola bisa menghapus permanen data yang belum dipakai (GH dua tahap), GH nonaktif disembunyikan tetapi uangnya tetap dihitung, ada perintah purge untuk GH uji coba (lalu lima GH uji coba dihapus dari `inofarm_finance_local`), ikon mata Keuangan dihapus, dan satuan semprot menjadi mL/L/gram.

**Architecture:** Server menambah aksi `delete` pada ledger mutasi (`MutationLedger`) dengan pemeriksa rujukan per tabel (`MasterDeletion`). Hasilnya audit `delete` dan tombstone feed. GH yang dihapus keluar dari scope, sehingga feed diputar ulang dan Android membuang cache GH yang hilang. Purge adalah perintah Artisan yang memakai urutan FK yang sama tanpa pemeriksa rujukan. Android menambah dialog bahaya bersama, baris Hapus di Kelola, dan filter GH nonaktif.

**Tech Stack:** Laravel 13 + MySQL 8 (PHPUnit di `inofarm_test`), Kotlin + Jetpack Compose (JUnit, instrumentasi di emulator `Inofarm_Botanical_API30`).

**Spec:** `docs/superpowers/specs/2026-11-29-hapus-data-pengelola-design.md`

## Global Constraints

- Tes hanya di MySQL `inofarm_test` (`./scripts/test-backend.ps1`). Jangan `migrate:fresh`/`reset`/`seed` pada database pengguna. PHPUnit dan tes perangkat tidak boleh berjalan bersamaan.
- Tanpa migration baru. `customers.record_state` tetap `active`/`cancelled`. Pembeli nonaktif = `cancelled`.
- Hapus hanya untuk role `manager`, hanya online (tidak lewat outbox), dengan envelope mutasi biasa: `action: "delete"`, `base_version` = versi terakhir.
- Penolakan karena masih dirujuk: HTTP **409**, `code: "in_use"`, `reasons: [{"kind": "<tabel>", "count": <int>}]`.
- Tidak ada hard delete untuk catatan transaksi, laporan terbit atau `audit_logs`. Purge adalah satu-satunya pengecualian, dan hanya lewat Artisan.
- Teks UI dalam bahasa Indonesia. Dialog: judul `Hapus <nama>?`, kalimat `Tidak bisa dibatalkan.`, tombol `Hapus` (merah) dan `Batal`.
- Satuan semprot dan nutrisi: tepat `mL`, `L`, `gram` (`NutritionUnits`).
- Lima GH purge: `81c1a78d-63c1-4d97-9eda-ee3a574dcecc` (UJI Pemulihan WR 09 Nov), `cf10859e-524f-48d6-9040-98fa8f049bd6` (GH3), `deee894f-0557-488e-b941-15d84835bfc7` (Gh4), `00a36016-2a63-42ce-b979-8b3cc447d8ac` (GH5), `1b961a34-f2ba-46d5-b687-54bced9ab5c4` (GH UJI AUDIT). GH1 dan GH2 tidak boleh tersentuh.
- Branch `hapus-data-pengelola`. Commit per tugas. Push hanya bila pengguna meminta. Jangan merge main otomatis.

## Review Focus

1. **Hapus ganda atau versi usang**: dua HP menghapus bahan yang sama, atau menghapus setelah orang lain mengubahnya. Yang kedua harus mendapat 409 `version_conflict` atau 404, bukan 500. Tes: Task 1 `test_delete_with_stale_version_is_conflict`.
2. **Bahan dipakai di catatan yang sudah dibatalkan**: `activity_materials` milik kegiatan `cancelled` tetap rujukan, jadi tetap ditolak, karena riwayat masih menampilkannya. Tes: Task 1 `test_material_used_by_cancelled_activity_is_still_in_use`.
3. **GH berisi kelompok yang menjadi `running_group_id`**: GH tanpa catatan tetap boleh dihapus. `running_group_id` dikosongkan dulu, lalu kelompoknya ikut terhapus. Tes: Task 2 `test_inactive_empty_greenhouse_with_running_group_deletes_cascade`.
4. **HP pekerja menyimpan GH yang dihapus**: setelah GH hilang dari scope, cache dan pemilih GH di HP tidak lagi menampilkannya, sementara draf lokalnya tetap tersimpan sebagai `SCOPE_REVOKED`. Tes: Task 8 `cachedRecordsOfRemovedGreenhouseAreDropped`.
5. **Menonaktifkan GH di tengah musim**: angka Keuangan per musim, TC kebun dan Excel tidak berubah. Tes: Task 4 `test_deactivating_greenhouse_keeps_season_numbers`.

---

### Task 1: Aksi `delete` di ledger dan hapus master tanpa cascade

**Files:**
- Create: `backend/app/Domain/Cultivation/MasterDeletion.php`
- Modify: `backend/app/Domain/Sync/MutationLedger.php` (tombstone untuk `delete`)
- Modify: `backend/app/Domain/Cultivation/MasterService.php` (cabang `delete` di `mutate`)
- Modify: `backend/app/Http/Controllers/V2/MasterController.php` (method `destroy`)
- Modify: `backend/routes/api_v2.php` (route `POST {resource}/{id}/delete` untuk resource master, sebelum route `transition`)
- Test: `backend/tests/Feature/FinanceMasterDeleteTest.php`

**Interfaces:**
- Produces: `MasterDeletion::references(string $table, string $id): array<array{kind:string,count:int}>`, yang mengembalikan daftar kosong bila boleh dihapus. `MasterDeletion::delete(string $table, string $id): void` menghapus baris (dan anak cascade di Task 2).
- Produces: route `POST {resource}/{id}/delete` untuk `seasons, planting-groups, varieties, materials, units, grades, expense-categories, schedules, targets, assignments` (dan `greenhouses` di Task 2). Respons 200 berupa receipt seperti mutasi lain, `data` = baris terakhir + `"deleted": true`.
- Ledger: bila `action === 'delete'`, `execute` mengembalikan `after` = `before` dengan `version + 1` dan `deleted: true`. Feed ditulis dengan `tombstone = true`, audit dengan `action = 'delete'`.

Rujukan per tabel (dihitung dengan `count()`, termasuk catatan `cancelled`):

| Tabel | Rujukan |
|---|---|
| seasons | activities.season_id, cost_allocations, depreciation_allocations, sales, report_snapshots, planting_groups yang punya rujukan |
| planting_groups | activities, harvests, sale_lines |
| varieties | planting_groups |
| materials | activity_materials.material_id |
| units | activity_materials.unit_id |
| grades | harvest_items, sale_lines |
| expense_categories | expenses |
| schedules | activities.schedule_id |
| targets | — |
| greenhouse_assignments | — |

- [ ] **Step 1: Tulis tes gagal**
  - `test_unused_material_is_deleted_with_audit_and_tombstone`: buat bahan → POST delete → 200; `materials` tidak punya baris itu; `audit_logs` punya `action='delete'`; `change_feed` terakhir punya `tombstone=1` dan entity_id itu.
  - `test_material_used_by_cancelled_activity_is_still_in_use`: kegiatan semprot memakai bahan lalu dibatalkan → delete → 409, `json('code')=='in_use'`, `json('reasons.0') == ['kind'=>'activity_materials','count'=>1]`.
  - `test_delete_with_stale_version_is_conflict`: `base_version` lama → 409 `version_conflict`.
  - `test_worker_cannot_delete`: 403.
  - `test_delete_replay_returns_same_receipt`: operation_id yang sama dikirim dua kali → status dan body identik.
  - `test_variety_used_by_group_is_in_use` dan `test_unused_season_deletes_its_empty_groups`.
- [ ] **Step 2: Jalankan** `./scripts/test-backend.ps1` (atau filter `FinanceMasterDeleteTest`). Diharapkan GAGAL dengan 404 route.
- [ ] **Step 3: Implementasikan** `MasterDeletion`, cabang `delete` di `MasterService::mutate`, `MasterController::destroy` (aturan validasi: hanya `reason` opsional), route, dan tombstone ledger. Hapus musim mencakup kelompok kosongnya beserta `schedules`/`targets`.
- [ ] **Step 4: Jalankan tes.** Diharapkan LULUS, dan tes lama `FinanceMasterTest` tetap lulus.
- [ ] **Step 5: Commit** `feat(server): hapus master yang belum dipakai`

### Task 2: Hapus greenhouse dua tahap dengan cascade

**Files:**
- Modify: `backend/app/Domain/Cultivation/MasterDeletion.php`
- Modify: `backend/routes/api_v2.php` (tambahkan `greenhouses` ke daftar resource delete)
- Test: `backend/tests/Feature/FinanceMasterDeleteTest.php`

**Interfaces:**
- Consumes: Task 1.
- Produces: `MasterDeletion::greenhouseReferences(string $id): array`, yang memeriksa activities (lewat season/group), harvests, sales, expenses, cost_allocations, assets, depreciation_allocations, report_snapshots, investment_scenarios dan record_attachments.

Aturan:
- GH harus `active = false`. Bila masih aktif → 422 `"Nonaktifkan greenhouse dulu sebelum menghapus."`.
- Urutan hapus dalam satu transaksi: kosongkan `greenhouses.running_group_id` → schedules/targets → planting_groups → seasons → materials, units, varieties, grades, expense_categories → greenhouse_assignments → `change_feed` milik GH → greenhouses.
- Baris feed GH dihapus karena FK. Klien tahu dari perubahan scope (`ChangeFeedController` memutar ulang bila scopeKey berubah). Tombstone GH **tidak** ditulis ke feed. `MutationLedger` melewatkan insert feed bila `greenhouse_id` sudah tidak ada (kembalikan `greenhouse_id => null` dari `execute`).
- `audit_logs` menyimpan satu baris `delete` untuk GH dengan `changes.before` berisi GH beserta jumlah anak yang terhapus per tabel.
- `entity_identities` tidak dihapus, supaya UUID tidak dipakai ulang.

- [ ] **Step 1: Tulis tes gagal**
  - `test_active_greenhouse_cannot_be_deleted` (422).
  - `test_inactive_empty_greenhouse_with_running_group_deletes_cascade`: hasil wizard (musim, 2 kelompok, 10 bahan semprot, penugasan) → nonaktifkan → delete → 200; `seasons`, `planting_groups`, `materials`, `greenhouse_assignments` dan `change_feed` untuk GH itu nol; `entity_identities` masih ada.
  - `test_greenhouse_with_activity_is_in_use`: 409 dengan `reasons` memuat `activities`.
  - `test_deleted_greenhouse_leaves_feed_scope`: GET `sync/changes` setelah hapus tidak lagi memuat GH itu, dan cursor lama dari scope sebelumnya diputar ulang dari awal.
- [ ] **Step 2: Jalankan tes.** Diharapkan GAGAL.
- [ ] **Step 3: Implementasikan** sesuai aturan di atas.
- [ ] **Step 4: Jalankan tes.** Diharapkan LULUS.
- [ ] **Step 5: Commit** `feat(server): hapus greenhouse nonaktif yang kosong`

### Task 3: Pembeli (ubah, nonaktifkan, hapus) dan hapus akun

**Files:**
- Modify: `backend/app/Domain/Finance/CustomerService.php`, `backend/app/Http/Controllers/V2/CustomerController.php`, `backend/routes/api_v2.php`
- Modify: `backend/app/Http/Controllers/V2/UserController.php` (dan service akunnya)
- Test: `backend/tests/Feature/FinanceCustomerTest.php`, `backend/tests/Feature/FinanceUserDeleteTest.php` (baru)

**Interfaces:**
- Produces: `PATCH customers/{id}` (payload `name`, `whatsapp`, `type`, `record_state` ∈ `active|cancelled`, envelope biasa) dan `POST customers/{id}/delete`, yang menghasilkan 409 `in_use` bila ada `sales.customer_id`.
- Produces: `GET customers` tanpa filter hanya mengembalikan `active`, sedangkan `GET customers?include_inactive=1` mengembalikan semuanya.
- Produces: `POST users/{id}/delete` dan field `deletable: bool` pada respons `GET users/{id}` dan list `users`. `deletable` false bila akun itu diri sendiri, pengelola aktif terakhir, atau punya baris di `audit_logs.actor_id`, `sync_operations.actor_id`, kolom `recorded_by` atau review apa pun. Hapus akun ikut menghapus `greenhouse_assignments.user_id` dan token Sanctum-nya.
- Pembeli tidak punya feed (sudah begitu), jadi hanya `audit_logs` yang ditulis. Cara audit ditulis tanpa `MutationLedger` mengikuti pola `CustomerService::create`.

- [ ] **Step 1: Tulis tes gagal**: `test_customer_can_be_renamed_and_deactivated`, `test_inactive_customer_hidden_from_default_search`, `test_customer_with_sale_cannot_be_deleted`, `test_unused_customer_deleted`, `test_fresh_account_is_deletable_and_deleted`, `test_account_with_history_is_not_deletable` (409 `in_use`), `test_cannot_delete_self`.
- [ ] **Step 2: Jalankan tes.** Diharapkan GAGAL.
- [ ] **Step 3: Implementasikan.**
- [ ] **Step 4: Jalankan tes.** Diharapkan LULUS, dan `FinanceCustomerTest` lama tetap lulus.
- [ ] **Step 5: Commit** `feat(server): ubah/nonaktifkan/hapus pembeli dan hapus akun baru`

### Task 4: Uang GH nonaktif tetap dihitung

**Files:**
- Modify: `backend/app/Domain/Finance/SeasonOverview.php:20-62`, `backend/app/Domain/Finance/SeasonExport.php:85-92`, `backend/app/Domain/Finance/SeasonCostSheetService.php:~82`
- Test: `backend/tests/Feature/FinanceSeasonOverviewTest.php`, `backend/tests/Feature/FinanceSeasonExportTest.php`

Aturan: buang `where('greenhouses.active', true)` dari pengambilan musim/penjualan. Pengali TC kebun = jumlah GH berbeda yang punya `seasons.sequence = n` (aktif atau tidak). Kunci lembar biaya memakai himpunan GH yang sama. Kas Beranda (`ManagerHome`) diperiksa dan, bila memfilter GH aktif, disamakan.

- [ ] **Step 1: Tulis tes gagal** `test_deactivating_greenhouse_keeps_season_numbers`: 2 GH Musim 1, lembar biaya terisi, 1 penjualan di GH-B → ambil overview → nonaktifkan GH-B → overview dan baris Excel identik (TC kebun, penjualan per tipe, total). Perbarui tes lama yang mengandalkan filter aktif.
- [ ] **Step 2: Jalankan tes.** Diharapkan GAGAL.
- [ ] **Step 3: Implementasikan.**
- [ ] **Step 4: Jalankan tes.** Diharapkan LULUS, dan seluruh suite backend lulus.
- [ ] **Step 5: Commit** `fix(keuangan): GH nonaktif tetap dihitung, pengali TC per GH bermusim`

### Task 5: Satuan semprot mL/L/gram di server

**Files:**
- Modify: `backend/app/Domain/Activities/ActivityService.php:252-255`
- Test: `backend/tests/Feature/RecordPerGreenhouseTest.php`

Aturan: `unit_name` diterima untuk `spray` dan `nutrition`, lalu di-resolve lewat `NutritionCatalog::unit($actor, $gh, $name)`.

- [ ] **Step 1: Tulis tes gagal** `test_spray_dose_accepts_typed_unit`: semprot `quantity:"2"`, `unit_name:"mL"` → 201; `activity_materials.unit_id` menunjuk satuan GH bernama `mL`; kirim kedua kalinya memakai unit_id yang sama.
- [ ] **Step 2: Jalankan.** Diharapkan GAGAL dengan 422 "Satuan ketikan hanya untuk nutrisi."
- [ ] **Step 3: Ganti** `abort_unless($nutrition, ...)` menjadi izin untuk spray dan nutrition.
- [ ] **Step 4: Jalankan.** Diharapkan LULUS.
- [ ] **Step 5: Commit** `feat(server): satuan semprot mL/L/gram`

### Task 6: Perintah `inofarm:purge-greenhouse`

**Files:**
- Create: `backend/app/Console/Commands/PurgeGreenhouse.php`
- Create: `backend/app/Domain/Cultivation/GreenhousePurge.php`
- Test: `backend/tests/Feature/PurgeGreenhouseCommandTest.php`

**Interfaces:**
- Produces: signature `inofarm:purge-greenhouse {greenhouse_id*} {--execute} {--include-finance}`.
- Produces: `GreenhousePurge::plan(string $id): array<string,int>` (jumlah baris per tabel) dan `GreenhousePurge::purge(string $id, ?int $actorId): void` (satu transaksi per GH).

Perilaku:
- Tanpa `--execute`: cetak tabel `tabel | baris` per GH, exit 0, tidak menulis apa pun.
- Dengan `--execute`: per GH, minta pengguna mengetik nama GH persis (`$this->ask`). Bila tidak cocok, lewati GH itu.
- Bila GH punya sales/expenses/cost_allocations/assets/depreciation_allocations/report_snapshots/investment_scenarios dan tanpa `--include-finance`: tolak GH itu dengan pesan, exit 1.
- Urutan hapus: anak terdalam dulu (review, activity_materials, activity_reference_snapshots, harvest_items/snapshots, sale_items/lines, attachments) → activities, harvests → baris keuangan bila diizinkan → semua yang ada di Task 2 → GH. Jejak `audit_logs` lama dibiarkan. Tulis satu audit `purge` per GH (actor = pengelola aktif pertama bila `actorId` null, dan `changes` berisi hasil `plan`).
- Lampiran: hapus berkas privatnya lewat `PrivateEvidenceStore` setelah commit.
- Perintah berjalan di database `.env` mana pun. Perlindungannya adalah dry run bawaan dan ketik nama, ditambah backup di Task 14.

- [ ] **Step 1: Tulis tes gagal**: `test_dry_run_counts_and_changes_nothing`, `test_execute_requires_typed_name`, `test_execute_removes_greenhouse_with_activities_and_harvests` (orphan FK nol sesudahnya), `test_finance_greenhouse_refused_without_flag`, `test_other_greenhouse_untouched` (jumlah baris GH lain identik sebelum/sesudah).
- [ ] **Step 2: Jalankan.** Diharapkan GAGAL.
- [ ] **Step 3: Implementasikan.**
- [ ] **Step 4: Jalankan.** Diharapkan LULUS, ditambah suite backend penuh.
- [ ] **Step 5: Commit** `feat(server): perintah purge greenhouse uji coba`

### Task 7: Kontrak API

**Files:**
- Modify: `contracts/v2/openapi.json` (route delete master/GH/pembeli/akun, `PATCH customers/{id}`, `include_inactive`, `deletable`, respons 409 `in_use`)
- Modify: `docs/context/API_ROUTE_MAP_20261110.md` (tambah baris)

- [ ] **Step 1:** Jalankan `./.tools/finance-contracts-venv/Scripts/python.exe scripts/check-finance-contracts.py`. Diharapkan GAGAL karena parity route baru.
- [ ] **Step 2:** Perbarui OpenAPI dan peta route.
- [ ] **Step 3:** Jalankan lagi. Diharapkan LULUS.
- [ ] **Step 4: Commit** `docs(kontrak): route hapus dan pembeli`

### Task 8: Android inti, yaitu panggilan hapus dan cache GH yang hilang

**Files:**
- Modify: `android/app/src/main/java/com/inofarm/jogja/feature/admin/AdminRepository.kt` (fungsi `deleteOperation` + `sendDelete`)
- Modify: `android/app/src/main/java/com/inofarm/jogja/feature/customers/CustomerRepository.kt` (`update`, `delete`, `search(includeInactive)`)
- Modify: `android/app/src/main/java/com/inofarm/jogja/core/database/LocalFinanceStore.kt:~720` (setelah menyimpan feed, hapus `cached_records` yang `greenhouse_id`-nya tidak ada di `scope_access`)
- Test: `android/app/src/test/java/com/inofarm/jogja/feature/admin/DeleteOutcomeTest.kt`, instrumentasi `LocalFinanceStore` yang sudah ada (tambah `cachedRecordsOfRemovedGreenhouseAreDropped`)

**Interfaces:**
- Produces: `sealed interface DeleteOutcome { object Deleted; data class InUse(val reasons: List<InUseReason>); data class Failed(val message: String) }`, dengan `data class InUseReason(val kind: String, val count: Int)` dan `fun InUseReason.label(): String` (misalnya `activity_materials` → "catatan semprot/nutrisi", `planting_groups` → "kelompok tanam", `sales` → "penjualan", `activities` → "kegiatan"), di file `feature/admin/DeleteOutcome.kt`.
- Produces: `suspend fun AdminRepository.delete(session, ticket, resource: AdminResource, id: String, version: Long): DeleteOutcome`, yang mengirim `POST ${resource.path}/$id/delete` memakai envelope dari `buildOperation` dengan `action="delete"`, dan memetakan 409 `in_use` ke `InUse`.
- Produces: `suspend fun CustomerRepository.update(...)`, `delete(...): DeleteOutcome`, `search(..., includeInactive: Boolean = false)`.

- [ ] **Step 1: Tulis tes gagal**: `DeleteOutcomeTest` memetakan JSON 409 contoh ke `InUse` dengan label "4 catatan semprot/nutrisi"; tes instrumentasi cache.
- [ ] **Step 2: Jalankan** `./scripts/build-android.ps1 -JavaHome $env:JAVA_HOME -Tasks ':app:testDebugUnitTest'`. Diharapkan GAGAL.
- [ ] **Step 3: Implementasikan.**
- [ ] **Step 4: Jalankan.** Diharapkan LULUS.
- [ ] **Step 5: Commit** `feat(android): panggilan hapus dan pembersihan cache GH`

### Task 9: Dialog bahaya dan Hapus di Kelola

**Files:**
- Create: `android/app/src/main/java/com/inofarm/jogja/core/design/FarmDangerDialog.kt`
- Modify: `android/app/src/main/java/com/inofarm/jogja/feature/admin/Kelola.kt`, `KelolaData.kt`, `AdminScreen.kt`, `AdminViewModel.kt`
- Test: `android/app/src/androidTest/.../FinanceAdminUiTest.kt` (tambah tes), JVM untuk logika pilih-banyak

**Interfaces:**
- Consumes: Task 8 `AdminRepository.delete`, `DeleteOutcome`.
- Produces: `@Composable fun FarmDangerDialog(title: String, consequences: List<String>, busy: Boolean, outcome: DeleteOutcome.InUse?, onConfirm: () -> Unit, onDismiss: () -> Unit, onDeactivateInstead: (() -> Unit)?)`, dengan tag `danger-dialog`, `danger-confirm` dan `danger-deactivate`.

Perilaku:
- Setiap baris master di Kelola (bahan, satuan, varietas, kualitas, kategori biaya, jadwal, target, musim, kelompok, pekerja GH) punya aksi **Hapus** di sheet ubah, di bawah Nonaktifkan.
- Kelola → Greenhouse dibagi menjadi bagian **Aktif** dan **Nonaktif**. Halaman GH nonaktif menampilkan **Aktifkan lagi** dan **Hapus permanen** (tag `admin-delete-greenhouse`). Konsekuensi di dialog GH: "Musim, kelompok tanam dan N bahan bawaannya ikut terhapus."
- Daftar Bahan: mode pilih (tekan lama atau tombol "Pilih"), lalu "Hapus (n)". Bahan dikirim satu per satu. Ringkasan akhirnya: "3 dihapus, 2 dilewati: Dithane dipakai di 4 catatan semprot, …".
- Saat `InUse`, dialog menampilkan alasan dan tombol **Nonaktifkan saja**.
- Sukses: snackbar "<nama> dihapus" dan daftar dimuat ulang.

- [ ] **Step 1: Tulis tes UI gagal** (fixture MockWebServer yang ada): `deleteUnusedMaterialShowsDialogAndRemovesRow`, `deleteUsedMaterialOffersDeactivate`, `greenhouseDeleteOnlyForInactive`, `bulkDeleteMaterialsReportsSkipped`.
- [ ] **Step 2: Jalankan** tes terfokus di `Inofarm_Botanical_API30`. Diharapkan GAGAL.
- [ ] **Step 3: Implementasikan.**
- [ ] **Step 4: Jalankan.** Diharapkan LULUS, dan `FinanceAdminUiTest`/`FinanceAdminTest` lama tetap lulus.
- [ ] **Step 5: Commit** `feat(pengelola): hapus data di Kelola dengan dialog peringatan`

### Task 10: GH nonaktif disembunyikan

**Files:**
- Modify: `android/app/src/main/java/com/inofarm/jogja/feature/managerhome/ManagerHomeRepository.kt:33`, `ManagerHomeCanopy.kt:160-205`
- Modify: pemilih GH di sheet Catat dan form (`FinanceRoot.kt` pilihan GH Catat dan `feature/context` pemilih GH)
- Modify: chip GH di Riwayat dan pemilih GH Keuangan (label `"<nama> (nonaktif)"`)
- Test: JVM `ManagerHomeCardsTest` (baru) untuk filter, dan UI tes Beranda yang ada

- [ ] **Step 1: Tulis tes gagal**: `inactiveGreenhouseHiddenFromHomeCards` (repository membuang kartu dengan `period.state == "inactive"`), `recordPickerExcludesInactive`, `historyChipLabelsInactive`.
- [ ] **Step 2: Jalankan.** Diharapkan GAGAL.
- [ ] **Step 3: Implementasikan.** Kas Beranda tidak disentuh, karena angkanya dari server (Task 4).
- [ ] **Step 4: Jalankan.** Diharapkan LULUS.
- [ ] **Step 5: Commit** `feat(pengelola): sembunyikan GH nonaktif dari Beranda dan Catat`

### Task 11: Pembeli dan akun di Kelola

**Files:**
- Modify: `android/app/src/main/java/com/inofarm/jogja/feature/customers/CustomerScreens.kt`, `feature/admin/Kelola.kt` (detail akun, sekitar baris 682)
- Test: `FinanceAdminUiTest` (tambah tes)

Perilaku:
- Daftar pembeli: ketuk baris untuk membuka sheet ubah (nama, WhatsApp, tipe) dengan Simpan, ditambah aksi **Nonaktifkan / Aktifkan lagi** dan **Hapus** (`FarmDangerDialog`). Filter "Tampilkan nonaktif".
- Detail akun: baris **Hapus akun** hanya bila `deletable == true`. Bila tidak, tampil teks "Akun sudah punya riwayat, nonaktifkan saja."
- `BuyerSection` di form penjualan memakai `search` default (aktif saja).

- [ ] **Step 1: Tulis tes gagal**: `customerRenameAndDeactivate`, `accountDeleteOnlyWhenDeletable`.
- [ ] **Step 2: Jalankan.** Diharapkan GAGAL.
- [ ] **Step 3: Implementasikan.**
- [ ] **Step 4: Jalankan.** Diharapkan LULUS.
- [ ] **Step 5: Commit** `feat(pengelola): kelola pembeli dan hapus akun baru`

### Task 12: Ikon mata dihapus dan satuan semprot di Android

**Files:**
- Delete: `android/app/src/main/java/com/inofarm/jogja/feature/financehome/FinanceVisibilityPreference.kt`, `android/app/src/test/java/com/inofarm/jogja/feature/financehome/FinanceVisibilityPreferenceTest.kt`
- Modify: `feature/financehome/FinanceOverviewScreen.kt:137-190` (buang `finance-eye`, bagian biaya nyata selalu dirender), `feature/FinanceRoot.kt:360-361, 859, 1181` (`managerRecordChoices()` tanpa parameter, selalu dengan Catat pengeluaran)
- Modify: `feature/activities/EntryForm.kt:~303` (chip `NutritionUnits` → `row.unitName`, `unitId=""`), `feature/activities/domain/ActivityDraft.kt:83` (unit sah bila `row.unitName in NutritionUnits` untuk SPRAY juga), dan serialisasi payload semprot mengirim `unit_name`
- Test: `android/app/src/test/.../activities/ActivityDraftTest` (atau file tes draf yang ada), `FinanceOverviewUiTest`

- [ ] **Step 1: Tulis tes gagal**: `sprayDoseWithTypedUnitIsValid` (`quantity="2"`, `unitName="L"` → tanpa error `materials.0`), `sprayPayloadSendsUnitName`, UI `realCostsAlwaysVisible` (`finance-eye` tidak ada, bagian biaya nyata ada), `recordSheetAlwaysOffersExpense`.
- [ ] **Step 2: Jalankan.** Diharapkan GAGAL.
- [ ] **Step 3: Implementasikan.** Catatan semprot lama dengan `unitId` master tetap valid (`unit` sah bila UUID atau `unitName`). Saat koreksi catatan lama, satuannya tetap ditampilkan sebagai teks dan chip kosong, sampai pengguna memilih salah satu chip.
- [ ] **Step 4: Jalankan** unit test, lint dan UI terfokus. Diharapkan LULUS.
- [ ] **Step 5: Commit** `feat(android): biaya nyata selalu tampil, satuan semprot mL/L/gram`

### Task 13: Verifikasi menyeluruh

- [ ] `./scripts/test-backend.ps1`: semua lulus (catat jumlah tes/assertion).
- [ ] `./scripts/build-android.ps1 -JavaHome $env:JAVA_HOME -SdkPath "$env:LOCALAPPDATA/Android/Sdk"`: assemble, JVM dan lint 0 error.
- [ ] Contract check dan `python scripts/check-finance-context.py`. Kegagalan 4 tautan lama di `docs/context/README.md` dan `RECORDING_REWORK_DESIGN_20261117.md` adalah baseline; catat bila masih ada.
- [ ] Emulator `Inofarm_Botanical_API30` terhadap Laravel nyata + `inofarm_test`: hapus bahan tak terpakai, tolak bahan terpakai, nonaktifkan lalu hapus GH kosong, pembeli, Keuangan tanpa mata, Catat semprot dengan mL. Simpan tangkapan layar.

### Task 14: Purge lima GH uji coba di `inofarm_finance_local`

Hanya setelah Task 6 dan Task 13 lulus.

- [ ] Pastikan `DB_DATABASE=inofarm_finance_local` di `backend/.env`.
- [ ] Backup: `./scripts/backup-mysql.ps1 -OutDir D:/inofarm-backup -EnvFile backend/.env`. Catat path dan SHA-256.
- [ ] Catat angka acuan: jumlah baris per tabel untuk GH1 dan GH2, kas Beranda November, dan overview Musim GH2.
- [ ] Dry run: `php backend/artisan inofarm:purge-greenhouse <5 id>`. **Tunjukkan hasilnya ke pengguna dan tunggu "ya" eksplisit.**
- [ ] Jalankan dengan `--execute` (ketik nama tiap GH).
- [ ] Verifikasi: hanya GH1 dan GH2 tersisa, orphan FK nol untuk semua FK di `information_schema`, angka acuan GH1/GH2/kas/overview identik, aplikasi di emulator setelah Perbarui tidak menampilkan GH yang dihapus.

### Task 15: Konteks dan keputusan

**Files:**
- Modify: `docs/migration/finance-20261029/DECISIONS.md` (pengecualian hard delete, aturan uang GH nonaktif, purge)
- Create: `docs/context/MANAGER_DELETE_EVIDENCE_20261129.md` (hasil tes, emulator, purge: backup, dry run, verifikasi)
- Modify: `CLAUDE.md` (paragraf ringkas di atas, ubah baris "tidak ada hard delete" pada batas integritas, tabel kewenangan, dan baris Kelola), `README.md` (fitur pengelola: Hapus, pembeli)

- [ ] Tulis dokumen, lalu jalankan `python scripts/check-finance-context.py`.
- [ ] Commit `docs(konteks): hapus data pengelola dan purge GH uji coba`.
