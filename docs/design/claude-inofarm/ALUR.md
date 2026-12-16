# Alur interaksi utama

Setiap gambar direkam dengan mengetuk prototipe sungguhan pada viewport 393 x 852.

## Aturan semua form

| Keadaan | Yang terjadi |
|---|---|
| Form dibuka | Langkah 1 "Isi data". Tombol bawah: **Batal** dan **Simpan** |
| **Simpan** di langkah 1, ada isian salah | Tetap di form. Banner "Belum bisa disimpan" dengan jumlah galat, isian salah bertepi merah, layar bergulir ke isian salah pertama. Sesudah itu galat diperbarui setiap kali isian berubah |
| **Simpan** di langkah 1, semua benar | Pindah ke langkah 2 "Ringkasan". Data belum tersimpan. Tombol bawah: **Ubah** dan **Simpan** |
| **Ubah** di Ringkasan | Kembali ke langkah 1 dengan semua isian utuh |
| **Simpan** di Ringkasan | Data tersimpan, pindah ke halaman tujuan, snackbar muncul dengan tombol **Lihat** |
| **Batal**, tanda X atau tombol kembali di langkah 1, belum ada perubahan | Langsung keluar tanpa pertanyaan |
| **Batal**, tanda X atau tombol kembali di langkah 1, ada perubahan | Dialog "Buang isian ini?". **Lanjut mengisi** menutup dialog dengan isian utuh. **Buang** keluar tanpa menyimpan |
| Tanda X atau tombol kembali di Ringkasan | Sama dengan **Ubah**, kembali ke langkah 1 |
| Tanpa internet | Simpan tetap berhasil di perangkat, snackbar menyebut belum terkirim, catatan masuk antrean |

Lembar bawah seperti tambah pembeli, bahan dan jadwal langsung menyimpan tanpa Ringkasan. Menutup lembar lewat X atau latar gelap membuang isiannya.

## Tombol Catat

Catat berada di tengah navigasi bawah dan membuka lembar bawah, bukan halaman atau tab. Greenhouse dipilih di bagian atas lembar. Panen dinonaktifkan untuk GH yang belum ditanami. Bila musim GH itu sudah ditutup, lembar menampilkan peringatan dan pencatatan dikunci.

Validasi setiap isian ada di [BATAS_ISIAN.md](BATAS_ISIAN.md).

## 1. Catat kegiatan: Catat, isi, Ringkasan, Ubah, Simpan

| Langkah | Tindakan | Hasil |
|---|---|---|
| 1 | Awal | [beranda](screenshot/alur/1-catat-kegiatan-ringkasan-ubah-simpan/01-beranda.png) |
| 2 | Ketuk "Catat" | [lembar catat](screenshot/alur/1-catat-kegiatan-ringkasan-ubah-simpan/02-lembar-catat.png) |
| 3 | Ketuk "Kegiatan dan pengukuran" | [form kosong](screenshot/alur/1-catat-kegiatan-ringkasan-ubah-simpan/03-form-kosong.png) |
| 4 | Ketuk "Simpan" | [galat isian kosong](screenshot/alur/1-catat-kegiatan-ringkasan-ubah-simpan/04-galat-isian-kosong.png) |
| 5 | Ketuk "HSS · sejak semai", lalu Isi Hari ke: 9, lalu Ketuk "Pengukuran bila dilakukan", lalu Isi EC: 1,8 | [form terisi](screenshot/alur/1-catat-kegiatan-ringkasan-ubah-simpan/05-form-terisi.png) |
| 6 | Ketuk "Simpan" | [ringkasan](screenshot/alur/1-catat-kegiatan-ringkasan-ubah-simpan/06-ringkasan.png) |
| 7 | Ketuk "Ubah" | [kembali ke form](screenshot/alur/1-catat-kegiatan-ringkasan-ubah-simpan/07-kembali-ke-form.png) |
| 8 | Ketuk "Simpan", lalu Ketuk "Simpan" | [tersimpan](screenshot/alur/1-catat-kegiatan-ringkasan-ubah-simpan/08-tersimpan.png) |

## 2. Batal sesudah mengisi

| Langkah | Tindakan | Hasil |
|---|---|---|
| 1 | Awal | [form kosong](screenshot/alur/2-batal-buang-isian/01-form-kosong.png) |
| 2 | Isi Tanggal bayar: 2026-12-12, lalu Ketuk "Batal" | [dialog buang](screenshot/alur/2-batal-buang-isian/02-dialog-buang.png) |
| 3 | Ketuk "Lanjut mengisi" | [lanjut mengisi](screenshot/alur/2-batal-buang-isian/03-lanjut-mengisi.png) |
| 4 | Ketuk "Batal", lalu Ketuk "Buang" | [kembali](screenshot/alur/2-batal-buang-isian/04-kembali.png) |

