package com.dorry.multimuse

import java.net.URL

/**
 * Logika murni perbaikan unduhan v0.16.1 — tanpa Android UI, teruji unit.
 * Lihat DESAIN-V0161.md untuk root cause dua bug laporan Seed.
 */

/**
 * Satu sesi unduhan bergenerasi. Batal menyelesaikan sesi SAAT ITU JUGA
 * (bar disembunyikan UI tanpa menunggu thread unduhan), dan callback
 * kemajuan/penyelesaian dari generasi lama diabaikan — bar tidak bisa
 * hidup lagi oleh antrean UI yang terlambat.
 */
class DownloadSession {
    private var generation = 0
    private var activeGeneration = 0
    private var cancelledGeneration = 0

    @Synchronized
    fun begin(): Int {
        generation += 1
        activeGeneration = generation
        return generation
    }

    /** Batalkan sesi aktif. Mengembalikan generasi yang dibatalkan (0 = tidak ada). */
    @Synchronized
    fun cancel(): Int {
        if (activeGeneration == 0) return 0
        cancelledGeneration = activeGeneration
        val gen = activeGeneration
        activeGeneration = 0
        return gen
    }

    /** Selesaikan sesi (sukses/gagal). False kalau sudah selesai/dibatalkan. */
    @Synchronized
    fun finish(gen: Int): Boolean {
        if (gen == 0 || gen != activeGeneration) return false
        activeGeneration = 0
        return true
    }

    @Synchronized
    fun isActive(gen: Int): Boolean = gen != 0 && gen == activeGeneration

    @Synchronized
    fun wasCancelled(gen: Int): Boolean = gen != 0 && gen == cancelledGeneration

    /** Bar hanya boleh tampil untuk generasi yang masih aktif. */
    @Synchronized
    fun shouldShow(gen: Int): Boolean = isActive(gen)

    @Synchronized
    fun hasActive(): Boolean = activeGeneration != 0
}

object DownloadFix {
    const val CANCELLED_MESSAGE = "unduhan dibatalkan"

    /** Ukuran potongan blob dari halaman ke jembatan (byte mentah). */
    const val BLOB_CHUNK_BYTES = 256 * 1024

    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

    fun isRedirect(code: Int): Boolean = code in REDIRECT_CODES

    /** Cookie sesi slot hanya diteruskan ke host yang sama saat redirect. */
    fun keepCookie(fromUrl: String, toUrl: String): Boolean = try {
        val from = URL(fromUrl).host.lowercase()
        val to = URL(toUrl).host.lowercase()
        from.isNotEmpty() && from == to
    } catch (e: Exception) {
        false
    }

    /** Playlist streaming bukan file utuh — tidak bisa diunduh biasa. */
    fun isStreamingUrl(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return path.endsWith(".m3u8") || path.endsWith(".mpd")
    }

    fun streamingMessage(): String =
        "video ini streaming, tidak bisa diunduh sebagai file. " +
            "Coba tombol unduh resmi di halamannya kalau ada."

    /**
     * Satu percobaan ulang hanya untuk kegagalan sementara (jaringan
     * tersendat saat video diputar, server 5xx). Bukan untuk 4xx,
     * bukan setelah Batal, bukan berkali-kali.
     */
    fun shouldRetry(httpCode: Int?, cancelled: Boolean, attempt: Int): Boolean {
        if (cancelled || attempt >= 1) return false
        return httpCode == null || httpCode in 500..599
    }

    /**
     * Pesan gagal menyebut kode HTTP persisnya (v0.16.2) supaya
     * kegagalan berikutnya bisa didiagnosis dari screenshot Seed —
     * "jaringan tersendat" saja menyembunyikan sebab asli.
     */
    fun friendlyError(httpCode: Int?): String = when (httpCode) {
        null -> "jaringan tersendat, coba lagi sebentar"
        401, 403 -> "server menolak unduhan ini (HTTP $httpCode), coba buka lagi tautannya lalu unduh ulang"
        404, 410 -> "file tidak ditemukan di server (HTTP $httpCode), tautannya mungkin sudah kedaluwarsa"
        407 -> "proxy slot ini menolak login (HTTP 407), cek alamat dan sandi proxy-nya"
        in 500..599 -> "server sedang bermasalah (HTTP $httpCode), coba lagi nanti"
        else -> "server menjawab HTTP $httpCode"
    }

    /** Sebab persis dari exception jaringan, Bahasa Indonesia sederhana. */
    fun errorForException(e: Exception): String {
        val kind = e.javaClass.simpleName
        val base = when (e) {
            is java.net.SocketTimeoutException ->
                "koneksi ke server habis waktu, jaringan lambat atau server tidak menjawab"
            is java.net.UnknownHostException ->
                "tidak bisa menghubungi server, cek koneksi internet"
            is javax.net.ssl.SSLException ->
                "koneksi aman (SSL) ke server gagal"
            is java.net.ConnectException ->
                "tidak bisa tersambung ke server"
            is java.net.SocketException ->
                "koneksi terputus di tengah unduhan"
            else -> "jaringan tersendat, coba lagi sebentar"
        }
        return "$base ($kind)"
    }

