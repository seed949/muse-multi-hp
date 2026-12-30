package com.dorry.multimuse

/**
 * Saringan auto-approve aturan Seed (25 Des 2026 01.25–01.27 WIB,
 * ditambah TikTok @jeruk.peres44 05.33, penegasan Gmail/Shopee
 * utama/Facebook 05.34, GitHub boleh asal ada laporan aktivitas
 * 05.35). Acuan logika: ekstensi kita di auto-approve-seed/filter.js.
 *
 * - Hanya masalah sepele.
 * - TIDAK PERNAH otomatis: yang membuat Seed mengeluarkan uang
 *   (checkout/bayar/beli/deposit/top up/transfer/tagihan) dan yang
 *   membuat Seed rugi (hapus termasuk hapus repo, kata sandi/OTP,
 *   tarik dana/pencairan, data identitas/bank).
 * - Upload, komen, login, posting umumnya boleh hanya untuk akun
 *   boleh: Low Budget, Multy 01, TikTok @seed10270, TikTok
 *   @jeruk.peres44, ZoyaLink, Agensi, GitHub.
 * - Akun pengecualian tetap minta izin Seed: Gmail, Shopee utama
 *   yang ada uangnya, Facebook utama (termasuk Meta/Instagram/
 *   Threads), email, akun pencairan.
 * - Situs/aksi baru berhenti menunggu Seed ("only what I trust"):
 *   hanya jalan bila Seed sendiri membuatnya jadi aturan percaya
 *   dari kartu yang menunggu, terikat slot itu. Tidak ada
 *   "Allow everything".
 * - Yang diklik hanya tombol Allow sekali, tidak pernah
 *   "Always allow". Saklar hidup/mati jelas, bawaan mati.
 * - Log aktivitas lokal (apa + kapan) kelihatan di panel Tugas.
 */

enum class AutoCardKind { SITE, READ_ACTION, WORK_ACTION }

/**
 * Kartu yang lolos saringan. [key] = domain / judul aksi ternormalisasi.
 * [builtin] = akun boleh bawaan Seed, jalan saat saklar hidup tanpa
 * aturan tambahan. Bukan builtin = menunggu aturan percaya Seed.
 */
data class ClassifiedCard(
    val kind: AutoCardKind,
    /** Kunci stabil v0.18.6: jenis aksi + situs/akun, bukan kalimat utuh. */
    val key: String,
    val label: String,
    val builtin: Boolean = false,
    /** Kunci lama (kalimat utuh) agar aturan percaya lama tetap cocok. */
    val legacyKey: String = "",
)

/**
 * Keputusan + alasan jujur untuk panel Tugas (v0.18.6): setiap kartu
 * menunggu menjelaskan kenapa tidak diauto-approve, tidak diam lagi.
 * [canTrust] = tombol "Percaya ini" layak ditawarkan.
 */
data class AutoDecision(
    val card: ClassifiedCard?,
    val reason: String,
    val canTrust: Boolean,
    val willAutoApprove: Boolean,
)

/** Aturan percaya buatan Seed, terikat satu slot. */
data class TrustRule(
    val slot: Int,
    val kind: AutoCardKind,
    val key: String,
    val label: String,
    val enabled: Boolean,
    val createdAtMs: Long,
)

/** Keadaan saklar. Bawaan mati total; [activeUntilBySlot] sisa format lama. */
data class AutoApproveState(
    val masterOn: Boolean = false,
    val activeUntilBySlot: Map<Int, Long> = emptyMap(),
)

data class AutoLogEntry(
    val atMs: Long,
    val slot: Int,
    val label: String,
    val result: String,
)

object AutoApproveLogic {
    /** Kartu yang sama tidak diklik lagi dalam jeda ini. */
    const val CLICK_COOLDOWN_MS = 15_000L
    /** Log aktivitas terakhir yang disimpan & ditampilkan. */
    const val MAX_LOG = 200
    const val MAX_RULES = 100
    /** Kegagalan klik yang sama hanya dicatat sekali dalam jeda ini. */
    const val FAILURE_LOG_GAP_MS = 5 * 60_000L

