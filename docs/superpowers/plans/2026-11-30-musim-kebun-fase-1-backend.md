# Musim kebun Fase 1: fondasi backend — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Server mengenal musim kebun (`farm_seasons`): pengelola bisa membuat musim, memasukkan dan mengeluarkan greenhouse, mengubah, menutup dan membuka musim. Data lama digabung otomatis per nomor musim, dan Android lama tetap berjalan.

**Architecture:** Tabel baru `farm_seasons`. Setiap baris `seasons` yang ada menjadi keanggotaan "GH ini ikut musim itu" lewat `seasons.farm_season_id`. Semua aturan yang sudah menempel ke `seasons` (kelompok tanam, kegiatan, panen, penjualan, alokasi) tidak berubah. `FarmSeasonService` menjalankan setiap perubahan lewat `MutationLedger` dalam satu transaksi. Ledger diperluas supaya satu operasi bisa menerbitkan baris feed untuk setiap GH yang tersentuh.

**Tech Stack:** PHP 8 / Laravel 13, Query Builder, PHPUnit dengan MySQL `inofarm_test`, OpenAPI `contracts/v2/openapi.json`.

**Spec:** [docs/superpowers/specs/2026-11-30-musim-kebun-design.md](../specs/2026-11-30-musim-kebun-design.md)

## Global Constraints

- Migration hanya menambah: tabel `farm_seasons` dan kolom `seasons.farm_season_id`. Tidak ada `down()` yang menghapus data (pola: `throw new LogicException(...)`).
- Tes hanya di MySQL `inofarm_test` lewat `scripts/test-backend.ps1` atau PHPUnit langsung dari `backend/`. Jangan `migrate:fresh`, `reset`, `seed` atau `migrate` pada `inofarm_finance_local` di fase ini.
- Semua route baru pengelola saja (middleware `finance-manager`). Pekerja mendapat 403.
- Mutasi memakai envelope v2 (`schema_version`, `sync_epoch`, `operation_id`, `entity_id`, `entity_type`, `action`, `base_version`, `payload`), `entity_type` = `farm_season`.
- Satu GH hanya boleh punya satu `seasons` berstatus `open`. Kode galat `greenhouse_in_open_season`, HTTP 422.
- Nama musim unik tanpa membedakan huruf besar kecil dan spasi ganda (`name_key`). Kode galat `farm_season_name_taken`, HTTP 422. Maksimal 150 karakter.
- Tutup musim lewat `farm-seasons` **tidak** menolak sisa buah. Tutup lewat route lama `seasons/{id}/close` tetap menegakkan aturan sisa buah (`assertSoldOut`) dan aturan periode berjalan seperti sekarang.
- Pesan galat berbahasa Indonesia. Tidak ada em dash di teks pengguna.
- Angka uang di respons berupa string desimal 2 digit, kg string 6 digit, sesuai kontrak v2.
- Branch fitur kebab-case tanpa prefix `codex/`, mis. `musim-kebun-backend`. Commit hanya file task. Jangan push atau merge tanpa izin pengguna.

## Review Focus

1. **Dua pengelola memasukkan GH yang sama ke dua musim berbeda pada waktu bersamaan.** Yang kedua harus mendapat `greenhouse_in_open_season`, bukan dua keanggotaan open. Kunci baris `greenhouses` diurutkan menurut `id` untuk mencegah deadlock. Tes di Task 2 mensimulasikan urutan kedua (GH sudah anggota musim lain).
2. **Operasi yang dikirim ulang (retry dari HP)** dengan `operation_id` sama harus mengembalikan receipt yang sama tanpa membuat keanggotaan ganda. Tes di Task 2.
3. **Pekerja tetap bisa mencatat setelah GH-nya dimasukkan ke musim.** Keanggotaan baru harus muncul di feed GH itu dengan `audience` `all`, sehingga `RecordingTarget` di HP pekerja melihat musim open. Tes di Task 2 membaca `sync/changes` sebagai pekerja.
4. **Menutup musim saat GH sedang punya periode berjalan.** Penutupan harus berhasil, `greenhouses.running_group_id` menjadi null, dan perubahan GH masuk feed. Tes di Task 4.
5. **Nama musim yang hanya berbeda huruf besar atau spasi** ("Musim Akhir 2026 " dan "musim  akhir 2026") ditolak sebagai nama yang sama. Tes di Task 2.

