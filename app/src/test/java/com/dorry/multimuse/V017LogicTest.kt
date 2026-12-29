package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tes logika murni v0.17: riwayat, peringatan, urutan/filter, backup. */
class V017LogicTest {

    // ---- Riwayat kuota ----

    @Test
    fun historyAppendsOnChange() {
        var pts = QuotaHistoryLogic.append(emptyList(), 1000L, 80)
        pts = QuotaHistoryLogic.append(pts, 2000L, 75)
        assertEquals(2, pts.size)
        assertEquals(75, pts.last().percentLeft)
    }

    @Test
    fun historySkipsSamePercentWithinHour() {
        var pts = QuotaHistoryLogic.append(emptyList(), 1000L, 80)
        pts = QuotaHistoryLogic.append(pts, 1000L + 10 * 60_000L, 80)
        assertEquals(1, pts.size)
        pts = QuotaHistoryLogic.append(
            pts, 1000L + QuotaHistoryLogic.SAME_PERCENT_MIN_GAP_MS, 80,
        )
        assertEquals(2, pts.size)
    }

    @Test
    fun historyCappedAt200() {
        var pts = emptyList<QuotaPoint>()
        for (i in 0 until 250) {
            pts = QuotaHistoryLogic.append(pts, 1000L + i * 1000L, i % 101)
        }
        assertEquals(QuotaHistoryLogic.MAX_POINTS, pts.size)
    }

    @Test
    fun historySerializeRoundTripAndGarbage() {
        val pts = listOf(QuotaPoint(1000L, 80), QuotaPoint(2000L, 70))
        assertEquals(pts, QuotaHistoryLogic.deserialize(QuotaHistoryLogic.serialize(pts)))
        assertEquals(
            listOf(QuotaPoint(1000L, 80)),
            QuotaHistoryLogic.deserialize("1000:80\nsampah\n2000:999\n:50"),
        )
        assertTrue(QuotaHistoryLogic.deserialize(null).isEmpty())
    }

    @Test
    fun sparklineNeedsTwoPoints() {
        assertTrue(QuotaHistoryLogic.sparkline(listOf(QuotaPoint(1L, 50))).isEmpty())
        val norm = QuotaHistoryLogic.sparkline(
            listOf(QuotaPoint(0L, 100), QuotaPoint(10L, 0)),
        )
        assertEquals(2, norm.size)
        assertEquals(0f, norm.first().first)
        assertEquals(1f, norm.first().second)
        assertEquals(1f, norm.last().first)
        assertEquals(0f, norm.last().second)
    }

    // ---- Peringatan dini ----

    @Test
    fun quotaLowFiresOnceUntilRecovered() {
        var state = AlertState()
        var fire: Boolean
        val r1 = AlertLogic.quotaLow(state, 9); fire = r1.first; state = r1.second
        assertTrue(fire)
        val r2 = AlertLogic.quotaLow(state, 5); fire = r2.first; state = r2.second
        assertFalse(fire)
        val r3 = AlertLogic.quotaLow(state, 20); fire = r3.first; state = r3.second
        assertFalse(fire)
        val r4 = AlertLogic.quotaLow(state, 8); fire = r4.first; state = r4.second
        assertTrue(fire)
    }

    @Test
    fun quotaLowUnknownNeverFires() {
        val (fire, state) = AlertLogic.quotaLow(AlertState(), null)
        assertFalse(fire)
        assertFalse(state.quotaLowNotified)
    }

    @Test
    fun loginExpiredOnlyOnTransition() {
        var state = AlertState()
        var r = AlertLogic.loginExpired(state, LoginState.LOGGED_OUT)
        assertFalse(r.first); state = r.second
        r = AlertLogic.loginExpired(state, LoginState.LOGGED_IN)
        assertFalse(r.first); state = r.second
        r = AlertLogic.loginExpired(state, LoginState.LOGGED_OUT)
        assertTrue(r.first); state = r.second
        r = AlertLogic.loginExpired(state, LoginState.LOGGED_OUT)
        assertFalse(r.first)
        r = AlertLogic.loginExpired(state, LoginState.UNKNOWN)
        assertFalse(r.first)
    }

