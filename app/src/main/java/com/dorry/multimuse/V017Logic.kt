package com.dorry.multimuse

/**
 * Logika murni v0.17.0: riwayat kuota, peringatan dini anti-spam,
 * urutan/filter dashboard, jadwal + rotasi backup otomatis, sparkline.
 * Semua tanpa Android UI supaya bisa diuji unit. Tidak ada angka yang
 * dikarang: masukan tidak dikenal = tidak ada peringatan / tidak berubah.
 */

// ================= Riwayat kuota =================

data class QuotaPoint(val atMs: Long, val percentLeft: Int)

object QuotaHistoryLogic {
    const val MAX_POINTS = 200
    /** Titik sama persennya dalam jeda ini tidak dicatat lagi. */
    const val SAME_PERCENT_MIN_GAP_MS = 60 * 60_000L

    /**
     * Tambah titik baru. Aturan supaya riwayat tidak membengkak oleh
     * probe tiap menit: persen berubah = catat; persen sama = catat
     * hanya bila titik terakhir sudah lebih dari 1 jam. Maksimal
     * [MAX_POINTS] titik, yang tertua dibuang.
     */
    fun append(
        points: List<QuotaPoint>,
        nowMs: Long,
        percentLeft: Int,
    ): List<QuotaPoint> {
        if (percentLeft !in 0..100 || nowMs <= 0L) return points
        val last = points.lastOrNull()
        if (last != null && nowMs < last.atMs) return points
        if (last != null && last.percentLeft == percentLeft &&
            nowMs - last.atMs < SAME_PERCENT_MIN_GAP_MS
        ) {
            return points
        }
        return (points + QuotaPoint(nowMs, percentLeft)).takeLast(MAX_POINTS)
    }

    /** Serialisasi file bersama: satu baris "waktu:persen" per titik. */
    fun serialize(points: List<QuotaPoint>): String =
        points.joinToString("\n") { "${it.atMs}:${it.percentLeft}" }

    fun deserialize(raw: String?): List<QuotaPoint> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence().mapNotNull { line ->
            val parts = line.trim().split(":")
            if (parts.size != 2) return@mapNotNull null
            val at = parts[0].toLongOrNull() ?: return@mapNotNull null
            val pct = parts[1].toIntOrNull()?.takeIf { it in 0..100 }
                ?: return@mapNotNull null
            QuotaPoint(at, pct)
        }.sortedBy { it.atMs }.toList().takeLast(MAX_POINTS)
    }

    /** Titik sparkline ternormalisasi 0..1 (x waktu, y persen sisa). */
    fun sparkline(points: List<QuotaPoint>): List<Pair<Float, Float>> {
        if (points.size < 2) return emptyList()
        val t0 = points.first().atMs
        val span = (points.last().atMs - t0).coerceAtLeast(1L).toFloat()
        return points.map { p ->
            ((p.atMs - t0) / span) to (p.percentLeft / 100f)
        }
    }
}

// ================= Peringatan dini =================

/** Keadaan peringatan terakhir per slot (anti-spam). */
data class AlertState(
    val quotaLowNotified: Boolean = false,
    val loginState: String = "",
    val waitingApproval: Int = 0,
    /** v0.18.5: kapan transisi login->keluar terakhir tercatat (0 = tidak ada).
     *  Dashboard membedakan "sesi kedaluwarsa" dari "belum pernah login"
     *  hanya dari catatan transisi nyata ini, bukan tebakan. */
    val loginExpiredAtMs: Long = 0L,
)

object AlertLogic {
    /** Ambang kuota rendah: sisa di bawah ini = peringatan. */
    const val LOW_QUOTA_PERCENT = 10
    /** Peringatan kuota baru boleh bunyi lagi setelah sisa naik ke sini. */
    const val RECOVERED_PERCENT = 15

