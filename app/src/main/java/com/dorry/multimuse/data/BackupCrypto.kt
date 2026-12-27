package com.dorry.multimuse.data

import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Kripto cadangan terenkripsi kata sandi (v0.18.5).
 *
 * Murni JVM: tanpa Android dan tanpa org.json, jadi bisa dites di unit
 * test biasa dan dipakai dari mana saja. Isi yang dienkripsi (mis. teks
 * JSON cadangan) urusan pemanggil; di sini hanya byte masuk, byte keluar.
 *
 * Format payload biner:
 *
 *   magic "MSBK" (4 byte) | versi=1 (1) | kdfId=1 (1)
 *   | iterations u32 big-endian (4) | saltLen=16 (1) | salt (16)
 *   | ivLen=12 (1) | iv (12) | ciphertext + tag AES-256-GCM
 *
 * Seluruh header sebelum ciphertext dipakai sebagai AAD (data tambahan
 * yang ikut diautentikasi GCM), jadi mengubah byte header mana pun —
 * termasuk jumlah iterasi — membuat dekripsi gagal.
 *
 * Kunci diturunkan dari kata sandi dengan PBKDF2WithHmacSHA256.
 * Enkripsi produksi selalu [DEFAULT_ITERATIONS] (600.000). Dekripsi
 * menerima iterasi [MIN_ITERATIONS]..[MAX_ITERATIONS]
 * (1.000..5.000.000): batas bawah yang lebih longgar hanya supaya unit
 * test bisa memakai iterasi kecil dan tetap cepat, batas atas menolak
 * payload jahat/rusak yang memaksa kerja PBKDF2 berlebihan.
 * Salt dan IV dibuat segar dengan SecureRandom pada tiap enkripsi,
 * jadi dua enkripsi isi yang sama tidak pernah menghasilkan payload
 * yang sama.
 *
 * Pemanggil yang memegang CharArray kata sandi bertanggung jawab
 * menghapusnya (fill('\u0000')) setelah selesai; fungsi di sini tidak
 * mengubah array milik pemanggil.
 */
object BackupCrypto {

    /** Iterasi PBKDF2 untuk enkripsi produksi. */
    const val DEFAULT_ITERATIONS = 600_000

    /** Iterasi terkecil yang diterima (dekripsi dan enkripsi uji). */
    const val MIN_ITERATIONS = 1_000

    /** Iterasi terbesar yang diterima; di atas ini payload ditolak. */
    const val MAX_ITERATIONS = 5_000_000

    private const val FORMAT_VERSION = 1
    private const val KDF_ID_PBKDF2_SHA256 = 1
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128
    private const val TAG_LEN = TAG_BITS / 8

    private val MAGIC = byteArrayOf('M'.code.toByte(), 'S'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte())

    // Ukuran header tetap: magic 4 + versi 1 + kdfId 1 + iterasi 4
    // + saltLen 1 + salt 16 + ivLen 1 + iv 12.
    private const val HEADER_LEN = 4 + 1 + 1 + 4 + 1 + SALT_LEN + 1 + IV_LEN

    /**
     * Enkripsi [plain] dengan [password].
     *
     * [iterations] hanya untuk unit test agar cepat; pemanggil produksi
     * tidak mengisinya sehingga selalu [DEFAULT_ITERATIONS].
     *
     * @throws IllegalArgumentException kata sandi kosong atau iterasi di
     * luar [MIN_ITERATIONS]..[MAX_ITERATIONS].
     */
    fun encrypt(
        plain: ByteArray,
        password: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
    ): ByteArray {
        requirePassword(password)
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) {
            "Jumlah iterasi harus $MIN_ITERATIONS..$MAX_ITERATIONS."
        }

