# v0.19.1 — status bar terbaca di semua tema

Laporan Zeed (tangkapan layar v0.19.0, Ungu Senja gelap): jam dan ikon
status bar putih di atas latar terang, nyaris tidak terbaca, padahal
bilah atas slot ungu pekat dan latar chat lavender sudah benar.

## Akar masalah

- targetSdk 35 memaksa edge-to-edge: `statusBarColor` diabaikan sistem,
  yang terlihat di belakang status bar adalah latar jendela/decor/root.
- Root slot (`space_root`) tidak punya latar; padding inset di atasnya
  menampilkan `windowBackground` terang bawaan tema XML.
- Ikon dipilih dari bendera gelap tema (`lightIcons = !dark`), jadi
  tema gelap = ikon putih — di atas latar terang itu kontrasnya
  sekitar 1,1:1.

## Perbaikan

- `SystemBars.paint(activity, color)` kini mewarnai status bar,
  navigation bar, latar jendela, dan decor sewarna `color`, lalu
  memilih ikon hitam/putih dari kontras WCAG terukur terhadap warna
  itu (`SystemBarLogic`), bukan dari bendera tema.
- Root slot ikut diwarnai `bgStops[0]` varian tampil.
- Semua layar memakai jalur yang sama: dashboard dan slot
  `bgStops[0]`, diskusi `deep`, layar kunci gelapnya sendiri,
  pembuka tautan terangnya sendiri. Panel/dialog tampil di atas
  activity yang bar-nya sudah benar.
- Kontras ikon terpilih >= 4,5 untuk `bgStops[0]` dan `deep` kedelapan
  tema di varian terang maupun gelap, dikunci `SystemBarLogicTest`
  (termasuk kasus persis tangkapan layar Zeed: Ungu Senja gelap
  19,0:1).

## Batas

Belum teruji di HP Zeed. Warna persis area status bar mengikuti
varian tema yang tampil; bila ROM HP menggambar ulang bar sistem
dengan caranya sendiri, hasil akhir tetap keputusan HP itu.

## Tambahan Zeed: warna lebih kuat + view chat lapang

- Gradasi warnai chat diperkuat: warna chip/latar dicampur warna
  utama tema (terang 30%/18%, gelap 16%), tetap kontras >= 4,5
  terhadap teks asli Muse di semua tema, gelembung asli.
- Koreksi Zeed: bukan huruf dibesarkan membabi buta, melainkan
  view/tab chat yang diubah supaya lapang dan enak dibaca.
  Pilihan "Tampilan chat" di pemilih tema: Kecil/Normal/Besar/
  Sangat besar, bawaan Besar, tersimpan (file tema bersama
  `...|font115`, format lama terbaca sebagai Besar).
  Tiap pilihan mengatur sekaligus: skala tampilan halaman
  (initialScale 96–116%, mengalikan zoom slot), textZoom moderat
  (92–120), lebar gelembung (88–98% layar) dan jarak antar pesan
  (8–18px) lewat lapisan terukur tanpa pemilih kelas.
- Gelembung dikenali dari bentuk (lebar sebagian layar, sudut
  membulat, latar opak, berisi teks); kotak ketik, unsur
  fixed/sticky, dan wadah bersarang dilewati supaya kotak ketik
  dan tombol tetap terjangkau dan tidak terpotong. Gaya asli
  disimpan dan dipulihkan persis saat pilihan diganti.