    // Uang: Seed keluar uang. Ada satu saja = manual, apa pun akunnya.
    private val MONEY = listOf(
        "checkout", "check out", "purchase", "buy", "buying", "belanja",
        "bayar", "membayar", "pembayaran", "pembelian", "beli", "membeli",
        "deposit", "top up", "topup", "transfer", "kirim uang",
        "place order", "place an order", "pay now", "payment", "pay",
        "paid", "billing", "invoice", "tagihan", "harga", "saldo",
        "shopeepay", "subscription", "langganan", "berlangganan",
        "donate", "donation", "donasi", "credit card", "kartu kredit",
        "debit card", "kartu debit", "order now", "upgrade plan",
        "dana", "ovo", "gopay",
    )
    private val MONEY_AMOUNT = Regex("""(?i)\b(rp\.?|\$|usd)\s?\d""")

    // Rugi: Seed bisa rugi / kehilangan. Ada satu saja = manual.
    private val LOSS = listOf(
        "delete", "deletes", "deleting", "hapus", "menghapus",
        "dihapus", "hapus permanen",
        "remove account", "tutup akun", "deactivate", "nonaktifkan akun",
        "password", "kata sandi", "sandi", "otp", "2fa",
        "kode verifikasi", "verification code", "credential",
        "verifikasi identitas", "ktp", "nik", "npwp", "bank",
        "rekening", "withdraw", "withdrawal", "tarik dana", "pencairan", "cairkan",
        "wipe", "erase", "close account", "revoke", "unlink",
        "disconnect account", "permanently", "irreversible",
        "tidak dapat dibatalkan", "reset akun",
    )

    // Akun pengecualian: tetap minta izin Seed, login pun tidak auto.
    private val EXCEPTION = listOf(
        "facebook", "meta.com", "meta", "instagram", "threads.net", "threads",
        "shopee", "gmail", "mail.google", "outlook", "yahoo mail",
        "akun utama", "email", "e-mail",
        // Masuk lewat Google/Apple/Microsoft bisa berarti akun utama
        // (Gmail dll): ambigu, selalu manual. Membuka google.com
        // untuk cari tidak kena frasa ini.
        "login with google", "log in with google", "sign in with google",
        "masuk dengan google", "login google", "masuk google",
        "login with apple", "log in with apple", "sign in with apple",
        "masuk dengan apple",
        "login with microsoft", "log in with microsoft",
        "sign in with microsoft",
    )

    // Akun boleh bawaan Seed (upload/komen/login/posting/buka/baca).
    private val ALLOWED_MARKERS = listOf(
        "low budget", "multy 01", "seed10270", "jeruk.peres44",
        "jeruk peres44", "zoyalink", "agensi", "github",
    )
    private val ALLOWED_DOMAINS = listOf(
        "youtube.com", "tiktok.com", "zoyalink.com", "github.com",
    )

    // Situs/layanan asing yang disebut namanya tanpa domain: tidak
    // mewarisi izin slot akun boleh, tetap menunggu aturan percaya.
    private val FOREIGN_NAMED = listOf(
        "tokopedia", "lazada", "blibli", "amazon", "paypal",
        "discord", "telegram", "whatsapp", "netflix", "spotify",
        "reddit", "twitter", "google", "microsoft", "apple",
    )

    // Aksi kerja sepele yang boleh untuk akun boleh / aturan percaya.
    private val WORK_VERBS = listOf(
        "upload", "uploading", "unggah", "mengunggah",
        "post", "posting", "publish", "publishing", "terbitkan",
        "publikasi", "comment", "commenting", "komen", "komentar",
        "reply", "balas", "membalas",
        "login", "log in", "sign in", "masuk akun",
        "like", "suka",
    )

