package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExitIpLogicTest {
    @Test fun extractIpv4FromEchoBody() {
        assertEquals("172.241.7.163", ExitIpLogic.extractIp("172.241.7.163"))
        assertEquals("172.241.7.163", ExitIpLogic.extractIp("  172.241.7.163\n"))
    }

    @Test fun extractIpFromHttpResponseWithHeaders() {
        val raw = "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\n" +
            "Content-Length: 13\r\n\r\n172.241.7.163"
        assertEquals("172.241.7.163", ExitIpLogic.extractIp(raw))
    }

    @Test fun extractIpRejectsGarbage() {
        assertNull(ExitIpLogic.extractIp(""))
        assertNull(ExitIpLogic.extractIp("bukan ip"))
        assertNull(ExitIpLogic.extractIp("999.1.1.1"))
        assertNull(ExitIpLogic.extractIp(null))
    }

    @Test fun extractIpv6() {
        assertEquals("2001:db8::1", ExitIpLogic.extractIp("2001:db8::1"))
    }

    @Test fun messageShowsExitIp() {
        val msg = ExitIpLogic.message(123, "http://seedproxy@host:27411", "172.241.7.163")
        assertTrue(msg.contains("Proxy jalan (123 ms)"))
        assertTrue(msg.contains("IP keluar: 172.241.7.163"))
    }

    @Test fun messageWhenIpUnknownStillSuccess() {
        val msg = ExitIpLogic.message(123, "http://seedproxy@host:27411", null)
        assertTrue(msg.contains("Proxy jalan (123 ms)"))
        assertTrue(msg.contains("IP keluar tidak terdeteksi"))
    }
}

class DockLogicTest {
    @org.junit.Test fun dockIconsFitScreenWidth() {
        // 7 slot + Discord = 8 ikon di layar 360dp harus muat semua.
        val size = DockLogic.iconSizeDp(360, 8)
        val total = 8 * size + 7 * DockLogic.GAP_DP + 16 + 16
        org.junit.Assert.assertTrue("total $total > 360", total <= 360)
        org.junit.Assert.assertTrue(size >= 32)
    }

    @org.junit.Test fun dockIconsStayBigWhenFew() {
        org.junit.Assert.assertEquals(52, DockLogic.iconSizeDp(360, 3))
        org.junit.Assert.assertEquals(52, DockLogic.iconSizeDp(800, 8))
    }
}

class PasteLogicTest {
    @org.junit.Test fun pasteMimeAndName() {
        org.junit.Assert.assertTrue(PasteLogic.isImageMime("image/png"))
        org.junit.Assert.assertFalse(PasteLogic.isImageMime("text/plain"))
        org.junit.Assert.assertFalse(PasteLogic.isImageMime(null))
        org.junit.Assert.assertEquals("tempel-123.jpg", PasteLogic.fileName("image/jpeg", 123))
        org.junit.Assert.assertEquals("tempel-123.png", PasteLogic.fileName("image/png", 123))
    }

    @org.junit.Test fun pasteScriptCarriesFileAndPasteEvent() {
        val js = PasteLogic.jsScript("QUJD", "image/png", "tempel-1.png")
        org.junit.Assert.assertTrue(js.contains("atob('QUJD')"))
        org.junit.Assert.assertTrue(js.contains("new File"))
        org.junit.Assert.assertTrue(js.contains("ClipboardEvent('paste'"))
        org.junit.Assert.assertTrue(js.contains("clipboardData"))
    }

    @org.junit.Test fun pasteMessagesIndonesian() {
        org.junit.Assert.assertTrue(PasteLogic.messageFor("\"paste\"").contains("ditempel"))
        org.junit.Assert.assertTrue(PasteLogic.messageFor("\"none\"").contains("Kotak chat"))
        org.junit.Assert.assertTrue(PasteLogic.messageFor(null).contains("gagal"))
    }
}

class MetallicTest {
    @org.junit.Test fun shadeLightensAndDarkens() {
        val base = 0xFFC86432.toInt() // rgb(200,100,50)
        val light = Metallic.shade(base, 1.35f)
        val dark = Metallic.shade(base, 0.5f)
        org.junit.Assert.assertTrue(((light shr 16) and 0xFF) > 200)
        org.junit.Assert.assertEquals(100, (dark shr 16) and 0xFF)
        org.junit.Assert.assertEquals(0xFF, (light ushr 24) and 0xFF)
    }
}
