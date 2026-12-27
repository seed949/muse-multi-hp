package com.dorry.multimuse

/**
 * v0.18.4: palet zamrud-pasir hangat (permintaan Zeed: warna diganti
 * enak dipandang). Murni angka warna (tanpa Android) supaya
 * kontrasnya teruji unit: latar pasir terang buat teks tinta hijau
 * gelap, latar zamrud malam buat teks terang, tombol utama zamrud
 * dalam buat teks putih, aksen emas hangat dipakai tipis saja.
 */
object LuxuryTheme {
    /** Emas rose hangat untuk garis tepi tipis + aksen kecil. */
    val GOLD: Int = 0xFFC9973F.toInt()
    val GOLD_SOFT: Int = 0x66C9973F
    /** Zamrud paling dalam: dock, tombol Discord, aksen gelap. */
    val DEEP: Int = 0xFF0B3D2E.toInt()
    /** Nama lama dipertahankan supaya pemanggil lama tidak berubah. */
    val PLUM: Int = DEEP

    fun backgroundStops(): IntArray = intArrayOf(
        0xFFFFF9F0.toInt(), 0xFFF7EBD9.toInt(), 0xFFFFF6E8.toInt(),
        0xFFF1E3CC.toInt(), 0xFFFAF0DE.toInt(),
    )
    fun darkBackgroundStops(): IntArray = intArrayOf(
        0xFF0C1F1A.toInt(), 0xFF123128.toInt(), 0xFF0E2820.toInt(),
        0xFF173B30.toInt(), 0xFF102A22.toInt(),
    )
    fun cardStops(): IntArray = intArrayOf(
        0xFFFFFFFF.toInt(), 0xFFFFFAF2.toInt(),
        0xFFFFFFFF.toInt(), 0xFFF7EDDC.toInt(),
    )
    fun darkCardStops(): IntArray = intArrayOf(
        0xFF17352C.toInt(), 0xFF1D4236.toInt(), 0xFF143026.toInt(),
    )
    fun primaryStops(): IntArray = intArrayOf(
        0xFF12795B.toInt(), 0xFF0E6B4F.toInt(),
        0xFF0A5741.toInt(), 0xFF12805F.toInt(),
    )

    /**
     * v0.18.3: lapisan peredup wallpaper gambar sendiri. Nyaris pekat
     * (alfa E8) supaya foto latar tinggal bayangan lembut dan teks di
     * atasnya tetap terbaca — sebelumnya 66 sehingga wajah di foto
     * tembus mengganggu kartu.
     */
    fun wallpaperScrim(): Int = 0xE8FAF3E4.toInt()

    /**
     * v0.18.3: tenangkan warna ikon slot untuk bilah bawah — campur
     * 45% ke sage (v0.18.4) supaya deretan ikon tidak warna-warni ramai,
     * tapi identitas warna tiap slot tetap kelihatan.
     */
    fun calm(color: Int): Int {
        fun mix(shift: Int, target: Int): Int {
            val v = (color shr shift) and 0xFF
            return (v * 0.55f + target * 0.45f).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (mix(16, 0x6E) shl 16) or
            (mix(8, 0x7F) shl 8) or mix(0, 0x72)
    }
}
