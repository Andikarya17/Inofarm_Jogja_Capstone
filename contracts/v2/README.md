# Kontrak core v2 — FIN01

Baseline setelah remediasi10 November2026 mengikuti [bukti penyelesaian](../../docs/context/AUDIT_REMEDIATION_20261110.md). Database aplikasi lokal sudah migration19, parity route OpenAPI lengkap, filter latest mengikuti review dan cache konteks membaca seluruh halaman. Status audit lama di bawah harus dibaca sebagai checkpoint sebelum perbaikan. QA/keputusan produksi tetap mengikuti gate yang tercatat.

## Status kontrak 10 November 2026

Runtime source `9a1613e` sudah mencakup modul finance, review, panen dan pengelola sampai migration19. Label FIN01 dan uraian coexistence/belum tersedia pada checkpoint lama di bawah adalah histori. [Audit terbaru](../../docs/context/SYSTEM_AUDIT_20261110.md) menemukan127 operasi OpenAPI dapat diarahkan ke router, tetapi25 operasi runtime belum dicantumkan dan34 operasi memiliki respons sukses tanpa content/schema. [Peta route/controller](../../docs/context/API_ROUTE_MAP_20261110.md) dan kontrak naratif per modul melengkapi OpenAPI; jangan menganggap seluruh DTO sudah dapat digenerasi darinya.

Database aplikasi lokal masih migration 16 saat audit; source/kontrak tidak membuktikan schema pengguna sudah diterapkan. Audit ini mendokumentasikan gap, tidak mengubah JSON Schema/OpenAPI atau runtime. Produk aktif hanya v2; data/migration v1 dipertahankan, route v1 tidak.

[Verifikasi kegiatan pekerja](ACTIVITY_REVIEWS.md) menambahkan inbox pengelola, keputusan per revisi, feedback pekerja dan pengiriman melalui ledger v2.

[Verifikasi dan progres panen](HARVEST_VERIFICATION.md) menambahkan keputusan per versi panen asal pekerja, feed opt-in, dan progres scoped menurut kondisi buah dan keputusan. Pekerja membaca alasan pada panen sendiri. Source migration 20 diuji pada MySQL terisolasi.

Lanjutan2 November2026: [EC/PPM manual dan dashboard](MEASUREMENTS.md), schema15 additive. Permintaan pengguna menggantikan kebijakan coexistence v1 dan pemilihan legacy dalam catatan historis di bawah. Tidak ada perubahan envelope/hash antrean historis.

Checkpoint2 November2026 juga mencakup [aset](ASSETS.md), [evaluasi musim](SEASON_EVALUATION.md), [investasi](INVESTMENT.md), [ekspor](REPORT_EXPORT.md), [recovery](RECOVERY.md) serta [profil/background sync FIN16](BACKGROUND_SYNC.md). [Panduan install/run terbaru FIN17](../../docs/migration/finance-20261029/FIN17_INSTALL_RUN.md) dan [hasil/gate FIN16](../../docs/migration/finance-20261029/FIN16_ACCEPTANCE.md) mengatasi batas source historis pada uraian FIN01 berikut. OpenAPI dan schema/fixtures adalah kontrak executable, bukan persetujuan acceptance bisnis/produksi.

Baseline source `9da5b30`; branch awal `codex/finance-contracts`. Proposal SHA256 telah diperiksa cocok pada 29 Oktober 2026. Kontrak executable berkembang dari auth/context/activity/sync hingga panen, [pengeluaran/alokasi](EXPENSES.md), [lampiran privat](ATTACHMENTS.md) dan [penjualan lunas backend](SALES.md). Aset, evaluasi dan recovery masih ditambahkan per modul; rancangan API_V2 bukan bukti route yang belum diimplementasikan. FIN01 keseluruhan tetap parsial.

FIN15 menambahkan [recovery privat dan rekonsiliasi](RECOVERY.md): system-wide capability terpisah, backup manual tanpa default jadwal/retensi, restore apply hanya target testing terisolasi dengan guard. Android meninjau receipt lama; missing tetap ditahan. Bukan izin restore produksi.

## Wire dan angka

