package com.dorry.multimuse.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Backup + restore metadata Space (v2).
 *
 * File backup HANYA berisi metadata biasa per Space: slot, nama, URL home,
 * warna, dan ikon — plus nama aplikasi, versi format, dan tanggal backup.
 * TIDAK berisi cookie, password, sesi login, lastUrl, atau data WebView
 * apa pun. Siapa pun yang memegang file backup tidak bisa masuk ke akun
 * Muse Seed — file ini aman disimpan di mana saja dan dibagikan ke siapa saja.
 *
 * Restore HANYA mengganti daftar Space (SpaceStore.save). Restore TIDAK
 * menghapus folder data WebView (app_webview_spaceN) milik slot mana pun
 * dan TIDAK menyentuh pengaturan kunci PIN (lock.json). Akibatnya:
 * - Space hasil restore yang slotnya BARU (atau slot yang folder datanya
 *   sudah dihapus, mis. setelah "Hapus Space") mulai dalam keadaan BELUM
 *   LOGIN — Seed login lagi sendiri.
 * - Space hasil restore yang slotnya SAMA dengan Space yang sekarang tetap
 *   login seperti sekarang, karena sesi tersimpan per slot, bukan per nama.
 *   Dialog konfirmasi restore menulis ini dengan jelas, supaya Seed tidak
 *   kaget — dan kalau backup ini dari akun yang berbeda, Seed bisa pakai
 *   "Reset data login" setelah restore.
 *
 * Restore tidak pernah memanggil delete / resetData / wipeSpaceDataDir —
 * tidak ada jalur hapus diam-diam di sini (lihat tools/check-isolation.py).
 */
object SpaceBackup {
    const val BACKUP_VERSION = 2
    const val BACKUP_APP = "Multy Seed"
    /** Nama lama sebelum v0.17 — backup lama tetap bisa dipulihkan. */
    const val BACKUP_APP_LEGACY = "Muse Multi HP"
    const val DEFAULT_FILE_NAME = "muse-multi-backup.json"

    /** File backup tidak bisa dipakai — pesan sudah dalam bahasa Indonesia. */
    class BackupException(message: String) : Exception(message)

    /**
     * Bangun JSON backup dari daftar Space saat ini (urutan tampil ikut).
     * Hanya metadata. Proxy TIDAK ikut kecuali includeProxy=true pilihan
     * Seed sendiri — kalau ikut, file berisi sandi proxy dan harus dijaga
     * seperti rahasia (dialog backup memperingatkan ini).
     */
    fun buildJson(context: Context, includeProxy: Boolean = false): JSONObject {
        val arr = JSONArray()
        SpaceStore.load(context).forEach { s ->
            arr.put(JSONObject().apply {
                put("slot", s.slot)
                put("name", s.name)
                put("homeUrl", s.homeUrl)
                put("color", s.color)
                put("icon", s.icon)
                put("label", s.label)
                if (includeProxy) {
                    ProxyStore.load(context, s.slot)?.let { proxy ->
                        put("proxy", com.dorry.multimuse.ProxyLogic.serialize(proxy))
                    }
                }
            })
        }
        return JSONObject().apply {
            put("app", BACKUP_APP)
            put("version", BACKUP_VERSION)
            put("backedUpAt", SimpleDateFormat("yyyy-MM-dd HH:mm", Locale("id", "ID")).format(Date()))
            put("spaces", arr)
        }
    }