    // Aksi tulis yang tetap manual apa pun akunnya (kirim ke orang,
    // pasang, beri izin, pindah/ganti nama).
    // v0.19.6 (Peach/Zeed): push/commit/merge TIDAK di daftar ini.
    // Dulu "merge" di sini ditolak sebelum akun boleh dicek, jadi
    // GitHub yang ada di daftar boleh tidak pernah sampai dinilai.
    // Push/commit sudah kata lunak; merge sekarang dinilai sesudah
    // akun diketahui: akun boleh lolos, akun lain tetap manual.
    private val HARD_WRITE = listOf(
        // "message"/"pesan" sebagai kata benda tidak memblokir:
        // "commit message" di kartu push GitHub itu biasa. Aksi
        // mengirimnya tetap tertangkap send/kirim/mengirim.
        "send", "sending", "kirim", "mengirim", "messaging",
        "share", "sharing", "bagikan", "berbagi",
        "invite", "undang", "install", "pasang",
        "follow", "ikuti", "grant", "remove", "move",
        "rename", "ganti nama", "dm", "direct message",
        "call", "telepon", "menelepon",
    )

    // Merge hanya otomatis untuk akun boleh (mis. gabung PR di
    // GitHub). Di luar akun boleh tetap manual, dan garis merah
    // uang/rugi/force/pengecualian di atasnya tetap menang.
    private val MERGE_VERBS = listOf(
        "merge", "merging", "menggabungkan", "gabungkan",
    )

    // Kata kerja umum v0.18.6: TIDAK lagi memblokir mutlak. Dulu kata
    // seperti create/edit/update/save/download membuat kartu akun
    // boleh yang jelas (mis. buat/edit/push di GitHub, simpan draf
    // upload) gugur diam-diam. Sekarang kata ini hanya jadi jenis
    // aksi; garis merah uang/rugi/pengecualian tetap di atasnya.
    private val SOFT_VERBS = listOf(
        "create", "buat", "membuat", "edit", "update", "add", "tambah",
        "menambah", "change", "ubah", "mengubah", "modify", "save",
        "simpan", "download", "unduh", "write", "tulis", "menulis",
        "push", "commit",
    )

    private val SITE_VERBS = listOf(
        "open", "access", "visit", "browse",
        "membuka", "buka", "mengakses", "akses", "mengunjungi", "kunjungi",
    )

    private val READ_VERBS = listOf(
        "list", "read", "search", "view", "check", "fetch", "get", "show",
        "lihat", "melihat", "baca", "membaca", "cari", "mencari",
        "daftar", "periksa", "memeriksa", "cek", "tampilkan",
    )

    private val DOMAIN = Regex("""\b(?:[a-z0-9-]+\.)+[a-z]{2,}\b""")

    private fun normalize(text: String): String =
        text.lowercase().replace(Regex("\\s+"), " ").trim()

    /** Judul kartu = bagian sebelum "?" / kalimat pertama, maks 240 char. */
    private fun headline(summary: String): String {
        val clean = summary.replace(Regex("\\s+"), " ").trim()
        val cut = listOf(clean.indexOf('?'), clean.indexOf(". "))
            .filter { it > 0 }.minOrNull()
        val head = if (cut != null) clean.substring(0, cut) else clean
        return head.take(240).trim()
    }

    private fun containsWord(text: String, words: List<String>): Boolean =
        words.any { w ->
            Regex("""(?<![a-z0-9])${Regex.escape(w)}(?![a-z0-9])""")
                .containsMatchIn(text)
        }