---

## File Structure

| Berkas | Tanggung jawab |
|---|---|
| `backend/database/migrations/2026_11_30_000025_farm_seasons.php` (baru) | Schema `farm_seasons`, kolom `seasons.farm_season_id`, panggil backfill |
| `backend/app/Domain/Cultivation/FarmSeasonMigration.php` (baru) | Backfill: gabung `seasons` per `sequence` menjadi musim kebun |
| `backend/app/Domain/Cultivation/FarmSeasonService.php` (baru) | Baca, buat, ubah, anggota, tutup, buka musim kebun |
| `backend/app/Http/Controllers/V2/FarmSeasonController.php` (baru) | Validasi input dan respons HTTP |
| `backend/routes/api_v2.php` | Route `farm-seasons` |
| `backend/app/Domain/Sync/MutationLedger.php` | Baris feed tambahan per GH (`$change['feed']`) |
| `backend/app/Domain/Identity/EntityIdentity.php` | Jenis `farm_season` |
| `backend/app/Domain/Cultivation/MasterService.php` | `seasons`: publicRow memuat musim kebun, create lama membuat musim kebun, close/reopen lama diteruskan |
| `backend/tests/Feature/FarmSeasonBackfillTest.php` (baru) | Tes backfill |
| `backend/tests/Feature/FarmSeasonTest.php` (baru) | Tes API musim kebun |
| `backend/tests/Feature/{FinanceExpenseTest,FinanceSaleLinesTest,FinanceSaleTest,FinanceStandardCostTest}.php` | Menyesuaikan tes yang membuat dua musim open di satu GH |
| `contracts/v2/openapi.json`, `contracts/v2/schemas/` | Kontrak route baru |

---

### Task 1: Migration 25 dan backfill musim kebun

**Files:**
- Create: `backend/database/migrations/2026_11_30_000025_farm_seasons.php`
- Create: `backend/app/Domain/Cultivation/FarmSeasonMigration.php`
- Test: `backend/tests/Feature/FarmSeasonBackfillTest.php`

**Interfaces:**
- Produces: tabel `farm_seasons` dengan kolom `id` uuid PK, `name` varchar(150), `name_key` varchar(150) unique, `start_date` date, `notes` text null, `status` varchar(20) default `open` (CHECK `open|closed`), `closed_at` timestamp(6) null, `closed_by` FK `users.id` null, `version` unsigned int default 1, timestamps(6). Kolom `seasons.farm_season_id` uuid null, FK ke `farm_seasons` (`restrictOnDelete`), index.
- Produces: `FarmSeasonMigration::backfill(): void` dan `FarmSeasonMigration::nameKey(string $name): string` (lowercase `mb_strtolower`, trim, spasi berurutan menjadi satu). `FarmSeasonService` memakai `nameKey` yang sama.

- [ ] **Step 1: Tulis tes yang gagal**

Fixture dibuat dengan `DB::table(...)->insert` agar tidak melewati aturan baru. GH dibuat lewat `createMaster('greenhouses', ...)`. Setiap tes diawali `DB::table('seasons')->update(['farm_season_id' => null]); DB::table('farm_seasons')->delete();`.

