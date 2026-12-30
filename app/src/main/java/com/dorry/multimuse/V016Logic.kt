package com.dorry.multimuse

/**
 * Logika murni v0.16.0 (kuota, panel tugas, badge, update, RAM).
 * Semua parser TAHAN GAGAL: tidak terbaca = null/0, tidak pernah
 * mengarang angka. Diuji unit di V016LogicTest.
 */

data class QuotaInfo(
    /** Persen sisa utama (mingguan bila ada, selain itu sesi), dibulatkan. */
    val percentLeft: Int,
    val resetText: String,
    val readAtMs: Long,
    /** Persen sisa mingguan persis (desimal utuh), null = tidak terbaca. */
    val weeklyPercentLeft: Double? = null,
    /** Persen sisa batas sesi persis, null = tidak terbaca. */
    val sessionPercentLeft: Double? = null,
    val sessionResetText: String = "",
) {
    /** Nilai utama persis untuk label. */
    val percentLeftExact: Double
        get() = weeklyPercentLeft ?: sessionPercentLeft
            ?: percentLeft.toDouble()
}

object QuotaLogic {
    // v0.18.6: persen hanya diambil bila berjangkar konteks Usage.
    // Dulu persen pertama di seluruh halaman (termasuk isi percakapan
    // seperti "sisa 50%") tertangkap sebagai kuota lalu dicap segar.
    private val percentPatterns = listOf(
        // "5.5% used", "12% of your weekly limit used", "40% terpakai"
        Regex(
            """(\d{1,3}(?:[.,]\d+)?)\s*%(?:\s+of[^\d%\n]{0,40}?)?\s*(?:used|terpakai|dipakai)\b""",
            RegexOption.IGNORE_CASE,
        ),
        // "used 30%", "terpakai 30%"
        Regex(
            """(?:used|terpakai|dipakai)[^\d%]{0,30}(\d{1,3}(?:[.,]\d+)?)\s*%""",
            RegexOption.IGNORE_CASE,
        ),
        // "72% left", "72% tersisa"
        Regex(
            """(\d{1,3}(?:[.,]\d+)?)\s*%\s*(?:left|remaining|tersisa|sisa)\b""",
            RegexOption.IGNORE_CASE,
        ),
        // "left: 72%", "sisa 72%"
        Regex(
            """(?:left|remaining|tersisa|sisa)[^\d%]{0,20}(\d{1,3}(?:[.,]\d+)?)\s*%""",
            RegexOption.IGNORE_CASE,
        ),
    )
    private val usedPatternIndexes = setOf(0, 1)
    private val weeklyAnchor = Regex(
        """weekly|mingguan|per minggu|minggu ini|7[ -]?day|week limit""",
        RegexOption.IGNORE_CASE,
    )
    private val sessionAnchor = Regex(
        """session|sesi|5[ -]?hour|hourly|per jam|batas jam""",
        RegexOption.IGNORE_CASE,
    )
    private val usageAnchor = Regex(
        """usage|quota|kuota|limit|batas|weekly|mingguan|minggu|session|sesi""",
        RegexOption.IGNORE_CASE,
    )
    private val notQuota = Regex(
        """battery|baterai|zoom|storage|penyimpanan|disk|memory|memori""",
        RegexOption.IGNORE_CASE,
    )
    private val resetPattern = Regex(
        """(?:weekly limit\s+|session limit\s+)?resets?(?:\s+on|\s+at)?\s+[^\n.]{1,40}""",
        RegexOption.IGNORE_CASE,
    )

    private data class Candidate(
        val leftExact: Double,
        val weekly: Boolean,
        val session: Boolean,
        val index: Int,
        /** Jangkar Usage di baris yang sama = bukti kuat panel. */
        val strong: Boolean,
    )

