package com.dorry.multimuse

import java.text.Normalizer
import java.util.Locale
import kotlin.math.pow

/**
 * Logika murni v0.18.5: kesegaran kuota, urutan favorit, interval
 * polling persetujuan, akordeon menu, pengingat cadangan, dan
 * pencarian ruang. Semua tanpa Android supaya bisa diuji unit.
 * Waktu selalu milidetik epoch; nilai <= 0 berarti "tidak diketahui /
 * belum pernah", bukan waktu yang sah.
 */

// ================= Kesegaran bacaan kuota =================

object QuotaFreshnessLogic {

    /** Tingkat kesegaran satu bacaan kuota. */
    enum class Freshness { FRESH, AGING, STALE, UNKNOWN }

    /** Batas FRESH: umur bacaan <= 30 menit. */
    const val FRESH_MAX_AGE_MS = 30 * 60_000L

    /** Batas AGING: umur bacaan <= 24 jam; lewat itu STALE (basi). */
    const val AGING_MAX_AGE_MS = 24 * 60 * 60_000L

    /**
     * Kesegaran bacaan pada [readAtMs] dilihat dari [nowMs]:
     * - [readAtMs] <= 0 (belum pernah terbaca) = [Freshness.UNKNOWN]
     * - umur <= 30 menit = [Freshness.FRESH]
     * - umur <= 24 jam = [Freshness.AGING]
     * - umur > 24 jam = [Freshness.STALE]
     *
     * Bacaan "dari masa depan" (jam perangkat mundur) umurnya negatif
     * sehingga masuk FRESH — tidak dihukum sebagai basi.
     */
    fun freshness(readAtMs: Long, nowMs: Long): Freshness {
        if (readAtMs <= 0L) return Freshness.UNKNOWN
        val ageMs = nowMs - readAtMs
        return when {
            ageMs <= FRESH_MAX_AGE_MS -> Freshness.FRESH
            ageMs <= AGING_MAX_AGE_MS -> Freshness.AGING
            else -> Freshness.STALE
        }
    }

    /**
     * Persen yang boleh dipakai untuk urutan / "kuota terbanyak".
     * Bacaan basi (STALE) atau tidak diketahui (UNKNOWN) dianggap
     * tidak ada data (null) supaya angka lama tidak memenangkan
     * urutan; FRESH dan AGING tetap dipakai apa adanya.
     * [percent] null tetap null.
     */
    fun effectivePercent(percent: Int?, readAtMs: Long, nowMs: Long): Int? =
        when (freshness(readAtMs, nowMs)) {
            Freshness.FRESH, Freshness.AGING -> percent
            Freshness.STALE, Freshness.UNKNOWN -> null
        }

    /**
     * Label umur bacaan Bahasa Indonesia, dibulatkan ke bawah:
     * - belum pernah terbaca: "waktu baca tidak diketahui"
     * - umur < 1 menit (termasuk dari masa depan): "dibaca baru saja"
     * - umur < 60 menit: "dibaca X menit lalu"
     * - umur < 24 jam: "dibaca X jam lalu"
     * - selain itu: "dibaca X hari lalu"
     */
    fun ageLabel(readAtMs: Long, nowMs: Long): String {
        if (readAtMs <= 0L) return "waktu baca tidak diketahui"
        val ageMs = nowMs - readAtMs
        if (ageMs < 60_000L) return "dibaca baru saja"
        val minutes = ageMs / 60_000L
        if (minutes < 60L) return "dibaca $minutes menit lalu"
        val hours = minutes / 60L
        if (hours < 24L) return "dibaca $hours jam lalu"
        return "dibaca ${hours / 24L} hari lalu"
    }
}

// ================= Urutan favorit =================

/**
 * Skor favorit = seberapa sering ruang dibuka, meluruh separuh tiap
 * 14 hari sejak terakhir dibuka. Ruang yang sering dibuka tapi sudah
 * lama ditinggalkan perlahan kalah dari yang baru-baru ini dipakai.
 */