```php
public function test_seasons_with_the_same_number_become_one_farm_season(): void
// GH A: seq 1 open start 2026-10-22, seq 2 closed start 2026-06-01... (gunakan urutan tanggal yang membuat min jelas)
// GH B: seq 1 open start 2026-10-20
// sesudah backfill():
$this->assertSame(2, DB::table('farm_seasons')->count());
$musim1 = DB::table('farm_seasons')->where('name', 'Musim 1')->first();
$this->assertSame('2026-10-20', $musim1->start_date);
$this->assertSame('open', $musim1->status);
$this->assertSame(2, DB::table('seasons')->where('farm_season_id', $musim1->id)->count());
$this->assertSame('closed', DB::table('farm_seasons')->where('name', 'Musim 2')->value('status'));
$this->assertSame(0, DB::table('seasons')->whereNull('farm_season_id')->count());

public function test_season_without_number_keeps_its_own_name(): void
// seasons.sequence null, name 'Musim uji coba' -> farm season bernama 'Musim uji coba'

public function test_backfill_stops_when_a_greenhouse_would_have_two_open_seasons(): void
// GH A: seq 1 open dan seq 2 open
$this->expectException(\RuntimeException::class);
$this->expectExceptionMessage('GH A');
FarmSeasonMigration::backfill();

public function test_backfill_runs_twice_without_duplicates(): void
// backfill(); backfill(); -> jumlah farm_seasons sama dengan sesudah panggilan pertama
```

- [ ] **Step 2: Jalankan tes, pastikan gagal**

Run (dari `backend/`): `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonBackfillTest.php`
Expected: FAIL karena tabel `farm_seasons` / kelas `FarmSeasonMigration` belum ada.

- [ ] **Step 3: Tulis migration dan `FarmSeasonMigration::backfill()`**

Urutan backfill: (1) baris `seasons` dengan `farm_season_id` null dan `sequence` tidak null, dikelompokkan per `sequence` urut naik; nama `Musim n`, bila `name_key` sudah dipakai `Musim n (lama)`; `start_date` minimum anggota; `status` `open` bila ada anggota open. (2) baris tanpa `sequence`: satu musim kebun per baris, nama `seasons.name`, bila bentrok ditambah ` (2)`, ` (3)` dst. (3) sesudahnya, cari GH yang punya lebih dari satu `seasons` open; bila ada, lempar `RuntimeException('Backfill musim kebun berhenti: <nama GH>, ... punya lebih dari satu musim terbuka. Tutup salah satu dulu.')`. Pengecekan (3) dijalankan **sebelum** menulis apa pun, agar database tidak setengah terisi. `id` musim kebun memakai `Str::uuid()`. Migration memanggil `FarmSeasonMigration::backfill()` sesudah schema, seperti migration 23 memanggil `StandardCostMigration::backfillSequences()`.

- [ ] **Step 4: Jalankan tes, pastikan lulus**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonBackfillTest.php`
Expected: 4 tes PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/database/migrations/2026_11_30_000025_farm_seasons.php backend/app/Domain/Cultivation/FarmSeasonMigration.php backend/tests/Feature/FarmSeasonBackfillTest.php
git commit -m "feat(musim): tabel musim kebun dan backfill per nomor musim"
```

---

### Task 2: Buat dan baca musim kebun

**Files:**
- Create: `backend/app/Domain/Cultivation/FarmSeasonService.php`
- Create: `backend/app/Http/Controllers/V2/FarmSeasonController.php`
- Modify: `backend/routes/api_v2.php` (grup terautentikasi yang sama dengan `season-cost-sheets`)
- Modify: `backend/app/Domain/Sync/MutationLedger.php:52-59`
- Modify: `backend/app/Domain/Identity/EntityIdentity.php` (`SOURCES`)
- Modify: `backend/app/Domain/Cultivation/MasterService.php` (`publicRow` untuk `seasons`)
- Test: `backend/tests/Feature/FarmSeasonTest.php`