    private fun candidates(t: String): List<Candidate> {
        val out = mutableListOf<Candidate>()
        percentPatterns.forEachIndexed { pi, pattern ->
            for (m in pattern.findAll(t)) {
                val around = t.substring(
                    maxOf(0, m.range.first - 140),
                    minOf(t.length, m.range.last + 141),
                )
                if (notQuota.containsMatchIn(around)) continue
                // Jangkar wajib: konteks Usage di sekitar persen.
                if (!usageAnchor.containsMatchIn(around)) continue
                val raw = m.groupValues[1].replace(',', '.').toDoubleOrNull()
                    ?: continue
                if (raw !in 0.0..100.0) continue
                val left = if (pi in usedPatternIndexes) 100.0 - raw else raw
                val lineStart = t.lastIndexOf('\n', m.range.first) + 1
                val lineEnd = t.indexOf('\n', m.range.last)
                    .let { if (it < 0) t.length else it }
                val line = t.substring(lineStart, lineEnd)
                val strong = usageAnchor.containsMatchIn(line)
                out += Candidate(
                    leftExact = left,
                    weekly = weeklyAnchor.containsMatchIn(line) ||
                        (!strong && weeklyAnchor.containsMatchIn(around)),
                    session = sessionAnchor.containsMatchIn(line),
                    index = m.range.first,
                    strong = strong,
                )
            }
        }
        return out.sortedBy { it.index }
    }

    private fun resetNear(t: String, anchor: Regex): String {
        // Reset yang menyebut jangkarnya sendiri didahulukan.
        for (m in resetPattern.findAll(t)) {
            val around = t.substring(
                maxOf(0, m.range.first - 80),
                minOf(t.length, m.range.last + 41),
            )
            if (anchor.containsMatchIn(around)) {
                return toWib(m.value.trim().trimEnd('.', ',', ';'))
            }
        }
        return ""
    }

    /**
     * Baca kuota dari teks halaman, hanya yang berjangkar Usage.
     * Mingguan jadi utama; sesi ditampilkan terpisah. Null = panel
     * Usage tidak terlihat / persen tidak berjangkar (lihat
     * [failureReason]) — angka lama tidak dicap segar.
     */
    fun parse(text: String?, nowMs: Long = System.currentTimeMillis()): QuotaInfo? {
        val t = text?.takeIf { it.isNotBlank() } ?: return null
        val all = candidates(t)
        if (all.isEmpty()) return null
        // Kandidat berjangkar kuat (panel Usage sebaris) mengalahkan
        // persen percakapan yang hanya kebetulan dekat kata Usage.
        val cands = all.filter { it.strong }.ifEmpty { all }
        val weekly = cands.firstOrNull { it.weekly }
        val session = cands.firstOrNull { it.session && !it.weekly }
            ?: cands.firstOrNull { it.session && it !== weekly }
        // Tanpa penanda mingguan/sesi tapi berjangkar Usage: perlakukan
        // sebagai mingguan (format panel lama "Usage 5% used").
        val weeklyLeft = weekly?.leftExact
            ?: cands.firstOrNull { !it.session }?.leftExact
        val sessionLeft = session?.leftExact
        if (weeklyLeft == null && sessionLeft == null) return null
        val main = weeklyLeft ?: sessionLeft!!
        val reset = resetNear(t, weeklyAnchor)
            .ifEmpty { if (weeklyLeft != null) resetNear(t, usageAnchor) else "" }
        val sessionReset = if (sessionLeft != null) {
            resetNear(t, sessionAnchor)
        } else {
            ""
        }
        return QuotaInfo(
            percentLeft = Math.round(main).toInt().coerceIn(0, 100),
            resetText = reset,
            readAtMs = nowMs,
            weeklyPercentLeft = weeklyLeft,
            sessionPercentLeft = sessionLeft,
            sessionResetText = sessionReset,
        )
    }

    /** Alasan jujur bila kuota tidak terbaca, untuk kartu dashboard. */
    fun failureReason(text: String?): String {
        val t = text.orEmpty()
        return when {
            t.isBlank() ->
                "panel Usage tidak terlihat (halaman belum termuat)"
            candidates(t).isNotEmpty() ->
                "persen kuota tidak pasti"
            usageAnchor.containsMatchIn(t) ->
                "panel Usage terlihat tapi persennya tidak terbaca"
            else ->
                "panel Usage tidak terlihat di halaman ini"
        }
    }