object FavoriteSortLogic {

    /** Umur paruh skor, dalam hari. */
    const val HALF_LIFE_DAYS = 14.0

    private const val DAY_MS = 24.0 * 60.0 * 60.0 * 1000.0

    /**
     * Skor satu ruang: `openCount * 0,5^(umurHari / 14)`, dengan
     * umurHari dihitung dari [lastOpenedMs] ke [nowMs].
     * Belum pernah dibuka ([openCount] <= 0 atau [lastOpenedMs] <= 0)
     * = 0,0. Waktu buka dari masa depan dianggap umur 0 hari
     * (skor = [openCount], tidak dibonuskan).
     */
    fun score(openCount: Int, lastOpenedMs: Long, nowMs: Long): Double {
        if (openCount <= 0 || lastOpenedMs <= 0L) return 0.0
        val ageDays = ((nowMs - lastOpenedMs).coerceAtLeast(0L)) / DAY_MS
        return openCount * 0.5.pow(ageDays / HALF_LIFE_DAYS)
    }

    /**
     * Urutkan ruang dari skor favorit tertinggi ke terendah.
     *
     * Tiap item adalah `Triple(openCount, lastOpenedMs, manualIndex)`:
     * - `first`  = berapa kali ruang pernah dibuka,
     * - `second` = kapan terakhir dibuka (ms epoch, <= 0 = belum pernah),
     * - `third`  = indeks urutan manual ruang itu (unik; biasanya
     *   posisinya di daftar manual).
     *
     * Mengembalikan daftar `manualIndex` terurut menurun menurut
     * [score]. Skor seri (persis sama, termasuk sama-sama 0) diputus
     * oleh urutan manual: `manualIndex` lebih kecil lebih dulu.
     * Urutan item di [items] sendiri tidak berpengaruh.
     */
    fun sortIndices(items: List<Triple<Int, Long, Int>>, nowMs: Long): List<Int> =
        items
            .sortedWith(
                compareByDescending<Triple<Int, Long, Int>> {
                    score(it.first, it.second, nowMs)
                }.thenBy { it.third },
            )
            .map { it.third }
}

// ================= Interval polling persetujuan =================

object PollLogic {

    /** Interval cepat saat ada yang perlu diawasi. */
    const val FAST_INTERVAL_MS = 5_000L

    /** Interval santai saat tidak ada apa-apa. */
    const val SLOW_INTERVAL_MS = 30_000L

    /**
     * Aturan persis: interval 5.000 ms bila aplikasi di depan
     * ([isForeground]), ATAU persetujuan otomatis menyala dan ada
     * yang menunggu ([autoApproveEnabled] && [hasWaiting]), ATAU ada
     * yang menunggu ([hasWaiting]); selain itu 30.000 ms.
     *
     * Catatan: syarat kedua sebenarnya tercakup syarat ketiga,
     * tetapi ditulis apa adanya supaya aturan di kode sama persis
     * dengan aturan yang disepakati dan mudah diaudit.
     */
    fun approvalIntervalMs(
        isForeground: Boolean,
        autoApproveEnabled: Boolean,
        hasWaiting: Boolean,
    ): Long =
        if (isForeground || (autoApproveEnabled && hasWaiting) || hasWaiting) {
            FAST_INTERVAL_MS
        } else {
            SLOW_INTERVAL_MS
        }
}

// ================= Akordeon menu =================

/**
 * Menu berkelompok model akordeon: hanya satu grup terbuka pada satu
 * waktu. Grup diwakili indeksnya; -1 berarti tidak ada yang terbuka.
 */
object MenuAccordionLogic {

    /**
     * Grup terbuka berikutnya setelah grup [tapped] diketuk:
     * mengetuk grup yang sedang terbuka ([tapped] == [currentOpen])
     * menutupnya (-1); mengetuk grup lain membukanya (dan menutup
     * grup yang sebelumnya terbuka).
     */
    fun nextOpenGroup(currentOpen: Int, tapped: Int): Int =
        if (tapped == currentOpen) -1 else tapped
}

