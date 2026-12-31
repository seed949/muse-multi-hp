package com.dorry.multimuse

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.dorry.multimuse.data.AlertPrefs
import com.dorry.multimuse.data.AlertStateStore
import com.dorry.multimuse.data.ApprovalStore
import com.dorry.multimuse.data.AutoApproveStore
import com.dorry.multimuse.data.AutoBackupStore
import com.dorry.multimuse.data.AvatarStore
import com.dorry.multimuse.data.DownloadDirFile
import com.dorry.multimuse.data.LoginStatusStore
import com.dorry.multimuse.data.ProxyDiagStore
import com.dorry.multimuse.data.ProxyStore
import com.dorry.multimuse.data.QuotaHistoryStore
import com.dorry.multimuse.data.QuotaRefreshStore
import com.dorry.multimuse.data.SlotStateStore
import com.dorry.multimuse.data.Space
import com.dorry.multimuse.data.SpaceBackup
import com.dorry.multimuse.data.SpaceStore
import com.dorry.multimuse.data.ThemeFile

/**
 * Dashboard — daftar Space. TIDAK PERNAH membuat WebView.
 * Tap Space → buka SpaceActivity slot itu (proses :spaceN).
 * Long-press → menu Buka / Ganti nama / Hapus. Hapus juga menghapus sesi
 * login Space itu (lihat SpaceStore.delete).
 *
 * Fase 2: dialog tambah/edit Space bisa pilih warna + ikon (8 warna, 8 ikon).
 *
 * v2 (kunci PIN / biometrik): onResume memeriksa kunci — kalau kunci aktif
 * dan aplikasi sudah tidak dipakai 3 menit, layar kunci tampil dulu
 * sebelum daftar Space terlihat. Pengaturan kunci ada di tombol
 * "Kunci aplikasi" di bawah tombol tambah Space.
 */
class MainActivity : Activity() {

    companion object {
        private const val REQ_CREATE_BACKUP = 2001
        private const val REQ_OPEN_BACKUP = 2002
        private const val REQ_NOTIFICATIONS = 2003
        private const val REQ_WALLPAPER = 2004
        private const val REQ_AVATAR = 2005
        private const val REQ_DOWNLOAD_DIR = 2006
        private const val REQ_VPN_PREPARE = 2007
        private const val REQ_VPN_CONFIG = 2008
        private const val REQ_AUTO_BACKUP_DIR = 2009
    }

    /** Kata pencarian dashboard (v0.15). */
    private var searchQuery: String = ""
    /** v0.17: filter login + mode urutan tampilan dashboard. */
    private var loginFilter: LoginFilter = LoginFilter.ALL
    private var sortMode: SortMode = SortMode.MANUAL
    /** Space yang sedang dipilihkan avatar gambar. */
    private var pendingAvatarSpace: Space? = null

    private lateinit var adapter: SpaceAdapter
    private var spaces: MutableList<Space> = mutableListOf()

    /** State pilihan warna + ikon di dialog tambah/edit Space. */
    private class DialogState(var color: Int, var icon: String, var iconPicked: Boolean = false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // v0.13.0-tabs: warisi login dari folder bersama v0.12.x ke folder
        // tiap panel tab (sekali saja, sebelum WebView mana pun dibuat).
        // Kalau gagal / tidak ada yang diwarisi, panel tinggal login ulang.
        TabLoginMigration.migrateFromV012(this)

        setContentView(R.layout.activity_main)
        setupSystemBars()

        // Pemakaian pertama: buatkan Space 1 default supaya Seed langsung
        // bisa login tanpa tambah manual dulu.
        spaces = SpaceStore.load(this)
        if (spaces.isEmpty()) {
            SpaceStore.create(this, "Space 1", SpaceStore.DEFAULT_HOME_URL)
            spaces = SpaceStore.load(this)
        }

        val recycler = findViewById<RecyclerView>(R.id.space_list)
        recycler.layoutManager = LinearLayoutManager(this)
        adapter = SpaceAdapter(
            spaces = spaces,
            onOpen = { space -> openSpace(space) },
            onLongPress = { space -> showSpaceMenu(space) },
        )
        recycler.adapter = adapter

        findViewById<Button>(R.id.btn_add_space).setOnClickListener { showAddDialog() }
        // v0.17.2: semua alat di satu tombol Menu berpanel.
        findViewById<Button>(R.id.btn_menu).setOnClickListener { showToolsMenu() }
        // Seed 16 Des 2026: diskusi pindah ke Discord biar bisa online
        // bareng. Tombol ini hanya membuka Discord (aplikasi bila ada,
        // browser bila tidak) — TANPA token bot di APK.
        findViewById<Button>(R.id.btn_diskusi).setOnClickListener { openDiscord() }
        sortMode = DashboardSortLogic.parseSort(
            getSharedPreferences("muse_multi_settings", MODE_PRIVATE)
                .getString("sort_mode", null),
        )
        findViewById<Button>(R.id.chip_filter_all).setOnClickListener {
            loginFilter = LoginFilter.ALL; reload()
        }
        findViewById<Button>(R.id.chip_filter_in).setOnClickListener {
            loginFilter = LoginFilter.LOGGED_IN; reload()
        }
        findViewById<Button>(R.id.chip_filter_out).setOnClickListener {
            loginFilter = LoginFilter.LOGGED_OUT; reload()
        }
        findViewById<Button>(R.id.btn_sort_mode).setOnClickListener {
            sortMode = DashboardSortLogic.nextSort(sortMode)
            getSharedPreferences("muse_multi_settings", MODE_PRIVATE)
                .edit().putString("sort_mode", sortMode.name).apply()
            reload()
        }
        findViewById<Button>(R.id.btn_refresh_quota).setOnClickListener {
            QuotaRefreshStore.request(this)
            Toast.makeText(
                this,
                "Kuota disegarkan dari slot yang masih hidup. " +
                    "Slot yang tidur terbaca lagi setelah dibuka.",
                Toast.LENGTH_LONG,
            ).show()
            // v0.18.5: gambar ulang bertahap — slot hidup kini melihat
            // permintaan dalam <=5 dtk, jadi cek di 3 dtk dan 8 dtk.
            val root = findViewById<View>(R.id.root)
            root.postDelayed({ reload() }, 3000)
            root.postDelayed({ reload() }, 8000)
        }
        AutoBackupScheduler.schedule(this)
        setupSearch(recycler)
        setupDragReorder(recycler)
        refreshEmptyState()
        Shortcuts.refresh(this)
        maybeAskNotificationPermission()
    }

    /**
     * v0.15.1 (laporan Seed): status bar atas ikonnya putih di latar pink
     * (tidak kelihatan) dan dock bawah ketutup navigation bar. Beri ruang
     * sebesar bar sistem: konten turun dari status bar, dock naik dari
     * navigation bar.
     */
    private fun setupSystemBars() {
        val content = findViewById<LinearLayout>(R.id.content)
        val dockScroll = findViewById<HorizontalScrollView>(R.id.dock_scroll)
        SystemBars.onInsets(findViewById(R.id.root)) { top, bottom ->
            content.setPadding(
                content.paddingLeft, dp(16) + top,
                content.paddingRight, dp(96) + bottom,
            )
            val lp = dockScroll.layoutParams as FrameLayout.LayoutParams
            lp.bottomMargin = dp(14) + bottom
            dockScroll.layoutParams = lp
        }
    }

    /** v0.18.5: selama dashboard di depan, gambar ulang berkala supaya
     *  kuota/status yang ditulis slot hidup + umur datanya bergerak
     *  tanpa pindah layar. Berhenti saat dashboard ditinggalkan. */
    private val dashboardRefresh = object : Runnable {
        override fun run() {
            reload()
            findViewById<View>(R.id.root).postDelayed(this, 45_000)
        }
    }

    override fun onResume() {
        super.onResume()
        checkLock()
        reload()
        val root = findViewById<View>(R.id.root)
        root.removeCallbacks(dashboardRefresh)
        root.postDelayed(dashboardRefresh, 45_000)
        maybeRemindBackup()
    }

    override fun onPause() {
        findViewById<View>(R.id.root).removeCallbacks(dashboardRefresh)
        // Aplikasi ditinggalkan (mis. pindah ke Space / aplikasi lain) —
        // perbarui "terakhir dipakai" supaya sesi kunci tidak kedaluwarsa
        // di tengah pemakaian.
        LockStore.touchSession(this)
        super.onPause()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_VPN_PREPARE) {
            if (resultCode == RESULT_OK) {
                VpnManager.start(this)
                Toast.makeText(this, "VPN menyambung…", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(
                    this, "Izin VPN ditolak, VPN tidak menyala", Toast.LENGTH_LONG,
                ).show()
            }
            return
        }
        if (resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        if (requestCode == REQ_WALLPAPER) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (e: Exception) { /* izin sementara tetap bisa dipakai sesi ini */ }
            DashboardPrefs.setWallpaper(this, uri)
            applyTheme()
            Toast.makeText(this, "Wallpaper dashboard diganti", Toast.LENGTH_SHORT).show()
            return
        }
        when (requestCode) {
            REQ_CREATE_BACKUP -> writeBackupFile(uri)
            REQ_OPEN_BACKUP -> readBackupFile(uri)
            REQ_AVATAR -> applyAvatar(uri)
            REQ_DOWNLOAD_DIR -> applyDownloadDir(uri)
            REQ_VPN_CONFIG -> importVpnConfig(uri)
            REQ_AUTO_BACKUP_DIR -> applyAutoBackupDir(uri)
        }
    }

    /**
     * Gerbang kunci v2: kalau kunci aktif dan sesi kedaluwarsa, tampilkan
     * layar kunci dulu. Kalau masih dalam sesi, perbarui "terakhir dipakai".
     * Hanya dipanggil dari onResume — onResume juga jalan saat pertama kali
     * dashboard tampil, dan saat kembali dari Space; layar kunci di atas
     * menahan MainActivity, jadi tidak ada celah masuk tanpa buka kunci.
     */
    private fun checkLock() {
        if (LockStore.needsLock(this)) {
            startActivity(LockActivity.intentFor(this, LockActivity.TARGET_MAIN, 0))
        } else {
            LockStore.touchSession(this)
        }
    }

    private fun filteredSpaces(): List<Space> {
        val now = System.currentTimeMillis()
        val base = spaces.filter {
            // v0.18.5: pencarian multi-kata, abaikan diakritik.
            SpaceSearchLogic.matches(searchQuery, it.name, it.label) &&
                DashboardSortLogic.matchesFilter(
                    loginFilter, LoginStatusStore.read(this, it.slot),
                )
        }
        return DashboardSortLogic.sort(
            base, sortMode,
            // Kuota basi (>24 jam) tidak ikut lomba urutan.
            quotaLeft = {
                val q = SlotStateStore.readQuota(this, it.slot)
                QuotaFreshnessLogic.effectivePercent(q?.percentLeft, q?.readAtMs ?: 0L, now)
            },
            lastOpened = { SpaceStore.lastOpened(this, it.slot) },
            openCount = { SpaceStore.openCount(this, it.slot) },
            nowMs = now,
        )
    }

    private fun reload() {
        spaces = SpaceStore.load(this)
        // v0.17 anti-lag: baca file keadaan SEKALI per gambar ulang,
        // bukan per kartu saat RecyclerView menggambar.
        val openedSnap = spaces.associate { it.slot to SpaceStore.lastOpened(this, it.slot) }
        val loginSnap = spaces.associate { it.slot to LoginStatusStore.readWithTime(this, it.slot) }
        val expiredSnap = spaces.associate {
            it.slot to AlertStateStore.read(this, it.slot).loginExpiredAtMs
        }
        val aliveSnap = aliveSlots()
        val quotaSnap = spaces.associate { it.slot to SlotStateStore.readQuota(this, it.slot) }
        val unreadSnap = spaces.associate { it.slot to SlotStateStore.readUnread(this, it.slot) }
        val historySnap = spaces.associate { it.slot to QuotaHistoryStore.read(this, it.slot) }
        adapter.lastOpened = { space -> openedSnap[space.slot] ?: 0L }
        adapter.loginState = { space -> loginSnap[space.slot]?.first ?: LoginState.UNKNOWN }
        adapter.loginCheckedAt = { space -> loginSnap[space.slot]?.second ?: 0L }
        adapter.loginExpiredAt = { space -> expiredSnap[space.slot] ?: 0L }
        adapter.alive = { space -> space.slot in aliveSnap }
        adapter.quota = { space -> quotaSnap[space.slot] }
        val quotaFailSnap = spaces.associate {
            it.slot to SlotStateStore.readQuotaFailure(this, it.slot)
        }
        adapter.quotaFailure = { space -> quotaFailSnap[space.slot] }
        adapter.unread = { space -> unreadSnap[space.slot] ?: 0 }
        adapter.quotaHistory = { space -> historySnap[space.slot] ?: emptyList() }
        adapter.update(filteredSpaces())
        refreshEmptyState()
        refreshSummary()
        buildDock()
        applyTheme()
        findViewById<Button>(R.id.btn_sort_mode).text =
            DashboardSortLogic.sortLabel(sortMode)
        refreshFilterChips()
        // v0.17.2: lencana persetujuan menunggu kini di tombol Menu;
        // angka yang sama tampil di entri Tugas dalam panel.
        val waitingCards = spaces.sumOf { ApprovalStore.readCards(this, it.slot).size }
        findViewById<Button>(R.id.btn_menu).text = MenuLogic.menuButtonLabel(waitingCards)
        Shortcuts.refresh(this)
    }

    private fun refreshEmptyState() {
        findViewById<TextView>(R.id.empty_state).visibility =
            if (spaces.isEmpty()) View.VISIBLE else View.GONE
        findViewById<Button>(R.id.btn_add_space).isEnabled =
            spaces.size < SpaceStore.MAX_SPACES
    }

    // ================= Notifikasi per Space (v2, item 5) =================
    //
    // Minta izin notifikasi (Android 13+) — SEKALI saja, dengan penjelasan
    // dulu, saat pertama kali dashboard dibuka setelah update ini. Kalau
    // Seed menolak, tidak ditanya lagi (bisa diaktifkan sendiri di
    // Pengaturan HP → Aplikasi → Multy Seed → Notifikasi). Penonton
    // notifikasi (SpaceNotifier + watcher di SpaceActivity) diam saja kalau
    // izin tidak diberikan — tidak ada nagging.