**Interfaces:**
- Consumes: `FarmSeasonMigration::nameKey(string): string` (Task 1).
- Produces:
  - `FarmSeasonService::list(User $actor): array` (urut `start_date` turun, lalu `name`).
  - `FarmSeasonService::show(User $actor, string $id): array`.
  - `FarmSeasonService::publicRow(object $farm): array` dengan kunci `id, name, start_date, notes, status, closed_at, closed_by_name, version, created_at, updated_at, members[], sales_amount`. `members[]` berisi `season_id, greenhouse_id, greenhouse_name, greenhouse_active, status, groups[] {id, variety_name, sowing_date}, harvested_kg`. `sales_amount` adalah jumlah `sales.total_amount` aktif dan lunas pada `season_id` anggota (string 2 digit).
  - `FarmSeasonService::mutate(User $actor, array $op): array` mengembalikan `['status' => int, 'body' => array]` dari ledger. Aksi Task 2: `create`. Task 3 dan 4 menambah aksi lain.
  - `EntityIdentity::SOURCES['farm_season'] = ['farm_seasons', 'id']`.
  - `MutationLedger::run`: `$execute` boleh mengembalikan `feed` berupa list `['greenhouse_id' => string, 'entity_type' => string, 'entity_id' => string, 'version' => int, 'body' => array, 'audience' => 'all'|'manager']`. Setiap entri disisipkan ke `change_feed` dengan `tombstone` dihitung seperti baris utama (`active === false` atau `record_state === 'cancelled'`), ditambah `'tombstone' => true` bila entri membawa kunci `tombstone`.
  - Route: `GET farm-seasons`, `GET farm-seasons/{id}`, `POST farm-seasons` (semua `finance-manager`).
  - `seasons` publicRow menambah `farm_season_id` (string|null) dan `farm_season_name` (string|null).

- [ ] **Step 1: Tulis tes yang gagal**

Helper di kelas tes:

```php
private function farm(array $ghIds, string $name = 'Musim Akhir 2026', string $start = '2026-10-20'): \Illuminate\Testing\TestResponse
{
    return $this->postJson('/api/v2/farm-seasons', $this->operation('farm_season',
        ['name' => $name, 'start_date' => $start, 'notes' => null, 'greenhouse_ids' => $ghIds]));
}
```

```php
public function test_manager_creates_a_farm_season_with_two_greenhouses(): void
// dua GH baru tanpa musim
$data = $this->farm([$a['id'], $b['id']])->assertCreated()->json('data');
$this->assertSame('Musim Akhir 2026', $data['name']);
$this->assertSame('open', $data['status']);
$this->assertCount(2, $data['members']);
$this->assertSame('Musim Akhir 2026', DB::table('seasons')->where('greenhouse_id', $a['id'])->value('name'));
$this->assertSame('2026-10-20', DB::table('seasons')->where('greenhouse_id', $b['id'])->value('start_date'));
$this->assertSame(1, DB::table('change_feed')->where('entity_type', 'seasons')->where('greenhouse_id', $a['id'])->count());
$this->assertSame(1, DB::table('change_feed')->where('entity_type', 'seasons')->where('greenhouse_id', $b['id'])->count());

public function test_greenhouse_already_in_an_open_season_is_rejected(): void
$this->farm([$a['id']])->assertCreated();
$this->farm([$a['id'], $b['id']], 'Musim lain')->assertStatus(422)->assertJsonPath('code', 'greenhouse_in_open_season');
$this->assertSame(0, DB::table('seasons')->where('greenhouse_id', $b['id'])->count());

public function test_name_is_unique_ignoring_case_and_spaces(): void
$this->farm([$a['id']], 'Musim Akhir 2026 ')->assertCreated();
$this->farm([$b['id']], 'musim  akhir 2026')->assertStatus(422)->assertJsonPath('code', 'farm_season_name_taken');

public function test_inactive_greenhouse_cannot_join(): void
DB::table('greenhouses')->where('id', $a['id'])->update(['active' => false]);
$this->farm([$a['id']])->assertStatus(422);

public function test_replayed_operation_returns_the_same_receipt(): void
$op = $this->operation('farm_season', [...]);
$first = $this->postJson('/api/v2/farm-seasons', $op)->assertCreated()->json();
$second = $this->postJson('/api/v2/farm-seasons', $op)->assertCreated()->json();
$this->assertSame($first, $second);
$this->assertSame(1, DB::table('seasons')->where('greenhouse_id', $a['id'])->count());

public function test_worker_cannot_create_but_sees_the_new_membership(): void
// worker account: POST farm-seasons -> 403
// manager membuat musim untuk GH A; worker GET /api/v2/sync/changes?activity_reviews=1 memuat entity_type 'seasons'
// dengan data.farm_season_name === 'Musim Akhir 2026' dan data.status === 'open'

public function test_list_orders_newest_start_date_first(): void
// musim '2026-06-01' dan '2026-10-20' -> data[0].start_date === '2026-10-20'
```

