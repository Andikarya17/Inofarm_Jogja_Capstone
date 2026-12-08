# Belanja/biaya (Fase 1) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Pengelola mencatat satu belanja (satu GH atau Semua GH) dalam satu form; server mengambil nama dan FC/VC dari baris lembar biaya musim kebun, lalu membuat alokasi penuh ke musim berjalan GH itu dalam transaksi yang sama, tanpa mengubah TC/Keuangan.

**Architecture:** Bentuk payload baru pada `POST/PATCH expenses` dan `POST expenses/{id}/cancel` ditangani `SpendService` baru; bentuk lama (`category_id`) tetap lewat `ExpenseService`. Semua GH = satu operasi ledger yang entity utamanya pembayaran GH pertama, ditambah pembayaran saudara (`split`) dengan `entry_batch_id` sama; `MutationLedger` diperluas agar satu operasi bisa menulis audit tambahan (laporan membaca revisi dari `audit_logs`). Android mendapat form Belanja sendiri (`SpendDraft`/`SpendEntryScreen`) yang membaca baris lembar dari `season-cost-sheets?farm_season_id=`; form lama hanya tersisa untuk pembayaran aset sampai Fase 2.

**Tech Stack:** Laravel 13 + Query Builder + BCMath, PHPUnit di MySQL `inofarm_test`; Kotlin/Compose, JUnit JVM; JSON Schema + OpenAPI di `contracts/v2`.

**Spec:** `docs/superpowers/specs/2026-12-08-alur-keuangan-satu-form-design.md` (bagian "Desain Fase 1"). Baca juga `docs/context/HANDOFF_ALUR_KEUANGAN_20261208.md`.

## Global Constraints

- Folder kerja `D:/Semester 7/Capstone 2/inofarm-keuangan`, branch `alur-keuangan-satu-form`. Jangan menyentuh folder utama (ada kerja pengguna yang belum di-commit).
- PHP: `.tools/php/php.exe` di folder kerja; jalankan PHPUnit dari `backend/`. Tes hanya ke `inofarm_test` (dipaksa `phpunit.xml`). Jangan reset/migrate:fresh/seed/restore database pengguna. Jangan jalankan PHPUnit bersamaan dengan runner lain yang menulis `inofarm_test`.
- MySQL `127.0.0.1:3307` harus hidup (Laragon) sebelum tes backend.
- Migration additive saja, nomor **27**. Migration ke `inofarm_finance_local` **tidak** termasuk rencana ini: hanya setelah backup dan izin pengguna.
- Kontrak lama tetap diterima: pembayaran dengan `category_id` + `payment_kind`, dan API `cost-allocations` untuk alokasi manual. Tes lama harus tetap lulus tanpa diubah, kecuali tes yang memang menguji perilaku yang spec ubah.
- Uang IDR string desimal 2 angka, BCMath, tanpa float. `paid_at` tidak boleh sesudah hari ini (WIB), tidak dibatasi tanggal mulai musim.
- Nama baris Lainnya wajib, maksimal **150** karakter, ada karakter non-spasi; `cost_class` hanya `FC`/`VC`; bawaan Android **Biaya variabel**.
- `allocation_basis` alokasi otomatis tepat `"Otomatis: <nama baris>"`; kolom `origin` = `'auto'`, data lama `'manual'`.
- Sisa sen pembagian Semua GH masuk ke **GH terakhir** menurut urutan nama GH (lalu id); jumlah baris = nominal yang diketik.
- Baris "Biaya penyusutan" (nama persis dari `StandardCostCatalog::REQUIRED`) tidak ditawarkan dan ditolak server sebagai tujuan belanja.
- Pesan pengguna berbahasa Indonesia sederhana tanpa kata "alokasi" atau "kategori" di form Belanja.
- Android: form pengelola menunggu server (`ManagerDelivery`), alur Batal / Simpan → Ringkasan (Ubah / Simpan). UI memakai skill `impeccable` + `antislop` (baca `.claude/skills/antislop/SKILL.md`), bukan `ponytail`. Bagian layar yang tidak disebut berubah tidak boleh berubah. Emulator hanya `Inofarm_Botanical_API30`, mode terang.
- Commit hanya file tugas sesudah pemeriksaan lulus; jangan stage `.env`, `local.properties`, `vendor`, `.tools`, log, build, outputs. Tidak push tanpa diminta.

## Review Focus

1. **Simpan ditekan dua kali / kirim ulang sesudah timeout pada Semua GH** → operasi yang sama dibalas receipt yang sama; tidak ada pembayaran, alokasi, audit atau feed ganda. (Task 4, `test_batch_replay_creates_nothing_twice`.)
2. **Nominal yang tidak habis dibagi** (Rp100.000 ke 3 GH) → 33.333,33 / 33.333,33 / 33.333,34; GH terakhir menurut nama menerima sisa, di server dan di Ringkasan Android. (Task 4 `test_batch_split_gives_leftover_cent_to_last_greenhouse_by_name`, Task 8 `shares_give_leftover_to_last`.)
3. **Baris lembar diganti nama atau dihapus sesudah belanja dicatat** → belanja lama tetap menampilkan nama salinan; koreksi tanpa mengganti baris tetap diterima walau baris sudah nonaktif; memilih baris nonaktif baru ditolak. (Task 5 `test_correction_keeps_copied_line_after_sheet_line_removed`.)
4. **GH dinonaktifkan atau musim ditutup sesudah belanja Semua GH** → "Batalkan semua GH" ditolak seluruhnya dengan alasan yang menyebut GH/musimnya; tidak ada baris yang setengah dibatalkan. (Task 5 `test_whole_batch_cancel_is_all_or_nothing`.)
5. **Anggota musim kebun berubah antara form dibuka dan Simpan** (GH ditambah/dikeluarkan) → server menolak `split` yang tidak sama dengan anggota aktif saat itu dengan pesan "Daftar greenhouse musim berubah. Muat ulang form." (Task 4 `test_batch_rejects_stale_member_list`.)

