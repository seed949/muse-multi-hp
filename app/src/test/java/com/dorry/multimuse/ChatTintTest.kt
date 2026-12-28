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
                    setOf("html", "body", "textarea:focus",
                        "input[type=\"text\"]:focus",
                        "[contenteditable=\"true\"]:focus"),
                    selectors(css),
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
                    1, css.split("background:").size - 1,
                )
                assertTrue(css.contains("linear-gradient"))
            }
        }
    }

    @Test fun cssFollowsSelectedTheme() {
        val seen = mutableSetOf<String>()
        AppPalette.entries.forEach { palette ->
            val css = ChatTint.css(palette.natural())
            assertTrue(seen.add(css))
            val bg = "#%06X".format(ChatTint.gradientStops(palette.natural())[0] and 0xFFFFFF)
            assertTrue("${palette.label} latar tema", css.contains(bg))
        }
        assertEquals(8, seen.size)
    }

    @Test fun originalTextStaysReadableOnThemedBackground() {
        // Teks asli Muse tidak diubah: teks gelap halaman terang di
        // atas gradasi varian terang, teks terang halaman gelap di
        // atas gradasi varian gelap, kontras >= 4,5 semua tema.
        AppPalette.entries.forEach { palette ->
            ChatTint.gradientStops(palette.light).forEach { bg ->
                assertTrue(
                    "${palette.label} teks gelap di latar terang",
                    LuxuryTheme.contrastRatio(0xFF111111.toInt(), bg) >= 4.5,
                )
            }
            ChatTint.gradientStops(palette.darkVariant).forEach { bg ->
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

    @Test fun applyScriptMeasuresOpaqueContainersOnly() {
        // v0.19.0: gradasi html/body tertutup wadah opak muse.ai,
        // jadi skrip mengukur wadah besar sewarna latar halaman dan
        // hanya itu yang ditransparankan; gelembung kecil/beda warna
        // tidak memenuhi syarat ukuran+warna.
        val script = ChatTint.applyScript(AppPalette.UNGU_SENJA)
        assertTrue(script.contains("data-multy-tint"))
        assertTrue(script.contains("MutationObserver"))
        assertTrue(script.contains("getBoundingClientRect"))
        assertTrue(script.contains("background','transparent','important'"))
        assertTrue(script.contains(ChatTint.MAX_CHANNEL_DIFF.toString()))
        assertFalse(script.lowercase().contains("[class"))
        // Gradasi terang v0.19.1 lebih kuat dari chip polos: dicampur
        // warna utama tema, bukan putih dan bukan chip mentah.
        val light = ChatTint.gradientStops(AppPalette.UNGU_SENJA.light)
        assertTrue(light[0] != AppPalette.UNGU_SENJA.light.chipBg)
        assertTrue(light[0] != 0xFFFFFFFF.toInt())
    }

    @Test fun removeScriptOnlyRemovesOwnMarker() {
        val script = ChatTint.removeScript()
        assertTrue(script.contains("getElementById('${ChatTint.STYLE_ID}')"))
        assertTrue(script.contains("removeChild"))
        assertTrue(script.contains("data-multy-tint"))
        assertTrue(script.contains("disconnect"))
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
        assertEquals("light|mint_segar|chat1|font115", on)
        assertTrue(AppThemeLogic.parseFileFull(on).chatTint)
        assertTrue(ThemeSync.chatTint(on))

        val off = AppThemeLogic.fileContent(
            DashboardTheme.DARK, AppPalette.HITAM_EMAS, chatTint = false,
        )
        assertEquals("dark|hitam_emas|chat0|font115", off)
        assertFalse(ThemeSync.chatTint(off))

        assertFalse(ThemeSync.chatTint("dark|biru_metalik"))
        assertFalse(ThemeSync.chatTint("dark"))
        assertFalse(ThemeSync.chatTint(null))
        assertEquals(
            true to AppPalette.HITAM_EMAS, AppThemeLogic.parseFile(off),
        )
    }

    @Test fun gradientStrongerThanPlainChipYetReadable() {
        // v0.19.1: tiap hentian lebih jenuh/berwarna daripada latar
        // polosnya (jarak warna dari putih untuk terang, dari hitam
        // untuk gelap bertambah), kontras teks asli tetap >= 4,5.
        fun dist(a: Int, b: Int): Int = listOf(16, 8, 0).sumOf { sh ->
            kotlin.math.abs(((a shr sh) and 0xFF) - ((b shr sh) and 0xFF))
        }
        AppPalette.entries.forEach { palette ->
            val light = ChatTint.gradientStops(palette.light)
            assertTrue(
                palette.label + " terang lebih kuat",
                dist(light[0], 0xFFFFFFFF.toInt()) >
                    dist(palette.light.chipBg, 0xFFFFFFFF.toInt()),
            )
            light.forEach { bg ->
                assertTrue(
                    palette.label + " teks gelap terbaca",
                    LuxuryTheme.contrastRatio(0xFF111111.toInt(), bg) >= 4.5,
                )
            }
            val dark = ChatTint.gradientStops(palette.darkVariant)
            assertTrue(
                palette.label + " gelap lebih berwarna",
                dist(dark[0], 0xFF000000.toInt()) >
                    dist(palette.darkVariant.bgStops[0], 0xFF000000.toInt()),
            )
            dark.forEach { bg ->
                assertTrue(
                    palette.label + " teks terang terbaca",
                    LuxuryTheme.contrastRatio(0xFFFFFFFF.toInt(), bg) >= 4.5,
                )
            }
        }
    }

    @Test fun gradientSaturationNotWashedOut() {
        // v0.19.2: tangkapan layar Zeed v0.19.1 warnanya pudar
        // pastel. Kejenuhan HSV rata-rata hentian dikunci jauh di
        // atas campuran lama (terang 0,13–0,27; gelap sudah jenuh
        // tetapi dangkal), kontras teks asli tetap >= 4,5.
        fun saturation(c: Int): Double {
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            return if (max == 0) 0.0 else (max - min).toDouble() / max
        }
        AppPalette.entries.forEach { palette ->
            val light = ChatTint.gradientStops(palette.light)
            val lightSat = light.map { saturation(it) }.average()
            assertTrue(
                "${palette.label} terang jenuh $lightSat",
                lightSat >= 0.28,
            )
            light.forEach { bg ->
                assertTrue(
                    "${palette.label} teks gelap terbaca",
                    LuxuryTheme.contrastRatio(0xFF111111.toInt(), bg) >= 4.5,
                )
            }
            val dark = ChatTint.gradientStops(palette.darkVariant)
            val darkSat = dark.map { saturation(it) }.average()
            assertTrue(
                "${palette.label} gelap jenuh $darkSat",
                darkSat >= 0.70,
            )
            dark.forEach { bg ->
                assertTrue(
                    "${palette.label} teks terang terbaca",
                    LuxuryTheme.contrastRatio(0xFFFFFFFF.toInt(), bg) >= 4.5,
                )
            }
        }
        // Kasus persis tangkapan layar Zeed: Merah Rubi terang
        // tidak lagi merah muda pucat.
        val rubi = ChatTint.gradientStops(AppPalette.MERAH_RUBI.light)
        assertTrue(rubi.map { saturation(it) }.average() >= 0.40)
    }

    @Test fun chatFontSizeChoicesDefaultBesar() {
        assertEquals(
            listOf("Kecil", "Normal", "Besar", "Sangat besar"),
            ChatFontSize.entries.map { it.label },
        )
        assertEquals(listOf(92, 100, 110, 120),
            ChatFontSize.entries.map { it.textZoom })
        // View lapang: skala halaman, lebar gelembung, dan jarak
        // naik seiring pilihan; bawaan Besar sudah lapang.
        assertEquals(listOf(96, 100, 108, 116),
            ChatFontSize.entries.map { it.viewScale })
        assertEquals(listOf(88, 92, 96, 98),
            ChatFontSize.entries.map { it.bubbleWidthPct })
        assertTrue(ChatFontSize.DEFAULT.bubbleWidthPct >= 95)
        assertTrue(ChatFontSize.DEFAULT.gapPx >= 12)
        assertEquals(ChatFontSize.BESAR, ChatFontSize.DEFAULT)
        assertEquals(ChatFontSize.BESAR, ChatFontSize.parse(null))
        assertEquals(ChatFontSize.BESAR, ChatFontSize.parse("tidak-ada"))
        // Tersimpan lewat file tema bersama; format lama tanpa
        // ukuran huruf dianggap Besar (bawaan keluhan Zeed).
        val raw = AppThemeLogic.fileContent(
            DashboardTheme.PINK, AppPalette.UNGU_SENJA,
            chatTint = true, chatFont = ChatFontSize.SANGAT_BESAR,
        )
        assertEquals(ChatFontSize.SANGAT_BESAR, ThemeSync.chatFont(raw))
        assertEquals(ChatFontSize.BESAR, ThemeSync.chatFont("dark|ungu_senja|chat1"))
        assertEquals(ChatFontSize.BESAR, ThemeSync.chatFont(null))
        assertEquals(ChatFontSize.KECIL, ThemeSync.chatFont("light|mint_segar|chat0|font90"))
    }

    @Test fun viewScriptWidensBubblesSafely() {
        val script = ChatTint.viewScript(ChatFontSize.BESAR)
        // Gelembung dilebarkan + jarak lega + baris lega.
        assertTrue(script.contains("max-width','96%"))
        assertTrue(script.contains("margin-bottom','14px"))
        assertTrue(script.contains("line-height','1.55"))
        // Kotak ketik dan unsur tetap tidak disentuh.
        assertTrue(script.contains("textarea,input"))
        assertTrue(script.contains("contenteditable"))
        assertTrue(script.contains("'fixed'"))
        assertTrue(script.contains("'sticky'"))
        // Tanpa pemilih kelas generik; gaya asli disimpan/dipulihkan.
        assertFalse(script.lowercase().contains("[class"))
        assertTrue(script.contains("data-multy-view"))
        assertTrue(script.contains("h!=='muse.ai'"))
        // Cabut lapisan memulihkan view juga.
        assertTrue(ChatTint.removeScript().contains("data-multy-view"))
        assertTrue(ChatTint.removeScript().contains("__multyViewObs"))
    }
}
