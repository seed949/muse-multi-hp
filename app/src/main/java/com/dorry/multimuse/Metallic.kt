package com.dorry.multimuse

import android.graphics.drawable.GradientDrawable

/**
 * v0.18.4 zamrud-pasir: latar pasir hangat bersih, kartu nyaris
 * putih bergaris emas halus, aksen zamrud dalam yang tenang. Teks
 * tetap kontras: latar terang teks tinta hijau gelap, tombol utama
 * zamrud dalam teks putih.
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

    /** Latar dashboard v0.18.4: pasir hangat. */
    fun background(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR, LuxuryTheme.backgroundStops(),
    )

    /** Latar gelap v0.18.4: zamrud malam bergradasi, bukan hitam polos. */
    fun darkBackground(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR, LuxuryTheme.darkBackgroundStops(),
    )

    /** Kartu gelap: zamrud lembut + garis emas sangat tipis. */
    fun darkCard(cornerRadiusPx: Float): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR, LuxuryTheme.darkCardStops(),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke(1, LuxuryTheme.GOLD_SOFT)
        }

    /** Kartu: nyaris putih hangat, garis tepi emas halus. */
    fun card(cornerRadiusPx: Float): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR, LuxuryTheme.cardStops(),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke(1, LuxuryTheme.GOLD_SOFT)
        }

    /** Tombol utama: zamrud dalam tenang, teks putih tetap terbaca. */
    fun primaryButton(cornerRadiusPx: Float): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR, LuxuryTheme.primaryStops(),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke(1, LuxuryTheme.GOLD_SOFT)
        }

    /** Dock melayang: pasir pucat dengan garis tepi halus. */
    fun dock(cornerRadiusPx: Float, strokePx: Int): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                0xF7FFFDF8.toInt(), 0xF7F6EBD8.toInt(),
                0xF7FAF1E0.toInt(), 0xF7EFE0C8.toInt(),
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
