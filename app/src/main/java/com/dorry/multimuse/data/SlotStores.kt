package com.dorry.multimuse.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.dorry.multimuse.LoginState
import com.dorry.multimuse.LoginStatus
import com.dorry.multimuse.ProxyConf
import com.dorry.multimuse.ProxyLogic
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Penyimpanan antar-proses v0.15.
 *
 * Tiap slot jalan di proses sendiri, jadi SharedPreferences tidak bisa
 * dipercaya untuk data yang ditulis dashboard lalu dibaca proses slot
 * (cache per proses). Semua tanda kecil antar-proses lewat file di
 * filesDir/shared, ditulis atomik (file sementara + rename).
 */
object SharedFiles {
    private fun dir(context: Context): File =
        File(context.filesDir, "shared").apply { mkdirs() }

    fun write(context: Context, name: String, text: String) {
        try {
            val tmp = File(dir(context), "$name.tmp")
            tmp.writeText(text)
            tmp.renameTo(File(dir(context), name))
        } catch (e: Exception) {
            // Gagal tulis tanda kecil tidak boleh menjatuhkan aplikasi.
        }
    }

    fun read(context: Context, name: String): String? = try {
        val f = File(dir(context), name)
        if (f.exists()) f.readText() else null
    } catch (e: Exception) {
        null
    }

    fun delete(context: Context, name: String) {
        try { File(dir(context), name).delete() } catch (e: Exception) { }
    }
}

/** Tema dashboard dibaca proses slot dari file bersama (fitur 7). */
object ThemeFile {
    private const val NAME = "theme.txt"
    fun write(context: Context, themeName: String) =
        SharedFiles.write(context, NAME, themeName.lowercase())

    fun read(context: Context): String? = SharedFiles.read(context, NAME)?.trim()
}

/** Folder unduhan pilihan Seed (URI pohon SAF), dibaca proses slot. */
object DownloadDirFile {
    private const val NAME = "download_dir.txt"
    fun write(context: Context, uri: Uri?) {
        if (uri == null) SharedFiles.delete(context, NAME)
        else SharedFiles.write(context, NAME, uri.toString())
    }

    fun read(context: Context): Uri? =
        SharedFiles.read(context, NAME)?.trim()?.takeIf { it.isNotEmpty() }?.let { Uri.parse(it) }
}

/**
 * Status login per slot (fitur 2). Proses slot menulis "in"/"out" +
 * waktu; dashboard hanya membaca tanda itu. Nilai cookie tidak pernah
 * disimpan atau dikirim ke mana pun.
 */
object LoginStatusStore {
    private fun name(slot: Int) = "login_status_$slot.txt"

    fun write(context: Context, slot: Int, state: LoginState) {
        if (state == LoginState.UNKNOWN) return
        SharedFiles.write(
            context, name(slot),
            "${LoginStatus.storedValue(state)} ${System.currentTimeMillis()}",
        )
    }

    fun read(context: Context, slot: Int): LoginState {
        val raw = SharedFiles.read(context, name(slot)) ?: return LoginState.UNKNOWN
        return LoginStatus.parseStored(raw.substringBefore(' '))
    }

    fun clear(context: Context, slot: Int) = SharedFiles.delete(context, name(slot))
}

/**
 * Proxy per slot (fitur 1). Isi file = hasil enkripsi AES/GCM dengan kunci
 * Android Keystore — sandi proxy tidak pernah tersimpan polos di HP dan
 * tidak ikut backup kecuali Seed mencentang sendiri saat backup.
 */
object ProxyStore {
    private const val KEY_ALIAS = "muse_multi_proxy_key"
    private fun name(slot: Int) = "proxy_$slot.enc"

    fun save(context: Context, slot: Int, proxy: ProxyConf?) {
        if (proxy == null) {
            SharedFiles.delete(context, name(slot))
            return
        }
        val plain = ProxyLogic.serialize(proxy).toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val body = cipher.doFinal(plain)
        val stored = Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(body, Base64.NO_WRAP)
        SharedFiles.write(context, name(slot), stored)
    }

