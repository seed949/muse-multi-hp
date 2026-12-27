# v0.18.5 — Maksimalkan semua tema (panel folder & warna zamrud-pasir dipertahankan)

Perintah Seed: "Gas semua" — lima tema sekaligus, tanpa membuang fitur apa pun,
tanpa fitur pajangan. Paket tetap `com.dorry.multimuse`, nama Multy Seed,
tanda tangan tetap Dorry lewat GitHub. Login tetap dilakukan Seed sendiri;
tidak ada kata sandi/sesi yang disimpan; tidak ada izin sensitif baru.

## 1. Ukuran & kecepatan

- Release kini R8 (`isMinifyEnabled`) + `isShrinkResources` +
  `proguard-rules.pro`. Keep yang terbukti perlu: jembatan JS
  `@JavascriptInterface` (unduhan blob dipanggil JS lewat nama),
  `com.wireguard.**` (backend Go/JNI), enum yang disimpan sebagai string
  (`DashboardTheme`, `SortMode`, `AutoCardKind` — supaya data lama tetap
  terbaca setelah update), `SparklineView`.
- `abiFilters` arm64-v8a + armeabi-v7a: pustaka native WireGuard untuk
  x86/x86_64 (hanya emulator/Chromebook) dibuang. Semua HP nyata
  (64-bit maupun 32-bit) tetap bisa memasang; emulator x86 tidak lagi.
- `resourceConfigurations` in/en memangkas locale library.
- WebView slot: `setRendererPriorityPolicy(RENDERER_PRIORITY_IMPORTANT, true)`
  — renderer slot latar boleh dimatikan sistem duluan saat RAM sempit
  (jalur pemulihan `onRenderProcessGone` sudah ada).
- Polling persetujuan slot latar yang diam melambat 5 dtk → 30 dtk
  (tetap 5 dtk saat di depan, ada kartu menunggu, atau auto-approve
  aktif; ragu = tetap cepat). Isi cek tidak berubah, hanya jeda.
- Ukuran APK lokal terukur: 22.522.410 byte (v0.18.4) → 8.765.591
  byte (v0.18.5), turun ±61%. Rinciannya: dex 7,15 MiB → 1,05 MiB
  (R8), native tersisa arm64-v8a 3,32 + armeabi-v7a 3,09 MiB.

## 2. Kuota otomatis terpercaya

- Kartu slot menampilkan umur baca kuota ("dibaca 3 jam lalu");
  basi >24 jam diberi ⚠ dan warna amber; kuota rendah <10% merah.
- Urutan "Kuota" dan "Kuota terbanyak" mengabaikan kuota basi
  (`QuotaFreshnessLogic.effectivePercent`) — angka lama tidak menang
  atas angka segar.
- Permintaan "Segarkan kuota" dilihat slot hidup dalam ≤5 dtk (loop
  persetujuan), dashboard menggambar ulang bertahap 3 + 8 dtk.
- Dashboard di depan menggambar ulang tiap 45 dtk supaya tulisan slot
  hidup dan umur data bergerak tanpa pindah layar.
- Bug penelan peringatan diperbaiki: flag anti-spam kuota rendah /
  login kedaluwarsa hanya maju bila notifikasi benar-benar bisa tampil
  (saklar aktif + izin diberikan). Mematikan saklar tidak lagi membunuh
  peringatan selamanya.
- Batas jujur tetap: slot tidur tidak dibangunkan untuk membaca kuota;
  kuota hanya terbaca dari halaman slot yang hidup dan sudah login.

## 3. Kesehatan sesi

- Status login dicek juga di tick 60 dtk slot hidup (cek nama cookie
  saja, nilai tidak dibaca), bukan hanya saat halaman selesai dimuat —
  sesi kedaluwarsa selagi slot di latar terdeteksi.
- Transisi login→keluar yang benar-benar tercatat disimpan
  (`loginExpiredAtMs`); kartu menampilkan 🔴 "Sesi kedaluwarsa …"
  hanya dari catatan itu. Belum pernah login tetap ⚪ "Belum login",
  belum dicek ◌ "Login belum dicek", sudah login menampilkan umur cek.
- Chip filter "Belum login" diganti "Belum terkonfirmasi" (sesuai isi
  filternya). Kuota berjalan dibersihkan saat sesi keluar / reset data
  supaya % akun lama tidak tampil (riwayat dipertahankan).

## 4. Dashboard padat & hidup

- Kartu slot dipadatkan (padding 14→10dp, avatar 50→44dp, margin
  12→8dp, sparkline 22→16dp) dan diberi strip warna slot 4dp untuk
  pindai cepat. Status hidup/tidur tampil per kartu.
- Urutan baru "Favorit": skor frekuensi buka × peluruhan 14 hari
  (`FavoriteSortLogic`), seri = urutan manual. Manual/Kuota/Terakhir
  tetap ada; hitungan buka dicatat di `open_count_$slot`.
- Pencarian multi-kata dan abaikan diakritik (`SpaceSearchLogic`).
- Folder Menu jadi akordeon (satu terbuka) dengan animasi fade+geser
  180 ms dan chevron berputar; isi folder dan urutannya tidak berubah.

## 5. Cadangan & keamanan

- Cadangan terenkripsi kata sandi (opsional): amplop JSON v3 tetap
  `.json`, isi JSON v2 terenkripsi AES-256-GCM, kunci PBKDF2-HMAC-SHA256
  600.000 putaran, salt+IV acak tiap file (`BackupCrypto`). Mencentang
  "sertakan proxy" menyalakan enkripsi otomatis. Kata sandi tidak
  disimpan di mana pun; lupa = tidak bisa dipulihkan.
- Cadangan polos lama (v1/v2, nama app lama) tetap bisa dipulihkan.
  Salah kata sandi bisa dicoba lagi tanpa memilih file ulang.
- Pengingat cadangan di dashboard setelah gerbang kunci
  (`BackupReminderLogic`): belum pernah >7 hari, manual >30 hari,
  otomatis basi >48 jam; "Nanti" menunda 7 hari. Sinyal terakhir
  dicadangkan kini dicatat untuk manual maupun otomatis dan tampil
  di menu; kegagalan otomatis terakhir terlihat di dialognya.
- Pulihkan cadangan otomatis terakhir satu ketuk dari dialog backup
  otomatis (konfirmasi ringkasan tetap wajib).
- Jaring pengaman restore: keadaan sekarang ditulis ke
  `before-restore.json` sebelum diganti; file kosong ditolak tanpa
  mengubah daftar; proxy slot yang tidak ada di file dibersihkan;
  file restore dibatasi 2 MB.
- Batas jujur: cadangan otomatis tetap tidak terenkripsi (kata sandi
  tidak disimpan untuknya); dialognya memperingatkan proxy otomatis =
  sandi polos di folder tujuan.

## QC

- Unit test baru: `V0185LogicTest` (kesegaran kuota, favorit, polling,
  akordeon, pengingat, pencarian) dan `BackupCryptoTest` (roundtrip,
  kata sandi salah, utak-atik ciphertext/header, format invalid).
- Build release lokal + lint + seluruh unit test harus hijau sebelum
  dilaporkan; APK lokal tidak bertanda tangan (uji saja).
- Wajib uji di HP Seed setelah release Dorry: unduhan blob (jembatan
  JS di bawah R8), VPN WireGuard nyala/mati, tema/urutan/aturan
  auto-approve lama terbaca, sparkline tampil, folder akordeon,
  cadangan terenkripsi buat→pulihkan, dan pindah slot.
