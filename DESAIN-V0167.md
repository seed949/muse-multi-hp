# Desain v0.16.7 — Perbaikan dialog VPN (tombol aksi hilang)

Laporan Seed 20 Des 2026 12:04 WIB + screenshot: menekan "VPN aplikasi"
membuka dialog status, tetapi hanya ada tombol TUTUP — tidak ada impor
file, tempel teks, atau nyalakan. Config tidak bisa dimasukkan sama sekali.

## Root cause
`showVpnDialog()` v0.16.6 menggabungkan `AlertDialog.setMessage()` dan
`setItems()` dalam satu dialog. Di Android keduanya saling meniadakan:
bila pesan diset, daftar item tidak dirender. Kode aksinya ada dan benar,
tetapi tidak pernah tampil di layar. Tes unit v0.16.6 hanya menguji logika
config, bukan daftar aksi dialog, jadi bug lolos.

## Design-it-twice
### A. Tampilan sendiri: teks status + tombol per aksi (dipilih)
Dialog `setView(ScrollView(LinearLayout))`: TextView status, lalu satu
Button per aksi dari `VpnDialogLogic.actions(status, hasConfig)` (murni,
dites unit). Status dan aksi tampil bersamaan, tidak ada kombinasi API
yang saling meniadakan. Pola sama dengan dialog proxy yang sudah jalan.
### B. Buang setMessage, sisakan setItems — ditolak
Aksi tampil, tetapi status/server/penjelasan hilang dari dialog; Seed
tidak tahu VPN menyala atau config sudah ada. Informasi penting dibuang
demi perbaikan cepat.
### C. setMessage + tombol positif/negatif/netral — ditolak
Hanya 3 tombol, aksi kita sampai 5 (nyalakan/matikan, impor, tempel,
hapus). Tidak muat dan labelnya membingungkan.

## Keputusan
A. `VpnDialogLogic` pemilik tunggal daftar aksi per keadaan:
- belum ada config → Impor file config (.conf), Tempel teks config
- ada config, VPN mati/gagal → Nyalakan VPN + impor/tempel (ganti) + Hapus
- VPN menyala/menyambung → Matikan VPN + impor/tempel + Hapus
Tes `VpnDialogLogicTest` mengunci daftar itu (ditulis sebelum implementasi).
Tidak ada perubahan VpnManager/VpnLogic/proxy per slot.
