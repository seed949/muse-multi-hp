package com.dorry.multimuse

import java.io.BufferedInputStream
import java.net.Socket
import java.security.SecureRandom
import java.util.Base64
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Tes proxy: rantai lengkap sampai muse.ai, sebab persisnya.
 * Jalan di thread latar. Tidak mengirim data akun apa pun —
 * GET tanpa cookie, probe WebSocket tanpa login.
 *
 * v0.19.10: dulu tes punya jalur sendiri yang berbeda dari slot:
 * SOCKS dites tanpa login (java.net.Proxy tanpa Authenticator),
 * proxy HTTPS dites CONNECT polos tanpa TLS, alamat proxy hanya
 * dicoba yang pertama, dan yang dibuktikan hanya status GET /
 * (halaman tantangan Cloudflare pun bisa 200). Hasil tes hijau
 * tidak membuktikan slot, merah tidak menunjuk sebab.
 *
 * Sekarang dua jalur dites dengan mekanisme yang sama persis
 * dengan slot (ProxyForwarder.openUpstreamTunnel: login di
 * depan, TLS ke proxy HTTPS, SOCKS berlogin, semua alamat):
 * 1. langsung ke proxy upstream;
 * 2. lewat penerus lokal 127.0.0.1 seperti WebView slot.
 * Tiap jalur: tunnel CONNECT muse.ai:443 -> TLS -> GET /
 * (status + penanda isi) -> probe upgrade WebSocket.
 * Ditambah IP keluar, lalu kesimpulan dari buktinya.
 */
object ProxyTester {

    data class Result(val ok: Boolean, val message: String)

    private const val ECHO_HOST = "api.ipify.org"
    private const val MUSE_HOST = "muse.ai"

    private data class Chain(
        val error: String?,
        val museStatus: Int?,
        val bodyKind: String?,
        val tlsVersion: String?,
        val wsStatus: Int?,
        val wsError: String?,
    )

    fun test(proxy: ProxyConf): Result {
        val start = System.currentTimeMillis()
        val lines = mutableListOf<String>()
        lines += "Proxy: ${proxy.scheme}://${proxy.host}:${proxy.port}" +
            when {
                proxy.username.isNullOrEmpty() -> " (tanpa login)"
                proxy.password.isNullOrEmpty() ->
                    " (username ada, password BELUM tersimpan)"
                else -> " (login tersimpan)"
            }

        val direct = runChain { ProxyForwarder(proxy).openUpstreamTunnel(MUSE_HOST, 443) }
        lines += "Langsung ke proxy: " + chainLine(direct)

        // Jalur asli slot: WebView -> penerus lokal -> proxy.
        val forwarder = ProxyForwarder(proxy)
        val local = try {
            val localPort = forwarder.start()
            val localConf = ProxyConf("http", "127.0.0.1", localPort, null, null)
            runChain { ProxyForwarder(localConf).openUpstreamTunnel(MUSE_HOST, 443) }
        } catch (e: Exception) {
            Chain(
                "penerus lokal gagal jalan: ${e.message ?: e.javaClass.simpleName}",
                null, null, null, null, null,
            )
        } finally {
            forwarder.stop()
        }
        lines += "Lewat penerus lokal slot: " + chainLine(local)
        if (local.error != null && forwarder.lastFailure != null) {
            lines += "Kegagalan penerus: ${forwarder.lastFailure}"
        }

        val exitIp = try {
            fetchExitIp(proxy)
        } catch (e: Exception) {
            lines += "IP keluar: gagal dicek (${e.message ?: e.javaClass.simpleName})"
            null
        }
        if (exitIp != null) lines += "IP keluar proxy: $exitIp"

        val ms = System.currentTimeMillis() - start
        lines += "Waktu tes: ${ms / 1000.0} detik"
        lines += ProxyDiagLogic.chainConclusion(
            directError = direct.error,
            localError = local.error,
            museStatus = local.museStatus ?: direct.museStatus,
            bodyKind = local.bodyKind ?: direct.bodyKind,
            wsStatus = local.wsStatus ?: direct.wsStatus,
            wsError = local.wsError ?: direct.wsError,
            exitIp = exitIp,
        )
        val ok = local.error == null &&
            (local.museStatus ?: 0) in 200..399 &&
            local.wsError == null
        return Result(ok, lines.joinToString("\n"))
    }

    private fun chainLine(c: Chain): String {
        if (c.error != null) return "gagal — ${c.error}"
        val sb = StringBuilder()
        sb.append("tunnel CONNECT muse.ai:443 berhasil")
        c.tlsVersion?.let { sb.append(", TLS $it") }
        sb.append(", GET muse.ai status ${c.museStatus} (${c.bodyKind})")
        sb.append(
            if (c.wsError != null) {
                ", WebSocket gagal (${c.wsError})"
            } else {
                ", WebSocket sampai server (status ${c.wsStatus})"
            },
        )
        return sb.toString()
    }

