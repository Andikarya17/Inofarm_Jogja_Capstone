# Bukti siap deploy VPS — 18–19 Desember 2026

Branch `siap-deploy-vps` di worktree terpisah dari checkout pemilik. [PR draft #118](https://github.com/Andikarya17/Inofarm_Jogja_Capstone/pull/118) dibuat setelah verifikasi; `github/main` belum maju saat fetch akhir. Basis Task 1 adalah `0c51cc73460ac708c345f014c24a9d48ae419330`, saat `main` sama dengan `github/main`. Scope satu VPS dan APK Android internal yang ditandatangani. Semua pengujian SQL memakai effective MySQL `inofarm_test`.

## Verifikasi otomatis

| Pemeriksaan | Baseline | Akhir |
|---|---:|---:|
| Backend | 552 tes, 15.301 assertion | 570 tes, 15.532 assertion |
| JVM Android | 435 tes | 442 tes |
| Lint Android | 0 error, 30 warning, 1 hint | 0 error, 30 warning, 1 hint |
| Composer audit (`--locked --no-dev`) | 69 advisori (10 high, 47 medium, 12 low) | 0 advisori |
| Kontrak finance | Lulus | Lulus |
| Context checker | Gagal pada tautan lokal lama | Lulus, 0 kesalahan |

Composer validate dan check-platform-reqs lulus, tanpa kenaikan mayor. Pemeriksaan context juga menjaga delapan hash arsip dan KF14/KNF8/U21. Tautan artefak lokal yang sudah rusak dipertahankan sebagai referensi teks. Guard sebelum PHPUnit tetap memeriksa database; argumen `--filter` diteruskan setelah guard.

| Task | Commit | Bukti pengembangan |
|---|---|---|
| 1 | `046a7896` | Worktree, baseline dan dokumen |
| 2 | `084216a7` | Audit 69 → 0, backend 552 |
| 3 | `e58be4cb` | RED 5 gagal dan 1 error; GREEN 12 tes/183 assertion; penuh 557 |
| 4 | `9aeae314` | RED 6 gagal; GREEN 53 tes/1.176 assertion; penuh 565 |
| 5 | `910a3e0f` | RED 4 gagal; GREEN 28 tes/6.279 assertion; penuh 569 |
| 6 | `6d37d313` | RED gagal; GREEN 1 tes/4 assertion; penuh 570 |
| 7 | `30b41a09` | RED field belum ada; GREEN 4 tes; JVM 439 |
| 8 | `2e2a6550` | RED parser belum ada; GREEN 3 tes; JVM 442 |
| 9 | `36b0c798` | Backup lampiran dan runbook, context lulus |
| 10 | `08c4a5f5` | Verifikasi akhir dan uji perangkat |

Task 5 memakai helper `unpaidSales()` di `closeCheck()`, `close()` dan jalur penutupan legacy. Pengguna menyetujui penyimpangan dari penempatan awal di `warnings()` karena fungsi tersebut juga dipakai untuk struktur salinan beku. Tes lama `FarmSeasonArchiveTest` dan `FarmSeasonClosingReportTest` untuk struktur/hash lulus tanpa perubahan pada assertion lama. Angka penjualan musim dan kontrak salinan beku dipertahankan.

Task 9 diuji di Git Bash dengan folder fixture sementara. Arsip, pemeriksaan SHA-256, daftar file tar, retensi, lokasi default, galat folder hilang dan kegagalan tar semuanya terverifikasi. Uji restore gabungan di VPS masih menjadi langkah runbook.

## Uji emulator dan SQL

AVD `Inofarm_Botanical_API30`, Android API 30, paket `com.inofarm.jogja.finance` diperbarui dengan `install -r`. Backend Laravel dijalankan melalui `php -S 127.0.0.1:8001` dalam lingkungan testing. `SaleCashBackendDeviceTest.cashDpSettlementAndClose` lulus pada skala huruf 1,0. Dua penjualan dibuat melalui formulir Android dengan data fixture sintetis dan dikirim ke API nyata.

| Penjualan | Transaksi WIB | Total | DP | Sisa dibayar 19 Des WIB |
|---|---|---:|---:|---:|
| DP bulan lalu | 25 Nov 2026 | Rp30.000 | Rp12.000 | Rp18.000 |
| DP hari ini | 19 Des 2026 | Rp20.000 | Rp5.000 | Rp15.000 |

Beranda menunjukkan Rp5.000 sebelum pelunasan, Rp23.000 sesudah pelunasan pertama, Rp38.000 sesudah kedua pelunasan. Endpoint cash flow sebelum pelunasan menunjukkan November Rp12.000 dan Desember Rp5.000. Setelah keduanya lunas, CSV dan endpoint menunjukkan November Rp12.000 dan Desember Rp38.000. SQL membuktikan tanggal transaksi dan DP tetap, `settled_at` terisi, status kedua penjualan `paid`, versi 2, 5 kg penjualan berasal dari GH yang sama, musim `closed` dan tepat satu arsip dibuat. Tanggal SQL tersimpan UTC. Fixture sintetis dibersihkan secara terarah setelah bukti diambil.

Pengguna menyetujui penyesuaian Task 10 karena Beranda memakai bulan server saat ini tanpa pemilih bulan. DP periode lalu diperiksa melalui endpoint/CSV/SQL dan penjualan DP periode berjalan ditambahkan agar Beranda juga membuktikan kas masuk DP sebelum lunas.

- [Beranda sebelum pelunasan](evidence/siap-deploy-vps-20261218/before-settlement.png), [setelah pelunasan pertama](evidence/siap-deploy-vps-20261218/after-first-settlement.png), [setelah dua pelunasan](evidence/siap-deploy-vps-20261218/after-both-settlements.png)
- [Form pelunasan](evidence/siap-deploy-vps-20261218/settlement-form.png), [ringkasan](evidence/siap-deploy-vps-20261218/settlement-review.png), [detail](evidence/siap-deploy-vps-20261218/settlement-detail.png)
- [Dua penjualan belum lunas](evidence/siap-deploy-vps-20261218/blocked-two.png), [satu penjualan belum lunas](evidence/siap-deploy-vps-20261218/blocked-one.png), [musim ditutup](evidence/siap-deploy-vps-20261218/closed.png)
- [SQL fixture](evidence/siap-deploy-vps-20261218/sql.json), [hasil API perangkat](evidence/siap-deploy-vps-20261218/device-proof.json), [CSV cash flow](evidence/siap-deploy-vps-20261218/cash-flow.csv)

### Aksesibilitas visual pada 360 dp

Resolusi fisik 1080 × 2340, override density 480 (360 dp), font scale 2,0. Fase perangkat `sale-cash-large` lulus satu tes. Daftar alasan tutup musim dapat digulir, tombol Tutup musim tetap nonaktif dan teks tombol membungkus. Pada form pelunasan, nilai Total/DP/Sisa dan pemilih tanggal, jam serta metode dapat dijangkau dengan menggulir; Ringkasan dan Simpan berhasil mengirim pelunasan pertama. SQL menyatakan pembayaran pertama `paid`, DP tetap, dan musim tetap terbuka karena ada penjualan kedua yang belum lunas. Dua percobaan awal pada ukuran ini terhenti di navigasi Riwayat pada penggerak tes; fase terfokus kemudian lulus untuk kedua layar yang diminta. Fixture dibersihkan, pengaturan perangkat kembali 440 dpi dan huruf 1,0, sesi sebelumnya dikembalikan dan aplikasi utama dibuka sebelum emulator dimatikan.

- [Alasan dan tombol nonaktif](evidence/siap-deploy-vps-20261218/large-blocked-two.png), [daftar yang digulir](evidence/siap-deploy-vps-20261218/large-blocked-two-list.png), [kontrol pelunasan](evidence/siap-deploy-vps-20261218/large-settlement-form-controls.png), [ringkasan](evidence/siap-deploy-vps-20261218/large-settlement-review.png)
- [SQL fase 360 dp](evidence/siap-deploy-vps-20261218/large-sql.json), [hasil fase 360 dp](evidence/siap-deploy-vps-20261218/large-device-proof.json)
## Batas dan langkah pemilik

VPS nyata, HP fisik, APK release dengan keystore pemilik dan migration 31 di `inofarm_finance_local` belum diuji. Setelah PR disetujui dan digabung oleh pemilik, backup database serta lampiran, jalankan `php artisan migrate` di backend target, kemudian pasang APK baru yang ditandatangani. Ikuti [runbook VPS](../deployment/PILOT_DEPLOYMENT.md) untuk install, kesehatan layanan, backup luar VPS dan pengujian pemulihan.
