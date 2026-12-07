package com.dorry.multimuse

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast

/**
 * Login sekali per layanan untuk Ruangan Diskusi v0.12.0.
 *
 * SATU WebView TERLIHAT penuh layar untuk SATU layanan ("muse" atau
 * "claude"). Login di sini berlaku untuk SEMUA worker layanan itu
 * (kelima Muse berbagi satu login — satu proses, satu folder data
 * WebView; lihat DiskusiWorkerPool).
 *
 * Alur:
 * - Muat halaman utama layanan. onPageFinished → probe login.
 * - Probe "1" setelah pengguna BARU SAJA login di sesi ini (probe
 *   sempat melihat "belum login") → simpan flag, tampilkan
 *   "Login berhasil ✓", tutup otomatis.
 * - Probe "1" padahal sejak awal sudah login → JANGAN tutup otomatis:
 *   tampilkan status + tombol "Selesai" (tutup) dan "Keluar" (ganti
 *   akun) tetap tersedia.
 * - Tombol "Periksa login": probe manual — "1" langsung tutup sukses,
 *   "0" beri tahu belum login, "unknown" minta coba lagi.
 * - Tombol "Keluar": hapus SEMUA cookie Diskusi (proses utama hanya
 *   berisi cookie muse.ai/claude.ai Diskusi) + hapus flag + muat ulang
 *   halaman login. PERINGATAN di dialog: keluar dari satu layanan ikut
 *   menghapus login layanan lain, karena keduanya memakai tempat
 *   cookie yang sama.
 *
 * Gerbang PIN sama seperti ruangan (LockActivity.TARGET_DISKUSI).
 * Activity ini TIDAK PERNAH membuat WebView sebelum gerbang kunci.
 */
class DiskusiLoginActivity : Activity() {

    companion object {
        const val EXTRA_SERVICE = "service"

        fun intentFor(context: Context, service: String): Intent =
            Intent(context, DiskusiLoginActivity::class.java).apply {
                putExtra(EXTRA_SERVICE, service)
            }
    }

    private var service: String = DiskusiSessionStore.SERVICE_MUSE
    private lateinit var container: FrameLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var statusView: TextView
    private lateinit var checkButton: Button
    private var webView: WebView? = null
    /** True kalau probe pernah melihat "belum login" di sesi ini —
     *  dipakai untuk membedakan "baru saja login" (tutup otomatis)
     *  dari "ternyata sudah login sejak awal" (jangan tutup otomatis,
     *  supaya tombol Keluar tetap terjangkau). */
    private var sawLoggedOut = false
    private var loginDone = false
    private val handler = Handler(Looper.getMainLooper())
    private var autoFinishRunnable: Runnable? = null

    private fun homeUrl(): String =
        if (service == DiskusiSessionStore.SERVICE_CLAUDE) "https://claude.ai"
        else "https://muse.ai"

    private fun serviceName(): String =
        if (service == DiskusiSessionStore.SERVICE_CLAUDE) "Claude" else "Muse"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        service = intent.getStringExtra(EXTRA_SERVICE)
            ?: DiskusiSessionStore.SERVICE_MUSE

        // Gerbang kunci — sebelum WebView dibuat (sama seperti ruangan).
        if (checkLock()) return

        setContentView(R.layout.activity_diskusi_login)
        findViewById<TextView>(R.id.diskusi_login_title).text =
            if (service == DiskusiSessionStore.SERVICE_CLAUDE) {
                getString(R.string.diskusi_login_title_claude)
            } else {
                getString(R.string.diskusi_login_title_muse)
            }
        container = findViewById(R.id.diskusi_login_webview_container)
        progressBar = findViewById(R.id.diskusi_login_progress)
        statusView = findViewById(R.id.diskusi_login_status)
        checkButton = findViewById(R.id.btn_periksa_login)
        checkButton.setOnClickListener { probeLogin(manual = true) }
        findViewById<Button>(R.id.btn_keluar_login).setOnClickListener { showLogoutDialog() }

