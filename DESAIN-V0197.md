# v0.19.7 — proxy berlogin lewat penerus lokal (audit 7 sudut)

Pemicu: cacat HP Zeed 31 Des 2026 pagi. Multy Seed v0.19.6,
slot bujel/mi.mc, dialog proxy empat kolom terisi host
sg-sgp06.altare.global username seed01 port 27411 password
kosong (lama). Zeed: "proxy jalan, tapi hasilnya kaya gini
kalo pake proxy" — slot menampilkan layar muse.ai
"Ada masalah" + Coba lagi, latar pink tema.

Audit akar:
- Tes Proxy jalan = ProxyTester mengirim Proxy-Authorization
  di depan saat CONNECT ke muse.ai:443, proxy Altare
  menerima. Proxy dan kredensial yang dites sehat.
- Di dalam slot, ProxyConfig hanya membawa host:port;
  kredensial dijawab onReceivedHttpAuthRequest saat tantangan
  407. Jalur itu tidak terbukti sampai ke proxy (untuk proxy
  HTTPS Chromium menjawab ERR_PROXY_AUTH_UNSUPPORTED tanpa
  memanggil handler). Shell muse.ai termuat (cache) dan tema
  pink menempel, lalu panggilan API mati -> "Ada masalah".
- Lubang kedua: dialog tidak membedakan password lama
  tersimpan vs memang belum ada (data lama hasil parse
  gabungan bisa username tanpa password), dan username tanpa
  password tersimpan diam-diam.

Perbaikan:
1. ProxyForwarder: penerus lokal 127.0.0.1 port acak di
   proses slot, hanya untuk proxy berusername. ProxyController
   diarahkan ke http://127.0.0.1:<port>. Penerus menerima
   CONNECT/HTTP dari WebView lalu membuka tunnel ke proxy
   upstream dengan login dikirim di depan — persis jalur Tes
   Proxy. HTTP, HTTPS (TLS ke proxy + verifikasi hostname),
   SOCKS5 (login user/pass), SOCKS4 didukung. Maks 32 tunnel,
   bind loopback saja, berhenti saat slot mati/proxy diganti,
   kredensial hanya ke upstream itu, tidak di-log. Gagal
   memulai penerus = toast jujur + proxy langsung seperti lama.
2. Dialog proxy menyebut status password jujur (tersimpan /
   belum tersimpan / belum ada login). fromFields menolak
   username dengan password efektif kosong.
3. onReceivedHttpAuthRequest tetap sebagai cadangan, tetap
   hanya host proxy persis.

Audit 7 sudut:
1. Permintaan persis: proxy empat kolom tetap, fitur tidak
   dibuang, folder/menu tidak berubah.
2. Sumber asli: tangkapan layar Zeed, kode SpaceActivity/
   SlotFeatures/ProxyTester dibaca ulang, dokumentasi
   ProxyConfig (format [scheme://]host[:port] tanpa
   kredensial).
3. Alur tetangga: proxy tanpa login tetap aturan langsung;
   proxy dimatikan membersihkan override + penerus berhenti;
   ganti proxy selagi slot hidup memulai penerus baru;
   unduhan slot tetap jalur SlotDownloader sendiri.
4. Label jujur: status password di dialog, toast gagal
   penerus, 502 bila upstream menolak (bukan halaman kosong).
5. Tampilan/bahasa: hanya teks dialog berubah, Indonesia.
6. Keamanan: loopback + port acak + batas tunnel; password
   hanya ke upstream; tidak di-log/ditampilkan.
7. Bukti QC: ProxyForwarderTest (CONNECT + auth di depan +
   echo tunnel, upstream 407 -> 502, parse target),
   SlotFeaturesTest (username tanpa password ditolak),
   test+lint+assemble lokal; rilis GitHub tanda tangan Dorry.

Batas jujur: bukti akhir tetap HP Zeed — slot bujel/mi.mc
lewat proxy Altare harus membuka muse.ai sampai chat, bukan
"Ada masalah". Bila muse.ai menolak IP keluar proxy itu
sendiri, penerus tidak bisa mengubahnya dan hasil Tes Proxy
(IP keluar) jadi pembeda.
