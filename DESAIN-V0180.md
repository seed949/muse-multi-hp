# v0.18.0 — Auto-approve aman (Percaya Terbatas)

Seed memilih "Gas buat auto-approve aman di Multy Seed" (25 Des 2026).
Ekstensi Chrome orang lain tidak bisa dipasang ke WebView Multy Seed;
fitur ini implementasi sendiri, konsepnya saja yang di-ATM.

## Design-it-twice

A. Baca data terstruktur privat halaman Muse (id persetujuan, jenis
   izin, host) lalu klik berdasarkan itu.
   - Ditolak: protokol privat tidak terdokumentasi, tidak bisa dites
     di sini, gampang pecah saat halaman berubah, dan membaca data
     halaman lebih dalam dari yang perlu.

B. Klasifikasi teks kartu yang sudah terbaca panel persetujuan cepat,
   fail-closed (DIPILIH):
   - Hanya dua jenis yang boleh: (1) buka/akses situs dengan domain
     yang terbaca persis, (2) aksi baca-saja (lihat/baca/daftar/cari/
     periksa) yang judul kartunya cocok persis dengan aturan.
   - Judul kartu mengandung kata terlarang (bayar, checkout, posting,
     kirim, publish, unggah, hapus, login, kode, izin, bagikan, ubah,
     buat, tulis, dll) = tidak pernah otomatis, apa pun aturannya.
   - Jenis tidak dikenal / kartu gabungan = menunggu manual.
   - Klik hanya tombol sekali (Allow once / Izinkan sekali / Allow /
     Izinkan / Setujui persis), tidak pernah Always allow, dan hanya
     bila di kartu yang sama ada tombol Tolak/Deny dan tepat satu
     tombol sekali. Ambigu = tidak klik.
   - Aturan hanya lahir dari kartu menunggu lewat tekanan eksplisit
     Seed di panel Tugas, terikat slot itu saja (chat tidak terbaca
     andal, jadi tidak diklaim). Bawaan mati; aktif 1 jam per slot;
     ada matikan-semua, aturan bisa dimati/dihapus satu-satu, log
     aktivitas bisa dilihat/dibersihkan.
   - Probe hanya dipercepat (5 detik, memakai loop yang sudah ada)
     saat slot itu sedang aktif; selain itu perilaku lama.
   - Anti klik ganda: id kartu yang sudah diklik ditahan cooldown,
     maksimal satu klik per pemeriksaan.

Batas jujur: teks kartu asli di HP Seed belum teruji; kartu yang
wording-nya tidak dikenali akan tetap menunggu manual (aman, tapi
mungkin perlu penyesuaian kata setelah vonis Seed). Slot harus hidup
(proses berjalan) supaya bisa mengklik; slot tidur tidak dibangunkan.
