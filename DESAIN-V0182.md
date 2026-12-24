# v0.18.2 — Auto-approve saringan aturan Seed

Seed memerintahkan 25 Des 2026 05.32 WIB: "Ubah dulu seperti yang
kita bicarakan kemarin" — saringan v0.18.0 "Percaya Terbatas" yang
lebih ketat diganti persis aturan Seed 25 Des 01.25–01.27 WIB,
ditambah TikTok @jeruk.peres44 (05.33), penegasan Gmail/Shopee
utama/Facebook (05.34), dan GitHub boleh asal ada laporan
aktivitas (05.35). Acuan logika: ekstensi kita sendiri
auto-approve-seed/filter.js (tes 9/9), ditulis ulang versi Kotlin
dengan TDD. Tampilan mewah v0.18.1 tidak diubah.

## Aturan yang terpasang

- Hanya masalah sepele.
- TIDAK PERNAH otomatis: yang membuat Seed mengeluarkan uang
  (checkout/bayar/beli/deposit/top up/transfer/tagihan/saldo) dan
  yang membuat Seed rugi (hapus termasuk hapus repo, kata
  sandi/OTP, tarik dana/pencairan, data identitas/bank).
- Upload, komen, login, posting, buka/baca situs boleh untuk akun
  boleh: Low Budget, Multy 01, TikTok @seed10270, TikTok
  @jeruk.peres44, ZoyaLink, Agensi, GitHub.
- Akun pengecualian tetap minta izin Seed: Gmail, Shopee utama
  yang ada uangnya, Facebook utama (termasuk Meta/Instagram/
  Threads), email, akun pencairan.
- Situs/aksi baru berhenti menunggu Seed ("only what I trust"):
  hanya jalan bila Seed membuatnya jadi aturan percaya dari kartu
  yang menunggu, terikat slot itu. Tidak ada "Allow everything".
- Aksi tulis di luar daftar Seed (kirim pesan, bagikan, buat/ubah,
  gabung, unduh, jalankan perintah, ubah izin) tetap manual.
- Yang diklik hanya tombol Allow sekali, tidak pernah
  "Always allow". Saklar hidup/mati jelas di panel Tugas, bawaan
  mati. Batas 1 jam per slot v0.18.0 dicabut mengikuti aturan Seed.
- Laporan aktivitas lokal (apa + tanggal/jam + slot + hasil,
  200 terakhir) kelihatan di panel Tugas, bisa dibersihkan.
  Ini syarat GitHub boleh menurut Seed.
- Anti klik ganda dan gerbang origin https muse.ai tetap.

Batas jujur: teks kartu asli di HP Seed belum teruji; kartu yang
wording-nya tidak dikenali tetap menunggu manual (aman). Slot
harus hidup supaya bisa mengklik; slot tidur tidak dibangunkan.