- [ ] **Step 2: Jalankan tes, pastikan gagal**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonTest.php`
Expected: FAIL dengan 404 pada `/api/v2/farm-seasons`.

- [ ] **Step 3: Implementasi**

- Controller `store`: `OperationInput::read($request, 'farm_season', 'create', ['name' => ['required','string','max:150','regex:/\S/u'], 'start_date' => 'required|date_format:Y-m-d', 'notes' => 'present|nullable|string|max:1000', 'greenhouse_ids' => 'required|array|min:1|max:100', 'greenhouse_ids.*' => ['required', OperationInput::UUID, 'distinct']])`. `index` dan `show` memakai `ScopedRead::run` seperti `SeasonCostSheetController`.
- `FarmSeasonService::mutate` aksi `create` di dalam `MutationLedger::run`: authorize `access->manager`; kunci `greenhouses` yang diminta (`whereIn(id)->orderBy('id')->lockForUpdate()`), semuanya harus aktif dan ada dalam cakupan; tolak bila ada `seasons` open untuk GH itu; cek `name_key`; insert `farm_seasons`; untuk setiap GH insert `seasons` (id `Str::uuid()`, klaim `EntityIdentity::claim('seasons', $id)`, `name` = nama musim, `start_date`, `end_date` null, `status` open, `sequence` = max per GH + 1, `farm_season_id`); kembalikan `greenhouse_id => null`, `after => publicRow`, dan `feed` berisi satu entri `seasons` per GH (body = `MasterService::publicRow('seasons', ...)`, `audience` `all`).
- `MutationLedger::run`: sesudah blok feed utama, sisipkan setiap entri `$change['feed'] ?? []`.

- [ ] **Step 4: Jalankan tes, pastikan lulus**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonTest.php`
Expected: 7 tes PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/app/Domain/Cultivation/FarmSeasonService.php backend/app/Http/Controllers/V2/FarmSeasonController.php backend/routes/api_v2.php backend/app/Domain/Sync/MutationLedger.php backend/app/Domain/Identity/EntityIdentity.php backend/app/Domain/Cultivation/MasterService.php backend/tests/Feature/FarmSeasonTest.php
git commit -m "feat(musim): buat dan baca musim kebun beserta greenhouse anggotanya"
```

---

### Task 3: Ubah musim, tambah dan keluarkan greenhouse

**Files:**
- Modify: `backend/app/Domain/Cultivation/FarmSeasonService.php`
- Modify: `backend/app/Http/Controllers/V2/FarmSeasonController.php`, `backend/routes/api_v2.php`
- Test: `backend/tests/Feature/FarmSeasonTest.php`

**Interfaces:**
- Consumes: `FarmSeasonService::mutate`, entri `feed` ledger (Task 2).
- Produces:
  - `PATCH farm-seasons/{id}` aksi `update`, payload `name, start_date, notes, reason?` (`reason` lewat `OperationInput::reasonRule`).
  - `POST farm-seasons/{id}/members` aksi `add_members`, payload `greenhouse_ids[]`.
  - `POST farm-seasons/{id}/members/{greenhouseId}/remove` aksi `remove_member`, payload `reason?`.
  - Kode galat baru: `farm_season_closed` (422) untuk perubahan pada musim tertutup, `member_has_records` (422).

- [ ] **Step 1: Tulis tes yang gagal**

```php
public function test_rename_updates_every_member_season(): void
// PATCH dengan base_version 1, name 'Musim Akhir 2026 revisi', start_date '2026-10-18'
$this->assertSame('Musim Akhir 2026 revisi', DB::table('seasons')->where('greenhouse_id', $a['id'])->value('name'));
$this->assertSame('2026-10-18', DB::table('seasons')->where('greenhouse_id', $b['id'])->value('start_date'));
// feed: entri 'seasons' kedua untuk setiap GH

