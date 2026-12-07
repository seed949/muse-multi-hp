package com.dorry.multimuse

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import org.json.JSONObject

/**
 * Jantung teknis Ruangan Diskusi v0.12.0 — 6 WebView TERSEMBUNYI dalam
 * SATU proses utama + SATU folder data WebView bersama (default
 * app_webview).
 *
 * Arsitektur (lihat rencana v0.12.0 §1-2):
 * - CookieManager WebView itu singleton per proses, terikat pada folder
 *   data proses itu. 5 WebView Muse dalam 1 proses → 1 CookieManager →
 *   cookie muse.ai dari SATU login langsung terlihat kelima worker.
 *   Cookie claude.ai (domain berbeda) hidup berdampingan tanpa konflik.
 * - Proses utama TIDAK memakai setDataDirectorySuffix (MuseMultiApp
 *   early-return) — WebView pertama di proses utama memakai folder
 *   default app_webview. Itulah folder bersama Diskusi.
 * - TIDAK ADA IPC broadcast antar-proses lagi (v0.11.1 dihapus total) —
 *   DiskusiActivity memanggil pool ini langsung. Tidak ada receiver
 *   sama sekali di Diskusi v0.12.0.
 * - WebView tersembunyi: 1x1 px, INVISIBLE (bukan GONE — WebView GONE
 *   bisa dijeda render/JS-nya). Pengguna TIDAK PERNAH melihat WebView
 *   di layar diskusi.
 *
 * Hasil kirim HANYA: [SendResult.Verified] | [SendResult.Failed] —
 * "ok-enter" TIDAK PERNAH dianggap sukses; sukses hanya setelah pesan
 * user terverifikasi muncul di DOM worker itu (polling 500 ms, maks
 * 10 detik). Kegagalan dilaporkan pemanggil sebagai BARIS SISTEM di
 * thread, bukan cuma toast.
 *
 * Logging: tag "DiskusiWorker", tanpa isi pesan lengkap (privasi —
 * paling banyak panjang teks, bukan teksnya).
 */
