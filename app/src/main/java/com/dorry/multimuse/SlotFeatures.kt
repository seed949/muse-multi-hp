package com.dorry.multimuse

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Logika murni 9 fitur v0.15 — tanpa Android UI, supaya bisa diuji unit.
 * Penyimpanan + tampilan ada di file lain; file ini hanya aturan mainnya.
 */

// ---------- 1. Proxy per slot ----------

data class ProxyConf(
    val scheme: String,
    val host: String,
    val port: Int,
    val username: String?,
    val password: String?,
)

object ProxyLogic {
    private val SCHEMES = setOf("http", "https", "socks5", "socks4", "socks")

    /** Terima "host:port", "http://host:port", "socks5://user:pass@host:port". */
    fun parse(raw: String): ProxyConf? {
        var t = raw.trim()
        if (t.isEmpty()) return null
        var scheme = "http"
        val schemeEnd = t.indexOf("://")
        if (schemeEnd >= 0) {
            scheme = t.substring(0, schemeEnd).lowercase()
            if (scheme !in SCHEMES) return null
            t = t.substring(schemeEnd + 3)
        }
        t = t.substringBefore("/")
        var username: String? = null
        var password: String? = null
        val at = t.lastIndexOf('@')
        if (at >= 0) {
            val cred = t.substring(0, at)
            t = t.substring(at + 1)
            val colon = cred.indexOf(':')
            if (colon >= 0) {
                username = decode(cred.substring(0, colon)).ifEmpty { null }
                password = decode(cred.substring(colon + 1)).ifEmpty { null }
            } else {
                username = decode(cred).ifEmpty { null }
            }
        }
        val colon = t.lastIndexOf(':')
        if (colon <= 0) return null
        val host = t.substring(0, colon).trim()
        val port = t.substring(colon + 1).toIntOrNull() ?: return null
        if (host.isEmpty() || host.any { it.isWhitespace() }) return null
        if (port !in 1..65535) return null
        return ProxyConf(scheme, host, port, username, password)
    }

    private fun decode(s: String): String =
        try { URLDecoder.decode(s, "UTF-8") } catch (e: Exception) { s }

    private fun encode(s: String): String =
        try { URLEncoder.encode(s, "UTF-8").replace("+", "%20") } catch (e: Exception) { s }

    /** URL aturan untuk ProxyController AndroidX (tanpa kredensial). */
    fun ruleUrl(p: ProxyConf): String {
        val scheme = if (p.scheme.startsWith("socks")) "socks" else p.scheme
        return "$scheme://${p.host}:${p.port}"
    }

    /** Tampilan aman: sandi tidak pernah ditampilkan. */
    fun masked(p: ProxyConf): String {
        val user = if (p.username.isNullOrEmpty()) "" else "${p.username}@"
        return "${p.scheme}://$user${p.host}:${p.port}"
    }

    fun serializeOrEmpty(p: ProxyConf?): String = p?.let { serialize(it) } ?: ""

    /** Bentuk simpan lengkap (hanya di dalam file terenkripsi / backup pilihan Seed). */
    fun serialize(p: ProxyConf): String {
        val cred = when {
            p.username.isNullOrEmpty() -> ""
            p.password.isNullOrEmpty() -> "${encode(p.username)}@"
            else -> "${encode(p.username)}:${encode(p.password)}@"
        }
        return "${p.scheme}://$cred${p.host}:${p.port}"
    }
}

// ---------- 2. Status login ----------

enum class LoginState { LOGGED_IN, LOGGED_OUT, UNKNOWN }

object LoginStatus {
    /** Nama cookie sesi muse.ai. Nilainya TIDAK pernah dibaca/disimpan. */
    const val SESSION_COOKIE = "hatch_sess"

    fun fromCookieHeader(header: String?): LoginState {
        if (header.isNullOrBlank()) return LoginState.UNKNOWN
        val names = header.split(';').map { it.substringBefore('=').trim() }
        return if (SESSION_COOKIE in names) LoginState.LOGGED_IN else LoginState.LOGGED_OUT
    }