    /** Satu rantai: tunnel -> TLS -> GET / -> probe WebSocket. */
    private fun runChain(openTunnel: () -> Socket): Chain {
        val tunnel = try {
            openTunnel()
        } catch (e: Exception) {
            return Chain(
                e.message ?: e.javaClass.simpleName,
                null, null, null, null, null,
            )
        }
        var museStatus: Int? = null
        var bodyKind: String? = null
        var tlsVersion: String? = null
        try {
            tunnel.use { socket ->
                socket.soTimeout = 10_000
                val tls = tlsOver(socket, MUSE_HOST)
                tlsVersion = tls.session.protocol
                tls.use { ssl ->
                    val (status, body) = httpsGet(ssl, MUSE_HOST, "/")
                    museStatus = status
                    bodyKind = ProxyDiagLogic.classifyMuseBody(status, body)
                }
            }
        } catch (e: Exception) {
            return Chain(
                "tunnel terbuka tapi TLS/GET muse.ai gagal: " +
                    (e.message ?: e.javaClass.simpleName),
                museStatus, bodyKind, tlsVersion, null, null,
            )
        }
        // Probe WebSocket di tunnel baru: upgrade tanpa login.
        // Status apa pun dari server (400/403/404/426/101) berarti
        // jalur WebSocket sampai; timeout/reset berarti putus.
        var wsStatus: Int? = null
        var wsError: String? = null
        try {
            openTunnel().use { socket ->
                socket.soTimeout = 10_000
                tlsOver(socket, MUSE_HOST).use { ssl ->
                    val key = Base64.getEncoder().encodeToString(
                        ByteArray(16).also { SecureRandom().nextBytes(it) },
                    )
                    ssl.getOutputStream().apply {
                        write(
                            (
                                "GET / HTTP/1.1\r\nHost: $MUSE_HOST\r\n" +
                                    "Upgrade: websocket\r\n" +
                                    "Connection: Upgrade\r\n" +
                                    "Sec-WebSocket-Key: $key\r\n" +
                                    "Sec-WebSocket-Version: 13\r\n\r\n"
                                ).toByteArray(Charsets.UTF_8),
                        )
                        flush()
                    }
                    val head = ProxyForwarder.readHead(
                        BufferedInputStream(ssl.inputStream),
                    ).orEmpty()
                    wsStatus = ProxyForwarder.statusCode(
                        head.lineSequence().firstOrNull().orEmpty(),
                    )
                    if (wsStatus == null) wsError = "server tidak menjawab upgrade"
                }
            }
        } catch (e: Exception) {
            wsError = e.message ?: e.javaClass.simpleName
        }
        return Chain(null, museStatus, bodyKind, tlsVersion, wsStatus, wsError)
    }

    /** TLS terverifikasi hostname di atas tunnel. */
    private fun tlsOver(tunnel: Socket, host: String): SSLSocket {
        val tls = (SSLSocketFactory.getDefault() as SSLSocketFactory)
            .createSocket(tunnel, host, 443, true) as SSLSocket
        tls.soTimeout = 10_000
        tls.sslParameters = SSLParameters().apply {
            endpointIdentificationAlgorithm = "HTTPS"
            serverNames = listOf(javax.net.ssl.SNIHostName(host))
        }
        tls.startHandshake()
        return tls
    }

    /** GET tanpa cookie; kembalikan status + cuplikan isi (penanda). */
    private fun httpsGet(ssl: SSLSocket, host: String, path: String): Pair<Int?, String> {
        ssl.getOutputStream().apply {
            write(
                ("GET $path HTTP/1.1\r\nHost: $host\r\n" +
                    "User-Agent: MultySeed-ProxyTest\r\n" +
                    "Accept-Encoding: identity\r\n" +
                    "Connection: close\r\n\r\n").toByteArray(Charsets.UTF_8),
            )
            flush()
        }
        val input = BufferedInputStream(ssl.inputStream)
        val head = ProxyForwarder.readHead(input).orEmpty()
        val status = ProxyForwarder.statusCode(
            head.lineSequence().firstOrNull().orEmpty(),
        )
        // Cuplikan isi saja untuk penanda Cloudflare/Muse.
        val buf = ByteArray(8192)
        var total = 0
        try {
            while (total < buf.size) {
                val n = input.read(buf, total, buf.size - total)
                if (n < 0) break
                total += n
            }
        } catch (e: Exception) {
            // Isi terpotong tetap cukup untuk penanda.
        }
        return status to String(buf, 0, total, Charsets.UTF_8)
    }

    /** IP keluar lewat mekanisme tunnel yang sama; null bila gagal. */
    private fun fetchExitIp(proxy: ProxyConf): String? {
        ProxyForwarder(proxy).openUpstreamTunnel(ECHO_HOST, 443).use { tunnel ->
            tunnel.soTimeout = 8_000
            tlsOver(tunnel, ECHO_HOST).use { ssl ->
                val (status, body) = httpsGet(ssl, ECHO_HOST, "/")
                if (status != 200) {
                    throw Exception("api.ipify.org menjawab $status")
                }
                return ExitIpLogic.extractIp(body)
            }
        }
    }
}
