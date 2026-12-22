# Isian harian digabung dan kode galat bisa dilacak, 22 Desember 2026

Branch `perbaiki-isian-harian-pekerja`, dari temuan audit 22 Desember nomor 1 sampai 3. Tanpa migration.

| Temuan | Sebelum | Sesudah |
|---|---|---|
| Isian kedua di GH dan hari yang sama | Server menolak (`422 entry_exists_today`); pekerja hanya bisa membuang isiannya | Server memakai `entry_batch_id` isian hari itu, untuk semua peran. Kode galat itu dihapus |
| Tanggal diganti sesudah form dibuka | Isian tetap memakai kelompok hari ini | Form pekerja memakai kelompok baru; server memilih menurut tanggal yang dikirim |
| Form tidak menyebut isian yang sudah ada | Form kosong tanpa keterangan | Banner berisi jam, pencatat dan bagian yang sudah tercatat, mengikuti tanggal yang dipilih. Isinya dari data yang sudah ada di ponsel |
| `request_id` tidak ada di log | Id di jawaban tidak pernah dicatat; `DomainFailure` 500 tidak masuk log sama sekali | Satu id per permintaan di log dan jawaban. Pesan 5xx memuat "Kode galat: " dan 8 karakter pertama id |

Pengelola tetap mendapat isian hari ini dalam mode Ubah.

## Bukti

- PHPUnit 574 lulus (15.840 assertion), kontrak lulus, JVM 444 lulus, lint 0 error.
- Emulator `Inofarm_Botanical_API30` terhadap Laravel nyata dan `inofarm_test`: `RecordingReworkBackendDeviceTest#aSecondEntryOnTheSameDayIsAnnouncedAndJoined` lulus. Empat isian (dua hari ini, dua kemarin) menjadi dua kelompok yang benar.
- 47 tes layar dan penyimpanan terkait lulus di emulator yang sama.
- Layar: [hari ini](evidence/isian-harian-gabung-20261222/hari-ini.png), [tanggal kemarin](evidence/isian-harian-gabung-20261222/tanggal-kemarin.png).

## Batas

- Dua ponsel sungguhan dan ponsel fisik belum diuji. Akun pekerja berbeda dibuktikan di PHPUnit, bukan di emulator.
- Bila isian rekan belum tersinkron, banner tidak bisa menyebutnya; server tetap menggabungkan saat dikirim.
- `workerSignsInAgain…` dan `workerRecordsOneEntry…` di kelas tes yang sama gagal karena menunggu layar sebelum desain ulang 20 Desember (tanggal kini pemilih, varietas kedua terlipat), begitu pula fase koreksi yang bergantung padanya. Fase tindak lanjut panen belum lulus ulang. Tidak diperbaiki di sini.
