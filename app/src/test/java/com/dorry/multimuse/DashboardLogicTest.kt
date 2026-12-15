package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Test

class DashboardLogicTest {
    @Test fun summaryCountsFilledAndLastUsed() {
        val s = DashboardLogic.summary(totalSlots = 7, filled = 3, lastName = "Space 2", lastOpenedMs = 1_000L, nowMs = 61_000L)
        assertEquals("3 dari 7 slot terisi • Terakhir: Space 2 (1 menit lalu)", s)
    }
    @Test fun summaryWhenNeverOpened() {
        val s = DashboardLogic.summary(totalSlots = 7, filled = 1, lastName = null, lastOpenedMs = 0L, nowMs = 61_000L)
        assertEquals("1 dari 7 slot terisi • Belum ada Space dibuka", s)
    }
    @Test fun relativeLabels() {
        assertEquals("baru saja", DashboardLogic.relativeLabel(10_000L, 20_000L))
        assertEquals("2 jam lalu", DashboardLogic.relativeLabel(1L, 7_200_001L))
        assertEquals("belum pernah dibuka", DashboardLogic.relativeLabel(1L, 7_200_001L))
    }
    @Test fun themeParseFallsBackPink() {
        assertEquals(DashboardTheme.DARK, DashboardLogic.parseTheme("dark"))
        assertEquals(DashboardTheme.PINK, DashboardLogic.parseTheme("aneh"))
        assertEquals(DashboardTheme.CUSTOM, DashboardLogic.parseTheme("custom"))
    }
}