---

## Peta file

Backend (baru):
- `backend/database/migrations/2026_12_08_000027_spend_from_cost_sheet.php` — kolom baru `expenses` dan `cost_allocations`.
- `backend/app/Domain/Finance/SpendService.php` — create/update/cancel belanja bentuk baru, satu GH dan batch.
- `backend/app/Domain/Finance/SpendSplit.php` — pembagian sen Semua GH (murni, tanpa DB).
- `backend/app/Domain/Finance/RunningMembership.php` — mencari keanggotaan musim kebun berjalan sebuah GH dan anggota aktif satu musim kebun.
- `backend/tests/Feature/FinanceSpendTest.php`, `backend/tests/Feature/FinanceSpendBatchTest.php`, `backend/tests/Unit/SpendSplitTest.php`.

Backend (ubah):
- `backend/app/Domain/Sync/MutationLedger.php` — audit tambahan `audits`.
- `backend/app/Http/Controllers/V2/ExpenseController.php` — aturan payload baru, arahkan ke `SpendService`.
- `backend/app/Domain/Finance/ExpenseService.php` — tolak campur bentuk; tolak membatalkan pembayaran baru lewat jalur lama.
- `backend/app/Domain/Finance/CostAllocationService.php` — tolak ubah/batal alokasi `origin='auto'` dan alokasi manual ke pembayaran bentuk baru.
- `backend/app/Domain/Finance/SeasonCostSheetService.php` + `backend/app/Http/Controllers/V2/SeasonCostSheetController.php` — pembanding `recorded`.

Kontrak: `contracts/v2/expense-operation.schema.json`, `contracts/v2/fixtures/expense-operation*.json`, `contracts/v2/openapi.json`, `contracts/v2/EXPENSES.md`, `contracts/v2/STANDARD_COSTS.md`.

Android (baru, `android/app/src/main/java/com/inofarm/jogja/feature/expenses/`):
- `SpendDraft.kt` — isian, validasi, payload, local JSON.
- `SpendOptions.kt` — GH yang boleh, musim, pilihan "Untuk apa", `SpendSplit` (murni).
- `SpendRepository.kt`, `SpendEntryViewModel.kt`, `SpendEntryScreen.kt`.
- Tes JVM `android/app/src/test/java/com/inofarm/jogja/SpendDraftTest.kt`, `SpendOptionsTest.kt`.

Android (ubah): `feature/FinanceRoot.kt` (Catat → Uang keluar, buka koreksi), `feature/expenses/FinancialEntryScreen.kt` (Alat keuangan, detail), `feature/expenses/FinancialDraft.kt` (baca nama baris), `feature/history/HistoryRepository.kt` + `HistoryViewModel.kt` + `HistoryScreen.kt` (Batalkan semua GH), `feature/financehome/StandardCostModel.kt` + `StandardCostScreen.kt` (teks "tercatat").

Dokumen: `docs/migration/finance-20261029/DECISIONS.md`, `docs/context/SPEND_FASE_1_EVIDENCE_20261208.md` (baru), `CLAUDE.md`.

---

### Task 1: Migration 27

**Files:**
- Create: `backend/database/migrations/2026_12_08_000027_spend_from_cost_sheet.php`
- Test: `backend/tests/Feature/FinanceSpendTest.php` (berkas baru; tes skema pertama)

**Interfaces:**
- Produces: kolom `expenses.cost_line_id` (uuid null, FK `season_cost_lines.id` restrictOnDelete), `expenses.cost_line_name` (string 150 null), `expenses.cost_class` (string 2 null), `expenses.farm_season_id` (uuid null, FK `farm_seasons.id` restrictOnDelete), `expenses.entry_batch_id` (uuid null, index `expense_batch`); `expenses.category_id`, `category_name`, `category_version` menjadi nullable; CHECK `expense_source_shape`: `(category_id IS NOT NULL AND cost_line_name IS NULL) OR (category_id IS NULL AND cost_line_name IS NOT NULL AND cost_class IN ('FC','VC') AND farm_season_id IS NOT NULL AND payment_kind = 'operating')`; `cost_allocations.origin` (string 10, default `'manual'`, CHECK `origin IN ('manual','auto')`).
- Pembayaran bentuk baru dikenali dari `cost_line_name IS NOT NULL`.

- [ ] **Step 1: Tulis tes skema yang gagal**

```php
public function test_migration_27_shapes_expenses_and_allocations(): void
{
    foreach (['cost_line_id', 'cost_line_name', 'cost_class', 'farm_season_id', 'entry_batch_id'] as $c) {
        $this->assertTrue(Schema::hasColumn('expenses', $c), $c);
    }
    $this->assertTrue(Schema::hasColumn('cost_allocations', 'origin'));
    $nullable = collect(DB::select("SELECT COLUMN_NAME, IS_NULLABLE FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'expenses' AND COLUMN_NAME IN ('category_id','category_name','category_version')"))->pluck('IS_NULLABLE')->unique()->all();
    $this->assertSame(['YES'], $nullable);
    $this->assertSame('manual', DB::selectOne("SELECT COLUMN_DEFAULT d FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cost_allocations' AND COLUMN_NAME = 'origin'")->d);
}
```

