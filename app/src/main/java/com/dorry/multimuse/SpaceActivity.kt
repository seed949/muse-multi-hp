package com.dorry.multimuse

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.os.Process
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.HttpAuthHandler
import android.webkit.JavascriptInterface
import android.webkit.DownloadListener
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.net.http.SslError
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.dorry.multimuse.data.AlertPrefs
import com.dorry.multimuse.data.ApprovalStore
import com.dorry.multimuse.data.AutoApproveStore
import com.dorry.multimuse.data.AlertStateStore
import com.dorry.multimuse.data.LoginStatusStore
import com.dorry.multimuse.data.QuotaRefreshStore
import com.dorry.multimuse.data.SlotStateStore
import com.dorry.multimuse.data.ProxyDiagStore
import com.dorry.multimuse.data.ProxyStore
import com.dorry.multimuse.data.Space
import com.dorry.multimuse.data.SpaceStore
import com.dorry.multimuse.data.ThemeFile
import com.dorry.multimuse.data.ZoomStore
import java.util.concurrent.Executor
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Satu WebView penuh layar untuk satu Space. Tiap subclass berjalan di
 * prosesnya sendiri (:spaceN) dengan folder data WebView sendiri.
 * Tombol back HP = back halaman WebView, bukan langsung keluar.
 *
 * Fase 2: upload file (onShowFileChooser + opsi kamera), download via
 * DownloadManager, izin website (kamera/mik/lokasi) SELALU lewat dialog
 * persetujuan Seed dulu — tidak pernah grant otomatis.
 *
 * Fase 3: kalau proses render WebView mati (crash / dimatikan sistem karena
 * RAM), aplikasi TIDAK ikut mati — tampilkan pesan + tombol "Muat ulang"
 * (WebViewClient.onRenderProcessGone + buat ulang WebView). Halaman terakhir
 * diingat per Space supaya buka ulang Space memulihkan halaman itu.
 *
 * Perbaikan Fase 3: tombol "Kembali ke Muse" di bilah atas — muat URL home
 * Space ini (berguna setelah buka tautan/web dari chat). Tombol Back HP
 * mundur satu halaman dulu (canGoBack), baru menutup Space.
 *
 * v2 (kunci PIN / biometrik): onCreate dan onResume memeriksa kunci dulu —
 * kalau kunci aktif dan sesi kedaluwarsa, layar kunci tampil (dengan
 * target Space ini) dan Space ini ditutup; tidak ada jalan masuk ke
 * WebView tanpa buka kunci. Ini juga menutup celah shortcut aplikasi:
 * shortcut mengarah ke SpaceActivity, dan gerbang di sini melempar ke
 * layar kunci dulu.
 *
 * v2 (buka tautan dari aplikasi lain): Space ini bisa dibuka dengan
 * EXTRA_OPEN_URL — tautan itu dimuat ganti halaman terakhir. launchMode
 * singleTask + onNewIntent: kalau Space ini sudah terbuka, tautan baru
 * dimuat di WebView yang sudah ada, bukan membuka duplikat.
 *
 * v2 (notifikasi per Space): saat Space ini di latar belakang (prosesnya
 * masih hidup), perubahan judul halaman (onReceivedTitle) + cek berkala
 * indikator generik di DOM memicu satu notifikasi lokal lewat
 * SpaceNotifier — satu channel per slot, tanpa group, jadi kartu
 * notifikasi tiap Space terpisah dan berlabel nama Space-nya. BUKAN push
 * dari server (WebView tidak bisa menerima push — lihat SpaceNotifier.kt).
 * Hanya jalan selama proses Space hidup; kalau Space ditutup, tidak ada
 * notifikasi sampai dibuka lagi.
 */
open class SpaceActivity : Activity() {

    /** Slot proses ini (1–10). Di-override tiap subclass. */
    protected open val slot: Int = 0

    private lateinit var webView: WebView
    private lateinit var webViewContainer: FrameLayout
    private lateinit var crashView: View
    private lateinit var crashMessage: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var space: Space

    /** URL terakhir yang dibuka di Space ini (dipulihkan saat buka ulang). */
    private var lastUrl: String = ""

    /** URL Muse terakhir sebelum kepencet link luar (fitur 6). */
    private var lastMuseUrl: String = ""

    /** Proxy slot ini (fitur 1), dibaca dari file terenkripsi. */
    private var slotProxy: ProxyConf? = null
    private var appliedProxyKey: String = ""

    /** v0.19.7: penerus lokal untuk proxy berlogin (lihat ProxyForwarder). */
    private var proxyForwarder: ProxyForwarder? = null

    // v0.19.9: bukti onReceivedHttpAuthRequest kepanggil/dijawab
    // atau tidak, ditampilkan di diagnosis error proxy.
    private var authChallenges = 0
    private var authAnswered = 0

    // v0.19.10: bukti halaman untuk diagnosis yang bisa disalin
    // Zeed satu ketuk. Dulu error HTTP, subresource/API gagal, dan
    // console error muse.ai dibuang semua, jadi layar "Ada
    // masalah" tidak meninggalkan sebab apa pun yang bisa dikirim.
    // Isi: host + jalur tanpa query + status, sudah dibersihkan.
    private val pageEvidence = mutableListOf<String>()

    private fun recordEvidence(line: String) {
        val clean = ProxyDiagLogic.sanitizeDiagText(line)
        if (clean.isEmpty() || pageEvidence.lastOrNull() == clean) return
        pageEvidence += clean
        while (pageEvidence.size > 12) pageEvidence.removeAt(0)
    }

    /** Unduhan berjalan (fitur 5) + bar kemajuannya. */
    private var downloader: SlotDownloader? = null

    /** Sesi unduhan bergenerasi (v0.16.1): Batal langsung menghilangkan bar. */
    private val downloadSession = DownloadSession()

    /** Penjaga unduhan berulang v0.16.9: tolak pemicuan ulang singkat. */
    private val recentDownloads = RecentDownloads()
    private lateinit var downloadBar: View
    private lateinit var downloadText: TextView
    private lateinit var downloadProgress: ProgressBar
    private lateinit var returnButton: Button
    private var zoomPercent: Int = 100
    private lateinit var zoomLabel: TextView

    /** Tidur hemat RAM (fitur 8): matikan proses setelah lama di latar. */
    private val sleepHandler = Handler(Looper.getMainLooper())
    private val sleepRunnable = Runnable { sleepNow() }

    // --- File chooser (upload) ---
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var cameraPhotoUri: Uri? = null
    private var pendingFileChooserParams: WebChromeClient.FileChooserParams? = null

    // --- Izin website (kamera/mik/lokasi) ---
    private var pendingPermissionRequest: PermissionRequest? = null
    private var pendingPermissionResources: Array<String> = emptyArray()
    private var pendingGeolocationOrigin: String? = null
    private var pendingGeolocationCallback: GeolocationPermissions.Callback? = null

    // --- Notifikasi per Space (v2, item 5) ---
    /** True saat Space ini sedang tampil di depan (bukan di latar belakang). */
    private var isForeground = false
    /** Judul halaman terakhir yang terlihat — dipakai untuk deteksi perubahan. */
    private var lastSeenTitle: String? = null
    /** Jumlah indikator generik terakhir — naik = ada aktivitas baru. */
    private var lastBadgeCount = 0
    /** v0.17: permintaan segarkan kuota terakhir yang sudah ditangani. */
    private var lastQuotaRefreshHandled = 0L
    /** v0.17: probe kuota terakhir (pembatas probe berat). */
    private var lastQuotaProbeMs = 0L
    private val notifHandler = Handler(Looper.getMainLooper())
    /** v0.17: cek permintaan Setujui/Tolak dari panel dashboard. */
    private val approvalHandler = Handler(Looper.getMainLooper())
    private val approvalChecker = object : Runnable {
        override fun run() {
            checkApprovalAction()
            maybeAutoApprove()
            // v0.18.5: segarkan kuota terasa seketika, tidak menunggu 60 dtk.
            checkQuotaRefreshRequest()
            approvalHandler.postDelayed(this, approvalPollIntervalMs())
        }
    }

    /**
     * v0.18.5 (hemat baterai/CPU): jeda polling persetujuan berikutnya.
     * Cepat (5 detik, perilaku lama) saat Space tampil di depan, ada
     * kartu persetujuan menunggu, atau auto-approve sedang aktif —
     * tiga keadaan yang butuh reaksi cepat. Lambat (30 detik) hanya
     * saat Space di latar dan diam: tidak ada yang menunggu dan
     * auto-approve mati, jadi polling 5 detik hanya membuang CPU
     * tiap slot yang hidup di latar. Isi ceknya tidak berubah, hanya
     * jedanya. Gagal membaca keadaan = tetap cepat (perilaku lama),
     * tidak pernah diam-diam melambat saat ragu.
     */
    private fun approvalPollIntervalMs(): Long {
        if (isForeground) return APPROVAL_POLL_FAST_MS
        val waiting = try {
            ApprovalStore.readCards(this, slot).isNotEmpty()
        } catch (e: Exception) {
            true
        }
        if (waiting) return APPROVAL_POLL_FAST_MS
        val autoActive = try {
            AutoApproveLogic.isActive(
                AutoApproveStore.state(this), slot,
                System.currentTimeMillis(),
            )
        } catch (e: Exception) {
            true
        }
        return if (autoActive) APPROVAL_POLL_FAST_MS else APPROVAL_POLL_SLOW_MS
    }

    /** v0.18: id kartu yang baru diklik otomatis (anti klik ganda). */
    private var autoClickedAtById: Map<String, Long> = emptyMap()
    private val notifChecker = object : Runnable {
        override fun run() {
            checkBadges()
            notifHandler.postDelayed(this, NOTIF_CHECK_INTERVAL_MS)
        }
    }

