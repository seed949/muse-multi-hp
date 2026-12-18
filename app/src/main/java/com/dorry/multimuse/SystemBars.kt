package com.dorry.multimuse

import android.app.Activity
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Status bar + navigation bar (v0.15.1, laporan Seed: sinyal atas tidak
 * kelihatan, ikon bawah ketutup). targetSdk 35 memaksa edge-to-edge di
 * Android 15, jadi tiap layar harus memberi ruang sebesar bar sistem
 * sendiri lewat WindowInsets — margin tetap tidak cukup.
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

    /** Warna bar + ikon terang/gelap mengikuti tema layar. */
    fun paint(activity: Activity, color: Int, lightIcons: Boolean) {
        @Suppress("DEPRECATION")
        activity.window.statusBarColor = color
        @Suppress("DEPRECATION")
        activity.window.navigationBarColor = color
        val controller = WindowInsetsControllerCompat(
            activity.window,
            activity.window.decorView,
        )
        // lightIcons=true berarti latar bar terang -> ikon harus gelap.
        controller.isAppearanceLightStatusBars = lightIcons
        controller.isAppearanceLightNavigationBars = lightIcons
    }
}