    /** Error dari halaman (JS) diteruskan apa adanya tapi dibersihkan. */
    fun pageErrorMessage(raw: String): String {
        val clean = raw.replace(Regex("\\s+"), " ").trim().take(160)
        return if (clean.isEmpty()) {
            "halaman gagal menyerahkan file-nya"
        } else {
            "halaman gagal menyerahkan file-nya: $clean"
        }
    }

    /**
     * Header Proxy-Authorization manual hanya untuk URL http.
     * Untuk https, HttpURLConnection membuka CONNECT ke proxy dan
     * Authenticator yang menjawab tantangan 407 di sana; header manual
     * justru terkirim ke server tujuan di dalam TLS (bocor + bisa
     * ditolak server). SOCKS tidak memakai header ini sama sekali.
     */
    fun proxyAuthHeaderNeeded(proxyScheme: String, url: String): Boolean =
        !proxyScheme.startsWith("socks") && url.startsWith("http://", ignoreCase = true)

    /** Header Range untuk melanjutkan unduhan yang sudah sebagian. */
    fun rangeHeader(bytesDone: Long): String? =
        if (bytesDone > 0) "bytes=$bytesDone-" else null

    /** Awal rentang dari header Content-Range, null kalau tidak terbaca. */
    fun contentRangeStart(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val match = Regex("bytes\\s+(\\d+)-").find(header) ?: return null
        return match.groupValues[1].toLongOrNull()
    }

    /**
     * Keputusan saat server menjawab permintaan Range:
     * 206 dengan awal persis di byte kita -> sambung (APPEND);
     * 200/416/range meleset -> tulis ulang dari awal (RESTART);
     * kode lain -> gagal (FAIL).
     */
    fun resumeAction(httpCode: Int, bytesDone: Long, contentRange: String?): ResumeAction = when {
        httpCode == 206 && bytesDone > 0 ->
            if (contentRangeStart(contentRange) == bytesDone) ResumeAction.APPEND
            else ResumeAction.RESTART
        httpCode == 416 && bytesDone > 0 -> ResumeAction.RESTART
        // 200 padahal kita minta Range: server kirim dari awal lagi.
        httpCode == 200 && bytesDone > 0 -> ResumeAction.RESTART
        httpCode in 200..299 -> ResumeAction.APPEND
        else -> ResumeAction.FAIL
    }

    fun chunkCount(totalBytes: Long): Long =
        if (totalBytes <= 0) 0 else (totalBytes + BLOB_CHUNK_BYTES - 1) / BLOB_CHUNK_BYTES

    /** Persen 0..100, atau -1 kalau total tidak diketahui. */
    fun percentOf(done: Long, total: Long): Int =
        if (total <= 0) -1 else ((done * 100) / total).toInt().coerceIn(0, 100)

    fun percentOfOrNull(done: Long, total: Long): Int? =
        if (done < 0) null else percentOf(done, total)
}

/**
 * Penjaga unduhan berulang (v0.16.9, laporan Seed: keluar slot lalu
 * masuk lagi memicu unduhan yang sama).
 *
 * Akar masalah: klik tautan unduh membuat WebView menavigasi ke URL
 * file; doUpdateVisitedHistory menyimpan URL itu sebagai "halaman
 * terakhir" slot. Saat slot dibuka lagi (proses dibuat ulang),
 * halaman terakhir dimuat — URL file — dan DownloadListener terpicu
 * lagi tanpa klik baru.
 *
 * Perbaikan: URL unduhan tidak pernah diingat sebagai halaman
 * terakhir, halaman terakhir yang terlanjur berupa URL unduhan
 * diganti home saat slot dibuka, dan unduhan sama dalam jendela
 * singkat ditolak (klik ganda / pemicuan ulang), tapi unduh ulang
 * sengaja setelah jeda wajar tetap boleh.
 */
object DownloadGuard {
    private val fileExtensions = setOf(
        "apk", "zip", "rar", "7z", "tar", "gz", "pdf", "mp4", "mov",
        "mkv", "webm", "mp3", "wav", "ogg", "png", "jpg", "jpeg",
        "gif", "webp", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
        "txt", "csv", "json", "bin", "exe", "dmg",
    )

    /** URL ini file unduhan, bukan halaman yang layak diingat/dibuka ulang. */
    fun isLikelyDownloadUrl(url: String?): Boolean {
        val u = url?.trim()?.lowercase() ?: return false
        if (u.isEmpty()) return false
        if (u.startsWith("blob:") || u.startsWith("data:")) return true
        val path = u.substringBefore('?').substringBefore('#')
        if (path.contains("/download")) return true
        val ext = path.substringAfterLast('.', "")
        return ext in fileExtensions
    }

