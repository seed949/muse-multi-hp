package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.19.1: ikon status/navigation bar dipilih dari kontras terukur
 * terhadap warna latar bar, di semua tema dan varian, semua layar
 * (dashboard/slot memakai bgStops[0], diskusi memakai deep).
 */
class SystemBarLogicTest {

    @Test fun lightBarGetsDarkIconsDarkBarGetsLightIcons() {
        // Latar terang -> ikon gelap; latar gelap -> ikon terang.
        assertTrue(SystemBarLogic.lightBar(0xFFF4F8FC.toInt()))
        assertTrue(SystemBarLogic.lightBar(0xFFFFFFFF.toInt()))
        assertFalse(SystemBarLogic.lightBar(0xFF170A26.toInt()))
        assertFalse(SystemBarLogic.lightBar(0xFF000000.toInt()))
    }

    @Test fun zeedScreenshotCaseUnguSenjaDark() {
        // Kasus tangkapan layar Zeed v0.19.0: Ungu Senja gelap, bilah
        // atas ungu pekat tetapi status bar terang berikon putih.
        // Warna bar slot = bgStops[0] varian gelap -> ikon putih di
        // atas ungu pekat, kontras jauh di atas 4,5.
        val bar = AppPalette.UNGU_SENJA.darkVariant.bgStops[0]
        assertFalse(SystemBarLogic.lightBar(bar))
        assertTrue(SystemBarLogic.iconContrast(bar) >= 4.5)
        // Dan latar jendela terang lama tidak lagi jadi warna bar:
        // bila bar terang, ikon yang dipilih gelap, bukan putih.
        assertTrue(SystemBarLogic.lightBar(0xFFF4F8FC.toInt()))
        assertTrue(
            SystemBarLogic.contrast(0xFFFFFFFF.toInt(), 0xFFF4F8FC.toInt()) < 1.2,
        )
    }

    @Test fun everyThemeVariantBarContrastAtLeast45() {
        AppPalette.entries.forEach { palette ->
            listOf(palette.light, palette.darkVariant).forEach { v ->
                // Dashboard + slot: bgStops[0]. Diskusi: deep.
                listOf(v.bgStops[0], v.deep).forEach { bar ->
                    assertTrue(
                        "${palette.label} dark=${v.dark} bar=%08X kontras %.2f"
                            .format(bar, SystemBarLogic.iconContrast(bar)),
                        SystemBarLogic.iconContrast(bar) >= 4.5,
                    )
                    // Varian terang selalu ikon gelap, varian gelap
                    // selalu ikon terang — kecuali deep varian terang
                    // yang memang warna pekat (ikon terang).
                    if (bar == v.bgStops[0]) {
                        assertEquals(!v.dark, SystemBarLogic.lightBar(bar))
                    }
                }
            }
        }
    }

    @Test fun lockAndOpenLinkBarsReadable() {
        // Layar kunci gelap -> ikon terang; pembuka tautan terang ->
        // ikon gelap. Keduanya kontras >= 4,5.
        assertFalse(SystemBarLogic.lightBar(0xFF1A1A2E.toInt()))
        assertTrue(SystemBarLogic.iconContrast(0xFF1A1A2E.toInt()) >= 4.5)
        assertTrue(SystemBarLogic.lightBar(0xFFF7F5F0.toInt()))
        assertTrue(SystemBarLogic.iconContrast(0xFFF7F5F0.toInt()) >= 4.5)
    }

    @Test fun contrastMathSanity() {
        assertEquals(
            21.0,
            SystemBarLogic.contrast(0xFF000000.toInt(), 0xFFFFFFFF.toInt()),
            0.01,
        )
        assertEquals(
            1.0,
            SystemBarLogic.contrast(0xFF123456.toInt(), 0xFF123456.toInt()),
            0.001,
        )
    }
}
