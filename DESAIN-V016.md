# Muse Multi HP v0.16.0 — 8 fitur (18 Des 2026)

Seed: "Tambahkan semuanya kecuali nomor 2" (broadcast DITOLAK, tidak dibuat).
Dilarang tetap: auto-approve, pindah akun otomatis, impor cookie.

## Design-it-twice per kelompok

### Kuota + panel tugas + badge (baca keadaan slot)
- A (dipilih): probe JS baca-saja di proses slot (yang sudah login) tiap
  cek berkala yang sudah ada; hasil ringkas (persen kuota, teks reset,
  hitungan tugas, unread) ditulis ke file bersama per slot; dashboard
  membaca file itu. Tidak terbaca = "belum terbaca", tidak mengarang.
- B (ditolak): dashboard membuka API muse.ai sendiri pakai cookie slot.
  Ditolak: cookie = kunci akun, tidak boleh dibaca/disimpan dashboard.
- C (ditolak): WebView tersembunyi di dashboard untuk tiap akun.
  Ditolak: dashboard tidak pernah membuat WebView (isolasi), RAM berat.

### Update dalam aplikasi
- A (dipilih): cek GitHub Releases repo sendiri, unduh APK, verifikasi
  sertifikat penandatangan APK unduhan SAMA dengan aplikasi terpasang,
  lalu Seed menekan Pasang (installer sistem). Tanpa pasang diam-diam.
- B (ditolak): pasang otomatis setelah unduh. Ditolak: Seed harus menekan.
- C (ditolak): hanya buka halaman rilis di browser. Ditolak: tidak
  menyelesaikan kebutuhan, tapi tetap jadi cadangan bila unduh gagal.

### RAM
- A (dipilih): info RAM sistem + jumlah proses slot hidup; tombol
  "Bebaskan" mematikan proses slot (login tetap di folder slot).
- B (ditolak): grafik riwayat 7 hari. Ditolak: tidak perlu, berat.

### Slot 10
- A (dipilih): MAX_SPACES 7->10, tambah SpaceActivity8..10 + proses
  :space8..:space10. Slot lama 1..7 tidak berubah sama sekali.
- B (ditolak): proses dinamis tanpa subclass. Ditolak: Android mewajibkan
  deklarasi proses di manifest; subclass adalah cara yang terbukti.

### Layar penuh + ganti akun cepat
- Layar penuh: tombol ⛶ menyembunyikan bilah atas + immersive; video
  HTML5 lewat onShowCustomView; mikrofon tetap dialog izin Seed dulu.
- Ganti akun: tombol ⇄ di bilah slot membuka daftar akun + sisa kuota
  terbaca; ketuk = buka slot itu (manual, bukan pindah otomatis).
