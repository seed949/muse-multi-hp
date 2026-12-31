package com.dorry.multimuse

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Logika murni 9 fitur v0.15 — tanpa Android UI, supaya bisa diuji unit.
 * Penyimpanan + tampilan ada di file lain; file ini hanya aturan mainnya.
 */

// ---------- 1. Proxy per slot ----------

data class ProxyConf(
    val scheme: String,
    val host: String,
    val port: Int,
    val username: String?,
    val password: String?,
)

/** Hasil dialog proxy empat kolom: [conf] null + [error] null = proxy dimatikan. */
data class ProxyFieldResult(val conf: ProxyConf?, val error: String?)

object ProxyLogic {
    private val SCHEMES = setOf("http", "https", "socks5", "socks4", "socks")

    /** Terima "host:port", "http://host:port", "socks5://user:pass@host:port". */
    fun parse(raw: String): ProxyConf? {
        var t = raw.trim()
        if (t.isEmpty()) return null
        var scheme = "http"
        val schemeEnd = t.indexOf("://")
        if (schemeEnd >= 0) {
            scheme = t.substring(0, schemeEnd).lowercase()
            if (scheme !in SCHEMES) return null
            t = t.substring(schemeEnd + 3)
        }
        t = t.substringBefore("/")
        var username: String? = null
        var password: String? = null
        val at = t.lastIndexOf('@')
        if (at >= 0) {
            val cred = t.substring(0, at)
            t = t.substring(at + 1)
            val colon = cred.indexOf(':')
            if (colon >= 0) {
                username = decode(cred.substring(0, colon)).ifEmpty { null }
                password = decode(cred.substring(colon + 1)).ifEmpty { null }
            } else {
                username = decode(cred).ifEmpty { null }
            }
        }
        val colon = t.lastIndexOf(':')
        if (colon <= 0) return null
        val host = t.substring(0, colon).trim()
        val port = t.substring(colon + 1).toIntOrNull() ?: return null
        if (host.isEmpty() || host.any { it.isWhitespace() }) return null
        if (port !in 1..65535) return null
        return ProxyConf(scheme, host, port, username, password)
    }

