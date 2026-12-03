# Hapus data pengelola Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans (keputusan pemilik: dikerjakan langsung di sesi, satu tinjauan seluruh branch di akhir). Steps use checkbox (`- [ ]`) syntax for tracking. Langkah bertanda **BERHENTI** menunggu jawaban pemilik di chat.

**Revisi 2 Desember 2026** untuk musim kebun (Fase 1–5 sudah di `main` dan di `inofarm_finance_local`, migration 26). Rencana asli 29 November tersimpan di branch lokal `hapus-data-pengelola-rancangan-20261129`.

**Goal:** Pengelola bisa menghapus permanen data yang belum dipakai (GH dua tahap, musim kebun kosong), GH nonaktif disembunyikan dari Beranda dan pemilih Catat dengan aturan uang musim kebun tetap (musim berjalan: GH aktif saja; musim selesai: semua anggota), ada perintah purge untuk GH uji coba, lima GH uji coba hilang dari `inofarm_finance_local` (UJI Pemulihan lewat purge, empat lain lewat Hapus di aplikasi), ikon mata Keuangan dihapus, dan satuan semprot menjadi mL/L/gram.

**Architecture:** Server menambah aksi `delete` pada ledger mutasi (`MutationLedger`) dengan pemeriksa rujukan per tabel (`MasterDeletion`), menghasilkan audit `delete` dan tombstone feed. GH yang dihapus keluar dari scope (feed diputar ulang, Android membuang cache GH yang hilang); keanggotaan musim kebunnya ikut terhapus dan musim kebun yang terdampak mendapat versi baru dan baris feed tingkat kebun, mengikuti pola `FarmSeasonService::removeMember`. Purge adalah perintah Artisan dengan urutan FK yang sama tanpa pemeriksa rujukan. Android menambah dialog bahaya bersama, aksi Hapus di Kelola dan Halaman musim, dan menyaring GH nonaktif.

**Tech Stack:** Laravel 13 + MySQL 8 (PHPUnit di `inofarm_test`), Kotlin + Jetpack Compose (JUnit, instrumentasi di emulator `Inofarm_Botanical_API30`).

**Spec:** `docs/superpowers/specs/2026-11-29-hapus-data-pengelola-design.md` (revisi 2 Desember)

## Global Constraints

- Tes hanya di MySQL `inofarm_test` (`./scripts/test-backend.ps1`). Jangan `migrate:fresh`/`reset`/`seed`/`local-database.ps1`/restore pada `inofarm_finance_local` atau `inofarm_local`. PHPUnit dan tes perangkat tidak boleh berjalan bersamaan.
- Tanpa migration baru (database tetap 62 tabel, 31 migration). `customers.record_state` tetap `active`/`cancelled`.
- Hapus hanya untuk role `manager`, hanya online (tidak lewat outbox), envelope mutasi biasa: `action: "delete"`, `base_version` = versi terakhir.
- Penolakan karena masih dirujuk: HTTP **409**, `code: "in_use"`, `reasons: [{"kind": "<tabel atau kode>", "count": <int>}]`.
- Keuangan musim kebun yang **berjalan** hanya menghitung GH aktif (keputusan 1 Desember); musim yang **selesai** menghitung semua GH anggotanya (keputusan 3 Desember, "musim selesai utuh", sudah ada di kode lewat `d370bcb`: `SaleShares::counted`, `SeasonOverview::selectedFarm(..., closing)`). Proyek ini **tidak** mengubah `SeasonOverview`, `SeasonExport`, `SeasonCostSheetService`, `SaleShares` atau kas Beranda.
- Tidak ada hard delete untuk catatan transaksi, laporan terbit, `farm_season_archives` atau `audit_logs`. Purge adalah satu-satunya pengecualian untuk catatan, dan hanya lewat Artisan. `entity_identities` tidak pernah dihapus.
- Teks UI bahasa Indonesia, tanpa em dash. Dialog: judul `Hapus <nama>?`, kalimat `Tidak bisa dibatalkan.`, tombol `Hapus` (merah) dan `Batal`.
- Satuan semprot dan nutrisi: tepat `mL`, `L`, `gram` (`NutritionUnits`).
- UI memakai skill `impeccable` + `antislop` (mode antislop dari `%APPDATA%\antislop\settings.json`), bukan `ponytail`. Bagian layar yang tidak disebut rencana ini tidak boleh berubah.
- Emulator hanya `Inofarm_Botanical_API30`. Setiap `connectedDebugAndroidTest` wajib `-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true`. Pasang APK dengan `adb install -r`; jangan uninstall.
- Branch `hapus-data-pengelola`. Commit per tugas. Push, PR dan merge hanya atas izin pemilik.
- GH uji coba di data asli (id tetap): `81c1a78d-63c1-4d97-9eda-ee3a574dcecc` UJI Pemulihan WR 09 Nov (purge), `1b961a34-f2ba-46d5-b687-54bced9ab5c4` GH UJI AUDIT, `cf10859e-524f-48d6-9040-98fa8f049bd6` GH3, `deee894f-0557-488e-b941-15d84835bfc7` Gh4, `00a36016-2a63-42ce-b979-8b3cc447d8ac` GH5 (Hapus di aplikasi). GH1 `763881ee-6768-4a5b-b4af-94365b843c2c` dan GH2 `989fa9d5-1d3a-4af7-a44b-2386e315af9e` tidak boleh kehilangan satu baris pun. Musim 1 `2256290c-b007-4010-8de1-a314bf258675` tetap ada.

