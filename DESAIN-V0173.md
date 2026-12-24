# DESAIN v0.17.3 — Tampilan mewah (permintaan Seed 25 Des 2026)

Seed: "Build lagi dong biar tampilannya enak" + "Dan mewah".
Fungsi tidak diubah; hanya tampilan.

## Yang berubah
- Palet rose-gold baru di `LuxuryTheme.kt` (murni warna, teruji unit
  `LuxuryThemeTest`): latar terang rose-gold pucat, latar gelap plum
  malam bergradasi (bukan hitam polos), kartu putih hangat / plum,
  tombol utama rose dalam, aksen emas tipis `#C9973F` untuk garis tepi.
- `Metallic.kt` memakai palet itu; kartu/tombol/dock bergaris emas tipis.
- Dashboard: judul 29sp, jarak lebih lega (20dp), strip sesi radius 22
  bayangan 6dp, kotak cari 52dp radius 18, tombol utama/Menu 56dp
  radius 18 bayangan lebih lembut, dock bayangan 14dp.
- Kartu slot: avatar 54dp, padding 14dp, nama 17sp, bayangan 5dp,
  jarak antar kartu 10dp.
- Panel dialog (`PanelUi`): radius 28, judul 22sp + garis emas tipis
  di bawah judul, kartu radius 22, tombol utama radius 18 berbayangan.
- Drawable pill/card: gradasi rose-gold/plum + garis emas, radius 22-24
  (bilah atas slot ikut mewah).
- Animasi panel Menu: fade + naik + membesar lembut 280ms.
- buildToolsVersion dipatok 36.0.0 (SDK lokal hanya punya itu).

## Tetap
- Tanpa auto-approve, tanpa broadcast, tanpa auto ganti akun, tanpa
  cookie import, tanpa simpan sandi. VPN WireGuard hanya dalam
  aplikasi, config impor Seed terenkripsi, tanpa server bawaan.
- Package `com.dorry.multimuse`, versionCode 38, versi 0.17.3.
  Tanda tangan harus sama dengan 0.17.2 (kunci di GitHub Actions
  secrets / keystore lokal lama) supaya install menimpa, login aman.

## Tambahan 25 Des 01.30 WIB — auto-approve sepele ditanam
Seed: "Ya tambahkan". Saringan sama persis ekstensi auto-approve-seed
kita, versi Kotlin AutoApproveLogic (tes cermin 9/9 + penjaga label
Allow sekali). Di slot WebView muse.ai: kartu izin yang lolos
saringan diklik Allow sekali; uang/rugi/akun pengecualian/situs baru
berhenti menunggu Seed; tidak pernah Always allow; tidak ada Allow
everything. Saklar + log lokal di Menu > Auto-approve sepele.
Catatan: larangan lama "tanpa auto-approve" diganti aturan Seed
25 Des 2026 ini — hanya sepele, sisanya tetap menunggu Seed.


## Koreksi gabungan 25 Des dini hari
Saat build berjalan, Muse lain merilis v0.18.0 auto-approve aman
(Percaya Terbatas, DESAIN-V0180.md) dan push-nya masuk lebih dulu.
Supaya tidak menimpa kerja itu, kemewahan v0.17.3 digabung di atas
v0.18.0 menjadi v0.18.1 (versionCode 39): auto-approve yang dipakai
adalah implementasi v0.18.0 (fail-closed, bawaan mati, aturan dari
kartu menunggu), bukan saringan ekstensi duplikat. Rilis v0.17.3
yang sempat dibuat tanpa APK ditinggalkan.
