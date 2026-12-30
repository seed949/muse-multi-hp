# v0.19.4 — audit ulang proyek jadi (lokal, belum push)

Basis remote tercek 30 Des 2026: release/tag terakhir v0.19.3
(seed949/muse-multi-hp), jadi perbaikan ini v0.19.4 versionCode 52.
Belum di-push/di-release; tanda tangan Dorry tetap lewat GitHub
setelah Zeed menyetujui.

Temuan + perbaikan:
- Ringkasan kartu persetujuan dipotong 240 huruf sebelum saringan,
  padahal probe DOM mengambil 400: garis merah di rincian sesudah
  240 huruf bisa lolos. Batas disamakan 400.
- Domain asing yang disebut di kartu tidak lagi kalah oleh penanda
  akun boleh yang sekadar disebut ("upload ke evil.com untuk
  github" bukan aksi GitHub). Situs asing bernama tanpa domain
  (Tokopedia, Discord, Google, dll) tidak mewarisi izin slot akun
  boleh; tetap menunggu aturan percaya.
- Masuk lewat Google/Apple/Microsoft selalu manual (bisa berarti
  akun utama/Gmail). Kata uang/rugi ditambah: subscription,
  langganan, donasi, kartu kredit/debit, wipe/erase, revoke,
  unlink, permanently, tidak dapat dibatalkan, DM/telepon manual.
- Jatah penundaan tidur slot (12x) tidak lagi habis selamanya:
  direset saat slot dibuka lagi dan saat kartu menunggu habis.
- Kuota: persen desimal hasil deserialize divalidasi 0..100
  berhingga; reset zona offset bermenit (UTC+5:30) dikonversi
  benar ke WIB; jam tidak valid dibiarkan apa adanya.
- Cadangan: jaring pengaman before-restore tidak lagi menyimpan
  sandi proxy polos; tulis backup memakai mode "wt" supaya sisa
  file lama tidak tertinggal; pulihkan cadangan otomatis dibatasi
  2 MB seperti jalur manual.
- Warna chat: ganti terang/gelap halaman (class/style/data-theme
  html/body) memulihkan wadah dan mengukur ulang warna dasar,
  tidak memakai warna dasar basi.

Batas: auto-approve kartu asli, warna chat, dan status bar tetap
hanya terbukti di HP Zeed.
