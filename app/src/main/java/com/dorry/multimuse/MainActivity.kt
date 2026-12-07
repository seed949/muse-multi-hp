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
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.dorry.multimuse.data.Space
import com.dorry.multimuse.data.SpaceBackup
import com.dorry.multimuse.data.SpaceStore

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
        private const val REQ_LOGIN_MUSE = 3001
        private const val REQ_LOGIN_CLAUDE = 3002
    }

    private lateinit var adapter: SpaceAdapter
    private var spaces: MutableList<Space> = mutableListOf()

    /** State pilihan warna + ikon di dialog tambah/edit Space. */
    private class DialogState(var color: Int, var icon: String, var iconPicked: Boolean = false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Migrasi sekali saja dari v0.11.1: hapus folder data WebView
        // panel Diskusi lama (login Diskusi lama ikut terhapus — Seed
        // login ulang 1x Muse + 1x Claude; login Space 1–7 TIDAK tersentuh).
        DiskusiSessionStore.migrateFromV011(this)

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
        findViewById<Button>(R.id.btn_diskusi).setOnClickListener {
            startActivity(Intent(this, DiskusiActivity::class.java))
        }
        // Ruangan Diskusi v0.12.0 — login SEKALI per layanan di sini
        // (berlaku untuk semua worker layanan itu). Status dibaca dari
        // DiskusiSessionStore — dashboard TIDAK PERNAH membuat WebView.
        findViewById<Button>(R.id.btn_login_muse).setOnClickListener {
            startActivityForResult(
                DiskusiLoginActivity.intentFor(this, DiskusiSessionStore.SERVICE_MUSE),
                REQ_LOGIN_MUSE,
            )
        }
        findViewById<Button>(R.id.btn_login_claude).setOnClickListener {
            startActivityForResult(
                DiskusiLoginActivity.intentFor(this, DiskusiSessionStore.SERVICE_CLAUDE),
                REQ_LOGIN_CLAUDE,
            )
        }
        refreshEmptyState()
        refreshDiskusiLoginStatus()
        Shortcuts.refresh(this)
        maybeAskNotificationPermission()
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
        if (requestCode == REQ_LOGIN_MUSE || requestCode == REQ_LOGIN_CLAUDE) {
            if (resultCode == RESULT_OK) {
                Toast.makeText(this, "Login berhasil ✓", Toast.LENGTH_SHORT).show()
            }
            refreshDiskusiLoginStatus()
            return
        }
        if (resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        when (requestCode) {
            REQ_CREATE_BACKUP -> writeBackupFile(uri)
            REQ_OPEN_BACKUP -> readBackupFile(uri)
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

    private fun reload() {
        spaces = SpaceStore.load(this)
        adapter.update(spaces)
        refreshEmptyState()
        refreshDiskusiLoginStatus()
        findViewById<Button>(R.id.btn_lock_settings).text =
            if (LockStore.isEnabled(this)) "Kunci aplikasi: Aktif" else "Kunci aplikasi: Nonaktif"
        Shortcuts.refresh(this)
    }

    /** Status login Ruangan Diskusi di dashboard (tanpa WebView) —
     *  dibaca dari DiskusiSessionStore (flag probe terakhir). */
    private fun refreshDiskusiLoginStatus() {
        val museIn = DiskusiSessionStore.isLoggedIn(this, DiskusiSessionStore.SERVICE_MUSE)
        val claudeIn = DiskusiSessionStore.isLoggedIn(this, DiskusiSessionStore.SERVICE_CLAUDE)
        findViewById<TextView>(R.id.diskusi_login_status_muse).text =
            if (museIn) "Muse: login ✓" else "Muse: belum login"
        findViewById<TextView>(R.id.diskusi_login_status_claude).text =
            if (claudeIn) "Claude: login ✓" else "Claude: belum login"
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

    private fun openSpace(space: Space) {
        startActivity(Shortcuts.spaceIntent(this, space))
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
                    state.color, state.icon,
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
        AlertDialog.Builder(this)
            .setTitle(space.name)
            .setItems(arrayOf("Buka", "Ganti nama / URL", "Reset data login", "Hapus")) { _, which ->
                when (which) {
                    0 -> openSpace(space)
                    1 -> showEditDialog(space)
                    2 -> showResetConfirm(space)
                    3 -> showDeleteConfirm(space)
                }
            }
            .show()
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
        nameInput.setText(space.name)
        urlInput.setText(space.homeUrl)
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
    private fun showBackupInfo() {
        if (spaces.isEmpty()) {
            Toast.makeText(this, "Belum ada Space untuk dibackup", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Backup Space")
            .setMessage(
                "File backup hanya berisi nama, alamat web, warna, dan ikon tiap Space — " +
                    "TIDAK berisi cookie, password, atau sesi login.\n\n" +
                    "File ini aman disimpan di mana saja dan dibagikan ke siapa saja; " +
                    "siapa pun yang membukanya tidak bisa masuk ke akun Muse kamu.\n\n" +
                    "Setelah restore, Space harus login lagi.",
            )
            .setPositiveButton("Pilih lokasi simpan") { _, _ -> launchBackupCreator() }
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
            val json = SpaceBackup.buildJson(this)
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
}

