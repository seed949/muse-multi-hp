# v0.18.8 — Warnai chat mengikuti tema

Perintah Zeed: tema Multi Muse juga diwarnai ke chat. Pilihan baru
"Warnai chat mengikuti tema" di Menu → folder Tampilan & keamanan →
Tema aplikasi, bawaan **mati**. Paket tetap `com.dorry.multimuse`,
nama Multy Seed, tidak ada fitur dibuang, tidak ada izin baru,
manifest dan workflow tidak diubah.

## 1. Cara kerja

- Saklar tersimpan menetap (`chat_tint` di SharedPreferences
  dashboard) dan diteruskan ke proses slot/diskusi lewat file
  bersama `theme.txt`, yang kini berisi
  `dark|id_tema|chat1` / `light|id_tema|chat0`. Format lama tetap
  terbaca dan dianggap mati.
- Saat menyala, lapisan warna CSS disuntikkan ke halaman muse.ai
  di slot dan ruang diskusi Muse (`ChatTint.kt`): latar halaman
  gradasi tema, gelembung pesan warna kartu tema, gelembung sendiri
  warna chip tema, kotak ketik warna kartu, tautan dan tombol utama
  aksen tema. Delapan tema v0.18.7 semuanya didukung, varian
  terang/gelap mengikuti yang sedang tampil.
- Suntikan dipasang saat halaman selesai dimuat dan saat slot/
  ruangan kembali ke depan, jadi mengganti tema di dashboard lalu
  kembali ke chat langsung mengubah warna chat.
- Mematikan saklar mencabut lapisan saat slot/ruangan kembali ke
  depan; tampilan asli Muse kembali tanpa muat ulang paksa.

## 2. Aturan aman

- Hanya warna (`background`, `color`, `border-color`). Tidak ada
  `display`/`visibility`/`opacity`/`position`/`z-index`/ukuran,
  jadi tidak ada elemen yang disembunyikan, ditutupi, atau digeser,
  dan teks tidak diubah. Dikunci unit test `ChatTintTest`.
- Kontras teks chat terhadap latar, kartu, dan chip tema >= 4,5
  (WCAG AA) di 8 tema x dua varian; putih tombol utama juga >= 4,5.
- Satu penanda sendiri (`#multy-chat-tint`): suntikan idempoten,
  ganti tema hanya mengganti isi penanda yang sama, tidak menumpuk.
- Hanya host muse.ai (panel Claude/Discord tidak disentuh);
  struktur halaman tidak dikenal (tanpa head/body) berhenti bersih
  tanpa mengubah apa pun.
- Dinyatakan jujur di pemilih tema: ini lapisan warna di atas
  halaman Muse, bukan tema resmi Muse; bila Muse mengubah
  tampilannya, warna bisa berubah atau berhenti berlaku.

## 3. Versi dan bukti

- `versionName 0.18.8`, `versionCode 46`.
- Unit test baru `ChatTintTest` (7 test): CSS hanya warna, warna
  mengikuti tema terpilih, kontras chat semua tema, suntikan
  idempoten dan terjaga host/struktur, cabut hanya penanda sendiri,
  gerbang host muse.ai, file tema membawa saklar bawaan mati.
- Build release lokal + lint + kompilasi unit test: lihat laporan
  rilis. APK lokal tidak bertanda tangan; tanda tangan Dorry tetap
  lewat GitHub setelah Zeed menyetujui push dan release.
- Belum diuji di HP Zeed: rasa warna chat di halaman Muse asli
  baru terbukti setelah dipasang. Bila struktur halaman Muse tidak
  cocok dengan pemilih gelembung, latar dan aksen tetap berubah dan
  tidak ada yang rusak; matikan saklar untuk kembali persis asli.
