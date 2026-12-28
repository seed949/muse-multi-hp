# v0.19.0 — Warnai chat benar-benar terlihat

Zeed memasang v0.18.9 dan melaporkan warnai chat tidak bisa
mengikuti tema: latar chat tetap putih polos, gradasi tema tidak
terlihat sama sekali. Blok ungu pekat v0.18.8 memang hilang,
tetapi lapisannya jadi tidak bekerja. Paket tetap
`com.dorry.multimuse`, nama Multy Seed, tidak ada fitur dibuang,
tidak ada izin baru, manifest dan workflow tidak diubah.

## 1. Akar masalah

v0.18.9 hanya memberi gradasi pada `html, body` dan membuat
`main` transparan. Halaman muse.ai adalah aplikasi SPA:
wadah aplikasi bersarang yang opak (putih di halaman terang)
menutupi seluruh layar di atas `body`, jadi gradasi di bawahnya
tidak pernah terlihat. Struktur asli muse.ai tidak bisa dibuka
dari mesin build, jadi perbaikan tidak menebak nama kelas.

## 2. Perbaikan: pendekatan terukur di halaman

Skrip lapisan (`ChatTint.kt`) sekarang mengukur halaman yang
sedang tampil:

- Wadah besar = menutupi minimal 50% lebar dan 40% tinggi
  layar, atau bilah tinggi minimal 80% tinggi layar.
- Dari wadah besar opak, warna latar terbesar diambil sebagai
  warna latar halaman; varian terang/gelap tema mengikuti
  warna itu.
- Hanya wadah besar yang latar opaknya sama/nyaris sama dengan
  warna latar halaman (selisih tiap kanal <= 28) yang dibuat
  transparan lewat gaya sebaris. Gradasi tema di `html, body`
  jadi terlihat.
- Gelembung pesan tidak disentuh: jauh lebih kecil dari ambang
  wadah besar dan warnanya beda dari latar halaman. Tidak ada
  pemilih kelas generik seperti v0.18.8, tidak ada warna teks,
  ikon, atau tata letak yang diubah.
- Gaya asli tiap wadah disimpan; mematikan saklar memulihkan
  persis tanpa muat ulang. Pengamat DOM memasang ulang lapisan
  saat SPA mengganti wadahnya.
- Gradasi varian terang diperkuat memakai warna chip tema
  supaya benar-benar terlihat di halaman terang; kontras teks
  gelap asli Muse tetap >= 4,5 di semua tema (unit test).

## 3. Bukti

- Simulasi struktur contoh wadah opak bersarang (root + inner
  putih layar penuh, bilah samping, gelembung abu, header
  gelap): ketiga wadah putih jadi transparan, gelembung dan
  header utuh.
- Unit test mengunci ambang ukuran/warna, pemulihan gaya,
  pengamat DOM, dan kontras gradasi.
- Build release, lint, dan unit test: lihat laporan rilis.

## 4. Batas jujur

Belum teruji di HP Zeed. Bila muse.ai memakai latar bergambar
atau wadah besar berwarna beda jauh dari latar halaman, lapisan
bisa tetap tidak terlihat; yang dijamin, blok pekat v0.18.8
tidak terulang karena tidak ada pemilih yang menyentuh wadah
teks. APK lokal belum bertanda tangan; tanda tangan Dorry tetap
lewat GitHub setelah Zeed menyetujui push + release.
