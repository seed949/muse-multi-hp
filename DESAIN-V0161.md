# Desain v0.16.1 — perbaikan bug unduhan (18 Des 2026)

Laporan Seed: "Kalo lg muter video terus ku donlod, jadi gagal di download,
dan bar download ku klik batal tapi ga ilang".

## Root cause dari kode v0.16.0

### Bug 2 (batal tapi bar tidak hilang) — pasti dari kode
1. Tombol Batal hanya menyetel flag `cancelled`. Flag dicek di awal putaran
   salin, SEBELUM `input.read()`. Kalau unduhan sedang menunggu data
   (server lambat / video streaming menahan koneksi), `read()` memblokir
   lama dan flag tidak pernah dicek → bar tetap tampil.
2. Jalur blob: bar ditampilkan sebelum JS fetch selesai, tapi `downloader`
   masih null selama fetch/FileReader berjalan → Batal tidak melakukan
   apa-apa. Video besar = fetch + base64 utuh di memori = lama/gagal.
3. Balapan: `downloadHttp`/`saveBase64` menyetel `cancelled = false` di
   awal; Batal yang diklik sebelum thread jalan terhapus.
4. File setengah jadi: jalur MediaStore dibersihkan saat gagal, tapi
   folder pilihan (SAF) dan folder publik lama TIDAK dibersihkan.

### Bug 1 (unduh saat video muter → gagal) — beberapa penyebab nyata
1. Blob video besar diserahkan sebagai SATU base64 utuh lewat jembatan JS
   (memori 2-3x ukuran file + batas jembatan) → gagal untuk video.
2. Redirect tidak diikuti lintas protokol: HttpURLConnection tidak
   mengikuti http→https; tautan unduhan bertanda tangan sering redirect
   → "server menjawab 302".
3. Tidak ada percobaan ulang: koneksi yang tersendat karena video sedang
   diputar (bandwidth dibagi) langsung gagal total.
4. URL streaming (.m3u8/.mpd) dicoba diunduh sebagai file biasa →
   gagal membingungkan, bukan pesan jujur.

## Design-it-twice

### Desain A — perbaiki jalur yang ada (dipilih)
- Sesi unduhan bergenerasi (`DownloadSession` murni, teruji): Batal
  langsung menyembunyikan bar di UI, callback kemajuan lama yang antre
  diabaikan, penyelesaian lama tidak menghidupkan bar lagi.
- `cancel()` menutup stream + memutus koneksi aktif → `read()` yang
  memblokir langsung lepas.
- Blob dikirim per potongan 256 KB ke file sementara (bukan base64 utuh),
  JS berhenti saat jembatan menjawab batal; kemajuan tampil.
- Redirect diikuti manual maks 5x (cookie hanya ke host yang sama).
- Satu percobaan ulang otomatis untuk kegagalan jaringan sementara
  (timeout/putus), bukan untuk 4xx dan bukan setelah Batal.
- Streaming .m3u8/.mpd → pesan jujur Bahasa Indonesia.
- File setengah jadi dibersihkan di semua jalur (MediaStore, SAF, lama).

### Desain B — DownloadManager sistem Android (ditolak)
Kelebihan: tahan proses mati, notifikasi sistem. Ditolak karena:
proxy per slot + cookie sesi slot tidak bisa dibawa DownloadManager,
folder tujuan rapi per jenis file hilang, dan bar Batal di dalam slot
tetap harus dibuat sendiri. Mengganti mesin unduhan = risiko regresi
lebih besar daripada memperbaiki root cause di mesin yang ada.

## Batas jujur
Belum teruji di HP fisik Seed. Skenario uji ulang: putar video → unduh;
unduh → Batal → bar langsung hilang dan file setengah jadi tidak ada.

## Audit izin (Play Protect memblokir 0.16.0, 18 Des 2026)

Izin tersisa di manifest 0.16.1:
- INTERNET, ACCESS_NETWORK_STATE — normal, perlu WebView.
- CAMERA, RECORD_AUDIO — runtime, hanya saat Seed menyetujui dialog
  (upload foto / panggilan suara). RECORD_AUDIO sudah ada sebelum 0.16.
- ACCESS_COARSE_LOCATION — runtime, hanya saat website minta lokasi
  dan Seed menyetujui. ACCESS_FINE_LOCATION (presisi) DIBUANG di 0.16.1:
  lokasi perkiraan cukup, izin lebih ringan.
- USE_BIOMETRIC — normal, kunci PIN/biometrik.
- POST_NOTIFICATIONS — runtime, hanya setelah Seed menyetujui.
- REQUEST_INSTALL_PACKAGES — BARU di 0.16.0 untuk update dalam
  aplikasi. Ini pemicu Play Protect paling mungkin: izin pasang paket
  dari aplikasi sideload yang belum dikenal Play Protect dianggap
  berisiko tinggi. Trade-off: membuangnya = update dalam aplikasi mati
  (kembali install APK manual tiap versi). Fitur ini disetujui Seed,
  jadi dipertahankan; Seed menekan "Tetap instal" sekali, versi
  berikutnya dari tanda tangan yang sama biasanya tidak diblokir lagi.
