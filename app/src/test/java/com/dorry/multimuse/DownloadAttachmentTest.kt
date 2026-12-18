package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * v0.16.2: unduhan lampiran video muse.ai masih gagal di HP Seed
 * (screenshot 18 Des 12.29: halaman bilang "Video diunduh", aplikasi
 * bilang "jaringan tersendat"). Pesan harus menyebut sebab persis,
 * blob tidak boleh dimuat utuh ke memori, blob URL yang dicabut
 * halaman harus tetap bisa dibaca, dan unduhan https lewat proxy
 * tidak boleh membocorkan kredensial proxy ke server tujuan.
 */
class DownloadAttachmentTest {

    // ---- Pesan gagal menyebut sebab persis (diagnosis dari screenshot) ----
    @Test fun httpErrorMessageIncludesCode() {
        assertTrue(DownloadFix.friendlyError(403).contains("403"))
        assertTrue(DownloadFix.friendlyError(404).contains("404"))
        assertTrue(DownloadFix.friendlyError(503).contains("503"))
        assertTrue(DownloadFix.friendlyError(407).contains("407"))
        assertTrue(DownloadFix.friendlyError(407).contains("proxy", ignoreCase = true))
    }

    @Test fun exceptionMessageNamesCause() {
        assertTrue(DownloadFix.errorForException(SocketTimeoutException("read timed out"))
            .contains("habis waktu", ignoreCase = true))
        assertTrue(DownloadFix.errorForException(UnknownHostException("muse.ai"))
            .contains("tidak bisa menghubungi", ignoreCase = true))
        assertTrue(DownloadFix.errorForException(SSLException("handshake"))
            .contains("SSL"))
        // Jenis error tetap disebut supaya screenshot berikutnya bisa didiagnosis.
        assertTrue(DownloadFix.errorForException(RuntimeException("x"))
            .contains("RuntimeException"))
    }

    @Test fun pageErrorSanitizedAndShort() {
        val msg = DownloadFix.pageErrorMessage("TypeError: Failed to fetch")
        assertTrue(msg.contains("Failed to fetch"))
        val long = DownloadFix.pageErrorMessage("x".repeat(500))
        assertTrue(long.length < 220)
        assertFalse(DownloadFix.pageErrorMessage("a\nb").contains("\n"))
    }

    // ---- Proxy: header auth hanya untuk http, https lewat CONNECT ----
    @Test fun proxyAuthHeaderOnlyForHttp() {
        assertTrue(DownloadFix.proxyAuthHeaderNeeded("http", "http://x.example.com/f.mp4"))
        assertFalse(DownloadFix.proxyAuthHeaderNeeded("http", "https://muse.ai/f.mp4"))
        assertFalse(DownloadFix.proxyAuthHeaderNeeded("socks5", "http://x.example.com/f.mp4"))
    }

    // ---- Resume unduhan https dengan Range ----
    @Test fun rangeHeaderOnlyWhenPartial() {
        assertNull(DownloadFix.rangeHeader(0))
        assertEquals("bytes=1024-", DownloadFix.rangeHeader(1024))
    }

    @Test fun resumeDecision() {
        // Server menghormati Range -> lanjutkan dari byte yang sudah ada.
        assertEquals(ResumeAction.APPEND, DownloadFix.resumeAction(206, 1024, "bytes 1024-2047/2048"))
        // Server mengabaikan Range dan kirim dari awal -> tulis ulang.
        assertEquals(ResumeAction.RESTART, DownloadFix.resumeAction(200, 1024, null))
        // Range tidak cocok -> mulai dari awal, jangan sambung file rusak.
        assertEquals(ResumeAction.RESTART, DownloadFix.resumeAction(206, 1024, "bytes 0-2047/2048"))
        assertEquals(ResumeAction.RESTART, DownloadFix.resumeAction(416, 1024, null))
        assertEquals(ResumeAction.FAIL, DownloadFix.resumeAction(403, 1024, null))
        assertEquals(ResumeAction.APPEND, DownloadFix.resumeAction(200, 0, null))
    }

    @Test fun contentRangeStartParsed() {
        assertEquals(1024L, DownloadFix.contentRangeStart("bytes 1024-2047/2048"))
        assertNull(DownloadFix.contentRangeStart(null))
        assertNull(DownloadFix.contentRangeStart("bukan range"))
    }

    // ---- JS blob: per potongan slice, bukan arrayBuffer utuh ----
    @Test fun blobScriptReadsInSlicesNotWholeFile() {
        val js = DownloadJs.blobDownloadScript("blob:https://muse.ai/abc", "v.mp4", "video/mp4", 262144)
        assertTrue(js.contains(".slice("))
        // arrayBuffer utuh atas seluruh blob adalah penyebab memori habis.
        assertFalse(js.contains("b.arrayBuffer()"))
        assertTrue(js.contains("SeedDownload.blobChunk"))
        assertTrue(js.contains("SeedDownload.failed"))
    }

    @Test fun blobScriptUsesRegistryBeforeFetch() {
        val js = DownloadJs.blobDownloadScript("blob:https://muse.ai/abc", "v.mp4", "video/mp4", 262144)
        // Blob yang URL-nya sudah dicabut halaman tetap ada di registry.
        assertTrue(js.contains("__seedBlobs"))
    }

    @Test fun hookScriptDelaysRevokeAndRegistersBlobs() {
        val js = DownloadJs.hookScript()
        assertTrue(js.contains("createObjectURL"))
        assertTrue(js.contains("revokeObjectURL"))
        assertTrue(js.contains("__seedBlobs"))
        // Hook hanya dipasang sekali per halaman.
        assertTrue(js.contains("__seedDownloadHook"))
    }
}