    companion object {
        private const val REQ_FILE_CHOOSER = 1001
        private const val REQ_CAMERA_FOR_CHOOSER = 1002
        private const val REQ_WEB_PERMISSION = 1003
        private const val REQ_GEOLOCATION = 1004

        /** Jeda cek berkala indikator di DOM (60 detik — ringan, bukan polling server). */
        private const val NOTIF_CHECK_INTERVAL_MS = 60_000L

        /** v0.18.5: jeda polling persetujuan saat aktif/menunggu (perilaku lama). */
        private const val APPROVAL_POLL_FAST_MS = 5_000L

        /** v0.18.5: jeda polling persetujuan saat di latar dan diam. */
        private const val APPROVAL_POLL_SLOW_MS = 30_000L

        /** Slot biasa di latar lebih lama dari ini ditidurkan. */
        private const val SLEEP_AFTER_MS = 5 * 60_000L
        /** Jeda minimum antar probe kuota berat (teks halaman). */
        private const val QUOTA_PROBE_MIN_GAP_MS = 5 * 60_000L

        /**
         * v0.19.10: pencatat kegagalan API muse.ai. Membungkus
         * fetch/XHR secara transparan (hasil asli diteruskan apa
         * adanya) dan hanya mencatat metode + host + jalur TANPA
         * query + status untuk respons >=400 / gagal jaringan.
         * Isi, header, dan cookie tidak pernah dicatat. Ini bukti
         * yang membedakan sesi ditolak (401/403 API) dari jalur
         * proxy mati (gagal jaringan) di balik "Ada masalah".
         */
        private const val JS_DIAG_HOOK =
            "(function(){try{if(window.__seedDiagHook)return 'sudah';" +
                "window.__seedDiagHook=true;window.__seedDiag=[];" +
                "function catat(m,u,st){try{var x=new URL(u,location.href);" +
                "window.__seedDiag.push(m+' '+x.host+x.pathname+' -> '+st);" +
                "if(window.__seedDiag.length>20)window.__seedDiag.shift()" +
                "}catch(e){}}" +
                "var f0=window.fetch;if(f0){window.fetch=function(){" +
                "var a=arguments;var m=(a[1]&&a[1].method)||" +
                "(a[0]&&a[0].method)||'GET';" +
                "var u=(a[0]&&a[0].url)||a[0];" +
                "return f0.apply(this,a).then(function(r){" +
                "if(r&&r.status>=400)catat(m,u,r.status);return r" +
                "},function(e){catat(m,u,'gagal jaringan');throw e})}}" +
                "var x0=XMLHttpRequest.prototype.open;" +
                "var s0=XMLHttpRequest.prototype.send;" +
                "XMLHttpRequest.prototype.open=function(m,u){" +
                "this.__seedM=m;this.__seedU=u;" +
                "return x0.apply(this,arguments)};" +
                "XMLHttpRequest.prototype.send=function(){" +
                "var x=this;x.addEventListener('loadend',function(){" +
                "if(x.status>=400||x.status===0)" +
                "catat(x.__seedM||'GET',x.__seedU||''," +
                "x.status||'gagal jaringan')});" +
                "return s0.apply(this,arguments)};" +
                "return 'terpasang'}catch(e){return 'gagal'}})()"

        /**
         * v0.19.10: probe layar error: teks halaman, ada kotak
         * chat atau tidak, dan catatan kegagalan API terakhir.
         * Dikembalikan sebagai JSON string.
         */
        private const val JS_ERROR_PROBE =
            "(function(){try{var inp=!!document.querySelector(" +
                "'textarea,[contenteditable=\"true\"]');" +
                "return JSON.stringify({text:document.body?" +
                "(document.body.innerText||'').substring(0,2000):''," +
                "input:inp,api:(window.__seedDiag||[]).slice(-8)})" +
                "}catch(e){return JSON.stringify(" +
                "{text:'',input:true,api:[]})}})()"

        /**
         * Probe DOM generik: hitung elemen yang MENYERUPAI indikator belum
         * dibaca (aria-label "unread", atribut data-unread, class badge).
         * Ini sinyal best-effort — struktur DOM muse.ai bisa berubah
         * sewaktu-waktu tanpa pemberitahuan, dan probe ini tidak pernah
         * mengklaim isi apa yang berubah. Hasil -1 = JS gagal, abaikan.
         */
        private const val JS_BADGE_PROBE =
            "(function(){try{return document.querySelectorAll(" +
                "'[aria-label*=\"unread\" i],[data-unread],.unread-badge,[class*=\"unread-badge\"]')" +
                ".length}catch(e){return -1}})()"

        /**
         * Probe teks halaman v0.16.9 (kuota + panel tugas), BACA-SAJA:
         * teks terlihat + textContent dialog (panel Settings/Usage bisa
         * tersembunyi di DOM walau tidak tampil) + aria-label yang
         * menyebut usage/kuota/persen. Tidak mengklik apa pun, tidak
         * membuka Settings sendiri. Potong 30000 karakter; parser di
         * Kotlin yang memutuskan angka, tidak yakin = belum terbaca.
         */
        private const val JS_TEXT_PROBE =
            "(function(){try{var out=[];" +
                "var els=document.querySelectorAll(" +
                "'[role=\"dialog\"],[role=\"alertdialog\"],dialog,[aria-modal=\"true\"]');" +
                "for(var i=0;i<els.length&&i<8;i++){" +
                "var tx=els[i].textContent||'';if(tx)out.push(tx)}" +
                "var lab=document.querySelectorAll('[aria-label]');var c=0;" +
                "for(var j=0;j<lab.length&&c<40;j++){" +
                "var a=lab[j].getAttribute('aria-label')||'';" +
                "if(/usage|quota|weekly|limit|kuota|%/.test(a.toLowerCase()))" +
                "{out.push(a);c++}}" +
                // v0.18.6: dialog/aria Usage didahulukan sebelum isi
                // halaman supaya tidak terpotong batas 30000 dan
                // parser berjangkar tidak tenggelam teks percakapan.
                "if(document.body)out.push(document.body.innerText||'');" +
                "return out.join('\\n').substring(0,30000)" +
                "}catch(e){return ''}})()"

        /**
         * Probe kartu persetujuan v0.17, BACA-SAJA: cari tombol
         * Setujui/Izinkan/Approve/Allow, naik ke wadah kartu terdekat,
         * ambil teksnya sebagai ringkasan. Mengembalikan JSON array
         * string ringkasan. Tidak mengklik apa pun.
         */
        private const val JS_APPROVAL_PROBE =
            "(function(){try{var out=[];var seen={};" +
                "var btns=document.querySelectorAll('button,[role=\"button\"]');" +
                "for(var i=0;i<btns.length;i++){var t=(btns[i].innerText||'')" +
                ".trim().toLowerCase();" +
                "if(!/^(approve|allow once|allow|setujui sekali|setujui|izinkan sekali|izinkan|ya,? lanjutkan)$/.test(t))continue;" +
                "var el=btns[i];var card=null;var fallback=null;" +
                // Naik sampai wadah yang memuat isi kartu, bukan
                // hanya baris tombolnya ("Allow once Deny" saja
                // tidak punya headline untuk disaring).
                "for(var d=0;d<8&&el;d++){el=el.parentElement;if(!el)break;" +
                "var tx=(el.innerText||'').replace(/\\s+/g,' ').trim();" +
                "if(tx.length>=20&&!fallback)fallback=el;" +
                "if(tx.length>=40||tx.indexOf('?')>=0){card=el;break}}" +
                "if(!card)card=fallback;" +
                "if(!card)continue;" +
                "var txt=(card.innerText||'').replace(/\\s+/g,' ').trim();" +
                "if(txt.length<20||seen[txt])continue;seen[txt]=1;" +
                "out.push(txt.substring(0,400));if(out.length>=10)break}" +
                "return JSON.stringify(out)}catch(e){return '[]'}})()"

        /**
         * Tekan Setujui/Tolak pada kartu yang SAMA (dicocokkan dari
         * awal ringkasannya). Hasil: ok / notfound / ambiguous.
         * Hanya dipanggil setelah Seed menekan tombol di panel
         * dashboard — bukan auto-approve.
         */
        private fun jsApprovalClick(approve: Boolean, summary: String): String {
            val needle = org.json.JSONObject.quote(
                summary.replace(Regex("\\s+"), " ").trim().take(80).lowercase(),
            )
            val labels = if (approve) {
                "/^(approve|allow once|allow|setujui sekali|setujui|izinkan sekali|izinkan|ya,? lanjutkan)$/"
            } else {
                "/^(reject|deny|tolak|batalkan|tidak)$/"
            }
            return "(function(){try{var needle=$needle;" +
                "var btns=document.querySelectorAll('button,[role=\"button\"]');" +
                "var hits=[];" +
                "for(var i=0;i<btns.length;i++){var t=(btns[i].innerText||'')" +
                ".trim().toLowerCase();if(!$labels.test(t))continue;" +
                "var el=btns[i];var card=null;" +
                "for(var d=0;d<6&&el;d++){el=el.parentElement;" +
                "if(el&&(el.innerText||'').trim().length>=20){card=el;break}}" +
                "if(!card)continue;" +
                "var txt=(card.innerText||'').replace(/\\s+/g,' ')" +
                ".trim().toLowerCase();" +
                "if(txt.indexOf(needle)===0)hits.push(btns[i])}" +
                "if(hits.length===0)return 'notfound';" +
                "if(hits.length>1)return 'ambiguous';" +
                "hits[0].click();return 'ok'}catch(e){return 'notfound'}})()"
        }

        /**
         * Klik otomatis v0.18, jauh lebih ketat dari klik manual:
         * hanya tombol SEKALI persis (Allow once/Izinkan sekali/Allow/
         * Izinkan/Setujui/Approve — tidak pernah Always allow), hanya
         * bila kartu yang sama juga punya tombol Tolak/Deny, dan hanya
         * bila tepat satu tombol seperti itu. Ambigu = tidak klik.
         * Keputusan boleh/tidak sudah dibuat AutoApproveLogic di
         * Kotlin; JS ini hanya memastikan tombol yang ditekan benar.
         */
        private fun jsAutoApprovalClick(summary: String): String {
            val needle = org.json.JSONObject.quote(
                summary.replace(Regex("\\s+"), " ").trim().take(80).lowercase(),
            )
            return "(function(){try{var needle=$needle;" +
                "var once={'allow once':1,'allow':1,'approve':1," +
                "'izinkan sekali':1,'izinkan':1,'setujui sekali':1,'setujui':1};" +
                "var deny={'deny':1,'reject':1,'tolak':1,'batalkan':1,'tidak':1};" +
                "var btns=document.querySelectorAll('button,[role=\"button\"]');" +
                "var hits=[];" +
                "for(var i=0;i<btns.length;i++){var t=(btns[i].innerText||'')" +
                ".trim().toLowerCase();if(!once[t])continue;" +
                "var el=btns[i];var card=null;" +
                "for(var d=0;d<8&&el;d++){el=el.parentElement;" +
                "if(!el)break;var tx=(el.innerText||'').replace(/\\s+/g,' ')" +
                ".trim().toLowerCase();if(tx.indexOf(needle)!==0)continue;" +
                "var inner=el.querySelectorAll('button,[role=\"button\"]');" +
                "var hasDeny=false;for(var j=0;j<inner.length;j++){" +
                "var lt=(inner[j].innerText||'').trim().toLowerCase();" +
                "if(deny[lt]){hasDeny=true;break}}" +
                "if(hasDeny){card=el;break}}" +
                "if(card&&hits.indexOf(btns[i])<0)hits.push(btns[i])}" +
                "if(hits.length===0)return 'notfound';" +
                "if(hits.length>1)return 'ambiguous';" +
                "hits[0].click();return 'ok'}catch(e){return 'notfound'}})()"
        }

        /** Extra intent: URL web yang harus dimuat saat Space dibuka
         *  (v2 — tautan dari aplikasi lain via OpenLinkActivity).
         *  Hanya http/https yang diterima; yang lain diabaikan. */
        const val EXTRA_OPEN_URL = "open_url"

        private fun isWebUrl(url: String): Boolean {
            val t = url.trim()
            return t.startsWith("http://") || t.startsWith("https://")
        }
    }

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

        // Gerbang kunci v2 — sebelum WebView dibuat. Kalau terkunci, layar
        // kunci tampil (target Space ini) dan Space ini ditutup.
        if (checkLock()) return

