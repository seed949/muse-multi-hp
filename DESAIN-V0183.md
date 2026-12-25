# v0.18.3 — Dashboard dirapikan biar enak dipandang

Seed mengirim screenshot HP 25 Des 2026 07.38 WIB dan bilang
"Rapikan lah biar enak di pandang". Yang berantakan: wallpaper foto
orang tembus di belakang kartu kaca, kartu putih besar bertumpuk
rapat, teks slot terpotong "terakhi…", tombol filter dua baris
tidak rata, Tambah Space merah muda vs Diskusi Discord biru
bertabrakan, bilah slot bawah warna-warni ramai, jarak tidak
konsisten, hierarki judul lemah.

## Yang dirapikan (tampilan saja, fungsi tidak diubah)

- Wallpaper gambar sendiri diredupkan (alfa 0,4) + lapisan peredup
  nyaris pekat (alfa E8, LuxuryTheme.wallpaperScrim teruji unit):
  foto tinggal bayangan lembut, teks selalu terbaca. Kepala
  dashboard jadi kartu solid putih radius 20 garis emas tipis.
- Kartu slot solid radius 20, bayangan diturunkan (elevation 3),
  padding 16, jarak antar kartu 12 konsisten. Avatar 50dp.
- Teks slot dua baris pendek: baris 1 status • slot • label,
  baris 2 terakhir dibuka • kuota. Tidak ada lagi potongan
  "terakhi…" di tengah kata.
- Chip filter sama lebar (weight 1 semua), tinggi 40, radius 14,
  jarak 8 konsisten; baris urut/kuota sejajar.
- Tombol satu bahasa warna: Tambah Space rose utama, Diskusi
  Discord dan Menu netral kartu teks arang (biru dibuang, emoji
  💬 di tombol dibuang). Tinggi sama 54, radius 16.
- Bilah slot bawah lebih tenang: warna ikon dicampur 45% ke
  abu-plum (LuxuryTheme.calm teruji unit, identitas warna tetap),
  tombol Discord plum, latar dock lebih pekat.
- Jarak konsisten kelipatan 2/8/10/12/14/16; padding layar 16.
- Tema gelap ikut konsisten radiusnya; kartu gelap memakai
  gradasi plum + garis emas (Metallic.darkCard).

Fungsi tetap: 10 slot, proxy, VPN dalam aplikasi, auto-approve
aturan Seed v0.18.2, panel Tugas, kuota, backup. Larangan tetap:
tanpa broadcast, tanpa auto ganti akun, tanpa cookie import,
tanpa simpan sandi.

Batas jujur: belum teruji di HP Seed; preview adalah rancangan,
bukan screenshot HP.