## Review Focus

1. **Hapus ganda atau versi usang**: dua HP menghapus bahan yang sama, atau menghapus sesudah orang lain mengubahnya. Yang kedua mendapat 409 `version_conflict` atau 404, bukan 500. Tes: Task 1 `test_delete_with_stale_version_is_conflict`.
2. **Bahan dipakai di catatan yang sudah dibatalkan**: tetap rujukan (riwayat masih menampilkannya), jadi ditolak. Tes: Task 1 `test_material_used_by_cancelled_activity_is_still_in_use`.
3. **GH berisi kelompok yang menjadi `running_group_id`**: GH tanpa catatan tetap boleh dihapus; `running_group_id` dikosongkan dulu. Tes: Task 2 `test_inactive_empty_greenhouse_with_running_group_deletes_cascade`.
4. **HP pengelola masih menampilkan GH yang dihapus sebagai anggota musim**: musim kebun yang kehilangan anggota harus terbit ulang di feed tingkat kebun. Tes: Task 2 `test_deleting_member_greenhouse_republishes_its_farm_season`, Task 8 `cachedRecordsOfRemovedGreenhouseAreDropped`.
5. **Menghapus anggota terakhir musim kebun**: ditolak dengan kode yang menyebut musimnya, bukan meninggalkan musim kebun tanpa anggota. Tes: Task 2 `test_last_member_of_farm_season_cannot_be_deleted`, Task 6 `test_purge_refuses_last_member_of_farm_season`.
6. **Menghapus atau mem-purge anggota musim yang sudah ditutup**: TC dan penjualan musim selesai menghitung semua anggota (3 Desember), jadi hilangnya keanggotaan akan mengubah angka yang sudah dibekukan. Ditolak dengan kind `member_of_closed_farm_season`. Tes: Task 2 `test_member_of_closed_farm_season_cannot_be_deleted`, Task 6 `test_purge_refuses_member_of_closed_farm_season`.

---

### Task 1: Aksi `delete` di ledger dan hapus master tanpa cascade

**Files:**
- Create: `backend/app/Domain/Cultivation/MasterDeletion.php`
- Modify: `backend/app/Domain/Sync/MutationLedger.php` (tombstone untuk `delete`)
- Modify: `backend/app/Domain/Cultivation/MasterService.php` (cabang `delete` di `mutate`)
- Modify: `backend/app/Http/Controllers/V2/MasterController.php` (method `destroy`)
- Modify: `backend/routes/api_v2.php` (route `POST {resource}/{id}/delete` sebelum route `transition`; `schedules`/`targets` di controller acuan yang sudah ada)
- Test: `backend/tests/Feature/FinanceMasterDeleteTest.php`

**Interfaces:**
- Produces: `MasterDeletion::references(string $table, string $id): array<array{kind:string,count:int}>` (kosong = boleh dihapus) dan `MasterDeletion::delete(string $table, string $id): void`.
- Produces: route `POST {resource}/{id}/delete` untuk `planting-groups, varieties, materials, units, grades, expense-categories, assignments`, ditambah `schedules`, `targets`. **Bukan** untuk `seasons` (keanggotaan: lewat musim kebun). Respons 200 receipt seperti mutasi lain, `data` = baris terakhir + `"deleted": true`.
- Ledger: bila `action === 'delete'`, `after` = `before` dengan `version + 1` dan `deleted: true`; feed `tombstone = true`; audit `action = 'delete'`.

| Tabel | Rujukan (dihitung termasuk catatan `cancelled`) |
|---|---|
| planting_groups | activities, harvests, sale_lines, dan `greenhouses.running_group_id` |
| varieties | planting_groups |
| materials | activity_materials.material_id |
| units | activity_materials.unit_id |
| grades | harvest_items, sale_lines |
| expense_categories | expenses |
| schedules | activities.schedule_id |
| targets, greenhouse_assignments | — |

- [ ] **Step 1: Tulis tes gagal**: `test_unused_material_is_deleted_with_tombstone_and_audit` (200, baris hilang, `change_feed.tombstone = 1`, `audit_logs.action = 'delete'`, `entity_identities` tetap), `test_used_material_is_in_use` (409, `reasons` `[{"kind":"activity_materials","count":1}]`), `test_material_used_by_cancelled_activity_is_still_in_use`, `test_delete_with_stale_version_is_conflict`, `test_worker_cannot_delete` (403), `test_seasons_has_no_delete_route` (404).
- [ ] **Step 2: Jalankan** `./scripts/test-backend.ps1` (atau filter `FinanceMasterDeleteTest`). Diharapkan GAGAL dengan 404 route.
- [ ] **Step 3: Implementasikan** `MasterDeletion`, cabang `delete`, `destroy`, route, tombstone ledger. Hapus kelompok tanam ikut menghapus `schedules`/`targets`-nya.
- [ ] **Step 4: Jalankan tes.** Diharapkan LULUS, dan `FinanceMasterTest` lama tetap lulus.
- [ ] **Step 5: Commit** `feat(server): hapus master yang belum dipakai`

