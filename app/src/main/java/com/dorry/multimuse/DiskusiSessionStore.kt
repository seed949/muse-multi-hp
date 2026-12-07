package com.dorry.multimuse

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * Status login Diskusi + URL percakapan tiap worker + migrasi v0.11.1.
 *
 * Disimpan di SATU file JSON (diskusi_session.json di filesDir), tulis
 * atomik (file .tmp lalu rename) — pola yang sama seperti
 * DiskusiPanelNames / LockStore.
 *
 * Isi:
 * - museLoggedIn / claudeLoggedIn: hasil probe login terakhir (bukan
 *   bukti mutlak — probe ulang selalu dilakukan saat ruangan dibuka).
 * - lastCheckedMs per layanan: kapan probe terakhir berhasil.
 * - workerUrls: URL percakapan tiap worker (0..5), supaya buka ulang
 *   ruangan kembali ke percakapan yang sama.
 * - v012Migrated: flag migrasi sekali saja (lihat migrateFromV011).
 *
 * Dipakai MainActivity (status login di dashboard — TANPA WebView) dan
 * DiskusiActivity / DiskusiWorkerPool (URL awal worker).
 *
 * KEAMANAN: file ini TIDAK menyimpan cookie / token / kata sandi —
 * hanya flag boolean + URL percakapan. Sesi login tinggal di folder
 * data WebView proses utama (app_webview).
 */
object DiskusiSessionStore {

    private const val FILE_NAME = "diskusi_session.json"

    const val SERVICE_MUSE = "muse"
    const val SERVICE_CLAUDE = "claude"

    /** Layanan untuk worker [index]: 0..4 = Muse, 5 = Claude. */
    fun serviceFor(index: Int): String =
        if (index in 0..4) SERVICE_MUSE else SERVICE_CLAUDE

    /** True kalau layanan ini terakhir kali terdeteksi login. */
    fun isLoggedIn(context: Context, service: String): Boolean =
        load(context).optBoolean("${service}LoggedIn", false)

    fun setLoggedIn(context: Context, service: String, loggedIn: Boolean) {
        try {
            val current = load(context)
            current.put("${service}LoggedIn", loggedIn)
            if (loggedIn) current.put("${service}LastCheckedMs", System.currentTimeMillis())
            save(context, current)
        } catch (e: Exception) {
            // Status login gagal disimpan — probe ulang nanti yang bicara.
        }
    }

    /** Kapan probe login terakhir untuk layanan ini (ms, 0 = belum pernah). */
    fun lastCheckedMs(context: Context, service: String): Long =
        load(context).optLong("${service}LastCheckedMs", 0L)

    /** URL percakapan tersimpan worker [index], atau null. */
    fun workerUrl(context: Context, index: Int): String? {
        val url = load(context).optJSONObject("workerUrls")
            ?.optString(index.toString(), "")?.trim()
        return if (url.isNullOrBlank()) null else url
    }

    fun setWorkerUrl(context: Context, index: Int, url: String) {
        try {
            val current = load(context)
            val urls = current.optJSONObject("workerUrls") ?: JSONObject()
            urls.put(index.toString(), url)
            current.put("workerUrls", urls)
            save(context, current)
        } catch (e: Exception) {
            // URL gagal disimpan — worker kembali ke halaman utama.
        }
    }

    /** Migrasi sekali saja dari v0.11.1: hapus 6 folder data WebView
     *  panel lama (app_webview_spaceDiskusiMuse1..5 +
     *  app_webview_spaceDiskusiClaude) yang tidak lagi dipakai v0.12.0.
     *
     *  NAMA EKSPLISIT — JANGAN pola glob, JANGAN sentuh
     *  app_webview_space1..7 (login Space 1–7) atau app_webview default
     *  (folder bersama Diskusi v0.12.0). Setelah migrasi, Seed login
     *  ulang Diskusi 1x Muse + 1x Claude; login Space TIDAK perlu diulang.
     *
     *  Idempotent: flag v012Migrated mencegah penghapusan berulang.
     *  Mengembalikan true kalau migrasi (baru saja) dijalankan. */
    fun migrateFromV011(context: Context): Boolean {
        return try {
            val current = load(context)
            if (current.optBoolean("v012Migrated", false)) return false
            val legacyDirs = listOf(
                "app_webview_spaceDiskusiMuse1",
                "app_webview_spaceDiskusiMuse2",
                "app_webview_spaceDiskusiMuse3",
                "app_webview_spaceDiskusiMuse4",
                "app_webview_spaceDiskusiMuse5",
                "app_webview_spaceDiskusiClaude",
            )
            for (name in legacyDirs) {
                val dir = File(context.dataDir, name)
                if (dir.exists()) dir.deleteRecursively()
            }
            current.put("v012Migrated", true)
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
