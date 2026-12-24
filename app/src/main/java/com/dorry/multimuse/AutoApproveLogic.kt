package com.dorry.multimuse

/**
 * Saringan auto-approve khusus Seed (25 Des 2026), ditanam di Multy
 * Seed karena Seed pakai aplikasi Muse di HP — ekstensi Chrome tidak
 * kepakai. Aturan sama persis dengan ekstensi auto-approve-seed kita:
 * hanya masalah sepele; uang dan rugi tidak pernah otomatis; akun
 * pengecualian (Meta/Facebook utama, Shopee beruang, email,
 * pencairan) tetap minta izin; akun boleh Low Budget, Multy 01,
 * TikTok @seed10270, ZoyaLink, Agensi; situs/aksi baru berhenti
 * menunggu Seed. Tidak ada Allow everything.
 */
object AutoApproveLogic {

    data class Settings(
        val enabled: Boolean = true,
        val trustedSites: List<String> = listOf(
            "youtube.com", "tiktok.com", "zoyalink.com",
        ),
        val trustedActions: List<String> = emptyList(),
    )

    data class Decision(val auto: Boolean, val reason: String)

    private val MONEY = Regex(
        "(checkout|check out|purchase|buy|bayar|pembayaran|beli|belanja|" +
            "deposit|top ?up|transfer|kirim uang|place (an )?order|pay now|" +
            "billing|invoice|tagihan|harga|rp\\.?\\s?\\d|\\$\\s?\\d)",
        RegexOption.IGNORE_CASE,
    )
    private val LOSS = Regex(
        "(delete|hapus permanen|remove account|tutup akun|deactivate|" +
            "password|kata sandi|otp|2fa|verifikasi identitas|ktp|nik|npwp|" +
            "bank|rekening|withdraw|tarik dana|pencairan)",
        RegexOption.IGNORE_CASE,
    )
    private val EXCEPTION = Regex(
        "(facebook|meta\\.com|instagram|threads\\.net|shopee|gmail|" +
            "mail\\.google|outlook|yahoo mail)",
        RegexOption.IGNORE_CASE,
    )
    private val EXCEPTION_WORDS = Regex(
        "(akun utama|pencairan|saldo|shopeepay)", RegexOption.IGNORE_CASE,
    )
    private val ALLOWED = Regex(
        "(low budget|multy 01|seed10270|zoyalink|agensi|youtube\\.com|" +
            "tiktok\\.com|zoyalink\\.com)",
        RegexOption.IGNORE_CASE,
    )
    private val ALLOW_ONCE = Regex(
        "^(allow|izinkan|setujui|approve|ya,? lanjutkan)$",
        RegexOption.IGNORE_CASE,
    )

    /** Hanya tombol Allow sekali; tidak pernah Always allow. */
    fun isAllowOnceLabel(label: String): Boolean =
        ALLOW_ONCE.matches(label.trim())

    fun decide(text: String, host: String, settings: Settings): Decision {
        val all = "$text $host"
        if (!settings.enabled) return Decision(false, "mati")
        if (MONEY.containsMatchIn(all)) return Decision(false, "uang")
        if (LOSS.containsMatchIn(all)) return Decision(false, "rugi")
        if (EXCEPTION.containsMatchIn(all) ||
            EXCEPTION_WORDS.containsMatchIn(all)
        ) return Decision(false, "akun pengecualian")
        val siteOk = host.isNotBlank() && settings.trustedSites.any {
            host == it || host.endsWith(".$it")
        }
        val accountOk = ALLOWED.containsMatchIn(all)
        if (siteOk || accountOk) return Decision(true, "sepele dan dipercaya")
        return Decision(false, "belum dipercaya, tunggu Seed")
    }

    /** Host pertama yang disebut di teks kartu, untuk saringan. */
    fun hostIn(text: String): String =
        Regex("([a-z0-9-]+\\.)+[a-z]{2,}", RegexOption.IGNORE_CASE)
            .find(text)?.value?.lowercase() ?: ""
}
