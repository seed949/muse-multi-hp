package com.dorry.multimuse

/**
 * Daftar aksi dialog VPN per keadaan (v0.16.7) — murni, bisa dites unit.
 *
 * Bug v0.16.6: dialog memakai AlertDialog.setMessage() + setItems()
 * sekaligus. Di Android keduanya saling meniadakan — pesan tampil,
 * daftar aksi tidak pernah dirender, dialog hanya punya tombol TUTUP
 * sehingga config tidak bisa dimasukkan. Sejak v0.16.7 dialog dibangun
 * dengan tampilan sendiri (teks status + tombol per aksi dari daftar ini).
 */
object VpnDialogLogic {

    enum class Action(val label: String) {
        NYALAKAN("Nyalakan VPN"),
        MATIKAN("Matikan VPN"),
        IMPOR_FILE("Impor file config (.conf)"),
        TEMPEL_TEKS("Tempel teks config"),
        HAPUS_CONFIG("Hapus config"),
    }

    fun actions(status: VpnManager.Status, hasConfig: Boolean): List<Action> {
        val out = mutableListOf<Action>()
        when {
            status == VpnManager.Status.TERHUBUNG ||
                status == VpnManager.Status.MENYAMBUNG -> out.add(Action.MATIKAN)
            hasConfig -> out.add(Action.NYALAKAN)
        }
        out.add(Action.IMPOR_FILE)
        out.add(Action.TEMPEL_TEKS)
        if (hasConfig) out.add(Action.HAPUS_CONFIG)
        return out
    }
}