    /**
     * Parse + validasi isi file backup. Mengembalikan daftar Space baru
     * (id baru yang acak — id lama tidak ikut dibackup supaya tidak ada
     * tabrakan id kalau restore dilakukan dua kali).
     * File yang tidak valid ditolak seluruhnya — tidak ada yang diubah.
     */
    @Throws(BackupException::class)
    fun parse(text: String): List<Space> {
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw BackupException("File bukan JSON yang valid.")
        }
        if (root.has("app") && root.optString("app") !in
            setOf(BACKUP_APP, BACKUP_APP_LEGACY)
        ) {
            throw BackupException("File ini bukan backup Multy Seed.")
        }
        if (root.has("version") && root.optInt("version", BACKUP_VERSION) !in 1..BACKUP_VERSION) {
            throw BackupException(
                "Versi backup tidak dikenal (versi ${root.optInt("version")}). " +
                    "File ini mungkin dari versi aplikasi yang lebih baru.",
            )
        }
        if (!root.has("spaces")) {
            throw BackupException("File tidak berisi daftar Space.")
        }
        val arr = try {
            root.getJSONArray("spaces")
        } catch (e: Exception) {
            throw BackupException("Daftar Space di file tidak bisa dibaca.")
        }
        if (arr.length() > SpaceStore.MAX_SPACES) {
            throw BackupException("File berisi lebih dari ${SpaceStore.MAX_SPACES} Space.")
        }
        val seenSlots = mutableSetOf<Int>()
        val proxies = mutableMapOf<Int, com.dorry.multimuse.ProxyConf>()
        val out = mutableListOf<Space>()
        for (i in 0 until arr.length()) {
            val o = try {
                arr.getJSONObject(i)
            } catch (e: Exception) {
                throw BackupException("Space ke-${i + 1} di file tidak bisa dibaca.")
            }
            val name = o.optString("name", "").trim()
            if (name.isEmpty()) {
                throw BackupException("Space ke-${i + 1} tidak punya nama.")
            }
            val rawUrl = o.optString("homeUrl", "").trim()
            if (rawUrl.isEmpty()) {
                throw BackupException("Space \"$name\" tidak punya URL.")
            }
            val url = SpaceStore.normalizeUrl(rawUrl)
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                throw BackupException("URL Space \"$name\" tidak valid: $rawUrl")
            }
            val slot = o.optInt("slot", 0)
            if (slot !in 1..SpaceStore.MAX_SPACES) {
                throw BackupException(
                    "Slot Space \"$name\" tidak valid (harus 1–${SpaceStore.MAX_SPACES}).",
                )
            }
            if (!seenSlots.add(slot)) {
                throw BackupException("Ada dua Space dengan slot yang sama ($slot).")
            }
            val color = o.optInt("color", SpaceStore.SLOT_COLORS[slot - 1])
            val icon = o.optString("icon", "").takeIf { it.isNotEmpty() }
                ?: (name.firstOrNull()?.uppercaseChar()?.toString() ?: "M")
            out.add(
                Space(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    homeUrl = url,
                    color = color,
                    icon = icon,
                    slot = slot,
                    label = o.optString("label", ""),
                ),
            )
            val proxyRaw = o.optString("proxy", "")
            if (proxyRaw.isNotEmpty()) {
                com.dorry.multimuse.ProxyLogic.parse(proxyRaw)?.let { proxies[slot] = it }
            }
        }
        // Urutan file = urutan tampil (v0.15). Backup v1 urut slot, tetap sama.
        lastParsedProxies = proxies
        return out
    }

    /** Proxy dari file backup terakhir yang di-parse (hanya bila Seed
     *  dulu mencentang sertakan proxy). Diterapkan saat restore. */
    var lastParsedProxies: Map<Int, com.dorry.multimuse.ProxyConf> = emptyMap()
        private set

    // ===== v0.18.5: cadangan terenkripsi kata sandi (opsional) =====
    // Amplop JSON luar tetap .json supaya pemilih file & rotasi cadangan
    // otomatis tidak berubah; isi dalamnya persis JSON v2 di atas,
    // terenkripsi AES-256-GCM dengan kunci turunan kata sandi
    // (BackupCrypto). Cadangan polos lama tetap bisa dipulihkan.
    const val ENCRYPTED_MAGIC = "MULTYSEED-ENC-BACKUP"

    /** Bangun teks file cadangan terenkripsi dari JSON v2 [plainJson]. */
    fun buildEncryptedJson(plainJson: String, password: CharArray): String {
        val payload = BackupCrypto.encrypt(
            plainJson.toByteArray(Charsets.UTF_8), password,
        )
        return JSONObject().apply {
            put("magic", ENCRYPTED_MAGIC)
            put("app", BACKUP_APP)
            put("version", 3)
            put("encrypted", true)
            put(
                "payload",
                android.util.Base64.encodeToString(
                    payload, android.util.Base64.NO_WRAP,
                ),
            )
        }.toString(2)
    }

    /** True bila teks file adalah amplop terenkripsi v3. */
    fun isEncrypted(text: String): Boolean = try {
        val root = JSONObject(text)
        root.optString("magic") == ENCRYPTED_MAGIC &&
            root.optBoolean("encrypted", false)
    } catch (e: Exception) {
        false
    }

    /**
     * Buka amplop terenkripsi jadi teks JSON v2. Kata sandi salah /
     * file rusak -> BackupException berpesan jelas, tidak ada yang diubah.
     */
    @Throws(BackupException::class)
    fun decryptToJsonText(text: String, password: CharArray): String {
        val payload = try {
            android.util.Base64.decode(
                JSONObject(text).optString("payload", ""),
                android.util.Base64.NO_WRAP,
            )
        } catch (e: Exception) {
            throw BackupException("File cadangan terenkripsi tidak bisa dibaca.")
        }
        if (payload.isEmpty() || !BackupCrypto.isEncryptedPayload(payload)) {
            throw BackupException("File cadangan terenkripsi tidak bisa dibaca.")
        }
        val plain = try {
            BackupCrypto.decrypt(payload, password)
        } catch (e: Exception) {
            throw BackupException("Kata sandi salah atau file cadangan rusak.")
        }
        return String(plain, Charsets.UTF_8)
    }

    /** Ringkasan daftar Space untuk dialog konfirmasi restore. */
    fun summary(spaces: List<Space>): String {
        if (spaces.isEmpty()) return "File backup kosong — tidak ada Space untuk dipulihkan."
        return spaces.joinToString("\n") { "• ${it.name} (slot ${it.slot}) — ${it.homeUrl}" }
    }
}
