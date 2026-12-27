# v0.18.6 — Auto-approve bekerja, kuota berjangkar, biru metalik rapi

Perintah Zeed: perbaiki auto-approve dan info kuota tanpa menunggu
tangkapan layar tambahan, ganti warna ke biru metalik, dan rapikan
tampilan menyeluruh. Paket tetap `com.dorry.multimuse`, nama Multy
Seed, tanda tangan tetap Dorry lewat GitHub, tidak ada fitur dibuang,
tidak ada izin baru. Bukti dari HP Zeed: saklar auto-approve HIDUP,
belum ada aturan percaya, panel Tugas 1 menunggu (kartu terdeteksi
tapi tidak diauto-approve), nama slot teratas putih di atas krem.

## 1. Auto-approve

- Kata kerja umum (create/edit/update/add/change/save/download/write/
  push/commit dan padanan Indonesianya) tidak lagi memblokir mutlak.
  Dulu kartu akun boleh yang jelas — buat/edit/push di GitHub, simpan
  draf upload — gugur diam-diam. Sekarang kata itu hanya jadi jenis
  aksi.
- Garis merah tidak berubah dan tetap di atas segalanya: keluar uang,
  rugi (hapus termasuk hapus repo, kata sandi/OTP, pencairan,
  identitas/bank), akun pengecualian Gmail/Shopee utama/Facebook-Meta/
  pencairan tidak pernah otomatis dan tidak ditawari aturan percaya.
  Kirim/bagikan/gabung/pasang/beri izin tetap manual.
- Konteks akun dikenali lebih cerdas: nama + label slot aktif ikut
  dinilai, jadi kartu yang tidak menyebut akun secara harfiah tetap
  dikenali bila slotnya slot akun boleh (Low Budget, Multy 01, TikTok
  @seed10270, TikTok @jeruk.peres44, ZoyaLink, Agensi, GitHub).
  Nama slot pengecualian ikut memblokir kartu generik.
- Kunci aturan percaya stabil: jenis aksi + situs/akun
  (`work:upload:drive.google.com`), bukan seluruh kalimat pertama,
  jadi "Percaya ini" cocok untuk kartu berikutnya walau judul file
  berbeda. Aturan lama berkunci kalimat utuh tetap cocok.
- Setiap kartu menunggu di panel Tugas menampilkan alasan jujur kenapa
  tidak diauto-approve (uang, rugi, pengecualian, saklar mati, belum
  dipercayai, jenis tidak dikenali). Kegagalan klik (tombol Allow
  sekali/Tolak tidak ditemukan, ambigu) dicatat di laporan aktivitas,
  tidak diam lagi.

## 2. Info kuota

- Parser berjangkar konteks Usage: persen hanya diambil bila dekat
  kata usage/kuota/limit/weekly/mingguan/session/sesi. Persen di isi
  percakapan ("sisa 50% lagi") tidak lagi tertangkap sebagai kuota.
- Batas mingguan jadi utama; batas sesi ditampilkan terpisah di label
  kartu. Persen desimal utuh (94,5%, bukan dipotong jadi 94/95).
- Reset dengan zona asal yang diketahui (UTC/GMT/WIB/WITA/WIT/offset)
  diterjemahkan ke WIB; tanpa zona dinyatakan apa adanya.
- Kegagalan baca dicatat alasannya dan tampil di kartu ("gagal baca:
  panel Usage tidak terlihat di halaman ini"); angka lama tidak dicap
  segar. Probe teks mendahulukan dialog/aria Usage sebelum isi halaman
  supaya tidak terpotong batas 30.000 karakter.
- Format file kuota lama tetap terbaca; kolom mingguan/sesi ditambah
  di belakang.

## 3. Biru metalik + kerapian menyeluruh

- Tema bawaan baru biru metalik: navy baja (#0A2A52) ke biru elektrik
  (#1D6FD1/#155AAD), permukaan terang perak platinum kebiruan
  (#F4F8FC–#DCE8F4), aksen amber hangat (#D9930D) tipis untuk penanda
  penting. Menggantikan zamrud-pasir sebagai bawaan; pilihan Gelap,
  Terang, dan Gambar sendiri tetap ada. Warna ikon slot pilihan
  pengguna dan logo tidak diubah.
- Konsisten di dashboard, panel folder, panel Tugas, bilah slot, dan
  ruang diskusi; tema gelap biru malam metalik (#071426–#102A4A),
  tema terang perak kebiruan.
- Kontras terukur (WCAG): teks utama terang #0B2440 di perak
  12,6–14,7:1; muted #4E6478 ≥5,7:1; teks gelap #F2F7FC di biru malam
  13,4–17,1:1; muted gelap #A9BED2 ≥9,6:1; putih di tombol utama
  ≥4,95:1; teks kartu perhatian krem #0B2440 14,3:1, mutednya 7,7:1.
  Teruji unit di `LuxuryThemeTest.mainTextContrastMeasured`.
- Cacat kontras panel Tugas dibenahi: kartu perhatian selalu berlatar
  krem/amber, teksnya sekarang selalu gelap di dua tema (sebelumnya
  nama slot putih di atas krem). Chip menunggu digelapkan agar teks
  putihnya lolos kontras.
- Kerapian: spasi kelipatan 4/8dp, radius kartu konsisten 20dp,
  kartu slot padat (baris kuota boleh dua baris agar tidak kepotong),
  chip filter tidak meluber, folder panel tetap akordeon dengan isi
  di dalam foldernya, tab diskusi tidak kepotong tepi.

## Batas jujur

- Teks kartu persetujuan dan panel Usage asli di HP Zeed belum
  terlihat; saringan dan parser diuji terhadap kasus nyata yang
  dirumuskan dari penyelidikan, bukan tangkapan layar kartu aslinya.
  Alasan penolakan di panel Tugas membuat kegagalan berikutnya
  terlihat persis penyebabnya.
- Slot tidur tetap tidak dibangunkan untuk auto-approve/kuota.
- Reset tanpa zona waktu asal tidak dikonversi (dinyatakan apa adanya).
