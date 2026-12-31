# v0.19.10 — slot proxy masih "Ada masalah": bukti sampai ke Zeed, satu ketuk kirim (audit 7 sudut)

Pemicu: Zeed 1 Jan 04.48 WIB v0.19.9 hasilnya sama, slot proxy
tidak bisa juga. Diagnosis dialog v0.19.9 tidak dilaporkan Zeed.

Audit dugaan (buktikan/tolak dari kode, bukan klaim beres):
- Password tidak terkirim: ditolak untuk jalur penerus (login di
  depan, unit test header persis). Tapi Tes Proxy lama punya
  jalur sendiri yang berbeda: SOCKS dites tanpa login, proxy
  HTTPS dites CONNECT polos tanpa TLS, alamat proxy hanya dicoba
  yang pertama — tes bisa merah/hijau tanpa membuktikan slot.
- muse.ai menolak IP keluar: belum terbukti/ditolak — Tes Proxy
  lama hanya status GET /, halaman tantangan Cloudflare bisa
  200. Sekarang isi halaman diklasifikasi (Cloudflare/Muse) dan
  kesimpulan menyebut IP keluarnya.
- Sesi login ditolak IP baru: belum terbukti — error API/console
  halaman dulu dibuang semua. Sekarang fetch/XHR >=400 dan
  console error dicatat (host+jalur tanpa query+status) dan
  ikut diagnosis.
- Penerus tidak dipakai: dulu tidak bisa dibuktikan (tidak
  dihitung). Sekarang accepted + tunnel muse.ai terpisah;
  accepted=0 disebut persis sebagai sebab.
- WebSocket gagal: dulu tidak dites. Sekarang probe upgrade
  WebSocket di rantai Tes Proxy; halaman sampai tapi WebSocket
  gagal disebut sebagai sebabnya.
- Dialog diagnosis tidak tampil: deteksi lama menolak teks
  halaman >300 karakter (navigasi ikut innerText). Sekarang
  frasa error + tidak ada kotak chat.

Perbaikan:
1. Tes Proxy rantai lengkap dua jalur (langsung ke proxy dan
   lewat penerus lokal slot) dengan mekanisme persis slot:
   tunnel CONNECT -> TLS terverifikasi -> GET / status+penanda
   isi -> probe WebSocket, plus IP keluar dan kesimpulan sebab.
   SOCKS berlogin dan proxy HTTPS kini dites benar.
2. Slot mencatat bukti: accepted, tunnel muse.ai, tujuan
   terakhir, HTTP error, subresource gagal, API fetch/XHR
   gagal, console error — semua dibersihkan (query/token dibuang).
3. Dialog error: tombol Salin diagnosis satu ketuk, tes rantai
   jalan otomatis dan hasilnya ditambahkan ke dialog yang sama,
   diagnosis disimpan per slot; dashboard dialog proxy punya
   Salin hasil tes + Salin diagnosis slot terakhir. Teks salinan
   tanpa username/password.
4. HTTP polos lewat penerus: Proxy-Connection close supaya
   permintaan kedua di sambungan yang sama tidak kehilangan
   login proxy (407 di tengah jalan).
5. Layar error jaringan: tombol Salin diagnosis.

Audit 7 sudut:
1. Permintaan persis: proxy empat kolom tetap, fitur utuh,
   password sederhana terlihat tetap (perintah Zeed).
2. Sumber asli: kode v0.19.9 dibaca ulang, laporan Zeed.
3. Alur tetangga: proxy tanpa login, auto-approve, unduhan,
   login Google tidak disentuh; pencatat API transparan
   (hasil fetch/XHR diteruskan apa adanya, teruji node).
4. Label jujur: kesimpulan hanya dari bukti tahapan; rantai
   sehat disebut sesi/cache, bukan diklaim slot beres.
5. Tampilan/bahasa: bahasa manusia, tombol salin jelas.
6. Keamanan: password hanya ke proxy slot itu, tidak di
   diagnosis/log/salinan; query URL dan token dibuang dari
   bukti halaman; probe tes tanpa cookie/login.
7. Bukti QC: unit test baru kesimpulan rantai, penanda
   Cloudflare, penerus tidak dipakai, sanitasi, deteksi layar
   error, statistik penerus; test+lint+assemble lokal; rilis
   GitHub tanda tangan Dorry sama.

Batas jujur: sebab akhir slot Zeed terbukti dari diagnosis
tersalin v0.19.10 (dialog otomatis + tes rantai di dalamnya)
atau Tes Proxy di dashboard. Bila IP keluar ditolak, obatnya
ganti server proxy; bila rantai sehat tapi slot error,
obatnya bersihkan cache lalu login ulang slot lewat proxy.