## 3. Catat panen

| Langkah | Tindakan | Hasil |
|---|---|---|
| 1 | Ketuk "Catat", lalu Ketuk "Panen" | [form kosong](screenshot/alur/3-panen/01-form-kosong.png) |
| 2 | Isi Layak: 12, lalu Isi Cacat: 1,5 | [form terisi](screenshot/alur/3-panen/02-form-terisi.png) |
| 3 | Ketuk "Simpan" | [ringkasan](screenshot/alur/3-panen/03-ringkasan.png) |
| 4 | Ketuk "Simpan" | [tersimpan](screenshot/alur/3-panen/04-tersimpan.png) |

## 4. Penjualan ke pembeli retail

| Langkah | Tindakan | Hasil |
|---|---|---|
| 1 | Awal | [pilih pembeli](screenshot/alur/4-penjualan-retail/01-pilih-pembeli.png) |
| 2 | Ketuk "Toko Buah A" | [pembeli terpilih](screenshot/alur/4-penjualan-retail/02-pembeli-terpilih.png) |
| 3 | Isi Berat: 5, lalu Isi Harga per kg: 24000 | [baris terisi](screenshot/alur/4-penjualan-retail/03-baris-terisi.png) |
| 4 | Ketuk "Tunai", lalu Ketuk "Simpan" | [ringkasan](screenshot/alur/4-penjualan-retail/04-ringkasan.png) |
| 5 | Ketuk "Simpan" | [tersimpan](screenshot/alur/4-penjualan-retail/05-tersimpan.png) |

## 5. Mulai semai dua varietas

| Langkah | Tindakan | Hasil |
|---|---|---|
| 1 | Awal | [halaman musim](screenshot/alur/5-mulai-semai-dua-varietas/01-halaman-musim.png) |
| 2 | Ketuk "Masukkan dan semai" | [form kosong](screenshot/alur/5-mulai-semai-dua-varietas/02-form-kosong.png) |
| 3 | Ketuk "Sweet Hami", lalu Ketuk "Golden Aroma", lalu Isi Populasi Sweet Hami: 400, lalu Isi Populasi Golden Aroma: 250 | [form terisi](screenshot/alur/5-mulai-semai-dua-varietas/03-form-terisi.png) |
| 4 | Ketuk "Simpan" | [ringkasan](screenshot/alur/5-mulai-semai-dua-varietas/04-ringkasan.png) |
| 5 | Ketuk "Simpan" | [tersimpan](screenshot/alur/5-mulai-semai-dua-varietas/05-tersimpan.png) |

## 6. Koreksi catatan

| Langkah | Tindakan | Hasil |
|---|---|---|
| 1 | Awal | [detail](screenshot/alur/6-koreksi-catatan/01-detail.png) |
| 2 | Ketuk "Koreksi catatan" | [form koreksi](screenshot/alur/6-koreksi-catatan/02-form-koreksi.png) |
| 3 | Isi Layak: 10, lalu Ketuk "Simpan" | [ringkasan](screenshot/alur/6-koreksi-catatan/03-ringkasan.png) |
| 4 | Ketuk "Simpan" | [revisi tersimpan](screenshot/alur/6-koreksi-catatan/04-revisi-tersimpan.png) |

## 7. Cek catatan pekerja

| Langkah | Tindakan | Hasil |
|---|---|---|
| 1 | Awal | [daftar](screenshot/alur/7-cek-catatan-pekerja/01-daftar.png) |
| 2 | Ketuk "Penyemprotan" | [detail](screenshot/alur/7-cek-catatan-pekerja/02-detail.png) |
| 3 | Ketuk "Perlu diperbaiki" | [isi alasan](screenshot/alur/7-cek-catatan-pekerja/03-isi-alasan.png) |
| 4 | Ketuk "Kirim perbaikan" | [alasan wajib](screenshot/alur/7-cek-catatan-pekerja/04-alasan-wajib.png) |

## 8. Batalkan catatan

| Langkah | Tindakan | Hasil |
|---|---|---|
| 1 | Awal | [detail](screenshot/alur/8-batalkan-catatan/01-detail.png) |
| 2 | Ketuk "Batalkan catatan" | [dialog](screenshot/alur/8-batalkan-catatan/02-dialog.png) |
| 3 | Ketuk "Batalkan" | [dibatalkan](screenshot/alur/8-batalkan-catatan/03-dibatalkan.png) |
