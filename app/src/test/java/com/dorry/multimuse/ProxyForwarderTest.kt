package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Base64
import kotlin.concurrent.thread

/**
 * v0.19.7: penerus lokal mengirim login proxy di depan saat CONNECT
 * (jalur Tes Proxy yang terbukti jalan di HP Zeed), lalu tunnel
 * meneruskan byte dua arah apa adanya.
 */
class ProxyForwarderTest {

    @Test fun connectForwardsWithPreemptiveProxyAuth() {
        // Proxy upstream palsu: catat header CONNECT, balas 200, echo.
        val upstreamServer = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        var seenHead = ""
        val upstreamThread = thread {
            upstreamServer.accept().use { socket ->
                val input = BufferedInputStream(socket.getInputStream())
                seenHead = ProxyForwarder.readHead(input).orEmpty()
                socket.getOutputStream().write(
                    "HTTP/1.1 200 Connection Established\r\n\r\n"
                        .toByteArray(Charsets.ISO_8859_1),
                )
                socket.getOutputStream().flush()
                // Echo satu baris dari tunnel.
                val buf = ByteArray(64)
                val n = input.read(buf)
                if (n > 0) {
                    socket.getOutputStream().write(buf, 0, n)
                    socket.getOutputStream().flush()
                }
                Thread.sleep(200)
            }
        }

        val forwarder = ProxyForwarder(
            ProxyConf("http", "127.0.0.1", upstreamServer.localPort, "seed", "rahasia"),
        )
        val localPort = forwarder.start()
        try {
            Socket("127.0.0.1", localPort).use { client ->
                client.soTimeout = 5_000
                val out = client.getOutputStream()
                val input = BufferedInputStream(client.getInputStream())
                out.write(
                    "CONNECT muse.ai:443 HTTP/1.1\r\nHost: muse.ai:443\r\n\r\n"
                        .toByteArray(Charsets.ISO_8859_1),
                )
                out.flush()
                val reply = ProxyForwarder.readHead(input).orEmpty()
                assertTrue(reply.contains("200"))
                out.write("halo-tunnel".toByteArray())
                out.flush()
                val buf = ByteArray(64)
                val n = input.read(buf)
                assertEquals("halo-tunnel", String(buf, 0, n))
            }
        } finally {
            forwarder.stop()
            upstreamServer.close()
            upstreamThread.join(5_000)
        }

        // Upstream menerima CONNECT tujuan benar + login di depan.
        assertTrue(seenHead.startsWith("CONNECT muse.ai:443"))
        val expected = "Proxy-Authorization: Basic " + Base64.getEncoder()
            .encodeToString("seed:rahasia".toByteArray(Charsets.UTF_8))
        assertTrue(seenHead.contains(expected))
    }

    @Test fun upstreamRejectsConnectReturns502() {
        val upstreamServer = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val upstreamThread = thread {
            upstreamServer.accept().use { socket ->
                val input = BufferedInputStream(socket.getInputStream())
                ProxyForwarder.readHead(input)
                socket.getOutputStream().write(
                    "HTTP/1.1 407 Proxy Authentication Required\r\n\r\n"
                        .toByteArray(Charsets.ISO_8859_1),
                )
                socket.getOutputStream().flush()
            }
        }
        val forwarder = ProxyForwarder(
            ProxyConf("http", "127.0.0.1", upstreamServer.localPort, "seed", "salah"),
        )
        val localPort = forwarder.start()
        try {
            Socket("127.0.0.1", localPort).use { client ->
                client.soTimeout = 5_000
                val out = client.getOutputStream()
                val input = BufferedInputStream(client.getInputStream())
                out.write(
                    "CONNECT muse.ai:443 HTTP/1.1\r\nHost: muse.ai:443\r\n\r\n"
                        .toByteArray(Charsets.ISO_8859_1),
                )
                out.flush()
                val reply = ProxyForwarder.readHead(input).orEmpty()
                assertTrue(reply.contains("502"))
            }
        } finally {
            forwarder.stop()
            upstreamServer.close()
            upstreamThread.join(5_000)
        }
    }

    @Test fun failureRecordedForDiagnosis() {
        // v0.19.8: kegagalan upstream dicatat sebabnya (407),
        // bukan dibuang jadi 502 diam.
        val upstreamServer = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val upstreamThread = thread {
            upstreamServer.accept().use { socket ->
                val input = BufferedInputStream(socket.getInputStream())
                ProxyForwarder.readHead(input)
                socket.getOutputStream().write(
                    "HTTP/1.1 407 Proxy Authentication Required\r\n\r\n"
                        .toByteArray(Charsets.ISO_8859_1),
                )
                socket.getOutputStream().flush()
            }
        }
        val forwarder = ProxyForwarder(
            ProxyConf("http", "127.0.0.1", upstreamServer.localPort, "seed", "salah"),
        )
        val localPort = forwarder.start()
        try {
            assertTrue(forwarder.isRunning)
            Socket("127.0.0.1", localPort).use { client ->
                client.soTimeout = 5_000
                val out = client.getOutputStream()
                val input = BufferedInputStream(client.getInputStream())
                out.write(
                    "CONNECT muse.ai:443 HTTP/1.1\r\nHost: muse.ai:443\r\n\r\n"
                        .toByteArray(Charsets.ISO_8859_1),
                )
                out.flush()
                assertTrue(ProxyForwarder.readHead(input).orEmpty().contains("502"))
            }
            assertEquals(1, forwarder.tunnelsFailed)
            assertEquals(0, forwarder.tunnelsOk)
            assertTrue(forwarder.lastFailure!!.contains("muse.ai:443"))
            assertTrue(forwarder.lastFailure!!.contains("407"))
            assertTrue(!forwarder.lastFailure!!.contains("salah"))
        } finally {
            forwarder.stop()
            upstreamServer.close()
            upstreamThread.join(5_000)
        }
        assertTrue(!forwarder.isRunning)
        assertEquals(407, ProxyForwarder.statusCode("HTTP/1.1 407 Proxy Authentication Required"))
        assertEquals(null, ProxyForwarder.statusCode("bukan status"))
    }