- [ ] **Step 2: Jalankan, pastikan gagal**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit --filter test_migration_27 tests/Feature/FinanceSpendTest.php` (dari `backend/`)
Expected: FAIL, kolom `cost_line_id` tidak ada.

- [ ] **Step 3: Tulis migration 27** dengan `Schema::table` + `->change()` untuk kolom kategori, dan `DB::statement` untuk dua CHECK. `down()` menghapus CHECK, kolom dan index baru; tidak mengembalikan `NOT NULL` bila sudah ada baris bentuk baru (lempar `RuntimeException` dengan pesan jelas).

- [ ] **Step 4: Jalankan tes skema dan tes lama yang menyentuh skema**

Run: `../.tools/php/php.exe vendor/phpunit/phpunit/phpunit --filter "test_migration_27|FinanceExpenseTest|FinanceRecoveryTest|FinanceIdentityTest"`
Expected: PASS semua. Bila recovery gagal karena daftar kolom, tambahkan kolom baru ke daftar recovery yang sama (bukan generated, jadi ikut paket).

- [ ] **Step 5: Commit**

```bash
git add backend/database/migrations/2026_12_08_000027_spend_from_cost_sheet.php backend/tests/Feature/FinanceSpendTest.php
git commit -m "feat(keuangan): migration 27 untuk belanja dari lembar biaya"
```

### Task 2: Audit tambahan di MutationLedger

**Files:**
- Modify: `backend/app/Domain/Sync/MutationLedger.php:51-54` (sesudah insert audit utama)
- Test: `backend/tests/Feature/FinanceSpendTest.php`

**Interfaces:**
- Produces: kunci opsional `$change['audits']` = `list<array{entity_type:string, entity_id:string, action:string, before:?array, after:array}>`; tiap entri ditulis ke `audit_logs` dengan `operation_id`, `actor_id`, `reason` dan `server_at` yang sama dengan audit utama, `version = after['version']`. Kunci `feed` yang sudah ada tidak berubah.

- [ ] **Step 1: Tulis tes yang gagal** `test_ledger_writes_extra_audits_with_the_same_operation`: panggil `app(MutationLedger::class)->run()` langsung dengan closure `execute` yang mengembalikan `after` utama dan satu `audits` sintetis (`entity_type` `'cost_allocation'`, id baru, `after` berisi `id` dan `version` 1); assert ada 2 baris `audit_logs` dengan `operation_id` sama dan baris kedua `entity_type = 'cost_allocation'`, `version = 1`.

- [ ] **Step 2: Jalankan, pastikan gagal** — Expected: FAIL, hanya 1 baris audit.

- [ ] **Step 3: Tambahkan loop `audits`** tepat sesudah insert audit utama.

- [ ] **Step 4: Jalankan tes ini + `FinanceReplayStateTest`** — Expected: PASS.

- [ ] **Step 5: Commit** `feat(sync): satu operasi bisa menulis audit catatan pendamping`

### Task 3: Belanja satu GH (create)

**Files:**
- Create: `backend/app/Domain/Finance/RunningMembership.php`, `backend/app/Domain/Finance/SpendService.php`
- Modify: `backend/app/Http/Controllers/V2/ExpenseController.php:128-142` (`perform`)
- Test: `backend/tests/Feature/FinanceSpendTest.php`

**Interfaces:**
- Consumes: kolom Task 1, `audits` Task 2, `SeasonCostSheetService::ensureForFarmSeason(string, User): object`, `ExpenseBalance::publish/publicRow`, `ExpenseService::writableGreenhouse/openSeason/publicRow`, `EntityIdentity::claim`.
- Produces:
  - `RunningMembership::forGreenhouse(string $greenhouseId, bool $lock = false): ?object` → baris `seasons` (`id`, `greenhouse_id`, `farm_season_id`, `name`, `version`, `status`) milik musim kebun `status='open'` dengan `seasons.status='open'`; null bila tidak ada.
  - `RunningMembership::activeMembers(string $farmSeasonId): array<object{greenhouse_id, name, season_id}>` → anggota GH aktif dengan musim anggota terbuka, urut `name` lalu `greenhouse_id` (urutan PHP `strcmp`, bukan collation MySQL).
  - `SpendService::isSpendPayload(array $payload): bool` → true bila ada `cost_line_id` atau `cost_line_name`.
  - `SpendService::isSpendRow(string $expenseId): bool` → `cost_line_name IS NOT NULL`.
  - `SpendService::mutate(User $actor, array $op): array` (bentuk sama dengan `ExpenseService::mutate`).
- Payload create (bentuk baru): `greenhouse_id`, salah satu `cost_line_id` **atau** (`cost_line_name` + `cost_class`), `paid_at`, `amount`, `notes` (present, boleh ""), `entry_batch_id` (opsional), `split` (opsional, Task 4). Tanpa `category_id`/`payment_kind` (bila `payment_kind` dikirim harus `operating`).

- [ ] **Step 1: Tulis tes yang gagal** (helper: buat 2 GH + `POST farm-seasons` seperti `FarmSeasonTest::farm`, lalu `GET season-cost-sheets?farm_season_id=` untuk id baris):

```php
public function test_spend_from_sheet_line_creates_payment_and_full_auto_allocation(): void
// POST expenses {greenhouse_id: gh1, cost_line_id: <id "Benih">, paid_at: hari ini 10:00+07:00, amount: "250000", notes: ""}
// assertCreated; data.cost_line_name == "Benih", data.cost_class == "VC", data.farm_season_id == farm id, data.category_id == null, data.payment_kind == "operating"
// DB: satu cost_allocations aktif, expense_id = entity, season_id = musim anggota gh1, amount "250000.00", cost_class "VC",
//     allocation_basis "Otomatis: Benih", origin "auto"; expenses.allocated_amount == "250000.00"
// audit_logs: entity_type 'expense' dan 'cost_allocation' dengan operation_id sama
// change_feed: entity_type 'expense', 'cost_allocation', 'expense_balance' untuk gh1, audience 'manager'

