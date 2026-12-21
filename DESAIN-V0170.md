# v0.17.0 — Kuota otomatis, peringatan dini, riwayat, backup otomatis, panel persetujuan, logo baru, ringan

Perintah Seed 21 Des 2026 malam: "Gas semua" lima peningkatan, lalu
tambahan logo baru, panel persetujuan cepat (bukan auto-approve), dan
aplikasi dibuat ringan pindah antar slot tidak ngelag.

## 1. Kuota terbaca otomatis

- Probe baca-saja yang sudah ada diperkuat: jalan saat halaman selesai
  dimuat (ditunda 3 detik sampai halaman tenang), saat slot
  ditinggalkan, berkala selama slot hidup (dibatasi 5 menit sekali
  untuk probe teks berat), dan tombol **↻ Segarkan kuota** di dashboard
  memicu probe ke semua slot yang prosesnya masih hidup.
- Jalur endpoint langganan internal muse.ai (fetchSubscriptionAction)
  SENGAJA tidak dipakai: itu reverse-engineering yang dilarang
  ketentuan muse.ai dan robots.txt-nya. Kuota dibaca dari teks panel
  Usage yang memang tampil/termuat di halaman slot sendiri.
- Batas jujur: angka kuota hanya ada di panel Settings → General →
  Usage. Bila panel itu belum pernah dimuat di slot tersebut, probe
  tidak menemukan angka dan dashboard tetap menulis "belum terbaca"
  (tidak mengarang). Slot yang tidur tidak dibangunkan; kuotanya
  terbaca lagi setelah slot dibuka. Sekali panel Usage pernah dibuka
  di satu slot, penyegaran berikutnya berjalan sendiri selama slot
  hidup/dibuka-ditinggalkan.

## 2. Peringatan dini

- Kuota sisa di bawah 10%: notifikasi sekali, diam selama masih
  rendah, siap bunyi lagi setelah sisa pulih ke 15% ke atas.
- Login kedaluwarsa: hanya transisi pernah-login → tidak-login.
- Tugas menunggu persetujuan: bunyi saat jumlahnya naik.
- Saklar **🔔 Peringatan** di dashboard mematikan/menyalakan semuanya.
- Batas: notifikasi hanya dari slot yang prosesnya masih hidup
  (bukan push server; WebView tidak bisa menerima push).

## 3. Riwayat kuota + urutan pintar

- Riwayat per slot: waktu + persen sisa, maks 200 titik, persen sama
  dicatat paling sering sejam sekali. Grafik kecil (sparkline) di
  kartu slot bila ≥2 titik; menu tahan kartu → **Riwayat kuota**
  untuk grafik besar + ringkasan awal→akhir.
- Tombol **Urut: Manual/Kuota/Terakhir** bergiliran. Urutan manual
  tersimpan tidak pernah diubah mode lain (hanya tampilan). Kuota
  belum terbaca selalu di belakang.

## 4. Backup otomatis terjadwal

- Tombol **🕐 Backup otomatis** di dashboard: pilih folder (SAF, izin
  persisten), aktif harian, simpan 7 file terakhir
  (`muse-multi-backup-YYYYMMDD-HHMMSS.json`), rotasi otomatis.
- Isi sama backup manual v2 (metadata saja). Proxy hanya ikut bila
  Seed mencentang sendiri di dialog backup otomatis.
- Mekanisme AlarmManager inexact + receiver, dijadwal ulang setelah
  restart HP. Tanpa dependensi baru, tanpa izin alarm persis.
- Batas: jam jalan bisa bergeser penghemat baterai; folder belum
  dipilih = fitur mati dan keadaan itu tertulis di dialognya.

## 5. Polesan dashboard

- Chip filter **Semua / Sudah login / Belum login** bekerja bareng
  pencarian. "Belum login" = tidak terkonfirmasi login.
- Strip SESI menampilkan jumlah slot aktif (proses hidup) dan tidur.
- Menu tahan kartu → **Warna ikon…**: 12 warna kurasi elegan,
  tersimpan per slot, tampil di kartu/dock/notifikasi, ikut backup
  (warna memang sudah bagian metadata backup).

## 6. Panel persetujuan cepat (BUKAN auto-approve)

- Penempatan: tanpa tombol baru. Tombol **Tugas** membuka panel yang
  sama; bagian **Menunggu persetujuan** paling atas (kartu per
  permintaan: nama slot, ringkasan isi, tombol ✓ Setujui / ✕ Tolak /
  Buka slot), daftar tugas di bawahnya. Lencana angka pada tombol
  Tugas bila ada yang menunggu. Tidak ada setujui-semua.
- Alur: proses slot membaca kartu persetujuan dari halamannya sendiri
  (baca-saja, ringkasan teks kartu) dan menulisnya untuk dashboard.
  Setujui/Tolak dari dashboard diteruskan ke proses slot itu, yang
  mencocokkan kartu yang sama persis (awal ringkasan) sebelum
  menekan; kartu hilang/berubah/ambigu = tidak ada yang ditekan dan
  dashboard menerima pesan jujurnya. Permintaan basi >2 menit tidak
  dijalankan.
- Kartu tanpa ringkasan terbaca tidak ditampilkan sebagai bisa
  disetujui (tidak ada Setujui buta).
- Batas: slot tidur kartunya tidak terbaca sampai dibuka; panel
  menandai "slot tidur — buka untuk memeriksa" dan hanya menawarkan
  Buka slot. Keberhasilan klik bergantung struktur halaman muse.ai;
  belum terbukti di HP asli.

