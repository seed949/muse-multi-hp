package com.dorry.multimuse

/**
 * v0.18.6: palet biru metalik (permintaan Zeed) — navy baja ke biru
 * elektrik, permukaan terang perak platinum kebiruan, aksen amber
 * hangat tipis untuk penanda penting. Murni angka warna (tanpa
 * Android) supaya kontrasnya teruji unit. Menggantikan zamrud-pasir
 * sebagai tema bawaan; pilihan tema lain tetap ada. Warna ikon slot
 * pilihan pengguna dan logo tidak diubah.
 */
object LuxuryTheme {
    /** Amber hangat untuk garis tepi tipis + penanda penting. */
    val GOLD: Int = 0xFFD9930D.toInt()
    val GOLD_SOFT: Int = 0x66D9930D
    /** Navy baja paling dalam: dock, tombol Discord, aksen gelap. */
    val DEEP: Int = 0xFF0A2A52.toInt()
    /** Nama lama dipertahankan supaya pemanggil lama tidak berubah. */
    val PLUM: Int = DEEP

    /** Teks utama/muted tema terang di atas perak platinum. */
    val TEXT_LIGHT: Int = 0xFF0B2440.toInt()
    val MUTED_LIGHT: Int = 0xFF4E6478.toInt()
    /** Teks utama/muted tema gelap di atas biru malam metalik. */
    val TEXT_DARK: Int = 0xFFF2F7FC.toInt()
    val MUTED_DARK: Int = 0xFFA9BED2.toInt()
    /** Teks di kartu perhatian krem/amber: selalu gelap, dua tema. */
    val ATTENTION_TEXT: Int = 0xFF0B2440.toInt()
    val ATTENTION_MUTED: Int = 0xFF5F4A2A.toInt()

    /** Rasio kontras WCAG dua warna opak; teruji unit. */
    fun contrastRatio(a: Int, b: Int): Double {
        fun lum(c: Int): Double {
            fun ch(shift: Int): Double {
                val v = ((c shr shift) and 0xFF) / 255.0
                return if (v <= 0.03928) v / 12.92
                else Math.pow((v + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * ch(16) + 0.7152 * ch(8) + 0.0722 * ch(0)
        }
        val hi = maxOf(lum(a), lum(b)); val lo = minOf(lum(a), lum(b))
        return (hi + 0.05) / (lo + 0.05)
    }

    fun backgroundStops(): IntArray = intArrayOf(
        0xFFF4F8FC.toInt(), 0xFFE8F0F8.toInt(), 0xFFEEF4FA.toInt(),
        0xFFDCE8F4.toInt(), 0xFFEAF1F8.toInt(),
    )
    fun darkBackgroundStops(): IntArray = intArrayOf(
        0xFF071426.toInt(), 0xFF0B1F3A.toInt(), 0xFF081A30.toInt(),
        0xFF102A4A.toInt(), 0xFF0A2138.toInt(),
    )
    fun cardStops(): IntArray = intArrayOf(
        0xFFFFFFFF.toInt(), 0xFFF5F9FD.toInt(),
        0xFFFFFFFF.toInt(), 0xFFE7EFF7.toInt(),
    )
    fun darkCardStops(): IntArray = intArrayOf(
        0xFF102A4A.toInt(), 0xFF17365C.toInt(), 0xFF0D2340.toInt(),
    )
    fun primaryStops(): IntArray = intArrayOf(
        0xFF1D6FD1.toInt(), 0xFF155AAD.toInt(),
        0xFF0E478C.toInt(), 0xFF1D6FD1.toInt(),
    )

    /**
     * v0.18.3: lapisan peredup wallpaper gambar sendiri. Nyaris pekat
     * (alfa E8) supaya foto latar tinggal bayangan lembut dan teks di
     * atasnya tetap terbaca — sebelumnya 66 sehingga wajah di foto
     * tembus mengganggu kartu.
     */
    fun wallpaperScrim(): Int = 0xE8EEF4F8.toInt()

    /**
     * v0.18.3: tenangkan warna ikon slot untuk bilah bawah — campur
     * 45% ke biru baja (v0.18.6) supaya deretan ikon tidak warna-warni ramai,
     * tapi identitas warna tiap slot tetap kelihatan.
     */
    fun calm(color: Int): Int {
        fun mix(shift: Int, target: Int): Int {
            val v = (color shr shift) and 0xFF
            return (v * 0.55f + target * 0.45f).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (mix(16, 0x5B) shl 16) or
            (mix(8, 0x7F) shl 8) or mix(0, 0xA6)
    }
}
