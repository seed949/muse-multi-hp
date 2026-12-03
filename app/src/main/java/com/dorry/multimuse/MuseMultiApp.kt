package com.dorry.multimuse

import android.app.Application
import android.os.Build
import androidx.webkit.ProcessGlobalConfig

/**
 * Fase 1 — isolasi per proses Space.
 *
 * Dashboard (proses default) TIDAK PERNAH membuat WebView, jadi tidak
 * memakai suffix apa pun.
 *
 * Proses :spaceN (N = 1..5) memanggil setDataDirectorySuffix("spaceN")
 * SEBELUM WebView pertama dibuat di proses itu — tiap proses punya folder
 * data WebView sendiri (app_webview_spaceN): cookie, localStorage,
 * IndexedDB, cache terpisah total.
 *
 * PENTING (pelajaran Fase 0, crash saat dibuka 2026-12-03): jangan panggil
 * method android.webkit / androidx.webkit apa pun (termasuk
 * WebViewFeature.isFeatureSupported) sebelum apply() — method itu me-load
 * WebView duluan, lalu apply() melempar IllegalStateException
 * ("WebView already initialized"). Karena itu tidak ada feature check di
 * sini; apply() dibungkus try/catch. Kalau apply() gagal di proses Space,
 * flag isolationFailed diset — SpaceActivity menolak membuka WebView dan
 * menampilkan "HP tidak mendukung isolasi" (jangan pura-pura terisolasi).
 */
class MuseMultiApp : Application() {

    companion object {
        /** True kalau setDataDirectorySuffix gagal di proses Space ini. */
        @Volatile
        var isolationFailed: Boolean = false
            private set
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val processName = Application.getProcessName()
        val pkg = packageName
        if (processName == null || processName == pkg) return // proses default: tanpa suffix
        val suffix = processName.removePrefix("$pkg:")
        if (!suffix.startsWith("space")) return
        try {
            val config = ProcessGlobalConfig()
            config.setDataDirectorySuffix(applicationContext, suffix)
            ProcessGlobalConfig.apply(config)
        } catch (e: Exception) {
            isolationFailed = true
        }
    }
}
