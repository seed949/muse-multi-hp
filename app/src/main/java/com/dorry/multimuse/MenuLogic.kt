package com.dorry.multimuse

/**
 * v0.17.2: menu satu tombol (permintaan Seed 22 Des 2026).
 * Semua alat dashboard yang dulu grid ALAT + dua tombol lebar kini
 * tinggal di panel Menu berkelompok. File ini hanya daftar isi +
 * label; aksi tiap entri tetap fungsi lama di MainActivity.
 *
 * v0.18.4 (permintaan Zeed): kelompok ditata jadi folder buka-tutup
 * yang jelas — ibarat dulu di luar folder, sekarang dimasukkan ke
 * dalam folder. Tidak ada entri yang dibuang: 13 entri yang sama,
 * urutan yang sama, hanya foldernya berikon + berketerangan dan tiap
 * entri punya keterangan satu baris supaya panel terbaca sekilas.
 */
object MenuLogic {

    data class Entry(
        val id: String,
        val group: String,
        val icon: String,
        val label: String,
        val description: String,
    )

    /** Satu folder panel Menu: nama, ikon, dan keterangan isinya. */
    data class Folder(val name: String, val icon: String, val summary: String)

    const val GROUP_TAMPILAN = "Tampilan & keamanan"
    const val GROUP_DATA = "Data & cadangan"
    const val GROUP_PANTAUAN = "Pantauan"
    const val GROUP_LAINNYA = "Jaringan & sistem"

    /** Folder panel dalam urutan tampil. */
    val folders: List<Folder> = listOf(
        Folder(GROUP_TAMPILAN, "🎨", "Tema dashboard dan kunci aplikasi"),
        Folder(GROUP_DATA, "🗄️", "Backup, pulihkan, dan folder unduhan"),
        Folder(GROUP_PANTAUAN, "📊", "Kuota, tugas, RAM, dan peringatan"),
        Folder(GROUP_LAINNYA, "🛡️", "Auto-approve, VPN, dan update aplikasi"),
    )

    /** Urutan tampil di panel; 13 fungsi lama, tidak ada yang hilang. */
    val entries: List<Entry> = listOf(
        Entry("theme", GROUP_TAMPILAN, "🎨", "Tema aplikasi", "8 tema warna, terang/gelap, atau gambar sendiri"),
        Entry("lock", GROUP_TAMPILAN, "🔒", "Kunci", "PIN dan sidik jari pengunci aplikasi"),
        Entry("backup", GROUP_DATA, "💾", "Backup", "Simpan daftar Space ke file"),
        Entry("restore", GROUP_DATA, "♻️", "Pulihkan", "Kembalikan daftar Space dari file"),
        Entry("auto_backup", GROUP_DATA, "🕐", "Backup otomatis", "Cadangan harian terjadwal"),
        Entry("download_dir", GROUP_DATA, "⬇️", "Unduhan", "Folder tujuan file unduhan slot"),
        Entry("best_quota", GROUP_PANTAUAN, "📊", "Kuota terbanyak", "Buka akun dengan sisa kuota terbesar"),
        Entry("task_panel", GROUP_PANTAUAN, "🗂️", "Tugas", "Tugas dan persetujuan semua akun"),
        Entry("ram", GROUP_PANTAUAN, "🧠", "RAM", "Slot hidup dan pemakaian memori"),
        Entry("alerts", GROUP_PANTAUAN, "🔔", "Peringatan", "Peringatan dini kuota dan tugas"),
        Entry("auto_approve", GROUP_LAINNYA, "✅", "Auto-approve sepele", "Aturan persetujuan otomatis di panel Tugas"),
        Entry("vpn", GROUP_LAINNYA, "🛡️", "VPN", "VPN WireGuard khusus aplikasi ini"),
        Entry("update", GROUP_LAINNYA, "🔄", "Update", "Periksa versi aplikasi terbaru"),
    )

    val groups: List<String> = folders.map { it.name }

    fun entriesIn(group: String): List<Entry> = entries.filter { it.group == group }

    fun folderOf(group: String): Folder = folders.first { it.name == group }

    /**
     * Folder yang terbuka saat panel pertama dibuka: folder Pantauan
     * bila ada persetujuan menunggu (yang paling mendesak terlihat
     * tanpa mengetuk), selain itu folder pertama. Folder lain tertutup
     * supaya panel ringkas; isinya tetap satu ketukan jauhnya.
     */
    fun defaultOpenGroup(waiting: Int): String =
        if (waiting > 0) GROUP_PANTAUAN else GROUP_TAMPILAN

    /** Label tombol Menu di dashboard; lencana bila ada persetujuan menunggu. */
    fun menuButtonLabel(waiting: Int): String =
        if (waiting <= 0) "☰ Menu" else "☰ Menu · $waiting menunggu"

    /** Keterangan kanan entri Tugas di dalam panel. */
    fun taskStateLabel(waiting: Int): String =
        if (waiting <= 0) "" else "$waiting menunggu"
}
