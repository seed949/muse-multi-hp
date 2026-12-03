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
 * Maksimal 5 (sama dengan jumlah Space); kalau launcher hanya menampilkan
 * 4, yang tampil duluan adalah Space 1–4 (diurutkan berdasarkan rank).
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
            manager.dynamicShortcuts = shortcuts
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
            else -> SpaceActivity1::class.java
        }
        return Intent(context, activityClass).apply {
            action = "com.dorry.multimuse.OPEN_SPACE"
            putExtra("space_id", space.id)
        }
    }
}
