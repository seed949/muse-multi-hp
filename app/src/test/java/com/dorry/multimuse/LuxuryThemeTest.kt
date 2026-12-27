package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.18.6: palet biru metalik — aksen amber tipis, teks kontras tinggi. */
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
    @Test fun wallpaperScrimIsNearlyOpaqueSoTextStaysReadable() {
        // v0.18.3: wallpaper foto Seed tembus di belakang kartu kaca;
        // lapisan peredup harus nyaris pekat.
        val alpha = (LuxuryTheme.wallpaperScrim() ushr 24) and 0xFF
        assertTrue("scrim terlalu tembus: $alpha", alpha >= 0xE0)
    }
    @Test fun calmColorLowersSaturationButKeepsIdentity() {
        val vivid = 0xFF00C853.toInt() // hijau terang ikon slot
        val calm = LuxuryTheme.calm(vivid)
        fun spread(c: Int): Int {
            val ch = listOf((c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF)
            return ch.max() - ch.min()
        }
        assertTrue(spread(calm) < spread(vivid))
        assertTrue((calm and 0xFF) > ((calm shr 16) and 0xFF)) // condong biru baja
        assertEquals(0xFF, (calm ushr 24) and 0xFF)
    }
    @Test fun mainTextContrastMeasured() {
        // Kontras terukur v0.18.6 (WCAG): semua teks utama >= 4.5.
        val white = 0xFFFFFFFF.toInt()
        LuxuryTheme.backgroundStops().forEach { bg ->
            assertTrue(LuxuryTheme.contrastRatio(LuxuryTheme.TEXT_LIGHT, bg) >= 7.0)
            assertTrue(LuxuryTheme.contrastRatio(LuxuryTheme.MUTED_LIGHT, bg) >= 4.5)
        }
        LuxuryTheme.darkBackgroundStops().forEach { bg ->
            assertTrue(LuxuryTheme.contrastRatio(LuxuryTheme.TEXT_DARK, bg) >= 7.0)
            assertTrue(LuxuryTheme.contrastRatio(LuxuryTheme.MUTED_DARK, bg) >= 4.5)
        }
        LuxuryTheme.primaryStops().forEach { bg ->
            assertTrue(LuxuryTheme.contrastRatio(white, bg) >= 4.5)
        }
        // Kartu perhatian krem: teks gelap selalu terbaca.
        val cream = 0xFFFFF3E0.toInt()
        assertTrue(LuxuryTheme.contrastRatio(LuxuryTheme.ATTENTION_TEXT, cream) >= 7.0)
        assertTrue(LuxuryTheme.contrastRatio(LuxuryTheme.ATTENTION_MUTED, cream) >= 4.5)
    }
    @Test fun primaryStopsAreSteelBlueForWhiteText() {
        LuxuryTheme.primaryStops().forEach { c ->
            val lum = 0.299 * ((c shr 16) and 0xFF) + 0.587 * ((c shr 8) and 0xFF) + 0.114 * (c and 0xFF)
            assertTrue("tombol utama terlalu terang buat teks putih: $lum", lum < 150)
        }
    }
}