public function test_add_greenhouse_later(): void
// musim dengan GH A, lalu add_members [B] -> members 2, B punya seasons open dengan farm_season_id musim itu

public function test_remove_unused_member(): void
// remove_member B -> baris seasons B hilang, change_feed memuat entri 'seasons' B dengan tombstone = 1, members 1

public function test_member_with_planting_group_cannot_be_removed(): void
// buat varietas + planting_groups di season_id anggota A
$this->postJson(...remove A...)->assertStatus(422)->assertJsonPath('code', 'member_has_records');

public function test_last_member_cannot_be_removed(): void
// musim dengan satu GH -> remove -> 422

public function test_closed_season_cannot_be_renamed(): void
// tutup langsung di DB (status closed) -> PATCH -> 422 code farm_season_closed
```

- [ ] **Step 2: Jalankan tes, pastikan gagal**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonTest.php`
Expected: 6 tes baru FAIL (404 / 405).

- [ ] **Step 3: Implementasi**

- `update`: versi dicek dengan `MutationLedger::version`; `name_key` dicek ulang kecuali milik musim ini; nama dan `start_date` disalin ke semua `seasons` anggota (naikkan `version` masing-masing), satu entri `feed` per anggota.
- `add_members`: aturan sama dengan `create` (aktif, belum ada musim open), musim harus `open`.
- `remove_member`: anggota dianggap "punya catatan" bila ada baris pada salah satu tabel ini dengan `season_id` anggota: `planting_groups`, `activities`, `sales`, `cost_allocations`, `depreciation_allocations`. Musim harus punya lebih dari satu anggota. Baris `seasons` dihapus (data belum pernah dipakai) dan entri `feed` membawa `tombstone => true` dengan body publicRow terakhir. Audit operasi musim kebun mencatat `greenhouse_id` yang dikeluarkan di `after`.

- [ ] **Step 4: Jalankan tes, pastikan lulus**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonTest.php`
Expected: 13 tes PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/app/Domain/Cultivation/FarmSeasonService.php backend/app/Http/Controllers/V2/FarmSeasonController.php backend/routes/api_v2.php backend/tests/Feature/FarmSeasonTest.php
git commit -m "feat(musim): ubah musim kebun, tambah dan keluarkan greenhouse"
```

---

### Task 4: Tutup dan buka musim kebun, serta jalur `seasons` lama

**Files:**
- Modify: `backend/app/Domain/Cultivation/FarmSeasonService.php`
- Modify: `backend/app/Http/Controllers/V2/FarmSeasonController.php`, `backend/routes/api_v2.php`
- Modify: `backend/app/Domain/Cultivation/MasterService.php` (create dan close/reopen `seasons`)
- Modify: `backend/tests/Feature/FinanceExpenseTest.php:17`, `FinanceSaleLinesTest.php:322`, `FinanceSaleTest.php:74`, `FinanceStandardCostTest.php:15,118,262`
- Test: `backend/tests/Feature/FarmSeasonTest.php`