    /**
     * Kuota rendah: bunyi sekali saat pertama turun di bawah ambang,
     * diam selama masih rendah, siap bunyi lagi setelah pulih.
     * Mengembalikan (bolehBunyi, keadaanBaru).
     */
    fun quotaLow(state: AlertState, percentLeft: Int?): Pair<Boolean, AlertState> {
        if (percentLeft == null) return false to state
        return when {
            percentLeft < LOW_QUOTA_PERCENT && !state.quotaLowNotified ->
                true to state.copy(quotaLowNotified = true)
            percentLeft >= RECOVERED_PERCENT && state.quotaLowNotified ->
                false to state.copy(quotaLowNotified = false)
            else -> false to state
        }
    }

    /**
     * Login kedaluwarsa: hanya transisi pernah-login -> tidak-login.
     * Keadaan awal tidak dikenal tidak pernah membunyikan peringatan.
     */
    fun loginExpired(
        state: AlertState,
        newState: LoginState,
        nowMs: Long = System.currentTimeMillis(),
    ): Pair<Boolean, AlertState> {
        val value = LoginStatus.storedValue(newState)
        if (newState == LoginState.UNKNOWN) return false to state
        val fire = state.loginState == LoginStatus.storedValue(LoginState.LOGGED_IN) &&
            newState == LoginState.LOGGED_OUT
        return fire to state.copy(
            loginState = value,
            loginExpiredAtMs = when {
                fire -> nowMs
                newState == LoginState.LOGGED_IN -> 0L
                else -> state.loginExpiredAtMs
            },
        )
    }

    /** Tugas menunggu persetujuan: bunyi saat jumlahnya NAIK saja. */
    fun waitingApproval(state: AlertState, waiting: Int): Pair<Boolean, AlertState> {
        val w = waiting.coerceAtLeast(0)
        return (w > state.waitingApproval) to state.copy(waitingApproval = w)
    }

    fun serialize(s: AlertState): String =
        "${if (s.quotaLowNotified) 1 else 0}|${s.loginState}|${s.waitingApproval}|${s.loginExpiredAtMs}"

    fun deserialize(raw: String?): AlertState {
        val p = raw?.trim()?.split("|") ?: return AlertState()
        if (p.size < 3) return AlertState()
        return AlertState(
            quotaLowNotified = p[0] == "1",
            loginState = p[1],
            waitingApproval = p[2].toIntOrNull()?.coerceAtLeast(0) ?: 0,
            // Field ke-4 baru v0.18.5; file lama 3 field tetap terbaca.
            loginExpiredAtMs = p.getOrNull(3)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
        )
    }
}

// ================= Urutan + filter dashboard =================

enum class SortMode { MANUAL, QUOTA, RECENT, FAVORITE }
enum class LoginFilter { ALL, LOGGED_IN, LOGGED_OUT }

object DashboardSortLogic {
    fun parseSort(raw: String?): SortMode = when (raw?.uppercase()) {
        "QUOTA" -> SortMode.QUOTA
        "RECENT" -> SortMode.RECENT
        "FAVORITE" -> SortMode.FAVORITE
        else -> SortMode.MANUAL
    }

    fun sortLabel(mode: SortMode): String = when (mode) {
        SortMode.MANUAL -> "Urut: Manual"
        SortMode.QUOTA -> "Urut: Kuota"
        SortMode.RECENT -> "Urut: Terakhir"
        SortMode.FAVORITE -> "Urut: Favorit"
    }

    fun nextSort(mode: SortMode): SortMode = when (mode) {
        SortMode.MANUAL -> SortMode.QUOTA
        SortMode.QUOTA -> SortMode.RECENT
        SortMode.RECENT -> SortMode.FAVORITE
        SortMode.FAVORITE -> SortMode.MANUAL
    }

