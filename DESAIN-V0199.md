# v0.19.9 — slot proxy masih "Ada masalah": diagnosis sampai ke Zeed (audit 7 sudut)

Pemicu: Zeed konfirmasi langsung 31 Des 21.57 WIB v0.19.8 slot
proxy masih "Ada masalah", belum jadi. Peach minta bukti:
onReceivedHttpAuthRequest kepanggil atau tidak, password
tersimpan dan terkirim atau tidak, penerus benar-benar dipakai.

Audit ujung ke ujung dari kode:
- Password tersimpan: dialog v0.19.8 menampilkannya (Peach:
  password kelihatan). Serialize/parse roundtrip benar.
- Password terkirim: penerus lokal mengirim Proxy-Authorization
  di depan saat CONNECT (unit test membuktikan header persis).
  onReceivedHttpAuthRequest tidak kepanggil di jalur penerus
  (penerus tidak pernah menantang 407 ke WebView) — sekarang
  dihitung dan ditampilkan di diagnosis, jadi terbukti di HP.
- Penerus dipakai slot: ProxyController diarahkan ke
  127.0.0.1 port penerus sebelum halaman pertama dimuat.

Cacat nyata ditemukan:
1. Dialog diagnosis error hanya dicek 2,5 detik sesudah halaman
   selesai. Layar "Ada masalah" muse.ai sering baru muncul
   sesudah API timeout belasan detik — cek itu melewatkannya,
   dialog diagnosis v0.19.8 tidak pernah tampil ke Zeed.
   Sekarang dicek 2,5/8/20/40 detik, sekali per episode error.
2. Balasan CONNECT 200 penerus membawa Content-Length: 0 —
   RFC 9110 melarang body sesudah 2xx CONNECT; Chromium bisa
   menafsirkannya sebagai body. Dihapus, Proxy-Connection
   keep-alive ditambah.
3. Sambungan ke proxy upstream hanya mencoba alamat pertama
   hasil resolusi. Host proxy ber-IPv6 di jaringan IPv6 rusak
   = semua tunnel gagal. Sekarang semua alamat dicoba.
4. Diagnosis tidak bisa membedakan tunnel terbuka tapi IP
   keluar ditolak muse.ai (byte turun nol) vs jalur sehat tapi
   sesi login ditolak IP baru/cache basi (byte mengalir).
   Sekarang byte naik/turun + tantangan auth dihitung dan
   sebabnya disebut persis, termasuk petunjuk login ulang
   slot lewat proxy bila jalur terbukti mengalir.
5. Proxy diganti selagi slot hidup: shell cache lama terpaku
   ke jaringan lama. Sekarang cache dibersihkan (login/cookie
   tidak dihapus) sebelum muat ulang.

Tes ujung ke ujung proxy sendiri: di VM ini TCP langsung
selain HTTPS dimatikan kebijakan jaringan, jadi rantai
curl -> penerus -> proxy berlogin -> muse.ai tidak bisa
dijalankan dari sini (502 dari penerus karena sambungan
upstream dicegat kebijakan, tercatat). Bukti yang jalan:
unit test penerus melawan proxy upstream palsu berlogin
(CONNECT + auth di depan + echo tunnel + byte terhitung +
407 tercatat tanpa membocorkan password), dan Tes Proxy
di HP Zeed yang menguji rantai asli ke muse.ai.

Audit 7 sudut:
1. Permintaan persis: proxy empat kolom tetap, fitur utuh.
2. Sumber asli: kode v0.19.8 dibaca ulang, laporan Zeed/Peach.
3. Alur tetangga: proxy tanpa login langsung, auto-approve
   tidak disentuh, dialog error hanya sekali per episode.
4. Label jujur: diagnosis menyebut byte, tantangan auth,
   kegagalan terakhir, dan petunjuk sesuai sebab.
5. Tampilan/bahasa: bahasa manusia, tanpa istilah mentah.
6. Keamanan: password tetap hanya ke proxy slot itu, tidak
   di diagnosis/log; auth handler tetap host persis.
7. Bukti QC: unit test baru balasan CONNECT + byte +
   diagnosis dua sebab; test+lint+assemble lokal; rilis
   GitHub tanda tangan Dorry.

Batas jujur: sebab akhir slot Zeed terbukti dari dialog
diagnosis v0.19.9 di HP-nya (tampil otomatis saat error)
atau hasil Tes Proxy. Bila byte mengalir tapi tetap error,
obatnya login ulang slot lewat proxy; bila byte turun nol
dan Tes Proxy 403, obatnya ganti server proxy.