    fun label(state: LoginState): String = when (state) {
        LoginState.LOGGED_IN -> "Sudah login"
        LoginState.LOGGED_OUT -> "Belum login"
        LoginState.UNKNOWN -> "Login belum dicek"
    }

    fun parseStored(raw: String?): LoginState = when (raw?.trim()) {
        "in" -> LoginState.LOGGED_IN
        "out" -> LoginState.LOGGED_OUT
        else -> LoginState.UNKNOWN
    }

    fun storedValue(state: LoginState): String = when (state) {
        LoginState.LOGGED_IN -> "in"
        LoginState.LOGGED_OUT -> "out"
        LoginState.UNKNOWN -> "unknown"
    }
}

// ---------- 3. Cari + urutan slot ----------

object SpaceSearch {
    fun matches(name: String, label: String, query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        return name.lowercase().contains(q) || label.lowercase().contains(q)
    }
}

object Reorder {
    fun <T> move(list: List<T>, from: Int, to: Int): List<T> {
        if (from !in list.indices || to !in list.indices || from == to) return list
        val out = list.toMutableList()
        val item = out.removeAt(from)
        out.add(to, item)
        return out
    }
}

// ---------- 5. Unduhan ----------

enum class DownloadKind { IMAGE, VIDEO, FILE }

object DownloadLogic {
    private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "avif")
    private val VIDEO_EXT = setOf("mp4", "webm", "mov", "mkv", "3gp", "m4v")

    fun kind(mimeType: String?, fileName: String): DownloadKind {
        val mime = mimeType?.lowercase().orEmpty()
        if (mime.startsWith("image/")) return DownloadKind.IMAGE
        if (mime.startsWith("video/")) return DownloadKind.VIDEO
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            in IMAGE_EXT -> DownloadKind.IMAGE
            in VIDEO_EXT -> DownloadKind.VIDEO
            else -> DownloadKind.FILE
        }
    }

    fun relativeFolder(kind: DownloadKind): String = when (kind) {
        DownloadKind.IMAGE -> "Pictures/MuseMulti"
        DownloadKind.VIDEO -> "Movies/MuseMulti"
        DownloadKind.FILE -> "Download/MuseMulti"
    }

    fun safeFileName(name: String): String {
        val clean = name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("\\s+"), " ")
        return clean.ifEmpty { "unduhan" }.take(120)
    }

    fun mimeFor(fileName: String, fallback: String?): String {
        if (!fallback.isNullOrBlank() && fallback != "application/octet-stream") return fallback
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "pdf" -> "application/pdf"
            "txt" -> "text/plain"
            "json" -> "application/json"
            "zip" -> "application/zip"
            else -> "application/octet-stream"
        }
    }
}

// ---------- 7. Tema nyambung ----------

object ThemeSync {
    /**
     * v0.18.7: file tema berisi "dark|id_tema" / "light|id_tema"
     * (terang/gelap yang benar-benar tampil di dashboard, termasuk
     * tema gelap seperti Hitam Emas). Format lama "dark" tetap terbaca.
     * Hanya tampil gelap yang membuat halaman Muse ikut gelap.
     */
    fun isDark(themeName: String?): Boolean =
        AppThemeLogic.parseFile(themeName).first

    fun palette(themeName: String?): AppPalette =
        AppThemeLogic.parseFile(themeName).second

    /** v0.18.8: warnai chat mengikuti tema (bawaan mati). */
    fun chatTint(themeName: String?): Boolean =
        AppThemeLogic.parseFileFull(themeName).chatTint

    /** v0.19.1: ukuran huruf chat (bawaan Besar). */
    fun chatFont(themeName: String?): ChatFontSize =
        AppThemeLogic.parseFileFull(themeName).chatFont
}
