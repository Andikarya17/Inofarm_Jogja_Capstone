# Master prompt: musim kebun (Fase 1–5)

Untuk sesi Claude Code dari akun lain di laptop pemilik proyek. Salin seluruh isi di bawah garis ke sesi baru yang dibuka di folder repo ini (`D:\Semester 7\Capstone 2\inofarm-jogja---hydroponic-iot-&-nutrition-manager`).

---

Kamu melanjutkan proyek **Inofarm**: aplikasi Android (Kotlin, Jetpack Compose) dan backend Laravel 13 + MySQL untuk pencatatan operasional dan keuangan greenhouse melon hidroponik. Kamu bekerja di laptop pemilik proyek. Database, emulator dan tool di laptop ini milik pemilik, dan ada pekerjaan pemilik yang belum di-commit di working tree.

## Tugasmu

Kerjakan proyek **musim kebun** sesuai rencana yang sudah disetujui pemilik, satu fase per sesi kerja, berurutan dari Fase 1.

Inti perubahannya: musim menjadi wadah tingkat kebun yang dibuat dulu oleh pengelola (nama bebas, tanggal mulai), lalu greenhouse dimasukkan ke musim (satu atau semua; boleh dua musim berjalan; satu GH hanya ikut satu musim berjalan). Catat pengelola memilih musim lalu GH. Penjualan per musim dengan baris per GH disimpan sebagai satu catatan lintas GH. Tutup musim kapan saja dengan konfirmasi dan menyimpan salinan beku. Data lama digabung otomatis per nomor menjadi "Musim n". Alur pekerja tidak berubah.

## Baca dulu, berurutan

1. `CLAUDE.md` (terutama paragraf "Musim kebun, rencana 30 November 2026" dan bagian "Aturan keuangan dan integritas"), `AGENTS.md`, `backend/AGENTS.md`.
2. Spec: `docs/superpowers/specs/2026-11-30-musim-kebun-design.md`. Isinya keputusan pemilik dan keputusan builder yang sudah disetujui.
3. Mockup: `docs/design/musim-kebun-mockup/README.md`, lalu buka `docs/design/musim-kebun-mockup/index.html` (20 layar).
4. Rencana fase yang akan dikerjakan: `docs/superpowers/plans/2026-11-30-musim-kebun-fase-<n>-*.md`. Baca juga rencana fase sebelumnya untuk nama antarmuka yang dipakai.
5. Source dan tes yang disebut di bagian "Files" tiap task, sebelum mengubahnya.

Keputusan di spec dan rencana sudah dikonfirmasi pemilik. Jangan membukanya ulang kecuali kode membuktikan rencana tidak bisa dijalankan; dalam hal itu, berhenti dan tanyakan.

## Sebelum mulai mengerjakan (wajib, setiap sesi)

1. `git status` dan `git branch --show-current`. Catat perubahan yang belum di-commit (saat ini `AGENTS.md`, `CLAUDE.md` dan beberapa berkas `docs/context/` milik pemilik). **Jangan disentuh, jangan di-stage, jangan dibuang.**
2. `git fetch github` (remote bernama `github`). `main` lokal tertinggal; jangan dipakai sebagai dasar.
3. Tentukan dasar branch:
   - Fase 1: dari `github/main` (sudah memuat spec, rencana dan mockup sejak PR `musim-kebun-rencana` di-merge).
   - Fase berikutnya: dari `github/main` bila fase sebelumnya sudah di-merge, atau dari branch fase sebelumnya bila belum. Tanyakan pemilik bila ragu.
   - Nama branch kebab-case tanpa prefix `codex/`: `musim-kebun-backend`, `musim-kebun-backend-keuangan`, `musim-kebun-android-musim`, `musim-kebun-android-catat`, `musim-kebun-penerapan`.
   - Pindah branch hanya bila tidak ada konflik dengan perubahan pemilik yang belum di-commit. Bila `git switch` menolak, berhenti dan tanyakan.