class DiskusiWorkerPool(
    private val activity: Activity,
    private val container: FrameLayout,
    private val listener: Listener,
) {

    interface Listener {
        /** Hasil probe login worker [index]: true / false / null (unknown). */
        fun onLoginProbe(index: Int, loggedIn: Boolean?)

        /** URL worker [index] berubah (navigasi / percakapan baru). */
        fun onWorkerUrlChanged(index: Int, url: String)

        /** Proses render worker [index] mati (akan dibuat ulang otomatis). */
        fun onRenderGone(index: Int, didCrash: Boolean)
    }

    enum class WorkerState { UNKNOWN, LOADING, READY, LOGGED_OUT, ERROR }

    sealed interface SendResult {
        data object Verified : SendResult
        /** reason: "not-logged-in" | "no-webview" | "no-input" |
         *  "no-send" | "unverified" | "timeout" | "error:..." */
        data class Failed(val reason: String) : SendResult
    }

    private val panels = DiskusiAdapters.PANELS

    private inner class Worker(val index: Int) {
        val panel: DiskusiAdapters.Panel = panels[index]
        var webView: WebView? = null
        var state: WorkerState = WorkerState.UNKNOWN
        var lastUrl: String? = null
    }

    private val workers: List<Worker> = panels.indices.map { Worker(it) }
    private val handler = Handler(Looper.getMainLooper())
    private val pendingRunnables = mutableSetOf<Runnable>()
    private var destroyed = false

    val size: Int get() = workers.size

    fun displayName(index: Int): String = DiskusiPanelNames.displayName(activity, index)

    fun workerState(index: Int): WorkerState = workers[index].state

    fun serviceFor(index: Int): String = DiskusiSessionStore.serviceFor(index)

    // ================= Siklus hidup =================

    /** Buat keenam WebView tersembunyi dan masukkan ke [container]. */
    fun createAll() {
        workers.forEach { createWorker(it) }
    }

    /** Muat URL awal tiap worker: URL percakapan tersimpan, atau halaman utama. */
    fun loadAll() {
        workers.forEach { w ->
            w.state = WorkerState.LOADING
            val url = DiskusiSessionStore.workerUrl(activity, w.index) ?: w.panel.url
            w.lastUrl = url
            w.webView?.loadUrl(url)
            Log.d(TAG, "worker=${w.panel.name} load url=$url")
        }
    }

    fun reloadAll() {
        workers.forEach { reloadWorker(it.index) }
    }

    fun reloadWorker(index: Int) {
        val w = workers[index]
        val url = DiskusiSessionStore.workerUrl(activity, index) ?: w.panel.url
        recreateWebView(w)
        w.state = WorkerState.LOADING
        w.lastUrl = url
        w.webView?.loadUrl(url)
        Log.d(TAG, "worker=${w.panel.name} reload url=$url")
    }

    fun destroyAll() {
        destroyed = true
        pendingRunnables.toList().forEach { handler.removeCallbacks(it) }
        pendingRunnables.clear()
        workers.forEach { w ->
            try {
                w.webView?.let { wv ->
                    container.removeView(wv)
                    wv.destroy()
                }
            } catch (e: Exception) {
                // WebView sudah mati — lanjut.
            }
            w.webView = null
        }
    }

    // ================= Pembuatan WebView =================

    private fun createWorker(w: Worker) {
        val wv = WebView(activity)
        // 1x1 px, INVISIBLE: tetap jalan (JS/render aktif) tapi tak terlihat.
        wv.layoutParams = FrameLayout.LayoutParams(1, 1)
        wv.visibility = View.INVISIBLE
        // Setting sama seperti SpaceActivity.setupWebView: JS + DOM storage.
        // TIDAK ADA setDataDirectorySuffix di sini — proses utama memakai
        // folder default app_webview (folder bersama Diskusi).
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                if (destroyed) return
                Log.d(TAG, "worker=${w.panel.name} pageFinished url=$url")
                checkLogin(w.index) { /* listener sudah diberitahu */ }
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                if (destroyed || url.isNullOrBlank()) return
                w.lastUrl = url
                DiskusiSessionStore.setWorkerUrl(activity, w.index, url)
                listener.onWorkerUrlChanged(w.index, url)
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                val crashed = detail.didCrash()
                Log.w(TAG, "worker=${w.panel.name} renderGone didCrash=$crashed — recreate")
                if (destroyed) return true
                w.state = WorkerState.ERROR
                listener.onRenderGone(w.index, crashed)
                // Login aman: cookie tinggal di folder data, bukan di RAM.
                // Buat ulang WebView ini SAJA dan muat ulang URL percakapannya.
                handler.post {
                    if (!destroyed) reloadWorker(w.index)
                }
                return true
            }
        }
        w.webView = wv
        container.addView(wv)
    }

    private fun recreateWebView(w: Worker) {
        try {
            w.webView?.let { old ->
                container.removeView(old)
                old.destroy()
            }
        } catch (e: Exception) {
            // WebView sudah mati — lanjut.
        }
        w.webView = null
        createWorker(w)
    }

    // ================= Evaluasi JS + watchdog =================

    /**
     * Jalankan JS di worker [index] dengan watchdog: kalau callback JS
     * tidak kembali dalam [timeoutMs] (mis. renderer mati), panggil
     * [cb] sekali dengan null. [cb] dijamin dipanggil tepat sekali.
     */
    private fun eval(index: Int, js: String, timeoutMs: Long = EVAL_TIMEOUT_MS, cb: (String?) -> Unit) {
        val w = workers[index]
        val wv = w.webView
        if (wv == null) {
            cb(null)
            return
        }
        var called = false
        val watchdog = Runnable {
            if (!called) {
                called = true
                Log.w(TAG, "worker=${w.panel.name} eval timeout (${timeoutMs}ms)")
                cb(null)
            }
        }
        pendingRunnables.add(watchdog)
        handler.postDelayed(watchdog, timeoutMs)
        try {
            wv.evaluateJavascript(js) { raw ->
                if (called) return@evaluateJavascript
                called = true
                handler.removeCallbacks(watchdog)
                pendingRunnables.remove(watchdog)
                cb(DiskusiActivity.unquoteJs(raw))
            }
        } catch (e: Exception) {
            if (!called) {
                called = true
                handler.removeCallbacks(watchdog)
                pendingRunnables.remove(watchdog)
                cb(null)
            }
        }
    }

    // ================= Login =================

    /** Probe login worker [index]: true / false / null (unknown). */
    fun checkLogin(index: Int, cb: (Boolean?) -> Unit) {
        val w = workers[index]
        if (w.webView == null) {
            cb(null)
            return
        }
        eval(index, w.panel.adapter.isLoggedInScript()) { raw ->
            if (destroyed) return@eval
            val result: Boolean? = when (raw) {
                "1" -> true
                "0" -> false
                else -> null
            }
            Log.d(TAG, "worker=${w.panel.name} login probe=$raw url=${w.lastUrl}")
            if (result != null) {
                w.state = if (result) WorkerState.READY else WorkerState.LOGGED_OUT
                DiskusiSessionStore.setLoggedIn(activity, serviceFor(index), result)
            }
            listener.onLoginProbe(index, result)
            cb(result)
        }
    }

    /** Probe login keenam worker berurutan; hasil akhir lewat [cb]. */
    fun checkAllLogins(cb: (List<Boolean?>) -> Unit) {
        val results = MutableList<Boolean?>(workers.size) { null }
        fun probeNext(i: Int) {
            if (destroyed || i >= workers.size) {
                cb(results)
                return
            }
            checkLogin(i) { r ->
                results[i] = r
                probeNext(i + 1)
            }
        }
        probeNext(0)
    }

    // ================= Kirim terverifikasi =================

    /**
     * Kirim [text] ke worker [index], lalu VERIFIKASI pesan benar-benar
     * muncul sebagai pesan user di chat worker itu (polling tiap 500 ms,
     * maks 10 detik). Hasil hanya [SendResult.Verified] atau
     * [SendResult.Failed] — "ok-enter" TIDAK PERNAH sukses.
     */
    fun send(index: Int, text: String, onResult: (SendResult) -> Unit) {
        val w = workers[index]
        if (destroyed) {
            onResult(SendResult.Failed("no-webview"))
            return
        }
        if (w.webView == null) {
            onResult(SendResult.Failed("no-webview"))
            return
        }
        Log.d(TAG, "worker=${w.panel.name} send start textLen=${text.length}")
        // 0) Prasyarat: probe login dulu — jangan kirim ke halaman login.
        checkLogin(index) { loggedIn ->
            if (destroyed) return@checkLogin
            if (loggedIn == false) {
                Log.d(TAG, "worker=${w.panel.name} send blocked: not-logged-in")
                onResult(SendResult.Failed("not-logged-in"))
                return@checkLogin
            }
            // 1) Baseline: hitung pesan user SEBELUM kirim (untuk log;
            //    verifikasi memakai isi pesan terakhir, bukan jumlah).
            eval(index, w.panel.adapter.countUserMessagesScript()) { before ->
                if (destroyed) return@eval
                // 2) Isi + kirim. "ok" (tombol asli terklik) DAN "ok-enter"
                //    (fallback Enter) SAMA-SAMA belum sukses — lanjut verifikasi.
                eval(index, w.panel.adapter.sendScript(JSONObject.quote(text))) { raw ->
                    if (destroyed) return@eval
                    Log.d(TAG, "worker=${w.panel.name} send raw=$raw beforeCount=$before")
                    when {
                        raw == null -> onResult(SendResult.Failed("timeout"))
                        raw == "no-input" -> onResult(SendResult.Failed("no-input"))
                        raw == "no-send" -> onResult(SendResult.Failed("no-send"))
                        raw.startsWith("error:") -> onResult(SendResult.Failed(raw))
                        raw == "ok" || raw == "ok-enter" ->
                            pollVerify(index, text, tries = 0, onResult)
                        else -> onResult(SendResult.Failed("error:$raw"))
                    }
                }
            }
        }
    }

    /** Verifikasi: tiap 500 ms cek apakah pesan user terakhir mengandung
     *  80 karakter pertama teks. Lolos → Verified. Timeout (20x = 10 dtk)
     *  → Failed("unverified") — JUJUR, bukan "terkirim". */
    private fun pollVerify(index: Int, text: String, tries: Int, onResult: (SendResult) -> Unit) {
        val w = workers[index]
        if (destroyed) return
        eval(index, w.panel.adapter.verifyUserMessageScript(JSONObject.quote(text))) { hit ->
            if (destroyed) return@eval
            Log.d(TAG, "worker=${w.panel.name} verify tries=$tries hit=$hit")
            when {
                hit == "1" -> onResult(SendResult.Verified)
                tries >= VERIFY_MAX_TRIES -> onResult(SendResult.Failed("unverified"))
                else -> {
                    lateinit var runnable: Runnable
                    runnable = Runnable {
                        pendingRunnables.remove(runnable)
                        pollVerify(index, text, tries + 1, onResult)
                    }
                    pendingRunnables.add(runnable)
                    handler.postDelayed(runnable, VERIFY_POLL_MS)
                }
            }
        }
    }

    // ================= Baca / deteksi mengetik / stop =================

    /** Baca pesan asisten terakhir worker [index] ("" kalau tidak ketemu). */
    fun readLast(index: Int, onResult: (String) -> Unit) {
        val w = workers[index]
        if (w.webView == null) {
            onResult("")
            return
        }
        eval(index, w.panel.adapter.readLastScript()) { raw ->
            val text = raw ?: ""
            Log.d(TAG, "worker=${w.panel.name} readLast len=${text.length}")
            onResult(text)
        }
    }

    /** True kalau worker [index] sedang menjawab. */
    fun isGenerating(index: Int, onResult: (Boolean) -> Unit) {
        val w = workers[index]
        if (w.webView == null) {
            onResult(false)
            return
        }
        eval(index, w.panel.adapter.isGeneratingScript()) { raw ->
            onResult(raw == "1")
        }
    }

    /** Klik tombol Stop di worker [index] (berhenti menjawab), bila ada. */
    fun stopGenerating(index: Int) {
        val w = workers[index]
        if (w.webView == null) return
        eval(index, w.panel.adapter.stopGeneratingScript()) { raw ->
            Log.d(TAG, "worker=${w.panel.name} stopGenerating result=$raw")
        }
    }

    // ================= Percakapan berbeda (gate §2.2 rencana) =================

    /**
     * Pastikan kelima worker Muse berada di 5 percakapan BERBEDA, bukan
     * satu thread yang sama.
     *
     * Dipanggil sekali setelah login Muse terdeteksi, hanya untuk worker
     * Muse yang BELUM punya URL percakapan tersimpan: tiap worker mencoba
     * mengklik tombol "percakapan baru" di situsnya. URL hasil navigasi
     * tersimpan otomatis lewat doUpdateVisitedHistory → buka berikutnya
     * kembali ke percakapan itu.
     *
     * Hasil per worker lewat [cb]: "clicked" | "not-found" | "timeout" |
     * "skipped" (sudah punya URL tersimpan / belum login). Ini HANYA
     * upaya terbaik — GATE W1-W5 (probe live di HP Seed) yang memutuskan
     * apakah worker benar-benar independen; kalau gate gagal, JANGAN
     * klaim berfungsi.
     */
    fun ensureDistinctConversations(cb: (List<Pair<Int, String>>) -> Unit) {
        val results = mutableListOf<Pair<Int, String>>()
        fun next(i: Int) {
            if (destroyed || i >= 5) {
                cb(results)
                return
            }
            val w = workers[i]
            val hasSavedUrl = DiskusiSessionStore.workerUrl(activity, i) != null
            if (hasSavedUrl || w.state != WorkerState.READY) {
                results.add(i to "skipped")
                next(i + 1)
                return
            }
            eval(i, w.panel.adapter.newChatScript()) { raw ->
                val result = when (raw) {
                    "1" -> "clicked"
                    "0" -> "not-found"
                    else -> "timeout"
                }
                Log.d(TAG, "worker=${w.panel.name} newChat result=$result")
                results.add(i to result)
                next(i + 1)
            }
        }
        next(0)
    }

    companion object {
        private const val TAG = "DiskusiWorker"

        /** Satu panggilan JS paling lama menunggu jawaban (watchdog). */
        private const val EVAL_TIMEOUT_MS = 15_000L

        /** Verifikasi kirim: jeda antar pengecekan. */
        private const val VERIFY_POLL_MS = 500L

        /** Verifikasi kirim: maks pengecekan (20 x 500 ms = 10 detik). */
        private const val VERIFY_MAX_TRIES = 20
    }
}
