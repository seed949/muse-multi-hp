package com.dorry.multimuse

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Ruangan Diskusi — satu ruangan, tiga AI (Dorry, Claude, Gemini),
 * seperti grup WA: tiap AI satu panel (tab), satu bar input bersama di
 * bawah, tombol "Kirim ke semua", alur "Minta dikoreksi", dan Mode
 * Estafet (AI saling menanggapi berantai).
 *
 * =====================================================================
 * ISOLASI — baca sebelum mengubah proses/layout:
 * Activity ini jalan di proses KHUSUS ":spaceDiskusi" (lihat manifest)
 * dengan suffix data WebView "spaceDiskusi" — folder
 * app_webview_spaceDiskusi, TERPISAH dari folder Space biasa
 * (app_webview_space1..7) dan dari proses dashboard. Jadi login Muse di
 * ruangan ini TIDAK bercampur dengan login Space mana pun.
 *
 * Ketiga panel berbagi SATU proses + SATU folder data ruangan — seperti
 * tiga tab di satu browser. Itu aman karena ketiganya situs BERBEDA
 * (muse.ai, claude.ai, gemini.google.com): cookie/localStorage
 * dipartisi per origin, jadi login Claude tidak bisa bocor ke Gemini
 * dan sebaliknya. Satu proses juga berarti "Kirim ke semua" dan
 * estafet bisa jalan tanpa IPC antar-proses (3 proses terpisah akan
 * butuh Messenger/AIDL — terlalu rumit untuk versi gampang ini).
 * Trade-off yang disadari: kalau satu panel crash render-nya, panel
 * lain tetap jalan (renderer WebView terpisah per WebView), tapi kalau
 * proses :spaceDiskusi sendiri dimatikan sistem karena RAM, ketiga
 * panel mati bersama — buka lagi ruangannya dan login tetap tersimpan.
 * =====================================================================
 *
 * KUNCI PIN: gerbang kunci sama seperti SpaceActivity — onCreate dan
 * onResume memeriksa LockStore; kalau terkunci, lempar ke LockActivity
 * (TARGET_DISKUSI) dan ruangan ini ditutup. Tidak ada jalan masuk ke
 * WebView ruangan tanpa buka kunci.
 *
 * BATASAN v1 (jujur, bukan bug):
 * - Panel HANYA untuk chat teks. Tidak ada upload file / download /
 *   izin kamera-mik-lokasi seperti SpaceActivity — mengetuk tombol
 *   lampiran di situs tidak akan membuka apa-apa. Kalau butuh kirim
 *   file, pakai Space biasa.
 * - Adapter JS per situs ada di DiskusiAdapters.kt dan FRAGILE (DOM
 *   situs bisa berubah). Kalau tombol kirim tidak bekerja di satu
 *   panel, ketik manual di panel itu — panel tetap WebView biasa.
 * - Mode estafet memakai HEURISTIK selesai (teks jawaban stabil +
 *   tidak ada tombol Stop) — lihat [waitForAnswer]. Bukan deteksi
 *   resmi dari situs, jadi bisa salah di kasus aneh; tombol STOP
 *   selalu tersedia.
 */
class DiskusiActivity : Activity() {

    companion object {
        /** Awalan pesan koreksi (alur "Minta dikoreksi"). */
        private const val CORRECTION_PREFIX =
            "Koreksi jawaban berikut ini, beri masukan dan perbaiki kalau ada yang salah:"

        /** Awalan tiap giliran estafet. */
        private const val RELAY_PREFIX = "Lanjutkan / tanggapi jawaban ini:"

        /** Jawaban yang diteruskan dipotong di sini supaya tidak membanjiri
         *  kotak input panel tujuan. */
        private const val MAX_FORWARD_CHARS = 4000

        /** Estafet: jeda antar pengecekan jawaban. */
        private const val POLL_MS = 4000L

        /** Jawaban dianggap selesai kalau teksnya tidak berubah selama
         *  ini banyak pengecekan berturut-turut DAN tidak ada tombol Stop. */
        private const val STABLE_POLLS_TO_DONE = 3

        /** Satu giliran estafet paling lama menunggu jawaban. */
        private const val ANSWER_TIMEOUT_MS = 150_000L

        /** Batas keras: ronde 1..3, urutan 2..4 panel, total giliran <= 12.
         *  Estafet TIDAK PERNAH jalan tanpa batas. */
        const val MAX_RELAY_ROUNDS = 3
        private const val MIN_ORDER_SIZE = 2
        private const val MAX_ORDER_SIZE = 4

        /** Hasil evaluateJavascript selalu string JSON — buka bungkusnya. */
        fun unquoteJs(raw: String?): String? {
            if (raw == null || raw == "null") return null
            return try {
                (JSONTokener(raw).nextValue() as? String) ?: raw
            } catch (e: Exception) {
                raw.trim().removeSurrounding("\"")
            }
        }
    }

