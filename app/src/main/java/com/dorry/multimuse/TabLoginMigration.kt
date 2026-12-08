package com.dorry.multimuse

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Migrasi login sekali saja dari v0.12.x (layar grup) kembali ke tab v0.13.0.
 *
 * Masalah: v0.12.0 menghapus folder data WebView keenam panel tab
 * (app_webview_spaceDiskusiMuse1..5 + app_webview_spaceDiskusiClaude) lewat
 * DiskusiSessionStore.migrateFromV011, lalu memindahkan login ke folder
 * bersama default (app_webview). Kalau v0.13.0 langsung kembali ke tab
 * tanpa migrasi, keenam panel mulai kosong dan Seed harus login ulang.
 *
 * Solusi (best-effort, aman): SEKALI saja, salin folder default
 * app_webview ke tiap folder panel yang belum ada — SEBELUM WebView
 * mana pun dibuat (dipanggil dari MainActivity.onCreate; dashboard
 * tidak pernah membuat WebView, dan panel baru jalan setelah onCreate
 * selesai). Tiap panel jadi mewarisi login yang sama (1x Muse +
 * 1x Claude kalau sudah login), lalu berjalan terisolasi seperti
 * v0.11.1 — cookie/localStorage tiap panel tidak lagi berbagi.
 *
 * Keamanan salinan:
 * - TIDAK PERNAH menghapus folder panel atau folder bersama. Salinan
 *   dibuat ke folder sementara unik (*.tmp-<waktu>) lalu dipindah
 *   (rename) ke nama final; kalau rename gagal, folder sementara
 *   dibiarkan (tidak dipakai siapa pun) — tidak ada data yang hilang.
 * - File kunci (lock) dan cache yang bisa dibuat ulang TIDAK disalin:
 *   webview_data.lock, LOCK, LOG/LOG.old (LevelDB), GPUCache,
 *   ShaderCache, Code Cache, Crashpad. Cookie, Local Storage, dan
 *   IndexedDB (tempat sesi login tersimpan) ikut disalin.
 * - Kalau folder bersama tidak ada, atau salinan gagal di tengah jalan,
 *   migrasi berhenti dengan tenang — panel yang belum tersalin tinggal
 *   login ulang manual seperti biasa. Flag tetap ditandai selesai supaya
 *   tidak mencoba berulang kali.
 * - Flag sekali-jalan disimpan di SharedPreferences "tab_login_migration"
 *   (bukan file JSON Diskusi — file itu ikut terhapus bersama v0.12.0).
 */
object TabLoginMigration {

    private const val PREFS = "tab_login_migration"
    private const val KEY_DONE = "v013_done"

    /** Folder data WebView keenam panel tab (suffix proses :spaceDiskusi*). */
    private val PANEL_DIRS = listOf(
        "app_webview_spaceDiskusiMuse1",
        "app_webview_spaceDiskusiMuse2",
        "app_webview_spaceDiskusiMuse3",
        "app_webview_spaceDiskusiMuse4",
        "app_webview_spaceDiskusiMuse5",
        "app_webview_spaceDiskusiClaude",
    )

    /** Nama file/dir yang dilewati saat menyalin (kunci + cache). */
    private val SKIP_NAMES = setOf(
        "webview_data.lock", "LOCK", "LOG", "LOG.old",
        "GPUCache", "ShaderCache", "Code Cache", "Crashpad",
    )

    /**
     * Jalankan migrasi sekali saja. Mengembalikan true kalau ada panel
     * yang berhasil disalinkan (login diwarisi), false kalau tidak ada
     * yang perlu/tidak bisa dimigrasikan.
     */
    fun migrateFromV012(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_DONE, false)) return false
        var anyCopied = false
        try {
            val src = File(context.dataDir, "app_webview")
            if (!src.isDirectory) {
                prefs.edit().putBoolean(KEY_DONE, true).apply()
                return false
            }
            for (name in PANEL_DIRS) {
                val dst = File(context.dataDir, name)
                if (dst.exists()) continue // Panel sudah punya data — jangan timpa.
                val tmp = File(context.dataDir, "$name.tmp-${System.currentTimeMillis()}")
                copyDirFiltered(src, tmp)
                // Pindah atomis ke nama final; kalau gagal, tmp dibiarkan
                // (tidak dipakai) dan panel itu tinggal login ulang.
                if (tmp.renameTo(dst)) anyCopied = true
            }
        } catch (e: Exception) {
            // Gagal di tengah jalan: panel yang sudah tersalin tetap
            // terwarisi loginnya; yang belum tinggal login ulang manual.
        }
        prefs.edit().putBoolean(KEY_DONE, true).apply()
        return anyCopied
    }

    private fun copyDirFiltered(src: File, dst: File) {
        if (src.name in SKIP_NAMES) return
        if (src.isDirectory) {
            if (!dst.mkdirs() && !dst.isDirectory) {
                throw IllegalStateException("tidak bisa membuat folder ${dst.path}")
            }
            val children = src.listFiles() ?: return
            for (child in children) {
                copyDirFiltered(child, File(dst, child.name))
            }
        } else if (src.isFile) {
            FileInputStream(src).use { input ->
                FileOutputStream(dst).use { output ->
                    val buf = ByteArray(8192)
                    var n: Int
                    while (input.read(buf).also { n = it } >= 0) {
                        output.write(buf, 0, n)
                    }
                }
            }
        }
        // Selain file dan folder (mis. symlink) dilewati diam-diam.
    }
}
