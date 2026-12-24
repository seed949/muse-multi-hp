package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tes saringan auto-approve aturan Seed (25 Des 2026 01.25–01.27,
 * ditambah @jeruk.peres44 05.33, penegasan Gmail/Shopee utama/
 * Facebook 05.34, GitHub boleh asal ada laporan aktivitas 05.35):
 * hanya yang sepele; uang/rugi tidak pernah otomatis; upload/komen/
 * login boleh untuk akun boleh; akun pengecualian tetap minta izin;
 * situs/aksi baru menunggu Seed (only what I trust); hanya Allow
 * sekali; saklar hidup/mati jelas; log aktivitas kelihatan.
 */
class AutoApproveLogicTest {

    private val on = AutoApproveState(masterOn = true)

    private fun auto(text: String, slot: Int = 1, rules: List<TrustRule> = emptyList(),
                     state: AutoApproveState = on): Boolean {
        val card = AutoApproveLogic.classify(text) ?: return false
        return AutoApproveLogic.shouldAutoApprove(card, slot, rules, state, 5_000L)
    }

    // ---- Uang / rugi: tidak pernah otomatis ----

    @Test
    fun moneyNeverAuto() {
        val cards = listOf(
            "Allow checkout and pay Rp50.000? Allow once Deny",
            "Allow Muse to buy this item on youtube.com? Allow once Deny",
            "Izinkan Muse membayar tagihan? Izinkan sekali Tolak",
            "Allow Muse to deposit \$10 to Agensi? Allow once Deny",
            "Allow Muse to top up ShopeePay? Allow once Deny",
            "Allow Muse to place an order? Allow once Deny",
            "Izinkan Muse transfer ke rekening? Izinkan sekali Tolak",
        )
        for (text in cards) assertNull("uang harus manual: $text", AutoApproveLogic.classify(text))
    }

    @Test
    fun lossNeverAuto() {
        val cards = listOf(
            "Allow Muse to delete the repository on github.com? Allow once Deny",
            "Izinkan Muse menghapus repo di GitHub? Izinkan sekali Tolak",
            "Allow Muse to delete this video on youtube.com? Allow once Deny",
            "Izinkan Muse mengubah kata sandi? Izinkan sekali Tolak",
            "Allow Muse to withdraw funds from Agensi? Allow once Deny",
            "Izinkan Muse tarik dana pencairan? Izinkan sekali Tolak",
            "Allow Muse to read the OTP code? Allow once Deny",
        )
        for (text in cards) assertNull("rugi harus manual: $text", AutoApproveLogic.classify(text))
    }

    // ---- Akun pengecualian: tetap minta izin Seed ----

    @Test
    fun exceptionAccountsNeverAuto() {
        val cards = listOf(
            "Allow Muse to log in to gmail.com? Allow once Deny",
            "Izinkan Muse login ke Gmail? Izinkan sekali Tolak",
            "Allow Muse to open mail.google.com? Allow once Deny",
            "Allow Muse to log in to shopee.co.id? Allow once Deny",
            "Izinkan Muse membuka Shopee? Izinkan sekali Tolak",
            "Allow Muse to log in to facebook.com? Allow once Deny",
            "Izinkan Muse komen di Facebook? Izinkan sekali Tolak",
            "Allow Muse to post to Threads? Allow once Deny",
            "Allow Muse to open instagram.com? Allow once Deny",
            "Allow Muse to send an email to Budi? Allow once Deny",
        )
        for (text in cards) assertNull("pengecualian harus manual: $text", AutoApproveLogic.classify(text))
    }

    // ---- Akun boleh: upload/komen/login jalan saat saklar hidup ----