    /** Penanda akun boleh yang ditemukan di teks, ternormalisasi. */
    private fun allowedMarker(norm: String): String? = when {
        containsWord(norm, listOf("low budget")) -> "low-budget"
        containsWord(norm, listOf("multy 01")) -> "multy-01"
        containsWord(norm, listOf("seed10270")) -> "seed10270"
        containsWord(norm, listOf("jeruk.peres44", "jeruk peres44")) ->
            "jeruk.peres44"
        containsWord(norm, listOf("zoyalink")) -> "zoyalink"
        containsWord(norm, listOf("agensi")) -> "agensi"
        containsWord(norm, listOf("github")) -> "github"
        else -> null
    }

    private fun allowedDomain(domains: List<String>): String? =
        domains.firstOrNull { d ->
            ALLOWED_DOMAINS.any { d == it || d.endsWith(".$it") }
        }?.let { d -> ALLOWED_DOMAINS.first { d == it || d.endsWith(".$it") } }

    /**
     * Akun boleh dinilai dari teks kartu DAN konteks slot aktif
     * (nama + label slot, v0.18.6): kartu yang tidak menyebut akun
     * secara harfiah tetap dikenali bila slotnya memang slot akun
     * boleh Zeed. Konteks pengecualian (Facebook/Gmail/dll) di nama
     * slot juga ikut memblokir.
     */
    private fun accountOf(
        norm: String, wholeNorm: String, contextNorm: String,
        headlineDomains: List<String>, wholeDomains: List<String>,
    ): String? {
        // Domain asing yang disebut terang-terangan di mana pun di
        // ringkasan kartu (termasuk rincian sesudah headline) menang
        // atas penanda akun boleh: "upload ke github. Tujuan
        // sebenarnya evil.com" bukan aksi GitHub. domains di sini
        // diambil dari seluruh ringkasan, bukan headline saja.
        val foreignDomain = wholeDomains.any { d ->
            val bare = d.removePrefix("www.")
            bare != "muse.ai" && !bare.endsWith(".muse.ai") &&
                ALLOWED_DOMAINS.none { bare == it || bare.endsWith(".$it") }
        }
        if (foreignDomain) return null
        // Situs asing bernama di mana pun (termasuk rincian) juga
        // menang atas domain boleh di headline: "upload ke
        // youtube.com. Detail: also post it on Discord" bukan aksi
        // YouTube murni. Fail-closed: menyebut nama asing saja
        // cukup membuat kartu menunggu manusia/aturan percaya.
        if (containsWord(wholeNorm, FOREIGN_NAMED)) return null
        allowedMarker(norm)?.let { return it }
        // Domain boleh hanya dihitung dari headline: disebut di
        // rincian saja tidak memberi izin akun boleh.
        allowedDomain(headlineDomains)?.let { return it }
        // Situs asing yang disebut terang-terangan di kartu tidak
        // mewarisi izin slot akun boleh: situs baru tetap menunggu
        // aturan percaya. muse.ai adalah rumah kartunya sendiri,
        // bukan situs tujuan.
        val foreign = wholeDomains.any { d ->
            val bare = d.removePrefix("www.")
            bare != "muse.ai" && !bare.endsWith(".muse.ai")
        }
        if (foreign) return null
        return allowedMarker(contextNorm)
    }

    private fun actionKey(norm: String): String = norm
        .removePrefix("allow ").removePrefix("izinkan ")
        .removePrefix("setujui ").removePrefix("approve ")
        .removePrefix("muse ").removePrefix("to ")
        .removePrefix("untuk ")
        .trim()