### Task 2: Hapus greenhouse dua tahap dengan cascade dan musim kebun

**Files:**
- Modify: `backend/app/Domain/Cultivation/MasterDeletion.php`, `backend/routes/api_v2.php` (tambahkan `greenhouses`)
- Modify (bila perlu agar bisa dipakai bersama): `backend/app/Domain/Cultivation/FarmSeasonService.php` (pola `bumpFarm` dan `touched`)
- Test: `backend/tests/Feature/FinanceMasterDeleteTest.php`

**Interfaces:**
- Consumes: Task 1.
- Produces: `MasterDeletion::greenhouseReferences(string $id): array` (activities lewat keanggotaan/kelompok, harvests, sales.greenhouse_id, sale_lines.greenhouse_id, expenses, cost_allocations, assets, depreciation_allocations, report_snapshots, investment_scenarios, record_attachments; plus kind `last_member_of_farm_season` count 1 bila GH satu-satunya anggota sebuah musim kebun, dan kind `member_of_closed_farm_season` dengan count = jumlah musim kebun bersalinan beku (`farm_season_archives`) yang beranggotakan GH itu).
- Produces: field `farm_seasons` (daftar `{id, name}` musim kebun yang kehilangan anggota) di `changes.before` audit GH.

Aturan:
- GH aktif → 422 `"Nonaktifkan greenhouse dulu sebelum menghapus."`.
- Urutan dalam satu transaksi: kosongkan `greenhouses.running_group_id` → schedules/targets → planting_groups → keanggotaan `seasons` → untuk tiap musim kebun terdampak: naikkan versi dan tulis baris feed tingkat kebun (`greenhouse_id` null, `audience` manager, `farm_feed`) berisi `publicRow` terbaru, plus audit `farm_` seperti `removeMember` → materials, units, varieties, grades, expense_categories → greenhouse_assignments → `change_feed` milik GH → greenhouses.
- Tombstone GH tidak ditulis ke feed (scope berubah). `audit_logs` menyimpan satu baris `delete` GH.

- [ ] **Step 1: Tulis tes gagal**
  - `test_active_greenhouse_cannot_be_deleted` (422).
  - `test_inactive_empty_greenhouse_with_running_group_deletes_cascade`: hasil wizard (musim kebun dengan 2 GH, kelompok, bahan semprot, penugasan) → nonaktifkan satu GH → delete → 200; `seasons`, `planting_groups`, `materials`, `greenhouse_assignments`, `change_feed` milik GH itu nol; `entity_identities` masih ada; musim kebunnya masih ada dengan 1 anggota.
  - `test_deleting_member_greenhouse_republishes_its_farm_season`: sesudah delete, `farm_seasons.version` naik dan ada baris `change_feed` dengan `greenhouse_id` null, `entity_type` `farm_season`, body `members` tanpa GH itu; pengelola dengan `farm_rows=1` menerimanya.
  - `test_last_member_of_farm_season_cannot_be_deleted`: 409 `in_use` dengan kind `last_member_of_farm_season`.
  - `test_member_of_closed_farm_season_cannot_be_deleted`: musim kebun 2 GH tanpa catatan ditutup (ada salinan beku), lalu satu GH dinonaktifkan → delete → 409 `in_use` dengan kind `member_of_closed_farm_season`; TC musim di `reports/season-overview` tetap 2 × lembar biaya. Sesudah musim dibuka kembali, GH tetap ditolak (salinan beku masih ada).
  - `test_greenhouse_with_activity_is_in_use`: 409 memuat `activities`.
  - `test_greenhouse_with_line_in_cross_greenhouse_sale_is_in_use`: 409 memuat `sale_lines`.
  - `test_deleted_greenhouse_leaves_feed_scope`: `sync/changes` sesudah hapus tidak memuat GH itu, cursor lama diputar ulang.
- [ ] **Step 2: Jalankan tes.** Diharapkan GAGAL.
- [ ] **Step 3: Implementasikan** sesuai aturan di atas.
- [ ] **Step 4: Jalankan tes.** Diharapkan LULUS, ditambah `FarmSeasonTest` tetap lulus.
- [ ] **Step 5: Commit** `feat(server): hapus greenhouse nonaktif yang kosong beserta keanggotaan musimnya`

### Task 3: Hapus musim kebun yang belum dipakai

**Files:**
- Modify: `backend/app/Domain/Cultivation/FarmSeasonService.php` (aksi `delete` di `mutate`), `backend/app/Http/Controllers/V2/FarmSeasonController.php`, `backend/routes/api_v2.php`, `contracts/v2/farm-season-operation.schema.json` (aksi `delete`)
- Test: `backend/tests/Feature/FarmSeasonTest.php`