    private val panels = DiskusiAdapters.PANELS

    private lateinit var webViews: Array<WebView?>
    private lateinit var tabButtons: Array<Button>
    private lateinit var container: FrameLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var inputText: EditText
    private lateinit var btnSendAll: Button
    private lateinit var btnCorrect: Button
    private lateinit var btnRelay: Button
    private lateinit var btnStop: Button

    private var currentTab = 0

    // ================= Mode estafet =================
    private enum class RelayState { IDLE, RUNNING }

    private var relayState = RelayState.IDLE
    private val relayHandler = Handler(Looper.getMainLooper())
    private var relayOrder: List<Int> = emptyList()
    private var relayRounds = 2
    private var relayTurnIndex = 0
    private var relayTotalTurns = 0
    private var relayPrevAnswer = ""
    private var relayTurnStartMs = 0L
    private var relayPollCount = 0
    private var relayStableCount = 0
    private var relayBaseline = ""
    private var relayBaselineSet = false
    private var relayLastSnapshot = ""
    private val transcript = mutableListOf<Pair<String, String>>()
    private var relayPollRunnable: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (MuseMultiApp.isolationFailed) {
            AlertDialog.Builder(this)
                .setTitle("Isolasi tidak didukung")
                .setMessage("HP tidak mendukung isolasi Ruangan Diskusi. Ruangan tidak dibuka supaya sesi akun tidak bocor ke Space lain.")
                .setPositiveButton("OK") { _, _ -> finish() }
                .setCancelable(false)
                .show()
            return
        }

        // Gerbang kunci — sebelum WebView dibuat (sama seperti SpaceActivity).
        if (checkLock()) return

        setContentView(R.layout.activity_diskusi)
        container = findViewById(R.id.diskusi_webview_container)
        progressBar = findViewById(R.id.diskusi_progress)
        inputText = findViewById(R.id.diskusi_input)
        btnSendAll = findViewById(R.id.btn_kirim_semua)
        btnCorrect = findViewById(R.id.btn_minta_koreksi)
        btnRelay = findViewById(R.id.btn_mode_estafet)
        btnStop = findViewById(R.id.btn_stop_estafet)

        findViewById<Button>(R.id.btn_reload_panel).setOnClickListener { reloadCurrentPanel() }
        tabButtons = arrayOf(
            findViewById(R.id.btn_tab_0),
            findViewById(R.id.btn_tab_1),
            findViewById(R.id.btn_tab_2),
        )
        tabButtons.forEachIndexed { index, button ->
            button.text = panels[index].name
            button.setOnClickListener { selectTab(index) }
        }

        btnSendAll.setOnClickListener { sendToAll() }
        btnCorrect.setOnClickListener { showCorrectionDialog() }
        btnRelay.setOnClickListener { showRelayDialog() }
        btnStop.setOnClickListener { stopRelay("Dihentikan manual.") }
        btnStop.visibility = View.GONE