    /**
     * v0.19.6: dialog proxy empat kolom terpisah (host, username,
     * port, password) — bukan satu kolom alamat gabungan. Format
     * gabungan lama (host:port:user:pass dari penyedia proxy, atau
     * user:pass@host:port) gampang salah parse sehingga username/
     * password tidak pernah tersimpan dan proxy berlogin menolak.
     *
     * Migrasi data lama aman: [current] dipecah ke empat kolom oleh
     * dialog; password lama tidak ditampilkan, kolom password kosong
     * dengan username yang sama berarti password lama tetap dipakai.
     * Semua kolom kosong = proxy dimatikan.
     */
    fun fromFields(
        scheme: String,
        host: String,
        username: String,
        portText: String,
        password: String,
        current: ProxyConf?,
        deletePassword: Boolean = false,
    ): ProxyFieldResult {
        val cleanHost = host.trim().lowercase().removeSuffix(".")
        val cleanUser = username.trim()
        val cleanPort = portText.trim()
        // Password tidak di-trim: spasi bisa bagian password asli.
        val hasPassword = password.isNotEmpty()
        if (cleanHost.isEmpty() && cleanUser.isEmpty() &&
            cleanPort.isEmpty() && !hasPassword
        ) {
            return ProxyFieldResult(null, null)
        }
        if (cleanHost.isEmpty()) {
            return ProxyFieldResult(null, "Host proxy masih kosong.")
        }
        if (cleanHost.any { it.isWhitespace() } ||
            cleanHost.contains("://") || cleanHost.contains('@') ||
            cleanHost.contains('/') || cleanHost.contains(':')
        ) {
            return ProxyFieldResult(
                null,
                "Host cukup nama/IP proxy saja — tanpa http://, " +
                    "tanpa port, tanpa username. Port dan login ada " +
                    "kolomnya sendiri.",
            )
        }
        if (cleanPort.isEmpty()) {
            return ProxyFieldResult(null, "Port proxy masih kosong.")
        }
        val port = cleanPort.toIntOrNull()
        if (port == null || port !in 1..65535) {
            return ProxyFieldResult(null, "Port harus angka 1–65535.")
        }
        if (cleanUser.isEmpty() && hasPassword) {
            return ProxyFieldResult(
                null,
                "Password terisi tapi username kosong — isi username-nya juga.",
            )
        }
        val cleanScheme = scheme.trim().lowercase()
        if (cleanScheme !in SCHEMES) {
            return ProxyFieldResult(null, "Jenis proxy tidak dikenal.")
        }
        // v0.19.8 (uji Rin ke-4): password hanya hilang lewat aksi
        // eksplisit tombol Hapus password, bukan karena kolom
        // dikosongkan. Username dikosongkan selagi password lama
        // tersimpan = ditolak dengan petunjuk, supaya password
        // tidak lenyap diam-diam (format simpan tanpa username
        // memang tidak membawa password).
        if (cleanUser.isEmpty() && !hasPassword && !deletePassword &&
            !current?.password.isNullOrEmpty()
        ) {
            return ProxyFieldResult(
                null,
                "Username dikosongkan tapi password lama masih " +
                    "tersimpan. Pakai tombol Hapus password kalau " +
                    "memang mau menghapus login, atau kosongkan semua " +
                    "kolom untuk mematikan proxy.",
            )
        }
        val keptPassword = when {
            hasPassword -> password
            deletePassword -> null
            cleanUser.isNotEmpty() && current != null &&
                current.username == cleanUser -> current.password
            else -> null
        }
        // v0.19.7: username terisi tapi password efektif kosong =
        // proxy berlogin pasti menolak, dan dulu tersimpan diam-diam
        // (data lama hasil parse gabungan bisa punya username tanpa
        // password). Tolak dengan pesan jelas, jangan simpan setengah.
        // Pengecualian v0.19.8: hapus password eksplisit memang
        // menyisakan username tanpa password atas pilihan pengguna.
        if (cleanUser.isNotEmpty() && keptPassword.isNullOrEmpty() &&
            !deletePassword
        ) {
            return ProxyFieldResult(
                null,
                "Password proxy belum tersimpan — isi kolom password dulu.",
            )
        }
        return ProxyFieldResult(
            ProxyConf(
                cleanScheme, cleanHost, port,
                cleanUser.ifEmpty { null }, keptPassword,
            ),
            null,
        )
    }

    private fun normalizeHost(host: String?): String =
        host.orEmpty().trim().lowercase()
            .removePrefix("[").removeSuffix("]")
            .removeSuffix(".")

    /**
     * Boleh menjawab tantangan login HTTP dengan username/password
     * proxy slot ini? Hanya bila host yang meminta persis host proxy
     * slot ini (huruf besar/kecil dan titik akhir tidak dihitung) —
     * password proxy tidak pernah bocor ke host lain, termasuk
     * subdomain host proxy. Tanpa username tidak ada yang dijawab.
     */
    fun shouldAnswerAuth(proxy: ProxyConf?, host: String?): Boolean {
        if (proxy == null || proxy.username.isNullOrEmpty()) return false
        val asked = normalizeHost(host)
        return asked.isNotEmpty() && asked == normalizeHost(proxy.host)
    }

    private fun decode(s: String): String =
        try { URLDecoder.decode(s, "UTF-8") } catch (e: Exception) { s }

    private fun encode(s: String): String =
        try { URLEncoder.encode(s, "UTF-8").replace("+", "%20") } catch (e: Exception) { s }

    /** URL aturan untuk ProxyController AndroidX (tanpa kredensial). */
    fun ruleUrl(p: ProxyConf): String {
        val scheme = if (p.scheme.startsWith("socks")) "socks" else p.scheme
        return "$scheme://${p.host}:${p.port}"
    }