    @Test
    fun waitingApprovalFiresOnIncreaseOnly() {
        var state = AlertState()
        var r = AlertLogic.waitingApproval(state, 0)
        assertFalse(r.first); state = r.second
        r = AlertLogic.waitingApproval(state, 2)
        assertTrue(r.first); state = r.second
        r = AlertLogic.waitingApproval(state, 2)
        assertFalse(r.first); state = r.second
        r = AlertLogic.waitingApproval(state, 1)
        assertFalse(r.first); state = r.second
        r = AlertLogic.waitingApproval(state, 3)
        assertTrue(r.first)
    }

    @Test
    fun alertStateRoundTrip() {
        val s = AlertState(true, "in", 3)
        assertEquals(s, AlertLogic.deserialize(AlertLogic.serialize(s)))
        assertEquals(AlertState(), AlertLogic.deserialize("rusak"))
    }

    // ---- Urutan + filter ----

    @Test
    fun sortByQuotaUnreadLastManualTiebreak() {
        val items = listOf("a", "b", "c", "d")
        val quota = mapOf("a" to 50, "b" to null, "c" to 90, "d" to 50)
        val sorted = DashboardSortLogic.sort(
            items, SortMode.QUOTA, { quota[it] }, { 0L },
        )
        assertEquals(listOf("c", "a", "d", "b"), sorted)
    }

    @Test
    fun sortByRecentAndManualUnchanged() {
        val items = listOf("a", "b", "c")
        val opened = mapOf("a" to 10L, "b" to 30L, "c" to 20L)
        assertEquals(
            listOf("b", "c", "a"),
            DashboardSortLogic.sort(items, SortMode.RECENT, { null }, { opened[it] ?: 0L }),
        )
        assertEquals(
            items,
            DashboardSortLogic.sort(items, SortMode.MANUAL, { 1 }, { 99L }),
        )
    }

    @Test
    fun loginFilterMatches() {
        assertTrue(DashboardSortLogic.matchesFilter(LoginFilter.ALL, LoginState.UNKNOWN))
        assertTrue(
            DashboardSortLogic.matchesFilter(LoginFilter.LOGGED_IN, LoginState.LOGGED_IN),
        )
        assertFalse(
            DashboardSortLogic.matchesFilter(LoginFilter.LOGGED_IN, LoginState.UNKNOWN),
        )
        assertTrue(
            DashboardSortLogic.matchesFilter(LoginFilter.LOGGED_OUT, LoginState.LOGGED_OUT),
        )
        assertTrue(
            DashboardSortLogic.matchesFilter(LoginFilter.LOGGED_OUT, LoginState.UNKNOWN),
        )
        assertFalse(
            DashboardSortLogic.matchesFilter(LoginFilter.LOGGED_OUT, LoginState.LOGGED_IN),
        )
    }

    // ---- Backup otomatis ----

    @Test
    fun autoBackupSchedule() {
        val day = AutoBackupLogic.INTERVAL_MS
        assertTrue(AutoBackupLogic.shouldRun(0L, 1000L))
        assertFalse(AutoBackupLogic.shouldRun(1000L, 1000L + day - 1))
        assertTrue(AutoBackupLogic.shouldRun(1000L, 1000L + day))
        assertEquals(1000L + day, AutoBackupLogic.nextRunMs(1000L, 2000L))
        assertEquals(5000L, AutoBackupLogic.nextRunMs(0L, 5000L))
    }

    @Test
    fun autoBackupRotationKeepsSevenNewestOnlyOurs() {
        val ours = (1..10).map {
            AutoBackupLogic.FILE_PREFIX + "202612%02d-000000.json".format(it)
        }
        val mixed = ours + listOf("catatan.txt", "muse-multi-backup.json")
        val delete = AutoBackupLogic.filesToDelete(mixed)
        assertEquals(3, delete.size)
        assertTrue(delete.all { it in ours.take(3) })
        assertTrue(AutoBackupLogic.filesToDelete(ours.take(7)).isEmpty())
    }

    @Test
    fun autoBackupFileNamePattern() {
        val name = AutoBackupLogic.fileName(0L)
        assertTrue(name.startsWith(AutoBackupLogic.FILE_PREFIX))
        assertTrue(name.endsWith(".json"))
    }
}

class ApprovalLogicTest {
    @org.junit.Test
    fun cardNeedsReadableSummary() {
        org.junit.Assert.assertNull(ApprovalLogic.card(1, "ok"))
        org.junit.Assert.assertNull(ApprovalLogic.card(1, null))
        val card = ApprovalLogic.card(
            2, "  Muse ingin   menjalankan perintah\nuntuk membuat file laporan. ",
        )
        org.junit.Assert.assertNotNull(card)
        org.junit.Assert.assertEquals(2, card!!.slot)
        org.junit.Assert.assertFalse(card.summary.contains("\n"))
    }