        val found = SpaceStore.bySlot(this, slot)
        if (found == null) {
            Toast.makeText(this, "Space tidak ditemukan", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        space = found

        setContentView(R.layout.activity_space)
        // v0.15.1: ruang status bar di atas + navigation bar di bawah,
        // (padding bawah root mengangkat WebView + tombol Balik ke Muse).
        applyTopbarTheme()
        SystemBars.onInsets(findViewById(R.id.space_root)) { top, bottom ->
            val root = findViewById<View>(R.id.space_root)
            root.setPadding(0, top, 0, bottom)
        }
        val titleView = findViewById<TextView>(R.id.space_title)
        titleView.text = space.name
        // v0.16.5: warna slot hanya strip 4dp + titik, bilah tetap pink.
        findViewById<View>(R.id.space_strip).setBackgroundColor(space.color)
        findViewById<TextView>(R.id.space_dot).setTextColor(space.color)
        findViewById<Button>(R.id.btn_home).setOnClickListener { goHome() }
        findViewById<Button>(R.id.btn_paste_image).setOnClickListener {
            pasteClipboardImage()
        }
        findViewById<Button>(R.id.btn_switch_account).setOnClickListener {
            showSwitchAccount()
        }
        findViewById<Button>(R.id.btn_fullscreen).setOnClickListener {
            toggleFullscreen()
        }
        zoomPercent = ZoomStore.load(this, slot)
        zoomLabel = findViewById(R.id.zoom_label)
        zoomLabel.text = ZoomLogic.label(zoomPercent)
        findViewById<Button>(R.id.btn_zoom_in).setOnClickListener { stepZoom(true) }
        findViewById<Button>(R.id.btn_zoom_out).setOnClickListener { stepZoom(false) }
        // Ketuk persen = balik 100%.
        zoomLabel.setOnClickListener { setZoom(100) }
        progressBar = findViewById(R.id.space_progress)
        webViewContainer = findViewById(R.id.webview_container)
        crashView = findViewById(R.id.crash_view)
        crashMessage = findViewById(R.id.crash_message)
        findViewById<Button>(R.id.btn_reload).setOnClickListener { recreateWebView() }
        findViewById<Button>(R.id.btn_copy_diag).setOnClickListener {
            copyDiagnosis(fullDiagnosis())
        }
        downloadBar = findViewById(R.id.download_bar)
        downloadText = findViewById(R.id.download_text)
        downloadProgress = findViewById(R.id.download_progress)
        returnButton = findViewById(R.id.btn_return_muse)
        returnButton.setOnClickListener { returnToMuse() }
        findViewById<Button>(R.id.btn_download_cancel).setOnClickListener {
            cancelDownload()
        }
        slotProxy = ProxyStore.load(this, slot)

        // Pulihkan halaman terakhir Space ini (kalau proses Space mati karena
        // RAM, buka ulang kembali ke halaman itu); kalau belum ada, home URL.
        // v2 — tautan dari aplikasi lain (EXTRA_OPEN_URL) menang atas
        // halaman terakhir: Space ini dibuka memang untuk tautan itu.
        val openUrl = intent.getStringExtra(EXTRA_OPEN_URL)?.takeIf { isWebUrl(it) }
        val savedUrl = SpaceStore.loadLastUrl(this, slot)
        // v0.16.9: halaman terakhir yang terlanjur URL unduhan (versi
        // lama menyimpannya) jangan dimuat — itu mengunduh lagi tanpa
        // klik. Kembali ke home dan perbaiki simpanannya.
        lastUrl = openUrl ?: savedUrl?.takeIf {
            DownloadGuard.shouldRememberAsLastPage(it)
        } ?: space.homeUrl
        if (openUrl != null || lastUrl != savedUrl) {
            SpaceStore.saveLastUrl(this, slot, lastUrl)
        }
        webView = createWebView()
        // Proxy dipasang SEBELUM halaman pertama dimuat (proses slot ini saja).
        applyProxyThen { webView.loadUrl(lastUrl) }
        // Notifikasi per Space (v2): mulai cek berkala indikator di DOM.
        // Berhenti di onDestroy; tidak ada service yang jalan terus.
        notifHandler.postDelayed(notifChecker, NOTIF_CHECK_INTERVAL_MS)
        approvalHandler.postDelayed(approvalChecker, APPROVAL_POLL_FAST_MS)
    }

    /**
     * Space ini sudah terbuka (launchMode singleTask) dan ada tautan baru
     * yang harus dimuat di sini — muat di WebView yang sudah ada, jangan
     * buka duplikat. Dipanggil saat OpenLinkActivity / dashboard / shortcut
     * membuka Space yang sedang hidup. Gerbang kunci tetap lewat onResume.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val openUrl = intent.getStringExtra(EXTRA_OPEN_URL)?.takeIf { isWebUrl(it) } ?: return
        lastUrl = openUrl
        SpaceStore.saveLastUrl(this, slot, openUrl)
        if (::webView.isInitialized) {
            if (crashView.visibility == View.VISIBLE) {
                recreateWebView()
            } else {
                webView.loadUrl(openUrl)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        isForeground = true
        // Kartu baru sesudah slot dibuka lagi berhak atas penundaan
        // tidur penuh; jatah lama tidak boleh habis selamanya.
        sleepDeferrals = 0
        sleepHandler.removeCallbacks(sleepRunnable)
        // v0.18.5: kembali ke depan = polling persetujuan langsung
        // cepat lagi, tidak menunggu sisa jeda lambat 30 detik.
        approvalHandler.removeCallbacks(approvalChecker)
        approvalHandler.postDelayed(approvalChecker, APPROVAL_POLL_FAST_MS)
        // Proxy/tema bisa diganti dari dashboard selagi slot ini hidup.
        val freshProxy = ProxyStore.load(this, slot)
        // v0.19.8: penerus lokal bisa mati (proses slot lama,
        // server socket tertutup) walau konfigurasi tidak berubah
        // — dulu aturan ProxyController tetap menunjuk port mati
        // dan slot error tanpa sebab. Pasang ulang bila begitu.
        val forwarderDead = !freshProxy?.username.isNullOrEmpty() &&
            proxyForwarder?.isRunning != true
        if ((ProxyLogic.serializeOrEmpty(freshProxy) != appliedProxyKey ||
                forwarderDead) && ::webView.isInitialized
        ) {
            slotProxy = freshProxy
            applyProxyThen {
                // v0.19.9: proxy baru = jaringan baru; shell
                // cache lama bisa terpaku dan menampilkan
                // "Ada masalah" walau jalur proxy sehat.
                // clearCache tidak menghapus login/cookie.
                try { webView.clearCache(true) } catch (e: Exception) { }
                webView.reload()
            }
        }
        if (::webView.isInitialized) applyThemeSync(webView)
        applyTopbarTheme()
        // Kembali dari background / layar kunci lain: kalau sesi kunci sudah
        // kedaluwarsa (tidak dipakai 3 menit), kunci lagi.
        if (isFinishing) return
        checkLock()
    }

    override fun onPause() {
        isForeground = false
        // v0.17: tinggalkan slot = segarkan kuota/tugas sekali lagi,
        // supaya dashboard yang dibuka sesudahnya langsung segar.
        if (::webView.isInitialized && isMusePage()) probeQuotaAndTasks(force = true)
        // v0.19.5: flush cookie tiap slot ditinggalkan, bukan hanya
        // jalur tidur — proses yang dimatikan sistem tidak boleh
        // menelan rotasi cookie sesi terakhir.
        try {
            CookieManager.getInstance().flush()
        } catch (e: Exception) {
            // Diam saja — cookie berkala Chromium tetap jalan.
        }
        // Fitur 8: jadwalkan tidur hemat RAM kalau lama tidak dibuka lagi.
        sleepHandler.removeCallbacks(sleepRunnable)
        sleepHandler.postDelayed(sleepRunnable, sleepDelayMs())
        // Space ditinggalkan — perbarui "terakhir dipakai" supaya sesi kunci
        // tidak kedaluwarsa di tengah pemakaian.
        LockStore.touchSession(this)
        super.onPause()
    }

    /**
     * Gerbang kunci v2: kalau kunci aktif dan sesi kedaluwarsa, lempar ke
     * layar kunci (dengan target Space ini) dan tutup Space ini — tidak ada
     * jalan masuk ke WebView tanpa buka kunci dulu. Berlaku juga untuk
     * Space yang dibuka lewat shortcut aplikasi. Kalau masih dalam sesi,
     * perbarui "terakhir dipakai". True = Space ini ditutup (terkunci).
     */
    private fun checkLock(): Boolean {
        if (LockStore.needsLock(this)) {
            startActivity(LockActivity.intentFor(this, LockActivity.TARGET_SPACE, slot))
            finish()
            return true
        }
        LockStore.touchSession(this)
        return false
    }

    /**
     * Buat WebView baru + pasang semua client-nya, lalu masukkan ke wadah.
     * Dipakai saat pertama buka Space dan saat membuat ulang WebView setelah
     * proses render mati — WebView yang proses rendernya mati tidak bisa
     * dipakai lagi, harus dibuat baru.
     */
    private fun createWebView(): WebView {
        val wv = WebView(this)
        wv.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
        setupWebView(wv)
        webViewContainer.addView(wv)
        return wv
    }

    /** Semua pengaturan + client WebView (dipakai tiap kali WebView dibuat). */
    private fun setupWebView(wv: WebView) {
        // v0.18.5 (kecepatan): proses render slot yang tampil dianggap
        // penting supaya tidak gampang diturunkan/dimatikan sistem
        // saat RAM sempit; prioritas dilepas saat WebView tidak
        // terlihat (waivedWhenNotVisible) supaya slot latar tidak
        // menahan RAM/CPU. API 26+, minSdk 28 jadi selalu tersedia.
        wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        // v0.19.5: buang penanda "; wv" WebView dari user-agent —
        // sebagian alur login Google menolak WebView berpenanda
        // itu (pelajaran Seed Browser v1.5.2).
        PageErrorLogic.cleanUserAgent(wv.settings.userAgentString)
            ?.let { wv.settings.userAgentString = it }
        // v0.17: cache bawaan WebView dipakai apa adanya supaya pindah
        // slot tidak memuat ulang semua aset dari jaringan.
        wv.settings.cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
        // v0.16.4: cubit untuk zoom, tanpa tombol zoom bawaan yang
        // menutupi halaman; tombol −/+ di bilah atas untuk langkah tetap.
        wv.settings.setSupportZoom(true)
        wv.settings.builtInZoomControls = true
        wv.settings.displayZoomControls = false
        // Skala tampilan chat lapang mengalikan zoom slot pilihan
        // pengguna; tombol −/+ tetap bekerja di atasnya.
        val viewScale = ThemeSync.chatFont(ThemeFile.read(this)).viewScale
        wv.setInitialScale(zoomPercent * viewScale / 100)
        applyThemeSync(wv)
        // Jembatan unduhan blob: halaman menyerahkan isi file sebagai base64.
        wv.addJavascriptInterface(DownloadBridge(), "SeedDownload")
        wv.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                // v0.19.10: pasang pencatat kegagalan API sedini
                // mungkin (fetch/XHR muse.ai sering jalan sebelum
                // onPageFinished). Hanya host+jalur tanpa query dan
                // status; isi/cookie/header tidak pernah dicatat.
                if (isMuseHost(url)) {
                    view.evaluateJavascript(JS_DIAG_HOOK, null)
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                progressBar.visibility = View.GONE
                // Halaman lain yang sukses dimuat membersihkan layar
                // error lama; URL yang sama adalah halaman error
                // internal untuk kegagalan yang sama, tetap tampil.
                if (crashView.visibility == View.VISIBLE &&
                    PageErrorLogic.shouldClearErrorView(url, lastErrorUrl)
                ) {
                    crashView.visibility = View.GONE
                    webViewContainer.visibility = View.VISIBLE
                    lastErrorUrl = null
                }
                updateLoginStatus()
                updateReturnButton(url)
                // v0.16.2: catat Blob halaman + tunda revokeObjectURL,
                // supaya lampiran yang diunduh tetap bisa dibaca walau
                // halaman mencabut blob URL-nya segera setelah klik.
                view.evaluateJavascript(DownloadJs.hookScript(), null)
                if (isMuseHost(url)) {
                    view.evaluateJavascript(JS_DIAG_HOOK, null)
                }
                // v0.18.8: lapisan warna chat mengikuti tema (bila menyala).
                applyChatTint(view)
                // v0.17: kuota disegarkan setelah halaman tenang
                // (3 detik), bukan di tengah pemuatan — anti-lag.
                if (isMusePage()) {
                    view.postDelayed({ probeQuotaAndTasks() }, 3_000L)
                    // v0.19.5: layar error bawaan muse.ai ("Ada
                    // masalah / Coba lagi") biasanya bundle cache
                    // basi atau sesi/API gagal. Tawarkan bersihkan
                    // cache slot ini saja — login tidak dihapus.
                    // v0.19.9: cek berkala — layar "Ada masalah"
                    // sering baru muncul sesudah API timeout
                    // belasan detik, cek sekali di 2,5 detik
                    // melewatkannya dan dialog diagnosis tidak
                    // pernah tampil ke Zeed.
                    view.postDelayed({ checkMuseErrorPage(view) }, 2_500L)
                    view.postDelayed({ checkMuseErrorPage(view) }, 8_000L)
                    view.postDelayed({ checkMuseErrorPage(view) }, 20_000L)
                    view.postDelayed({ checkMuseErrorPage(view) }, 40_000L)
                }
            }

            /**
             * v0.19.5: error jaringan bingkai utama dulu tampil
             * sebagai halaman error mentah WebView tanpa jalan
             * pulih. Sekarang pesan manusia + tombol muat ulang
             * yang sama dengan layar crash. Subresource diabaikan.
             */
            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError,
            ) {
                if (!request.isForMainFrame) {
                    // v0.19.10: subresource gagal dicatat sebagai
                    // bukti (host+jalur+kode), bukan dibuang diam.
                    val u = request.url
                    if (u != null) {
                        recordEvidence(
                            "subresource gagal ${u.host}${u.path} " +
                                "kode ${error.errorCode}",
                        )
                    }
                    return
                }
                val code = error.errorCode
                lastErrorUrl = request.url?.toString()
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    progressBar.visibility = View.GONE
                    crashMessage.text =
                        PageErrorLogic.messageFor(code, space.name) +
                            "\n\n" + proxyDiagnosis()
                    webViewContainer.visibility = View.GONE
                    crashView.visibility = View.VISIBLE
                }
            }

