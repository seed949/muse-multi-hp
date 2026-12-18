# Muse Multi HP v0.15.1 — IP keluar + insets (18 Des 2026)

## 1. Tes proxy menampilkan IP keluar
Design-it-twice:
- Alternatif A (dipilih): setelah CONNECT ke muse.ai berhasil, ambil IP
  keluar dari api.ipify.org LEWAT proxy yang sama (CONNECT tunnel + TLS
  untuk HTTP, jalur SOCKS untuk SOCKS). Gagal ambil IP = tes tetap
  berhasil, tulisan "IP keluar tidak terdeteksi". Tanpa data akun.
- Alternatif B (ditolak): tampilkan juga IP tanpa proxy sebagai
  pembanding. Ditolak: dua permintaan, pesan panjang membingungkan,
  dan IP asli tidak perlu ditampilkan/dikirim ke layanan echo.
- Alternatif C (ditolak): jadikan permintaan IP sebagai tesnya sendiri
  (tanpa CONNECT muse.ai). Ditolak: layanan echo mati = proxy yang
  sehat ikut dinyatakan gagal.

Logika murni (parse IP + format pesan) di ExitIpLogic, diuji unit.
Jaringan di ProxyTester saja.

## 2. Status bar + dock tertutup (laporan Seed 18 Des)
Penyebab: targetSdk 35 = edge-to-edge dipaksa Android 15; layout lama
mengandalkan fitsSystemWindows + margin tetap 18dp, jadi dock masuk ke
area navigation bar. Tema Theme.Material (gelap) membuat ikon status
bar putih di latar pink dashboard = sinyal/jam/baterai tidak kelihatan.
Perbaikan satu paket:
- Tema aplikasi sendiri: status bar + navigation bar terang, ikon gelap
  (windowLightStatusBar/NavigationBar), warna pink muda aplikasi.
- WindowInsets listener di dashboard: padding atas konten = 18dp +
  tinggi status bar, padding bawah konten = 104dp + navigation bar,
  margin bawah dock = 18dp + navigation bar.
- Layar slot: padding atas = status bar, padding bawah = navigation
  bar, tombol "Balik ke Muse" margin bawah ikut navigation bar.
