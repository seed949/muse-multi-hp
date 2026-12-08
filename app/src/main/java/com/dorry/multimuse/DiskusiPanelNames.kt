package com.dorry.multimuse

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * Nama tampilan panel Ruangan Diskusi — ganti nama lewat tekan lama pada
 * tab panel (lihat DiskusiActivity.showRenameDialog).
 *
 * Nama disimpan di SATU file JSON (diskusi_panel_names.json di filesDir)
 * dan dibaca segar setiap kali dipakai — filesDir sama untuk semua proses
 * aplikasi (satu UID), jadi nama baru langsung terlihat dari keenam proses
 * panel, tanpa SharedPreferences yang bisa basi antar-proses (pola yang
 * sama seperti LockStore.lock.json). Hanya panel yang NAMANYA DIUBAH yang
 * disimpan; sisanya memakai nama default dari DiskusiAdapters.PANELS.
 * Tulis atomik (file .tmp lalu rename) supaya tidak ada proses yang
 * membaca file setengah tertulis.
 */
object DiskusiPanelNames {

    private const val FILE_NAME = "diskusi_panel_names.json"

    /** Nama panel paling panjang (karakter) — supaya tab tetap muat. */
    const val MAX_NAME_LENGTH = 20

    /** Nama tampil panel [index]: nama ubahan kalau ada, kalau tidak
     *  nama default dari PANELS. */
    fun displayName(context: Context, index: Int): String {
        val saved = load(context).optString(index.toString(), "")
        if (saved.isNotBlank()) return saved
        return DiskusiAdapters.PANELS.getOrNull(index)?.name ?: "Panel ${index + 1}"
    }

    /** Simpan nama baru untuk panel [index]. False kalau nama kosong /
     *  gagal tulis — pemanggil harus memberi tahu pengguna. */
    fun setName(context: Context, index: Int, name: String): Boolean {
        val clean = name.trim().take(MAX_NAME_LENGTH)
        if (clean.isEmpty()) return false
        return try {
            val current = load(context)
            current.put(index.toString(), clean)
            save(context, current)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun load(context: Context): JSONObject {
        return try {
            val f = File(context.filesDir, FILE_NAME)
            if (!f.exists()) JSONObject() else JSONObject(f.readText())
        } catch (e: Exception) {
            JSONObject()
        }
    }

    private fun save(context: Context, json: JSONObject) {
        val tmp = File(context.filesDir, "$FILE_NAME.tmp")
        tmp.writeText(json.toString())
        tmp.renameTo(File(context.filesDir, FILE_NAME))
    }
}
