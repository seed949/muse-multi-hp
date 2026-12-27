package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.18.8: lapisan warna chat mengikuti tema — aman dan idempoten. */
class ChatTintTest {

    @Test fun cssOnlyChangesColorsNeverHidesOrMoves() {
        // Hanya warna: tidak ada properti yang menyembunyikan,
        // menutupi, menggeser, atau mengubah ukuran elemen.
        val forbidden = listOf(
            "display", "visibility", "opacity", "position", "z-index",
            "width", "height", "margin", "padding", "transform",
            "pointer-events", "overflow", "font-size", "content:",
        )
        AppPalette.entries.forEach { palette ->
            listOf(palette.light, palette.darkVariant).forEach { v ->
                val css = ChatTint.css(v).lowercase()
                forbidden.forEach { prop ->
                    assertFalse(
                        "${palette.label} dark=${v.dark} mengandung $prop",
                        css.contains(prop),
                    )
                }
                assertTrue(css.contains("--multy-bg"))
                assertTrue(css.contains("linear-gradient"))
            }
        }
    }

    @Test fun cssFollowsSelectedTheme() {
        // Ganti tema = warna CSS ikut ganti, di 8 tema.
        val seen = mutableSetOf<String>()
        AppPalette.entries.forEach { palette ->
            val css = ChatTint.css(palette.natural())
            assertTrue(seen.add(css))
            val bg = "#%06X".format(palette.natural().bgStops[0] and 0xFFFFFF)
            assertTrue("${palette.label} latar tema", css.contains(bg))
        }
        assertEquals(8, seen.size)
    }

    @Test fun chatTextContrastReadableInEveryTheme() {
        // Teks chat di atas latar, kartu (gelembung), dan chip
        // (gelembung sendiri) >= 4,5 di semua tema x dua varian.
        AppPalette.entries.forEach { palette ->
            listOf(palette.light, palette.darkVariant).forEach { v ->
                val surfaces = v.bgStops.toList() + v.cardStops.toList() +
                    listOf(v.chipBg)
                surfaces.forEach { bg ->
                    assertTrue(
                        "${palette.label} dark=${v.dark} teks chat",
                        LuxuryTheme.contrastRatio(v.text, bg) >= 4.5,
                    )
                    assertTrue(
                        "${palette.label} dark=${v.dark} tautan chat",
                        LuxuryTheme.contrastRatio(v.accentText, bg) >= 4.5,
                    )
                }
                v.primaryStops.forEach { bg ->
                    assertTrue(
                        "${palette.label} dark=${v.dark} tombol utama",
                        LuxuryTheme.contrastRatio(0xFFFFFFFF.toInt(), bg) >= 4.5,
                    )
                }
            }
        }
    }

    @Test fun applyScriptIsIdempotentAndGuarded() {
        val v = AppPalette.BIRU_METALIK.light
        val script = ChatTint.applyScript(v)
        // Satu penanda sendiri: dipakai ulang, tidak ditumpuk.
        assertTrue(script.contains("getElementById('${ChatTint.STYLE_ID}')"))
        assertTrue(script.contains("el.textContent!==css"))
        assertEquals(
            1,
            script.split("createElement('style')").size - 1,
        )
        // Hanya muse.ai; struktur tidak dikenal berhenti bersih.
        assertTrue(script.contains("h!=='muse.ai'"))
        assertTrue(script.contains("skip-structure"))
        assertTrue(script.contains("catch(e)"))
        // Suntikan yang sama persis menghasilkan skrip yang sama.
        assertEquals(script, ChatTint.applyScript(v))
        // Tema lain menghasilkan warna lain lewat penanda yang sama.
        assertFalse(
            script == ChatTint.applyScript(AppPalette.HITAM_EMAS.darkVariant),
        )
    }

    @Test fun removeScriptOnlyRemovesOwnMarker() {
        val script = ChatTint.removeScript()
        assertTrue(script.contains("getElementById('${ChatTint.STYLE_ID}')"))
        assertTrue(script.contains("removeChild"))
        assertFalse(script.contains("reload"))
        assertFalse(script.contains("innerHTML"))
    }

    @Test fun hostGateOnlyMuse() {
        assertTrue(ChatTint.isMuseHost("muse.ai"))
        assertTrue(ChatTint.isMuseHost("www.muse.ai"))
        assertFalse(ChatTint.isMuseHost("claude.ai"))
        assertFalse(ChatTint.isMuseHost("discord.com"))
        assertFalse(ChatTint.isMuseHost("muse.ai.evil.example"))
        assertFalse(ChatTint.isMuseHost(null))
    }

    @Test fun themeFileCarriesChatTintDefaultOff() {
        // Format baru membawa saklar; format lama = mati.
        val on = AppThemeLogic.fileContent(
            DashboardTheme.PINK, AppPalette.MINT_SEGAR, chatTint = true,
        )
        assertEquals("light|mint_segar|chat1", on)
        assertTrue(AppThemeLogic.parseFileFull(on).chatTint)
        assertTrue(ThemeSync.chatTint(on))

        val off = AppThemeLogic.fileContent(
            DashboardTheme.DARK, AppPalette.HITAM_EMAS, chatTint = false,
        )
        assertEquals("dark|hitam_emas|chat0", off)
        assertFalse(ThemeSync.chatTint(off))

        assertFalse(ThemeSync.chatTint("dark|biru_metalik"))
        assertFalse(ThemeSync.chatTint("dark"))
        assertFalse(ThemeSync.chatTint(null))
        // Pembaca lama tetap bekerja.
        assertEquals(
            true to AppPalette.HITAM_EMAS, AppThemeLogic.parseFile(off),
        )
    }
}
