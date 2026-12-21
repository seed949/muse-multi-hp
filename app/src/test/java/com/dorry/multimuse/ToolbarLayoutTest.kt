package com.dorry.multimuse

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Penjaga layout bilah atas slot (v0.16.5). Bug 19 Des 2026: tombol zoom
 * baru membuat baris kepenuhan, judul terjepit dan membungkus ke bawah,
 * bilah menggelembung jadi ±1/3 layar hijau kosong. Tes ini mengunci
 * perbaikan: tinggi bilah tetap, judul satu baris terbatas, tombol
 * berbobot (selalu muat), warna slot hanya strip tipis.
 */
class ToolbarLayoutTest {

    private fun layout(): String {
        val candidates = listOf(
            File("src/main/res/layout/activity_space.xml"),
            File("app/src/main/res/layout/activity_space.xml"),
        )
        val f = candidates.firstOrNull { it.exists() }
            ?: error("activity_space.xml tidak ditemukan dari ${File(".").absolutePath}")
        return f.readText()
    }

    @Test
    fun `bilah atas tinggi tetap tidak wrap_content`() {
        val xml = layout()
        val topbar = xml.substringAfter("@+id/space_topbar")
            .substringBefore(">")
        assertTrue("tinggi bilah harus tetap (dp), bukan wrap_content",
            topbar.contains("android:layout_height=\"54dp\""))
    }

    @Test
    fun `judul satu baris dan lebar terbatas`() {
        val xml = layout()
        val title = xml.substringAfter("@+id/space_title")
            .substringBefore("/>")
        assertTrue(title.contains("android:singleLine=\"true\""))
        assertTrue(title.contains("android:maxWidth="))
        assertTrue("judul tidak boleh weight lagi (sumber jepitan)",
            !title.contains("layout_weight"))
    }

    @Test
    fun `semua tombol toolbar berbobot supaya selalu muat`() {
        val xml = layout()
        for (id in listOf("btn_paste_image", "btn_switch_account",
            "btn_fullscreen", "btn_zoom_out", "btn_zoom_in", "btn_home")) {
            val btn = xml.substringAfter("@+id/$id").substringBefore("/>")
            assertTrue("$id harus 0dp+weight", btn.contains("android:layout_width=\"0dp\"")
                && btn.contains("android:layout_weight="))
        }
    }

    @Test
    fun `grup zoom menyatu satu pil v0_17`() {
        val xml = layout()
        assertTrue(xml.contains("@+id/zoom_group"))
    }

    @Test
    fun `warna slot hanya strip aksen tipis`() {
        val xml = layout()
        assertTrue(xml.contains("@+id/space_strip"))
        val strip = xml.substringAfter("@+id/space_strip").substringBefore("/>")
        assertTrue(strip.contains("android:layout_height=\"4dp\""))
    }
}