**Interfaces:**
- Produces: route `POST farm-seasons/{id}/delete` (finance-manager), envelope `entity_type` `farm_season`, `action` `delete`, `base_version`, payload `{}` atau `{"reason": string|null}`.
- Penolakan 409 `in_use` dengan kind: `farm_season_archives`, `planting_groups` (kelompok berisi catatan), `activities`, `sales`, `cost_allocations`, `depreciation_allocations`, `report_snapshots`, `season_cost_lines` (ada `amount` terisi).

- [ ] **Step 1: Tulis tes gagal**: `test_unused_farm_season_is_deleted_with_members` (musim baru dengan 2 GH dan kelompok kosong → delete → `farm_seasons`, keanggotaan dan kelompoknya hilang; feed tombstone tingkat kebun untuk `farm_season` dan tombstone per GH untuk `seasons`; GH tidak lagi punya musim terbuka), `test_farm_season_with_filled_cost_sheet_is_in_use`, `test_closed_farm_season_with_archive_is_in_use`, `test_farm_season_with_sale_is_in_use`, `test_worker_cannot_delete_farm_season` (403).
- [ ] **Step 2: Jalankan.** Diharapkan GAGAL dengan 404 route.
- [ ] **Step 3: Implementasikan** memakai `touched(..., tombstone: true)` untuk setiap keanggotaan.
- [ ] **Step 4: Jalankan.** Diharapkan LULUS, ditambah `FarmSeasonTest` lama.
- [ ] **Step 5: Commit** `feat(musim): hapus musim kebun yang belum dipakai`

### Task 4: Pembeli (ubah, nonaktifkan, hapus) dan hapus akun

**Files:**
- Modify: `backend/app/Domain/Finance/CustomerService.php`, `backend/app/Http/Controllers/V2/CustomerController.php`, `backend/routes/api_v2.php`
- Modify: `backend/app/Http/Controllers/V2/UserController.php` (dan service akunnya)
- Test: `backend/tests/Feature/FinanceCustomerTest.php`, `backend/tests/Feature/FinanceUserDeleteTest.php` (baru)

**Interfaces:**
- Produces: `PATCH customers/{id}` (payload `name`, `whatsapp`, `type`, `record_state` ∈ `active|cancelled`) dan `POST customers/{id}/delete` (409 `in_use` bila ada `sales.customer_id`).
- Produces: `GET customers` default hanya `active`; `GET customers?include_inactive=1` semuanya.
- Produces: `POST users/{id}/delete` dan `deletable: bool` di `GET users/{id}` dan list `users`. `deletable` false untuk diri sendiri, pengelola aktif terakhir, atau akun dengan baris di `audit_logs.actor_id`, `sync_operations.actor_id`, kolom `recorded_by` atau review apa pun. Hapus akun ikut menghapus `greenhouse_assignments.user_id` dan token Sanctum.
- Audit pembeli ditulis tanpa `MutationLedger`, mengikuti pola `CustomerService::create`.

- [ ] **Step 1: Tulis tes gagal**: `test_customer_can_be_renamed_and_deactivated`, `test_inactive_customer_hidden_from_default_search`, `test_customer_with_sale_cannot_be_deleted`, `test_unused_customer_deleted`, `test_fresh_account_is_deletable_and_deleted`, `test_account_with_history_is_not_deletable` (409 `in_use`), `test_cannot_delete_self`.
- [ ] **Step 2: Jalankan.** Diharapkan GAGAL.
- [ ] **Step 3: Implementasikan.**
- [ ] **Step 4: Jalankan.** Diharapkan LULUS, dan `FinanceCustomerTest` lama tetap lulus.
- [ ] **Step 5: Commit** `feat(server): ubah/nonaktifkan/hapus pembeli dan hapus akun baru`

### Task 5: Satuan semprot mL/L/gram di server

**Files:**
- Modify: `backend/app/Domain/Activities/ActivityService.php:252-254`
- Test: `backend/tests/Feature/` (berkas tes kegiatan yang sudah menguji nutrisi `unit_name`)

- [ ] **Step 1: Tulis tes gagal** `test_spray_dose_accepts_typed_unit`: semprot `quantity:"2"`, `unit_name:"mL"` → 201; `activity_materials.unit_id` menunjuk satuan GH bernama `mL`; kiriman kedua memakai `unit_id` yang sama.
- [ ] **Step 2: Jalankan.** Diharapkan GAGAL dengan 422 "Satuan ketikan hanya untuk nutrisi."
- [ ] **Step 3: Ganti** `abort_unless($nutrition, ...)` menjadi izin untuk spray dan nutrition.
- [ ] **Step 4: Jalankan.** Diharapkan LULUS.
- [ ] **Step 5: Commit** `feat(server): satuan semprot mL/L/gram`

### Task 6: Perintah `inofarm:purge-greenhouse`

**Files:**
- Create: `backend/app/Console/Commands/PurgeGreenhouse.php`, `backend/app/Domain/Cultivation/GreenhousePurge.php`
- Test: `backend/tests/Feature/PurgeGreenhouseCommandTest.php`

