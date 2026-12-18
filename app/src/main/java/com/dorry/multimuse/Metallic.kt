package com.dorry.multimuse

import android.graphics.drawable.GradientDrawable

/**
 * Pink metalik (v0.15.1, permintaan Seed): gradasi pink terang-gelap
 * dengan pita highlight seperti permukaan logam. Teks tetap kontras:
 * latar/kartu terang dengan teks gelap, tombol utama pink tua dengan
 * teks putih.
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

    /** Latar dashboard: pink muda metalik diagonal. */
    fun background(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(
            0xFFFFF5F9.toInt(), 0xFFFFD9E8.toInt(), 0xFFFFF0F6.toInt(),
            0xFFFFC7DD.toInt(), 0xFFFFE4EF.toInt(),
        ),
    )

    /** Kartu: putih dengan kilap pink tipis. */
    fun card(cornerRadiusPx: Float): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                0xFFFFFFFF.toInt(), 0xFFFFEEF5.toInt(),
                0xFFFFFFFF.toInt(), 0xFFFFDCEA.toInt(),
            ),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke(1, 0x33E84A8A)
        }

    /** Tombol utama: pink tua metalik, teks putih tetap terbaca. */
    fun primaryButton(cornerRadiusPx: Float): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                0xFFF06292.toInt(), 0xFFD81B60.toInt(),
                0xFFAD1457.toInt(), 0xFFE91E63.toInt(),
            ),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke(1, 0x66FFFFFF)
        }

    /** Dock melayang: pink muda metalik dengan garis tepi pink. */
    fun dock(cornerRadiusPx: Float, strokePx: Int): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                0xF2FFFFFF.toInt(), 0xF2FFD9E8.toInt(),
                0xF2FFF0F6.toInt(), 0xF2FFC7DD.toInt(),
            ),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke(strokePx, 0x59E84A8A)
        }

    /** Ikon slot bulat: warna slot dengan kilap logam. */
    fun iconOval(color: Int): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(shade(color, 1.35f), color, shade(color, 0.72f), shade(color, 1.1f)),
        ).apply { shape = GradientDrawable.OVAL }
}
