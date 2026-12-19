# Desain v0.16.5 — rapikan bilah atas slot

## Masalah (screenshot Seed 19 Des 2026 22.12 WIB)
Separuh atas layar hijau kosong, toolbar melayang di tengah, tombol kanan
kepotong kosong, WebView cuma separuh bawah.

## Root cause
Bilah atas (`space_topbar`, latar = warna slot) adalah LinearLayout
horizontal `wrap_content` berisi judul `layout_weight=1` + 6 tombol
`wrap_content`. Sejak v0.16.4 menambah tombol −/persen/+ , total lebar
tombol melebihi lebar layar: kolom judul terjepit jadi beberapa dp,
teks nama slot membungkus huruf demi huruf ke bawah, dan tinggi bilah
menggelembung mengikuti tumpukan teks itu (±1/3 layar). Tombol terakhir
("Muse") terdorong keluar layar. Warna slot yang jadi latar bilah
membuat area kosong itu hijau polos raksasa.

## Design-it-twice
### A. Satu baris tetap 56dp (dipilih)
Strip aksen warna slot 4dp + bilah pink metalik setinggi tetap 56dp:
titik warna + nama slot maks 72dp satu baris (ellipsize), lalu semua
tombol `0dp + layout_weight` sehingga selalu muat di lebar berapa pun.
- WebView paling luas (bilah cuma 60dp total).
- Tidak bisa menggelembung lagi: tinggi dikunci, judul satu baris.
- Nama slot tetap terlihat (terpotong rapi kalau panjang).
- Tombol sedikit lebih sempit, tapi target ketuk tetap ≥40dp tinggi.

### B. Dua baris (judul 28dp + toolbar 44dp) — ditolak
Nama slot lega dan tombol longgar, tapi bilah 72dp+ mengurangi WebView
dan mengulang pola yang baru saja dikeluhkan Seed (layar sempit).

## Keputusan
A. Warna slot turun jadi strip 4dp + titik kecil; bilah kembali pink
metalik khas aplikasi; judul gelap satu baris; tombol berbobot.
Fungsi tidak berubah: Tempel, Akun, fullscreen, zoom −/persen/+,
Muse (home), pinch, per-slot zoom — semua listener sama.
Fullscreen juga menyembunyikan strip aksen.
