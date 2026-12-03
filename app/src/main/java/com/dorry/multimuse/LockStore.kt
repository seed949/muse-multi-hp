package com.dorry.multimuse

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Kunci aplikasi v2 (PIN / biometrik).
 *
 * State disimpan di SATU file JSON (lock.json di filesDir) dan dibaca segar
 * dari disk setiap kali dicek — bukan SharedPreferences — supaya cek kunci
 * di proses :spaceN selalu melihat state terbaru (SharedPreferences
 * di-cache per proses dan bisa basi antar-proses). Semua proses aplikasi
 * berbagi filesDir yang sama (satu UID), jadi file ini terlihat dari
 * proses dashboard maupun proses Space.
 *
 * PIN TIDAK PERNAH disimpan mentah: yang disimpan hanya garam acak +
 * hash SHA-256(garam + PIN). PIN tidak pernah ditulis ke log.
 *
 * Aturan kunci: kunci muncul lagi kalau aplikasi tidak dipakai selama
 * 10 menit (IDLE_TIMEOUT_MS). Setiap MainActivity / SpaceActivity yang
 * dibuka atau ditutup sambil terbuka memperbarui "terakhir dipakai"
 * (touchSession) — jadi pindah dashboard <-> Space tidak pernah mengunci
 * di tengah jalan, dan kunci hanya muncul setelah aplikasi benar-benar
 * didiamkan 10 menit.
 *
 * Kalau lupa PIN: tidak ada jalan pintas — satu-satunya cara masuk lagi
 * adalah hapus data aplikasi (semua login Space ikut hilang). Peringatan
 * ini ditulis di layar kunci dan di pengaturan.
 */
object LockStore {
    private const val FILE_NAME = "lock.json"

    /** Kunci muncul lagi setelah aplikasi tidak dipakai selama ini. */
    const val IDLE_TIMEOUT_MS = 10 * 60 * 1000L // 10 menit
    const val MIN_PIN_LEN = 4
    const val MAX_PIN_LEN = 6
    private const val MAX_FAILED = 5
    private const val LOCKOUT_MS = 30_000L // 30 detik setelah 5x PIN salah

    private data class State(
        var enabled: Boolean = false,
        var pinSaltHex: String = "",
        var pinHashHex: String = "",
        var biometricEnabled: Boolean = false,
        var unlocked: Boolean = false,
        var unlockedAt: Long = 0L,
        var failedAttempts: Int = 0,
        var lockoutUntil: Long = 0L,
    )

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    @Synchronized
    private fun load(context: Context): State {
        val f = file(context)
        if (!f.exists()) return State()
        return try {
            val j = JSONObject(f.readText())
            State(
                enabled = j.optBoolean("enabled", false),
                pinSaltHex = j.optString("pinSaltHex", ""),
                pinHashHex = j.optString("pinHashHex", ""),
                biometricEnabled = j.optBoolean("biometricEnabled", false),
                unlocked = j.optBoolean("unlocked", false),
                unlockedAt = j.optLong("unlockedAt", 0L),
                failedAttempts = j.optInt("failedAttempts", 0),
                lockoutUntil = j.optLong("lockoutUntil", 0L),
            )
        } catch (e: Exception) {
            // File ada tapi tidak bisa dibaca — fail-CLOSED: anggap kunci
            // aktif supaya tidak ada jalan masuk tanpa PIN. (Tulis file
            // atomik via tmp+rename, jadi file rusak praktis tidak terjadi.)
            State(enabled = true)
        }
    }

    @Synchronized
    private fun save(context: Context, s: State) {
        try {
            val j = JSONObject().apply {
                put("enabled", s.enabled)
                put("pinSaltHex", s.pinSaltHex)
                put("pinHashHex", s.pinHashHex)
                put("biometricEnabled", s.biometricEnabled)
                put("unlocked", s.unlocked)
                put("unlockedAt", s.unlockedAt)
                put("failedAttempts", s.failedAttempts)
                put("lockoutUntil", s.lockoutUntil)
            }
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(j.toString())
            tmp.renameTo(file(context))
        } catch (e: Exception) {
            // Gagal simpan — state lama tetap di disk; cek berikutnya tetap
            // fail-closed (terkunci) karena unlocked tidak ikut tersimpan.
        }
    }