- Role wire `worker` (pekerja), `manager` (pengelola). Role legacy owner/leader tidak dikonversi otomatis. Setiap role v2, termasuk manager, memerlukan assignment greenhouse eksplisit. Tidak ada akses global implisit.
- UUID canonical huruf kecil; version positif 32-bit. Tanggal `YYYY-MM-DD`, kejadian RFC3339 dengan offset; penyimpanan UTC, kalender agronomis Asia/Jakarta.
- Entity UUID global lintas jenis v2, termasuk inline children/balances; collision409 generik, accepted replay tetap utuh. [Registry/backfill contract](IDENTITIES.md) membedakannya dari namespace operation/epoch dan legacy.
- Q10 disetujui pengguna pada chat pelaksanaan: IDR, nominal DECIMAL(20,2), kuantitas/harga DECIMAL(20,6), HALF_UP pada total transaksi. Input yang melebihi skala/range ditolak, tidak dibulatkan diam-diam. JSON angka desimal selalu string, Kotlin BigDecimal, PHP BCMath. Pembulatan line vs total: subtotal diperhitungkan presisi penuh, total transaksi dibulatkan sekali; detail formula modul akan dibekukan sebelum implementasinya. Tidak ada default nilai bisnis.
- Error `{code,message,field_errors,request_id,reasons,current_version?}`. 401 `authentication_required`; 403 `access_denied`; 404 `not_found`; 409 `version_conflict`, `operation_conflict`, `epoch_mismatch`, `season_closed`; 422 `validation_failed`; 429 `rate_limited`. Semua alasan dan field errors dipertahankan. Error internal tidak mengekspos SQL/trace.
- Request JSON max16KiB tetap berlaku. Satu operasi per request; pagination default50, maximum100. Upload multipart terpisah membatasi metadata16KiB dan binary sesuai policy yang belum ditetapkan untuk produksi; lihat kontrak lampiran.

## State dan operasi

Aktivitas `completed|skipped`, completeness lokal `draft|ready`, pembatalan `active|cancelled`; sync lokal terpisah `LOCAL|QUEUED|ACCEPTED|CONFLICT|REJECTED|AUTH_REQUIRED|SCOPE_REVOKED|EPOCH_REVIEW`. Pembandingan dan upload berdiri sendiri. Accepted hanya berarti server menerima catatan.

Envelope pada `activity-operation.schema.json`. Object tetap UUID sepanjang hidup; operation UUID baru setiap create/update/cancel. Retry memakai payload persis sama, termasuk epoch. Actor selalu dari sesi, bukan payload. Action create base_version null; update/cancel versi positif. Cancel memakai payload hanya `{reason}` dan memerlukan pengelola. [FIN07 riwayat/resolusi](HISTORY.md) membekukan filter, audit, arsip lokal, dan penggantian operasi setelah tinjauan eksplisit.

Hash SHA256 atas canonical UTF-8: object keys ASCII diurutkan, array berurutan, tidak ada whitespace, string Unicode/slash tidak di-escape kecuali kontrol/quote/backslash, angka JSON hanya integer. Decimal string tidak dinormalisasi ("6.0" berbeda dari "6.00"); outbox menyimpan envelope immutable. Null berbeda dari absent/0. Fixture hash dibuat dengan Python stdlib independen, dibaca oleh PHP dan Kotlin. Payload tidak boleh mengandung key actor/role/totals atau field tidak dikenal.

Kotlin memakai JSON escaping canonical sendiri agar org.json JVM/Android tidak menghasilkan hash berbeda. Pasangan Unicode tidak lengkap ditolak; teks literal backslash-u dipertahankan. Fixture Unicode, kontrol, emoji dan fixture keuangan diperiksa Python/PHP/JVM/native API37. Hash antrean yang tidak cocok ditahan REJECTED `canonical_hash_mismatch`; envelope/UUID/hash tidak ditulis ulang atau diganti otomatis. [Evidence30 Oktober](../../docs/migration/finance-20261029/evidence/20261030-CANONICAL_UNICODE.md).

Commit server mutation+audit+receipt+change-feed satu transaksi. Unique actor+operation; replay memeriksa akses terkini sebelum receipt. Same ID/hash mengembalikan receipt awal; hash berbeda 409. Update menggunakan optimistic version, bukan last-write-wins. Restore mengganti epoch; antrean lama ditahan untuk rekonsiliasi. Receipt/draft tidak dipurge otomatis sampai Q06 disepakati.

## Hak akses dan batas keputusan

Pekerja membaca konteks/riwayat GH penugasan, mencatat dan mengoreksi milik sendiri saat musim terbuka. Pengelola dalam penugasan mengatur master, koreksi, cancel/reopen, finance dan laporan. File/export/pull wajib mengikuti scope objek. Legacy v1 dipertahankan; token v2 memiliki ability `finance-v2`, tidak memberi ability owner/device.

Q04/Q05 belum disahkan: tidak auto-complete jadwal, tidak menetapkan stadia dari umur, creator dari sesi, petugas lain belum bisa dipilih. Sebelum semai ditahan untuk review; tidak mengarang HSS. Missing target menghasilkan alasan belum dapat dibandingkan. Business gate lain tetap ada pada DECISIONS baseline dan tidak dianggap selesai oleh kontrak ini.

## Verifikasi

`scripts/check-finance-contracts.py` memvalidasi JSON Schema dan fixture activity/harvest/expense/allocation serta seluruh local refs OpenAPI. `FinanceWireContractTest` pada PHPUnit dan Android memeriksa hash lintas bahasa dan penolakan format angka; fixture keuangan/Unicode juga dibaca JVM dan native API37. [Panen FIN08](HARVEST.md) memakai integer JSON untuk jumlah buah dan decimal string untuk bobot kg. Schema mendeskripsikan struktur; invariants lintas parent/role/saldo tetap diuji di service+MySQL, bukan dibuktikan oleh schema saja.

