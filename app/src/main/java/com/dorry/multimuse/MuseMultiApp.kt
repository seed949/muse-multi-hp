package com.dorry.multimuse

import android.app.Application
import android.os.Build
import androidx.webkit.ProcessGlobalConfig
import androidx.webkit.WebViewFeature

/**
 * Fase 0: membuktikan WebView + setDataDirectorySuffix jalan.
 * Satu proses saja di Fase 0; suffix dipanggil SEBELUM WebView pertama
 * dibuat (di Application.onCreate), sesuai dokumentasi Android.
 * Fase 1 nanti memakai suffix berbeda per proses Space (:space1..:space4).
 */
class MuseMultiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.STARTUP_FEATURE_SET_DATA_DIRECTORY_SUFFIX)) {
                val config = ProcessGlobalConfig()
                config.setDataDirectorySuffix(applicationContext, "phase0")
                ProcessGlobalConfig.apply(config)
            }
        }
    }
}
