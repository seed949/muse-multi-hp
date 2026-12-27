# v0.18.4 — Panel Menu jadi folder, warna zamrud-pasir

Zeed meminta aplikasi asli dirapikan: panelnya, tampilannya, isinya
dikelompokkan ke folder, warnanya diganti enak dipandang, tapi
jangan buang fitur apa pun. Ibaratnya dulu di luar folder, sekarang
dimasukkan ke dalam folder.

## Inventaris sebelum (v0.18.3) dan sesudah (v0.18.4)

Tidak ada fitur yang dibuang. Yang berubah hanya penataan panel
Menu, warna, dan satu aksi klik yang dulu mati kini hidup.

- Panel Menu: 13 entri yang sama, urutan yang sama —
  Tema, Kunci, Backup, Pulihkan, Backup otomatis, Unduhan,
  Kuota terbanyak, Tugas, RAM, Peringatan, Auto-approve sepele,
  VPN, Update. Teruji `MenuLogicTest.allThirteenToolsPresentExactlyOnce`.
- 10 slot Space proses terpisah, pencarian, saringan login,
  urutan, segarkan kuota, tambah Space, dock avatar: tetap.
- Diskusi Muse 1–5, Claude, Discord, kirim ke semua, minta
  dikoreksi, mode estafet + STOP: tetap.
- Proxy per slot, panel Tugas + persetujuan, auto-approve aturan
  Seed, kuota + riwayat, backup/pulihkan/backup otomatis,
  unduhan, kunci PIN/biometrik, VPN WireGuard, update dalam
  aplikasi, buka tautan dari aplikasi lain, notifikasi slot,
  tempel gambar, ganti akun, zoom, layar penuh: tetap.
- Izin manifest tidak diubah sama sekali (internet, jaringan,
  kamera, mikrofon, lokasi perkiraan, biometrik, notifikasi,
  pasang APK, foreground service, boot selesai).
- Paket `com.dorry.multimuse` dan nama aplikasi Multy Seed tetap.
  Tanda tangan tetap Dorry: APK rilis hanya dari workflow release
  GitHub dengan keystore di secrets; build lokal hanya uji.

## Yang dirapikan

- Panel Menu jadi 4 folder buka-tutup: Tampilan & keamanan (2),
  Data & cadangan (4), Pantauan (4), Jaringan & sistem (3).
  Kepala folder: ikon, nama, keterangan isi, lencana jumlah,
  chevron ▸/▾, label TalkBack "Buka/Tutup folder …". Isi folder
  menjorok ke dalam. Folder Pantauan terbuka duluan bila ada
  persetujuan menunggu; selain itu folder pertama.
- Tiap entri kini ikon di lingkaran lembut + label tebal +
  keterangan satu baris + pil keadaan (Aktif/Mati/menunggu).
- Perbaikan cacat: entri Auto-approve sepele dulu tidak punya
  aksi klik (panel tertutup, tidak terjadi apa-apa). Sekarang
  membuka panel Tugas tempat pengaturannya tinggal, dan pil
  keadaannya menunjukkan saklar induknya.
- Warna diganti zamrud-pasir hangat: latar pasir, kartu putih
  hangat bergaris emas tipis, tombol utama zamrud dalam teks
  putih (kontras 6,5:1), teks tinta hijau gelap di pasir
  (12,6:1), tema gelap zamrud malam. Berlaku di dashboard,
  panel, bilah slot, dan ruangan diskusi. Warna pilihan ikon
  slot dan logo tidak diubah.
- Label tema pertama jadi "Zamrud-pasir (khas Seed)" mengikuti
  palet barunya; pilihan tema lain tetap.

## Bukti QC lokal

- `assembleRelease` + `compileDebugUnitTestKotlin`: BUILD SUCCESSFUL.
  APK release unsigned 22.522.410 byte, paket
  `com.dorry.multimuse`, versionCode 42, versionName 0.18.4.
- Unit test: OK (126 tests) via JUnitCore, termasuk tes folder
  baru dan tes 13 entri lama.
- `lintRelease`: 8 error lama di file yang tidak diubah versi ini
  (LockActivity MissingSuperCall, SpaceActivity NewApi API 30);
  tidak ada error lint baru dari penataan ini.

## Batas jujur

- Build dan test lokal; belum teruji di HP Zeed. Rasa buka-tutup
  folder dan warna barunya adalah uji penentunya.
- APK lokal tidak bertanda tangan Dorry dan tidak bisa menimpa
  Multy Seed terpasang. Rilis bertanda tangan Dorry menunggu
  izin push + workflow release GitHub dari Zeed.

## Perbaikan audit ulang sebelum rilis (27 Des 2026)

Ditemukan saat audit ulang sesudah v0.18.4 dikirim, sebelum rilis
bertanda tangan Dorry. Versi tetap 0.18.4/42, manifest/izin tidak
diubah.

- `SpaceActivity.applyImmersive()`: dulu memanggil
  `window.insetsController` (baru ada di API 30) di dalam
  try/catch Exception. Di HP API 28-29 (minSdk 28) panggilan itu
  melempar NoSuchMethodError — itu Error, bukan Exception — jadi
  tombol layar penuh bisa membuat aplikasi crash di HP lama.
  Sekarang dijaga `SDK_INT >= R`: API 30+ perilakunya sama persis
  seperti sebelumnya; API 28-29 memakai jalur lama
  `systemUiVisibility` (immersive sticky) untuk menyembunyikan
  dan memunculkan lagi bilah sistem.
- `LockActivity.onBackPressed()`: ditambah
  `@SuppressLint("MissingSuperCall")` karena memang sengaja tidak
  memanggil super — super akan menutup layar kunci dan dashboard
  di belakangnya terlihat tanpa buka kunci. Perilaku tidak berubah.
- Bukti QC lokal sesudah perbaikan: `lintRelease` 0 error
  (8 error lama di atas hilang), 254 warning lama; 
  `assembleRelease` BUILD SUCCESSFUL, APK lokal tetap unsigned
  22.522.410 byte, paket `com.dorry.multimuse` 0.18.4/42;
  unit test OK (139 tests, 21 kelas) via JUnitCore.
- Batas jujur: perbaikan ini belum teruji di HP Zeed, dan jalur
  API 28-29 belum teruji di HP Android 9/10 sungguhan — baru
  lolos lint, build, dan unit test lokal.