Rujukan teknik diperiksa 29 Oktober 2026: [OpenAPI 3.1.1](https://spec.openapis.org/oas/v3.1.1.html), [Laravel Sanctum 13](https://laravel.com/framework/docs/13.x/sanctum). Tidak menambah dependency runtime.

## Musim kebun (Fase 1)

Route pengelola: GET `farm-seasons`, GET `farm-seasons/{id}`, POST `farm-seasons`, PATCH `farm-seasons/{id}`, POST `farm-seasons/{id}/members`, POST `farm-seasons/{id}/members/{greenhouseId}/remove`, POST `farm-seasons/{id}/close`, POST `farm-seasons/{id}/reopen`. Envelope `entity_type: farm_season` ([schema](farm-season-operation.schema.json)); respons memakai `FarmSeason` di OpenAPI. Kode galat 422: `greenhouse_in_open_season`, `farm_season_name_taken`, `farm_season_closed`, `member_has_records`, `last_member`, `already_member` (greenhouse sudah anggota musim ini, juga bila keanggotaannya tertutup); `use_farm_season` pada `seasons/{id}/close` dan `reopen`, serta pada PATCH `seasons/{id}` yang mengubah nama atau tanggal mulai, bila musim ikut musim kebun multi-greenhouse. PATCH `seasons/{id}` pada musim kebun satu greenhouse ikut mengganti nama (diberi akhiran nomor bila nama sudah dipakai) dan tanggal mulai musim kebunnya. Setiap baris `seasons` dan `greenhouses` yang diubah operasi musim kebun mendapat baris audit sendiri (aksi `farm_<aksi>`, mis. `farm_close`) dengan `operation_id` yang sama. `seasons` menambah `farm_season_id` dan `farm_season_name` (nullable).

Laporan dan salinan beku musim kebun (Fase 2, pengelola): GET `farm-seasons/{id}/harvest-summary`, GET `farm-seasons/{id}/close-check`, GET `farm-seasons/{id}/archives`, GET `farm-season-archives/{id}`, GET `farm-season-archives/{id}/xlsx` (media type dan header `X-Content-SHA256` sama dengan `reports/season-export`). `reports/season-overview` menerima `farm_season_id` atau `view=farm` (respons `FarmSeasonOverviewReport`; bersama `sequence` 422); `reports/season-export` menerima `farm_season_id=<uuid>|all` sebagai pengganti `sequence`. Status greenhouse pada `harvest-summary` memakai status musim anggota `open|closed`, sedangkan `farm_seasons[].status` pada season-overview memakai `running|closed`; arsip penutupan lewat musim greenhouse (jalur lama) memuat anggota `closed`, arsip penutupan musim kebun memuat anggota `open`. `view=farm` tanpa `farm_season_id` memilih musim kebun berjalan dengan `start_date` terbaru, bila tidak ada maka yang tertutup dengan `start_date` terbaru. `fc`, `vc`, `tc` pada daftar `farm_seasons` null bila musim belum punya lembar biaya; daftar tidak pernah membuat lembar, hanya musim yang dipilih (juga saat menutup musim atau mengekspornya). `season-cost-sheets` dengan `sequence` dan `farm_season_id` bersamaan 422. `snapshot_hash` salinan beku adalah hash CanonicalJson (kunci terurut) atas `snapshot`; salinan tidak pernah diubah. Penjualan lintas greenhouse: `greenhouse_id` dan `season_id` null, ada `farm_season_id`, `farm_season_name`, dan `lines[].greenhouse_id`/`greenhouse_name`.

Laporan musim (Fase 3, 9 Des 2026, pengelola): GET `farm-season-archives/{id}/pdf` mengunduh PDF laporan musim yang dibaca dari salinan saja (header `X-Content-SHA256`, nama `inofarm-laporan-<slug>-v<closed_version>.pdf`). Isinya biaya musim (biaya standar), penjualan per GH dan per tipe pembeli, panen, uang keluar nyata bila ada, catatan dan peringatan penutupan; tanpa laba, R/C, B/C, BEP. Salinan yang ditulis sejak Fase 3 memuat `snapshot.spending` (`lines`, `greenhouses`, `totals` dengan `spend`, `depreciation`, `assets_bought`), dibaca sesudah penyusutan penutupan itu; uang keluar nyata hanya pembanding dan tidak masuk TC. Salinan lama tidak memilikinya dan tidak diisi ulang. GET `farm-season-archives/{id}` menambah `copy_number` (urutan salinan 1, 2, ...) karena `closed_version` adalah versi musim kebun.

Kelayakan kebun (Fase 4, 9 Desember 2026): `GET reports/farm-feasibility` menghitung modal, arus kas per tahun dan NPV/IRR/PP/DPP seluruh kebun tanpa menyimpan apa pun; aturannya di [INVESTMENT.md](INVESTMENT.md#kelayakan-kebun-fase-4).
