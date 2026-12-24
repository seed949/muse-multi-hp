package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.17.3: palet mewah rose-gold — aksen emas tipis, teks tetap kontras. */
class LuxuryThemeTest {
    @Test fun goldAccentIsWarmAndOpaque() {
        val c = LuxuryTheme.GOLD
        assertEquals(0xFF, (c ushr 24) and 0xFF)
        assertTrue(((c shr 16) and 0xFF) > ((c shr 8) and 0xFF))
        assertTrue(((c shr 8) and 0xFF) > (c and 0xFF))
    }
    @Test fun lightBackgroundStopsStayLightForDarkText() {
        LuxuryTheme.backgroundStops().forEach { c ->
            val lum = 0.299 * ((c shr 16) and 0xFF) + 0.587 * ((c shr 8) and 0xFF) + 0.114 * (c and 0xFF)
            assertTrue("latar terlalu gelap: $lum", lum > 220)
        }
    }
    @Test fun darkBackgroundStopsStayDarkForLightText() {
        LuxuryTheme.darkBackgroundStops().forEach { c ->
            val lum = 0.299 * ((c shr 16) and 0xFF) + 0.587 * ((c shr 8) and 0xFF) + 0.114 * (c and 0xFF)
            assertTrue("latar gelap terlalu terang: $lum", lum < 70)
        }
    }
    @Test fun primaryStopsAreDeepRoseForWhiteText() {
        LuxuryTheme.primaryStops().forEach { c ->
            val lum = 0.299 * ((c shr 16) and 0xFF) + 0.587 * ((c shr 8) and 0xFF) + 0.114 * (c and 0xFF)
            assertTrue("tombol utama terlalu terang buat teks putih: $lum", lum < 150)
        }
    }
}
