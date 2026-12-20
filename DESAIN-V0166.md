# Desain v0.16.6 — VPN WireGuard di dalam aplikasi

Perintah Seed 20 Des 2026 11:34 WIB: "Ya bangun seperti itu, nanti kita
coba vpn gratisan" — VPN hanya untuk Muse Multi HP, aplikasi lain normal.
Config WireGuard diimpor Seed sendiri dari layanan pilihannya; tidak ada
server/config bawaan, tidak ada pendaftaran layanan. Proxy per slot tetap.

## Design-it-twice
### A. Library resmi WireGuard (dipilih)
`com.wireguard.android:tunnel` (Apache-2.0, Maven Central) — GoBackend
menjalankan VpnService. Pembatasan "hanya aplikasi ini" lewat baris
`IncludedApplications = com.dorry.multimuse` yang disisipkan ke teks config
sebelum di-parse library (format wg-quick resmi). Transformasi teks murni
di `VpnLogic` → bisa dites unit tanpa HP.
- Mesin VPN teruji jutaan pengguna, bukan buatan sendiri.
- Interface pemanggil sederhana: impor config, nyala, mati, status.
- APK bertambah ±beberapa MB (library native).

### B. VpnService + tun2socks buatan sendiri — ditolak
Menulis stack TCP/IP sendiri di atas TUN: ribuan baris, rawan bocor DNS,
tidak mungkin teruji tanpa HP fisik. Melanggar deep-modules: kompleksitas
meledak di tempat yang salah.

### C. API Interface.Builder (bangun ulang config dari objek) — ditolak
Memakai `addIncludedApplication` lewat API library berarti menyalin ulang
semua field Interface (alamat, DNS, MTU, kunci, port) — permukaan API
besar, gampang kehilangan field yang tidak dikenal. Sisipan teks (A)
mempertahankan config Seed apa adanya selain dua baris aplikasi.

## Keputusan
A. Modul dalam: `VpnLogic` (validasi + sisipan IncludedApplications +
endpoint, murni), `VpnManager` (GoBackend, status, simpan config
terenkripsi AES-GCM Keystore seperti ProxyStore). UI: tombol "VPN" di
dashboard → dialog status, impor file .conf / tempel teks, nyala/mati,
hapus config. Izin VPN sistem diminta lewat VpnService.prepare saat
pertama menyalakan — Seed yang menyetujui di dialog Android.
Satu VPN = satu negara untuk semua slot; proxy per slot tidak disentuh.
