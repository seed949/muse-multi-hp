package com.dorry.multimuse

/**
 * v0.17.2: menu satu tombol (permintaan Seed 22 Des 2026).
 * Semua alat dashboard yang dulu grid ALAT + dua tombol lebar kini
 * tinggal di panel Menu berkelompok. File ini hanya daftar isi +
 * label; aksi tiap entri tetap fungsi lama di MainActivity.
 */
object MenuLogic {

    data class Entry(val id: String, val group: String, val icon: String, val label: String)

    const val GROUP_TAMPILAN = "Tampilan & keamanan"
    const val GROUP_DATA = "Data"
    const val GROUP_PANTAUAN = "Pantauan"
    const val GROUP_LAINNYA = "Lainnya"

    /** Urutan tampil di panel; 12 fungsi lama, tidak ada yang hilang. */
    val entries: List<Entry> = listOf(
        Entry("theme", GROUP_TAMPILAN, "🎨", "Tema"),
        Entry("lock", GROUP_TAMPILAN, "🔒", "Kunci"),
        Entry("backup", GROUP_DATA, "💾", "Backup"),
        Entry("restore", GROUP_DATA, "♻️", "Pulihkan"),
        Entry("auto_backup", GROUP_DATA, "🕐", "Backup otomatis"),
        Entry("download_dir", GROUP_DATA, "⬇️", "Unduhan"),
        Entry("best_quota", GROUP_PANTAUAN, "📊", "Kuota terbanyak"),
        Entry("task_panel", GROUP_PANTAUAN, "🗂️", "Tugas"),
        Entry("ram", GROUP_PANTAUAN, "🧠", "RAM"),
        Entry("alerts", GROUP_PANTAUAN, "🔔", "Peringatan"),
        Entry("auto_approve", GROUP_LAINNYA, "✅", "Auto-approve sepele"),
        Entry("vpn", GROUP_LAINNYA, "🛡️", "VPN"),
        Entry("update", GROUP_LAINNYA, "🔄", "Update"),
    )

    val groups: List<String> = entries.map { it.group }.distinct()

    fun entriesIn(group: String): List<Entry> = entries.filter { it.group == group }

    /** Label tombol Menu di dashboard; lencana bila ada persetujuan menunggu. */
    fun menuButtonLabel(waiting: Int): String =
        if (waiting <= 0) "☰ Menu" else "☰ Menu · $waiting menunggu"

    /** Keterangan kanan entri Tugas di dalam panel. */
    fun taskStateLabel(waiting: Int): String =
        if (waiting <= 0) "" else "$waiting menunggu"
}
