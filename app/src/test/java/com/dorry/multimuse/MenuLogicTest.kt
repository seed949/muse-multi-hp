package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tes menu satu tombol v0.17.2: tidak ada fungsi lama yang hilang. */
class MenuLogicTest {

    @Test
    fun allThirteenToolsPresentExactlyOnce() {
        val ids = MenuLogic.entries.map { it.id }
        assertEquals(13, ids.size)
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(
            setOf(
                "theme", "lock", "backup", "restore", "auto_backup",
                "download_dir", "best_quota", "task_panel", "ram",
                "alerts", "auto_approve", "vpn", "update",
            ),
            ids.toSet(),
        )
    }

    @Test
    fun groupsCoverAllEntriesInOrder() {
        assertEquals(
            listOf(
                MenuLogic.GROUP_TAMPILAN, MenuLogic.GROUP_DATA,
                MenuLogic.GROUP_PANTAUAN, MenuLogic.GROUP_LAINNYA,
            ),
            MenuLogic.groups,
        )
        val grouped = MenuLogic.groups.flatMap { MenuLogic.entriesIn(it) }
        assertEquals(MenuLogic.entries, grouped)
        MenuLogic.groups.forEach { assertTrue(MenuLogic.entriesIn(it).isNotEmpty()) }
    }

    @Test
    fun menuButtonBadgeOnlyWhenWaiting() {
        assertEquals("☰ Menu", MenuLogic.menuButtonLabel(0))
        assertEquals("☰ Menu", MenuLogic.menuButtonLabel(-1))
        assertEquals("☰ Menu · 3 menunggu", MenuLogic.menuButtonLabel(3))
    }

    @Test
    fun taskStateLabelOnlyWhenWaiting() {
        assertEquals("", MenuLogic.taskStateLabel(0))
        assertEquals("2 menunggu", MenuLogic.taskStateLabel(2))
    }

    @Test
    fun foldersCoverEveryEntryWithDescriptions() {
        // v0.18.4: folder buka-tutup tidak boleh menelan entri apa pun.
        assertEquals(MenuLogic.groups, MenuLogic.folders.map { it.name })
        MenuLogic.folders.forEach { folder ->
            assertTrue(folder.icon.isNotEmpty())
            assertTrue(folder.summary.isNotEmpty())
            assertTrue(MenuLogic.entriesIn(folder.name).isNotEmpty())
            assertEquals(folder, MenuLogic.folderOf(folder.name))
        }
        MenuLogic.entries.forEach { entry ->
            assertTrue("keterangan kosong: ${entry.id}", entry.description.isNotEmpty())
            assertTrue(entry.label.isNotEmpty())
        }
    }

    @Test
    fun defaultOpenFolderFollowsWaitingApprovals() {
        assertEquals(MenuLogic.GROUP_TAMPILAN, MenuLogic.defaultOpenGroup(0))
        assertEquals(MenuLogic.GROUP_PANTAUAN, MenuLogic.defaultOpenGroup(2))
    }
}