    /** Tampilan aman: sandi tidak pernah ditampilkan. */
    fun masked(p: ProxyConf): String {
        val user = if (p.username.isNullOrEmpty()) "" else "${p.username}@"
        return "${p.scheme}://$user${p.host}:${p.port}"
    }

    fun serializeOrEmpty(p: ProxyConf?): String = p?.let { serialize(it) } ?: ""

    /** Bentuk simpan lengkap (hanya di dalam file terenkripsi / backup pilihan Seed). */
    fun serialize(p: ProxyConf): String {
        val cred = when {
            p.username.isNullOrEmpty() -> ""
            p.password.isNullOrEmpty() -> "${encode(p.username)}@"
            else -> "${encode(p.username)}:${encode(p.password)}@"
        }
        return "${p.scheme}://$cred${p.host}:${p.port}"
    }
}

/**
 * v0.19.8: diagnosis proxy jujur — sebab persis, bukan hanya
 * "Ada masalah". Slot proxy Zeed masih error sesudah v0.19.7 dan
 * aplikasi tidak mencatat sebabnya sama sekali: kegagalan penerus
 * lokal dibuang jadi 502 diam, Tes Proxy hanya membuktikan CONNECT
 * TCP (bukan muse.ai menerima IP keluar proxy itu).
 */
object ProxyDiagLogic {

    /**
     * Arti kode status HTTP jawaban muse.ai lewat proxy (GET tanpa
     * cookie). 403/451 = IP keluar ditolak; 407 = login proxy
     * ditolak; 200/3xx = muse.ai menerima jalur ini.
     */
    fun museStatusMessage(status: Int?): String = when {
        status == null ->
            "muse.ai tidak menjawab lewat proxy ini"
        status == 407 ->
            "login proxy ditolak (407) — periksa username/password"
        status == 403 || status == 451 ->
            "muse.ai menolak IP keluar proxy ini ($status) — " +
                "proxy jalan tapi IP-nya ditolak, ganti server proxy"
        status in 200..399 ->
            "muse.ai menerima jalur proxy ini (status $status)"
        status >= 500 ->
            "muse.ai menjawab error server ($status) lewat proxy ini"
        else -> "muse.ai menjawab status $status lewat proxy ini"
    }

    /** Sebab dari status jawaban proxy upstream saat CONNECT. */
    fun upstreamStatusMessage(status: Int?): String = when {
        status == null -> "proxy tidak menjawab CONNECT"
        status == 407 -> "login proxy ditolak proxy (407)"
        status == 403 -> "proxy menolak tujuan ini (403)"
        else -> "proxy menjawab $status saat CONNECT"
    }

    /**
     * v0.19.10: penanda isi halaman muse.ai dari GET / lewat proxy.
     * Status 200 saja belum cukup: halaman tantangan Cloudflare dan
     * halaman penolakan juga bisa berstatus 200/403 dengan isi yang
     * membedakan sebabnya (IP keluar ditolak vs aplikasi Muse).
     */
    fun classifyMuseBody(status: Int?, body: String?): String {
        val b = body.orEmpty().lowercase()
        return when {
            status == null -> "tidak ada jawaban"
            b.contains("just a moment") || b.contains("cf-chl") ||
                b.contains("challenge-platform") ->
                "tantangan Cloudflare (IP keluar dicurigai bot)"
            b.contains("attention required") || b.contains("sorry, you have been blocked") ->
                "diblokir Cloudflare (IP keluar ditolak)"
            b.contains("muse") -> "halaman Muse"
            else -> "isi tidak dikenal"
        }
    }