        val wv = createWebView()
        webView = wv
        container.addView(wv)
        wv.loadUrl(homeUrl())
    }

    override fun onPause() {
        LockStore.touchSession(this)
        super.onPause()
    }

    override fun onDestroy() {
        autoFinishRunnable?.let { handler.removeCallbacks(it) }
        webView?.let { wv ->
            try {
                container.removeView(wv)
                wv.destroy()
            } catch (e: Exception) {
                // WebView sudah mati — lanjut.
            }
        }
        webView = null
        super.onDestroy()
    }

    /** Gerbang kunci — sama seperti DiskusiActivity. True = ditutup. */
    private fun checkLock(): Boolean {
        if (LockStore.needsLock(this)) {
            startActivity(LockActivity.intentFor(this, LockActivity.TARGET_DISKUSI, 0))
            finish()
            return true
        }
        LockStore.touchSession(this)
        return false
    }

    private fun createWebView(): WebView {
        val wv = WebView(this)
        wv.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                progressBar.visibility = View.GONE
                probeLogin(manual = false)
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                // Sesi login aman (cookie di folder data, bukan RAM) —
                // buat ulang WebView dan muat ulang halaman.
                runOnUiThread {
                    Toast.makeText(
                        this@DiskusiLoginActivity,
                        "Halaman login crash — memuat ulang. Login aman.",
                        Toast.LENGTH_LONG,
                    ).show()
                    recreateWebView()
                }
                return true
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progressBar.progress = newProgress
                progressBar.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
            }
        }
        return wv
    }

    private fun recreateWebView() {
        try {
            webView?.let { old ->
                container.removeView(old)
                old.destroy()
            }
        } catch (e: Exception) {
            // WebView sudah mati — lanjut.
        }
        val wv = createWebView()
        webView = wv
        container.addView(wv)
        wv.loadUrl(homeUrl())
    }

    /**
     * Probe login sekali. "1" → sukses (simpan flag; tutup — otomatis
     * kalau ini bukan pemuatan pertama, langsung kalau manual).
     * "0"/"unknown" → hanya beri tahu kalau manual; kalau otomatis,
     * diam saja (pengguna masih mengisi form login).
     */
    private fun probeLogin(manual: Boolean) {
        val wv = webView ?: return
        val adapter = if (service == DiskusiSessionStore.SERVICE_CLAUDE) {
            DiskusiAdapters.Claude
        } else {
            DiskusiAdapters.Muse
        }
        try {
            wv.evaluateJavascript(adapter.isLoggedInScript()) { raw ->
                val result = DiskusiActivity.unquoteJs(raw)
                if (loginDone) return@evaluateJavascript
                when (result) {
                    "1" -> onLoginDetected(manual)
                    "0" -> {
                        sawLoggedOut = true
                        statusView.text = "Belum login — silakan login ${serviceName()} di halaman ini."
                        if (manual) {
                            Toast.makeText(
                                this,
                                "Belum login — silakan login dulu di halaman ini.",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                    else -> {
                        if (manual) {
                            Toast.makeText(
                                this,
                                "Halaman belum siap — coba lagi sebentar lagi.",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                }
            }
        } catch (e: Exception) {
            if (manual) {
                Toast.makeText(this, "Gagal memeriksa login.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun onLoginDetected(manual: Boolean) {
        loginDone = true
        DiskusiSessionStore.setLoggedIn(this, service, true)
        if (manual) {
            // Pengguna menekan "Periksa login" sendiri: langsung tutup sukses.
            finishWithOk()
            return
        }
        if (sawLoggedOut) {
            // Baru saja login di sesi ini (tadi masih "belum login") →
            // tutup otomatis.
            statusView.text = "Login ${serviceName()} berhasil ✓ — menutup…"
            autoFinishRunnable = Runnable { finishWithOk() }
            handler.postDelayed(autoFinishRunnable!!, 1200)
        } else {
            // Ternyata sudah login sejak awal: JANGAN tutup otomatis,
            // supaya tombol "Keluar" (ganti akun) tetap bisa dijangkau.
            statusView.text = "Login ${serviceName()} berhasil ✓"
            checkButton.text = "Selesai"
            checkButton.setOnClickListener { finishWithOk() }
        }
    }

    private fun finishWithOk() {
        setResult(RESULT_OK)
        finish()
    }

    /** Keluar: hapus SEMUA cookie Diskusi + flag login + muat ulang.
     *  Dialog jujur: cookie Muse dan Claude tinggal di tempat yang
     *  sama, jadi keluar dari satu layanan ikut mengeluarkan yang lain. */
    private fun showLogoutDialog() {
        AlertDialog.Builder(this)
            .setTitle("Keluar dari login Diskusi?")
            .setMessage(
                "Ini menghapus login Diskusi Muse DAN Claude di ruangan " +
                    "ini (keduanya memakai tempat yang sama). Login Space " +
                    "1–7 TIDAK terpengaruh.\n\nLanjutkan?",
            )
            .setPositiveButton("Keluar") { _, _ ->
                autoFinishRunnable?.let { handler.removeCallbacks(it) }
                loginDone = false
                sawLoggedOut = false
                CookieManager.getInstance().removeAllCookies {
                    // Callback cookie boleh jalan di luar thread UI —
                    // bungkus semua sentuhan UI di runOnUiThread.
                    runOnUiThread {
                        DiskusiSessionStore.setLoggedIn(this, DiskusiSessionStore.SERVICE_MUSE, false)
                        DiskusiSessionStore.setLoggedIn(this, DiskusiSessionStore.SERVICE_CLAUDE, false)
                        statusView.text = "Sudah keluar — silakan login lagi."
                        // Kembalikan tombol periksa ke fungsi semula (tadi
                        // sempat berubah jadi "Selesai" saat login terdeteksi).
                        checkButton.text = getString(R.string.diskusi_login_check)
                        checkButton.setOnClickListener { probeLogin(manual = true) }
                        Toast.makeText(this, "Sudah keluar dari login Diskusi.", Toast.LENGTH_SHORT).show()
                        webView?.loadUrl(homeUrl())
                    }
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }
}
