package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.18.7: 8 tema aplikasi — kontras WCAG terukur di tiap tema. */
class AppThemeTest {

    @Test fun eightPalettesInRequestedOrder() {
        assertEquals(
            listOf(
                "Biru Metalik", "Dark Blue Metalik", "White Blue Ocean",
                "Zamrud Pasir", "Ungu Senja", "Hitam Emas",
                "Merah Rubi", "Mint Segar",
            ),
            AppPalette.entries.map { it.label },
        )
        assertEquals(AppPalette.BIRU_METALIK, AppPalette.DEFAULT)
        // Id unik dan bisa dibaca kembali (tersimpan menetap).
        assertEquals(8, AppPalette.entries.map { it.id }.toSet().size)
        AppPalette.entries.forEach {
            assertEquals(it, AppPalette.parse(it.id))
            assertTrue(it.description.isNotBlank())
        }
        assertEquals(AppPalette.DEFAULT, AppPalette.parse(null))
        assertEquals(AppPalette.DEFAULT, AppPalette.parse("tidak-ada"))
    }

    @Test fun biruMetalikKeepsV0186Colors() {
        // Bawaan v0.18.6 tidak berubah rupa.
        val light = AppPalette.BIRU_METALIK.light
        assertTrue(light.bgStops.contentEquals(LuxuryTheme.backgroundStops()))
        assertTrue(light.cardStops.contentEquals(LuxuryTheme.cardStops()))
        assertTrue(light.primaryStops.contentEquals(LuxuryTheme.primaryStops()))
        assertEquals(LuxuryTheme.TEXT_LIGHT, light.text)
        assertEquals(LuxuryTheme.MUTED_LIGHT, light.muted)
        val dark = AppPalette.BIRU_METALIK.darkVariant
        assertTrue(dark.bgStops.contentEquals(LuxuryTheme.darkBackgroundStops()))
        assertTrue(dark.cardStops.contentEquals(LuxuryTheme.darkCardStops()))
        assertEquals(LuxuryTheme.TEXT_DARK, dark.text)
        assertEquals(LuxuryTheme.MUTED_DARK, dark.muted)
        assertFalse(AppPalette.BIRU_METALIK.naturalDark)
    }

    @Test fun everyThemeVariantMeetsWcagContrast() {
        // Semua teks >= 4,5 (WCAG AA teks kecil) di latar, kartu,
        // dan tombol utama — di varian terang maupun gelap tiap tema.
        AppPalette.entries.forEach { palette ->
            listOf(palette.light, palette.darkVariant).forEach { v ->
                val surfaces = v.bgStops.toList() + v.cardStops.toList()
                surfaces.forEach { bg ->
                    assertTrue(
                        "${palette.label} dark=${v.dark} teks",
                        LuxuryTheme.contrastRatio(v.text, bg) >= 4.5,
                    )
                    assertTrue(
                        "${palette.label} dark=${v.dark} muted",
                        LuxuryTheme.contrastRatio(v.muted, bg) >= 4.5,
                    )
                    assertTrue(
                        "${palette.label} dark=${v.dark} aksen",
                        LuxuryTheme.contrastRatio(v.accentText, bg) >= 4.5,
                    )
                    assertTrue(
                        "${palette.label} dark=${v.dark} bahaya",
                        LuxuryTheme.contrastRatio(v.dangerText, bg) >= 4.5,
                    )
                    assertTrue(
                        "${palette.label} dark=${v.dark} peringatan",
                        LuxuryTheme.contrastRatio(v.warnText, bg) >= 4.5,
                    )
                    assertTrue(
                        "${palette.label} dark=${v.dark} ok",
                        LuxuryTheme.contrastRatio(v.okText, bg) >= 4.5,
                    )
                }
                v.primaryStops.forEach { bg ->
                    assertTrue(
                        "${palette.label} dark=${v.dark} tombol utama",
                        LuxuryTheme.contrastRatio(v.onPrimary, bg) >= 4.5,
                    )
                }
                // Teks putih di bilah atas diskusi (warna deep).
                assertTrue(
                    "${palette.label} dark=${v.dark} deep",
                    LuxuryTheme.contrastRatio(0xFFFFFFFF.toInt(), v.deep) >= 4.5,
                )
                // Teks di chip menu (chipBg) tetap terbaca.
                assertTrue(LuxuryTheme.contrastRatio(v.muted, v.chipBg) >= 4.5)
                assertTrue(LuxuryTheme.contrastRatio(v.accentText, v.chipBg) >= 4.5)
            }
        }
    }