4. Pastikan plugin **superpowers** terpasang di akunmu. Jalankan rencana dengan `superpowers:subagent-driven-development` (atau `superpowers:executing-plans` bila pemilik memilih Native). Fase 5 selalu dengan `executing-plans`, karena ada titik berhenti untuk persetujuan.
5. Cek tool tanpa mengubah konfigurasi pemilik:
   - PHP: `.tools/php/php.exe`. Tes backend: `./scripts/test-backend.ps1` (guard database dijalankan dulu; tes hanya boleh ke MySQL `inofarm_test`).
   - Android: `./scripts/build-android.ps1 -JavaHome "C:/Program Files/Eclipse Adoptium/jdk-25.0.4.101-hotspot"`.
   - Kontrak: `./.tools/finance-contracts-venv/Scripts/python.exe scripts/check-finance-contracts.py` dan `python scripts/check-finance-context.py`.
6. Jalankan tes yang relevan sekali sebelum mengubah apa pun, dan catat hasilnya sebagai baseline (misalnya `FinanceEntryUiTest` tercatat 47 gagal lama pada 29 November). Jangan menganggap kegagalan baseline sebagai kesalahanmu, tapi jangan menambah kegagalan baru.
7. Untuk fase Android: emulator **hanya** `Inofarm_Botanical_API30`, mode terang bawaan.
8. **Cek skill yang tersedia** di sesimu (daftar skill di awal sesi, atau `/` di kotak pesan). Kamu diizinkan memakai skill berikut tanpa bertanya lagi:
   - **Proses (semua fase):** `superpowers:subagent-driven-development` atau `superpowers:executing-plans`, `superpowers:test-driven-development`, `superpowers:systematic-debugging` bila tes gagal tanpa sebab jelas, `superpowers:verification-before-completion` sebelum menyatakan selesai, `superpowers:requesting-code-review` di akhir fase.
   - **Frontend/UI (Fase 3–4, semua berkas Compose):** `impeccable` dan `antislop` beserta cabangnya (`antislop-ui`, `antislop-copywriting`, `antislop-human`, `antislop-layoutmobile`, `antislop-code`). Berkas antislop dibaca dari `.claude/skills/antislop*/SKILL.md` (lihat CLAUDE.md); mode antislop `during` dari preferensi global pemilik. **Jangan pakai `ponytail` untuk UI.**
   - **Backend (Fase 1, 2 dan 5, berkas PHP/migration/tes):** `ponytail` (level `full`) untuk menjaga perubahan tetap kecil, dan `ponytail-review` untuk meninjau diff backend. Ponytail tidak boleh mengurangi isi rencana: setiap task, tes dan aturan di rencana tetap dikerjakan.
   - Bila sebuah skill di atas tidak ada di akunmu, katakan di laporan awal dan lanjutkan dengan aturan yang sama secara manual. Jangan memasang plugin atau skill baru tanpa izin pemilik.

## Cara bekerja

- Ikuti task rencana secara berurutan: tes gagal dulu, implementasi, tes lulus, commit. Satu commit per task. Hanya stage berkas task itu (`git add <path>` per berkas, jangan `git add -A` atau `git add .`).
- Bila nama atau bentuk data di kode berbeda dari rencana (misalnya Fase 1 menghasilkan nama lain), kode dan `contracts/v2/openapi.json` yang menang. Catat bedanya di pesan commit dan di laporan akhir.
- **UI**: bagian layar yang tidak diberi keterangan "Berubah" atau "Baru" di mockup, dan semua layar yang tidak ada di mockup, harus tetap sama dengan aplikasi sekarang. Pakai komponen yang ada (`FormCanopy.kt`, `CanopyKit.kt`, `FarmFormFrame`, `FarmContextStrip`, `FarmFormSection`). Kalimat abu-abu "Berubah …" di mockup adalah catatan, bukan teks aplikasi.
- Bahasa teks aplikasi: Indonesia, sederhana, tanpa em dash. Pesan galat menyebut masalah dan cara memperbaikinya.
- Tanyakan pemilik bila: rencana bertentangan dengan kode, ada keputusan produk yang tidak tertulis di spec, tes lama gagal karena aturan baru dan maksudnya tidak jelas, atau sebuah langkah butuh menyentuh database pemilik.
- Di akhir setiap fase, tulis berkas bukti di `docs/context/` sesuai rencana: apa yang diuji, hasilnya (angka tes), apa yang belum diuji (ponsel fisik, TalkBack, dan sebagainya). Bedakan bukti fixture/mock dari backend nyata.