            /**
             * v0.19.10: status HTTP error (403 Cloudflare, 401/403
             * API sesi ditolak) dulu tidak ditangani sama sekali.
             * Sekarang dicatat host+jalur tanpa query + status
             * sebagai bukti diagnosis; tampilan halaman tidak diubah.
             */
            override fun onReceivedHttpError(
                view: WebView,
                request: WebResourceRequest,
                errorResponse: android.webkit.WebResourceResponse,
            ) {
                val u = request.url ?: return
                recordEvidence(
                    (if (request.isForMainFrame) "halaman" else "subresource") +
                        " HTTP ${errorResponse.statusCode} ${u.host}${u.path}",
                )
            }

            /** Sertifikat bermasalah: batalkan, jangan pernah loloskan. */
            override fun onReceivedSslError(
                view: WebView,
                handler: SslErrorHandler,
                error: SslError,
            ) {
                handler.cancel()
                // Subresource ber-SSL rusak dibatalkan diam-diam;
                // hanya halaman utama yang menampilkan layar error.
                if (!PageErrorLogic.isMainFrameSsl(error.url, view.url)) return
                lastErrorUrl = error.url
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    progressBar.visibility = View.GONE
                    crashMessage.text =
                        "Sertifikat keamanan situs di slot ${space.name} " +
                            "bermasalah, halaman tidak dimuat demi keamanan.\n" +
                            "Periksa jam HP dan koneksi, lalu muat ulang."
                    webViewContainer.visibility = View.GONE
                    crashView.visibility = View.VISIBLE
                }
            }

            /**
             * Proxy berlogin minta username/password (tantangan 407):
             * ProxyConfig hanya membawa host:port, kredensial dijawab
             * di sini dari simpanan terenkripsi slot ini saja.
             * v0.19.6: perbandingan host ternormalisasi (huruf
             * besar/kecil, titik akhir) — dulu persis huruf, jadi
             * host yang diketik berhuruf besar tidak pernah cocok dan
             * proxy menolak sampai halaman "Ada masalah". Host lain
             * (termasuk subdomain proxy) selalu dibatalkan supaya
             * password proxy tidak bocor; password tidak pernah di-log.
             */
            override fun onReceivedHttpAuthRequest(
                view: WebView,
                handler: HttpAuthHandler,
                host: String,
                realm: String,
            ) {
                authChallenges++
                val proxy = slotProxy
                if (proxy != null && ProxyLogic.shouldAnswerAuth(proxy, host)) {
                    authAnswered++
                    handler.proceed(proxy.username, proxy.password.orEmpty())
                } else {
                    handler.cancel()
                }
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                // Ingat halaman terakhir (termasuk navigasi di dalam chat) —
                // dipakai saat buka ulang Space setelah prosesnya mati.
                // v0.16.9: URL unduhan TIDAK diingat — klik unduh menavigasi
                // ke URL file, dan menyimpannya membuat slot mengunduh lagi
                // sendiri saat dibuka ulang. Halaman sebelum unduh tetap
                // jadi halaman terakhir.
                if (!url.isNullOrBlank() &&
                    DownloadGuard.shouldRememberAsLastPage(url)
                ) {
                    lastUrl = url
                    SpaceStore.saveLastUrl(this@SpaceActivity, slot, url)
                    if (isMuseHost(url)) lastMuseUrl = url
                    updateReturnButton(url)
                }
            }

            /**
             * Proses render WebView mati — entah crash (didCrash true) atau
             * dimatikan sistem karena RAM (didCrash false). Kembalikan true:
             * kami yang menangani, supaya aplikasi TIDAK ikut crash. Tampilkan
             * pesan + tombol muat ulang; sesi login TIDAK hilang (cookie
             * tersimpan di folder data WebView proses ini).
             * CATATAN: callback ini milik WebViewClient, bukan WebChromeClient.
             */
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                val crashed = detail.didCrash()
                runOnUiThread { showCrashView(crashed) }
                return true
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                // v0.19.10: console error muse.ai (API 401/403,
                // WebSocket putus) adalah sebab persis di balik
                // "Ada masalah" — dicatat dibersihkan, bukan dibuang.
                if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    recordEvidence("console: ${message.message()}")
                }
                return true
            }

            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progressBar.progress = newProgress
                progressBar.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
            }

            /**
             * Judul halaman berubah — sinyal utama "ada aktivitas" di
             * halaman (v2: notifikasi per Space). Judul awal saat halaman
             * pertama dimuat hanya dicatat, tidak memicu notifikasi.
             */
            override fun onReceivedTitle(view: WebView, title: String?) {
                onPageTitleChanged(title)
            }

            /** Video HTML5 layar penuh v0.16. */
            override fun onShowCustomView(
                view: View,
                callback: WebChromeClient.CustomViewCallback,
            ) {
                if (customView != null) { callback.onCustomViewHidden(); return }
                customView = view
                customViewCallback = callback
                val box = findViewById<FrameLayout>(R.id.fullscreen_container)
                box.addView(view)
                box.visibility = View.VISIBLE
                setTopbarVisible(false)
                applyImmersive(true)
            }

            override fun onHideCustomView() {
                val box = findViewById<FrameLayout>(R.id.fullscreen_container)
                customView?.let { box.removeView(it) }
                box.visibility = View.GONE
                customView = null
                customViewCallback?.onCustomViewHidden()
                customViewCallback = null
                if (!fullscreenOn) {
                    setTopbarVisible(true)
                    applyImmersive(false)
                }
            }

            // ---- Upload file ----
            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams,
            ): Boolean {
                // Batalkan chooser lama kalau ada (callback harus dipanggil sekali).
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                cameraPhotoUri = null
                if (acceptsImages(params) &&
                    ContextCompat.checkSelfPermission(this@SpaceActivity, Manifest.permission.CAMERA)
                        != PackageManager.PERMISSION_GRANTED
                ) {
                    // Kamera belum diizinkan sistem — minta dulu, chooser dibuka
                    // setelah Seed menjawab (lihat onRequestPermissionsResult).
                    pendingFileChooserParams = params
                    requestPermissions(arrayOf(Manifest.permission.CAMERA), REQ_CAMERA_FOR_CHOOSER)
                } else {
                    openFileChooser(params)
                }
                return true
            }

            // ---- Izin website: kamera / mikrofon ----
            override fun onPermissionRequest(request: PermissionRequest) {
                val names = request.resources.map { res ->
                    when (res) {
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> "kamera"
                        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> "mikrofon"
                        else -> res
                    }
                }
                runOnUiThread {
                    try {
                        AlertDialog.Builder(this@SpaceActivity)
                            .setTitle("Izin website")
                            .setMessage("Website ini minta akses ${names.joinToString(" dan ")} di ${space.name}. Izinkan?")
                            .setPositiveButton("Izinkan") { _, _ -> grantWebPermission(request) }
                            .setNegativeButton("Tolak") { _, _ -> request.deny() }
                            .setOnCancelListener { request.deny() }
                            .show()
                    } catch (e: Exception) {
                        request.deny()
                    }
                }
            }

            // ---- Izin website: lokasi ----
            override fun onGeolocationPermissionsShowPrompt(
                origin: String,
                callback: GeolocationPermissions.Callback,
            ) {
                runOnUiThread {
                    try {
                        AlertDialog.Builder(this@SpaceActivity)
                            .setTitle("Izin lokasi")
                            .setMessage("Website ini minta lokasi kamu di ${space.name}. Izinkan?")
                            .setPositiveButton("Izinkan") { _, _ -> grantGeolocation(origin, callback) }
                            .setNegativeButton("Tolak") { _, _ -> callback.invoke(origin, false, false) }
                            .setOnCancelListener { callback.invoke(origin, false, false) }
                            .show()
                    } catch (e: Exception) {
                        callback.invoke(origin, false, false)
                    }
                }
            }
        }
        wv.setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            startDownload(url, userAgent, contentDisposition, mimeType)
        })
    }

    /** Tampilkan layar crash (pesan + tombol muat ulang) ganti WebView mati. */
    private fun showCrashView(crashed: Boolean) {
        if (isFinishing || isDestroyed) return
        crashMessage.text = if (crashed) {
            "WebView di ${space.name} crash.\nLogin kamu aman — tinggal muat ulang."
        } else {
            "Proses WebView di ${space.name} dimatikan sistem (biasanya karena RAM penuh).\nMuat ulang untuk lanjut."
        }
        webViewContainer.visibility = View.GONE
        crashView.visibility = View.VISIBLE
    }

    /** Tawaran bersihkan cache hanya sekali per buka slot. */
    private var museErrorOffered = false

    /** URL bingkai utama terakhir yang error (untuk layar error). */
    private var lastErrorUrl: String? = null

    /**
     * v0.19.5: kenali layar error bawaan muse.ai, lalu tawarkan
     * obat bundle basi: bersihkan cache WebView slot ini + muat
     * ulang. Cookie/login dan data halaman TIDAK dihapus.
     *
     * v0.19.10: Zeed v0.19.9 tetap "Ada masalah" dan diagnosis
     * tidak pernah sampai. Sekarang deteksi memakai frasa error +
     * tidak adanya kotak chat (teks halaman bisa panjang), bukti
     * API/console ikut dibaca, tes rantai proxy jalan otomatis di
     * latar dan hasilnya ditambahkan ke dialog yang sama, dan
     * tombol Salin diagnosis menyalin semuanya satu ketuk.
     * Diagnosis yang sama disimpan untuk dashboard.
     */
    private fun checkMuseErrorPage(view: WebView) {
        if (museErrorOffered || isFinishing || isDestroyed) return
        if (crashView.visibility == View.VISIBLE) return
        view.evaluateJavascript(JS_ERROR_PROBE) { raw ->
            var text = ""
            var hasChatInput = true
            try {
                val arr = org.json.JSONArray("[$raw]")
                val obj = org.json.JSONObject(arr.optString(0))
                text = obj.optString("text")
                hasChatInput = obj.optBoolean("input", true)
                val api = obj.optJSONArray("api")
                if (api != null) {
                    for (i in 0 until api.length()) {
                        recordEvidence("API: " + api.optString(i))
                    }
                }
            } catch (e: Exception) {
                // Probe gagal = jangan ganggu halaman sehat.
            }
            if (!PageErrorLogic.isMuseErrorPage(text, hasChatInput)) {
                museErrorOffered = false
                return@evaluateJavascript
            }
            if (museErrorOffered || isFinishing || isDestroyed) {
                return@evaluateJavascript
            }
            museErrorOffered = true
            var diagnosis = fullDiagnosis() +
                "\n\nTes rantai proxy berjalan…"
            ProxyDiagStore.write(this, slot, diagnosis)
            val dialog = AlertDialog.Builder(this)
                .setTitle("Halaman Muse error di slot ${space.name}")
                .setMessage(
                    "muse.ai menampilkan layar error-nya sendiri.\n\n" +
                        diagnosis + "\n\n" +
                        "Bersihkan cache slot ini dan muat ulang? " +
                        "Login dan data kamu tidak dihapus.",
                )
                .setPositiveButton("Bersihkan cache & muat ulang") { _, _ ->
                    try {
                        webView.clearCache(true)
                    } catch (e: Exception) {
                        // Tetap muat ulang walau cache gagal dibersihkan.
                    }
                    webView.reload()
                }
                .setNeutralButton("Salin diagnosis") { _, _ ->
                    copyDiagnosis(diagnosis)
                }
                .setNegativeButton("Nanti saja", null)
                .show()
            val proxy = slotProxy
            if (proxy != null) {
                Thread {
                    val chain = try {
                        ProxyTester.test(proxy).message
                    } catch (e: Exception) {
                        "Tes rantai proxy gagal: " +
                            (e.message ?: e.javaClass.simpleName)
                    }
                    runOnUiThread {
                        diagnosis = fullDiagnosis() +
                            "\n\nTes rantai proxy:\n" + chain
                        ProxyDiagStore.write(this, slot, diagnosis)
                        if (dialog.isShowing && !isFinishing && !isDestroyed) {
                            dialog.setMessage(
                                "muse.ai menampilkan layar error-nya " +
                                    "sendiri.\n\n" + diagnosis + "\n\n" +
                                    "Bersihkan cache slot ini dan muat " +
                                    "ulang? Login dan data kamu tidak dihapus.",
                            )
                        }
                    }
                }.start()
            }
        }
    }

    /** v0.19.10: diagnosis lengkap siap salin (tanpa password/username). */
    private fun fullDiagnosis(): String =
        "Diagnosis Multy Seed slot ${space.name} " +
            "(tanpa password, aman dikirim):\n" + proxyDiagnosis()

    private fun copyDiagnosis(text: String) {
        try {
            val clipboard =
                getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("diagnosis proxy", text))
            Toast.makeText(
                this,
                "Diagnosis tersalin — tempel kirim ke Bujel",
                Toast.LENGTH_LONG,
            ).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal menyalin diagnosis", Toast.LENGTH_LONG)
                .show()
        }
    }

    /** v0.19.8: diagnosis proxy slot ini untuk layar/dialog error. */
    private fun proxyDiagnosis(): String = ProxyDiagLogic.slotDiagnosis(
        proxy = slotProxy,
        tunnelsOk = proxyForwarder?.tunnelsOk ?: 0,
        tunnelsFailed = proxyForwarder?.tunnelsFailed ?: 0,
        lastFailure = proxyForwarder?.lastFailure,
        bytesUp = proxyForwarder?.bytesUp?.get() ?: 0,
        bytesDown = proxyForwarder?.bytesDown?.get() ?: 0,
        authChallenges = authChallenges,
        authAnswered = authAnswered,
        accepted = proxyForwarder?.accepted?.get() ?: -1,
        museTunnelsOk = proxyForwarder?.museTunnelsOk?.get() ?: -1,
        museTunnelsFailed = proxyForwarder?.museTunnelsFailed?.get() ?: -1,
        lastTarget = proxyForwarder?.lastTarget,
        pageEvidence = pageEvidence.toList(),
    )

    /** Buang WebView yang proses rendernya mati, buat baru, muat halaman terakhir. */
    private fun recreateWebView() {
        crashView.visibility = View.GONE
        // Jangan gantung callback upload kalau ada chooser yang tertunda.
        filePathCallback?.onReceiveValue(null)
        filePathCallback = null
        cameraPhotoUri = null
        progressBar.visibility = View.GONE
        try {
            webViewContainer.removeView(webView)
            webView.destroy()
        } catch (e: Exception) {
            // WebView sudah mati — lanjut buat baru.
        }
        webView = createWebView()
        webViewContainer.visibility = View.VISIBLE
        // v0.19.8: pasang ulang proxy/penerus sebelum muat —
        // WebView baru tidak boleh mewarisi aturan port mati.
        applyProxyThen { webView.loadUrl(lastUrl) }
    }

    /**
     * Tombol "Kembali ke Muse" di bilah atas: muat URL home Space ini.
     * lastUrl ikut disimpan sebagai home supaya buka ulang Space kembali ke
     * Muse, bukan ke halaman web tadi. Kalau WebView sedang mati (layar
     * crash tampil), buat ulang WebView dulu — recreateWebView memuat lastUrl
     * (yang sudah diubah ke home).
     */
    /**
     * Tempel gambar dari clipboard ke kotak chat (v0.15.1, permintaan
     * Seed). Clipboard HANYA dibaca saat tombol ini ditekan. Gambar
     * diteruskan ke halaman sebagai lampiran, tidak disimpan di HP.
     */
    private fun pasteClipboardImage() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip
        var uri: Uri? = null
        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                val item = clip.getItemAt(i)
                val itemUri = item.uri ?: item.intent?.data
                if (itemUri != null) { uri = itemUri; break }
            }
        }
        if (uri == null) {
            Toast.makeText(
                this,
                "Clipboard tidak berisi gambar — salin gambar dulu, lalu tekan Tempel lagi",
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        // v0.17: screenshot HP sering getType()-nya null; pakai mime
        // dari deskripsi clipboard sebagai cadangan.
        val descriptionMimes = clip?.description?.let { desc ->
            List(desc.mimeTypeCount) { desc.getMimeType(it) }
        } ?: emptyList()
        val mime = PasteLogic.resolveImageMime(
            try { contentResolver.getType(uri) } catch (e: Exception) { null },
            descriptionMimes,
        )
        if (mime == null) {
            Toast.makeText(
                this,
                "Clipboard tidak berisi gambar — salin gambar dulu, lalu tekan Tempel lagi",
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        Toast.makeText(this, "Menempel gambar…", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                var bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw Exception("tidak terbaca")
                var outMime = mime
                // Gambar sangat besar diperkecil jadi JPEG supaya tetap
                // bisa ditempel, bukan ditolak mentah-mentah.
                if (bytes.size > PasteLogic.MAX_BYTES) {
                    val bmp = android.graphics.BitmapFactory.decodeByteArray(
                        bytes, 0, bytes.size,
                    ) ?: throw Exception("terlalu besar")
                    val scale = minOf(
                        1f, 2048f / maxOf(bmp.width, bmp.height).toFloat(),
                    )
                    val scaled = if (scale < 1f) {
                        android.graphics.Bitmap.createScaledBitmap(
                            bmp, (bmp.width * scale).toInt().coerceAtLeast(1),
                            (bmp.height * scale).toInt().coerceAtLeast(1), true,
                        )
                    } else {
                        bmp
                    }
                    val baos = java.io.ByteArrayOutputStream()
                    scaled.compress(
                        android.graphics.Bitmap.CompressFormat.JPEG, 88, baos,
                    )
                    bytes = baos.toByteArray()
                    outMime = "image/jpeg"
                }
                val base64 = android.util.Base64.encodeToString(
                    bytes, android.util.Base64.NO_WRAP,
                )
                val js = PasteLogic.jsScript(
                    base64, outMime,
                    PasteLogic.fileName(outMime, System.currentTimeMillis()),
                )
                runOnUiThread {
                    if (!::webView.isInitialized) return@runOnUiThread
                    webView.evaluateJavascript(js) { result ->
                        Toast.makeText(
                            this, PasteLogic.messageFor(result), Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            } catch (e: SecurityException) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "Gambar clipboard tidak diizinkan dibaca aplikasi ini. " +
                            "Salin ulang gambarnya dari galeri, lalu tempel lagi",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "Gambar clipboard tidak bisa dibaca — salin gambar dulu, lalu tempel lagi",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }.start()
    }

    private fun goHome() {
        lastUrl = space.homeUrl
        SpaceStore.saveLastUrl(this, slot, space.homeUrl)
        returnButton.visibility = View.GONE
        if (crashView.visibility == View.VISIBLE) {
            recreateWebView()
        } else {
            webView.loadUrl(space.homeUrl)
        }
    }

    // ================= v0.15: proxy, tema, status login, balik, tidur =================

    /** Pasang proxy slot ini di proses ini, lalu jalankan [then]. */
    private fun applyProxyThen(then: () -> Unit) {
        appliedProxyKey = ProxyLogic.serializeOrEmpty(slotProxy)
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            if (slotProxy != null) {
                Toast.makeText(
                    this,
                    "WebView HP ini tidak mendukung proxy per slot",
                    Toast.LENGTH_LONG,
                ).show()
            }
            then()
            return
        }
        val executor = Executor { r -> runOnUiThread(r) }
        val proxy = slotProxy
        // v0.19.7: proxy berlogin lewat penerus lokal 127.0.0.1 yang
        // mengirim login di depan (jalur Tes Proxy yang terbukti
        // jalan). Jawaban tantangan 407 WebView tidak terbukti
        // sampai ke proxy — shell muse.ai dari cache, API mati,
        // "Ada masalah" di HP Zeed padahal Tes Proxy jalan.
        proxyForwarder?.stop()
        proxyForwarder = null
        if (proxy == null) {
            ProxyController.getInstance().clearProxyOverride(executor, Runnable { then() })
        } else {
            var rule = ProxyLogic.ruleUrl(proxy)
            if (!proxy.username.isNullOrEmpty()) {
                try {
                    val forwarder = ProxyForwarder(proxy)
                    val localPort = forwarder.start()
                    proxyForwarder = forwarder
                    rule = "http://127.0.0.1:$localPort"
                } catch (e: Exception) {
                    Toast.makeText(
                        this,
                        "Penerus proxy lokal gagal jalan, proxy dipakai langsung",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
            val config = ProxyConfig.Builder()
                .addProxyRule(rule)
                .addBypassRule("localhost")
                .build()
            ProxyController.getInstance().setProxyOverride(config, executor, Runnable { then() })
        }
    }

    /**
     * Bilah atas slot v0.18.7: mengikuti tema aplikasi terpilih
     * (dibaca dari file bersama, karena slot proses sendiri).
     * Fungsi/ID tombol tidak berubah.
     */
    private fun applyTopbarTheme() {
        try {
            val raw = ThemeFile.read(this)
            val dark = ThemeSync.isDark(raw)
            val v = ThemeSync.palette(raw).variant(dark)
            SystemBars.paint(this, v.bgStops[0])
            // v0.19.1: root ikut diwarnai — area di belakang status bar
            // adalah padding root, tanpa latar ia menampilkan latar
            // jendela terang dan ikon putih tema gelap tidak terbaca.
            findViewById<View>(R.id.space_root).setBackgroundColor(v.bgStops[0])
            val topbar = findViewById<View>(R.id.space_topbar)
            topbar.setBackgroundColor(v.bgStops[0])
            findViewById<TextView>(R.id.space_title).setTextColor(v.text)
            findViewById<TextView>(R.id.zoom_label).setTextColor(v.text)
            fun pill(): GradientDrawable = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f
                setColor(v.cardStops[0])
                setStroke(1, v.accentSoft)
            }
            listOf(R.id.btn_switch_account, R.id.btn_fullscreen).forEach { id ->
                findViewById<Button>(id).apply {
                    background = pill()
                    setTextColor(v.text)
                }
            }
            findViewById<View>(R.id.zoom_group).background = pill()
            listOf(R.id.btn_zoom_out, R.id.btn_zoom_in).forEach { id ->
                findViewById<Button>(id).setTextColor(v.text)
            }
            findViewById<View>(R.id.download_bar).background =
                Metallic.card(v, 16f * resources.displayMetrics.density)
            findViewById<TextView>(R.id.download_text).setTextColor(v.text)
        } catch (e: Exception) {
            // Tema gagal diterapkan tidak boleh mengganggu slot.
        }
    }

    /** Tampil gelap di dashboard membuat halaman Muse ikut gelap. */    /** Tema Gelap dashboard membuat halaman Muse ikut gelap (fitur 7). */
    private fun applyThemeSync(wv: WebView) {
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(
                    wv.settings,
                    ThemeSync.isDark(ThemeFile.read(this)),
                )
            }
        } catch (e: Exception) {
            // WebView lama — halaman tetap seperti biasa.
        }
        applyChatTint(wv)
    }

    /**
     * v0.18.8: warnai chat mengikuti tema (pilihan di Menu → folder
     * Tampilan & keamanan → Tema aplikasi, bawaan mati). Menyala:
     * lapisan warna dipasang/diganti di halaman muse.ai. Mati:
     * lapisan dicabut, tampilan asli Muse kembali tanpa muat ulang.
     * Dipanggil saat halaman selesai dimuat dan saat slot kembali
     * ke depan, jadi ganti tema langsung mengubah warna chat.
     */
    private fun applyChatTint(wv: WebView) {
        try {
            val raw = ThemeFile.read(this)
            // v0.19.1: ukuran huruf chat pilihan pengguna (bawaan
            // Besar), berlaku apa pun saklar warna chat-nya.
            val chatView = ThemeSync.chatFont(raw)
            wv.settings.textZoom = chatView.textZoom
            // View chat lapang: gelembung lebih penuh + jarak lega,
            // terukur di halaman, kotak ketik tidak disentuh.
            wv.evaluateJavascript(ChatTint.viewScript(chatView), null)
            if (ThemeSync.chatTint(raw)) {
                wv.evaluateJavascript(
                    ChatTint.applyScript(ThemeSync.palette(raw)), null,
                )
            } else {
                wv.evaluateJavascript(ChatTint.removeScript(), null)
            }
        } catch (e: Exception) {
            // Lapisan warna gagal tidak boleh mengganggu slot.
        }
    }

    /**
     * Status login (fitur 2): hanya memeriksa ADA/TIDAKNYA nama cookie
     * sesi di proses slot ini. Nilai cookie tidak dibaca, tidak disimpan,
     * tidak dikirim. Dashboard membaca tanda hasilnya.
     */
    private fun updateLoginStatus() {
        try {
            val header = CookieManager.getInstance().getCookie("https://muse.ai")
            val state = LoginStatus.fromCookieHeader(header)
            LoginStatusStore.write(this, slot, state)
            // v0.17 peringatan dini: login kedaluwarsa (transisi saja).
            val alertState = AlertStateStore.read(this, slot)
            val (fire, next) = AlertLogic.loginExpired(alertState, state)
            // v0.18.5: catatan transisi (loginExpiredAtMs) selalu disimpan
            // untuk tanda dashboard, tapi keadaan anti-spam hanya maju
            // bila notifikasi benar-benar bisa tampil — saklar mati /
            // izin ditolak tidak lagi menelan peringatan selamanya.
            val canNotify = AlertPrefs.enabled(this) &&
                SpaceNotifier.areNotificationsEnabled(this)
            AlertStateStore.write(
                this, slot,
                if (fire && !canNotify) next.copy(loginState = alertState.loginState)
                else next,
            )
            if (fire) {
                // Kuota akun yang baru keluar tidak tampil lagi.
                SlotStateStore.clearQuotaCurrent(this, slot)
            }
            if (fire && canNotify && ::space.isInitialized) {
                SpaceNotifier.notifyAlert(
                    this, space,
                    "Login ${space.name} kedaluwarsa",
                    "Slot ${space.name} terdeteksi keluar dari akun Muse. " +
                        "Ketuk untuk membuka dan login lagi.",
                )
            }
        } catch (e: Exception) {
            // Diam saja — status lama tetap tampil di dashboard.
        }
    }

    private fun isMuseHost(url: String): Boolean {
        return try {
            val host = Uri.parse(url).host?.lowercase(Locale.ROOT) ?: return false
            host == "muse.ai" || host.endsWith(".muse.ai")
        } catch (e: Exception) {
            false
        }
    }

    /** Tombol melayang "Balik ke Muse" hanya saat di situs luar (fitur 6). */
    private fun updateReturnButton(url: String?) {
        if (!::returnButton.isInitialized) return
        val outside = !url.isNullOrBlank() && !isMuseHost(url) &&
            (url.startsWith("http://") || url.startsWith("https://"))
        returnButton.visibility = if (outside) View.VISIBLE else View.GONE
    }

    private fun returnToMuse() {
        val target = lastMuseUrl.ifEmpty { space.homeUrl }
        lastUrl = target
        SpaceStore.saveLastUrl(this, slot, target)
        returnButton.visibility = View.GONE
        if (crashView.visibility == View.VISIBLE) recreateWebView() else webView.loadUrl(target)
    }

    /**
     * Tidur hemat RAM (fitur 8): slot lama di latar -> flush cookie lalu
     * matikan proses slot ini. Login tetap (cookie di folder slot),
     * halaman terakhir dipulihkan saat dibuka lagi. Unduhan berjalan
     * menunda tidur. Notifikasi lokal slot ini berhenti sampai dibuka lagi.
     */
    /**
     * v0.17 keep-alive terbatas: 3 slot terakhir dibuka hangat 15
     * menit, slot lain 5 menit. Isolasi tidak berubah — yang berubah
     * hanya kapan proses slot ini ditidurkan.
     */
    private fun sleepDelayMs(): Long {
        val opened = SpaceStore.load(this).associate {
            it.slot to SpaceStore.lastOpened(this, it.slot)
        }
        return KeepAliveLogic.sleepDelayMs(slot, opened)
    }

    /** Penundaan tidur karena kartu persetujuan menunggu. */
    private var sleepDeferrals = 0

    private fun sleepNow() {
        if (isForeground || isFinishing) return
        if (downloader != null) {
            sleepHandler.postDelayed(sleepRunnable, sleepDelayMs())
            return
        }
        // Kartu menunggu + auto-approve hidup: proses jangan dibunuh
        // dulu, polling-nya yang mengklik kartu itu. Dibatasi
        // KeepAliveLogic.MAX_SLEEP_DEFERRALS kali.
        if (ApprovalStore.readCards(this, slot).isEmpty()) sleepDeferrals = 0
        val defer = try {
            KeepAliveLogic.shouldDeferSleep(
                masterOn = AutoApproveStore.state(this).masterOn,
                waitingCards = ApprovalStore.readCards(this, slot).size,
                deferrals = sleepDeferrals,
            )
        } catch (e: Exception) {
            false
        }
        if (defer) {
            sleepDeferrals++
            sleepHandler.postDelayed(sleepRunnable, sleepDelayMs())
            return
        }
        try {
            CookieManager.getInstance().flush()
            if (::webView.isInitialized) webView.onPause()
        } catch (e: Exception) {
            // Tetap tidur — cookie WebView tersimpan berkala oleh Chromium.
        }
        Process.killProcess(Process.myPid())
    }

    /**
     * Terima file blob: dari halaman (fitur 5, diperbaiki v0.16.1).
     * Blob besar dikirim per potongan ke file sementara — bukan satu
     * base64 utuh yang menghabiskan memori untuk video. Nilai balik
     * false = Seed membatalkan, halaman berhenti mengirim.
     */
    inner class DownloadBridge {
        @JavascriptInterface
        fun saveBase64(fileName: String, mimeType: String, base64: String) {
            // Penjaga yang sama: penyerahan file sama berulang dalam
            // jendela singkat (halaman dimuat ulang) tidak disimpan lagi.
            if (!recentDownloads.shouldStart("file:$fileName")) return
            runOnUiThread { startBase64Download(fileName, mimeType, base64) }
        }

        @JavascriptInterface
        fun beginBlob(fileName: String, mimeType: String, totalBytes: Long): Boolean {
            val dl = downloader ?: return false
            return dl.beginBlob(totalBytes)
        }

        @JavascriptInterface
        fun blobChunk(fileName: String, base64: String): Boolean {
            val dl = downloader ?: return false
            val gen = blobGeneration
            return dl.blobChunk(base64) { percent ->
                runOnUiThread { if (downloadSession.shouldShow(gen)) showDownloadBar(fileName, percent) }
            }
        }

        @JavascriptInterface
        fun endBlob(fileName: String, mimeType: String) {
            val dl = downloader ?: return
            val gen = blobGeneration
            Thread {
                try {
                    val result = dl.finishBlob(fileName, mimeType) { percent ->
                        runOnUiThread {
                            if (downloadSession.shouldShow(gen)) showDownloadBar(fileName, percent)
                        }
                    }
                    runOnUiThread { finishDownloadUi(gen, dl, "Selesai — $result") }
                } catch (e: Exception) {
                    runOnUiThread { failDownloadUi(gen, dl, e) }
                }
            }.start()
        }

        @JavascriptInterface
        fun failed(message: String) {
            val dl = downloader
            val gen = blobGeneration
            dl?.abortBlob()
            // Sebab persis dari halaman diteruskan (dibersihkan),
            // bukan disembunyikan jadi "jaringan tersendat".
            val reason = DownloadFix.pageErrorMessage(message)
            runOnUiThread {
                if (dl != null) {
                    failDownloadUi(gen, dl, DownloadException(reason))
                } else {
                    hideDownloadBar()
                    Toast.makeText(
                        this@SpaceActivity,
                        "Unduhan gagal: $reason",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    /** Generasi sesi blob yang sedang diterima jembatan. */
    @Volatile private var blobGeneration: Int = 0

    // ================= Notifikasi per Space (v2, item 5) =================
    //
    // BUKAN push dari server — lihat SpaceNotifier.kt untuk hasil
    // penyelidikan lengkapnya. Ringkasnya: WebView tidak bisa menerima
    // push (Push API + Notifications API dimatikan Chromium), dan kita
    // tidak punya server/FCM. Yang ada di sini: pantau perubahan halaman
    // SELAMA proses Space masih hidup di latar belakang, lalu tampilkan
    // satu notifikasi lokal. Kalau Space sudah ditutup/dimatikan sistem,
    // tidak ada yang memantau — tidak ada notifikasi sampai dibuka lagi.

    /** Judul halaman berubah — catat, dan beri tahu kalau Space sedang di latar belakang. */
    private fun onPageTitleChanged(title: String?) {
        val t = title?.trim().orEmpty()
        if (t.isEmpty()) return
        val changed = t != lastSeenTitle
        lastSeenTitle = t
        if (!changed) return
        maybeNotify()
    }

    /** v0.18.5: permintaan segarkan kuota dari dashboard; dipanggil dari
     *  cek 60 dtk DAN loop persetujuan supaya latensinya <=5 dtk saat
     *  slot di depan/aktif, bukan menunggu tick berikutnya. */
    private fun checkQuotaRefreshRequest() {
        if (!::webView.isInitialized || !isMusePage()) return
        val requested = QuotaRefreshStore.requestedAt(this)
        if (requested > lastQuotaRefreshHandled) {
            lastQuotaRefreshHandled = requested
            probeQuotaAndTasks(force = true)
        }
    }

    /** Cek berkala (60 detik): hitung indikator generik di DOM. */
    private fun checkBadges() {
        if (!::webView.isInitialized) return
        if (crashView.visibility == View.VISIBLE) return
        if (!isMusePage()) return
        // v0.18.5: sesi yang kedaluwarsa selagi slot hidup di latar
        // terdeteksi di sini (cek nama cookie itu murah, tanpa JS),
        // tidak menunggu halaman dimuat penuh lagi.
        updateLoginStatus()
        checkQuotaRefreshRequest()
        try {
            webView.evaluateJavascript(JS_BADGE_PROBE) { raw ->
                val count = raw?.trim()?.toIntOrNull() ?: return@evaluateJavascript
                if (count < 0) return@evaluateJavascript
                val increased = count > lastBadgeCount
                lastBadgeCount = count
                SlotStateStore.writeUnread(this, slot, count)
                if (increased) maybeNotify()
            }
            probeQuotaAndTasks()
            probeApprovals()
        } catch (e: Exception) {
            // WebView sedang mati / tidak bisa dievaluasi — diam saja.
        }
    }

    /**
     * Baca kartu persetujuan yang sedang tampil (baca-saja) dan tulis
     * ringkasannya untuk panel dashboard. Kartu tanpa ringkasan layak
     * tidak ditulis — dashboard tidak menawarkan Setujui buta.
     */
    private fun probeApprovals() {
        try {
            webView.evaluateJavascript(JS_APPROVAL_PROBE) { raw ->
                val cards = parseApprovalSummaries(raw)
                    .mapNotNull { ApprovalLogic.card(slot, it) }
                    .distinctBy { it.id }
                ApprovalStore.writeCards(this, slot, cards)
            }
        } catch (e: Exception) {
            // WebView mati — daftar lama dibiarkan, dashboard jujur soal tidur.
        }
    }

    private fun parseApprovalSummaries(raw: String?): List<String> = try {
        val arr = org.json.JSONArray(
            org.json.JSONArray("[$raw]").optString(0, "[]"),
        )
        List(arr.length()) { arr.optString(it) }
    } catch (e: Exception) {
        emptyList()
    }

    /**
     * Auto-approve saringan Seed v0.18.2. Jalan di loop 5 detik yang
     * sudah ada, tapi hanya memprobe halaman bila saklar hidup.
     * Keputusan murni di AutoApproveLogic (uang/rugi/akun pengecualian
     * tidak pernah otomatis; akun boleh jalan; situs/aksi baru hanya
     * lewat aturan percaya Seed); di sini hanya gerbang origin https
     * muse.ai persis + klik tombol Allow sekali + log aktivitas.
     */
    /** Konteks akun slot aktif untuk saringan auto-approve v0.18.6. */
    private fun slotContext(): String =
        if (::space.isInitialized) "${space.name} ${space.label}" else ""

    private fun maybeAutoApprove() {
        try {
            val now = System.currentTimeMillis()
            val state = AutoApproveStore.state(this)
            if (!AutoApproveLogic.isActive(state, slot, now)) return
            if (!::webView.isInitialized || crashView.visibility == View.VISIBLE) {
                return
            }
            if (!AutoApproveLogic.isMuseOrigin(webView.url)) return
            webView.evaluateJavascript(JS_APPROVAL_PROBE) { raw ->
                // Baca ulang: matikan-semua yang ditekan selagi probe
                // berjalan harus menang atas keadaan sebelum probe.
                val freshState = AutoApproveStore.state(this)
                val freshRules = AutoApproveStore.rules(this)
                if (!AutoApproveLogic.isActive(
                        freshState, slot, System.currentTimeMillis(),
                    )
                ) {
                    return@evaluateJavascript
                }
                val cards = parseApprovalSummaries(raw)
                    .mapNotNull { ApprovalLogic.card(slot, it) }
                    .distinctBy { it.id }
                ApprovalStore.writeCards(this, slot, cards)
                val target = cards.firstOrNull { card ->
                    val classified = AutoApproveLogic.classify(card.summary, slotContext())
                    classified != null &&
                        AutoApproveLogic.shouldAutoApprove(
                            classified, slot, freshRules, freshState,
                            System.currentTimeMillis(),
                        ) &&
                        AutoApproveLogic.mayClick(
                            autoClickedAtById, card.id,
                            System.currentTimeMillis(),
                        )
                } ?: return@evaluateJavascript
                val classified = AutoApproveLogic.classify(target.summary, slotContext())
                    ?: return@evaluateJavascript
                // Tandai SEBELUM klik: redraw lambat tidak boleh jadi
                // klik kedua pada kartu yang sama.
                autoClickedAtById = AutoApproveLogic.markClicked(
                    autoClickedAtById, target.id, System.currentTimeMillis(),
                )
                if (!AutoApproveLogic.isMuseOrigin(webView.url)) {
                    return@evaluateJavascript
                }
                webView.evaluateJavascript(
                    jsAutoApprovalClick(target.summary),
                ) { clickRaw ->
                    val result = clickRaw?.trim()?.trim('"') ?: "notfound"
                    // v0.18.6: kegagalan klik dicatat, tidak diam lagi.
                    // Kegagalan yang sama tidak diulang ke log tiap
                    // cooldown supaya laporan aktivitas tidak penuh spam.
                    val entry = AutoLogEntry(
                        atMs = System.currentTimeMillis(),
                        slot = slot,
                        label = classified.label,
                        result = when (result) {
                            "ok" -> "disetujui otomatis"
                            "ambiguous" -> "tidak diklik: kartu ambigu"
                            else -> "tidak diklik: tombol Allow sekali/" +
                                "Tolak tidak ditemukan di kartu"
                        },
                    )
                    if (AutoApproveLogic.shouldLogResult(
                            AutoApproveStore.log(this), entry,
                        )
                    ) {
                        AutoApproveStore.appendLog(this, entry)
                    }
                    if (result == "ok") {
                        probeApprovals()
                        probeQuotaAndTasks()
                    }
                }
            }
        } catch (e: Exception) {
            // Gagal apa pun = tidak klik. Kartu tetap menunggu manual.
        }
    }

    /**
     * Jalankan permintaan Setujui/Tolak dari panel dashboard, hanya
     * bila kartu yang sama masih ada persis. Gagal = hasil jujur
     * ditulis untuk dashboard, tidak mengklik tombol lain.
     */
    private fun checkApprovalAction() {
        try {
            val req = ApprovalStore.readAction(this, slot) ?: return
            // Permintaan basi (>2 menit, mis. slot baru bangun) tidak
            // dijalankan — keadaan halaman bisa sudah berubah.
            if (System.currentTimeMillis() - req.atMs > 120_000L) {
                ApprovalStore.clearAction(this, slot)
                ApprovalStore.writeResult(this, slot, "notfound")
                return
            }
            if (!::webView.isInitialized || crashView.visibility == View.VISIBLE ||
                !isMusePage()
            ) {
                return
            }
            ApprovalStore.clearAction(this, slot)
            webView.evaluateJavascript(
                jsApprovalClick(req.approve, req.summary),
            ) { raw ->
                val result = raw?.trim()?.trim('"') ?: "notfound"
                ApprovalStore.writeResult(
                    this, slot,
                    if (result in setOf("ok", "ambiguous")) result else "notfound",
                )
                // Segarkan daftar kartu + tugas setelah klik.
                probeApprovals()
                probeQuotaAndTasks()
            }
        } catch (e: Exception) {
            // Diam saja — dashboard menampilkan belum ada hasil.
        }
    }

    /**
     * Probe kuota + tugas v0.16 (baca-saja, di proses slot yang sudah
     * login). Hasil ringkas ditulis untuk dashboard. Tidak terbaca =
     * file lama dibiarkan / dashboard menulis "belum terbaca".
     */
    private fun probeQuotaAndTasks(force: Boolean = false) {
        // v0.17: probe teks halaman itu berat; batasi 5 menit sekali
        // kecuali diminta segarkan / slot ditinggalkan.
        val now = System.currentTimeMillis()
        if (!force && now - lastQuotaProbeMs < QUOTA_PROBE_MIN_GAP_MS) return
        lastQuotaProbeMs = now
        try {
            webView.evaluateJavascript(JS_TEXT_PROBE) { raw ->
                val text = try {
                    org.json.JSONArray("[$raw]").optString(0)
                } catch (e: Exception) { "" }
                val quota = QuotaLogic.parse(text)
                if (quota != null) {
                    SlotStateStore.writeQuota(this, slot, quota)
                    SlotStateStore.clearQuotaFailure(this, slot)
                } else {
                    // v0.18.6: kegagalan dicatat alasannya; angka lama
                    // tidak dicap segar.
                    SlotStateStore.writeQuotaFailure(
                        this, slot, QuotaLogic.failureReason(text),
                    )
                }
                if (text.isBlank()) return@evaluateJavascript
                val tasks = TaskLogic.parse(text)
                SlotStateStore.writeTasks(this, slot, tasks)
                evaluateAlerts(quota, tasks)
            }
        } catch (e: Exception) {
            // WebView mati — diam saja, dashboard jujur "belum terbaca".
        }
    }

    /**
     * Peringatan dini v0.17 dari hasil probe baca-saja: kuota rendah
     * (<10% sisa, sekali sampai pulih) dan tugas menunggu persetujuan
     * (saat jumlahnya naik). Anti-spam di AlertLogic; saklar dashboard
     * di AlertPrefs. Tidak pernah menyetujui apa pun sendiri.
     */
    private fun evaluateAlerts(quota: QuotaInfo?, tasks: TaskCounts) {
        try {
            var state = AlertStateStore.read(this, slot)
            val (quotaFire, afterQuota) = AlertLogic.quotaLow(state, quota?.percentLeft)
            val (taskFire, afterTasks) =
                AlertLogic.waitingApproval(afterQuota, tasks.waitingApproval)
            // v0.18.5: flag anti-spam hanya disimpan bila peringatan bisa
            // tampil; kalau saklar mati/izin ditolak, peringatan tetap
            // siap bunyi begitu diaktifkan lagi.
            val canNotify = AlertPrefs.enabled(this) &&
                SpaceNotifier.areNotificationsEnabled(this)
            if (canNotify) {
                state = afterTasks
                AlertStateStore.write(this, slot, state)
            }
            if (!canNotify || !::space.isInitialized) return
            if (quotaFire && quota != null) {
                SpaceNotifier.notifyAlert(
                    this, space,
                    "Kuota ${space.name} tinggal ${quota.percentLeft}%",
                    "Sisa kuota mingguan slot ${space.name} di bawah " +
                        "${AlertLogic.LOW_QUOTA_PERCENT}%" +
                        (if (quota.resetText.isNotEmpty()) " (${quota.resetText})" else "") +
                        ". Ketuk untuk membuka slotnya.",
                )
            }
            if (taskFire) {
                SpaceNotifier.notifyAlert(
                    this, space,
                    "Ada tugas menunggu persetujuan",
                    "${tasks.waitingApproval} tugas di slot ${space.name} " +
                        "menunggu persetujuanmu. Ketuk untuk membuka dan memeriksa.",
                )
            }
        } catch (e: Exception) {
            // Peringatan gagal tidak boleh mengganggu slot.
        }
    }

    /** Ganti akun cepat v0.16: daftar akun + kuota terbaca. Manual. */
    private fun showSwitchAccount() {
        val spaces = SpaceStore.load(this)
        val labels = spaces.map { sp ->
            val q = SlotStateStore.readQuota(this, sp.slot)
            val mark = if (sp.slot == slot) " (ini)" else ""
            "${sp.name}$mark — ${QuotaLogic.label(q)}"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Ganti akun")
            .setItems(labels) { _, which ->
                val target = spaces[which]
                if (target.slot != slot) {
                    SpaceStore.markOpened(this, target.slot)
                    startActivity(Shortcuts.spaceIntent(this, target))
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // ---- Layar penuh v0.16 ----
    private var fullscreenOn = false
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    /** Langkah zoom halaman (v0.16.4), tersimpan per slot. */
    private fun stepZoom(up: Boolean) {
        setZoom(if (up) ZoomLogic.next(zoomPercent) else ZoomLogic.prev(zoomPercent))
    }

    private fun setZoom(target: Int) {
        val t = ZoomLogic.normalize(target)
        if (t == zoomPercent) { toastZoom(); return }
        if (::webView.isInitialized) webView.zoomBy(ZoomLogic.factor(zoomPercent, t))
        zoomPercent = t
        ZoomStore.save(this, slot, t)
        if (::zoomLabel.isInitialized) zoomLabel.text = ZoomLogic.label(t)
        toastZoom()
    }

    private fun toastZoom() {
        Toast.makeText(this, "Zoom " + ZoomLogic.label(zoomPercent), Toast.LENGTH_SHORT).show()
    }

    /** Bilah atas + strip aksen tampil/sembunyi bersama (fullscreen). */
    private fun setTopbarVisible(show: Boolean) {
        val v = if (show) View.VISIBLE else View.GONE
        findViewById<View>(R.id.space_topbar).visibility = v
        findViewById<View>(R.id.space_strip).visibility = v
    }

    private fun toggleFullscreen() {
        fullscreenOn = !fullscreenOn
        setTopbarVisible(!fullscreenOn)
        applyImmersive(fullscreenOn)
        if (fullscreenOn) {
            Toast.makeText(this, "Layar penuh — tekan ⛶ lagi / Back untuk keluar",
                Toast.LENGTH_SHORT).show()
        }
    }

    private fun applyImmersive(on: Boolean) {
        // WindowInsetsController baru ada di API 30; di API 28-29 panggilan
        // itu melempar NoSuchMethodError (bukan Exception), jadi wajib
        // dijaga versi dulu, bukan cuma try/catch.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val controller = window.insetsController ?: return
            if (on) {
                controller.hide(WindowInsets.Type.systemBars())
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsets.Type.systemBars())
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (on) {
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            } else {
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            }
        }
    }

    /**
     * Tampilkan notifikasi lokal kalau Space ini sedang di latar belakang
     * dan halamannya masih muse.ai. Di depan (isForeground) tidak perlu —
     * Seed sudah melihat sendiri halamannya.
     */
    private fun maybeNotify() {
        if (isForeground) return
        if (!isMusePage()) return
        if (!::space.isInitialized) return
        SpaceNotifier.notifyChange(this, space)
    }

    /** True kalau halaman terakhir Space ini masih di muse.ai (bukan tautan luar). */
    private fun isMusePage(): Boolean {
        return try {
            val host = Uri.parse(lastUrl).host?.lowercase(Locale.ROOT) ?: return false
            host == "muse.ai" || host.endsWith(".muse.ai")
        } catch (e: Exception) {
            false
        }
    }

    // ================= Upload file =================

    /**
     * Apakah input file ini menerima gambar? True kalau acceptTypes kosong
     * (tanpa atribut accept = terima semua), berisi wildcard, atau ada yang
     * diawali "image/". Dipakai sebagai gerbang opsi kamera — seperti
     * Chrome, kamera ditawarkan untuk input gambar walaupun website tidak
     * memakai atribut HTML `capture` (isCaptureEnabled hanya true kalau
     * ada atribut capture, dan tombol lampiran biasa tidak memilikinya).
     */
    private fun acceptsImages(params: WebChromeClient.FileChooserParams): Boolean {
        val types = params.acceptTypes
        if (types.isEmpty()) return true
        return types.any { type ->
            val t = type.trim()
            t.isEmpty() || t == "*/*" || t.startsWith("image/")
        }
    }

    private fun openFileChooser(params: WebChromeClient.FileChooserParams) {
        val allowMultiple = params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
        val acceptType = params.acceptTypes.firstOrNull { it.isNotBlank() } ?: "*/*"
        val contentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = acceptType
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, allowMultiple)
        }
        val intents = mutableListOf<Intent>()
        if (acceptsImages(params) &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        ) {
            createCameraPhotoUri()?.let { uri ->
                cameraPhotoUri = uri
                val capture = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                    putExtra(MediaStore.EXTRA_OUTPUT, uri)
                    addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                }
                intents.add(capture)
            }
        }
        val chooser = Intent.createChooser(contentIntent, "Pilih file").apply {
            if (intents.isNotEmpty()) putExtra(Intent.EXTRA_INITIAL_INTENTS, intents.toTypedArray())
        }
        try {
            startActivityForResult(chooser, REQ_FILE_CHOOSER)
        } catch (e: ActivityNotFoundException) {
            filePathCallback?.onReceiveValue(null)
            filePathCallback = null
            Toast.makeText(this, "Tidak ada aplikasi pemilih file", Toast.LENGTH_SHORT).show()
        }
    }

    /** File foto sementara untuk jepretan kamera, dibagikan via FileProvider. */
    private fun createCameraPhotoUri(): Uri? {
        return try {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val file = File.createTempFile("muse_${stamp}_", ".jpg", cacheDir)
            FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        } catch (e: Exception) {
            null
        }
    }

    @Deprecated("Dipakai untuk file chooser (Activity biasa, bukan ComponentActivity).")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_FILE_CHOOSER) return
        val callback = filePathCallback
        filePathCallback = null
        if (callback == null) return
        if (resultCode != RESULT_OK) {
            callback.onReceiveValue(null)
            return
        }
        val uris = mutableListOf<Uri>()
        data?.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i).uri?.let { uris.add(it) }
            }
        }
        if (uris.isEmpty()) {
            data?.data?.let { uris.add(it) }
        }
        if (uris.isEmpty()) {
            cameraPhotoUri?.let { uris.add(it) }
        }
        cameraPhotoUri = null
        callback.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
    }

    // ================= Download =================

    /**
     * Batal (v0.16.1): bar hilang SAAT ITU JUGA, unduhan dihentikan
     * (stream ditutup supaya read() yang memblokir lepas), file
     * setengah jadi dibersihkan jalur simpan. Callback lama dari
     * generasi ini diabaikan sesi, jadi bar tidak hidup lagi.
     */
    private fun cancelDownload() {
        val gen = downloadSession.cancel()
        val dl = downloader
        downloader = null
        dl?.cancel()
        dl?.abortBlob()
        hideDownloadBar()
        if (gen != 0) {
            Toast.makeText(this, "Unduhan dibatalkan", Toast.LENGTH_SHORT).show()
        }
    }

    private fun finishDownloadUi(gen: Int, dl: SlotDownloader, message: String) {
        if (!downloadSession.finish(gen)) return
        if (downloader === dl) downloader = null
        hideDownloadBar()
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun failDownloadUi(gen: Int, dl: SlotDownloader, e: Exception) {
        if (downloadSession.wasCancelled(gen)) return
        if (!downloadSession.finish(gen)) return
        if (downloader === dl) downloader = null
        hideDownloadBar()
        val message = e.message ?: DownloadFix.friendlyError(null)
        Toast.makeText(this, "Unduhan gagal: $message", Toast.LENGTH_LONG).show()
    }

    private fun startDownload(url: String, userAgent: String, contentDisposition: String, mimeType: String) {
        val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
        // v0.16.9: unduhan sama yang terpicu ulang dalam jendela singkat
        // (klik ganda / halaman dimuat ulang) ditolak; unduh ulang
        // sengaja setelah jeda wajar tetap boleh. Blob/data URL unik
        // tiap klik, jadi kuncinya nama file.
        val dedupeKey = if (url.startsWith("blob:") || url.startsWith("data:")) {
            "file:$fileName"
        } else {
            url
        }
        if (!recentDownloads.shouldStart(dedupeKey)) return
        // URL unduhan jangan jadi halaman terakhir slot ini.
        if (lastUrl == url) {
            lastUrl = lastMuseUrl.ifEmpty { space.homeUrl }
            SpaceStore.saveLastUrl(this, slot, lastUrl)
        }
        when {
            url.startsWith("blob:") -> {
                // Minta halaman membaca blob-nya sendiri dan mengirimnya
                // per potongan ke jembatan SeedDownload (v0.16.1: video
                // besar tidak lagi satu base64 utuh di memori). Sesi +
                // downloader dibuat DULU supaya Batal bekerja selama
                // halaman masih membaca blob.
                val dl = SlotDownloader(this)
                downloader = dl
                val gen = downloadSession.begin()
                blobGeneration = gen
                showDownloadBar(fileName, -1)
                // v0.16.2: blob dibaca per potongan slice (bukan
                // arrayBuffer utuh yang menghabiskan memori untuk
                // video) dan diambil dari registry hook bila URL-nya
                // sudah dicabut halaman. Lihat DownloadJs.
                val js = DownloadJs.blobDownloadScript(
                    url, fileName, mimeType, DownloadFix.BLOB_CHUNK_BYTES,
                )
                webView.evaluateJavascript(js, null)
            }
            url.startsWith("data:") -> {
                val comma = url.indexOf(',')
                if (comma < 0) {
                    Toast.makeText(this, "Unduhan gagal dimulai", Toast.LENGTH_SHORT).show()
                    return
                }
                val header = url.substring(0, comma)
                val data = url.substring(comma + 1)
                val base64 = if (header.contains("base64")) {
                    data
                } else {
                    android.util.Base64.encodeToString(
                        Uri.decode(data).toByteArray(Charsets.UTF_8),
                        android.util.Base64.NO_WRAP,
                    )
                }
                startBase64Download(fileName, mimeType, base64)
            }
            else -> {
                val dl = SlotDownloader(this)
                downloader = dl
                val gen = downloadSession.begin()
                showDownloadBar(fileName, -1)
                val referer = webView.url
                Thread {
                    try {
                        val result = dl.downloadHttp(
                            url,
                            userAgent,
                            // Cookie ditanya per host tujuan (termasuk
                            // setelah redirect), bukan satu cookie untuk
                            // semua host.
                            { target ->
                                try {
                                    CookieManager.getInstance().getCookie(target)
                                } catch (e: Exception) {
                                    null
                                }
                            },
                            referer,
                            fileName,
                            mimeType,
                            slotProxy,
                        ) { percent ->
                            runOnUiThread {
                                if (downloadSession.shouldShow(gen)) {
                                    showDownloadBar(fileName, percent)
                                }
                            }
                        }
                        runOnUiThread { finishDownloadUi(gen, dl, "Selesai — $result") }
                    } catch (e: Exception) {
                        runOnUiThread { failDownloadUi(gen, dl, e) }
                    }
                }.start()
            }
        }
    }

    private fun startBase64Download(fileName: String, mimeType: String, base64: String) {
        val dl = SlotDownloader(this)
        downloader = dl
        val gen = downloadSession.begin()
        showDownloadBar(fileName, -1)
        Thread {
            try {
                val result = dl.saveBase64(base64, fileName, mimeType) { percent ->
                    runOnUiThread {
                        if (downloadSession.shouldShow(gen)) showDownloadBar(fileName, percent)
                    }
                }
                runOnUiThread { finishDownloadUi(gen, dl, "Selesai — $result") }
            } catch (e: Exception) {
                runOnUiThread { failDownloadUi(gen, dl, e) }
            }
        }.start()
    }

    private fun showDownloadBar(fileName: String, percent: Int) {
        if (!::downloadBar.isInitialized) return
        downloadBar.visibility = View.VISIBLE
        downloadText.text = if (percent in 0..100) {
            "Mengunduh $fileName — $percent%"
        } else {
            "Mengunduh $fileName…"
        }
        downloadProgress.isIndeterminate = percent !in 0..100
        if (percent in 0..100) downloadProgress.progress = percent
    }

    private fun hideDownloadBar() {
        if (::downloadBar.isInitialized) downloadBar.visibility = View.GONE
    }

    // ================= Izin website =================

    /** Seed sudah setuju di dialog — sekarang cek izin Android-nya. */
    private fun grantWebPermission(request: PermissionRequest) {
        val androidPerms = request.resources.mapNotNull { res ->
            when (res) {
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> Manifest.permission.CAMERA
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> Manifest.permission.RECORD_AUDIO
                else -> null
            }
        }
        val missing = androidPerms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            request.grant(request.resources)
            return
        }
        pendingPermissionRequest = request
        pendingPermissionResources = request.resources
        requestPermissions(missing.toTypedArray(), REQ_WEB_PERMISSION)
    }

    private fun grantGeolocation(origin: String, callback: GeolocationPermissions.Callback) {
        val missing = listOf(
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ).filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            callback.invoke(origin, true, false)
            return
        }
        pendingGeolocationOrigin = origin
        pendingGeolocationCallback = callback
        requestPermissions(missing.toTypedArray(), REQ_GEOLOCATION)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            REQ_CAMERA_FOR_CHOOSER -> {
                // Kamera untuk jepretan di file chooser: lanjut buka chooser
                // (tanpa opsi kamera kalau Seed menolak izin kamera).
                val params = pendingFileChooserParams
                pendingFileChooserParams = null
                if (params != null) openFileChooser(params)
            }
            REQ_WEB_PERMISSION -> {
                val request = pendingPermissionRequest
                val resources = pendingPermissionResources
                pendingPermissionRequest = null
                pendingPermissionResources = emptyArray()
                if (request == null) return
                val granted = resources.filter { res ->
                    val perm = when (res) {
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> Manifest.permission.CAMERA
                        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> Manifest.permission.RECORD_AUDIO
                        else -> null
                    }
                    if (perm == null) {
                        true // Resource tanpa izin Android — Seed sudah setuju di dialog.
                    } else {
                        val idx = permissions.indexOf(perm)
                        idx >= 0 && grantResults[idx] == PackageManager.PERMISSION_GRANTED
                    }
                }
                if (granted.isEmpty()) request.deny() else request.grant(granted.toTypedArray())
            }
            REQ_GEOLOCATION -> {
                val origin = pendingGeolocationOrigin
                val callback = pendingGeolocationCallback
                pendingGeolocationOrigin = null
                pendingGeolocationCallback = null
                if (origin == null || callback == null) return
                val ok = grantResults.any { it == PackageManager.PERMISSION_GRANTED }
                callback.invoke(origin, ok, false)
            }
        }
    }

    override fun onDestroy() {
        sleepHandler.removeCallbacks(sleepRunnable)
        // Berhenti cek berkala notifikasi — tidak ada yang jalan setelah Space mati.
        notifHandler.removeCallbacks(notifChecker)
        approvalHandler.removeCallbacks(approvalChecker)
        // Jangan gantung callback kalau activity mati.
        filePathCallback?.onReceiveValue(null)
        filePathCallback = null
        try { pendingPermissionRequest?.deny() } catch (e: Exception) { /* sudah dijawab */ }
        pendingPermissionRequest = null
        try {
            pendingGeolocationCallback?.invoke(pendingGeolocationOrigin ?: "", false, false)
        } catch (e: Exception) { /* sudah dijawab */ }
        pendingGeolocationCallback = null
        if (::webView.isInitialized) webView.destroy()
        proxyForwarder?.stop()
        proxyForwarder = null
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (customView != null) {
            webView.webChromeClient?.onHideCustomView()
        } else if (fullscreenOn) {
            toggleFullscreen()
        } else if (::webView.isInitialized && webView.canGoBack()) {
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

class SpaceActivity6 : SpaceActivity() {
    override val slot = 6
}

class SpaceActivity7 : SpaceActivity() {
    override val slot = 7
}

class SpaceActivity8 : SpaceActivity() {
    override val slot = 8
}

class SpaceActivity9 : SpaceActivity() {
    override val slot = 9
}

class SpaceActivity10 : SpaceActivity() {
    override val slot = 10
}
