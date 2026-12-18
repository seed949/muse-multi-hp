package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.16.3: urutan + format panel tugas (murni tampilan). */
class TaskPanelLogicTest {

    private fun row(slot: Int, t: TaskCounts?) = TaskPanelRow(slot, t)

    @Test fun waitingApprovalFirstThenRunningThenDoneThenUnread() {
        val rows = listOf(
            row(1, null),
            row(2, TaskCounts(0, 0, 5)),
            row(3, TaskCounts(2, 0, 0)),
            row(4, TaskCounts(0, 1, 0)),
            row(5, TaskCounts(1, 3, 9)),
        )
        assertEquals(
            listOf(3, 5, 4, 2, 1),
            TaskPanelLogic.sorted(rows).map { it.slot },
        )
    }

    @Test fun zeroTotalCountsAsUnreadAndKeepsSlotOrder() {
        val rows = listOf(
            row(7, TaskCounts(0, 0, 0)),
            row(2, null),
            row(5, TaskCounts(0, 0, 1)),
        )
        val sorted = TaskPanelLogic.sorted(rows)
        assertEquals(listOf(5, 2, 7), sorted.map { it.slot })
        assertFalse(TaskPanelLogic.isRead(rows[0].counts))
        assertFalse(TaskPanelLogic.isRead(null))
        assertTrue(TaskPanelLogic.isRead(TaskCounts(0, 0, 1)))
    }

    @Test fun needsAttentionOnlyWhenWaiting() {
        assertTrue(TaskPanelLogic.needsAttention(TaskCounts(1, 0, 0)))
        assertFalse(TaskPanelLogic.needsAttention(TaskCounts(0, 2, 3)))
        assertFalse(TaskPanelLogic.needsAttention(null))
    }
}
