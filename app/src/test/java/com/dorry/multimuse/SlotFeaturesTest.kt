package com.dorry.multimuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlotFeaturesTest {
    @Test fun proxyParseFormats() {
        assertEquals(
            ProxyConf("http", "127.0.0.1", 7890, null, null),
            ProxyLogic.parse("127.0.0.1:7890"),
        )
        assertEquals(
            ProxyConf("socks5", "proxy.contoh.id", 1080, "seed", "rahasia"),
            ProxyLogic.parse("socks5://seed:rahasia@proxy.contoh.id:1080"),
        )
        assertEquals(
            ProxyConf("https", "1.2.3.4", 3129, "u", "p@ss"),
            ProxyLogic.parse("https://u:p%40ss@1.2.3.4:3129"),
        )
        assertNull(ProxyLogic.parse(""))
        assertNull(ProxyLogic.parse("bukan proxy"))
        assertNull(ProxyLogic.parse("http://host:99999"))
        assertNull(ProxyLogic.parse("ftp://host:21"))
    }

    @Test fun proxyMaskedNeverShowsPassword() {
        val masked = ProxyLogic.masked(ProxyConf("http", "1.2.3.4", 8080, "seed", "rahasia"))
        assertTrue(masked.contains("1.2.3.4:8080"))
        assertFalse(masked.contains("rahasia"))
        assertEquals("http://1.2.3.4:8080", ProxyLogic.ruleUrl(ProxyConf("http", "1.2.3.4", 8080, "s", "r")))
        assertEquals("socks://1.2.3.4:1080", ProxyLogic.ruleUrl(ProxyConf("socks5", "1.2.3.4", 1080, null, null)))
    }

    @Test fun proxyFourFieldsParseAndValidate() {
        // Empat kolom terpisah: host, username, port, password.
        val ok = ProxyLogic.fromFields(
            "http", "Proxy.Contoh.id", "seed", "8080", "rahasia", null,
        )
        assertNull(ok.error)
        assertEquals(
            ProxyConf("http", "proxy.contoh.id", 8080, "seed", "rahasia"),
            ok.conf,
        )
        // Tanpa login juga sah; semua kosong = proxy dimatikan.
        assertEquals(
            ProxyConf("socks5", "1.2.3.4", 1080, null, null),
            ProxyLogic.fromFields("socks5", "1.2.3.4", "", "1080", "", null).conf,
        )
        val off = ProxyLogic.fromFields("http", "", "", "", "", null)
        assertNull(off.conf)
        assertNull(off.error)
        // Validasi port dan host gabungan ditolak dengan pesan jelas.
        assertTrue(
            ProxyLogic.fromFields("http", "host.id", "", "99999", "", null)
                .error!!.contains("Port"),
        )
        assertTrue(
            ProxyLogic.fromFields("http", "host.id", "", "abc", "", null)
                .error!!.contains("Port"),
        )
        assertTrue(
            ProxyLogic.fromFields("http", "host.id", "", "", "", null)
                .error!!.contains("Port"),
        )
        assertTrue(
            ProxyLogic.fromFields("http", "http://host.id:8080", "", "8080", "", null)
                .error!!.contains("Host"),
        )
        assertTrue(
            ProxyLogic.fromFields("http", "", "seed", "8080", "", null)
                .error!!.contains("Host"),
        )
        assertTrue(
            ProxyLogic.fromFields("http", "host.id", "", "8080", "rahasia", null)
                .error!!.contains("username"),
        )
    }

    @Test fun proxyFourFieldsMigrateOldDataSafely() {
        // Data lama dipecah ke kolom; password tidak ditampilkan,
        // kolom kosong + username sama = password lama tetap dipakai.
        val current = ProxyConf("socks5", "proxy.contoh.id", 1080, "seed", "rahasia")
        val kept = ProxyLogic.fromFields(
            "socks5", "proxy.contoh.id", "seed", "1080", "", current,
        )
        assertEquals(current, kept.conf)
        // Password baru menggantikan yang lama, spasi asli dipertahankan.
        assertEquals(
            "baru ",
            ProxyLogic.fromFields(
                "socks5", "proxy.contoh.id", "seed", "1080", "baru ", current,
            ).conf!!.password,
        )
        // Username diganti + password kosong: password lama tidak
        // ikut terbawa ke akun lain, dan v0.19.7 menolak menyimpan
        // username tanpa password (proxy pasti menolak loginnya).
        val changedUser = ProxyLogic.fromFields(
            "socks5", "proxy.contoh.id", "oranglain", "1080", "", current,
        )
        assertNull(changedUser.conf)
        assertTrue(changedUser.error!!.contains("Password"))
        // Data lama username tanpa password (hasil parse gabungan
        // lama) juga ditolak sampai password diisi.
        val noStoredPassword = ProxyLogic.fromFields(
            "http", "proxy.contoh.id", "seed", "8080", "",
            ProxyConf("http", "proxy.contoh.id", 8080, "seed", null),
        )
        assertNull(noStoredPassword.conf)
        assertTrue(noStoredPassword.error!!.contains("belum tersimpan"))
        // Hasil empat kolom tetap bisa disimpan/dibaca format lama.
        val round = ProxyLogic.parse(ProxyLogic.serialize(kept.conf!!))
        assertEquals(current, round)
    }

    @Test fun proxyPasswordDeletedOnlyExplicitly() {
        // Uji Rin ke-4: hapus password hanya aksi eksplisit.
        val current = ProxyConf("http", "proxy.contoh.id", 8080, "seed", "rahasia")
        // Username dikosongkan saja: ditolak, password tidak lenyap diam-diam.
        val emptiedUser = ProxyLogic.fromFields(
            "http", "proxy.contoh.id", "", "8080", "", current,
        )
        assertNull(emptiedUser.conf)
        assertTrue(emptiedUser.error!!.contains("Hapus password"))
        // Hapus eksplisit: username tetap, password hilang.
        val deleted = ProxyLogic.fromFields(
            "http", "proxy.contoh.id", "seed", "8080", "", current,
            deletePassword = true,
        )
        assertNull(deleted.error)
        assertEquals("seed", deleted.conf!!.username)
        assertNull(deleted.conf.password)
        // Password baru sesudah hapus tetap menang.
        val replaced = ProxyLogic.fromFields(
            "http", "proxy.contoh.id", "seed", "8080", "baru", current,
            deletePassword = true,
        )
        assertEquals("baru", replaced.conf!!.password)
        // Semua kolom kosong = proxy mati (aksi eksplisit mematikan).
        val off = ProxyLogic.fromFields("http", "", "", "", "", current)
        assertNull(off.conf)
        assertNull(off.error)
    }

    @Test fun proxyDiagnosisNamesExactCause() {
        assertTrue(
            ProxyDiagLogic.museStatusMessage(403).contains("menolak IP keluar"),
        )
        assertTrue(
            ProxyDiagLogic.museStatusMessage(407).contains("login proxy ditolak"),
        )
        assertTrue(
            ProxyDiagLogic.museStatusMessage(200).contains("menerima jalur"),
        )
        assertTrue(
            ProxyDiagLogic.upstreamStatusMessage(407).contains("407"),
        )
        // Password belum tersimpan disebut sebagai sebab, tanpa nilai password.
        val noPassword = ProxyDiagLogic.slotDiagnosis(
            ProxyConf("http", "proxy.contoh.id", 8080, "seed", null),
            tunnelsOk = 0, tunnelsFailed = 3,
            lastFailure = "muse.ai:443 — login proxy ditolak proxy (407)",
        )
        assertTrue(noPassword.contains("BELUM tersimpan"))
        assertTrue(noPassword.contains("407"))
        val healthy = ProxyDiagLogic.slotDiagnosis(
            ProxyConf("http", "proxy.contoh.id", 8080, "seed", "rahasia"),
            tunnelsOk = 5, tunnelsFailed = 0, lastFailure = null,
        )
        assertTrue(healthy.contains("5 berhasil"))
        assertFalse(healthy.contains("rahasia"))
        assertEquals(
            "Slot ini tidak memakai proxy.",
            ProxyDiagLogic.slotDiagnosis(null, 0, 0, null),
        )
        // v0.19.9: tunnel terbuka tapi byte turun nol = IP ditolak;
        // byte mengalir = sesi/cache, bukan jalur proxy.
        val ipRejected = ProxyDiagLogic.slotDiagnosis(
            ProxyConf("http", "proxy.contoh.id", 8080, "seed", "rahasia"),
            tunnelsOk = 3, tunnelsFailed = 0, lastFailure = null,
            bytesUp = 2048, bytesDown = 0,
            authChallenges = 0, authAnswered = 0,
        )
        assertTrue(ipRejected.contains("tidak ada data turun"))
        assertTrue(ipRejected.contains("Tantangan login proxy ke WebView: 0 kali"))
        val flowing = ProxyDiagLogic.slotDiagnosis(
            ProxyConf("http", "proxy.contoh.id", 8080, "seed", "rahasia"),
            tunnelsOk = 3, tunnelsFailed = 0, lastFailure = null,
            bytesUp = 2048, bytesDown = 51200,
            authChallenges = 1, authAnswered = 1,
        )
        assertTrue(flowing.contains("mengalirkan data"))
        assertTrue(flowing.contains("login ulang slot ini"))
        assertFalse(flowing.contains("rahasia"))
    }

    @Test fun proxyAuthAnsweredOnlyForProxyHost() {
        val proxy = ProxyConf("http", "Proxy.Contoh.id", 8080, "seed", "rahasia")
        assertTrue(ProxyLogic.shouldAnswerAuth(proxy, "proxy.contoh.id"))
        assertTrue(ProxyLogic.shouldAnswerAuth(proxy, "PROXY.CONTOH.ID."))
        // Host lain dan subdomain tidak pernah menerima password proxy.
        assertFalse(ProxyLogic.shouldAnswerAuth(proxy, "muse.ai"))
        assertFalse(ProxyLogic.shouldAnswerAuth(proxy, "sub.proxy.contoh.id"))
        assertFalse(ProxyLogic.shouldAnswerAuth(proxy, "proxy.contoh.id.evil.com"))
        assertFalse(ProxyLogic.shouldAnswerAuth(proxy, null))
        assertFalse(ProxyLogic.shouldAnswerAuth(null, "proxy.contoh.id"))
        assertFalse(
            ProxyLogic.shouldAnswerAuth(proxy.copy(username = null), "proxy.contoh.id"),
        )
    }

    @Test fun searchMatchesNameAndLabel() {
        assertTrue(SpaceSearch.matches("Peach", "kerja", "pea"))
        assertTrue(SpaceSearch.matches("Peach", "kerja", "KERJA"))
        assertTrue(SpaceSearch.matches("Peach", "", "  "))
        assertFalse(SpaceSearch.matches("Peach", "kerja", "cez"))
    }

    @Test fun reorderMovesItem() {
        assertEquals(listOf("b", "c", "a"), Reorder.move(listOf("a", "b", "c"), 0, 2))
        assertEquals(listOf("c", "a", "b"), Reorder.move(listOf("a", "b", "c"), 2, 0))
        assertEquals(listOf("a", "b"), Reorder.move(listOf("a", "b"), 0, 9))
    }

    @Test fun downloadKindAndFolder() {
        assertEquals(DownloadKind.IMAGE, DownloadLogic.kind("image/png", "x.bin"))
        assertEquals(DownloadKind.VIDEO, DownloadLogic.kind(null, "klip.MP4"))
        assertEquals(DownloadKind.FILE, DownloadLogic.kind("application/pdf", "a.pdf"))
        assertEquals("Pictures/MuseMulti", DownloadLogic.relativeFolder(DownloadKind.IMAGE))
        assertEquals("Movies/MuseMulti", DownloadLogic.relativeFolder(DownloadKind.VIDEO))
        assertEquals("Download/MuseMulti", DownloadLogic.relativeFolder(DownloadKind.FILE))
        assertEquals("nama_aman_.png", DownloadLogic.safeFileName("nama/aman?.png"))
    }

    @Test fun loginStatusFromCookieNamesOnly() {
        assertEquals(LoginState.LOGGED_IN, LoginStatus.fromCookieHeader("a=1; hatch_sess=xyz; b=2"))
        assertEquals(LoginState.LOGGED_OUT, LoginStatus.fromCookieHeader("a=1; b=2"))
        assertEquals(LoginState.UNKNOWN, LoginStatus.fromCookieHeader(null))
        assertEquals("Sudah login", LoginStatus.label(LoginState.LOGGED_IN))
    }

    @Test fun themeSyncDarkOnlyForDarkTheme() {
        assertTrue(ThemeSync.isDark("dark"))
        assertFalse(ThemeSync.isDark("pink"))
        assertFalse(ThemeSync.isDark(null))
    }
}
