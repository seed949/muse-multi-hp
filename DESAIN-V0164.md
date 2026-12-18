# Desain v0.16.4 — zoom halaman slot

Permintaan Seed 18 Des 2026 18.03 WIB: susah menggeser kursor browser
Muse (takeover Flow) di dalam slot karena halaman kecil. "Coba, atau ada
yang lebih enak?"

## Design-it-twice
1. **Zoom halaman (dipilih): tombol − / % / + di bilah atas + cubit.**
   Langkah 100→125→150→200→250→300%, tersimpan per slot. Seluruh
   halaman membesar termasuk gambar browser Muse, target ketuk ikut
   besar. Cubit (pinch) WebView diaktifkan tanpa tombol zoom bawaan.
2. **Zoom teks saja (textZoom).** Ditolak: hanya teks membesar, gambar
   browser/kursor tidak ikut, layout Muse bisa berantakan.

## Aturan
- Bilah atas di luar WebView, zoom tidak menutupi/menggeser tombol.
- Logika langkah murni di ZoomLogic, teruji unit.
- Tanpa auto-approve, tanpa simpan sandi, tanpa broadcast.
