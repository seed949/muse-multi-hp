package com.dorry.multimuse

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.dorry.multimuse.data.Space
import com.dorry.multimuse.data.SpaceStore

/**
 * Dashboard — daftar Space. TIDAK PERNAH membuat WebView.
 * Tap Space → buka SpaceActivity slot itu (proses :spaceN).
 * Long-press → menu Buka / Ganti nama / Hapus. Hapus juga menghapus sesi
 * login Space itu (lihat SpaceStore.delete).
 *
 * Fase 2: dialog tambah/edit Space bisa pilih warna + ikon (8 warna, 8 ikon).
 */
class MainActivity : Activity() {

    private lateinit var adapter: SpaceAdapter
    private var spaces: MutableList<Space> = mutableListOf()

    /** State pilihan warna + ikon di dialog tambah/edit Space. */
    private class DialogState(var color: Int, var icon: String, var iconPicked: Boolean = false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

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
        refreshEmptyState()
        Shortcuts.refresh(this)
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() {
        spaces = SpaceStore.load(this)
        adapter.update(spaces)
        refreshEmptyState()
        Shortcuts.refresh(this)
    }

    private fun refreshEmptyState() {
        findViewById<TextView>(R.id.empty_state).visibility =
            if (spaces.isEmpty()) View.VISIBLE else View.GONE
        findViewById<Button>(R.id.btn_add_space).isEnabled =
            spaces.size < SpaceStore.MAX_SPACES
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
}

