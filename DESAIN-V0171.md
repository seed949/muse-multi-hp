# DESAIN-V0171 — Logo final Multy Seed

Versi 0.17.1 / versionCode 36. Tidak ada perubahan fungsi; hanya ikon
dan nomor versi.

## Logo

Pilihan final Seed (21 Des 2026): "Lagi 1 bulan kunci" — maskot biji
pink bertunas hijau (turunan maskot Seed3DS dari branch
`azahar-seed3ds` di peanuts-native) duduk di bulan sabit rose-gold
memegang kunci emas, kartu akun melayang di langit malam plum.
Menggantikan logo sementara v0.17.0 (M krem + tiga titik slot).

Sumber gambar disimpan di repo sebagai teks base64
`assets/logo-multy-seed.png.b64` (PNG 1024x1024 hasil konversi dari
webp pilihan Seed) karena PNG biner tidak bisa ikut snapshot-push
konektor GitHub. Dekode: `base64 -d assets/logo-multy-seed.png.b64 >
logo-multy-seed.png`.

## Cara ikon dibuat

Tugas Gradle `generateLauncherIcons` di `app/build.gradle.kts` jalan
sebelum `preBuild` (CI dan lokal), jadi APK resmi selalu membawa ikon
baru tanpa mengubah workflow. Komposisinya:

- Crop persegi maskot dari sumber (x mulai 9,25%, sisi 81,5%) —
  teks "Multy Seed" di bagian bawah gambar dibuang.
- Foreground adaptive: crop diskalakan 68% di tengah latar plum
  `#360E31`, tepi dibaurkan (feather) supaya tidak ada garis kotak.
  Maskot dan bulan utuh di zona aman 72/108dp, bentuk lingkaran
  maupun squircle (sudah diperiksa visual dari render simulasi
  launcher).
- Legacy `ic_launcher.png`: viewport tengah 72/108 dari komposisi
  yang sama; `ic_launcher_round.png`: versi mask lingkaran.
- Semua densitas mipmap mdpi–xxxhdpi (legacy 48dp, foreground 108dp).

`tools/generate-icons.py` diperbarui dengan logika yang sama untuk
regenerasi manual di lokal (butuh Pillow). Adaptive icon
(`mipmap-anydpi-v26`) kini menunjuk `@mipmap/ic_launcher_foreground`;
vektor lama `drawable/ic_launcher_foreground.xml` tidak lagi dipakai.

Package, tanda tangan, dan nama aplikasi tidak berubah; install
menimpa seperti biasa, login slot aman.
