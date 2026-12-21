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

    /** Latar dashboard: rose pucat lembut, nyaris putih kemerahan. */
    fun background(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(
            0xFFFDF8F6.toInt(), 0xFFF7E9E6.toInt(), 0xFFFBF2F0.toInt(),
            0xFFF2DDD9.toInt(), 0xFFF9ECE9.toInt(),
        ),
    )

    /** Kartu: nyaris putih, garis tepi rose halus. */
    fun card(cornerRadiusPx: Float): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                0xFFFFFDFC.toInt(), 0xFFFAF1EF.toInt(),
                0xFFFFFDFC.toInt(), 0xFFF6E7E3.toInt(),
            ),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke(1, 0x2EB98A92)
        }

    /** Tombol utama: rose tua tenang, teks putih tetap terbaca. */
    fun primaryButton(cornerRadiusPx: Float): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                0xFFC4748A.toInt(), 0xFFB05772.toInt(),
                0xFF9A4763.toInt(), 0xFFB9667F.toInt(),
            ),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke(1, 0x66FFFFFF)
        }

    /** Dock melayang: rose pucat dengan garis tepi halus. */
    fun dock(cornerRadiusPx: Float, strokePx: Int): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                0xF2FFFDFC.toInt(), 0xF2F7E9E6.toInt(),
                0xF2FBF2F0.toInt(), 0xF2F2DDD9.toInt(),
            ),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke(strokePx, 0x40B98A92)
        }

    /** Ikon slot bulat: warna slot dengan kilap logam. */
    fun iconOval(color: Int): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(shade(color, 1.35f), color, shade(color, 0.72f), shade(color, 1.1f)),
        ).apply { shape = GradientDrawable.OVAL }
}