    /**
     * Urutkan untuk TAMPILAN saja — urutan manual tersimpan tidak diubah.
     * Kuota belum terbaca selalu di belakang; seri = urutan manual.
     */
    fun <T> sort(
        items: List<T>,
        mode: SortMode,
        quotaLeft: (T) -> Int?,
        lastOpened: (T) -> Long,
        openCount: (T) -> Int = { 0 },
        nowMs: Long = System.currentTimeMillis(),
    ): List<T> = when (mode) {
        SortMode.MANUAL -> items
        SortMode.QUOTA -> items.withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<T>> { quotaLeft(it.value) ?: -1 }
                    .thenBy { it.index },
            ).map { it.value }
        SortMode.RECENT -> items.withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<T>> { lastOpened(it.value) }
                    .thenBy { it.index },
            ).map { it.value }
        // v0.18.5 Favorit: sering dibuka + masih baru (skor meluruh
        // 14 hari); seri = urutan manual. Hanya tampilan.
        SortMode.FAVORITE -> FavoriteSortLogic.sortIndices(
            items.mapIndexed { index, item ->
                Triple(openCount(item), lastOpened(item), index)
            },
            nowMs,
        ).map { items[it] }
    }

    /**
     * Filter login. "Belum login" = tidak terkonfirmasi login
     * (keluar atau belum terbaca) — dashboard tidak mengarang status.
     */
    fun matchesFilter(filter: LoginFilter, state: LoginState): Boolean = when (filter) {
        LoginFilter.ALL -> true
        LoginFilter.LOGGED_IN -> state == LoginState.LOGGED_IN
        LoginFilter.LOGGED_OUT -> state != LoginState.LOGGED_IN
    }
}

// ================= Backup otomatis =================

object AutoBackupLogic {
    const val INTERVAL_MS = 24 * 60 * 60_000L
    const val KEEP_FILES = 7
    const val FILE_PREFIX = "muse-multi-backup-"

    /** Sudah waktunya backup lagi? Belum pernah = langsung boleh. */
    fun shouldRun(lastRunMs: Long, nowMs: Long): Boolean =
        lastRunMs <= 0L || nowMs - lastRunMs >= INTERVAL_MS

    /** Waktu jalan berikutnya dari jalan terakhir (untuk alarm). */
    fun nextRunMs(lastRunMs: Long, nowMs: Long): Long =
        if (shouldRun(lastRunMs, nowMs)) nowMs else lastRunMs + INTERVAL_MS

    /** Nama file backup otomatis bertanggal, mis. ...-20261222-031500.json */
    fun fileName(nowMs: Long): String {
        val fmt = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
        return FILE_PREFIX + fmt.format(java.util.Date(nowMs)) + ".json"
    }

    /**
     * Rotasi: dari nama file backup otomatis yang ada, kembalikan yang
     * harus dihapus supaya tersisa [KEEP_FILES] terbaru. File lain
     * (bukan pola backup otomatis) tidak pernah disentuh.
     */
    fun filesToDelete(existingNames: List<String>): List<String> {
        val ours = existingNames
            .filter { it.startsWith(FILE_PREFIX) && it.endsWith(".json") }
            .sorted()
        return if (ours.size <= KEEP_FILES) emptyList()
        else ours.dropLast(KEEP_FILES)
    }
}

// ================= Panel persetujuan cepat =================

/**
 * Satu kartu persetujuan yang terbaca dari halaman slot.
 * [id] = sidik jari teks kartu (untuk pencocokan saat Setujui/Tolak
 * diteruskan ke proses slot); [summary] = ringkasan isi permintaan
 * untuk diputuskan Seed. Tanpa ringkasan terbaca, kartu tidak dibuat
 * — tidak ada tombol Setujui buta.
 */
data class ApprovalCard(val slot: Int, val id: String, val summary: String)

object ApprovalLogic {
    // Sama dengan batas probe DOM (400): memotong lebih pendek
    // membuang rincian kartu sebelum saringan garis merah membacanya.
    const val MAX_SUMMARY_CHARS = 400
    const val MAX_CARDS_PER_SLOT = 10

    /** Sidik jari stabil teks kartu (normalisasi spasi + huruf kecil). */
    fun cardId(summary: String): String {
        val norm = summary.lowercase().replace(Regex("\\s+"), " ").trim()
        var hash = 5381L
        for (c in norm) hash = ((hash shl 5) + hash) + c.code
        return (hash and 0x7fffffffffffffffL).toString(16)
    }

