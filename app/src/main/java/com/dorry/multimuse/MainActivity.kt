package com.dorry.multimuse

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.EditText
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
 */
class MainActivity : Activity() {

    private lateinit var adapter: SpaceAdapter
    private var spaces: MutableList<Space> = mutableListOf()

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
        AlertDialog.Builder(this)
            .setTitle("Space baru")
            .setView(view)
            .setPositiveButton("Buat") { _, _ ->
                val created = SpaceStore.create(
                    this, nameInput.text.toString(), urlInput.text.toString()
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
            .setItems(arrayOf("Buka", "Ganti nama / URL", "Hapus")) { _, which ->
                when (which) {
                    0 -> openSpace(space)
                    1 -> showEditDialog(space)
                    2 -> showDeleteConfirm(space)
                }
            }
            .show()
    }

    private fun showEditDialog(space: Space) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_space, null)
        val nameInput = view.findViewById<EditText>(R.id.input_name)
        val urlInput = view.findViewById<EditText>(R.id.input_url)
        nameInput.setText(space.name)
        urlInput.setText(space.homeUrl)
        AlertDialog.Builder(this)
            .setTitle("Ubah Space")
            .setView(view)
            .setPositiveButton("Simpan") { _, _ ->
                val updated = space.copy(
                    name = nameInput.text.toString().trim().ifEmpty { space.name },
                    homeUrl = SpaceStore.normalizeUrl(urlInput.text.toString()),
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