    @org.junit.Test
    fun cardIdStableAndSerializeRoundTrip() {
        val a = ApprovalLogic.card(1, "Muse ingin mengakses kalender untuk jadwal besok.")!!
        val b = ApprovalLogic.card(1, "Muse ingin  mengakses kalender untuk jadwal besok.")!!
        org.junit.Assert.assertEquals(a.id, b.id)
        val round = ApprovalLogic.deserialize(1, ApprovalLogic.serialize(listOf(a)))
        org.junit.Assert.assertEquals(listOf(a), round)
    }

    @org.junit.Test
    fun tamperedCardRejected() {
        val a = ApprovalLogic.card(1, "Muse ingin menghapus file sementara proyek.")!!
        val raw = ApprovalLogic.serialize(listOf(a))
            .replace("menghapus", "mengirim")
        org.junit.Assert.assertTrue(ApprovalLogic.deserialize(1, raw).isEmpty())
    }

    @org.junit.Test
    fun badgeLabelOnlyWhenWaiting() {
        org.junit.Assert.assertEquals("", ApprovalLogic.badgeLabel(0))
        org.junit.Assert.assertEquals(" 3", ApprovalLogic.badgeLabel(3))
    }
}

class KeepAliveLogicTest {
    @org.junit.Test
    fun warmSlotsAreThreeMostRecent() {
        val opened = mapOf(1 to 100L, 2 to 500L, 3 to 300L, 4 to 400L, 5 to 0L)
        org.junit.Assert.assertEquals(setOf(2, 4, 3), KeepAliveLogic.warmSlots(opened))
        org.junit.Assert.assertEquals(
            KeepAliveLogic.WARM_SLEEP_MS, KeepAliveLogic.sleepDelayMs(2, opened),
        )
        org.junit.Assert.assertEquals(
            KeepAliveLogic.NORMAL_SLEEP_MS, KeepAliveLogic.sleepDelayMs(1, opened),
        )
        org.junit.Assert.assertEquals(
            KeepAliveLogic.NORMAL_SLEEP_MS, KeepAliveLogic.sleepDelayMs(5, opened),
        )
    }

    @org.junit.Test
    fun sleepDeferredWhileApprovalCardWaitingBounded() {
        // Slot latar dengan kartu menunggu tidak dibunuh prosesnya
        // selagi auto-approve hidup, tapi penundaan dibatasi supaya
        // kartu manual yang tidak pernah dijawab tidak menahan RAM
        // selamanya.
        org.junit.Assert.assertTrue(
            KeepAliveLogic.shouldDeferSleep(masterOn = true, waitingCards = 1, deferrals = 0),
        )
        org.junit.Assert.assertFalse(
            KeepAliveLogic.shouldDeferSleep(masterOn = false, waitingCards = 1, deferrals = 0),
        )
        org.junit.Assert.assertFalse(
            KeepAliveLogic.shouldDeferSleep(masterOn = true, waitingCards = 0, deferrals = 0),
        )
        org.junit.Assert.assertFalse(
            KeepAliveLogic.shouldDeferSleep(
                masterOn = true, waitingCards = 1,
                deferrals = KeepAliveLogic.MAX_SLEEP_DEFERRALS,
            ),
        )
    }
}

class PasteLogicV017Test {
    @org.junit.Test
    fun resolveMimeFallsBackToDescription() {
        org.junit.Assert.assertEquals(
            "image/png",
            PasteLogic.resolveImageMime(null, listOf("image/png")),
        )
        org.junit.Assert.assertEquals(
            "image/jpeg",
            PasteLogic.resolveImageMime("image/jpeg", listOf("image/png")),
        )
        org.junit.Assert.assertEquals(
            "image/png",
            PasteLogic.resolveImageMime(null, listOf("*/*")),
        )
        org.junit.Assert.assertNull(
            PasteLogic.resolveImageMime("text/plain", listOf("text/plain")),
        )
        org.junit.Assert.assertNull(PasteLogic.resolveImageMime(null, emptyList()))
    }

    @org.junit.Test
    fun jsTriesFileInputBeforePasteEvent() {
        val js = PasteLogic.jsScript("AAAA", "image/png", "tempel-1.png")
        org.junit.Assert.assertTrue(
            js.indexOf("input[type=") < js.indexOf("ClipboardEvent"),
        )
    }
}