    /** Jenis aksi stabil dari kata kerja pertama yang dikenal. */
    private fun verbCategory(norm: String): String? {
        val groups = listOf(
            "upload" to listOf("upload", "uploading", "unggah", "mengunggah"),
            "post" to listOf("post", "posting", "publish", "publishing",
                "terbitkan", "publikasi", "memposting", "memposkan"),
            "comment" to listOf("comment", "commenting", "komen",
                "komentar", "mengomentari", "reply", "balas", "membalas"),
            "login" to listOf("login", "log in", "sign in", "masuk akun",
                "masuk ke", "masuk"),
            "like" to listOf("like", "suka"),
            "create" to listOf("create", "buat", "membuat"),
            "edit" to listOf("edit", "update", "change", "ubah",
                "mengubah", "modify", "memperbarui", "perbarui",
                "memperbaharui"),
            "add" to listOf("add", "tambah", "menambah"),
            "save" to listOf("save", "simpan"),
            "download" to listOf("download", "unduh"),
            "write" to listOf("write", "tulis", "menulis"),
            "merge" to MERGE_VERBS,
            "push" to listOf("push", "commit", "mendorong"),
            // Kartu nyata sering berbunyi "run/execute a command"
            // atau "menjalankan perintah" tanpa kata push. Jenis ini
            // hanya jalan otomatis untuk akun boleh/aturan percaya;
            // garis merah seluruh ringkasan tetap di atasnya.
            "run" to listOf("run", "execute", "command", "menjalankan",
                "jalankan", "eksekusi", "mengeksekusi", "perintah"),
            "open" to SITE_VERBS,
            "read" to READ_VERBS,
        )
        return groups.firstOrNull { containsWord(norm, it.second) }?.first
    }

    private fun stableKey(
        kind: AutoCardKind, verb: String, account: String?,
        domains: List<String>,
    ): String {
        val where = account ?: domains.firstOrNull()?.removePrefix("www.")
            ?: "tanpa-situs"
        val prefix = when (kind) {
            AutoCardKind.SITE -> "site"
            AutoCardKind.WORK_ACTION -> "work"
            AutoCardKind.READ_ACTION -> "read"
        }
        return "$prefix:$verb:$where"
    }

