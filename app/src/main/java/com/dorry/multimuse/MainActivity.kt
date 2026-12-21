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
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.dorry.multimuse.data.AvatarStore
import com.dorry.multimuse.data.DownloadDirFile
import com.dorry.multimuse.data.LoginStatusStore
import com.dorry.multimuse.data.ProxyStore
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
    }

    /** Kata pencarian dashboard (v0.15). */
    private var searchQuery: String = ""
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
        findViewById<Button>(R.id.btn_lock_settings).setOnClickListener { showLockSettings() }
        findViewById<Button>(R.id.btn_backup).setOnClickListener { showBackupInfo() }
        findViewById<Button>(R.id.btn_restore).setOnClickListener { launchRestorePicker() }
        // Seed 16 Des 2026: diskusi pindah ke Discord biar bisa online
        // bareng. Tombol ini hanya membuka Discord (aplikasi bila ada,
        // browser bila tidak) — TANPA token bot di APK.
        findViewById<Button>(R.id.btn_diskusi).setOnClickListener { openDiscord() }
        findViewById<Button>(R.id.btn_theme).setOnClickListener { showThemeDialog() }
        findViewById<Button>(R.id.btn_download_dir).setOnClickListener { showDownloadDirDialog() }
        findViewById<Button>(R.id.btn_best_quota).setOnClickListener { openBestQuota() }
        findViewById<Button>(R.id.btn_task_panel).setOnClickListener { showTaskPanel() }
        findViewById<Button>(R.id.btn_ram).setOnClickListener { showRam() }
        findViewById<Button>(R.id.btn_update).setOnClickListener { UpdateManager.check(this) }
        findViewById<Button>(R.id.btn_vpn).setOnClickListener { showVpnDialog() }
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

    override fun onResume() {
        super.onResume()
        checkLock()
        reload()
    }

    override fun onPause() {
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

    private fun filteredSpaces(): List<Space> =
        spaces.filter { SpaceSearch.matches(it.name, it.label, searchQuery) }

    private fun reload() {
        spaces = SpaceStore.load(this)
        adapter.lastOpened = { space -> SpaceStore.lastOpened(this, space.slot) }
        adapter.loginState = { space -> LoginStatusStore.read(this, space.slot) }
        adapter.quota = { space -> SlotStateStore.readQuota(this, space.slot) }
        adapter.unread = { space -> SlotStateStore.readUnread(this, space.slot) }
        adapter.update(filteredSpaces())
        refreshEmptyState()
        refreshSummary()
        buildDock()
        applyTheme()
        findViewById<Button>(R.id.btn_lock_settings).text =
            if (LockStore.isEnabled(this)) "🔒\nKunci: Aktif" else "🔓\nKunci: Mati"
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
    // Pengaturan HP → Aplikasi → Muse Multi HP → Notifikasi). Penonton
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
        val bySlot = spaces.associate { it.slot to SlotStateStore.readQuota(this, it.slot)?.percentLeft }
        val best = QuotaLogic.bestSlot(bySlot)
        val space = spaces.firstOrNull { it.slot == best }
        if (space == null) {
            Toast.makeText(
                this,
                "Kuota belum terbaca di slot mana pun. Buka slotnya dulu sebentar, lalu coba lagi",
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
        val dark = DashboardPrefs.theme(this) == DashboardTheme.DARK
        val bySlot = spaces.associateBy { it.slot }
        val rows = TaskPanelLogic.sorted(
            spaces.map { TaskPanelRow(it.slot, SlotStateStore.readTasks(this, it.slot)) },
        )
        val root = PanelUi.container(this, dark, "Panel tugas semua akun")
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
                setTextColor(PanelUi.titleColor(dark))
            })
            if (!read || counts == null) {
                body.addView(TextView(this).apply {
                    text = "belum terbaca"
                    textSize = 12.5f
                    setTextColor(PanelUi.mutedColor(dark))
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
                    if (waiting > 0) 0xFFE64A19.toInt() else 0xFFFFF3E0.toInt(),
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
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            addView(list)
        }
        root.addView(scroll)
        root.addView(PanelUi.spacer(this, 4))
        root.addView(PanelUi.note(
            this, dark,
            "Ketuk kartu untuk membuka slotnya. Hanya slot yang masih " +
                "hidup yang terpantau; persetujuan tetap kamu tekan sendiri.",
        ))
        root.addView(PanelUi.spacer(this, 12))
        root.addView(PanelUi.primaryButton(this, "Tutup") { dialog.dismiss() })
        dialog = AlertDialog.Builder(this).setView(root).create()
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
    }

    /** v0.16: monitor RAM + bebaskan memori tanpa logout. */
    private fun showRam() {
        val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
        val info = android.app.ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val alive = aliveSlotProcesses()
        val dark = DashboardPrefs.theme(this) == DashboardTheme.DARK
        val root = PanelUi.container(this, dark, "RAM")
        root.addView(PanelUi.spacer(this, 10))
        val card = PanelUi.card(this, dark)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(TextView(this).apply {
            text = RamLogic.label(info.availMem, info.totalMem)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(PanelUi.titleColor(dark))
        })
        body.addView(TextView(this).apply {
            text = "Slot yang masih hidup: ${alive.size} dari ${spaces.size}"
            textSize = 13f
            setTextColor(PanelUi.mutedColor(dark))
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
    }

    // ================= v0.14: ringkasan, dock, tema, Discord =================

    private fun refreshSummary() {
        val last = spaces.maxByOrNull { SpaceStore.lastOpened(this, it.slot) }
        val lastMs = last?.let { SpaceStore.lastOpened(this, it.slot) } ?: 0L
        findViewById<TextView>(R.id.summary_text).text = DashboardLogic.summary(
            totalSlots = SpaceStore.MAX_SPACES,
            filled = spaces.size,
            lastName = last?.name,
            lastOpenedMs = lastMs,
            nowMs = System.currentTimeMillis(),
        )
    }

    /** Dock melayang: satu tombol bulat per Space + tombol Discord. */
    private fun buildDock() {
        val dock = findViewById<LinearLayout>(R.id.dock)
        dock.removeAllViews()
        val dark = DashboardPrefs.theme(this) == DashboardTheme.DARK
        dock.background = if (dark) GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(32).toFloat()
            setColor(0xE62A2230.toInt())
            setStroke(dp(1), 0x33FFFFFF)
        } else Metallic.dock(dp(32).toFloat(), dp(1))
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
                background = Metallic.iconOval(space.color)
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
            textSize = 20f
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFF6B6FA8.toInt())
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

    private fun showThemeDialog() {
        val labels = arrayOf("Pink (khas Seed)", "Gelap", "Terang", "Gambar sendiri…")
        val current = when (DashboardPrefs.theme(this)) {
            DashboardTheme.PINK -> 0
            DashboardTheme.DARK -> 1
            DashboardTheme.LIGHT -> 2
            DashboardTheme.CUSTOM -> 3
        }
        AlertDialog.Builder(this)
            .setTitle("Tema dashboard")
            .setSingleChoiceItems(labels, current) { dialog, which ->
                dialog.dismiss()
                when (which) {
                    0 -> { DashboardPrefs.setTheme(this, DashboardTheme.PINK); applyTheme(); buildDock() }
                    1 -> { DashboardPrefs.setTheme(this, DashboardTheme.DARK); applyTheme(); buildDock() }
                    2 -> { DashboardPrefs.setTheme(this, DashboardTheme.LIGHT); applyTheme(); buildDock() }
                    3 -> launchWallpaperPicker()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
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

    /** Terapkan tema ke dashboard. Kartu tetap terbaca di semua tema;
     *  wallpaper gambar sendiri diberi lapisan terang lembut. */
    private fun applyTheme() {
        val theme = DashboardPrefs.theme(this)
        // Fitur 7: proses slot membaca tema dari file bersama.
        ThemeFile.write(this, theme.name)
        val root = findViewById<FrameLayout>(R.id.root)
        val wallpaper = findViewById<ImageView>(R.id.wallpaper)
        val scrim = findViewById<View>(R.id.wallpaper_scrim)
        val title = findViewById<TextView>(R.id.title)
        val subtitle = findViewById<TextView>(R.id.subtitle)
        val summaryCard = findViewById<LinearLayout>(R.id.summary_card)
        val summaryText = findViewById<TextView>(R.id.summary_text)
        val dark = theme == DashboardTheme.DARK
        // Ikon status/navigation bar gelap di tema terang, terang di gelap.
        SystemBars.paint(
            this,
            if (dark) 0xFF17131C.toInt() else 0xFFFDF8F6.toInt(),
            lightIcons = !dark,
        )
        wallpaper.visibility = View.GONE
        scrim.visibility = View.GONE
        when (theme) {
            DashboardTheme.PINK -> root.background = Metallic.background()
            DashboardTheme.LIGHT -> root.setBackgroundColor(0xFFF7F7F9.toInt())
            DashboardTheme.DARK -> root.setBackgroundColor(0xFF17131C.toInt())
            DashboardTheme.CUSTOM -> {
                root.setBackgroundColor(0xFFFDF8F6.toInt())
                val uri = DashboardPrefs.wallpaperUri(this)
                if (uri != null) {
                    try {
                        wallpaper.setImageURI(uri)
                        wallpaper.visibility = View.VISIBLE
                        scrim.visibility = View.VISIBLE
                    } catch (e: Exception) {
                        wallpaper.visibility = View.GONE
                        scrim.visibility = View.GONE
                    }
                }
            }
        }
        val titleColor = if (dark) 0xFFF6EEF4.toInt() else 0xFF2B2326.toInt()
        val mutedColor = if (dark) 0xFFB9A6B8.toInt() else 0xFF8A7A7E.toInt()
        val cardColor = if (dark) 0xFF241D2B.toInt() else 0xFFFFFFFF.toInt()
        title.setTextColor(titleColor)
        subtitle.setTextColor(mutedColor)
        summaryText.setTextColor(titleColor)
        summaryCard.background = if (dark) GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(16).toFloat()
            setColor(cardColor)
        } else Metallic.card(dp(16).toFloat())
        findViewById<TextView>(R.id.summary_title).setTextColor(
            if (dark) 0xFFD9A0AE.toInt() else 0xFFA84A63.toInt(),
        )
        findViewById<TextView>(R.id.tools_label).setTextColor(mutedColor)
        findViewById<EditText>(R.id.search_box).apply {
            background = if (dark) GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14).toFloat()
                setColor(cardColor)
            } else Metallic.card(dp(14).toFloat())
            setTextColor(titleColor)
            setHintTextColor(mutedColor)
        }
        adapter.metallicCards = !dark
        adapter.cardColor = cardColor
        adapter.titleColor = titleColor
        adapter.mutedColor = mutedColor
        adapter.notifyDataSetChanged()
        // Tombol utama pink metalik, sisanya kartu lembut.
        findViewById<Button>(R.id.btn_add_space).apply {
            background = Metallic.primaryButton(dp(14).toFloat())
            setTextColor(Color.WHITE)
            elevation = dp(2).toFloat()
        }
        styleButton(R.id.btn_diskusi, 0xFF6B6FA8.toInt(), Color.WHITE)
        listOf(
            R.id.btn_theme, R.id.btn_lock_settings, R.id.btn_backup,
            R.id.btn_restore, R.id.btn_download_dir,
            R.id.btn_best_quota, R.id.btn_task_panel, R.id.btn_ram,
            R.id.btn_update, R.id.btn_vpn,
        )
            .forEach { styleButton(it, cardColor, titleColor) }
    }

    private fun styleButton(id: Int, bg: Int, fg: Int) {
        findViewById<Button>(id).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14).toFloat()
                setColor(bg)
                setStroke(dp(1), 0x33B98A92)
            }
            setTextColor(fg)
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
                    4 -> {
                        val ok = Shortcuts.requestPinned(this, space)
                        Toast.makeText(
                            this,
                            if (ok) "Ikuti petunjuk di layar untuk menaruh ikon ${space.name}"
                            else "Launcher HP ini tidak mendukung ikon pintas",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                    5 -> moveSpace(space, -1)
                    6 -> moveSpace(space, 1)
                    7 -> showResetConfirm(space)
                    8 -> showDeleteConfirm(space)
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
                if (searchQuery.isNotBlank()) return false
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

    private fun showProxyDialog(space: Space) {
        val current = ProxyStore.load(this, space.slot)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(8))
        }
        val info = TextView(this).apply {
            text = "Proxy hanya untuk slot ${space.name}. Kosongkan untuk tanpa proxy.\n" +
                "Contoh: 127.0.0.1:7890 atau socks5://user:pass@host:1080\n" +
                "Sandi proxy tersimpan terenkripsi di HP ini."
            textSize = 13f
        }
        val input = EditText(this).apply {
            hint = "host:port"
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            // Sandi tidak ditampilkan polos; biarkan apa adanya = tetap pakai yang lama.
            if (current != null) setText(ProxyLogic.masked(current))
        }
        val status = TextView(this).apply { textSize = 13f }
        container.addView(info)
        container.addView(input)
        container.addView(status)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Proxy ${space.name}")
            .setView(container)
            .setPositiveButton("Simpan") { _, _ ->
                val raw = input.text.toString().trim()
                if (current != null && raw == ProxyLogic.masked(current)) {
                    Toast.makeText(this, "Proxy tidak berubah", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (raw.isEmpty()) {
                    ProxyStore.save(this, space.slot, null)
                    Toast.makeText(this, "Proxy ${space.name} dimatikan", Toast.LENGTH_SHORT).show()
                } else {
                    val parsed = ProxyLogic.parse(raw)
                    if (parsed == null) {
                        Toast.makeText(this, "Format proxy tidak dikenal", Toast.LENGTH_LONG).show()
                    } else {
                        ProxyStore.save(this, space.slot, parsed)
                        Toast.makeText(
                            this,
                            "Proxy disimpan. Tutup lalu buka lagi ${space.name} supaya berlaku.",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
                reload()
            }
            .setNeutralButton("Tes proxy", null)
            .setNegativeButton("Batal", null)
            .create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            val rawInput = input.text.toString().trim()
            val parsed = if (current != null && rawInput == ProxyLogic.masked(current)) {
                current
            } else {
                ProxyLogic.parse(rawInput)
            }
            if (parsed == null) {
                status.text = "Format proxy tidak dikenal."
                return@setOnClickListener
            }
            status.text = "Mengetes proxy…"
            Thread {
                val result = ProxyTester.test(parsed)
                runOnUiThread { status.text = result.message }
            }.start()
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

    /** Penjelasan isi file dulu — supaya Seed tahu file ini aman dibagikan. */
    private var backupIncludeProxy: Boolean = false

    private fun showBackupInfo() {
        if (spaces.isEmpty()) {
            Toast.makeText(this, "Belum ada Space untuk dibackup", Toast.LENGTH_SHORT).show()
            return
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(8))
        }
        val info = TextView(this).apply {
            text = "File backup berisi nama, label, urutan, alamat web, warna, dan ikon " +
                "tiap Space — TIDAK berisi cookie, password akun, atau sesi login.\n\n" +
                "Setelah restore di HP lain, Space harus login lagi."
            textSize = 14f
        }
        val check = CheckBox(this).apply {
            text = "Sertakan proxy slot (file jadi berisi sandi proxy — jaga seperti rahasia)"
            isChecked = false
        }
        container.addView(info)
        container.addView(check)
        AlertDialog.Builder(this)
            .setTitle("Backup Space")
            .setView(container)
            .setPositiveButton("Pilih lokasi simpan") { _, _ ->
                backupIncludeProxy = check.isChecked
                launchBackupCreator()
            }
            .setNegativeButton("Batal", null)
            .show()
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
            Toast.makeText(this, "Tidak ada pemilih file di HP ini", Toast.LENGTH_LONG).show()
        }
    }

    private fun writeBackupFile(uri: Uri) {
        try {
            val json = SpaceBackup.buildJson(this, includeProxy = backupIncludeProxy)
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(json.toString(2).toByteArray(Charsets.UTF_8))
            } ?: run {
                Toast.makeText(this, "Gagal menulis file backup", Toast.LENGTH_LONG).show()
                return
            }
            Toast.makeText(
                this, "Backup tersimpan (${spaces.size} Space)", Toast.LENGTH_LONG,
            ).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal menyimpan backup: ${e.message}", Toast.LENGTH_LONG).show()
        }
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
        val text = try {
            contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
        } catch (e: Exception) {
            null
        }
        if (text == null) {
            Toast.makeText(this, "Gagal membaca file", Toast.LENGTH_LONG).show()
            return
        }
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
                    "yang berbeda, pakai \"Reset data login\" setelah restore.",
            )
            .setPositiveButton("Pulihkan") { _, _ ->
                SpaceStore.save(this, restored)
                // Proxy hanya ada di file bila Seed dulu mencentang sertakan.
                SpaceBackup.lastParsedProxies.forEach { (slot, proxy) ->
                    ProxyStore.save(this, slot, proxy)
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
                "VPN ini hanya untuk Muse Multi HP — aplikasi lain di HP " +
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
