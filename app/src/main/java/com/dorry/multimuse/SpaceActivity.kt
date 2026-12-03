package com.dorry.multimuse

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import com.dorry.multimuse.data.SpaceStore

/**
 * Satu WebView penuh layar untuk satu Space. Tiap subclass berjalan di
 * prosesnya sendiri (:spaceN) dengan folder data WebView sendiri.
 * Tombol back HP = back halaman WebView, bukan langsung keluar.
 * (Upload file, download, dan izin website = Fase 2 — belum ada di sini.)
 */
open class SpaceActivity : Activity() {

    /** Slot proses ini (1–5). Di-override tiap subclass. */
    protected open val slot: Int = 0

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (MuseMultiApp.isolationFailed) {
            AlertDialog.Builder(this)
                .setTitle("Isolasi tidak didukung")
                .setMessage("HP tidak mendukung isolasi Space. Space ini tidak dibuka supaya sesi akun tidak bocor ke Space lain.")
                .setPositiveButton("OK") { _, _ -> finish() }
                .setCancelable(false)
                .show()
            return
        }

        val space = SpaceStore.bySlot(this, slot)
        if (space == null) {
            Toast.makeText(this, "Space tidak ditemukan", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setContentView(R.layout.activity_space)
        findViewById<TextView>(R.id.space_title).text = space.name
        progressBar = findViewById(R.id.space_progress)

        webView = findViewById(R.id.webview)
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                progressBar.visibility = View.GONE
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progressBar.progress = newProgress
                progressBar.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
            }
        }
        webView.loadUrl(space.homeUrl)
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }
}

class SpaceActivity1 : SpaceActivity() {
    override val slot = 1
}

class SpaceActivity2 : SpaceActivity() {
    override val slot = 2
}

class SpaceActivity3 : SpaceActivity() {
    override val slot = 3
}

class SpaceActivity4 : SpaceActivity() {
    override val slot = 4
}

class SpaceActivity5 : SpaceActivity() {
    override val slot = 5
}
