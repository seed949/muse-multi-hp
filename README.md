# muse-multi-hp
Muse Multi HP — multi-akun WebView untuk muse.ai

v0.18.3 (25 Des 2026): dashboard dirapikan biar enak dipandang (DESAIN-V0183.md) — wallpaper diredupkan + lapisan nyaris pekat, kartu solid, jarak konsisten, teks slot dua baris tidak terpotong, tombol satu bahasa warna rose-gold, bilah slot lebih tenang. Fungsi tidak diubah.

v0.18.2 (25 Des 2026): auto-approve saringan aturan Seed (DESAIN-V0182.md) — hanya sepele; uang/rugi dan Gmail/Shopee utama/Facebook/pencairan tidak pernah otomatis; upload/komen/login boleh untuk Low Budget, Multy 01, TikTok @seed10270, TikTok @jeruk.peres44, ZoyaLink, Agensi, GitHub; situs/aksi baru menunggu aturan percaya Seed; hanya Allow sekali; saklar hidup/mati + laporan aktivitas di panel Tugas.

Fase 0 LOLOS (2026-12-03): login muse.ai berhasil di WebView + sesi bertahan setelah tutup-buka.
Fase 1: MVP — 5 Space terisolasi (tiap Space proses Android sendiri + folder data WebView sendiri, login tidak bocor antar Space).
6 Tab (v0.11.0): 6 tab (5 panel Muse dengan login terpisah + Claude, tanpa Gemini), tiap panel proses terisolasi sendiri, kirim ke semua + minta dikoreksi + mode estafet (maks 3 ronde) + ganti nama panel (tekan lama tab).
v0.12.0–v0.12.1: layar grup satu layar (6 WebView tersembunyi, 1 proses) — GAGAL di tes live 8 Des 2026 (kotak chat tidak ketemu, tidak ada balasan worker) — DIHAPUS.
v0.13.0-tabs: KEMBALI ke 6 tab v0.11.1 (basis kode v0.11.1 + migrasi login dari folder bersama v0.12.x, TabLoginMigration).
v0.13.1-tabs: HAPUS total tulisan "Ruangan Diskusi" dari layar (Seed, 8 Des 09:28 WIB) — tombol dashboard + judul layar kini "6 Tab".


v0.14.0-elegan (16 Des 2026): dashboard premium (kartu membulat, bayangan lembut, pink aksen, tipografi besar), dock melayang pindah slot, ringkasan sesi (slot terisi + terakhir dibuka, bukan klaim login), tema Pink/Gelap/Terang/gambar sendiri tersimpan, tombol Diskusi membuka Discord (aplikasi bila terpasang, browser bila tidak) tanpa token bot. Pilih banyak file unggahan WebView sudah ada sejak Fase 2 (mengikuti mode situs). Tanpa auto-approve, tanpa simpan sandi, tanpa VPN/proxy.

v0.15.0-sembilan-fitur (18 Des 2026): 9 fitur dari perbandingan muse-launcher, dibangun di arsitektur sendiri (1 slot = 1 proses): proxy per slot terenkripsi Keystore + tes proxy, status login per slot (hanya nama cookie sesi), cari nama/label, geser urutan slot, avatar gambar + ikon layar utama per slot, unduhan rapi (galeri/video/Download atau folder pilihan, bar kemajuan, batal, blob/data), tombol melayang Balik ke Muse, tema Gelap nyambung ke halaman, slot tidur hemat RAM setelah 5 menit di latar, backup v2 (label+urutan; proxy hanya bila Seed mencentang). Tanpa auto-approve, tanpa pindah akun otomatis.
v0.15.1-ip-keluar (18 Des 2026): Tes proxy menampilkan IP keluar (api.ipify.org lewat proxy yang sama, gagal ambil IP tidak menggagalkan tes); status bar ikon gelap di tema terang / terang di tema gelap + WindowInsets (dock tidak ketutup navigation bar, konten tidak ketutup status bar); ikon dock mengecil supaya semua muat selebar layar; baris tombol dashboard teks muat satu baris; UI pink metalik (gradasi kilap logam di latar, kartu, tombol utama, dock, ikon slot; teks tetap kontras); tombol 📋 Tempel di slot menempel gambar clipboard ke kotak chat muse.ai (clipboard hanya dibaca saat tombol ditekan, gambar tidak disimpan).

v0.17.3-mewah (25 Des 2026): tampilan rose-gold mewah atas permintaan Seed — gradasi latar terang/gelap plum, kartu radius besar berbayangan lembut bergaris emas tipis, judul dashboard 29sp, kartu slot lebih lega, panel dialog bergaris emas, animasi Menu lebih halus. Fungsi tidak diubah. Lihat DESAIN-V0173.md.