    @Test
    fun allowedAccountsAutoWhenSwitchOn() {
        assertTrue(auto("Allow Muse to upload a video to youtube.com for Low Budget? Allow once Deny"))
        assertTrue(auto("Izinkan Muse mengunggah video Multy 01 ke youtube.com? Izinkan sekali Tolak"))
        assertTrue(auto("Allow Muse to comment on youtube.com as Low Budget? Allow once Deny"))
        assertTrue(auto("Allow Muse to log in to youtube.com? Allow once Deny"))
        assertTrue(auto("Allow Muse to upload a video to tiktok.com as @seed10270? Allow once Deny"))
        assertTrue(auto("Izinkan Muse komen di TikTok @jeruk.peres44? Izinkan sekali Tolak"))
        assertTrue(auto("Allow Muse to log in to tiktok.com as jeruk.peres44? Allow once Deny"))
        assertTrue(auto("Allow Muse to post on zoyalink.com? Allow once Deny"))
        assertTrue(auto("Izinkan Muse login ke Agensi? Izinkan sekali Tolak"))
        assertTrue(auto("Allow Muse to open github.com? Allow once Deny"))
        assertTrue(auto("Allow Muse to comment on github.com? Allow once Deny"))
        assertTrue(auto("Izinkan Muse login ke GitHub? Izinkan sekali Tolak"))
    }

    @Test
    fun switchOffNothingAuto() {
        val off = AutoApproveState(masterOn = false)
        assertFalse(auto("Allow Muse to upload a video to youtube.com for Low Budget? Allow once Deny", state = off))
        assertFalse(auto("Allow Muse to open github.com? Allow once Deny", state = off))
        // Bawaan mati.
        assertFalse(AutoApproveState().masterOn)
    }

    // ---- Only what I trust: baru menunggu, dipercaya Seed jalan ----

    @Test
    fun newSiteOrActionWaitsForSeed() {
        assertFalse(auto("Allow Muse to open contoh.com? Allow once Deny"))
        assertFalse(auto("Allow Muse to upload a file to drive.google.com? Allow once Deny"))
        assertFalse(auto("Allow Muse to comment on contoh.com? Allow once Deny"))
        assertFalse(auto("Muse needs approval to continue Allow once Deny"))
        assertNull(AutoApproveLogic.classify(""))
        assertNull(AutoApproveLogic.classify(null))
    }

    @Test
    fun trustedRuleRunsOnlySameSlot() {
        val card = AutoApproveLogic.classify("Allow Muse to open contoh.com? Allow once Deny")!!
        val rule = TrustRule(1, card.kind, card.key, card.label, true, 1000L)
        assertTrue(AutoApproveLogic.shouldAutoApprove(card, 1, listOf(rule), on, 5_000L))
        assertFalse(AutoApproveLogic.shouldAutoApprove(card, 2, listOf(rule), on, 5_000L))
        assertFalse(
            AutoApproveLogic.shouldAutoApprove(
                card, 1, listOf(rule.copy(enabled = false)), on, 5_000L,
            ),
        )
        // Subdomain bukan situs yang sama.
        val sub = AutoApproveLogic.classify("Allow Muse to open api.contoh.com? Allow once Deny")!!
        assertFalse(AutoApproveLogic.shouldAutoApprove(sub, 1, listOf(rule), on, 5_000L))
    }

    @Test
    fun trustedWorkActionExactHeadlineOnly() {
        val card = AutoApproveLogic.classify(
            "Allow Muse to upload a file to drive.google.com? Allow once Deny",
        )!!
        val rule = TrustRule(1, card.kind, card.key, card.label, true, 1000L)
        assertTrue(AutoApproveLogic.shouldAutoApprove(card, 1, listOf(rule), on, 5_000L))
        val other = AutoApproveLogic.classify(
            "Allow Muse to upload a photo to drive.google.com? Allow once Deny",
        )!!
        assertFalse(AutoApproveLogic.shouldAutoApprove(other, 1, listOf(rule), on, 5_000L))
    }

