# Muse Multi HP v0.15 — 9 fitur (18 Des 2026)

## Design-it-twice (ringkas)
Alternatif A: gabung semua slot jadi satu proses + WebView Profile (seperti
muse-launcher). Ditolak: membongkar isolasi proses yang sudah terbukti,
login lama berisiko hilang, perubahan besar.
Alternatif B (dipilih): pertahankan 1 slot = 1 proses. Proxy dipasang di
proses slot itu saja (ProxyController berlaku per proses), status login
dicek di proses slot (hanya nama cookie sesi, nilainya tidak dibaca/disimpan)
lalu ditulis sebagai tanda kecil ke file bersama yang dibaca dashboard.
Komunikasi antar-proses lewat file atomik di filesDir/shared, bukan
SharedPreferences (cache per proses bisa basi).

## Batas yang dijaga
- Tanpa auto-approve, tanpa pindah akun otomatis.
- Sandi proxy terenkripsi Android Keystore (AES/GCM), tidak ikut backup
  kecuali Seed mencentang sendiri (dengan peringatan).
- Backup tetap metadata saja: tanpa cookie/token/sesi.
- Slot tidur: proses slot yang di latar >5 menit dimatikan setelah cookie
  di-flush; login tetap, halaman terakhir dipulihkan saat dibuka lagi.
  Akibat jujur: notifikasi lokal slot itu berhenti sampai dibuka lagi.
