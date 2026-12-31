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
 * Tes proxy (fitur 1): coba jalur proxy ke muse.ai dan laporkan
 * sebab persisnya. Jalan di thread latar dari dashboard. Tidak
 * mengirim data akun apa pun — GET tanpa cookie.
 *
 * v0.19.8: dulu tes hanya membuktikan CONNECT TCP ke muse.ai:443
 * (proxy menerima tunnel), padahal slot tetap "Ada masalah" —
 * muse.ai bisa menolak IP keluar proxy itu (403) walau tunnel
 * jalan. Sekarang tes juga: TLS + GET https://muse.ai/ lewat
 * proxy dan melaporkan status HTTP-nya, IP keluar, dan untuk
 * proxy berlogin jalur penerus lokal yang sama persis dengan
 * yang dipakai slot (ProxyForwarder), supaya yang dites adalah
 * mekanisme aslinya, bukan jalur lain.
 */
object ProxyTester {

    data class Result(val ok: Boolean, val message: String)

    private const val ECHO_HOST = "api.ipify.org"
    private const val MUSE_HOST = "muse.ai"

    fun test(proxy: ProxyConf): Result {
        val start = System.currentTimeMillis()
        return try {
            val museStatus: Int? = if (proxy.scheme.startsWith("socks")) {
                testSocks(proxy)
            } else {
                connectTunnel(proxy, MUSE_HOST, 443).use { tunnel ->
                    httpsGetStatus(tunnel, MUSE_HOST)
                }
            }
            val ms = System.currentTimeMillis() - start
            val exitIp = try {
                fetchExitIp(proxy)
            } catch (e: Exception) {
                null
            }
            val forwarderNote = if (proxy.username.isNullOrEmpty()) {
                ""
            } else {
                "\n" + testThroughForwarder(proxy)
            }
            val ok = museStatus != null && museStatus in 200..399
            Result(
                ok,
                ExitIpLogic.message(ms, ProxyLogic.masked(proxy), exitIp) +
                    "\n" + ProxyDiagLogic.museStatusMessage(museStatus) +
                    forwarderNote,
            )
        } catch (e: Exception) {
            Result(false, "Proxy tidak jalan: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /**
     * Tes jalur asli slot: penerus lokal 127.0.0.1 -> proxy
     * upstream berlogin -> CONNECT muse.ai -> TLS GET. Ini
     * mekanisme yang sama dengan SpaceActivity, jadi hasil tes
     * membuktikan/tolak penerusnya, bukan hanya proxy-nya.
     */
    private fun testThroughForwarder(proxy: ProxyConf): String {
        val forwarder = ProxyForwarder(proxy)
        return try {
            val localPort = forwarder.start()
            val local = ProxyConf("http", "127.0.0.1", localPort, null, null)
            val status = connectTunnel(local, MUSE_HOST, 443).use { tunnel ->
                httpsGetStatus(tunnel, MUSE_HOST)
            }
            "Lewat penerus lokal slot: " +
                ProxyDiagLogic.museStatusMessage(status)
        } catch (e: Exception) {
            "Lewat penerus lokal slot gagal: " +
                (e.message ?: e.javaClass.simpleName) +
                (forwarder.lastFailure?.let { " ($it)" } ?: "")
        } finally {
            forwarder.stop()
        }
    }

    /** TLS di atas tunnel lalu GET / tanpa cookie; kembalikan status. */
    private fun httpsGetStatus(tunnel: Socket, host: String): Int? {
        val tls = (SSLSocketFactory.getDefault() as SSLSocketFactory)
            .createSocket(tunnel, host, 443, true)
        tls.soTimeout = 10_000
        tls.use { ssl ->
            ssl.getOutputStream().apply {
                write(
                    ("GET / HTTP/1.1\r\nHost: $host\r\n" +
                        "User-Agent: MultySeed-ProxyTest\r\n" +
                        "Connection: close\r\n\r\n").toByteArray(Charsets.UTF_8),
                )
                flush()
            }
            val first = BufferedReader(InputStreamReader(ssl.inputStream))
                .readLine().orEmpty()
            return ProxyForwarder.statusCode(first)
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
            if (!firstLine.contains(" 200")) {
                throw Exception(
                    ProxyDiagLogic.upstreamStatusMessage(
                        ProxyForwarder.statusCode(firstLine),
                    ),
                )
            }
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

    private fun testSocks(proxy: ProxyConf): Int? {
        val javaProxy = Proxy(
            Proxy.Type.SOCKS,
            InetSocketAddress(proxy.host, proxy.port),
        )
        val conn = URL("https://muse.ai/").openConnection(javaProxy) as HttpsURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.requestMethod = "GET"
        conn.instanceFollowRedirects = false
        val code = conn.responseCode
        conn.disconnect()
        if (code <= 0) throw Exception("tidak ada jawaban dari muse.ai")
        return code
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
