package com.dorry.multimuse

import android.graphics.drawable.GradientDrawable

/**
 * v0.18.6 biru metalik: latar perak platinum kebiruan, kartu
 * nyaris putih bergaris amber halus, aksen navy baja ke biru
 * elektrik. Teks tetap kontras tinggi di dua tema.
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

    /** Latar dashboard v0.18.6: perak platinum kebiruan. */
    fun background(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR, LuxuryTheme.backgroundStops(),
    )

    /** Latar gelap v0.18.6: biru malam metalik bergradasi. */
    fun darkBackground(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR, LuxuryTheme.darkBackgroundStops(),
    )

    /** Kartu gelap: navy baja + garis amber sangat tipis. */
    fun darkCard(cornerRadiusPx: Float): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR, LuxuryTheme.darkCardStops(),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke(1, LuxuryTheme.GOLD_SOFT)
        }

    /** Kartu: perak platinum, garis tepi amber halus. */
    fun card(cornerRadiusPx: Float): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR, LuxuryTheme.cardStops(),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke(1, LuxuryTheme.GOLD_SOFT)
        }

    /** Tombol utama: biru elektrik baja, teks putih tetap terbaca. */
    fun primaryButton(cornerRadiusPx: Float): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR, LuxuryTheme.primaryStops(),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke(1, LuxuryTheme.GOLD_SOFT)
        }

    /** Dock melayang: perak platinum pucat, garis tepi halus. */
    fun dock(cornerRadiusPx: Float, strokePx: Int): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                0xF7FFFFFF.toInt(), 0xF7E8F0F8.toInt(),
                0xF7EEF4FA.toInt(), 0xF7DCE8F4.toInt(),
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
