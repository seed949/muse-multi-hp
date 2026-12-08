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
         *  "fill-failed" | "no-send" | "unverified" | "timeout" |
         *  "error:..." */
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
            // 1) Baseline: hitung pesan user SEBELUM kirim (untuk jalur
            //    verifikasi kedua: jumlah bertambah + composer kosong).
            eval(index, w.panel.adapter.countUserMessagesScript()) { beforeRaw ->
                if (destroyed) return@eval
                val before = beforeRaw?.toIntOrNull() ?: 0
                // 2) Isi composer dulu (dengan baca-balik panjang teks) —
                //    JANGAN kirim di tick yang sama: React belum sempat
                //    mengaktifkan tombol kirim (tes live 2026-12-08).
                eval(index, w.panel.adapter.fillScript(JSONObject.quote(text))) { fillRaw ->
                    if (destroyed) return@eval
                    Log.d(TAG, "worker=${w.panel.name} fill raw=$fillRaw beforeCount=$before")
                    when {
                        fillRaw == null -> onResult(SendResult.Failed("timeout"))
                        fillRaw == "no-input" -> onResult(SendResult.Failed("no-input"))
                        fillRaw == "fill-failed" -> onResult(SendResult.Failed("fill-failed"))
                        fillRaw.startsWith("error:") -> onResult(SendResult.Failed(fillRaw))
                        fillRaw.startsWith("ok:") -> {
                            // Beri React waktu mengaktifkan tombol kirim.
                            val r = Runnable {
                                if (!destroyed) clickAndSubmit(index, text, before, onResult)
                            }
                            pendingRunnables.add(r)
                            handler.postDelayed(r, SEND_ENABLE_WAIT_MS)
                        }
                        else -> onResult(SendResult.Failed("error:$fillRaw"))
                    }
                }
            }
        }
    }

    /** Tahap 2 — klik tombol kirim (coba 2x dengan jeda), lalu fallback
     *  ke submit form / Enter. */
    private fun clickAndSubmit(
        index: Int,
        text: String,
        beforeCount: Int,
        onResult: (SendResult) -> Unit,
    ) {
        if (destroyed) return
        val w = workers[index]
        eval(index, w.panel.adapter.clickSendScript()) { raw ->
            if (destroyed) return@eval
            Log.d(TAG, "worker=${w.panel.name} clickSend raw=$raw")
            when (raw) {
                "clicked" -> pollVerify(index, text, beforeCount, tries = 0, onResult)
                "disabled" -> {
                    // React belum mengaktifkan tombol — coba sekali lagi.
                    val r = Runnable {
                        if (destroyed) return@Runnable
                        eval(index, w.panel.adapter.clickSendScript()) { raw2 ->
                            if (destroyed) return@eval
                            if (raw2 == "clicked") {
                                pollVerify(index, text, beforeCount, tries = 0, onResult)
                            } else {
                                submitViaForm(index, text, beforeCount, onResult)
                            }
                        }
                    }
                    pendingRunnables.add(r)
                    handler.postDelayed(r, SEND_ENABLE_WAIT_MS)
                }
                else -> submitViaForm(index, text, beforeCount, onResult)
            }
        }
    }

    /** Tahap 3 — submit form (requestSubmit), lalu Enter synthetic
     *  sebagai upaya terakhir. */
    private fun submitViaForm(
        index: Int,
        text: String,
        beforeCount: Int,
        onResult: (SendResult) -> Unit,
    ) {
        if (destroyed) return
        val w = workers[index]
        eval(index, w.panel.adapter.submitFormScript()) { raw ->
            if (destroyed) return@eval
            Log.d(TAG, "worker=${w.panel.name} submitForm raw=$raw")
            if (raw == "submitted") {
                pollVerify(index, text, beforeCount, tries = 0, onResult)
            } else {
                // Terakhir: synthetic Enter. Di muse.ai ini sering TIDAK
                // memicu submit — hanya upaya terakhir sebelum verifikasi
                // yang memutuskan gagal / berhasil.
                eval(index, w.panel.adapter.enterFallbackScript()) {
                    if (!destroyed) pollVerify(index, text, beforeCount, tries = 0, onResult)
                }
            }
        }
    }

    /** Verifikasi dua jalur, tiap 500 ms, maks 10 detik:
     *  (1) teks: pesan user terakhir mengandung 80 karakter pertama
     *      teks yang dikirim (verifyUserMessageScript);
     *  (2) hitung: jumlah bubble user bertambah DAN composer kosong
     *      (untuk kasus teks terpotong / dirender ulang situs).
     *  Lolos salah satu → Verified. Timeout → Failed("unverified") —
     *  JUJUR, bukan "terkirim". */
    private fun pollVerify(
        index: Int,
        text: String,
        beforeCount: Int,
        tries: Int,
        onResult: (SendResult) -> Unit,
    ) {
        val w = workers[index]
        if (destroyed) return
        eval(index, w.panel.adapter.verifyUserMessageScript(JSONObject.quote(text))) { hit ->
            if (destroyed) return@eval
            Log.d(TAG, "worker=${w.panel.name} verify tries=$tries hit=$hit beforeCount=$beforeCount")
            if (hit == "1") {
                onResult(SendResult.Verified)
                return@eval
            }
            // Jalur kedua: jumlah bubble bertambah + composer kosong.
            eval(index, w.panel.adapter.countUserMessagesScript()) { nowRaw ->
                if (destroyed) return@eval
                val now = nowRaw?.toIntOrNull() ?: beforeCount
                if (now > beforeCount) {
                    eval(index, w.panel.adapter.isComposerEmptyScript()) { empty ->
                        if (destroyed) return@eval
                        if (empty == "1") {
                            Log.d(TAG, "worker=${w.panel.name} verify via count $beforeCount->$now")
                            onResult(SendResult.Verified)
                        } else {
                            scheduleVerifyRetry(index, text, beforeCount, tries, onResult)
                        }
                    }
                } else {
                    scheduleVerifyRetry(index, text, beforeCount, tries, onResult)
                }
            }
        }
    }

    private fun scheduleVerifyRetry(
        index: Int,
        text: String,
        beforeCount: Int,
        tries: Int,
        onResult: (SendResult) -> Unit,
    ) {
        if (destroyed) return
        if (tries >= VERIFY_MAX_TRIES) {
            onResult(SendResult.Failed("unverified"))
            return
        }
        lateinit var runnable: Runnable
        runnable = Runnable {
            pendingRunnables.remove(runnable)
            pollVerify(index, text, beforeCount, tries + 1, onResult)
        }
        pendingRunnables.add(runnable)
        handler.postDelayed(runnable, VERIFY_POLL_MS)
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
     * v0.12.0 HANYA mengklik tombol "percakapan baru" di sidebar —
     * tombol itu kemungkinan tersembunyi di viewport WebView 1x1px,
     * dan hasilnya TIDAK PERNAH diverifikasi; kelima worker memuat
     * `https://muse.ai` yang sama, dan muse.ai memulihkan thread
     * terakhir dari localStorage bersama → kelima worker numpuk di
     * SATU percakapan ("tumpang tindih", tes live 2026-12-08).
     *
     * v0.12.1 (berurutan, satu worker demi satu):
     *  1. Worker yang URL tersimpannya sudah thread asli
     *     (`/thread/<id>`) dilewati ("skipped") — threadnya dipertahankan.
     *  2. Yang lain: buka thread baru via router Next.js
     *     (`window.next.router.push('/thread/new')`); kalau router
     *     tidak tersedia, muat langsung `https://muse.ai/thread/new`.
     *  3. VERIFIKASI thread segar (URL `/thread/...` + 0 bubble user);
     *     kalau gagal, fallback terakhir klik tombol "New chat" lama.
     *
     * Hasil per worker lewat [cb]: "fresh" | "skipped" |
     * "clicked-unverified" | "not-found" | "timeout". GATE W1–W5
     * (probe live di HP Seed) yang memutuskan apakah worker
     * benar-benar independen; kalau gate gagal, JANGAN klaim berfungsi.
     */
    fun ensureDistinctConversations(cb: (List<Pair<Int, String>>) -> Unit) {
        val results = mutableListOf<Pair<Int, String>>()
        fun next(i: Int) {
            if (destroyed || i >= 5) {
                cb(results)
                return
            }
            val w = workers[i]
            val saved = DiskusiSessionStore.workerUrl(activity, i)
            if ((saved != null && isRealThreadUrl(saved)) ||
                w.state != WorkerState.READY
            ) {
                // Sudah punya thread sendiri, atau belum siap — jangan
                // diutak-atik (thread yang sudah ada dipertahankan).
                results.add(i to "skipped")
                next(i + 1)
                return
            }
            // Langkah 1 — thread baru via router Next.js.
            eval(i, w.panel.adapter.newThreadScript()) { raw ->
                if (destroyed) return@eval
                when (raw) {
                    "ok-router" -> pollFresh(i, tries = 0) { ok ->
                        finishDistinct(i, ok, results, ::next)
                    }
                    else -> {
                        // Langkah 2 — muat langsung /thread/new.
                        loadThreadNew(i)
                        pollFresh(i, tries = 0) { ok ->
                            finishDistinct(i, ok, results, ::next)
                        }
                    }
                }
            }
        }
        next(0)
    }

    /** URL thread asli (bukan home, bukan /thread/new yang belum berisi
     *  apa-apa). URL begini dipertahankan — worker sudah punya
     *  percakapannya sendiri. */
    private fun isRealThreadUrl(url: String): Boolean {
        val clean = url.substringBefore('?').substringBefore('#')
        return clean.contains("/thread/") &&
            !clean.endsWith("/thread/new") &&
            !clean.endsWith("/thread/new/")
    }

    /** Muat halaman thread baru langsung (fallback kalau router Next.js
     *  tidak tersedia di WebView ini). */
    private fun loadThreadNew(index: Int) {
        val w = workers[index]
        val url = "https://muse.ai/thread/new"
        Log.d(TAG, "worker=${w.panel.name} loadThreadNew $url")
        w.webView?.loadUrl(url)
    }

    /** Tunggu sampai worker [index] berada di thread segar (maks 10 dtk),
     *  lalu panggil [cb] dengan hasilnya. */
    private fun pollFresh(index: Int, tries: Int, cb: (Boolean) -> Unit) {
        val w = workers[index]
        if (destroyed) return
        eval(index, w.panel.adapter.freshThreadScript()) { hit ->
            if (destroyed) return@eval
            Log.d(TAG, "worker=${w.panel.name} fresh tries=$tries hit=$hit")
            when {
                hit == "1" -> cb(true)
                tries >= FRESH_MAX_TRIES -> cb(false)
                else -> {
                    lateinit var runnable: Runnable
                    runnable = Runnable {
                        pendingRunnables.remove(runnable)
                        pollFresh(index, tries + 1, cb)
                    }
                    pendingRunnables.add(runnable)
                    handler.postDelayed(runnable, FRESH_POLL_MS)
                }
            }
        }
    }

    /** Selesaikan satu worker di ensureDistinctConversations: kalau
     *  thread segar sudah terverifikasi → "fresh"; kalau belum, coba
     *  sekali klik tombol "New chat" lama, lalu verifikasi singkat. */
    private fun finishDistinct(
        index: Int,
        fresh: Boolean,
        results: MutableList<Pair<Int, String>>,
        next: (Int) -> Unit,
    ) {
        if (destroyed) return
        if (fresh) {
            results.add(index to "fresh")
            next(index + 1)
            return
        }
        val w = workers[index]
        eval(index, w.panel.adapter.newChatScript()) { raw ->
            if (destroyed) return@eval
            if (raw == "1") {
                pollFresh(index, tries = FRESH_MAX_TRIES - FRESH_LEGACY_TRIES) { ok2 ->
                    results.add(index to if (ok2) "fresh" else "clicked-unverified")
                    next(index + 1)
                }
            } else {
                Log.d(TAG, "worker=${w.panel.name} distinct FAILED raw=$raw")
                results.add(index to if (raw == "0") "not-found" else "timeout")
                next(index + 1)
            }
        }
    }

    companion object {
        private const val TAG = "DiskusiWorker"

        /** Satu panggilan JS paling lama menunggu jawaban (watchdog). */
        private const val EVAL_TIMEOUT_MS = 15_000L

        /** Verifikasi kirim: jeda antar pengecekan. */
        private const val VERIFY_POLL_MS = 500L

        /** Verifikasi kirim: maks pengecekan (20 x 500 ms = 10 detik). */
        private const val VERIFY_MAX_TRIES = 20

        /** Kirim bertahap: jeda setelah isi composer sebelum klik tombol
         *  kirim (supaya React mengaktifkan tombol). */
        private const val SEND_ENABLE_WAIT_MS = 500L

        /** Thread segar: jeda antar pengecekan. */
        private const val FRESH_POLL_MS = 500L

        /** Thread segar: maks pengecekan (20 x 500 ms = 10 detik). */
        private const val FRESH_MAX_TRIES = 20

        /** Thread segar via klik tombol lama: sisa pengecekan (8 x 500 ms
         *  = 4 detik). */
        private const val FRESH_LEGACY_TRIES = 8
    }
}
