# Desain v0.16.3 — panel tugas dirapikan

Permintaan Seed 18 Des 2026 12.47 WIB: dialog "Panel tugas semua akun"
putih polos, teks berjejer, kalimat "belum ada sinyal tugas terbaca"
berulang. "Bisa di rapikan panelnya?"

## Design-it-twice

1. **Kartu per akun di dialog yang sama (dipilih).** Ikon/warna slot,
   nama jelas, tiga pil status (menunggu/berjalan/selesai) angka besar,
   yang belum terbaca redup tulisan singkat, yang menunggu persetujuan
   beraksen oranye dan naik ke atas, ketuk kartu membuka slot.
   Interface pemanggil tidak berubah; logika baca tidak disentuh.
2. **Halaman panel terpisah (Activity baru).** Ditolak: lebih besar,
   navigasi baru, padahal panel ini dilihat sekilas lalu ditutup.
   Kompleksitas tidak sebanding.

Dialog sejenis (RAM, update) memakai gaya bersama `PanelUi` supaya
tidak ada lagi dialog putih polos di jalur dashboard; bukan redesign
total, dialog lain tidak disentuh.

## Aturan

- Urutan murni di `TaskPanelLogic` (teruji unit): menunggu > berjalan
  > selesai > belum terbaca; dalam kelompok sama urutan slot tetap.
- Angka tidak dikarang: belum terbaca tetap "belum terbaca".
- Persetujuan tetap Seed tekan sendiri di slotnya. Tanpa auto-approve.
