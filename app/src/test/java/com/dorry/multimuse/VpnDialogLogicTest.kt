package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bug v0.16.6 (laporan Seed 20 Des 2026): dialog VPN hanya menampilkan
 * tombol TUTUP — aksi impor/nyalakan tidak tampil sama sekali.
 * Tes ini mengunci daftar aksi yang WAJIB ada di tiap keadaan dialog.
 */
class VpnDialogLogicTest {

    @Test fun belumAdaConfigAdaAksiImporDanTempel() {
        val aksi = VpnDialogLogic.actions(VpnManager.Status.MATI, hasConfig = false)
        assertTrue(VpnDialogLogic.Action.IMPOR_FILE in aksi)
        assertTrue(VpnDialogLogic.Action.TEMPEL_TEKS in aksi)
        assertFalse(VpnDialogLogic.Action.NYALAKAN in aksi)
        assertFalse(VpnDialogLogic.Action.MATIKAN in aksi)
        assertFalse(VpnDialogLogic.Action.HAPUS_CONFIG in aksi)
    }

    @Test fun sudahAdaConfigMatiAdaAksiNyalakanDanGanti() {
        val aksi = VpnDialogLogic.actions(VpnManager.Status.MATI, hasConfig = true)
        assertEquals(VpnDialogLogic.Action.NYALAKAN, aksi.first())
        assertTrue(VpnDialogLogic.Action.IMPOR_FILE in aksi)
        assertTrue(VpnDialogLogic.Action.TEMPEL_TEKS in aksi)
        assertTrue(VpnDialogLogic.Action.HAPUS_CONFIG in aksi)
    }

    @Test fun vpnMenyalaAdaAksiMatikan() {
        val aksi = VpnDialogLogic.actions(VpnManager.Status.TERHUBUNG, hasConfig = true)
        assertEquals(VpnDialogLogic.Action.MATIKAN, aksi.first())
        assertFalse(VpnDialogLogic.Action.NYALAKAN in aksi)
    }

    @Test fun vpnMenyambungAdaAksiMatikan() {
        val aksi = VpnDialogLogic.actions(VpnManager.Status.MENYAMBUNG, hasConfig = true)
        assertEquals(VpnDialogLogic.Action.MATIKAN, aksi.first())
    }

    @Test fun vpnGagalBisaDicobaLagi() {
        val aksi = VpnDialogLogic.actions(VpnManager.Status.GAGAL, hasConfig = true)
        assertEquals(VpnDialogLogic.Action.NYALAKAN, aksi.first())
    }

    @Test fun labelAksiBahasaSederhana() {
        assertEquals("Impor file config (.conf)", VpnDialogLogic.Action.IMPOR_FILE.label)
        assertEquals("Tempel teks config", VpnDialogLogic.Action.TEMPEL_TEKS.label)
        assertEquals("Nyalakan VPN", VpnDialogLogic.Action.NYALAKAN.label)
        assertEquals("Matikan VPN", VpnDialogLogic.Action.MATIKAN.label)
        assertEquals("Hapus config", VpnDialogLogic.Action.HAPUS_CONFIG.label)
    }
}