    /** Halaman terakhir hanya diingat bila bukan URL unduhan. */
    fun shouldRememberAsLastPage(url: String?): Boolean =
        !url.isNullOrBlank() &&
            (url.startsWith("http://") || url.startsWith("https://")) &&
            !isLikelyDownloadUrl(url)
}

/** Tolak unduhan kunci sama yang terpicu ulang dalam jendela singkat. */
class RecentDownloads(private val windowMs: Long = 15_000L) {
    private val lastStartByKey = mutableMapOf<String, Long>()

    @Synchronized
    fun shouldStart(key: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val last = lastStartByKey[key]
        if (last != null && nowMs - last in 0 until windowMs) return false
        lastStartByKey[key] = nowMs
        // Buang catatan lama supaya peta tidak tumbuh terus.
        lastStartByKey.entries.removeAll { nowMs - it.value >= windowMs }
        lastStartByKey[key] = nowMs
        return true
    }
}

/** Kegagalan unduhan dengan kode HTTP bila ada (untuk keputusan retry). */
class DownloadException(message: String, val httpCode: Int? = null) : Exception(message)

/** Keputusan menyambung unduhan sebagian (lihat DownloadFix.resumeAction). */
enum class ResumeAction { APPEND, RESTART, FAIL }

/**
 * Skrip JS unduhan blob (v0.16.2) — murni string, teruji unit.
 *
 * Root cause kegagalan lampiran video muse.ai di v0.16.1:
 * 1. JS lama memuat SELURUH blob ke memori (`b.arrayBuffer()` utuh,
 *    ditambah `r.blob()`), lalu membangun string per karakter —
 *    video 51 detik cukup besar untuk membuat renderer WebView
 *    kehabisan memori / JS gagal, dan kegagalannya dilaporkan
 *    sebagai "jaringan tersendat".
 * 2. Halaman lazim mencabut blob URL (revokeObjectURL) segera
 *    setelah klik unduh; fetch(blob:) kita yang datang belakangan
 *    lalu gagal karena URL-nya sudah tidak ada.
 *
 * Perbaikan: hook dipasang tiap halaman selesai dimuat — setiap
 * createObjectURL dicatat Blob-nya di registry dan revoke ditunda,
 * jadi blob tetap bisa dibaca walau halaman sudah mencabut URL-nya.
 * Pembacaan per potongan Blob.slice().arrayBuffer() (memori tetap
 * sebesar satu potongan), bukan file utuh.
 */
object DownloadJs {

    /** Pasang hook registry blob. Aman dipanggil berkali-kali. */
    fun hookScript(): String =
        "(function(){if(window.__seedDownloadHook)return;window.__seedDownloadHook=1;" +
            "window.__seedBlobs={};" +
            "var create=URL.createObjectURL.bind(URL);" +
            "var revoke=URL.revokeObjectURL.bind(URL);" +
            "URL.createObjectURL=function(o){var u=create(o);" +
            "try{if(o&&o.size!==undefined){window.__seedBlobs[u]=o;" +
            "var keys=Object.keys(window.__seedBlobs);" +
            "while(keys.length>8){var k=keys.shift();delete window.__seedBlobs[k];}}}" +
            "catch(e){}return u;};" +
            "URL.revokeObjectURL=function(u){" +
            "setTimeout(function(){try{revoke(u);}catch(e){}" +
            "delete window.__seedBlobs[u];},120000);};})()"

    /** Baca blob (registry dulu, fetch cadangan) per potongan ke jembatan. */
    /** Kutip string untuk JS tanpa org.json (logika murni, teruji unit). */
    fun jsQuote(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '<' -> sb.append("\\u003c")
                else -> if (c < ' ') sb.append("\\u%04x".format(c.code)) else sb.append(c)
            }
        }
        return sb.append('"').toString()
    }

    fun blobDownloadScript(url: String, fileName: String, mimeType: String, chunkBytes: Int): String {
        val q = { s: String -> jsQuote(s) }
        return "(async function(){try{" +
            "var url=" + q(url) + ";" +
            "var name=" + q(fileName) + ";" +
            "var mime=" + q(mimeType) + ";" +
            "var b=(window.__seedBlobs&&window.__seedBlobs[url])||null;" +
            "if(!b){var r=await fetch(url);b=await r.blob();}" +
            "if(!mime)mime=b.type;" +
            "if(!SeedDownload.beginBlob(name,mime,b.size))return;" +
            "for(var i=0;i<b.size;i+=" + chunkBytes + "){" +
            "var part=new Uint8Array(await b.slice(i,Math.min(i+" + chunkBytes + ",b.size)).arrayBuffer());" +
            "var s='';for(var j=0;j<part.length;j+=8192){" +
            "s+=String.fromCharCode.apply(null,part.subarray(j,Math.min(j+8192,part.length)));}" +
            "if(!SeedDownload.blobChunk(name,btoa(s)))return;}" +
            "SeedDownload.endBlob(name,mime);" +
            "}catch(e){SeedDownload.failed(String(e&&e.message?e.message:e))}})()"
    }
}
