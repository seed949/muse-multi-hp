package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.18.8 warnai chat; v0.18.9 dipersempit drastis setelah
 * tangkapan layar Zeed: pemilih luas lama membuat blok teks pekat.
 */
class ChatTintTest {

    /** Pemilih di CSS: teks sebelum tiap kurung kurawal buka. */
    private fun selectors(css: String): Set<String> =
        css.split('{').dropLast(1).map { chunk ->
            chunk.substringAfterLast('}').trim()
        }.flatMap { it.split(',') }.map { it.trim() }.toSet()

    @Test fun cssOnlyTouchesPageBackgroundAndFocusAccent() {
        // Daftar putih pemilih: tidak ada pemilih yang bisa mengenai
        // wadah pesan, gelembung, bilah samping, atau ikon — termasuk
        // struktur bersarang seperti tangkapan layar Zeed
        // (main > div.message > div.bubble > p, aside > button.primary).
        AppPalette.entries.forEach { palette ->
            listOf(palette.light, palette.darkVariant).forEach { v ->
                val css = ChatTint.css(v)
                assertEquals(
                    "${palette.label} dark=${v.dark} pemilih",
                    ChatTint.ALLOWED_SELECTORS, selectors(css),
                )
                val lower = css.lowercase()
                listOf(
                    "[class", "article", "data-message", "message",
                    "bubble", "primary", "::selection", "aside", "nav",
                    "button",
                ).forEach { bad ->
                    assertFalse(
                        "${palette.label} dark=${v.dark} mengandung $bad",
                        lower.contains(bad),
                    )
                }
            }
        }
    }

    @Test fun cssNeverRecolorsTextOrMessageContainers() {
        // Tidak ada warna teks sama sekali, dan background hanya
        // gradasi latar halaman + transparan permukaan besar.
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
                assertFalse(
                    "${palette.label} dark=${v.dark} warna teks",
                    Regex("(?m)^\\s*color:").containsMatchIn(css),
                )
                assertEquals(
                    "${palette.label} dark=${v.dark} jumlah background",
                    2, css.split("background:").size - 1,
                )
                assertTrue(css.contains("background:transparent"))
                assertTrue(css.contains("linear-gradient"))
            }
        }
    }

    @Test fun cssFollowsSelectedTheme() {
        val seen = mutableSetOf<String>()
        AppPalette.entries.forEach { palette ->
            val css = ChatTint.css(palette.natural())
            assertTrue(seen.add(css))
            val bg = "#%06X".format(palette.natural().bgStops[0] and 0xFFFFFF)
            assertTrue("${palette.label} latar tema", css.contains(bg))
        }
        assertEquals(8, seen.size)
    }

    @Test fun originalTextStaysReadableOnThemedBackground() {
        // Teks asli Muse tidak diubah: teks gelap halaman terang di
        // atas gradasi varian terang, teks terang halaman gelap di
        // atas gradasi varian gelap, kontras >= 4,5 semua tema.
        AppPalette.entries.forEach { palette ->
            palette.light.bgStops.forEach { bg ->
                assertTrue(
                    "${palette.label} teks gelap di latar terang",
                    LuxuryTheme.contrastRatio(0xFF111111.toInt(), bg) >= 4.5,
                )
            }
            palette.darkVariant.bgStops.forEach { bg ->
                assertTrue(
                    "${palette.label} teks terang di latar gelap",
                    LuxuryTheme.contrastRatio(0xFFFFFFFF.toInt(), bg) >= 4.5,
                )
            }
        }
    }

    @Test fun applyScriptPicksVariantFromPageAndIsGuarded() {
        val script = ChatTint.applyScript(AppPalette.UNGU_SENJA)
        // Kedua varian dibawa; pilihan dari latar halaman Muse,
        // bukan tema aplikasi (kasus Zeed: tema gelap, halaman terang).
        assertTrue(script.contains("applied-light"))
        assertTrue(script.contains("applied-dark"))
        assertTrue(script.contains("getComputedStyle"))
        assertTrue(script.contains("prefers-color-scheme: dark"))
        // Penanda lama dicabut dulu sebelum mengukur latar, jadi
        // lapisan sendiri tidak mengacaukan deteksi dan tidak menumpuk.
        assertTrue(script.contains("getElementById('${ChatTint.STYLE_ID}')"))
        assertEquals(1, script.split("createElement('style')").size - 1)
        assertTrue(script.contains("h!=='muse.ai'"))
        assertTrue(script.contains("skip-structure"))
        assertTrue(script.contains("catch(e)"))
        assertEquals(script, ChatTint.applyScript(AppPalette.UNGU_SENJA))
        assertFalse(script == ChatTint.applyScript(AppPalette.HITAM_EMAS))
        // CSS yang dibawa skrip juga hanya pemilih daftar putih.
        assertFalse(script.lowercase().contains("[class"))
        assertFalse(script.lowercase().contains("::selection"))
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
        assertEquals(
            true to AppPalette.HITAM_EMAS, AppThemeLogic.parseFile(off),
        )
    }
}