    /**
     * Reset dengan zona asal yang diketahui (UTC/GMT/WIB/WITA/WIT atau
     * offset ±HH:MM) diterjemahkan ke WIB; tanpa zona dinyatakan apa
     * adanya. Hanya jam yang digeser; tanggal ikut digeser bila ada.
     */
    fun toWib(reset: String): String {
        val tz = Regex(
            """\b(UTC|GMT|WIB|WITA|WIT)([+-]\d{1,2}(?::\d{2})?)?\b""",
            RegexOption.IGNORE_CASE,
        ).find(reset) ?: return reset
        val base = when (tz.groupValues[1].uppercase()) {
            "WIB" -> 7; "WITA" -> 8; "WIT" -> 9; else -> 0
        }
        val offsetMinutes = tz.groupValues[2].takeIf { it.isNotEmpty() }
            ?.let {
                val sign = if (it.startsWith("-")) -1 else 1
                val h = it.drop(1).substringBefore(':').toIntOrNull() ?: 0
                val m = it.substringAfter(':', "0").toIntOrNull() ?: 0
                sign * (h * 60 + m)
            } ?: 0
        val fromMinutes = base * 60 + offsetMinutes
        if (fromMinutes == 7 * 60) return reset.replace(tz.value, "WIB")
        val time = Regex("""\b(\d{1,2}):(\d{2})\b""").find(reset)
            ?: return reset
        val hour = time.groupValues[1].toIntOrNull()
            ?.takeIf { it in 0..23 } ?: return reset
        val minuteValue = time.groupValues[2].toIntOrNull()
            ?.takeIf { it in 0..59 } ?: return reset
        val shiftedMinutes = hour * 60 + minuteValue + (7 * 60 - fromMinutes)
        val shifted = Math.floorDiv(shiftedMinutes, 60)
        val minute = "%02d".format(Math.floorMod(shiftedMinutes, 60))
        val dayNote = when {
            shifted >= 24 -> " (hari berikutnya)"
            shifted < 0 -> " (hari sebelumnya)"
            else -> ""
        }
        val newHour = ((shifted % 24) + 24) % 24
        return reset
            .replaceRange(
                time.range,
                "%02d:%s".format(newHour, minute),
            )
            .replace(tz.value, "WIB") + dayNote
    }

    fun formatPercent(exact: Double): String {
        val rounded = Math.round(exact * 10) / 10.0
        return if (rounded % 1.0 == 0.0) {
            rounded.toInt().toString()
        } else {
            rounded.toString().replace('.', ',')
        }
    }

    fun label(q: QuotaInfo?): String {
        if (q == null) return "Kuota: belum terbaca"
        val main = if (q.weeklyPercentLeft != null) {
            "Kuota sisa ${formatPercent(q.weeklyPercentLeft)}%"
        } else if (q.sessionPercentLeft != null) {
            "Kuota sesi sisa ${formatPercent(q.sessionPercentLeft)}%" +
                " · mingguan belum terbaca"
        } else {
            "Kuota sisa ${formatPercent(q.percentLeftExact)}%"
        }
        val resetPart = if (q.resetText.isNotEmpty()) " · ${q.resetText}" else ""
        val sessionPart = if (q.weeklyPercentLeft != null &&
            q.sessionPercentLeft != null
        ) {
            " · sesi sisa ${formatPercent(q.sessionPercentLeft)}%" +
                if (q.sessionResetText.isNotEmpty()) {
                    " (${q.sessionResetText})"
                } else {
                    ""
                }
        } else {
            ""
        }
        return main + resetPart + sessionPart
    }

    /** Slot kuota terbanyak yang TERBACA. Null kalau tidak ada yang terbaca. */
    fun bestSlot(percentBySlot: Map<Int, Int?>): Int? =
        percentBySlot.entries.filter { it.value != null }
            .maxWithOrNull(compareBy({ it.value }, { -it.key }))?.key

