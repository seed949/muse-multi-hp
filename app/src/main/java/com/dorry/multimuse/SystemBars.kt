package com.dorry.multimuse

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Logika murni warna bar sistem (v0.19.1): ikon status/navigation bar
 * (hitam atau putih dari sistem) dipilih dari kontras WCAG terhadap
 * warna latar bar itu sendiri — bukan dari bendera terang/gelap tema.
 * Bendera tema bisa bohong: tema gelap di atas latar jendela terang
 * membuat jam/ikon putih di latar terang, nyaris tidak terbaca
 * (tangkapan layar Zeed, v0.19.0 Ungu Senja).
 */
object SystemBarLogic {

    /** Luminansi relatif WCAG dari warna ARGB. */
    fun luminance(color: Int): Double {
        fun channel(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92
            else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color shr 16 and 0xFF) +
            0.7152 * channel(color shr 8 and 0xFF) +
            0.0722 * channel(color and 0xFF)
    }

    /** Rasio kontras WCAG antara dua warna ARGB (1,0–21,0). */
    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /**
     * true = latar bar terang, ikon sistem harus gelap
     * (isAppearanceLightStatusBars). Dipilih yang kontrasnya lebih
     * besar antara ikon hitam dan ikon putih di atas [barColor].
     */
    fun lightBar(barColor: Int): Boolean =
        contrast(0xFF000000.toInt(), barColor) >=
            contrast(0xFFFFFFFF.toInt(), barColor)

    /** Kontras ikon terpilih terhadap latar bar. */
    fun iconContrast(barColor: Int): Double =
        if (lightBar(barColor)) contrast(0xFF000000.toInt(), barColor)
        else contrast(0xFFFFFFFF.toInt(), barColor)
}

/**
 * Status bar + navigation bar (v0.15.1, laporan Seed: sinyal atas tidak
 * kelihatan, ikon bawah ketutup). targetSdk 35 memaksa edge-to-edge di
 * Android 15, jadi tiap layar harus memberi ruang sebesar bar sistem
 * sendiri lewat WindowInsets — margin tetap tidak cukup.
 *
 * v0.19.1: di edge-to-edge, statusBarColor diabaikan sistem; yang
 * terlihat di belakang status bar adalah latar jendela/decor/root.
 * Jadi [paint] mewarnai ketiganya sewarna bar dan memilih ikon dari
 * kontras terukur warna itu, supaya ikon tidak pernah putih di latar
 * terang atau hitam di latar gelap, apa pun varian temanya.
 */
object SystemBars {

    /** Panggil [apply] dengan tinggi status bar + navigation bar (px). */
    fun onInsets(root: View, apply: (top: Int, bottom: Int) -> Unit) {
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            apply(bars.top, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }

    /**
     * Warna bar + ikon mengikuti [color]: latar jendela dan decor
     * diwarnai sama (itu yang tampil di belakang bar saat edge-to-edge),
     * ikon terang/gelap dipilih dari kontras WCAG terhadap [color].
     */
    fun paint(activity: Activity, color: Int) {
        @Suppress("DEPRECATION")
        activity.window.statusBarColor = color
        @Suppress("DEPRECATION")
        activity.window.navigationBarColor = color
        activity.window.setBackgroundDrawable(ColorDrawable(color))
        activity.window.decorView.setBackgroundColor(color)
        val lightBar = SystemBarLogic.lightBar(color)
        val controller = WindowInsetsControllerCompat(
            activity.window,
            activity.window.decorView,
        )
        controller.isAppearanceLightStatusBars = lightBar
        controller.isAppearanceLightNavigationBars = lightBar
    }
}
