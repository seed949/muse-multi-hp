package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tes logika murni v0.18.5: kesegaran kuota, favorit, polling,
 * akordeon, pengingat cadangan, pencarian ruang. */
class V0185LogicTest {

    private val now = 1_700_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    // ---- Kesegaran kuota ----

    @Test
    fun freshnessUnknownWhenNeverRead() {
        assertEquals(
            QuotaFreshnessLogic.Freshness.UNKNOWN,
            QuotaFreshnessLogic.freshness(0L, now),
        )
        assertEquals(
            QuotaFreshnessLogic.Freshness.UNKNOWN,
            QuotaFreshnessLogic.freshness(-1L, now),
        )
    }

    @Test
    fun freshnessBoundaries30MinutesAnd24Hours() {
        val f = QuotaFreshnessLogic.Freshness.FRESH
        val a = QuotaFreshnessLogic.Freshness.AGING
        val s = QuotaFreshnessLogic.Freshness.STALE
        assertEquals(f, QuotaFreshnessLogic.freshness(now, now))
        assertEquals(f, QuotaFreshnessLogic.freshness(now - 30 * minute, now))
        assertEquals(a, QuotaFreshnessLogic.freshness(now - 30 * minute - 1, now))
        assertEquals(a, QuotaFreshnessLogic.freshness(now - 24 * hour, now))
        assertEquals(s, QuotaFreshnessLogic.freshness(now - 24 * hour - 1, now))
        assertEquals(s, QuotaFreshnessLogic.freshness(now - 7 * day, now))
        // Bacaan dari masa depan (jam mundur) tidak dianggap basi.
        assertEquals(f, QuotaFreshnessLogic.freshness(now + hour, now))
    }

    @Test
    fun effectivePercentNullWhenStaleOrUnknown() {
        assertEquals(80, QuotaFreshnessLogic.effectivePercent(80, now - minute, now))
        assertEquals(80, QuotaFreshnessLogic.effectivePercent(80, now - 24 * hour, now))
        assertNull(QuotaFreshnessLogic.effectivePercent(80, now - 24 * hour - 1, now))
        assertNull(QuotaFreshnessLogic.effectivePercent(80, 0L, now))
        assertNull(QuotaFreshnessLogic.effectivePercent(null, now, now))
    }

    @Test
    fun ageLabelIndonesian() {
        assertEquals(
            "waktu baca tidak diketahui",
            QuotaFreshnessLogic.ageLabel(0L, now),
        )
        assertEquals("dibaca baru saja", QuotaFreshnessLogic.ageLabel(now, now))
        assertEquals(
            "dibaca baru saja",
            QuotaFreshnessLogic.ageLabel(now - 59_999L, now),
        )
        assertEquals(
            "dibaca baru saja",
            QuotaFreshnessLogic.ageLabel(now + hour, now),
        )
        assertEquals(
            "dibaca 1 menit lalu",
            QuotaFreshnessLogic.ageLabel(now - minute, now),
        )
        assertEquals(
            "dibaca 5 menit lalu",
            QuotaFreshnessLogic.ageLabel(now - 5 * minute, now),
        )
        assertEquals(
            "dibaca 59 menit lalu",
            QuotaFreshnessLogic.ageLabel(now - 59 * minute, now),
        )
        assertEquals(
            "dibaca 1 jam lalu",
            QuotaFreshnessLogic.ageLabel(now - hour, now),
        )
        assertEquals(
            "dibaca 3 jam lalu",
            QuotaFreshnessLogic.ageLabel(now - 3 * hour, now),
        )
        assertEquals(
            "dibaca 23 jam lalu",
            QuotaFreshnessLogic.ageLabel(now - 24 * hour + minute, now),
        )
        assertEquals(
            "dibaca 1 hari lalu",
            QuotaFreshnessLogic.ageLabel(now - day, now),
        )
        assertEquals(
            "dibaca 2 hari lalu",
            QuotaFreshnessLogic.ageLabel(now - 2 * day - 3 * hour, now),
        )
    }

    // ---- Urutan favorit ----

    @Test
    fun favoriteScoreNeverOpenedIsZero() {
        assertEquals(0.0, FavoriteSortLogic.score(0, now, now), 0.0)
        assertEquals(0.0, FavoriteSortLogic.score(10, 0L, now), 0.0)
        assertEquals(0.0, FavoriteSortLogic.score(0, 0L, now), 0.0)
    }