**Interfaces:**
- Consumes: urutan hapus dan pembaruan musim kebun dari Task 2 (pakai bersama, jangan disalin).
- Produces: signature `inofarm:purge-greenhouse {greenhouse_id*} {--execute} {--include-finance}`.
- Produces: `GreenhousePurge::plan(string $id): array{tables: array<string,int>, farm_seasons: list<array{id:string,name:string,last_member:bool}>}` dan `GreenhousePurge::purge(string $id, ?int $actorId): void` (satu transaksi per GH).

Perilaku:
- Tanpa `--execute`: cetak tabel `tabel | baris` dan musim kebun terdampak per GH, exit 0, tidak menulis apa pun.
- Dengan `--execute`: per GH, pengguna mengetik nama GH persis (`$this->ask`); bila tidak cocok, GH itu dilewati.
- GH dengan sales/expenses/cost_allocations/assets/depreciation_allocations/report_snapshots/investment_scenarios tanpa `--include-finance`: ditolak, exit 1. Penjualan lintas GH yang punya baris dari GH lain: **selalu** ditolak.
- Anggota terakhir musim kebun: ditolak, kecuali semua anggota musim itu ada di perintah yang sama dan musim tidak punya `farm_season_archives`; maka musim kebun ikut terhapus sesudah anggota terakhirnya.
- Anggota musim kebun yang punya `farm_season_archives`: **selalu** ditolak, exit 1, juga dengan `--include-finance` ("musim selesai utuh": angka musim selesai harus sama dengan salinan bekunya).
- Urutan: anak terdalam (review, activity_materials, activity_reference_snapshots, harvest_items/snapshots, sale_items/lines, attachments) → activities, harvests → baris keuangan bila diizinkan → urutan Task 2 → GH. Audit lama dibiarkan; satu audit `purge` per GH (actor = pengelola aktif pertama bila `actorId` null, `changes` = hasil `plan`). Berkas lampiran dihapus lewat `PrivateEvidenceStore` sesudah commit.

- [ ] **Step 1: Tulis tes gagal**: `test_dry_run_counts_and_changes_nothing`, `test_execute_requires_typed_name`, `test_execute_removes_greenhouse_with_activities_and_harvests` (orphan FK nol; musim kebun masih ada dengan anggota lain dan versinya naik), `test_finance_greenhouse_refused_without_flag`, `test_cross_greenhouse_sale_always_refused`, `test_purge_refuses_last_member_of_farm_season`, `test_purge_refuses_member_of_closed_farm_season` (dengan `--include-finance`; penjualan, `farm_season_archives` dan angka `season-overview` musim itu tidak berubah), `test_other_greenhouse_untouched` (jumlah baris GH lain identik).
- [ ] **Step 2: Jalankan.** Diharapkan GAGAL.
- [ ] **Step 3: Implementasikan.**
- [ ] **Step 4: Jalankan.** Diharapkan LULUS, ditambah suite backend penuh.
- [ ] **Step 5: Commit** `feat(server): perintah purge greenhouse uji coba`

### Task 7: Kontrak API

**Files:**
- Modify: `contracts/v2/openapi.json` (route delete master/GH/musim kebun/pembeli/akun, `PATCH customers/{id}`, `include_inactive`, `deletable`, respons 409 `in_use`), `docs/context/API_ROUTE_MAP_20261110.md`

- [ ] **Step 1:** Jalankan `./.tools/finance-contracts-venv/Scripts/python.exe scripts/check-finance-contracts.py` dan `OpenApiParityTest`. Diharapkan GAGAL karena route baru.
- [ ] **Step 2:** Perbarui OpenAPI (tulis ulang dengan `json.dumps(..., indent=2, ensure_ascii=True)` supaya format berkas tidak berubah) dan peta route.
- [ ] **Step 3:** Jalankan lagi. Diharapkan LULUS.
- [ ] **Step 4: Commit** `docs(kontrak): route hapus, musim kebun dan pembeli`

### Task 8: Android inti, yaitu panggilan hapus dan cache GH yang hilang

**Files:**
- Create: `android/app/src/main/java/com/inofarm/jogja/feature/admin/DeleteOutcome.kt`
- Modify: `feature/admin/AdminRepository.kt` (`delete`), `feature/customers/CustomerRepository.kt` (`update`, `delete`, `search(includeInactive)`), `feature/farmseason/FarmSeasonRepository.kt` (`delete`), `core/database/LocalFinanceStore.kt` (`applyPull`: sesudah menyimpan feed, hapus `cached_records` yang `greenhouse_id`-nya tidak ada di `scope_access`; `__farm__` tetap)
- Test: `android/app/src/test/java/com/inofarm/jogja/feature/admin/DeleteOutcomeTest.kt`, instrumentasi `FinanceLocalStoreTest` (tambah `cachedRecordsOfRemovedGreenhouseAreDropped`)