    /**
     * v0.19.10: kesimpulan rantai Tes Proxy dari bukti tahapannya,
     * bukan satu pesan umum. [directError]/[localError] sebab gagal
     * membuka tunnel; [museStatus] status GET /; [wsStatus] status
     * probe WebSocket (null + [wsError] = gagal sampai server).
     */
    fun chainConclusion(
        directError: String?,
        localError: String?,
        museStatus: Int?,
        bodyKind: String?,
        wsStatus: Int?,
        wsError: String?,
        exitIp: String?,
    ): String = when {
        directError != null && localError != null ->
            "Kesimpulan: proxy-nya sendiri tidak bisa dipakai " +
                "($directError). Periksa host/port/username/password " +
                "atau ganti server proxy."
        directError == null && localError != null ->
            "Kesimpulan: proxy jalan langsung, tapi penerus lokal " +
                "slot gagal ($localError) — cacat aplikasi, " +
                "kirim diagnosis ini ke Bujel."
        museStatus == 403 || museStatus == 451 ||
            bodyKind?.contains("Cloudflare") == true ->
            "Kesimpulan: tunnel proxy jalan, tapi muse.ai/Cloudflare " +
                "menolak IP keluar proxy ini" +
                (exitIp?.let { " ($it)" } ?: "") +
                ". Obatnya ganti server/IP proxy, bukan utak-atik slot."
        museStatus != null && museStatus in 200..399 && wsError != null ->
            "Kesimpulan: halaman muse.ai sampai lewat proxy, tapi " +
                "jalur WebSocket gagal ($wsError) — chat butuh " +
                "WebSocket, jadi slot tetap error. Ganti server proxy " +
                "atau kirim diagnosis ini ke Bujel."
        museStatus != null && museStatus in 200..399 ->
            "Kesimpulan: rantai proxy sampai muse.ai sehat " +
                "(halaman + WebSocket sampai server). Kalau slot " +
                "tetap \"Ada masalah\", sebabnya sesi login slot " +
                "ditolak IP baru proxy atau cache basi: bersihkan " +
                "cache slot, bila tetap login ulang slot lewat proxy."
        else ->
            "Kesimpulan: " + museStatusMessage(museStatus) + "."
    }

    /**
     * v0.19.10: bersihkan teks diagnosis yang akan disalin/dibagikan
     * Zeed: buang query string URL (bisa berisi token), samarkan
     * rangkaian panjang mirip token, potong secukupnya. Password
     * proxy tidak pernah masuk diagnosis dari awal.
     */
    fun sanitizeDiagText(raw: String?): String {
        var t = raw.orEmpty().replace(Regex("\\s+"), " ").trim()
        t = t.replace(Regex("([?&][^\\s=]+)=[^\\s&]+"), "$1=…")
        t = t.replace(Regex("[A-Za-z0-9_\\-]{32,}"), "…")
        return t.take(220)
    }