**Interfaces:**
- Consumes: Task 2 dan 3.
- Produces:
  - `POST farm-seasons/{id}/close` aksi `close`, payload `notes` (nullable string ≤1000). Mengisi `closed_at`, `closed_by`; semua anggota `status` closed; setiap GH anggota yang `running_group_id`-nya berada di musim ini diubah menjadi `running_group_id = null`, `running_period_reviewed = true`, `version + 1`, dengan entri `feed` `greenhouses`.
  - `POST farm-seasons/{id}/reopen` aksi `reopen`, payload `reason?`. Ditolak `greenhouse_in_open_season` bila salah satu GH anggota sudah ikut musim open lain.
  - `FarmSeasonService::createForLegacySeason(string $greenhouseId, string $name, string $startDate): string` mengembalikan id musim kebun baru. Menolak `greenhouse_in_open_season` dan `farm_season_name_taken`. Dipanggil `MasterService` untuk `POST seasons`.
  - `FarmSeasonService::memberCount(string $farmSeasonId): int`.
  - `FarmSeasonService::mirrorLegacyStatus(string $farmSeasonId, string $status, int $actorId): void` menyalin `status`, `closed_at`, `closed_by` (null saat dibuka) dan menaikkan `version` musim kebun. Dipanggil `MasterService` sesudah close/reopen lama berhasil pada musim kebun beranggota satu.

- [ ] **Step 1: Tulis tes yang gagal**

```php
public function test_close_any_time_ends_running_period_and_closes_members(): void
// context(): GH dengan musim lama + kelompok; tetapkan periode berjalan lewat POST greenhouses/{id}/running-period
// panen tersisa tidak masalah
$this->postJson('/api/v2/farm-seasons/'.$farmId.'/close', $this->operation('farm_season', ['notes' => null], 'close', $farmId, $version))->assertOk();
$this->assertSame('closed', DB::table('seasons')->where('id', $ctx['season']['id'])->value('status'));
$this->assertNull(DB::table('greenhouses')->where('id', $ctx['gh']['id'])->value('running_group_id'));
$this->assertTrue(DB::table('change_feed')->where('entity_type', 'greenhouses')->where('entity_id', $ctx['gh']['id'])->exists());

public function test_reopen_rejected_when_greenhouse_joined_another_open_season(): void
// tutup musim X (GH A), buat musim Y dengan GH A, reopen X -> 422 greenhouse_in_open_season

public function test_legacy_close_of_single_member_season_closes_farm_season(): void
// POST seasons/{id}/close dengan reason -> farm_seasons.status closed

public function test_legacy_close_keeps_unsold_rule(): void
// stok layak tersisa, POST seasons/{id}/close tanpa reason -> 422 code season_unsold_balance

public function test_legacy_close_of_multi_member_season_is_rejected(): void
// musim dengan GH A dan B; POST seasons/{seasonA}/close -> 422 code use_farm_season

public function test_legacy_season_create_makes_its_own_farm_season(): void
$s = $this->createMaster('seasons', ['greenhouse_id' => $gh['id'], 'name' => 'GH9 Musim 1', 'start_date' => '2026-11-01', 'end_date' => null]);
$this->assertSame('GH9 Musim 1', $s['farm_season_name']);
$this->assertSame(1, DB::table('farm_seasons')->where('name', 'GH9 Musim 1')->count());
```

