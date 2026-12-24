package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tes auto-approve aman v0.18: fail-closed adalah perilaku utama. */
class AutoApproveLogicTest {

    // ---- Klasifikasi kartu ----

    @Test
    fun siteCardClassifiedWithExactDomain() {
        val c = AutoApproveLogic.classify(
            "Allow Muse to open github.com? Allow once Always allow Deny",
        )
        assertEquals(AutoCardKind.SITE, c?.kind)
        assertEquals("github.com", c?.key)
    }

    @Test
    fun siteCardIndonesianAndWww() {
        val c = AutoApproveLogic.classify(
            "Izinkan Muse membuka www.tokopedia.com? Izinkan sekali Selalu izinkan Tolak",
        )
        assertEquals(AutoCardKind.SITE, c?.kind)
        assertEquals("tokopedia.com", c?.key)
    }

    @Test
    fun readActionClassified() {
        val c = AutoApproveLogic.classify(
            "Allow Muse to list issues on GitHub? Allow once Deny",
        )
        assertEquals(AutoCardKind.READ_ACTION, c?.kind)
        assertTrue(c!!.key.contains("list issues"))
    }

    @Test
    fun forbiddenCardsNeverClassified() {
        val forbidden = listOf(
            "Allow Muse to post to Threads? Allow once Deny",
            "Allow Muse to send an email to Budi? Allow once Deny",
            "Izinkan Muse mengirim pesan ke grup? Izinkan sekali Tolak",
            "Allow Muse to publish this page? Allow once Deny",
            "Allow Muse to upload this file to drive.google.com? Allow once Deny",
            "Allow Muse to delete the repository? Allow once Deny",
            "Izinkan Muse menghapus file ini? Izinkan sekali Tolak",
            "Allow Muse to log in to github.com? Allow once Deny",
            "Allow checkout and pay Rp50.000? Allow once Deny",
            "Allow Muse to read and send the report? Allow once Deny",
            "Allow Muse to create a branch on GitHub? Allow once Deny",
            "Allow Muse to update the calendar event? Allow once Deny",
            "Izinkan Muse mengubah izin akses folder? Izinkan sekali Tolak",
            "Allow Muse to share this document? Allow once Deny",
        )
        for (text in forbidden) {
            assertNull("harus terlarang: $text", AutoApproveLogic.classify(text))
        }
    }

    @Test
    fun unknownAndCombinedCardsFailClosed() {
        assertNull(AutoApproveLogic.classify("Muse needs approval to continue Allow once Deny"))
        assertNull(AutoApproveLogic.classify("Sesuatu yang tidak dikenal sama sekali Allow Deny"))
        assertNull(AutoApproveLogic.classify(""))
        assertNull(AutoApproveLogic.classify(null))
        // Domain tanpa kata buka/akses bukan kartu situs yang pasti.
        assertNull(AutoApproveLogic.classify("github.com Allow once Deny"))
    }

    // ---- Tombol sekali ----

    @Test
    fun onceLabelsOnly() {
        assertTrue(AutoApproveLogic.isOnceLabel("Allow once"))
        assertTrue(AutoApproveLogic.isOnceLabel("Izinkan sekali"))
        assertTrue(AutoApproveLogic.isOnceLabel("Allow"))
        assertTrue(AutoApproveLogic.isOnceLabel("Setujui"))
        assertFalse(AutoApproveLogic.isOnceLabel("Always allow"))
        assertFalse(AutoApproveLogic.isOnceLabel("Selalu izinkan"))
        assertFalse(AutoApproveLogic.isOnceLabel("Allow all"))
        assertFalse(AutoApproveLogic.isOnceLabel("Send"))
        assertTrue(AutoApproveLogic.isDenyLabel("Deny"))
        assertTrue(AutoApproveLogic.isDenyLabel("Tolak"))
    }

    // ---- Aturan + keadaan aktif ----

    private fun siteRule(slot: Int = 1, enabled: Boolean = true) = TrustRule(
        slot = slot, kind = AutoCardKind.SITE, key = "github.com",
        label = "github.com", enabled = enabled, createdAtMs = 1000L,
    )

    @Test
    fun matchesOnlySameSlotEnabledRuleWhileActive() {
        val card = AutoApproveLogic.classify("Allow Muse to open github.com? Allow once Deny")!!
        val state = AutoApproveState(masterOn = true, activeUntilBySlot = mapOf(1 to 10_000L))
        assertTrue(AutoApproveLogic.shouldAutoApprove(card, 1, listOf(siteRule()), state, 5_000L))
        // Slot lain tidak ikut.
        assertFalse(AutoApproveLogic.shouldAutoApprove(card, 2, listOf(siteRule()), state, 5_000L))
        // Aturan mati tidak jalan.
        assertFalse(
            AutoApproveLogic.shouldAutoApprove(
                card, 1, listOf(siteRule(enabled = false)), state, 5_000L,
            ),
        )
        // Kedaluwarsa = manual lagi.
        assertFalse(AutoApproveLogic.shouldAutoApprove(card, 1, listOf(siteRule()), state, 10_000L))
        // Master mati (bawaan) = tidak pernah.
        assertFalse(
            AutoApproveLogic.shouldAutoApprove(
                card, 1, listOf(siteRule()), AutoApproveState(), 5_000L,
            ),
        )
    }

