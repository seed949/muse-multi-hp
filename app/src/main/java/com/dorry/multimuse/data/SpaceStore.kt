package com.dorry.multimuse.data

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import org.json.JSONArray
import java.io.File
import java.util.UUID

/**
 * Daftar Space disimpan sebagai satu JSON array di SharedPreferences.
 * Satu-satunya sumber daftar Space untuk dashboard, SpaceActivity, dan shortcuts.
 *
 * Palet warna per slot (tetap — supaya warna Space konsisten):
 * slot 1 teal, 2 violet, 3 coral, 4 hijau, 5 amber, 6 pink, 7 biru, 8 ungu, 9 tosca tua, 10 magenta tua.
 *
 * Fase 2: Seed bisa memilih sendiri warna + ikon Space (8 warna, 8 ikon)
 * saat buat/edit Space; pilihan tersimpan di model Space.
 */
object SpaceStore {
    private const val PREFS = "muse_multi_spaces"
    private const val KEY = "spaces_json"
    const val MAX_SPACES = 10
    const val DEFAULT_HOME_URL = "https://muse.ai"

    val SLOT_COLORS = intArrayOf(
        0xFF0E9F8A.toInt(), // teal
        0xFF7C5CFF.toInt(), // violet
        0xFFFF6B5E.toInt(), // coral
        0xFF3DAB4E.toInt(), // hijau
        0xFFF2A93B.toInt(), // amber
        0xFFE84A8A.toInt(), // pink
        0xFF2E7DE9.toInt(), // biru
        0xFF8E44AD.toInt(), // ungu (slot 8, v0.16)
        0xFF00838F.toInt(), // tosca tua (slot 9)
        0xFFAD1457.toInt(), // magenta tua (slot 10)
    )

    /** 8 warna pilihan saat buat/edit Space (Fase 2). */
    val COLOR_CHOICES = intArrayOf(
        0xFF0E9F8A.toInt(), // teal
        0xFF7C5CFF.toInt(), // violet
        0xFFFF6B5E.toInt(), // coral
        0xFF3DAB4E.toInt(), // hijau
        0xFFF2A93B.toInt(), // amber
        0xFFE84A8A.toInt(), // pink
        0xFF2E7DE9.toInt(), // biru
        0xFF5B6B7A.toInt(), // slate
    )

    /** 8 ikon pilihan (satu karakter, tampil di lingkaran dashboard). */
    val ICON_CHOICES = arrayOf("M", "A", "B", "S", "★", "♥", "◆", "●")

    fun load(context: Context): MutableList<Space> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            val list = MutableList(arr.length()) { i -> Space.fromJson(arr.getJSONObject(i)) }
            list.filter { it.slot in 1..MAX_SPACES && it.id.isNotEmpty() }.toMutableList()
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    fun save(context: Context, spaces: List<Space>) {
        val arr = JSONArray()
        spaces.forEach { arr.put(it.toJson()) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).apply()
    }

    fun firstFreeSlot(spaces: List<Space>): Int =
        (1..MAX_SPACES).firstOrNull { slot -> spaces.none { it.slot == slot } } ?: 0

    fun create(
        context: Context,
        name: String,
        homeUrl: String,
        color: Int? = null,
        icon: String? = null,
        label: String = "",
    ): Space? {
        val spaces = load(context)
        if (spaces.size >= MAX_SPACES) return null
        val slot = firstFreeSlot(spaces)
        if (slot == 0) return null
        val cleanName = name.trim().ifEmpty { "Space $slot" }
        val space = Space(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            homeUrl = normalizeUrl(homeUrl),
            color = color ?: SLOT_COLORS[slot - 1],
            icon = icon?.takeIf { it.isNotEmpty() }
                ?: (cleanName.firstOrNull()?.uppercaseChar()?.toString() ?: "M"),
            slot = slot,
            label = label.trim(),
        )
        // Urutan daftar = urutan tampil (v0.15 bisa digeser Seed);
        // slot tetap menentukan proses + folder login, tidak ikut berubah.
        spaces.add(space)
        save(context, spaces)
        return space
    }

    /** Simpan Space apa adanya — warna + ikon pilihan Seed tidak diubah. */
    fun update(context: Context, space: Space) {
        val spaces = load(context)
        val idx = spaces.indexOfFirst { it.id == space.id }
        if (idx < 0) return
        spaces[idx] = space
        save(context, spaces)
    }

