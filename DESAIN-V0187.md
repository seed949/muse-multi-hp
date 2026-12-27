# v0.18.7 — Delapan tema aplikasi

Perintah Zeed: tambahkan pilihan tema aplikasi — Biru Metalik
(bawaan v0.18.6), Dark Blue Metalik, White Blue Ocean, Zamrud
Pasir, Ungu Senja, Hitam Emas, Merah Rubi, Mint Segar — dipilih
dari panel folder Tampilan & keamanan, berlaku langsung, tersimpan
menetap, dengan pratinjau warna tiap tema. Paket tetap
`com.dorry.multimuse`, nama Multy Seed, tidak ada fitur dibuang,
tidak ada izin baru, manifest dan workflow tidak diubah. Warna ikon
slot pilihan pengguna dan logo tidak diubah.

## 1. Cara tema bekerja

- Tiap tema punya varian terang DAN gelap (`AppTheme.kt`, murni
  angka warna supaya kontrasnya teruji unit).
- Pemilih ada di Menu → folder Tampilan & keamanan → Tema aplikasi.
  Tiap baris adalah pratinjau: latar gradasi tema itu, lingkaran
  warna utama bertepi aksen, nama, keterangan, dan tanda
  "✓ Dipakai" untuk yang sedang aktif. Ketuk = langsung berlaku ke
  dashboard dan tersimpan menetap (`app_palette` di
  SharedPreferences dashboard).
- Tema berlaku ke: dashboard (latar, kartu ringkasan, kartu slot,
  pencarian, chip filter, tombol, dock/bilah slot), panel folder
  Menu, panel Tugas dan panel lain (wadah, kartu, tombol utama),
  bilah atas slot, dan ruang diskusi (latar, bilah atas, tab,
  petunjuk, kotak input, tombol aksi; tombol STOP tetap merah
  darurat). Layar kunci dan logo tidak diubah.
- Proses slot dan diskusi berjalan di proses sendiri, jadi tema
  dibaca dari file bersama `theme.txt` yang kini berisi
  `dark|id_tema` / `light|id_tema` (terang/gelap yang benar-benar
  tampil). Format lama (`dark`/`pink`/...) tetap terbaca.

## 2. Hubungan dengan Gelap / Terang / Gambar sendiri

Pilihan lama tidak dibuang; digabungkan di pemilih yang sama, di
bawah daftar tema, dengan judul "Terang / gelap untuk tema …":

- **Sesuai tema** (dulu "Biru metalik (khas Seed)"): rupa asli tema
  terpilih. Memilih tema baru otomatis memakai mode ini supaya
  pratinjau persis sama dengan hasilnya.
- **Gelap**: varian gelap dari tema yang sama (mis. Mint Segar
  gelap), bukan lagi hanya biru malam.
- **Terang**: varian terang dari tema yang sama. Dulu latarnya
  polos; kini gradasi varian terang tema itu supaya pilihan tema
  tetap terlihat.
- **Gambar sendiri…**: wallpaper pengguna tetap dipakai, dengan
  peredup nyaris pekat dan kartu mengikuti tema terpilih.

Tema yang rupa aslinya gelap (Dark Blue Metalik, Ungu Senja, Hitam
Emas, Merah Rubi) tampil gelap tanpa perlu mode Gelap, dan halaman
Muse di slot ikut gelap seperti fitur tema nyambung sebelumnya.
Pengguna lama tidak berubah rupa: bawaan tetap Biru Metalik persis
warna v0.18.6 (teruji unit), mode Gelap lama tetap biru malam yang
sama, wallpaper lama tetap dipakai.

## 3. Kontras terukur (WCAG)

Angka terendah di rupa asli tiap tema, dihitung terhadap semua
titik gradasi latar dan kartu (bukan hanya warna tengah). Semua
teks ≥ 4,5 (AA teks kecil) di varian terang maupun gelap kedelapan
tema; ini dikunci unit test `AppThemeTest`, termasuk teks muted,
teks aksen, teks bahaya/peringatan/ok, teks putih tombol utama,
teks putih bilah atas diskusi, dan teks chip menu.

| Tema | Rupa asli | Teks utama | Teks muted | Teks aksen | Putih di tombol utama |
|---|---|---|---|---|---|
| Biru Metalik | terang | 12,60 | 4,94 | 5,45 | 4,95 |
| Dark Blue Metalik | gelap | 12,06 | 6,44 | 7,17 | 6,00 |
| White Blue Ocean | terang | 11,81 | 5,77 | 5,26 | 5,38 |
| Zamrud Pasir | terang | 9,12 | 5,03 | 4,77 | 4,92 |
| Ungu Senja | gelap | 12,18 | 6,79 | 7,00 | 6,80 |
| Hitam Emas | gelap | 14,29 | 9,40 | 9,83 | 4,90 |
| Merah Rubi | gelap | 13,16 | 7,62 | 7,23 | 6,83 |
| Mint Segar | terang | 11,13 | 5,76 | 5,38 | 4,53 |

## 4. Versi dan bukti

- `versionName 0.18.7`, `versionCode 45`.
- Unit test baru `AppThemeTest` (8 test): urutan/nama tema, Biru
  Metalik sama persis v0.18.6, kontras WCAG semua tema × dua
  varian, varian terang benar terang dan gelap benar gelap, mode
  lama dihormati, file tema bolak-balik + format lama terbaca,
  peredup/dock nyaris pekat, warna ikon slot ditenangkan tanpa
  kehilangan identitas.
- Build release lokal berhasil (`assembleRelease`), lint release
  0 error, APK unsigned 8.781.779 byte. Semua 191 unit test hijau
  (dijalankan dari kelas terkompilasi yang sama; executor test
  Gradle di mesin lokal ini mati sebelum menulis hasil, jadi
  jalannya lewat JUnitCore langsung).
- Pratinjau komposisi dashboard empat tema dan pemilih delapan
  tema dirender dari angka warna yang sama dan dinilai sendiri:
  tidak ada teks kepotong atau tertutup.
- Batas jujur: belum diuji di HP Zeed. APK lokal tidak
  ditandatangani kunci rilis; tanda tangan Dorry tetap lewat
  GitHub saat Zeed menyetujui push/release.
