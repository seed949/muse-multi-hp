package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.19.5: layar error muse.ai + error bingkai utama slot. */
class PageErrorLogicTest {

    @Test
    fun `layar error muse ai indonesia dikenali`() {
        assertTrue(PageErrorLogic.isMuseErrorPage("Ada masalah\nCoba lagi"))
        assertTrue(PageErrorLogic.isMuseErrorPage("  ADA   MASALAH  Coba lagi "))
    }

    @Test
    fun `layar error muse ai inggris dikenali`() {
        assertTrue(
            PageErrorLogic.isMuseErrorPage("Something went wrong. Try again"),
        )
    }

    @Test
    fun `percakapan panjang yang menyebut frasa tidak salah kenali`() {
        // v0.19.10: percakapan sehat selalu punya kotak chat;
        // layar error tidak. Teks panjang saja bukan lagi penolak.
        val chat = "Ada masalah " + "x".repeat(400) + " coba lagi"
        assertFalse(PageErrorLogic.isMuseErrorPage(chat, hasChatInput = true))
        assertTrue(PageErrorLogic.isMuseErrorPage(chat, hasChatInput = false))
        assertFalse(PageErrorLogic.isMuseErrorPage("Halo, apa kabar?"))
        assertFalse(PageErrorLogic.isMuseErrorPage(""))
        assertFalse(PageErrorLogic.isMuseErrorPage(null))
        // Judul saja tanpa tombol bukan layar error.
        assertFalse(PageErrorLogic.isMuseErrorPage("Ada masalah"))
    }

    @Test
    fun `error koneksi dibedakan dari error lain`() {
        assertTrue(PageErrorLogic.isConnectionError(-2)) // host lookup
        assertTrue(PageErrorLogic.isConnectionError(-8)) // timeout
        assertTrue(PageErrorLogic.isConnectionError(-6)) // connect
        assertFalse(PageErrorLogic.isConnectionError(-3)) // auth
        assertFalse(PageErrorLogic.isConnectionError(-12)) // bad url
        assertTrue(
            PageErrorLogic.messageFor(-8, "pearl").contains("koneksi"),
        )
        assertTrue(
            PageErrorLogic.messageFor(-12, "pearl").contains("gagal dimuat"),
        )
    }

    @Test
    fun `penanda webview dibuang dari user agent`() {
        val ua = "Mozilla/5.0 (Linux; Android 14; SM-X710 Build/UP1A; wv) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 " +
            "Chrome/120.0.0.0 Mobile Safari/537.36"
        val clean = PageErrorLogic.cleanUserAgent(ua)!!
        assertFalse(clean.contains("; wv"))
        assertTrue(clean.contains("SM-X710 Build/UP1A)"))
        assertEquals(null, PageErrorLogic.cleanUserAgent(null))
        assertEquals("", PageErrorLogic.cleanUserAgent(""))
    }
}
