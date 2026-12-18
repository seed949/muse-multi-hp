package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlotFeaturesTest {
    @Test fun proxyParseFormats() {
        assertEquals(
            ProxyConf("http", "127.0.0.1", 7890, null, null),
            ProxyLogic.parse("127.0.0.1:7890"),
        )
        assertEquals(
            ProxyConf("socks5", "proxy.contoh.id", 1080, "seed", "rahasia"),
            ProxyLogic.parse("socks5://seed:rahasia@proxy.contoh.id:1080"),
        )
        assertEquals(
            ProxyConf("https", "1.2.3.4", 3129, "u", "p@ss"),
            ProxyLogic.parse("https://u:p%40ss@1.2.3.4:3129"),
        )
        assertNull(ProxyLogic.parse(""))
        assertNull(ProxyLogic.parse("bukan proxy"))
        assertNull(ProxyLogic.parse("http://host:99999"))
        assertNull(ProxyLogic.parse("ftp://host:21"))
    }

    @Test fun proxyMaskedNeverShowsPassword() {
        val masked = ProxyLogic.masked(ProxyConf("http", "1.2.3.4", 8080, "seed", "rahasia"))
        assertTrue(masked.contains("1.2.3.4:8080"))
        assertFalse(masked.contains("rahasia"))
        assertEquals("http://1.2.3.4:8080", ProxyLogic.ruleUrl(ProxyConf("http", "1.2.3.4", 8080, "s", "r")))
        assertEquals("socks://1.2.3.4:1080", ProxyLogic.ruleUrl(ProxyConf("socks5", "1.2.3.4", 1080, null, null)))
    }

    @Test fun searchMatchesNameAndLabel() {
        assertTrue(SpaceSearch.matches("Peach", "kerja", "pea"))
        assertTrue(SpaceSearch.matches("Peach", "kerja", "KERJA"))
        assertTrue(SpaceSearch.matches("Peach", "", "  "))
        assertFalse(SpaceSearch.matches("Peach", "kerja", "cez"))
    }

    @Test fun reorderMovesItem() {
        assertEquals(listOf("b", "c", "a"), Reorder.move(listOf("a", "b", "c"), 0, 2))
        assertEquals(listOf("c", "a", "b"), Reorder.move(listOf("a", "b", "c"), 2, 0))
        assertEquals(listOf("a", "b"), Reorder.move(listOf("a", "b"), 0, 9))
    }

    @Test fun downloadKindAndFolder() {
        assertEquals(DownloadKind.IMAGE, DownloadLogic.kind("image/png", "x.bin"))
        assertEquals(DownloadKind.VIDEO, DownloadLogic.kind(null, "klip.MP4"))
        assertEquals(DownloadKind.FILE, DownloadLogic.kind("application/pdf", "a.pdf"))
        assertEquals("Pictures/MuseMulti", DownloadLogic.relativeFolder(DownloadKind.IMAGE))
        assertEquals("Movies/MuseMulti", DownloadLogic.relativeFolder(DownloadKind.VIDEO))
        assertEquals("Download/MuseMulti", DownloadLogic.relativeFolder(DownloadKind.FILE))
        assertEquals("nama_aman_.png", DownloadLogic.safeFileName("nama/aman?.png"))
    }

    @Test fun loginStatusFromCookieNamesOnly() {
        assertEquals(LoginState.LOGGED_IN, LoginStatus.fromCookieHeader("a=1; hatch_sess=xyz; b=2"))
        assertEquals(LoginState.LOGGED_OUT, LoginStatus.fromCookieHeader("a=1; b=2"))
        assertEquals(LoginState.UNKNOWN, LoginStatus.fromCookieHeader(null))
        assertEquals("Sudah login", LoginStatus.label(LoginState.LOGGED_IN))
    }

    @Test fun themeSyncDarkOnlyForDarkTheme() {
        assertTrue(ThemeSync.isDark("dark"))
        assertFalse(ThemeSync.isDark("pink"))
        assertFalse(ThemeSync.isDark(null))
    }
}