    @Test fun splitHostPortParsesTargets() {
        assertEquals("muse.ai" to 443, ProxyForwarder.splitHostPort("muse.ai:443", 443))
        assertEquals("::1" to 8443, ProxyForwarder.splitHostPort("[::1]:8443", 443))
        assertEquals("muse.ai" to 443, ProxyForwarder.splitHostPort("muse.ai", 443))
    }

    @Test fun connectReplyHasNoContentLengthAndBytesCounted() {
        // v0.19.9: balasan CONNECT 200 tanpa Content-Length
        // (RFC 9110), dan byte tunnel terhitung untuk diagnosis.
        val upstreamServer = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val upstreamThread = thread {
            upstreamServer.accept().use { socket ->
                val input = BufferedInputStream(socket.getInputStream())
                ProxyForwarder.readHead(input)
                socket.getOutputStream().write(
                    "HTTP/1.1 200 Connection Established\r\n\r\n"
                        .toByteArray(Charsets.ISO_8859_1),
                )
                socket.getOutputStream().flush()
                val buf = ByteArray(64)
                val n = input.read(buf)
                if (n > 0) {
                    socket.getOutputStream().write(buf, 0, n)
                    socket.getOutputStream().flush()
                }
                Thread.sleep(200)
            }
        }
        val forwarder = ProxyForwarder(
            ProxyConf("http", "127.0.0.1", upstreamServer.localPort, "seed", "rahasia"),
        )
        val localPort = forwarder.start()
        try {
            Socket("127.0.0.1", localPort).use { client ->
                client.soTimeout = 5_000
                val out = client.getOutputStream()
                val input = BufferedInputStream(client.getInputStream())
                out.write(
                    "CONNECT muse.ai:443 HTTP/1.1\r\nHost: muse.ai:443\r\n\r\n"
                        .toByteArray(Charsets.ISO_8859_1),
                )
                out.flush()
                val reply = ProxyForwarder.readHead(input).orEmpty()
                assertTrue(reply.contains("200"))
                assertTrue(!reply.lowercase().contains("content-length"))
                out.write("halo-tunnel".toByteArray())
                out.flush()
                val buf = ByteArray(64)
                val n = input.read(buf)
                assertEquals("halo-tunnel", String(buf, 0, n))
            }
            Thread.sleep(300)
            assertTrue(forwarder.bytesUp.get() >= 11)
            assertTrue(forwarder.bytesDown.get() >= 11)
        } finally {
            forwarder.stop()
            upstreamServer.close()
            upstreamThread.join(5_000)
        }
    }

    @Test fun statsProveForwarderUsedAndMuseTunnelCounted() {
        // v0.19.10: accepted/museTunnels membuktikan penerus
        // benar-benar dipakai WebView dan tunnel muse.ai dihitung
        // terpisah dari tujuan lain.
        val upstreamServer = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val upstreamThread = thread {
            upstreamServer.accept().use { socket ->
                val input = BufferedInputStream(socket.getInputStream())
                ProxyForwarder.readHead(input)
                socket.getOutputStream().write(
                    "HTTP/1.1 200 Connection Established\r\n\r\n"
                        .toByteArray(Charsets.ISO_8859_1),
                )
                socket.getOutputStream().flush()
                Thread.sleep(200)
            }
        }
        val forwarder = ProxyForwarder(
            ProxyConf("http", "127.0.0.1", upstreamServer.localPort, "seed", "rahasia"),
        )
        assertEquals(0, forwarder.accepted.get())
        val localPort = forwarder.start()
        try {
            Socket("127.0.0.1", localPort).use { client ->
                client.soTimeout = 5_000
                val out = client.getOutputStream()
                val input = BufferedInputStream(client.getInputStream())
                out.write(
                    "CONNECT muse.ai:443 HTTP/1.1\r\nHost: muse.ai:443\r\n\r\n"
                        .toByteArray(Charsets.ISO_8859_1),
                )
                out.flush()
                assertTrue(ProxyForwarder.readHead(input).orEmpty().contains("200"))
            }
            assertEquals(1, forwarder.accepted.get())
            assertEquals(1, forwarder.museTunnelsOk.get())
            assertEquals(0, forwarder.museTunnelsFailed.get())
            assertEquals("muse.ai:443", forwarder.lastTarget)
        } finally {
            forwarder.stop()
            upstreamServer.close()
            upstreamThread.join(5_000)
        }
    }
}
