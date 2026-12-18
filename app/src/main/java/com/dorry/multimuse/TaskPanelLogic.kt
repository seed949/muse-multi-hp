package com.dorry.multimuse

/**
 * v0.16.3: urutan panel tugas (murni tampilan, logika baca tidak berubah).
 * Yang menunggu persetujuan paling atas, lalu berjalan, lalu selesai,
 * yang belum terbaca paling bawah. Di dalam kelompok yang sama urutan
 * slot tetap, supaya panel tidak melompat-lompat antar buka.
 */
data class TaskPanelRow(val slot: Int, val counts: TaskCounts?)

object TaskPanelLogic {

    /** Terbaca = ada sinyal tugas sama sekali. */
    fun isRead(counts: TaskCounts?): Boolean = counts != null && counts.total > 0

    /** Perlu perhatian Seed = ada yang menunggu persetujuannya. */
    fun needsAttention(counts: TaskCounts?): Boolean =
        (counts?.waitingApproval ?: 0) > 0

    private fun group(counts: TaskCounts?): Int = when {
        needsAttention(counts) -> 0
        (counts?.running ?: 0) > 0 -> 1
        isRead(counts) -> 2
        else -> 3
    }

    fun sorted(rows: List<TaskPanelRow>): List<TaskPanelRow> =
        rows.sortedWith(
            compareBy<TaskPanelRow> { group(it.counts) }
                .thenByDescending { it.counts?.waitingApproval ?: 0 }
                .thenBy { it.slot },
        )
}