    private fun hex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    private fun unhex(hexStr: String): ByteArray {
        val out = ByteArray(hexStr.length / 2)
        for (i in out.indices) {
            out[i] = hexStr.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    private fun hashPin(salt: ByteArray, pin: String): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        return md.digest(pin.toByteArray(Charsets.UTF_8))
    }

    private fun isUnlockedState(s: State): Boolean =
        s.unlocked && (System.currentTimeMillis() - s.unlockedAt) < IDLE_TIMEOUT_MS

    fun isEnabled(context: Context): Boolean = load(context).enabled

    fun isBiometricEnabled(context: Context): Boolean {
        val s = load(context)
        return s.enabled && s.biometricEnabled
    }

    /** True kalau layar kunci harus tampil di titik masuk ini. */
    fun needsLock(context: Context): Boolean {
        val s = load(context)
        if (!s.enabled) return false
        return !isUnlockedState(s)
    }

    fun isUnlocked(context: Context): Boolean {
        val s = load(context)
        return !s.enabled || isUnlockedState(s)
    }

    /** Dipanggil setelah PIN / biometrik benar. */
    fun unlock(context: Context) {
        val s = load(context)
        s.unlocked = true
        s.unlockedAt = System.currentTimeMillis()
        s.failedAttempts = 0
        s.lockoutUntil = 0L
        save(context, s)
    }

    /** Perbarui "terakhir dipakai" selama aplikasi masih dipakai — supaya
     *  sesi tidak kedaluwarsa di tengah pemakaian. Tidak berpengaruh kalau
     *  kunci nonaktif atau sesi sudah terkunci. */
    fun touchSession(context: Context) {
        val s = load(context)
        if (s.enabled && s.unlocked) {
            s.unlockedAt = System.currentTimeMillis()
            save(context, s)
        }
    }

    fun isLockedOut(context: Context): Boolean =
        System.currentTimeMillis() < load(context).lockoutUntil

    fun lockoutRemainingSec(context: Context): Long {
        val left = load(context).lockoutUntil - System.currentTimeMillis()
        return if (left > 0) (left + 999) / 1000 else 0
    }

    /** Cek PIN; salah dicatat (5x salah = kunci 30 detik). PIN tidak
     *  pernah ditulis ke log. */
    fun verifyPin(context: Context, pin: String): Boolean {
        val s = load(context)
        if (s.pinHashHex.isEmpty() || s.pinSaltHex.isEmpty()) return false
        if (System.currentTimeMillis() < s.lockoutUntil) return false
        val ok = try {
            val expect = unhex(s.pinHashHex)
            val actual = hashPin(unhex(s.pinSaltHex), pin)
            MessageDigest.isEqual(expect, actual)
        } catch (e: Exception) {
            false
        }
        if (ok) {
            s.failedAttempts = 0
            s.lockoutUntil = 0L
        } else {
            s.failedAttempts += 1
            if (s.failedAttempts >= MAX_FAILED) {
                s.lockoutUntil = System.currentTimeMillis() + LOCKOUT_MS
                s.failedAttempts = 0
            }
        }
        save(context, s)
        return ok
    }

    /** Simpan PIN baru (hash + garam baru). Tidak mengubah status aktif. */
    fun setPin(context: Context, pin: String) {
        val s = load(context)
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        s.pinSaltHex = hex(salt)
        s.pinHashHex = hex(hashPin(salt, pin))
        save(context, s)
    }

    /** Aktifkan kunci dengan PIN pertama (langsung terbuka — Seed baru
     *  saja membuatnya, jangan langsung dikunci keluar). */
    fun enable(context: Context, pin: String, biometric: Boolean) {
        setPin(context, pin)
        val s = load(context)
        s.enabled = true
        s.biometricEnabled = biometric
        s.unlocked = true
        s.unlockedAt = System.currentTimeMillis()
        s.failedAttempts = 0
        s.lockoutUntil = 0L
        save(context, s)
    }

    /** Matikan kunci — hash + garam PIN ikut dihapus. */
    fun disable(context: Context) {
        val s = load(context)
        s.enabled = false
        s.pinSaltHex = ""
        s.pinHashHex = ""
        s.biometricEnabled = false
        s.unlocked = false
        s.unlockedAt = 0L
        s.failedAttempts = 0
        s.lockoutUntil = 0L
        save(context, s)
    }

    fun setBiometricEnabled(context: Context, on: Boolean) {
        val s = load(context)
        if (s.enabled) {
            s.biometricEnabled = on
            save(context, s)
        }
    }
}
