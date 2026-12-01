# Bukti musim kebun Fase 1: fondasi backend (1 Desember 2026)

Branch `musim-kebun-backend` dari `github/main` `b181416`, 12 commit `f9cf73a..3155d89`. Belum di-push, belum ada PR. Rencana: [Fase 1](../superpowers/plans/2026-11-30-musim-kebun-fase-1-backend.md). Spec: [musim kebun](../superpowers/specs/2026-11-30-musim-kebun-design.md).

## Yang dikerjakan

- **Migration 25** (`2026_11_30_000025_farm_seasons.php`): tabel `farm_seasons` dan kolom `seasons.farm_season_id`. Backfill menggabungkan `seasons` per nomor menjadi "Musim n" (bentrok nama: "Musim n (lama)", lalu " (2)"), musim tanpa nomor memakai namanya sendiri. Pemeriksaan "satu GH dua musim terbuka" berjalan sebelum DDL, jadi migration berhenti tanpa meninggalkan tabel setengah jadi. DDL dijaga `hasTable`/`hasColumn` dan CHECK dicek di `information_schema`, sehingga migration bisa diulang sesudah data diperbaiki. Id musim hasil backfill didaftarkan di `entity_identities` (`inofarm:finance-identities` tetap lulus). `closed_at` musim tertutup hasil backfill = `updated_at` anggota terakhir. `down()` menolak.
- **Route pengelola** `farm-seasons`: daftar, detail, buat (dengan GH), ubah, tambah GH, keluarkan GH, tutup, buka. Semua lewat `MutationLedger` (envelope v2, retry aman), satu baris feed `seasons` per GH dengan audience `all`, dan satu baris audit per `seasons`/`greenhouses` yang tersentuh (aksi `farm_<aksi>`).
- **Aturan**: satu GH hanya satu musim terbuka (`greenhouse_in_open_season`), nama unik tanpa beda huruf besar/spasi (`farm_season_name_taken`), musim tertutup tidak bisa diubah (`farm_season_closed`), GH yang sudah anggota tidak bisa ditambah lagi (`already_member`), GH dengan catatan di salah satu dari enam tabel yang merujuk `seasons` tidak bisa dikeluarkan (`member_has_records`), musim harus punya minimal satu GH (`last_member`). Tutup musim kebun tidak menolak sisa buah dan mengakhiri periode berjalan GH anggotanya.
- **Jalur lama** untuk Android sekarang: `POST seasons` membuat musim kebun sendiri; `seasons/{id}/close|reopen` diteruskan bila musim kebunnya beranggota satu, ditolak `use_farm_season` bila lebih; `PATCH seasons` (form Kelola) ditolak `use_farm_season` hanya bila nama/tanggal mulai diubah pada musim beranggota banyak, dan pada musim beranggota satu hanya field yang berubah disalin ke musim kebun.
- **Kontrak**: OpenAPI 6 path / 8 operasi baru, schema `SeasonsPublic` menambah `farm_season_id` dan `farm_season_name`, schema envelope `contracts/v2/farm-season-operation.schema.json` dengan fixture, dan checker kontrak kini mem-parse setiap berkas schema yang dirujuk. Tes parity juga memvalidasi bentuk respons nyata.

## Hasil tes

| Pemeriksaan | Baseline (1 Des, sebelum perubahan) | Sesudah (`3155d89`) |
|---|---|---|
| Backend `./scripts/test-backend.ps1` (MySQL `inofarm_test`) | 266 tes, 5.858 assertion, lulus | guard 4/4; 311 tes, 6.741 assertion, lulus |
| `check-finance-contracts.py` | lulus | lulus |
| `check-finance-context.py` | errors [] | errors [] |
| Android build, JVM, lint | JVM 276/276, lint 0 error | tidak diubah (tidak ada berkas Android di branch ini) |

Tes lama yang disesuaikan karena aturan satu musim terbuka per GH: `FinanceExpenseTest`, `FinanceSaleTest`, `FinanceSaleLinesTest`, `FinanceStandardCostTest`; `FinanceIdentityTest` (registry `farm_season` dari backfill schema8); `OpenApiParityTest` (parameter `greenhouseId`, validasi bentuk respons).

## Beda dengan rencana

- **Keputusan pemilik (1 Desember)**: `POST seasons` lama tidak menolak nama musim kebun yang kembar, tetapi memberi akhiran " (2)", " (3)". Nama musim GH tetap seperti diketik.
- Kode galat tambahan: `last_member`, `already_member`. Respons `remove_member` memuat `removed_greenhouse_id`, respons `close` memuat `close_notes`.
- Aksi audit memakai `farm_<aksi>` (kolom `action` maksimal 20 karakter).
- Berkas schema envelope bernama `farm-season-operation.schema.json` (mengikuti pola `*-operation`), bukan `schemas/farm-season.schema.json`.
- Review akhir menemukan dan memperbaiki: anggota ganda pada musim backfill berstatus campuran, audit per baris (tanpa itu laporan musim akan gagal `record_snapshot_missing` untuk versi musim dari operasi musim kebun), dan nama musim backfill yang tertimpa oleh form Kelola lama.

## Belum diuji atau belum dikerjakan

- `inofarm_finance_local` **belum** dimigrasi (Fase 5, dengan backup dan izin pemilik). Tidak ada tes yang mengulang migration 25 sesudah kegagalan DDL di tengah jalan; Fase 5 sebaiknya memeriksa manual bahwa CHECK, FK dan index ada.
- Sebelum Fase 5, tinjau musim backfill yang anggotanya berstatus campuran (sebagian terbuka, sebagian tertutup).
- Jalur lama (`mirrorLegacyStatus`, `mirrorLegacyDetails`, `createForLegacySeason`) tidak menulis audit `farm_season`; belum ada yang membacanya.
- `publicRow` membaca beberapa query per musim (N+1); cukup untuk ukuran data sekarang.
- Android belum memakai route baru (Fase 3–4). Tidak diuji di emulator atau ponsel.
