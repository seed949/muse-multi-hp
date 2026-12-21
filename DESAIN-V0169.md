# v0.16.9 — Kuota terbaca dari format panel Usage

Laporan Seed 21 Des 2026: semua slot "Kuota: belum terbaca".

## Penyebab

1. Parser kuota hanya mengenali kata sebelum persen ("used 30%",
   "72% left"). Panel Usage muse.ai menulis persen sebelum kata:
   "5% used" dan "Weekly limit resets on Oct 5" — tidak pernah cocok.
2. Probe hanya membaca teks terlihat halaman chat. Angka kuota ada di
   dialog Settings, yang bisa tersembunyi di DOM.

## Perbaikan

- `QuotaLogic.parse` mengenali "(\d+)% used", "(\d+)% of ... weekly
  limit used", dan bahasa Indonesia "% terpakai/dipakai"
  (sisa = 100 − terpakai). Reset dikenali dari "resets on <tanggal>".
- Persen tanpa konteks kuota tetap ditolak; persen baterai/zoom/
  penyimpanan di dekat kata used/left juga ditolak. Unit test baru
  untuk format nyata, bahasa Indonesia, dan kasus negatif.
- Probe teks (baca-saja) kini menggabungkan teks terlihat, textContent
  dialog, dan aria-label soal usage/kuota, maks 30000 karakter.
  Tidak mengklik apa pun dan tidak membuka Settings sendiri.

## Cara tes

1. Pasang menimpa versi sebelumnya, jangan uninstall — login aman.
2. Buka satu slot, buka Settings → General → Usage sebentar,
   lalu kembali ke dashboard.
3. Slot itu harus menampilkan "Kuota sisa N% · resets on ...".

Jujur: tanpa membuka panel Usage, angka kuota memang tidak ada di
halaman chat, jadi slot yang belum pernah dibuka panelnya tetap
"belum terbaca" sampai panelnya terlihat sekali.