    /**
     * Ringkasan diagnosis slot untuk dialog error: proxy apa,
     * password tersimpan atau belum, tunnel penerus berhasil/gagal,
     * kegagalan terakhir persisnya. Password dan username tidak
     * pernah ikut (teks ini untuk disalin Zeed satu ketuk).
     *
     * v0.19.10: [accepted] = sambungan WebView yang benar-benar
     * sampai ke penerus lokal. Nol berarti penerus tidak pernah
     * dipakai — dulu keadaan itu tidak disebut sama sekali sehingga
     * dugaan "penerus tidak dipakai" tidak bisa dibuktikan/ditolak.
     * [pageEvidence] = bukti halaman (HTTP error, API gagal, console
     * error) yang sudah dibersihkan pemanggil.
     */
    fun slotDiagnosis(
        proxy: ProxyConf?,
        tunnelsOk: Int,
        tunnelsFailed: Int,
        lastFailure: String?,
        bytesUp: Long = 0,
        bytesDown: Long = 0,
        authChallenges: Int = 0,
        authAnswered: Int = 0,
        accepted: Int = -1,
        museTunnelsOk: Int = -1,
        museTunnelsFailed: Int = -1,
        lastTarget: String? = null,
        pageEvidence: List<String> = emptyList(),
    ): String {
        if (proxy == null) return "Slot ini tidak memakai proxy."
        val sb = StringBuilder()
        sb.append(
            "Proxy slot ini: ${proxy.scheme}://${proxy.host}:${proxy.port}" +
                if (proxy.username.isNullOrEmpty()) {
                    " (tanpa login)"
                } else {
                    " (berlogin)"
                },
        )
        if (!proxy.username.isNullOrEmpty()) {
            sb.append(
                if (proxy.password.isNullOrEmpty()) {
                    "\nPassword proxy BELUM tersimpan — itu sebabnya " +
                        "proxy berlogin menolak. Isi password di dialog proxy."
                } else {
                    "\nPassword proxy tersimpan."
                },
            )
            if (accepted >= 0) {
                sb.append(
                    "\nWebView menyambung ke penerus lokal: $accepted kali.",
                )
            }
            sb.append(
                "\nSambungan lewat penerus lokal: $tunnelsOk berhasil, " +
                    "$tunnelsFailed gagal.",
            )
            if (museTunnelsOk >= 0) {
                sb.append(
                    "\nTunnel ke muse.ai: $museTunnelsOk berhasil, " +
                        "$museTunnelsFailed gagal.",
                )
            }
            if (!lastTarget.isNullOrBlank()) {
                sb.append("\nTujuan terakhir lewat proxy: $lastTarget")
            }
            // v0.19.9: byte + tantangan auth membedakan sebab yang
            // dulu tercampur jadi satu layar "Ada masalah".
            sb.append(
                "\nData lewat proxy: naik ${bytesUp / 1024} KB, " +
                    "turun ${bytesDown / 1024} KB.",
            )
            sb.append(
                "\nTantangan login proxy ke WebView: $authChallenges kali, " +
                    "dijawab $authAnswered kali (jalur penerus lokal " +
                    "mengirim login di depan, jadi 0 itu wajar).",
            )
            when {
                accepted == 0 ->
                    sb.append(
                        "\nPenerus lokal TIDAK PERNAH dipakai WebView — " +
                            "aturan proxy tidak sampai ke halaman atau " +
                            "halaman termuat dari cache lama. Tutup slot " +
                            "ini lalu buka lagi; bila tetap 0, kirim " +
                            "diagnosis ini ke Bujel.",
                    )
                !lastFailure.isNullOrBlank() ->
                    sb.append("\nKegagalan terakhir: $lastFailure")
                tunnelsOk > 0 && tunnelsFailed == 0 && bytesDown == 0L ->
                    sb.append(
                        "\nTunnel terbuka tapi tidak ada data turun — " +
                            "kemungkinan muse.ai menolak IP keluar proxy " +
                            "ini. Tes proxy menampilkan IP keluar dan " +
                            "jawaban muse.ai; bila 403, ganti server proxy.",
                    )
                tunnelsOk > 0 && bytesDown > 0 ->
                    sb.append(
                        "\nJalur proxy terbukti mengalirkan data — error " +
                            "ini kemungkinan sesi login slot ditolak IP " +
                            "baru proxy atau cache halaman basi. Coba " +
                            "Bersihkan cache & muat ulang; bila tetap, " +
                            "login ulang slot ini lewat proxy.",
                    )
            }
        }
        if (pageEvidence.isNotEmpty()) {
            sb.append("\nBukti halaman:")
            pageEvidence.take(8).forEach { sb.append("\n- $it") }
        }
        return sb.toString()
    }
}

// ---------- 2. Status login ----------

enum class LoginState { LOGGED_IN, LOGGED_OUT, UNKNOWN }

object LoginStatus {
    /** Nama cookie sesi muse.ai. Nilainya TIDAK pernah dibaca/disimpan. */
    const val SESSION_COOKIE = "hatch_sess"

