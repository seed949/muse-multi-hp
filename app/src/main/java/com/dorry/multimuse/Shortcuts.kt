package com.dorry.multimuse

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import com.dorry.multimuse.data.Space
import com.dorry.multimuse.data.SpaceStore

/**
 * Shortcut dinamis per Space (tekan lama ikon aplikasi → pilih Space).
 * Android membatasi jumlah shortcut dinamis per activity — biasanya 5
 * (ShortcutManager.maxShortcutCountPerActivity). Kalau Seed punya 7 Space,
 * yang dibuat hanya 5 pertama (slot 1–5, diurutkan berdasarkan rank);
 * Space 6–7 tetap bisa dibuka dari dashboard. Daftar tidak pernah
 * dipaksakan melebihi batas sistem: setDynamicShortcuts melempar
 * IllegalArgumentException kalau list-nya kepanjangan, dan kalau itu
 * terjadi SEMUA shortcut hilang — jadi potong dulu ke batas sistem.
 * Dipanggil setiap daftar Space berubah.
 */
object Shortcuts {
    fun refresh(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return
        try {
            val manager = context.getSystemService(ShortcutManager::class.java) ?: return
            val spaces = SpaceStore.load(context).sortedBy { it.slot }
            val shortcuts = spaces.map { space ->
                ShortcutInfo.Builder(context, "space_${space.slot}")
                    .setShortLabel(space.name)
                    .setLongLabel(space.name)
                    .setIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
                    .setIntent(spaceIntent(context, space))
                    .setRank(space.slot)
                    .build()
            }
            // Hormati batas sistem (biasanya 5): Space 6–7 tidak dapat
            // shortcut, tapi tetap dibuka dari dashboard.
            manager.dynamicShortcuts = shortcuts.take(manager.maxShortcutCountPerActivity)
        } catch (e: Exception) {
            // Shortcut gagal dibuat (mis. launcher tidak mendukung) — aplikasi
            // tetap jalan normal lewat dashboard.
        }
    }

    /** Intent eksplisit ke SpaceActivity slot Space ini. */
    fun spaceIntent(context: Context, space: Space): Intent {
        val activityClass = when (space.slot) {
            1 -> SpaceActivity1::class.java
            2 -> SpaceActivity2::class.java
            3 -> SpaceActivity3::class.java
            4 -> SpaceActivity4::class.java
            5 -> SpaceActivity5::class.java
            6 -> SpaceActivity6::class.java
            7 -> SpaceActivity7::class.java
            else -> SpaceActivity1::class.java
        }
        return Intent(context, activityClass).apply {
            action = "com.dorry.multimuse.OPEN_SPACE"
            putExtra("space_id", space.id)
        }
    }
}
