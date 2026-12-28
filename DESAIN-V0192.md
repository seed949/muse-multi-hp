# v0.19.2 — warnai chat tidak pudar lagi

Laporan Zeed (tangkapan layar v0.19.1, Merah Rubi terang): status bar
sudah terbaca dan view chat lapang, tetapi warna latar chat pudar —
merah muda pucat, tema terasa washed out.

## Akar masalah

Campuran warna utama tema di gradasi v0.19.1 masih kecil: terang
30%/18%, gelap 16%. Hasilnya pastel; kejenuhan HSV rata-rata hentian
terang hanya 0,13–0,27 di kedelapan tema.

## Perbaikan

- Campuran warna utama dinaikkan jauh: terang 60%/45%, gelap 45%
  (`ChatTint.gradientStops`). Kejenuhan HSV rata-rata hentian terang
  naik ke 0,29–0,45 (Merah Rubi 0,45), gelap >= 0,70.
- Batasnya tetap kontras teks asli Muse >= 4,5 di semua tema dan
  varian (terendah Merah Rubi terang 4,56; Ungu Senja terang 4,79),
  dikunci unit test baru `gradientSaturationNotWashedOut` beserta
  ambang kejenuhan supaya tidak kembali pudar.
- Gelembung, teks, bilah samping, dan ikon tetap asli Muse; lapisan
  tetap hanya latar halaman + aksen garis fokus, saklar bawaan mati,
  varian terang/gelap mengikuti halaman yang tampil.
- Pratinjau mock `preview/pratinjau-v0.19.2.png` dinilai sendiri:
  Merah Rubi kini merah hidup, bukan merah muda pucat, teks terbaca.

## Batas

Belum teruji di HP Zeed. Kekuatan warna persis di halaman Muse asli
baru terbukti di perangkatnya; yang dijamin terukur adalah kejenuhan
dan kontras hentian gradasinya. APK lokal belum bertanda tangan,
tidak bisa menimpa instalasi Dorry; tanda tangan tetap lewat GitHub
setelah Zeed menyetujui push + release.