    /** Bersihkan ringkasan dari teks kartu mentah; null = tidak layak tampil. */
    fun cleanSummary(raw: String?): String? {
        val t = raw?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        if (t.length < 8) return null
        return if (t.length <= MAX_SUMMARY_CHARS) t
        else t.take(MAX_SUMMARY_CHARS).trimEnd() + "…"
    }

    fun card(slot: Int, rawSummary: String?): ApprovalCard? {
        val summary = cleanSummary(rawSummary) ?: return null
        return ApprovalCard(slot, cardId(summary), summary)
    }

    /** Serialisasi file bersama: satu baris "id<TAB>ringkasan" per kartu. */
    fun serialize(cards: List<ApprovalCard>): String =
        cards.take(MAX_CARDS_PER_SLOT).joinToString("\n") {
            it.id + "\t" + it.summary.replace("\t", " ").replace("\n", " ")
        }

    fun deserialize(slot: Int, raw: String?): List<ApprovalCard> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence().mapNotNull { line ->
            val parts = line.split("\t", limit = 2)
            if (parts.size != 2) return@mapNotNull null
            val summary = cleanSummary(parts[1]) ?: return@mapNotNull null
            // ID harus cocok dengan isi — file rusak/diubah ditolak.
            if (parts[0] != cardId(summary)) return@mapNotNull null
            ApprovalCard(slot, parts[0], summary)
        }.distinctBy { it.id }.take(MAX_CARDS_PER_SLOT).toList()
    }

    /** Lencana angka tombol Tugas: kosong bila tidak ada yang menunggu. */
    fun badgeLabel(waiting: Int): String =
        if (waiting <= 0) "" else " $waiting"
}

// ================= Keep-alive slot (ringan, anti-lag) =================

/**
 * Kebijakan slot hangat v0.17: 3 slot terakhir dibuka dipertahankan
 * lebih lama (15 menit) supaya pindah bolak-balik terasa langsung;
 * slot lain tidur setelah 5 menit seperti sebelumnya. Batas jumlah +
 * batas waktu jelas supaya RAM tidak habis dan aplikasi tidak dibunuh
 * sistem (yang justru membuat semuanya lebih lag).
 */
object KeepAliveLogic {
    const val WARM_SLOTS = 3
    const val WARM_SLEEP_MS = 15 * 60_000L
    const val NORMAL_SLEEP_MS = 5 * 60_000L

    /** Slot hangat = [WARM_SLOTS] terakhir dibuka (waktu > 0). */
    fun warmSlots(lastOpenedBySlot: Map<Int, Long>): Set<Int> =
        lastOpenedBySlot.entries
            .filter { it.value > 0L }
            .sortedByDescending { it.value }
            .take(WARM_SLOTS)
            .map { it.key }
            .toSet()

    fun sleepDelayMs(slot: Int, lastOpenedBySlot: Map<Int, Long>): Long =
        if (slot in warmSlots(lastOpenedBySlot)) WARM_SLEEP_MS else NORMAL_SLEEP_MS

    /** Batas penundaan tidur selagi kartu persetujuan menunggu. */
    const val MAX_SLEEP_DEFERRALS = 12

    /**
     * Slot latar yang masih punya kartu persetujuan menunggu dan
     * auto-approve hidup tidak dibunuh prosesnya dulu: proses mati
     * berarti polling berhenti dan kartu tidak pernah diklik.
     * Dibatasi [MAX_SLEEP_DEFERRALS] kali supaya kartu manual yang
     * tidak pernah dijawab tidak menahan RAM selamanya.
     */
    fun shouldDeferSleep(
        masterOn: Boolean,
        waitingCards: Int,
        deferrals: Int,
    ): Boolean =
        masterOn && waitingCards > 0 && deferrals < MAX_SLEEP_DEFERRALS
}