    /**
     * Serialisasi file bersama antar-proses. Format lama
     * persen|reset|waktu tetap terbaca; kolom baru ditambahkan di
     * belakang: mingguan|sesi|resetSesi.
     */
    fun serialize(q: QuotaInfo): String = listOf(
        q.percentLeft.toString(),
        q.resetText.replace("|", " "),
        q.readAtMs.toString(),
        q.weeklyPercentLeft?.toString().orEmpty(),
        q.sessionPercentLeft?.toString().orEmpty(),
        q.sessionResetText.replace("|", " "),
    ).joinToString("|")

    fun deserialize(raw: String?): QuotaInfo? {
        val parts = raw?.trim()?.split("|") ?: return null
        if (parts.size < 3) return null
        val pct = parts[0].toIntOrNull()?.takeIf { it in 0..100 } ?: return null
        return QuotaInfo(
            percentLeft = pct,
            resetText = parts[1],
            readAtMs = parts[2].toLongOrNull()?.takeIf { it >= 0L } ?: 0L,
            weeklyPercentLeft = parts.getOrNull(3)?.toDoubleOrNull()
                ?.takeIf { it.isFinite() && it in 0.0..100.0 },
            sessionPercentLeft = parts.getOrNull(4)?.toDoubleOrNull()
                ?.takeIf { it.isFinite() && it in 0.0..100.0 },
            sessionResetText = parts.getOrNull(5).orEmpty(),
        )
    }
}

data class TaskCounts(val waitingApproval: Int, val running: Int, val done: Int) {
    val total: Int get() = waitingApproval + running + done
}

object TaskLogic {
    private fun count(text: String, vararg phrases: String): Int =
        phrases.sumOf { p ->
            Regex(Regex.escape(p), RegexOption.IGNORE_CASE).findAll(text).count()
        }.coerceAtMost(99)

    /** Hitung sinyal tugas dari teks halaman. 0 = tidak ada sinyal terbaca. */
    fun parse(text: String?): TaskCounts {
        val t = text.orEmpty()
        return TaskCounts(
            waitingApproval = count(
                t, "waiting for approval", "needs approval", "menunggu persetujuan",
                "approval needed", "approve?",
            ),
            running = count(
                t, "running", "in progress", "sedang berjalan", "working on",
            ),
            done = count(
                t, "completed", "selesai", "done",
            ),
        )
    }

    fun serialize(t: TaskCounts, readAtMs: Long): String =
        "${t.waitingApproval}|${t.running}|${t.done}|$readAtMs"

    fun deserialize(raw: String?): TaskCounts? {
        val p = raw?.trim()?.split("|") ?: return null
        if (p.size < 4) return null
        return TaskCounts(
            p[0].toIntOrNull() ?: return null,
            p[1].toIntOrNull() ?: return null,
            p[2].toIntOrNull() ?: return null,
        )
    }
}

object BadgeLogic {
    fun label(unread: Int): String =
        if (unread <= 0) "" else "● $unread balasan baru"
}

data class ReleaseInfo(val tag: String, val apkUrl: String, val apkName: String)

object UpdateLogic {
    /** "0.15.1-ip-keluar" -> [0,15,1]. */
    fun versionParts(v: String): List<Int> =
        v.trim().removePrefix("v").split("-")[0].split(".")
            .map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }

    fun isNewer(candidate: String, current: String): Boolean {
        val a = versionParts(candidate)
        val b = versionParts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** Parse JSON rilis GitHub tanpa org.json (murni, teruji unit). */
    fun parseRelease(json: String?): ReleaseInfo? {
        val t = json?.takeIf { it.isNotBlank() } ?: return null
        val tag = Regex(""""tag_name"\s*:\s*"([^"]+)"""").find(t)
            ?.groupValues?.get(1) ?: return null
        val asset = Regex(
            """"name"\s*:\s*"([^"]+\.apk)"[^}]*?"browser_download_url"\s*:\s*"([^"]+)"""",
        ).find(t) ?: return null
        return ReleaseInfo(tag, asset.groupValues[2], asset.groupValues[1])
    }
}

object RamLogic {
    fun label(availBytes: Long, totalBytes: Long): String {
        fun gb(b: Long): String =
            String.format(java.util.Locale("id"), "%.1f", b / 1073741824.0)
        return "RAM bebas ${gb(availBytes)} GB dari ${gb(totalBytes)} GB"
    }
}