    @Test
    fun favoriteScoreHalvesEvery14Days() {
        assertEquals(10.0, FavoriteSortLogic.score(10, now, now), 1e-9)
        assertEquals(5.0, FavoriteSortLogic.score(10, now - 14 * day, now), 1e-9)
        assertEquals(2.5, FavoriteSortLogic.score(10, now - 28 * day, now), 1e-9)
        assertEquals(
            10.0 * Math.sqrt(0.5),
            FavoriteSortLogic.score(10, now - 7 * day, now),
            1e-9,
        )
        // Waktu buka dari masa depan tidak dibonuskan melewati openCount.
        assertEquals(10.0, FavoriteSortLogic.score(10, now + day, now), 1e-9)
    }

    @Test
    fun favoriteSortDescendingWithManualTiebreak() {
        // Triple(openCount, lastOpenedMs, manualIndex); urutan masukan
        // sengaja diacak — seri harus ikut manualIndex, bukan masukan.
        val items = listOf(
            Triple(0, 0L, 2),
            Triple(10, now, 1),
            Triple(10, now, 0),
            Triple(0, 0L, 3),
        )
        assertEquals(listOf(0, 1, 2, 3), FavoriteSortLogic.sortIndices(items, now))
        assertTrue(FavoriteSortLogic.sortIndices(emptyList(), now).isEmpty())
    }

    @Test
    fun favoriteSortDecayBeatsRawCount() {
        // 100x dibuka tapi 28 hari lalu (skor 25) kalah dari 30x baru
        // saja dibuka (skor 30).
        val items = listOf(
            Triple(100, now - 28 * day, 0),
            Triple(30, now, 1),
        )
        assertEquals(listOf(1, 0), FavoriteSortLogic.sortIndices(items, now))
    }

    // ---- Polling persetujuan ----

    @Test
    fun pollIntervalAllCombinations() {
        // (isForeground, autoApproveEnabled, hasWaiting) -> interval
        val cases = listOf(
            Triple(false, false, false) to 30_000L,
            Triple(false, true, false) to 30_000L,
            Triple(false, false, true) to 5_000L,
            Triple(false, true, true) to 5_000L,
            Triple(true, false, false) to 5_000L,
            Triple(true, true, false) to 5_000L,
            Triple(true, false, true) to 5_000L,
            Triple(true, true, true) to 5_000L,
        )
        for ((input, expected) in cases) {
            assertEquals(
                "input=$input",
                expected,
                PollLogic.approvalIntervalMs(input.first, input.second, input.third),
            )
        }
    }

    // ---- Akordeon menu ----

    @Test
    fun accordionTogglesOpenGroup() {
        assertEquals(2, MenuAccordionLogic.nextOpenGroup(-1, 2))
        assertEquals(-1, MenuAccordionLogic.nextOpenGroup(2, 2))
        assertEquals(0, MenuAccordionLogic.nextOpenGroup(2, 0))
        assertEquals(-1, MenuAccordionLogic.nextOpenGroup(0, 0))
    }

    // ---- Pengingat cadangan ----

    private fun remind(
        lastBackupMs: Long = 0L,
        firstSeenMs: Long = 0L,
        autoEnabled: Boolean = false,
        snoozeUntilMs: Long = 0L,
        spaceCount: Int = 1,
    ): Boolean = BackupReminderLogic.shouldRemind(
        lastBackupMs, firstSeenMs, autoEnabled, snoozeUntilMs, now, spaceCount,
    )

    @Test
    fun backupReminderAutoStaleAfter48Hours() {
        assertFalse(remind(lastBackupMs = now - 47 * hour, autoEnabled = true))
        assertFalse(remind(lastBackupMs = now - 48 * hour, autoEnabled = true))
        assertTrue(remind(lastBackupMs = now - 48 * hour - 1, autoEnabled = true))
        // Cadangan baru ada: firstSeen lama tidak ikut mengingatkan.
        assertFalse(
            remind(
                lastBackupMs = now - hour,
                firstSeenMs = now - 90 * day,
                autoEnabled = true,
            ),
        )
    }

    @Test
    fun backupReminderAutoNeverBackedUpAfter48Hours() {
        assertFalse(remind(firstSeenMs = now - 48 * hour, autoEnabled = true))
        assertTrue(remind(firstSeenMs = now - 48 * hour - 1, autoEnabled = true))
        // firstSeen tidak diketahui = tidak mengarang pengingat.
        assertFalse(remind(firstSeenMs = 0L, autoEnabled = true))
    }