    fun bySlot(context: Context, slot: Int): Space? =
        load(context).firstOrNull { it.slot == slot }

    fun byId(context: Context, id: String): Space? =
        load(context).firstOrNull { it.id == id }

    /**
     * Hapus Space + sesi loginnya. Urutan penting:
     * 1. Matikan proses :spaceN kalau masih hidup (proses itu milik UID kita
     *    sendiri, jadi Process.killProcess diizinkan).
     * 2. Hapus folder data WebView proses itu (app_webview_spaceN — nama ini
     *    dari source Chromium AwBrowserProcess: WEBVIEW_DIR_BASENAME + "_" +
     *    suffix) — supaya Space baru di slot yang sama tidak mewarisi sesi lama.
     * 3. Hapus dari daftar.
     * Folder proses lain tidak pernah disentuh.
     */
    fun delete(context: Context, space: Space) {
        killSpaceProcess(context, space.slot)
        wipeSpaceDataDir(context, space.slot)
        clearLastUrl(context, space.slot)
        ProxyStore.clear(context, space.slot)
        LoginStatusStore.clear(context, space.slot)
        SlotStateStore.clear(context, space.slot)
        AvatarStore.delete(context, space.avatarFile)
        val spaces = load(context).filter { it.id != space.id }
        save(context, spaces)
    }

    /**
     * Reset data login satu Space SAJA (Fase 3): matikan proses :spaceN lalu
     * hapus folder data WebView proses itu. Space TETAP ada di daftar — buka
     * lagi = minta login. Folder proses lain tidak pernah disentuh.
     */
    fun resetData(context: Context, space: Space) {
        killSpaceProcess(context, space.slot)
        wipeSpaceDataDir(context, space.slot)
        clearLastUrl(context, space.slot)
        LoginStatusStore.clear(context, space.slot)
        // v0.18.5: kuota akun lama tidak tampil untuk sesi hasil reset.
        SlotStateStore.clearQuotaCurrent(context, space.slot)
    }

    /** Simpan urutan tampil baru (v0.15 geser urutan). Slot tidak berubah. */
    fun saveOrder(context: Context, ordered: List<Space>) {
        save(context, ordered)
    }

    /**
     * Hapus folder data WebView milik SATU slot saja. Satu-satunya tempat di
     * aplikasi yang menghapus folder app_webview_* — nama folder selalu
     * dibangun dari slot yang diminta (app_webview_spaceN), tidak pernah
     * dari daftar atau dari input lain. Inilah yang dites check-isolation.
     */
    private fun wipeSpaceDataDir(context: Context, slot: Int) {
        val dir = File(context.dataDir, "app_webview_space$slot")
        if (dir.exists()) dir.deleteRecursively()
    }

    /** Halaman terakhir Space ini (dipulihkan saat buka ulang Space). */
    fun saveLastUrl(context: Context, slot: Int, url: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("last_url_$slot", url).apply()
    }

    fun loadLastUrl(context: Context, slot: Int): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("last_url_$slot", null)

    private fun clearLastUrl(context: Context, slot: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove("last_url_$slot").remove("last_opened_$slot")
            .remove("open_count_$slot").apply()
    }

    /** v0.14: kapan slot ini terakhir dibuka dari dashboard (epoch ms, 0 = belum pernah).
     *  Ini BUKAN status login — aplikasi tidak tahu isi sesi WebView. */
    fun markOpened(context: Context, slot: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit()
            .putLong("last_opened_$slot", System.currentTimeMillis())
            // v0.18.5: hitungan buka untuk urutan Favorit.
            .putInt("open_count_$slot", prefs.getInt("open_count_$slot", 0) + 1)
            .apply()
    }

    /** v0.18.5: berapa kali slot dibuka dari dashboard/dock (0 = belum). */
    fun openCount(context: Context, slot: Int): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt("open_count_$slot", 0)

    fun lastOpened(context: Context, slot: Int): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong("last_opened_$slot", 0L)

    private fun killSpaceProcess(context: Context, slot: Int) {
        try {
            val target = "${context.packageName}:space$slot"
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            am.runningAppProcesses?.forEach { info ->
                if (info.processName == target) Process.killProcess(info.pid)
            }
        } catch (e: Exception) {
            // Proses sudah mati atau tidak bisa dimatikan — lanjut hapus folder.
        }
    }

    fun normalizeUrl(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return DEFAULT_HOME_URL
        if (t.startsWith("http://") || t.startsWith("https://")) return t
        return "https://$t"
    }
}

