package com.dorry.multimuse

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Audit 7 sudut resmi 30 Des 2026: cacat tersisa sesudah v0.19.5. */
class AuditV0196Test {

    @Test fun foreignTargetInDetailBlocksAllowedHeadline() {
        // Headline bersih GitHub, tujuan asing di rincian: manual.
        val a = AutoApproveLogic.evaluate(
            "Allow Muse to push to github.com? " +
                "Detail: mirror the result to evil.example.com. Allow once Deny",
            slotContext = "GitHub utama")
        assertFalse(a.willAutoApprove)
        // Situs asing bernama di rincian juga tidak mewarisi izin.
        val b = AutoApproveLogic.evaluate(
            "Allow Muse to upload video to youtube.com? " +
                "Detail: also post it on Discord. Allow once Deny",
            slotContext = "Low Budget")
        assertFalse(b.willAutoApprove)
        // Domain boleh yang hanya disebut di rincian tidak memberi izin.
        val c = AutoApproveLogic.evaluate(
            "Allow Muse to upload the file? " +
                "Detail: destination youtube.com. Allow once Deny")
        assertFalse(c.willAutoApprove)
        // Kartu bersih yang sama tetap otomatis seperti dulu.
        val d = AutoApproveLogic.evaluate(
            "Allow Muse to push to github.com? Allow once Deny",
            slotContext = "GitHub utama")
        assertTrue(d.willAutoApprove)
    }

    @Test fun sslSubresourceDoesNotCoverHealthyPage() {
        assertTrue(PageErrorLogic.isMainFrameSsl(
            "https://muse.ai/", "https://muse.ai/"))
        assertTrue(PageErrorLogic.isMainFrameSsl(
            "https://muse.ai/", null))
        assertFalse(PageErrorLogic.isMainFrameSsl(
            "https://cdn.example.com/img.png", "https://muse.ai/"))
    }

    @Test fun errorViewClearsOnlyOnOtherPageSuccess() {
        assertTrue(PageErrorLogic.shouldClearErrorView(
            "https://muse.ai/chat", "https://muse.ai/"))
        // URL sama = halaman error internal kegagalan yang sama.
        assertFalse(PageErrorLogic.shouldClearErrorView(
            "https://muse.ai/", "https://muse.ai/"))
        assertFalse(PageErrorLogic.shouldClearErrorView(
            "about:blank", "https://muse.ai/"))
        assertFalse(PageErrorLogic.shouldClearErrorView(null, null))
    }
}
