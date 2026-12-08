# Serah terima: alur keuangan satu form (8 Desember 2026)

Untuk sesi Claude baru (boleh dari akun lain) yang mengerjakan perbaikan alur keuangan di laptop ini.

## Posisi

- Folder kerja: `D:/Semester 7/Capstone 2/inofarm-keuangan` (git worktree), branch `alur-keuangan-satu-form` dari `main` `fe12536` (PR #104). Belum di-push.
- Folder utama `D:/Semester 7/Capstone 2/inofarm-jogja---hydroponic-iot-&-nutrition-manager` ada di branch `riwayat-lembar-isian` dengan **pekerjaan pengguna yang belum di-commit**. Jangan ubah, stage, stash atau pindah branch di folder itu.
- Spec: [2026-12-08-alur-keuangan-satu-form-design.md](../superpowers/specs/2026-12-08-alur-keuangan-satu-form-design.md). Alur disetujui pengguna; Fase 1 (Belanja/biaya) siap direncanakan. Belum ada kode yang diubah.

## Keputusan pengguna 8 Desember 2026

1. Angka resmi keuangan = lembar biaya standar FC/VC/TC per musim kebun, berlaku utuh untuk setiap GH, ditambah penjualan. Tidak berubah.
2. R/C, B/C, BEP dan laba tetap tidak tampil.
3. Ditolak karena terlalu rumit: daftar aset ala Excel Inofarm yang mengisi baris "Biaya penyusutan" otomatis, dan NPV/IRR/PP RILL per GH-musim. Jangan diusulkan lagi.
4. KF-07 sampai KF-11 tetap dibuat dengan alur "satu kejadian, satu form": Catat → Uang keluar → Belanja/biaya (Fase 1) atau Beli aset (Fase 2); Laporan musim (Fase 3); Kelayakan investasi kebun per tahun (Fase 4); rapikan tab Keuangan (Fase 5). Catatan nyata tidak pernah mengubah TC.
5. Q02 (alokasi eksplisit, 30 Oktober) digantikan untuk belanja baru atas persetujuan pengguna sendiri, tanpa konfirmasi Inofarm.

Masih terbuka: KF-10 di PRD menyebut "TC/TR/L/rasio/BEP"; diputuskan pengguna + dosen sebelum Fase 3.

## Langkah berikutnya

1. Baca `CLAUDE.md`, `AGENTS.md`, `backend/AGENTS.md`, lalu spec di atas.
2. Siapkan folder kerja (sekali):
   - Salin `backend/.env` dan `android/local.properties` dari folder utama ke folder ini (keduanya di-ignore git; jangan di-stage).
   - `backend/vendor`: `composer install` di `backend/`, atau salin folder `vendor` dari folder utama bila tidak ada internet.
   - Pastikan `.env` di sini tetap menunjuk MySQL `127.0.0.1:3307`; tes memakai `inofarm_test` saja.
3. Jalankan skill `superpowers:writing-plans` untuk Fase 1 dari spec, minta persetujuan pengguna atas rencana, lalu kerjakan.
4. Sesudah Fase 1: perbarui `docs/migration/finance-20261029/DECISIONS.md` (Q02) dan `contracts/v2/EXPENSES.md`, tulis bukti di `docs/context/`, perbarui `CLAUDE.md`.

## Aturan yang tidak boleh dilanggar

- Tes hanya ke MySQL `inofarm_test`. Jangan reset/migrate:fresh/seed/restore database pengguna. Migration 27 ke `inofarm_finance_local` hanya setelah backup dan izin pengguna.
- Jangan menjalankan PHPUnit bersamaan dengan runner lain yang menulis `inofarm_test` (folder utama memakai database yang sama).
- Backend untuk emulator: `scripts/start-backend-for-studio.ps1` ada di folder utama (belum di-commit) dan menjalankan Laravel dari folder utama. Untuk menguji kode branch ini, jalankan `php artisan serve` dari `backend/` folder ini setelah Laravel lama dihentikan.
- UI: skill `impeccable` + `antislop` (baca `.claude/skills/antislop/SKILL.md`), bukan `ponytail`; backend boleh `ponytail`. Bagian layar yang tidak disebut berubah tidak boleh berubah.
- Emulator hanya `Inofarm_Botanical_API30`, mode terang.
- Tanya pengguna sebelum menerima usulan mereka yang mengubah keputusan; jangan menerima begitu saja.
- Commit hanya file tugas setelah pemeriksaan lulus; jangan stage secrets/env/dump/log/build/outputs. Remote `github`; fetch sebelum push; tanpa force-push; jangan merge ke main otomatis.
- Pengguna menulis bahasa Indonesia santai; jawab dalam bahasa Indonesia yang jelas dan ringkas, hindari jargon dan alur berlapis.

## Rujukan

- Analisis Excel Inofarm (belum di-commit, di folder utama): `docs/context/FINANCE_EXCEL_COMPARISON_20261118.md`.
- Excel: `D:/Semester 7/Capstone 2/Proposal/data untuk ekonomi manajer share (1).xlsx` (sheet "Biaya, pendapatan, kelayakan" dan "NPV, IRR, PP RILL"). Inofarm yang memahami isinya; jangan jadikan spesifikasi.
- Kode Fase 1: `backend/app/Domain/Finance/ExpenseService.php`, `CostAllocationService.php`, `SeasonCostSheetService.php`, `StandardCostCatalog.php`; Android `feature/expenses/`, `feature/financehome/StandardCostScreen.kt`, `feature/ManagerSheets.kt`, `feature/admin/Kelola.kt`.
- Data uji "Audit 18 Nov" di `inofarm_finance_local` tidak dihapus; pembatalan pembayaran uji Rp10.000 menunggu izin pengguna.