    @Test
    fun backupReminderManualNeverBackedUpAfter7Days() {
        assertFalse(remind(firstSeenMs = now - 6 * day))
        assertFalse(remind(firstSeenMs = now - 7 * day))
        assertTrue(remind(firstSeenMs = now - 7 * day - 1))
        assertFalse(remind(firstSeenMs = 0L))
        // Di bawah ambang otomatis (48 jam) tapi belum 7 hari: diam.
        assertFalse(remind(firstSeenMs = now - 3 * day))
    }

    @Test
    fun backupReminderManualStaleAfter30Days() {
        assertFalse(remind(lastBackupMs = now - 29 * day))
        assertFalse(remind(lastBackupMs = now - 30 * day))
        assertTrue(remind(lastBackupMs = now - 30 * day - 1))
        // Cadangan ada (belum 30 hari): firstSeen lama tidak mengingatkan.
        assertFalse(
            remind(lastBackupMs = now - day, firstSeenMs = now - 90 * day),
        )
    }

    @Test
    fun backupReminderSnoozeAndNoSpaces() {
        val overdue = now - 60 * day
        assertTrue(remind(lastBackupMs = overdue))
        // Sedang ditunda: diam, walau sudah sangat overdue.
        assertFalse(remind(lastBackupMs = overdue, snoozeUntilMs = now + hour))
        // Tepat saat penundaan berakhir: boleh mengingatkan lagi.
        assertTrue(remind(lastBackupMs = overdue, snoozeUntilMs = now))
        assertTrue(remind(lastBackupMs = overdue, snoozeUntilMs = now - hour))
        // Tanpa ruang: tidak ada yang perlu dicadangkan.
        assertFalse(remind(lastBackupMs = overdue, spaceCount = 0))
        assertFalse(
            remind(firstSeenMs = overdue, autoEnabled = true, spaceCount = 0),
        )
        // Waktu cadangan dari masa depan tidak mengingatkan.
        assertFalse(remind(lastBackupMs = now + day, autoEnabled = true))
        assertFalse(remind(lastBackupMs = now + day))
    }

    // ---- Pencarian ruang ----

    @Test
    fun searchEmptyQueryMatchesAll() {
        assertTrue(SpaceSearchLogic.matches("", "Apa Pun", "Label"))
        assertTrue(SpaceSearchLogic.matches("   ", "", ""))
    }

    @Test
    fun searchCaseInsensitiveSubstring() {
        assertTrue(SpaceSearchLogic.matches("kerja", "Ruang Kerja", ""))
        assertTrue(SpaceSearchLogic.matches("KERJA", "Ruang Kerja", ""))
        assertTrue(SpaceSearchLogic.matches("erj", "Ruang Kerja", ""))
        assertTrue(SpaceSearchLogic.matches("pribadi", "Ruang 1", "Pribadi"))
        assertFalse(SpaceSearchLogic.matches("liburan", "Ruang Kerja", "Pribadi"))
    }

    @Test
    fun searchMultiWordAllMustMatchAcrossNameAndLabel() {
        assertTrue(SpaceSearchLogic.matches("kerja pribadi", "Ruang Kerja", "Pribadi"))
        assertTrue(SpaceSearchLogic.matches("pribadi kerja", "Ruang Kerja", "Pribadi"))
        assertTrue(SpaceSearchLogic.matches("  kerja    pribadi ", "Ruang Kerja", "Pribadi"))
        assertFalse(SpaceSearchLogic.matches("kerja liburan", "Ruang Kerja", "Pribadi"))
        assertFalse(SpaceSearchLogic.matches("kerja pribadi ekstra", "Ruang Kerja", "Pribadi"))
    }

    @Test
    fun searchIgnoresDiacriticsBothWays() {
        assertTrue(SpaceSearchLogic.matches("cafe", "Café Pagi", ""))
        assertTrue(SpaceSearchLogic.matches("café", "Cafe Pagi", ""))
        assertTrue(SpaceSearchLogic.matches("resume", "Résumé", "naïve"))
        assertTrue(SpaceSearchLogic.matches("naive resume", "Résumé", "naïve"))
        assertFalse(SpaceSearchLogic.matches("cafe sore", "Café Pagi", ""))
    }
}
