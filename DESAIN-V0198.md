# v0.19.8 — diagnosis proxy persis, password sederhana (audit 7 sudut)

Pemicu: Zeed pasang v0.19.7, slot proxy masih "Ada masalah".
Jangan jawab sudah beres — audit mekanisme ujung ke ujung.

Dugaan diperiksa dari kode:
- Penerus tidak terpasang untuk slot yang sudah berjalan sebelum
  update: DITOLAK sebagai sebab utama (install menimpa membunuh
  proses aplikasi), tapi lubang nyata ditemukan: onResume hanya
  memasang ulang bila konfigurasi berubah — penerus yang mati
  (server socket tertutup) meninggalkan aturan ProxyController
  menunjuk port mati tanpa sebab terlihat. Dibenarkan: pasang
  ulang bila penerus tidak hidup; recreateWebView juga memasang
  ulang proxy sebelum muat.
- Password lama belum tersimpan: TIDAK TERBUKTI dari sini, tapi
  aplikasi dulu tidak bisa membedakannya di layar error.
  Sekarang diagnosis slot menyebutnya persis.
- muse.ai menolak IP keluar proxy: TIDAK TERBUKTI, dan Tes
  Proxy lama tidak bisa membuktikannya (hanya CONNECT TCP).
  Tes sekarang TLS + GET muse.ai dan melaporkan status HTTP
  (403 = IP ditolak) + IP keluar.
- WebSocket/API gagal lewat penerus: jalur penerus kini dites
  apa adanya dari Tes Proxy (penerus lokal -> upstream -> GET
  muse.ai), dan kegagalan tunnel dicatat target+sebabnya.
- DNS/IPv6: resolusi host proxy sama di dashboard dan slot;
  kegagalannya kini tercatat sebagai kegagalan terakhir.
- Lubang lain ditemukan: batas 32 tunnel bisa habis oleh
  koneksi berumur panjang (WebSocket/SSE) dan tunnel setengah
  mati menahan izin selamanya (soTimeout 0). Dinaikkan 128 +
  batas diam relay 5 menit.

Perbaikan:
1. ProxyForwarder mencatat tunnelsOk/tunnelsFailed/lastFailure
   (target + sebab, tanpa kredensial); 407 upstream disebut
   "login proxy ditolak proxy (407)", bukan 502 diam.
2. Dialog error muse.ai dan layar error jaringan menampilkan
   diagnosis slot: proxy, password tersimpan/belum, hitungan
   tunnel, kegagalan terakhir.
3. Tes Proxy: CONNECT + TLS GET muse.ai (status HTTP), IP
   keluar, dan untuk proxy berlogin tes lewat penerus lokal
   yang sama dengan slot.
4. Perintah Zeed: password proxy tidak dienkripsi. Disimpan
   sederhana di file privat aplikasi (proxy_<slot>.txt), dialog
   menampilkan terisi titik-titik + tombol Lihat/Sembunyi.
   File terenkripsi lama dimigrasi sekali. Tetap tidak di-log,
   hanya dikirim ke proxy slot itu.
5. Uji Rin ke-4: tombol Hapus password eksplisit; username
   dikosongkan selagi password tersimpan ditolak dengan
   petunjuk, password tidak lenyap karena kolom kosong.

Audit 7 sudut:
1. Permintaan persis: proxy empat kolom tetap, fitur tidak
   dibuang, folder/menu tidak berubah.
2. Sumber asli: laporan Zeed v0.19.7 masih error, kode
   ProxyForwarder/ProxyConfig/SpaceActivity/dialog dibaca ulang.
3. Alur tetangga: proxy tanpa login tetap langsung; matikan
   proxy membersihkan file baru+lama; backup/restore proxy
   tetap lewat serialize yang sama; auto-approve tidak disentuh.
4. Label jujur: sebab persis di dialog error dan Tes Proxy,
   status password terlihat di dialog.
5. Tampilan/bahasa: tombol Lihat/Hapus password bahasa manusia.
6. Keamanan: password sederhana atas perintah Zeed di file
   privat aplikasi; tidak di-log/ditampilkan di diagnosis;
   hanya ke proxy slot itu; auth challenge tetap host persis.
7. Bukti QC: test hapus eksplisit, diagnosis, catatan
   kegagalan penerus; test+lint+assemble lokal; rilis GitHub
   tanda tangan Dorry.

Batas jujur: sebab akhir slot Zeed baru terbukti dari diagnosis
di HP-nya (dialog error / Tes Proxy v0.19.8). Bila muse.ai
menolak IP keluar Altare itu, obatnya ganti server proxy,
bukan kode slot.
