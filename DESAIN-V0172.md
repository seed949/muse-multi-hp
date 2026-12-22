# Multy Seed v0.17.2 — Menu satu tombol

Versi 0.17.2 / versionCode 37. Permintaan Seed 22 Des 2026 dari
screenshot dashboard v0.17.1: bagian ALAT (grid 5x2) plus tombol
Peringatan dan Backup otomatis memenuhi dashboard; satukan jadi satu
tombol, klik baru keluar menunya.

## Yang berubah (tampilan saja)

- Dashboard kini: judul, strip SESI, cari, chip filter, daftar slot,
  + Tambah Space / Diskusi Discord, satu tombol **☰ Menu**, dock bawah.
  Grid ALAT dan dua tombol lebar dihapus dari layout.
- Klik Menu membuka panel (PanelUi yang sama dengan panel Tugas/RAM,
  selaras tema terang/gelap/gambar sendiri) berisi 12 fungsi lama
  dikelompokkan: Tampilan & keamanan (Tema, Kunci), Data (Backup,
  Pulihkan, Backup otomatis, Unduhan), Pantauan (Kuota terbanyak,
  Tugas, RAM, Peringatan), Lainnya (VPN, Update). Ikon + label sama
  seperti sebelumnya; keterangan kanan menunjukkan keadaan
  (Kunci/Peringatan/Backup otomatis: Aktif/Mati).
- Lencana persetujuan menunggu: angka tampil di tombol Menu
  ("☰ Menu · N menunggu") dan di entri Tugas dalam panel.
- Saklar Peringatan tetap sekali ketuk di dalam panel (panel tidak
  tertutup, keterangan langsung berubah). Entri lain menutup panel
  lalu menjalankan fungsi lamanya persis.
- Daftar isi menu ada di `MenuLogic.kt` (murni, teruji unit test:
  12 fungsi tepat sekali, kelompok menutupi semua entri, label
  lencana). Aksi tiap entri tetap fungsi lama di MainActivity;
  tidak ada logika fitur yang diubah.
- Package, tanda tangan, nama Multy Seed, logo bulan kunci tetap.

## Polesan tambahan (Seed: "kalo bisa dibikin lebih bagus ya gas aja")

- Panel Menu: animasi buka/tutup halus (muncul dari bawah + memudar,
  180-220ms), mudah ditutup (ketuk luar, tombol kembali, tombol Tutup),
  baris beriak sentuh, dan keadaan Aktif/Mati tampil sebagai pil
  berwarna (hijau lembut = aktif, abu = mati, rose = tugas menunggu)
  terbaca sekilas.
- Chip filter tidak lagi kepotong tepi kanan: dua baris penuh
  (Semua/Sudah login/Belum login, lalu Urut + Segarkan kuota),
  tanpa gulir horizontal.
- Tema gambar sendiri: blok judul + petunjuk diberi lapisan lembut
  tembus pandang supaya teks terbaca di atas gambar latar (di
  screenshot Seed petunjuknya tertutup gambar). Tema lain tidak berubah.
- Ruang bebas bekas grid alat otomatis jadi daftar slot yang lebih lega.

## Batas jujur

Tampilan panel di HP asli Seed belum terverifikasi; perlu screenshot
dashboard + panel Menu setelah terpasang, dan tes ketuk tiap entri
sekali (terutama saklar Peringatan dan lencana Tugas).
