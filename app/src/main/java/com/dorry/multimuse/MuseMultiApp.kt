package com.dorry.multimuse

import android.app.Application
import android.os.Build
import androidx.webkit.ProcessGlobalConfig

/**
 * Fase 0: membuktikan WebView + setDataDirectorySuffix jalan.
 * Satu proses saja di Fase 0; suffix dipanggil SEBELUM WebView pertama
 * dibuat (di Application.onCreate), sesuai dokumentasi Android.
 *
 * PENTING: jangan panggil method android.webkit / androidx.webkit apa pun
 * (termasuk WebViewFeature.isFeatureSupported) sebelum apply() — method
 * itu me-load WebView duluan, lalu apply() melempar IllegalStateException
 * ("WebView already initialized") dan aplikasi crash saat dibuka.
 * Karena itu tidak ada feature check di sini; apply() dibungkus try/catch
 * dan kalau gagal aplikasi tetap jalan dengan folder data default.
 * Fase 1 nanti memakai suffix berbeda per proses Space (:space1..:space5).
 */
class MuseMultiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val config = ProcessGlobalConfig()
                config.setDataDirectorySuffix(applicationContext, "phase0")
                ProcessGlobalConfig.apply(config)
            } catch (e: Exception) {
                // Suffix gagal dipasang (mis. WebView sudah ter-load) — lanjut
                // dengan folder data default. Fase 0 hanya 1 proses jadi aman.
            }
        }
    }
}
