package com.dorry.multimuse

import android.util.Base64
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Tes proxy (fitur 1): coba jalur proxy ke muse.ai:443 dan laporkan
 * berhasil/gagal + waktu. Jalan di thread latar dari dashboard.
 * Tidak mengirim data akun apa pun — hanya jabat tangan koneksi.
 */
object ProxyTester {

    data class Result(val ok: Boolean, val message: String)

    fun test(proxy: ProxyConf): Result {
        val start = System.currentTimeMillis()
        return try {
            if (proxy.scheme.startsWith("socks")) testSocks(proxy) else testHttpConnect(proxy)
            val ms = System.currentTimeMillis() - start
            Result(true, "Proxy jalan (${ms} ms) — ${ProxyLogic.masked(proxy)}")
        } catch (e: Exception) {
            Result(false, "Proxy tidak jalan: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun testHttpConnect(proxy: ProxyConf) {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(proxy.host, proxy.port), 10_000)
            socket.soTimeout = 10_000
            val out = socket.getOutputStream()
            val sb = StringBuilder()
            sb.append("CONNECT muse.ai:443 HTTP/1.1\r\nHost: muse.ai:443\r\n")
            if (!proxy.username.isNullOrEmpty()) {
                val cred = "${proxy.username}:${proxy.password.orEmpty()}"
                val b64 = Base64.encodeToString(cred.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                sb.append("Proxy-Authorization: Basic $b64\r\n")
            }
            sb.append("\r\n")
            out.write(sb.toString().toByteArray(Charsets.UTF_8))
            out.flush()
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val status = reader.readLine() ?: throw Exception("proxy tidak menjawab")
            if (!status.contains(" 200")) throw Exception("proxy menjawab: $status")
        }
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
}
