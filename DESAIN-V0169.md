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

## Bug kedua: unduhan terpicu lagi saat masuk slot

Laporan Seed: setelah unduhan selesai, keluar slot lalu masuk lagi
memicu unduhan yang sama.

Penyebab pasti dari kode: klik tautan unduh membuat WebView
menavigasi ke URL file, dan `doUpdateVisitedHistory` menyimpan URL
itu sebagai halaman terakhir slot. Saat slot dibuka lagi (proses
dibuat ulang setelah tidur hemat RAM), halaman terakhir dimuat —
URL file — sehingga DownloadListener terpicu lagi tanpa klik baru.

Perbaikan:
- URL unduhan (blob:/data:, ekstensi file, jalur /download) tidak
  pernah diingat sebagai halaman terakhir; halaman sebelum unduh
  tetap jadi halaman terakhir.
- Halaman terakhir simpanan versi lama yang berupa URL unduhan
  diganti home saat slot dibuka, tidak dimuat.
- Penjaga dedupe: unduhan kunci sama (URL, atau nama file untuk
  blob) yang terpicu ulang dalam 15 detik ditolak; unduh ulang
  sengaja setelah jeda wajar tetap boleh. Unit test baru untuk
  penjaga ini.

Cara tes: unduh satu file sampai selesai, keluar slot, tunggu/
tutup aplikasi, masuk slot yang sama — tidak ada unduhan baru, dan
halaman chat terakhir yang tampil.

## Warna dashboard lebih elegan

Laporan Seed: susunan sudah lumayan rapi, warnanya kurang elegan.
Palet tema pink bawaan ditenangkan tanpa mengubah susunan:
latar rose pucat nyaris putih kemerahan, kartu nyaris putih
bergaris rose halus, aksen utama rose tua tenang (bukan magenta
terang), teks arang hangat + abu-abu hangat, tombol Diskusi
Discord jadi indigo lembut sekeluarga, dock dan strip SESI
selaras. Indikator login hijau tetap. Tema Gelap tidak berubah;
tema Terang/gambar sendiri memakai kartu/aksen yang sama seperti
sebelumnya, kini dengan palet lebih tenang.

## Bug ketiga: tahan kartu slot kadang tidak memunculkan menu

Penyebab pasti: `ItemTouchHelper.SimpleCallback` secara bawaan
memulai drag geser-urutan saat tahan lama di mana pun pada kartu
(`isLongPressDragEnabled` bawaan true), merebut gestur dari menu
tahan-lama — kadang menu menang, kadang drag yang menang.

Perbaikan: drag tahan-lama dimatikan (geser urutan tetap lewat
pegangan ≡), dan listener klik + tahan-lama dipasang di seluruh
permukaan kartu termasuk avatar/nama/status/panah, jadi tahan di
mana pun selalu memunculkan menu pilihan. Klik biasa tetap
membuka slot.