**Interfaces:**
- Produces: `sealed interface DeleteOutcome { object Deleted; data class InUse(val reasons: List<InUseReason>); data class Failed(val message: String) }`, `data class InUseReason(val kind: String, val count: Int)`, `fun InUseReason.label(): String` (`activity_materials` → "catatan semprot/nutrisi", `planting_groups` → "kelompok tanam", `sales`/`sale_lines` → "penjualan", `activities` → "kegiatan", `last_member_of_farm_season` → "satu-satunya anggota musim", `member_of_closed_farm_season` → "anggota musim yang sudah ditutup", `farm_season_archives` → "salinan beku", `season_cost_lines` → "biaya standar terisi").
- Produces: `suspend fun AdminRepository.delete(session, ticket, resource: AdminResource, id: String, version: Long): DeleteOutcome` (`POST ${resource.path}/$id/delete`, envelope dari `buildOperation` dengan `action="delete"`, 409 `in_use` → `InUse`).
- Produces: `suspend fun FarmSeasonRepository.delete(session, ticket, id: String, version: Long): DeleteOutcome`.
- Produces: `CustomerRepository.update(...)`, `delete(...): DeleteOutcome`, `search(..., includeInactive: Boolean = false)`.

- [ ] **Step 1: Tulis tes gagal**: `DeleteOutcomeTest` memetakan JSON 409 contoh ke `InUse` dengan label "4 catatan semprot/nutrisi" dan "satu-satunya anggota musim"; instrumentasi `cachedRecordsOfRemovedGreenhouseAreDropped` (scope tanpa GH-B → `cached_records` GH-B hilang, catatan `__farm__` tetap, draf GH-B tetap sebagai `SCOPE_REVOKED`).
- [ ] **Step 2: Jalankan** `./scripts/build-android.ps1 -JavaHome "C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot" -Tasks @(':app:testDebugUnitTest')` dan instrumentasi terfokus. Diharapkan GAGAL.
- [ ] **Step 3: Implementasikan.**
- [ ] **Step 4: Jalankan.** Diharapkan LULUS.
- [ ] **Step 5: Commit** `feat(android): panggilan hapus dan pembersihan cache GH`

### Task 9: Dialog bahaya, Hapus di Kelola dan peringatan Nonaktifkan

**Files:**
- Create: `android/app/src/main/java/com/inofarm/jogja/core/design/FarmDangerDialog.kt`
- Modify: `feature/admin/Kelola.kt`, `KelolaData.kt`, `AdminScreen.kt`, `AdminViewModel.kt`
- Test: `android/app/src/androidTest/java/com/inofarm/jogja/FinanceAdminUiTest.kt`, JVM untuk logika pilih-banyak dan teks peringatan

**Interfaces:**
- Consumes: Task 8.
- Produces: `@Composable fun FarmDangerDialog(title: String, consequences: List<String>, busy: Boolean, outcome: DeleteOutcome.InUse?, onConfirm: () -> Unit, onDismiss: () -> Unit, onDeactivateInstead: (() -> Unit)?)`, tag `danger-dialog`, `danger-confirm`, `danger-deactivate`.
- Produces: `fun deactivationMoneyNote(greenhouse: String, farmSeason: String?): String?` = `"Biaya standar dan penjualan $greenhouse tidak lagi dihitung di Keuangan $farmSeason. Musim yang sudah selesai tetap menghitungnya."` (null bila GH tidak ikut musim berjalan; nama musim dari `farm_season_name` keanggotaan terbuka).

Perilaku:
- Setiap baris master di Kelola (bahan, satuan, varietas, kualitas, kategori biaya, jadwal, target, kelompok, pekerja GH) punya **Hapus** di sheet ubah, di bawah Nonaktifkan.
- Kelola → Greenhouse dibagi **Aktif** dan **Nonaktif**. Halaman GH nonaktif: **Aktifkan lagi** dan **Hapus permanen** (tag `admin-delete-greenhouse`). Konsekuensi dialog GH: "Kelompok tanam, keanggotaan di <musim> dan N bahan bawaannya ikut terhapus."
- Dialog Nonaktifkan GH yang sudah ada menambahkan `deactivationMoneyNote`.
- Daftar Bahan: mode pilih, lalu "Hapus (n)"; ringkasan "3 dihapus, 2 dilewati: Dithane dipakai di 4 catatan semprot, …".
- `InUse` → dialog menampilkan alasan dan **Nonaktifkan saja** bila relevan. Sukses → snackbar "<nama> dihapus" dan daftar dimuat ulang.

- [ ] **Step 1: Tulis tes gagal**: UI `deleteUnusedMaterialShowsDialogAndRemovesRow`, `deleteUsedMaterialOffersDeactivate`, `greenhouseDeleteOnlyForInactive`, `bulkDeleteMaterialsReportsSkipped`, `deactivateDialogNamesTheSeasonMoney`; JVM `deactivationMoneyNote`.
- [ ] **Step 2: Jalankan** tes terfokus di `Inofarm_Botanical_API30`. Diharapkan GAGAL.
- [ ] **Step 3: Implementasikan.**
- [ ] **Step 4: Jalankan.** Diharapkan LULUS, dan `FinanceAdminUiTest`/`FinanceAdminTest` lama tetap lulus.
- [ ] **Step 5: Commit** `feat(pengelola): hapus data di Kelola dengan dialog peringatan`

### Task 10: GH nonaktif disembunyikan dan Hapus musim di Halaman musim