    private fun maybeAskNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val prefs = getSharedPreferences("muse_multi_settings", MODE_PRIVATE)
        if (prefs.getBoolean("notif_permission_asked", false)) return
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            prefs.edit().putBoolean("notif_permission_asked", true).apply()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Notifikasi per Space?")
            .setMessage(
                "Aplikasi bisa memberi tahu saat ada perubahan di Space yang " +
                    "sedang berjalan di latar belakang — satu kartu notifikasi " +
                    "per Space, berlabel nama Space-nya dan memakai warna " +
                    "Space itu, jadi tidak menumpuk.\n\n" +
                    "Batasnya, jujur: ini BUKAN push dari server Muse " +
                    "(WebView tidak bisa menerima push). Notifikasi hanya " +
                    "muncul selama Space masih berjalan di latar belakang. " +
                    "Kalau Space ditutup atau dimatikan sistem, tidak ada " +
                    "notifikasi sampai Space dibuka lagi.",
            )
            .setPositiveButton("Izinkan") { _, _ ->
                prefs.edit().putBoolean("notif_permission_asked", true).apply()
                requestPermissions(
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    REQ_NOTIFICATIONS,
                )
            }
            .setNegativeButton("Nanti saja") { _, _ ->
                prefs.edit().putBoolean("notif_permission_asked", true).apply()
            }
            .setCancelable(false)
            .show()
    }

    /** v0.16: buka manual akun kuota terbanyak yang terbaca. */
    private fun openBestQuota() {
        val now = System.currentTimeMillis()
        val bySlot = spaces.associate {
            val q = SlotStateStore.readQuota(this, it.slot)
            it.slot to QuotaFreshnessLogic.effectivePercent(
                q?.percentLeft, q?.readAtMs ?: 0L, now,
            )
        }
        val best = QuotaLogic.bestSlot(bySlot)
        val space = spaces.firstOrNull { it.slot == best }
        if (space == null) {
            Toast.makeText(
                this,
                "Kuota segar belum terbaca di slot mana pun. Buka slotnya dulu sebentar, lalu coba lagi",
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        Toast.makeText(
            this,
            "Kuota terbanyak: ${space.name} (${bySlot[space.slot]}%)",
            Toast.LENGTH_SHORT,
        ).show()
        openSpace(space)
    }

    /**
     * v0.16 panel tugas lintas akun (baca-saja); v0.16.3 dirapikan
     * jadi kartu per akun selaras pink metalik (permintaan Seed).
     * Logika baca tidak berubah, hanya tampilan + urutan.
     */
    private fun showTaskPanel() {
        val dark = DashboardPrefs.effectiveDark(this)
        val bySlot = spaces.associateBy { it.slot }
        val rows = TaskPanelLogic.sorted(
            spaces.map { TaskPanelRow(it.slot, SlotStateStore.readTasks(this, it.slot)) },
        )
        val root = PanelUi.container(this, dark, "Panel tugas semua akun")
        root.addView(PanelUi.spacer(this, 12))
        // v0.17 panel persetujuan cepat: bagian menunggu persetujuan
        // paling atas, di panel yang sama (tanpa tombol baru).
        lateinit var approvalDialog: AlertDialog
        val alive = aliveSlots()
        val approvalCards = spaces.flatMap { sp ->
            ApprovalStore.readCards(this, sp.slot).map { sp to it }
        }
        if (approvalCards.isNotEmpty()) {
            root.addView(TextView(this).apply {
                text = "Menunggu persetujuan (${approvalCards.size})"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(PanelUi.titleColor(this@MainActivity, dark))
            })
            root.addView(PanelUi.spacer(this, 8))
            approvalCards.forEach { (space, card) ->
                val asleep = space.slot !in alive
                val cardView = PanelUi.card(this, dark, true)
                cardView.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(10) }
                val body = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                    )
                }
                body.addView(TextView(this).apply {
                    text = space.name + if (asleep) " — slot tidur" else ""
                    textSize = 15f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(PanelUi.cardTitleColor(this@MainActivity, dark, attention = true))
                })
                body.addView(TextView(this).apply {
                    text = if (asleep) {
                        "Slot tidur — buka untuk memeriksa. Ringkasan terakhir: " +
                            card.summary
                    } else {
                        card.summary
                    }
                    textSize = 13f
                    setTextColor(PanelUi.cardMutedColor(this@MainActivity, dark, attention = true))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(4) }
                })
                val actions = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(10) }
                }
                fun actionBtn(label: String, weight: Float, act: () -> Unit) {
                    actions.addView(Button(this).apply {
                        text = label
                        isAllCaps = false
                        textSize = 13f
                        layoutParams = LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, weight,
                        ).apply { marginEnd = dp(6) }
                        setOnClickListener { act() }
                    })
                }
                if (!asleep) {
                    actionBtn("✓ Setujui", 1f) {
                        approvalDialog.dismiss()
                        sendApprovalAction(space, card, approve = true)
                    }
                    actionBtn("✕ Tolak", 1f) {
                        approvalDialog.dismiss()
                        sendApprovalAction(space, card, approve = false)
                    }
                }
                actionBtn("Buka slot", 1f) {
                    approvalDialog.dismiss()
                    openSpace(space)
                }
                body.addView(actions)
                // v0.18.6: setiap kartu menunggu menampilkan alasan
                // jujur kenapa tidak diauto-approve; tombol Percaya ini
                // membuat aturan berkunci stabil (jenis aksi + situs/
                // akun) yang cocok untuk kartu berikutnya.
                if (!asleep) {
                    val decision = AutoApproveLogic.evaluate(
                        card.summary,
                        slotContext = "${space.name} ${space.label}",
                        slot = space.slot,
                        rules = AutoApproveStore.rules(this),
                        state = AutoApproveStore.state(this),
                        nowMs = System.currentTimeMillis(),
                    )
                    body.addView(PanelUi.note(
                        this, dark, decision.reason, attention = true,
                    ).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                        ).apply { topMargin = dp(8) }
                    })
                    val classified = decision.card
                    if (classified != null && decision.canTrust) {
                        body.addView(Button(this).apply {
                            text = "🛡️ Percaya ini di ${space.name}"
                            isAllCaps = false
                            textSize = 13.5f
                            minHeight = dp(48)
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                            ).apply { topMargin = dp(8) }
                            setOnClickListener {
                                confirmTrust(space, card, classified) {
                                    approvalDialog.dismiss()
                                }
                            }
                        })
                    }
                }
                cardView.addView(body)
                root.addView(cardView)
            }
            root.addView(PanelUi.note(
                this, dark,
                "Setujui/Tolak diteruskan ke slotnya dan hanya menekan " +
                    "kartu yang sama persis, dari tekananmu. " +
                    "Auto-approve aturan Seed diatur di bawah.",
            ))
            root.addView(PanelUi.spacer(this, 12))
            root.addView(TextView(this).apply {
                text = "Tugas semua akun"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(PanelUi.titleColor(this@MainActivity, dark))
            })
            root.addView(PanelUi.spacer(this, 8))
        }
        addAutoApproveSection(root, dark) {
            approvalDialog.dismiss()
            showTaskPanel()
        }
        root.addView(PanelUi.spacer(this, 12))
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        lateinit var dialog: AlertDialog
        rows.forEach { row ->
            val space = bySlot[row.slot] ?: return@forEach
            val counts = row.counts
            val read = TaskPanelLogic.isRead(counts)
            val card = PanelUi.card(this, dark, TaskPanelLogic.needsAttention(counts))
            card.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(10) }
            card.alpha = if (read) 1f else 0.62f
            card.addView(TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
                gravity = Gravity.CENTER
                text = space.icon.ifEmpty { "M" }
                textSize = 19f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                background = Metallic.iconOval(space.color)
            })
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                ).apply { marginStart = dp(12) }
            }
            body.addView(TextView(this).apply {
                text = space.name
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                setTextColor(
                    PanelUi.cardTitleColor(
                        this@MainActivity, dark, TaskPanelLogic.needsAttention(counts),
                    ),
                )
            })
            if (!read || counts == null) {
                body.addView(TextView(this).apply {
                    text = "belum terbaca"
                    textSize = 12.5f
                    setTextColor(
                        PanelUi.cardMutedColor(
                            this@MainActivity, dark,
                            TaskPanelLogic.needsAttention(counts),
                        ),
                    )
                })
            } else {
                val chips = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(7) }
                }
                val waiting = counts.waitingApproval
                chips.addView(PanelUi.chip(
                    this, "menunggu", waiting,
                    if (waiting > 0) 0xFFC63D00.toInt() else 0xFFFFF3E0.toInt(),
                    if (waiting > 0) Color.WHITE else 0xFFBF360C.toInt(),
                ))
                listOf(
                    PanelUi.chip(
                        this, "berjalan", counts.running,
                        0xFFE3F2FD.toInt(), 0xFF1565C0.toInt(),
                    ),
                    PanelUi.chip(
                        this, "selesai", counts.done,
                        0xFFE8F5E9.toInt(), 0xFF2E7D32.toInt(),
                    ),
                ).forEach { chip ->
                    chip.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { marginStart = dp(7) }
                    chips.addView(chip)
                }
                body.addView(chips)
            }
            card.addView(body)
            card.contentDescription = "Buka ${space.name}"
            card.setOnClickListener {
                dialog.dismiss()
                openSpace(space)
            }
            list.addView(card)
        }
        root.addView(list)
        root.addView(PanelUi.spacer(this, 4))
        root.addView(PanelUi.note(
            this, dark,
            "Ketuk kartu untuk membuka slotnya. Hanya slot yang masih " +
                "hidup yang terpantau dan bisa mengklik otomatis.",
        ))
        root.addView(PanelUi.spacer(this, 12))
        root.addView(PanelUi.primaryButton(this, "Tutup") { dialog.dismiss() })
        dialog = AlertDialog.Builder(this)
            .setView(ScrollView(this).apply { addView(root) }).create()
        approvalDialog = dialog
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
    }

    /**
     * Kirim Setujui/Tolak ke proses slot, lalu tunggu hasilnya sebentar
     * dan laporkan jujur. Slot tidur tidak dibangunkan dari sini.
     */
    private fun sendApprovalAction(space: Space, card: ApprovalCard, approve: Boolean) {
        ApprovalStore.requestAction(this, card, approve)
        Toast.makeText(
            this,
            (if (approve) "Persetujuan" else "Penolakan") +
                " dikirim ke ${space.name}…",
            Toast.LENGTH_SHORT,
        ).show()
        findViewById<View>(R.id.root).postDelayed({
            val result = ApprovalStore.readResult(this, space.slot)
            val message = when (result) {
                "ok" -> (if (approve) "Disetujui" else "Ditolak") +
                    " di ${space.name}."
                "ambiguous" -> "Kartu di ${space.name} tidak bisa dibedakan " +
                    "dari kartu lain — tidak ada yang ditekan. Buka slotnya."
                "notfound" -> "Kartu di ${space.name} sudah tidak ada/berubah " +
                    "— tidak ada yang ditekan. Panel disegarkan."
                else -> "Belum ada jawaban dari slot ${space.name}. " +
                    "Buka slotnya untuk memeriksa."
            }
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            reload()
        }, 7000)
    }

    /**
     * Konfirmasi membuat aturan percaya dari kartu yang menunggu
     * (situs/aksi baru, only what I trust). Lingkupnya sempit dan
     * disebut persis: situs/aksi ini, slot ini. Kartu yang sedang
     * menunggu ikut disetujui sekali dari tekanan Seed ini;
     * berikutnya yang cocok jalan otomatis selama saklar hidup.
     */
    private fun confirmTrust(
        space: Space,
        card: ApprovalCard,
        classified: ClassifiedCard,
        closePanel: () -> Unit,
    ) {
        val what = if (classified.kind == AutoCardKind.SITE) {
            "situs ${classified.key}"
        } else {
            "jenis aksi yang sama (${classified.key})"
        }
        AlertDialog.Builder(this)
            .setTitle("🛡️ Percaya ini?")
            .setMessage(
                "Selama saklar auto-approve hidup, kartu $what di " +
                    "slot ${space.name} akan disetujui otomatis " +
                    "(tombol Allow sekali saja, tidak pernah " +
                    "Always allow).\n\n" +
                    "Tidak akan pernah otomatis: yang membuatmu " +
                    "keluar uang atau rugi, dan akun pengecualian " +
                    "Gmail, Shopee utama, Facebook, pencairan. " +
                    "Kartu yang tidak pasti tetap menunggu kamu.\n\n" +
                    "Kartu yang ini ikut disetujui sekarang.",
            )
            .setPositiveButton("Percaya ini") { _, _ ->
                AutoApproveStore.addRule(
                    this,
                    TrustRule(
                        slot = space.slot,
                        kind = classified.kind,
                        key = classified.key,
                        label = classified.label,
                        enabled = true,
                        createdAtMs = System.currentTimeMillis(),
                    ),
                )
                AutoApproveStore.saveState(
                    this,
                    AutoApproveLogic.turnOn(AutoApproveStore.state(this)),
                )
                closePanel()
                sendApprovalAction(space, card, approve = true)
                Toast.makeText(
                    this,
                    "Auto-approve hidup di ${space.name} " +
                        "untuk ${classified.label}",
                    Toast.LENGTH_LONG,
                ).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun fmtClock(ms: Long): String =
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
            .format(java.util.Date(ms))

    private fun fmtDateTime(ms: Long): String =
        java.text.SimpleDateFormat("dd MMM HH:mm", java.util.Locale.US)
            .format(java.util.Date(ms))

    /**
     * Bagian Auto-approve aturan Seed di panel Tugas: saklar
     * hidup/mati jelas, aturan percaya bisa dimati/dihapus
     * satu-satu, dan laporan aktivitas (apa + kapan).
     */
    private fun addAutoApproveSection(
        root: LinearLayout,
        dark: Boolean,
        refresh: () -> Unit,
    ) {
        val now = System.currentTimeMillis()
        val state = AutoApproveStore.state(this)
        val rules = AutoApproveStore.rules(this)
        val bySlot = spaces.associateBy { it.slot }
        fun slotName(slot: Int) = bySlot[slot]?.name ?: "Slot $slot"
        fun bigBtn(label: String, act: () -> Unit) = Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 13.5f
            minHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
            setOnClickListener { act() }
        }

        root.addView(PanelUi.spacer(this, 4))
        root.addView(TextView(this).apply {
            text = "🛡️ Auto-approve aturan Seed"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(PanelUi.titleColor(this@MainActivity, dark))
        })
        root.addView(PanelUi.spacer(this, 6))
        root.addView(TextView(this).apply {
            text = if (!state.masterOn) {
                "Saklar: MATI — semua kartu menunggu kamu."
            } else {
                "Saklar: HIDUP — akun boleh jalan otomatis."
            }
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(
                if (!state.masterOn) {
                    PanelUi.mutedColor(this@MainActivity, dark)
                } else {
                    DashboardPrefs.variant(this@MainActivity).okText
                },
            )
        })
        root.addView(PanelUi.note(
            this, dark,
            "Hanya yang sepele. Upload/komen/login/posting boleh " +
                "untuk Low Budget, Multy 01, TikTok @seed10270, " +
                "TikTok @jeruk.peres44, ZoyaLink, Agensi, GitHub. " +
                "Tidak pernah otomatis: keluar uang, rugi (termasuk " +
                "hapus repo), Gmail, Shopee utama, Facebook, " +
                "pencairan. Situs/aksi baru menunggu kamu percayai. " +
                "Hanya tombol Allow sekali.",
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(4) }
        })

        if (rules.isEmpty()) {
            root.addView(PanelUi.note(
                this, dark,
                "Belum ada aturan percaya tambahan. Akun boleh di " +
                    "atas tetap jalan saat saklar hidup. Aturan dibuat " +
                    "dari tombol “Percaya ini” pada kartu menunggu.",
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(8) }
            })
        }
        rules.forEach { rule ->
            val row = PanelUi.card(this, dark)
            row.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                )
            }
            body.addView(TextView(this).apply {
                text = (when (rule.kind) {
                    AutoCardKind.SITE -> "🌐 ${rule.label}"
                    AutoCardKind.WORK_ACTION -> "🛠️ ${rule.label}"
                    AutoCardKind.READ_ACTION -> "👀 ${rule.label}"
                }) + " — ${slotName(rule.slot)}"
                textSize = 13.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(PanelUi.titleColor(this@MainActivity, dark))
            })
            body.addView(TextView(this).apply {
                text = if (rule.enabled) "Aturan hidup" else "Aturan mati"
                textSize = 12.5f
                setTextColor(PanelUi.mutedColor(this@MainActivity, dark))
            })
            row.addView(body)
            val acts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            acts.addView(Button(this).apply {
                text = if (rule.enabled) "Matikan" else "Hidupkan"
                isAllCaps = false
                textSize = 12.5f
                minHeight = dp(44)
                minWidth = dp(104)
                setOnClickListener {
                    AutoApproveStore.setRuleEnabled(
                        this@MainActivity, rule, !rule.enabled,
                    )
                    refresh()
                }
            })
            acts.addView(Button(this).apply {
                text = "Hapus"
                isAllCaps = false
                textSize = 12.5f
                minHeight = dp(44)
                minWidth = dp(104)
                setOnClickListener {
                    AutoApproveStore.removeRule(this@MainActivity, rule)
                    refresh()
                }
            })
            row.addView(acts)
            root.addView(row)
        }

        if (!state.masterOn) {
            root.addView(bigBtn("▶ Hidupkan auto-approve") {
                AutoApproveStore.saveState(
                    this,
                    AutoApproveLogic.turnOn(AutoApproveStore.state(this)),
                )
                Toast.makeText(
                    this, "Auto-approve hidup (aturan Seed)",
                    Toast.LENGTH_SHORT,
                ).show()
                refresh()
            })
        } else {
            root.addView(bigBtn("⏹ Matikan auto-approve") {
                AutoApproveStore.saveState(
                    this,
                    AutoApproveLogic.killAll(AutoApproveStore.state(this)),
                )
                Toast.makeText(
                    this, "Auto-approve dimatikan",
                    Toast.LENGTH_SHORT,
                ).show()
                refresh()
            })
        }

        val log = AutoApproveStore.log(this)
        if (log.isNotEmpty()) {
            root.addView(PanelUi.spacer(this, 10))
            root.addView(TextView(this).apply {
                text = "Laporan aktivitas"
                textSize = 13.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(PanelUi.titleColor(this@MainActivity, dark))
            })
            log.take(20).forEach { entry ->
                root.addView(PanelUi.note(
                    this, dark,
                    "${fmtDateTime(entry.atMs)} • ${slotName(entry.slot)} • " +
                        "${entry.label} — ${entry.result}",
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(3) }
                })
            }
            root.addView(bigBtn("Bersihkan laporan") {
                AutoApproveStore.clearLog(this)
                refresh()
            })
        }
    }

    /** v0.16: monitor RAM + bebaskan memori tanpa logout. */
    private fun showRam() {
        val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
        val info = android.app.ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val alive = aliveSlotProcesses()
        val dark = DashboardPrefs.effectiveDark(this)
        val root = PanelUi.container(this, dark, "RAM")
        root.addView(PanelUi.spacer(this, 10))
        val card = PanelUi.card(this, dark)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(TextView(this).apply {
            text = RamLogic.label(info.availMem, info.totalMem)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(PanelUi.titleColor(this@MainActivity, dark))
        })
        body.addView(TextView(this).apply {
            text = "Slot yang masih hidup: ${alive.size} dari ${spaces.size}"
            textSize = 13f
            setTextColor(PanelUi.mutedColor(this@MainActivity, dark))
        })
        card.addView(body)
        root.addView(card)
        root.addView(PanelUi.spacer(this, 10))
        root.addView(PanelUi.note(
            this, dark,
            "Bebaskan = tidurkan semua slot. Login tetap aman, halaman " +
                "terakhir kembali saat dibuka. Notifikasi slot berhenti " +
                "sampai slot dibuka lagi.",
        ))
        root.addView(PanelUi.spacer(this, 12))
        lateinit var dialog: AlertDialog
        root.addView(PanelUi.primaryButton(this, "Bebaskan") {
            alive.forEach { pid ->
                try { android.os.Process.killProcess(pid) } catch (e: Exception) { }
            }
            Toast.makeText(this, "Slot ditidurkan, login tetap aman", Toast.LENGTH_LONG).show()
            dialog.dismiss()
            reload()
        })
        root.addView(PanelUi.quietButton(this, dark, "Tutup") { dialog.dismiss() })
        dialog = AlertDialog.Builder(this).setView(root).create()
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
    }

    private fun aliveSlotProcesses(): List<Int> {
        return try {
            val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
            am.runningAppProcesses
                ?.filter { it.processName.startsWith("$packageName:space") &&
                    !it.processName.contains("Diskusi") }
                ?.map { it.pid } ?: emptyList()
        } catch (e: Exception) { emptyList() }
    }

    private fun openSpace(space: Space) {
        SpaceStore.markOpened(this, space.slot)
        startActivity(Shortcuts.spaceIntent(this, space))
        // v0.17: tanpa animasi transisi berlebih — pindah slot terasa langsung.
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    // ================= v0.14: ringkasan, dock, tema, Discord =================

    private fun refreshSummary() {
        val last = spaces.maxByOrNull { SpaceStore.lastOpened(this, it.slot) }
        val lastMs = last?.let { SpaceStore.lastOpened(this, it.slot) } ?: 0L
        val alive = aliveSlots()
        val active = spaces.count { it.slot in alive }
        val sleep = spaces.size - active
        findViewById<TextView>(R.id.summary_text).text = DashboardLogic.summary(
            totalSlots = SpaceStore.MAX_SPACES,
            filled = spaces.size,
            lastName = last?.name,
            lastOpenedMs = lastMs,
            nowMs = System.currentTimeMillis(),
        ) + " • $active aktif, $sleep tidur"
    }

    /** Slot yang prosesnya masih hidup (aktif), sisanya tidur. */
    private fun aliveSlots(): Set<Int> {
        return try {
            val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
            am.runningAppProcesses
                ?.mapNotNull { info ->
                    val prefix = "$packageName:space"
                    if (!info.processName.startsWith(prefix)) null
                    else info.processName.removePrefix(prefix).toIntOrNull()
                }?.toSet() ?: emptySet()
        } catch (e: Exception) { emptySet() }
    }

    /** Chip filter aktif diberi aksen, yang lain netral. */
    private fun refreshFilterChips() {
        val v = DashboardPrefs.variant(this)
        val card = v.cardStops[0]
        val title = v.text
        val accent = v.primaryStops[1]
        fun chip(id: Int, active: Boolean) {
            findViewById<Button>(id).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(14).toFloat()
                    setColor(if (active) accent else card)
                    setStroke(dp(1), v.accentSoft)
                }
                setTextColor(if (active) Color.WHITE else title)
            }
        }
        chip(R.id.chip_filter_all, loginFilter == LoginFilter.ALL)
        chip(R.id.chip_filter_in, loginFilter == LoginFilter.LOGGED_IN)
        chip(R.id.chip_filter_out, loginFilter == LoginFilter.LOGGED_OUT)
        listOf(R.id.btn_sort_mode, R.id.btn_refresh_quota).forEach { id ->
            findViewById<Button>(id).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(14).toFloat()
                    setColor(card)
                    setStroke(dp(1), v.accentSoft)
                }
                setTextColor(title)
            }
        }
    }

    /** Dock melayang: satu tombol bulat per Space + tombol Discord. */
    private fun buildDock() {
        val dock = findViewById<LinearLayout>(R.id.dock)
        dock.removeAllViews()
        val palette = DashboardPrefs.palette(this)
        val v = DashboardPrefs.variant(this)
        dock.background = Metallic.dock(v, dp(32).toFloat(), dp(1))
        // v0.15.1: ikon dock mengecil supaya semua muat selebar layar
        // (7 slot + Discord dulu meluber kepotong tepi).
        val iconDp = DockLogic.iconSizeDp(
            resources.configuration.screenWidthDp, spaces.size + 1,
        )
        spaces.forEach { space ->
            val avatarBitmap = AvatarStore.load(this, space.avatarFile)
            if (avatarBitmap != null) {
                val img = ImageView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(iconDp), dp(iconDp)).apply {
                        marginEnd = dp(DockLogic.GAP_DP)
                    }
                    setImageBitmap(avatarBitmap)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    outlineProvider = object : android.view.ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: android.graphics.Outline) {
                            outline.setOval(0, 0, view.width, view.height)
                        }
                    }
                    clipToOutline = true
                    contentDescription = "Buka ${space.name}"
                    setOnClickListener { openSpace(space) }
                    setOnLongClickListener { showSpaceMenu(space); true }
                }
                dock.addView(img)
                return@forEach
            }
            val btn = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(iconDp), dp(iconDp)).apply {
                    marginEnd = dp(DockLogic.GAP_DP)
                }
                gravity = Gravity.CENTER
                text = space.icon.ifEmpty { "M" }
                textSize = 20f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                background = Metallic.iconOval(palette.calm(space.color))
                contentDescription = "Buka ${space.name}"
                setOnClickListener { openSpace(space) }
                setOnLongClickListener { showSpaceMenu(space); true }
            }
            dock.addView(btn)
        }
        val discord = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(iconDp), dp(iconDp))
            gravity = Gravity.CENTER
            text = "💬"
            textSize = 18f
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(v.deep)
            }
            contentDescription = "Diskusi Discord"
            setOnClickListener { openDiscord() }
        }
        dock.addView(discord)
    }

    /** Buka Discord: aplikasi resmi bila terpasang, browser bila tidak.
     *  Tidak ada token bot, tidak ada login otomatis dari aplikasi ini. */
    private fun openDiscord() {
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://discord.com/channels/@me"))
        val app = Intent(web).setPackage("com.discord")
        try {
            startActivity(app)
        } catch (e: ActivityNotFoundException) {
            try {
                startActivity(web)
            } catch (e2: ActivityNotFoundException) {
                Toast.makeText(this, "Tidak ada aplikasi Discord / browser", Toast.LENGTH_LONG).show()
            }
        }
    }

    /**
     * v0.17.2 (permintaan Seed): semua alat disatukan di satu tombol
     * Menu. Klik membuka panel berkelompok; tiap entri menjalankan
     * fungsi lama yang sama persis, hanya tempatnya pindah.
     *
     * v0.18.4 (permintaan Zeed): kelompok ditata jadi folder
     * buka-tutup — kepala folder diketuk untuk membuka/menutup
     * isinya, isi menjorok ke dalam seperti isi folder. Tidak ada
     * entri yang dibuang; 13 entri yang sama tetap satu ketukan
     * dari foldernya. Folder Pantauan terbuka duluan bila ada
     * persetujuan menunggu.
     */
    private fun showToolsMenu() {
        val dark = DashboardPrefs.effectiveDark(this)
        val v = DashboardPrefs.variant(this)
        val waiting = spaces.sumOf { ApprovalStore.readCards(this, it.slot).size }
        val root = PanelUi.container(this, dark, "Menu")
        root.addView(PanelUi.note(
            this, dark,
            "Semua alat ada di foldernya. Ketuk folder untuk membuka isinya.",
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(2) }
        })
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        lateinit var dialog: AlertDialog

        fun stateOf(id: String): String = when (id) {
            "lock" -> if (LockStore.isEnabled(this)) "Aktif" else "Mati"
            "alerts" -> if (AlertPrefs.enabled(this)) "Aktif" else "Mati"
            "auto_backup" -> if (AutoBackupStore.enabled(this) &&
                AutoBackupStore.folderUri(this) != null
            ) "Aktif" else "Mati"
            // v0.18.5: kapan terakhir dicadangkan terlihat di menu.
            "backup" -> {
                val last = AutoBackupStore.lastBackupMs(this)
                if (last <= 0L) "Belum pernah"
                else DashboardLogic.relativeLabel(last, System.currentTimeMillis())
            }
            "theme" -> DashboardPrefs.palette(this).label
            "task_panel" -> MenuLogic.taskStateLabel(waiting)
            "auto_approve" ->
                if (AutoApproveStore.state(this).masterOn) "Aktif" else "Mati"
            else -> ""
        }

        fun runEntry(id: String) {
            when (id) {
                "theme" -> showThemeDialog()
                "lock" -> showLockSettings()
                "backup" -> showBackupInfo()
                "restore" -> launchRestorePicker()
                "auto_backup" -> showAutoBackupDialog()
                "download_dir" -> showDownloadDirDialog()
                "best_quota" -> openBestQuota()
                "task_panel" -> showTaskPanel()
                // v0.18.4: dulu entri ini tidak punya aksi (kliknya
                // mati). Pengaturan auto-approve tinggal di panel
                // Tugas, jadi entri ini membukanya.
                "auto_approve" -> showTaskPanel()
                "ram" -> showRam()
                "vpn" -> showVpnDialog()
                "update" -> UpdateManager.check(this)
            }
        }

        fun rippleOn(view: View) {
            val ripple = android.util.TypedValue()
            theme.resolveAttribute(
                android.R.attr.selectableItemBackground, ripple, true,
            )
            view.foreground = ContextCompat.getDrawable(this, ripple.resourceId)
        }

        val openGroup = MenuLogic.defaultOpenGroup(waiting)
        // v0.18.5: folder akordeon — satu terbuka, buka-tutup beranimasi
        // halus (fade+geser 180ms, chevron berputar), bukan lompat seketika.
        val folderBodies = mutableListOf<LinearLayout>()
        val folderChevrons = mutableListOf<TextView>()
        val folderPainters = mutableListOf<() -> Unit>()
        var openFolderIndex = MenuLogic.folders.indexOfFirst { it.name == openGroup }
        fun setFolderOpen(index: Int, open: Boolean, animate: Boolean) {
            val body = folderBodies[index]
            if (open) {
                body.visibility = View.VISIBLE
                if (animate) {
                    body.alpha = 0f
                    body.translationY = -dp(8).toFloat()
                    body.animate().alpha(1f).translationY(0f).setDuration(180).start()
                }
            } else {
                body.visibility = View.GONE
            }
            folderChevrons[index].animate()
                .rotation(if (open) 90f else 0f).setDuration(180).start()
            folderPainters[index]()
        }
        MenuLogic.folders.forEachIndexed { folderIndex, folder ->
            val groupEntries = MenuLogic.entriesIn(folder.name)
            // Isi folder: baris entri menjorok ke dalam.
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), 0, 0, 0)
                visibility = if (folder.name == openGroup) View.VISIBLE else View.GONE
            }
            groupEntries.forEach { entry ->
                val row = PanelUi.card(this, dark)
                row.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(6) }
                row.minimumHeight = dp(54)
                row.contentDescription = entry.label + ". " + entry.description
                // Ikon entri di lingkaran lembut, sejajar semua baris.
                row.addView(TextView(this).apply {
                    text = entry.icon
                    textSize = 17f
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                        marginEnd = dp(12)
                    }
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(v.chipBg)
                        setStroke(dp(1), v.accentSoft)
                    }
                })
                val texts = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                    )
                }
                texts.addView(TextView(this).apply {
                    text = entry.label
                    textSize = 15f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(PanelUi.titleColor(this@MainActivity, dark))
                })
                texts.addView(TextView(this).apply {
                    text = entry.description
                    textSize = 12f
                    setTextColor(PanelUi.mutedColor(this@MainActivity, dark))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(2) }
                })
                row.addView(texts)
                val state = TextView(this).apply {
                    textSize = 12f
                    setTypeface(null, Typeface.BOLD)
                    setPadding(dp(10), dp(4), dp(10), dp(4))
                }
                fun paintState() {
                    val value = stateOf(entry.id)
                    state.text = value
                    state.visibility = if (value.isEmpty()) View.GONE else View.VISIBLE
                    val (bg, fg) = when {
                        entry.id == "task_panel" -> 0xFFFFF3E0.toInt() to 0xFFB26A00.toInt()
                        value == "Aktif" -> v.chipBg to v.accentText
                        else -> v.chipBg to v.muted
                    }
                    state.background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(999).toFloat()
                        setColor(bg)
                    }
                    state.setTextColor(fg)
                }
                paintState()
                row.addView(state)
                rippleOn(row)
                row.addView(TextView(this).apply {
                    text = "  ›"
                    textSize = 16f
                    setTextColor(PanelUi.mutedColor(this@MainActivity, dark))
                })
                row.setOnClickListener {
                    if (entry.id == "alerts") {
                        // Saklar: panel tetap terbuka, keterangan berubah.
                        val on = !AlertPrefs.enabled(this)
                        AlertPrefs.setEnabled(this, on)
                        paintState()
                        Toast.makeText(
                            this,
                            if (on) "Peringatan dini aktif"
                            else "Peringatan dini dimatikan",
                            Toast.LENGTH_SHORT,
                        ).show()
                        reload()
                    } else {
                        dialog.dismiss()
                        runEntry(entry.id)
                    }
                }
                body.addView(row)
            }

            // Kepala folder: ikon, nama, keterangan, jumlah isi, chevron.
            val header = PanelUi.card(this, dark)
            header.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(12); bottomMargin = dp(6) }
            header.minimumHeight = dp(56)
            header.addView(TextView(this).apply {
                text = folder.icon
                textSize = 20f
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply {
                    marginEnd = dp(12)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(v.chipBg)
                    setStroke(dp(1), v.accentSoft)
                }
            })
            val headerTexts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                )
            }
            headerTexts.addView(TextView(this).apply {
                text = folder.name
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(PanelUi.titleColor(this@MainActivity, dark))
            })
            headerTexts.addView(TextView(this).apply {
                text = folder.summary
                textSize = 12f
                setTextColor(PanelUi.mutedColor(this@MainActivity, dark))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(2) }
            })
            header.addView(headerTexts)
            header.addView(TextView(this).apply {
                text = groupEntries.size.toString()
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(9), dp(3), dp(9), dp(3))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(999).toFloat()
                    setColor(v.chipBg)
                }
                setTextColor(PanelUi.mutedColor(this@MainActivity, dark))
            })
            val chevron = TextView(this).apply {
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                setTextColor(PanelUi.mutedColor(this@MainActivity, dark))
                setPadding(dp(8), 0, 0, 0)
            }
            chevron.text = "▸"
            chevron.rotation = if (folderIndex == openFolderIndex) 90f else 0f
            fun paintFolder() {
                val open = body.visibility == View.VISIBLE
                header.contentDescription =
                    (if (open) "Tutup folder " else "Buka folder ") +
                        folder.name + ", " + groupEntries.size + " alat"
            }
            paintFolder()
            header.addView(chevron)
            rippleOn(header)
            folderBodies.add(body)
            folderChevrons.add(chevron)
            folderPainters.add { paintFolder() }
            header.setOnClickListener {
                val next = MenuAccordionLogic.nextOpenGroup(openFolderIndex, folderIndex)
                if (openFolderIndex >= 0 && openFolderIndex != next) {
                    setFolderOpen(openFolderIndex, open = false, animate = true)
                }
                openFolderIndex = next
                if (next >= 0) setFolderOpen(next, open = true, animate = true)
            }
            list.addView(header)
            list.addView(body)
        }

        val scroll = ScrollView(this).apply { addView(list) }
        root.addView(scroll)
        root.addView(PanelUi.spacer(this, 12))
        root.addView(PanelUi.primaryButton(this, "Tutup") { dialog.dismiss() })
        dialog = AlertDialog.Builder(this).setView(root).create()
        dialog.setCanceledOnTouchOutside(true)
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setWindowAnimations(R.style.MenuDialogAnimation)
    }

    /**
     * v0.18.7: pemilih tema aplikasi — 8 tema berpratinjau warna,
     * langsung berlaku dan tersimpan. Di bawahnya pilihan lama tetap
     * ada: Sesuai tema / Gelap / Terang / Gambar sendiri, memakai tema
     * yang sama (Gelap = varian gelap tema itu, Terang = variannya).
     */
    private fun showThemeDialog() {
        val dark = DashboardPrefs.effectiveDark(this)
        val currentPalette = DashboardPrefs.palette(this)
        val currentMode = DashboardPrefs.theme(this)
        val root = PanelUi.container(this, dark, "Tema aplikasi")
        root.addView(PanelUi.note(
            this, dark,
            "Ketuk tema untuk langsung memakainya. Pilihan tersimpan.",
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(2); bottomMargin = dp(10) }
        })
        lateinit var dialog: AlertDialog
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        AppPalette.entries.forEach { palette ->
            val v = palette.natural()
            val selected = palette == currentPalette
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(8) }
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR, v.bgStops,
                ).apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(if (selected) 2 else 1), if (selected) v.accent else v.accentSoft)
                }
                contentDescription = "Tema " + palette.label +
                    (if (selected) ", sedang dipakai" else "")
            }
            // Pratinjau: lingkaran gradasi utama + titik aksen.
            row.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                    marginEnd = dp(12)
                }
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR, v.primaryStops,
                ).apply {
                    shape = GradientDrawable.OVAL
                    setStroke(dp(2), v.accent)
                }
            })
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                )
            }
            texts.addView(TextView(this).apply {
                text = palette.label
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(v.text)
            })
            texts.addView(TextView(this).apply {
                text = palette.description
                textSize = 12f
                setTextColor(v.muted)
            })
            row.addView(texts)
            if (selected) {
                row.addView(TextView(this).apply {
                    text = "✓ Dipakai"
                    textSize = 12f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(v.accentText)
                    setPadding(dp(8), 0, 0, 0)
                })
            }
            row.setOnClickListener {
                DashboardPrefs.setPalette(this, palette)
                dialog.dismiss()
                applyTheme(); buildDock(); refreshFilterChips()
                Toast.makeText(
                    this, "Tema " + palette.label + " dipakai",
                    Toast.LENGTH_SHORT,
                ).show()
            }
            list.addView(row)
        }
        // v0.18.8: warnai chat mengikuti tema (bawaan mati).
        list.addView(TextView(this).apply {
            text = "Warna chat"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(PanelUi.titleColor(this@MainActivity, dark))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6); bottomMargin = dp(8) }
        })
        var chatTintOn = DashboardPrefs.chatTint(this)
        val tintRow = PanelUi.card(this, dark)
        tintRow.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(6) }
        val tintLabel = TextView(this).apply {
            textSize = 14f
            setTextColor(PanelUi.titleColor(this@MainActivity, dark))
        }
        fun paintTintLabel() {
            tintLabel.text = (if (chatTintOn) "●  " else "○  ") +
                "Warnai chat mengikuti tema" +
                if (chatTintOn) " (menyala)" else " (mati)"
            tintLabel.setTypeface(
                null, if (chatTintOn) Typeface.BOLD else Typeface.NORMAL,
            )
            tintRow.contentDescription =
                "Warnai chat mengikuti tema, " +
                    if (chatTintOn) "menyala" else "mati"
        }
        paintTintLabel()
        tintRow.addView(tintLabel)
        tintRow.setOnClickListener {
            chatTintOn = !chatTintOn
            DashboardPrefs.setChatTint(this, chatTintOn)
            // Tulis file bersama sekarang: slot/diskusi yang hidup
            // menerapkan atau mencabut lapisan saat kembali ke depan.
            applyTheme()
            paintTintLabel()
            Toast.makeText(
                this,
                if (chatTintOn) {
                    "Chat akan diwarnai mengikuti tema"
                } else {
                    "Warna chat dimatikan, tampilan asli Muse kembali"
                },
                Toast.LENGTH_SHORT,
            ).show()
        }
        list.addView(tintRow)
        list.addView(PanelUi.note(
            this, dark,
            "Lapisan warna di atas halaman Muse di slot dan ruang " +
                "diskusi Muse: hanya latar halaman dan aksen garis " +
                "kotak ketik mengikuti tema terpilih; gelembung pesan " +
                "dan teks tetap asli Muse. Ini bukan tema resmi Muse; " +
                "bila Muse mengubah tampilannya, warnanya bisa " +
                "berubah atau berhenti berlaku. Matikan untuk kembali " +
                "ke tampilan asli Muse.",
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(6) }
        })
        // v0.19.1: ukuran huruf chat (bawaan Besar).
        list.addView(TextView(this).apply {
            text = "Tampilan chat"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(PanelUi.titleColor(this@MainActivity, dark))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6); bottomMargin = dp(8) }
        })
        var chatFont = DashboardPrefs.chatFont(this)
        val fontLabels = mutableMapOf<ChatFontSize, TextView>()
        fun paintFontLabels() {
            fontLabels.forEach { (size, label) ->
                val selected = size == chatFont
                label.text = (if (selected) "●  " else "○  ") + size.label +
                    " — contoh huruf chat"
                label.setTypeface(
                    null, if (selected) Typeface.BOLD else Typeface.NORMAL,
                )
            }
        }
        ChatFontSize.entries.forEach { size ->
            val row = PanelUi.card(this, dark)
            row.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(6) }
            val label = TextView(this).apply {
                // Contoh huruf diskalakan sesuai pilihan.
                textSize = 14f * size.textZoom / 100f
                setTextColor(PanelUi.titleColor(this@MainActivity, dark))
            }
            fontLabels[size] = label
            row.addView(label)
            row.contentDescription = "Tampilan chat " + size.label
            row.setOnClickListener {
                chatFont = size
                DashboardPrefs.setChatFont(this, size)
                applyTheme()
                paintFontLabels()
                Toast.makeText(
                    this,
                    "Tampilan chat " + size.label.lowercase() +
                        " dipakai di slot dan diskusi",
                    Toast.LENGTH_SHORT,
                ).show()
            }
            list.addView(row)
        }
        paintFontLabels()
        // Pilihan lama: terang/gelap/gambar sendiri untuk tema ini.
        list.addView(TextView(this).apply {
            text = "Terang / gelap untuk tema " + currentPalette.label
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(PanelUi.titleColor(this@MainActivity, dark))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6); bottomMargin = dp(8) }
        })
        val modes = listOf(
            DashboardTheme.PINK to "Sesuai tema",
            DashboardTheme.DARK to "Gelap",
            DashboardTheme.LIGHT to "Terang",
            DashboardTheme.CUSTOM to "Gambar sendiri…",
        )
        modes.forEach { (mode, label) ->
            val selected = mode == currentMode
            val row = PanelUi.card(this, dark)
            row.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(6) }
            row.addView(TextView(this).apply {
                text = if (selected) "●  $label" else "○  $label"
                textSize = 14f
                if (selected) setTypeface(null, Typeface.BOLD)
                setTextColor(PanelUi.titleColor(this@MainActivity, dark))
            })
            row.setOnClickListener {
                dialog.dismiss()
                if (mode == DashboardTheme.CUSTOM) {
                    launchWallpaperPicker()
                } else {
                    DashboardPrefs.setTheme(this, mode)
                    applyTheme(); buildDock(); refreshFilterChips()
                }
            }
            list.addView(row)
        }
        root.addView(ScrollView(this).apply { addView(list) })
        root.addView(PanelUi.spacer(this, 10))
        root.addView(PanelUi.primaryButton(this, "Tutup") { dialog.dismiss() })
        dialog = AlertDialog.Builder(this).setView(root).create()
        dialog.setCanceledOnTouchOutside(true)
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
    }

    private fun launchWallpaperPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        try {
            startActivityForResult(intent, REQ_WALLPAPER)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Tidak ada pemilih gambar di HP ini", Toast.LENGTH_LONG).show()
        }
    }

    /**
     * Terapkan tema aplikasi + mode terang/gelap ke dashboard.
     * Kartu tetap terbaca di semua tema; wallpaper gambar sendiri
     * diberi peredup mengikuti tema terpilih.
     */
    private fun applyTheme() {
        val theme = DashboardPrefs.theme(this)
        val palette = DashboardPrefs.palette(this)
        val v = DashboardPrefs.variant(this)
        val dark = v.dark
        // Fitur 7: proses slot membaca tema dari file bersama.
        ThemeFile.write(
            this,
            AppThemeLogic.fileContent(
                theme, palette, DashboardPrefs.chatTint(this),
                DashboardPrefs.chatFont(this),
            ),
        )
        val root = findViewById<FrameLayout>(R.id.root)
        val wallpaper = findViewById<ImageView>(R.id.wallpaper)
        val scrim = findViewById<View>(R.id.wallpaper_scrim)
        val title = findViewById<TextView>(R.id.title)
        val subtitle = findViewById<TextView>(R.id.subtitle)
        val summaryCard = findViewById<LinearLayout>(R.id.summary_card)
        val summaryText = findViewById<TextView>(R.id.summary_text)
        // Ikon status/navigation bar mengikuti terang/gelap tema.
        SystemBars.paint(this, v.bgStops[0])
        wallpaper.visibility = View.GONE
        scrim.visibility = View.GONE
        when (theme) {
            DashboardTheme.CUSTOM -> {
                root.setBackgroundColor(v.bgStops[0])
                val uri = DashboardPrefs.wallpaperUri(this)
                if (uri != null) {
                    try {
                        wallpaper.setImageURI(uri)
                        // Foto diredupkan + peredup nyaris pekat ikut
                        // tema, latar tinggal bayangan lembut.
                        wallpaper.alpha = 0.4f
                        wallpaper.visibility = View.VISIBLE
                        scrim.setBackgroundColor(v.wallpaperScrim())
                        scrim.visibility = View.VISIBLE
                    } catch (e: Exception) {
                        wallpaper.visibility = View.GONE
                        scrim.visibility = View.GONE
                    }
                }
            }
            // Sesuai tema / Gelap / Terang: gradasi tema terpilih.
            // Terang dulu latar polos; kini gradasi varian terang tema
            // yang sama supaya pilihan tema tetap terlihat.
            else -> root.background = Metallic.background(v)
        }
        title.setTextColor(v.text)
        subtitle.setTextColor(v.muted)
        // Di gambar sendiri, kepala dashboard diberi lapisan lembut
        // supaya petunjuk tidak tertutup gambar latar.
        findViewById<LinearLayout>(R.id.header_block).apply {
            if (theme == DashboardTheme.CUSTOM) {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(20).toFloat()
                    setColor((v.cardStops[0] and 0x00FFFFFF) or 0xF5000000.toInt())
                    setStroke(dp(1), v.accentSoft)
                }
                setPadding(dp(16), dp(14), dp(16), dp(14))
            } else {
                background = null
                setPadding(0, 0, 0, 0)
            }
        }
        summaryText.setTextColor(v.text)
        summaryCard.background = Metallic.card(v, dp(20).toFloat())
        findViewById<TextView>(R.id.summary_title).setTextColor(v.accentText)
        findViewById<EditText>(R.id.search_box).apply {
            background = Metallic.card(v, dp(16).toFloat())
            setTextColor(v.text)
            setHintTextColor(v.muted)
        }
        adapter.variant = v
        adapter.notifyDataSetChanged()
        findViewById<Button>(R.id.btn_add_space).apply {
            background = Metallic.primaryButton(v, dp(16).toFloat())
            setTextColor(v.onPrimary)
            elevation = dp(2).toFloat()
        }
        styleButton(R.id.btn_diskusi, v)
        styleButton(R.id.btn_menu, v)
    }

    private fun styleButton(id: Int, v: ThemeVariant) {
        findViewById<Button>(id).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(v.cardStops[0])
                setStroke(dp(1), v.accentSoft)
            }
            setTextColor(v.text)
            elevation = dp(1).toFloat()
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    /** Satu pilihan bulat di baris warna/ikon dialog. */
    private fun buildOptionDot(
        bgColor: Int,
        selected: Boolean,
        label: String?,
        onClick: () -> Unit,
    ): View {
        val size = dp(32)
        val container = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginEnd = dp(6)
            }
        }
        val dot = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(size, size)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(bgColor)
                if (selected) setStroke(dp(2), 0xFF1A1A2E.toInt())
            }
        }
        container.addView(dot)
        val mark = label ?: if (selected) "✓" else null
        if (mark != null) {
            val text = TextView(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER,
                )
                this.text = mark
                setTextColor(Color.WHITE)
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
            }
            container.addView(text)
        }
        container.setOnClickListener { onClick() }
        return container
    }

    /** Gambar ulang baris warna + ikon dari state. */
    private fun refreshPickerRows(view: View, state: DialogState) {
        val colorRow = view.findViewById<LinearLayout>(R.id.color_row)
        val iconRow = view.findViewById<LinearLayout>(R.id.icon_row)
        colorRow.removeAllViews()
        SpaceStore.COLOR_CHOICES.forEach { color ->
            colorRow.addView(buildOptionDot(color, color == state.color, null) {
                state.color = color
                refreshPickerRows(view, state)
            })
        }
        iconRow.removeAllViews()
        SpaceStore.ICON_CHOICES.forEach { icon ->
            iconRow.addView(buildOptionDot(state.color, icon == state.icon, icon) {
                state.icon = icon
                state.iconPicked = true
                refreshPickerRows(view, state)
            })
        }
    }

    /** Pasang pemilih warna + ikon di dialog; ikon ikut huruf pertama nama
     *  sampai Seed memilih sendiri. */
    private fun setupPickers(view: View, nameInput: EditText, state: DialogState) {
        refreshPickerRows(view, state)
        nameInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (!state.iconPicked) {
                    state.icon = s?.firstOrNull()?.uppercaseChar()?.toString() ?: "M"
                    refreshPickerRows(view, state)
                }
            }
        })
    }

    private fun showAddDialog() {
        if (spaces.size >= SpaceStore.MAX_SPACES) {
            Toast.makeText(
                this, "Maksimal ${SpaceStore.MAX_SPACES} Space", Toast.LENGTH_SHORT
            ).show()
            return
        }
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_space, null)
        val nameInput = view.findViewById<EditText>(R.id.input_name)
        val urlInput = view.findViewById<EditText>(R.id.input_url)
        val labelInput = view.findViewById<EditText>(R.id.input_label)
        val nextSlot = SpaceStore.firstFreeSlot(spaces)
        nameInput.setText("Space $nextSlot")
        urlInput.setText(SpaceStore.DEFAULT_HOME_URL)
        val state = DialogState(SpaceStore.SLOT_COLORS[nextSlot - 1], "S")
        setupPickers(view, nameInput, state)
        AlertDialog.Builder(this)
            .setTitle("Space baru")
            .setView(view)
            .setPositiveButton("Buat") { _, _ ->
                val created = SpaceStore.create(
                    this, nameInput.text.toString(), urlInput.text.toString(),
                    state.color, state.icon, labelInput.text.toString(),
                )
                if (created == null) {
                    Toast.makeText(
                        this, "Gagal membuat Space (maksimal ${SpaceStore.MAX_SPACES})",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    reload()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showSpaceMenu(space: Space) {
        val proxy = ProxyStore.load(this, space.slot)
        val proxyLabel = if (proxy == null) {
            "Proxy slot ini: tidak ada"
        } else {
            "Proxy slot ini: ${ProxyLogic.masked(proxy)}"
        }
        AlertDialog.Builder(this)
            .setTitle(space.name)
            .setItems(
                arrayOf(
                    "Buka",
                    "Ganti nama / label / URL",
                    proxyLabel,
                    "Avatar gambar…",
                    "Warna ikon…",
                    "Riwayat kuota",
                    "Buat ikon di layar utama",
                    "Pindah ke atas",
                    "Pindah ke bawah",
                    "Reset data login",
                    "Hapus",
                ),
            ) { _, which ->
                when (which) {
                    0 -> openSpace(space)
                    1 -> showEditDialog(space)
                    2 -> showProxyDialog(space)
                    3 -> launchAvatarPicker(space)
                    4 -> showIconColorDialog(space)
                    5 -> showQuotaHistoryDialog(space)
                    6 -> {
                        val ok = Shortcuts.requestPinned(this, space)
                        Toast.makeText(
                            this,
                            if (ok) "Ikuti petunjuk di layar untuk menaruh ikon ${space.name}"
                            else "Launcher HP ini tidak mendukung ikon pintas",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                    7 -> moveSpace(space, -1)
                    8 -> moveSpace(space, 1)
                    9 -> showResetConfirm(space)
                    10 -> showDeleteConfirm(space)
                }
            }
            .show()
    }

    // ================= v0.15: cari, urutan, proxy, avatar, folder unduhan =================

    private fun setupSearch(recycler: RecyclerView) {
        val box = findViewById<EditText>(R.id.search_box)
        box.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                searchQuery = s?.toString().orEmpty()
                adapter.update(filteredSpaces())
            }
        })
    }

    /** Geser urutan pakai pegangan ≡ di kartu (hanya saat tidak mencari). */
    private fun setupDragReorder(recycler: RecyclerView) {
        val helper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0,
        ) {
            // v0.16.9: bawaan SimpleCallback memulai drag saat tahan
            // lama di mana pun pada kartu — itu merebut gestur dari
            // menu tahan-lama, makanya menu kadang tidak muncul.
            // Drag hanya lewat pegangan ≡ (startDrag manual).
            override fun isLongPressDragEnabled(): Boolean = false

            override fun onMove(
                rv: RecyclerView,
                vh: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder,
            ): Boolean {
                if (searchQuery.isNotBlank() || loginFilter != LoginFilter.ALL ||
                    sortMode != SortMode.MANUAL
                ) return false
                val from = vh.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                if (from < 0 || to < 0) return false
                spaces = Reorder.move(spaces, from, to).toMutableList()
                adapter.moveItem(from, to, filteredSpaces())
                return true
            }

            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {}

            override fun clearView(rv: RecyclerView, vh: RecyclerView.ViewHolder) {
                super.clearView(rv, vh)
                SpaceStore.saveOrder(this@MainActivity, spaces)
                buildDock()
                Shortcuts.refresh(this@MainActivity)
            }
        })
        helper.attachToRecyclerView(recycler)
        adapter.onDragStart = { holder -> helper.startDrag(holder) }
    }

    private fun moveSpace(space: Space, delta: Int) {
        val idx = spaces.indexOfFirst { it.id == space.id }
        if (idx < 0) return
        val target = idx + delta
        if (target !in spaces.indices) {
            Toast.makeText(this, "Sudah di ujung", Toast.LENGTH_SHORT).show()
            return
        }
        spaces = Reorder.move(spaces, idx, target).toMutableList()
        SpaceStore.saveOrder(this, spaces)
        reload()
    }

    /**
     * Dialog proxy v0.19.6: empat kolom terpisah — host, username,
     * port, password — bukan satu kolom alamat gabungan. Format
     * gabungan lama gampang salah parse (host:port:user:pass dari
     * penyedia) sehingga login proxy tidak tersimpan dan proxy
     * berlogin menolak. Jenis proxy (HTTP/HTTPS/SOCKS) tetap ada
     * sebagai pilihan supaya proxy SOCKS lama tidak berubah jenis.
     * Data lama dipecah ke kolomnya; password lama tidak ditampilkan
     * (kolom kosong + username sama = password lama tetap dipakai).
     * Semua kolom dikosongkan = proxy dimatikan.
     */
    /** v0.19.10: salin teks diagnosis/hasil tes satu ketuk. */
    private fun copyToClipboard(label: String, text: String) {
        try {
            val clipboard = getSystemService(
                android.content.Context.CLIPBOARD_SERVICE,
            ) as android.content.ClipboardManager
            clipboard.setPrimaryClip(
                android.content.ClipData.newPlainText(label, text),
            )
            Toast.makeText(
                this,
                "Tersalin — tempel kirim ke Bujel",
                Toast.LENGTH_LONG,
            ).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal menyalin", Toast.LENGTH_LONG).show()
        }
    }

    private fun showProxyDialog(space: Space) {
        val current = ProxyStore.load(this, space.slot)
        val schemes = listOf("http", "https", "socks5", "socks4")
        val schemeLabels = listOf("HTTP", "HTTPS", "SOCKS5", "SOCKS4")
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(8))
        }
        fun label(text: String) = TextView(this).apply {
            this.text = text
            textSize = 13f
            setPadding(0, dp(10), 0, dp(2))
        }
        fun field(hint: String, type: Int, value: String) = EditText(this).apply {
            this.hint = hint
            inputType = type
            isSingleLine = true
            if (value.isNotEmpty()) setText(value)
        }
        val info = TextView(this).apply {
            // v0.19.7: status password dikatakan jujur — dulu kolom
            // kosong membingungkan (tersimpan atau memang belum ada).
            val passwordStatus = when {
                current == null || current.username.isNullOrEmpty() ->
                    "Belum ada login proxy tersimpan."
                current.password.isNullOrEmpty() ->
                    "Username tersimpan tapi password BELUM tersimpan — " +
                        "isi kolom password dulu."
                else ->
                    "Password tersimpan dan terisi di kolom bawah " +
                        "(titik-titik); tombol Lihat untuk mengeceknya."
            }
            text = "Proxy hanya untuk slot ${space.name}. " +
                "Kosongkan semua kolom untuk tanpa proxy.\n" +
                passwordStatus
            textSize = 13f
        }
        val schemeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                schemeLabels,
            )
            val currentScheme = when (current?.scheme) {
                "socks" -> "socks5"
                else -> current?.scheme
            }
            setSelection(schemes.indexOf(currentScheme).coerceAtLeast(0))
        }
        val hostInput = field(
            "mis. proxy.contoh.id",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
            current?.host.orEmpty(),
        )
        val usernameInput = field(
            "kosongkan bila proxy tanpa login",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            current?.username.orEmpty(),
        )
        val portInput = field(
            "mis. 8080",
            InputType.TYPE_CLASS_NUMBER,
            current?.port?.toString().orEmpty(),
        )
        // v0.19.8 perintah Zeed: password tidak dienkripsi,
        // ditampilkan terisi titik-titik supaya terlihat
        // tersimpan dan bisa dicek dengan tombol Lihat.
        val passwordInput = field(
            "password proxy",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            current?.password.orEmpty(),
        )
        var deletePassword = false
        val passwordRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(
                passwordInput,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            addView(Button(this@MainActivity).apply {
                text = "Lihat"
                setOnClickListener {
                    val showing = passwordInput.inputType ==
                        (InputType.TYPE_CLASS_TEXT or
                            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                    passwordInput.inputType = if (showing) {
                        InputType.TYPE_CLASS_TEXT or
                            InputType.TYPE_TEXT_VARIATION_PASSWORD
                    } else {
                        InputType.TYPE_CLASS_TEXT or
                            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    }
                    text = if (showing) "Lihat" else "Sembunyi"
                    passwordInput.setSelection(passwordInput.text.length)
                }
            })
        }
        val deletePasswordButton = Button(this).apply {
            text = "Hapus password"
            visibility = if (current?.password.isNullOrEmpty()) {
                android.view.View.GONE
            } else {
                android.view.View.VISIBLE
            }
            setOnClickListener {
                // Uji Rin ke-4: hapus hanya lewat aksi eksplisit ini.
                deletePassword = true
                passwordInput.setText("")
                visibility = android.view.View.GONE
                info.text = "Password akan dihapus saat Simpan ditekan. " +
                    "Batal untuk membatalkan."
            }
        }
        val status = TextView(this).apply {
            textSize = 13f
            setPadding(0, dp(10), 0, 0)
            // v0.19.10: hasil tes rantai bisa dipilih/disalin.
            setTextIsSelectable(true)
        }
        // v0.19.10: salin satu ketuk — hasil tes rantai terakhir
        // dan diagnosis slot terakhir (ditulis proses slot saat
        // layar error), supaya Zeed bisa mengirim buktinya ke
        // Bujel tanpa tangkapan layar panjang.
        var lastTestMessage: String? = null
        val copyTestButton = Button(this).apply {
            text = "Salin hasil tes"
            visibility = android.view.View.GONE
            setOnClickListener {
                lastTestMessage?.let { copyToClipboard("hasil tes proxy", it) }
            }
        }
        val lastDiag = ProxyDiagStore.read(this, space.slot)
        val copyDiagButton = Button(this).apply {
            text = "Salin diagnosis slot terakhir"
            visibility = if (lastDiag == null) {
                android.view.View.GONE
            } else {
                android.view.View.VISIBLE
            }
            setOnClickListener {
                lastDiag?.let { copyToClipboard("diagnosis proxy", it) }
            }
        }
        container.addView(info)
        container.addView(label("Jenis proxy"))
        container.addView(schemeSpinner)
        container.addView(label("Host"))
        container.addView(hostInput)
        container.addView(label("Username"))
        container.addView(usernameInput)
        container.addView(label("Port"))
        container.addView(portInput)
        container.addView(label("Password"))
        container.addView(passwordRow)
        container.addView(deletePasswordButton)
        container.addView(status)
        container.addView(copyTestButton)
        container.addView(copyDiagButton)
        fun readFields(): ProxyFieldResult = ProxyLogic.fromFields(
            scheme = schemes[schemeSpinner.selectedItemPosition],
            host = hostInput.text.toString(),
            username = usernameInput.text.toString(),
            portText = portInput.text.toString(),
            password = passwordInput.text.toString(),
            current = current,
            deletePassword = deletePassword,
        )
        val dialog = AlertDialog.Builder(this)
            .setTitle("Proxy ${space.name}")
            .setView(ScrollView(this).apply { addView(container) })
            .setPositiveButton("Simpan", null)
            .setNeutralButton("Tes proxy", null)
            .setNegativeButton("Batal", null)
            .create()
        dialog.show()
        // Simpan divalidasi dulu; isian salah = dialog tetap terbuka
        // dengan pesan jelas, bukan tertutup diam-diam.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val result = readFields()
            if (result.error != null) {
                status.text = result.error
                return@setOnClickListener
            }
            val parsed = result.conf
            if (parsed == current) {
                Toast.makeText(this, "Proxy tidak berubah", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                return@setOnClickListener
            }
            ProxyStore.save(this, space.slot, parsed)
            Toast.makeText(
                this,
                if (parsed == null) {
                    "Proxy ${space.name} dimatikan"
                } else {
                    "Proxy disimpan. Tutup lalu buka lagi ${space.name} supaya berlaku."
                },
                Toast.LENGTH_LONG,
            ).show()
            reload()
            dialog.dismiss()
        }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            val result = readFields()
            val parsed = result.conf
            when {
                result.error != null -> status.text = result.error
                parsed == null ->
                    status.text = "Isi host dan port dulu untuk mengetes proxy."
                else -> {
                    status.text = "Mengetes proxy…"
                    Thread {
                        val testResult = ProxyTester.test(parsed)
                        runOnUiThread {
                            status.text = testResult.message
                            lastTestMessage = testResult.message
                            copyTestButton.visibility =
                                android.view.View.VISIBLE
                        }
                    }.start()
                }
            }
        }
    }

    private fun launchAvatarPicker(space: Space) {
        pendingAvatarSpace = space
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivityForResult(intent, REQ_AVATAR)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Tidak ada pemilih gambar di HP ini", Toast.LENGTH_LONG).show()
        }
    }

    private fun applyAvatar(uri: Uri) {
        val space = pendingAvatarSpace ?: return
        pendingAvatarSpace = null
        val fileName = AvatarStore.saveFromUri(this, space.id, uri)
        if (fileName == null) {
            Toast.makeText(this, "Gambar tidak bisa dibaca", Toast.LENGTH_LONG).show()
            return
        }
        SpaceStore.update(this, space.copy(avatarFile = fileName))
        Toast.makeText(this, "Avatar ${space.name} diganti", Toast.LENGTH_SHORT).show()
        reload()
    }

    private fun showDownloadDirDialog() {
        val current = DownloadDirFile.read(this)
        AlertDialog.Builder(this)
            .setTitle("Folder unduhan")
            .setMessage(
                if (current == null) {
                    "Sekarang: gambar masuk galeri (Pictures/MuseMulti), video masuk " +
                        "Movies/MuseMulti, file lain Download/MuseMulti.\n\n" +
                        "Kamu juga bisa memilih satu folder sendiri untuk semua unduhan."
                } else {
                    "Sekarang semua unduhan masuk folder pilihanmu sendiri.\n\n" +
                        "Kamu bisa ganti folder, atau kembali ke aturan galeri/video/Download."
                },
            )
            .setPositiveButton("Pilih folder") { _, _ -> launchDownloadDirPicker() }
            .setNeutralButton("Pakai galeri bawaan") { _, _ ->
                DownloadDirFile.write(this, null)
                Toast.makeText(this, "Unduhan kembali ke galeri/video/Download", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun launchDownloadDirPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
            )
        }
        try {
            startActivityForResult(intent, REQ_DOWNLOAD_DIR)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Tidak ada pemilih folder di HP ini", Toast.LENGTH_LONG).show()
        }
    }

    private fun applyDownloadDir(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (e: Exception) { /* izin sementara tetap bisa dipakai sesi ini */ }
        DownloadDirFile.write(this, uri)
        Toast.makeText(this, "Folder unduhan diganti", Toast.LENGTH_SHORT).show()
    }

    /** Reset data login satu Space (Fase 3): hapus cookie/sesi Space itu
     *  saja — konfirmasi dulu, Space lain tidak terganggu. */
    private fun showResetConfirm(space: Space) {
        AlertDialog.Builder(this)
            .setTitle("Reset data login ${space.name}?")
            .setMessage("Cookie dan sesi login Space ini dihapus — kamu harus login lagi saat membukanya. Space lain tidak terganggu.")
            .setPositiveButton("Reset") { _, _ ->
                SpaceStore.resetData(this, space)
                Toast.makeText(this, "Data login ${space.name} direset", Toast.LENGTH_SHORT).show()
                reload()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showEditDialog(space: Space) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_space, null)
        val nameInput = view.findViewById<EditText>(R.id.input_name)
        val urlInput = view.findViewById<EditText>(R.id.input_url)
        val labelInput = view.findViewById<EditText>(R.id.input_label)
        nameInput.setText(space.name)
        urlInput.setText(space.homeUrl)
        labelInput.setText(space.label)
        val state = DialogState(space.color, space.icon, iconPicked = true)
        setupPickers(view, nameInput, state)
        AlertDialog.Builder(this)
            .setTitle("Ubah Space")
            .setView(view)
            .setPositiveButton("Simpan") { _, _ ->
                val updated = space.copy(
                    name = nameInput.text.toString().trim().ifEmpty { space.name },
                    homeUrl = SpaceStore.normalizeUrl(urlInput.text.toString()),
                    color = state.color,
                    icon = state.icon,
                    label = labelInput.text.toString().trim(),
                )
                SpaceStore.update(this, updated)
                reload()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showDeleteConfirm(space: Space) {
        AlertDialog.Builder(this)
            .setTitle("Hapus ${space.name}?")
            .setMessage("Login di Space ini ikut terhapus. Space lain tidak terganggu.")
            .setPositiveButton("Hapus") { _, _ ->
                SpaceStore.delete(this, space)
                Toast.makeText(this, "${space.name} dihapus", Toast.LENGTH_SHORT).show()
                reload()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // ================= Backup + restore metadata Space (v2) =================
    //
    // Backup HANYA berisi nama, URL home, warna, dan ikon tiap Space —
    // TIDAK berisi cookie, password, atau sesi login. Restore hanya
    // mengganti daftar Space; folder data WebView dan kunci PIN tidak
    // disentuh (lihat SpaceBackup.kt).

    /** Penjelasan isi file dulu — supaya Seed tahu isi cadangannya. */
    private var backupIncludeProxy: Boolean = false
    /** v0.18.5: kata sandi cadangan terenkripsi (null = polos). Hanya di
     *  memori selama memilih lokasi simpan, tidak pernah disimpan. */
    private var backupPassword: CharArray? = null

    private fun showBackupInfo() {
        if (spaces.isEmpty()) {
            Toast.makeText(this, "Belum ada Space untuk dibackup", Toast.LENGTH_SHORT).show()
            return
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(8))
        }
        container.addView(TextView(this).apply {
            text = "File backup berisi nama, label, urutan, alamat web, warna, dan ikon " +
                "tiap Space — TIDAK berisi cookie, password akun, atau sesi login.\n\n" +
                "Setelah restore di HP lain, Space harus login lagi."
            textSize = 14f
        })
        val proxyCheck = CheckBox(this).apply {
            text = "Sertakan proxy slot (file jadi berisi sandi proxy — jaga seperti rahasia)"
            isChecked = false
        }
        val encryptCheck = CheckBox(this).apply {
            text = "Kunci file dengan kata sandi (terenkripsi)"
            isChecked = false
        }
        val passwordInput = EditText(this).apply {
            hint = "Kata sandi cadangan (minimal 8 karakter)"
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_PASSWORD
            visibility = View.GONE
        }
        val passwordConfirm = EditText(this).apply {
            hint = "Ulangi kata sandi"
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_PASSWORD
            visibility = View.GONE
        }
        encryptCheck.setOnCheckedChangeListener { _, on ->
            passwordInput.visibility = if (on) View.VISIBLE else View.GONE
            passwordConfirm.visibility = if (on) View.VISIBLE else View.GONE
        }
        // Proxy = satu-satunya isi rahasia: mencentangnya menyalakan
        // enkripsi otomatis (Seed tetap bisa mematikannya sendiri).
        proxyCheck.setOnCheckedChangeListener { _, on ->
            if (on) encryptCheck.isChecked = true
        }
        container.addView(proxyCheck)
        container.addView(encryptCheck)
        container.addView(passwordInput)
        container.addView(passwordConfirm)
        container.addView(TextView(this).apply {
            text = "Kata sandi lupa = file tidak bisa dipulihkan, tidak ada jalan pintas."
            textSize = 12f
        })
        val dialog = AlertDialog.Builder(this)
            .setTitle("Backup Space")
            .setView(ScrollView(this).apply { addView(container) })
            .setPositiveButton("Pilih lokasi simpan", null)
            .setNegativeButton("Batal", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (encryptCheck.isChecked) {
                    val pw = passwordInput.text.toString()
                    when {
                        pw.length < 8 -> Toast.makeText(
                            this, "Kata sandi minimal 8 karakter",
                            Toast.LENGTH_LONG,
                        ).show()
                        pw != passwordConfirm.text.toString() -> Toast.makeText(
                            this, "Kata sandi ulangan tidak sama",
                            Toast.LENGTH_LONG,
                        ).show()
                        else -> {
                            backupIncludeProxy = proxyCheck.isChecked
                            backupPassword = pw.toCharArray()
                            dialog.dismiss()
                            launchBackupCreator()
                        }
                    }
                } else {
                    backupIncludeProxy = proxyCheck.isChecked
                    backupPassword = null
                    dialog.dismiss()
                    launchBackupCreator()
                }
            }
        }
        dialog.show()
    }

    private fun launchBackupCreator() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, SpaceBackup.DEFAULT_FILE_NAME)
        }
        try {
            startActivityForResult(intent, REQ_CREATE_BACKUP)
        } catch (e: ActivityNotFoundException) {
            backupPassword?.fill('\u0000')
            backupPassword = null
            Toast.makeText(this, "Tidak ada pemilih file di HP ini", Toast.LENGTH_LONG).show()
        }
    }

    private fun writeBackupFile(uri: Uri) {
        val password = backupPassword
        backupPassword = null
        // Enkripsi (PBKDF2 600 ribu putaran) di thread latar, bukan UI.
        Thread {
            try {
                val json = SpaceBackup.buildJson(
                    this, includeProxy = backupIncludeProxy,
                ).toString(2)
                val text = if (password != null) {
                    SpaceBackup.buildEncryptedJson(json, password)
                } else {
                    json
                }
                val written = contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    out.write(text.toByteArray(Charsets.UTF_8))
                    true
                } ?: false
                runOnUiThread {
                    if (written) {
                        AutoBackupStore.setLastBackupMs(
                            this, System.currentTimeMillis(),
                        )
                        Toast.makeText(
                            this,
                            "Backup tersimpan (${spaces.size} Space)" +
                                if (password != null) " — terenkripsi kata sandi" else "",
                            Toast.LENGTH_LONG,
                        ).show()
                    } else {
                        Toast.makeText(
                            this, "Gagal menulis file backup", Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this, "Gagal menyimpan backup: ${e.message}",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            } finally {
                password?.fill('\u0000')
            }
        }.start()
    }

    private fun launchRestorePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
        }
        try {
            startActivityForResult(intent, REQ_OPEN_BACKUP)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Tidak ada pemilih file di HP ini", Toast.LENGTH_LONG).show()
        }
    }

    private fun readBackupFile(uri: Uri) {
        // Batas ukuran: file cadangan sah itu kecil; file raksasa ditolak
        // sebelum dibaca seluruhnya ke memori.
        val bytes = try {
            contentResolver.openInputStream(uri)?.use { input ->
                val buf = ByteArray(2 * 1024 * 1024 + 1)
                var total = 0
                while (true) {
                    val n = input.read(buf, total, buf.size - total)
                    if (n < 0) break
                    total += n
                    if (total >= buf.size) break
                }
                if (total >= buf.size) null else buf.copyOf(total)
            }
        } catch (e: Exception) {
            null
        }
        if (bytes == null) {
            Toast.makeText(
                this, "File tidak bisa dibaca atau terlalu besar untuk cadangan",
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        handleBackupText(bytes.toString(Charsets.UTF_8))
    }

    /** Jalur bersama pulihkan: file polos lama maupun terenkripsi v3. */
    private fun handleBackupText(text: String) {
        if (SpaceBackup.isEncrypted(text)) {
            showBackupPasswordDialog(text)
            return
        }
        parseAndConfirmRestore(text)
    }

    private fun showBackupPasswordDialog(encryptedText: String) {
        val input = EditText(this).apply {
            hint = "Kata sandi cadangan"
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(8))
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle("Cadangan terenkripsi")
            .setMessage("File ini dikunci kata sandi. Masukkan kata sandinya untuk memulihkan.")
            .setView(container)
            .setPositiveButton("Buka") { _, _ ->
                val password = input.text.toString().toCharArray()
                Thread {
                    try {
                        val plain = SpaceBackup.decryptToJsonText(
                            encryptedText, password,
                        )
                        runOnUiThread { parseAndConfirmRestore(plain) }
                    } catch (e: SpaceBackup.BackupException) {
                        runOnUiThread {
                            Toast.makeText(
                                this, e.message ?: "Kata sandi salah",
                                Toast.LENGTH_LONG,
                            ).show()
                            // Salah kata sandi: coba lagi tanpa pilih file ulang.
                            showBackupPasswordDialog(encryptedText)
                        }
                    } finally {
                        password.fill('\u0000')
                    }
                }.start()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun parseAndConfirmRestore(text: String) {
        val restored: List<Space>
        try {
            restored = SpaceBackup.parse(text)
        } catch (e: SpaceBackup.BackupException) {
            AlertDialog.Builder(this)
                .setTitle("File backup tidak valid")
                .setMessage(e.message ?: "File tidak bisa dipulihkan.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        if (restored.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("File backup kosong")
                .setMessage(
                    "File ini tidak berisi Space, jadi tidak ada yang " +
                        "dipulihkan. Daftar Space sekarang tidak diubah.",
                )
                .setPositiveButton("OK", null)
                .show()
            return
        }
        showRestoreConfirm(restored)
    }

    /** Ringkasan dulu + konfirmasi — baru ganti daftar Space. */
    private fun showRestoreConfirm(restored: List<Space>) {
        AlertDialog.Builder(this)
            .setTitle("Pulihkan ${restored.size} Space?")
            .setMessage(
                "Daftar Space sekarang akan diganti dengan:\n\n" +
                    "${SpaceBackup.summary(restored)}\n\n" +
                    "Sesi login TIDAK ikut dibackup — Space yang slotnya baru harus login lagi.\n\n" +
                    "Catatan: Space yang slotnya sama dengan Space yang sekarang tetap login " +
                    "seperti sekarang (sesi tersimpan per slot). Kalau backup ini dari akun " +
                    "yang berbeda, pakai \"Reset data login\" setelah restore.\n\n" +
                    "Keadaan sekarang disimpan dulu sebagai jaring pengaman " +
                    "sebelum diganti.",
            )
            .setPositiveButton("Pulihkan") { _, _ ->
                // Jaring pengaman: keadaan sekarang sebelum diganti.
                try {
                    java.io.File(filesDir, "before-restore.json").writeText(
                        // Jaring pengaman tanpa sandi proxy: file ini polos di
                        // penyimpanan aplikasi, jangan simpan rahasia di sana.
                        SpaceBackup.buildJson(this, includeProxy = false).toString(2),
                    )
                } catch (e: Exception) { /* jaring gagal tidak membatalkan restore */ }
                SpaceStore.save(this, restored)
                // Proxy dari file diterapkan; proxy slot yang tidak ada
                // di file dibersihkan supaya tidak menempel ke Space baru.
                val restoredSlots = restored.map { it.slot }.toSet()
                for (slot in 1..SpaceStore.MAX_SPACES) {
                    val proxy = SpaceBackup.lastParsedProxies[slot]
                    if (proxy != null) ProxyStore.save(this, slot, proxy)
                    else if (slot in restoredSlots) ProxyStore.clear(this, slot)
                }
                reload()
                Toast.makeText(
                    this,
                    "${restored.size} Space dipulihkan — login lagi di tiap Space yang baru",
                    Toast.LENGTH_LONG,
                ).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    /**
     * v0.18.5 pengingat cadangan: muncul di dashboard (setelah gerbang
     * kunci) bila cadangan sudah lama/tidak pernah, sesuai
     * BackupReminderLogic. "Nanti" menunda 7 hari.
     */
    private var backupReminderShown = false

    private fun maybeRemindBackup() {
        if (backupReminderShown) return
        if (LockStore.needsLock(this)) return
        val now = System.currentTimeMillis()
        val should = BackupReminderLogic.shouldRemind(
            lastBackupMs = AutoBackupStore.lastBackupMs(this),
            firstSeenMs = AutoBackupStore.firstSeenMs(this),
            autoEnabled = AutoBackupStore.enabled(this) &&
                AutoBackupStore.folderUri(this) != null,
            snoozeUntilMs = AutoBackupStore.reminderSnoozeUntilMs(this),
            nowMs = now,
            spaceCount = spaces.size,
        )
        if (!should) return
        backupReminderShown = true
        val last = AutoBackupStore.lastBackupMs(this)
        val message = if (last <= 0L) {
            "Space-mu belum pernah dicadangkan. Kalau HP hilang atau " +
                "aplikasi terhapus, daftar Space dan labelnya ikut hilang " +
                "(login tetap harus ulang di HP baru)."
        } else {
            "Cadangan terakhir ${DashboardLogic.relativeLabel(last, now)}. " +
                "Cadangan baru menjaga daftar Space tetap mutakhir."
        }
        AlertDialog.Builder(this)
            .setTitle("Cadangkan Space?")
            .setMessage(message)
            .setPositiveButton("Backup sekarang") { _, _ -> showBackupInfo() }
            .setNeutralButton("Backup otomatis") { _, _ -> showAutoBackupDialog() }
            .setNegativeButton("Nanti 7 hari") { _, _ ->
                AutoBackupStore.setReminderSnoozeUntilMs(
                    this, now + 7 * 24 * 60 * 60_000L,
                )
            }
            .show()
    }

    /** v0.18.5: pulihkan cadangan otomatis terakhir, satu ketuk dari
     *  dialog backup otomatis (konfirmasi ringkasan tetap tampil). */
    private fun restoreLatestAutoBackup() {
        val tree = AutoBackupStore.folderUri(this)
        if (tree == null) {
            Toast.makeText(
                this, "Folder backup otomatis belum dipilih", Toast.LENGTH_LONG,
            ).show()
            return
        }
        Thread {
            val text = try {
                val treeDocId = android.provider.DocumentsContract
                    .getTreeDocumentId(tree)
                val childrenUri = android.provider.DocumentsContract
                    .buildChildDocumentsUriUsingTree(tree, treeDocId)
                var bestName: String? = null
                var bestId: String? = null
                contentResolver.query(
                    childrenUri,
                    arrayOf(
                        android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    ),
                    null, null, null,
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val id = cursor.getString(0) ?: continue
                        val display = cursor.getString(1) ?: continue
                        if (display.startsWith(AutoBackupLogic.FILE_PREFIX) &&
                            display.endsWith(".json") &&
                            (bestName == null || display > bestName!!)
                        ) {
                            bestName = display
                            bestId = id
                        }
                    }
                }
                val id = bestId
                if (id == null) {
                    null
                } else {
                    val docUri = android.provider.DocumentsContract
                        .buildDocumentUriUsingTree(tree, id)
                    contentResolver.openInputStream(docUri)?.use { input ->
                        // Batas sama dengan pulihkan manual: cadangan sah
                        // kecil, file raksasa ditolak sebelum memenuhi memori.
                        val buf = ByteArray(2 * 1024 * 1024 + 1)
                        var total = 0
                        while (total < buf.size) {
                            val n = input.read(buf, total, buf.size - total)
                            if (n < 0) break
                            total += n
                        }
                        if (total >= buf.size) null
                        else String(buf, 0, total, Charsets.UTF_8)
                    }
                }
            } catch (e: Exception) {
                null
            }
            runOnUiThread {
                if (text == null) {
                    Toast.makeText(
                        this,
                        "Cadangan otomatis tidak ditemukan di folder itu",
                        Toast.LENGTH_LONG,
                    ).show()
                } else {
                    handleBackupText(text)
                }
            }
        }.start()
    }

    // ================= Kunci aplikasi (v2: PIN / biometrik) =================

    /** Menu pengaturan kunci. Kalau kunci belum pernah diatur, kunci dalam
     *  keadaan NONAKTIF — Seed mengaktifkan sendiri dari sini. */
    private fun showLockSettings() {
        if (LockStore.isLockedOut(this)) {
            Toast.makeText(
                this,
                "Terlalu banyak PIN salah. Coba lagi dalam ${LockStore.lockoutRemainingSec(this)} detik.",
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        if (!LockStore.isEnabled(this)) {
            AlertDialog.Builder(this)
                .setTitle("Kunci aplikasi")
                .setMessage(
                    "Begitu aktif, aplikasi meminta PIN (atau sidik jari/wajah) " +
                        "setiap kali dibuka setelah tidak dipakai 3 menit.\n\n" +
                        "Kalau lupa PIN, satu-satunya cara masuk lagi adalah hapus " +
                        "data aplikasi — semua login Space ikut hilang.",
                )
                .setPositiveButton("Aktifkan") { _, _ -> showCreatePinDialog(firstTime = true) }
                .setNegativeButton("Batal", null)
                .show()
            return
        }
        val bioLabel = if (LockStore.isBiometricEnabled(this)) {
            "Sidik jari/wajah: Aktif"
        } else {
            "Sidik jari/wajah: Nonaktif"
        }
        AlertDialog.Builder(this)
            .setTitle("Kunci aplikasi: Aktif")
            .setItems(arrayOf("Ganti PIN", bioLabel, "Matikan kunci")) { _, which ->
                when (which) {
                    0 -> showVerifyPinDialog { showCreatePinDialog(firstTime = false) }
                    1 -> showVerifyPinDialog { toggleBiometric() }
                    2 -> showVerifyPinDialog { showDisableConfirm() }
                }
            }
            .show()
    }

    /** Minta PIN lama dulu sebelum ganti PIN / ubah biometrik / matikan kunci. */
    private fun showVerifyPinDialog(onOk: () -> Unit) {
        if (LockStore.isLockedOut(this)) {
            Toast.makeText(
                this,
                "Terlalu banyak PIN salah. Coba lagi dalam ${LockStore.lockoutRemainingSec(this)} detik.",
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(LockStore.MAX_PIN_LEN))
            hint = "PIN lama (4-6 digit)"
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(8))
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle("Masukkan PIN lama")
            .setView(container)
            .setPositiveButton("Periksa") { _, _ ->
                val pin = input.text.toString()
                if (LockStore.verifyPin(this, pin)) {
                    onOk()
                } else {
                    if (LockStore.isLockedOut(this)) {
                        Toast.makeText(
                            this,
                            "Terlalu banyak PIN salah. Coba lagi dalam ${LockStore.lockoutRemainingSec(this)} detik.",
                            Toast.LENGTH_LONG,
                        ).show()
                    } else {
                        Toast.makeText(this, "PIN salah", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    /** Buat PIN pertama (aktifkan kunci) atau ganti PIN lama. PIN disimpan
     *  sebagai hash, bukan angka aslinya. */
    private fun showCreatePinDialog(firstTime: Boolean) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(8))
        }
        val pin1 = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(LockStore.MAX_PIN_LEN))
            hint = "PIN baru (4-6 digit)"
        }
        val pin2 = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(LockStore.MAX_PIN_LEN))
            hint = "Ulangi PIN baru"
        }
        container.addView(pin1)
        container.addView(pin2)
        var bioCheck: CheckBox? = null
        if (LockActivity.isBiometricAvailable(this)) {
            bioCheck = CheckBox(this).apply {
                text = "Aktifkan sidik jari/wajah juga"
                isChecked = !firstTime && LockStore.isBiometricEnabled(this@MainActivity)
            }
            container.addView(bioCheck)
        }
        AlertDialog.Builder(this)
            .setTitle(if (firstTime) "Buat PIN" else "Ganti PIN")
            .setView(container)
            .setPositiveButton("Simpan") { _, _ ->
                val p1 = pin1.text.toString()
                val p2 = pin2.text.toString()
                when {
                    p1.length < LockStore.MIN_PIN_LEN || p1.length > LockStore.MAX_PIN_LEN ->
                        Toast.makeText(this, "PIN harus 4-6 digit angka", Toast.LENGTH_SHORT).show()
                    !p1.all { it.isDigit() } ->
                        Toast.makeText(this, "PIN hanya boleh angka", Toast.LENGTH_SHORT).show()
                    p1 != p2 ->
                        Toast.makeText(this, "PIN tidak sama, ulangi", Toast.LENGTH_SHORT).show()
                    else -> {
                        if (firstTime) {
                            LockStore.enable(this, p1, bioCheck?.isChecked == true)
                            Toast.makeText(this, "Kunci aplikasi aktif", Toast.LENGTH_SHORT).show()
                        } else {
                            LockStore.setPin(this, p1)
                            bioCheck?.let { LockStore.setBiometricEnabled(this, it.isChecked) }
                            Toast.makeText(this, "PIN diganti", Toast.LENGTH_SHORT).show()
                        }
                        reload()
                    }
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun toggleBiometric() {
        if (LockStore.isBiometricEnabled(this)) {
            LockStore.setBiometricEnabled(this, false)
            Toast.makeText(this, "Sidik jari/wajah dimatikan — kunci pakai PIN saja", Toast.LENGTH_SHORT).show()
        } else {
            if (!LockActivity.isBiometricAvailable(this)) {
                Toast.makeText(this, "HP ini tidak punya sidik jari/wajah yang terdaftar", Toast.LENGTH_LONG).show()
                return
            }
            LockStore.setBiometricEnabled(this, true)
            Toast.makeText(this, "Sidik jari/wajah diaktifkan", Toast.LENGTH_SHORT).show()
        }
        reload()
    }

    private fun showDisableConfirm() {
        AlertDialog.Builder(this)
            .setTitle("Matikan kunci?")
            .setMessage("Siapa pun yang pegang HP bisa langsung membuka aplikasi dan semua akun Muse di dalamnya.")
            .setPositiveButton("Matikan") { _, _ ->
                LockStore.disable(this)
                Toast.makeText(this, "Kunci aplikasi dimatikan", Toast.LENGTH_SHORT).show()
                reload()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // ================= v0.17: warna ikon, riwayat kuota, backup otomatis =================

    /** Palet warna ikon kurasi elegan v0.17 (tenang, tidak neon). */
    private val elegantIconColors = intArrayOf(
        0xFFA84A63.toInt(), // rose tua
        0xFFC97B84.toInt(), // rose lembut
        0xFF8E6BA8.toInt(), // ungu tenang
        0xFF6B6FA8.toInt(), // indigo lembut
        0xFF4E7FA8.toInt(), // biru tenang
        0xFF3E8E7E.toInt(), // teal tenang
        0xFF5E9C59.toInt(), // hijau lembut
        0xFFC49A3F.toInt(), // emas tenang
        0xFFB06A4A.toInt(), // terakota
        0xFF7A6A5E.toInt(), // cokelat hangat
        0xFF5B6B7A.toInt(), // slate
        0xFF3A3A44.toInt(), // arang
    )

    private fun showIconColorDialog(space: Space) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(8))
        }
        container.addView(TextView(this).apply {
            text = "Pilih warna ikon ${space.name}. Warna ini tampil di " +
                "kartu, dock, dan notifikasi slot ini."
            textSize = 13f
        })
        lateinit var dialog: AlertDialog
        var row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(14) }
        }
        container.addView(row)
        elegantIconColors.forEachIndexed { i, color ->
            if (i == 6) {
                row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(8) }
                }
                container.addView(row)
            }
            val dot = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                    marginEnd = dp(8)
                }
                gravity = Gravity.CENTER
                text = if (color == space.color) "✓" else space.icon.ifEmpty { "M" }
                setTextColor(Color.WHITE)
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                background = Metallic.iconOval(color)
                contentDescription = "Warna ikon ${i + 1}"
                setOnClickListener {
                    SpaceStore.update(this@MainActivity, space.copy(color = color))
                    dialog.dismiss()
                    reload()
                    Toast.makeText(
                        this@MainActivity,
                        "Warna ikon ${space.name} diganti",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            row.addView(dot)
        }
        dialog = AlertDialog.Builder(this)
            .setTitle("Warna ikon ${space.name}")
            .setView(container)
            .setNegativeButton("Batal", null)
            .create()
        dialog.show()
    }

    private fun showQuotaHistoryDialog(space: Space) {
        val points = QuotaHistoryStore.read(this, space.slot)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(8))
        }
        if (points.size < 2) {
            container.addView(TextView(this).apply {
                text = "Riwayat kuota ${space.name} belum cukup. " +
                    "Kuota tercatat tiap kali terbaca (panel Usage dibuka, " +
                    "slot dibuka/ditinggalkan, atau tombol Segarkan kuota " +
                    "saat slot hidup). Buka slotnya sebentar, lalu cek lagi."
                textSize = 14f
            })
        } else {
            container.addView(SparklineView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(90),
                )
                this.points = points
                lineColor = space.color
            })
            val fmt = java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale("id"))
            val first = points.first()
            val last = points.last()
            container.addView(TextView(this).apply {
                text = "Sisa kuota dari ${first.percentLeft}% " +
                    "(${fmt.format(java.util.Date(first.atMs))}) menjadi " +
                    "${last.percentLeft}% (${fmt.format(java.util.Date(last.atMs))}). " +
                    "${points.size} titik tercatat, maksimal " +
                    "${QuotaHistoryLogic.MAX_POINTS}."
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(10) }
            })
        }
        AlertDialog.Builder(this)
            .setTitle("Riwayat kuota ${space.name}")
            .setView(container)
            .setPositiveButton("Tutup", null)
            .show()
    }

    private fun showAutoBackupDialog() {
        val folder = AutoBackupStore.folderUri(this)
        val enabled = AutoBackupStore.enabled(this)
        val last = AutoBackupStore.lastRunMs(this)
        val lastText = if (last <= 0L) "belum pernah"
        else java.text.SimpleDateFormat("d MMM yyyy HH:mm", java.util.Locale("id"))
            .format(java.util.Date(last))
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(8))
        }
        container.addView(TextView(this).apply {
            text = "Backup otomatis menulis file metadata Space (sama seperti " +
                "backup manual: nama, label, urutan, warna, ikon — tanpa " +
                "cookie/sandi login) sekali sehari ke folder pilihanmu, " +
                "menyimpan 7 file terakhir.\n\n" +
                "Keadaan: " + when {
                    folder == null -> "folder belum dipilih, fitur mati."
                    enabled -> "aktif. Terakhir: $lastText."
                    else -> "folder sudah dipilih, fitur mati."
                } +
                "\nCatatan: jam jalan bisa bergeser oleh penghemat baterai HP." +
                // v0.18.5: kegagalan terakhir terlihat, tidak diam saja.
                (AutoBackupStore.lastError(this@MainActivity)?.let {
                    "\n\n⚠ Kegagalan terakhir: $it"
                } ?: "") +
                "\nCatatan: file otomatis tidak terenkripsi; bila proxy " +
                "disertakan, sandi proxy tersimpan polos di folder tujuan."
            textSize = 14f
        })
        val proxyCheck = CheckBox(this).apply {
            text = "Sertakan proxy slot (file berisi sandi proxy — jaga seperti rahasia)"
            isChecked = AutoBackupStore.includeProxy(this@MainActivity)
        }
        container.addView(proxyCheck)
        lateinit var dialog: AlertDialog
        fun actionButton(label: String, action: () -> Unit) {
            container.addView(Button(this).apply {
                text = label
                isAllCaps = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(8) }
                setOnClickListener {
                    AutoBackupStore.setIncludeProxy(
                        this@MainActivity, proxyCheck.isChecked,
                    )
                    dialog.dismiss()
                    action()
                }
            })
        }
        actionButton(if (folder == null) "Pilih folder backup" else "Ganti folder backup") {
            launchAutoBackupDirPicker()
        }
        if (folder != null && !enabled) {
            actionButton("Aktifkan backup otomatis") {
                AutoBackupStore.setEnabled(this, true)
                AutoBackupScheduler.schedule(this)
                Toast.makeText(this, "Backup otomatis aktif (harian)", Toast.LENGTH_LONG).show()
                reload()
            }
        }
        if (folder != null) {
            // v0.18.5: pulihkan cadangan otomatis terakhir satu ketuk.
            actionButton("Pulihkan cadangan otomatis terakhir") {
                restoreLatestAutoBackup()
            }
        }
        if (enabled) {
            actionButton("Matikan backup otomatis") {
                AutoBackupStore.setEnabled(this, false)
                AutoBackupScheduler.schedule(this)
                Toast.makeText(this, "Backup otomatis dimatikan", Toast.LENGTH_SHORT).show()
                reload()
            }
            actionButton("Backup sekarang juga") {
                Thread {
                    val name = AutoBackupScheduler.runNow(this)
                    runOnUiThread {
                        Toast.makeText(
                            this,
                            if (name != null) "Backup otomatis tersimpan: $name"
                            else AutoBackupScheduler.lastError
                                ?: "Backup otomatis gagal",
                            Toast.LENGTH_LONG,
                        ).show()
                        reload()
                    }
                }.start()
            }
        }
        dialog = AlertDialog.Builder(this)
            .setTitle("Backup otomatis")
            .setView(ScrollView(this).apply { addView(container) })
            .setNegativeButton("Tutup", null)
            .create()
        dialog.show()
    }

    private fun launchAutoBackupDirPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
            )
        }
        try {
            startActivityForResult(intent, REQ_AUTO_BACKUP_DIR)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Tidak ada pemilih folder di HP ini", Toast.LENGTH_LONG).show()
        }
    }

    private fun applyAutoBackupDir(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (e: Exception) { /* izin sementara tetap bisa dipakai sesi ini */ }
        AutoBackupStore.setFolderUri(this, uri)
        AutoBackupStore.setEnabled(this, true)
        AutoBackupScheduler.schedule(this)
        Toast.makeText(
            this, "Folder backup dipilih, backup otomatis aktif (harian)",
            Toast.LENGTH_LONG,
        ).show()
        reload()
    }

    // ================= v0.16.6: VPN WireGuard di dalam aplikasi =================

    private fun showVpnDialog() {
        val statusText = when (VpnManager.status) {
            VpnManager.Status.TERHUBUNG -> "VPN menyala"
            VpnManager.Status.MENYAMBUNG -> "VPN menyambung…"
            VpnManager.Status.GAGAL -> VpnManager.lastError ?: "VPN gagal menyala"
            VpnManager.Status.MATI -> "VPN mati"
        }
        val endpoint = VpnManager.endpoint(this)
        val configText = if (endpoint != null) {
            "Config tersimpan. Server: $endpoint"
        } else {
            "Belum ada config. Impor file .conf WireGuard dari layanan VPN " +
                "pilihanmu, atau tempel teks config-nya."
        }
        // v0.16.7: JANGAN gabung setMessage() + setItems() — di Android
        // keduanya saling meniadakan, daftar aksi tidak pernah tampil
        // (bug v0.16.6: dialog hanya punya tombol TUTUP). Dialog dibangun
        // dengan tampilan sendiri: teks status + satu tombol per aksi.
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        container.addView(TextView(this).apply {
            text = "$statusText\n$configText\n\n" +
                "VPN ini hanya untuk Multy Seed — aplikasi lain di HP " +
                "tetap internet biasa. Semua slot keluar dari server yang " +
                "sama. Proxy per slot tetap bisa dipakai bersamaan."
            textSize = 14f
        })
        val dialog = AlertDialog.Builder(this)
            .setTitle("VPN aplikasi")
            .setView(ScrollView(this).apply { addView(container) })
            .setNegativeButton("Tutup", null)
            .create()
        for (action in VpnDialogLogic.actions(VpnManager.status, endpoint != null)) {
            container.addView(Button(this).apply {
                text = action.label
                isAllCaps = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(8) }
                setOnClickListener {
                    dialog.dismiss()
                    when (action) {
                        VpnDialogLogic.Action.NYALAKAN -> startVpnWithPermission()
                        VpnDialogLogic.Action.MATIKAN -> {
                            VpnManager.stop(this@MainActivity)
                            Toast.makeText(
                                this@MainActivity, "VPN dimatikan", Toast.LENGTH_SHORT,
                            ).show()
                        }
                        VpnDialogLogic.Action.IMPOR_FILE -> launchVpnConfigPicker()
                        VpnDialogLogic.Action.TEMPEL_TEKS -> showPasteVpnConfig()
                        VpnDialogLogic.Action.HAPUS_CONFIG -> {
                            VpnManager.stop(this@MainActivity)
                            VpnManager.deleteConfig(this@MainActivity)
                            Toast.makeText(
                                this@MainActivity, "Config VPN dihapus", Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                }
            })
        }
        dialog.show()
    }

    private fun startVpnWithPermission() {
        val prepare = android.net.VpnService.prepare(this)
        if (prepare != null) {
            // Dialog izin VPN bawaan Android — Seed yang menyetujui.
            startActivityForResult(prepare, REQ_VPN_PREPARE)
        } else {
            VpnManager.start(this)
            Toast.makeText(this, "VPN menyambung…", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchVpnConfigPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try {
            startActivityForResult(intent, REQ_VPN_CONFIG)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Tidak ada aplikasi pemilih file", Toast.LENGTH_LONG).show()
        }
    }

    private fun importVpnConfig(uri: Uri) {
        val text = try {
            contentResolver.openInputStream(uri)?.bufferedReader()?.readText()
        } catch (e: Exception) {
            null
        }
        if (text.isNullOrBlank()) {
            Toast.makeText(this, "File config tidak bisa dibaca", Toast.LENGTH_LONG).show()
            return
        }
        saveVpnConfig(text)
    }

    private fun showPasteVpnConfig() {
        val input = EditText(this).apply {
            hint = "Tempel isi file .conf di sini"
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minLines = 6
            gravity = Gravity.TOP
        }
        AlertDialog.Builder(this)
            .setTitle("Tempel teks config")
            .setView(input)
            .setPositiveButton("Simpan") { _, _ -> saveVpnConfig(input.text.toString()) }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun saveVpnConfig(text: String) {
        val error = VpnManager.saveConfig(this, text)
        if (error != null) {
            Toast.makeText(this, error, Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(
                this,
                "Config VPN tersimpan. Tekan tombol VPN lalu Nyalakan VPN.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }
}