    fun fromCookieHeader(header: String?): LoginState {
        if (header.isNullOrBlank()) return LoginState.UNKNOWN
        val names = header.split(';').map { it.substringBefore('=').trim() }
        return if (SESSION_COOKIE in names) LoginState.LOGGED_IN else LoginState.LOGGED_OUT
    }

    fun label(state: LoginState): String = when (state) {
        LoginState.LOGGED_IN -> "Sudah login"
        LoginState.LOGGED_OUT -> "Belum login"
        LoginState.UNKNOWN -> "Login belum dicek"
    }

    fun parseStored(raw: String?): LoginState = when (raw?.trim()) {
        "in" -> LoginState.LOGGED_IN
        "out" -> LoginState.LOGGED_OUT
        else -> LoginState.UNKNOWN
    }

    fun storedValue(state: LoginState): String = when (state) {
        LoginState.LOGGED_IN -> "in"
        LoginState.LOGGED_OUT -> "out"
        LoginState.UNKNOWN -> "unknown"
    }
}

// ---------- 3. Cari + urutan slot ----------

object SpaceSearch {
    fun matches(name: String, label: String, query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        return name.lowercase().contains(q) || label.lowercase().contains(q)
    }
}

object Reorder {
    fun <T> move(list: List<T>, from: Int, to: Int): List<T> {
        if (from !in list.indices || to !in list.indices || from == to) return list
        val out = list.toMutableList()
        val item = out.removeAt(from)
        out.add(to, item)
        return out
    }
}

// ---------- 5. Unduhan ----------

enum class DownloadKind { IMAGE, VIDEO, FILE }

object DownloadLogic {
    private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "avif")
    private val VIDEO_EXT = setOf("mp4", "webm", "mov", "mkv", "3gp", "m4v")

    fun kind(mimeType: String?, fileName: String): DownloadKind {
        val mime = mimeType?.lowercase().orEmpty()
        if (mime.startsWith("image/")) return DownloadKind.IMAGE
        if (mime.startsWith("video/")) return DownloadKind.VIDEO
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            in IMAGE_EXT -> DownloadKind.IMAGE
            in VIDEO_EXT -> DownloadKind.VIDEO
            else -> DownloadKind.FILE
        }
    }

    fun relativeFolder(kind: DownloadKind): String = when (kind) {
        DownloadKind.IMAGE -> "Pictures/MuseMulti"
        DownloadKind.VIDEO -> "Movies/MuseMulti"
        DownloadKind.FILE -> "Download/MuseMulti"
    }

    fun safeFileName(name: String): String {
        val clean = name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("\\s+"), " ")
        return clean.ifEmpty { "unduhan" }.take(120)
    }

    fun mimeFor(fileName: String, fallback: String?): String {
        if (!fallback.isNullOrBlank() && fallback != "application/octet-stream") return fallback
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "pdf" -> "application/pdf"
            "txt" -> "text/plain"
            "json" -> "application/json"
            "zip" -> "application/zip"
            else -> "application/octet-stream"
        }
    }
}

// ---------- 7. Tema nyambung ----------

object ThemeSync {
    /**
     * v0.18.7: file tema berisi "dark|id_tema" / "light|id_tema"
     * (terang/gelap yang benar-benar tampil di dashboard, termasuk
     * tema gelap seperti Hitam Emas). Format lama "dark" tetap terbaca.
     * Hanya tampil gelap yang membuat halaman Muse ikut gelap.
     */
    fun isDark(themeName: String?): Boolean =
        AppThemeLogic.parseFile(themeName).first

    fun palette(themeName: String?): AppPalette =
        AppThemeLogic.parseFile(themeName).second

    /** v0.18.8: warnai chat mengikuti tema (bawaan mati). */
    fun chatTint(themeName: String?): Boolean =
        AppThemeLogic.parseFileFull(themeName).chatTint

    /** v0.19.1: ukuran huruf chat (bawaan Besar). */
    fun chatFont(themeName: String?): ChatFontSize =
        AppThemeLogic.parseFileFull(themeName).chatFont
}