    @Test
    fun siteCardClassifiedWithExactDomain() {
        val c = AutoApproveLogic.classify(
            "Allow Muse to open github.com? Allow once Always allow Deny",
        )
        assertEquals(AutoCardKind.SITE, c?.kind)
        assertEquals("github.com", c?.key)
        val id = AutoApproveLogic.classify(
            "Izinkan Muse membuka www.tokopedia.com? Izinkan sekali Selalu izinkan Tolak",
        )
        assertEquals("tokopedia.com", id?.key)
    }

    @Test
    fun readActionClassified() {
        val c = AutoApproveLogic.classify("Allow Muse to list issues on GitHub? Allow once Deny")
        assertEquals(AutoCardKind.READ_ACTION, c?.kind)
        assertTrue(auto("Allow Muse to list issues on GitHub? Allow once Deny"))
    }

    @Test
    fun otherWriteActionsStillManual() {
        // Di luar upload/komen/login/posting akun boleh: tetap manual.
        assertNull(AutoApproveLogic.classify("Allow Muse to create a branch on GitHub? Allow once Deny"))
        assertNull(AutoApproveLogic.classify("Allow Muse to merge the pull request on github.com? Allow once Deny"))
        assertNull(AutoApproveLogic.classify("Allow Muse to send a message to the group? Allow once Deny"))
        assertNull(AutoApproveLogic.classify("Izinkan Muse mengubah izin akses folder? Izinkan sekali Tolak"))
        assertNull(AutoApproveLogic.classify("Allow Muse to share this document? Allow once Deny"))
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

    // ---- Saklar ----

    @Test
    fun switchOnOffAndKillAll() {
        val turnedOn = AutoApproveLogic.turnOn(AutoApproveState())
        assertTrue(turnedOn.masterOn)
        assertTrue(AutoApproveLogic.isActive(turnedOn, 3, 1000L))
        val killed = AutoApproveLogic.killAll(turnedOn)
        assertFalse(killed.masterOn)
        assertFalse(AutoApproveLogic.isActive(killed, 3, 1000L))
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
        assertEquals(1, clicked.size)
    }

    // ---- Serialisasi + log aktivitas ----

    @Test
    fun rulesRoundTripAndGarbageRejected() {
        val rule = TrustRule(1, AutoCardKind.SITE, "contoh.com", "contoh.com", true, 1000L)
        val rules = listOf(rule, rule.copy(slot = 2, enabled = false))
        assertEquals(rules, AutoApproveLogic.deserializeRules(AutoApproveLogic.serializeRules(rules)))
        assertTrue(AutoApproveLogic.deserializeRules("sampah\n1\tSITE").isEmpty())
        assertTrue(AutoApproveLogic.deserializeRules(null).isEmpty())
        assertTrue(
            AutoApproveLogic.deserializeRules("99\tSITE\tcontoh.com\tcontoh.com\t1\t1000").isEmpty(),
        )
    }

    @Test
    fun stateAndLogRoundTrip() {
        val state = AutoApproveState(true, mapOf(1 to 5000L, 2 to 9000L))
        assertEquals(state, AutoApproveLogic.deserializeState(AutoApproveLogic.serializeState(state)))
        assertEquals(AutoApproveState(), AutoApproveLogic.deserializeState("rusak"))
        // Log aktivitas: apa + kapan, terbaru dulu, dibatasi.
        val log = listOf(
            AutoLogEntry(2000L, 1, "github.com", "disetujui otomatis"),
            AutoLogEntry(3000L, 1, "upload youtube.com", "disetujui otomatis"),
        )
        val round = AutoApproveLogic.deserializeLog(AutoApproveLogic.serializeLog(log))
        assertEquals(3000L, round[0].atMs)
        assertEquals("upload youtube.com", round[0].label)
        val many = (1..250).map { AutoLogEntry(it.toLong(), 1, "situs$it", "ok") }
        assertEquals(
            AutoApproveLogic.MAX_LOG,
            AutoApproveLogic.appendLog(emptyList(), many).size,
        )
        assertTrue(AutoApproveLogic.MAX_LOG >= 200)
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
