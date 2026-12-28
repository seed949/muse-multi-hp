package com.dorry.multimuse

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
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
import androidx.core.content.ContextCompat
import com.dorry.multimuse.data.ThemeFile
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Ruangan Diskusi — satu ruangan, enam panel (5 Muse + Claude),
 * seperti grup WA: tiap AI satu panel (tab), satu bar input bersama di
 * bawah, tombol "Kirim ke semua", alur "Minta dikoreksi", dan Mode
 * Estafet (AI saling menanggapi berantai). Panel bisa diganti namanya
 * (tekan lama tab).
 *
 * =====================================================================
 * ISOLASI — baca sebelum mengubah proses/layout:
 * v0.11.0: SATU PROSES PER PANEL — bukan lagi satu proses ruangan.
 * Alasannya: lima panel Muse login ke SITUS YANG SAMA (muse.ai), dan
 * cookie WebView dipakai bersama dalam satu proses — lima panel dalam
 * satu proses berarti lima login yang sama (satu login menimpa yang
 * lain). Jadi tiap panel adalah subclass Activity sendiri di prosesnya
 * sendiri (:spaceDiskusiMuse1..5, :spaceDiskusiClaude) dengan suffix
 * data WebView sendiri (app_webview_spaceDiskusiMuse1, dst.).
 * Suffix-suffix itu lolos guard startsWith("space") yang sudah ada di
 * MuseMultiApp — TANPA mengubah file itu.
 *
 * Tiap instance Activity menampilkan SATU WebView (panelnya sendiri)
 * + UI ruangan yang sama (6 tab + bar input + tombol). Pindah tab =
 * startActivity ke Activity panel tujuan dengan
 * FLAG_ACTIVITY_REORDER_TO_FRONT — JANGAN pakai launchMode singleTask
 * untuk panel: singleTask akan MEMATIKAN activity di atas target saat
 * pindah tab (dan WebView panel itu ikut mati). Semua peluncuran panel
 * WAJIB lewat switchToPanel / launchRoom yang memakai flag itu.
 *
 * Komunikasi antar-panel (kirim ke semua, koreksi, estafet) lewat
 * broadcast EKSPLISIT (setPackage, aksi DISKUSI_CMD / DISKUSI_RES):
 * perintah "send" / "read" / "generating" + seq unik, jawaban dibalas
 * lewat broadcast dengan seq yang sama. Kalau proses panel tujuan
 * sudah dimatikan sistem, perintah tidak berbalas → timeout jujur
 * ("timeout") — tidak pernah pura-pura terkirim. Buka lagi tab panel
 * itu dan panel hidup lagi (login tersimpan di cookie).
 *
 * Keluar ruangan (Back tanpa history WebView): broadcast DISKUSI_EXIT
 * → SEMUA instance panel finish → kembali ke dashboard.
 *
 * Estafet TIDAK LAGI memindah tab otomatis (v0.10.0 memindah WebView
 * yang terlihat tiap giliran — di multi-proses itu berarti meluncurkan
 * Activity lain tiap giliran dan tombol STOP pindah pemilik). Estafet
 * jalan di instance tempat ia dimulai; instance lain diberitahu lewat
 * broadcast DISKUSI_RELAY_STATE + toast ("Estafet sedang jalan...
 * Buka tab X untuk menghentikan").
 *
 * Trade-off yang disadari: 6 proses WebView = RAM lebih besar dari
 * v0.10.0 (3 panel 1 proses). Kalau sistem mematikan proses panel di
 * latar belakang karena RAM, panel itu tinggal dibuka lagi dari
 * tabnya — login tetap tersimpan.
 * =====================================================================
 *
 * KUNCI PIN: gerbang kunci sama seperti SpaceActivity — onCreate dan
 * onResume memeriksa LockStore; kalau terkunci, lempar ke LockActivity
 * (TARGET_DISKUSI) dan instance panel ini ditutup. Tidak ada jalan
 * masuk ke WebView ruangan tanpa buka kunci. LockActivity setelah buka
 * kunci membuka lagi DiskusiMuse1Activity (tab pertama).
 *
 * GANTI NAMA PANEL: tekan lama tab → dialog → nama tersimpan di
 * diskusi_panel_names.json (DiskusiPanelNames) dan dipakai di tab,
 * picker "Minta dikoreksi", dan picker urutan estafet. Nama default:
 * Muse 1..Muse 5, Claude.
 *
 * BATASAN (jujur, bukan bug):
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
open class DiskusiActivity : Activity() {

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

        // ============ IPC antar-proses panel (broadcast eksplisit) ============
        const val ACTION_CMD = "com.dorry.multimuse.DISKUSI_CMD"
        const val ACTION_RES = "com.dorry.multimuse.DISKUSI_RES"
        const val ACTION_NAMES = "com.dorry.multimuse.DISKUSI_NAMES"
        const val ACTION_EXIT = "com.dorry.multimuse.DISKUSI_EXIT"
        const val ACTION_RELAY_STATE = "com.dorry.multimuse.DISKUSI_RELAY_STATE"

        private const val CMD_SEND = "send"
        private const val CMD_READ = "read"
        private const val CMD_GENERATING = "generating"

        private const val EXTRA_TARGET = "target"
        private const val EXTRA_FROM = "from"
        private const val EXTRA_SEQ = "seq"
        private const val EXTRA_CMD = "cmd"
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_RESULT = "result"
        private const val EXTRA_RUNNING = "running"

        /** Perintah kirim ke panel lain paling lama menunggu balasan. */
        private const val CMD_TIMEOUT_SEND_MS = 10_000L

        /** Perintah baca / cek-mengetik paling lama menunggu balasan. */
        private const val CMD_TIMEOUT_READ_MS = 8_000L

        /** Activity per panel, seurutan dengan DiskusiAdapters.PANELS. */
        private val PANEL_ACTIVITIES: List<Class<out DiskusiActivity>> = listOf(
            DiskusiMuse1Activity::class.java,
            DiskusiMuse2Activity::class.java,
            DiskusiMuse3Activity::class.java,
            DiskusiMuse4Activity::class.java,
            DiskusiMuse5Activity::class.java,
            DiskusiClaudeActivity::class.java,
        )

        fun activityClassFor(index: Int): Class<out DiskusiActivity> =
            PANEL_ACTIVITIES[index]

        /** Buka ruangan: luncurkan keenam panel (urutan terbalik supaya
         *  Muse 1 berakhir di atas) — semua proses + WebView mulai jalan
         *  supaya "Kirim ke semua" langsung bisa ke semua panel. */
        fun launchRoom(context: Context) {
            val order = listOf(5, 4, 3, 2, 1, 0) // Claude, Muse 5..Muse 1
            for (i in order) {
                val intent = Intent(context, activityClassFor(i))
                    .addFlags(
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION,
                    )
                context.startActivity(intent)
            }
        }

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

    /** Index panel yang ditampilkan instance ini (0..5). Di-override
     *  subclass — JANGAN pernah membuat instance DiskusiActivity
     *  langsung (tidak ada di manifest). */
    protected open val panelIndex: Int = 0

    private val panels = DiskusiAdapters.PANELS

    /** Nama tampil panel [index] — nama ubahan kalau ada, kalau tidak
     *  nama default. Dipakai di SEMUA teks yang dilihat pengguna. */
    private fun displayName(index: Int): String =
        DiskusiPanelNames.displayName(this, index)

    private var panelWebView: WebView? = null
    private lateinit var tabButtons: Array<Button>
    private lateinit var container: FrameLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var inputText: EditText
    private lateinit var btnSendAll: Button
    private lateinit var btnCorrect: Button
    private lateinit var btnRelay: Button
    private lateinit var btnStop: Button

    // ================= IPC antar-proses =================
    private var cmdSeq = System.currentTimeMillis()
    private val ipcHandler = Handler(Looper.getMainLooper())
    private data class PendingCmd(
        val timeoutRunnable: Runnable,
        val onResult: (String) -> Unit,
    )
    private val pendingCmds = mutableMapOf<Long, PendingCmd>()
    private var ipcReceiver: BroadcastReceiver? = null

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
                .setMessage("HP tidak mendukung isolasi 6 Tab. Tab tidak dibuka supaya sesi akun tidak bocor ke Space lain.")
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

        findViewById<Button>(R.id.btn_reload_panel).setOnClickListener { reloadOwnPanel() }
        tabButtons = arrayOf(
            findViewById(R.id.btn_tab_0),
            findViewById(R.id.btn_tab_1),
            findViewById(R.id.btn_tab_2),
            findViewById(R.id.btn_tab_3),
            findViewById(R.id.btn_tab_4),
            findViewById(R.id.btn_tab_5),
        )
        tabButtons.forEachIndexed { index, button ->
            button.text = displayName(index)
            button.setOnClickListener { switchToPanel(index) }
            button.setOnLongClickListener { showRenameDialog(index); true }
        }

        btnSendAll.setOnClickListener { sendToAll() }
        btnCorrect.setOnClickListener { showCorrectionDialog() }
        btnRelay.setOnClickListener { showRelayDialog() }
        btnStop.setOnClickListener { stopRelay("Dihentikan manual.") }
        btnStop.visibility = View.GONE

        registerIpcReceiver()

        // Instance ini HANYA membuat WebView panelnya sendiri — panel
        // lain hidup di prosesnya masing-masing.
        val wv = createPanelWebView(panels[panelIndex])
        panelWebView = wv
        container.addView(wv)
        wv.loadUrl(panels[panelIndex].url)
        applyDiskusiTheme()
    }

    override fun onResume() {
        super.onResume()
        if (isFinishing) return
        if (checkLock()) return
        // Nama panel bisa berubah dari instance lain selagi instance ini
        // di latar — baca segar setiap kali kembali ke depan.
        if (::tabButtons.isInitialized) applyDiskusiTheme()
        panelWebView?.let { applyChatTint(it) }
    }

    override fun onPause() {
        LockStore.touchSession(this)
        super.onPause()
    }

    override fun onDestroy() {
        // Estafet tidak boleh jalan setelah instance pemiliknya mati.
        stopRelayInternal()
        ipcReceiver?.let {
            try { unregisterReceiver(it) } catch (e: Exception) { /* sudah dilepas */ }
            ipcReceiver = null
        }
        panelWebView?.let { wv ->
            try {
                if (::container.isInitialized) container.removeView(wv)
                wv.destroy()
            } catch (e: Exception) {
                // WebView sudah mati — lanjut.
            }
        }
        panelWebView = null
        super.onDestroy()
    }

    /** Gerbang kunci v2 — sama seperti SpaceActivity. True = instance ini ditutup. */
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
        wv.setInitialScale(
            ThemeSync.chatFont(ThemeFile.read(this)).viewScale,
        )
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                progressBar.visibility = View.GONE
                // v0.18.8: lapisan warna chat mengikuti tema (bila
                // menyala; skripnya sendiri hanya jalan di muse.ai,
                // panel Claude/Discord tidak disentuh).
                applyChatTint(view)
            }

            override fun onRenderProcessGone(
                view: WebView,
                detail: RenderProcessGoneDetail,
            ): Boolean {
                runOnUiThread {
                    Toast.makeText(
                        this@DiskusiActivity,
                        "Panel ${displayName(panelIndex)} crash — tap ⟳ untuk muat ulang. Login aman.",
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

    /** Sorot tab instance ini + perbarui semua label tab (nama bisa
     *  berubah dari instance lain). */
    private fun refreshTabs() {
        val v = currentVariant()
        tabButtons.forEachIndexed { i, button ->
            button.text = displayName(i)
            val selected = i == panelIndex
            button.background = if (selected) {
                GradientDrawable(
                    GradientDrawable.Orientation.TL_BR, v.primaryStops,
                ).apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 12f * resources.displayMetrics.density
                }
            } else {
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 12f * resources.displayMetrics.density
                    setColor(v.cardStops[0])
                    setStroke(1, v.accentSoft)
                }
            }
            button.setTextColor(if (selected) v.onPrimary else v.text)
        }
    }

    /**
     * v0.18.8: warnai chat mengikuti tema di panel Muse. Mati =
     * lapisan dicabut tanpa muat ulang. Ganti tema di dashboard lalu
     * kembali ke ruangan ini langsung mengubah warna chat.
     */
    private fun applyChatTint(wv: WebView) {
        try {
            val raw = ThemeFile.read(this)
            val chatView = ThemeSync.chatFont(raw)
            wv.settings.textZoom = chatView.textZoom
            wv.evaluateJavascript(ChatTint.viewScript(chatView), null)
            if (ThemeSync.chatTint(raw)) {
                wv.evaluateJavascript(ChatTint.applyScript(ThemeSync.palette(raw)), null)
            } else {
                wv.evaluateJavascript(ChatTint.removeScript(), null)
            }
        } catch (e: Exception) {
            // Lapisan warna gagal tidak boleh mengganggu ruangan.
        }
    }

    /** v0.18.7: tema aplikasi dibaca dari file bersama (proses sendiri). */
    private fun currentVariant(): ThemeVariant {
        val raw = ThemeFile.read(this)
        return ThemeSync.palette(raw).variant(ThemeSync.isDark(raw))
    }

    /** Terapkan tema ke ruangan diskusi: latar, bilah atas, tab,
     *  petunjuk, kotak input, dan tombol aksi. */
    private fun applyDiskusiTheme() {
        try {
            val v = currentVariant()
            SystemBars.paint(this, v.deep)
            findViewById<View>(R.id.diskusi_root).background =
                Metallic.background(v)
            findViewById<View>(R.id.diskusi_topbar).setBackgroundColor(v.deep)
            findViewById<TextView>(R.id.diskusi_title)
                .setTextColor(0xFFFFFFFF.toInt())
            findViewById<Button>(R.id.btn_reload_panel)
                .setTextColor(0xFFFFFFFF.toInt())
            findViewById<TextView>(R.id.diskusi_hint).setTextColor(v.muted)
            inputText.background = Metallic.card(
                v, 14f * resources.displayMetrics.density,
            )
            inputText.setTextColor(v.text)
            inputText.setHintTextColor(v.muted)
            btnSendAll.background = Metallic.primaryButton(
                v, 14f * resources.displayMetrics.density,
            )
            btnSendAll.setTextColor(v.onPrimary)
            listOf(btnCorrect, btnRelay).forEach { btn ->
                btn.background = Metallic.card(
                    v, 14f * resources.displayMetrics.density,
                )
                btn.setTextColor(v.text)
            }
            // Tombol STOP tetap merah darurat di semua tema.
            refreshTabs()
        } catch (e: Exception) {
            // Tema gagal diterapkan tidak boleh mengganggu ruangan.
        }
    }

    /** Pindah ke panel lain: bawa Activity panel itu ke depan (atau
     *  buat kalau prosesnya sudah dimatikan sistem). REORDER_TO_FRONT
     *  penting — tanpa flag ini, launchMode akan mematikan instance di
     *  atas target. JANGAN launch panel tanpa flag ini. */
    private fun switchToPanel(index: Int) {
        if (index == panelIndex) return
        val intent = Intent(this, activityClassFor(index))
            .addFlags(
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION,
            )
        startActivity(intent)
    }

    private fun reloadOwnPanel() {
        val wv = panelWebView ?: return
        wv.loadUrl(panels[panelIndex].url)
        Toast.makeText(this, "Memuat ulang panel ${displayName(panelIndex)}", Toast.LENGTH_SHORT).show()
    }

    /** Tekan lama tab → ganti nama panel (tersimpan, dipakai di semua
     *  instance). */
    private fun showRenameDialog(index: Int) {
        val current = displayName(index)
        val input = EditText(this).apply {
            setText(current)
            setSelection(current.length)
            filters = arrayOf(InputFilter.LengthFilter(DiskusiPanelNames.MAX_NAME_LENGTH))
            setPadding(48, 32, 48, 16)
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.diskusi_rename_title))
            .setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) {
                    Toast.makeText(this, "Nama tidak boleh kosong.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (DiskusiPanelNames.setName(this, index, name)) {
                    refreshTabs()
                    sendBroadcast(Intent(ACTION_NAMES).apply { setPackage(packageName) })
                } else {
                    Toast.makeText(this, "Nama panel gagal disimpan.", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // ================= IPC antar-proses =================

    private fun registerIpcReceiver() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    ACTION_CMD -> {
                        val target = intent.getIntExtra(EXTRA_TARGET, -1)
                        if (target != panelIndex) return
                        val seq = intent.getLongExtra(EXTRA_SEQ, -1L)
                        val from = intent.getIntExtra(EXTRA_FROM, -1)
                        when (intent.getStringExtra(EXTRA_CMD)) {
                            CMD_SEND -> {
                                val text = intent.getStringExtra(EXTRA_TEXT) ?: ""
                                sendToOwnPanel(text) { result -> sendResult(seq, from, result) }
                            }
                            CMD_READ -> {
                                readLastFromOwnPanel { result -> sendResult(seq, from, result) }
                            }
                            CMD_GENERATING -> {
                                isGeneratingOwnPanel { generating ->
                                    sendResult(seq, from, if (generating) "1" else "0")
                                }
                            }
                        }
                    }
                    ACTION_RES -> {
                        // Hanya instance yang mengeluarkan perintah ini yang
                        // memproses balasannya (seq miliknya).
                        if (intent.getIntExtra(EXTRA_FROM, -1) != panelIndex) return
                        val seq = intent.getLongExtra(EXTRA_SEQ, -1L)
                        val pending = pendingCmds.remove(seq) ?: return
                        ipcHandler.removeCallbacks(pending.timeoutRunnable)
                        pending.onResult(intent.getStringExtra(EXTRA_RESULT) ?: "")
                    }
                    ACTION_NAMES -> refreshTabs()
                    ACTION_EXIT -> finish()
                    ACTION_RELAY_STATE -> {
                        val running = intent.getBooleanExtra(EXTRA_RUNNING, false)
                        val owner = intent.getIntExtra(EXTRA_FROM, -1)
                        if (running && owner != panelIndex && relayState == RelayState.IDLE) {
                            try {
                                Toast.makeText(
                                    this@DiskusiActivity,
                                    "Estafet sedang jalan (dimulai dari panel ${displayName(owner)}). " +
                                        "Buka tab ${displayName(owner)} untuk menghentikan.",
                                    Toast.LENGTH_LONG,
                                ).show()
                            } catch (e: Exception) {
                                // Toast best-effort — estafet tetap jalan.
                            }
                        }
                    }
                }
            }
        }
        ipcReceiver = receiver
        val filter = IntentFilter().apply {
            addAction(ACTION_CMD)
            addAction(ACTION_RES)
            addAction(ACTION_NAMES)
            addAction(ACTION_EXIT)
            addAction(ACTION_RELAY_STATE)
        }
        // Android 13+ (targetSdk 35): registerReceiver 2-argumen tanpa flag
        // melempar SecurityException untuk broadcast custom — crash instan
        // saat ruangan dibuka. Broadcast ini antar-proses dalam aplikasi
        // sendiri (explicit), jadi RECEIVER_NOT_EXPORTED benar + lebih aman.
        ContextCompat.registerReceiver(
            this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    /** Kirim perintah ke panel lain. Timeout → onResult("timeout"). */
    private fun sendCommand(
        target: Int,
        cmd: String,
        text: String?,
        timeoutMs: Long,
        onResult: (String) -> Unit,
    ) {
        val seq = cmdSeq++
        val timeoutRunnable = Runnable {
            pendingCmds.remove(seq)
            onResult("timeout")
        }
        pendingCmds[seq] = PendingCmd(timeoutRunnable, onResult)
        ipcHandler.postDelayed(timeoutRunnable, timeoutMs)
        val intent = Intent(ACTION_CMD).apply {
            setPackage(packageName)
            putExtra(EXTRA_TARGET, target)
            putExtra(EXTRA_FROM, panelIndex)
            putExtra(EXTRA_SEQ, seq)
            putExtra(EXTRA_CMD, cmd)
            if (text != null) putExtra(EXTRA_TEXT, text)
        }
        sendBroadcast(intent)
    }

    private fun sendResult(seq: Long, requester: Int, result: String) {
        val intent = Intent(ACTION_RES).apply {
            setPackage(packageName)
            putExtra(EXTRA_SEQ, seq)
            putExtra(EXTRA_FROM, requester)
            putExtra(EXTRA_RESULT, result)
        }
        sendBroadcast(intent)
    }

    private fun broadcastRelayState(running: Boolean) {
        sendBroadcast(Intent(ACTION_RELAY_STATE).apply {
            setPackage(packageName)
            putExtra(EXTRA_RUNNING, running)
            putExtra(EXTRA_FROM, panelIndex)
        })
    }

    // ================= Kirim / baca via WebView SENDIRI =================

    /** Kirim [text] ke WebView panel instance ini. Hasil: "ok" |
     *  "ok-enter" | "no-input" | "no-send" | "error:<pesan>" |
     *  "no-webview". */
    private fun sendToOwnPanel(text: String, onResult: (String) -> Unit) {
        val wv = panelWebView
        if (wv == null) {
            onResult("no-webview")
            return
        }
        try {
            val script = panels[panelIndex].adapter.sendScript(JSONObject.quote(text))
            wv.evaluateJavascript(script) { raw ->
                onResult(unquoteJs(raw) ?: "error:tanpa jawaban")
            }
        } catch (e: Exception) {
            onResult("error:${e.message}")
        }
    }

    /** Baca pesan asisten terakhir dari WebView panel instance ini
     *  ("") kalau tidak ketemu. */
    private fun readLastFromOwnPanel(onResult: (String) -> Unit) {
        val wv = panelWebView
        if (wv == null) {
            onResult("")
            return
        }
        try {
            wv.evaluateJavascript(panels[panelIndex].adapter.readLastScript()) { raw ->
                onResult(unquoteJs(raw) ?: "")
            }
        } catch (e: Exception) {
            onResult("")
        }
    }

    /** "1" kalau panel instance ini sedang menjawab, "0" kalau tidak. */
    private fun isGeneratingOwnPanel(onResult: (Boolean) -> Unit) {
        val wv = panelWebView
        if (wv == null) {
            onResult(false)
            return
        }
        try {
            wv.evaluateJavascript(panels[panelIndex].adapter.isGeneratingScript()) { raw ->
                onResult(unquoteJs(raw) == "1")
            }
        } catch (e: Exception) {
            onResult(false)
        }
    }

    // ================= Kirim / baca ke panel MANA PUN =================
    //
    // Panel sendiri = langsung ke WebView. Panel lain = perintah broadcast
    // ke proses panel itu + tunggu balasan (timeout jujur). Pemanggil tidak
    // perlu tahu bedanya — kecuali baca: null = panel tidak merespons
    // (timeout), "" = panel merespons tapi tidak ada jawaban terbaca.

    /** Kirim [text] ke panel [index]. Hasil: "ok" | "ok-enter" |
     *  "no-input" | "no-send" | "error:<pesan>" | "no-webview" |
     *  "timeout". */
    private fun sendToPanel(index: Int, text: String, onResult: (String) -> Unit) {
        if (index == panelIndex) {
            sendToOwnPanel(text, onResult)
            return
        }
        sendCommand(index, CMD_SEND, text, CMD_TIMEOUT_SEND_MS, onResult)
    }

    /** Baca pesan asisten terakhir dari panel [index]. null = panel
     *  tidak merespons (timeout). */
    private fun readLastFromPanel(index: Int, onResult: (String?) -> Unit) {
        if (index == panelIndex) {
            readLastFromOwnPanel { onResult(it) }
            return
        }
        sendCommand(index, CMD_READ, null, CMD_TIMEOUT_READ_MS) { result ->
            onResult(result)
        }
    }

    /** True kalau panel [index] sedang menjawab. Timeout = false. */
    private fun isGeneratingPanel(index: Int, onResult: (Boolean) -> Unit) {
        if (index == panelIndex) {
            isGeneratingOwnPanel(onResult)
            return
        }
        sendCommand(index, CMD_GENERATING, null, CMD_TIMEOUT_READ_MS) { result ->
            onResult(result == "1")
        }
    }

    /** Pesan toast yang jujur per hasil kirim — jangan diam kalau gagal. */
    private fun describeSendResult(panelName: String, result: String): String {
        return when {
            result == "ok" || result == "ok-enter" -> "$panelName: terkirim."
            result == "no-input" -> "$panelName: kotak chat tidak ketemu — mungkin belum login. Buka tab $panelName dan login dulu."
            result == "no-send" -> "$panelName: teks terisi tapi tombol kirim tidak ketemu — tekan Enter / tombol kirim manual di tab $panelName."
            result == "timeout" -> "$panelName: tidak merespons — mungkin proses panel dimatikan sistem. Buka tab $panelName dulu, lalu coba lagi."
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
        panels.forEachIndexed { index, _ ->
            sendToPanel(index, text) { result ->
                results.add(describeSendResult(displayName(index), result))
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
        val names = panels.indices.map { displayName(it) }.toTypedArray()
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
                        others.map { displayName(it) }.toTypedArray(), 0,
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
            if (answer.isNullOrBlank()) {
                Toast.makeText(
                    this,
                    "Tidak bisa membaca jawaban ${displayName(source)} — mungkin belum ada jawaban, atau panel belum login. Coba lagi setelah AI selesai menjawab.",
                    Toast.LENGTH_LONG,
                ).show()
                return@readLastFromPanel
            }
            val forward = truncateForForward(answer)
            val message = "$CORRECTION_PREFIX\n\n$forward"
            sendToPanel(target, message) { result ->
                Toast.makeText(
                    this,
                    describeSendResult(displayName(target), result),
                    Toast.LENGTH_LONG,
                ).show()
                if (result == "ok" || result == "ok-enter") {
                    switchToPanel(target)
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
    // PERUBAHAN v0.11.0: estafet TIDAK LAGI memindah tab tiap giliran.
    // Pemilik estafet = instance tempat estafet dimulai; pindah tab di
    // tengah estafet berarti instance pemilik jalan di latar (tetap
    // bekerja) dan tombol STOP hanya ada di instance itu — instance lain
    // diberi tahu lewat broadcast DISKUSI_RELAY_STATE + toast.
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
        panels.forEachIndexed { index, _ ->
            val chip = Button(this).apply {
                text = displayName(index)
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f,
                )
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
                    orderLabel.text = "Urutan: " + order.joinToString(" → ") { displayName(it) }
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
            text = "Contoh: Claude → Muse 1 → Claude, 2 ronde = 6 giliran."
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
        broadcastRelayState(true)
        Toast.makeText(
            this,
            "Estafet mulai: ${order.joinToString(" → ") { displayName(it) }}, $rounds ronde " +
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
        val targetName = displayName(targetIndex)
        // v0.11.0: TIDAK pindah tab — estafet jalan di latar dari instance
        // ini; pengguna tetap di tab tempat estafet dimulai.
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
                if (baseline == null) {
                    finishRelay(
                        "Estafet BERHENTI di giliran ${relayTurnIndex + 1} " +
                            "($targetName): panel tidak merespons — mungkin prosesnya " +
                            "dimatikan sistem. Buka tab $targetName lalu ulangi estafet.",
                    )
                    return@readLastFromPanel
                }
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
        val targetName = displayName(targetIndex)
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
            if (text == null) {
                finishRelay(
                    "Estafet BERHENTI di giliran ${relayTurnIndex + 1} ($targetName): " +
                        "panel tidak merespons — mungkin prosesnya dimatikan sistem. " +
                        "Buka tab $targetName lalu ulangi estafet.",
                )
                return@readLastFromPanel
            }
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
        val targetName = displayName(targetIndex)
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
        broadcastRelayState(false)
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
        broadcastRelayState(false)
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
        val wv = panelWebView
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            // Keluar ruangan: tutup SEMUA instance panel (broadcast),
            // bukan cuma yang ini — kalau tidak, Back hanya membuka panel
            // di bawahnya di tumpukan.
            sendBroadcast(Intent(ACTION_EXIT).apply { setPackage(packageName) })
            finish()
        }
    }
}

/** Satu Activity per panel — tiap subclass jalan di prosesnya sendiri
 *  (lihat manifest). panelIndex = urutan di DiskusiAdapters.PANELS. */
class DiskusiMuse1Activity : DiskusiActivity() {
    override val panelIndex = 0
}

class DiskusiMuse2Activity : DiskusiActivity() {
    override val panelIndex = 1
}

class DiskusiMuse3Activity : DiskusiActivity() {
    override val panelIndex = 2
}

class DiskusiMuse4Activity : DiskusiActivity() {
    override val panelIndex = 3
}

class DiskusiMuse5Activity : DiskusiActivity() {
    override val panelIndex = 4
}

class DiskusiClaudeActivity : DiskusiActivity() {
    override val panelIndex = 5
}
