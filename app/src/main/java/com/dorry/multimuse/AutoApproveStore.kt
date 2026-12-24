package com.dorry.multimuse

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Saklar + log lokal auto-approve sepele. Log hanya di HP ini,
 * kelihatan di panel Menu > Auto-approve sepele. Maksimal 200 baris.
 */
object AutoApproveStore {
    private const val PREFS = "auto_approve_seed"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LOG = "log"
    private const val KEY_ACTED = "acted_ids"

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_ENABLED, true)

    fun setEnabled(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_ENABLED, on).apply()
    }

    fun settings(ctx: Context): AutoApproveLogic.Settings =
        AutoApproveLogic.Settings(enabled = enabled(ctx))

    /** Kartu yang sama tidak diklik dua kali. */
    fun alreadyActed(ctx: Context, id: String): Boolean =
        prefs(ctx).getStringSet(KEY_ACTED, emptySet())!!.contains(id)

    fun markActed(ctx: Context, id: String) {
        val p = prefs(ctx)
        val ids = (p.getStringSet(KEY_ACTED, emptySet())!! + id)
            .toList().takeLast(200).toSet()
        p.edit().putStringSet(KEY_ACTED, ids).apply()
    }

    fun log(ctx: Context, auto: Boolean, reason: String, text: String) {
        val p = prefs(ctx)
        val arr = try {
            JSONArray(p.getString(KEY_LOG, "[]"))
        } catch (e: Exception) { JSONArray() }
        val out = JSONArray()
        out.put(JSONObject()
            .put("time", System.currentTimeMillis())
            .put("auto", auto)
            .put("reason", reason)
            .put("text", text.take(160)))
        for (i in 0 until minOf(arr.length(), 199)) out.put(arr.opt(i))
        p.edit().putString(KEY_LOG, out.toString()).apply()
    }

    fun logLines(ctx: Context): List<String> {
        val arr = try {
            JSONArray(prefs(ctx).getString(KEY_LOG, "[]"))
        } catch (e: Exception) { JSONArray() }
        val fmt = java.text.SimpleDateFormat(
            "dd MMM HH:mm", java.util.Locale("id", "ID"),
        )
        return List(arr.length()) { i ->
            val o = arr.optJSONObject(i) ?: return@List ""
            val mark = if (o.optBoolean("auto")) "✅ auto" else "✋ tunggu"
            "${fmt.format(java.util.Date(o.optLong("time")))} · $mark · " +
                "${o.optString("reason")} — ${o.optString("text")}"
        }.filter { it.isNotBlank() }
    }
}