        val random = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { random.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { random.nextBytes(it) }

        val header = ByteArray(HEADER_LEN)
        var pos = 0
        MAGIC.copyInto(header, pos); pos += MAGIC.size
        header[pos++] = FORMAT_VERSION.toByte()
        header[pos++] = KDF_ID_PBKDF2_SHA256.toByte()
        header[pos++] = (iterations ushr 24).toByte()
        header[pos++] = (iterations ushr 16).toByte()
        header[pos++] = (iterations ushr 8).toByte()
        header[pos++] = iterations.toByte()
        header[pos++] = SALT_LEN.toByte()
        salt.copyInto(header, pos); pos += SALT_LEN
        header[pos++] = IV_LEN.toByte()
        iv.copyInto(header, pos)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            deriveKey(password, salt, iterations),
            GCMParameterSpec(TAG_BITS, iv),
        )
        cipher.updateAAD(header)
        return header + cipher.doFinal(plain)
    }

    /**
     * Dekripsi [payload] hasil [encrypt] dengan [password].
     *
     * @throws IllegalArgumentException payload bukan format cadangan
     * terenkripsi, terpotong, versi/KDF tidak dikenal, atau iterasi di
     * luar rentang yang diterima.
     * @throws AEADBadTagException kata sandi salah, atau isi/header
     * payload sudah diubah/rusak.
     */
    fun decrypt(payload: ByteArray, password: CharArray): ByteArray {
        requirePassword(password)
        if (payload.size < HEADER_LEN + TAG_LEN) {
            throw IllegalArgumentException(
                "File cadangan terenkripsi terpotong atau tidak lengkap.",
            )
        }
        if (!payload.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            throw IllegalArgumentException(
                "File ini bukan cadangan terenkripsi Multy Seed.",
            )
        }
        val version = payload[4].toInt() and 0xFF
        if (version != FORMAT_VERSION) {
            throw IllegalArgumentException(
                "Versi cadangan terenkripsi ($version) tidak dikenal.",
            )
        }
        val kdfId = payload[5].toInt() and 0xFF
        if (kdfId != KDF_ID_PBKDF2_SHA256) {
            throw IllegalArgumentException(
                "Cara penurunan kunci cadangan ($kdfId) tidak dikenal.",
            )
        }
        val iterations = ((payload[6].toLong() and 0xFF) shl 24) or
            ((payload[7].toLong() and 0xFF) shl 16) or
            ((payload[8].toLong() and 0xFF) shl 8) or
            (payload[9].toLong() and 0xFF)
        if (iterations < MIN_ITERATIONS || iterations > MAX_ITERATIONS) {
            throw IllegalArgumentException(
                "Jumlah iterasi cadangan ($iterations) di luar rentang aman " +
                    "$MIN_ITERATIONS..$MAX_ITERATIONS.",
            )
        }
        val saltLen = payload[10].toInt() and 0xFF
        if (saltLen != SALT_LEN) {
            throw IllegalArgumentException("Panjang salt cadangan tidak valid.")
        }
        val salt = payload.copyOfRange(11, 11 + SALT_LEN)
        val ivLen = payload[11 + SALT_LEN].toInt() and 0xFF
        if (ivLen != IV_LEN) {
            throw IllegalArgumentException("Panjang IV cadangan tidak valid.")
        }
        val iv = payload.copyOfRange(12 + SALT_LEN, HEADER_LEN)
        val header = payload.copyOfRange(0, HEADER_LEN)
        val ciphertext = payload.copyOfRange(HEADER_LEN, payload.size)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            deriveKey(password, salt, iterations.toInt()),
            GCMParameterSpec(TAG_BITS, iv),
        )
        cipher.updateAAD(header)
        return try {
            cipher.doFinal(ciphertext)
        } catch (e: AEADBadTagException) {
            throw AEADBadTagException(
                "Kata sandi salah atau file cadangan rusak.",
            )
        }
    }

    /**
     * True bila [bytes] diawali magic cadangan terenkripsi. Hanya cek
     * penanda untuk membedakan dari cadangan biasa (mis. JSON polos);
     * bukan jaminan payload utuh — [decrypt] yang memvalidasi penuh.
     */
    fun isEncryptedPayload(bytes: ByteArray): Boolean =
        bytes.size >= MAGIC.size &&
            bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)

    private fun requirePassword(password: CharArray) {
        require(password.isNotEmpty()) { "Kata sandi tidak boleh kosong." }
    }

    private fun deriveKey(
        password: CharArray,
        salt: ByteArray,
        iterations: Int,
    ): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        try {
            val keyBytes = SecretKeyFactory
                .getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .encoded
            try {
                return SecretKeySpec(keyBytes, "AES")
            } finally {
                keyBytes.fill(0)
            }
        } finally {
            spec.clearPassword()
        }
    }
}
