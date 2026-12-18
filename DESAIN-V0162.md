# Desain v0.16.2 — unduhan lampiran video muse.ai masih gagal (18 Des 2026)

Bukti: screenshot Seed 12.29 WIB — di slot Muse, video lampiran Kasir
Samono 0:51; halaman menampilkan "Video diunduh", aplikasi menampilkan
"Unduhan gagal: jaringan tersendat, coba lagi sebentar".

## Systematic debugging

Pesan "jaringan tersendat" adalah `friendlyError(null)`, yang hanya
keluar dari tiga tempat: exception jaringan di jalur https, JS blob
yang melempar error (`DownloadBridge.failed` membuang pesan aslinya),
atau `finishBlob` tanpa file sementara. Kalau server menolak (403/404)
pesannya berbeda — jadi ini BUKAN penolakan server yang terbaca.

Jalur lampiran muse.ai: halaman mengambil file, membuat blob URL,
mengklik tautan unduh → `DownloadListener` menerima `blob:` → JS kita
`fetch(blob:)` lalu mengirim per potongan ke jembatan. Dua cacat nyata
di JS v0.16.1:

1. `var buf = new Uint8Array(await b.arrayBuffer())` memuat SELURUH
   video ke memori renderer (ditambah `r.blob()` sebelumnya), lalu
   string dibangun per karakter. Video 51 detik cukup besar untuk
   membuat renderer kehabisan memori / JS gagal di HP.
2. Halaman lazim `revokeObjectURL` segera setelah klik unduh (toast
   "Video diunduh" muncul saat itu juga). `fetch(blob:)` kita yang
   datang belakangan gagal karena URL sudah dicabut. Pesan error JS
   dibuang dan diganti "jaringan tersendat" — sebab asli tersembunyi.

Cacat jalur https (kalau lampiran disajikan sebagai URL https):
3. Header `Proxy-Authorization` manual dikirim juga untuk https —
   header itu terkirim ke server tujuan di dalam TLS (bocor kredensial
   proxy + bisa ditolak), padahal CONNECT ditangani Authenticator.
4. Authenticator menjawab tantangan Basic dari server tujuan juga —
   sandi proxy bisa bocor ke server yang meminta auth.
5. Cookie diambil sekali untuk URL awal dan dibuang saat redirect
   beda host; host tujuan yang punya cookie sendiri tidak pernah
   ditanya. Tanpa Referer halaman.
6. Percobaan ulang mulai dari nol; unduhan besar yang putus di tengah
   tidak pernah selesai di jaringan lambat.

## Design-it-twice

### Desain A — registry blob + slice + temp-resume (dipilih)
- Hook dipasang tiap `onPageFinished`: `createObjectURL` mencatat
  Blob di registry (maks 8), `revokeObjectURL` ditunda 120 detik.
  Unduhan membaca Blob dari registry; fetch hanya cadangan.
- Blob dibaca per potongan `Blob.slice().arrayBuffer()` 256 KB —
  memori tetap sebesar satu potongan.
- https: unduh ke file sementara, retry menyambung dengan `Range`
  (206 sambung, 200/416 tulis ulang), cookie ditanya per host tujuan,
  Referer halaman dikirim, header proxy hanya untuk http,
  Authenticator hanya menjawab tantangan PROXY.
- Semua pesan gagal menyebut sebab persis: kode HTTP, jenis
  exception, atau pesan error halaman (dibersihkan, maks 160 char).

### Desain B — shouldInterceptRequest menangkap lampiran (ditolak)
Mencegat semua request lampiran di WebViewClient dan menyimpan
responsnya. Ditolak: ikut mencegat streaming pemutaran video (Range
kecil-kecil), harus membedakan fetch unduh vs putar, risiko merusak
pemutaran dan login, dan blob dari halaman tetap tidak tertangkap.
Kompleksitas besar untuk masalah yang akarnya di JS kita sendiri.

## Batas jujur
Belum teruji di HP fisik Seed. Skenario uji ulang persis screenshot:
unduh video lampiran Muse yang sama. Kalau masih gagal, pesan barunya
menyebut sebab persisnya untuk diagnosis berikutnya.
