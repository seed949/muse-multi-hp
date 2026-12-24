package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cermin tes saringan ekstensi auto-approve-seed (9/9) + penjaga label. */
class AutoApproveLogicTest {
    private val s = AutoApproveLogic.Settings(
        enabled = true,
        trustedSites = listOf("youtube.com"),
        trustedActions = listOf("post"),
    )
    @Test fun uangTidakPernahAuto() =
        assertFalse(AutoApproveLogic.decide("Checkout Rp50.000 youtube.com", "youtube.com", s).auto)
    @Test fun rugiTidakPernahAuto() =
        assertFalse(AutoApproveLogic.decide("Hapus permanen akun youtube.com", "youtube.com", s).auto)
    @Test fun shopeeMintaIzin() =
        assertFalse(AutoApproveLogic.decide("Upload shopee.co.id", "shopee.co.id", s).auto)
    @Test fun facebookUtamaMintaIzin() =
        assertFalse(AutoApproveLogic.decide("Komen facebook.com", "facebook.com", s).auto)
    @Test fun emailMintaIzin() =
        assertFalse(AutoApproveLogic.decide("Login mail.google.com", "mail.google.com", s).auto)
    @Test fun akunBolehJalan() =
        assertTrue(AutoApproveLogic.decide("Upload Low Budget youtube.com", "youtube.com", s).auto)
    @Test fun tiktokSeed10270Boleh() =
        assertTrue(AutoApproveLogic.decide("Komen @seed10270 tiktok.com", "tiktok.com", s).auto)
    @Test fun baruBelumDipercayaBerhenti() =
        assertFalse(AutoApproveLogic.decide("Buka situs contoh.com", "contoh.com", s).auto)
    @Test fun matiTidakJalan() =
        assertFalse(AutoApproveLogic.decide("Upload Low Budget", "",
            AutoApproveLogic.Settings(enabled = false)).auto)
    @Test fun hanyaAllowSekaliBukanAlways() {
        assertTrue(AutoApproveLogic.isAllowOnceLabel("Allow"))
        assertTrue(AutoApproveLogic.isAllowOnceLabel("Izinkan"))
        assertFalse(AutoApproveLogic.isAllowOnceLabel("Always allow"))
        assertFalse(AutoApproveLogic.isAllowOnceLabel("Allow everything"))
    }
    @Test fun alasanJelas() {
        assertEquals("uang", AutoApproveLogic.decide("Bayar sekarang", "", s).reason)
        assertEquals("akun pengecualian",
            AutoApproveLogic.decide("Upload saldo ShopeePay", "", s).reason)
    }
}