public function test_spend_other_line_uses_typed_name_and_class(): void
// cost_line_name " Plastik mulsa " , cost_class "FC" → data.cost_line_name "Plastik mulsa", cost_line_id null, alokasi cost_class "FC", basis "Otomatis: Plastik mulsa"

public function test_spend_is_rejected_without_running_season(): void
// GH aktif tanpa keanggotaan → 422, code "no_running_season", message "Greenhouse ini belum punya musim berjalan. Mulai musim dulu."

public function test_spend_rejects_line_of_another_farm_season_and_depreciation_line(): void
// baris dari lembar musim kebun lain → 422 field_errors.cost_line_id "Pilih biaya dari lembar musim ini."
// baris "Biaya penyusutan" → 422 field_errors.cost_line_id "Biaya penyusutan dicatat lewat aset, bukan belanja."

public function test_spend_rejects_future_date_mixed_shape_and_bad_other_line(): void
// paid_at besok → 422 field_errors.paid_at; cost_line_id + category_id → 422 "Pilih salah satu: biaya dari lembar atau kategori lama."
// cost_line_name "   " → 422; cost_line_name 151 karakter → 422; cost_line_name tanpa cost_class → 422 field_errors.cost_class

public function test_spend_replay_returns_same_receipt_without_second_allocation(): void
// POST yang sama dua kali → JSON identik; cost_allocations count 1; audit_logs entity cost_allocation count 1

