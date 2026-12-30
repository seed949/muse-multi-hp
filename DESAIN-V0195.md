# v0.19.5 — slot error "Ada masalah" (lokal, belum push)

Pemicu: tangkapan layar Zeed 30 Des 2026 20.39 WIB, slot pearl
menampilkan "Ada masalah" + tombol "Coba lagi" di latar pink
tema; banyak slot error begitu.

Audit 7 sudut (aturan Zeed 30 Des 2026):
1. Permintaan persis: cari kenapa banyak slot error, bedakan
   error muse.ai vs cacat aplikasi, jangan hapus login.
2. Sumber asli: teks "Ada masalah/Coba lagi" tidak ada di kode
   aplikasi — itu layar error bawaan aplikasi web muse.ai.
   Halaman termuat dan JS jalan (lapisan warna tema terpasang
   di latar), lalu aplikasi web-nya gagal ambil data.
   Pemantau luar 30 Des: muse.ai hidup global (HTTP 200),
   bukan outage massal. Penyebab tersering di banyak slot
   sekaligus: bundle JS cache basi sesudah muse.ai berubah,
   sesi/API gagal, atau koneksi HP (ikon mode pesawat tampil
   di tangkapan layar, Wi-Fi menyala).
3. Fungsi/alur tetangga: suntikan CSS warna/view hanya gaya,
   try/catch, tidak bisa memicu error boundary muse.ai.
   Probe auto-approve/kuota baca-saja. Tidur slot flush cookie
   sebelum bunuh proses. Isolasi per proses + suffix data utuh.
4. Angka/label jujur: pesan error baru menyebut sebab yang
   mungkin, tidak mengklaim pasti, dan menegaskan login aman.
5. Tampilan/bahasa: dialog dan pesan Bahasa Indonesia manusia,
   tawaran hanya sekali per buka slot, syarat teks sangat
   pendek supaya percakapan tidak salah dikenali.
6. Keamanan/privasi: SSL selalu dibatalkan (tidak pernah
   diloloskan), bersihkan cache hanya cache WebView — cookie,
   login, dan data halaman tidak dihapus. Tidak ada data
   dikirim ke mana pun.
7. Bukti QC/jalur kirim: unit test logika baru, test+lint
   lokal; tanda tangan Dorry tetap lewat GitHub, belum push.

Cacat aplikasi yang dibenarkan:
- Error jaringan bingkai utama tidak ditangani (halaman error
  mentah WebView). Sekarang pesan manusia + muat ulang;
  subresource diabaikan; SSL dibatalkan dengan pesan jelas.
- Tidak ada jalan bersihkan cache slot tanpa hapus login.
  Layar error muse.ai kini dikenali dan ditawari
  "Bersihkan cache & muat ulang" sekali per buka slot.
- Cookie sesi hanya di-flush di jalur tidur; proses yang
  dimatikan sistem bisa menelan rotasi cookie terakhir.
  Sekarang flush juga tiap slot ditinggalkan (onPause).
- User-agent masih berpenanda "; wv" yang ditolak sebagian
  alur login Google; penanda dibuang (pelajaran Seed Browser
  v1.5.2).

Batas: akar pasti di HP Zeed hanya terbukti dari uji berurutan
(Coba lagi → bersihkan cache → periksa koneksi/proxy →
login ulang slot itu saja). Bila semua slot tetap error
sesudah cache bersih dan koneksi sehat, sebabnya di sisi
muse.ai/akun, bukan aplikasi ini.
