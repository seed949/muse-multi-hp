package com.dorry.multimuse

/**
 * Logika murni auto-approve aman v0.18.0 ("Percaya Terbatas").
 *
 * Prinsipnya fail-closed: hanya dua jenis kartu yang boleh disetujui
 * otomatis — buka/akses situs dengan domain terbaca persis, dan aksi
 * baca-saja yang judulnya cocok persis dengan aturan Seed. Judul kartu
 * yang mengandung kata terlarang (bayar, posting, kirim, publish,
 * unggah, hapus, login, izin, ubah, buat, tulis, …) atau jenis yang
 * tidak dikenal TIDAK PERNAH otomatis, apa pun aturannya.
 *
 * Tidak ada "izinkan semua", tidak ada percaya satu chat penuh, dan
 * yang diklik hanya tombol sekali — tidak pernah "Always allow".
 * Bawaan mati; aktif 1 jam per slot; aturan hanya lahir dari kartu
 * menunggu lewat tekanan eksplisit Seed di panel Tugas.
 */

enum class AutoCardKind { SITE, READ_ACTION }

/** Kartu yang lolos klasifikasi aman. [key] = domain / judul aksi ternormalisasi. */
data class ClassifiedCard(val kind: AutoCardKind, val key: String, val label: String)

/** Aturan percaya buatan Seed, terikat satu slot. */
data class TrustRule(
    val slot: Int,
    val kind: AutoCardKind,
    val key: String,
    val label: String,
    val enabled: Boolean,
    val createdAtMs: Long,
)

/** Keadaan saklar: master + batas aktif per slot. Bawaan mati total. */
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
    /** Lama aktif sekali dinyalakan: 1 jam, lalu kembali manual. */
    const val ACTIVE_MS = 60 * 60_000L
    /** Kartu yang sama tidak diklik lagi dalam jeda ini. */
    const val CLICK_COOLDOWN_MS = 15_000L
    const val MAX_LOG = 50
    const val MAX_RULES = 100

    // Kata/frasa terlarang di JUDUL kartu. Ada satu saja = manual.
    private val FORBIDDEN = listOf(
        "checkout", "purchase", "buy", "buying", "payment", "pay", "paid",
        "post", "posting", "publish", "publishing", "send", "sending",
        "email", "message", "messaging", "upload", "uploading",
        "delete", "deleting", "remove", "login", "log in", "sign in",
        "password", "credential", "verification", "verify", "grant",
        "permission", "permissions", "share", "sharing", "transfer",
        "invite", "merge", "push", "commit", "write", "edit", "update",
        "create", "add", "change", "modify", "install", "download",
        "run", "execute", "command", "reply", "comment", "like", "follow",
        "bayar", "pembayaran", "pembelian", "beli", "terbitkan",
        "publikasi", "kirim", "mengirim", "unggah", "mengunggah",
        "hapus", "menghapus", "sandi", "kode verifikasi", "izin",
        "bagikan", "berbagi", "ubah", "mengubah", "buat", "membuat",
        "tulis", "menulis", "tambah", "menambah", "pasang", "unduh",
        "jalankan", "perintah", "balas", "komentar", "ikuti", "undang",
        "gabung", "simpan", "save", "move", "rename", "ganti nama",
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

    /** Judul kartu = bagian sebelum "?" / kalimat pertama, maks 160 char. */
    private fun headline(summary: String): String {
        val clean = summary.replace(Regex("\\s+"), " ").trim()
        val cut = listOf(clean.indexOf('?'), clean.indexOf(". "))
            .filter { it > 0 }.minOrNull()
        val head = if (cut != null) clean.substring(0, cut) else clean
        return head.take(160).trim()
    }

    private fun containsWord(text: String, words: List<String>): Boolean =
        words.any { w ->
            Regex("""(?<![a-z])${Regex.escape(w)}(?![a-z])""").containsMatchIn(text)
        }

    /**
     * Klasifikasikan ringkasan kartu. Null = tidak boleh otomatis
     * (terlarang, tidak dikenal, atau ambigu) — kartu menunggu manual.
     */
    fun classify(summary: String?): ClassifiedCard? {
        if (summary.isNullOrBlank()) return null
        val head = headline(summary)
        val norm = normalize(head)
        if (norm.length < 8) return null
        if (containsWord(norm, FORBIDDEN)) return null

        val domains = DOMAIN.findAll(norm).map { it.value }.distinct().toList()
        if (containsWord(norm, SITE_VERBS)) {
            // Kartu situs: tepat satu domain, tanpa gabungan aksi lain.
            if (domains.size != 1) return null
            if (norm.contains(" and ") || norm.contains(" dan ") ||
                norm.contains(";")
            ) {
                return null
            }
            val domain = domains[0].removePrefix("www.")
            if (!domain.contains('.')) return null
            return ClassifiedCard(AutoCardKind.SITE, domain, domain)
        }
        if (containsWord(norm, READ_VERBS)) {
            val key = norm
                .removePrefix("allow ").removePrefix("izinkan ")
                .removePrefix("setujui ").removePrefix("approve ")
                .removePrefix("muse ").removePrefix("to ")
                .removePrefix("untuk ")
                .trim()
            if (key.length < 8) return null
            return ClassifiedCard(
                AutoCardKind.READ_ACTION, key, head.take(80),
            )
        }
        return null
    }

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

    // ---- Keadaan aktif ----

    fun activate(state: AutoApproveState, slot: Int, nowMs: Long): AutoApproveState =
        state.copy(
            masterOn = true,
            activeUntilBySlot = state.activeUntilBySlot + (slot to nowMs + ACTIVE_MS),
        )

    fun isActive(state: AutoApproveState, slot: Int, nowMs: Long): Boolean =
        state.masterOn && (state.activeUntilBySlot[slot] ?: 0L) > nowMs

    /** Matikan semua sekarang: master mati + semua batas aktif dibuang. */
    fun killAll(state: AutoApproveState): AutoApproveState =
        AutoApproveState(masterOn = false, activeUntilBySlot = emptyMap())

    /**
     * Keputusan akhir: kartu boleh diklik otomatis hanya bila slot
     * sedang aktif DAN ada aturan menyala di slot yang sama dengan
     * jenis + kunci yang persis sama.
     */
    fun shouldAutoApprove(
        card: ClassifiedCard,
        slot: Int,
        rules: List<TrustRule>,
        state: AutoApproveState,
        nowMs: Long,
    ): Boolean {
        if (!isActive(state, slot, nowMs)) return false
        return rules.any {
            it.enabled && it.slot == slot && it.kind == card.kind &&
                it.key == card.key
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

    fun appendLog(
        existing: List<AutoLogEntry>,
        newEntries: List<AutoLogEntry>,
    ): List<AutoLogEntry> =
        (newEntries + existing).sortedByDescending { it.atMs }.take(MAX_LOG)
}
