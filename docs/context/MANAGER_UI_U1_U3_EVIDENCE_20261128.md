# Bukti perbaikan UI pengelola U1–U3 (28 November 2026)

Lanjutan [audit UI pengelola](MANAGER_UI_AUDIT_20261128.md). Branch `ui-pengelola-u1-u3` dari `qa-pengelola-tahap-1-3` (`8fe9b12`). Keputusan pengguna 28 November 2026: tautan teks "Kembali ke …" diganti panah di top bar; aksi detail catatan menjadi baris berikon dalam satu kartu.

## Yang berubah

| Fase | Perubahan | File utama |
|---|---|---|
| U1 | `rememberShellBar`: halaman dalam pengelola menaruh judul dan panah di top bar shell; tautan "Kembali ke ringkasan keuangan", "Kembali ke riwayat", "Kembali" Evaluasi/Investasi, "Kembali ke daftar" Cek catatan dan "Kembali ke keuangan" di sheet Alat keuangan dihapus untuk pengelola. Tag lama dipertahankan (`report-back`, `investment-back`, `finance-tools-close`) | `feature/ShellBar.kt`, `FinanceRoot.kt`, `SeasonReportScreen.kt`, `InvestmentScreen.kt`, `ActivityVerificationScreen.kt`, `FinancialEntryScreen.kt`, `FarmPicker.kt` |
| U1 | Ketuk ulang tab aktif: Beranda kembali ke semua greenhouse, Keuangan ke ringkasan musim | `FinanceRoot.kt`, `FinanceOverviewScreen.kt` |
| U1 | `FarmTone.Muted` (Terkirim, Dibatalkan), `Good` jadi bidang sage; nominal dibatalkan dicoret di daftar | `CanopyKit.kt`, `HistoryCanopy.kt` |
| U1 | `FarmEmptyState` (ikon, judul, sebab, ≤2 aksi) | `CanopyKit.kt` |
| U2 | Bar "Belum bisa disimpan" menyebut galat teratas (`orderedErrors`, `SaleErrorOrder`), masuk dengan expand+fade, berikon, bisa diketuk untuk menggulir ke isian (`farmErrorAnchor`, `FirstErrorFocus.request`) | `FormCanopy.kt`, `FinanceRoot.kt` |
| U2 | Galat grup: `FarmChoiceChips(error=)` dan kartu tipe pembeli bergaris merah; "Pilih HSS atau HST." pindah ke chip | `CanopyKit.kt`, `EntryForm.kt`, `SaleEntryScreen.kt` |
| U2 | Penjualan tanpa stok: kondisi kosong amber dengan "Ganti GH"; judul kartu tipe pembeli rata | `SaleEntryScreen.kt` |
| U3 | Detail catatan pengelola: header forest (ikon, jenis, GH, status `recordStatus`), fakta dua kolom (`LocalFarmFactsInline`), kartu **Tindakan** (`RecordActions`: Koreksi, Lampiran, Riwayat perubahan, Batalkan merah), satu status batal saja; fakta pengeluaran berlabel, "Saldo alokasi" tanpa "versi N" | `FinanceRoot.kt`, `HistoryScreen.kt`, `FinancialEntryScreen.kt`, `FarmChrome.kt` |
| U3 | Evaluasi musim: tombol utama tetap berwarna dengan pesan bila GH belum dipilih, kartu laporan (musim, GH, tanggal terbit, chip status, chevron), kondisi kosong | `SeasonReportScreen.kt` |
| U3 | Cek catatan kosong = kondisi "beres" bernada Good | `ActivityVerificationScreen.kt` |
| U3 | Wizard: tutup di kiri, satu label ("Greenhouse baru" → "Nama"), kartu info langkah berikutnya, haptik tolak | `GreenhouseWizard.kt` |

Pekerja tidak memakai top bar baru; detail, aksi dan tautan pekerja tetap seperti sebelumnya. Perubahan nada `Good`/`Muted` dan nominal dicoret ikut tampil di daftar pekerja.

## Pemeriksaan

| Pemeriksaan | Hasil |
|---|---|
| `:app:testDebugUnitTest` | 242 tes lulus (238 lama + 4 baru `FormProblemsOrderTest`) |
| `:app:lintDebug` | 0 error, 19 warning (semua di kode/dependensi lama) |
| `:app:assembleDebug`, `:app:assembleDebugAndroidTest` | lulus |
| Emulator `Inofarm_Botanical_API30`, mode terang, DB asli `inofarm_finance_local`, akun Pengelola 1 | Biaya nyata bertop bar + panah; detail pengeluaran batal (header, fakta dua kolom, Tindakan, satu status); panah kembali ke Biaya nyata; ketuk ulang tab Keuangan ke ringkasan; Evaluasi musim (top bar, pesan merah saat GH belum dipilih, kartu laporan); Cek catatan kosong; penjualan GH3 tanpa stok (kondisi kosong, bar menyebut "Pilih tipe pembeli." dulu, kartu bergaris merah, ketuk bar menggulir ke kartu); kegiatan kosong (chip HSS/HST merah); wizard langkah 1 kosong. **Tidak ada data yang disimpan**: form ditutup lewat Batal tanpa perubahan, wizard ditutup sebelum Simpan |

## Belum

- Tes instrumentasi (`FinanceEntryUiTest`, `FinanceAdminUiTest`, `FinanceOverviewUiTest`, `FinanceSeasonReportBackendDeviceTest`) belum dijalankan ulang; teks/tag yang dipakai tes diperiksa dengan grep dan dipertahankan.
- Mode gelap, font 1,3/2,0, TalkBack, ponsel fisik.
- Detail lain yang tidak lewat `RecordDetail` (lampiran, aset/penyusutan dari halaman aset) belum dipindah ke top bar.
- U4–U8 dari audit (detail GH menciut, motion M1–M11, form ringkas, Riwayat/Keuangan, verifikasi).