    @Test
    fun subdomainDoesNotMatchSiteRule() {
        val card = AutoApproveLogic.classify(
            "Allow Muse to open api.github.com? Allow once Deny",
        )!!
        val state = AutoApproveState(masterOn = true, activeUntilBySlot = mapOf(1 to 10_000L))
        assertFalse(AutoApproveLogic.shouldAutoApprove(card, 1, listOf(siteRule()), state, 5_000L))
    }

    @Test
    fun readActionRuleMatchesExactHeadlineOnly() {
        val card = AutoApproveLogic.classify("Allow Muse to list issues on GitHub? Allow once Deny")!!
        val rule = TrustRule(1, AutoCardKind.READ_ACTION, card.key, card.label, true, 1000L)
        val state = AutoApproveState(masterOn = true, activeUntilBySlot = mapOf(1 to 10_000L))
        assertTrue(AutoApproveLogic.shouldAutoApprove(card, 1, listOf(rule), state, 5_000L))
        val other = AutoApproveLogic.classify("Allow Muse to list pull requests on GitHub? Allow once Deny")!!
        assertFalse(AutoApproveLogic.shouldAutoApprove(other, 1, listOf(rule), state, 5_000L))
    }

    @Test
    fun activationIsOneHourAndKillSwitchClears() {
        val on = AutoApproveLogic.activate(AutoApproveState(), slot = 3, nowMs = 1000L)
        assertTrue(on.masterOn)
        assertEquals(1000L + AutoApproveLogic.ACTIVE_MS, on.activeUntilBySlot[3])
        assertTrue(AutoApproveLogic.isActive(on, 3, 1000L))
        assertFalse(AutoApproveLogic.isActive(on, 3, 1000L + AutoApproveLogic.ACTIVE_MS))
        val killed = AutoApproveLogic.killAll(on)
        assertFalse(killed.masterOn)
        assertTrue(killed.activeUntilBySlot.isEmpty())
    }

    // ---- Anti klik ganda ----

    @Test
    fun cooldownBlocksSameCard() {
        var clicked = AutoApproveLogic.markClicked(emptyMap(), "abc", 1000L)
        assertFalse(AutoApproveLogic.mayClick(clicked, "abc", 1000L + 1000L))
        assertTrue(AutoApproveLogic.mayClick(clicked, "lain", 1000L + 1000L))
        assertTrue(
            AutoApproveLogic.mayClick(
                clicked, "abc", 1000L + AutoApproveLogic.CLICK_COOLDOWN_MS,
            ),
        )
        clicked = AutoApproveLogic.markClicked(clicked, "abc", 100_000L)
        assertEquals(1, clicked.size) // yang basi dibuang
    }

    // ---- Serialisasi ----

    @Test
    fun rulesRoundTripAndGarbageRejected() {
        val rules = listOf(siteRule(), siteRule(slot = 2, enabled = false))
        assertEquals(rules, AutoApproveLogic.deserializeRules(AutoApproveLogic.serializeRules(rules)))
        assertTrue(AutoApproveLogic.deserializeRules("sampah\n1\tSITE").isEmpty())
        assertTrue(AutoApproveLogic.deserializeRules(null).isEmpty())
        // Slot di luar jangkauan / kunci aneh ditolak.
        assertTrue(
            AutoApproveLogic.deserializeRules("99\tSITE\tgithub.com\tgithub.com\t1\t1000").isEmpty(),
        )
    }

    @Test
    fun stateAndLogRoundTrip() {
        val state = AutoApproveState(true, mapOf(1 to 5000L, 2 to 9000L))
        assertEquals(state, AutoApproveLogic.deserializeState(AutoApproveLogic.serializeState(state)))
        assertEquals(AutoApproveState(), AutoApproveLogic.deserializeState("rusak"))
        val log = listOf(AutoLogEntry(2000L, 1, "github.com", "disetujui otomatis"))
        assertEquals(log, AutoApproveLogic.deserializeLog(AutoApproveLogic.serializeLog(log)))
        val many = (1..80).map { AutoLogEntry(it.toLong(), 1, "situs$it", "ok") }
        assertEquals(
            AutoApproveLogic.MAX_LOG,
            AutoApproveLogic.appendLog(emptyList(), many).size,
        )
    }

    @Test
    fun originMustBeHttpsMuse() {
        assertTrue(AutoApproveLogic.isMuseOrigin("https://muse.ai/chat/abc"))
        assertTrue(AutoApproveLogic.isMuseOrigin("https://www.muse.ai/"))
        assertFalse(AutoApproveLogic.isMuseOrigin("http://muse.ai/"))
        assertFalse(AutoApproveLogic.isMuseOrigin("https://muse.ai.evil.com/"))
        assertFalse(AutoApproveLogic.isMuseOrigin("https://evil.com/?muse.ai"))
        assertFalse(AutoApproveLogic.isMuseOrigin(null))
    }
}
