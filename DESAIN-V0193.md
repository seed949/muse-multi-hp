# v0.19.3 — konsolidasi warna jenuh + auto-approve push

Basis: `origin/main` cf476c2, yang sudah memuat dua pekerjaan
v0.19.2 sekaligus dan sudah terbit sebagai release v0.19.2:

- Warnai chat jauh lebih jenuh, tidak pudar lagi (DESAIN-V0192.md):
  campuran warna utama terang 60%/45%, gelap 45%, kontras teks asli
  Muse tetap >= 4,5 di semua tema dan varian.
- Auto-approve push GitHub (5c1323a, 9f64c53, 43e0361): push/commit
  biasa ke GitHub otomatis untuk akun boleh; force-push/push paksa
  selalu manual karena menimpa riwayat; garis merah uang/rugi,
  sandi/OTP, Gmail/Shopee utama/Facebook tetap menang.

## Perubahan v0.19.3

Hanya naik versi: `versionName` 0.19.2 -> 0.19.3, `versionCode`
50 -> 51, supaya APK berikutnya menimpa release v0.19.2 yang sudah
terpasang. Tidak ada perubahan perilaku, fitur, izin, manifest,
atau workflow; kedua pekerjaan di atas utuh apa adanya.

## Batas

Build lokal belum bertanda tangan dan tidak bisa menimpa instalasi
Dorry; tanda tangan tetap lewat GitHub setelah Zeed menyetujui
push + release. Kekuatan warna dan auto-approve di kartu asli baru
terbukti di HP Zeed.