**Files:**
- Modify: `feature/farmseason/FarmSeasonHome.kt` (baris GH nonaktif dan "Belum ikut musim"), `feature/farmseason/FarmSeasonPage.kt` (menu **Hapus musim** untuk musim kebun yang belum dipakai)
- Modify: pemilih GH di form dan konteks (`FinanceRoot.kt`, `feature/context`) bila masih ada yang menampilkan GH nonaktif; chip GH Riwayat (label `"<nama> (nonaktif)"`)
- Test: JVM (`FarmSeasonRulesTest` atau tes baru) dan `FarmSeasonUiTest`

**Interfaces:**
- Consumes: Task 8 `FarmSeasonRepository.delete`, Task 9 `FarmDangerDialog`.
- Produces: `fun FarmSeasonRules.visibleHomeMembers(season: FarmSeason, greenhouses: List<JSONObject>): List<FarmSeasonMember>` (anggota dengan GH aktif) dan `fun FarmSeasonRules.canDelete(season: FarmSeason): Boolean` (belum ditutup dan tanpa panen/penjualan yang terlihat; server tetap penentu).

Perilaku:
- Kartu musim di Beranda hanya menampilkan anggota GH aktif, dan "n greenhouse" menghitung GH aktif. "Belum ikut musim" tanpa GH nonaktif.
- Halaman musim, Ringkasan panen dan close-check tidak diubah (GH nonaktif tetap tampil berlabel).
- Hapus musim di menu Halaman musim membuka `FarmDangerDialog` ("Musim, keanggotaan N greenhouse dan kelompok tanam kosongnya ikut terhapus."); sukses kembali ke Beranda.

- [ ] **Step 1: Tulis tes gagal**: JVM `inactiveGreenhouseHiddenFromHomeCard`, `deletableOnlyWhenUnused`; UI `homeHidesInactiveMember`, `seasonPageDeletesUnusedSeason`, `historyChipLabelsInactive`.
- [ ] **Step 2: Jalankan.** Diharapkan GAGAL.
- [ ] **Step 3: Implementasikan.** Kas Beranda dan Keuangan tidak disentuh.
- [ ] **Step 4: Jalankan.** Diharapkan LULUS, ditambah `FarmSeasonUiTest` penuh.
- [ ] **Step 5: Commit** `feat(pengelola): sembunyikan GH nonaktif di Beranda, hapus musim kosong`

### Task 11: Pembeli dan akun di Kelola

**Files:**
- Modify: `feature/customers/CustomerScreens.kt`, `feature/admin/Kelola.kt` (detail akun)
- Test: `FinanceAdminUiTest`

Perilaku:
- Daftar pembeli: ketuk baris → sheet ubah (nama, WhatsApp, tipe) dengan Simpan, **Nonaktifkan / Aktifkan lagi** dan **Hapus**. Filter "Tampilkan nonaktif".
- Detail akun: **Hapus akun** hanya bila `deletable == true`; selain itu "Akun sudah punya riwayat, nonaktifkan saja."
- `BuyerSection` di form penjualan memakai `search` default (aktif saja).

- [ ] **Step 1: Tulis tes gagal**: `customerRenameAndDeactivate`, `accountDeleteOnlyWhenDeletable`.
- [ ] **Step 2: Jalankan.** Diharapkan GAGAL.
- [ ] **Step 3: Implementasikan.**
- [ ] **Step 4: Jalankan.** Diharapkan LULUS.
- [ ] **Step 5: Commit** `feat(pengelola): kelola pembeli dan hapus akun baru`

### Task 12: Ikon mata dihapus dan satuan semprot di Android

**Files:**
- Delete: `feature/financehome/FinanceVisibilityPreference.kt`, `android/app/src/test/java/com/inofarm/jogja/feature/financehome/FinanceVisibilityPreferenceTest.kt`
- Modify: `feature/financehome/FinanceOverviewScreen.kt` (buang `finance-eye`, biaya nyata selalu dirender), `feature/ManagerSheets.kt:72` (`managerRecordChoices()` tanpa parameter, selalu dengan Catat pengeluaran) dan pemanggilnya di `FinanceRoot.kt`
- Modify: `feature/activities/EntryForm.kt` (chip `NutritionUnits` untuk semprot → `row.unitName`, `unitId=""`), `feature/activities/domain/ActivityDraft.kt` (unit sah bila `unitName in NutritionUnits` untuk SPRAY juga), serialisasi payload semprot mengirim `unit_name`
- Test: tes draf kegiatan yang ada, `FinanceOverviewUiTest`, `FarmSeasonUiTest` (sheet Catat)

- [ ] **Step 1: Tulis tes gagal**: `sprayDoseWithTypedUnitIsValid` (`quantity="2"`, `unitName="L"` → tanpa error `materials.0`), `sprayPayloadSendsUnitName`, UI `realCostsAlwaysVisible` (`finance-eye` tidak ada, biaya nyata ada), `recordSheetAlwaysOffersExpense`.
- [ ] **Step 2: Jalankan.** Diharapkan GAGAL.
- [ ] **Step 3: Implementasikan.** Catatan semprot lama dengan `unitId` master tetap valid; saat koreksi, satuannya tampil sebagai teks dan chip kosong sampai pengguna memilih.
- [ ] **Step 4: Jalankan** unit test, lint dan UI terfokus. Diharapkan LULUS.
- [ ] **Step 5: Commit** `feat(android): biaya nyata selalu tampil, satuan semprot mL/L/gram`