// ================= Pengingat cadangan =================

object BackupReminderLogic {

    /** Cadangan otomatis dianggap macet bila lebih tua dari ini. */
    const val AUTO_STALE_MS = 48 * 60 * 60_000L

    /** Tanpa cadangan otomatis: belum pernah mencadangkan selama ini. */
    const val NEVER_BACKED_UP_MS = 7 * 24 * 60 * 60_000L

    /** Tanpa cadangan otomatis: cadangan terakhir lebih tua dari ini. */
    const val MANUAL_STALE_MS = 30 * 24 * 60 * 60_000L

    /**
     * Perlukah mengingatkan pengguna soal cadangan sekarang?
     *
     * Tidak pernah mengingatkan bila belum ada ruang sama sekali
     * ([spaceCount] <= 0 — belum ada yang perlu dicadangkan) atau
     * pengingat sedang ditunda ([nowMs] < [snoozeUntilMs]; tepat di
     * [snoozeUntilMs] penundaan sudah berakhir).
     *
     * Bila cadangan otomatis menyala ([autoEnabled]), ingatkan bila:
     * - cadangan terakhir ada ([lastBackupMs] > 0) tetapi umurnya
     *   > 48 jam (otomatisnya macet), atau
     * - belum pernah mencadangkan dan aplikasi sudah dikenal sejak
     *   [firstSeenMs] > 0 dengan umur > 48 jam.
     *
     * Bila cadangan otomatis mati, ingatkan bila:
     * - belum pernah mencadangkan dan [firstSeenMs] berumur > 7 hari, atau
     * - cadangan terakhir berumur > 30 hari.
     *
     * Semua batas umur bersifat ketat: tepat 48 jam / 7 hari / 30 hari
     * belum mengingatkan, lewat 1 ms baru mengingatkan. Waktu dari
     * masa depan (umur negatif) tidak pernah mengingatkan.
     */
    fun shouldRemind(
        lastBackupMs: Long,
        firstSeenMs: Long,
        autoEnabled: Boolean,
        snoozeUntilMs: Long,
        nowMs: Long,
        spaceCount: Int,
    ): Boolean {
        if (spaceCount <= 0) return false
        if (nowMs < snoozeUntilMs) return false
        return if (autoEnabled) {
            (lastBackupMs > 0L && nowMs - lastBackupMs > AUTO_STALE_MS) ||
                (lastBackupMs <= 0L && firstSeenMs > 0L &&
                    nowMs - firstSeenMs > AUTO_STALE_MS)
        } else {
            (lastBackupMs <= 0L && firstSeenMs > 0L &&
                nowMs - firstSeenMs > NEVER_BACKED_UP_MS) ||
                (lastBackupMs > 0L && nowMs - lastBackupMs > MANUAL_STALE_MS)
        }
    }
}

// ================= Pencarian ruang =================

object SpaceSearchLogic {

    /**
     * Apakah ruang bernama [name] berlabel [label] cocok dengan
     * [query]?
     *
     * - Query kosong / hanya spasi cocok dengan semua ruang.
     * - Query multi-kata: SEMUA kata harus muncul sebagai substring
     *   di nama atau label (kata boleh tersebar di keduanya, urutan
     *   kata bebas).
     * - Tidak peka huruf besar/kecil dan abaikan diakritik: "cafe"
     *   cocok dengan "Café", "resume" cocok dengan "Résumé".
     */
    fun matches(query: String, name: String, label: String): Boolean {
        val words = normalize(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val haystack = normalize(name) + " " + normalize(label)
        return words.all { it in haystack }
    }

    /**
     * Huruf kecil + buang diakritik: uraikan ke NFD (huruf dasar +
     * tanda gabung), lalu hapus semua tanda gabung (kategori Mn).
     */
    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase(Locale.ROOT)
}