    @Test fun lightVariantsAreLightDarkVariantsAreDark() {
        AppPalette.entries.forEach { palette ->
            assertFalse(palette.light.dark)
            assertTrue(palette.darkVariant.dark)
            palette.light.bgStops.forEach { c ->
                val lum = 0.299 * ((c shr 16) and 0xFF) +
                    0.587 * ((c shr 8) and 0xFF) + 0.114 * (c and 0xFF)
                assertTrue("${palette.label} terang terlalu gelap", lum > 200)
            }
            palette.darkVariant.bgStops.forEach { c ->
                val lum = 0.299 * ((c shr 16) and 0xFF) +
                    0.587 * ((c shr 8) and 0xFF) + 0.114 * (c and 0xFF)
                assertTrue("${palette.label} gelap terlalu terang", lum < 80)
            }
        }
    }

    @Test fun oldModesStillRespected() {
        // Gelap/Terang memaksa varian tema yang sama; Sesuai tema dan
        // Gambar sendiri mengikuti rupa asli tema.
        AppPalette.entries.forEach { palette ->
            assertTrue(AppThemeLogic.effectiveDark(DashboardTheme.DARK, palette))
            assertFalse(AppThemeLogic.effectiveDark(DashboardTheme.LIGHT, palette))
            assertEquals(
                palette.naturalDark,
                AppThemeLogic.effectiveDark(DashboardTheme.PINK, palette),
            )
            assertEquals(
                palette.naturalDark,
                AppThemeLogic.effectiveDark(DashboardTheme.CUSTOM, palette),
            )
            assertEquals(
                palette.darkVariant,
                AppThemeLogic.variant(DashboardTheme.DARK, palette),
            )
            assertEquals(
                palette.light,
                AppThemeLogic.variant(DashboardTheme.LIGHT, palette),
            )
        }
        // Tema gelap asli tampil gelap tanpa mode Gelap.
        assertTrue(AppPalette.HITAM_EMAS.naturalDark)
        assertTrue(AppPalette.DARK_BLUE_METALIK.naturalDark)
        assertFalse(AppPalette.MINT_SEGAR.naturalDark)
    }

    @Test fun themeFileRoundTripAndLegacyReadable() {
        AppPalette.entries.forEach { palette ->
            DashboardTheme.entries.forEach { mode ->
                val (dark, parsed) = AppThemeLogic.parseFile(
                    AppThemeLogic.fileContent(mode, palette),
                )
                assertEquals(palette, parsed)
                assertEquals(AppThemeLogic.effectiveDark(mode, palette), dark)
            }
        }
        // Format lama dari v0.18.6 ke bawah tetap terbaca.
        assertTrue(AppThemeLogic.parseFile("dark").first)
        assertFalse(AppThemeLogic.parseFile("pink").first)
        assertFalse(AppThemeLogic.parseFile(null).first)
        assertEquals(AppPalette.DEFAULT, AppThemeLogic.parseFile("dark").second)
        // Tema gelap asli membuat halaman slot ikut gelap.
        assertTrue(
            ThemeSync.isDark(
                AppThemeLogic.fileContent(
                    DashboardTheme.PINK, AppPalette.HITAM_EMAS,
                ),
            ),
        )
        assertFalse(
            ThemeSync.isDark(
                AppThemeLogic.fileContent(
                    DashboardTheme.LIGHT, AppPalette.HITAM_EMAS,
                ),
            ),
        )
    }

    @Test fun scrimAndDockStayNearlyOpaque() {
        AppPalette.entries.forEach { palette ->
            listOf(palette.light, palette.darkVariant).forEach { v ->
                assertTrue(((v.wallpaperScrim() ushr 24) and 0xFF) >= 0xE0)
                v.dockStops().forEach { c ->
                    assertTrue(((c ushr 24) and 0xFF) >= 0xF0)
                }
            }
        }
    }

    @Test fun calmKeepsSlotIdentityPerTheme() {
        val vivid = 0xFF00C853.toInt()
        AppPalette.entries.forEach { palette ->
            val calm = palette.calm(vivid)
            fun spread(c: Int): Int {
                val ch = listOf((c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF)
                return ch.max() - ch.min()
            }
            assertTrue("${palette.label} calm", spread(calm) < spread(vivid))
            assertEquals(0xFF, (calm ushr 24) and 0xFF)
        }
        // Biru Metalik: hasil calm sama persis dengan v0.18.6.
        assertEquals(LuxuryTheme.calm(vivid), AppPalette.BIRU_METALIK.calm(vivid))
    }
}
