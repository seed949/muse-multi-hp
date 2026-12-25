package com.dorry.multimuse

import android.graphics.drawable.GradientDrawable

/**
 * Rose elegan (v0.16.9, laporan Seed: pink lama kurang elegan):
 * latar rose pucat bersih, kartu nyaris putih bergaris halus, aksen
 * rose tua yang tenang. Identitas pink dipertahankan, kejenuhan
 * diturunkan. Teks tetap kontras: latar terang teks arang, tombol
 * utama rose tua teks putih.
 */
object Metallic {

    /** Terangkan (factor>1) / gelapkan (factor<1) warna, alfa tetap.
     *  Aritmetika murni (tanpa android.graphics.Color) supaya teruji unit. */
    fun shade(color: Int, factor: Float): Int {
        fun ch(shift: Int): Int {
            val v = (color shr shift) and 0xFF
            return (v * factor).toInt().coerceIn(0, 255)
        }
        return (color and 0xFF000000.toInt()) or
            (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** Latar dashboard v0.17.3: rose-gold pucat mewah. */
    fun background(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR, LuxuryTheme.backgroundStops(),
    )

    /** Latar gelap v0.17.3: plum malam bergradasi, bukan hitam polos. */
    fun darkBackground(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR, LuxuryTheme.darkBackgroundStops(),
    )

    /** Kartu gelap mewah: plum lembut + garis emas sangat tipis. */
    fun darkCard(cornerRadiusPx: Float): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR, LuxuryTheme.darkCardStops(),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke(1, LuxuryTheme.GOLD_SOFT)
        }

    /** Kartu: nyaris putih, garis tepi rose halus. */
    fun card(cornerRadiusPx: Float): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR, LuxuryTheme.cardStops(),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke(1, LuxuryTheme.GOLD_SOFT)
        }

    /** Tombol utama: rose tua tenang, teks putih tetap terbaca. */
    fun primaryButton(cornerRadiusPx: Float): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR, LuxuryTheme.primaryStops(),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke(1, LuxuryTheme.GOLD_SOFT)
        }

    /** Dock melayang: rose pucat dengan garis tepi halus. */
    fun dock(cornerRadiusPx: Float, strokePx: Int): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                0xF7FFFDFC.toInt(), 0xF7F7E9E6.toInt(),
                0xF7FBF2F0.toInt(), 0xF7F2DDD9.toInt(),
            ),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke(strokePx, LuxuryTheme.GOLD_SOFT)
        }

    /** Ikon slot bulat: warna slot dengan kilap logam. */
    fun iconOval(color: Int): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(shade(color, 1.35f), color, shade(color, 0.72f), shade(color, 1.1f)),
        ).apply { shape = GradientDrawable.OVAL }
}
