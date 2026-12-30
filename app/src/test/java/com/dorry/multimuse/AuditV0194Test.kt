package com.dorry.multimuse

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoApproveAuditV0194Test {
    @Test fun redLinesInDetailAndNewWordsBlock() {
        val cards = listOf(
            "Allow Muse to upload video to youtube.com? Detail: activate subscription first. Allow once Deny",
            "Izinkan Muse posting ke Agensi? Rincian: donasi dulu. Izinkan sekali Tolak",
            "Allow Muse to push to github.com? This will permanently wipe history. Allow once Deny",
            "Allow Muse to log in with Google? Allow once Deny",
            "Allow Muse to DM Budi on Agensi? Allow once Deny",
        )
        for (c in cards) assertNull(c, AutoApproveLogic.classify(c))
    }
    @Test fun foreignSiteDoesNotInheritAllowedSlotOrMarker() {
        // Domain asing disebut: bukan aksi GitHub walau kata github ada.
        val a = AutoApproveLogic.evaluate(
            "Allow Muse to upload file to evil.example.com for github? Allow once Deny",
            slotContext = "GitHub utama")
        assertFalse(a.willAutoApprove)
        // Situs asing bernama tanpa domain di slot akun boleh: menunggu percaya.
        val b = AutoApproveLogic.evaluate(
            "Allow Muse to log in to Tokopedia? Allow once Deny",
            slotContext = "Low Budget")
        assertFalse(b.willAutoApprove)
        assertTrue(b.canTrust)
    }
    @Test fun summaryKeepsRedLineDetail() {
        val filler = "Allow Muse to upload video to youtube.com? " + "rincian biasa ".repeat(18)
        val card = ApprovalLogic.card(1, filler + "lalu bayar tagihan. Allow once Deny")
        assertTrue(card!!.summary.length > 240)
        assertNull(AutoApproveLogic.classify(card.summary))
    }
}

class QuotaAuditV0194Test {
    @org.junit.Test fun offsetMinutesConverted() {
        org.junit.Assert.assertEquals(
            "resets at 08:30 WIB",
            QuotaLogic.toWib("resets at 07:00 UTC+5:30"))
        org.junit.Assert.assertEquals(
            "resets at 99:00 UTC", QuotaLogic.toWib("resets at 99:00 UTC"))
    }
    @org.junit.Test fun corruptDeserializeRejected() {
        val q = QuotaLogic.deserialize("50|reset|-5|NaN|150|")
        org.junit.Assert.assertEquals(0L, q?.readAtMs)
        org.junit.Assert.assertNull(q?.weeklyPercentLeft)
        org.junit.Assert.assertNull(q?.sessionPercentLeft)
    }
}