## 7. Logo baru

- Konsep: huruf **M** krem membulat di latar **plum tua** tenang,
  tiga titik kecil di atasnya (rose, rose pucat, indigo lembut)
  mewakili slot multi-akun. Selaras palet dashboard rose elegan,
  terbaca di ukuran kecil, tanpa gradasi ramai.
- Aset: adaptive icon vektor (foreground XML + background plum) dan
  PNG semua densitas mdpi–xxxhdpi termasuk round. Ikon lama
  (M gradasi teal-ungu-coral di navy) diganti seluruhnya.

## 8. Ringan, pindah slot tidak ngelag

Penyebab lag yang ditemukan dari kode dan perbaikannya:

- Probe teks halaman (kuota/tugas) berat dan jalan tiap menit + tiap
  halaman selesai: kini dibatasi 5 menit sekali, ditunda 3 detik
  setelah halaman selesai, dipaksa hanya saat slot ditinggalkan atau
  tombol Segarkan kuota ditekan.
- Dashboard membaca file keadaan + decode avatar berulang tiap kartu
  digambar: kini snapshot sekali per gambar ulang + cache bitmap
  avatar.
- Semua slot tidur sama rata 5 menit: kini **keep-alive terbatas** —
  3 slot terakhir dibuka hangat 15 menit, slot lain 5 menit. Batas
  jumlah + waktu jelas supaya RAM moto g67 Power tidak habis dan
  aplikasi tidak dibunuh sistem. Isolasi slot tidak berubah.
- Cache WebView LOAD_DEFAULT ditegaskan; transisi pindah slot tanpa
  animasi berlebih.
- Strip SESI aktif/tidur membaca proses yang benar-benar hidup.

Batas jujur: kecepatan pindah slot di HP asli belum terukur dari sini.
Slot hangat harus terasa langsung; slot lama tidak dibuka wajar
memuat sebentar karena prosesnya memang ditidurkan demi RAM.

## Cara Seed menguji

1. Pasang menimpa, jangan uninstall.
2. Kuota: buka satu slot → Settings → General → Usage sebentar →
   dashboard; kuota terbaca + grafik kecil muncul setelah beberapa
   kali terbaca. Tombol ↻ Segarkan kuota untuk slot yang hidup.
3. Peringatan: saklar 🔔 di dashboard; peringatan bunyi saat kuota
   slot di bawah 10% / login kedaluwarsa / tugas menunggu naik.
4. Urutan/filter: chip Semua/Sudah login/Belum login + tombol Urut.
5. Backup otomatis: tombol 🕐 → pilih folder → aktif; cek file
   bertanggal muncul (atau "Backup sekarang juga").
6. Persetujuan: saat ada tugas menunggu, tombol Tugas berangka;
   buka panelnya, baca ringkasan, Setujui/Tolak dari sana.
7. Logo: lihat ikon baru di layar utama.
8. Ringan: pindah bolak-balik 3 slot yang sering dipakai — harus
   terasa langsung; slot lama tidak dibuka wajar memuat sebentar.

## 9. Tombol Tempel diperbaiki

Penyebab tidak aktif yang ditemukan:

- Screenshot HP sering memberi URI clipboard yang `getType()`-nya
  null padahal deskripsi clipboard menyatakan `image/png`; versi lama
  menolaknya sebagai "bukan gambar".
- Suntikan lama hanya mengandalkan event paste sintetis, yang sering
  diabaikan halaman modern karena `clipboardData`-nya tidak bisa
  diatur.

Perbaikan: mime jatuh ke deskripsi clipboard; URI dari intent
clipboard ikut dibaca; gambar >12 MB diperkecil jadi JPEG (maks
2048px) bukan ditolak; suntikan mencoba input file lampiran gambar
dulu, baru event paste; clipboard kosong/bukan gambar dan izin baca
ditolak masing-masing punya pesan jelas. Clipboard tetap hanya
dibaca saat tombol ditekan, gambar tidak disimpan aplikasi.

Cara menguji: salin/screenshot gambar → buka slot → tekan
**📋 Tempel** → gambar muncul sebagai lampiran di kotak chat → kirim.
Bila clipboard kosong, muncul pesan "Clipboard tidak berisi gambar".

## 10. Bilah atas slot elegan

- Latar rose sangat pucat (tema terang) / plum gelap (tema Gelap),
  strip warna slot tetap tipis di atasnya.
- Semua tombol pil membulat seragam: Tempel rose tua, Akun dan
  fullscreen pil putih/gelap, grup zoom menyatu satu pil
  (− persen +), Muse pil plum. Nama slot satu baris + titik warna.
- Bar unduhan kartu lembut membulat; tombol Balik ke Muse pil rose.
- Semua fungsi dan ID lama tetap ada, tidak ada yang dikurangi.

## 11. Nama aplikasi: Multy Seed

Nama tampil diganti jadi **Multy Seed** (label layar utama, judul
dashboard, layar kunci, teks dialog). Yang TIDAK berubah:
applicationId/package, nama repo, tanda tangan — update menimpa dan
data slot tetap aman. Backup baru menulis nama Multy Seed; backup
lama bernama Muse Multi HP tetap bisa dipulihkan. Nama file APK
release masih pola workflow lama (Muse-Multi-HP-x.y.z.apk) kecuali
diubah saat release; usulan nama baru: Multy-Seed-0.17.0.apk.
Logo final menunggu pilihan Seed dari 8 pilihan; ikon plum di atas
adalah keadaan sementara sampai pilihan datang.