        // Ketiga WebView dibuat di depan supaya halamannya sudah dimuat saat
        // Seed pindah tab (dan supaya login tiap panel bertahan selama
        // ruangan terbuka). Hanya tab aktif yang terlihat.
        webViews = Array(panels.size) { null }
        panels.forEachIndexed { index, panel ->
            val wv = createPanelWebView(panel)
            webViews[index] = wv
            container.addView(wv)
            wv.visibility = if (index == currentTab) View.VISIBLE else View.GONE
            wv.loadUrl(panel.url)
        }
        selectTab(0)
    }

    override fun onResume() {
        super.onResume()
        if (isFinishing) return
        checkLock()
    }

    override fun onPause() {
        LockStore.touchSession(this)
        super.onPause()
    }

    override fun onDestroy() {
        // Estafet tidak boleh jalan setelah ruangan mati.
        stopRelayInternal()
        webViews.forEach { wv ->
            try {
                container.removeView(wv)
                wv?.destroy()
            } catch (e: Exception) {
                // WebView sudah mati — lanjut.
            }
        }
        super.onDestroy()
    }

    /** Gerbang kunci v2 — sama seperti SpaceActivity. True = ruangan ditutup. */
    private fun checkLock(): Boolean {
        if (LockStore.needsLock(this)) {
            startActivity(LockActivity.intentFor(this, LockActivity.TARGET_DISKUSI, 0))
            finish()
            return true
        }
        LockStore.touchSession(this)
        return false
    }

    // ================= Panel / tab =================

    private fun createPanelWebView(panel: DiskusiAdapters.Panel): WebView {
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
            }

            override fun onRenderProcessGone(
                view: WebView,
                detail: RenderProcessGoneDetail,
            ): Boolean {
                runOnUiThread {
                    Toast.makeText(
                        this@DiskusiActivity,
                        "Panel ${panel.name} crash — tap ⟳ untuk muat ulang. Login aman.",
                        Toast.LENGTH_LONG,
                    ).show()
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

    private fun selectTab(index: Int) {
        if (index !in panels.indices) return
        currentTab = index
        webViews.forEachIndexed { i, wv ->
            wv?.visibility = if (i == index) View.VISIBLE else View.GONE
        }
        tabButtons.forEachIndexed { i, button ->
            val selected = i == index
            button.setBackgroundColor(
                if (selected) 0xFF0E9F8A.toInt() else 0xFFE0E0E0.toInt(),
            )
            button.setTextColor(
                if (selected) 0xFFFFFFFF.toInt() else 0xFF1A1A2E.toInt(),
            )
        }
    }

    private fun reloadCurrentPanel() {
        val wv = webViews.getOrNull(currentTab) ?: return
        wv.loadUrl(panels[currentTab].url)
        Toast.makeText(this, "Memuat ulang panel ${panels[currentTab].name}", Toast.LENGTH_SHORT).show()
    }

    // ================= Kirim via adapter JS =================

    /** Kirim [text] ke satu panel. Hasil: "ok" | "ok-enter" |
     *  "no-input" | "no-send" | "error:<pesan>" | "no-webview". */
    private fun sendToPanel(index: Int, text: String, onResult: (String) -> Unit) {
        val wv = webViews.getOrNull(index)
        if (wv == null) {
            onResult("no-webview")
            return
        }
        try {
            val script = panels[index].adapter.sendScript(JSONObject.quote(text))
            wv.evaluateJavascript(script) { raw ->
                onResult(unquoteJs(raw) ?: "error:tanpa jawaban")
            }
        } catch (e: Exception) {
            onResult("error:${e.message}")
        }
    }

    /** Baca pesan asisten terakhir dari satu panel ("") kalau tidak ketemu. */
    private fun readLastFromPanel(index: Int, onResult: (String) -> Unit) {
        val wv = webViews.getOrNull(index)
        if (wv == null) {
            onResult("")
            return
        }
        try {
            wv.evaluateJavascript(panels[index].adapter.readLastScript()) { raw ->
                onResult(unquoteJs(raw) ?: "")
            }
        } catch (e: Exception) {
            onResult("")
        }
    }

    /** "1" kalau panel sedang menjawab, "0" kalau tidak. */
    private fun isGeneratingPanel(index: Int, onResult: (Boolean) -> Unit) {
        val wv = webViews.getOrNull(index)
        if (wv == null) {
            onResult(false)
            return
        }
        try {
            wv.evaluateJavascript(panels[index].adapter.isGeneratingScript()) { raw ->
                onResult(unquoteJs(raw) == "1")
            }
        } catch (e: Exception) {
            onResult(false)
        }
    }

    /** Pesan toast yang jujur per hasil kirim — jangan diam kalau gagal. */
    private fun describeSendResult(panelName: String, result: String): String {
        return when {
            result == "ok" || result == "ok-enter" -> "$panelName: terkirim."
            result == "no-input" -> "$panelName: kotak chat tidak ketemu — mungkin belum login. Buka tab $panelName dan login dulu."
            result == "no-send" -> "$panelName: teks terisi tapi tombol kirim tidak ketemu — tekan Enter / tombol kirim manual di tab $panelName."
            result.startsWith("error:") -> "$panelName: gagal (${result.removePrefix("error:")})."
            else -> "$panelName: hasil tidak dikenal ($result)."
        }
    }

    // ================= Kirim ke semua =================

    private fun sendToAll() {
        if (relayState == RelayState.RUNNING) {
            Toast.makeText(this, "Estafet sedang jalan — hentikan dulu.", Toast.LENGTH_SHORT).show()
            return
        }
        val text = inputText.text.toString().trim()
        if (text.isEmpty()) {
            Toast.makeText(this, "Tulis dulu pesannya di bawah.", Toast.LENGTH_SHORT).show()
            return
        }
        val results = mutableListOf<String>()
        var done = 0
        panels.forEachIndexed { index, panel ->
            sendToPanel(index, text) { result ->
                results.add(describeSendResult(panel.name, result))
                done++
                if (done == panels.size) {
                    Toast.makeText(this, results.joinToString("\n"), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // ================= Minta dikoreksi =================

    private fun showCorrectionDialog() {
        if (relayState == RelayState.RUNNING) {
            Toast.makeText(this, "Estafet sedang jalan — hentikan dulu.", Toast.LENGTH_SHORT).show()
            return
        }
        val names = panels.map { it.name }.toTypedArray()
        var source = 0
        var target = 1
        AlertDialog.Builder(this)
            .setTitle("Minta dikoreksi")
            .setSingleChoiceItems(names, source) { _, which -> source = which }
            .setPositiveButton("Pilih yang mengoreksi") { _, _ ->
                val others = panels.indices.filter { it != source }
                AlertDialog.Builder(this)
                    .setTitle("Dikoreksi oleh siapa?")
                    .setSingleChoiceItems(
                        others.map { panels[it].name }.toTypedArray(), 0,
                    ) { _, _ -> }
                    .setPositiveButton("Minta dikoreksi") { dialog2, _ ->
                        val listView = (dialog2 as AlertDialog).listView
                        val picked = listView?.checkedItemPosition ?: 0
                        target = others.getOrElse(picked) { others.first() }
                        runCorrection(source, target)
                    }
                    .setNegativeButton("Batal", null)
                    .show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun runCorrection(source: Int, target: Int) {
        readLastFromPanel(source) { answer ->
            if (answer.isBlank()) {
                Toast.makeText(
                    this,
                    "Tidak bisa membaca jawaban ${panels[source].name} — mungkin belum ada jawaban, atau panel belum login. Coba lagi setelah AI selesai menjawab.",
                    Toast.LENGTH_LONG,
                ).show()
                return@readLastFromPanel
            }
            val forward = truncateForForward(answer)
            val message = "$CORRECTION_PREFIX\n\n$forward"
            sendToPanel(target, message) { result ->
                Toast.makeText(
                    this,
                    describeSendResult(panels[target].name, result),
                    Toast.LENGTH_LONG,
                ).show()
                if (result == "ok" || result == "ok-enter") {
                    selectTab(target)
                }
            }
        }
    }

    private fun truncateForForward(text: String): String {
        return if (text.length > MAX_FORWARD_CHARS) {
            text.take(MAX_FORWARD_CHARS) + "\n\n[…dipotong, jawaban asli lebih panjang…]"
        } else {
            text
        }
    }

    // ================= Mode estafet =================
    //
    // Alur: pesan pembuka (dari bar input) → panel pertama di urutan →
    // tunggu jawabannya selesai → teruskan ke panel berikut dengan
    // awalan RELAY_PREFIX → begitu sampai giliran habis (urutan × ronde).
    // Berhenti sendiri + tampilkan transkrip. STOP darurat kapan saja.
    //
    // "Selesai menjawab" = HEURISTIK (lihat waitForAnswer): teks jawaban
    // terakhir tidak berubah selama 3 pengecekan berturut-turut (4 detik
    // sekali) DAN tidak ada tombol Stop yang terlihat. Bukan sinyal resmi
    // dari situs — kalau situsnya tidak menampilkan tombol Stop, yang
    // menentukan hanya kestabilan teks. Timeout 150 detik per giliran.
    //
    // BIAYA KUOTA: tiap giliran = 1x kirim + 1x jawaban penuh di AI yang
    // bersangkutan. Estafet 2 ronde × urutan 3 panel = 6 jawaban penuh.
    // Ini fitur BOROS KUOTA — dipakai seperlunya saja. Peringatan yang
    // sama tampil di dialog sebelum mulai.

    private fun showRelayDialog() {
        if (relayState == RelayState.RUNNING) {
            Toast.makeText(this, "Estafet sudah jalan.", Toast.LENGTH_SHORT).show()
            return
        }
        val opening = inputText.text.toString().trim()
        if (opening.isEmpty()) {
            Toast.makeText(this, "Tulis dulu pesan pembuka di bawah.", Toast.LENGTH_SHORT).show()
            return
        }

        val order = mutableListOf<Int>()
        var rounds = 2

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 16)
        }
        val warn = TextView(this).apply {
            text = "Tiap giliran memakan 1 jawaban penuh dari AI yang bersangkutan — estafet ini BOROS KUOTA. Pakai seperlunya saja."
            textSize = 14f
            setTextColor(0xFFB00020.toInt())
        }
        root.addView(warn)
        val orderLabel = TextView(this).apply {
            text = "Urutan: (belum ada — ketuk nama AI di bawah)"
            textSize = 15f
            setPadding(0, 24, 0, 8)
        }
        root.addView(orderLabel)
        val chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        panels.forEachIndexed { index, panel ->
            val chip = Button(this).apply {
                text = panel.name
                setOnClickListener {
                    if (order.size >= MAX_ORDER_SIZE) {
                        Toast.makeText(
                            this@DiskusiActivity,
                            "Urutan maksimal $MAX_ORDER_SIZE panel.",
                            Toast.LENGTH_SHORT,
                        ).show()
                        return@setOnClickListener
                    }
                    order.add(index)
                    orderLabel.text = "Urutan: " + order.joinToString(" → ") { panels[it].name }
                }
            }
            chipRow.addView(chip)
        }
        root.addView(chipRow)
        val clearBtn = Button(this).apply {
            text = "Hapus urutan"
            setOnClickListener {
                order.clear()
                orderLabel.text = "Urutan: (belum ada — ketuk nama AI di bawah)"
            }
        }
        root.addView(clearBtn)
        val roundsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 16, 0, 0)
        }
        val roundsLabel = TextView(this).apply {
            text = "Ronde: $rounds (maks $MAX_RELAY_ROUNDS)"
            textSize = 15f
            setPadding(0, 0, 24, 0)
        }
        val minusBtn = Button(this).apply {
            text = "−"
            setOnClickListener {
                if (rounds > 1) {
                    rounds--
                    roundsLabel.text = "Ronde: $rounds (maks $MAX_RELAY_ROUNDS)"
                }
            }
        }
        val plusBtn = Button(this).apply {
            text = "+"
            setOnClickListener {
                if (rounds < MAX_RELAY_ROUNDS) {
                    rounds++
                    roundsLabel.text = "Ronde: $rounds (maks $MAX_RELAY_ROUNDS)"
                }
            }
        }
        roundsRow.addView(roundsLabel)
        roundsRow.addView(minusBtn)
        roundsRow.addView(plusBtn)
        root.addView(roundsRow)
        val totalHint = TextView(this).apply {
            text = "Contoh: Claude → Dorry → Claude, 2 ronde = 6 giliran."
            textSize = 13f
            setPadding(0, 16, 0, 0)
        }
        root.addView(totalHint)

        AlertDialog.Builder(this)
            .setTitle("Mode estafet")
            .setView(root)
            .setPositiveButton("Mulai estafet") { _, _ ->
                when {
                    order.size < MIN_ORDER_SIZE ->
                        Toast.makeText(
                            this,
                            "Pilih minimal $MIN_ORDER_SIZE panel untuk urutan.",
                            Toast.LENGTH_SHORT,
                        ).show()
                    else -> startRelay(order.toList(), rounds, opening)
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun startRelay(order: List<Int>, rounds: Int, opening: String) {
        relayOrder = order
        relayRounds = rounds
        relayTurnIndex = 0
        relayTotalTurns = order.size * rounds
        relayPrevAnswer = ""
        transcript.clear()
        relayState = RelayState.RUNNING
        setRelayUiRunning(true)
        Toast.makeText(
            this,
            "Estafet mulai: ${order.joinToString(" → ") { panels[it].name }}, $rounds ronde " +
                "($relayTotalTurns giliran).",
            Toast.LENGTH_LONG,
        ).show()
        runTurn(opening)
    }

    /** Satu giliran: kirim pesan ke panel urutan sekarang, lalu tunggu jawabannya. */
    private fun runTurn(text: String) {
        if (relayState != RelayState.RUNNING) return
        if (relayTurnIndex >= relayTotalTurns) {
            finishRelay("Estafet selesai — $relayTotalTurns giliran.")
            return
        }
        val targetIndex = relayOrder[relayTurnIndex % relayOrder.size]
        val targetName = panels[targetIndex].name
        selectTab(targetIndex)
        sendToPanel(targetIndex, text) { result ->
            if (relayState != RelayState.RUNNING) return@sendToPanel
            if (result != "ok" && result != "ok-enter") {
                finishRelay(
                    "Estafet BERHENTI di giliran ${relayTurnIndex + 1} " +
                        "($targetName): ${describeSendResult(targetName, result)}",
                )
                return@sendToPanel
            }
            // Catat jawaban terakhir SEBELUM giliran ini sebagai baseline —
            // supaya jawaban lama tidak dikira jawaban baru.
            readLastFromPanel(targetIndex) { baseline ->
                if (relayState != RelayState.RUNNING) return@readLastFromPanel
                relayBaseline = baseline
                relayBaselineSet = true
                relayLastSnapshot = baseline
                relayStableCount = 0
                relayPollCount = 0
                relayTurnStartMs = System.currentTimeMillis()
                scheduleAnswerPoll(targetIndex)
            }
        }
    }

    private fun scheduleAnswerPoll(targetIndex: Int) {
        val runnable = object : Runnable {
            override fun run() {
                pollAnswer(targetIndex, this)
            }
        }
        relayPollRunnable = runnable
        relayHandler.postDelayed(runnable, POLL_MS)
    }

    /** Satu pengecekan: apakah jawaban panel ini sudah selesai? */
    private fun pollAnswer(targetIndex: Int, self: Runnable) {
        if (relayState != RelayState.RUNNING) return
        val targetName = panels[targetIndex].name
        if (System.currentTimeMillis() - relayTurnStartMs > ANSWER_TIMEOUT_MS) {
            finishRelay(
                "Estafet BERHENTI di giliran ${relayTurnIndex + 1} ($targetName): " +
                    "menunggu jawaban lebih dari ${ANSWER_TIMEOUT_MS / 1000} detik. " +
                    "Panel mungkin masih menjawab atau jawabannya tidak terbaca.",
            )
            return
        }
        readLastFromPanel(targetIndex) { text ->
            if (relayState != RelayState.RUNNING) return@readLastFromPanel
            isGeneratingPanel(targetIndex) { generating ->
                if (relayState != RelayState.RUNNING) return@isGeneratingPanel
                relayPollCount++
                val isNew = text.isNotBlank() &&
                    (!relayBaselineSet || text != relayBaseline)
                if (!isNew) {
                    // Belum ada jawaban baru — tunggu lagi (bukan gagal).
                    relayStableCount = 0
                } else if (generating) {
                    // Masih mengetik — catat, tapi jangan hitung stabil.
                    relayLastSnapshot = text
                    relayStableCount = 0
                } else if (text == relayLastSnapshot) {
                    relayStableCount++
                } else {
                    relayLastSnapshot = text
                    relayStableCount = 0
                }
                // Minimal 2 pengecekan sebelum boleh selesai — supaya teks
                // lama yang kebetulan stabil tidak langsung dikira jawaban.
                if (relayPollCount >= 2 && isNew && relayStableCount >= STABLE_POLLS_TO_DONE) {
                    onTurnAnswered(targetIndex, text)
                } else {
                    relayHandler.postDelayed(self, POLL_MS)
                }
            }
        }
    }

    /** Jawaban giliran ini selesai — catat, teruskan ke giliran berikut. */
    private fun onTurnAnswered(targetIndex: Int, answer: String) {
        if (relayState != RelayState.RUNNING) return
        val targetName = panels[targetIndex].name
        transcript.add(targetName to answer)
        relayPrevAnswer = answer
        relayTurnIndex++
        if (relayTurnIndex >= relayTotalTurns) {
            finishRelay("Estafet selesai — $relayTotalTurns giliran.")
            return
        }
        val forward = truncateForForward(answer)
        runTurn("$RELAY_PREFIX\n\n$forward")
    }

    /** STOP darurat (tombol) — berhenti kapan saja, tampilkan transkrip. */
    private fun stopRelay(reason: String) {
        if (relayState != RelayState.RUNNING) return
        stopRelayInternal()
        relayState = RelayState.IDLE
        setRelayUiRunning(false)
        Toast.makeText(this, "Estafet dihentikan. $reason", Toast.LENGTH_LONG).show()
        showTranscriptDialog("Estafet dihentikan di giliran ${relayTurnIndex + 1} dari $relayTotalTurns.")
    }

    /** Berhenti tanpa transkrip (dipakai finishRelay + onDestroy). */
    private fun stopRelayInternal() {
        relayPollRunnable?.let { relayHandler.removeCallbacks(it) }
        relayPollRunnable = null
    }

    private fun finishRelay(status: String) {
        stopRelayInternal()
        relayState = RelayState.IDLE
        setRelayUiRunning(false)
        Toast.makeText(this, status, Toast.LENGTH_LONG).show()
        showTranscriptDialog(status)
    }

    private fun setRelayUiRunning(running: Boolean) {
        btnStop.visibility = if (running) View.VISIBLE else View.GONE
        btnSendAll.isEnabled = !running
        btnCorrect.isEnabled = !running
        btnRelay.isEnabled = !running
    }

    /** Transkrip lengkap estafet — tampil di dialog, bisa disalin. */
    private fun showTranscriptDialog(status: String) {
        if (transcript.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Transkrip estafet")
                .setMessage("$status\n\nBelum ada jawaban yang tercatat.")
                .setPositiveButton("Tutup", null)
                .show()
            return
        }
        val text = buildString {
            append(status)
            append("\n\n")
            transcript.forEachIndexed { i, (name, answer) ->
                append("Giliran ${i + 1} — $name:\n")
                append(answer)
                append("\n\n")
            }
        }
        val scroll = ScrollView(this)
        val view = TextView(this).apply {
            this.text = text
            textSize = 14f
            setPadding(48, 32, 48, 32)
        }
        scroll.addView(view)
        AlertDialog.Builder(this)
            .setTitle("Transkrip estafet (${transcript.size} giliran)")
            .setView(scroll)
            .setPositiveButton("Salin transkrip") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Transkrip estafet", text))
                Toast.makeText(this, "Transkrip disalin.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    // ================= Back =================

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (relayState == RelayState.RUNNING) {
            // Back pertama saat estafet jalan = STOP (bukan keluar ruangan).
            stopRelay("Dihentikan dengan tombol Back.")
            return
        }
        val wv = webViews.getOrNull(currentTab)
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            super.onBackPressed()
        }
    }
}
