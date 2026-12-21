package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.16.1: bug unduhan — batal harus menghilangkan bar, unduh saat video muter. */
class DownloadFixTest {

    // ---- Sesi unduhan: batal langsung selesai, callback lama diabaikan ----
    @Test fun cancelFinishesSessionImmediately() {
        val s = DownloadSession()
        val gen = s.begin()
        assertTrue(s.isActive(gen))
        s.cancel()
        assertFalse(s.isActive(gen))
        assertTrue(s.wasCancelled(gen))
    }

    @Test fun staleProgressAfterCancelIgnored() {
        val s = DownloadSession()
        val gen = s.begin()
        s.cancel()
        // Kemajuan yang sudah antre di UI sebelum Batal tidak boleh
        // menghidupkan bar lagi.
        assertFalse(s.shouldShow(gen))
    }

    @Test fun newDownloadAfterCancelIsFreshGeneration() {
        val s = DownloadSession()
        val first = s.begin()
        s.cancel()
        val second = s.begin()
        assertTrue(second != first)
        assertTrue(s.shouldShow(second))
        assertFalse(s.shouldShow(first))
        assertFalse(s.wasCancelled(second))
    }

    @Test fun finishOnlyOnce() {
        val s = DownloadSession()
        val gen = s.begin()
        assertTrue(s.finish(gen))
        assertFalse(s.finish(gen))
        assertFalse(s.shouldShow(gen))
    }

    @Test fun cancelBeforeStartStillCounts() {
        // Batal diklik sebelum thread unduhan sempat jalan tidak boleh
        // terhapus oleh awal unduhan.
        val s = DownloadSession()
        val gen = s.begin()
        s.cancel()
        assertTrue(s.wasCancelled(gen))
        assertFalse(s.isActive(gen))
    }

    // ---- Redirect tautan unduhan ----
    @Test fun redirectCodes() {
        assertTrue(DownloadFix.isRedirect(301))
        assertTrue(DownloadFix.isRedirect(302))
        assertTrue(DownloadFix.isRedirect(303))
        assertTrue(DownloadFix.isRedirect(307))
        assertTrue(DownloadFix.isRedirect(308))
        assertFalse(DownloadFix.isRedirect(200))
        assertFalse(DownloadFix.isRedirect(404))
    }

    @Test fun cookieOnlyToSameHost() {
        assertTrue(DownloadFix.keepCookie("https://muse.ai/f.mp4", "https://muse.ai/g.mp4"))
        assertFalse(DownloadFix.keepCookie("https://muse.ai/f.mp4", "https://cdn.example.com/f.mp4"))
        assertFalse(DownloadFix.keepCookie("bukan url", "https://muse.ai/g.mp4"))
    }

    // ---- Streaming tidak bisa diunduh sebagai file ----
    @Test fun streamingUrlsDetected() {
        assertTrue(DownloadFix.isStreamingUrl("https://x.example.com/live/playlist.m3u8?token=1"))
        assertTrue(DownloadFix.isStreamingUrl("https://x.example.com/manifest.mpd"))
        assertFalse(DownloadFix.isStreamingUrl("https://x.example.com/video.mp4"))
        assertFalse(DownloadFix.isStreamingUrl("https://x.example.com/foto.jpg"))
    }

    // ---- Percobaan ulang hanya kegagalan sementara ----
    @Test fun retryOnlyTransient() {
        assertTrue(DownloadFix.shouldRetry(httpCode = null, cancelled = false, attempt = 0))
        assertTrue(DownloadFix.shouldRetry(httpCode = 503, cancelled = false, attempt = 0))
        assertFalse(DownloadFix.shouldRetry(httpCode = 404, cancelled = false, attempt = 0))
        assertFalse(DownloadFix.shouldRetry(httpCode = 403, cancelled = false, attempt = 0))
        assertFalse(DownloadFix.shouldRetry(httpCode = null, cancelled = true, attempt = 0))
        assertFalse(DownloadFix.shouldRetry(httpCode = null, cancelled = false, attempt = 1))
    }

    // ---- Pesan gagal jujur Bahasa Indonesia ----
    @Test fun friendlyErrors() {
        assertTrue(DownloadFix.friendlyError(403).contains("menolak"))
        assertTrue(DownloadFix.friendlyError(404).contains("tidak ditemukan"))
        assertTrue(DownloadFix.friendlyError(null).contains("jaringan"))
        assertTrue(DownloadFix.streamingMessage().contains("streaming"))
        assertEquals("unduhan dibatalkan", DownloadFix.CANCELLED_MESSAGE)
    }

    // ---- Potongan blob ----
    @Test fun blobChunkCount() {
        assertEquals(0, DownloadFix.chunkCount(0))
        assertEquals(1, DownloadFix.chunkCount(1))
        assertEquals(1, DownloadFix.chunkCount(DownloadFix.BLOB_CHUNK_BYTES.toLong()))
        assertEquals(2, DownloadFix.chunkCount(DownloadFix.BLOB_CHUNK_BYTES.toLong() + 1))
    }

    @Test fun blobProgressPercent() {
        assertEquals(50, DownloadFix.percentOf(50, 100))
        assertEquals(-1, DownloadFix.percentOf(50, 0))
        assertEquals(100, DownloadFix.percentOf(200, 100))
        assertNull(DownloadFix.percentOfOrNull(-1, 100))
    }

    // ---- Penjaga unduhan berulang v0.16.9 ----
    @Test fun downloadUrlsNotRememberedAsLastPage() {
        assertTrue(DownloadGuard.isLikelyDownloadUrl("blob:https://muse.ai/abc"))
        assertTrue(DownloadGuard.isLikelyDownloadUrl("data:video/mp4;base64,AAAA"))
        assertTrue(
            DownloadGuard.isLikelyDownloadUrl(
                "https://cdn.example.com/files/video.mp4?sig=xyz",
            ),
        )
        assertTrue(
            DownloadGuard.isLikelyDownloadUrl(
                "https://muse.ai/api/attachments/123/download",
            ),
        )
        assertFalse(
            DownloadGuard.shouldRememberAsLastPage(
                "https://cdn.example.com/files/video.mp4",
            ),
        )
    }

    @Test fun chatPagesRememberedAsLastPage() {
        assertTrue(
            DownloadGuard.shouldRememberAsLastPage("https://muse.ai/chat/abc-123"),
        )
        assertTrue(DownloadGuard.shouldRememberAsLastPage("https://muse.ai/"))
        assertFalse(DownloadGuard.shouldRememberAsLastPage(null))
        assertFalse(DownloadGuard.shouldRememberAsLastPage(""))
    }

    @Test fun recentDownloadDedupeWindow() {
        val guard = RecentDownloads(windowMs = 15_000)
        assertTrue(guard.shouldStart("https://x/file.mp4", nowMs = 1_000))
        // Terpicu ulang 2 detik kemudian: ditolak.
        assertFalse(guard.shouldStart("https://x/file.mp4", nowMs = 3_000))
        // File lain tetap boleh.
        assertTrue(guard.shouldStart("https://x/lain.mp4", nowMs = 3_000))
        // Unduh ulang sengaja setelah jeda wajar: boleh.
        assertTrue(guard.shouldStart("https://x/file.mp4", nowMs = 20_000))
    }
}
