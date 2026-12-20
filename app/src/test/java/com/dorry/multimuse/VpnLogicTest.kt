package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnLogicTest {

    private val contoh = """
        [Interface]
        PrivateKey = aGVsbG8td29ybGQta2V5LWV4YW1wbGUtMTIzNDU2Nzg5MDE=
        Address = 10.2.0.2/32
        DNS = 10.2.0.1

        [Peer]
        PublicKey = cHVi a2V5LWV4YW1wbGUtMTIzNDU2Nzg5MDEyMzQ1Njc4OTA=
        Endpoint = nl-free.example.com:51820
        AllowedIPs = 0.0.0.0/0, ::/0
    """.trimIndent()

    @Test fun configLengkapLolos() {
        assertNull(VpnLogic.validate(contoh))
    }

    @Test fun configKurangDitolakDenganAlasan() {
        assertNotNull(VpnLogic.validate(""))
        assertNotNull(VpnLogic.validate("[Interface]\nAddress = 10.0.0.2/32"))
        assertNotNull(VpnLogic.validate(contoh.replace("Endpoint", "Tujuan")))
        assertNotNull(VpnLogic.validate(contoh.replace("[Peer]", "[Teman]")))
    }

    @Test fun hanyaAplikasiIniDisisipkan() {
        val hasil = VpnLogic.onlyThisApp(contoh, "com.dorry.multimuse")
        assertTrue(hasil.contains("IncludedApplications = com.dorry.multimuse"))
        // Sisipan harus di dalam [Interface], sebelum [Peer].
        assertTrue(
            hasil.indexOf("IncludedApplications") < hasil.indexOf("[Peer]"),
        )
        // Isi asli tidak hilang.
        assertTrue(hasil.contains("Endpoint = nl-free.example.com:51820"))
        assertTrue(hasil.contains("PrivateKey ="))
    }

    @Test fun includedLamaDigantiExcludedDibuang() {
        val lama = contoh.replace(
            "DNS = 10.2.0.1",
            "DNS = 10.2.0.1\nIncludedApplications = com.aplikasi.lain\n" +
                "ExcludedApplications = com.aplikasi.lain2",
        )
        val hasil = VpnLogic.onlyThisApp(lama, "com.dorry.multimuse")
        assertEquals(1, hasil.split("IncludedApplications").size - 1)
        assertTrue(!hasil.contains("com.aplikasi.lain"))
        assertTrue(!hasil.contains("ExcludedApplications"))
    }

    @Test fun endpointTerbaca() {
        assertEquals("nl-free.example.com:51820", VpnLogic.endpointOf(contoh))
        assertNull(VpnLogic.endpointOf("[Interface]\nPrivateKey = x"))
    }
}
