package com.dorry.multimuse

/**
 * v0.17.3 mewah: palet rose-gold. Murni angka warna (tanpa Android)
 * supaya kontrasnya teruji unit: latar terang tetap terang buat teks
 * arang, latar gelap tetap gelap buat teks terang, tombol utama cukup
 * dalam buat teks putih, aksen emas hangat dipakai tipis saja.
 */
object LuxuryTheme {
    /** Emas rose hangat untuk garis tepi tipis + aksen kecil. */
    val GOLD: Int = 0xFFC9973F.toInt()
    val GOLD_SOFT: Int = 0x66C9973F
    val PLUM: Int = 0xFF360E31.toInt()

    fun backgroundStops(): IntArray = intArrayOf(
        0xFFFFFBF7.toInt(), 0xFFF9E8E0.toInt(), 0xFFFFF3EC.toInt(),
        0xFFF3D9CE.toInt(), 0xFFFBEEE6.toInt(),
    )
    fun darkBackgroundStops(): IntArray = intArrayOf(
        0xFF1D1220.toInt(), 0xFF2A1830.toInt(), 0xFF211426.toInt(),
        0xFF331C33.toInt(), 0xFF241529.toInt(),
    )
    fun cardStops(): IntArray = intArrayOf(
        0xFFFFFFFF.toInt(), 0xFFFFF6F0.toInt(),
        0xFFFFFFFF.toInt(), 0xFFFBEDE4.toInt(),
    )
    fun darkCardStops(): IntArray = intArrayOf(
        0xFF2E2136.toInt(), 0xFF382740.toInt(), 0xFF2A1E33.toInt(),
    )
    fun primaryStops(): IntArray = intArrayOf(
        0xFFC96F86.toInt(), 0xFFA84A63.toInt(),
        0xFF8E3A55.toInt(), 0xFFB95A74.toInt(),
    )

    /**
     * v0.18.3: lapisan peredup wallpaper gambar sendiri. Nyaris pekat
     * (alfa E8) supaya foto latar tinggal bayangan lembut dan teks di
     * atasnya tetap terbaca — sebelumnya 66 sehingga wajah di foto
     * tembus mengganggu kartu.
     */
    fun wallpaperScrim(): Int = 0xE8FBF3EE.toInt()

    /**
     * v0.18.3: tenangkan warna ikon slot untuk bilah bawah — campur
     * 45% ke abu-plum supaya deretan ikon tidak warna-warni ramai,
     * tapi identitas warna tiap slot tetap kelihatan.
     */
    fun calm(color: Int): Int {
        fun mix(shift: Int, target: Int): Int {
            val v = (color shr shift) and 0xFF
            return (v * 0.55f + target * 0.45f).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (mix(16, 0x6E) shl 16) or
            (mix(8, 0x5A) shl 8) or mix(0, 0x66)
    }
}
