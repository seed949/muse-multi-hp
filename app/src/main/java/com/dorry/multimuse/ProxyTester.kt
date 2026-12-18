package com.dorry.multimuse

import android.util.Base64
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocketFactory

/**
 * Tes proxy (fitur 1): coba jalur proxy ke muse.ai:443 dan laporkan
 * berhasil/gagal + waktu. Jalan di thread latar dari dashboard.
 * Tidak mengirim data akun apa pun — hanya jabat tangan koneksi.
 *
 * v0.15.1: setelah CONNECT berhasil, ambil IP keluar lewat proxy yang
 * sama dari layanan echo IP (api.ipify.org) supaya Seed bisa melihat
 * IP-nya berubah. Gagal ambil IP tidak menggagalkan tes.
 */
object ProxyTester {

    data class Result(val ok: Boolean, val message: String)

    private const val ECHO_HOST = "api.ipify.org"

    fun test(proxy: ProxyConf): Result {
        val start = System.currentTimeMillis()
        return try {
            if (proxy.scheme.startsWith("socks")) testSocks(proxy) else testHttpConnect(proxy)
            val ms = System.currentTimeMillis() - start
            val exitIp = try {
                fetchExitIp(proxy)
            } catch (e: Exception) {
                null
            }
            Result(true, ExitIpLogic.message(ms, ProxyLogic.masked(proxy), exitIp))
        } catch (e: Exception) {
            Result(false, "Proxy tidak jalan: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** Buka soket ke proxy lalu CONNECT ke host:port. Pemanggil menutup. */
    private fun connectTunnel(proxy: ProxyConf, host: String, port: Int): Socket {
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(proxy.host, proxy.port), 10_000)
            socket.soTimeout = 10_000
            val sb = StringBuilder()
            sb.append("CONNECT $host:$port HTTP/1.1\r\nHost: $host:$port\r\n")
            if (!proxy.username.isNullOrEmpty()) {
                val cred = "${proxy.username}:${proxy.password.orEmpty()}"
                val b64 = Base64.encodeToString(cred.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                sb.append("Proxy-Authorization: Basic $b64\r\n")
            }
            sb.append("\r\n")
            socket.getOutputStream().apply {
                write(sb.toString().toByteArray(Charsets.UTF_8))
                flush()
            }
            // Baca header jawaban proxy sampai baris kosong, byte-per-byte
            // supaya tidak ada byte TLS yang ikut tertelan buffer pembaca.
            val status = readHeaderBlock(socket)
            val firstLine = status.lineSequence().firstOrNull().orEmpty()
            if (!firstLine.contains(" 200")) throw Exception("proxy menjawab: $firstLine")
            return socket
        } catch (e: Exception) {
            try { socket.close() } catch (_: Exception) { }
            throw e
        }
    }

    private fun readHeaderBlock(socket: Socket): String {
        val input = socket.getInputStream()
        val buf = StringBuilder()
        while (buf.length < 8192) {
            val b = input.read()
            if (b < 0) break
            buf.append(b.toChar())
            if (buf.endsWith("\r\n\r\n") || buf.endsWith("\n\n")) break
        }
        if (buf.isEmpty()) throw Exception("proxy tidak menjawab")
        return buf.toString()
    }

    private fun testHttpConnect(proxy: ProxyConf) {
        connectTunnel(proxy, "muse.ai", 443).use { }
    }

    private fun testSocks(proxy: ProxyConf) {
        val javaProxy = Proxy(
            Proxy.Type.SOCKS,
            InetSocketAddress(proxy.host, proxy.port),
        )
        val conn = URL("https://muse.ai/").openConnection(javaProxy) as HttpsURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.requestMethod = "HEAD"
        conn.instanceFollowRedirects = false
        val code = conn.responseCode
        conn.disconnect()
        if (code <= 0) throw Exception("tidak ada jawaban dari muse.ai")
    }

    /** IP keluar lewat proxy yang sama; null kalau tidak terdeteksi. */
    private fun fetchExitIp(proxy: ProxyConf): String? {
        return if (proxy.scheme.startsWith("socks")) {
            val javaProxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress(proxy.host, proxy.port))
            val conn = URL("https://$ECHO_HOST/").openConnection(javaProxy) as HttpsURLConnection
            conn.connectTimeout = 8_000
            conn.readTimeout = 8_000
            try {
                if (conn.responseCode != 200) return null
                val body = BufferedReader(InputStreamReader(conn.inputStream)).readText()
                ExitIpLogic.extractIp(body)
            } finally {
                conn.disconnect()
            }
        } else {
            connectTunnel(proxy, ECHO_HOST, 443).use { tunnel ->
                val tls = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                    .createSocket(tunnel, ECHO_HOST, 443, true)
                tls.soTimeout = 8_000
                tls.use { ssl ->
                    ssl.getOutputStream().apply {
                        write(
                            ("GET / HTTP/1.1\r\nHost: $ECHO_HOST\r\n" +
                                "Connection: close\r\n\r\n").toByteArray(Charsets.UTF_8),
                        )
                        flush()
                    }
                    val raw = ssl.getInputStream().readBytes().toString(Charsets.UTF_8)
                    val first = raw.lineSequence().firstOrNull().orEmpty()
                    if (!first.contains(" 200")) null else ExitIpLogic.extractIp(raw)
                }
            }
        }
    }
}