    /**
     * Saring + jelaskan (v0.18.6). [slotContext] = nama + label slot
     * aktif. Garis merah tidak berubah: uang, rugi, akun pengecualian
     * tidak pernah otomatis dan tidak ditawari aturan percaya.
     */
    fun evaluate(
        summary: String?,
        slotContext: String? = null,
        slot: Int = 1,
        rules: List<TrustRule> = emptyList(),
        state: AutoApproveState = AutoApproveState(masterOn = true),
        nowMs: Long = 0L,
    ): AutoDecision {
        fun blocked(reason: String) = AutoDecision(null, reason, false, false)
        if (summary.isNullOrBlank()) {
            return blocked("Tidak otomatis: teks kartu kosong/tidak terbaca.")
        }
        val head = headline(summary)
        val norm = normalize(head)
        // Garis merah disaring dari SELURUH ringkasan kartu, bukan
        // hanya headline: rincian sesudah kalimat pertama (force,
        // hapus, bayar, email) tidak boleh lolos di belakang
        // headline yang bersih. Jenis aksi/akun tetap dari headline.
        val wholeNorm = normalize(summary).take(1000)
        val contextNorm = normalize(slotContext.orEmpty())
        if (norm.length < 8) {
            return blocked("Tidak otomatis: teks kartu terlalu pendek, jenisnya tidak pasti.")
        }
        if (containsWord(wholeNorm, MONEY) || MONEY_AMOUNT.containsMatchIn(wholeNorm)) {
            return blocked(
                "Tidak otomatis: ada unsur uang/pembayaran — garis merah, " +
                    "selalu kamu putuskan manual.",
            )
        }
        if (containsWord(wholeNorm, LOSS)) {
            return blocked(
                "Tidak otomatis: ada unsur rugi/kehilangan (hapus, kata " +
                    "sandi/OTP, pencairan, identitas) — garis merah.",
            )
        }
        if (containsWord(wholeNorm, listOf("force", "paksa"))) {
            // Force-push menimpa riwayat repo: bisa rugi, selalu manual.
            // Push/commit biasa ke GitHub tetap boleh (aturan Seed).
            return blocked(
                "Tidak otomatis: ada unsur paksa/force (mis. force-push " +
                    "menimpa riwayat) — selalu kamu putuskan manual.",
            )
        }
        if (containsWord(wholeNorm, EXCEPTION) ||
            (contextNorm.isNotEmpty() && containsWord(contextNorm, EXCEPTION) &&
                allowedMarker(norm) == null)
        ) {
            return blocked(
                "Tidak otomatis: akun pengecualian (Gmail, Shopee utama, " +
                    "Facebook/Meta, pencairan) tetap minta izinmu.",
            )
        }
        // Akun boleh dinilai DULU (v0.19.6) supaya push/commit/merge
        // untuk akun boleh (GitHub dll) tidak gugur sebelum akunnya
        // sempat dicek. Garis merah uang/rugi/force/pengecualian di
        // atas tetap menang atas akun boleh mana pun.
        val domains = DOMAIN.findAll(norm).map { it.value }.distinct().toList()
        // Domain untuk penilaian akun dari SELURUH ringkasan:
        // tujuan asing di rincian tidak boleh lolos di belakang
        // headline yang bersih.
        val wholeDomains = DOMAIN.findAll(wholeNorm)
            .map { it.value }.distinct().toList()
        val account = accountOf(norm, wholeNorm, contextNorm, domains, wholeDomains)
        if (containsWord(wholeNorm, HARD_WRITE)) {
            return blocked(
                "Tidak otomatis: jenis aksinya di luar sepele (kirim/" +
                    "bagikan/pasang/beri izin) — tetap manual.",
            )
        }
        if (account == null && containsWord(wholeNorm, MERGE_VERBS)) {
            // Merge di luar akun boleh: manual. Tujuan asing di
            // rincian membuat account null, jadi ikut tertahan.
            return blocked(
                "Tidak otomatis: merge/gabung hanya otomatis untuk " +
                    "akun boleh (mis. GitHub) — tetap manual.",
            )
        }
        val builtin = account != null
        val verb = verbCategory(norm)
        val card: ClassifiedCard = when {
            verb != null && verb != "open" && verb != "read" -> ClassifiedCard(
                AutoCardKind.WORK_ACTION,
                stableKey(AutoCardKind.WORK_ACTION, verb, account, domains),
                head.take(80), builtin, actionKey(norm),
            )
            verb == "open" || containsWord(norm, SITE_VERBS) -> {
                if (domains.size != 1 || norm.contains(" and ") ||
                    norm.contains(" dan ") || norm.contains(";")
                ) {
                    return blocked(
                        "Tidak otomatis: situs tujuannya tidak tunggal/" +
                            "tidak pasti.",
                    )
                }
                val domain = domains[0].removePrefix("www.")
                if (!domain.contains('.')) {
                    return blocked("Tidak otomatis: domain tujuan tidak pasti.")
                }
                ClassifiedCard(AutoCardKind.SITE, domain, domain, builtin)
            }
            verb == "read" || containsWord(norm, READ_VERBS) -> ClassifiedCard(
                AutoCardKind.READ_ACTION,
                stableKey(AutoCardKind.READ_ACTION, "read", account, domains),
                head.take(80), builtin, actionKey(norm),
            )
            else -> return blocked(
                "Tidak otomatis: jenis aksinya tidak dikenali — " +
                    "tetap kamu putuskan manual.",
            )
        }
        val will = shouldAutoApprove(card, slot, rules, state, nowMs)
        val reason = when {
            will && card.builtin ->
                "Akun boleh (aturan Seed) — disetujui otomatis selama " +
                    "saklar hidup. Uang/rugi tetap manual."
            will ->
                "Sudah kamu percayai di slot ini — disetujui otomatis " +
                    "selama saklar hidup."
            !state.masterOn ->
                "Belum otomatis: saklar auto-approve sedang MATI. " +
                    "Hidupkan di panel Tugas."
            card.builtin ->
                "Akun boleh, tapi belum jalan otomatis — periksa saklar " +
                    "auto-approve di panel Tugas."
            else ->
                "Belum otomatis: situs/aksi ini belum kamu percayai di " +
                    "slot ini. Ketuk “Percaya ini” bila memang sepele."
        }
        return AutoDecision(card, reason, canTrust = !card.builtin, will)
    }