### Task 13: Verifikasi menyeluruh

- [ ] `./scripts/test-backend.ps1`: semua lulus (catat jumlah tes/assertion; pembanding sebelum branch ini: 386 tes / 11.281 assertion).
- [ ] `./scripts/build-android.ps1 -JavaHome "C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot"`: assemble, JVM (pembanding 332) dan lint 0 error.
- [ ] Contract check, `OpenApiParityTest` dan `python scripts/check-finance-context.py`.
- [ ] Emulator terhadap Laravel nyata + `inofarm_test` (`scripts/start-test-backend.ps1`, baca dulu `backend/.env.testing`: `DB_DATABASE=inofarm_test`): hapus bahan tak terpakai, tolak bahan terpakai, nonaktifkan (lihat peringatan uang) lalu hapus GH kosong anggota musim, tolak anggota terakhir, hapus musim kosong, pembeli, Keuangan tanpa mata, Catat semprot dengan mL. Simpan tangkapan layar di `outputs/hapus-data-pengelola/`.
- [ ] Tinjauan akhir seluruh branch (skill executing-plans, bagian Final Review).

### Task 14: Pembersihan lima GH uji coba di `inofarm_finance_local`

Hanya sesudah Task 6 dan Task 13 lulus. Setiap langkah tulis menunggu "ya" pemilik untuk langkah itu.

- [ ] Pastikan `DB_DATABASE=inofarm_finance_local` di `backend/.env` dan `migrate:status --pending=1` kosong. Bila tidak, **BERHENTI**.
- [ ] **BERHENTI**, minta izin backup. Lalu `./scripts/backup-mysql.ps1 -OutDir outputs/hapus-data-pengelola-<YYYYMMDD> -EnvFile backend/.env`; catat path, ukuran, jumlah `CREATE TABLE` dan SHA-256.
- [ ] Angka acuan (hanya baca): `php backend/artisan inofarm:farm-season-preflight --out=../outputs/hapus-data-pengelola-<YYYYMMDD>/sebelum.json`, jumlah baris per tabel untuk GH1 dan GH2, kas Beranda bulan berjalan, `SeasonOverview::buildFarm(Musim 1)` dalam transaksi yang di-rollback (TC Rp22.500.000, penjualan Rp350.000).
- [ ] Dry run: `php backend/artisan inofarm:purge-greenhouse 81c1a78d-63c1-4d97-9eda-ee3a574dcecc`. **BERHENTI**: tunjukkan rinciannya dan tunggu "ya".
- [ ] `--execute` (ketik nama "UJI Pemulihan WR 09 Nov").
- [ ] Jalankan backend aplikasi (`scripts/start-backend.ps1`), pasang APK branch ini (`adb install -r`). **BERHENTI**: minta pemilik login sebagai pengelola di emulator (agent tidak mengetik password akun asli). Lalu, bersama pemilik dan dengan "ya" sebelum setiap Hapus: GH UJI AUDIT (sudah nonaktif) → Hapus permanen; GH3, Gh4, GH5 → Nonaktifkan (cek teks peringatan uang) → Hapus permanen.
- [ ] Verifikasi hanya baca: hanya GH1 dan GH2 tersisa; Musim 1 berjalan dengan anggota GH1 dan GH2; orphan FK nol untuk semua FK di `information_schema.KEY_COLUMN_USAGE`; jumlah baris GH1/GH2 identik dengan acuan; `farm-season-preflight` sesudah: Musim 1 penjualan Rp350.000 (1 transaksi), panen Layak 12,5 kg dan Cacat 1,2 kg, tanpa "belum dinilai"; `buildFarm(Musim 1)` TC Rp9.000.000 (2 GH); `inofarm:finance-identities` sehat; aplikasi sesudah Perbarui tidak menampilkan GH yang dihapus di Beranda, Catat, Kelola maupun anggota Musim 1. Bila ada yang berbeda, **BERHENTI**; restore hanya atas perintah pemilik.

### Task 15: Konteks dan keputusan

**Files:**
- Modify: `docs/migration/finance-20261029/DECISIONS.md` (pengecualian hard delete, hapus musim kebun, purge, aturan uang musim kebun 1 dan 3 Desember tetap)
- Create: `docs/context/MANAGER_DELETE_EVIDENCE_<YYYYMMDD>.md` (hasil tes, emulator, pembersihan data asli: backup, dry run, angka sebelum/sesudah)
- Modify: `CLAUDE.md` (paragraf ringkas di atas; ubah "tidak ada hard delete" pada batas integritas; tabel kewenangan; baris Kelola), `README.md` (fitur pengelola: Hapus, pembeli). Tambahan antislop yang belum di-commit di `CLAUDE.md`/`AGENTS.md` milik pemilik: jangan ikut di-commit (stage hanya hunk sendiri).

- [ ] Tulis dokumen, lalu `python scripts/check-finance-context.py` sampai lulus.
- [ ] Commit `docs(konteks): hapus data pengelola dan pembersihan GH uji coba`.
