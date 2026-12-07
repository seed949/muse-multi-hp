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
 * Proses :spaceN (N = 1..7) memanggil setDataDirectorySuffix("spaceN")
 * SEBELUM WebView pertama dibuat di proses itu — tiap proses punya folder
 * data WebView sendiri (app_webview_spaceN): cookie, localStorage,
 * IndexedDB, cache terpisah total.
 *
 * v0.12.0 — Ruangan Diskusi memakai folder default app_webview (proses
 * utama, tanpa suffix) sebagai folder BERSAMA: 6 WebView tersembunyi
 * dalam satu proses berbagi satu CookieManager, jadi kelima worker Muse
 * berbagi satu login. Suffix spaceDiskusi* (v0.11.1) SUDAH TIDAK dipakai
 * lagi — JANGAN menambah suffix untuk Diskusi (akan memecah sesi
 * bersama). Login Diskusi ≠ login Space: Space 1–7 tetap di foldernya
 * masing-masing dan tidak tersentuh apa pun yang terjadi di folder default.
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
