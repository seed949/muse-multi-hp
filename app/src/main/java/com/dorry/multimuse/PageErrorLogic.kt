package com.dorry.multimuse

/**
 * v0.19.5: halaman error slot, logika murni.
 *
 * Tangkapan layar Zeed 30 Des 2026: slot pearl menampilkan
 * "Ada masalah" + tombol "Coba lagi" di atas latar tema.
 * Teks itu BUKAN dari aplikasi ini (tidak ada di kode) — itu
 * layar error bawaan aplikasi web muse.ai sendiri: halamannya
 * termuat dan JS-nya jalan (lapisan warna tema terpasang),
 * lalu aplikasi web-nya gagal mengambil data (sesi/API) atau
 * bundle JS dari cache sudah basi sesudah muse.ai berubah.
 *
 * Yang cacat di sisi aplikasi dan dibenarkan versi ini:
 * - error jaringan bingkai utama tidak ditangani sama sekali
 *   (halaman error mentah WebView, tanpa jalan pulih);
 * - tidak ada jalan membersihkan cache slot tanpa menghapus
 *   login, padahal itu obat bundle basi;
 * - cookie sesi tidak di-flush saat slot ditinggalkan, jadi
 *   rotasi cookie terakhir bisa hilang bila proses dimatikan
 *   sistem (bukan jalur tidur yang memang flush);
 * - user-agent masih membawa penanda "; wv" WebView yang
 *   ditolak sebagian alur login Google.
 */
object PageErrorLogic {

    /** Kode error WebViewClient yang berarti koneksi, bukan isi. */
    fun isConnectionError(errorCode: Int): Boolean = when (errorCode) {
        // ERROR_HOST_LOOKUP, ERROR_CONNECT, ERROR_TIMEOUT,
        // ERROR_IO, ERROR_UNKNOWN, ERROR_PROXY_AUTHENTICATION
        -2, -6, -8, -11, -1, -5 -> true
        else -> false
    }

    /** Pesan manusia untuk error bingkai utama. */
    fun messageFor(errorCode: Int, slotName: String): String = when {
        isConnectionError(errorCode) ->
            "Slot $slotName tidak bisa menjangkau muse.ai.\n" +
                "Periksa koneksi (Wi-Fi/data, mode pesawat, VPN/proxy slot ini), " +
                "lalu muat ulang. Login kamu tidak hilang."
        // ERROR_FAILED_SSL_HANDSHAKE / ERROR_BAD_URL / lainnya
        else ->
            "Halaman di slot $slotName gagal dimuat.\n" +
                "Muat ulang untuk lanjut. Login kamu tidak hilang."
    }

    /**
     * Layar error bawaan muse.ai dikenali dari teks halaman yang
     * sangat pendek berisi pasangan judul+tombol error-nya
     * (Indonesia/Inggris). Syarat pendek mencegah salah kenali
     * percakapan yang sekadar menyebut frasa itu.
     */
    fun isMuseErrorPage(bodyText: String?): Boolean =
        isMuseErrorPage(bodyText, hasChatInput = false)

    /**
     * v0.19.10: teks halaman error bisa lebih panjang dari 300
     * (navigasi/sidebar ikut terbaca innerText) sehingga dialog
     * diagnosis tidak pernah tampil ke Zeed. Syarat pengganti yang
     * lebih kuat: frasa error ada DAN kotak chat tidak ada —
     * percakapan sehat yang menyebut frasa itu selalu punya kotak
     * chat, layar error tidak.
     */
    fun isMuseErrorPage(bodyText: String?, hasChatInput: Boolean): Boolean {
        val t = bodyText?.replace(Regex("\\s+"), " ")?.trim()?.lowercase()
            ?: return false
        if (t.isEmpty() || hasChatInput) return false
        if (t.length > 2000) return false
        val id = t.contains("ada masalah") && t.contains("coba lagi")
        val en = t.contains("something went wrong") &&
            (t.contains("try again") || t.contains("retry"))
        return id || en
    }

    /**
     * Error SSL hanya menutupi layar bila yang rusak halaman
     * utamanya sendiri. Sertifikat gambar/subresource yang rusak
     * tetap dibatalkan, tapi tidak boleh menyembunyikan halaman
     * sehat di belakang layar error.
     */
    fun isMainFrameSsl(errorUrl: String?, pageUrl: String?): Boolean =
        pageUrl.isNullOrEmpty() || errorUrl == pageUrl

    /**
     * Layar error slot dibersihkan bila halaman lain selesai
     * dimuat dengan sukses. URL yang sama dengan yang error
     * tidak membersihkan: itu halaman error internal WebView
     * untuk kegagalan yang sama.
     */
    fun shouldClearErrorView(finishedUrl: String?, errorUrl: String?): Boolean =
        !finishedUrl.isNullOrEmpty() && finishedUrl != errorUrl &&
            (finishedUrl.startsWith("https://") ||
                finishedUrl.startsWith("http://"))

    /** Buang penanda WebView "; wv" dari user-agent bawaan. */
    fun cleanUserAgent(ua: String?): String? {
        if (ua.isNullOrBlank()) return ua
        return ua.replace("; wv)", ")").replace("; wv;", ";")
    }
}
