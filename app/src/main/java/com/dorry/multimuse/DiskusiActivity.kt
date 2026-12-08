package com.dorry.multimuse

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONTokener

/**
 * Ruangan Diskusi v0.12.0 — SATU layar chat grup ala WhatsApp.
 *
 * TIDAK ADA panel/tab sama sekali. Satu daftar chat native
 * (RecyclerView) dengan nama pengirim (Seed, Muse 1-5, Claude). Seed
 * ketik sekali di kolom bawah, pesan terkirim ke semua AI, balasan
 * muncul di thread yang sama. Pengguna TIDAK PERNAH melihat
 * tab/panel/WebView di layar diskusi.
 *
 * WebView tiap AI tetap berjalan TERSEMBUNYI di background
 * (DiskusiWorkerPool: 6 WebView 1x1 px INVISIBLE dalam satu
 * DiskusiActivity, SATU proses utama + SATU folder data WebView bersama
 * — default app_webview). Kelima worker Muse BERBAGI SATU login Muse;
 * Claude login sekali juga. Login dilakukan SEKALI per layanan di
 * dashboard (DiskusiLoginActivity) — tidak ada lagi login per panel.
 * IPC broadcast antar-proses v0.11.1 DIHAPUS total; tidak ada receiver
 * sama sekali di Diskusi v0.12.
 *
 * Pengiriman TERVERIFIKASI: sukses hanya setelah pesan user benar-benar
 * muncul di DOM worker itu (lihat DiskusiWorkerPool.send). v0.12.1:
 * kirim bertahap (isi → tunggu tombol aktif → klik → fallback
 * form.requestSubmit() → Enter synthetic terakhir); "ok-enter" TIDAK
 * PERNAH dianggap sukses. Kegagalan tampil sebagai BARIS SISTEM
 * di thread ("Muse 3: tidak terkirim — <sebab>"), bukan cuma toast.
 *
 * KUNCI PIN: gerbang kunci sama seperti SpaceActivity — onCreate dan
 * onResume memeriksa LockStore; kalau terkunci, lempar ke LockActivity
 * (TARGET_DISKUSI). Tidak ada jalan masuk ke ruangan tanpa buka kunci.
 *
 * GANTI NAMA WORKER: tekan lama chip status AI di atas thread → dialog
 * → nama tersimpan di diskusi_panel_names.json (DiskusiPanelNames) dan
 * dipakai di thread, chip, dan picker.
 *
 * BATASAN (jujur, bukan bug):
 * - Ruangan HANYA untuk chat teks. Tidak ada upload file / download /
 *   izin kamera-mik-lokasi — mengetuk tombol lampiran di situs tidak
 *   akan membuka apa-apa (WebView tersembunyi). Kalau butuh kirim file,
 *   pakai Space biasa.
 * - Adapter JS per situs ada di DiskusiAdapters.kt dan FRAGILE (DOM
 *   situs bisa berubah). Selector DOM live TIDAK BISA diverifikasi dari
 *   repo — adapter defensif + verifikasi kirim + laporan jujur adalah
 *   mitigasinya.
 * - Mode estafet memakai HEURISTIK selesai (teks jawaban stabil +
 *   tidak ada tombol Stop) — lihat [startAnswerPoll]. Bukan deteksi
 *   resmi dari situs, jadi bisa salah di kasus aneh; tombol STOP
 *   selalu tersedia.
 * - Gate percakapan berbeda (§2.2 rencana): kelima worker Muse HARUS
 *   berada di 5 percakapan berbeda — diverifikasi live di HP Seed
 *   (probe W1-W5), bukan dari sini.
 */
class DiskusiActivity : Activity(), DiskusiWorkerPool.Listener {