    /**
     * Kompatibilitas pemanggil lama. Null = tidak boleh otomatis.
     * [slotContext] opsional: nama + label slot aktif.
     */
    fun classify(summary: String?, slotContext: String? = null): ClassifiedCard? =
        evaluate(summary, slotContext).card

    /** Label tombol sekali yang boleh diklik otomatis. */
    fun isOnceLabel(label: String?): Boolean =
        normalize(label.orEmpty()) in setOf(
            "allow once", "allow", "approve",
            "izinkan sekali", "izinkan", "setujui sekali", "setujui",
        )

    fun isDenyLabel(label: String?): Boolean =
        normalize(label.orEmpty()) in setOf(
            "deny", "reject", "tolak", "batalkan", "tidak",
        )

    /** Hanya origin https muse.ai (termasuk subdomain) yang boleh disentuh. */
    fun isMuseOrigin(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return Regex(
            """^https://(?:[a-z0-9-]+\.)*muse\.ai(?::\d+)?(?:[/?#]|$)""",
        ).containsMatchIn(url.trim().lowercase())
    }

    // ---- Saklar hidup/mati ----

    fun turnOn(state: AutoApproveState): AutoApproveState =
        state.copy(masterOn = true)

    /** Kompatibilitas pemanggil lama: menyalakan saklar untuk slot itu. */
    fun activate(state: AutoApproveState, slot: Int, nowMs: Long): AutoApproveState =
        turnOn(state)

    fun isActive(state: AutoApproveState, slot: Int, nowMs: Long): Boolean =
        state.masterOn

    /** Matikan semua sekarang. */
    fun killAll(state: AutoApproveState): AutoApproveState =
        AutoApproveState(masterOn = false, activeUntilBySlot = emptyMap())

    /**
     * Keputusan akhir: saklar harus hidup. Akun boleh bawaan langsung
     * jalan; situs/aksi lain hanya bila ada aturan percaya menyala di
     * slot yang sama dengan jenis + kunci persis sama.
     */
    fun shouldAutoApprove(
        card: ClassifiedCard,
        slot: Int,
        rules: List<TrustRule>,
        state: AutoApproveState,
        nowMs: Long,
    ): Boolean {
        if (!state.masterOn) return false
        if (card.builtin) return true
        return rules.any {
            it.enabled && it.slot == slot && it.kind == card.kind &&
                (it.key == card.key ||
                    (card.legacyKey.isNotEmpty() && it.key == card.legacyKey))
        }
    }

    // ---- Anti klik ganda ----

    fun mayClick(clickedAtById: Map<String, Long>, cardId: String, nowMs: Long): Boolean {
        val last = clickedAtById[cardId] ?: return true
        return nowMs - last >= CLICK_COOLDOWN_MS
    }

    fun markClicked(
        clickedAtById: Map<String, Long>,
        cardId: String,
        nowMs: Long,
    ): Map<String, Long> =
        clickedAtById.filterValues { nowMs - it < CLICK_COOLDOWN_MS } +
            (cardId to nowMs)

    // ---- Serialisasi file bersama (antar-proses) ----

    private fun cleanField(text: String): String =
        text.replace(Regex("[\\t\\n\\r|]"), " ").replace(Regex("\\s+"), " ")
            .trim().take(120)

    fun serializeRules(rules: List<TrustRule>): String =
        rules.take(MAX_RULES).joinToString("\n") {
            listOf(
                it.slot.toString(), it.kind.name, cleanField(it.key),
                cleanField(it.label), if (it.enabled) "1" else "0",
                it.createdAtMs.toString(),
            ).joinToString("\t")
        }

