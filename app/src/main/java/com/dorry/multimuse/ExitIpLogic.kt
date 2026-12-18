package com.dorry.multimuse

/**
 * Logika murni IP keluar tes proxy (v0.15.1) — tanpa jaringan/Android,
 * supaya bisa diuji unit. Jaringannya ada di ProxyTester.
 */
object ExitIpLogic {

    private val IPV4 = Regex("""\b(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})\b""")
    private val IPV6 = Regex("""[0-9a-fA-F]{0,4}(?::[0-9a-fA-F]{0,4}){2,7}""")

    /** Ambil alamat IP pertama yang sah dari badan jawaban layanan echo. */
    fun extractIp(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        // Hanya badan jawaban, bukan header HTTP (header bisa berisi angka
        // yang mirip IP, mis. versi HTTP).
        val body = raw.substringAfter("\r\n\r\n", raw).trim()
        for (m in IPV4.findAll(body)) {
            if (m.groupValues.drop(1).all { it.toInt() in 0..255 }) return m.value
        }
        return IPV6.findAll(body).map { it.value.trim(':') }
            .firstOrNull { it.contains("::") || it.count { c -> c == ':' } >= 3 }
    }

    /** Pesan hasil tes proxy. IP tidak terdeteksi bukan kegagalan. */
    fun message(ms: Long, maskedProxy: String, exitIp: String?): String {
        val ipPart = if (exitIp.isNullOrBlank()) {
            "IP keluar tidak terdeteksi"
        } else {
            "IP keluar: $exitIp"
        }
        return "Proxy jalan (${ms} ms) — $ipPart — $maskedProxy"
    }
}
