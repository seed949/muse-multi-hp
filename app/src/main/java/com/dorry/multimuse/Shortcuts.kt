package com.dorry.multimuse

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import com.dorry.multimuse.data.AvatarStore
import com.dorry.multimuse.data.Space
import com.dorry.multimuse.data.SpaceStore

/**
 * Shortcut per Space: tekan lama ikon aplikasi (dinamis, maks 5 dari
 * sistem) + ikon sendiri di layar utama (pinned, v0.15 fitur 4) dengan
 * avatar gambar Space kalau ada. Urutan mengikuti urutan tampil dashboard.
 */
object Shortcuts {
    fun refresh(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return
        try {
            val manager = context.getSystemService(ShortcutManager::class.java) ?: return
            val spaces = SpaceStore.load(context)
            val shortcuts = spaces.mapIndexed { index, space ->
                ShortcutInfo.Builder(context, "space_${space.slot}")
                    .setShortLabel(space.name)
                    .setLongLabel(space.name)
                    .setIcon(iconFor(context, space))
                    .setIntent(spaceIntent(context, space))
                    .setRank(index)
                    .build()
            }
            manager.dynamicShortcuts = shortcuts.take(manager.maxShortcutCountPerActivity)
        } catch (e: Exception) {
            // Launcher tidak mendukung — dashboard tetap jalan.
        }
    }

    /** Minta sistem menaruh ikon Space ini di layar utama. True kalau permintaan terkirim. */
    fun requestPinned(context: Context, space: Space): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return try {
            val manager = context.getSystemService(ShortcutManager::class.java) ?: return false
            if (!manager.isRequestPinShortcutSupported) return false
            val info = ShortcutInfo.Builder(context, "pinned_space_${space.slot}")
                .setShortLabel(space.name)
                .setLongLabel(space.name)
                .setIcon(iconFor(context, space))
                .setIntent(spaceIntent(context, space))
                .build()
            manager.requestPinShortcut(info, null)
        } catch (e: Exception) {
            false
        }
    }

    private fun iconFor(context: Context, space: Space): Icon {
        val bitmap = AvatarStore.load(context, space.avatarFile)
        return if (bitmap != null) {
            Icon.createWithBitmap(bitmap)
        } else {
            Icon.createWithResource(context, R.mipmap.ic_launcher)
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
            8 -> SpaceActivity8::class.java
            9 -> SpaceActivity9::class.java
            10 -> SpaceActivity10::class.java
            else -> SpaceActivity1::class.java
        }
        return Intent(context, activityClass).apply {
            action = "com.dorry.multimuse.OPEN_SPACE"
            putExtra("space_id", space.id)
        }
    }
}
