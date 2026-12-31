package com.dorry.multimuse

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * v0.19.7: penerus proxy lokal (127.0.0.1) untuk proxy berlogin.
 *
 * Akar cacat HP Zeed: Tes Proxy jalan karena ProxyTester mengirim
 * Proxy-Authorization di depan saat CONNECT, tapi di dalam slot
 * WebView menjawab tantangan 407 lewat onReceivedHttpAuthRequest —
 * jalur itu tidak terbukti sampai ke proxy (untuk proxy HTTPS
 * Chromium malah ERR_PROXY_AUTH_UNSUPPORTED), sehingga shell
 * muse.ai termuat dari cache lalu API-nya mati: "Ada masalah".
 *
 * Perbaikan: ProxyController diarahkan ke penerus ini
 * (http://127.0.0.1:<port acak>). Penerus menerima CONNECT/HTTP
 * dari WebView proses slot ini, lalu membuka tunnel ke proxy
 * upstream slot itu dengan login dikirim di depan — persis jalur
 * Tes Proxy yang terbukti jalan. Kredensial hanya dikirim ke
 * proxy upstream itu sendiri, tidak pernah di-log.
 *
 * Keamanan: hanya bind loopback, port acak, hidup hanya selama
 * proses slot hidup, maks 32 tunnel bersamaan.
 */
class ProxyForwarder(private val upstream: ProxyConf) {
    @Volatile private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool { r ->
        Thread(r, "proxy-forwarder").apply { isDaemon = true }
    }
    private val permits = Semaphore(MAX_TUNNELS)

    // v0.19.8: catatan diagnosis — kegagalan penerus dulu dibuang
    // jadi 502 diam sehingga slot hanya menampilkan "Ada masalah"
    // tanpa sebab. Sekarang dihitung dan kegagalan terakhir
    // dicatat (target + sebab, tanpa kredensial) untuk dialog error.
    @Volatile var tunnelsOk: Int = 0
        private set
    @Volatile var tunnelsFailed: Int = 0
        private set
    @Volatile var lastFailure: String? = null
        private set

    // v0.19.9: byte yang benar-benar lewat tunnel. Tunnel
    // "berhasil" (CONNECT 200) tapi byte turun nol = muse.ai/IP
    // menolak sesudah tunnel; byte mengalir tapi halaman tetap
    // error = sesi/cache slot, bukan jalur proxy. Tanpa angka
    // ini dua sebab itu tidak bisa dibedakan di HP Zeed.
    val bytesUp = java.util.concurrent.atomic.AtomicLong(0)
    val bytesDown = java.util.concurrent.atomic.AtomicLong(0)

    // v0.19.10: bukti penerus benar-benar dipakai WebView.
    // accepted=0 sesudah slot dibuka = aturan ProxyController
    // tidak sampai ke halaman (atau halaman dari cache), bukan
    // proxy upstream yang menolak — dua sebab itu dulu tercampur.
    val accepted = java.util.concurrent.atomic.AtomicInteger(0)
    val museTunnelsOk = java.util.concurrent.atomic.AtomicInteger(0)
    val museTunnelsFailed = java.util.concurrent.atomic.AtomicInteger(0)
    @Volatile var lastTarget: String? = null
        private set

    private fun isMuseHost(host: String): Boolean {
        val h = host.lowercase().removeSuffix(".")
        return h == "muse.ai" || h.endsWith(".muse.ai")
    }

    val isRunning: Boolean get() = server?.isClosed == false

    private fun recordFailure(target: String, e: Exception) {
        tunnelsFailed++
        lastFailure = "$target — ${e.message ?: e.javaClass.simpleName}"
    }

    /** Mulai dengar di 127.0.0.1 port acak; kembalikan port-nya. */
    fun start(): Int {
        stop()
        val ss = ServerSocket()
        ss.reuseAddress = true
        ss.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0))
        server = ss
        pool.execute {
            while (!ss.isClosed) {
                val client = try {
                    ss.accept()
                } catch (e: Exception) {
                    break
                }
                accepted.incrementAndGet()
                if (!permits.tryAcquire()) {
                    recordFailure(
                        "penerus lokal",
                        IOException("tunnel penuh ($MAX_TUNNELS), sambungan ditolak"),
                    )
                    runCatching { client.close() }
                    continue
                }
                pool.execute {
                    try {
                        handle(client)
                    } catch (e: Exception) {
                        runCatching { client.close() }
                    } finally {
                        permits.release()
                    }
                }
            }
        }
        return ss.localPort
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
    }

    private fun handle(client: Socket) {
        client.tcpNoDelay = true
        client.soTimeout = HEADER_TIMEOUT_MS
        val cin = BufferedInputStream(client.getInputStream())
        val cout = client.getOutputStream()
        val head = readHead(cin) ?: run { client.close(); return }
        val lines = head.split("\r\n")
        val requestLine = lines.firstOrNull().orEmpty()
        val parts = requestLine.split(" ")
        if (parts.size < 2) {
            reply(cout, "400 Bad Request")
            client.close()
            return
        }
        val method = parts[0].uppercase()
        val target = parts[1]
        if (method == "CONNECT") {
            val (host, port) = splitHostPort(target, 443)
            if (host.isEmpty()) {
                reply(cout, "400 Bad Request")
                client.close()
                return
            }
            lastTarget = "$host:$port"
            val tunnel = try {
                openUpstreamTunnel(host, port)
            } catch (e: Exception) {
                if (isMuseHost(host)) museTunnelsFailed.incrementAndGet()
                recordFailure("$host:$port", e)
                reply(cout, "502 Bad Gateway")
                client.close()
                return
            }
            tunnelsOk++
            if (isMuseHost(host)) museTunnelsOk.incrementAndGet()
            // v0.19.9: balasan CONNECT 200 tanpa Content-Length
            // (RFC 9110: sesudah 2xx tidak ada body, tunnel mulai).
            // Content-Length di balasan CONNECT bisa membuat
            // Chromium menunggu/menafsirkan body dan tunnel gagal.
            replyConnectOk(cout)
            relay(client, cin, tunnel)
        } else {
            // HTTP polos bentuk absolut (http://host/path) dari WebView.
            val uri = try {
                java.net.URI(target)
            } catch (e: Exception) {
                null
            }
            val host = uri?.host.orEmpty()
            if (host.isEmpty()) {
                reply(cout, "400 Bad Request")
                client.close()
                return
            }
            val port = if (uri!!.port > 0) uri.port else 80
            lastTarget = "$host:$port"
            val upstreamSocket = try {
                if (upstream.scheme.startsWith("socks")) {
                    openUpstreamTunnel(host, port)
                } else {
                    connectToProxy()
                }
            } catch (e: Exception) {
                if (isMuseHost(host)) museTunnelsFailed.incrementAndGet()
                recordFailure("$host:$port", e)
                reply(cout, "502 Bad Gateway")
                client.close()
                return
            }
            tunnelsOk++
            if (isMuseHost(host)) museTunnelsOk.incrementAndGet()
            val uout = upstreamSocket.getOutputStream()
            val sb = StringBuilder()
            if (upstream.scheme.startsWith("socks")) {
                val path = (uri.rawPath?.ifEmpty { "/" } ?: "/") +
                    (uri.rawQuery?.let { "?$it" } ?: "")
                sb.append("$method $path HTTP/1.1\r\n")
            } else {
                sb.append("$method $target HTTP/1.1\r\n")
            }
            for (line in lines.drop(1)) {
                if (line.isEmpty()) continue
                val name = line.substringBefore(':').trim().lowercase()
                if (name == "proxy-authorization" || name == "proxy-connection") continue
                sb.append(line).append("\r\n")
            }
            if (!upstream.scheme.startsWith("socks")) {
                authHeader()?.let { sb.append("Proxy-Authorization: $it\r\n") }
                // v0.19.10: satu sambungan satu permintaan HTTP
                // polos. Sambungan proxy yang dipakai ulang
                // Chromium untuk permintaan kedua tidak melewati
                // penyisipan login di sini lagi, jadi upstream
                // bisa menjawab 407 di tengah jalan.
                sb.append("Proxy-Connection: close\r\n")
            }
            sb.append("\r\n")
            uout.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
            uout.flush()
            relay(client, cin, upstreamSocket)
        }
    }

    /**
     * Tunnel siap pakai ke [host]:[port] lewat proxy upstream.
     * internal supaya Tes Proxy memakai mekanisme persis sama
     * (login di depan, TLS ke proxy HTTPS, SOCKS berlogin,
     * semua alamat dicoba) — bukan jalur tes terpisah yang
     * bisa hijau padahal jalur slot merah, atau sebaliknya.
     */
    internal fun openUpstreamTunnel(host: String, port: Int): Socket {
        return when {
            upstream.scheme.startsWith("socks5") || upstream.scheme == "socks" ->
                socks5Connect(host, port)
            upstream.scheme.startsWith("socks4") -> socks4Connect(host, port)
            else -> httpConnect(host, port)
        }
    }

    private fun connectToProxy(): Socket {
        val plain = connectAnyAddress()
        if (upstream.scheme != "https") return plain
        // Proxy HTTPS: TLS ke proxy-nya dulu, verifikasi hostname.
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val tls = factory.createSocket(
            plain, upstream.host, upstream.port, true,
        ) as SSLSocket
        tls.sslParameters = SSLParameters().apply {
            endpointIdentificationAlgorithm = "HTTPS"
            serverNames = listOf(
                javax.net.ssl.SNIHostName(upstream.host),
            )
        }
        tls.startHandshake()
        return tls
    }

    private fun authHeader(): String? {
        val user = upstream.username?.takeIf { it.isNotEmpty() } ?: return null
        val cred = "$user:${upstream.password.orEmpty()}"
        return "Basic " + Base64.getEncoder()
            .encodeToString(cred.toByteArray(Charsets.UTF_8))
    }

    private fun httpConnect(host: String, port: Int): Socket {
        val socket = connectToProxy()
        try {
            val out = socket.getOutputStream()
            val authority = if (host.contains(':')) "[$host]:$port" else "$host:$port"
            val sb = StringBuilder()
            sb.append("CONNECT $authority HTTP/1.1\r\n")
            sb.append("Host: $authority\r\n")
            authHeader()?.let { sb.append("Proxy-Authorization: $it\r\n") }
            sb.append("Proxy-Connection: keep-alive\r\n\r\n")
            out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
            out.flush()
            val input = BufferedInputStream(socket.getInputStream())
            val head = readHead(input) ?: throw IOException("proxy tidak menjawab")
            val status = head.lineSequence().firstOrNull().orEmpty()
            if (!status.contains(" 200")) {
                throw IOException(ProxyDiagLogic.upstreamStatusMessage(statusCode(status)))
            }
            // Sisa byte sesudah header (jarang) harus ikut diteruskan:
            // bungkus socket supaya relay membaca dari buffer ini dulu.
            return BufferedSocket(socket, input)
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
    }

    private fun socks5Connect(host: String, port: Int): Socket {
        val socket = connectAnyAddress()
        try {
            val out = socket.getOutputStream()
            val input = socket.getInputStream()
            val hasAuth = !upstream.username.isNullOrEmpty()
            out.write(
                if (hasAuth) {
                    byteArrayOf(0x05, 0x02, 0x00, 0x02)
                } else {
                    byteArrayOf(0x05, 0x01, 0x00)
                },
            )
            out.flush()
            val greet = readFully(input, 2)
            if (greet[0].toInt() != 0x05) throw IOException("bukan SOCKS5")
            when (greet[1].toInt()) {
                0x02 -> {
                    val user = upstream.username.orEmpty().toByteArray(Charsets.UTF_8)
                    val pass = upstream.password.orEmpty().toByteArray(Charsets.UTF_8)
                    if (user.size > 255 || pass.size > 255) {
                        throw IOException("login SOCKS5 terlalu panjang")
                    }
                    out.write(byteArrayOf(0x01, user.size.toByte()))
                    out.write(user)
                    out.write(byteArrayOf(pass.size.toByte()))
                    out.write(pass)
                    out.flush()
                    val auth = readFully(input, 2)
                    if (auth[1].toInt() != 0x00) {
                        throw IOException("login SOCKS5 ditolak proxy")
                    }
                }
                0x00 -> Unit
                else -> throw IOException("SOCKS5 menolak metode login")
            }
            val hostBytes = host.toByteArray(Charsets.UTF_8)
            if (hostBytes.size > 255) throw IOException("host terlalu panjang")
            out.write(byteArrayOf(0x05, 0x01, 0x00, 0x03, hostBytes.size.toByte()))
            out.write(hostBytes)
            out.write(byteArrayOf((port shr 8).toByte(), port.toByte()))
            out.flush()
            val head = readFully(input, 4)
            if (head[1].toInt() != 0x00) {
                throw IOException("SOCKS5 gagal menyambung (kode ${head[1].toInt()})")
            }
            // Lewati alamat bind sesuai jenisnya.
            when (head[3].toInt()) {
                0x01 -> readFully(input, 4 + 2)
                0x03 -> {
                    val len = readFully(input, 1)[0].toInt() and 0xFF
                    readFully(input, len + 2)
                }
                0x04 -> readFully(input, 16 + 2)
                else -> throw IOException("jawaban SOCKS5 tidak dikenal")
            }
            return socket
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
    }

    private fun socks4Connect(host: String, port: Int): Socket {
        val socket = connectAnyAddress()
        try {
            val addr = InetAddress.getByName(host)
            val ip = addr.address
            if (ip.size != 4) throw IOException("SOCKS4 hanya IPv4")
            val out = socket.getOutputStream()
            val user = upstream.username.orEmpty().toByteArray(Charsets.UTF_8)
            out.write(byteArrayOf(0x04, 0x01, (port shr 8).toByte(), port.toByte()))
            out.write(ip)
            out.write(user)
            out.write(0)
            out.flush()
            val replyBytes = readFully(socket.getInputStream(), 8)
            if (replyBytes[1].toInt() != 0x5A) {
                throw IOException("SOCKS4 menolak sambungan")
            }
            return socket
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
    }

    /** Relay dua arah sampai salah satu tutup; lalu tutup keduanya. */
    private fun relay(client: Socket, cin: InputStream, upstreamSocket: Socket) {
        // v0.19.8: batas diam 5 menit — tunnel setengah mati
        // (jaringan pindah, peer hilang tanpa FIN) dulu menahan
        // izin tunnel selamanya sampai 32 tunnel habis dan
        // sambungan baru ditutup diam-diam. HTTP/2 PING dan
        // WebSocket ping muse.ai jauh lebih sering dari ini.
        client.soTimeout = RELAY_IDLE_TIMEOUT_MS
        upstreamSocket.soTimeout = RELAY_IDLE_TIMEOUT_MS
        val uin = upstreamSocket.getInputStream()
        val cout = client.getOutputStream()
        val uout = upstreamSocket.getOutputStream()
        val up = pool.submit {
            copy(cin, uout, bytesUp)
            runCatching { upstreamSocket.shutdownOutput() }
        }
        try {
            copy(uin, cout, bytesDown)
        } finally {
            runCatching { client.shutdownOutput() }
            runCatching { upstreamSocket.close() }
            runCatching { client.close() }
            runCatching { up.get() }
        }
    }

    private fun copy(
        from: InputStream,
        to: OutputStream,
        counter: java.util.concurrent.atomic.AtomicLong,
    ) {
        val buf = ByteArray(16 * 1024)
        try {
            while (true) {
                val n = from.read(buf)
                if (n < 0) break
                counter.addAndGet(n.toLong())
                to.write(buf, 0, n)
                to.flush()
            }
        } catch (e: Exception) {
            // Tutup/reset di tengah tunnel = selesai.
        }
    }

    private fun reply(out: OutputStream, status: String) {
        runCatching {
            out.write(
                "HTTP/1.1 $status\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                    .toByteArray(Charsets.ISO_8859_1),
            )
            out.flush()
        }
    }

    /** Balasan CONNECT berhasil: tanpa Content-Length, tunnel mulai. */
    private fun replyConnectOk(out: OutputStream) {
        runCatching {
            out.write(
                (
                    "HTTP/1.1 200 Connection Established\r\n" +
                        "Proxy-Connection: keep-alive\r\n\r\n"
                    ).toByteArray(Charsets.ISO_8859_1),
            )
            out.flush()
        }
    }

    /**
     * Sambung ke proxy upstream mencoba SEMUA alamat hasil resolusi.
     * Socket().connect(InetSocketAddress(host)) hanya mencoba alamat
     * pertama — host proxy yang menjawab IPv6 dulu di jaringan yang
     * IPv6-nya rusak membuat semua tunnel gagal padahal alamat
     * IPv4-nya sehat (Chromium sendiri mencoba semuanya).
     */
    private fun connectAnyAddress(): Socket {
        val addresses = InetAddress.getAllByName(upstream.host)
        var lastError: Exception? = null
        for (addr in addresses) {
            val socket = Socket()
            try {
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(addr, upstream.port), CONNECT_TIMEOUT_MS)
                socket.soTimeout = HEADER_TIMEOUT_MS
                return socket
            } catch (e: Exception) {
                lastError = e
                runCatching { socket.close() }
            }
        }
        throw lastError ?: IOException("host proxy tidak teresolusi")
    }

    companion object {
        // v0.19.8: 32 terlalu sempit untuk aplikasi web modern
        // (banyak origin + WebSocket/SSE berumur panjang); izin
        // habis = sambungan baru ditutup tanpa sebab terlihat.
        private const val MAX_TUNNELS = 128
        private const val RELAY_IDLE_TIMEOUT_MS = 300_000
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val HEADER_TIMEOUT_MS = 30_000
        private const val MAX_HEAD_BYTES = 64 * 1024

        /** Baca header sampai baris kosong; null bila kosong/terlalu besar. */
        internal fun readHead(input: InputStream): String? {
            val buf = ByteArrayOutputStream()
            var matched = 0
            while (buf.size() < MAX_HEAD_BYTES) {
                val b = input.read()
                if (b < 0) break
                buf.write(b)
                matched = when {
                    matched == 0 && b == '\r'.code -> 1
                    matched == 1 && b == '\n'.code -> 2
                    matched == 2 && b == '\r'.code -> 3
                    matched == 3 && b == '\n'.code -> return buf.toString("ISO-8859-1")
                    b == '\r'.code -> 1
                    else -> 0
                }
            }
            return if (buf.size() == 0) null else buf.toString("ISO-8859-1")
        }

        /** Kode status dari baris status HTTP, null bila tidak terbaca. */
        internal fun statusCode(statusLine: String): Int? =
            statusLine.split(" ").getOrNull(1)?.toIntOrNull()

        internal fun splitHostPort(target: String, defaultPort: Int): Pair<String, Int> {
            val t = target.trim()
            if (t.startsWith("[")) {
                val end = t.indexOf(']')
                if (end < 0) return "" to defaultPort
                val host = t.substring(1, end)
                val port = t.substring(end + 1).removePrefix(":")
                    .toIntOrNull() ?: defaultPort
                return host to port
            }
            val colon = t.lastIndexOf(':')
            if (colon <= 0) return t to defaultPort
            val port = t.substring(colon + 1).toIntOrNull() ?: return t to defaultPort
            return t.substring(0, colon) to port
        }

        private fun readFully(input: InputStream, n: Int): ByteArray {
            val buf = ByteArray(n)
            var off = 0
            while (off < n) {
                val read = input.read(buf, off, n - off)
                if (read < 0) throw IOException("sambungan proxy putus")
                off += read
            }
            return buf
        }
    }

    /** Socket yang getInputStream-nya membaca sisa buffer header dulu. */
    private class BufferedSocket(
        private val delegate: Socket,
        private val buffered: InputStream,
    ) : Socket() {
        override fun getInputStream(): InputStream = buffered
        override fun getOutputStream(): OutputStream = delegate.getOutputStream()
        override fun close() = delegate.close()
        override fun shutdownOutput() = delegate.shutdownOutput()
        override fun shutdownInput() = delegate.shutdownInput()
        override fun setSoTimeout(timeout: Int) { delegate.soTimeout = timeout }
        override fun getSoTimeout(): Int = delegate.soTimeout
        override fun setTcpNoDelay(on: Boolean) { delegate.tcpNoDelay = on }
        override fun isClosed(): Boolean = delegate.isClosed
    }
}