- [ ] **Step 2: Jalankan tes, pastikan gagal**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/FarmSeasonTest.php`
Expected: 6 tes baru FAIL.

- [ ] **Step 3: Implementasi close/reopen dan jalur lama**

`MasterService::mutate` untuk `seasons`: pada `create`, sesudah menghitung `sequence`, isi `farm_season_id` dari `FarmSeasonService::createForLegacySeason(...)` dalam transaksi ledger yang sama. Pada `close`/`reopen`: bila `farm_season_id` terisi dan `memberCount(...) > 1`, lempar `DomainFailure('use_farm_season', 'Tutup atau buka musim ini dari halaman musim kebun.', 422)`. Bila beranggota satu, jalankan aturan lama tanpa perubahan (`assertSoldOut`, `RunningPeriod::guardMasterChange`), lalu panggil `mirrorLegacyStatus(...)`. Fixture stok tersisa untuk `test_legacy_close_keeps_unsold_rule` mengikuti pola panen di `FieldAlignmentTest`.

- [ ] **Step 4: Sesuaikan tes lama yang membuat musim open kedua di GH yang sama**

Tes di `FinanceExpenseTest:17`, `FinanceSaleLinesTest:322`, `FinanceSaleTest:74`, `FinanceStandardCostTest:15,118,262` membuat musim open kedua di GH yang sama. Sebelum membuat musim kedua, tutup musim pertama langsung di DB (`DB::table('seasons')->where('id', $ctx['season']['id'])->update(['status' => 'closed'])`) bila tes tidak membutuhkan musim pertama tetap terbuka. Bila tes membutuhkan musim pertama tetap terbuka (mis. penjualan pada musim pertama), buat musim kedua di GH lain. Maksud setiap tes tidak boleh berubah. Tulis satu baris komentar di setiap tempat itu: "Satu GH hanya boleh punya satu musim terbuka sejak musim kebun (30 Nov 2026)."

- [ ] **Step 5: Jalankan seluruh tes backend**

Run (dari root repo, PowerShell): `./scripts/test-backend.ps1`
Expected: guard lulus, lalu semua tes PASS (266 tes lama + tes baru). Bila tes lama lain gagal karena aturan satu musim open, perbaiki dengan pola Step 4 dan catat nama tesnya di pesan commit.

- [ ] **Step 6: Commit**

```bash
git add backend/app/Domain/Cultivation/FarmSeasonService.php backend/app/Domain/Cultivation/MasterService.php backend/app/Http/Controllers/V2/FarmSeasonController.php backend/routes/api_v2.php backend/tests/Feature
git commit -m "feat(musim): tutup dan buka musim kebun, jalur musim lama diteruskan"
```

---

### Task 5: Kontrak OpenAPI dan pemeriksaan akhir

**Files:**
- Modify: `contracts/v2/openapi.json`
- Create: `contracts/v2/schemas/farm-season.schema.json` (ikuti nama dan pola schema lain di folder itu)
- Modify: `contracts/v2/README.md` (daftar route)

**Interfaces:**
- Consumes: route dan bentuk respons Task 2–4.
- Produces: 7 path baru (`/farm-seasons`, `/farm-seasons/{id}`, `/farm-seasons/{id}/members`, `/farm-seasons/{id}/members/{greenhouseId}/remove`, `/farm-seasons/{id}/close`, `/farm-seasons/{id}/reopen`; GET/POST/PATCH sesuai route), dan schema `seasons` menambah `farm_season_id` serta `farm_season_name` (nullable).

- [ ] **Step 1: Jalankan parity, pastikan gagal**

Run (dari `backend/`): `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/OpenApiParityTest.php`
Expected: FAIL, route runtime `farm-seasons` tidak ada di OpenAPI.

- [ ] **Step 2: Tambah path dan schema**

Setiap operasi memakai envelope mutasi yang sudah ada (`$ref` ke komponen envelope) dan respons `data` = schema `farm-season`. Galat memakai komponen error yang sudah ada.

- [ ] **Step 3: Jalankan parity dan checker kontrak**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit tests/Feature/OpenApiParityTest.php`
Expected: PASS.
Run (dari root repo): `./.tools/finance-contracts-venv/Scripts/python.exe scripts/check-finance-contracts.py`
Expected: keluar 0 tanpa galat.

- [ ] **Step 4: Jalankan seluruh tes backend sekali lagi**

Run: `./scripts/test-backend.ps1`
Expected: semua PASS.

- [ ] **Step 5: Commit**

```bash
git add contracts/v2
git commit -m "docs(kontrak): route musim kebun di OpenAPI"
```

---

## Sesudah fase ini

- `inofarm_finance_local` **belum** dimigrasi. Penerapan menunggu Fase 5 (backup, cek tidak ada GH dengan dua musim terbuka, migrate, cek angka per Musim n).
- Lanjut ke [Fase 2](2026-11-30-musim-kebun-fase-2-backend-keuangan.md) (penjualan lintas GH, laporan per musim kebun, salinan beku), yang memakai antarmuka `FarmSeasonService` dan entri `feed` ledger dari rencana ini.
