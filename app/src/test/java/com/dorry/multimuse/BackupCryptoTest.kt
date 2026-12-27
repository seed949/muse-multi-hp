package com.dorry.multimuse

import com.dorry.multimuse.data.BackupCrypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.AEADBadTagException

/**
 * Tes kripto cadangan terenkripsi v0.18.5.
 *
 * Semua enkripsi di sini memakai iterasi kecil (2.000, di atas batas
 * bawah dekripsi 1.000) supaya tes cepat; produksi tetap 600.000.
 *
 * Tata letak header yang diandalkan tes ini: magic 0..3, versi 4,
 * kdfId 5, iterasi u32 BE 6..9, saltLen 10, salt 11..26, ivLen 27,
 * iv 28..39, ciphertext mulai 40.
 */
class BackupCryptoTest {

    private val password = "kata-sandi-rahasia".toCharArray()
    private val plain =
        """{"app":"Multy Seed","spaces":[]}""".toByteArray(Charsets.UTF_8)

    private fun encryptFast(data: ByteArray = plain): ByteArray =
        BackupCrypto.encrypt(data, password, iterations = TEST_ITERATIONS)

    @Test
    fun roundtripReturnsOriginalBytes() {
        val payload = encryptFast()
        assertTrue(BackupCrypto.isEncryptedPayload(payload))
        assertArrayEquals(plain, BackupCrypto.decrypt(payload, password))
    }

    @Test
    fun roundtripEmptyAndBinaryPlaintext() {
        assertArrayEquals(
            ByteArray(0),
            BackupCrypto.decrypt(encryptFast(ByteArray(0)), password),
        )
        val binary = ByteArray(256) { it.toByte() }
        assertArrayEquals(
            binary,
            BackupCrypto.decrypt(encryptFast(binary), password),
        )
    }

    @Test
    fun headerCarriesFormatAndIterations() {
        val payload = encryptFast()
        assertEquals("MSBK", String(payload.copyOfRange(0, 4), Charsets.US_ASCII))
        assertEquals(1, payload[4].toInt())
        assertEquals(1, payload[5].toInt())
        val iterations = ((payload[6].toInt() and 0xFF) shl 24) or
            ((payload[7].toInt() and 0xFF) shl 16) or
            ((payload[8].toInt() and 0xFF) shl 8) or
            (payload[9].toInt() and 0xFF)
        assertEquals(TEST_ITERATIONS, iterations)
        assertEquals(16, payload[10].toInt())
        assertEquals(12, payload[27].toInt())
        // Header 40 byte + ciphertext sepanjang plaintext + tag GCM 16.
        assertEquals(40 + plain.size + 16, payload.size)
    }

    @Test
    fun productionDefaultIterationsStay600k() {
        assertEquals(600_000, BackupCrypto.DEFAULT_ITERATIONS)
        assertEquals(1_000, BackupCrypto.MIN_ITERATIONS)
        assertEquals(5_000_000, BackupCrypto.MAX_ITERATIONS)
    }

    @Test
    fun wrongPasswordFails() {
        val payload = encryptFast()
        assertThrows(AEADBadTagException::class.java) {
            BackupCrypto.decrypt(payload, "kata-sandi-salah".toCharArray())
        }
    }

    @Test
    fun flippedCiphertextByteFails() {
        val payload = encryptFast()
        payload[40] = (payload[40].toInt() xor 0x01).toByte()
        assertThrows(AEADBadTagException::class.java) {
            BackupCrypto.decrypt(payload, password)
        }
    }

    @Test
    fun flippedTagByteFails() {
        val payload = encryptFast()
        val last = payload.lastIndex
        payload[last] = (payload[last].toInt() xor 0x01).toByte()
        assertThrows(AEADBadTagException::class.java) {
            BackupCrypto.decrypt(payload, password)
        }
    }

    @Test
    fun flippedHeaderByteFailsBecauseHeaderIsAad() {
        // Byte salt pertama: mengubahnya mengubah kunci turunan dan AAD.
        val payload = encryptFast()
        payload[11] = (payload[11].toInt() xor 0x01).toByte()
        assertThrows(AEADBadTagException::class.java) {
            BackupCrypto.decrypt(payload, password)
        }
    }

    @Test
    fun twoEncryptionsOfSamePlaintextDiffer() {
        val first = encryptFast()
        val second = encryptFast()
        assertFalse(first.contentEquals(second))
        assertArrayEquals(plain, BackupCrypto.decrypt(first, password))
        assertArrayEquals(plain, BackupCrypto.decrypt(second, password))
    }

    @Test
    fun wrongMagicRejected() {
        val payload = encryptFast()
        payload[0] = 'X'.code.toByte()
        assertFalse(BackupCrypto.isEncryptedPayload(payload))
        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.decrypt(payload, password)
        }
        // Cadangan JSON polos juga bukan payload terenkripsi.
        assertFalse(BackupCrypto.isEncryptedPayload(plain))
        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.decrypt(plain, password)
        }
    }

    @Test
    fun unknownVersionAndKdfRejected() {
        val badVersion = encryptFast().also { it[4] = 2 }
        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.decrypt(badVersion, password)
        }
        val badKdf = encryptFast().also { it[5] = 9 }
        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.decrypt(badKdf, password)
        }
    }

    @Test
    fun truncatedPayloadRejected() {
        val payload = encryptFast()
        for (cut in listOf(0, 3, 20, 40, 40 + 15)) {
            assertThrows(IllegalArgumentException::class.java) {
                BackupCrypto.decrypt(payload.copyOf(cut), password)
            }
        }
        assertFalse(BackupCrypto.isEncryptedPayload(ByteArray(0)))
        assertFalse(BackupCrypto.isEncryptedPayload(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun iterationsOutsideRangeRejectedOnDecrypt() {
        for (bad in listOf(0L, 999L, 5_000_001L, 0xFFFF_FFFFL)) {
            val payload = encryptFast()
            payload[6] = (bad ushr 24).toByte()
            payload[7] = (bad ushr 16).toByte()
            payload[8] = (bad ushr 8).toByte()
            payload[9] = bad.toByte()
            assertThrows(IllegalArgumentException::class.java) {
                BackupCrypto.decrypt(payload, password)
            }
        }
    }

    @Test
    fun iterationsOutsideRangeRejectedOnEncrypt() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.encrypt(plain, password, iterations = 999)
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.encrypt(plain, password, iterations = 5_000_001)
        }
    }

    @Test
    fun emptyPasswordRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.encrypt(plain, CharArray(0), iterations = TEST_ITERATIONS)
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.decrypt(encryptFast(), CharArray(0))
        }
    }

    private companion object {
        const val TEST_ITERATIONS = 2_000
    }
}
