# Bukti verifikasi UI pengelola U8 (28–29 November 2026)

Fase terakhir [audit UI pengelola](MANAGER_UI_AUDIT_20261128.md), branch `ui-pengelola-u1-u3` sesudah `2c0289f`. Tujuan: mode gelap, skala font, lebar sempit dan semantik TalkBack.

## Cara

| Hal | Nilai |
|---|---|
| Perangkat | emulator `Inofarm_Botanical_API30` (1080x2340, 440 dpi) |
| Data | Emulator dinyalakan ulang dari snapshot, sehingga sesi yang aktif adalah **akun fixture "Pengelola sintetis" dengan data sintetis dan tanpa koneksi**, bukan `inofarm_finance_local`. Cukup untuk tampilan; tidak ada data disimpan |
| Mode gelap | lewat Kelola → Tampilan → Gelap, lalu dikembalikan ke Terang |
| Font | `settings put system font_scale` 1,3 dan 2,0, dikembalikan ke 1,0 |
| Lebar | `wm size 990x2340` (≈360 dp), dikembalikan dengan `wm size reset` |
| TalkBack | bukan TalkBack nyata; pohon aksesibilitas uiautomator dipindai untuk elemen yang bisa diketuk tanpa label dan target < 48 dp |

## Temuan dan perbaikan

| # | Temuan | Perbaikan |
|---|---|---|
| G1 (P1-9 audit) | Mode gelap: strip konteks form menyatu dengan latar forest | Strip dan baris ringkas detail GH memakai `ForestContainer` + garis tepi saat gelap (`FormCanopy.kt`, `ManagerDetailCanopy.kt`) |
| F1 | Font 1,3: "Perorangan" terpotong di tengah kata pada kartu tipe pembeli | Kartu bertumpuk mulai skala 1,15 (`SaleEntryScreen.kt`) |
| F2 | Font 1,3: judul "Buah yang dijual" terjepit satu kata per baris oleh label stok | Judul dan label stok dalam `FlowRow` |
| F3 | Font 2,0: "Ganti GH" memeras teks strip konteks | Aksi strip pindah ke bawah teks saat skala > 1,3 |
| F4 | Font 2,0: bar "Belum bisa disimpan" menutup ±20% layar | Di atas 1,3 bar hanya menampilkan alasan (maks. 3 baris) |
| E1 | Riwayat kosong masih panel lama | `FarmEmptyState` (judul lama dipertahankan untuk tes) |

Setelah perbaikan: font 1,3 dan 2,0 pada form penjualan rapi (kartu bertumpuk, judul utuh), 360 dp Beranda dan Riwayat tidak terpotong, mode gelap Beranda/detail GH/form/Riwayat/Evaluasi terbaca.

## Semantik

Beranda, Cek catatan, Evaluasi musim, detail GH, Riwayat, Keuangan, Kelola, sheet Catat, form penjualan dan galatnya: **0 elemen tanpa label**. Laporan "target kecil" pada dock dan bar Batal/Simpan adalah positif palsu: aplikasi edge-to-edge menggambar di bawah bilah navigasi, sedangkan uiautomator memotong batas di y=2072 (di layar ±56 dp). Satu elemen "tanpa label" di Kelola ternyata segmen Gelap yang tertutup dock; setelah digulir labelnya terbaca.

## Pemeriksaan

JVM 242 lulus, lint 0 error (19 warning lama), `assembleDebug` dan `assembleDebugAndroidTest` lulus.

## Belum

- TalkBack nyata (urutan fokus, pengumuman live region), ponsel fisik, rekaman motion 60 fps.
- Detail catatan dan snackbar sukses belum dilihat di font besar/gelap (fixture tanpa catatan).
- Tes instrumentasi belum dijalankan ulang.
- Sesi emulator kini akun fixture; untuk kembali ke `inofarm_finance_local` perlu login ulang dengan akun pengelola.
