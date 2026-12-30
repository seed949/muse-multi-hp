package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V016LogicTest {

    // ---- Kuota: parse teks halaman, tahan gagal ----
    @Test fun quotaPercentFromText() {
        val q = QuotaLogic.parse("Weekly limit 72% left. Resets Dec 22")
        assertEquals(72, q?.percentLeft)
        assertTrue(q!!.resetText.contains("Dec 22"))
    }

    @Test fun quotaUsedBecomesLeft() {
        val q = QuotaLogic.parse("You have used 30% of your weekly limit")
        assertEquals(70, q?.percentLeft)
    }

    // Format nyata panel Usage muse.ai: persen sebelum kata used.
    @Test fun quotaPercentUsedPanelFormat() {
        val q = QuotaLogic.parse("Usage\n5% used\nWeekly limit resets on Oct 5")
        assertEquals(95, q?.percentLeft)
        assertTrue(q!!.resetText.contains("Oct 5"))
    }

    @Test fun quotaPercentOfWeeklyLimitUsed() {
        assertEquals(
            88,
            QuotaLogic.parse("12% of your weekly limit used")?.percentLeft,
        )
        assertEquals(100, QuotaLogic.parse("Usage weekly limit 0% used")?.percentLeft)
        assertEquals(0, QuotaLogic.parse("Usage weekly limit 100% used")?.percentLeft)
    }

    @Test fun quotaPercentUsedIndonesian() {
        assertEquals(60, QuotaLogic.parse("40% terpakai minggu ini")?.percentLeft)
        // v0.18.6: tanpa jangkar Usage tidak diambil.
        assertNull(QuotaLogic.parse("25% dipakai"))
    }

    @Test fun quotaIgnoresPercentInConversation() {
        // Persen di isi percakapan bukan kuota.
        assertNull(QuotaLogic.parse("Kemajuan proyek sisa 50% lagi, semangat"))
        assertNull(QuotaLogic.parse("Dia bilang 72% left katanya"))
        assertNull(QuotaLogic.parse("30% used untuk baterai cadangan"))
        // Panel Usage di teks yang sama tetap yang diambil.
        val q = QuotaLogic.parse(
            "Chat: sisa 50% lagi\nUsage\nWeekly limit 20% used\n" +
                "Weekly limit resets on Oct 5",
        )
        assertEquals(80, q?.percentLeft)
    }

    @Test fun quotaDecimalKeptWhole() {
        val q = QuotaLogic.parse("Usage\nWeekly limit 5.5% used")
        assertEquals(94.5, q!!.weeklyPercentLeft!!, 0.001)
        assertTrue(QuotaLogic.label(q).contains("94,5%"))
        val q2 = QuotaLogic.parse("Kuota mingguan tersisa 72,5%")
        assertEquals(72.5, q2!!.weeklyPercentLeft!!, 0.001)
    }

    @Test fun quotaSessionAndWeeklySeparated() {
        val q = QuotaLogic.parse(
            "Usage\nSession limit 40% used\nWeekly limit 10% used\n" +
                "Weekly limit resets on Oct 5",
        )
        assertEquals(90, q?.percentLeft)
        assertEquals(60.0, q!!.sessionPercentLeft!!, 0.001)
        assertTrue(QuotaLogic.label(q).contains("sesi sisa 60%"))
    }

    @Test fun quotaFailureReasonHonest() {
        assertTrue(
            QuotaLogic.failureReason("Halo dunia")
                .contains("panel Usage tidak terlihat"),
        )
        assertTrue(
            QuotaLogic.failureReason("Usage weekly limit")
                .contains("persennya tidak terbaca"),
        )
        assertTrue(
            QuotaLogic.failureReason("")
                .contains("belum termuat"),
        )
    }

    @Test fun quotaResetConvertedToWib() {
        assertEquals(
            "resets on Oct 5 at 07:00 WIB",
            QuotaLogic.toWib("resets on Oct 5 at 00:00 UTC"),
        )
        // Tanpa zona: apa adanya.
        assertEquals(
            "resets on Oct 5",
            QuotaLogic.toWib("resets on Oct 5"),
        )
    }

    @Test fun quotaSerializeRoundTripAndLegacy() {
        val q = QuotaInfo(90, "resets Oct 5", 123L, 90.0, 60.0, "resets 12:00 WIB")
        assertEquals(q, QuotaLogic.deserialize(QuotaLogic.serialize(q)))
        val legacy = QuotaLogic.deserialize("72|Resets Dec 22|999")
        assertEquals(72, legacy?.percentLeft)
        assertNull(legacy?.weeklyPercentLeft)
    }

    @Test fun quotaPercentWithoutContextIsNull() {
        assertNull(QuotaLogic.parse("Zoom 100%"))
        assertNull(QuotaLogic.parse("Kemajuan unduhan 50%"))
        assertNull(QuotaLogic.parse("Battery 20% used"))
        assertNull(QuotaLogic.parse("Baterai tersisa 20% left"))
    }

    @Test fun quotaUnknownIsNull() {
        assertNull(QuotaLogic.parse("Halo, ada yang bisa dibantu?"))
        assertNull(QuotaLogic.parse(""))
        assertNull(QuotaLogic.parse(null))
    }

    @Test fun quotaLabelHonest() {
        assertEquals("Kuota: belum terbaca", QuotaLogic.label(null))
        assertTrue(QuotaLogic.label(QuotaInfo(72, "Resets Dec 22", 0))
            .contains("72%"))
    }

    @Test fun bestQuotaPicksHighestKnown() {
        val best = QuotaLogic.bestSlot(mapOf(1 to 40, 2 to null, 3 to 90, 4 to 90))
        assertEquals(3, best)
        assertNull(QuotaLogic.bestSlot(mapOf(1 to null, 2 to null)))
    }

    // ---- Panel tugas: klasifikasi teks, jangan karang ----
    @Test fun taskCountsFromText() {
        val t = TaskLogic.parse(
            "Waiting for approval: deploy. Running: build. Completed: report",
        )
        assertEquals(1, t.waitingApproval)
        assertEquals(1, t.running)
        assertEquals(1, t.done)
    }

    @Test fun taskUnknownZero() {
        val t = TaskLogic.parse("tidak ada apa-apa")
        assertEquals(0, t.total)
    }

    // ---- Badge ----
    @Test fun badgeLabel() {
        assertEquals("", BadgeLogic.label(0))
        assertEquals("● 3 balasan baru", BadgeLogic.label(3))
    }

    // ---- Update: banding versi + parse rilis ----
    @Test fun versionCompare() {
        assertTrue(UpdateLogic.isNewer("v0.16.0", "0.15.1-ip-keluar"))
        assertTrue(!UpdateLogic.isNewer("v0.15.1", "0.15.1-ip-keluar"))
        assertTrue(!UpdateLogic.isNewer("v0.15.0", "0.15.1"))
        assertTrue(UpdateLogic.isNewer("0.16.1", "0.16.0"))
    }

    @Test fun releaseParse() {
        val json = """{"tag_name":"v0.16.0","assets":[
            {"name":"catatan.txt","browser_download_url":"https://x/y.txt"},
            {"name":"Muse-Multi-HP-0.16.0.apk","browser_download_url":"https://x/y.apk"}]}"""
        val r = UpdateLogic.parseRelease(json)
        assertEquals("v0.16.0", r?.tag)
        assertEquals("https://x/y.apk", r?.apkUrl)
        assertNull(UpdateLogic.parseRelease("bukan json"))
        assertNull(UpdateLogic.parseRelease("""{"tag_name":"v1","assets":[]}"""))
    }

    // ---- RAM ----
    @Test fun ramLabel() {
        assertEquals("RAM bebas 2,0 GB dari 8,0 GB",
            RamLogic.label(2L shl 30, 8L shl 30))
    }

    // ---- Slot ----
    @Test fun maxSpacesTen() {
        assertEquals(10, com.dorry.multimuse.data.SpaceStore.MAX_SPACES)
    }
}

