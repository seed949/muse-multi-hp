# Desain v0.16.8-rapi — Dashboard dirapikan

Laporan Seed 21 Des 2026 20:58 WIB + screenshot dashboard: tampilan
kelihatan acak-acakan, minta dirapikan biar lebih enak dipandang.
Tema pink metalik dipertahankan, tidak ada fungsi yang dihapus.

## Root cause acak-acakan
Baris tombol kedua (Kuota terbanyak, Panel tugas, RAM, Update, VPN)
tidak pernah digayakan di `applyTheme()` — cuma baris pertama yang
digayakan. Akibatnya tombol-tombol itu tampil abu-abu bawaan Android,
beda sendiri dari sisanya. Ditambah bobot tombol tidak seragam
(1 / 1,6 / 1,4 / 1,2), kartu ringkasan dan kartu slot terlalu tinggi,
dan status login berwarna pink mencolok.

## Keputusan
- Semua 10 tombol alat kini digayakan tema yang sama, disusun grid
  seragam 5 kolom × 2 baris di bawah label "ALAT", gaya tunggal
  `ToolButton` (56dp, ikon di atas, label kecil 11sp di bawah).
- Kartu "Ringkasan sesi" besar → strip kompak satu baris berlabel
  "SESI". Judul 28sp → 24sp.
- Kartu slot lebih ringkas: avatar 56dp → 48dp, padding 16dp →
  12/10dp, nama 18sp → 16sp, status + kuota 12sp satu baris, status
  abu-abu lembut (titik hijau tetap penanda login), jarak antar
  kartu 12dp → 8dp.
- Jarak konsisten kelipatan 4/8dp; radius konsisten (kartu 18,
  tombol 14, strip 16). "+ Tambah Space" tetap paling menonjol.
- Semua ID tombol/fungsi lama dipertahankan persis; tidak ada
  logika yang diubah. Label kunci jadi dua baris mengikuti grid
  ("🔒 Kunci: Aktif" / "🔓 Kunci: Mati").

## Verifikasi
- 79 unit test lolos semua.
- APK `muse-multi-hp-0.16.8-rapi.apk` ±18 MB, versionCode 33,
  terverifikasi apksigner (v3); paket `com.dorry.multimuse`,
  minSdk 28, targetSdk 35.
- Catatan build: Gradle tidak bisa jalan di mesin Sin (sandbox
  memblokir koneksi TCP proses Java), jadi APK dibangun manual
  dengan alat resmi yang sama (aapt2 → kotlinc → d8 → zipalign →
  apksigner) dan dependensi versi persis dari `build.gradle.kts`.
  Setara APK debug, bukan keluaran Gradle persis.
- Tampilan belum dilihat di HP asli — menunggu screenshot Seed.

## Risiko
APK ditandatangani kunci debug baru di mesin Sin. Bila aplikasi
terpasang ditandatangani kunci lain, pasang menimpa gagal (tanda
tangan tidak cocok). Jangan hapus aplikasi lama sebelum Backup;
setelah pasang yang baru, Pulihkan agar slot/login tidak hilang.

## Status
Perubahan 6 file + dokumen ini belum di-push ke GitHub; menunggu
vonis Seed atas tampilan di HP asli.