    companion object {
        /** Awalan pesan koreksi (alur "Minta dikoreksi"). */
        private const val CORRECTION_PREFIX =
            "Koreksi jawaban berikut ini, beri masukan dan perbaiki kalau ada yang salah:"

        /** Awalan tiap giliran estafet. */
        private const val RELAY_PREFIX = "Lanjutkan / tanggapi jawaban ini:"

        /** Jawaban yang diteruskan dipotong di sini supaya tidak membanjiri
         *  kotak input worker tujuan. */
        private const val MAX_FORWARD_CHARS = 4000

        /** Estafet / tunggu jawaban: jeda antar pengecekan jawaban. */
        private const val POLL_MS = 4000L

        /** Jawaban dianggap selesai kalau teksnya tidak berubah selama
         *  ini banyak pengecekan berturut-turut DAN tidak ada tombol Stop. */
        private const val STABLE_POLLS_TO_DONE = 3

        /** Satu giliran / satu jawaban paling lama ditunggu. */
        private const val ANSWER_TIMEOUT_MS = 150_000L

        /** Batas keras: ronde 1..3, urutan 2..4 worker, total giliran <= 12.
         *  Estafet TIDAK PERNAH jalan tanpa batas. */
        const val MAX_RELAY_ROUNDS = 3
        private const val MIN_ORDER_SIZE = 2
        private const val MAX_ORDER_SIZE = 4

        /** Jeda antar pengiriman ke worker saat "Kirim ke semua" —
         *  kirim berurutan supaya tidak 6x ke 1 akun dalam 1 detik
         *  (risiko rate-limit / CAPTCHA situs). */
        private const val SEND_STAGGER_MS = 800L

        private const val REQ_LOGIN_MUSE = 3001
        private const val REQ_LOGIN_CLAUDE = 3002

        private const val TAG_RELAY = "DiskusiRelay"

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

    // ================= UI =================

    private lateinit var threadRecycler: RecyclerView
    private lateinit var threadAdapter: DiskusiThreadAdapter
    private lateinit var hiddenContainer: FrameLayout
    private lateinit var inputText: EditText
    private lateinit var btnSendAll: Button
    private lateinit var btnCorrect: Button
    private lateinit var btnRelay: Button
    private lateinit var btnStop: Button
    private lateinit var btnCopy: Button
    private lateinit var chips: Array<TextView>
    private lateinit var statusLine: TextView

    private val uiHandler = Handler(Looper.getMainLooper())

    /** Nama tampil worker [index] — nama ubahan kalau ada, kalau tidak
     *  nama default. Dipakai di SEMUA teks yang dilihat pengguna. */
    private fun displayName(index: Int): String =
        DiskusiPanelNames.displayName(this, index)

    // ================= Worker pool + status =================

    private var pool: DiskusiWorkerPool? = null

    private enum class ChipState { LOADING, READY, LOGGED_OUT, WAITING, ERROR }

    private val chipStates = Array(6) { ChipState.LOADING }

    /** Hasil probe login terakhir per worker: true / false / null (unknown). */
    private val loginKnown = arrayOfNulls<Boolean>(6)

    // ================= Mode estafet =================

    private enum class RelayState { IDLE, RUNNING }

    private var relayState = RelayState.IDLE
    private val relayHandler = Handler(Looper.getMainLooper())
    private var relayOrder: List<Int> = emptyList()
    private var relayRounds = 2
    private var relayTurnIndex = 0
    private var relayTotalTurns = 0
    private var relayCurrentTarget = -1
    private val transcript = mutableListOf<Pair<String, String>>()

    // ================= Tunggu jawaban (kirim-ke-semua + estafet) =================

    /** Satu polling jawaban per worker — dipakai paralel oleh
     *  "Kirim ke semua" (satu per worker) dan estafet (satu yang aktif). */
    private data class AnswerPoll(
        var baseline: String,
        var baselineSet: Boolean,
        var lastSnapshot: String,
        var stableCount: Int,
        var pollCount: Int,
        var startMs: Long,
        var runnable: Runnable?,
        var onDone: ((String) -> Unit)?,
        var onTimeout: (() -> Unit)?,
    )

    private val answerPolls = mutableMapOf<Int, AnswerPoll>()

    // ================= Siklus hidup =================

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
        hiddenContainer = findViewById(R.id.diskusi_hidden_webviews)
        threadRecycler = findViewById(R.id.diskusi_thread)
        inputText = findViewById(R.id.diskusi_input)
        btnSendAll = findViewById(R.id.btn_kirim_semua)
        btnCorrect = findViewById(R.id.btn_minta_koreksi)
        btnRelay = findViewById(R.id.btn_mode_estafet)
        btnStop = findViewById(R.id.btn_stop_estafet)
        btnCopy = findViewById(R.id.btn_salin_transkrip)
        statusLine = findViewById(R.id.diskusi_status_line)
        chips = arrayOf(
            findViewById(R.id.chip_0),
            findViewById(R.id.chip_1),
            findViewById(R.id.chip_2),
            findViewById(R.id.chip_3),
            findViewById(R.id.chip_4),
            findViewById(R.id.chip_5),
        )

        threadAdapter = DiskusiThreadAdapter()
        threadRecycler.layoutManager = LinearLayoutManager(this).apply {
            stackFromEnd = true
        }
        threadRecycler.adapter = threadAdapter

        chips.forEachIndexed { index, chip ->
            chip.setOnClickListener { onChipClicked(index) }
            chip.setOnLongClickListener { showRenameDialog(index); true }
        }
        refreshChips()

        btnSendAll.setOnClickListener { sendToAll() }
        btnCorrect.setOnClickListener { showCorrectionDialog() }
        btnRelay.setOnClickListener { showRelayDialog() }
        btnStop.setOnClickListener { stopRelay("Dihentikan manual.") }
        btnStop.visibility = View.GONE
        btnCopy.setOnClickListener { copyTranscript() }

        addToThread(
            DiskusiThreadAdapter.ChatMessage.system(
                "Selamat datang di Ruangan Diskusi — pesanmu dikirim ke 5 Muse + Claude. " +
                    "Login sekali untuk Muse dan sekali untuk Claude di dashboard.",
            ),
        )

        // Enam WebView tersembunyi, satu proses, satu folder data bersama.
        val workerPool = DiskusiWorkerPool(this, hiddenContainer, this)
        pool = workerPool
        workerPool.createAll()
        workerPool.loadAll()
        workerPool.checkAllLogins {
            refreshStatusLine()
            maybeEnsureDistinctConversations()
        }
    }

