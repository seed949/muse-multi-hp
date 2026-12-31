package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.19.10: Zeed v0.19.9 slot proxy tetap "Ada masalah" dan
 * diagnosis tidak sampai. Test mengunci: kesimpulan rantai Tes
 * Proxy membedakan sebab, diagnosis menyebut penerus tidak
 * pernah dipakai, teks salinan tanpa username/password/token,
 * penanda isi Cloudflare, deteksi layar error tanpa kotak chat.
 */
class ProxyDiagV01910Test {

    private val proxy = ProxyConf("http", "proxy.contoh.id", 8080, "seed", "rahasia")

    @Test fun chainConclusionDistinguishesCauses() {
        // Proxy sendiri mati di kedua jalur.
        assertTrue(
            ProxyDiagLogic.chainConclusion(
                "login proxy ditolak proxy (407)", "login proxy ditolak proxy (407)",
                null, null, null, null, null,
            ).contains("proxy-nya sendiri"),
        )
        // Langsung jalan, penerus lokal gagal = cacat aplikasi.
        assertTrue(
            ProxyDiagLogic.chainConclusion(
                null, "penerus lokal gagal jalan: x",
                200, "halaman Muse", 400, null, "1.2.3.4",
            ).contains("cacat aplikasi"),
        )
        // IP keluar ditolak walau tunnel jalan.
        val ip = ProxyDiagLogic.chainConclusion(
            null, null, 403, "diblokir Cloudflare (IP keluar ditolak)",
            403, null, "5.6.7.8",
        )
        assertTrue(ip.contains("menolak IP keluar"))
        assertTrue(ip.contains("5.6.7.8"))
        // Halaman sampai, WebSocket gagal.
        assertTrue(
            ProxyDiagLogic.chainConclusion(
                null, null, 200, "halaman Muse",
                null, "timeout", "1.2.3.4",
            ).contains("WebSocket gagal"),
        )
        // Rantai sehat = sesi/cache.
        assertTrue(
            ProxyDiagLogic.chainConclusion(
                null, null, 200, "halaman Muse",
                400, null, "1.2.3.4",
            ).contains("login ulang slot lewat proxy"),
        )
    }

    @Test fun classifyMuseBodyMarkers() {
        assertTrue(
            ProxyDiagLogic.classifyMuseBody(403, "<title>Just a moment...</title>")
                .contains("Cloudflare"),
        )
        assertTrue(
            ProxyDiagLogic.classifyMuseBody(200, "cf-chl challenge-platform")
                .contains("Cloudflare"),
        )
        assertEquals(
            "halaman Muse",
            ProxyDiagLogic.classifyMuseBody(200, "<title>Muse</title>"),
        )
        assertEquals("tidak ada jawaban", ProxyDiagLogic.classifyMuseBody(null, null))
    }

    @Test fun diagnosisNamesForwarderNeverUsed() {
        val d = ProxyDiagLogic.slotDiagnosis(
            proxy, tunnelsOk = 0, tunnelsFailed = 0, lastFailure = null,
            accepted = 0, museTunnelsOk = 0, museTunnelsFailed = 0,
        )
        assertTrue(d.contains("TIDAK PERNAH dipakai"))
        assertTrue(d.contains("WebView menyambung ke penerus lokal: 0 kali"))
        // Teks salinan tanpa username dan password.
        assertFalse(d.contains("seed@"))
        assertFalse(d.contains("rahasia"))
    }

    @Test fun diagnosisIncludesPageEvidence() {
        val d = ProxyDiagLogic.slotDiagnosis(
            proxy, tunnelsOk = 3, tunnelsFailed = 0, lastFailure = null,
            bytesUp = 1024, bytesDown = 51200,
            accepted = 3, museTunnelsOk = 2, museTunnelsFailed = 0,
            lastTarget = "muse.ai:443",
            pageEvidence = listOf(
                "API: POST muse.ai/api/chat -> 403",
                "console: WebSocket connection failed",
            ),
        )
        assertTrue(d.contains("Tunnel ke muse.ai: 2 berhasil"))
        assertTrue(d.contains("POST muse.ai/api/chat -> 403"))
        assertFalse(d.contains("rahasia"))
    }

    @Test fun sanitizeStripsQueryAndTokens() {
        val clean = ProxyDiagLogic.sanitizeDiagText(
            "GET https://muse.ai/api?token=abc123&x=1 gagal " +
                "abcdefghijklmnopqrstuvwxyz0123456789ABCDEF",
        )
        assertFalse(clean.contains("abc123"))
        assertFalse(clean.contains("abcdefghijklmnopqrstuvwxyz0123456789"))
        assertTrue(clean.contains("token=…"))
    }

    @Test fun errorPageNeedsNoChatInput() {
        val longError = "Muse " + "menu ".repeat(80) + "Ada masalah Coba lagi"
        // Teks panjang + tanpa kotak chat = layar error (v0.19.10).
        assertTrue(PageErrorLogic.isMuseErrorPage(longError, hasChatInput = false))
        // Percakapan sehat menyebut frasa yang sama tapi ada kotak chat.
        assertFalse(PageErrorLogic.isMuseErrorPage(longError, hasChatInput = true))
        assertFalse(
            PageErrorLogic.isMuseErrorPage("Ada masalah Coba lagi", hasChatInput = true),
        )
    }
}
