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

    fun friendlyError(httpCode: Int?): String = when (httpCode) {
        null -> "jaringan tersendat, coba lagi sebentar"
        401, 403 -> "server menolak unduhan ini, coba buka lagi tautannya lalu unduh ulang"
        404, 410 -> "file tidak ditemukan di server, tautannya mungkin sudah kedaluwarsa"
        in 500..599 -> "server sedang bermasalah, coba lagi nanti"
        else -> "server menjawab $httpCode"
    }

    fun chunkCount(totalBytes: Long): Long =
        if (totalBytes <= 0) 0 else (totalBytes + BLOB_CHUNK_BYTES - 1) / BLOB_CHUNK_BYTES

    /** Persen 0..100, atau -1 kalau total tidak diketahui. */
    fun percentOf(done: Long, total: Long): Int =
        if (total <= 0) -1 else ((done * 100) / total).toInt().coerceIn(0, 100)

    fun percentOfOrNull(done: Long, total: Long): Int? =
        if (done < 0) null else percentOf(done, total)
}

/** Kegagalan unduhan dengan kode HTTP bila ada (untuk keputusan retry). */
class DownloadException(message: String, val httpCode: Int? = null) : Exception(message)