    override fun onResume() {
        super.onResume()
        if (isFinishing) return
        if (checkLock()) return
        // Nama worker bisa berubah; status login bisa berubah dari layar
        // login — baca segar setiap kali kembali ke depan.
        refreshChips()
        pool?.checkAllLogins { refreshStatusLine() }
    }

    override fun onPause() {
        LockStore.touchSession(this)
        super.onPause()
    }

    override fun onDestroy() {
        stopRelayInternal()
        cancelAllAnswerPolls()
        pool?.destroyAll()
        pool = null
        super.onDestroy()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_LOGIN_MUSE && requestCode != REQ_LOGIN_CLAUDE) return
        if (resultCode == RESULT_OK) {
            Toast.makeText(this, "Login berhasil ✓", Toast.LENGTH_SHORT).show()
        }
        // Probe ulang semua worker + coba pastikan percakapan berbeda
        // (login Muse yang baru bisa berarti worker belum punya URL).
        // Worker yang masih "belum login" di-reload (selama estafet tidak
        // jalan) supaya halaman login-nya me-redirect ke chat dengan
        // cookie yang baru saja didapat.
        pool?.checkAllLogins { results ->
            refreshStatusLine()
            if (relayState == RelayState.IDLE) {
                results.forEachIndexed { index, loggedIn ->
                    if (loggedIn == false) pool?.reloadWorker(index)
                }
            }
            maybeEnsureDistinctConversations()
        }
    }

    /** Gerbang kunci v2 — sama seperti SpaceActivity. True = ditutup. */
    private fun checkLock(): Boolean {
        if (LockStore.needsLock(this)) {
            startActivity(LockActivity.intentFor(this, LockActivity.TARGET_DISKUSI, 0))
            finish()
            return true
        }
        LockStore.touchSession(this)
        return false
    }

    // ================= Listener DiskusiWorkerPool =================

    override fun onLoginProbe(index: Int, loggedIn: Boolean?) {
        loginKnown[index] = loggedIn
        // Worker yang sedang ditunggu jawabannya jangan turun statusnya
        // hanya karena probe — chip tetap ◌ sampai jawaban tiba. Hanya
        // kabar PASTI "belum login" yang boleh menimpa status menunggu.
        if (chipStates[index] == ChipState.WAITING && loggedIn != false) return
        setChipState(
            index,
            when (loggedIn) {
                true -> ChipState.READY
                false -> ChipState.LOGGED_OUT
                null -> ChipState.LOADING
            },
        )
        refreshStatusLine()
    }

    override fun onWorkerUrlChanged(index: Int, url: String) {
        // URL percakapan tersimpan otomatis di DiskusiSessionStore oleh
        // pool — tidak ada aksi UI.
    }

    override fun onRenderGone(index: Int, didCrash: Boolean) {
        setChipState(index, ChipState.ERROR)
        addToThread(
            DiskusiThreadAdapter.ChatMessage.system(
                "${displayName(index)}: WebView mati — memuat ulang…",
            ),
        )
    }

    // ================= Chip status + baris status =================

    /** Ketuk chip: kalau worker belum login → buka layar login layanan
     *  itu (satu login Muse memperbaiki kelima chip Muse sekaligus).
     *  Kalau sudah login → beri tahu singkat. */
    private fun onChipClicked(index: Int) {
        if (chipStates[index] == ChipState.LOGGED_OUT || loginKnown[index] == false) {
            val service = pool?.serviceFor(index)
                ?: DiskusiSessionStore.serviceFor(index)
            val req = if (service == DiskusiSessionStore.SERVICE_CLAUDE) {
                REQ_LOGIN_CLAUDE
            } else {
                REQ_LOGIN_MUSE
            }
            startActivityForResult(DiskusiLoginActivity.intentFor(this, service), req)
        } else {
            Toast.makeText(
                this,
                "${displayName(index)}: ${chipLabel(index)}",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    private fun chipLabel(index: Int): String = when (chipStates[index]) {
        ChipState.READY -> "login & siap"
        ChipState.LOGGED_OUT -> "belum login — ketuk untuk login"
        ChipState.LOADING -> "memuat…"
        ChipState.WAITING -> "menunggu jawaban…"
        ChipState.ERROR -> "WebView mati — memuat ulang…"
    }

    private fun setChipState(index: Int, state: ChipState) {
        chipStates[index] = state
        val chip = chips[index]
        val mark = when (state) {
            ChipState.READY -> "● "
            ChipState.LOGGED_OUT -> "○ "
            ChipState.LOADING -> "◌ "
            ChipState.WAITING -> "◌ "
            ChipState.ERROR -> "✕ "
        }
        val color = when (state) {
            ChipState.READY -> 0xFF0E7A5F.toInt()
            ChipState.LOGGED_OUT -> 0xFF888888.toInt()
            ChipState.LOADING -> 0xFFB7791F.toInt()
            ChipState.WAITING -> 0xFFB7791F.toInt()
            ChipState.ERROR -> 0xFFB00020.toInt()
        }
        chip.text = mark + displayName(index)
        chip.setTextColor(color)
    }

    /** Perbarui semua label chip (nama bisa berubah) tanpa mengubah status. */
    private fun refreshChips() {
        if (!::chips.isInitialized) return
        chips.forEachIndexed { index, _ -> setChipState(index, chipStates[index]) }
        refreshStatusLine()
    }

    private fun chipStateFromLogin(index: Int): ChipState = when (loginKnown[index]) {
        true -> ChipState.READY
        false -> ChipState.LOGGED_OUT
        null -> ChipState.LOADING
    }

    private fun refreshStatusLine() {
        if (!::statusLine.isInitialized) return
        val museKnown = (0..4).map { loginKnown[it] }.firstOrNull { it != null }
            ?: DiskusiSessionStore.isLoggedIn(this, DiskusiSessionStore.SERVICE_MUSE)
        val claudeKnown = loginKnown[5]
            ?: DiskusiSessionStore.isLoggedIn(this, DiskusiSessionStore.SERVICE_CLAUDE)
        val muse = if (museKnown) "Muse: login ✓" else "Muse: belum login"
        val claude = if (claudeKnown) "Claude: login ✓" else "Claude: belum login"
        statusLine.text = "$muse · $claude — ketuk chip ○ untuk login"
    }

    /** Tekan lama chip → ganti nama worker (tersimpan, dipakai di thread). */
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
                    refreshChips()
                } else {
                    Toast.makeText(this, "Nama worker gagal disimpan.", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // ================= Thread =================

    private fun addToThread(message: DiskusiThreadAdapter.ChatMessage) {
        threadAdapter.add(message)
        threadRecycler.post {
            if (threadAdapter.itemCount > 0) {
                threadRecycler.scrollToPosition(threadAdapter.itemCount - 1)
            }
        }
    }

    private fun copyTranscript() {
        val text = threadAdapter.snapshotForTranscript()
        if (text.isBlank()) {
            Toast.makeText(this, "Thread masih kosong — belum ada yang bisa disalin.", Toast.LENGTH_SHORT).show()
            return
        }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Transkrip Ruangan Diskusi", text))
        Toast.makeText(this, "Transkrip disalin.", Toast.LENGTH_SHORT).show()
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
        addToThread(DiskusiThreadAdapter.ChatMessage.seed(text))
        inputText.setText("")
        // Kirim BERURUTAN dengan jeda ±800 ms antar worker — jangan 6x
        // ke 1 akun dalam 1 detik (risiko rate-limit / CAPTCHA situs).
        for (index in 0 until (pool?.size ?: 0)) {
            uiHandler.postDelayed(
                { sendToWorker(index, text) { startAnswerPoll(index) } },
                index * SEND_STAGGER_MS,
            )
        }
    }

    /**
     * Kirim [text] ke worker [index] lewat pool (terverifikasi).
     * Sukses → [onVerified] (biasanya mulai tunggu jawaban).
     * Gagal → BARIS SISTEM di thread, bukan cuma toast.
     */
    private fun sendToWorker(index: Int, text: String, onVerified: (() -> Unit)? = null) {
        val p = pool ?: return
        p.send(index, text) { result ->
            when (result) {
                is DiskusiWorkerPool.SendResult.Verified -> {
                    setChipState(index, ChipState.WAITING)
                    onVerified?.invoke()
                }
                is DiskusiWorkerPool.SendResult.Failed -> {
                    addToThread(
                        DiskusiThreadAdapter.ChatMessage.system(
                            "${displayName(index)}: tidak terkirim — ${reasonIndo(result.reason)}",
                        ),
                    )
                    setChipState(index, chipStateFromLogin(index))
                }
            }
        }
    }

    /** Alasan gagal kirim dalam bahasa Indonesia (untuk baris sistem). */
    private fun reasonIndo(reason: String): String = when {
        reason == "not-logged-in" -> "belum login — ketuk chip untuk login"
        reason == "no-webview" -> "WebView belum siap"
        reason == "no-input" -> "kotak chat tidak ketemu — mungkin belum login atau DOM situs berubah"
        reason == "fill-failed" -> "teks tidak masuk ke kotak chat — coba kirim ulang"
        reason == "no-send" -> "teks terisi tapi tombol kirim tidak ketemu — DOM situs mungkin berubah"
        reason == "unverified" -> "pesan tidak muncul di chat setelah dikirim — kemungkinan DOM berubah / situs belum merespons. Coba kirim ulang."
        reason == "timeout" -> "tidak merespons dalam 10 detik"
        reason.startsWith("error:") -> "gagal (${reason.removePrefix("error:")})"
        else -> "gagal ($reason)"
    }

    // ================= Tunggu jawaban =================
    //
    // "Selesai menjawab" = HEURISTIK: teks jawaban terakhir tidak berubah
    // selama STABLE_POLLS_TO_DONE pengecekan berturut-turut (4 detik
    // sekali) DAN tidak ada tombol Stop yang terlihat. Bukan sinyal resmi
    // dari situs — kalau situsnya tidak menampilkan tombol Stop, yang
    // menentukan hanya kestabilan teks. Timeout 150 detik per jawaban.

    /** Mulai tunggu jawaban worker [index]: baca baseline dulu, lalu
     *  polling. [onDone] dipanggil dengan jawaban final; [onTimeout]
     *  kalau 150 detik tidak ada jawaban stabil. */
    private fun startAnswerPoll(
        index: Int,
        onDone: (String) -> Unit = { text ->
            addToThread(
                DiskusiThreadAdapter.ChatMessage.ai(index, displayName(index), text),
            )
        },
        onTimeout: (() -> Unit)? = {
            addToThread(
                DiskusiThreadAdapter.ChatMessage.system(
                    "${displayName(index)}: jawaban tidak terbaca setelah " +
                        "${ANSWER_TIMEOUT_MS / 1000} detik.",
                ),
            )
        },
    ) {
        val p = pool ?: return
        cancelAnswerPoll(index)
        p.readLast(index) { baseline ->
            if (pool == null) return@readLast
            val poll = AnswerPoll(
                baseline = baseline,
                baselineSet = true,
                lastSnapshot = baseline,
                stableCount = 0,
                pollCount = 0,
                startMs = System.currentTimeMillis(),
                runnable = null,
                onDone = onDone,
                onTimeout = onTimeout,
            )
            answerPolls[index] = poll
            scheduleAnswerPoll(index, poll)
        }
    }

    private fun scheduleAnswerPoll(index: Int, poll: AnswerPoll) {
        val runnable = object : Runnable {
            override fun run() {
                pollAnswerOnce(index, poll, this)
            }
        }
        poll.runnable = runnable
        relayHandler.postDelayed(runnable, POLL_MS)
    }

    /** Satu pengecekan: apakah jawaban worker ini sudah selesai? */
    private fun pollAnswerOnce(index: Int, poll: AnswerPoll, self: Runnable) {
        val p = pool ?: return
        if (answerPolls[index] !== poll) return // sudah dibatalkan / diganti
        if (System.currentTimeMillis() - poll.startMs > ANSWER_TIMEOUT_MS) {
            answerPolls.remove(index)
            setChipState(index, chipStateFromLogin(index))
            poll.onTimeout?.invoke()
            return
        }
        p.readLast(index) { text ->
            if (answerPolls[index] !== poll) return@readLast
            p.isGenerating(index) { generating ->
                if (answerPolls[index] !== poll) return@isGenerating
                poll.pollCount++
                val isNew = text.isNotBlank() &&
                    (!poll.baselineSet || text != poll.baseline)
                if (!isNew) {
                    // Belum ada jawaban baru — tunggu lagi (bukan gagal).
                    poll.stableCount = 0
                } else if (generating) {
                    // Masih mengetik — catat, tapi jangan hitung stabil.
                    poll.lastSnapshot = text
                    poll.stableCount = 0
                } else if (text == poll.lastSnapshot) {
                    poll.stableCount++
                } else {
                    poll.lastSnapshot = text
                    poll.stableCount = 0
                }
                // Minimal 2 pengecekan sebelum boleh selesai — supaya teks
                // lama yang kebetulan stabil tidak langsung dikira jawaban.
                if (poll.pollCount >= 2 && isNew && poll.stableCount >= STABLE_POLLS_TO_DONE) {
                    answerPolls.remove(index)
                    setChipState(index, chipStateFromLogin(index))
                    poll.onDone?.invoke(text)
                } else {
                    relayHandler.postDelayed(self, POLL_MS)
                }
            }
        }
    }

    private fun cancelAnswerPoll(index: Int) {
        answerPolls.remove(index)?.runnable?.let { relayHandler.removeCallbacks(it) }
    }

    private fun cancelAllAnswerPolls() {
        answerPolls.keys.toList().forEach { cancelAnswerPoll(it) }
    }

    // ================= Minta dikoreksi =================

    private fun showCorrectionDialog() {
        if (relayState == RelayState.RUNNING) {
            Toast.makeText(this, "Estafet sedang jalan — hentikan dulu.", Toast.LENGTH_SHORT).show()
            return
        }
        val names = (0 until (pool?.size ?: 0)).map { displayName(it) }.toTypedArray()
        var source = 0
        AlertDialog.Builder(this)
            .setTitle("Minta dikoreksi")
            .setSingleChoiceItems(names, source) { _, which -> source = which }
            .setPositiveButton("Pilih yang mengoreksi") { _, _ ->
                val size = pool?.size ?: 0
                val others = (0 until size).filter { it != source }
                AlertDialog.Builder(this)
                    .setTitle("Dikoreksi oleh siapa?")
                    .setSingleChoiceItems(
                        others.map { displayName(it) }.toTypedArray(), 0,
                    ) { _, _ -> }
                    .setPositiveButton("Minta dikoreksi") { dialog2, _ ->
                        val listView = (dialog2 as AlertDialog).listView
                        val picked = listView?.checkedItemPosition ?: 0
                        val target = others.getOrElse(picked) { others.first() }
                        runCorrection(source, target)
                    }
                    .setNegativeButton("Batal", null)
                    .show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun runCorrection(source: Int, target: Int) {
        // Sumber jawaban dari MEMORI THREAD (pesan AI terakhir worker
        // sumber — sudah ada di layar); fallback baca DOM bila thread kosong.
        val fromThread = threadAdapter.lastAiMessage(source)
        if (!fromThread.isNullOrBlank()) {
            sendCorrection(source, target, fromThread)
            return
        }
        pool?.readLast(source) { answer ->
            if (answer.isNullOrBlank()) {
                Toast.makeText(
                    this,
                    "Tidak bisa membaca jawaban ${displayName(source)} — mungkin belum ada jawaban, atau worker belum login. Coba lagi setelah AI selesai menjawab.",
                    Toast.LENGTH_LONG,
                ).show()
                return@readLast
            }
            sendCorrection(source, target, answer)
        }
    }

    private fun sendCorrection(source: Int, target: Int, answer: String) {
        val forward = truncateForForward(answer)
        val message = "$CORRECTION_PREFIX\n\n$forward"
        addToThread(
            DiskusiThreadAdapter.ChatMessage.system(
                "Meminta ${displayName(target)} mengoreksi jawaban ${displayName(source)}…",
            ),
        )
        sendToWorker(target, message) { startAnswerPoll(target) }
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
    // Alur: pesan pembuka (dari bar input) → worker pertama di urutan →
    // tunggu jawabannya selesai → teruskan ke worker berikut dengan
    // awalan RELAY_PREFIX → begitu sampai giliran habis (urutan × ronde).
    // Berhenti sendiri + tampilkan transkrip. STOP darurat kapan saja.
    //
    // BIAYA KUOTA: tiap giliran = 1x kirim + 1x jawaban penuh di AI yang
    // bersangkutan. Estafet 2 ronde × urutan 3 worker = 6 jawaban penuh.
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
        val size = pool?.size ?: 0
        for (index in 0 until size) {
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
                            "Urutan maksimal $MAX_ORDER_SIZE worker.",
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
                            "Pilih minimal $MIN_ORDER_SIZE worker untuk urutan.",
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
        relayCurrentTarget = -1
        transcript.clear()
        relayState = RelayState.RUNNING
        setRelayUiRunning(true)
        addToThread(
            DiskusiThreadAdapter.ChatMessage.seed(opening),
        )
        inputText.setText("")
        Log.d(
            TAG_RELAY,
            "relay start order=${order.joinToString("→") { displayName(it) }} " +
                "rounds=$rounds totalTurns=$relayTotalTurns",
        )
        addToThread(
            DiskusiThreadAdapter.ChatMessage.system(
                "Estafet mulai: ${order.joinToString(" → ") { displayName(it) }}, " +
                    "$rounds ronde ($relayTotalTurns giliran).",
            ),
        )
        runTurn(opening)
    }

    /** Satu giliran: kirim pesan ke worker urutan sekarang, lalu tunggu jawabannya. */
    private fun runTurn(text: String) {
        if (relayState != RelayState.RUNNING) return
        if (relayTurnIndex >= relayTotalTurns) {
            finishRelay("Estafet selesai — $relayTotalTurns giliran.")
            return
        }
        val targetIndex = relayOrder[relayTurnIndex % relayOrder.size]
        relayCurrentTarget = targetIndex
        val targetName = displayName(targetIndex)
        Log.d(TAG_RELAY, "turn=${relayTurnIndex + 1}/$relayTotalTurns target=$targetName state=send")
        pool?.send(targetIndex, text) { result ->
            if (relayState != RelayState.RUNNING) return@send
            when (result) {
                is DiskusiWorkerPool.SendResult.Verified -> {
                    setChipState(targetIndex, ChipState.WAITING)
                    startAnswerPoll(
                        targetIndex,
                        onDone = { answer -> onTurnAnswered(targetIndex, answer) },
                        onTimeout = {
                            finishRelay(
                                "Estafet BERHENTI di giliran ${relayTurnIndex + 1} " +
                                    "($targetName): menunggu jawaban lebih dari " +
                                    "${ANSWER_TIMEOUT_MS / 1000} detik. Worker mungkin masih " +
                                    "menjawab atau jawabannya tidak terbaca.",
                            )
                        },
                    )
                }
                is DiskusiWorkerPool.SendResult.Failed -> {
                    finishRelay(
                        "Estafet BERHENTI di giliran ${relayTurnIndex + 1} " +
                            "($targetName): ${displayName(targetIndex)}: tidak terkirim — " +
                            reasonIndo(result.reason),
                    )
                }
            }
        }
    }

    /** Jawaban giliran ini selesai — catat di thread + transkrip,
     *  teruskan ke giliran berikut. */
    private fun onTurnAnswered(targetIndex: Int, answer: String) {
        if (relayState != RelayState.RUNNING) return
        val targetName = displayName(targetIndex)
        Log.d(TAG_RELAY, "turn=${relayTurnIndex + 1}/$relayTotalTurns target=$targetName state=done len=${answer.length}")
        addToThread(
            DiskusiThreadAdapter.ChatMessage.ai(targetIndex, targetName, answer),
        )
        transcript.add(targetName to answer)
        relayTurnIndex++
        relayCurrentTarget = -1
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
        Log.d(TAG_RELAY, "relay stopped reason=$reason turn=${relayTurnIndex + 1}/$relayTotalTurns")
        addToThread(
            DiskusiThreadAdapter.ChatMessage.system("Estafet dihentikan. $reason"),
        )
        Toast.makeText(this, "Estafet dihentikan. $reason", Toast.LENGTH_LONG).show()
        showTranscriptDialog("Estafet dihentikan di giliran ${relayTurnIndex + 1} dari $relayTotalTurns.")
    }

    /** Berhenti tanpa transkrip (dipakai finishRelay + onDestroy). */
    private fun stopRelayInternal() {
        cancelAllAnswerPolls()
        // Hentikan AI yang sedang menjawab (tombol Stop di situsnya).
        val p = pool
        if (p != null) {
            for (i in 0 until p.size) {
                if (chipStates[i] == ChipState.WAITING) p.stopGenerating(i)
            }
        }
        relayCurrentTarget = -1
    }

    private fun finishRelay(status: String) {
        stopRelayInternal()
        relayState = RelayState.IDLE
        setRelayUiRunning(false)
        Log.d(TAG_RELAY, "relay finished status=$status")
        addToThread(DiskusiThreadAdapter.ChatMessage.system(status))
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

    // ================= Percakapan berbeda =================

    /**
     * Sekali setelah login Muse terdeteksi: minta pool membuka percakapan
     * baru untuk worker Muse yang belum punya URL thread tersimpan,
     * supaya kelima worker tidak mendarat di satu thread yang sama.
     * v0.12.1: thread baru dibuka via router Next.js dan DIVERIFIKASI
     * segar (hasil "fresh"); worker yang sudah punya URL thread sendiri
     * dilewati ("skipped"). Ini HANYA upaya terbaik — gate W1-W5 live
     * di HP Seed yang memutuskan; kalau ada worker yang gagal, beri
     * tahu di thread.
     */
    private fun maybeEnsureDistinctConversations() {
        val p = pool ?: return
        val museLoggedIn = (0..4).any { loginKnown[it] == true }
        if (!museLoggedIn) return
        p.ensureDistinctConversations { results ->
            val failed = results.filter {
                it.second != "fresh" && it.second != "skipped"
            }
            if (failed.isNotEmpty()) {
                addToThread(
                    DiskusiThreadAdapter.ChatMessage.system(
                        "Perhatian: ${failed.joinToString(", ") { displayName(it.first) }} " +
                            "belum dapat percakapan baru sendiri — jawaban bisa tercampur " +
                            "di satu thread yang sama. (Gate W1–W5 akan memastikan.)",
                    ),
                )
            }
            Log.d(TAG_RELAY, "ensureDistinct results=$results")
        }
    }

    // ================= Back =================

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (relayState == RelayState.RUNNING) {
            // Back pertama saat estafet jalan = STOP (bukan keluar ruangan).
            stopRelay("Dihentikan dengan tombol Back.")
            return
        }
        // Keluar ruangan: cukup finish() — satu activity, satu proses,
        // tidak ada lagi broadcast EXIT ke panel lain.
        finish()
    }
}