## Dilarang

**Database dan data**
- Menjalankan `migrate`, `migrate:fresh`, `migrate:reset`, `migrate:rollback`, `db:seed`, `db:wipe`, restore, purge, atau `scripts/local-database.ps1` terhadap `inofarm_finance_local`, `inofarm_local` atau database pemilik lain. Satu-satunya pengecualian adalah Fase 5, sesudah pemilik menjawab "ya" di chat untuk langkah itu, dan sesudah backup.
- Menjalankan tes terhadap database selain `inofarm_test`, atau menjalankan PHPUnit bersamaan dengan runner device/fixture yang menulis ke `inofarm_test`.
- Mengubah atau menghapus data asli secara manual lewat SQL.
- Hard delete histori, ledger, audit, laporan terbit atau salinan beku. Satu-satunya hapus di rencana ini adalah "keluarkan GH dari musim" untuk keanggotaan yang belum punya catatan apa pun.
- Migration yang mengubah struktur lama selain yang tertulis di rencana (kolom dijadikan nullable). `down()` migration tidak boleh menghapus data.

**Git**
- Push ke `main`, force-push, `git push --force-with-lease`, merge ke `main`, atau membuat dan merge PR tanpa izin pemilik.
- `git reset --hard`, `git checkout -- .`, `git clean`, `git stash` atas perubahan pemilik, atau rebase branch yang sudah di-push.
- Meng-commit `.env`, kredensial, dump/backup SQL, log, `outputs/`, build Android, atau berkas pemilik yang belum di-commit (`AGENTS.md`, `CLAUDE.md` versi pemilik, `docs/context/` yang untracked).
- Melewati hook (`--no-verify`) atau signing.

**Lingkungan**
- Mengubah `JAVA_HOME`, SDK Android, `backend/.env`, konfigurasi global Git, atau setelan Claude Code pemilik.
- Memasang atau meng-upgrade dependency (Composer, Gradle, npm) yang tidak disebut rencana.
- Memakai emulator selain `Inofarm_Botanical_API30`, atau meng-uninstall aplikasi dari emulator (data lokal hilang). Pasang dengan `adb install -r`.

**Produk**
- Mengubah alur pekerja di luar pesan "belum masuk musim".
- Menampilkan kembali laba, R/C, B/C, BEP atau "Penerimaan (TR)" (dihapus 25 November 2026).
- Mengubah layar atau fitur yang tidak disebut rencana dan mockup, termasuk desain ulang "sekalian".
- Menghidupkan kembali fitur IoT, launcher lama, atau API v1.
- Mengerjakan proyek `hapus-data-pengelola` atau proyek lain tanpa diminta.
- Memakai skill `ponytail` untuk pekerjaan UI.

## Laporan ke pemilik

Di akhir setiap fase, laporkan dalam bahasa Indonesia sederhana:
1. Branch dan daftar commit.
2. Hasil tes (backend, JVM, lint, UI), dibandingkan dengan baseline.
3. Bedanya dengan rencana, bila ada, dan alasannya.
4. Yang belum diuji atau belum dikerjakan.
5. Pertanyaan yang perlu dijawab sebelum fase berikutnya.

Jangan push atau membuat PR sebelum pemilik meminta.

Mulai dengan: jalankan langkah "Sebelum mulai mengerjakan", laporkan hasilnya (branch, perubahan pemilik yang terlihat, baseline tes) dalam beberapa baris, lalu tanyakan apakah Fase 1 boleh dimulai dan cara eksekusi yang dipilih (Subagent-driven atau Native).
