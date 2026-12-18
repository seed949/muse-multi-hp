package com.dorry.multimuse

/**
 * Logika murni v0.16.0 (kuota, panel tugas, badge, update, RAM).
 * Semua parser TAHAN GAGAL: tidak terbaca = null/0, tidak pernah
 * mengarang angka. Diuji unit di V016LogicTest.
 */

data class QuotaInfo(val percentLeft: Int, val resetText: String, val readAtMs: Long)

object QuotaLogic {
    private val leftPatterns = listOf(
        Regex("""(\d{1,3})\s*%\s*(left|remaining|tersisa|sisa)""", RegexOption.IGNORE_CASE),
        Regex("""(left|remaining|tersisa|sisa)[^\d%]{0,20}(\d{1,3})\s*%""", RegexOption.IGNORE_CASE),
    )
    private val usedPattern =
        Regex("""(?:used|terpakai|dipakai)[^\d%]{0,30}(\d{1,3})\s*%""", RegexOption.IGNORE_CASE)
    private val resetPattern =
        Regex("""(resets?|reset|diperbarui)[^\n.]{0,40}""", RegexOption.IGNORE_CASE)

    /** Baca persen sisa kuota dari teks halaman. Null = belum terbaca. */
    fun parse(text: String?, nowMs: Long = System.currentTimeMillis()): QuotaInfo? {
        val t = text?.takeIf { it.isNotBlank() } ?: return null
        var left: Int? = null
        for (p in leftPatterns) {
            val m = p.find(t) ?: continue
            left = m.groupValues.last { it.toIntOrNull() != null }.toIntOrNull()
            if (left != null) break
        }
        if (left == null) {
            usedPattern.find(t)?.groupValues?.get(1)?.toIntOrNull()?.let { used ->
                left = 100 - used
            }
        }
        val pct = left?.takeIf { it in 0..100 } ?: return null
        val reset = resetPattern.find(t)?.value?.trim().orEmpty()
        return QuotaInfo(pct, reset, nowMs)
    }

    fun label(q: QuotaInfo?): String =
        if (q == null) "Kuota: belum terbaca"
        else "Kuota sisa ${q.percentLeft}%" +
            if (q.resetText.isNotEmpty()) " · ${q.resetText}" else ""

    /** Slot kuota terbanyak yang TERBACA. Null kalau tidak ada yang terbaca. */
    fun bestSlot(percentBySlot: Map<Int, Int?>): Int? =
        percentBySlot.entries.filter { it.value != null }
            .maxWithOrNull(compareBy({ it.value }, { -it.key }))?.key

    /** Serialisasi file bersama antar-proses: persen|reset|waktu. */
    fun serialize(q: QuotaInfo): String =
        "${q.percentLeft}|${q.resetText.replace("|", " ")}|${q.readAtMs}"

    fun deserialize(raw: String?): QuotaInfo? {
        val parts = raw?.trim()?.split("|") ?: return null
        if (parts.size < 3) return null
        val pct = parts[0].toIntOrNull()?.takeIf { it in 0..100 } ?: return null
        return QuotaInfo(pct, parts[1], parts[2].toLongOrNull() ?: 0L)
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
