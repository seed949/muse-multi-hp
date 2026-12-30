# v0.19.6 — audit 7 sudut + dua perbaikan Peach (lokal, belum push)

Pemicu: perintah Zeed 30 Des 2026, audit minimal 7 kali beda
sudut sebelum submit, cacat diperbaiki, file lama dihapus
sesudah versi terbaru terbukti. Basis lokal v0.19.5
(versionCode 53); perbaikan ini v0.19.6 versionCode 54.
Tag remote terakhir v0.19.5, jadi dua perbaikan Peach Ndopok
(auto-approve push/merge + proxy slot berlogin) digabung ke
versi yang sama ini, bukan versi terpisah.
Belum di-push/di-release; tanda tangan Dorry tetap lewat
GitHub setelah Zeed menyetujui. Tidak ada fitur baru, folder
dan fitur lama tidak dibuang.

Audit 7 sudut:
1. Permintaan persis: dirapikan = folder, fitur tidak dibuang —
   inventaris folder/menu tidak berubah versi ini.
2. Sumber asli: DESAIN-V0194/V0195 + kode AutoApproveLogic,
   PageErrorLogic, SpaceActivity dibaca ulang.
3. Fungsi/alur tetangga: auto-approve garis merah, slot tidur,
   kuota, warna chat, cadangan, kunci slot, tautan luar —
   tiga lubang tersisa ditemukan (di bawah).
4. Angka/label jujur: pesan error menyebut sebab mungkin,
   tidak mengklaim pasti; tidak ada angka tampil baru.
5. Tampilan/kontras/bahasa: tidak ada layar baru; pesan
   Bahasa Indonesia manusia.
6. Keamanan/privasi: SSL selalu dibatalkan; auto-approve
   fail-closed. Catatan parkir: allowBackup="true" warisan
   lama tidak diubah sepihak karena bisa menghilangkan jalur
   pulih Zeed — keputusan Zeed, bukan diam-diam diubah.
7. Bukti QC/jalur kirim: unit test baru AuditV0196Test,
   test+lint+assemble lokal unsigned; rilis tetap GitHub.

Cacat tersisa yang dibenarkan:
- Auto-approve: domain asing dan situs asing bernama hanya
  dinilai dari headline kartu. Tujuan asing di rincian
  ("push ke github.com. Detail: mirror ke evil.example.com")
  lolos sebagai aksi akun boleh. Sekarang domain asing dan
  situs bernama dinilai dari seluruh ringkasan; sebaliknya
  domain boleh yang hanya disebut di rincian tidak lagi
  memberi izin (hanya headline yang memberi izin).
- Error SSL subresource (gambar/CDN rusak) menutupi halaman
  sehat dengan layar error slot. Sekarang tetap dibatalkan,
  tapi layar error hanya untuk halaman utamanya sendiri.
- Layar error slot tidak pulih bila halaman lain sesudahnya
  sukses dimuat, dan tawaran bersihkan cache terkunci selamanya
  di Activity yang sama sesudah halaman sehat lagi. Keduanya
  dibenarkan: sukses di URL lain membersihkan layar error,
  halaman sehat mereset tawaran.

Dua perbaikan Peach Ndopok (Zeed: gas sesuai Peach):
- Auto-approve push/commit/merge: "merge" ada di daftar tolak
  mutlak HARD_WRITE dan evaluate() menolak sebelum akun boleh
  dicek, jadi GitHub di daftar boleh tidak pernah sampai
  dinilai (push/commit sudah kata lunak). Sekarang akun boleh
  dinilai dulu; push/commit/merge akun boleh lolos. Force-push
  tetap manual, begitu juga garis merah lain: uang, Gmail/
  Shopee utama/Facebook, hapus, kirim/share, install, domain
  asing (termasuk di rincian), login Google/Apple/Microsoft.
  Merge akun tak dikenal tetap manual. Unit test:
  pushCommitMergeAllowedAccountFirst (push GitHub lolos,
  force-push manual, push tak dikenal manual/menunggu percaya).
- Proxy slot berlogin: ProxyConfig hanya membawa host:port;
  username/password dijawab onReceivedHttpAuthRequest dari
  simpanan terenkripsi slot itu. Handler itu sudah ada, tapi
  dua lubang membuatnya gagal: (1) dialog satu kolom alamat
  gabungan — format penyedia host:port:user:pass salah parse
  sehingga login tidak pernah tersimpan; (2) perbandingan host
  persis huruf — host berhuruf besar tidak pernah cocok.
  Sekarang dialog empat kolom terpisah host, username, port,
  password (jenis HTTP/HTTPS/SOCKS tetap pilihan supaya proxy
  SOCKS lama tidak berubah), data lama dipecah ke kolomnya,
  password lama tidak ditampilkan (kolom kosong + username sama
  = tetap dipakai, username ganti = password lama tidak ikut),
  port divalidasi 1–65535, isian salah dialog tetap terbuka
  dengan pesan jelas. Auth hanya dijawab untuk host proxy slot
  itu persis (ternormalisasi huruf/titik akhir), subdomain dan
  host lain dibatalkan, password tidak di-log. Unit test di
  SlotFeaturesTest (empat kolom, migrasi, auth hanya host proxy).

Batas: auto-approve kartu asli, warna chat, layar error,
tawaran cache, dan proxy berlogin nyata tetap hanya terbukti
di HP Zeed. Proxy SOCKS berlogin: tantangan loginnya bukan
HTTP auth, WebView Android tidak memberi jalur jawab kredensial
SOCKS lewat onReceivedHttpAuthRequest — jalur itu hanya untuk
proxy HTTP/HTTPS.
