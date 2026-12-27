# v0.18.9 — Warnai chat dipersempit (perbaikan blok ungu)

Zeed memasang v0.18.8, menyalakan "Warnai chat mengikuti tema"
dengan tema Ungu Senja, dan tangkapan layarnya menunjukkan cacat
nyata: hampir semua blok teks chat jadi kotak ungu pekat seperti
teks terpilih, gelembung kehilangan bentuk, bilah samping dan ikon
ikut terwarnai blok, teks sebagian sulit dibaca. Paket tetap
`com.dorry.multimuse`, nama Multy Seed, tidak ada fitur dibuang,
tidak ada izin baru, manifest dan workflow tidak diubah.

## 1. Akar masalah

Pemilih CSS v0.18.8 terlalu luas:

- `[class*="primary"]` mengenai kelas utilitas halaman Muse
  (mis. kelas teks/latar "primary") di seluruh halaman, bukan
  hanya tombol utama — inilah blok ungu pekat gradasi primary.
- `[class*="message"]`, `[class*="bubble"]`, `article`, dan
  `[data-message-author-role]` mengenai wadah teks bersarang:
  tiap lapisan wadah diberi latar sendiri, jadi blok bertumpuk dan
  gelembung kehilangan bentuk.
- Warna teks dipaksa mengikuti tema aplikasi, padahal halaman
  Muse Zeed sedang terang sementara tema Ungu Senja gelap —
  teks terang di atas permukaan terang sulit dibaca.
- `::selection` ikut diwarnai, memperkuat kesan "teks terpilih".

## 2. Perbaikan: latar + aksen saja

Lapisan dipersempit drastis (`ChatTint.kt`), daftar putih pemilih
yang dikunci unit test:

- `html, body` — latar halaman gradasi tema.
- `main, [role="main"]` — permukaan besar dibuat transparan
  supaya gradasi terlihat, tanpa menyentuh wadah di dalamnya.
- `textarea:focus`, `input[type="text"]:focus`,
  `[contenteditable="true"]:focus` — hanya aksen garis fokus
  (`border-color`/`outline-color`).

Tidak ada lagi: pemilih kelas/atribut pesan, warna teks, latar
gelembung, `::selection`. Gelembung pesan, wadah teks, bilah
samping, dan ikon tetap asli Muse persis, jadi keterbacaan dan
tata letak tidak bisa dirusak lapisan ini. Bila struktur Muse
tidak punya `main`, yang berubah hanya latar halaman.

Varian terang/gelap kini mengikuti halaman Muse yang sedang
tampil, dideteksi skrip dari warna latar halaman (penanda lama
dicabut dulu sebelum mengukur, jadi lapisan sendiri tidak
mengacaukan deteksi), cadangan `prefers-color-scheme`. Tema
aplikasi gelap di atas halaman Muse terang memakai varian terang
tema yang sama — kasus persis tangkapan layar Zeed.

Keterangan di pemilih tema diperbarui jujur: hanya latar halaman
dan aksen garis kotak ketik; gelembung dan teks tetap asli Muse.

## 3. Bukti dan batas

- `versionName 0.18.9`, `versionCode 47`.
- `ChatTintTest` diperbarui (8 test): daftar putih pemilih persis,
  tidak ada pemilih pesan/gelembung/primary/selection/bilah
  samping, tidak ada warna teks, background hanya gradasi latar +
  transparan permukaan besar, teks asli gelap/terang kontras
  >= 4,5 di atas gradasi varian yang cocok untuk 8 tema, skrip
  memilih varian dari latar halaman dan terjaga host/struktur,
  cabut hanya penanda sendiri, gerbang host, saklar bawaan mati.
  Struktur contoh bersarang seperti tangkapan layar
  (`main > div.message > div.bubble > p`, `aside > button.primary`)
  tidak bisa mengenai pemilih mana pun selain `main` itu sendiri.
- Pratinjau sebelum/sesudah: `preview/pratinjau-v0.18.9-sebelum-sesudah.png`
  (render mock struktur contoh, bukan tangkapan layar HP).
- Build release lokal + lint + unit test: lihat laporan rilis.
  APK lokal tidak bertanda tangan; tanda tangan Dorry tetap lewat
  GitHub setelah Zeed menyetujui push dan release.
- Belum diuji di HP Zeed: seberapa terlihat gradasi latar di
  halaman Muse asli bergantung permukaan `main` Muse; yang
  dijamin lapisan ini tidak lagi mewarnai blok teks. Matikan
  saklar untuk kembali persis asli.