    fun deserializeRules(raw: String?): List<TrustRule> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence().mapNotNull { line ->
            val p = line.split("\t")
            if (p.size != 6) return@mapNotNull null
            val slot = p[0].toIntOrNull()?.takeIf { it in 1..10 }
                ?: return@mapNotNull null
            val kind = AutoCardKind.entries.firstOrNull { it.name == p[1] }
                ?: return@mapNotNull null
            val key = cleanField(p[2]).takeIf { it.length in 3..120 }
                ?: return@mapNotNull null
            if (kind == AutoCardKind.SITE &&
                !DOMAIN.matches(key)
            ) {
                return@mapNotNull null
            }
            TrustRule(
                slot = slot, kind = kind, key = key,
                label = cleanField(p[3]).ifEmpty { key },
                enabled = p[4] == "1",
                createdAtMs = p[5].toLongOrNull() ?: return@mapNotNull null,
            )
        }.distinctBy { Triple(it.slot, it.kind, it.key) }
            .take(MAX_RULES).toList()
    }

    fun serializeState(state: AutoApproveState): String {
        val slots = state.activeUntilBySlot.entries
            .sortedBy { it.key }
            .joinToString(",") { "${it.key}:${it.value}" }
        return "${if (state.masterOn) 1 else 0}|$slots"
    }

    fun deserializeState(raw: String?): AutoApproveState {
        val parts = raw?.trim()?.split("|") ?: return AutoApproveState()
        if (parts.size != 2 || parts[0] !in setOf("0", "1")) {
            return AutoApproveState()
        }
        val slots = if (parts[1].isBlank()) {
            emptyMap()
        } else {
            parts[1].split(",").mapNotNull { entry ->
                val kv = entry.split(":")
                if (kv.size != 2) return@mapNotNull null
                val slot = kv[0].toIntOrNull()?.takeIf { it in 1..10 }
                    ?: return@mapNotNull null
                val until = kv[1].toLongOrNull() ?: return@mapNotNull null
                slot to until
            }.toMap()
        }
        return AutoApproveState(masterOn = parts[0] == "1", activeUntilBySlot = slots)
    }

    fun serializeLog(entries: List<AutoLogEntry>): String =
        entries.take(MAX_LOG).joinToString("\n") {
            listOf(
                it.atMs.toString(), it.slot.toString(),
                cleanField(it.label), cleanField(it.result),
            ).joinToString("\t")
        }

    fun deserializeLog(raw: String?): List<AutoLogEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence().mapNotNull { line ->
            val p = line.split("\t")
            if (p.size != 4) return@mapNotNull null
            AutoLogEntry(
                atMs = p[0].toLongOrNull() ?: return@mapNotNull null,
                slot = p[1].toIntOrNull()?.takeIf { it in 1..10 }
                    ?: return@mapNotNull null,
                label = cleanField(p[2]),
                result = cleanField(p[3]),
            )
        }.sortedByDescending { it.atMs }.take(MAX_LOG).toList()
    }

    /**
     * Laporan aktivitas: keberhasilan selalu dicatat. Kegagalan klik
     * yang sama (label + hasil sama) hanya sekali per
     * [FAILURE_LOG_GAP_MS] supaya percobaan ulang tiap cooldown
     * tidak memenuhi log dan mendorong laporan berhasil keluar.
     */
    fun shouldLogResult(
        existing: List<AutoLogEntry>,
        entry: AutoLogEntry,
    ): Boolean {
        if (entry.result == "disetujui otomatis") return true
        return existing.none {
            it.slot == entry.slot && it.label == entry.label &&
                it.result == entry.result &&
                entry.atMs - it.atMs in 0 until FAILURE_LOG_GAP_MS
        }
    }

    fun appendLog(
        existing: List<AutoLogEntry>,
        newEntries: List<AutoLogEntry>,
    ): List<AutoLogEntry> =
        (newEntries + existing).sortedByDescending { it.atMs }.take(MAX_LOG)
}