    fun load(context: Context, slot: Int): ProxyConf? {
        val raw = SharedFiles.read(context, name(slot))?.trim() ?: return null
        return try {
            val parts = raw.split(":", limit = 2)
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val body = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            ProxyLogic.parse(String(cipher.doFinal(body), Charsets.UTF_8))
        } catch (e: Exception) {
            null
        }
    }

    fun clear(context: Context, slot: Int) = SharedFiles.delete(context, name(slot))

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return gen.generateKey()
    }
}

/** Avatar gambar per Space (fitur 4): salinan kecil 256px di filesDir/avatars. */
object AvatarStore {
    private fun dir(context: Context): File =
        File(context.filesDir, "avatars").apply { mkdirs() }

    fun file(context: Context, fileName: String): File = File(dir(context), fileName)

    /** Salin gambar pilihan Seed jadi PNG 256x256 (potong tengah). Null kalau gagal. */
    fun saveFromUri(context: Context, spaceId: String, uri: Uri): String? {
        return try {
            val input = context.contentResolver.openInputStream(uri) ?: return null
            val src = input.use { BitmapFactory.decodeStream(it) } ?: return null
            val side = minOf(src.width, src.height)
            val x = (src.width - side) / 2
            val y = (src.height - side) / 2
            val cropped = Bitmap.createBitmap(src, x, y, side, side)
            val scaled = Bitmap.createScaledBitmap(cropped, 256, 256, true)
            val name = "avatar_$spaceId.png"
            file(context, name).outputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            name
        } catch (e: Exception) {
            null
        }
    }

    fun load(context: Context, fileName: String?): Bitmap? {
        if (fileName.isNullOrEmpty()) return null
        return try {
            val f = file(context, fileName)
            if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
        } catch (e: Exception) {
            null
        }
    }

    fun delete(context: Context, fileName: String?) {
        if (fileName.isNullOrEmpty()) return
        try { file(context, fileName).delete() } catch (e: Exception) { }
    }
}

/**
 * Keadaan slot v0.16 (kuota, tugas, badge): proses slot menulis hasil
 * probe baca-saja, dashboard membaca. Isinya hanya angka ringkas +
 * waktu baca — tidak ada cookie, token, atau isi percakapan.
 */
object SlotStateStore {
    fun writeQuota(context: Context, slot: Int, q: com.dorry.multimuse.QuotaInfo) =
        SharedFiles.write(context, "quota_$slot.txt", com.dorry.multimuse.QuotaLogic.serialize(q))

    fun readQuota(context: Context, slot: Int): com.dorry.multimuse.QuotaInfo? =
        com.dorry.multimuse.QuotaLogic.deserialize(SharedFiles.read(context, "quota_$slot.txt"))

    fun writeTasks(context: Context, slot: Int, t: com.dorry.multimuse.TaskCounts) =
        SharedFiles.write(
            context, "tasks_$slot.txt",
            com.dorry.multimuse.TaskLogic.serialize(t, System.currentTimeMillis()),
        )

    fun readTasks(context: Context, slot: Int): com.dorry.multimuse.TaskCounts? =
        com.dorry.multimuse.TaskLogic.deserialize(SharedFiles.read(context, "tasks_$slot.txt"))

    fun writeUnread(context: Context, slot: Int, unread: Int) =
        SharedFiles.write(context, "unread_$slot.txt", "$unread ${System.currentTimeMillis()}")

    fun readUnread(context: Context, slot: Int): Int =
        SharedFiles.read(context, "unread_$slot.txt")
            ?.substringBefore(' ')?.trim()?.toIntOrNull() ?: 0

    fun clear(context: Context, slot: Int) {
        SharedFiles.delete(context, "quota_$slot.txt")
        SharedFiles.delete(context, "tasks_$slot.txt")
        SharedFiles.delete(context, "unread_$slot.txt")
    }
}

/** Zoom halaman per slot (v0.16.4), persen langkah ZoomLogic. */
object ZoomStore {
    private fun name(slot: Int) = "zoom_$slot.txt"
    fun save(context: Context, slot: Int, percent: Int) =
        SharedFiles.write(context, name(slot), percent.toString())
    fun load(context: Context, slot: Int): Int =
        com.dorry.multimuse.ZoomLogic.parseStored(SharedFiles.read(context, name(slot)))
}