public function test_spend_does_not_change_standard_cost_or_farm_finance(): void
// isi lembar (PATCH season-cost-sheets) lalu ambil GET reports/season-overview?farm_season_id= dan GET season-cost-sheets?farm_season_id=;
// catat belanja; ambil lagi → totals FC/VC/TC dan seluruh angka overview identik (assertSame pada array)
```

- [ ] **Step 2: Jalankan, pastikan gagal** — `--filter FinanceSpendTest`; Expected: FAIL (422 karena `category_id` wajib).

- [ ] **Step 3: Ubah aturan `ExpenseController::perform` untuk `expenses`**: `greenhouse_id` required UUID; `category_id` sometimes UUID; `payment_kind` sometimes `in:operating,asset_acquisition`; `cost_line_id` sometimes UUID; `cost_line_name` sometimes `string|max:150|regex:/\S/u`; `cost_class` sometimes `in:FC,VC`; `entry_batch_id` sometimes UUID (dilarang pada update); `split` sometimes `array|min:2|max:20` dengan `split.*` `array:greenhouse_id,expense_id`, keduanya required UUID distinct (dilarang pada update); `paid_at`, `amount`, `notes` seperti sekarang. Aturan cancel: `whole_batch` sometimes boolean. Lalu arahkan: create dengan `isSpendPayload` → `SpendService`; update/cancel dengan `isSpendRow(id)` → `SpendService`; lainnya → layanan lama. Bentuk lama tanpa `category_id` atau `payment_kind` tetap 422 dengan pesan lama.

- [ ] **Step 4: Implementasikan `RunningMembership` dan jalur create satu GH `SpendService`** dalam satu `MutationLedger::run`: authorize = manager + akses GH; execute = cek `entity_exists`, `writableGreenhouse`, keanggotaan berjalan (`lock`), `openSeason`, baris lembar dari `ensureForFarmSeason` (`active=true`, bukan "Biaya penyusutan"), insert pembayaran (`payment_kind='operating'`, salinan nama/kelas, `farm_season_id`, `entry_batch_id`, `allocated_amount = amount`), klaim `expense_balance` dan `cost_allocation`, insert alokasi `origin='auto'`, `balance->publish`, kembalikan `audits` (alokasi) dan `feed` (alokasi, audience `manager`, GH yang sama). Trim `cost_line_name` sebelum simpan.

- [ ] **Step 5: Jalankan `FinanceSpendTest` + `FinanceExpenseTest`** — Expected: PASS.

- [ ] **Step 6: Commit** `feat(keuangan): belanja satu GH dari lembar biaya dengan alokasi otomatis`

### Task 4: Belanja Semua GH (batch)

**Files:**
- Create: `backend/app/Domain/Finance/SpendSplit.php`, `backend/tests/Unit/SpendSplitTest.php`, `backend/tests/Feature/FinanceSpendBatchTest.php`
- Modify: `backend/app/Domain/Finance/SpendService.php`

**Interfaces:**
- Consumes: `RunningMembership::activeMembers`, jalur create Task 3.
- Produces: `SpendSplit::shares(string $total, array $orderedGreenhouseIds): array<string,string>` (greenhouse_id → nominal 2 desimal; dasar = floor(sen/n), GH terakhir mendapat dasar + sisa).
- Aturan batch: `split` memuat entity utama (`expense_id == entity_id`, `greenhouse_id == payload.greenhouse_id`); `entry_batch_id` wajib bila `split` ada; himpunan GH `split` harus sama persis dengan `activeMembers(farm_season_id GH utama)`; semua GH anggota musim kebun yang sama. Tiap pembayaran saudara: id dari `split`, klaim `expense` + `expense_balance` + `cost_allocation`, nominal dari `SpendSplit`, audit + feed + balance publish sendiri. Respons = baris utama.

- [ ] **Step 1: Tulis tes unit yang gagal**

```php
public function test_shares_give_leftover_cent_to_last(): void
{
    $this->assertSame(['a' => '33333.33', 'b' => '33333.33', 'c' => '33333.34'], SpendSplit::shares('100000', ['a', 'b', 'c']));
    $this->assertSame(['a' => '0.00', 'b' => '0.01'], SpendSplit::shares('0.01', ['a', 'b']));
    $this->assertSame(['a' => '50.00', 'b' => '50.00'], SpendSplit::shares('100.00', ['a', 'b']));
}
```

- [ ] **Step 2: Tulis tes fitur yang gagal** di `FinanceSpendBatchTest`:
  - `test_batch_creates_one_payment_per_greenhouse_with_same_batch_id` (3 GH "GH B", "GH A", "GH C" → urutan nama A, B, C; nominal "100000"; tiap GH satu pembayaran + satu alokasi otomatis; GH C 33.333,34; semua `entry_batch_id` sama; `sum(amount) == 100000.00`).
  - `test_batch_split_gives_leftover_cent_to_last_greenhouse_by_name`.
  - `test_batch_replay_creates_nothing_twice` (kirim dua kali: receipt identik; `expenses` 3, `cost_allocations` 3, `audit_logs` per entity tidak bertambah).
  - `test_batch_is_all_or_nothing_when_one_greenhouse_is_closed` (tutup musim anggota satu GH lewat `seasons` → 409/422 `season_closed`; `expenses` 0, `cost_allocations` 0, `sync_operations` 0).
  - `test_batch_rejects_stale_member_list` (split tanpa satu anggota aktif → 422 message "Daftar greenhouse musim berubah. Muat ulang form."; split dengan GH bukan anggota → 422 sama).
  - `test_batch_rejects_split_without_main_entity_or_batch_id`.

- [ ] **Step 3: Jalankan, pastikan gagal.**

- [ ] **Step 4: Implementasikan `SpendSplit` dan jalur batch di `SpendService`** (kunci semua musim anggota dengan `lockForUpdate` urut `id` sebelum menulis; semua validasi sebelum insert pertama).

- [ ] **Step 5: Jalankan `SpendSplitTest`, `FinanceSpendBatchTest`, `FinanceSpendTest`** — Expected: PASS.

- [ ] **Step 6: Commit** `feat(keuangan): belanja Semua GH satu operasi, dibagi rata per GH`

### Task 5: Koreksi dan pembatalan belanja; jaga jalur lama

**Files:**
- Modify: `backend/app/Domain/Finance/SpendService.php`, `backend/app/Domain/Finance/ExpenseService.php`, `backend/app/Domain/Finance/CostAllocationService.php`
- Test: `backend/tests/Feature/FinanceSpendTest.php`, `backend/tests/Feature/FinanceSpendBatchTest.php`

**Interfaces:**
- Update bentuk baru: payload sama dengan create tanpa `entry_batch_id`/`split`; `greenhouse_id` harus sama dengan baris (422 "Greenhouse tidak dapat dipindah; batalkan lalu catat ulang."); baris lembar boleh diganti ke baris aktif lembar musim kebun yang sama; baris yang sama boleh tetap walau kini nonaktif (salinan nama/kelas lama dipertahankan). Alokasi otomatis ikut: `amount`, `cost_class`, `allocation_basis`, versi naik, audit + feed. `allocated_amount = amount`. Musim anggota harus terbuka.
- Cancel bentuk baru: batalkan alokasi otomatis (versi naik, audit + feed), set `allocated_amount = 0`, lalu pembayaran. `whole_batch: true` → semua baris aktif dengan `entry_batch_id` sama dibatalkan dalam operasi yang sama (versi dasar hanya diperiksa untuk baris utama); satu baris gagal (GH nonaktif, musim tertutup) → tidak ada yang dibatalkan, pesan menyebut nama GH.
- `ExpenseService::mutate` menolak update bentuk lama yang membawa kunci bentuk baru (422 "Pembayaran lama tetap memakai kategori.").
- `CostAllocationService::mutate` menolak (422) update/cancel alokasi `origin='auto'` ("Bagian ini ikut belanjanya. Ubah atau batalkan belanjanya.") dan create alokasi manual ke pembayaran bentuk baru ("Belanja ini sudah masuk ke musimnya.").

- [ ] **Step 1: Tulis tes yang gagal**:
  - `test_spend_correction_updates_payment_and_auto_allocation_together` (nominal 250000 → 300000, baris Benih → Nutrisi AB Mix: alokasi `amount` 300000.00, basis "Otomatis: Nutrisi AB Mix", versi alokasi 2; audit `cost_allocation` versi 2 ada).
  - `test_correction_keeps_copied_line_after_sheet_line_removed` (tambah baris tambahan "Plastik" di lembar, catat belanja ke baris itu, hapus baris lewat PATCH lembar, koreksi nominal dengan `cost_line_id` sama → 200, `cost_line_name` tetap "Plastik"; belanja baru ke baris itu → 422).
  - `test_spend_cancel_cancels_auto_allocation_first` (200; alokasi `cancelled`, pembayaran `cancelled`, `allocated_amount` 0.00).
  - `test_whole_batch_cancel_is_all_or_nothing` (batch 2 GH; nonaktifkan GH kedua lewat jalur yang ada → cancel `whole_batch` 422 menyebut nama GH; semua baris tetap aktif; aktifkan lagi → cancel 200, keduanya `cancelled`).
  - `test_single_row_cancel_in_batch_leaves_siblings`.
  - `test_auto_allocation_cannot_be_edited_or_cancelled_directly` dan `test_manual_allocation_to_spend_payment_is_rejected`.
  - `test_spend_correction_rejected_while_season_closed_and_allowed_after_reopen` (tutup lalu buka musim kebun lewat `farm-seasons/{id}/close|reopen`).
  - `test_legacy_category_payment_and_manual_allocation_still_work` (salin alur inti `FinanceExpenseTest::test_split_source_balance_replay_correction_and_cancellation_reconcile_exactly` tidak perlu: cukup jalankan tes lama tanpa perubahan di Step 4).

- [ ] **Step 2: Jalankan, pastikan gagal.**

- [ ] **Step 3: Implementasikan** update/cancel di `SpendService` dan penolakan di dua layanan lama.

- [ ] **Step 4: Jalankan seluruh suite keuangan** — `--filter "Finance|FarmSeason"`; Expected: PASS semua (tes lama tidak diubah).

- [ ] **Step 5: Commit** `feat(keuangan): koreksi dan batal belanja ikut mengubah alokasinya`

### Task 6: Laporan, tutup musim dan arsip tetap utuh

**Files:**
- Test: `backend/tests/Feature/FinanceSpendTest.php`
- Modify (hanya bila tes gagal): `backend/app/Domain/Finance/SeasonReportSources.php`, `backend/app/Domain/Cultivation/FarmSeasonArchive.php`

- [ ] **Step 1: Tulis tes**:
  - `test_season_report_preview_reads_spend_sources`: catat belanja satu GH dan batch, isi lembar, `POST season-reports/preview` untuk musim anggota → 200; sumber memuat `cost_allocation` dan `expense` belanja; `totals` FC/VC sama dengan sebelum belanja dicatat.
  - `test_farm_season_close_and_archive_ignore_spend_amounts`: catat belanja, tutup musim kebun → arsip dibuat; angka arsip (FC/VC/TC/penjualan) sama dengan musim kebun identik tanpa belanja.
  - `test_member_with_spend_cannot_be_removed`: `POST farm-seasons/{id}/members/{gh}/remove` untuk GH yang punya belanja → ditolak dengan `reasons` memuat `cost_allocations` (perilaku yang ada, dipastikan).
- [ ] **Step 2: Jalankan.** Bila preview gagal karena `record_snapshot_missing`, berarti audit pendamping Task 2–5 kurang; perbaiki di `SpendService`, bukan di laporan.
- [ ] **Step 3: Commit** `test(keuangan): belanja tidak mengubah laporan, tutup musim dan arsip`

### Task 7: Pembanding "tercatat" di lembar biaya

**Files:**
- Modify: `backend/app/Domain/Finance/SeasonCostSheetService.php`, `backend/app/Http/Controllers/V2/SeasonCostSheetController.php` (`index` dengan `farm_season_id`, `show`)
- Test: `backend/tests/Feature/FinanceStandardCostTest.php` (tambah tes)

**Interfaces:**
- Produces: `SeasonCostSheetService::recorded(object $sheet): array{lines: array<string,string>, other: ?string}`; ditambahkan controller sebagai kunci `recorded` di samping `publicSheet` (tidak di dalam `publicSheet`, agar audit lembar dan hash laporan tidak berubah). Lembar tanpa `farm_season_id` → `['lines' => [], 'other' => null]`.
- Rumus: jumlah alokasi `origin='auto'` aktif dari pembayaran aktif dengan `expenses.farm_season_id = sheet.farm_season_id` dan GH yang dihitung (musim kebun berjalan: GH aktif; selesai: semua anggota), dikelompokkan `cost_line_id` (null → `other`), dibagi jumlah GH yang dihitung, HALF_UP 2 desimal. Baris tanpa belanja tidak muncul di `lines`.

- [ ] **Step 1: Tulis tes yang gagal** `test_sheet_shows_recorded_average_per_greenhouse`: 2 GH, belanja Benih 300000 di GH1 dan batch Tenaga kerja 100000 → `recorded.lines[benih] == "150000.00"`, `recorded.lines[tenaga] == "50000.00"`, belanja Lainnya 1000 → `recorded.other == "500.00"`; `totals` dan `lines` lembar identik dengan sebelum belanja. Lalu nonaktifkan GH2 (musim berjalan) → pembagi 1 dan belanja GH2 tidak dihitung.
- [ ] **Step 2: Jalankan, pastikan gagal.** - [ ] **Step 3: Implementasikan.** - [ ] **Step 4: Jalankan `FinanceStandardCostTest` + `FinanceSpendTest`** — PASS.
- [ ] **Step 5: Commit** `feat(keuangan): lembar biaya menampilkan belanja tercatat rata-rata per GH`

### Task 8: Kontrak dan dokumen API

**Files:**
- Modify: `contracts/v2/expense-operation.schema.json`, `contracts/v2/openapi.json`, `contracts/v2/EXPENSES.md`, `contracts/v2/STANDARD_COSTS.md`
- Create: `contracts/v2/fixtures/expense-spend-operation.json`, `contracts/v2/fixtures/expense-spend-batch-operation.json`

- [ ] **Step 1:** Schema operasi: `oneOf` bentuk lama (`category_id` + `payment_kind`) dan bentuk baru (`cost_line_id` xor `cost_line_name`+`cost_class`, `entry_batch_id`, `split`); cancel boleh `whole_batch`. OpenAPI: skema respons pembayaran memuat kolom Task 1 (nullable), alokasi memuat `origin`, lembar biaya memuat `recorded` opsional.
- [ ] **Step 2:** `EXPENSES.md`: ganti kalimat "tidak ada persentase … default atau pemilihan FC/VC otomatis" dengan aturan belanja baru (alokasi otomatis penuh, FC/VC dari baris, Semua GH dibagi rata, sisa sen ke GH terakhir menurut nama); alokasi manual lama tetap sah. `STANDARD_COSTS.md`: kunci `recorded`.
- [ ] **Step 3: Jalankan checker**

Run: `./.tools/finance-contracts-venv/Scripts/python.exe scripts/check-finance-contracts.py` lalu `python scripts/check-finance-context.py` (dari akar folder kerja)
Expected: keduanya lulus; tes parity OpenAPI backend (`--filter Contract`) PASS.

- [ ] **Step 4: Commit** `docs(kontrak): payload belanja dari lembar biaya`

### Task 9: Android — model Belanja (murni, JVM)

**Files:**
- Create: `android/app/src/main/java/com/inofarm/jogja/feature/expenses/SpendDraft.kt`, `SpendOptions.kt`
- Test: `android/app/src/test/java/com/inofarm/jogja/SpendDraftTest.kt`, `SpendOptionsTest.kt`

**Interfaces:**
- Produces:
  - `data class SpendDraft(id, greenhouseId, allGreenhouses:Boolean=false, splitIds:Map<String,String> = emptyMap() /* gh → expense id, termasuk id utama */, entryBatchId:String="", costLineId:String="", otherName:String="", otherClass:String="VC", other:Boolean=false, amount, notes, date, time, reason, baseVersion:Long?)`; `validation(): Map<String,String>` (kunci `greenhouse`, `line`, `other_name`, `amount`, `paid_at`, `notes`); `payload(): JSONObject` (bentuk baru Task 3/4; `split` hanya bila `allGreenhouses` dan `baseVersion == null`); `localJson()` dengan `_local_form.form = "spend"`; `companion fun from(id, gh, body, base): SpendDraft` membaca baris server (`cost_line_id`, `cost_line_name`, `cost_class`, `entry_batch_id`) maupun local form.
  - `object SpendOptions`: `eligibleGreenhouses(farmSeasons, greenhouses): List<EligibleGh(id,name,farmSeasonId)>`; `runningSeasons(...)`; `canPickAll(eligible, farmSeasonId): Boolean` (≥2 GH di musim itu); `lines(sheet: CostSheet): List<CostLine>` (tanpa "Biaya penyusutan", urut `sort_order`); `shares(total: BigDecimal, orderedIds: List<String>): Map<String, BigDecimal>` (aturan sama dengan `SpendSplit`).
  - Urutan GH: `compareBy({it.name},{it.id})`.
- Pesan validasi tepat: greenhouse "Pilih greenhouse."; line "Pilih untuk apa belanja ini."; other_name "Isi nama belanja, maksimal 150 karakter."; amount "Isi nominal rupiah lebih dari nol, maksimal 2 angka di belakang koma."; paid_at "Tanggal belanja tidak boleh sesudah hari ini."

- [ ] **Step 1: Tulis tes JVM yang gagal**: `shares_give_leftover_to_last` (100000 / 3 → 33333.33, 33333.33, 33333.34), `depreciation_line_is_not_offered`, `other_defaults_to_variable_and_requires_name`, `payload_for_line_has_no_category`, `batch_payload_contains_main_entity_in_split`, `correction_payload_has_no_split_or_batch`, `zero_amount_is_rejected`, `from_server_row_round_trips`.
- [ ] **Step 2: Jalankan, pastikan gagal**

Run (PowerShell, akar folder kerja): `./scripts/build-android.ps1 -Tasks ':app:testDebugUnitTest','--tests','*Spend*' -JavaHome 'C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot'`
Expected: FAIL kompilasi (kelas belum ada).

- [ ] **Step 3: Implementasikan kedua berkas.** - [ ] **Step 4: Jalankan lagi** — PASS.
- [ ] **Step 5: Commit** `feat(android): model belanja dari lembar biaya`

### Task 10: Android — form Belanja dan Catat → Uang keluar

**Files:**
- Create: `feature/expenses/SpendRepository.kt`, `SpendEntryViewModel.kt`, `SpendEntryScreen.kt`
- Modify: `feature/FinanceRoot.kt:868-905` (`startRecord` EXPENSE dan picker `moneyPick`), tempat `financialVm.open` dipanggil untuk record `expense` (arahkan record dengan `cost_line_name` atau `_local_form.form == "spend"` ke `spendVm.open`)

**Interfaces:**
- Consumes: Task 9; `FinanceHomeRepository.sheets(session, ticket, farmSeasonId)`; `ManagerDelivery.deliver`; `LocalFinanceStore.saveDraft/saveAndQueue/restoreDraft` (sama seperti `FinancialEntryRepository`, kind `expense`); `RecordSeasonPick`.
- Perilaku layar (spec "Yang dilihat pengelola"): judul "Catat belanja"; satu kalimat di bawah judul "Tercatat sebagai bukti dan pembanding. Tidak mengubah biaya musim."; chip musim hanya bila ada dua musim kebun berjalan; chip GH + "Semua GH" bila `canPickAll`; "Musim" ditampilkan teks (otomatis); chip "Untuk apa" dari lembar + "Lainnya" (membuka Nama + Biaya tetap/Biaya variabel); Nominal; Tanggal + Jam; Catatan opsional; Batal / Simpan → Ringkasan (Ubah / Simpan). Ringkasan menyebut "Masuk ke <nama musim>" dan, untuk Semua GH, pembagian per GH dari `SpendOptions.shares`. Tanpa GH yang memenuhi syarat: `FarmEmptyState` "Mulai musim dulu" dengan tombol yang membuka halaman musim. Lembar gagal dimuat: bar galat yang sudah dipakai form lain dengan "Coba lagi". Koreksi: GH dan Semua GH terkunci.
- Simpan batch: `splitIds` dibuat sekali saat Semua GH dipilih (UUID per GH, id utama = `draft.id`), dipertahankan di local JSON agar kirim ulang memakai id yang sama.

- [ ] **Step 1:** Baca `.claude/skills/antislop/SKILL.md` dan skill `impeccable`; ikuti komponen `FarmFormFrame`/`FarmFormSection`/`FarmChoiceChips` yang dipakai `SaleEntryScreen.kt`.
- [ ] **Step 2:** Implementasikan repository dan ViewModel meniru `FinancialEntryRepository`/`FinancialEntryViewModel` (autosave, `EntryOrigin`, `ManagerDelivery`, buka ulang form saat ditolak).
- [ ] **Step 3:** Implementasikan layar dan ganti `RecordChoice.EXPENSE` agar membuka `spendVm.new(...)` (GH dari konteks bila memenuhi syarat; picker GH lama untuk biaya tidak dipakai lagi).
- [ ] **Step 4: Build + JVM + lint**

Run: `./scripts/build-android.ps1 -JavaHome 'C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot'`
Expected: BUILD SUCCESSFUL, lint 0 error.

- [ ] **Step 5: Commit** `feat(android): Catat → Uang keluar membuka form belanja`

### Task 11: Android — Alat keuangan, detail dan Batalkan semua GH

**Files:**
- Modify: `feature/expenses/FinancialEntryScreen.kt:154-170` (Alat keuangan), `:283-312` (fakta/detail), `:343-347` (jenis pembayaran); `feature/expenses/FinancialDraft.kt` (`from` tahan `category_id` null); `feature/history/HistoryRepository.kt:84-90`, `HistoryViewModel.kt:163`, `HistoryScreen.kt:477`

**Interfaces:**
- `HistoryRepository.cancel(session, ticket, reviewed, reason, wholeBatch: Boolean = false)` menambah `whole_batch: true` ke payload.
- `HistoryViewModel.cancel(reviewed, reason, wholeBatch: Boolean = false)`.

- [ ] **Step 1:** Alat keuangan: hapus "Alokasikan biaya ke musim"; tambah "Catat pembayaran aset" yang membuka form lama dengan `paymentKind = "asset_acquisition"` terkunci (radio jenis pembayaran tidak tampil di form baru dari sini). Baris "Kategori biaya" di Kelola dan "Tambah kategori biaya" tidak diubah.
- [ ] **Step 2:** Detail pembayaran bentuk baru: fakta "Untuk apa" (`cost_line_name`), "Jenis" (Biaya tetap/Biaya variabel), "Musim"; kartu saldo alokasi (`ExpenseBalanceCard`) dan "Kategori saat diterima" tidak tampil untuk bentuk baru. Record bentuk baru membuka `SpendEntryScreen` saat Ubah. "Tambah foto nota" memakai lampiran `expense` yang sudah ada dan hanya tampil bila `attachments/policy` menyatakan `configured` (di laptop belum, jadi di emulator cukup dipastikan tidak tampil).
- [ ] **Step 3:** Dialog batal untuk pembayaran yang punya `entry_batch_id` dan saudara aktif di cache: dua pilihan "Batalkan semua GH" dan "Hanya GH ini", alasan opsional seperti sekarang.
- [ ] **Step 4:** Tambah tes JVM `FinancialDraftTest.from_spend_row_without_category_does_not_crash`; jalankan build penuh seperti Task 10 Step 4. Expected: PASS, lint 0 error.
- [ ] **Step 5: Commit** `feat(android): alat keuangan dirapikan, batal semua GH`

### Task 12: Android — teks "tercatat" di Biaya standar

**Files:**
- Modify: `feature/financehome/StandardCostModel.kt` (`CostSheet.recorded: Map<String, BigDecimal>`, `recordedOther: BigDecimal?`, dibaca di `from`; disalin dari lembar sebelumnya saat `save` mengembalikan lembar tanpa `recorded`), `feature/financehome/StandardCostScreen.kt:224-243` (`CostRow`)
- Test: `android/app/src/test/java/com/inofarm/jogja/StandardCostModelTest.kt` (buat bila belum ada)

- [ ] **Step 1: Tes JVM gagal** `recorded_is_read_and_kept_after_save`.
- [ ] **Step 2:** `CostRow` menampilkan teks kecil "tercatat rata-rata per GH Rp…" (format `FarmFormat`/pemisah ribuan yang dipakai layar itu) di bawah nama baris bila ada; baris "Belanja lain" ringkas di kartu VC bila `recordedOther != null`. Angka standar, total FC/VC/TC dan bagian layar lain tidak berubah.
- [ ] **Step 3:** Build penuh seperti Task 10 Step 4 — PASS. - [ ] **Step 4: Commit** `feat(android): lembar biaya menampilkan belanja tercatat`

### Task 13: Verifikasi menyeluruh dan emulator

- [ ] **Step 1: Backend penuh** — `./scripts/test-backend.ps1` dari akar folder kerja. Expected: guard lulus, semua tes lulus (catat jumlah tes/assertion).
- [ ] **Step 2: Android penuh** — `./scripts/build-android.ps1 -JavaHome ...`. Expected: debug APK, semua JVM lulus, lint 0 error.
- [ ] **Step 3: Kontrak** — dua checker Task 8 lulus.
- [ ] **Step 4: Emulator terhadap Laravel nyata + `inofarm_test`**: hentikan Laravel lama, `php artisan serve` dari `backend/` folder kerja dengan koneksi `inofarm_test` (env override, bukan mengubah `.env`); emulator `Inofarm_Botanical_API30` mode terang; `adb install -r`. Skenario: belanja satu GH dari baris lembar; Lainnya (Biaya tetap); Semua GH dengan nominal tak habis dibagi; tanggal besok ditolak; GH tanpa musim berjalan; koreksi nominal; Batalkan semua GH; Biaya standar menampilkan "tercatat"; Keuangan musim kebun angkanya sama dengan sebelum belanja. Bandingkan tiap angka layar dengan SQL (`expenses`, `cost_allocations`).
- [ ] **Step 5:** Tulis bukti `docs/context/SPEND_FASE_1_EVIDENCE_20261208.md` (hasil baru vs lama, apa yang fixture/apa yang nyata, batas: belum ponsel fisik/TalkBack, migration 27 belum di `inofarm_finance_local`). Perbarui `docs/migration/finance-20261029/DECISIONS.md` (Q02 digantikan untuk belanja baru 8 Desember 2026; alokasi manual lama tetap sah) dan paragraf baru di `CLAUDE.md`.
- [ ] **Step 6: Commit** `docs: bukti Fase 1 belanja/biaya`, lalu tanya pengguna soal push/PR dan migration 27 ke `inofarm_finance_local` (backup dulu).
